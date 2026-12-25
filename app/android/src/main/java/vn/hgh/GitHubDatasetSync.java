package vn.hgh;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Safe GitHub dataset sync:
 * - Never embeds a GitHub Personal Access Token in the APK.
 * - Supports either an intermediate HTTPS backend / GitHub App endpoint OR a user-provided
 *   fine-grained token stored encrypted inside AndroidKeyStore.
 * - Always creates a dedicated dataset/<slug>-<timestamp> branch and opens a Pull Request
 *   against main so changes are reviewed before merging (never overwrites main directly).
 * - Also pulls merged datasets from public GitHub main with zero credentials required.
 */
final class GitHubDatasetSync {
    static final String REPO = "temu838655-dev/HGH-TRANSLATIONS";
    static final String BASE_BRANCH = "main";
    static final String PREF_AUTO_SYNC = "githubDatasetAutoSync";
    static final String PREF_BACKEND_URL = "githubSyncEndpoint";
    static final String DEFAULT_BACKEND_URL = "https://hgh-dataset-sync.temu838655.workers.dev";
    private static final String API_BASE = "https://api.github.com/repos/" + REPO;
    private static final String RAW_BASE = "https://raw.githubusercontent.com/" + REPO + "/" + BASE_BRANCH + "/app/catalog/game_datasets/";

    static final class SyncResult {
        final String branch;
        final String prUrl;
        final int totalEntries;

        SyncResult(String branch, String prUrl, int totalEntries) {
            this.branch = branch;
            this.prUrl = prUrl;
            this.totalEntries = totalEntries;
        }
    }

    static final class PullResult {
        final String datasetTitle;
        final int addedCount;
        final int remoteVersion;

        PullResult(String datasetTitle, int addedCount, int remoteVersion) {
            this.datasetTitle = datasetTitle;
            this.addedCount = addedCount;
            this.remoteVersion = remoteVersion;
        }
    }

    static boolean isAutoSyncEnabled(Context ctx) {
        return SettingsPanel.prefs(ctx).getBoolean(PREF_AUTO_SYNC, true);
    }

    static String backendUrl(Context ctx) {
        String custom = ctx == null ? "" : SettingsPanel.prefs(ctx).getString(PREF_BACKEND_URL, "").trim();
        return custom.startsWith("https://") ? custom : DEFAULT_BACKEND_URL;
    }

    static boolean isConfigured(Context ctx) {
        if (ctx == null) return false;
        String url = backendUrl(ctx);
        if (url.startsWith("https://")) return true;
        return GeminiKeys.github(ctx).has();
    }

    static String statusLabel(Context ctx) {
        String url = backendUrl(ctx);
        if (url.startsWith("https://")) return "● Đã kết nối Cloud đồng bộ GitHub tự động";
        if (GeminiKeys.github(ctx).has()) return "● Đồng bộ bằng khóa GitHub cá nhân (Android Keystore)";
        return "○ Chưa kết nối Cloud · dữ liệu vẫn lưu & dùng ngay trên máy";
    }

    static String testConnection(Context ctx) throws Exception {
        String endpoint = backendUrl(ctx);
        if (endpoint.startsWith("https://")) {
            HttpURLConnection c = open(endpoint, "GET", null);
            int code = c.getResponseCode();
            c.disconnect();
            if (code >= 200 && code < 405) return "Kết nối được Backend (" + code + ")";
            throw new IOException("Backend phản hồi HTTP " + code);
        }
        String token = GeminiKeys.github(ctx).firstSecret();
        if (token.isEmpty()) throw new IOException("Chưa lưu khóa GitHub hoặc URL Backend");
        JSONObject repo = apiJson("GET", API_BASE, token, null);
        JSONObject perms = repo.optJSONObject("permissions");
        boolean canPush = perms != null && perms.optBoolean("push", false);
        String full = repo.optString("full_name", REPO);
        return canPush
                ? "✓ Khóa hợp lệ · có quyền tạo nhánh & PR trên " + full
                : "⚠ Đọc được " + full + " nhưng khóa chưa có quyền Contents/Pull requests (Read & Write)";
    }

