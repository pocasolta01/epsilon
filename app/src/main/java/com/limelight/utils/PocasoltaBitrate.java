package com.limelight.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;

import com.limelight.R;
import com.limelight.nvstream.http.HostHttpResponseException;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.jni.MoonBridge;

import java.io.FileNotFoundException;
import java.net.InetAddress;
import java.util.Locale;

/**
 * Epsilon (pocasolta): live bitrate for the running stream through apollo-pocasolta's GET /bitrate.
 *
 * The in-stream menu's slider ({@link #setMax}) is the bitrate of the settings: the most Auto may use, or with Auto off
 * the fixed bitrate.
 * Auto (setting, on by default): a 1 s loop that takes the best of the existing controllers (see
 * the design notes): Moonlight V+'s loss thresholds, cooldown and latest-wins sending,
 * Diana's start bitrate learned per network (keyed by the real network under a VPN), plus an RTT-rise signal and the
 * "poor connection" event. Fast down, slow up, never above the user's bitrate setting (the ceiling).
 * Build 5 (step E): FEC recoveries as the earliest loss signal ({@link PocasoltaFecSignal}): packets rebuilt from parity
 * show the link losing packets before any frame drops, so Auto eases off then (latency always wins).
 * Build 6: relative to each stream's own baseline (mobile data rebuilds 6-8 % at any bitrate; see PocasoltaFecSignal).
 * Build 7: raises only while the link really carries the target ({@link PocasoltaClimbGate}), and the calls go out on a
 * connection opened in advance ({@link PocasoltaBitrateLink}) so a cut reaches the PC through a choked link.
 * Build 8: /bitrate values in the same unit as the stream start ({@link PocasoltaHostRate}); a pool of ready connections so
 * a run of cuts gets out; a hard choke (RTT spike, stall) cuts straight to what the link was seen carrying; learned
 * starts from older builds are dropped (they came from climbs that tested nothing).
 *
 * Threads: onFrame() runs on the decoder thread, onPoorConnection() on any, the controller on its own handler thread,
 * and the calls to the PC on PocasoltaBitrateLink's threads: a reply can take seconds exactly when the link stalls, and the
 * controller must keep watching meanwhile. Newest request wins.
 */
public class PocasoltaBitrate {
    public interface Listener {
        /** A short message for the user (toast), e.g. that the PC can't change the bitrate live. */
        void onPocasoltaBitrateMessage(String text);
    }

    private static final String TAG = "EPSABR";
    private static final String PREFS = "pocasolta_bitrate";

    static final int TICK_MS = 1000;
    static final int WARMUP_MS = 4000;          // first seconds of a stream are noisy (key frames, decoder start)
    static final int RESEND_MS = 30000;         // re-send the target now and then: a capture reinit on the PC resets it
    static final int MIN_KBPS = 2000;           // Auto's floor, whatever the ceiling (review: an 80 Mbps
                                                // ceiling must still reach a weak mobile link)
    static final int UNKNOWN_REMOTE_START = 20000;  // first stream over Tailscale on a Wi-Fi never seen
    static final int UNKNOWN_CELL_START = 10000;    // build 8: first stream on mobile data (S26: the link carried 7-10)
    static final int LEARNED_VERSION = 9;           // learned starts saved by builds before 13 are dropped (some stuck at 2 Mbps)
    static final int PROBE_MS = 5000;               // build 9: first stream with a PC: ask once whether /bitrate works
    static final int DRAIN_MS = 4000;               // build 8: after such a cut, the queue drains this long at most

    // Controller tuning (see the plan)
    // Build 13: the numbers a user can lean one way or the other are in PocasoltaFavour; these are for every stop
    static final double SEVERE_LOSS = 5.0;      // % of frames lost in 1 s
    static final double F_SEVERE = 0.70, F_MODERATE = 0.85, F_LIGHT = 0.92;   // the last two: what FEC asks for
    static final double UP_STEP_AFTER_DROP = 1.04, UP_STEP_FAR = 1.15;
    static final double FAR_BELOW = 0.6;        // under 60 % of the ceiling with no trouble for 30 s: climb faster
    static final int RTT_WINDOW = 45;           // seconds the RTT floor looks back
    static final int CLEAN_SECONDS_TO_RAISE_FAR = 3;

