package com.limelight.profiles;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.Configuration;

import androidx.preference.ListPreference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.test.core.app.ApplicationProvider;

import com.limelight.EditProfileActivity;
import com.limelight.R;
import com.limelight.TestLogSuppressor;
import com.limelight.preferences.ChoiceNotes;
import com.limelight.preferences.StreamSettings;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Locale;

/** The line under each choice: none missing in a list that has them, in English and Spanish, and the choices as before. */
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
@RunWith(RobolectricTestRunner.class)
public class ChoiceNotesTest {
    private static final Object[][] LISTS = {
            {"pocasolta_auto_favour", R.array.pocasolta_favour_names, R.array.pocasolta_favour_values},
            {"frame_pacing", R.array.video_frame_pacing_names, R.array.video_frame_pacing_values},
            {"vsync_present", R.array.vsync_present_names, R.array.vsync_present_values},
            {"smoothing_buffer", R.array.smoothing_buffer_names, R.array.smoothing_buffer_values},
            {"list_video_scale_mode", R.array.video_scale_mode_names, R.array.video_scale_mode_values},
            {"render_mode_list", R.array.render_mode_names, R.array.render_mode_values},
            {"list_audio_config", R.array.audio_config_names, R.array.audio_config_values},
            {"mouse_mode_list", R.array.mouse_mode_names, R.array.mouse_mode_values},
            {"video_format", R.array.video_format_names, R.array.video_format_values},
    };

    private Context context;

    @BeforeClass
    public static void suppressLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        ProfilesManager.instance = null;
        ProfilesManager.getInstance().load(context);
    }

    @Test
    public void everyChoiceHasItsLineInBothLanguages() {
        Configuration c = new Configuration(context.getResources().getConfiguration());
        c.setLocale(new Locale("es"));
        Context es = context.createConfigurationContext(c);
        for (Object[] l : LISTS) {
            for (String value : context.getResources().getStringArray((Integer) l[2])) {
                String en = ChoiceNotes.note(context, (String) l[0], value), spanish = ChoiceNotes.note(es, (String) l[0], value);
                assertNotNull(l[0] + "=" + value, en);
                assertNotEquals("not translated: " + l[0] + "=" + value, en, spanish);
                assertTrue(en + spanish, !en.contains("\n") && !spanish.contains("\n") && !en.contains("%1$s"));
            }
        }
    }

    private void check(PreferenceFragmentCompat f) {
        for (Object[] l : LISTS) {
            ListPreference p = f.findPreference((String) l[0]);
            String[] names = context.getResources().getStringArray((Integer) l[1]);
            String[] values = context.getResources().getStringArray((Integer) l[2]);
            assertArrayEquals("saved values of " + l[0], values, p.getEntryValues());
            assertEquals(names.length, p.getEntries().length);
            for (int i = 0; i < names.length; i++) {
                assertEquals(names[i] + "\n" + ChoiceNotes.note(context, (String) l[0], values[i]), p.getEntries()[i].toString());
            }
        }
    }

    @Test
    public void settingsShowThem() {
        StreamSettings a = Robolectric.buildActivity(StreamSettings.class).setup().get();
        check((PreferenceFragmentCompat) a.getSupportFragmentManager().findFragmentById(R.id.stream_settings));
    }

    @Test
    public void profileEditorShowsThem() {
        EditProfileActivity a = Robolectric.buildActivity(EditProfileActivity.class).setup().get();
        for (androidx.fragment.app.Fragment f : a.getSupportFragmentManager().getFragments()) {
            if (f instanceof PreferenceFragmentCompat) {
                check((PreferenceFragmentCompat) f);
                return;
            }
        }
        throw new AssertionError("no settings in the profile editor");
    }
}
