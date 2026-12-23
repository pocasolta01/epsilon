package com.limelight;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import com.limelight.utils.GlassActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceManager;

import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.preferences.StreamSettings;
import com.limelight.profiles.ProfilePrefs;
import com.limelight.profiles.ProfilesManager;
import com.limelight.profiles.SettingsProfile;
import com.limelight.utils.UiHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class EditProfileActivity extends GlassActivity {
    private String profileUuid;
    private SettingsProfile currentProfile;
    private ProfilePrefs inMemoryPrefs;   // Epsilon build 13: the profile's own values over the main settings
    private ProfilePreferenceFragment prefsFragment;
    private String pendingProfileName; // Holds new name for unsaved profiles
    private static final String STATE_CHANGES = "epsilon_changes", STATE_NAME = "epsilon_name";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Without the saved state: Android can't rebuild the list's fragment itself (it takes arguments) and crashed.
        // What was changed so far comes back from STATE_CHANGES.
        super.onCreate(null);
        setContentView(R.layout.activity_edit_profile);

        UiHelper.setLocale(this);

        // Setup toolbar
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        // Get profile UUID from intent
        profileUuid = getIntent().getStringExtra("profileUuid");

        if (profileUuid != null) {
            // Editing existing profile
            List<SettingsProfile> profiles = ProfilesManager.getInstance().getProfiles();
            for (SettingsProfile profile : profiles) {
                if (profile.getUuid().toString().equals(profileUuid)) {
                    currentProfile = profile;
                    break;
                }
            }

            if (currentProfile != null) {
                setTitle(getString(R.string.profile_manager_edit_profile) + currentProfile.getName());
                inMemoryPrefs = new ProfilePrefs(PreferenceManager.getDefaultSharedPreferences(this).getAll(),
                        savedInstanceState != null ? savedChanges(savedInstanceState) : currentProfile.getOptions());
            } else {
                Toast.makeText(this, R.string.profile_manager_profile_not_found, Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
        } else {
            // Creating new profile
            pendingProfileName = savedInstanceState != null ? savedInstanceState.getString(STATE_NAME) : null;
            setTitle(pendingProfileName != null ? getString(R.string.profile_manager_new_profile_with, pendingProfileName)
                    : getString(R.string.profile_manager_new_profile));
            inMemoryPrefs = new ProfilePrefs(PreferenceManager.getDefaultSharedPreferences(this).getAll(),
                    savedInstanceState != null ? savedChanges(savedInstanceState) : null);
        }

        prefsFragment = newFragment();

        // Load preference fragment
        getSupportFragmentManager()
            .beginTransaction()
            .replace(R.id.preferences_container, prefsFragment)
            .commit();

        UiHelper.notifyNewRootView(this);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (inMemoryPrefs != null) {   // null: the profile was not found, closing
            outState.putSerializable(STATE_CHANGES, new HashMap<>(inMemoryPrefs.changes()));
            outState.putString(STATE_NAME, pendingProfileName);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> savedChanges(Bundle state) {
        return (Map<String, Object>) state.getSerializable(STATE_CHANGES);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.edit_profile_menu, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();

        if (id == android.R.id.home) {
            finish();
            return true;
        } else if (id == R.id.action_save) {
            saveProfile();
            return true;
        } else if (id == R.id.action_rename) {
            showRenameDialog();
            return true;
        } else if (id == R.id.action_follow_main) {
            prefsFragment.showChangedSettings();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    private ProfilePreferenceFragment newFragment() {
        inMemoryPrefs.beginLoad();   // reading them may tidy up old formats
        try {
            return new ProfilePreferenceFragment(this, inMemoryPrefs);
        } finally {
            inMemoryPrefs.endLoad();
        }
    }

    void reloadSettings() {
        prefsFragment = newFragment();
        getSupportFragmentManager().beginTransaction().replace(
                R.id.preferences_container, prefsFragment
        ).commitAllowingStateLoss();
    }

    private void saveProfile() {
        // Epsilon build 13: only what was changed here; the rest follows the main settings
        Map<String, Object> profileOptions = inMemoryPrefs.changes();

        String displayName;

        if (currentProfile != null) {
            // Update existing profile
            currentProfile.setOptions(profileOptions);
            currentProfile.setModifiedUtc(System.currentTimeMillis());
            displayName = currentProfile.getName();
            ProfilesManager.getInstance().update(currentProfile);
        } else {
            // Create new profile
            String profileName = pendingProfileName != null ? pendingProfileName.trim() : null;
            if (profileName == null || profileName.isEmpty()) {
                profileName = getString(R.string.profile_manager_profile) + (ProfilesManager.getInstance().getProfiles().size() + 1);
            }
            long now = System.currentTimeMillis();
            SettingsProfile newProfile = new SettingsProfile(
                UUID.randomUUID(),
                profileName,
                now,
                now,
                profileOptions
            );
            displayName = profileName;
            ProfilesManager.getInstance().add(newProfile);
        }

        if (ProfilesManager.getInstance().save(this)) {
            // Show confirmation Toast
            Toast.makeText(this,
                    getString(R.string.profile_manager_profile_saved, displayName),
                    Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, R.string.profile_manager_failed_to_save, Toast.LENGTH_LONG).show();
        }

        finish();
    }

    private void showRenameDialog() {
        final android.widget.EditText input = new android.widget.EditText(this);
        String initial = currentProfile != null ? currentProfile.getName() : (pendingProfileName != null ? pendingProfileName : "");
        input.setText(initial);
        input.setSelection(initial.length());
        android.widget.FrameLayout field = new android.widget.FrameLayout(this);
        int side = Math.round(20 * getResources().getDisplayMetrics().density);
        field.setPadding(side, side / 2, side, 0);
        field.addView(input);

        new AlertDialog.Builder(this)
                .setTitle(R.string.profile_manager_edit_profile_name)
                .setView(field)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    String newName = input.getText().toString().trim();
                    if (newName.isEmpty()) {
                        Toast.makeText(this, R.string.profile_manager_name_cannot_be_blank, Toast.LENGTH_SHORT).show();
                        return;
                    }

                    if (currentProfile != null) {
                        currentProfile.setName(newName);
                        currentProfile.setModifiedUtc(System.currentTimeMillis());
                        ProfilesManager.getInstance().update(currentProfile);
                        setTitle(getString(R.string.profile_manager_edit_profile_with, newName));
                    } else {
                        pendingProfileName = newName;
                        setTitle(getString(R.string.profile_manager_new_profile_with, newName));
                    }
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    public ProfilePrefs getInMemoryPrefs() {
        return inMemoryPrefs;
    }

    public static class ProfilePreferenceFragment extends StreamSettings.SettingsFragment {
        private static class InMemoryPreferenceDataStore extends androidx.preference.PreferenceDataStore {
            private final SharedPreferences prefs;
            InMemoryPreferenceDataStore(SharedPreferences prefs) {
                this.prefs = prefs;
            }
            @Override public void putString(String key, String value) { prefs.edit().putString(key, value).apply(); }
            @Override public void putStringSet(String key, java.util.Set<String> values) { prefs.edit().putStringSet(key, values).apply(); }
            @Override public void putInt(String key, int value) { prefs.edit().putInt(key, value).apply(); }
            @Override public void putBoolean(String key, boolean value) { prefs.edit().putBoolean(key, value).apply(); }
            @Override public void putFloat(String key, float value) { prefs.edit().putFloat(key, value).apply(); }
            @Override public void putLong(String key, long value) { prefs.edit().putLong(key, value).apply(); }

            @Override public String getString(String key, String defValue) { return prefs.getString(key, defValue); }
            @Override public java.util.Set<String> getStringSet(String key, java.util.Set<String> defValues) { return prefs.getStringSet(key, defValues); }
            @Override public int getInt(String key, int defValue) {
                Object value = prefs.getAll().get(key);
                if (value instanceof Number) {
                    return ((Number) value).intValue();
                }
                return defValue;
            }
            @Override public boolean getBoolean(String key, boolean defValue) { return prefs.getBoolean(key, defValue); }
            @Override public float getFloat(String key, float defValue) { return prefs.getFloat(key, defValue); }
            @Override public long getLong(String key, long defValue) {
                Object value = prefs.getAll().get(key);
                if (value instanceof Number) {
                    return ((Number) value).longValue();
                }
                return defValue;
            }

            public SharedPreferences getPrefs() {
                return prefs;
            }
        }

        @Override
        protected SharedPreferences getPrefs() {
            return ((InMemoryPreferenceDataStore)getPreferenceManager().getPreferenceDataStore()).getPrefs();
        }

        public ProfilePreferenceFragment(EditProfileActivity context, SharedPreferences prefs) {
            super(PreferenceConfiguration.readPreferences(context, prefs));
        }

        @NonNull
        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
            return super.onCreateView(inflater, container, savedInstanceState, true);
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            EditProfileActivity act = (EditProfileActivity) requireActivity();
            ProfilePrefs memPrefs = act.getInMemoryPrefs();
            // Route preference storage to in-memory prefs
            getPreferenceManager().setPreferenceDataStore(new InMemoryPreferenceDataStore(memPrefs));

            memPrefs.beginLoad();   // the screen fills in defaults: not changes of the profile
            try {
                super.onCreatePreferences(savedInstanceState, rootKey);
            } finally {
                memPrefs.endLoad();
            }

            // FIXME:
            // We can't separate keyboard files and special button files in profiles
            // Shitty code written by previous implementations, too much to fix
            // Hide the import options for now
            Preference _pref = findPreference("option_reset_osc_preference");
            if (_pref != null) {
                _pref.setVisible(false);
            }
            _pref = findPreference("import_keyboard_file");
            if (_pref != null) {
                _pref.setVisible(false);
            }
            _pref = findPreference("export_keyboard_file");
            if (_pref != null) {
                _pref.setVisible(false);
            }
            _pref = findPreference("import_special_button_file");
            if (_pref != null) {
                _pref.setVisible(false);
            }
            _pref = findPreference("option_help_custom_keys");
            if (_pref != null) {
                _pref.setVisible(false);
            }

            // Epsilon build 13: a line on top that says what follows main, and a mark on what doesn't
            header = new Preference(requireContext());
            header.setKey("epsilon_profile_follows_main");
            header.setPersistent(false);
            header.setIconSpaceReserved(false);
            header.setOrder(-1);
            header.setTitle(R.string.profile_follows_main);
            header.setOnPreferenceClickListener(p -> {
                showChangedSettings();
                return true;
            });
            getPreferenceScreen().addPreference(header);
            memPrefs.setOnChange(() -> marks.post(this::showMarks));
            showMarks();
        }

        private final android.os.Handler marks = new android.os.Handler(android.os.Looper.getMainLooper());
        private final Map<Preference, CharSequence> titles = new HashMap<>();
        private Preference header;

        /** Every setting on this screen, in its order. */
        private void collect(PreferenceGroup group, List<Preference> out) {
            for (int i = 0; i < group.getPreferenceCount(); i++) {
                Preference p = group.getPreference(i);
                if (p instanceof PreferenceGroup) {
                    collect((PreferenceGroup) p, out);
                } else if (p.getKey() != null && p != header) {
                    out.add(p);
                }
            }
        }

        private void showMarks() {
            if (!isAdded() || getPreferenceScreen() == null) {
                return;
            }
            java.util.Set<String> changed = ((EditProfileActivity) requireActivity()).getInMemoryPrefs().changedKeys();
            List<Preference> all = new ArrayList<>();
            collect(getPreferenceScreen(), all);
            int shown = 0;
            for (Preference p : all) {
                if (!titles.containsKey(p)) {
                    titles.put(p, p.getTitle());
                }
                CharSequence title = titles.get(p);
                if (title == null) {
                    continue;
                }
                if (changed.contains(p.getKey())) {
                    shown++;
                    p.setTitle("\u25CF " + title);
                } else {
                    p.setTitle(title);
                }
            }
            header.setSummary(shown == 0 ? getString(R.string.profile_follows_main_all)
                    : getResources().getQuantityString(R.plurals.profile_follows_main_some, shown, shown));
        }

        private static String valueText(Preference p, Object value) {
            if (value == null) {
                return p.getContext().getString(R.string.profile_value_default);
            }
            if (value instanceof Boolean) {
                return p.getContext().getString((Boolean) value ? R.string.profile_value_on : R.string.profile_value_off);
            }
            if (p instanceof androidx.preference.ListPreference) {
                androidx.preference.ListPreference list = (androidx.preference.ListPreference) p;
                int i = list.findIndexOfValue(String.valueOf(value));
                if (i >= 0) {
                    return String.valueOf(list.getEntries()[i]).split("\n")[0];
                }
            }
            if (p instanceof com.limelight.preferences.SeekBarPreference && value instanceof Number) {
                return ((com.limelight.preferences.SeekBarPreference) p).format(((Number) value).intValue());
            }
            if (value instanceof Double && (Double) value == Math.rint((Double) value)) {
                return String.valueOf(((Double) value).longValue());
            }
            return String.valueOf(value);
        }

        /** What this profile changes, "here / main"; the ticked ones go back to following main. */
        void showChangedSettings() {
            ProfilePrefs prefs = ((EditProfileActivity) requireActivity()).getInMemoryPrefs();
            java.util.Set<String> changed = prefs.changedKeys();
            List<Preference> all = new ArrayList<>();
            collect(getPreferenceScreen(), all);
            List<String> keys = new ArrayList<>();
            List<String> lines = new ArrayList<>();
            for (Preference p : all) {
                if (changed.contains(p.getKey()) && titles.get(p) != null) {
                    keys.add(p.getKey());
                    lines.add(titles.get(p) + "\n" + getString(R.string.profile_value_here_main,
                            valueText(p, prefs.getAll().get(p.getKey())), valueText(p, prefs.mainValue(p.getKey()))));
                }
            }
            if (keys.isEmpty()) {
                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.profile_follows_main)
                        .setMessage(R.string.profile_follows_main_all)
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
                return;
            }
            boolean[] ticked = new boolean[keys.size()];
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.profile_changed_title)
                    .setMultiChoiceItems(lines.toArray(new String[0]), ticked, (d, i, on) -> ticked[i] = on)
                    .setPositiveButton(R.string.profile_reset_ticked, (d, w) -> {
                        List<String> back = new ArrayList<>();
                        for (int i = 0; i < ticked.length; i++) {
                            if (ticked[i]) {
                                back.add(keys.get(i));
                            }
                        }
                        followMain(prefs, back);
                    })
                    .setNeutralButton(R.string.profile_reset_all, (d, w) -> followMain(prefs, prefs.changedKeys()))
                    .setNegativeButton(R.string.cancel, null)
                    .show();
        }

        private void followMain(ProfilePrefs prefs, java.util.Collection<String> keys) {
            if (!keys.isEmpty()) {
                prefs.followMain(keys);
                reloadSettings();   // show main's values
            }
        }

        @Override
        protected void reloadSettings() {
            ((EditProfileActivity)requireActivity()).reloadSettings();
        }
    }
}
