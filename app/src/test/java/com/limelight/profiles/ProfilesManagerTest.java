package com.limelight.profiles;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.robolectric.annotation.Config;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.util.UUID;

import static org.junit.Assert.*;

import com.limelight.TestLogSuppressor;

@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
@RunWith(RobolectricTestRunner.class)
public class ProfilesManagerTest {
    private Context context;
    private ProfilesManager manager;
    private File profilesDir;

    @BeforeClass
    public static void suppressInvalidIdLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        ProfilesManager.instance = null; // Reset the singleton before each test
        context = ApplicationProvider.getApplicationContext();
        profilesDir = new File(context.getFilesDir(), "profiles");
        deleteRecursively(profilesDir);
        manager = ProfilesManager.getInstance();
        manager.load(context);
    }

    @After
    public void tearDown() {
        deleteRecursively(profilesDir);
    }

    /** Epsilon build 13: what is picked in the in-stream Bitrate menu is there in the next stream. */
    @Test
    public void settingChangedDuringAStreamIsKept() {
        android.content.SharedPreferences main = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context);
        main.edit().clear().putString("pocasolta_auto_favour", "latency").putInt("seekbar_bitrate_kbps", 50000).commit();

        manager.saveSetting(context, "pocasolta_auto_favour", "balanced");   // no profile: the main settings
        assertEquals("balanced", main.getString("pocasolta_auto_favour", null));

        SettingsProfile p = new SettingsProfile(UUID.randomUUID(), "Away", 0, 0, null);
        manager.add(p);
        manager.setActive(p.getUuid());
        manager.saveSetting(context, "pocasolta_auto_favour", "quality");    // a profile: its own, main unchanged
        manager.saveSetting(context, "seekbar_bitrate_kbps", 30000);
        assertEquals("balanced", main.getString("pocasolta_auto_favour", null));

        ProfilesManager.instance = null;   // the app starts again
        manager = ProfilesManager.getInstance();
        manager.load(context);
        android.content.SharedPreferences next = manager.getOverlayingSharedPreferences(context);
        assertEquals("quality", next.getString("pocasolta_auto_favour", null));
        assertEquals(30000, next.getInt("seekbar_bitrate_kbps", 0));

        manager.saveSetting(context, "pocasolta_auto_favour", "balanced");   // the same as main: follows main again
        assertFalse(manager.getActive().getOptions().containsKey("pocasolta_auto_favour"));
    }

    /** Epsilon build 13: a file from an older build, once. */
    @Test
    public void oldFullCopiesFollowMainAfterTheUpdate() throws Exception {
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).edit().clear()
                .putString("list_fps", "120").putInt("seekbar_bitrate_kbps", 50000).commit();
        String id = "11111111-2222-3333-4444-555555555555";
        String json = "{\"profiles\":[{\"uuid\":\"" + id + "\",\"name\":\"Old\",\"options\":"
                + "{\"list_fps\":\"60\",\"seekbar_bitrate_kbps\":50000}}],\"activeProfileId\":\"" + id + "\"}";
        assertTrue(profilesDir.exists() || profilesDir.mkdirs());
        File file = new File(profilesDir, "profiles.json");
        java.nio.file.Files.write(file.toPath(), json.getBytes("UTF-8"));

        assertTrue(manager.load(context));
        assertEquals(java.util.Collections.singletonMap("list_fps", (Object) "60"), manager.getActive().getOptions());
        assertEquals(json, new String(java.nio.file.Files.readAllBytes(new File(profilesDir, "profiles-before-13.json").toPath()), "UTF-8"));

        // main changes: the profile follows, except where it has its own value
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putString("list_fps", "90").putInt("seekbar_bitrate_kbps", 80000).commit();
        android.content.SharedPreferences now = manager.getOverlayingSharedPreferences(context);
        assertEquals("60", now.getString("list_fps", ""));
        assertEquals(80000, now.getInt("seekbar_bitrate_kbps", 0));

        // only once: a value that happens to equal main's later stays the profile's own
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).edit().putString("list_fps", "60").commit();
        assertTrue(manager.load(context));
        assertEquals(1, manager.getActive().getOptions().size());
    }

    @Test
    public void addAndRetrieveProfile() {
        SettingsProfile p = new SettingsProfile(UUID.randomUUID(), "Test", System.currentTimeMillis(), System.currentTimeMillis(), null);
        manager.add(p);
        assertEquals(1, manager.getProfiles().size());
        assertEquals(p.getUuid(), manager.getProfiles().get(0).getUuid());
    }

    @Test
    public void setActivePersists() {
        SettingsProfile p = new SettingsProfile(UUID.randomUUID(), "Active", System.currentTimeMillis(), System.currentTimeMillis(), null);
        manager.add(p);
        manager.setActive(p.getUuid());
        // Reload from disk to verify persistence
        ProfilesManager fresh = ProfilesManager.getInstance();
        fresh.load(context);
        assertNotNull(fresh.getActive());
        assertEquals(p.getUuid(), fresh.getActive().getUuid());
    }

    @Test
    public void updateAndSaveProfile() {
        SettingsProfile p = new SettingsProfile(UUID.randomUUID(), "Original", System.currentTimeMillis(), System.currentTimeMillis(), null);
        manager.add(p);
        p.setName("Updated");
        manager.update(p);

        ProfilesManager fresh = ProfilesManager.getInstance();
        fresh.load(context);
        assertEquals("Updated", fresh.getProfiles().get(0).getName());
    }

    @Test
    public void deleteProfile() {
        SettingsProfile p = new SettingsProfile(UUID.randomUUID(), "ToDelete", System.currentTimeMillis(), System.currentTimeMillis(), null);
        manager.add(p);
        assertEquals(1, manager.getProfiles().size());

        manager.delete(p.getUuid());
        assertEquals(0, manager.getProfiles().size());
    }

    @Test
    public void deleteActiveProfile_resetsActive() {
        SettingsProfile p = new SettingsProfile(UUID.randomUUID(), "ActiveToDelete", System.currentTimeMillis(), System.currentTimeMillis(), null);
        manager.add(p);
        manager.setActive(p.getUuid());
        assertNotNull(manager.getActive());

        manager.delete(p.getUuid());
        assertNull(manager.getActive());

        // Verify persistence
        ProfilesManager fresh = ProfilesManager.getInstance();
        fresh.load(context);
        assertNull(fresh.getActive());
    }

    private void deleteRecursively(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            for (File c : f.listFiles()) {
                deleteRecursively(c);
            }
        }
        f.delete();
    }
}