package com.limelight.utils;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.limelight.BuildConfig;
import com.limelight.LimeLog;
import com.limelight.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Epsilon (pocasolta): Settings -> "Check for updates". Reads the latest GitHub Release of {@link #REPO} (public API,
 * no token), and when its build number is higher than this app's, downloads the release's APK into an Android
 * PackageInstaller session; Android then asks the user to confirm. Only when the user taps it: no background checks.
 * Release rule: tag "v" + versionName (e.g. v20.2.6-pocasolta10), one .apk asset. The build number is the number after "pocasolta"
 * (= versionCode).
 */
public final class EpsilonUpdate {
    /** The public repository the updates come from ("owner/name"). */
    public static final String REPO = "pocasolta01/epsilon";
    public static final String REPO_URL = "https://github.com/" + REPO;

    private static final long MAX_APK = 200_000_000L;
    private static final Pattern BUILD = Pattern.compile("pocasolta(\\d+)");

    static final class Release {
        int code;
        String version, notes, apkUrl, sha256;
        long size;
    }

    /** Android's "update this app?" question while Settings is not on screen: Android doesn't let it open then. */
    private static Intent question;
    private static Activity onScreen;

    private EpsilonUpdate() {
    }

    /** Settings comes to the screen (on) or leaves it. */
    public static void settingsOnScreen(Activity activity, boolean on) {
        if (on) {
            onScreen = activity;
            showQuestion();
        } else if (onScreen == activity) {
            onScreen = null;
        }
    }

    /** On top of Settings and in the same task: in a task of its own it was lost when Epsilon was opened from its icon. */
    private static void showQuestion() {
        if (question == null || onScreen == null) {
            return;
        }
        Intent ask = question;
        question = null;
        try {
            onScreen.startActivity(ask);
        } catch (Exception e) {
            LimeLog.warning("Update: can't show the installer: " + e);
        }
    }

