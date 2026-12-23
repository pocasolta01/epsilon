package com.limelight.utils;

/**
 * Epsilon: "One screen refresh per frame" on "Automatic". The system collects a picture once per refresh. On some
 * devices frames are handed over right around that moment (Tab S10 at 120 fps: 2 ms before it), so some miss it, two
 * meet at the next one and only the newer is seen: 10 to 17 of 100 frames were thrown away. Aiming each frame at a
 * refresh of its own (PocasoltaVsyncTarget) halves that; where nothing is thrown away it only adds a little delay.
 *
 * So this counts, second by second, how many of the frames that arrived were never seen, starts aiming when that stays
 * high, and goes back for good if it didn't help. Arrived, not handed over: without aiming, the pacing itself drops up
 * to 15 of 120 frames before the hand-over. Not counting those made aiming look useless in 20 of 62 streams on the
 * Tab S10; it had cut the stutters in all 20, from 668 to 247 a minute. No Android in here: tested by PocasoltaAutoAimTest.
 */
public final class PocasoltaAutoAim {
    static final float TOO_MANY = 0.10f;        // unseen share that is worth a little delay (Galaxy S26: about 6 of 100, Tab S10: 17)
    static final float MUST_BECOME = 0.85f;     // aiming has to bring it down to this part of what it was
    static final int LOOK_SECONDS = 6, TRY_SECONDS = 10, SETTLE_SECONDS = 2;

    private boolean aiming, given;   // given: decided for this stream
    private int seconds;
    private float unseen, before;

    public boolean isAiming() {
        return aiming;
    }

    /** One second: frames arrived and seen, per second (seen < 0: this Android can't tell). true = isAiming() changed. */
    public boolean onSecond(float arrived, float seen, int streamFps) {
        if (given || seen < 0 || streamFps <= 0 || arrived < streamFps * 0.9f) {
            return false;   // decided, or a still picture or a hiccup, which says nothing
        }
        seconds++;
        if (aiming && seconds <= SETTLE_SECONDS) {
            return false;
        }
        unseen += Math.max(0f, 1f - seen / arrived);
        if (!aiming) {
            if (seconds < LOOK_SECONDS) {
                return false;
            }
            before = unseen / seconds;
            seconds = 0;
            unseen = 0;
            aiming = before > TOO_MANY;
            return aiming;
        }
        if (seconds < SETTLE_SECONDS + TRY_SECONDS) {
            return false;
        }
        given = true;
        aiming = unseen / TRY_SECONDS <= before * MUST_BECOME;
        return !aiming;
    }
}
