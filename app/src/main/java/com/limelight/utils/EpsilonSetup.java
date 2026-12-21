package com.limelight.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;

import androidx.preference.PreferenceManager;

import com.limelight.LimeLog;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Epsilon's defaults for a fresh install and the first-run setup's state.
 *
 * A fresh install (no saved preferences at all) gets settings that stream well with no setup: the device's native
 * panel size in landscape, its highest refresh rate up to 120, a virtual display on the PC and automatic bitrate
 * with a ceiling from {@link #ceilingKbps}. An install that already has preferences (an upgrade, or restored from a
 * backup) is never touched and never sees the setup screen.
 */
public final class EpsilonSetup {
    /** Default preferences key: "pending" = show the setup screen, "done" = shown or skipped, "upgrade" = had settings. */
    public static final String KEY_STATE = "epsilon_setup";
    public static final String PENDING = "pending";
    public static final String DONE = "done";
    public static final String UPGRADE = "upgrade";

    // Same keys as PreferenceConfiguration (kept here so the defaults are written before anything reads them)
    public static final String KEY_RESOLUTION = "list_resolution";
    public static final String KEY_FPS = "list_fps";
    public static final String KEY_BITRATE = "seekbar_bitrate_kbps";
    public static final String KEY_AUTO_BITRATE = "checkbox_pocasolta_auto_bitrate";
    public static final String KEY_VIRTUAL_DISPLAY = "checkbox_use_virtual_display";

    public static final int MAX_DEFAULT_FPS = 120;
    static final int CEILING_LOW_KBPS = 50000, CEILING_HIGH_KBPS = 80000, CEILING_STEP_KBPS = 5000;
    static final long PIXELS_LOW = 1920L * 1080, PIXELS_HIGH = 2560L * 1440;

    private EpsilonSetup() {
    }

    /**
     * Automatic bitrate's ceiling for a resolution: 50 Mbps up to 1920x1080, 80 Mbps from 2560x1440, in between in
     * proportion to the pixel count, rounded to 5 Mbps (2340x1080 -> 60, 3120x1440 -> 80). Automatic bitrate starts
     * there on a known-good LAN and only goes lower when the link struggles; with a server that can't change the
     * bitrate live it is the fixed bitrate.
     */
    public static int ceilingKbps(int width, int height) {
        long px = (long) width * height;
        if (px <= PIXELS_LOW) {
            return CEILING_LOW_KBPS;
        }
        if (px >= PIXELS_HIGH) {
            return CEILING_HIGH_KBPS;
        }
        double t = (double) (px - PIXELS_LOW) / (PIXELS_HIGH - PIXELS_LOW);
        double kbps = CEILING_LOW_KBPS + t * (CEILING_HIGH_KBPS - CEILING_LOW_KBPS);
        return (int) (Math.round(kbps / CEILING_STEP_KBPS) * CEILING_STEP_KBPS);
    }

