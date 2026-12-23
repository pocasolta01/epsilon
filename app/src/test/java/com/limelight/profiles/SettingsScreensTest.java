package com.limelight.profiles;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.Configuration;

import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;

import com.limelight.EditProfileActivity;
import com.limelight.R;
import com.limelight.TestLogSuppressor;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.preferences.StreamSettings;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
@RunWith(RobolectricTestRunner.class)
public class SettingsScreensTest {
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

    /** Android rebuilds a screen after a display size change or when it was closed in the background: it crashed. */
    @Test
    public void settingsCanBeRebuilt() {
        ActivityController<StreamSettings> c = Robolectric.buildActivity(StreamSettings.class).setup();
        c.recreate();
        assertNotNull(c.get().getSupportFragmentManager().findFragmentById(R.id.stream_settings));
    }

    @Test
    public void profileEditorKeepsWhatWasChangedWhenRebuilt() {
        ActivityController<EditProfileActivity> c = Robolectric.buildActivity(EditProfileActivity.class).setup();
        c.get().getInMemoryPrefs().edit().putInt(PreferenceConfiguration.BITRATE_PREF_STRING, 12500).apply();
        c.recreate();
        assertEquals(12500, c.get().getInMemoryPrefs().getInt(PreferenceConfiguration.BITRATE_PREF_STRING, 0));
        assertTrue(c.get().getInMemoryPrefs().changedKeys().contains(PreferenceConfiguration.BITRATE_PREF_STRING));
    }

    /** The screen saved one key and the code read another, so this setting never did anything. */
    @Test
    public void joyConSettingIsRead() {
        PreferenceManager.setDefaultValues(context, R.xml.preferences, true);
        assertFalse(PreferenceConfiguration.readPreferences(context).enableJoyConFix);
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean("checkbox_enable_joyconfix", true).apply();
        assertTrue(PreferenceConfiguration.readPreferences(context).enableJoyConFix);
    }

    private static final Pattern ARG = Pattern.compile("%(?:\\d+\\$)?(?:\\.\\d+)?[sdf]");

    private static List<String> args(String s) {
        List<String> out = new ArrayList<>();
        for (Matcher m = ARG.matcher(s); m.find(); ) {
            out.add(m.group());
        }
        java.util.Collections.sort(out);
        return out;
    }

    /** A wrong %1$s in a translation closes the app when that text is shown. */
    @Test
    public void spanishTextsTakeTheSameValues() throws Exception {
        Configuration cfg = new Configuration(context.getResources().getConfiguration());
        cfg.setLocale(new Locale("es"));
        Context es = context.createConfigurationContext(cfg);
        cfg = new Configuration(cfg);
        cfg.setLocale(Locale.ENGLISH);
        Context en = context.createConfigurationContext(cfg);
        assertEquals("Menú rápido", es.getString(R.string.quick_menu_title));
        for (Field f : R.string.class.getFields()) {
            int id = f.getInt(null);
            assertEquals(f.getName(), args(en.getString(id)), args(es.getString(id)));
        }
    }
}
