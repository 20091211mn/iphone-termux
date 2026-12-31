package com.termux.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.widget.Toast;

import com.termux.BuildConfig;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Looks for a newer "android-N" release on GitHub, downloads the APK for this
 * device and opens the system installer. Android always asks the user to
 * confirm the install; an app cannot replace itself silently.
 */
final class AppUpdater {

    private static final String RELEASES =
        "https://api.github.com/repos/20091211mn/iphone-termux/releases?per_page=30";
    private static final String TAG_PREFIX = "android-";
    private static final String APK_TYPE = "application/vnd.android.package-archive";

    private static boolean sCheckedThisProcess = false;
    private static long sDownloadId = -1;

    private AppUpdater() {}

    static String text(String en, String ar) {
        return "ar".equals(Locale.getDefault().getLanguage()) ? ar : en;
    }

    /** Silent check, once per app process. */
    static void checkOnStart(Activity activity) {
        if (sCheckedThisProcess) return;
        sCheckedThisProcess = true;
        check(activity, false);
    }

    /** Check asked for by the user: also reports "up to date" and errors. */
    static void checkNow(Activity activity) {
        check(activity, true);
    }

    private static void check(Activity activity, boolean manual) {
        new Thread(() -> {
            int newest = BuildConfig.VERSION_CODE;
            String apkUrl = null;
            boolean failed = false;
            try {
                JSONArray releases = new JSONArray(get(RELEASES));
                for (int i = 0; i < releases.length(); i++) {
                    JSONObject release = releases.getJSONObject(i);
                    String tag = release.optString("tag_name");
                    if (release.optBoolean("draft") || !tag.startsWith(TAG_PREFIX)) continue;
                    int build = Integer.parseInt(tag.substring(TAG_PREFIX.length()));
                    if (build <= newest) continue;
                    String url = apkForThisDevice(release.getJSONArray("assets"));
                    if (url != null) {
                        newest = build;
                        apkUrl = url;
                    }
                }
            } catch (Exception e) {
                failed = true;
            }

            final int build = newest;
            final String url = apkUrl;
            final boolean error = failed;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (url != null) {
                    offer(activity, build, url);
                } else if (manual) {
                    toast(activity, error
                        ? text("Could not check for updates.", "تعذر التحقق من التحديثات.")
                        : text("You have the latest version.", "لديك أحدث إصدار."));
                }
            });
        }, "app-updater").start();
    }

    private static String apkForThisDevice(JSONArray assets) throws Exception {
        for (String abi : Build.SUPPORTED_ABIS) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                if (asset.getString("name").endsWith("_" + abi + ".apk"))
                    return asset.getString("browser_download_url");
            }
        }
        return null;
    }

    private static String get(String address) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        try (InputStream in = connection.getInputStream();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        } finally {
            connection.disconnect();
        }
    }

    private static void offer(Activity activity, int build, String url) {
        new AlertDialog.Builder(activity)
            .setTitle(text("Update available", "يتوفر تحديث"))
            .setMessage(text("A new version (" + build + ") is ready.", "إصدار جديد (" + build + ") جاهز."))
            .setPositiveButton(text("Update", "تحديث"), (d, w) -> download(activity, build, url))
            .setNegativeButton(text("Later", "لاحقاً"), null)
            .show();
    }

    private static void download(Activity activity, int build, String url) {
        try {
            Context app = activity.getApplicationContext();
            DownloadManager manager = (DownloadManager) app.getSystemService(Context.DOWNLOAD_SERVICE);
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url))
                .setTitle("Termux " + build)
                .setMimeType(APK_TYPE)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(app, Environment.DIRECTORY_DOWNLOADS, "update-" + build + ".apk");

            app.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != sDownloadId) return;
                    context.unregisterReceiver(this);
                    install(context, manager, sDownloadId);
                }
            }, new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE));

            sDownloadId = manager.enqueue(request);
            toast(activity, text("Downloading the update…", "جارٍ تنزيل التحديث…"));
        } catch (Exception e) {
            toast(activity, text("Download failed.", "فشل التنزيل."));
        }
    }

    private static void install(Context context, DownloadManager manager, long id) {
        try {
            Uri apk = manager.getUriForDownloadedFile(id);
            if (apk == null) {
                toast(context, text("Download failed.", "فشل التنزيل."));
                return;
            }
            context.startActivity(new Intent(Intent.ACTION_VIEW)
                .setDataAndType(apk, APK_TYPE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (Exception e) {
            toast(context, text("Open the download notification to install.", "افتح إشعار التنزيل للتثبيت."));
        }
    }

    private static void toast(Context context, String message) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show();
    }
}
