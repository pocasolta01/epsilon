package com.limelight.preferences;

import android.content.Context;
import android.graphics.Color;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.CharacterStyle;
import android.text.style.RelativeSizeSpan;
import android.text.style.UpdateAppearance;

import androidx.preference.ListPreference;
import androidx.preference.PreferenceManager;

import com.limelight.R;

/**
 * pocasolta: a short line under each choice of a list, with what it changes and what it costs. The lines are looked up
 * by the saved value, so entries can be added, removed or moved. What each text is based on (a measurement or the
 * code) must stay true: change it here when the behaviour changes.
 */
public final class ChoiceNotes {
    public static final String MOUSE_MODE = "mouse_mode_list";

    /** Preference key, saved value, line. */
    static final Object[][] NOTES = {
            {PreferenceConfiguration.AUTO_FAVOUR_PREF_STRING, "latency", R.string.note_favour_latency},
            {PreferenceConfiguration.AUTO_FAVOUR_PREF_STRING, "balanced", R.string.note_favour_balanced},
            {PreferenceConfiguration.AUTO_FAVOUR_PREF_STRING, "quality", R.string.note_favour_quality},

            {"frame_pacing", "latency", R.string.note_pacing_default},
            {"frame_pacing", "warp", R.string.note_pacing_warp},
            {"frame_pacing", "warp2", R.string.note_pacing_warp2},

            {"vsync_present", "auto", R.string.note_vsync_auto},
            {"vsync_present", "on", R.string.note_vsync_on},
            {"vsync_present", "off", R.string.note_vsync_off},

            {"smoothing_buffer", "0", R.string.note_smoothing_off},
            {"smoothing_buffer", "15", R.string.note_smoothing_15},
            {"smoothing_buffer", "30", R.string.note_smoothing_30},
            {"smoothing_buffer", "50", R.string.note_smoothing_50},

            {"list_video_scale_mode", "fit", R.string.note_scale_fit},
            {"list_video_scale_mode", "fill", R.string.note_scale_fill},
            {"list_video_scale_mode", "stretch", R.string.note_scale_stretch},

            {"render_mode_list", "0", R.string.note_render_2d},
            {"render_mode_list", "1", R.string.note_render_3d},
            {"render_mode_list", "2", R.string.note_render_3d_movie},

            {"list_audio_config", "2", R.string.note_audio_stereo},
            {"list_audio_config", "51", R.string.note_audio_51},
            {"list_audio_config", "71", R.string.note_audio_71},

            {MOUSE_MODE, "0", R.string.note_touch_multi},
            {MOUSE_MODE, "1", R.string.note_touch_absolute},
            {MOUSE_MODE, "2", R.string.note_touch_natural},
            {MOUSE_MODE, "3", R.string.note_touch_gaming},
            {MOUSE_MODE, "4", R.string.note_touch_disabled},
            {MOUSE_MODE, "5", R.string.note_touch_swapped},

            {"video_format", "auto", R.string.note_codec_auto},
            {"video_format", "forceav1", R.string.note_codec_av1},
            {"video_format", "forceh265", R.string.note_codec_hevc},
            {"video_format", "neverh265", R.string.note_codec_h264},
    };

    private ChoiceNotes() {
    }

    /** Adds the lines to every list on the settings screen. Call it once, when the lists have their final entries. */
    static void apply(Context c, PreferenceManager prefs) {
        String done = null;
        for (Object[] n : NOTES) {
            if (n[0].equals(done)) {
                continue;
            }
            done = (String) n[0];
            ListPreference list = prefs.findPreference(done);
            if (list == null) {
                continue;
            }
            CharSequence[] names = list.getEntries(), values = list.getEntryValues();
            CharSequence[] rows = new CharSequence[names.length];
            for (int i = 0; i < names.length; i++) {
                rows[i] = row(names[i], note(c, done, values[i].toString()));
            }
            list.setEntries(rows);
        }
    }

    /** With a camera in the screen there are two native sizes, told apart only by their names. */
    static void nativeResolutions(Context c, ListPreference list) {
        String full = c.getString(R.string.resolution_prefix_native_fullscreen), inside = c.getString(R.string.resolution_prefix_native);
        CharSequence[] names = list.getEntries(), rows = names.clone();
        boolean camera = false;
        for (CharSequence name : names) {
            camera |= name.toString().startsWith(full);
        }
        for (int i = 0; camera && i < names.length; i++) {
            String name = names[i].toString();
            rows[i] = row(name, name.startsWith(full) ? c.getString(R.string.note_native_fullscreen)
                    : name.startsWith(inside) ? c.getString(R.string.note_native) : null);
        }
        list.setEntries(rows);
    }

    /** The line for a choice, or null. */
    public static String note(Context c, String key, String value) {
        for (Object[] n : NOTES) {
            if (n[0].equals(key) && n[1].equals(value)) {
                return c.getString((Integer) n[2]);
            }
        }
        return null;
    }

    /** The name, and under it (smaller and softer) the line and whatever the name already had below it. */
    public static CharSequence row(CharSequence name, CharSequence note) {
        String text = note == null ? name.toString() : name + "\n" + note;
        int first = text.indexOf('\n');
        if (first < 0) {
            return text;
        }
        SpannableString s = new SpannableString(text);
        s.setSpan(new RelativeSizeSpan(0.85f), first + 1, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new Soft(), first + 1, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** A softer shade of whatever colour the text has, so it is right by day, by night and over the stream. */
    private static final class Soft extends CharacterStyle implements UpdateAppearance {
        @Override
        public void updateDrawState(TextPaint paint) {
            int c = paint.getColor();
            paint.setColor(Color.argb(Math.round(Color.alpha(c) * 0.76f), Color.red(c), Color.green(c), Color.blue(c)));
        }
    }
}
