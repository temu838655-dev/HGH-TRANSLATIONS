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
        final long fileSize = resolveSize(uri);
        if (fileSize > LargeDatasetStore.MAX_IMPORT_BYTES) {
            showDoneDialog("Tệp vượt quá 1 TB", "HGH Translator hỗ trợ nhập tệp dữ liệu JSON tối đa 1 TB.", null);
            return;
        }
        if (shouldStream(fileSize, displayName)) {
            startLargeStreamingFlow(uri, displayName, fileSize);
            return;
        }
        Toast.makeText(this, "Đang đọc tệp dữ liệu cho «" + gameTitle + "»…", Toast.LENGTH_SHORT).show();
        final Context app = getApplicationContext();
        new Thread(() -> {
            try {
                GameDatabase.ParseResult parsed = GameDatabase.parseFromUri(app, uri, displayName);
                long existingCount = GameDatabase.importedCount(app, gameId);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (existingCount > 0) {
                        confirmOverwriteOrMerge(parsed, existingCount);
                    } else {
                        commitAndMaybeSync(parsed, false);
                    }
                });
            } catch (Exception e) {
                final String err = e instanceof android.database.sqlite.SQLiteFullException ? "Không đủ dung lượng để lưu dữ liệu và chỉ mục. Hãy giải phóng bộ nhớ máy rồi thử lại." : e.getMessage() == null ? "Không đọc được tệp Việt hóa" : e.getMessage();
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

    private void startLargeStreamingFlow(Uri uri, String displayName, long fileSize) {
        final Context app = getApplicationContext();
        new Thread(() -> {
            long existingCount = GameDatabase.importedCount(app, gameId);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (existingCount > 0) {
                    new AlertDialog.Builder(this)
                            .setTitle("Nhập tệp dữ liệu lớn (" + formatBytes(fileSize) + ")")
                            .setMessage("Game «" + gameTitle + "» hiện đã có " + existingCount
                                    + " mục dữ liệu.\n\nTệp lớn sẽ được nạp theo luồng trực tiếp vào cơ sở dữ liệu SQLite có chỉ mục tra cứu nhanh cho OCR (hỗ trợ tối đa 1 TB, không tràn RAM).\n\nBạn muốn gộp thêm hay ghi đè?")
                            .setPositiveButton("Gộp thêm (khuyên dùng)", (d, w) -> runLargeStreamingImport(uri, displayName, fileSize, false))
                            .setNeutralButton("Ghi đè toàn bộ", (d, w) -> runLargeStreamingImport(uri, displayName, fileSize, true))
                            .setNegativeButton("Hủy", (d, w) -> finish())
                            .setOnCancelListener(d -> finish())
                            .show();
                } else {
                    runLargeStreamingImport(uri, displayName, fileSize, false);
                }
            });
        }, "DatasetLargeCheck").start();
    }

    private void runLargeStreamingImport(Uri uri, String displayName, long fileSize, boolean overwrite) {
        final java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();
        final android.widget.TextView progressText = new android.widget.TextView(this);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        progressText.setPadding(pad, pad, pad, pad);
        progressText.setText("Đang nạp luồng dữ liệu «" + displayName + "» (" + formatBytes(fileSize) + ")…\n0 mục đã lưu vào SQLite");
        final AlertDialog progressDialog = new AlertDialog.Builder(this)
                .setTitle("Đang nhập dữ liệu lớn")
                .setView(progressText)
                .setCancelable(false)
                .setNegativeButton("Hủy", (d, w) -> cancelled.set(true))
                .create();
        progressDialog.show();
        progressDialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        final Context app = getApplicationContext();
        final String targetId = gameId;
        final String targetTitle = gameTitle;
        new Thread(() -> {
            try {
                LargeDatasetStore.ImportStats stats = GameDatabase.importLargeFromUri(
                        app, targetId, uri, overwrite, fileSize,
                        new LargeDatasetStore.ProgressListener() {
                            @Override public void onProgress(long importedEntries, long bytesRead, long totalBytes) {
                                runOnUiThread(() -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    String pct = totalBytes > 0
                                            ? " (" + Math.min(100, (int) ((bytesRead * 100L) / totalBytes)) + "%)"
                                            : "";
                                    progressText.setText("Đang nạp «" + displayName + "»" + pct + "\n"
                                            + formatBytes(bytesRead) + " / " + formatBytes(totalBytes)
                                            + "\nĐã lưu: " + String.format(java.util.Locale.US, "%,d", importedEntries) + " câu thoại");
                                });
                            }
                            @Override public boolean isCancelled() {
                                return cancelled.get();
                            }
                        });
                SettingsPanel.select(app, targetId, targetTitle);
                CommunityPack.schedule(app,targetId,targetTitle,true);
                final String msg = "Đã nạp thành công " + String.format(java.util.Locale.US, "%,d", stats.importedCount)
                        + " cặp dịch (" + formatBytes(stats.bytesRead) + ") vào «" + targetTitle + "»."
                        + "\n• Tổng mục trên máy (SQLite): " + String.format(java.util.Locale.US, "%,d", stats.totalInDb)
                        + "\n• Tra cứu tức thì offline, 0 token AI, không tràn RAM."
                        + "\n\nXem trạng thái đồng bộ trong Hồ sơ game.";
                runOnUiThread(() -> {
                    try { progressDialog.dismiss(); } catch (Exception ignored) {}
                    showDoneDialog("Đã nhập dữ liệu lớn cho " + targetTitle, msg, null);
                });
            } catch (Exception e) {
                final String err = e instanceof android.database.sqlite.SQLiteFullException ? "Không đủ dung lượng để lưu dữ liệu và chỉ mục. Hãy giải phóng bộ nhớ máy rồi thử lại." : e.getMessage() == null ? "Không nạp được tệp dữ liệu lớn" : e.getMessage();
                runOnUiThread(() -> {
                    try { progressDialog.dismiss(); } catch (Exception ignored) {}
                    showDoneDialog("Không nạp được dataset", err, null);
                });
            }
        }, "DatasetLargeImport").start();
    }

    private void confirmOverwriteOrMerge(GameDatabase.ParseResult parsed, long existingCount) {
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
                CommunityPack.schedule(app,targetId,targetTitle,true);
                String localSummary = "Đã nạp " + parsed.entries.size() + " mục (" + parsed.format.toUpperCase(java.util.Locale.ROOT)
                        + ") vào «" + targetTitle + "» (tổng trên máy: " + totalLocal + " mục).";
                if (parsed.skippedNoSource > 0) {
                    localSummary += "\n• Bỏ qua " + parsed.skippedNoSource + " dòng chưa có câu gốc (AI sẽ tự dịch).";
                }
                final boolean shouldSync = GitHubDatasetSync.isAutoSyncEnabled(app) && GitHubDatasetSync.isConfigured(app);
                if(shouldSync&&GeminiKeys.github(app).has()){
                    final String message=localSummary+" Đã xếp hàng đăng từ điển qua Wi-Fi.";
                    runOnUiThread(()->showDoneDialog("Đã lưu trên máy",message,null));
                    return;
                }
                if (!shouldSync) {
                    final String finalLocal = localSummary + "\n\nBạn có thể dùng ngay (0 token AI). Để đăng gói công khai, cấu hình quyền ghi GitHub trong Hồ sơ game.";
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
                final String err = e instanceof android.database.sqlite.SQLiteFullException ? "Không đủ dung lượng để lưu dữ liệu và chỉ mục. Hãy giải phóng bộ nhớ máy rồi thử lại." : e.getMessage() == null ? "Không lưu được dữ liệu" : e.getMessage();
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
                if (idx >= 0 && !c.isNull(idx)) return c.getString(idx);
            }
        } catch (Exception ignored) {
        }
        String last = uri.getLastPathSegment();
        return last == null ? "localization.json" : last;
    }

    static boolean shouldStream(long size, String name) {
        return size > LargeDatasetStore.STREAMING_THRESHOLD_BYTES ||
                (size <= 0 && name.toLowerCase(java.util.Locale.ROOT).matches(".*[.](json|jsonl|ndjson)"));
    }

    private long resolveSize(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0 && !c.isNull(idx) && c.getLong(idx)>0) return c.getLong(idx);
            }
        } catch (Exception ignored) {
        }
        try (android.content.res.AssetFileDescriptor afd = getContentResolver().openAssetFileDescriptor(uri, "r")) {
            if (afd != null && afd.getLength() > 0) return afd.getLength();
        } catch (Exception ignored) {
        }
        return -1L;
    }

    private static String formatBytes(long bytes) {
        if (bytes < 0) return "đang đọc…";
        if (bytes >= 1024L * 1024L * 1024L * 1024L) {
            return String.format(java.util.Locale.US, "%.2f TB", bytes / (1024.0 * 1024.0 * 1024.0 * 1024.0));
        }
        if (bytes >= 1024L * 1024L * 1024L) {
            return String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
        }
        if (bytes >= 1024L * 1024L) {
            return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        }
        return (bytes / 1024L) + " KB";
    }
}
