package com.limelight.utils;

import static org.junit.Assert.*;

import org.junit.Test;

public class PocasoltaSmoothingTest {
    private static final long MS = 1_000_000L, START = 77_000_000_000L;

    /** 60 fps, frame i captured at i*16.67 ms, ready travelMs later. */
    private static long due(PocasoltaSmoothing s, int i, double travelMs, long rtp0) {
        long capture = i * 1_000_000_000L / 60, ready = START + capture + (long) (travelMs * MS);
        s.onArrived(ready / 1000, (rtp0 + i * 1500L) & 0xFFFFFFFFL);
        return s.onDecoded(ready / 1000, ready) - START - capture;
    }

    @Test
    public void lateFramesGetTheSameMomentAsTheOthers() {
        PocasoltaSmoothing s = new PocasoltaSmoothing(30);
        for (int i = 0; i < 100; i++) {
            double travel = 10 + (i % 5 == 0 ? 25 : i % 5);
            long d = due(s, i, travel, 0xFFFFFF00L);   // the PC's 32 bit clock wraps on the way
            if (i > 1) {
                assertEquals(11 + 30, d / 1e6, 1.01);
            }
        }
    }

    @Test
    public void theBestOfTheLastTenSecondsCounts() {
        PocasoltaSmoothing s = new PocasoltaSmoothing(20);
        assertEquals(25, due(s, 0, 5, 0) / 1e6, 0.01);
        assertEquals(25, due(s, 60 * 5, 12, 0) / 1e6, 0.01);
        for (int i = 60 * 6; i < 60 * 30; i += 30) {
            due(s, i, 12, 0);
        }
        assertEquals(32, due(s, 60 * 30, 14, 0) / 1e6, 0.01);   // the way got longer for good
    }

    @Test
    public void aPcWithoutTimesOrAnUnknownFrameWaitsNoLonger() {
        PocasoltaSmoothing s = new PocasoltaSmoothing(20);
        assertEquals(START, s.onDecoded(5, START));
        s.onArrived(1, 0);
        s.onArrived(2, 0);
        assertEquals(START + 20 * MS, s.onDecoded(2, START));
        s.onArrived(3, 0);
        assertEquals(START + 90 * MS + 20 * MS, s.onDecoded(3, START + 90 * MS));   // each frame on its own
    }

    @Test
    public void picksTheFrameForTheRefresh() {
        long p = 10;
        assertEquals(-1, PocasoltaSmoothing.pick(new long[]{}, 0, 100, p, true));
        assertEquals(-1, PocasoltaSmoothing.pick(new long[]{101, 120}, 2, 100, p, false));
        assertEquals(1, PocasoltaSmoothing.pick(new long[]{80, 99, 120}, 3, 100, p, false));
        // As many frames as refreshes: one each, whatever side of the refresh they fall on
        assertEquals(0, PocasoltaSmoothing.pick(new long[]{104, 114}, 2, 100, p, true));
        assertEquals(-1, PocasoltaSmoothing.pick(new long[]{106}, 1, 100, p, true));
        assertEquals(0, PocasoltaSmoothing.pick(new long[]{89, 99}, 2, 100, p, true));
        assertEquals(1, PocasoltaSmoothing.pick(new long[]{80, 90}, 2, 100, p, true));
    }

    @Test
    public void holdsOnlyWhatTheDecoderCanSpare() {
        assertEquals(3, new PocasoltaSmoothing(15).maxHeld(60));
        assertEquals(5, new PocasoltaSmoothing(30).maxHeld(90));
        assertEquals(8, new PocasoltaSmoothing(50).maxHeld(120));
    }
}
