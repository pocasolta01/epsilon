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
 * 160 kbps a channel). The warp-factor hack (frame pacing x2 on the PC) isn't mirrored.
 */
public final class PocasoltaHostRate implements PocasoltaBitrateLink.Units {
    static final int FEC_PERCENT = 20;

    final int audioKbps;

    PocasoltaHostRate(int audioKbps) {
        this.audioKbps = audioKbps;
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
        long c = clientKbps;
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
        return "fec " + FEC_PERCENT + "%, audio " + audioKbps;
    }
}