    private final Context ctx;
    private final android.content.res.Resources texts;   // the activity's: in the language picked in Settings
    private final NvHTTP http;
    private final Listener listener;
    private final String netKey, host;
    private volatile int max;          // the slider: the ceiling as picked
    private volatile int ceiling;      // Auto's: the same, but never under MIN_KBPS
    private final int floor;
    private final int start;
    private final boolean startLearned;

    private final HandlerThread thread;
    private final Handler handler;
    private final PocasoltaBitrateLink link;   // build 7: calls to the PC (null without a host connection)
    private long lastReqSeq, lastReplySeq;   // handler thread

    private volatile boolean auto;
    private volatile PocasoltaFavour favour;   // build 13: what Auto favours (setting; the in-stream menu changes it live)
    private int topAuto, lowRtt = -1;   // build 13: this stream's figures for the setting's rough numbers
    private volatile boolean supported;
    private volatile boolean running;
    private volatile int target;      // what the PC took last
    private int want;                 // what the controller asked for last (handler thread; = target unless in flight)
    private volatile boolean everConfirmed;

    // Per-tick window, filled by the decoder thread
    private int wFrames, wLost, wIdr, wHitches;
    private long wMaxGap, lastRecvMs;
    private volatile boolean poorFlag;   // went poor since the last tick
    private volatile boolean poorState;  // poor now (until moonlight-common-c says okay again)

    // Controller state (handler thread only)
    private long startMs, lastStepMs;
    private volatile long lastSendMs;   // written by the send thread too
    private final PocasoltaFecSignal fec = new PocasoltaFecSignal();   // build 5: FEC recoveries (handler thread only)
    private final int[] rtpStats = new int[8];
    private final int[] rttRing = new int[RTT_WINDOW];
    private int rttPos, rttCount;
    private final int[] targetRing = new int[60];  // target each second in Auto, for the value saved at the end
    private int targetPos, targetCount;
    private int pendingManual;
    private final PocasoltaClimbGate climb = new PocasoltaClimbGate();   // build 7: raises only while the link carries the target
    private final PocasoltaAutoRules rules = new PocasoltaAutoRules(fec, climb);
    private long lastStatsMs;
    private final PocasoltaHostRate units;   // build 8: client bitrate <-> Apollo's encoder bitrate
    private final String hostKey;     // build 9: prefs key for whether this PC has /bitrate (1 yes, -1 no, 0 unknown)
    private final int hostLive;       // what that key said at the start of this stream

