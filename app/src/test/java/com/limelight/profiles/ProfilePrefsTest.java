package com.limelight.profiles;

import static org.junit.Assert.*;

import com.google.gson.Gson;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class ProfilePrefsTest {
    private static Map<String, Object> main() {
        Map<String, Object> m = new HashMap<>();
        m.put("fps", "120");
        m.put("bitrate", 50000);
        m.put("hdr", false);
        return m;
    }

    private static Map<String, Object> throughJson(Map<String, Object> m) {
        Gson g = new Gson();
        return g.fromJson(g.toJson(m), new com.google.gson.reflect.TypeToken<Map<String, Object>>() { }.getType());
    }

    @Test
    public void aNewProfileHoldsNothing() {
        ProfilePrefs p = new ProfilePrefs(main(), null);
        assertTrue(p.changes().isEmpty());
        assertEquals("120", p.getString("fps", ""));
    }

    @Test
    public void onlyWhatIsChangedIsKept() {
        ProfilePrefs p = new ProfilePrefs(main(), null);
        p.edit().putInt("bitrate", 20000).putString("fps", "120").apply();
        assertEquals(Collections.singletonMap("bitrate", (Object) 20000), p.changes());
        p.edit().putInt("bitrate", 50000).apply();   // back to main's value: follows main again
        assertTrue(p.changes().isEmpty());
    }

    @Test
    public void aStoredValueEqualToMainStaysItsOwn() {
        // The profile asked for 50 Mbps when main had 80; main is 50 now. Opening and saving must not change that.
        Map<String, Object> own = throughJson(Collections.singletonMap("bitrate", 50000));
        assertEquals(1, new ProfilePrefs(main(), own).changes().size());
    }

    @Test
    public void defaultsFilledInByTheScreenAreNotChanges() {
        ProfilePrefs p = new ProfilePrefs(main(), Collections.singletonMap("fps", "60"));
        p.beginLoad();
        p.edit().putString("new_setting", "auto").putBoolean("hdr", true).putString("fps", "60.0").apply();
        p.endLoad();
        assertEquals(Collections.singletonMap("fps", (Object) "60.0"), p.changes());
        assertEquals("auto", p.getString("new_setting", ""));
        p.edit().putString("new_setting", "on").apply();
        assertEquals("on", p.changes().get("new_setting"));
        p.edit().putString("new_setting", "auto").apply();
        assertFalse(p.changes().containsKey("new_setting"));
    }

    @Test
    public void resetToMain() {
        int[] calls = {0};
        ProfilePrefs p = new ProfilePrefs(main(), null);
        p.setOnChange(() -> calls[0]++);
        p.edit().putString("fps", "60").putBoolean("hdr", true).apply();
        p.followMain(Collections.singletonList("fps"));
        assertEquals("120", p.getString("fps", ""));
        assertEquals(Collections.singleton("hdr"), p.changedKeys());
        p.followMain(p.changedKeys());
        assertTrue(p.changes().isEmpty());
        assertEquals(3, calls[0]);
    }

    @Test
    public void migrationDropsOnlyWhatEqualsMain() {
        Map<String, Object> full = main();
        full.put("fps", "60");
        full.put("only_here", 5);
        Map<String, Object> left = ProfilePrefs.onlyChanges(main(), throughJson(full));   // 50000 is 50000.0 by now
        assertEquals(2, left.size());
        assertEquals("60", left.get("fps"));
        assertEquals(5.0, left.get("only_here"));
        // What the stream reads is the same as before
        Map<String, Object> read = new HashMap<>(main());
        read.putAll(left);
        for (String k : full.keySet()) {
            assertTrue(k, ProfilePrefs.same(full.get(k), read.get(k)));
        }
    }
}
