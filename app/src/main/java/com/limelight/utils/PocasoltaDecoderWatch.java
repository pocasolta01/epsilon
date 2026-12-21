package com.limelight.utils;

/**
 * Epsilon build 13: notices a decoder that silently stopped giving frames back (frozen picture, sound goes on, no
 * error), so it can be restarted. Idea from elestopa's Diana (90190908, GPL-3).
 *
 * Stalled = no frame out for {@link #STALL_NS} and the stream has been waiting {@link #WAIT_MS} for a free input
 * buffer. Both, because after a pause without frames the first alone is normal. After {@link #MAX_RESTARTS} restarts
 * with no frame in between it gives up. No Android in here: tested by PocasoltaDecoderWatchTest.
 */
public final class PocasoltaDecoderWatch {
    static final long STALL_NS = 1_500_000_000L;
    static final long WAIT_MS = 1000;
    static final int MAX_RESTARTS = 5;

    private volatile long lastNs;   // last frame out, or the last (re)start
    private volatile int restarts;

    public void onStart(long nowNs) {
        lastNs = nowNs;
        restarts = 0;
    }

    /** Renderer thread: a frame came out of the decoder. */
    public void onOutput(long nowNs) {
        lastNs = nowNs;
        restarts = 0;
    }

    /** Input thread, while it waits for a free buffer: true = restart the decoder now. */
    public boolean stalled(long nowNs, long waitedMs) {
        if (lastNs == 0 || waitedMs < WAIT_MS || nowNs - lastNs < STALL_NS || restarts >= MAX_RESTARTS) {
            return false;
        }
        restarts++;
        lastNs = nowNs;   // give the restarted decoder time before judging it again
        return true;
    }
}
