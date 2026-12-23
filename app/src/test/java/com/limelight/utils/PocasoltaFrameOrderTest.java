package com.limelight.utils;

import static org.junit.Assert.*;

import org.junit.Test;

public class PocasoltaFrameOrderTest {
    @Test
    public void neverGoesBack() {
        PocasoltaFrameOrder o = new PocasoltaFrameOrder();
        assertTrue(o.mayShow(1000));
        assertTrue(o.mayShow(3000));    // the newest, shown at once
        assertFalse(o.mayShow(2000));   // was still waiting
        assertFalse(o.mayShow(3000));
        assertTrue(o.mayShow(4000));
        assertEquals(2, o.takeTooOld());
        assertEquals(0, o.takeTooOld());
    }
}
