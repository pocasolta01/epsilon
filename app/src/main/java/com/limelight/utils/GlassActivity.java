package com.limelight.utils;

import android.content.Context;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

/** A screen in the glass look: light by day, dark by night. Every screen except the stream. */
public abstract class GlassActivity extends AppCompatActivity {
    private boolean night;

    @Override
    protected void attachBaseContext(Context base) {
        night = Glass.night();
        getDelegate().setLocalNightMode(night ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
        Glass.readBlur(base);
        super.attachBaseContext(base);
    }

    /** Screens with nothing half done change between day and night when they come back; the others when reopened. */
    protected boolean followsClock() {
        return false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        Glass.readBlur(this);
        if (followsClock() && night != Glass.night()) {
            // After onResume, so nothing is started and stopped half way
            getWindow().getDecorView().post(this::recreate);
        }
    }
}
