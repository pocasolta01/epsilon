package com.limelight.utils;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import com.limelight.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.time.Instant;
import java.util.TimeZone;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class GlassTest {
    private static boolean night(String utc, String zone) {
        return GlassMath.clockNight(Instant.parse(utc).toEpochMilli(), TimeZone.getTimeZone(zone));
    }

    @Test
    public void nightFollowsTheSunOfTheTimeZone() {
        // Palma, 21 December: sun up about 8:07 to 17:28 (UTC+1); 21 June: about 6:24 to 21:20 (UTC+2)
        assertTrue(night("2026-12-21T06:50:00Z", "Europe/Madrid"));
        assertFalse(night("2026-12-21T07:25:00Z", "Europe/Madrid"));
        assertFalse(night("2026-12-21T16:10:00Z", "Europe/Madrid"));
        assertTrue(night("2026-12-21T16:50:00Z", "Europe/Madrid"));
        assertFalse(night("2026-06-21T19:00:00Z", "Europe/Madrid"));
        assertTrue(night("2026-06-21T19:40:00Z", "Europe/Madrid"));
        for (String z : new String[]{"America/New_York", "America/Los_Angeles", "Asia/Tokyo", "Australia/Sydney", "Europe/London", "UTC"}) {
            long noon = Instant.parse("2026-03-21T12:00:00Z").toEpochMilli() - TimeZone.getTimeZone(z).getRawOffset();
            assertFalse(z, GlassMath.clockNight(noon, TimeZone.getTimeZone(z)));
            assertTrue(z, GlassMath.clockNight(noon + 43200000L, TimeZone.getTimeZone(z)));
        }
    }

    /** Text on every kind of glass, day and night, over the lightest and the darkest thing that can be behind it. */
    @Test
    public void textCanBeRead() {
        for (boolean night : new boolean[]{false, true}) {
            Configuration cfg = new Configuration(RuntimeEnvironment.getApplication().getResources().getConfiguration());
            cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                    | (night ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
            Context c = RuntimeEnvironment.getApplication().createConfigurationContext(cfg);
            assertEquals(night, GlassCard.isNight(c.getResources()));
            int ink = color(c, R.color.glass_ink_on), sub = color(c, R.color.glass_sub_on), accent = color(c, R.color.glass_accent);
            int card = night ? GlassCard.NIGHT : GlassCard.DAY, i = night ? 1 : 0;
            assertEquals(card, color(c, R.color.glass_solid));
            for (int sky : new int[]{color(c, R.color.glass_sky_top), color(c, R.color.glass_sky_mid), color(c, R.color.glass_sky_bottom)}) {
                check("sky night=" + night, sky, ink, sub, accent);
                check("card night=" + night, GlassMath.over(card, GlassCard.CARD[i], sky), ink, sub, accent);
            }
            for (int video : new int[]{0xFF000000, 0xFFFFFFFF}) {
                check("stream night=" + night, GlassMath.over(card, GlassCard.SOLID[i], video), ink, sub, accent);
            }
            assertTrue(GlassMath.contrast(color(c, R.color.glass_on_accent), accent) >= 4.5);
            assertTrue(GlassMath.contrast(color(c, R.color.glass_on_soft), color(c, R.color.glass_soft)) >= 7);
            assertTrue(GlassMath.contrast(ink, color(c, R.color.glass_field)) >= 7);
        }
    }

    /** Dark whatever the time, unless Settings says otherwise; and the menu's own context really gets that look. */
    @Test
    public void streamMenusAreDarkUnlessSet() {
        Context app = RuntimeEnvironment.getApplication();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(app);
        prefs.edit().clear().commit();
        for (String look : new String[]{null, "dark", "light", "clock", "something else"}) {
            prefs.edit().putString("stream_menu_look", look).commit();
            boolean night = "clock".equals(look) ? Glass.night() : !"light".equals(look);
            assertEquals(look, night, GlassCard.isNight(Glass.stream(app).getResources()));
        }
        String[] values = app.getResources().getStringArray(R.array.stream_menu_look_values);
        assertArrayEquals(new String[]{"dark", "clock", "light"}, values);
        assertEquals(values.length, app.getResources().getStringArray(R.array.stream_menu_look_names).length);
    }

    private static int color(Context c, int id) {
        return ContextCompat.getColor(c, id);
    }

    private static void check(String where, int under, int ink, int sub, int accent) {
        assertTrue(where + " text " + GlassMath.contrast(ink, under), GlassMath.contrast(ink, under) >= 7);
        assertTrue(where + " second " + GlassMath.contrast(sub, under), GlassMath.contrast(sub, under) >= 4.5);
        assertTrue(where + " accent " + GlassMath.contrast(accent, under), GlassMath.contrast(accent, under) >= 4.5);
    }
}
