package com.limelight.utils;

import static org.junit.Assert.*;

import org.junit.Test;

public class PocasoltaDecoderWatchTest {
    private static final long S = 1_000_000_000L;

    @Test
    public void needsBothNoFramesAndAWait() {
        PocasoltaDecoderWatch w = new PocasoltaDecoderWatch();
        assertFalse("not started", w.stalled(9 * S, 5000));
        w.onStart(10 * S);
        assertFalse("too soon", w.stalled(11 * S, 1000));
        assertFalse("only a pause", w.stalled(20 * S, 10));
        assertTrue(w.stalled(12 * S, 1000));
    }

    @Test
    public void framesComingOutAreNoStall() {
        PocasoltaDecoderWatch w = new PocasoltaDecoderWatch();
        w.onStart(S);
        w.onOutput(20 * S);
        assertFalse(w.stalled(21 * S, 5000));
    }

    @Test
    public void waitsAfterARestartAndGivesUp() {
        PocasoltaDecoderWatch w = new PocasoltaDecoderWatch();
        w.onStart(S);
        long t = S;
        for (int i = 0; i < PocasoltaDecoderWatch.MAX_RESTARTS; i++) {
            t += 2 * S;
            assertTrue(w.stalled(t, 1500));
            assertFalse(w.stalled(t + S, 2500));
        }
        assertFalse(w.stalled(t + 60 * S, 60000));
        w.onOutput(t + 61 * S);   // it came back: it may be restarted again later
        assertTrue(w.stalled(t + 63 * S, 1500));
    }
}