    public PocasoltaBitrate(Context ctx, NvHTTP http, String host, String hostId, int ceilingKbps, boolean autoOn,
                     PocasoltaFavour favour, int fps, int warpFactor, int audioChannels, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.texts = ctx.getResources();
        this.http = http;
        this.listener = listener;
        this.max = ceilingKbps;
        this.ceiling = Math.max(MIN_KBPS, ceilingKbps);
        this.floor = floorFor(fps);
        this.host = host;
        this.netKey = networkKey(ctx, host);
        this.auto = autoOn;
        this.favour = favour;
        this.supported = http != null;

        SharedPreferences p = prefs();
        // Build 9: the learned / cautious start only for a PC known to change the bitrate live. Any other PC (stock
        // Sunshine or Apollo, or one never streamed from) starts at the bitrate in Settings, like Moonlight, because
        // Auto could never raise it there.
        this.hostKey = "host." + (hostId != null && !hostId.isEmpty() ? hostId : host) + ".live";
        this.hostLive = p.getInt(hostKey, 0);
        int learned = p.getInt(netKey + ".kbps", 0);
        boolean cleanEnd = p.getBoolean(netKey + ".clean", false);
        if (learned > 0 && p.getInt(netKey + ".v", 0) < LEARNED_VERSION) {
            // Saved by an older build: before 8 the climbs didn't test the link; before 13 a passing bad patch could
            // leave Auto, and what it saved, at the floor
            Log.i(TAG, "dropped learned " + netKey + " = " + learned + " (saved by an older build)");
            p.edit().remove(netKey + ".kbps").remove(netKey + ".clean").apply();
            learned = 0;
            cleanEnd = false;
        }
        int s;
        if (hostLive != 1) {
            s = ceiling;
        } else if (learned > 0) {
            s = cleanEnd ? (int) (learned * 1.25) : learned;
        } else {
            s = netKey.startsWith("lan|") ? ceiling : netKey.endsWith("|cell") ? UNKNOWN_CELL_START : UNKNOWN_REMOTE_START;
        }
        this.start = autoOn ? clamp(s) : ceilingKbps;   // Auto off: exactly the bitrate in Settings, also under Auto's floor
        this.startLearned = autoOn && hostLive == 1 && learned > 0;
        this.target = start;
        this.want = start;

        thread = new HandlerThread("PocasoltaBitrate");
        thread.start();
        handler = new Handler(thread.getLooper());
        units = PocasoltaHostRate.forChannels(audioChannels).warp(warpFactor, fps);
        link = http != null ? new PocasoltaBitrateLink(http.bitrateDialer(), linkListener, units) : null;
        Log.i(TAG, "net=" + netKey + " ceiling=" + ceiling + " floor=" + floor + " start=" + start
                + (startLearned ? " (learned " + learned + (cleanEnd ? ", clean" : "") + ")" : "") + " auto=" + autoOn + " favour=" + favour.key
                + " encoder=" + units.toHost(start) + " (" + units.describe() + ") host live=" + hostLive);
    }

    /** The bitrate to ask for when the stream starts. */
    public int startBitrate() {
        return start;
    }

    public int getTarget() {
        return target;
    }

    /** What the slider shows: it only moves when the user moves it. */
    public int getMax() {
        return max;
    }

    /**
     * Build 13: Auto's floor. Every frame is sent as at least one data and two parity packets, so at 120 fps the PC sends
     * ~3.4 Mbps whatever it is asked for (S26, 2026-12-21): asking for less only costs picture.
     */
    static int floorFor(int fps) {
        return Math.max(MIN_KBPS, fps * 28);
    }

    public boolean isAuto() {
        return auto;
    }

    public PocasoltaFavour getFavour() {
        return favour;
    }

    /** Build 13, from the in-stream menu (which also saves it: ProfilesManager.saveSetting). */
    public void setFavour(PocasoltaFavour f) {
        favour = f;
        Log.i(TAG, "favour " + f.key);
    }

    /** Rough "bitrate / network delay" for a stop on this link; from this stream, or else the last one. Null = unknown. */
    public String estimate(PocasoltaFavour f) {
        if (topAuto > 0 && lowRtt > 0 && SystemClock.uptimeMillis() - startMs > 20000) {
            return f.estimate(topAuto, rules.lastTrouble, lowRtt, climb.proven);
        }
        return lastEstimate(prefs(), netKey, f, climb.proven);   // the first seconds: the last stream, unless this one is past it
    }

