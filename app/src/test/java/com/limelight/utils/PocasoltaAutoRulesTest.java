package com.limelight.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Build 13: Auto's rules on a recorded stream and on simulated links. */
public class PocasoltaAutoRulesTest {
    /** S26, mobile data over Tailscale, 120 fps (2026-12-21): frames, lost, rtt, rebuilt, packets, failed, rx, target. */
    private static final int[][] S26_CELL = {
            {90, 0, 50, 0, 0, 0, 0, 10000}, {115, 0, 100, 27, 690, 0, 8832, 10000}, {122, 0, 84, 23, 758, 0, 9600, 10000}, {116, 0, 85, 17, 732, 0, 9216, 10000},
            {127, 0, 51, 22, 769, 0, 9840, 10000}, {120, 0, 56, 21, 733, 0, 9360, 10000}, {121, 0, 55, 22, 736, 0, 9369, 10000}, {119, 0, 63, 22, 851, 0, 10473, 11500},
            {120, 0, 65, 27, 849, 0, 10443, 11500}, {120, 0, 56, 24, 853, 0, 10492, 11500}, {120, 0, 52, 28, 1053, 0, 12345, 13224}, {121, 0, 54, 21, 1050, 0, 12448, 13224},
            {116, 0, 67, 30, 1024, 0, 12057, 13224}, {123, 0, 59, 13, 1248, 0, 14899, 15207}, {118, 0, 58, 24, 1191, 0, 14342, 15207}, {123, 0, 57, 26, 1262, 0, 15172, 15207},
            {120, 0, 57, 26, 1228, 0, 14678, 15207}, {118, 0, 60, 27, 1218, 0, 14428, 15207}, {122, 0, 58, 24, 1263, 0, 15062, 16423}, {119, 0, 59, 21, 1228, 0, 14505, 16423},
            {120, 0, 311, 27, 1277, 0, 15143, 16423}, {121, 0, 441, 22, 1026, 0, 12662, 9842}, {119, 0, 475, 22, 638, 0, 8372, 6889}, {121, 0, 350, 17, 657, 0, 8659, 4822},
            {120, 0, 504, 17, 690, 0, 8919, 4822}, {120, 0, 66, 17, 354, 0, 5702, 3375}, {120, 0, 70, 21, 312, 0, 5299, 3375}, {119, 0, 53, 20, 372, 0, 5821, 3375},
            {121, 0, 58, 18, 452, 0, 6691, 3105}, {120, 0, 53, 16, 470, 0, 6816, 3105}, {120, 0, 52, 14, 334, 0, 5491, 3105}, {120, 0, 57, 21, 416, 0, 6310, 3105},
            {120, 0, 52, 18, 350, 0, 5664, 3105}, {121, 0, 54, 14, 302, 0, 5222, 3105}, {119, 0, 54, 20, 480, 0, 6892, 3105}, {120, 0, 61, 15, 258, 0, 4766, 3105},
            {119, 0, 59, 12, 257, 0, 4761, 3105}, {121, 0, 52, 17, 279, 0, 4977, 3105}, {120, 0, 52, 22, 295, 0, 5155, 3105}, {120, 0, 55, 10, 164, 0, 3874, 3105},
            {119, 0, 102, 10, 338, 0, 5529, 3105}, {121, 0, 98, 13, 488, 0, 7008, 3105}, {120, 0, 81, 13, 211, 0, 4329, 2639}, {120, 0, 62, 3, 120, 0, 3456, 2639},
            {120, 0, 72, 14, 120, 0, 3452, 2639}, {120, 0, 68, 8, 120, 0, 3452, 2243}, {120, 0, 72, 7, 120, 0, 3452, 2243}, {120, 0, 123, 9, 120, 0, 3456, 2243},
            {120, 0, 138, 8, 135, 0, 3600, 2243}, {120, 0, 184, 16, 308, 0, 5260, 2243}, {120, 0, 48, 28, 474, 0, 6847, 2000}, {120, 0, 54, 16, 293, 0, 5107, 2000},
            {120, 0, 51, 16, 349, 0, 5648, 2000}, {120, 0, 51, 13, 417, 0, 6316, 2000}, {120, 0, 57, 23, 473, 0, 6844, 2000}, {120, 0, 55, 16, 315, 0, 5322, 2198},
            {120, 0, 57, 25, 364, 0, 5798, 2198}, {121, 0, 52, 15, 425, 0, 6393, 2198}, {119, 0, 58, 17, 307, 0, 5241, 2198}, {120, 0, 52, 25, 432, 0, 6451, 2198},
            {119, 0, 45, 16, 355, 0, 5692, 2198}, {121, 0, 50, 21, 304, 0, 5241, 2198}, {121, 0, 48, 18, 358, 0, 5760, 2198}, {120, 0, 111, 22, 430, 0, 6406, 2198},
            {119, 0, 114, 11, 187, 0, 4099, 2198}, {121, 0, 114, 8, 121, 0, 3475, 2198}, {120, 0, 86, 9, 120, 0, 3462, 2000}, {120, 0, 99, 7, 120, 0, 3452, 2000},
            {120, 0, 78, 11, 120, 0, 3456, 2000}, {119, 0, 72, 10, 119, 0, 3404, 2000}, {120, 0, 60, 8, 120, 0, 3475, 2000}, {120, 0, 62, 6, 120, 0, 3456, 2000},
            {120, 0, 61, 8, 120, 0, 3452, 2198}, {120, 0, 64, 10, 120, 0, 3456, 2198}, {120, 0, 121, 12, 218, 0, 4396, 2198}, {119, 0, 152, 17, 345, 0, 5591, 2198},
            {121, 0, 154, 21, 271, 0, 4924, 2198}, {120, 0, 118, 14, 260, 0, 4790, 2198}, {120, 0, 122, 16, 345, 0, 5625, 2022}, {120, 0, 150, 12, 458, 0, 6694, 2022},
            {120, 0, 62, 20, 522, 0, 7315, 2022}, {120, 0, 58, 20, 398, 0, 6124, 2022}, {120, 0, 54, 24, 305, 0, 5232, 2022}, {119, 0, 64, 9, 227, 0, 4449, 2022},
            {121, 0, 82, 9, 163, 0, 3888, 2022}, {120, 0, 67, 7, 120, 0, 3465, 2022}, {120, 0, 63, 4, 120, 0, 3452, 2198},
    };
    private static final int[][] S26_CELL_2 = {
            {90, 0, 53, 0, 0, 0, 0, 2000}, {119, 0, 58, 9, 119, 0, 3427, 2000}, {120, 0, 58, 19, 212, 0, 4358, 2000}, {120, 0, 64, 13, 248, 0, 4670, 2000},
            {120, 0, 69, 16, 253, 0, 4723, 2000}, {121, 0, 64, 10, 276, 0, 4992, 2000}, {120, 0, 75, 9, 126, 0, 3504, 2500}, {120, 0, 61, 5, 120, 0, 3456, 2500},
            {120, 0, 90, 9, 169, 0, 3932, 2500}, {120, 0, 64, 11, 221, 0, 4406, 2500}, {114, 0, 58, 11, 211, 0, 4210, 2500}, {107, 0, 237, 11, 201, 0, 3984, 2500},
            {137, 0, 123, 14, 231, 0, 4847, 2000}, {121, 0, 89, 14, 185, 0, 4089, 2000}, {119, 0, 77, 15, 180, 0, 4018, 2000}, {120, 0, 72, 16, 183, 0, 4060, 2000},
            {94, 28, 92, 12, 182, 0, 4060, 2000}, {120, 0, 89, 12, 183, 0, 4056, 2000}, {120, 0, 112, 15, 192, 0, 4147, 2000}, {120, 0, 95, 10, 180, 0, 4032, 2000},
            {120, 0, 79, 10, 183, 0, 4060, 2000}, {120, 0, 74, 12, 184, 0, 4060, 2000}, {120, 0, 64, 8, 187, 0, 4104, 2000}, {120, 0, 56, 11, 255, 0, 4752, 2000},
            {120, 0, 60, 25, 275, 0, 4944, 2000}, {120, 0, 50, 17, 326, 0, 5433, 2000}, {121, 0, 54, 9, 196, 0, 4204, 2375}, {119, 0, 55, 11, 169, 0, 3903, 2375},
            {121, 0, 95, 9, 121, 0, 3475, 2375}, {119, 0, 82, 10, 119, 0, 3436, 2375}, {120, 0, 60, 9, 192, 0, 4147, 2018}, {120, 0, 64, 7, 199, 0, 4210, 2018},
            {120, 0, 60, 10, 181, 0, 4041, 2018}, {121, 0, 67, 14, 192, 0, 4162, 2018}, {120, 0, 59, 16, 187, 0, 4080, 2018}, {120, 0, 57, 14, 202, 0, 4262, 2256},
            {120, 0, 57, 16, 199, 0, 4214, 2256}, {120, 0, 58, 12, 201, 0, 4233, 2256}, {120, 0, 60, 11, 206, 0, 4277, 2256}, {120, 0, 62, 14, 194, 0, 4162, 2256},
            {119, 0, 61, 12, 197, 0, 4176, 2256}, {121, 0, 56, 10, 201, 0, 4248, 2256}, {120, 0, 53, 10, 200, 0, 4224, 2256}, {119, 0, 60, 13, 199, 0, 4195, 2256},
            {121, 0, 60, 14, 206, 0, 4291, 2256}, {120, 0, 56, 9, 204, 0, 4267, 2256},
    };

