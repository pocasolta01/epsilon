package com.limelight.profiles;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.ListPreference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;

import com.limelight.EditProfileActivity;
import com.limelight.R;
import com.limelight.TestLogSuppressor;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.preferences.StreamSettings;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Up to version 15 four frame pacing choices did the same; now they are one, "Default", whatever was saved. */
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
@RunWith(RobolectricTestRunner.class)
public class FramePacingMergeTest {
    private static final String KEY = "frame_pacing";
    private static final String[][] SAVED = {   // saved by 15, saved from now on, its name
            {"latency", "latency", "Default"}, {"balanced", "latency", "Default"}, {"cap-fps", "latency", "Default"},
            {"smoothness", "latency", "Default"}, {"warp", "warp", "Warp Drive (Experimental)"}, {"warp2", "warp2", "Warp 2 (Experimental)"}};

    private Context context;
    private SharedPreferences main;
    private File file;

    @BeforeClass
    public static void suppressLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        main = PreferenceManager.getDefaultSharedPreferences(context);
        main.edit().clear().commit();
        file = new File(context.getFilesDir(), "profiles/profiles.json");
        file.delete();
        ProfilesManager.instance = null;
    }

    @After
    public void tearDown() {
        file.delete();
    }

    /** As the app starts: the profiles are read from the file, then the old choices are merged. */
    private static ProfilesManager start(Context context) {
        ProfilesManager.instance = null;
        ProfilesManager m = ProfilesManager.getInstance();
        assertTrue(m.load(context));
        m.mergeFramePacing(context);
        return m;
    }

    private SettingsProfile saveProfile(String pacing) {
        Map<String, Object> own = new HashMap<>();
        own.put("seekbar_bitrate_kbps", 12500);
        if (pacing != null) {
            own.put(KEY, pacing);
        }
        SettingsProfile p = new SettingsProfile(UUID.randomUUID(), "Away", 0, 0, own);
        ProfilesManager m = ProfilesManager.getInstance();
        m.load(context);
        m.add(p);
        m.setActive(p.getUuid());
        return p;
    }

    private static String marked(ListPreference p, String value) {
        assertEquals(value, p.getValue());
        return p.getEntry().toString().split("\n")[0];
    }

    private static int warp(PreferenceConfiguration c) {
        return c.framePacingWarpFactor;
    }

    @Test
    public void mainSettings() {
        for (String[] s : SAVED) {
            main.edit().clear().putString(KEY, s[0]).putInt("seekbar_bitrate_kbps", 50000).commit();
            int before = warp(PreferenceConfiguration.readPreferences(context));
            start(context);
            assertEquals(s[0], s[1], main.getString(KEY, null));
            assertEquals(50000, main.getInt("seekbar_bitrate_kbps", 0));
            assertEquals(before, warp(PreferenceConfiguration.readPreferences(context)));
            assertEquals(s[0].equals("warp") ? 2 : s[0].equals("warp2") ? 4 : 0, before);

            StreamSettings a = Robolectric.buildActivity(StreamSettings.class).setup().get();
            PreferenceFragmentCompat f = (PreferenceFragmentCompat) a.getSupportFragmentManager().findFragmentById(R.id.stream_settings);
            assertEquals(s[0], s[2], marked(f.findPreference(KEY), s[1]));
        }
    }

    @Test
    public void nothingSavedStaysSo() {
        start(context);
        assertFalse(main.contains(KEY));
    }

    @Test
    public void profileKeepsItsOwn() throws Exception {
        for (String mainValue : new String[]{"latency", "smoothness", "warp"}) {
            for (String[] s : SAVED) {
                setUp();
                main.edit().putString(KEY, mainValue).commit();
                SettingsProfile p = saveProfile(s[0]);
                String saved = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);

                ProfilesManager m = start(context);
                assertEquals(s[1], m.getActive().getOptions().get(KEY));   // its own, also when main has the same
                assertEquals(2, m.getActive().getOptions().size());
                assertEquals(s[0].equals("warp") ? 2 : s[0].equals("warp2") ? 4 : 0, warp(PreferenceConfiguration.readPreferences(context)));
                assertEquals("the file waits for the next save", saved, new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));

                EditProfileActivity a = Robolectric.buildActivity(EditProfileActivity.class,
                        new android.content.Intent().putExtra("profileUuid", p.getUuid().toString())).setup().get();
                PreferenceFragmentCompat f = (PreferenceFragmentCompat) a.getSupportFragmentManager().findFragmentById(R.id.preferences_container);
                assertEquals(s[2], marked(f.findPreference(KEY), s[1]));
                assertTrue(a.getInMemoryPrefs().changedKeys().contains(KEY));

                assertTrue(m.save(context));
                assertEquals(s[1], start(context).getActive().getOptions().get(KEY));
            }
        }
    }

    @Test
    public void profileWithoutOneFollowsMain() {
        main.edit().putString(KEY, "cap-fps").commit();
        saveProfile(null);
        ProfilesManager m = start(context);
        assertFalse(m.getActive().getOptions().containsKey(KEY));
        assertEquals("latency", PreferenceConfiguration.getSelectedFramePacingName(context));
    }

    /** "Never drop frames", from before these choices existed. */
    @Test
    public void olderSetting() {
        for (boolean never : new boolean[]{true, false}) {
            main.edit().clear().putBoolean("checkbox_disable_frame_drop", never).commit();
            start(context);
            PreferenceConfiguration.readPreferences(context);
            assertEquals("latency", main.getString(KEY, null));
            assertFalse(main.contains("checkbox_disable_frame_drop"));
        }
    }
}