    /** The same for the settings screen: the link of the last stream. */
    public static String lastEstimate(Context c, PocasoltaFavour f) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return lastEstimate(p, p.getString("last.net", ""), f, 0);
    }

    private static String lastEstimate(SharedPreferences p, String net, PocasoltaFavour f, int carriedNow) {
        return f.estimate(p.getInt(net + ".top", 0), p.getInt(net + ".trouble", 0), p.getInt(net + ".rtt", 0), carriedNow);
    }

    public boolean isSupported() {
        return supported;
    }

    /** Call once the stream runs. */
    public void start() {
        handler.post(() -> {
            running = true;
            startMs = lastStepMs = rules.lastChangeMs = lastStatsMs = SystemClock.uptimeMillis();
            lastSendMs = startMs;
            updateWarm();
            handler.postDelayed(tick, TICK_MS);
            if (hostLive != 1 && supported && link != null) {
                handler.postDelayed(probe, PROBE_MS);
            }
        });
    }

    /** Build 9: this PC's /bitrate support is not known yet: send the current target once (the PC keeps it). */
    private final Runnable probe = () -> {
        if (running && supported && !everConfirmed && want == target) {
            request(target, "probe");
        }
    };

    private void rememberHost(int live) {
        if (prefs().getInt(hostKey, 0) != live) {
            prefs().edit().putInt(hostKey, live).apply();
            Log.i(TAG, hostKey + " = " + live);
        }
    }

    /** Call when the stream ends; saves what was learned for this network. */
    public void stop() {
        handler.post(() -> {
            if (running) {
                running = false;
                handler.removeCallbacksAndMessages(null);
                saveLearned();
            }
            if (link != null) {
                Log.i(TAG, "link " + link.stats());
                link.close();
            }
            thread.quitSafely();
        });
    }

    public void setAuto(boolean on) {
        handler.post(() -> {
            auto = on;
            if (!on) {
                applyFixed();
            }
            rules.reset();
            rules.lastChangeMs = SystemClock.uptimeMillis();
            updateWarm();
            Log.i(TAG, "auto " + (on ? "on" : "off") + " at " + target);
        });
    }

    /** From the menu slider: the most Auto may use, or with Auto off the bitrate from now on. Latest call wins. */
    public void setMax(int kbps) {
        max = kbps;
        handler.post(() -> {
            ceiling = Math.max(MIN_KBPS, kbps);
            Log.i(TAG, "max " + kbps);
            if (!auto) {
                applyFixed();
            } else if (want > ceiling) {
                request(ceiling, "max");
            }
        });
    }

    /** Handler thread: Auto is off: the bitrate of the slider. */
    private void applyFixed() {
        pendingManual = max;
        handler.removeCallbacks(sendManual);
        handler.post(sendManual);
    }

    private final Runnable sendManual = new Runnable() {
        @Override
        public void run() {
            int k = pendingManual;
            if (auto || k <= 0 || k == want) {
                return;
            }
            request(k, "manual");
        }
    };

    /** Decoder thread: one call per new frame. */
    public void onFrame(int lostBefore, boolean idr, long receiveTimeMs) {
        synchronized (this) {
            wFrames++;
            wLost += lostBefore;
            if (idr) {
                wIdr++;
            }
            if (lastRecvMs != 0) {
                long gap = receiveTimeMs - lastRecvMs;
                if (gap > wMaxGap) {
                    wMaxGap = gap;
                }
                if (gap >= 50) {
                    wHitches++;
                }
            }
            lastRecvMs = receiveTimeMs;
        }
    }

    /** moonlight-common-c's connection status: poor (true) or okay again (false). */
    public void onConnectionStatus(boolean poor) {
        if (poor && !poorState) {
            poorFlag = true;
        }
        poorState = poor;
    }

    /** One line for the performance overlay. */
    public String overlayText() {
        String mbps = formatMbps(target);
        if (!supported) {
            return texts.getString(R.string.pocasolta_overlay_unsupported, mbps);
        }
        return texts.getString(auto ? R.string.pocasolta_overlay_auto : R.string.pocasolta_overlay_fixed, mbps);
    }

    public static String formatMbps(int kbps) {
        return kbps < 10000 ? String.format(Locale.US, "%.1f Mbps", kbps / 1000f) : (kbps / 1000) + " Mbps";
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) {
                return;
            }
            try {
                step();
            } catch (Exception e) {
                Log.w(TAG, "tick", e);
            }
            handler.postDelayed(this, TICK_MS);
        }
    };

    private void step() {
        long now = SystemClock.uptimeMillis();
        int frames, lost, idr, hitches;
        long maxGap;
        synchronized (this) {
            frames = wFrames;
            lost = wLost;
            idr = wIdr;
            hitches = wHitches;
            maxGap = wMaxGap;
            wFrames = wLost = wIdr = wHitches = 0;
            wMaxGap = 0;
        }
        boolean poor = poorFlag;
        poorFlag = false;
        boolean extraFrames = units.update(frames, now - lastStepMs);
        lastStepMs = now;

        long rttInfo = MoonBridge.getEstimatedRttInfo();
        int rtt = rttInfo == -1 ? -1 : (int) (rttInfo >> 32);
        int rttFloor = -1;
        if (rtt > 0) {
            rttRing[rttPos] = rtt;
            rttPos = (rttPos + 1) % RTT_WINDOW;
            rttCount = Math.min(rttCount + 1, RTT_WINDOW);
        }
        for (int i = 0; i < rttCount; i++) {
            rttFloor = rttFloor < 0 ? rttRing[i] : Math.min(rttFloor, rttRing[i]);
        }

        // Build 5: FEC work this second (moonlight-common-c's running totals since the stream started)
        int fecLevel = PocasoltaFecSignal.NONE;
        if (MoonBridge.getRtpVideoStats(rtpStats)) {
            fecLevel = fec.update(rtpStats[0], rtpStats[2], rtpStats[3]);
            climb.update(rtpStats[7], now);   // build 7: bytes received (video + FEC)
        }

        if (rttFloor > 0) {
            lowRtt = lowRtt < 0 ? rttFloor : Math.min(lowRtt, rttFloor);
        }
        if (auto) {
            topAuto = Math.max(topAuto, climb.proven);
            targetRing[targetPos] = target;
            targetPos = (targetPos + 1) % targetRing.length;
            targetCount = Math.min(targetCount + 1, targetRing.length);
        }

        int total = frames + lost;
        double loss = total > 0 ? lost * 100.0 / total : 0;
        // One line a second: the test log (frame gaps around each change) and the tuning record
        boolean stalled = rules.stalled(frames, lost, poorState);
        Log.i(TAG, String.format(Locale.US, "t=%d kbps=%d %s frames=%d lost=%d (%.1f%%) idr=%d maxGap=%dms hitches=%d rtt=%d floor=%d fec=%d/%d (%.1f%%) base=%.1f fecFail=%d rx=%d avg=%d%s%s",
                (now - startMs) / 1000, target, auto ? "auto" : "man", frames, lost, loss, idr, maxGap, hitches, rtt, rttFloor,
                fec.dRec, fec.dVideo, fec.pct, fec.base, fec.dFail, climb.rxKbps, climb.rxAvg(),
                poor ? " POOR" : "", stalled ? " STALLED" : ""));
        if (link != null && now - lastStatsMs >= 60000) {
            lastStatsMs = now;
            Log.i(TAG, "link " + link.stats());
        }

        if (!supported) {
            return;
        }
        if (extraFrames) {
            Log.i(TAG, "warp: the PC sends the extra frames too, its bitrate isn't multiplied");
            if (lastReqSeq != 0) {
                request(want, "warp");   // what was sent so far was too high
                return;
            }
        }
        if (!auto) {
            resendIfDue(now);
            return;
        }
        if (now - startMs < WARMUP_MS) {
            return;
        }

        int next = rules.step(now, frames, lost, rtt, rttFloor, poor, poorState, stalled, fecLevel, want, target, Math.min(floor, ceiling), ceiling, favour);
        if (next > 0) {
            request(next, rules.why);
            return;
        }
        resendIfDue(now);
    }

    private void resendIfDue(long now) {
        if (everConfirmed && want == target && now - lastSendMs >= RESEND_MS && link != null && !link.busy()) {
            lastSendMs = now;
            lastReqSeq = link.request(target, "resend");   // same value: Apollo does nothing unless a reinit reset it
        }
    }

    /** Keep a connection ready for the next cut while Auto runs (build 7). */
    private void updateWarm() {
        if (link != null) {
            link.setWarm(running && auto && supported);
        }
    }

    /** Handler thread: ask the PC for kbps without waiting. A newer request replaces one not sent yet. */
    private void request(int kbps, String why) {
        if (!supported || link == null) {
            return;
        }
        want = kbps;
        rules.lastChangeMs = SystemClock.uptimeMillis();
        lastReqSeq = link.request(kbps, why);
    }

    private final PocasoltaBitrateLink.Listener linkListener = new PocasoltaBitrateLink.Listener() {
        @Override
        public void onSent(long seq, int kbps, int hostKbps, String why, boolean warm, long waitedMs) {
            lastSendMs = SystemClock.uptimeMillis();
            Log.i(TAG, "sent " + kbps + " = encoder " + hostKbps + " (" + why + ", " + (warm ? "warm" : "new connection")
                    + ", waited " + waitedMs + " ms)");
        }

        @Override
        public void onReply(long seq, int kbps, String why, int taken, Exception error, long ms, boolean written) {
            handler.post(() -> onReplied(seq, kbps, why, taken, error, ms, written));
        }
    };

    /** Handler thread: the PC answered request seq (or the call failed). */
    private void onReplied(long seq, int k, String why, int taken, Exception error, long ms, boolean written) {
        int code;
        if (error == null) {
            code = 200;
            boolean late = seq < lastReplySeq;   // a newer request was answered first: this one is history
            Log.i(TAG, "set " + target + " -> " + taken + " (" + why + ", " + ms + " ms)" + (late ? " late, ignored" : ""));
            if (!late) {
                lastReplySeq = seq;
                target = taken;
                everConfirmed = true;
                rememberHost(1);
            }
        } else if (error instanceof HostHttpResponseException) {
            HostHttpResponseException e = (HostHttpResponseException) error;
            code = e.getErrorCode();
            Log.i(TAG, "set " + k + " refused " + code + " " + e.getErrorMessage() + " (" + why + ")");
            if (code == 404 && !everConfirmed || code == 403) {
                unsupported();
            }
        } else if (error instanceof FileNotFoundException) {
            // HTTP 404: an Apollo without the /bitrate patch
            Log.i(TAG, "no /bitrate on this PC");
            unsupported();
            code = 404;
        } else {
            code = -1;
            Log.w(TAG, "set " + k + " " + (written ? "sent, no answer" : "not sent") + " after " + ms + " ms: " + error);
            if (written && k < target && seq >= lastReplySeq) {
                // A cut that went out on an open connection almost surely landed (the uplink is free; it's the reply
                // that is stuck). Assume it did, or the next cut would be worked out from the old, higher value.
                lastReplySeq = seq;
                target = k;
                code = 200;
            }
        }
        boolean newer = seq < lastReqSeq || link.busy();
        if (code != 200 && !newer && want == k) {
            want = target;   // not taken: decide from what the PC really runs
        }
        if (code == 429 && "manual".equals(why) && pendingManual == k) {
            // The PC takes a raise only every 2 s: try again then (unless another pick replaced it)
            handler.removeCallbacks(sendManual);
            handler.postDelayed(sendManual, 2100);
        }
    }

    private void unsupported() {
        if (supported) {
            supported = false;
            auto = false;
            updateWarm();
            rememberHost(-1);
            if (listener != null && hostLive != -1) {   // said once per PC, not on every stream
                listener.onPocasoltaBitrateMessage(texts.getString(R.string.pocasolta_bitrate_stays, formatMbps(target)));
            }
        }
    }

    private void saveLearned() {
        long now = SystemClock.uptimeMillis();
        boolean wasAuto = auto;
        if (!supported || now - startMs < 60000 || targetCount < 30) {
            Log.i(TAG, "nothing learned (supported=" + supported + " auto=" + wasAuto + " s=" + (now - startMs) / 1000 + ")");
            return;
        }
        if (!wasAuto) {
            return;   // a manual pick says nothing about the network
        }
        String endKey = networkKey(ctx, host);
        if (!endKey.equals(netKey)) {
            // Wi-Fi to mobile data on the way (Tailscale keeps the stream): it belongs to neither
            Log.i(TAG, "nothing learned: the network changed from " + netKey + " to " + endKey);
            return;
        }
        // Build 13: the figures behind the setting's rough numbers (this link, last stream)
        if (topAuto > 0 && lowRtt > 0) {
            prefs().edit().putString("last.net", netKey).putInt(netKey + ".top", topAuto)
                    .putInt(netKey + ".trouble", climb.proven > rules.lastTrouble ? 0 : rules.lastTrouble).putInt(netKey + ".rtt", lowRtt).apply();
        }
        // Clean end (no automatic drop for 2 min): where Auto got to. Otherwise the lowest Auto value of the last minute.
        boolean cleanEnd = rules.lastDownMs < 0 || now - rules.lastDownMs > 120000;
        int value = target;
        if (!cleanEnd) {
            for (int i = 0; i < targetCount; i++) {
                value = Math.min(value, targetRing[i]);
            }
        }
        // Build 7: never more than a target the link was seen carrying; a stream that never moved teaches nothing
        int tested = climb.learnedValue(value);
        if (tested > 0) {
            // Build 13: a bad patch at the end must not make the next stream start at the floor: at least half of what
            // this one carried, up to half of an unknown mobile link's start
            tested = Math.max(tested, Math.min(topAuto, UNKNOWN_CELL_START) / 2);
        }
        if (tested <= 0) {
            Log.i(TAG, "nothing learned: the link never carried the target (still picture), " + netKey + " kept");
            return;
        }
        prefs().edit().putInt(netKey + ".kbps", tested).putBoolean(netKey + ".clean", cleanEnd)
                .putInt(netKey + ".v", LEARNED_VERSION).apply();
        Log.i(TAG, "learned " + netKey + " = " + tested + (cleanEnd ? " (clean)" : "") + (tested != value ? " (tested; was " + value + ")" : ""));
    }

    private int clamp(int kbps) {
        return Math.min(ceiling, Math.max(floor, kbps));
    }

    private SharedPreferences prefs() {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * Route (lan / ts = Tailscale) + the real network under any VPN: Wi-Fi or Ethernet with a hash of its gateway and
     * DNS servers, else cellular. Diana keyed on the active network, which with Tailscale on is the VPN everywhere.
     */
    static String networkKey(Context c, String host) {
        String route = isTailscale(host) ? "ts" : "lan";
        String under = "none";
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc == null || !nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) {
                    continue;
                }
                boolean wifi = nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                if (wifi || nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                    under = (wifi ? "wifi:" : "eth:") + linkHash(cm.getLinkProperties(n));
                    break;
                }
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && under.equals("none")) {
                    under = "cell";
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "network key", e);
        }
        return route + "|" + under;
    }

    private static String linkHash(LinkProperties lp) {
        if (lp == null) {
            return "?";
        }
        StringBuilder sb = new StringBuilder();
        for (RouteInfo r : lp.getRoutes()) {
            if (r.isDefaultRoute() && r.getGateway() != null) {
                sb.append(r.getGateway().getHostAddress()).append(';');
            }
        }
        for (InetAddress d : lp.getDnsServers()) {
            sb.append(d.getHostAddress()).append(';');
        }
        return Integer.toHexString(sb.toString().hashCode());
    }

    static boolean isTailscale(String host) {
        if (host == null) {
            return false;
        }
        String h = host.trim().toLowerCase(Locale.ROOT);
        if (h.startsWith("[")) {
            h = h.substring(1, h.indexOf(']') > 0 ? h.indexOf(']') : h.length());
        }
        if (h.endsWith(".ts.net") || h.startsWith("fd7a:115c:a1e0:")) {
            return true;
        }
        String[] p = h.split("\\.");
        if (p.length == 4) {
            try {
                int a = Integer.parseInt(p[0]), b = Integer.parseInt(p[1]);
                return a == 100 && b >= 64 && b <= 127;   // 100.64.0.0/10, Tailscale's addresses
            } catch (NumberFormatException ignored) {
            }
        }
        return false;
    }
}
