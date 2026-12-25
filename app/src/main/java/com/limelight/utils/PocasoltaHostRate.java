package com.limelight.utils;

/**
 * Epsilon build 8: the client's bitrate and the encoder bitrate Apollo's /bitrate sets are not the same unit.
 *
 * At the stream start Apollo (rtsp.cpp, cmd_announce, as stock Sunshine) takes the client's configured bitrate as the
 * whole budget on the wire and gives the encoder what is left after FEC, audio and packet overhead. /bitrate (the
 * apollo-pocasolta patch) sets the encoder to the raw value. S26, 2026-12-19: the stream started at 20000 = encoder 14988; Auto's cut
 * "20000 -> 14000" was really 14988 -> 14000 (-7 %, not -30 %), and after it the wire carried far more than Auto's
 * target. So every /bitrate value goes through {@link #toHost}: the same deduction as the start, and both sides mean
 * the same thing by "14000".
 *
 * Apollo's code (apollo-pocasolta src/rtsp.cpp, "If the client sent a configured bitrate"):
 * <pre>
 *   if (fec_percentage <= 80) c /= 100.f / (100 - fec_percentage);
 *   c -= min(audio, c / 5);    audio = (high quality ? 256 : 96) * channels
 *   c -= min(500, c / 10);
 * </pre>
 * fec_percentage is Apollo's default, 20 (neither the author's Apollo nor the test one sets it). Audio: stereo is high
 * quality whenever the RTSP Host is a real address, which moonlight-common-c always sends for stereo; surround is
 * taken as normal quality (high quality there needs a high start bitrate and a fast decoder; off by at most
 * 160 kbps a channel).
 *
 * Warp ("Video frame pacing"): Epsilon asks for 2 or 4 times the frame rate, Apollo still sends the normal one (its "limit
 * framerate" option, on by default) and multiplies the start bitrate by that factor, since the encoder shares it out over
 * frames that never come. /bitrate has to be multiplied the same way: before, the first live change, ~5 s into the
 * stream, left Warp with half the bitrate and Warp 2 with a quarter. With that option off Apollo doesn't multiply, and
 * more frames than the normal rate can arrive: {@link #update} sees them and drops the factor.
 */
public final class PocasoltaHostRate implements PocasoltaBitrateLink.Units {
    static final int FEC_PERCENT = 20;

    /** This many seconds in a row with over {@link #OVER} of the normal frame rate: the PC sends the extra frames. */
    static final int OVER_SECONDS = 3;
    static final double OVER = 1.25;

    final int audioKbps;
    private volatile int warp = 1;   // read on the link's threads
    private int fps, overSeconds;

    PocasoltaHostRate(int audioKbps) {
        this.audioKbps = audioKbps;
    }

    /** Warp: the PC was asked for factor times fps (2 or 4; anything lower = no Warp). */
    public PocasoltaHostRate warp(int factor, int fps) {
        this.warp = Math.max(1, factor);
        this.fps = fps;
        return this;
    }

    /** Once a second: frames that came in ms. True = the PC turns out to send the extra frames, so no factor from now on. */
    boolean update(int frames, long ms) {
        if (warp == 1 || fps <= 0 || ms <= 0) {
            return false;
        }
        overSeconds = frames * 1000.0 / ms > fps * OVER ? overSeconds + 1 : 0;
        if (overSeconds < OVER_SECONDS) {
            return false;
        }
        warp = 1;
        return true;
    }

    /** For a stream with this many audio channels (2 = stereo, 6 = 5.1, 8 = 7.1). */
    public static PocasoltaHostRate forChannels(int channels) {
        if (channels <= 0) {
            channels = 2;
        }
        return new PocasoltaHostRate((channels <= 2 ? 256 : 96) * channels);
    }

    /** What Apollo's encoder runs at for a client bitrate of clientKbps (exactly as at the stream start). */
    @Override
    public int toHost(int clientKbps) {
        long c = (long) clientKbps * warp;
        if (FEC_PERCENT <= 80) {
            c = (long) ((float) c / (100.f / (100 - FEC_PERCENT)));
        }
        c -= Math.min((long) audioKbps, c / 5);
        c -= Math.min(500L, c / 10);
        return (int) c;
    }

    /** The smallest client bitrate the encoder runs at hostKbps for (the inverse of {@link #toHost}). */
    @Override
    public int toClient(int hostKbps) {
        int lo = 0, hi = 2_000_000;
        if (toHost(hi) < hostKbps) {
            return hi;
        }
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (toHost(mid) >= hostKbps) {
                hi = mid;
            } else {
                lo = mid + 1;
            }
        }
        return lo;
    }

    public String describe() {
        return "fec " + FEC_PERCENT + "%, audio " + audioKbps + (warp > 1 ? ", warp " + warp : "");
    }
}
