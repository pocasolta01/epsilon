package com.limelight.utils;

/**
 * Epsilon: the optional smoothing buffer (off by default). Every frame is held until the moment it would have been
 * ready on a perfect network plus a fixed extra time, so frames that arrive in bursts are shown evenly.
 *
 * "Perfect network" = the shortest capture-to-decoded time of the last 10 seconds. The two clocks (PC and phone) don't
 * have to agree: only differences count, and the 10 seconds follow their slow drift.
 * No Android in here: tested by PocasoltaSmoothingTest.
 */
public final class PocasoltaSmoothing {
    private static final int SECONDS = 10, KNOWN = 128;
    private static final long NONE = Long.MIN_VALUE, SECOND = 1_000_000_000L;
    private static final int MAX_HELD = 8;   // pictures: the decoder needs its buffers back

    private final long extraNs;
    private final long[] knownPts = new long[KNOWN], knownCapture = new long[KNOWN];
    private int nextKnown;
    private long captureTicks, lastRtp = -1;
    private final long[] bestOfSecond = new long[SECONDS], second = new long[SECONDS];

    public PocasoltaSmoothing(int extraMs) {
        extraNs = extraMs * 1_000_000L;
        reset();
    }

    public synchronized void reset() {
        java.util.Arrays.fill(knownPts, NONE);
        java.util.Arrays.fill(second, NONE);
        lastRtp = -1;
        captureTicks = 0;
    }

    /** A frame arrived. rtp: the PC's capture time, 32 bits at 90 kHz. */
    public synchronized void onArrived(long ptsUs, long rtp) {
        if (lastRtp >= 0) {
            int d = (int) (rtp - lastRtp);
            if (d <= 0 || d > 90_000 * 5) {   // a PC that gives no times, or a new stream: start again
                reset();
            } else {
                captureTicks += d;
            }
        }
        lastRtp = rtp & 0xFFFFFFFFL;
        knownPts[nextKnown] = ptsUs;
        knownCapture[nextKnown] = captureTicks * 100_000L / 9;   // 90 kHz to ns
        nextKnown = (nextKnown + 1) % KNOWN;
    }

    /** It is decoded: when should it be on its way to the screen? (System.nanoTime()'s clock) */
    public synchronized long onDecoded(long ptsUs, long nowNs) {
        int k = 0;
        while (k < KNOWN && knownPts[k] != ptsUs) {
            k++;
        }
        if (k == KNOWN) {
            return nowNs;
        }
        long capture = knownCapture[k], travel = nowNs - capture;
        long s = nowNs / SECOND;
        int slot = (int) (s % SECONDS);
        if (second[slot] != s) {
            second[slot] = s;
            bestOfSecond[slot] = travel;
        } else {
            bestOfSecond[slot] = Math.min(bestOfSecond[slot], travel);
        }
        long best = travel;
        for (int i = 0; i < SECONDS; i++) {
            if (second[i] != NONE && s - second[i] < SECONDS) {
                best = Math.min(best, bestOfSecond[i]);
            }
        }
        return capture + best + extraNs;
    }

    /** How many decoded pictures may wait. */
    public int maxHeld(float fps) {
        return Math.min(MAX_HELD, 2 + (int) Math.ceil(extraNs * Math.max(1f, fps) / 1e9));
    }

    /**
     * At a screen refresh: which waiting frame to show (its place in the queue; the ones before it are skipped),
     * -1 = none yet. dueNs: their times, oldest first. evenly: the stream has as many frames as the screen has refreshes,
     * so each refresh takes the next frame and a frame that is due by a hair doesn't push out the one before it.
     */
    public static int pick(long[] dueNs, int n, long refreshNs, long periodNs, boolean evenly) {
        int k = -1;
        while (k + 1 < n && dueNs[k + 1] <= refreshNs) {
            k++;
        }
        if (evenly) {
            if (k < 0 && n > 0 && dueNs[0] <= refreshNs + periodNs / 2) {
                return 0;
            }
            if (k > 0 && dueNs[k] > refreshNs - periodNs / 2) {
                return k - 1;
            }
        }
        return k;
    }
}
