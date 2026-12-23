package com.limelight.utils;

/**
 * Epsilon, Balanced pacing: at most one frame per screen refresh. The system draws once per refresh; of two frames
 * released in between only the second is seen. So a frame goes out at once if this refresh is still free, and waits for
 * the next one if not. Before, every frame could go out by two ways at the same time (at once, or with the refresh),
 * and the two replaced each other's frames.
 *
 * When every frame has had to wait for a while, the stream runs one refresh late without need: then one frame is
 * given up to be on time again (low delay goes first).
 * No Android in here: tested by PocasoltaFrameSlotsTest.
 */
public final class PocasoltaFrameSlots {
    private static final int LATE_REFRESHES = 30;

    private long refreshNs, periodNs = 16_666_667L, lastShownNs = Long.MIN_VALUE / 2;
    private boolean used;
    private int late;

    /** A new screen refresh. waiting: frames in the queue. */
    public void onRefresh(long nowNs, long periodNs, int waiting) {
        refreshNs = nowNs;
        this.periodNs = periodNs;
        used = false;
        late = waiting > 0 ? late + 1 : 0;
    }

    /** May a frame go to the screen now? */
    public boolean isFree(long nowNs) {
        if (nowNs - refreshNs > periodNs * 3 / 2) {
            used = false;   // no refresh signal for a while (the screen changes its rate): don't wait for it
        }
        // One released right before the refresh signal is drawn together with one released on it
        return !used && nowNs - lastShownNs >= periodNs * 3 / 10;
    }

    public void onShown(long nowNs) {
        used = true;
        lastShownNs = nowNs;
    }

    /** true, once: throw away what waits and show the newest frame now. */
    public boolean catchUp() {
        if (late < LATE_REFRESHES) {
            return false;
        }
        late = 0;
        return true;
    }
}
