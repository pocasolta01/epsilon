package com.limelight.utils;

import static org.junit.Assert.*;

import org.junit.Test;

public class PocasoltaFavourTest {
    private static final PocasoltaFavour L = PocasoltaFavour.LATENCY, B = PocasoltaFavour.BALANCED, Q = PocasoltaFavour.QUALITY;

    /** The default is builds 3-12, number for number. */
    @Test
    public void latencyIsTheOldBehaviour() {
        assertEquals(20, L.rttRiseMs);
        assertEquals(2, L.rttSeconds);
        assertEquals(100, L.rttSpikeMs);
        assertEquals(PocasoltaBitrate.F_MODERATE, L.cutModerate, 0);
        assertEquals(PocasoltaBitrate.F_LIGHT, L.cutLight, 0);
        assertEquals(0.5, L.lossLight, 0);
        assertEquals(2.0, L.lossModerate, 0);
        assertEquals(5, L.cleanSeconds);
        assertEquals(1.08, L.stepUp, 0);
        assertEquals(0.95, L.troubleCap, 0);
        assertEquals(60000, L.troubleMemoryMs);
        assertTrue(L.cutOnRepairs);
        for (int floor = 1; floor < 200; floor++) {
            for (int rtt = 1; rtt < 700; rtt++) {
                assertEquals(rtt - floor >= 20 && rtt - floor >= floor / 2, L.delayHigh(rtt, floor));
                assertEquals(rtt - floor >= 100 && rtt - floor >= 2 * floor, L.delaySpike(rtt, floor));
            }
        }
    }

    @Test
    public void eachStopLeansFurther() {
        PocasoltaFavour[] f = PocasoltaFavour.values();
        for (int i = 1; i < f.length; i++) {
            PocasoltaFavour a = f[i - 1], b = f[i];
            assertTrue(b.rttRiseMs > a.rttRiseMs && b.rttSpikeMs > a.rttSpikeMs && b.rttSeconds > a.rttSeconds);
            assertTrue(b.cutModerate > a.cutModerate && b.cutLight > a.cutLight && b.cutLight < 1);
            assertTrue(b.lossLight > a.lossLight && b.lossModerate > a.lossModerate && b.lossModerate < PocasoltaBitrate.SEVERE_LOSS);
            assertTrue(b.cleanSeconds < a.cleanSeconds && b.stepUp > a.stepUp && b.troubleCap > a.troubleCap);
            assertTrue(b.acceptedDelay(30) > a.acceptedDelay(30));
        }
    }

    @Test
    public void unknownDelayIsNeverHigh() {
        for (PocasoltaFavour f : PocasoltaFavour.values()) {
            assertFalse(f.delayHigh(-1, 30) || f.delayHigh(500, -1) || f.delaySpike(-1, 30) || f.delaySpike(500, -1));
        }
    }

    @Test
    public void keys() {
        assertEquals(L, PocasoltaFavour.of(null));
        assertEquals(L, PocasoltaFavour.of("?"));
        assertEquals(Q, PocasoltaFavour.of("quality"));
    }

    @Test
    public void estimates() {
        assertNull(L.estimate(0, 0, 30));
        assertNull(L.estimate(20000, 0, 0));
        assertEquals("50 Mbps / 23 ms", L.estimate(50000, 0, 3));         // the most it accepts, not the delay now
        assertEquals("50 Mbps / 73 ms", Q.estimate(50000, 0, 3));
        assertEquals("17–19 Mbps / 50 ms", L.estimate(20000, 20000, 30));
        assertEquals("18–20 Mbps / 70 ms", B.estimate(20000, 20000, 30));
        assertEquals("18–20 Mbps / 100 ms", Q.estimate(20000, 20000, 30));
        assertEquals("2 Mbps / 50 ms", L.estimate(2000, 2000, 30));
    }

    @Test
    public void estimateFollowsWhatTheLinkCarriesNow() {
        assertEquals("14 Mbps / 22 ms", L.estimate(10000, 0, 2, 14374));               // past the last stream
        assertEquals("10 Mbps / 22 ms", L.estimate(10000, 0, 2, 0));                   // nothing seen yet
        assertEquals("25 Mbps / 50 ms", L.estimate(20000, 20000, 30, 25000));         // past the old trouble point
        assertEquals("17–19 Mbps / 50 ms", L.estimate(20000, 20000, 30, 17000));      // still under it
    }
}
