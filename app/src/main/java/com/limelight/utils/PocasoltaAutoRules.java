package com.limelight.utils;

import java.util.Locale;

/**
 * Epsilon build 13: Auto's decision for each second (cut, raise or hold), taken out of {@link PocasoltaBitrate} so that a
 * recorded stream can be replayed through it (PocasoltaAutoRulesTest). Pure Java, no Android. Handler thread only.
 */
final class PocasoltaAutoRules {
    static final double DRAIN_RX = 0.8;     // share of the target that must arrive for a queue to be draining
    static final double LOW = 0.6;          // under this share of the last real trouble point = "down there"
    static final int PATIENCE_SECONDS = 2, IMPATIENT_MS = 60000, DELAY_MEMORY_MS = 90000;
    static final int LOW_WAIT_MS = 10000;   // first wait; doubles each time a raise from there ends in trouble again

    private final PocasoltaFecSignal fec;
    private final PocasoltaClimbGate climb;

    long lastChangeMs;            // last request of any kind (the caller sets it)
    long lastDownMs = -1;         // last cut
    int lastTrouble;              // where trouble last began (0 = never), for the rough numbers
    private long troubleAtMs = -1;
    private int troubleKbps;
    // Build 13: the last trouble point at a bitrate this link had been carrying. Trouble far below it says little about
    // what the link carries (S26 on mobile data: one 5 s delay spike at 16 Mbps, then delay blips every 10-20 s at any
    // bitrate, and each cut set a new, lower limit: Auto stayed at 2-3 Mbps for the rest of the stream).
    private long highAtMs = -1;            // -1 = none yet in this stream
    private int highKbps = PocasoltaBitrate.UNKNOWN_CELL_START;   // until then, what an unknown mobile link is tried at
    private boolean highHolds = true;      // false = given up: the link carries less now
    private int lowWaitMs = LOW_WAIT_MS;   // how long the raises wait after trouble down there
    private boolean raisedSinceTrouble;
    private int prevRtt = -1;
    // Build 13: a queue of ours stays until the bitrate is cut; a blip of the radio passes on its own. After two cuts for
    // moderate delay, or far below what the link was carrying, Auto waits PATIENCE_SECONDS more to see which it is. If it
    // stays, the cut comes then, and for a minute there is no waiting. A spike or lost frames never wait.
    private int delayCuts;
    private long lastDelayMs, impatientUntilMs;
    private long hardCutMs = -1;  // build 8: last cut to the received rate, and the RTT then
    private int rttAtHardCut;
    private int c2, c05, cRtt, clean;
    private int cZero;            // seconds in a row with no frame and no loss figure (build 4)

    String why;                   // the reason of the last non-zero answer

    PocasoltaAutoRules(PocasoltaFecSignal fec, PocasoltaClimbGate climb) {
        this.fec = fec;
        this.climb = climb;
    }

    /** Auto was switched on or off: count from zero. */
    void reset() {
        clean = c2 = c05 = cRtt = 0;
        fec.resetRun();
    }

    /** Every second, Auto on or not. True = nothing gets through. */
    boolean stalled(int frames, int lost, boolean poorState) {
        // No frame at all while the connection is poor = the link is choked (seen on the emulator at 60-80 Mbps:
        // every frame lost, so no loss figure either)
        // Build 4: also 2 s in a row with nothing at all, poor flag or not (emulator choke test, 2026-12-19: 15 s of
        // zero frames, rtt and loss unchanged, and the old rule never cut). Apollo sends frames on a still desktop too.
        cZero = frames + lost == 0 ? cZero + 1 : 0;
        return frames == 0 && (poorState || cZero >= 2);
    }

