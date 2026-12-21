package com.limelight.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

/** Epsilon (pocasolta): the FEC early-warning rule that Auto uses before frames drop, relative to each stream's baseline. */
public class PocasoltaFecSignalTest {
    private PocasoltaFecSignal fec;
    private long video, rec, fail;

    @Before
    public void setUp() {
        fec = new PocasoltaFecSignal();
        video = 5000;
        rec = 10;
        fail = 0;
        assertEquals("first reading only takes the totals", PocasoltaFecSignal.NONE, fec.update(video, rec, fail));
        assertEquals(0, fec.cut(10000), 0);
    }

    /** One second with this many data packets, rebuilt packets and unrecoverable blocks. */
    private int second(int packets, int rebuilt, int failedBlocks) {
        video += packets;
        rec += rebuilt;
        fail += failedBlocks;
        return fec.update(video, rec, fail);
    }

    private void clean(int seconds, int packets) {
        for (int i = 0; i < seconds; i++) {
            assertEquals(PocasoltaFecSignal.NONE, second(packets, 0, 0));
        }
    }

    @Test
    public void cleanLinkLetsAutoClimb() {
        assertEquals(PocasoltaFecSignal.NONE, second(4000, 0, 0));
        assertFalse(fec.blocksRaise());
        assertEquals(PocasoltaFecSignal.NONE, second(4000, 20, 0));   // 0.5 %: background noise, still clean
        assertFalse(fec.blocksRaise());
        assertEquals(0, fec.cut(60000), 0);
    }

    @Test
    public void smallRiseHoldsButNeverCuts() {
        clean(3, 4000);
        for (int i = 0; i < 5; i++) {
            assertEquals(PocasoltaFecSignal.DIRTY, second(4000, 60, 0));   // 1.5 % over a 0 % baseline
            assertTrue("no raise while the link loses more than usual", fec.blocksRaise());
            assertEquals(0, fec.cut(60000), 0);
        }
    }

    @Test
    public void heavyRiseCutsAtOnce() {
        clean(1, 4000);
        assertEquals(PocasoltaFecSignal.HEAVY, second(4000, 280, 0));   // 7 % over 0 %
        assertEquals("not within 1 s of the last change", 0, fec.cut(500), 0);
        assertEquals(PocasoltaBitrate.F_MODERATE, fec.cut(1000), 0);
        assertTrue(fec.describe(), fec.describe().startsWith("fec 7.0% (280/4000) base 0.0%"));
    }

    @Test
    public void lastingRiseCutsLightlyAfterTwoSeconds() {
        clean(1, 4000);
        assertEquals(PocasoltaFecSignal.WARN, second(4000, 120, 0));   // 3 %
        assertEquals("one second is not enough", 0, fec.cut(60000), 0);
        assertEquals(PocasoltaFecSignal.WARN, second(4000, 120, 0));
        assertEquals("not within 2 s of the last change", 0, fec.cut(1500), 0);
        assertEquals(PocasoltaBitrate.F_LIGHT, fec.cut(2000), 0);

        fec.resetRun();   // Auto cut: the next warning counts from zero
        assertEquals(PocasoltaFecSignal.WARN, second(4000, 120, 0));
        assertEquals(0, fec.cut(60000), 0);
    }

    @Test
    public void aQuietSecondBreaksTheRun() {
        clean(1, 4000);
        second(4000, 120, 0);
        second(4000, 0, 0);
        second(4000, 120, 0);
        assertEquals(0, fec.cut(60000), 0);
    }

    @Test
    public void unrecoverableBlockWarnsEvenOnAStillDesktop() {
        assertEquals(PocasoltaFecSignal.WARN, second(40, 0, 1));
        assertTrue(fec.blocksRaise());
        assertEquals(PocasoltaFecSignal.WARN, second(40, 0, 1));
        assertEquals(PocasoltaBitrate.F_LIGHT, fec.cut(2000), 0);
    }

    @Test
    public void fewPacketsSayNothing() {
        // A still desktop sends few packets: 10 of 60 would read as 17 % from a handful of packets
        assertEquals(PocasoltaFecSignal.NONE, second(60, 10, 0));
        assertEquals(0, fec.cut(60000), 0);
    }

