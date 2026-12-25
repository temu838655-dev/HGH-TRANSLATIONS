package vn.hgh;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Checks GitHub Releases API for newer versions of HGH Translator,
 * downloads the APK directly inside the app via DownloadManager with a
 * live progress dialog, and hands off to Android's package installer.
 */
final class AppUpdater {
    private static final String LATEST_API =
            "https://api.github.com/repos/temu838655-dev/HGH-TRANSLATIONS/releases/latest";
    private static final String PREF_LAST_CHECK = "updater.lastCheck";
    private static final String PREF_SKIP_TAG = "updater.skipTag";
    private static final long CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L; // 6 hours
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    static String currentTag() {
        String tag = BuildConfig.APP_RELEASE_TAG;
        return (tag == null || tag.isEmpty()) ? "v0.2" : tag;
    }

    static boolean isNewer(String remoteTag, String localTag) {
        if (remoteTag == null || remoteTag.isEmpty()) return false;
        String[] r = remoteTag.replaceFirst("^[vV]", "").split("[^0-9]+");
        String[] l = (localTag == null ? "" : localTag).replaceFirst("^[vV]", "").split("[^0-9]+");
        int max = Math.max(r.length, l.length);
        for (int i = 0; i < max; i++) {
            int rv = i < r.length && !r[i].isEmpty() ? parseSafe(r[i]) : 0;
            int lv = i < l.length && !l[i].isEmpty() ? parseSafe(l[i]) : 0;
            if (rv != lv) return rv > lv;
        }
        return false;
    }

    private static int parseSafe(String s) {
        try { return Integer.parseInt(s); }
        catch (NumberFormatException e) { return 0; }
    }

    static void checkIfDue(Activity activity) {
        SharedPreferences prefs = SettingsPanel.prefs(activity);
        long now = System.currentTimeMillis();
        if (now - prefs.getLong(PREF_LAST_CHECK, 0L) < CHECK_INTERVAL_MS) return;
        prefs.edit().putLong(PREF_LAST_CHECK, now).apply();
        check(activity, false);
    }