    private static final PocasoltaFavour L = PocasoltaFavour.LATENCY, B = PocasoltaFavour.BALANCED, Q = PocasoltaFavour.QUALITY;

    /** A stream seen by the rules: the same steps as PocasoltaBitrate.step(). */
    static class Loop {
        final PocasoltaFecSignal fec = new PocasoltaFecSignal();
        final PocasoltaClimbGate climb = new PocasoltaClimbGate();
        final PocasoltaAutoRules rules = new PocasoltaAutoRules(fec, climb);
        final int ceiling;
        int floor = PocasoltaBitrate.MIN_KBPS;
        int target, cuts, raises;
        long now = 100000, bytes, video, rec, fail;
        final java.util.ArrayDeque<Integer> rtts = new java.util.ArrayDeque<>();
        final java.util.ArrayList<Integer> targets = new java.util.ArrayList<>();
        int t;

        Loop(int start, int ceiling) {
            target = start;
            this.ceiling = ceiling;
            rules.lastChangeMs = now;
            climb.update(0, now);
            fec.update(0, 0, 0);
        }

        void second(int frames, int lost, int rtt, int rebuilt, int packets, int failed, int rx, PocasoltaFavour fav) {
            now += 1001;   // the phone's own second (two cuts 5001 ms apart are two episodes)
            t++;
            bytes += rx * 125L;
            video += packets;
            rec += rebuilt;
            fail += failed;
            rtts.addLast(rtt);
            if (rtts.size() > PocasoltaBitrate.RTT_WINDOW) {
                rtts.removeFirst();
            }
            int rttFloor = java.util.Collections.min(rtts);
            int level = fec.update(video, rec, fail);
            climb.update((int) bytes, now);
            boolean stalled = rules.stalled(frames, lost, false);
            targets.add(target);
            if (t * 1000 < PocasoltaBitrate.WARMUP_MS) {
                return;
            }
            int next = rules.step(now, frames, lost, rtt, rttFloor, false, false, stalled, level, target, target,
                    floor, ceiling, fav);
            if (next > 0) {
                if (next < target) {
                    cuts++;
                } else {
                    raises++;
                }
                target = next;
                rules.lastChangeMs = now;
            }
        }
    }

