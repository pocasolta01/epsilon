package com.limelight;

import android.app.Application;
import android.widget.Toast;

import com.limelight.profiles.ProfilesManager;

public class ArtemisApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // Epsilon: defaults for a fresh install (before anything reads the preferences)
        // (never fatal: without them the app simply keeps the normal defaults)
        try {
            com.limelight.utils.EpsilonSetup.initIfFresh(this);
        } catch (RuntimeException e) {
            LimeLog.warning("Epsilon: fresh install defaults not set: " + e);
        }
        ProfilesManager profilesManager = ProfilesManager.getInstance();
        if (!profilesManager.load(this)) {
            Toast.makeText(this, R.string.profile_manager_failed_to_load, Toast.LENGTH_LONG).show();
        }
        // Never fatal either: the old choices still play the same, the list just has none marked
        try {
            profilesManager.mergeFramePacing(this);
        } catch (RuntimeException e) {
            LimeLog.warning("Epsilon: old frame pacing choices not merged: " + e);
        }
    }
}