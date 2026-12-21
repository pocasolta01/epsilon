package com.limelight.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Build 7: Auto climbs only while the link carries the target (S26 mobile data, 2026-12-19). */
public class PocasoltaClimbGateTest {
    private static final int CEILING = 80000;

    /** Feeds the gate one second at rxKbps; returns the byte counter after it. */
    private static long second(PocasoltaClimbGate g, long bytes, long ms, int rxKbps) {
        long next = bytes + rxKbps * 1000L / 8;   // kbit/s * 1 s / 8 = bytes
        g.update((int) next, ms);
        return next;
    }

    /**
     * PocasoltaBitrate's raise rule, cut down to what the gate changes: every clean second counts, a raise needs 5 clean
     * seconds since the last change (3 when far below the ceiling) and, from build 7, a filled window.
     */
    private static final class Loop {
        final PocasoltaClimbGate g = new PocasoltaClimbGate();
        int target;
        long bytes, ms;
        int clean, sinceChange;

        Loop(int start) {
            target = start;
            g.update(0, 0);
        }

        void run(int seconds, java.util.function.IntUnaryOperator rxForTarget) {
            for (int i = 0; i < seconds; i++) {
                ms += 1000;
                bytes = second(g, bytes, ms, rxForTarget.applyAsInt(target));
                clean++;
                sinceChange++;
                g.noteClean(target);
                boolean far = target < CEILING * PocasoltaBitrate.FAR_BELOW;
                int need = far ? PocasoltaBitrate.CLEAN_SECONDS_TO_RAISE_FAR : PocasoltaFavour.LATENCY.cleanSeconds;
                if (clean >= need && sinceChange >= need && target < CEILING && g.filled(target)) {
                    double step = far ? PocasoltaBitrate.UP_STEP_FAR : PocasoltaFavour.LATENCY.stepUp;
                    target = Math.min(CEILING, Math.max(target + 500, (int) (target * step)));
                    clean = 0;
                    sinceChange = 0;
                }
            }
        }
    }

    @Test
    public void idleDesktopDoesNotClimb() {
        // S26 night: a still desktop sends 42-75 packets/s (~0.5 Mbps) whatever the target
        Loop l = new Loop(12880);
        l.run(300, t -> 550);
        assertEquals(12880, l.target);
        assertEquals("a still picture proves nothing", 0, l.g.proven);
        assertEquals("and teaches nothing for the next stream", 0, l.g.learnedValue(12880));
    }

    @Test
    public void motionClimbsToTheCeiling() {
        // Full motion: CBR fills the target, plus ~20 % FEC on the wire
        Loop l = new Loop(27500);
        l.run(90, t -> (int) (t * 1.2));
        assertEquals(CEILING, l.target);
        assertEquals(CEILING, l.g.proven);
    }

    @Test
    public void motionAfterIdleClimbsFromWhereItWas() {
        Loop l = new Loop(12880);
        l.run(120, t -> 550);
        assertEquals(12880, l.target);
        l.run(1, t -> (int) (t * 1.2));   // motion starts: the encoder sends the held target, no more
        assertEquals("no raise until the window is filled", 12880, l.target);
        l.run(1, t -> (int) (t * 1.2));
        assertEquals("then one step above the rate the link just carried", (int) (12880 * PocasoltaBitrate.UP_STEP_FAR), l.target);
        l.run(30, t -> (int) (t * 1.2));
        assertTrue("then it climbs in the usual steps", l.target > 20000);
    }

    @Test
    public void halfFilledPictureHolds() {
        // A light scene (scrolling a page): the encoder uses half the target; raising it would test nothing
        Loop l = new Loop(20000);
        l.run(120, t -> t / 2);
        assertEquals(20000, l.target);
    }

    @Test
    public void filledLinkThatCantCarryMoreStopsWhereTheRateStops() {
        // The link delivers at most 15 Mbps: the gate lets the target go up to 15 / 0.7, and the loss and RTT
        // rules (not modelled here) do the rest
        Loop l = new Loop(8000);
        l.run(200, t -> Math.min((int) (t * 1.2), 15000));
        assertTrue(l.target <= 15000 / PocasoltaClimbGate.FILL_TO_RAISE * PocasoltaBitrate.UP_STEP_FAR + 1);
        assertTrue(l.target >= 15000 / PocasoltaClimbGate.FILL_TO_RAISE / PocasoltaBitrate.UP_STEP_FAR);
    }

    @Test
    public void cutLowersWhatWasProven() {
        Loop l = new Loop(20000);
        l.run(10, t -> (int) (t * 1.2));
        assertTrue(l.g.proven >= 20000);
        l.g.onCut(14000);
        assertEquals(14000, l.g.proven);
        assertEquals(14000, l.g.learnedValue(20000));
        assertEquals(9000, l.g.learnedValue(9000));
    }

    @Test
    public void counterWrapsAround() {
        PocasoltaClimbGate g = new PocasoltaClimbGate();
        long start = 0xffffffffL - 500_000;   // 0.5 MB before the 32-bit counter wraps
        g.update((int) start, 1000);
        g.update((int) (start + 2_500_000), 2000);   // 2.5 MB in a second = 20000 kbps
        assertEquals(20000, g.rxKbps);
    }

    @Test
    public void counterRestartIsNotAHugeRate() {
        PocasoltaClimbGate g = new PocasoltaClimbGate();
        g.update(2_000_000_000, 1000);
        g.update(250_000, 2000);   // new stream: counter back near zero
        assertEquals(2000, g.rxKbps);
    }

    @Test
    public void windowMustBeFull() {
        PocasoltaClimbGate g = new PocasoltaClimbGate();
        g.update(0, 0);
        g.update(2_500_000, 1000);
        g.update(5_000_000, 2000);
        assertFalse(g.filled(10000));
        g.update(7_500_000, 3000);
        assertTrue(g.filled(10000));
        assertEquals(20000, g.rxAvg());
    }

    /** Build 8, S26 mobile data 2026-12-19: target 20000, rx 900 -> 5457 -> 8103 as the noise began, then RTT 657. */
    @Test
    public void hardChokeCutsUnderWhatTheLinkCarries() {
        PocasoltaClimbGate g = new PocasoltaClimbGate();
        long bytes = 0, ms = 0;
        g.update(0, 0);
        for (int rx : new int[] {900, 5457, 8103}) {
            ms += 1000;
            bytes = second(g, bytes, ms, rx);
        }
        int next = g.cutToRx(20000, 2000);
        assertEquals((int) (8103 * PocasoltaClimbGate.RX_CUT), next);   // 5266, not 14000 (x0.7 of the target)
        assertTrue(next < 8103 * 0.7);
    }

    @Test
    public void stillPictureSpikeKeepsTheUsualCut() {
        PocasoltaClimbGate g = new PocasoltaClimbGate();
        g.update(0, 0);
        second(g, 0, 1000, 600);   // a still desktop: 600 kbps says nothing about an 80 Mbps Wi-Fi
        assertEquals(-1, g.cutToRx(80000, 2000));
    }

    @Test
    public void cutToRxNeverGoesUnderTheFloor() {
        PocasoltaClimbGate g = new PocasoltaClimbGate();
        g.update(0, 0);
        second(g, 0, 1000, 2500);
        assertEquals(2000, g.cutToRx(4000, 2000));
    }

    @Test
    public void noRxYetKeepsTheUsualCut() {
        PocasoltaClimbGate g = new PocasoltaClimbGate();
        assertEquals(-1, g.cutToRx(20000, 2000));
    }
}
