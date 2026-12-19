package com.limelight.utils;

import static org.junit.Assert.assertEquals;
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
