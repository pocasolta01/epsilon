package com.limelight.utils;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;

/** Epsilon: fresh-install defaults and the first-run setup's state. */
@RunWith(RobolectricTestRunner.class)
public class EpsilonSetupTest {
    private Context context;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        prefs = PreferenceManager.getDefaultSharedPreferences(context);
        prefs.edit().clear().commit();
    }

    @Test
    public void ceilingByResolution() {
        assertEquals(50000, EpsilonSetup.ceilingKbps(1280, 720));
        assertEquals(50000, EpsilonSetup.ceilingKbps(1920, 1080));
        assertEquals(60000, EpsilonSetup.ceilingKbps(2340, 1080)); // Galaxy A16
        assertEquals(80000, EpsilonSetup.ceilingKbps(2560, 1440));
        assertEquals(80000, EpsilonSetup.ceilingKbps(3120, 1440)); // S26 Ultra
        assertEquals(80000, EpsilonSetup.ceilingKbps(2960, 1848)); // Tab S10 Ultra
        assertEquals(65000, EpsilonSetup.ceilingKbps(2400, 1200));
        assertEquals(60000, EpsilonSetup.ceilingKbps("2340x1080"));
        assertEquals(50000, EpsilonSetup.ceilingKbps("Native"));
        for (int w = 1000; w <= 4000; w += 37) {
            int k = EpsilonSetup.ceilingKbps(w, w / 2);
            assertTrue(k >= 50000 && k <= 80000 && k % 5000 == 0);
        }
    }

    @Test
    public void frameRates() {
        assertArrayEquals(new int[]{60, 90}, EpsilonSetup.fpsChoices(new float[]{60.0f, 90.0f, 59.94f, 90.01f}));
        assertEquals(90, EpsilonSetup.defaultFps(new float[]{60f, 90f}));
        assertEquals(120, EpsilonSetup.defaultFps(new float[]{60f, 120f, 144f, 165f}));
        assertEquals(60, EpsilonSetup.defaultFps(new float[]{60f}));
        assertEquals(120, EpsilonSetup.defaultFps(new float[]{144f}));
        assertArrayEquals(new int[]{60}, EpsilonSetup.fpsChoices(new float[0]));
        assertArrayEquals(new int[]{60, 90}, EpsilonSetup.fpsChoices(new float[]{90f}));
        assertArrayEquals(new int[]{60, 120, 144}, EpsilonSetup.fpsChoices(new float[]{144f}));
    }

    @Test
    public void largestModeInLandscape() {
        int[] s = EpsilonSetup.largestLandscape(Arrays.asList(new int[]{1080, 2340}, new int[]{720, 1560}, new int[]{1440, 3120}));
        assertArrayEquals(new int[]{3120, 1440}, s);
        assertNull(EpsilonSetup.largestLandscape(Arrays.asList(new int[]{0, 0})));
    }

    @Test
    public void freshInstallGetsDefaultsAndSetup() {
        EpsilonSetup.initIfFresh(context);
        assertTrue(EpsilonSetup.isPending(context));
        EpsilonSetup.Panel panel = EpsilonSetup.readPanel(context);
        assertEquals(panel.resolution(), prefs.getString(EpsilonSetup.KEY_RESOLUTION, null));
        assertEquals(Integer.toString(EpsilonSetup.defaultFps(panel.rates)), prefs.getString(EpsilonSetup.KEY_FPS, null));
        assertEquals(EpsilonSetup.ceilingKbps(panel.width, panel.height), prefs.getInt(EpsilonSetup.KEY_BITRATE, 0));
        assertTrue(prefs.getBoolean(EpsilonSetup.KEY_AUTO_BITRATE, false));
        assertTrue(prefs.getBoolean(EpsilonSetup.KEY_VIRTUAL_DISPLAY, false));

        // A second start changes nothing; Done saves the choices and ends the setup
        prefs.edit().putString(EpsilonSetup.KEY_FPS, "30").commit();
        EpsilonSetup.initIfFresh(context);
        assertEquals("30", prefs.getString(EpsilonSetup.KEY_FPS, null));
        EpsilonSetup.finish(context, "1920x1080", 60, 45000, false);
        assertFalse(EpsilonSetup.isPending(context));
        assertEquals("1920x1080", prefs.getString(EpsilonSetup.KEY_RESOLUTION, null));
        assertEquals("60", prefs.getString(EpsilonSetup.KEY_FPS, null));
        assertEquals(45000, prefs.getInt(EpsilonSetup.KEY_BITRATE, 0));
        assertFalse(prefs.getBoolean(EpsilonSetup.KEY_AUTO_BITRATE, true));
    }

    @Test
    public void upgradeKeepsSettingsAndSkipsSetup() {
        prefs.edit().putString(EpsilonSetup.KEY_RESOLUTION, "1280x720").putInt(EpsilonSetup.KEY_BITRATE, 10000)
                .putBoolean(EpsilonSetup.KEY_VIRTUAL_DISPLAY, false).commit();
        EpsilonSetup.initIfFresh(context);
        assertFalse(EpsilonSetup.isPending(context));
        assertEquals(EpsilonSetup.UPGRADE, prefs.getString(EpsilonSetup.KEY_STATE, null));
        assertEquals("1280x720", prefs.getString(EpsilonSetup.KEY_RESOLUTION, null));
        assertEquals(10000, prefs.getInt(EpsilonSetup.KEY_BITRATE, 0));
        assertFalse(prefs.getBoolean(EpsilonSetup.KEY_VIRTUAL_DISPLAY, true));
        assertFalse(prefs.contains(EpsilonSetup.KEY_FPS));
    }

    @Test
    public void skipKeepsDefaults() {
        EpsilonSetup.initIfFresh(context);
        String res = prefs.getString(EpsilonSetup.KEY_RESOLUTION, null);
        EpsilonSetup.finish(context, null, null, null, null);
        assertFalse(EpsilonSetup.isPending(context));
        assertEquals(res, prefs.getString(EpsilonSetup.KEY_RESOLUTION, null));
    }
}
