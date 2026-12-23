package com.limelight.utils;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.TreeMap;

public class PocasoltaVsyncTargetTest {
    private static final long MS = 1_000_000L, P = 16_666_667L;

    /** A 60 Hz screen: the refresh at presentNs has its deadline 10 ms earlier. */
    private static PocasoltaVsyncTarget at(long present) {
        PocasoltaVsyncTarget t = new PocasoltaVsyncTarget();
        t.onVsync(present, present - 10 * MS, present + P, P, present - 15 * MS);
        return t;
    }

    @Test
    public void nothingKnownOrTooOldGoesTheUsualWay() {
        assertEquals(-1, new PocasoltaVsyncTarget().pick(5 * MS));
        assertEquals(-1, at(1000 * MS).pick(1100 * MS));
    }

    @Test
    public void aimsAQuarterBeforeTheEarliestRefresh() {
        assertEquals(1000 * MS - P / 4, at(1000 * MS).pick(986 * MS));
    }

    @Test
    public void aMissedDeadlineMovesToTheNextRefresh() {
        assertEquals(1000 * MS + P - P / 4, at(1000 * MS).pick(989 * MS));   // 1 ms before the deadline: too late
    }

    @Test
    public void twoFramesTogetherGetTwoRefreshes() {
        PocasoltaVsyncTarget t = at(1000 * MS);
        long a = t.pick(986 * MS), b = t.pick(986 * MS + 100_000);
        assertEquals(P, b - a);
        assertTrue(t.takeStats().startsWith("deferred=1 "));
    }

    @Test
    public void resetForgetsTheLastRefresh() {
        PocasoltaVsyncTarget t = at(1000 * MS);
        long a = t.pick(986 * MS);
        t.reset();
        assertEquals(a, t.pick(986 * MS));
    }

    @Test
    public void badPeriodUsesTheFallback() {
        PocasoltaVsyncTarget t = new PocasoltaVsyncTarget();
        t.onVsync(1000 * MS, 990 * MS, 0, 8_333_333L, 985 * MS);
        assertEquals(120f, t.refreshHz(), 0.1f);
        t.onVsync(1000 * MS, 990 * MS, 0, 0, 985 * MS);
        assertEquals(-1, t.pick(986 * MS));
    }

    /** 60 fps with uneven arrival (up to 12 ms late) on a 60 Hz screen: how many refreshes show something new. */
    private static int refreshesWithAFrame(boolean targeted, int frames) {
        java.util.Random r = new java.util.Random(7);
        PocasoltaVsyncTarget t = new PocasoltaVsyncTarget();
        TreeMap<Long, Integer> shown = new TreeMap<>();
        for (int i = 0; i < frames; i++) {
            long now = 1000 * MS + i * P + (long) (r.nextDouble() * 12 * MS);
            long vsync = now / P;                              // the vsync that ran last
            long present = (vsync + 2) * P;                    // the system shows two refreshes on
            t.onVsync(present, present - 10 * MS, present + P, P, vsync * P);
            long when = targeted ? t.pick(now) : now;
            // shown at the first refresh after its time whose deadline it made
            long n = Math.max((when + P - 1) / P, (now + 10 * MS + P - 1) / P);
            shown.put(n, i);
        }
        return shown.size();
    }

    @Test
    public void unevenFramesAreNotDropped() {
        int usual = refreshesWithAFrame(false, 600), targeted = refreshesWithAFrame(true, 600);
        assertTrue("usual " + usual + " targeted " + targeted, targeted >= 580 && targeted > usual + 60);
    }

    @Test
    public void winsTheDelayBack() {
        PocasoltaVsyncTarget t = new PocasoltaVsyncTarget();
        long late = 0;
        for (int i = 0; i < 200; i++) {
            long present = 1000 * MS + i * P;
            t.onVsync(present, present - 10 * MS, present + P, P, present - 15 * MS);
            if (i == 5) {
                t.pick(present - 14 * MS);   // one frame too many: everything after it is a refresh behind
            }
            late = t.pick(present - 14 * MS + 1000) - (present - P / 4);
        }
        assertEquals(0, late);
    }

    @Test
    public void screenThatWakesUpAt60HzIsUsedOnceItIsAt120() {
        PocasoltaVsyncTarget t = new PocasoltaVsyncTarget();
        assertFalse("nothing known yet", t.tooSlowFor(120));
        t.onVsync(1_000_000_000L, 995_000_000L, 1_016_666_667L, 16_666_667L, 990_000_000L);
        assertTrue(t.tooSlowFor(120));
        assertFalse(t.tooSlowFor(60));
        t.onVsync(1_100_000_000L, 1_095_000_000L, 1_108_333_333L, 8_333_333L, 1_090_000_000L);
        assertFalse(t.tooSlowFor(120));
    }

    @Test
    public void moreFramesThanRefreshesDoNotFit() {
        assertTrue(PocasoltaVsyncTarget.fits(60, 59.94f));
        assertTrue(PocasoltaVsyncTarget.fits(60, 120f));
        assertFalse(PocasoltaVsyncTarget.fits(120, 60f));
        assertFalse(PocasoltaVsyncTarget.fits(0, 60f));
    }
}
