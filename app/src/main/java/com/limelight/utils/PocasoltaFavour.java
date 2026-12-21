package com.limelight.utils;

import java.util.Locale;

/**
 * Epsilon build 13: what Auto bitrate favours when the link struggles ("Auto bitrate: favour", 3 stops). Only how Auto
 * picks the bitrate: it has nothing to do with "Video frame pacing" (how frames are shown).
 *
 * {@link #LATENCY} has the numbers of builds 3-12 (how they are used after a cut changed in build 13: PocasoltaAutoRules).
 * The other two let a queue grow further before
 * they cut, cut less, and climb back sooner and closer to where trouble began. A choked link (no frames, heavy loss,
 * "poor connection") is cut the same way by all three: there a softer picture is the only way to have one.
 */
public enum PocasoltaFavour {
    LATENCY("latency", 20, 0.5, 2, 100, 0.85, 0.92, 0.5, 2.0, true, 5, 1.08, 0.95, 60000),
    BALANCED("balanced", 40, 0.75, 3, 150, 0.88, 0.94, 1.0, 2.5, true, 4, 1.10, 0.98, 45000),
    QUALITY("quality", 70, 1.0, 4, 200, 0.92, 0.96, 1.5, 3.0, false, 3, 1.12, 1.0, 30000);

    /** Stored in the settings. */
    public final String key;
    final int rttRiseMs;            // network delay this much over the link's floor = a queue is building ...
    final double rttRiseShare;      // ... and at least this share of the floor
    final int rttSeconds;           // seconds of it in a row before a cut
    final int rttSpikeMs;           // this much (and 2x) over the floor: a stall is coming, cut hard at once
    final double cutModerate, cutLight;
    final double lossLight, lossModerate;   // % of frames lost in a second
    final boolean cutOnRepairs;     // cut lightly when packets had to be rebuilt, before a frame is lost
    final int cleanSeconds;         // clean seconds before a raise
    final double stepUp;
    final double troubleCap;        // share of the bitrate where trouble began that a raise stays under ...
    final int troubleMemoryMs;      // ... for this long

    PocasoltaFavour(String key, int rttRiseMs, double rttRiseShare, int rttSeconds, int rttSpikeMs, double cutModerate,
                    double cutLight, double lossLight, double lossModerate, boolean cutOnRepairs, int cleanSeconds,
                    double stepUp, double troubleCap, int troubleMemoryMs) {
        this.key = key;
        this.rttRiseMs = rttRiseMs;
        this.rttRiseShare = rttRiseShare;
        this.rttSeconds = rttSeconds;
        this.rttSpikeMs = rttSpikeMs;
        this.cutModerate = cutModerate;
        this.cutLight = cutLight;
        this.lossLight = lossLight;
        this.lossModerate = lossModerate;
        this.cutOnRepairs = cutOnRepairs;
        this.cleanSeconds = cleanSeconds;
        this.stepUp = stepUp;
        this.troubleCap = troubleCap;
        this.troubleMemoryMs = troubleMemoryMs;
    }

    public static PocasoltaFavour of(String key) {
        for (PocasoltaFavour f : values()) {
            if (f.key.equals(key)) {
                return f;
            }
        }
        return LATENCY;
    }

    /** Is the network delay (ms) high for this stop? floor = the lowest seen lately. */
    boolean delayHigh(int rtt, int floor) {
        return rtt > 0 && floor > 0 && rtt - floor >= rttRiseMs && rtt - floor >= (int) (floor * rttRiseShare);
    }

    boolean delaySpike(int rtt, int floor) {
        return rtt > 0 && floor > 0 && rtt - floor >= rttSpikeMs && rtt - floor >= 2 * floor;
    }

    /** The network delay this stop still accepts on a link with this floor (ms). */
    int acceptedDelay(int floor) {
        return floor + (int) Math.max(rttRiseMs, Math.ceil(floor * rttRiseShare));
    }

    /**
     * Rough numbers for a link, worked out from this stop's own rules: "14-19 Mbps / 50 ms". The delay is the most this stop
     * puts up with, not the delay now. top = the highest
     * bitrate Auto reached there, trouble = where it had to cut (0 = never), floor = its lowest delay. Null = unknown.
     */
    public String estimate(int topKbps, int troubleKbps, int floorMs, int carriedNowKbps) {
        // What the link carries right now beats older figures: a trouble point it has passed no longer counts
        return estimate(Math.max(topKbps, carriedNowKbps), carriedNowKbps > troubleKbps ? 0 : troubleKbps, floorMs);
    }

    public String estimate(int topKbps, int troubleKbps, int floorMs) {
        if (topKbps <= 0 || floorMs <= 0) {
            return null;
        }
        String rate;
        if (troubleKbps > 0) {
            int lo = Math.round((float) (troubleKbps * cutModerate) / 1000f), hi = Math.round((float) (troubleKbps * troubleCap) / 1000f);
            rate = lo >= hi ? "" + Math.max(1, hi) : Math.max(1, lo) + "–" + hi;
        } else {
            rate = "" + Math.max(1, Math.round(topKbps / 1000f));
        }
        return String.format(Locale.US, "%s Mbps / %d ms", rate, acceptedDelay(floorMs));
    }
}
