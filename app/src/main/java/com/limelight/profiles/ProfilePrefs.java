package com.limelight.profiles;

import android.content.SharedPreferences;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Epsilon build 13: the settings of a profile being edited. A profile holds only what was changed in it; everything
 * else follows the main settings, also when those change later.
 *
 * Reads give the profile's own value, else the main one. A write makes the setting the profile's own, unless it is
 * what main has: then it follows main again. Writes between {@link #beginLoad} and {@link #endLoad} are the settings
 * screen filling in defaults, not the user: they never become the profile's own.
 */
public class ProfilePrefs implements SharedPreferences {
    private final Map<String, Object> main = new HashMap<>();
    private final Map<String, Object> own = new LinkedHashMap<>();
    private boolean loading;
    private Runnable onChange;

    public ProfilePrefs(Map<String, ?> mainSettings, Map<String, ?> profileOptions) {
        main.putAll(mainSettings);
        if (profileOptions != null) {
            for (Map.Entry<String, ?> e : profileOptions.entrySet()) {
                if (e.getValue() != null) {
                    own.put(e.getKey(), e.getValue());
                }
            }
        }
    }

    /** Equal as settings: numbers by value (profiles.json gives every number back as a Double), sets in any order. */
    public static boolean same(Object a, Object b) {
        if (a == null || b == null) {
            return a == b;
        }
        if (a instanceof Number && b instanceof Number) {
            return ((Number) a).doubleValue() == ((Number) b).doubleValue();
        }
        if (a instanceof Collection && b instanceof Collection) {
            return new HashSet<>((Collection<?>) a).equals(new HashSet<>((Collection<?>) b));
        }
        return a.equals(b);
    }

    /** A full copy made by an older build: only what differs from main (a setting main doesn't have is kept). */
    public static Map<String, Object> onlyChanges(Map<String, ?> main, Map<String, ?> options) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, ?> e : options.entrySet()) {
            if (e.getValue() != null && !(main.containsKey(e.getKey()) && same(main.get(e.getKey()), e.getValue()))) {
                out.put(e.getKey(), e.getValue());
            }
        }
        return out;
    }

    /** Called after each change by the user. */
    public void setOnChange(Runnable r) {
        onChange = r;
    }

    public void beginLoad() {
        loading = true;
    }

    public void endLoad() {
        loading = false;
    }

    /** What to save in the profile. */
    public Map<String, Object> changes() {
        return new LinkedHashMap<>(own);
    }

    /** Settings that are the profile's own. */
    public Set<String> changedKeys() {
        return new TreeSet<>(own.keySet());
    }

    public Object mainValue(String key) {
        return main.get(key);
    }

    /** These settings follow main again. */
    public void followMain(Collection<String> keys) {
        if (own.keySet().removeAll(new HashSet<>(keys))) {
            changed();
        }
    }

    private void changed() {
        if (onChange != null && !loading) {
            onChange.run();
        }
    }

    private Object value(String key) {
        return own.containsKey(key) ? own.get(key) : main.get(key);
    }

    @Override
    public Map<String, ?> getAll() {
        Map<String, Object> all = new HashMap<>(main);
        all.putAll(own);
        return all;
    }

    @Override
    public String getString(String key, String defValue) {
        Object v = value(key);
        return v instanceof String ? (String) v : defValue;
    }

    @Override
    public int getInt(String key, int defValue) {
        Object v = value(key);
        return v instanceof Number ? ((Number) v).intValue() : defValue;
    }

    @Override
    public long getLong(String key, long defValue) {
        Object v = value(key);
        return v instanceof Number ? ((Number) v).longValue() : defValue;
    }

    @Override
    public float getFloat(String key, float defValue) {
        Object v = value(key);
        return v instanceof Number ? ((Number) v).floatValue() : defValue;
    }

    @Override
    public boolean getBoolean(String key, boolean defValue) {
        Object v = value(key);
        return v instanceof Boolean ? (Boolean) v : defValue;
    }

    @Override
    public Set<String> getStringSet(String key, Set<String> defValues) {
        Object v = value(key);
        if (!(v instanceof Collection)) {
            return defValues;
        }
        Set<String> set = new HashSet<>();
        for (Object o : (Collection<?>) v) {
            set.add(String.valueOf(o));
        }
        return set;
    }

    @Override
    public boolean contains(String key) {
        return own.containsKey(key) || main.containsKey(key);
    }

    @Override
    public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
    }

    @Override
    public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
    }

    @Override
    public Editor edit() {
        return new DraftEditor();
    }

    private class DraftEditor implements Editor {
        private final Map<String, Object> changes = new LinkedHashMap<>();
        private boolean clear;

        private Editor put(String key, Object value) {
            changes.put(key, value);
            return this;
        }

        @Override
        public Editor putString(String key, String value) {
            return put(key, value);
        }

        @Override
        public Editor putStringSet(String key, Set<String> values) {
            return put(key, values == null ? null : new HashSet<>(values));
        }

        @Override
        public Editor putInt(String key, int value) {
            return put(key, value);
        }

        @Override
        public Editor putLong(String key, long value) {
            return put(key, value);
        }

        @Override
        public Editor putFloat(String key, float value) {
            return put(key, value);
        }

        @Override
        public Editor putBoolean(String key, boolean value) {
            return put(key, value);
        }

        @Override
        public Editor remove(String key) {
            return put(key, null);
        }

        @Override
        public Editor clear() {
            clear = true;
            return this;
        }

        @Override
        public boolean commit() {
            apply();
            return true;
        }

        @Override
        public void apply() {
            if (clear) {
                own.clear();
            }
            for (Map.Entry<String, Object> e : changes.entrySet()) {
                String key = e.getKey();
                Object v = e.getValue();
                if (loading) {
                    if (own.containsKey(key)) {
                        // The screen tidying up a value of the profile (an old format, say): still the profile's own
                        if (v == null) {
                            own.remove(key);
                        } else {
                            own.put(key, v);
                        }
                    } else if (v == null) {
                        main.remove(key);
                    } else {
                        main.put(key, v);   // a default main never wrote down (only in this copy of main)
                    }
                } else if (v == null || main.containsKey(key) && same(main.get(key), v)) {
                    own.remove(key);
                } else {
                    own.put(key, v);
                }
            }
            changes.clear();
            clear = false;
            changed();
        }
    }
}