    /** "WxH" -> ceiling; anything unreadable -> the low ceiling. */
    public static int ceilingKbps(String resolution) {
        try {
            String[] p = resolution.split("x");
            return ceilingKbps(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()));
        } catch (RuntimeException e) {
            return CEILING_LOW_KBPS;
        }
    }

    /**
     * The display's refresh rates, rounded, without duplicates, lowest first. 60 is always offered (every screen
     * shows it), and 120 too when the screen goes above it (the default for a 144 or 165 Hz screen).
     */
    public static int[] fpsChoices(float[] rates) {
        TreeSet<Integer> set = new TreeSet<>();
        if (rates != null) {
            for (float r : rates) {
                int fps = Math.round(r);
                if (fps >= 20) {
                    set.add(fps);
                }
            }
        }
        set.add(60);
        if (set.last() > MAX_DEFAULT_FPS) {
            set.add(MAX_DEFAULT_FPS);
        }
        int[] out = new int[set.size()];
        int i = 0;
        for (int v : set) {
            out[i++] = v;
        }
        return out;
    }

    /** The highest rate the display supports, up to 120 (a 144 or 165 Hz screen gets 120; a 60 Hz one 60). */
    public static int defaultFps(float[] rates) {
        int best = 0;
        for (int fps : fpsChoices(rates)) {
            if (fps <= MAX_DEFAULT_FPS && fps > best) {
                best = fps;
            }
        }
        return best > 0 ? best : MAX_DEFAULT_FPS;
    }

    /** Largest of the given sizes ({w, h} pairs) by pixel count, in landscape order ({long, short}). */
    public static int[] largestLandscape(List<int[]> sizes) {
        int[] best = null;
        for (int[] s : sizes) {
            int w = Math.max(s[0], s[1]), h = Math.min(s[0], s[1]);
            if (w <= 0 || h <= 0) {
                continue;
            }
            if (best == null || (long) w * h > (long) best[0] * best[1]) {
                best = new int[]{w, h};
            }
        }
        return best;
    }

    /** What the device's main display offers: its panel size (landscape) and its refresh rates. */
    public static final class Panel {
        public final int width, height;
        public final float[] rates;

        public Panel(int width, int height, float[] rates) {
            this.width = width;
            this.height = height;
            this.rates = rates;
        }

        public String resolution() {
            return width + "x" + height;
        }
    }

    public static Panel readPanel(Context context) {
        Display display = null;
        DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        if (dm != null) {
            display = dm.getDisplay(Display.DEFAULT_DISPLAY);
        }
        List<int[]> sizes = new ArrayList<>();
        List<Float> rateList = new ArrayList<>();
        if (display != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                for (Display.Mode m : display.getSupportedModes()) {
                    sizes.add(new int[]{m.getPhysicalWidth(), m.getPhysicalHeight()});
                    rateList.add(m.getRefreshRate());
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        // Samsung reports one 90 Hz mode with 60 only as an alternative rate
                        for (float alt : m.getAlternativeRefreshRates()) {
                            rateList.add(alt);
                        }
                    }
                }
            }
            if (sizes.isEmpty()) {
                DisplayMetrics metrics = new DisplayMetrics();
                display.getRealMetrics(metrics);
                sizes.add(new int[]{metrics.widthPixels, metrics.heightPixels});
                rateList.add(display.getRefreshRate());
            }
        }
        int[] size = largestLandscape(sizes);
        if (size == null) {
            size = new int[]{1920, 1080};
        }
        float[] rates = new float[rateList.size()];
        for (int i = 0; i < rates.length; i++) {
            rates[i] = rateList.get(i);
        }
        return new Panel(size[0], size[1], rates);
    }

    /**
     * Called once at app start, before anything reads or writes preferences. Fresh install: writes the defaults and
     * marks the setup screen pending. Existing preferences: only marks the install as an upgrade.
     */
    public static void initIfFresh(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        if (prefs.contains(KEY_STATE)) {
            return;
        }
        if (!prefs.getAll().isEmpty()) {
            prefs.edit().putString(KEY_STATE, UPGRADE).apply();
            LimeLog.info("Epsilon: existing settings kept (no first-run setup)");
            return;
        }
        Panel panel = readPanel(context);
        int fps = defaultFps(panel.rates);
        int kbps = ceilingKbps(panel.width, panel.height);
        prefs.edit()
                .putString(KEY_RESOLUTION, panel.resolution())
                .putString(KEY_FPS, Integer.toString(fps))
                .putInt(KEY_BITRATE, kbps)
                .putBoolean(KEY_AUTO_BITRATE, true)
                .putBoolean(KEY_VIRTUAL_DISPLAY, true)
                .putString(KEY_STATE, PENDING)
                .apply();
        LimeLog.info("Epsilon: fresh install defaults " + panel.resolution() + " " + fps + " fps, ceiling " + kbps + " kbps");
    }

    public static boolean isPending(Context context) {
        return PENDING.equals(PreferenceManager.getDefaultSharedPreferences(context).getString(KEY_STATE, null));
    }

    /** Saves the setup screen's choices (null keeps what is saved) and marks it done. */
    public static void finish(Context context, String resolution, Integer fps, Integer kbps, Boolean auto) {
        SharedPreferences.Editor e = PreferenceManager.getDefaultSharedPreferences(context).edit();
        if (resolution != null) {
            e.putString(KEY_RESOLUTION, resolution);
        }
        if (fps != null) {
            e.putString(KEY_FPS, Integer.toString(fps));
        }
        if (kbps != null) {
            e.putInt(KEY_BITRATE, kbps);
        }
        if (auto != null) {
            e.putBoolean(KEY_AUTO_BITRATE, auto);
        }
        e.putString(KEY_STATE, DONE).apply();
    }
}