    interface Link {
        int capacity(int t);   // kbps it carries in second t

        default int extraDelay(int t) {
            return 0;          // ms that have nothing to do with our traffic
        }
    }

    /** 120 fps in full motion over a link: a queue builds when we send more than it carries. */
    static class Sim extends Loop {
        double queueKbit;
        int highDelay, from;      // seconds with 100 ms or more of queue since "from"
        long sum;

        Sim(int start, int ceiling) {
            super(start, ceiling);
        }

        void run(int seconds, Link link, PocasoltaFavour fav) {
            for (int i = 0; i < seconds; i++) {
                int cap = link.capacity(t);
                int wire = Math.max(target, 3450);   // S26, 120 fps: the PC never sends less
                queueKbit += wire;
                int rx = (int) Math.min(queueKbit, cap);
                queueKbit -= rx;
                int lost = 0;
                if (queueKbit > 1.5 * cap) {
                    queueKbit = 1.5 * cap;   // the link's own buffer is full
                    lost = 15;
                }
                int delay = (int) (queueKbit * 1000 / cap);
                if (t >= from) {
                    highDelay += delay >= 100 ? 1 : 0;
                    sum += target;
                }
                int packets = Math.max(120, (rx - 2300) / 10);
                second(120 - lost, lost, 50 + delay + link.extraDelay(t), 14 + t * 7 % 9, packets, 0, rx, fav);
            }
        }

