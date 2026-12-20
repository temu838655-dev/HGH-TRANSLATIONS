package vn.hgh.tv;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.*;
import okhttp3.HttpUrl;

public class Home extends Activity {
    private TextView status;
    private Button permission, connect;
    private EditText address;
    private final Runnable refresh = new Runnable() {
        public void run() {
            status.setText(Captions.status);
            status.postDelayed(this, 400);
        }
    };

    private Button action(LinearLayout row, String name) {
        Button button = new Button(this);
        button.setText(name);
        button.setAllCaps(false);
        row.addView(button);
        return button;
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setBackgroundColor(0xff110f13);
        panel.setPadding(64,20,64,20);
        setContentView(panel);
        TextView title = new TextView(this);
        title.setText("HGH-TRAÁNLATOR    /    PHỤ ĐỀ TV");
        title.setTextColor(0xffffc565);
        title.setTextSize(24);
        panel.addView(title);
        address = new EditText(this);
        address.setSingleLine(true);
        address.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        address.setHint("https://companion.example.com");
        address.setText(getPreferences(0).getString("url",""));
        panel.addView(address, -1, -2);
        LinearLayout row = new LinearLayout(this);
        panel.addView(row);
        permission = action(row,"Cho phép hiển thị");
        permission.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException | SecurityException e) {
                Captions.status = "TV không mở được cài đặt. Kiểm tra quyền hiển thị trên ứng dụng khác.";
            }
        });
        connect = action(row,"Lấy mã kết nối");
        connect.setOnClickListener(v -> {
            HttpUrl url = HttpUrl.parse(address.getText().toString().trim());
            if (url == null || !url.isHttps() || !url.encodedPath().equals("/") ||
                url.query()!=null || url.fragment()!=null || !url.username().isEmpty() || !url.password().isEmpty()) {
                address.setError("Nhập địa chỉ HTTPS gốc, không kèm đường dẫn hoặc mật khẩu");
                address.requestFocus();
                return;
            }
            if (!Settings.canDrawOverlays(this)) return;
            getPreferences(0).edit().putString("url",url.toString()).apply();
            startForegroundService(new Intent(this,Captions.class).putExtra("url",url.toString()));
        });
        action(row,"Dừng").setOnClickListener(v -> {
            stopService(new Intent(this,Captions.class));
            Captions.status = "Đã dừng";
        });
        status = new TextView(this);
        status.setGravity(Gravity.CENTER);
        status.setTextSize(20);
        status.setPadding(10,24,10,10);
        panel.addView(status);
    }

    @Override protected void onResume() {
        super.onResume();
        boolean allowed = Settings.canDrawOverlays(this);
        connect.setEnabled(allowed);
        permission.setEnabled(!allowed);
        refresh.run();
    }

    @Override protected void onPause() {
        status.removeCallbacks(refresh);
        super.onPause();
    }
}