    /**
     * One second of the stream. want = what was asked for last, target = what the PC runs.
     * Returns the bitrate to ask for now, or 0 to leave it ({@link #why} says why it changed).
     */
    int step(long now, int frames, int lost, int rtt, int rttFloor, boolean poor, boolean poorState, boolean stalled,
             int fecLevel, int want, int target, int floor, int ceiling, PocasoltaFavour fav) {
        int total = frames + lost;
        double loss = total > 0 ? lost * 100.0 / total : 0;
        boolean rttHigh = fav.delayHigh(rtt, rttFloor);
        boolean rttSpike = fav.delaySpike(rtt, rttFloor);
        // Build 8: after a cut to the received rate the queue takes a few seconds to drain; RTT stays high but no
        // longer rises. Don't cut again for that (it would run down to the floor), only if it keeps rising.
        // Build 13: also while RTT still rises but as much arrives as the PC sends now: what is measured is the queue from
        // before the cut (S26: one spike was cut five times in a row, 16.4 -> 3.4 Mbps).
        boolean draining = hardCutMs >= 0 && now - hardCutMs < PocasoltaBitrate.DRAIN_MS && rtt > 0
                && (rtt <= rttAtHardCut || rtt <= prevRtt || climb.rxKbps >= DRAIN_RX * want);
        prevRtt = rtt;
        boolean rttCut = rttHigh && !draining;   // a second with high RTT still isn't clean (no raise while draining)
        if (draining) {
            rttSpike = false;
        }

        c2 = loss > fav.lossModerate ? c2 + 1 : 0;
        c05 = loss > fav.lossLight ? c05 + 1 : 0;
        cRtt = rttCut ? cRtt + 1 : 0;
        if (delayCuts > 0 && now - lastDelayMs > DELAY_MEMORY_MS) {
            delayCuts = 0;
        }
        boolean patient = now >= impatientUntilMs && (delayCuts >= 2 || isLow(want));
        if (patient && cRtt == fav.rttSeconds) {
            lastDelayMs = now;   // still that kind of link
        }
        boolean severe = loss > PocasoltaBitrate.SEVERE_LOSS || poor || stalled || rttSpike;
        long sinceChange = now - lastChangeMs;

        double f = 0;
        String reason = null;
        boolean byFec = false;
        double fecCut = fec.cut(sinceChange);
        if (fecCut > 0) {
            // Build 13: heavy repairs cut by the stop's moderate step, light ones by its light step (or not at all while
            // every block could still be rebuilt)
            fecCut = fecCut <= PocasoltaBitrate.F_MODERATE ? fav.cutModerate : fav.cutOnRepairs || fec.dFail > 0 ? fav.cutLight : 0;
        }
        if (severe && sinceChange >= 1000) {
            f = PocasoltaBitrate.F_SEVERE;
            reason = stalled ? "stalled" : poor ? "poor connection" : rttSpike ? "rtt spike " + rtt + " over floor " + rttFloor
                    : String.format(Locale.US, "loss %.1f%%", loss);
        } else if (fecLevel == PocasoltaFecSignal.HEAVY && fecCut > 0) {
            f = fecCut;   // build 5/6: far more packets rebuilt than this link's own baseline
            reason = fec.describe();
            byFec = true;
        } else if (c2 >= 2 && sinceChange >= 2000) {
            f = fav.cutModerate;
            reason = String.format(Locale.US, "loss %.1f%% x2", loss);
        } else if (c05 >= 3 && sinceChange >= 2000) {
            f = fav.cutLight;
            reason = String.format(Locale.US, "loss %.1f%% x3", loss);
        } else if (fecCut > 0) {
            f = fecCut;   // build 5: recoveries (or an unrecoverable block) for 2 s in a row, before frames drop
            reason = fec.describe() + " x" + PocasoltaFecSignal.WARN_SECONDS;
            byFec = true;
        } else if (cRtt >= fav.rttSeconds + (patient ? PATIENCE_SECONDS : 0) && sinceChange >= 2000) {
            f = fav.cutModerate;   // latency first: a queue building costs more than a softer picture
            reason = "rtt " + rtt + " over floor " + rttFloor;
            delayCuts = patient ? 0 : delayCuts + 1;
            lastDelayMs = now;
            if (patient) {
                impatientUntilMs = now + IMPATIENT_MS;
            }
        }

        if (f > 0) {
            clean = 0;
            int answer = 0;
            if (want > floor) {
                noteTrouble(now, want, fav);
                int next = Math.max(floor, Math.min(ceiling, (int) (want * f)));
                String extra = "";
                int toRx = stalled || rttSpike ? climb.cutToRx(want, floor) : -1;
                if (toRx > 0) {
                    // Build 8: a hard choke: the link carries about rx now; x0.7 of a target far above it isn't enough
                    // (S26 mobile: target 20000, rx ~8000, the cut to 14000 kept the queue growing)
                    if (toRx < next) {
                        next = Math.max(floor, Math.min(ceiling, toRx));
                        extra = ", to rx " + climb.rxKbps;
                    }
                    hardCutMs = now;
                    rttAtHardCut = rtt;
                }
                if (next < want) {
                    lastDownMs = now;
                    climb.onCut(next);
                    why = "down: " + reason + extra;
                    answer = next;
                }
            }
            c2 = c05 = cRtt = 0;
            fec.resetRun();
            if (byFec) {
                fec.onFecCut();   // build 6: if the share doesn't fall with the bitrate, it's the link's own loss
            }
            return answer;
        }

        // Build 5: a second with FEC work is not clean either (no raise into a link that already loses packets)
        boolean isClean = lost == 0 && !rttHigh && !poor && !poorState && total > 0 && !fec.blocksRaise();
        clean = isClean ? clean + 1 : 0;
        if (isClean && want == target) {
            climb.noteClean(target);
        }
        // Build 13: far below a bitrate the link was carrying, the way back is short: wait, then climb in the fast steps
        boolean low = isLow(want);
        boolean recentDrop = lastDownMs >= 0 && now - lastDownMs < (low ? lowWaitMs : 30000);
        boolean far = !recentDrop && want < ceiling * PocasoltaBitrate.FAR_BELOW;   // e.g. after a manual low pick or a bad patch
        int needClean = far ? PocasoltaBitrate.CLEAN_SECONDS_TO_RAISE_FAR : fav.cleanSeconds;
        double stepUp = recentDrop ? PocasoltaBitrate.UP_STEP_AFTER_DROP : far ? PocasoltaBitrate.UP_STEP_FAR : fav.stepUp;
        // Build 7: and only while the link carries close to the target (a still picture tests nothing)
        if (clean >= needClean && sinceChange >= needClean * 1000L && want < ceiling && want == target && climb.filled(want)) {
            int cap = ceiling;
            if (troubleAtMs >= 0 && now - troubleAtMs < (isLow(troubleKbps) ? Math.min(lowWaitMs, fav.troubleMemoryMs) : fav.troubleMemoryMs)) {
                cap = Math.min(cap, (int) (troubleKbps * fav.troubleCap));
            }
            if (highAtMs >= 0 && now - highAtMs < fav.troubleMemoryMs) {
                cap = Math.min(cap, (int) (highKbps * fav.troubleCap));
            }
            int next = Math.min(cap, Math.max(want + 500, (int) (want * stepUp)));
            if (next > want) {
                why = "up after " + clean + " clean s, rx " + climb.rxAvg();
                clean = 0;
                raisedSinceTrouble = true;
                return next;
            }
        }
        return 0;
    }

    private void noteTrouble(long now, int want, PocasoltaFavour fav) {
        if (troubleAtMs < 0 || now - troubleAtMs > 5000) {
            // Where trouble began (not the later, already lowered steps)
            if (isLow(want)) {
                if (raisedSinceTrouble) {
                    lowWaitMs = Math.min(lowWaitMs * 2, fav.troubleMemoryMs);   // the raise may have caused it: slower
                }
                if (lowWaitMs >= fav.troubleMemoryMs) {
                    highAtMs = -1;   // again and again: this link carries less now, and this is its real trouble point
                    highHolds = false;
                    lastTrouble = want;
                }
            } else {
                highAtMs = now;
                highKbps = lastTrouble = want;
                highHolds = true;
                lowWaitMs = LOW_WAIT_MS;
            }
            troubleKbps = want;
            raisedSinceTrouble = false;
        }
        troubleAtMs = now;
    }

    /** Far below the last bitrate where this link really had trouble (given up: no). */
    private boolean isLow(int kbps) {
        return highHolds && kbps < highKbps * LOW;
    }
}
