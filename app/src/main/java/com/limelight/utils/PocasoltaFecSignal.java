package com.limelight.utils;

import java.util.Locale;

/**
 * Epsilon (pocasolta): the early loss warning for Auto, from moonlight-common-c's RTP video counters.
 *
 * Apollo sends ~20 % parity (FEC) with every block of video packets. While the link loses a few packets, Reed-Solomon
 * rebuilds them and no frame is lost yet, so the frame-loss rules see nothing. The rule: latency always wins over
 * picture quality, so Auto eases off when that share rises, before frames drop.
 *
 * Build 6: the signal is relative, like the RTT floor. On a Galaxy S26 test phone over mobile data (2026-12-19) 6-8.5 % of the packets
 * were rebuilt every second at any bitrate from 4 to 24 Mbps, lost=0 throughout: steady radio loss that FEC fully
 * covers and that a lower bitrate does not cure. Build 5's absolute 6 % rule would have cut a game stream (enough
 * packets) to the floor every second. Now each stream learns its own baseline and only a clear rise over it counts:
 * - The baseline starts from the first {@value #BASE_INIT_PACKETS} packets (pooled over seconds, so a still desktop
 *   learns it too), falls quickly and rises slowly ({@value #BASE_UP_MAX} points a second at most), learning only from
 *   seconds below WARN, so a congestion creep is not taken in as "normal".
 * - Levels: DIRTY / WARN / HEAVY at baseline + the largest of max(1, 35 %), max(2, 50 %), max(6, 100 %) of the
 *   baseline and 3 / 4 / 5 times this second's chance spread (a few hundred packets are noisy).
 *   An unrecoverable block (fecFail) is always WARN.
 * - After a cut that FEC asked for, the next seconds tell congestion from radio: if the share did not fall with the
 *   bitrate (still >= {@value #NOT_HELPED} of what it was), it becomes the new baseline (one wasted cut at most). Real
 *   congestion falls after a cut, so the baseline stays and the next rise cuts again.
 *
 * Fed once a second with the running totals (unsigned 32-bit counters, as {@code MoonBridge.getRtpVideoStats}
 * returns them). Pure Java, no Android: tested by PocasoltaFecSignalTest.
 */
final class PocasoltaFecSignal {
    static final int NONE = 0;    // at the baseline
    static final int DIRTY = 1;   // a bit over the baseline: hold (no raise), no cut
    static final int WARN = 2;    // clearly over it, or a block that could not be rebuilt: cut lightly if it lasts
    static final int HEAVY = 3;   // far over it: cut now

    // A level needs the largest of: points over the baseline, a share of the baseline, and z times the chance spread
    // of this second's count (binomial: with 300 packets at 7 %, one standard deviation is 1.5 points by chance alone;
    // the S26 mobile log matched that). Tuned on a simulation of that log: holds 0-8 % of seconds, under 1.5 false cuts
    // in 5 minutes even at 150 packets/s; 7 -> 15 % cut within ~1 s, 0 -> 3 % within ~2 s.
    static final double DIRTY_RISE = 1.0, DIRTY_REL = 0.35, DIRTY_Z = 3.0;
    static final double WARN_RISE = 2.0, WARN_REL = 0.5, WARN_Z = 4.0;
    static final double HEAVY_RISE = 6.0, HEAVY_REL = 1.0, HEAVY_Z = 5.0;
    static final int MIN_PACKETS = 100;        // fewer data packets in a second: that second's % says nothing
    static final double COUNT_REL = 0.35, COUNT_Z = 2.0;   // build 13: a rise also needs this many more packets rebuilt
    static final double COUNT_UP = 0.1, COUNT_DOWN = 0.2;  // build 13: that baseline follows a second by this share
    static final int WARN_SECONDS = 2;         // WARN this many seconds in a row before a light cut
    static final int BASE_INIT_PACKETS = 300;  // packets pooled for the first baseline
    static final double BASE_INIT_MAX = 12.0;  // a first reading above this (a start-up burst) is taken as 12
    static final double BASE_DOWN = 0.2;       // the baseline follows a lower reading by this share each time
    static final double BASE_UP = 0.1;         // ... and a higher one (below WARN) by this share,
    static final double BASE_UP_MAX = 0.05;    // ... but never more than this many points per reading
    static final double NOT_HELPED = 0.75;     // after an FEC cut, still this share of the reading = radio, not load
    static final int CHECK_SECONDS = 2;        // seconds after an FEC cut to judge it (with 2x MIN_PACKETS)
    static final int CHECK_GIVE_UP = 10;       // no judgement after this many seconds (too few packets): drop it

    private boolean primed;
    private long pVideo, pRec, pFail;
    private int warnRun;

    // The baseline (% of data packets rebuilt that this link shows anyway)
    private boolean baseKnown;
    double base;
    // Build 13: and the packets rebuilt per second. Radio loss came at ~18 a second whatever the bitrate (S26, mobile data,
    // 2026-12-21), so after a cut its share of the fewer packets doubled and Auto held or cut again for nothing.
    double baseCount;
    private long poolVideo, poolRec;   // packets pooled until there are enough for one baseline reading

    // Judging the last FEC cut
    private double checkPct = -1;
    private int checkSeconds;
    private long checkVideo, checkRec;
    int accepted;   // times a cut that didn't help moved the baseline up (for the log and tests)

    // The last second
    long dVideo, dRec, dFail;
    double pct;
    int level;

