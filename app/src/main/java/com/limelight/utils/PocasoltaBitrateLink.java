package com.limelight.utils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Epsilon build 7/8: gets /bitrate requests to the PC while the link is choked.
 *
 * S26 on mobile data with a full-motion picture (2026-12-19): RTT went from 50 to ~1570 ms in a second and every
 * /bitrate call failed with "failed to connect after 1500 ms". The uplink was free; only the replies sat behind ~1.5 s
 * of queued video. A new TLS connection needs at least two replies (TCP SYN-ACK, then the TLS server hello) before the
 * request can even leave, so in a choked link it arrives seconds late or never.
 *
 * So connections are opened in advance and kept "warm": connected and handshaken, nothing sent yet. A request is
 * written on one at once and only needs the free uplink to reach the PC. The reply is read on another thread, never by
 * the sender. Apollo closes an idle connection 5 s after the handshake (Simple-Web-Server's timeout_request) and every
 * connection after one reply (no keep-alive on /bitrate), so connections can't be reused: new ones are opened in turn.
 *
 * Build 8 (S26, 2026-12-19: the first cut went out warm, the second one waited 7.6 s for a new connection and was
 * lost): a pool of up to three. A dial starts every {@link #WARM_REFRESH_MS}, each one on its own thread, so a dial
 * stuck behind a choked link doesn't stop the next from starting; a connection is dropped unused at
 * {@link #WARM_MAX_AGE_MS}. Two or three are ready at any time, so a run of cuts goes out at once. With none ready
 * (manual, or a long choke) the request takes the first connection that arrives.
 *
 * Order: one sender thread writes the requests in the order they were asked for, and the newest wins. A value replaced
 * before it went out is never written, so an older value can't land after a newer one. Replies come back with a
 * sequence number, and the caller ignores one older than a reply it already took.
 *
 * Units (build 8): the caller speaks in the client's bitrate (what the stream start asked for); {@link Units} turns it
 * into what Apollo's encoder takes, and the PC's answer back.
 */
public class PocasoltaBitrateLink {
    /** One HTTPS connection to the PC, already handshaken. */
    public interface Conn {
        /** Writes the request for kbps; does not wait for the answer. */
        void send(int kbps) throws IOException;

        /** Blocks until the PC answers; returns the bitrate it took. Throws on a refusal or a network error. */
        int awaitReply() throws Exception;

        /** TLS 1.3: the PC's side of the handshake ended after ours (its idle timer starts then, not earlier). */
        boolean tls13();

        void close();
    }

    /** Opens a new connection (TCP + TLS handshake), blocking. */
    public interface Dialer {
        Conn dial() throws Exception;
    }

    /** The client's bitrate <-> the encoder bitrate /bitrate sets (see {@link PocasoltaHostRate}). */
    public interface Units {
        int toHost(int clientKbps);

        int toClient(int hostKbps);
    }

    static final Units SAME = new Units() {
        @Override
        public int toHost(int clientKbps) {
            return clientKbps;
        }

        @Override
        public int toClient(int hostKbps) {
            return hostKbps;
        }
    };

    public interface Listener {
        /**
         * Reply thread: the answer to request seq (taken > 0, client units), or error != null. ms = from write to
         * answer. written: the request went out (an error then means no answer, not that the PC didn't get it).
         */
        void onReply(long seq, int kbps, String why, int taken, Exception error, long ms, boolean written);

        /** Sender thread: the request went out (hostKbps on the wire), on a connection ready before it was asked or not. */
        void onSent(long seq, int kbps, int hostKbps, String why, boolean warm, long waitedMs);
    }

    public interface Clock {
        long now();
    }

    static final long WARM_REFRESH_MS = 1500;   // a new dial this often while Auto runs: 2-3 ready at any time
    static final long WARM_MAX_AGE_MS = 4000;   // Apollo drops an idle connection 5 s after its handshake
    static final int MAX_DIALING = 3;           // dials in flight at once (each blocks while the link is choked)
    static final long WARM_POLL_MS = 100;
    static final long DIAL_RETRY_MS = 2000;     // after a failed dial (PC unreachable): don't hammer it

    private final Dialer dialer;
    private final Listener listener;
    private final Units units;
    private final Clock clock;
    private final long refreshMs, maxAgeMs;

    private final Object lock = new Object();
    private final List<Conn> warm = new ArrayList<>();   // newest last (lock)
    private final List<Long> warmAt = new ArrayList<>(); // when the PC's idle timer started (estimate)
    private final List<Long> warmIn = new ArrayList<>(); // when it joined the pool
    private boolean warming;          // keep connections ready (lock)
    private boolean closed;
    private int pendKbps;             // newest request not yet written (lock); 0 = none
    private String pendWhy;
    private long pendSeq, pendAt;
    private long seq;
    private int dialing;              // dials in flight (lock)
    private long lastDialStart = Long.MIN_VALUE / 2, lastFail = Long.MIN_VALUE / 2;
    private Boolean tls13;            // what the last connection negotiated (for the log)

    private final Thread sender, warmer;
    private final ExecutorService replies = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "PocasoltaBitrateReply");
        t.setDaemon(true);
        return t;
    });
    private final ExecutorService dials = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "PocasoltaBitrateDial");
        t.setDaemon(true);
        return t;
    });

    // Counters for the log and the tests (lock)
    int dialsDone, dialsStarted, warmUsed, coldUsed, dialFailures, maxReady;

    public PocasoltaBitrateLink(Dialer dialer, Listener listener, Units units) {
        // Not the wall clock: when that is set back, connections would never count as old
        this(dialer, listener, units, () -> System.nanoTime() / 1_000_000L, WARM_REFRESH_MS, WARM_MAX_AGE_MS);
    }

    PocasoltaBitrateLink(Dialer dialer, Listener listener, Units units, Clock clock, long refreshMs, long maxAgeMs) {
        this.dialer = dialer;
        this.listener = listener;
        this.units = units != null ? units : SAME;
        this.clock = clock;
        this.refreshMs = refreshMs;
        this.maxAgeMs = maxAgeMs;
        sender = new Thread(this::sendLoop, "PocasoltaBitrateSend");
        sender.setDaemon(true);
        warmer = new Thread(this::warmLoop, "PocasoltaBitrateWarm");
        warmer.setDaemon(true);
        sender.start();
        warmer.start();
    }

    /** Keep connections ready (Auto on, PC supports /bitrate) or not (manual: a plain call is fine). */
    public void setWarm(boolean on) {
        synchronized (lock) {
            warming = on;
            lock.notifyAll();
        }
    }

    /** Ask for kbps (client units); returns its sequence number at once. A request not yet written is replaced. */
    public long request(int kbps, String why) {
        synchronized (lock) {
            pendKbps = kbps;
            pendWhy = why;
            pendSeq = ++seq;
            pendAt = clock.now();
            lock.notifyAll();
            return pendSeq;
        }
    }

    /** True while a request waits to be written. */
    public boolean busy() {
        synchronized (lock) {
            return pendKbps > 0;
        }
    }

    /** Dials started so far (for the tests). */
    int started() {
        synchronized (lock) {
            return dialsStarted;
        }
    }

    /** Connections ready now (for the tests). */
    int ready() {
        synchronized (lock) {
            List<Conn> toClose = new ArrayList<>();
            pruneOld(toClose);
            closeAll(toClose);
            return warm.size();
        }
    }

    public void close() {
        List<Conn> drop;
        synchronized (lock) {
            closed = true;
            drop = new ArrayList<>(warm);
            warm.clear();
            warmAt.clear();
            warmIn.clear();
            lock.notifyAll();
        }
        closeAll(drop);
        replies.shutdownNow();
        dials.shutdownNow();
    }

    private void pruneOld(List<Conn> toClose) {
        long now = clock.now();
        for (int i = warm.size() - 1; i >= 0; i--) {
            if (now - warmAt.get(i) >= maxAgeMs) {
                warmAt.remove(i);
                warmIn.remove(i);
                toClose.add(warm.remove(i));
            }
        }
    }

    private void sendLoop() {
        while (true) {
            Conn c;
            boolean isWarm;
            long s;
            int k;
            String w;
            long waited;
            List<Conn> toClose = new ArrayList<>();
            synchronized (lock) {
                while (!closed) {
                    if (pendKbps > 0) {
                        pruneOld(toClose);
                        if (!warm.isEmpty()) {
                            break;
                        }
                    }
                    // Nothing to send, or no connection yet: the warmer dials one on demand
                    lock.notifyAll();
                    waitQuietly(pendKbps > 0 ? WARM_POLL_MS : 0);
                }
                if (closed) {
                    return;
                }
                // The newest connection (the longest time left before the PC drops it), and the newest value
                int i = warm.size() - 1;
                isWarm = warmIn.get(i) <= pendAt;
                warmAt.remove(i);
                warmIn.remove(i);
                c = warm.remove(i);
                s = pendSeq;
                k = pendKbps;
                w = pendWhy;
                waited = clock.now() - pendAt;
                pendKbps = 0;
                if (isWarm) {
                    warmUsed++;
                } else {
                    coldUsed++;
                }
                lock.notifyAll();   // the warmer may want to replace it
            }
            closeAll(toClose);
            final Conn conn = c;
            final long fs = s;
            final int fk = k;
            final String fw = w;
            final int host = units.toHost(k);
            final long t0 = clock.now();
            try {
                conn.send(host);
            } catch (IOException e) {
                conn.close();
                answer(() -> listener.onReply(fs, fk, fw, 0, e, 0, false));
                continue;
            }
            listener.onSent(s, k, host, w, isWarm, waited);
            boolean waiting = answer(() -> {
                int taken = 0;
                Exception err = null;
                try {
                    int h = conn.awaitReply();
                    taken = h == host ? fk : units.toClient(h);   // exact when the PC took what was asked
                } catch (Exception e) {
                    err = e;
                } finally {
                    conn.close();
                }
                listener.onReply(fs, fk, fw, taken, err, clock.now() - t0, true);
            });
            if (!waiting) {
                conn.close();
            }
        }
    }

    /** Runs r on a reply thread; false = the stream ended meanwhile (close() can come while a request is being written). */
    private boolean answer(Runnable r) {
        try {
            replies.execute(r);
            return true;
        } catch (RejectedExecutionException e) {
            return false;
        }
    }

    private void warmLoop() {
        while (true) {
            boolean dial = false;
            List<Conn> toClose = new ArrayList<>();
            synchronized (lock) {
                if (closed) {
                    return;
                }
                pruneOld(toClose);
                long now = clock.now();
                boolean demand = pendKbps > 0 && warm.isEmpty();
                if (!warming && !demand) {
                    toClose.addAll(warm);
                    warm.clear();
                    warmAt.clear();
                    warmIn.clear();
                }
                if (demand && dialing == 0) {
                    dial = true;   // a request waits and nothing is on the way: dial now, whatever the timers say
                } else if (warming && dialing < MAX_DIALING && now - lastFail >= DIAL_RETRY_MS) {
                    // Staggered: one dial every refreshMs (counted from the last start, so dials stuck behind a choked
                    // link don't stop new ones), or at once when the pool is empty and nothing is on the way
                    dial = now - lastDialStart >= refreshMs || (warm.isEmpty() && dialing == 0);
                }
                if (dial) {
                    dialing++;
                    dialsStarted++;
                    lastDialStart = now;
                    final long t0 = now;
                    dials.execute(() -> dialOne(t0));
                } else if (toClose.isEmpty()) {   // else close those first (outside the lock), then look again
                    // Nothing to keep ready or to send: sleep until setWarm() or request() (a fixed bitrate, a PC without /bitrate)
                    waitQuietly(warming || demand ? WARM_POLL_MS : 0);
                }
            }
            closeAll(toClose);
        }
    }

    private void dialOne(long t0) {
        Conn c = null;
        Exception err = null;
        try {
            c = dialer.dial();
        } catch (Exception e) {
            err = e;
        }
        List<Conn> toClose = new ArrayList<>();
        synchronized (lock) {
            dialing--;
            if (c != null) {
                dialsDone++;
                tls13 = c.tls13();
                if (closed || (!warming && pendKbps <= 0)) {
                    toClose.add(c);
                } else {
                    // When the PC's idle timer started: with TLS 1.3 its side ends after ours (now, or later); with
                    // TLS 1.2 one reply trip before ours, about a third of a dial (TCP + two TLS round trips)
                    long t1 = clock.now();
                    warm.add(c);
                    warmAt.add(c.tls13() ? t1 : t1 - (t1 - t0) / 3);
                    warmIn.add(t1);
                    maxReady = Math.max(maxReady, warm.size());
                }
            } else {
                dialFailures++;
                lastFail = clock.now();
                if (pendKbps > 0 && warm.isEmpty() && dialing == 0 && !closed) {
                    // Report it once for the newest value and drop it: the controller decides again
                    final long s = pendSeq;
                    final int k = pendKbps;
                    final String w = pendWhy;
                    final Exception e = err;
                    pendKbps = 0;
                    replies.execute(() -> listener.onReply(s, k, w, 0, e, 0, false));
                }
            }
            lock.notifyAll();
        }
        closeAll(toClose);
    }

    private void waitQuietly(long ms) {
        try {
            lock.wait(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            closed = true;
        }
    }

    private static void closeAll(List<Conn> cs) {
        for (Conn c : cs) {
            try {
                c.close();
            } catch (Exception ignored) {
            }
        }
        cs.clear();
    }

    /** For the log line once a minute. */
    public String stats() {
        synchronized (lock) {
            return "dials=" + dialsDone + " warm=" + warmUsed + " cold=" + coldUsed + " dialFail=" + dialFailures
                    + " ready=" + warm.size() + " maxReady=" + maxReady + " dialing=" + dialing
                    + (tls13 == null ? "" : tls13 ? " tls1.3" : " tls1.2");
        }
    }
}
