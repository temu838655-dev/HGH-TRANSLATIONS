package vn.hgh;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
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
 * Checks GitHub Releases API for newer versions of HGH Translator.
 * Safe, read-only, zero hardcoded tokens. Opens direct .apk asset URL when
 * attached, or falls back honestly to the GitHub Release page.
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
                boolean hasApk = false;
                JSONArray assets = release.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.optJSONObject(i);
                        if (a == null) continue;
                        String name = a.optString("name", "").toLowerCase(java.util.Locale.ROOT);
                        String url = a.optString("browser_download_url", "");
                        if (name.endsWith(".apk") && url.startsWith("https://")) {
                            downloadUrl = url;
                            hasApk = true;
                            break;
                        }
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
                final boolean directApk = hasApk;
                String snippet = body.length() > 380 ? body.substring(0, 380) + "…" : body;
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    String msg = "Phiên bản hiện tại: " + local + "\nBản mới trên GitHub: " + tag
                            + (directApk ? "\n(Có file APK tải trực tiếp)" : "\n(Mở trang phát hành GitHub để tải)")
                            + (snippet.isEmpty() ? "" : "\n\n" + snippet);
                    new AlertDialog.Builder(activity)
                            .setTitle("Có bản cập nhật mới · " + tag)
                            .setMessage(msg)
                            .setPositiveButton(directApk ? "Tải APK mới" : "Mở trang tải", (d, w) -> {
                                try {
                                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)));
                                } catch (Exception e) {
                                    Toast.makeText(activity, "Không mở được trình duyệt", Toast.LENGTH_SHORT).show();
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
