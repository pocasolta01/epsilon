package com.limelight.utils;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.Random;

public class PocasoltaFrameSlotsTest {
    private static final long START = 5_000_000_000L;

    /**
     * Plays a stream for 20 s as the renderer does it; the system draws the last frame released, a bit after each refresh
     * signal. Returns: frames seen per second, released frames that nobody saw, typical wait (ms) decoded -> drawn.
     */
    private static double[] play(double hz, double fps, double phaseMs, double jitterMs) {
        PocasoltaFrameSlots s = new PocasoltaFrameSlots();
        Random r = new Random(1);
        long p = (long) (1e9 / hz), f = (long) (1e9 / fps);
        ArrayDeque<Long> q = new ArrayDeque<>();
        long nextRefresh = START, nextFrame = START + (long) (phaseMs * 1e6), end = START + 20_000_000_000L, k = 0;
        long pending = -1, drawAt = START + p / 15;
        int seen = 0, replaced = 0;
        java.util.List<Long> waits = new java.util.ArrayList<>();
        while (Math.min(nextRefresh, nextFrame) < end) {
            boolean refresh = nextRefresh <= nextFrame;
            long now = Math.min(nextRefresh, nextFrame);
            while (drawAt < now) {
                if (pending >= 0) {
                    seen++;
                    waits.add(drawAt - pending);
                    pending = -1;
                }
                drawAt += p;
            }
            if (refresh) {
                s.onRefresh(now, p, q.size());
                nextRefresh += p;
            } else {
                q.add(now);
                k++;
                nextFrame = Math.max(now + 1, START + (long) (phaseMs * 1e6) + k * f + (long) (r.nextDouble() * jitterMs * 1e6));
                if (s.catchUp()) {
                    while (q.size() > 1) q.poll();
                    if (pending >= 0) replaced++;
                    pending = q.poll();
                    s.onShown(now);
                    continue;
                }
                while (q.size() > 2) q.poll();
            }
            if (!q.isEmpty() && s.isFree(now)) {
                if (pending >= 0) replaced++;
                pending = q.poll();
                s.onShown(now);
            }
        }
        java.util.Collections.sort(waits);
        return new double[]{seen / 20.0, replaced, waits.get(waits.size() / 2) / 1e6};
    }

    @Test
    public void everyFrameIsSeenAtOnce() {
        for (double hz : new double[]{60, 90, 120}) {
            for (double phase : new double[]{3, 6, 9}) {
                double[] r = play(hz, 60, phase, 0);
                assertEquals(60, r[0], 0.2);
                assertEquals(0, r[1], 0);
                assertTrue(hz + " Hz waits " + r[2], r[2] < 1000 / hz + 1);
            }
        }
    }

    @Test
    public void jitterCostsFewFrames() {
        assertEquals(60, play(90, 60, 3, 6)[0], 0.5);
        assertEquals(60, play(60, 60, 8, 4)[0], 0.5);
        double[] r = play(90, 90, 6, 5);   // across the refresh signal, the worst place
        assertTrue("seen " + r[0], r[0] > 85);
    }

    @Test
    public void moreFramesThanRefreshesFillEveryRefresh() {
        assertEquals(60, play(60, 120, 3, 0)[0], 0.5);
    }

    @Test
    public void aStandingDelayIsGivenUp() {
        PocasoltaFrameSlots s = new PocasoltaFrameSlots();
        long p = 11_111_111L;
        for (int i = 0; i < 30; i++) {
            assertFalse(s.catchUp());
            s.onRefresh(START + i * p, p, 1);
        }
        assertTrue(s.catchUp());
        assertFalse(s.catchUp());
        s.onRefresh(START + 31 * p, p, 0);
        assertFalse(s.catchUp());
    }

    @Test
    public void worksWithoutARefreshSignal() {
        PocasoltaFrameSlots s = new PocasoltaFrameSlots();
        s.onRefresh(START, 16_666_667L, 0);
        assertTrue(s.isFree(START + 1_000_000));
        s.onShown(START + 1_000_000);
        assertFalse(s.isFree(START + 10_000_000));
        assertTrue(s.isFree(START + 30_000_000));
    }
}