    /**
     * Pushes the selected game's dataset onto a new GitHub branch and opens a Pull Request into main.
     * Merges with existing remote file unless overwrite == true.
     */
    static SyncResult syncToGitHub(Context ctx, String gameId, String gameTitle,
                                   Map<String, String> localEntries, boolean overwrite) throws Exception {
        if (gameId == null || gameId.trim().isEmpty() || "default".equals(gameId.trim())) {
            throw new IOException("Hãy chọn một game cụ thể trước khi đồng bộ lên GitHub.");
        }
        if (localEntries == null || localEntries.isEmpty()) {
            throw new IOException("Game này chưa có dữ liệu đã nạp để đồng bộ.");
        }
        String slug = GameDatabase.resolveSlug(ctx, gameId, gameTitle);
        String cleanTitle = (gameTitle == null || gameTitle.trim().isEmpty()) ? slug : gameTitle.trim();

        // Mode A: Intermediate Backend / GitHub App (preferred when configured)
        String endpoint = backendUrl(ctx);
        if (endpoint.startsWith("https://")) {
            return syncViaBackend(endpoint, slug, gameId, cleanTitle, localEntries, overwrite);
        }

        // Mode B: User-owned fine-grained PAT stored in AndroidKeyStore
        String token = GeminiKeys.github(ctx).firstSecret();
        if (token.isEmpty()) {
            throw new IOException("Chưa cấu hình khóa GitHub hoặc URL Backend (không nhúng token trong APK).");
        }

        // 1. Resolve latest main SHA
        JSONObject refObj = apiJson("GET", API_BASE + "/git/ref/heads/" + BASE_BRANCH, token, null);
        String baseSha = refObj.getJSONObject("object").getString("sha");

        // 2. Create isolated dataset branch
        SimpleDateFormat fmt = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        String branch = "dataset/" + slug + "-" + fmt.format(new Date());
        JSONObject createRef = new JSONObject();
        createRef.put("ref", "refs/heads/" + branch);
        createRef.put("sha", baseSha);
        apiJson("POST", API_BASE + "/git/refs", token, createRef);

        // 3. Check existing dataset file on GitHub and merge safely unless overwrite was explicitly confirmed
        String datasetPath = "app/catalog/game_datasets/" + slug + "/localization_vi.json";
        String existingDatasetSha = null;
        LinkedHashMap<String, String> finalEntries = new LinkedHashMap<>();
        JSONObject existingFile = apiJsonAllow404("GET", API_BASE + "/contents/" + datasetPath + "?ref=" + branch, token);
        if (existingFile != null) {
            existingDatasetSha = existingFile.optString("sha", null);
            if (!overwrite) {
                String remoteRaw = decodeGitHubContent(existingFile.optString("content", ""));
                GameDatabase.ParseResult remoteParsed = GameDatabase.parseDataset(remoteRaw, "localization_vi.json");
                finalEntries.putAll(remoteParsed.entries);
            }
        }
        finalEntries.putAll(localEntries);

        // 4. Commit localization_vi.json to the new branch
        String payloadJson = GameDatabase.buildLocalizationPayload(slug, cleanTitle, finalEntries);
        JSONObject putDataset = new JSONObject();
        putDataset.put("message", "dataset(" + slug + "): cập nhật " + finalEntries.size() + " mục cho " + cleanTitle);
        putDataset.put("content", Base64.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
        putDataset.put("branch", branch);
        if (existingDatasetSha != null && !existingDatasetSha.isEmpty()) {
            putDataset.put("sha", existingDatasetSha);
        }
        apiJson("PUT", API_BASE + "/contents/" + datasetPath, token, putDataset);

        // 5. Update manifest.json on the same branch
        String manifestPath = "app/catalog/game_datasets/manifest.json";
        JSONObject manifestFile = apiJsonAllow404("GET", API_BASE + "/contents/" + manifestPath + "?ref=" + branch, token);
        String manifestSha = manifestFile != null ? manifestFile.optString("sha", null) : null;
        String manifestRaw = manifestFile != null ? decodeGitHubContent(manifestFile.optString("content", "")) : "";
        String updatedManifest = GameDatabase.updateManifestJson(manifestRaw, slug, gameId, cleanTitle, finalEntries.size());
        JSONObject putManifest = new JSONObject();
        putManifest.put("message", "dataset(" + slug + "): cập nhật manifest.json (" + finalEntries.size() + " mục)");
        putManifest.put("content", Base64.encodeToString(updatedManifest.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
        putManifest.put("branch", branch);
        if (manifestSha != null && !manifestSha.isEmpty()) {
            putManifest.put("sha", manifestSha);
        }
        apiJson("PUT", API_BASE + "/contents/" + manifestPath, token, putManifest);

        // 6. Open Pull Request into main for review
        JSONObject prReq = new JSONObject();
        prReq.put("title", "dataset(" + slug + "): " + cleanTitle + " (" + finalEntries.size() + " mục Việt hóa)");
        prReq.put("head", branch);
        prReq.put("base", BASE_BRANCH);
        prReq.put("body", "Đồng bộ tự động từ ứng dụng HGH Translator.\n\n"
                + "- **Game:** " + cleanTitle + " (`" + gameId + "`)\n"
                + "- **Slug:** `" + slug + "`\n"
                + "- **Tổng mục sau cập nhật:** " + finalEntries.size() + "\n"
                + "- **Chế độ:** " + (overwrite ? "Ghi đè (đã xác nhận)" : "Gộp an toàn với dataset cũ") + "\n"
                + "- **Tệp cập nhật:** `" + datasetPath + "`, `" + manifestPath + "`\n");
        JSONObject pr = apiJson("POST", API_BASE + "/pulls", token, prReq);
        String prUrl = pr.optString("html_url", "https://github.com/" + REPO + "/pulls");
        return new SyncResult(branch, prUrl, finalEntries.size());
    }

    private static SyncResult syncViaBackend(String endpoint, String slug, String gameId, String title,
                                             Map<String, String> entries, boolean overwrite) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("repo", REPO);
        payload.put("slug", slug);
        payload.put("gameId", gameId);
        payload.put("title", title);
        payload.put("overwrite", overwrite);
        JSONObject map = new JSONObject();
        for (Map.Entry<String, String> kv : entries.entrySet()) map.put(kv.getKey(), kv.getValue());
        payload.put("entries", map);
        JSONObject res = apiJson("POST", endpoint, null, payload);
        String branch = res.optString("branch", "dataset/" + slug);
        String prUrl = res.optString("prUrl", res.optString("html_url", "https://github.com/" + REPO + "/pulls"));
        int total = res.optInt("count", entries.size());
        return new SyncResult(branch, prUrl, total);
    }

    /** Downloads the latest merged dataset for the selected game directly from GitHub main (no token needed). */
    static PullResult pullLatestFromGitHub(Context ctx, String gameId, String gameTitle) throws Exception {
        String manifestRaw = getRawText(RAW_BASE + "manifest.json");
        JSONObject manifest = new JSONObject(manifestRaw);
        JSONArray games = manifest.optJSONArray("games");
        if (games == null) throw new IOException("Manifest trên GitHub không hợp lệ.");

        String lowerId = GameDatabase.normalizeGameId(gameId).toLowerCase(Locale.ROOT);
        String lowerTitle = gameTitle == null ? "" : gameTitle.trim().toLowerCase(Locale.ROOT);
        JSONObject matched = null;
        for (int i = 0; i < games.length(); i++) {
            JSONObject g = games.optJSONObject(i);
            if (g == null) continue;
            if (lowerId.equals(g.optString("slug", "").toLowerCase(Locale.ROOT))) { matched = g; break; }
            JSONArray ids = g.optJSONArray("ids");
            if (ids != null) {
                for (int j = 0; j < ids.length(); j++) {
                    if (lowerId.equals(ids.optString(j, "").toLowerCase(Locale.ROOT))) { matched = g; break; }
                }
            }
            if (matched != null) break;
        }
        if (matched == null && !lowerTitle.isEmpty()) {
            for (int i = 0; i < games.length(); i++) {
                JSONObject g = games.optJSONObject(i);
                if (g == null) continue;
                String t = g.optString("title", "").toLowerCase(Locale.ROOT);
                if (!t.isEmpty() && (lowerTitle.equals(t) || lowerTitle.contains(t))) { matched = g; break; }
                JSONArray aliases = g.optJSONArray("aliases");
                if (aliases != null) {
                    for (int j = 0; j < aliases.length(); j++) {
                        String a = aliases.optString(j, "").toLowerCase(Locale.ROOT);
                        if (!a.isEmpty() && lowerTitle.contains(a)) { matched = g; break; }
                    }
                }
                if (matched != null) break;
            }
        }
        if (matched == null) {
            throw new IOException("Trên GitHub chưa có gói riêng cho «" + (gameTitle == null ? gameId : gameTitle) + "». Bạn có thể tự nhập file Việt hóa rồi đồng bộ lên!");
        }
        String relFile = matched.optString("file", "");
        if (relFile.isEmpty()) throw new IOException("Thiếu đường dẫn file dataset trong manifest.");
        String dsRaw = getRawText(RAW_BASE + relFile);
        GameDatabase.ParseResult parsed = GameDatabase.parseDataset(dsRaw, relFile);
        if (parsed.entries.isEmpty()) throw new IOException("Dataset trên GitHub chưa có cặp dịch có câu gốc.");
        GameDatabase.saveImported(ctx, gameId, parsed.entries, false);
        return new PullResult(
                matched.optString("title", gameTitle),
                parsed.entries.size(),
                matched.optInt("datasetVersion", manifest.optInt("datasetVersion", 1))
        );
    }

    private static String decodeGitHubContent(String b64) {
        if (b64 == null || b64.isEmpty()) return "";
        String clean = b64.replaceAll("\\s+", "");
        byte[] decoded = Base64.decode(clean, Base64.DEFAULT);
        return new String(decoded, StandardCharsets.UTF_8);
    }

    private static HttpURLConnection open(String url, String method, String token) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(25000);
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("User-Agent", "HGH-Translations-Android");
        conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        if (token != null && !token.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + token);
        }
        return conn;
    }

