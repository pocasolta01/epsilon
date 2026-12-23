package com.limelight;

import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import com.limelight.utils.GlassActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.limelight.utils.EpsilonSetup;
import com.limelight.utils.UiHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Epsilon's first-run setup, shown once on a fresh install (never on an upgrade): page 1 says what Epsilon adds to
 * Artemis, page 2 sets resolution, frame rate and automatic bitrate. The defaults are already saved before it opens
 * (EpsilonSetup.initIfFresh), so Skip, Back or leaving the app keeps them.
 */
public class EpsilonSetupActivity extends GlassActivity {
    private static final int MAX_CONTENT_DP = 560;
    private static final int MIN_MBPS = 5, MAX_MBPS = 150;

    private int page = 1;
    private EpsilonSetup.Panel panel;
    private final List<String> resolutionValues = new ArrayList<>();
    private String resolution;
    private int fps;
    private boolean auto = true, bitrateTouched;

    private TextView step, title, subtitle, autoText, bitrateLabel;
    private View page1, page2;
    private MaterialButton primary, secondary;
    private Slider bitrate;
    private CompoundButton autoSwitch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiHelper.setLocale(this);
        setContentView(R.layout.activity_epsilon_setup);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            // Same as the other screens: otherwise a black strip beside the camera when the phone lies on its side
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }

        panel = EpsilonSetup.readPanel(this);
        android.content.SharedPreferences prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this);
        resolution = prefs.getString(EpsilonSetup.KEY_RESOLUTION, panel.resolution());
        fps = parseInt(prefs.getString(EpsilonSetup.KEY_FPS, null), EpsilonSetup.defaultFps(panel.rates));
        auto = prefs.getBoolean(EpsilonSetup.KEY_AUTO_BITRATE, true);
        int kbps = prefs.getInt(EpsilonSetup.KEY_BITRATE, EpsilonSetup.ceilingKbps(resolution));
        if (savedInstanceState != null) {
            page = savedInstanceState.getInt("page", 1);
            resolution = savedInstanceState.getString("resolution", resolution);
            fps = savedInstanceState.getInt("fps", fps);
            auto = savedInstanceState.getBoolean("auto", auto);
            kbps = savedInstanceState.getInt("kbps", kbps);
            bitrateTouched = savedInstanceState.getBoolean("bitrateTouched");
        }

        step = findViewById(R.id.epsilonSetupStep);
        title = findViewById(R.id.epsilonSetupTitle);
        subtitle = findViewById(R.id.epsilonSetupSubtitle);
        page1 = findViewById(R.id.epsilonSetupPage1);
        page2 = findViewById(R.id.epsilonSetupPage2);
        primary = findViewById(R.id.epsilonSetupPrimary);
        secondary = findViewById(R.id.epsilonSetupSecondary);
        autoText = findViewById(R.id.epsilonSetupAutoText);
        bitrateLabel = findViewById(R.id.epsilonSetupBitrateLabel);
        bitrate = findViewById(R.id.epsilonSetupBitrate);
        autoSwitch = findViewById(R.id.epsilonSetupAuto);

        buildFeatures();
        styleNote();
        buildResolutions();
        buildFps();

        bitrate.setValue(clampMbps(Math.round(kbps / 1000f)));
        bitrate.addOnChangeListener((s, value, fromUser) -> {
            if (fromUser) {
                bitrateTouched = true;
            }
            showBitrate();
        });
        autoSwitch.setChecked(auto);
        autoSwitch.setOnCheckedChangeListener((b, on) -> {
            auto = on;
            showBitrate();
        });
        showBitrate();

        primary.setOnClickListener(v -> {
            if (page == 1) {
                showPage(2, true);
            } else {
                finishSetup(true);
            }
        });
        secondary.setOnClickListener(v -> {
            if (page == 1) {
                finishSetup(false);
            } else {
                showPage(1, true);
            }
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (page == 2) {
                    showPage(1, true);
                } else {
                    finishSetup(false);
                }
            }
        });

        showPage(page, false);
        fitWidth();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("page", page);
        outState.putString("resolution", resolution);
        outState.putInt("fps", fps);
        outState.putBoolean("auto", auto);
        outState.putInt("kbps", Math.round(bitrate.getValue()) * 1000);
        outState.putBoolean("bitrateTouched", bitrateTouched);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        fitWidth();
    }

    private static int parseInt(String s, int fallback) {
        try {
            return Math.round(Float.parseFloat(s));
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private int themeColor(int attr, int fallback) {
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(attr, tv, true)) {
            if (tv.resourceId != 0) {
                return androidx.core.content.ContextCompat.getColor(this, tv.resourceId);
            }
            return tv.data;
        }
        return fallback;
    }

    /** Content no wider than 560 dp, centred (tablets, landscape). */
    private void fitWidth() {
        View content = findViewById(R.id.epsilonSetupContent);
        View bar = findViewById(R.id.epsilonSetupBar);
        int screen = getResources().getConfiguration().screenWidthDp;
        int width = screen > MAX_CONTENT_DP ? dp(MAX_CONTENT_DP) : ViewGroup.LayoutParams.MATCH_PARENT;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) content.getLayoutParams();
        lp.width = width;
        content.setLayoutParams(lp);
        int side = screen > MAX_CONTENT_DP ? (dp(screen) - dp(MAX_CONTENT_DP)) / 2 + dp(8) : dp(16);
        bar.setPadding(side, bar.getPaddingTop(), side, bar.getPaddingBottom());
    }

    private void buildFeatures() {
        LinearLayout list = findViewById(R.id.epsilonSetupFeatures);
        int[][] items = {
                {R.string.epsilon_setup_f1_title, R.string.epsilon_setup_f1},
                {R.string.epsilon_setup_f2_title, R.string.epsilon_setup_f2},
                {R.string.epsilon_setup_f3_title, R.string.epsilon_setup_f3},
                {R.string.epsilon_setup_f4_title, R.string.epsilon_setup_f4},
                {R.string.epsilon_setup_f5_title, R.string.epsilon_setup_f5},
        };
        int accent = themeColor(androidx.appcompat.R.attr.colorPrimary, Color.WHITE);
        for (int[] item : items) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(14), 0, 0);

            View dot = new View(this);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(accent);
            dot.setBackground(d);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(8), dp(8));
            dlp.topMargin = dp(7);
            dlp.rightMargin = dp(14);
            row.addView(dot, dlp);

            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(this);
            t.setText(item[0]);
            t.setTextSize(16);
            t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            t.setTextColor(themeColor(android.R.attr.textColorPrimary, Color.WHITE));
            TextView b = new TextView(this);
            b.setText(item[1]);
            b.setTextSize(15);
            b.setTextColor(themeColor(android.R.attr.textColorSecondary, Color.LTGRAY));
            b.setPadding(0, dp(2), 0, 0);
            texts.addView(t);
            texts.addView(b);
            row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            list.addView(row);
        }
    }

    /** The Apollo note as a tinted card in the theme's accent. */
    private void styleNote() {
        TextView note = findViewById(R.id.epsilonSetupNote);
        int accent = themeColor(androidx.appcompat.R.attr.colorPrimary, Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(Color.argb(0x24, Color.red(accent), Color.green(accent), Color.blue(accent)));
        bg.setStroke(dp(1), Color.argb(0x66, Color.red(accent), Color.green(accent), Color.blue(accent)));
        note.setBackground(bg);
        note.setTextColor(themeColor(android.R.attr.textColorPrimary, Color.WHITE));
    }

    private void buildResolutions() {
        List<String> names = new ArrayList<>();
        resolutionValues.clear();
        names.add(getString(R.string.epsilon_setup_native, panel.width, panel.height));
        resolutionValues.add(panel.resolution());
        String[] stdNames = getResources().getStringArray(R.array.resolution_names);
        String[] stdValues = getResources().getStringArray(R.array.resolution_values);
        for (int i = stdValues.length - 1; i >= 0; i--) {
            String[] wh = stdValues[i].split("x");
            int w = Integer.parseInt(wh[0]), h = Integer.parseInt(wh[1]);
            if (h < 720 || w > panel.width || h > panel.height || stdValues[i].equals(panel.resolution())) {
                continue;
            }
            names.add(stdNames[i]);
            resolutionValues.add(stdValues[i]);
        }
        if (!resolutionValues.contains(resolution)) {
            resolution = panel.resolution();
        }
        MaterialAutoCompleteTextView dropdown = findViewById(R.id.epsilonSetupResolution);
        dropdown.setSimpleItems(names.toArray(new String[0]));
        dropdown.setText(names.get(resolutionValues.indexOf(resolution)), false);
        dropdown.setOnItemClickListener((parent, view, position, id) -> {
            resolution = resolutionValues.get(position);
            if (!bitrateTouched) {
                bitrate.setValue(clampMbps(EpsilonSetup.ceilingKbps(resolution) / 1000));
            }
        });
    }

    private void buildFps() {
        ChipGroup group = findViewById(R.id.epsilonSetupFps);
        int[] choices = EpsilonSetup.fpsChoices(panel.rates);
        boolean found = false;
        for (int c : choices) {
            found |= c == fps;
        }
        if (!found) {
            fps = EpsilonSetup.defaultFps(panel.rates);
        }
        LayoutInflater inflater = LayoutInflater.from(this);
        for (int c : choices) {
            Chip chip = (Chip) inflater.inflate(R.layout.epsilon_setup_chip, group, false);
            chip.setId(View.generateViewId());
            chip.setText(getString(R.string.epsilon_setup_fps_value, c));
            chip.setCheckable(true);
            chip.setTag(c);
            group.addView(chip);
            if (c == fps) {
                group.check(chip.getId());
            }
        }
        group.setOnCheckedStateChangeListener((g, ids) -> {
            if (!ids.isEmpty()) {
                Object tag = g.findViewById(ids.get(0)).getTag();
                if (tag instanceof Integer) {
                    fps = (Integer) tag;
                }
            }
        });
    }

    private float clampMbps(int mbps) {
        int v = Math.max(MIN_MBPS, Math.min(MAX_MBPS, mbps));
        return Math.round(v / 5f) * 5;
    }

    private void showBitrate() {
        int mbps = Math.round(bitrate.getValue());
        bitrateLabel.setText(getString(auto ? R.string.epsilon_setup_max_bitrate : R.string.epsilon_setup_bitrate, mbps));
        autoText.setText(auto ? R.string.epsilon_setup_auto_on : R.string.epsilon_setup_auto_off);
    }

    /** The old page fades out; the new one comes in from the side it lies on, a short way, while it fades in. */
    private void showPage(int p, boolean animate) {
        View content = findViewById(R.id.epsilonSetupContent);
        content.animate().cancel();
        if (animate) {
            content.animate().alpha(0.15f).setDuration(80).setInterpolator(new android.view.animation.LinearInterpolator())
                    .withEndAction(() -> setPage(p, true));
        } else {
            setPage(p, false);
        }
    }

    private void setPage(int p, boolean animate) {
        page = p;
        step.setText(getString(R.string.epsilon_setup_step, p, 2));
        page1.setVisibility(p == 1 ? View.VISIBLE : View.GONE);
        page2.setVisibility(p == 2 ? View.VISIBLE : View.GONE);
        if (p == 1) {
            title.setText(R.string.epsilon_setup_intro_title);
            subtitle.setText(R.string.epsilon_setup_intro_sub);
            primary.setText(R.string.epsilon_setup_next);
            secondary.setText(R.string.epsilon_setup_skip);
        } else {
            title.setText(R.string.epsilon_setup_settings_title);
            subtitle.setText(R.string.epsilon_setup_settings_sub);
            primary.setText(R.string.epsilon_setup_done);
            secondary.setText(R.string.epsilon_setup_back);
        }
        ScrollView scroll = findViewById(R.id.epsilonSetupScroll);
        scroll.scrollTo(0, 0);
        View content = findViewById(R.id.epsilonSetupContent);
        if (animate) {
            boolean rtl = content.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            content.setTranslationX(dp((p == 2) != rtl ? 28 : -28));
            content.animate().translationX(0).alpha(1).setDuration(200)
                    .setInterpolator(new androidx.interpolator.view.animation.FastOutSlowInInterpolator());
        } else {
            content.setTranslationX(0);
            content.setAlpha(1);
        }
    }

    /** Done saves page 2's choices; Skip (or Back on page 1) keeps the defaults already saved. */
    private void finishSetup(boolean save) {
        if (save) {
            EpsilonSetup.finish(this, resolution, fps, Math.round(bitrate.getValue()) * 1000, auto);
        } else {
            EpsilonSetup.finish(this, null, null, null, null);
        }
        LimeLog.info("Epsilon: first-run setup " + (save ? "done: " + resolution + " " + fps + " fps, "
                + Math.round(bitrate.getValue()) + " Mbps, auto " + auto : "skipped"));
        finish();
    }
}