    @Test
    public void lossCreepingUpIsCaughtBeforeFramesDrop() {
        // Apollo sends ~20 % parity: frames only drop once loss passes that. Auto must act well before.
        clean(1, 4000);
        int[] permille = {5, 15, 25, 25};
        double cutAt = -1;
        for (int i = 0; i < permille.length; i++) {
            second(4000, 4 * permille[i], 0);
            if (fec.cut(5000) > 0) {
                cutAt = i;
                break;
            }
        }
        assertEquals("cuts on the second second at 2.5 %", 3, cutAt, 0);
    }

    @Test
    public void newStreamCountersStartAgain() {
        clean(1, 4000);
        assertEquals(PocasoltaFecSignal.HEAVY, second(4000, 400, 0));
        assertEquals(PocasoltaFecSignal.NONE, fec.update(100, 0, 0));   // smaller totals: start over, no fake reading
        assertEquals(0, fec.cut(60000), 0);
        assertEquals("the baseline starts over too (maybe another network)", 0, fec.base, 0);
        video = 100;
        rec = 0;
        fail = 0;
        clean(1, 4000);
        assertEquals(PocasoltaFecSignal.HEAVY, second(4000, 300, 0));
    }

    @Test
    public void countersAreUnsigned32Bit() {
        // MoonBridge hands the uint32 totals over as Java ints: past 2^31 they arrive negative
        PocasoltaFecSignal f = new PocasoltaFecSignal();
        f.update((int) 0x80000010L, 0, 0);
        assertEquals(PocasoltaFecSignal.NONE, f.update((int) (0x80000010L + 1000), 0, 0));
        assertEquals(PocasoltaFecSignal.HEAVY, f.update((int) (0x80000010L + 2000), 70, 0));
        assertEquals(1000, f.dVideo);
    }

    // ---- Build 6: relative to the stream's own baseline (a Galaxy S26 test phone on mobile data, 2026-12-19) ----

    /** A game over mobile data: ~1700 packets/s, 6.2-8.5 % rebuilt every second whatever the bitrate, lost=0. */
    @Test
    public void steadyMobileLossNeitherCutsNorHolds() {
        int[] rebuilt = {119, 105, 145, 114, 128, 105, 136, 119};   // 7.0 6.2 8.5 6.7 7.5 6.2 8.0 7.0 %
        for (int s = 0; s < 120; s++) {
            assertEquals("second " + s, PocasoltaFecSignal.NONE, second(1700, rebuilt[s % rebuilt.length], 0));
            assertFalse("raises allowed, second " + s, fec.blocksRaise());
            assertEquals("no cut, second " + s, 0, fec.cut(60000), 0);
        }
        assertTrue("baseline " + fec.base, fec.base > 6 && fec.base < 8);
    }

    @Test
    public void steadyMobileLossThenARealRiseCuts() {
        for (int s = 0; s < 30; s++) {
            assertEquals(PocasoltaFecSignal.NONE, second(1700, 119, 0));   // 7 %
        }
        assertEquals(7.0, fec.base, 0.2);
        assertEquals(PocasoltaFecSignal.HEAVY, second(1700, 255, 0));    // 15 %
        assertEquals(PocasoltaBitrate.F_MODERATE, fec.cut(1000), 0);
    }

    @Test
    public void zeroBaselineRisingToThreePercentWarns() {
        clean(10, 1700);
        assertEquals(PocasoltaFecSignal.WARN, second(1700, 51, 0));   // 3 %
        assertTrue(fec.blocksRaise());
        assertEquals(PocasoltaFecSignal.WARN, second(1700, 51, 0));
        assertEquals(PocasoltaBitrate.F_LIGHT, fec.cut(2000), 0);
    }

    @Test
    public void aCutThatDoesNotHelpIsTheLinksOwnLoss() {
        for (int s = 0; s < 10; s++) {
            second(1700, 119, 0);   // 7 %
        }
        assertEquals(PocasoltaFecSignal.HEAVY, second(1700, 255, 0));   // 15 %: cut
        fec.onFecCut();
        second(1600, 240, 0);   // still 15 % at the lower bitrate
        assertEquals("no second FEC cut while the first is judged", 0, fec.cut(60000), 0);
        assertEquals(PocasoltaFecSignal.NONE, second(1600, 240, 0));
        assertEquals("radio: the new level is the baseline", 15.0, fec.base, 0.01);
        assertEquals(1, fec.accepted);
        for (int s = 0; s < 20; s++) {
            assertEquals(PocasoltaFecSignal.NONE, second(1600, 240, 0));
            assertFalse(fec.blocksRaise());
            assertEquals(0, fec.cut(60000), 0);
        }
    }

