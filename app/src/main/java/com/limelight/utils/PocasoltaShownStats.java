package com.limelight.utils;

/**
 * Epsilon build 13: frames that really reached the screen, and how long after they arrived (Android's
 * OnFrameRenderedListener). "Rendered" only says a frame was handed to the system, which may still drop it.
 * No Android in here: tested by PocasoltaShownStatsTest.
 */
public final class PocasoltaShownStats {
    private static final long MAX_DELAY_NS = 1_000_000_000L;   // anything longer is a clock mix-up, not a delay

    private long windowStartNs, logStartNs;
    private int frames, timed, logFrames, logTimed, logReleased;
    private long sumNs, logSumNs;
    private float fps = -1, delayMs = -1;

    public synchronized void onReleased() {
        logReleased++;
    }

    /** ptsUs: when the frame had fully arrived (same clock as shownNs, in microseconds). */
    public synchronized void onShown(long ptsUs, long shownNs) {
        frames++;
        logFrames++;
        long d = shownNs - ptsUs * 1000L;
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
            delayMs = timed > 0 ? sumNs / 1e6f / timed : -1;
        }
        windowStartNs = nowNs;
        frames = timed = 0;
        sumNs = 0;
    }

    /** Frames shown per second in the last window; negative = not known (yet, or Android never says). */
    public synchronized float fps() {
        return delayMs < 0 ? -1 : fps;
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
        String t = String.format(java.util.Locale.US, "released=%.1f/s shown=%.1f/s arrival->screen=%.1fms",
                logReleased * 1e9f / d, logFrames * 1e9f / d, logTimed > 0 ? logSumNs / 1e6f / logTimed : -1f);
        logStartNs = nowNs;
        logFrames = logTimed = logReleased = 0;
        logSumNs = 0;
        return t;
    }
}