    private static String getRawText(String url) throws IOException {
        HttpURLConnection conn = open(url, "GET", null);
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("GitHub phản hồi HTTP " + code);
            return readBody(conn.getInputStream());
        } finally {
            conn.disconnect();
        }
    }

    private static JSONObject apiJsonAllow404(String method, String url, String token) throws Exception {
        HttpURLConnection conn = open(url, method, token);
        try {
            int code = conn.getResponseCode();
            if (code == 404) return null;
            String body = readBody(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
            if (code < 200 || code >= 300) throw new IOException(shortGitHubError(code, body));
            return new JSONObject(body);
        } finally {
            conn.disconnect();
        }
    }

    private static JSONObject apiJson(String method, String url, String token, JSONObject bodyObj) throws Exception {
        HttpURLConnection conn = open(url, method, token);
        try {
            if (bodyObj != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                byte[] bytes = bodyObj.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int code = conn.getResponseCode();
            String body = readBody(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
            if (code < 200 || code >= 300) throw new IOException(shortGitHubError(code, body));
            return body.trim().isEmpty() ? new JSONObject() : new JSONObject(body);
        } finally {
            conn.disconnect();
        }
    }

    private static String shortGitHubError(int code, String body) {
        if (code == 401) return "Khóa GitHub không hợp lệ hoặc đã hết hạn (HTTP 401)";
        if (code == 403) return "Khóa GitHub thiếu quyền Contents/Pull requests (HTTP 403)";
        if (code == 404) return "Không tìm thấy repo hoặc nhánh trên GitHub (HTTP 404)";
        if (code == 422) return "GitHub từ chối tạo nhánh/PR (HTTP 422)";
        try {
            String msg = new JSONObject(body).optString("message", "");
            if (!msg.isEmpty()) return "GitHub HTTP " + code + ": " + msg;
        } catch (Exception ignored) {
        }
        return "Lỗi GitHub HTTP " + code;
    }

    private static String readBody(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream s = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = s.read(buf)) != -1) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }
}
