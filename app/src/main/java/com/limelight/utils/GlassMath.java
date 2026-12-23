package com.limelight.utils;

import java.util.TimeZone;

/** The glass look's plain maths: day or night, colour mixing and contrast. No Android classes. */
public final class GlassMath {
    private GlassMath() {}

    /** Night from the clock: the sun is under the horizon. No location permission: the place comes from the time zone. */
    public static boolean clockNight(long unixMs, TimeZone zone) {
        String id = zone.getID();
        if (id.equals("Europe/Madrid")) {
            return clockNight(unixMs, 39.6, 2.9);
        }
        // Elsewhere: the zone's own meridian; the latitude is a middle one for Europe, otherwise the equator (12 h days)
        return clockNight(unixMs, id.startsWith("Europe/") ? 48 : 0, zone.getRawOffset() / 240000.0);
    }

    static boolean clockNight(long unixMs, double latitude, double longitude) {
        double d = unixMs / 86400000.0 - 10957.5;
        double g = Math.toRadians(mod(357.529 + 0.98560028 * d, 360));
        double l = Math.toRadians(mod(280.459 + 0.98564736 * d, 360) + 1.915 * Math.sin(g) + 0.020 * Math.sin(2 * g));
        double e = Math.toRadians(23.439);
        double ra = Math.atan2(Math.cos(e) * Math.sin(l), Math.cos(l)), dec = Math.asin(Math.sin(e) * Math.sin(l));
        double ha = Math.toRadians(mod(18.697374558 + 24.06570982441908 * d, 24) * 15 + longitude) - ra;
        double phi = Math.toRadians(latitude);
        double alt = Math.asin(Math.sin(phi) * Math.sin(dec) + Math.cos(phi) * Math.cos(dec) * Math.cos(ha));
        return Math.toDegrees(alt) <= -0.833;
    }

    private static double mod(double a, double m) {
        a %= m;
        return a < 0 ? a + m : a;
    }

    /** {@code top} (with its alpha times {@code k}) laid over the opaque {@code under}, 0xAARRGGBB */
    public static int over(int top, float k, int under) {
        float a = (top >>> 24) / 255f * k;
        int r = 0xFF000000;
        for (int s = 0; s < 24; s += 8) {
            int x = (under >>> s) & 255, y = (top >>> s) & 255;
            r |= Math.round(x + (y - x) * a) << s;
        }
        return r;
    }

    /** WCAG contrast ratio of two opaque colours */
    public static double contrast(int a, int b) {
        double x = lum(a), y = lum(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double lum(int c) {
        return 0.2126 * channel((c >> 16) & 255) + 0.7152 * channel((c >> 8) & 255) + 0.0722 * channel(c & 255);
    }

    private static double channel(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }
}