        int mean() {
            return (int) (sum / Math.max(1, t - from));
        }
    }

    private static final Link GOOD = t -> 40000;

    /** A spike that passes: back near where it was within a minute (builds 8-12: 51-60 s here, and never on the phone). */
    @Test
    public void passingSpikeIsForgottenSoon() {
        for (PocasoltaFavour f : PocasoltaFavour.values()) {
            Sim a = new Sim(10000, 25000);
            a.run(30, t -> t >= 24 ? 1500 : 40000, f);
            assertTrue("latency first: cut hard " + f, a.target < 5000);
            a.run(50, GOOD, f);
            assertTrue(f + " " + a.target, a.target >= 16000);
        }
    }

    /** The phone's case: after a spike, delay blips of 2-4 s every 12 s that have nothing to do with the bitrate. */
    @Test
    public void blipsDoNotPinAutoToTheFloor() {
        for (PocasoltaFavour f : PocasoltaFavour.values()) {
            Sim a = new Sim(5000, 25000);
            a.from = 60;
            a.run(300, blips(40000), f);
            assertTrue(f + " mean " + a.mean(), a.mean() > 12000);   // builds 8-12: 2300 (latency and balanced)
        }
    }

    /** The same blips on a link that really is slow: it must stay under what the link carries. */
    @Test
    public void slowLinkWithBlipsStillKeepsTheDelayDown() {
        for (PocasoltaFavour f : new PocasoltaFavour[] {L, B}) {
            Sim a = new Sim(5000, 25000);
            a.from = 60;
            a.run(300, blips(5000), f);
            assertTrue(f + " mean " + a.mean(), a.mean() < 5000);
            assertTrue(f + " high delay " + a.highDelay, a.highDelay <= 6);   // seconds of 240
        }
    }

    private static Link blips(int capacity) {
        return new Link() {
            public int capacity(int t) {
                return t >= 20 && t < 25 ? 1500 : capacity;
            }

            public int extraDelay(int t) {
                return t % 12 < 2 + t % 3 ? 45 + t * 13 % 50 : 0;
            }
        };
    }

    /** A link that gets slower for good: Auto settles under it, and "Prefer latency" hardly ever lets a queue build. */
    @Test
    public void linkThatGetsSlowerIsRespected() {
        for (int cap : new int[] {5000, 8000, 15000}) {
            for (PocasoltaFavour f : new PocasoltaFavour[] {L, B}) {
                Sim a = new Sim(10000, 25000);
                a.from = 45;
                a.run(345, t -> t >= 25 ? cap : 40000, f);
                assertTrue(f + " " + cap + " mean " + a.mean(), a.mean() < cap && a.mean() > cap * 0.75);
                assertTrue(f + " " + cap + " high delay " + a.highDelay, a.highDelay <= (f == L ? 6 : 18));   // of 300 s
            }
        }
    }

    /** The recorded stream (its figures stay as recorded): one spike is one cut to the link's rate plus one more at most. */
    @Test
    public void recordedSpikeIsNotCutFiveTimes() {
        for (int[][] rec : new int[][][] {S26_CELL, S26_CELL_2}) {
            for (PocasoltaFavour f : PocasoltaFavour.values()) {
                Loop l = new Loop(rec == S26_CELL ? 10000 : 5000, 25000);
                l.floor = PocasoltaBitrate.floorFor(120);
                for (int[] x : rec) {
                    l.second(x[0], x[1], x[2], x[3], x[4], x[5], x[6], f);
                    if (rec == S26_CELL && l.t == 40) {   // 15 s after the spike (the phone was at 3105)
                        assertTrue(f + " cuts " + l.cuts, l.cuts <= 2);
                        assertTrue(f + " " + l.target, l.target >= 7000);
                    }
                }
                assertTrue(l.target >= 3360);
            }
        }
    }

    @Test
    public void floorIsWhatThePcSendsAnyway() {
        assertEquals(2000, PocasoltaBitrate.floorFor(60));
        assertEquals(3360, PocasoltaBitrate.floorFor(120));
    }
}