    /** Running totals since the stream started. Returns this second's level. */
    int update(long video, long recovered, long failed) {
        video &= 0xffffffffL;
        recovered &= 0xffffffffL;
        failed &= 0xffffffffL;
        if (!primed || video < pVideo || recovered < pRec || failed < pFail) {
            // First reading, or the counters started again (a new stream, maybe a new network): start over
            primed = true;
            pVideo = video;
            pRec = recovered;
            pFail = failed;
            dVideo = dRec = dFail = 0;
            pct = 0;
            warnRun = 0;
            baseKnown = false;
            base = 0;
            baseCount = 0;
            poolVideo = poolRec = 0;
            checkPct = -1;
            accepted = 0;
            return level = NONE;
        }
        dVideo = video - pVideo;
        dRec = recovered - pRec;
        dFail = failed - pFail;
        pVideo = video;
        pRec = recovered;
        pFail = failed;

        pct = dVideo >= MIN_PACKETS ? dRec * 100.0 / dVideo : 0;
        learn();
        level = levelNow();
        warnRun = level >= WARN ? warnRun + 1 : 0;
        judgeCut();
        if (level < WARN) {
            baseCount += (dRec - baseCount) * (dRec > baseCount ? COUNT_UP : COUNT_DOWN);
        }
        return level;
    }

    /** This second against the baseline; before there is one, at most DIRTY (an unrecoverable block still warns). */
    private int levelNow() {
        int l = classify(pct, dVideo);
        if (!baseKnown) {
            l = Math.min(l, DIRTY);
        } else if (dRec <= baseCount + Math.max(COUNT_REL * baseCount, COUNT_Z * Math.sqrt(baseCount))) {
            l = NONE;   // no more packets rebuilt than usual, only fewer sent
        }
        if (dFail > 0 && l < WARN) {
            l = WARN;
        }
        return l;
    }

    /** Share p (%) of n packets against the baseline. */
    private int classify(double p, long n) {
        double b = base;
        double sd = n > 0 ? Math.sqrt(Math.max(b, 0.5) * (100 - b) / n) : 0;   // points, by chance alone
        if (p >= b + Math.max(Math.max(HEAVY_RISE, HEAVY_REL * b), HEAVY_Z * sd)) {
            return HEAVY;
        }
        if (p >= b + Math.max(Math.max(WARN_RISE, WARN_REL * b), WARN_Z * sd)) {
            return WARN;
        }
        if (p >= b + Math.max(Math.max(DIRTY_RISE, DIRTY_REL * b), DIRTY_Z * sd)) {
            return DIRTY;
        }
        return NONE;
    }

    /** Pools this second into the baseline; a full pool is one baseline reading. */
    private void learn() {
        poolVideo += dVideo;
        poolRec += dRec;
        long need = baseKnown ? MIN_PACKETS : BASE_INIT_PACKETS;
        if (poolVideo < need) {
            return;
        }
        double p = poolRec * 100.0 / poolVideo;
        long n = poolVideo;
        poolVideo = poolRec = 0;
        if (!baseKnown) {
            baseKnown = true;
            base = Math.min(p, BASE_INIT_MAX);
            return;
        }
        if (p < base) {
            base += (p - base) * BASE_DOWN;
        } else if (classify(p, n) < WARN) {
            base += Math.min((p - base) * BASE_UP, BASE_UP_MAX);
        }
    }

    /** After an FEC cut: did the share fall with the bitrate? If not, it is the link's own loss. */
    private void judgeCut() {
        if (checkPct < 0) {
            return;
        }
        checkSeconds++;
        checkVideo += dVideo;
        checkRec += dRec;
        if (checkSeconds >= CHECK_SECONDS && checkVideo >= 2L * MIN_PACKETS) {
            double after = checkRec * 100.0 / checkVideo;
            if (after >= NOT_HELPED * checkPct && after > base) {
                base = after;   // radio, not load: a lower bitrate doesn't cure it, so stop cutting for it
                baseKnown = true;
                accepted++;
                level = levelNow();
                warnRun = level >= WARN ? 1 : 0;
            }
            checkPct = -1;
        } else if (checkSeconds >= CHECK_GIVE_UP) {
            checkPct = -1;
        }
    }

    /** A bit over the baseline, or more, this second: no raise. */
    boolean blocksRaise() {
        return level != NONE;
    }

    /**
     * Factor to cut the bitrate by now, or 0. Same pacing as the loss rules: a hard reading may act 1 s after the last
     * change, a lasting light one 2 s after it. While the last FEC cut is being judged, FEC asks for no other cut
     * (the frame-loss, RTT and stall rules still act).
     */
    double cut(long sinceChangeMs) {
        if (checkPct >= 0 && dFail == 0) {
            return 0;
        }
        if (level == HEAVY && sinceChangeMs >= 1000) {
            return PocasoltaBitrate.F_MODERATE;
        }
        if (warnRun >= WARN_SECONDS && sinceChangeMs >= 2000) {
            return PocasoltaBitrate.F_LIGHT;
        }
        return 0;
    }

    /** After any cut: count the next warning from zero. */
    void resetRun() {
        warnRun = 0;
    }

    /** Auto just acted on FEC (cut, or already at the floor): judge it over the next seconds. */
    void onFecCut() {
        warnRun = 0;
        if (dFail == 0 && pct > 0) {
            checkPct = pct;
            checkSeconds = 0;
            checkVideo = checkRec = 0;
        }
    }

    /** For the log and the reason of a change. */
    String describe() {
        return String.format(Locale.US, "fec %.1f%% (%d/%d) base %.1f%%%s", pct, dRec, dVideo, base,
                dFail > 0 ? " failed " + dFail : "");
    }
}
