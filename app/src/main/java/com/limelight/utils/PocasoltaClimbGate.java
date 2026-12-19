package com.limelight.utils;

/**
 * Epsilon build 7: Auto only climbs while the link is really carrying the target ("app-limited", as in BBR).
 *
 * S26 on mobile data (2026-12-19): on a still desktop the PC sends 42-75 packets/s whatever the target, so every
 * second looked clean and Auto climbed 12880 -> 20000 without ever testing the link. The first full-motion picture
 * then sent 20 Mbps at once into a link that couldn't carry it: RTT 50 -> 1570 ms in a second, and the stream died.
 *
 * Rule: a raise needs the received rate of the last {@link #WINDOW} seconds (video + FEC bytes on the wire, from
 * moonlight-common-c's counter) to be at least {@link #FILL_TO_RAISE} of the target. On a still picture the target
 * holds where it is, neither up nor down. When motion comes, the rate fills the target and the climb starts from
 * there in Auto's usual steps, so the untested part is at most one step above a rate the link carried.
 *
 * {@link #proven}: the highest target that ran a clean second while filled. A cut lowers it to the new target.
 * Auto saves it per network at the end of a stream, so the next stream starts from a tested value; a stream that
 * never moved teaches nothing.
 */
public class PocasoltaClimbGate {
    static final double FILL_TO_RAISE = 0.6;   // review: 60-70 %. Full motion filled ~85 % on the emulator (build 7)
    static final int WINDOW = 3;               // seconds averaged
    static final long RESET_BYTES = 1L << 30;  // a 1 GB jump in one second = the counter restarted, not traffic
    static final double RX_CUT = 0.65;         // build 8: a hard choke cuts to this share of the received rate
    static final double RX_TELLS = 0.25;       // ... when rx is at least this share of the target

    private long lastBytes = -1;
    private long lastMs;
    private final int[] ring = new int[WINDOW];
    private int pos, count;

    int rxKbps;      // received last second (kbps, wire)
    int proven;      // highest target that ran a clean, filled second; 0 = none yet

    /** Once a second with moonlight-common-c's received-bytes counter (uint32, wraps around). Returns rx kbps. */
    public int update(int byteCounter, long nowMs) {
        long b = byteCounter & 0xffffffffL;
        if (lastBytes < 0 || nowMs <= lastMs) {
            lastBytes = b;
            lastMs = nowMs;
            rxKbps = 0;
            return 0;
        }
        long d = (b - lastBytes) & 0xffffffffL;
        if (d >= RESET_BYTES) {
            d = b;   // counter restarted (new stream): count from zero
        }
        rxKbps = (int) Math.min(Integer.MAX_VALUE, d * 8 / (nowMs - lastMs));   // bytes * 8 / ms = kbit/s
        lastBytes = b;
        lastMs = nowMs;
        ring[pos] = rxKbps;
        pos = (pos + 1) % WINDOW;
        count = Math.min(count + 1, WINDOW);
        return rxKbps;
    }

    /** Average received rate over the window (kbps); 0 until the window is full. */
    public int rxAvg() {
        if (count < WINDOW) {
            return 0;
        }
        long sum = 0;
        for (int v : ring) {
            sum += v;
        }
        return (int) (sum / WINDOW);
    }

    /** The link has been carrying close to this target for the whole window: a raise tests something real. */
    public boolean filled(int target) {
        return count >= WINDOW && rxAvg() >= FILL_TO_RAISE * target;
    }

    /** A clean second at the target the PC runs. */
    public void noteClean(int target) {
        if (filled(target) && target > proven) {
            proven = target;
        }
    }

    /**
     * Build 8: the cut for a hard choke (RTT spike or stall): {@link #RX_CUT} of what arrived last second, not less than
     * floor. While the queue grows, what arrives is what the link carries, and the cut must go under it for the queue to
     * drain. -1 when rx says nothing about the link: on a still picture (rx under {@link #RX_TELLS} of the target) a
     * spike isn't our traffic's doing, and the caller keeps its usual cut.
     */
    public int cutToRx(int target, int floor) {
        if (rxKbps <= 0 || rxKbps < RX_TELLS * target) {
            return -1;
        }
        return Math.max(floor, (int) (rxKbps * RX_CUT));
    }

    /** Auto cut to next: whatever was proven above it isn't any more. */
    public void onCut(int next) {
        if (proven > next) {
            proven = next;
        }
    }

    /** What to save for this network at the end: never above what was proven; 0 = nothing learned. */
    public int learnedValue(int value) {
        return proven > 0 ? Math.min(value, proven) : 0;
    }
}
