package vn.hgh;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.widget.Toast;
import java.util.LinkedHashMap;

/**
 * Game-scoped dataset importer:
 * 1. Requires a specific game selected first (never blindly imports into "default").
 * 2. Asks explicit confirmation (Merge vs Overwrite) before replacing an existing dataset.
 * 3. Saves locally first so the player can use it immediately offline.
 * 4. When Internet + safe GitHub Sync (Backend/GitHub App or Keystore token) are configured,
 *    automatically creates a dataset branch, commits localization_vi.json + manifest.json,
 *    and opens a Pull Request into main.
 */
public final class DatasetImportActivity extends Activity {
    private static final int REQ_PICK = 9104;
    private String gameId = "";
    private String gameTitle = "";

    static void launch(Context context, String gameId, String gameTitle) {
        if (gameId == null || gameId.trim().isEmpty() || "default".equals(gameId.trim())) {
            Toast.makeText(context, "Hãy chọn một game cụ thể trong Kho game trước khi nhập dataset.", Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = new Intent(context, DatasetImportActivity.class)
                .putExtra("gameId", gameId.trim())
                .putExtra("gameTitle", gameTitle == null ? gameId.trim() : gameTitle.trim());
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String id = getIntent().getStringExtra("gameId");
        String title = getIntent().getStringExtra("gameTitle");
        if (id == null || id.trim().isEmpty() || "default".equals(id.trim())) {
            Toast.makeText(this, "Vui lòng chọn game trước khi nhập dữ liệu.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        gameId = id.trim();
        gameTitle = (title != null && !title.trim().isEmpty()) ? title.trim() : gameId;

        if (savedInstanceState == null) {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*");
            try {
                startActivityForResult(pick, REQ_PICK);
            } catch (Exception e) {
                Toast.makeText(this, "Không mở được trình chọn tệp trên máy.", Toast.LENGTH_LONG).show();
                finish();
            }
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK || resultCode != RESULT_OK || data == null || data.getData() == null) {
            finish();
            return;
        }
        final Uri uri = data.getData();
        final String displayName = resolveName(uri);
        Toast.makeText(this, "Đang đọc tệp dữ liệu cho «" + gameTitle + "»…", Toast.LENGTH_SHORT).show();
        final Context app = getApplicationContext();
        new Thread(() -> {
            try {
                GameDatabase.ParseResult parsed = GameDatabase.parseFromUri(app, uri, displayName);
                int existingCount = GameDatabase.readImported(app, gameId).size();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (existingCount > 0) {
                        confirmOverwriteOrMerge(parsed, existingCount);
                    } else {
                        commitAndMaybeSync(parsed, false);
                    }
                });
            } catch (Exception e) {
                final String err = e.getMessage() == null ? "Không đọc được tệp Việt hóa" : e.getMessage();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    new AlertDialog.Builder(this)
                            .setTitle("Không nạp được dataset")
                            .setMessage(err)
                            .setPositiveButton("Đóng", (d, w) -> finish())
                            .setOnCancelListener(d -> finish())
                            .show();
                });
            }
        }, "DatasetParse").start();
    }

