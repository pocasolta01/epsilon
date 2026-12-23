package com.limelight.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PocasoltaAutoAimTest {
    private final PocasoltaAutoAim auto = new PocasoltaAutoAim();

    private int seconds(int n, float arrived, float seen) {
        int changes = 0;
        for (int i = 0; i < n; i++) {
            changes += auto.onSecond(arrived, seen, 120) ? 1 : 0;
        }
        return changes;
    }

    @Test
    public void aimsWhenManyFramesAreNeverSeenAndKeepsItWhenThatHelps() {
        assertTrue(seconds(6, 120, 102) == 1 && auto.isAiming());    // Tab S10: 15 of 100
        assertTrue(seconds(60, 120, 113) == 0 && auto.isAiming());   // aimed: 6 of 100
    }

    @Test
    public void staysAsItWasWhenAlmostEveryFrameIsSeen() {
        assertTrue(seconds(120, 120, 118) == 0);                     // Galaxy S26
        assertFalse(auto.isAiming());
    }

    @Test
    public void keepsItInTheStreamsWhereItOnceGaveUp() {
        assertTrue(seconds(6, 120, 101) == 1);                       // Tab S10, 20 streams: 16 of 100 unseen
        assertTrue(seconds(60, 120, 108.4f) == 0 && auto.isAiming()); // aimed: 10 of 100
    }

    @Test
    public void aFewLostToTheWifiAreNoReasonToAim() {
        assertTrue(seconds(120, 120, 112) == 0);                     // Galaxy S26, an average stream
        assertFalse(auto.isAiming());
    }

    @Test
    public void goesBackForGoodWhenAimingDoesNotHelp() {
        seconds(6, 120, 102);
        assertTrue(seconds(12, 120, 103) == 1);
        assertFalse(auto.isAiming());
        assertTrue(seconds(60, 120, 90) == 0);
        assertFalse(auto.isAiming());
    }

    @Test
    public void stillPicturesAndUnknownFiguresSayNothing() {
        assertTrue(seconds(60, 40, 20) == 0);
        assertTrue(seconds(60, 120, -1) == 0);
        assertFalse(auto.isAiming());
        assertTrue(seconds(5, 120, 100) == 0 && seconds(30, 30, 10) == 0 && seconds(1, 120, 100) == 1);
    }

    @Test
    public void aBadSpellLaterInTheStreamCountsToo() {
        seconds(60, 120, 119);
        assertTrue(seconds(6, 120, 100) == 1);
        assertTrue(auto.isAiming());
    }
}