    static void check(Activity activity, boolean manual) {
        Context app = activity.getApplicationContext();
        WORKER.execute(() -> {
            HttpsURLConnection conn = null;
            try {
                conn = (HttpsURLConnection) new URL(LATEST_API).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setUseCaches(false);
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(6000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "HGH-Android");
                int code = conn.getResponseCode();
                if (code != 200) {
                    if (manual) postToast(activity, "Không kiểm tra được cập nhật (HTTP " + code + ")");
                    return;
                }
                JSONObject release = readJson(conn.getInputStream());
                String tag = release.optString("tag_name", "").trim();
                String htmlUrl = release.optString("html_url", "").trim();
                String body = release.optString("body", "").trim();
                if (tag.isEmpty() || htmlUrl.isEmpty() || !htmlUrl.startsWith("https://github.com/")) return;

                String downloadUrl = htmlUrl;
                String apkName = "HGH-Android-" + tag + ".apk";
                boolean hasApk = false;
                JSONArray assets = release.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.optJSONObject(i);
                        if (a == null) continue;
                        String name = a.optString("name", "");
                        String lower = name.toLowerCase(java.util.Locale.ROOT);
                        String url = a.optString("browser_download_url", "");
                        if (!lower.endsWith(".apk") || !url.startsWith("https://")) continue;
                        if (lower.contains("-tv") || lower.startsWith("hgh-tv")) continue;
                        downloadUrl = url;
                        apkName = name.replaceAll("[^a-zA-Z0-9._-]", "_");
                        hasApk = true;
                        if (lower.contains("android")) break;
                    }
                }

                String local = currentTag();
                if (!isNewer(tag, local)) {
                    if (manual) postToast(activity, "Bạn đang dùng bản mới nhất (" + local + ")");
                    return;
                }
                SharedPreferences prefs = SettingsPanel.prefs(app);
                if (!manual && tag.equals(prefs.getString(PREF_SKIP_TAG, ""))) return;

                final String targetUrl = downloadUrl;
                final String fileName = apkName;
                final boolean directApk = hasApk;
                String snippet = body.length() > 380 ? body.substring(0, 380) + "…" : body;
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    String msg = "Phiên bản hiện tại: " + local + "\nBản mới trên GitHub: " + tag
                            + (directApk ? "\n(Sẽ tải APK và mở cài đặt ngay trong app)" : "\n(Bản này chưa gắn APK trực tiếp — mở trang GitHub để tải)")
                            + (snippet.isEmpty() ? "" : "\n\n" + snippet);
                    new AlertDialog.Builder(activity)
                            .setTitle("Có bản cập nhật mới · " + tag)
                            .setMessage(msg)
                            .setPositiveButton(directApk ? "Tải & cập nhật" : "Mở trang tải", (d, w) -> {
                                if (directApk) {
                                    downloadAndInstall(activity, targetUrl, fileName, tag);
                                } else {
                                    try {
                                        activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)));
                                    } catch (Exception e) {
                                        Toast.makeText(activity, "Không mở được trình duyệt", Toast.LENGTH_SHORT).show();
                                    }
                                }
                            })
                            .setNeutralButton("Bỏ qua bản này", (d, w) ->
                                    prefs.edit().putString(PREF_SKIP_TAG, tag).apply())
                            .setNegativeButton("Để sau", null)
                            .show();
                });
            } catch (Exception e) {
                if (manual) postToast(activity, "Không kết nối được GitHub để kiểm tra cập nhật");
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private static void downloadAndInstall(Activity activity, String url, String fileName, String tag) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(activity)
                    .setTitle("Cấp quyền cài đặt cập nhật")
                    .setMessage("Cho phép HGH Translator cài đặt ứng dụng từ nguồn này để tự mở trình cài đặt sau khi tải xong.")
                    .setPositiveButton("Mở cài đặt", (d, w) -> {
                        try {
                            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + activity.getPackageName()));
                            activity.startActivity(i);
                        } catch (Exception e) {
                            Toast.makeText(activity, "Không mở được cài đặt quyền", Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton("Hủy", null)
                    .show();
            return;
        }
        DownloadManager dm = (DownloadManager) activity.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) {
            Toast.makeText(activity, "Không truy cập được trình tải xuống", Toast.LENGTH_SHORT).show();
            return;
        }
        DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url))
                .setTitle("HGH Translator " + tag)
                .setDescription("Đang tải bản cập nhật…")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        final boolean savedPublic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
        if (savedPublic) {
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
        } else {
            req.setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS, fileName);
        }

        final long downloadId;
        try {
            downloadId = dm.enqueue(req);
        } catch (Exception e) {
            Toast.makeText(activity, "Không thể bắt đầu tải xuống", Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, pad / 2);
        TextView label = new TextView(activity);
        label.setText("Đang tải " + tag + "…");
        label.setTextColor(0xfff4f2ed);
        box.addView(label);
        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setIndeterminate(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = pad / 2;
        box.addView(bar, lp);

        final Handler ui = new Handler(Looper.getMainLooper());
        final boolean[] cancelled = {false};
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Đang cập nhật")
                .setView(box)
                .setNegativeButton("Hủy", (d, w) -> {
                    cancelled[0] = true;
                    ui.removeCallbacksAndMessages(null);
                    dm.remove(downloadId);
                })
                .setCancelable(false)
                .show();

        Runnable poll = new Runnable() {
            @Override public void run() {
                if (cancelled[0] || activity.isFinishing() || activity.isDestroyed()) return;
                DownloadManager.Query q = new DownloadManager.Query().setFilterById(downloadId);
                try (Cursor c = dm.query(q)) {
                    if (c == null || !c.moveToFirst()) {
                        ui.postDelayed(this, 400);
                        return;
                    }
                    int status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                    long downloaded = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                    long total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                    if (total > 0) {
                        bar.setIndeterminate(false);
                        int pct = (int) Math.min(100, downloaded * 100L / total);
                        bar.setProgress(pct);
                        label.setText("Đang tải " + tag + " · " + pct + "% (" + (downloaded / (1024 * 1024)) + "/" + (total / (1024 * 1024)) + " MB)");
                    }
                    if (status == DownloadManager.STATUS_SUCCESSFUL) {
                        if (dialog.isShowing()) dialog.dismiss();
                        Uri apkUri = dm.getUriForDownloadedFile(downloadId);
                        String localUri = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI));
                        if (apkUri != null) {
                            Boolean sigMatch = checkArchiveSignatureMatch(activity, localUri);
                            if (Boolean.FALSE.equals(sigMatch)) {
                                String where = savedPublic ? ("thư mục Tải xuống (Downloads/" + fileName + ")") : fileName;
                                new AlertDialog.Builder(activity)
                                        .setTitle("Cần gỡ bản cũ 1 lần (đổi chữ ký cố định)")
                                        .setMessage("Bản đang cài dùng chữ ký tạm khác với bản mới nên Android sẽ báo «Xung đột với gói hiện có».\n\n"
                                                + "Tệp cài mới đã lưu tại " + where + ".\n"
                                                + "Hãy gỡ bản cũ 1 lần rồi mở tệp vừa tải để cài — từ bản này trở đi mọi bản cập nhật sau sẽ tự cài đè mượt mà không xung đột nữa.")
                                        .setPositiveButton("Gỡ bản cũ ngay", (d, w) -> {
                                            try {
                                                Intent del = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + activity.getPackageName()));
                                                activity.startActivity(del);
                                            } catch (Exception ex) {
                                                Toast.makeText(activity, "Hãy gỡ HGH Translator thủ công rồi cài tệp trong Downloads", Toast.LENGTH_LONG).show();
                                            }
                                        })
                                        .setNeutralButton("Vẫn thử cài đè", (d, w) -> launchInstaller(activity, apkUri))
                                        .setNegativeButton("Đóng", null)
                                        .show();
                            } else {
                                launchInstaller(activity, apkUri);
                            }
                        } else {
                            Toast.makeText(activity, "Đã tải xong nhưng không lấy được đường dẫn APK", Toast.LENGTH_LONG).show();
                        }
                        return;
                    }
                    if (status == DownloadManager.STATUS_FAILED) {
                        if (dialog.isShowing()) dialog.dismiss();
                        Toast.makeText(activity, "Tải bản cập nhật thất bại", Toast.LENGTH_LONG).show();
                        return;
                    }
                } catch (Exception ignored) {}
                ui.postDelayed(this, 400);
            }
        };
        ui.postDelayed(poll, 350);
    }

    private static void launchInstaller(Activity activity, Uri apkUri) {
        Intent install = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(apkUri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            activity.startActivity(install);
        } catch (Exception e) {
            Toast.makeText(activity, "Đã tải xong nhưng không mở được trình cài đặt", Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    private static Boolean checkArchiveSignatureMatch(Activity activity, String localUri) {
        if (localUri == null || localUri.isEmpty()) return null;
        try {
            Uri u = Uri.parse(localUri);
            String path = u.getPath();
            if (path == null || !new java.io.File(path).isFile()) return null;
            android.content.pm.PackageManager pm = activity.getPackageManager();
            int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
                    : android.content.pm.PackageManager.GET_SIGNATURES;
            android.content.pm.PackageInfo cur = pm.getPackageInfo(activity.getPackageName(), flags);
            android.content.pm.PackageInfo next = pm.getPackageArchiveInfo(path, flags);
            if (cur == null || next == null) return null;
            byte[] a = firstCertBytes(cur);
            byte[] b = firstCertBytes(next);
            if (a == null || b == null) return null;
            return java.util.Arrays.equals(a, b);
        } catch (Exception ignored) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private static byte[] firstCertBytes(android.content.pm.PackageInfo info) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && info.signingInfo != null) {
            android.content.pm.Signature[] sigs = info.signingInfo.getApkContentsSigners();
            if (sigs != null && sigs.length > 0) return sigs[0].toByteArray();
        }
        if (info.signatures != null && info.signatures.length > 0) {
            return info.signatures[0].toByteArray();
        }
        return null;
    }

    private static void postToast(Activity activity, String msg) {
        activity.runOnUiThread(() -> {
            if (!activity.isFinishing() && !activity.isDestroyed()) {
                Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private static JSONObject readJson(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            if (out.size() + n > 131072) throw new java.io.IOException("Response too large");
            out.write(buf, 0, n);
        }
        return new JSONObject(out.toString("UTF-8"));
    }
}
