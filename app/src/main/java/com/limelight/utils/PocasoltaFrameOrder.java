package com.limelight.utils;

/**
 * Epsilon: the picture never goes back in time. Balanced pacing shows the newest frame at once when it finds one
 * ready, while older frames may still wait for their screen refresh; shown afterwards they made the picture jump back.
 * No Android in here: tested by PocasoltaFrameOrderTest.
 */
public final class PocasoltaFrameOrder {
    private long lastPtsUs = Long.MIN_VALUE;
    private int tooOld;

    /** true: show it. false: a newer frame already went to the screen, throw this one away. */
    public boolean mayShow(long ptsUs) {
        if (ptsUs <= lastPtsUs) {
            tooOld++;
            return false;
        }
        lastPtsUs = ptsUs;
        return true;
    }

    /** Frames thrown away since the last call. */
    public int takeTooOld() {
        int n = tooOld;
        tooOld = 0;
        return n;
    }
}
