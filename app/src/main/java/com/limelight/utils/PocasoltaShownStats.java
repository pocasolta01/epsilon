package com.limelight.utils;

/**
 * Epsilon: frames that were really seen on the screen, and how long after they arrived. Fed by PocasoltaScreenTimes
 * (Android 15+). Where Android can't tell, there is no figure at all: MediaCodec's OnFrameRenderedListener, used until
 * build 13, only repeats when a frame was handed over, also for frames that nobody saw.
 * No Android in here: tested by PocasoltaShownStatsTest.
 */
public final class PocasoltaShownStats {
    private static final long MAX_DELAY_NS = 1_000_000_000L;   // anything longer is a clock mix-up, not a delay
    private static final long SAME_REFRESH_NS = 1_000_000L;

    private long windowStartNs, logStartNs, lastSeenNs;
    private int arrived, frames, timed, logFrames, logTimed, logHanded;
    private long sumNs, logSumNs;
    private float fps = -1, delayMs = -1, arrivedFps;

    /** A frame arrived and goes to the decoder. */
    public synchronized void onArrived() {
        arrived++;
    }

    /** A frame went to the screen; the system may still replace it with a newer one before anybody sees it. */
    public synchronized void onHanded() {
        logHanded++;
    }

    /** ptsUs: when the frame had fully arrived (same clock as seenNs, in microseconds). */
    public synchronized void onSeen(long ptsUs, long seenNs) {
        if (Math.abs(seenNs - lastSeenNs) < SAME_REFRESH_NS) {
            return;   // one refresh shows one picture
        }
        lastSeenNs = seenNs;
        frames++;
        logFrames++;
        long d = seenNs - ptsUs * 1000L;
        if (d > 0 && d < MAX_DELAY_NS) {
            sumNs += d;
            timed++;
            logSumNs += d;
            logTimed++;
        }
    }

    /** Once per overlay window (about a second). */
    public synchronized void flip(long nowNs) {
        if (windowStartNs != 0 && nowNs > windowStartNs) {
            fps = frames * 1e9f / (nowNs - windowStartNs);
            arrivedFps = arrived * 1e9f / (nowNs - windowStartNs);
            delayMs = timed > 0 ? sumNs / 1e6f / timed : -1;
        }
        windowStartNs = nowNs;
        arrived = frames = timed = 0;
        sumNs = 0;
    }

    /** Frames seen per second in the last window; negative = not known (yet, or this Android can't tell). */
    public synchronized float fps() {
        return delayMs < 0 ? -1 : fps;
    }

    /** Frames that arrived per second in the last window. */
    public synchronized float arrivedFps() {
        return arrivedFps;
    }

    public synchronized float delayMs() {
        return delayMs;
    }

    /** One log line every 5 s (null in between). */
    public synchronized String takeLog(long nowNs) {
        if (logStartNs == 0) {
            logStartNs = nowNs;
            return null;
        }
        long d = nowNs - logStartNs;
        if (d < 5_000_000_000L) {
            return null;
        }
        String t = String.format(java.util.Locale.US, "handed=%.1f/s ", logHanded * 1e9f / d)
                + (logTimed > 0 ? String.format(java.util.Locale.US, "seen=%.1f/s arrival->seen=%.1fms",
                        logFrames * 1e9f / d, logSumNs / 1e6f / logTimed) : "seen=unknown");
        logStartNs = nowNs;
        logFrames = logTimed = logHanded = 0;
        logSumNs = 0;
        return t;
    }
}
