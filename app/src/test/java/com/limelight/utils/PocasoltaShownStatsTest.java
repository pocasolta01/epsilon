package com.limelight.utils;

import static org.junit.Assert.*;

import org.junit.Test;

public class PocasoltaShownStatsTest {
    private static final long S = 1_000_000_000L;

    @Test
    public void countsSeenFramesAndTheirDelay() {
        PocasoltaShownStats s = new PocasoltaShownStats();
        s.flip(10 * S);
        assertEquals(-1f, s.fps(), 0);
        for (int i = 0; i < 50; i++) {
            long arrived = 10 * S + i * 20_000_000L;
            s.onSeen(arrived / 1000, arrived + 15_000_000L);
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
        s.onSeen(5, 90 * S);   // another clock
        s.flip(3 * S);
        assertTrue(s.fps() < 0);
    }

    @Test
    public void oneLogLineEveryFiveSeconds() {
        PocasoltaShownStats s = new PocasoltaShownStats();
        assertNull(s.takeLog(S));
        for (int i = 0; i < 300; i++) {
            s.onHanded();
        }
        assertNull(s.takeLog(4 * S));
        assertTrue(s.takeLog(6 * S).startsWith("handed=60.0/s seen=unknown"));
        assertNull(s.takeLog(7 * S));
    }

    @Test
    public void countsWhatArrivedAlsoWhenItIsNeverHandedOver() {
        PocasoltaShownStats s = new PocasoltaShownStats();
        s.flip(S);
        for (int i = 0; i < 120; i++) {
            s.onArrived();
            if (i % 10 != 0) {
                s.onHanded();
            }
        }
        s.flip(2 * S);
        assertEquals(120f, s.arrivedFps(), 0.01f);
        s.flip(3 * S);
        assertEquals(0f, s.arrivedFps(), 0.01f);
    }

    @Test
    public void twoFramesInOneRefreshAreOnePicture() {
        PocasoltaShownStats s = new PocasoltaShownStats();
        s.flip(S);
        s.takeLog(S);
        for (int i = 1; i <= 60; i++) {
            s.onSeen((S + i * 10_000_000L) / 1000, S + i * 10_000_000L + 20_000_000L);
            s.onSeen((S + i * 10_000_000L) / 1000 + 1, S + i * 10_000_000L + 20_000_100L);
        }
        s.flip(2 * S);
        assertEquals(60f, s.fps(), 0.01f);
        assertEquals("handed=0.0/s seen=12.0/s arrival->seen=20.0ms", s.takeLog(6 * S));
    }
}
