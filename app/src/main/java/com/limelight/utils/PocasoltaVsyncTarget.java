package com.limelight.utils;

/**
 * Epsilon build 13: which screen refresh each decoded frame is aimed at ("Balanced" frame pacing, Android 13+).
 *
 * From elestopa's Diana (c92eed29, GPL-3): releasing frames with a time that has already passed makes every waiting
 * buffer "due"; if two reach the system before one refresh, it silently drops the older one and the next refresh has
 * nothing new. Diana measured 60 frames released a second and about 51 shown on a Realtek TV.
 *
 * Here each frame is released as soon as it is decoded, aimed at the earliest refresh it can still make, and never at
 * a refresh that already has a frame: when two come together the second one moves one refresh on. If that leaves the
 * stream one refresh behind for {@link #CATCHUP_FRAMES} frames, one frame replaces the one before to win it back.
 *
 * {@link #onVsync} comes from the Choreographer thread, {@link #pick} from the renderer thread. No Android in here:
 * tested by PocasoltaVsyncTargetTest.
 */
public final class PocasoltaVsyncTarget {
    static final long RELEASE_MARGIN_NS = 2_000_000L;       // time a release needs before the refresh's deadline
    static final long SNAPSHOT_MAX_AGE_NS = 100_000_000L;   // an older vsync reading says nothing: usual path
    static final int CATCHUP_FRAMES = 30;
    static final long MIN_PERIOD_NS = 4_000_000L, MAX_PERIOD_NS = 50_000_000L;   // 250 to 20 Hz

    private static final class Snapshot {
        final long presentNs, deadlineNs, periodNs, capturedNs;

        Snapshot(long presentNs, long deadlineNs, long periodNs, long capturedNs) {
            this.presentNs = presentNs;
            this.deadlineNs = deadlineNs;
            this.periodNs = periodNs;
            this.capturedNs = capturedNs;
        }
    }

    private volatile Snapshot snapshot;
    private long lastTargetNs;
    private int behind;
    private volatile int deferred, catchups, fallbacks;

    /** Whether a stream of this rate can have a refresh per frame at all (120 fps on a 60 Hz screen can't). */
    public static boolean fits(int streamFps, float displayHz) {
        return streamFps > 0 && displayHz > 0 && streamFps <= displayHz * 1.05f;
    }

    /** The screen really refreshes too slowly for this stream right now (battery saver, 60 Hz setting, just woken up). */
    public boolean tooSlowFor(int streamFps) {
        Snapshot s = snapshot;
        return s != null && !fits(streamFps, 1e9f / s.periodNs);
    }

    /**
     * The earliest refresh the system offers now. nextPresentNs is the one after it (0 = not known), to get the
     * refresh period; fallbackPeriodNs is used when that makes no sense.
     */
    public void onVsync(long presentNs, long deadlineNs, long nextPresentNs, long fallbackPeriodNs, long nowNs) {
        long period = nextPresentNs > 0 ? nextPresentNs - presentNs : 0;
        if (period < MIN_PERIOD_NS || period > MAX_PERIOD_NS) {
            period = fallbackPeriodNs;
        }
        if (period < MIN_PERIOD_NS || period > MAX_PERIOD_NS) {
            snapshot = null;
            return;
        }
        snapshot = new Snapshot(presentNs, deadlineNs, period, nowNs);
    }

    /** The time to release this frame with, or -1 to use the usual path. */
    public long pick(long nowNs) {
        Snapshot s = snapshot;
        if (s == null || nowNs - s.capturedNs > SNAPSHOT_MAX_AGE_NS) {
            fallbacks++;
            return -1;
        }
        long p = s.periodNs;
        long minDeadline = nowNs + RELEASE_MARGIN_NS;
        long k = s.deadlineNs < minDeadline ? (minDeadline - s.deadlineNs + p - 1) / p : 0;
        long earliest = s.presentNs + k * p;
        long target = earliest;
        boolean taken = lastTargetNs != 0 && earliest < lastTargetNs + p / 2;   // that refresh has a frame already
        if (taken) {
            if (behind >= CATCHUP_FRAMES) {
                behind = 0;
                catchups++;
            } else {
                target = earliest + p;
                deferred++;
                behind++;
            }
        } else {
            behind = 0;
        }
        lastTargetNs = target;
        // A quarter of a refresh early: the system shows a buffer at the first refresh after its time, so a prediction
        // a few microseconds off must not push it to the next one. The refresh before is still 3/4 away.
        return target - p / 4;
    }

    /** After a decoder flush or restart. */
    public void reset() {
        lastTargetNs = 0;
        behind = 0;
    }

    public float refreshHz() {
        Snapshot s = snapshot;
        return s == null ? -1 : 1e9f / s.periodNs;
    }

    /** For the log; counts from zero again. */
    public String takeStats() {
        String t = "deferred=" + deferred + " catchups=" + catchups + " fallbacks=" + fallbacks;
        deferred = catchups = fallbacks = 0;
        return t;
    }
}