    private void confirmOverwriteOrMerge(GameDatabase.ParseResult parsed, int existingCount) {
        StringBuilder msg = new StringBuilder();
        msg.append("Game «").append(gameTitle).append("» hiện đã có ")
                .append(existingCount).append(" mục dữ liệu đã nạp.\n\n")
                .append("Tệp vừa chọn có ").append(parsed.entries.size())
                .append(" cặp dịch (").append(parsed.format.toUpperCase(java.util.Locale.ROOT)).append(").");
        if (parsed.skippedNoSource > 0) {
            msg.append("\n(Bỏ qua ").append(parsed.skippedNoSource).append(" dòng chưa có câu gốc tiếng Anh.)");
        }
        msg.append("\n\nBạn muốn gộp thêm hay ghi đè dữ liệu cũ?");
        new AlertDialog.Builder(this)
                .setTitle("Xác nhận cập nhật dataset")
                .setMessage(msg.toString())
                .setPositiveButton("Gộp thêm (khuyên dùng)", (d, w) -> commitAndMaybeSync(parsed, false))
                .setNeutralButton("Ghi đè toàn bộ", (d, w) -> confirmExplicitOverwrite(parsed))
                .setNegativeButton("Hủy", (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
    }

    private void confirmExplicitOverwrite(GameDatabase.ParseResult parsed) {
        new AlertDialog.Builder(this)
                .setTitle("Xác nhận ghi đè")
                .setMessage("Thao tác này sẽ thay thế toàn bộ dữ liệu cũ của «" + gameTitle + "» bằng " + parsed.entries.size() + " mục mới. Tiếp tục?")
                .setPositiveButton("Ghi đè", (d, w) -> commitAndMaybeSync(parsed, true))
                .setNegativeButton("Quay lại", (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
    }

    private void commitAndMaybeSync(GameDatabase.ParseResult parsed, boolean overwrite) {
        final Context app = getApplicationContext();
        final String targetId = gameId;
        final String targetTitle = gameTitle;
        new Thread(() -> {
            try {
                int totalLocal = GameDatabase.saveImported(app, targetId, parsed.entries, overwrite);
                SettingsPanel.select(app, targetId, targetTitle);
                String localSummary = "Đã nạp " + parsed.entries.size() + " mục (" + parsed.format.toUpperCase(java.util.Locale.ROOT)
                        + ") vào «" + targetTitle + "» (tổng trên máy: " + totalLocal + " mục).";
                if (parsed.skippedNoSource > 0) {
                    localSummary += "\n• Bỏ qua " + parsed.skippedNoSource + " dòng chưa có câu gốc (AI sẽ tự dịch).";
                }
                final boolean shouldSync = GitHubDatasetSync.isAutoSyncEnabled(app) && GitHubDatasetSync.isConfigured(app);
                if (!shouldSync) {
                    final String finalLocal = localSummary + "\n\nBạn có thể dùng ngay (0 token AI). Muốn tự tạo nhánh & Pull Request lên GitHub, hãy bật Đồng bộ GitHub trong Hồ sơ game.";
                    runOnUiThread(() -> showDoneDialog("Đã nhập dataset cho " + targetTitle, finalLocal, null));
                    return;
                }
                runOnUiThread(() -> Toast.makeText(app, "Đã lưu trên máy · đang tạo nhánh & PR lên GitHub…", Toast.LENGTH_SHORT).show());
                LinkedHashMap<String, String> allLocal = GameDatabase.readImported(app, targetId);
                try {
                    GitHubDatasetSync.SyncResult sync = GitHubDatasetSync.syncToGitHub(app, targetId, targetTitle, allLocal, overwrite);
                    final String msg = localSummary
                            + "\n\n✓ Đã đồng bộ lên GitHub an toàn:"
                            + "\n• Nhánh: " + sync.branch
                            + "\n• Tổng mục trên nhánh: " + sync.totalEntries
                            + "\n• Đã mở Pull Request để kiểm tra trước khi nhập vào main.";
                    runOnUiThread(() -> showDoneDialog("Đã nhập & tạo PR trên GitHub", msg, sync.prUrl));
                } catch (Exception syncErr) {
                    final String err = syncErr.getMessage() == null ? "Không đồng bộ được" : syncErr.getMessage();
                    final String msg = localSummary
                            + "\n\n⚠ Dữ liệu đã dùng được ngay trên máy, nhưng chưa đồng bộ lên GitHub: " + err
                            + "\nBạn có thể bấm «Đồng bộ lên GitHub» lại trong Hồ sơ game khi có mạng.";
                    runOnUiThread(() -> showDoneDialog("Đã lưu trên máy (chờ đồng bộ GitHub)", msg, null));
                }
            } catch (Exception e) {
                final String err = e.getMessage() == null ? "Không lưu được dữ liệu" : e.getMessage();
                runOnUiThread(() -> showDoneDialog("Lỗi lưu dataset", err, null));
            }
        }, "DatasetCommitSync").start();
    }

    private void showDoneDialog(String title, String message, String prUrl) {
        if (isFinishing() || isDestroyed()) {
            Toast.makeText(getApplicationContext(), title, Toast.LENGTH_LONG).show();
            return;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Xong", (d, w) -> finish())
                .setOnCancelListener(d -> finish());
        if (prUrl != null && prUrl.startsWith("https://")) {
            b.setNeutralButton("Mở Pull Request", (d, w) -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(prUrl)));
                } catch (Exception ignored) {
                }
                finish();
            });
        }
        b.show();
    }

    private String resolveName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Exception ignored) {
        }
        String last = uri.getLastPathSegment();
        return last == null ? "localization.json" : last;
    }
}