    @Test
    public void aCutThatHelpsWasCongestionAndTheNextRiseCutsAgain() {
        for (int s = 0; s < 10; s++) {
            second(1700, 119, 0);   // 7 %
        }
        assertEquals(PocasoltaFecSignal.HEAVY, second(1700, 255, 0));
        fec.onFecCut();
        second(1600, 112, 0);   // back to 7 % at the lower bitrate: it was load
        second(1600, 112, 0);
        assertEquals(0, fec.accepted);
        assertEquals(7.0, fec.base, 0.2);
        assertEquals(PocasoltaFecSignal.HEAVY, second(1700, 255, 0));
        assertEquals(PocasoltaBitrate.F_MODERATE, fec.cut(1000), 0);
    }

    @Test
    public void unrecoverableBlockStillCutsWhileACutIsJudged() {
        clean(5, 1700);
        assertEquals(PocasoltaFecSignal.HEAVY, second(1700, 170, 0));   // 10 %
        fec.onFecCut();
        assertEquals(PocasoltaFecSignal.WARN, second(1700, 0, 1));
        assertEquals(PocasoltaFecSignal.WARN, second(1700, 0, 1));
        assertEquals(PocasoltaBitrate.F_LIGHT, fec.cut(2000), 0);
    }

    /** Galaxy S26 test phone, mobile data, still desktop, build 5 (2026-12-19): packets and rebuilt packets per second. */
    private static final int[] S26_MOBILE = {
            0, 0, 79, 4, 43, 4, 40, 7, 39, 3, 75, 8, 49, 7, 40, 2, 83, 2, 53, 2, 35, 3, 39, 2,
            60, 4, 38, 7, 36, 2, 49, 3, 36, 1, 37, 1, 51, 2, 38, 5, 36, 2, 48, 5, 37, 3, 39, 4,
            49, 3, 39, 3, 38, 2, 51, 7, 37, 4, 39, 3, 48, 3, 37, 2, 36, 1, 53, 4, 38, 1, 39, 4,
            49, 3, 34, 2, 45, 5, 52, 3, 39, 3, 42, 4, 51, 6, 38, 1, 38, 0, 54, 6, 38, 1, 41, 2,
            52, 0, 33, 1, 51, 1, 54, 12, 43, 5, 48, 4, 61, 2, 36, 0, 44, 2, 64, 9, 40, 0, 41, 2,
            66, 2, 34, 5, 46, 4, 63, 7, 35, 0, 39, 1, 64, 6, 37, 2, 41, 2, 64, 5, 35, 3, 42, 2,
            65, 3, 34, 1, 40, 1, 63, 2, 41, 3, 42, 3, 61, 4, 38, 3, 42, 2, 62, 6, 37, 3, 38, 5,
            61, 1, 67, 4, 73, 6, 86, 8, 73, 2, 69, 3, 85, 6, 62, 2, 70, 7, 92, 5, 68, 5, 78, 4,
            81, 7, 67, 1, 71, 5, 78, 6, 71, 5, 77, 3, 84, 5, 68, 5, 78, 4, 78, 6, 72, 7, 66, 7,
            74, 2, 68, 5, 76, 4, 83, 3, 66, 4, 74, 4, 91, 5, 65, 3
    };

    @Test
    public void mobileLogLearnsItsBaselineAndNeverCuts() {
        for (int i = 0; i + 1 < S26_MOBILE.length; i += 2) {
            second(S26_MOBILE[i], S26_MOBILE[i + 1], 0);
            assertEquals("second " + i / 2, 0, fec.cut(60000), 0);
        }
        assertTrue("baseline " + fec.base, fec.base > 5 && fec.base < 8.5);
    }

    /** Build 13, S26 mobile data 2026-12-21: ~18 packets rebuilt a second at any bitrate; after a cut only the share grows. */
    @Test
    public void sameRepairsOverFewerPacketsIsNotWorse() {
        for (int s = 0; s < 20; s++) {
            second(1230, 18 + s % 5, 0);
        }
        for (int s = 0; s < 10; s++) {
            assertEquals("second " + s, PocasoltaFecSignal.NONE, second(350, 17 + s % 6, 0));   // 5-6 % over a base of 1.6 %
            assertEquals(0, fec.cut(60000), 0);
        }
        assertEquals("far more packets rebuilt still counts", PocasoltaFecSignal.HEAVY, second(350, 60, 0));
    }
}