    /** Build number of a tag or file name such as "v20.2.6-pocasolta10" or "Epsilon-20.2.6-pocasolta10.apk"; -1 if none. */
    static int buildOf(String s) {
        if (s == null) {
            return -1;
        }
        Matcher m = BUILD.matcher(s);
        int found = -1;
        while (m.find()) {
            try {
                found = Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {
            }
        }
        return found;
    }

    /** Parses GitHub's "latest release" JSON. Throws when it has no APK or no build number. */
    static Release parse(String json) throws Exception {
        JSONObject j = new JSONObject(json);
        Release r = new Release();
        String tag = j.optString("tag_name");
        r.version = tag.startsWith("v") ? tag.substring(1) : tag;
        r.notes = j.optString("body", "").trim();
        JSONArray assets = j.optJSONArray("assets");
        for (int i = 0; assets != null && i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            String name = a.optString("name");
            if (name.toLowerCase(Locale.ROOT).endsWith(".apk")) {
                r.apkUrl = a.getString("browser_download_url");
                r.size = a.optLong("size", -1);
                String digest = a.optString("digest", "");
                if (digest.startsWith("sha256:")) {
                    r.sha256 = digest.substring(7).toLowerCase(Locale.ROOT);
                }
                r.code = buildOf(tag);
                if (r.code < 0) {
                    r.code = buildOf(name);
                }
                break;
            }
        }
        if (r.apkUrl == null || !r.apkUrl.startsWith("https://")) {
            throw new Exception("no apk");
        }
        if (r.code < 0 || r.size <= 0 || r.size > MAX_APK) {
            throw new Exception("bad release");
        }
        return r;
    }

    /** Release notes are Markdown; the dialog shows plain text: no **bold** marks, headings or [links](url), "-" as a dot. */
    static String plainNotes(String md) {
        return md.replace("\r", "")
                .replaceAll("(?m)^#{1,6} +", "")
                .replaceAll("(?m)^( *)[-*] +", "$1• ")
                .replaceAll("\\[([^\\]\n]+)\\]\\(([^)\\s]+)\\)", "$1 ($2)")
                .replace("**", "")
                .replace("`", "");
    }

    /** Settings: check now and show the answer. */
    public static void checkAndAsk(Activity activity) {
        Context app = activity.getApplicationContext();
        Handler ui = new Handler(Looper.getMainLooper());
        Toast.makeText(activity, R.string.update_checking, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Release r = null;
            int http = 0;
            try {
                HttpURLConnection c = open("https://api.github.com/repos/" + REPO + "/releases/latest");
                c.setRequestProperty("Accept", "application/vnd.github+json");
                http = c.getResponseCode();
                if (http == 200) {
                    r = parse(read(c.getInputStream(), 1_000_000));
                }
            } catch (Exception e) {
                LimeLog.warning("Update check: " + e);
            }
            final Release found = r;
            final int status = http;
            ui.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                if (found == null) {
                    Toast.makeText(app, status == 404 ? R.string.update_none_published : R.string.update_failed,
                            Toast.LENGTH_LONG).show();
                } else if (found.code <= BuildConfig.VERSION_CODE) {
                    new AlertDialog.Builder(activity)
                            .setTitle(R.string.update_title_current)
                            .setMessage(activity.getString(R.string.update_current, BuildConfig.VERSION_NAME))
                            .setPositiveButton(android.R.string.ok, null)
                            .show();
                } else {
                    String all = plainNotes(found.notes);
                    String notes = all.length() > 3000 ? all.substring(0, 3000) + "…" : all;
                    new AlertDialog.Builder(activity)
                            .setTitle(activity.getString(R.string.update_title_new, found.version))
                            .setMessage(activity.getString(R.string.update_new, BuildConfig.VERSION_NAME,
                                    found.size / 1_000_000) + (notes.isEmpty() ? "" : "\n\n" + notes))
                            .setPositiveButton(R.string.update_install, (d, w) -> download(activity, found))
                            .setNegativeButton(R.string.update_later, null)
                            .show();
                }
            });
        }, "EpsilonUpdate").start();
    }

    private static void download(Activity activity, Release r) {
        Context app = activity.getApplicationContext();
        Handler ui = new Handler(Looper.getMainLooper());
        AtomicBoolean cancelled = new AtomicBoolean();
        AtomicInteger shown = new AtomicInteger();
        AlertDialog progress = new AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.update_title_new, r.version))
                .setMessage(activity.getString(R.string.update_downloading, 0))
                .setCancelable(false)
                .setNegativeButton(android.R.string.cancel, (d, w) -> cancelled.set(true))
                .show();
        new Thread(() -> {
            boolean done = install(activity, r, pct -> {
                if (cancelled.get()) {
                    return false;
                }
                // The activity's text: in the language picked in Settings
                if (shown.getAndSet(pct) != pct) {
                    ui.post(() -> progress.setMessage(activity.getString(R.string.update_downloading, pct)));
                }
                return true;
            });
            ui.post(() -> {
                try {
                    progress.dismiss();
                } catch (Exception ignored) {
                }
                if (!done && !cancelled.get()) {
                    Toast.makeText(app, R.string.update_failed, Toast.LENGTH_LONG).show();
                }
            });
        }, "EpsilonUpdateDownload").start();
    }

    private interface Progress {
        /** False = stop: the user pressed Cancel. Asked after every block. */
        boolean at(int percent);
    }

    /** Downloads into a PackageInstaller session (checked against GitHub's sha256 when it gives one) and commits it;
     *  Android then shows its own "update this app?" screen. Android also refuses an APK signed with another key. */
    private static boolean install(Activity activity, Release r, Progress p) {
        Context app = activity.getApplicationContext();
        PackageInstaller pi = app.getPackageManager().getPackageInstaller();
        // Left over from an earlier try (the app was closed half way): each one keeps its whole download
        for (PackageInstaller.SessionInfo old : pi.getMySessions()) {
            try {
                pi.abandonSession(old.getSessionId());
            } catch (Exception ignored) {
            }
        }
        int id = -1;
        try {
            PackageInstaller.SessionParams sp =
                    new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            sp.setAppPackageName(app.getPackageName());
            id = pi.createSession(sp);
            try (PackageInstaller.Session s = pi.openSession(id)) {
                HttpURLConnection c = open(r.apkUrl);
                if (c.getResponseCode() != 200) {
                    throw new Exception("http " + c.getResponseCode());
                }
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                long n = 0;
                try (InputStream in = c.getInputStream(); OutputStream out = s.openWrite("epsilon.apk", 0, r.size)) {
                    byte[] b = new byte[65536];
                    for (int k; (k = in.read(b)) > 0; ) {
                        n += k;
                        if (n > r.size) {
                            throw new Exception("size");
                        }
                        out.write(b, 0, k);
                        md.update(b, 0, k);
                        if (!p.at((int) (n * 100 / r.size))) {
                            throw new Exception("cancelled");
                        }
                    }
                    s.fsync(out);
                }
                if (n != r.size) {
                    throw new Exception("short download");
                }
                if (r.sha256 != null) {
                    StringBuilder hex = new StringBuilder();
                    for (byte x : md.digest()) {
                        hex.append(String.format("%02x", x));
                    }
                    if (!hex.toString().equals(r.sha256)) {
                        throw new Exception("sha256");
                    }
                }
                // One name per session, so an older receiver never answers for this one
                String action = app.getPackageName() + ".UPDATE_INSTALL." + id;
                BroadcastReceiver receiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context c2, Intent i) {
                        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
                            if (ask != null) {
                                question = ask;
                                showQuestion();
                            }
                            return;
                        }
                        question = null;
                        try {
                            c2.unregisterReceiver(this);
                        } catch (Exception ignored) {
                        }
                        if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED) {
                            String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                            Toast.makeText(c2, c2.getString(R.string.update_failed)
                                    + (msg != null ? " (" + msg + ")" : ""), Toast.LENGTH_LONG).show();
                        }
                    }
                };
                // Not exported: only this app's own PendingIntent reaches it. Before Android 13 ContextCompat asks for a
                // permission that only this app holds (one nobody declares would also have shut out our own).
                ContextCompat.registerReceiver(app, receiver, new IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT
                        | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                s.commit(PendingIntent.getBroadcast(app, id, new Intent(action).setPackage(app.getPackageName()), flags)
                        .getIntentSender());
            }
            return true;
        } catch (Exception e) {
            LimeLog.warning("Update download: " + e);
            if (id >= 0) {
                try {
                    pi.abandonSession(id);
                } catch (Exception ignored) {
                }
            }
            return false;
        }
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(30000);
        c.setUseCaches(false);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "Epsilon/" + BuildConfig.VERSION_NAME);
        return c;
    }

    private static String read(InputStream in, int max) throws Exception {
        try (InputStream i = in) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n = 0;
            for (int r; (r = i.read(b)) > 0; ) {
                if ((n += r) > max) {
                    throw new Exception("size");
                }
                o.write(b, 0, r);
            }
            return o.toString("UTF-8");
        }
    }
}
