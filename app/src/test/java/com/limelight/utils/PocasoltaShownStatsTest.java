package com.limelight.utils;

import static org.junit.Assert.*;

import org.junit.Test;

public class PocasoltaShownStatsTest {
    private static final long S = 1_000_000_000L;

    @Test
    public void countsShownFramesAndTheirDelay() {
        PocasoltaShownStats s = new PocasoltaShownStats();
        s.flip(10 * S);
        assertEquals(-1f, s.fps(), 0);
        for (int i = 0; i < 50; i++) {
            long arrived = 10 * S + i * 20_000_000L;
            s.onShown(arrived / 1000, arrived + 15_000_000L);
        }
        s.flip(11 * S);
        assertEquals(50f, s.fps(), 0.01f);
        assertEquals(15f, s.delayMs(), 0.01f);
    }

    @Test
    public void silentAndroidShowsNothing() {
        PocasoltaShownStats s = new PocasoltaShownStats();
        s.flip(S);
        s.flip(2 * S);
        assertTrue(s.fps() < 0);
        s.onShown(5, 90 * S);   // another clock
        s.flip(3 * S);
        assertTrue(s.fps() < 0);
    }

    @Test
    public void oneLogLineEveryFiveSeconds() {
        PocasoltaShownStats s = new PocasoltaShownStats();
        assertNull(s.takeLog(S));
        for (int i = 0; i < 300; i++) {
            s.onReleased();
        }
        assertNull(s.takeLog(4 * S));
        assertTrue(s.takeLog(6 * S).startsWith("released=60.0/s shown=0.0/s"));
        assertNull(s.takeLog(7 * S));
    }
}
