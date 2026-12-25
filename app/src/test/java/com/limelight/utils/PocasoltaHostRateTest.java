package com.limelight.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Build 8: /bitrate in the same unit as the stream start. Apollo turns the client's start bitrate into the encoder's
 * after FEC, audio and overhead; /bitrate sets the encoder to the raw value.
 */
public class PocasoltaHostRateTest {
    private final PocasoltaHostRate stereo = PocasoltaHostRate.forChannels(2);

    @Test
    public void matchesApolloOnTestPhone() {
        // Real Apollo log, 2026-12-19: start 20000 -> "NvEnc: bitrate 14988"
        assertEquals(14988, stereo.toHost(20000));
        assertEquals(20000, stereo.toClient(14988));
    }

    @Test
    public void cutIsTheSameShareOnBothSides() {
        // Auto's 20000 -> 14000 (x0.7) was 14988 -> 14000 at the encoder (-7 %); now it is 14988 -> 10188
        int from = stereo.toHost(20000), to = stereo.toHost(14000);
        assertEquals(10188, to);
        assertTrue((double) to / from < 0.70);
    }

    @Test
    public void apolloStepByStep() {
        // 80000: /1.25 = 64000; audio min(512, 12800) = 512 -> 63488; overhead min(500, 6348) = 500 -> 62988
        assertEquals(62988, stereo.toHost(80000));
        // the floor: 2000 / 1.25 = 1600; audio capped at 1/5 (320) -> 1280; overhead capped at 1/10 (128) -> 1152
        assertEquals(1152, stereo.toHost(2000));
        assertTrue("Apollo's /bitrate takes 500 and up", stereo.toHost(PocasoltaBitrate.MIN_KBPS) >= 500);
        // 5.1 at normal quality: 96 x 6 = 576
        assertEquals(64000 - 576 - 500, PocasoltaHostRate.forChannels(6).toHost(80000));
    }

    @Test
    public void warpIsMultipliedAsAtTheStart() {
        // Real Apollo log, 60000 at 120 fps: Warp starts at 94988 and Warp 2 at 190988; both fell to 46988 after ~5 s
        assertEquals(46988, stereo.toHost(60000));
        assertEquals(94988, PocasoltaHostRate.forChannels(2).warp(2, 120).toHost(60000));
        assertEquals(190988, PocasoltaHostRate.forChannels(2).warp(4, 120).toHost(60000));
        assertEquals("no Warp", 46988, PocasoltaHostRate.forChannels(2).warp(0, 120).toHost(60000));
        for (int factor : new int[] {2, 4}) {
            PocasoltaHostRate w = PocasoltaHostRate.forChannels(2).warp(factor, 120);
            for (int k = 500; k <= 150000; k += 77) {
                assertEquals(w.toHost(k), w.toHost(w.toClient(w.toHost(k))));
                assertTrue(Math.abs(w.toClient(w.toHost(k)) - k) <= 1);
            }
        }
    }

    @Test
    public void warpFactorStaysWhileThePcSendsTheNormalRate() {
        PocasoltaHostRate w = PocasoltaHostRate.forChannels(2).warp(2, 120);
        // 120 fps, a late tick, and a queue let go after a stall: never three seconds over
        int[][] seconds = {{120, 1000}, {126, 1000}, {240, 2000}, {0, 1000}, {240, 1000}, {190, 1000}, {120, 1000}, {200, 1000}, {60, 1000}};
        for (int[] s : seconds) {
            assertFalse(w.update(s[0], s[1]));
        }
        assertEquals(94988, w.toHost(60000));
    }

    @Test
    public void warpFactorGoesWhenThePcSendsTheExtraFrames() {
        // Apollo with "limit framerate" off: 240 fps arrive and the start bitrate wasn't multiplied
        PocasoltaHostRate w = PocasoltaHostRate.forChannels(2).warp(2, 120);
        assertFalse(w.update(240, 1000));
        assertFalse(w.update(238, 1000));
        assertTrue(w.update(241, 1000));
        assertEquals(46988, w.toHost(60000));
        assertFalse("said once", w.update(240, 1000));
        // Without Warp a fast stream changes nothing
        for (int i = 0; i < 5; i++) {
            assertFalse(stereo.update(500, 1000));
        }
    }

    @Test
    public void inverseIsExactAndMonotonic() {
        int last = -1;
        for (int k = 500; k <= 150000; k += 7) {
            int h = stereo.toHost(k);
            assertTrue(h >= last);
            last = h;
            int back = stereo.toClient(h);
            assertTrue(back <= k);
            assertEquals(h, stereo.toHost(back));
        }
    }
}
