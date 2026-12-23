package com.limelight.utils;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.WindowManager;

import com.limelight.Game;
import com.limelight.R;
import com.limelight.profiles.ProfilesManager;

import java.util.TimeZone;

/** The glass look of the app's own screens. The stream's screen and its theme are never touched. */
public final class Glass {
    /** The phone blurs what is behind a dialog (Android 12+, off with battery saver): the dialog can be clearer. */
    static boolean blurOn;
    static final String STREAM_MENU_LOOK = "stream_menu_look";

    private Glass() {}

    public static boolean night() {
        return GlassMath.clockNight(System.currentTimeMillis(), TimeZone.getDefault());
    }

    /** The menus over the stream: dark, unless Settings says light or to follow the clock like the other screens. */
    static boolean streamNight(Context c) {
        String look = ProfilesManager.getInstance().getOverlayingSharedPreferences(c).getString(STREAM_MENU_LOOK, "dark");
        return "clock".equals(look) ? night() : !"light".equals(look);
    }

    static void readBlur(Context c) {
        blurOn = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).isCrossWindowBlurEnabled();
    }

    /** Dark icons on the system bars by day, for code that sets the whole system UI visibility. */
    static int barFlags(Context c) {
        if (GlassCard.isNight(c.getResources()) || !(c instanceof GlassActivity) || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return 0;
        }
        return View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
    }

    /**
     * For a dialog over the stream: the glass colours, solid and without a blur (the GPU would redo it for every
     * frame of the video). It only wraps the context: the stream's own theme and configuration stay as they are.
     */
    public static Context stream(Context c) {
        ContextThemeWrapper t = new ContextThemeWrapper(c, R.style.GlassStreamTheme);
        Configuration cfg = new Configuration(c.getResources().getConfiguration());
        cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (streamNight(c) ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        t.applyOverrideConfiguration(cfg);
        return t;
    }

    /** The context for a dialog that can be shown both over the stream and over the app's other screens. */
    static Context forDialog(Context c) {
        return c instanceof Game || c instanceof ExternalDisplayControlActivity ? stream(c) : c;
    }
}
