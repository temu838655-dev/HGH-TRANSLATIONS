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
        title.setText("HGH Translator");
        title.setTextColor(0xffffc565);
        title.setTextSize(26);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setShadowLayer(1,1,3,0xff91451b);
        title.getPaint().setShader(new android.graphics.LinearGradient(0,0,0,title.getTextSize(),
                new int[]{0xfffff8e4,0xffffdf90,0xfff39a44,0xffffde91},null,android.graphics.Shader.TileMode.CLAMP));
        panel.addView(title);
        address = new EditText(this);
        address.setSingleLine(true);
        address.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        address.setHint("http://192.168.1.20:8765");
        address.setText(getPreferences(0).getString("lan",""));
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
            String raw = address.getText().toString().trim();
            HttpUrl url = lan(raw);
            if (url == null) {
                address.setError("Nhập địa chỉ HTTP nội bộ và cổng hiển thị trên điện thoại");
                address.requestFocus();
                return;
            }
            if (!Settings.canDrawOverlays(this)) return;
            getPreferences(0).edit().putString("lan",raw).apply();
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

    static HttpUrl lan(String raw) {
        if (!raw.matches("http://([0-9]{1,3}[.]){3}[0-9]{1,3}:[1-9][0-9]{0,4}/?")) return null;
        String[] parts = raw.substring(7).split(":")[0].split("[.]");
        for (String part : parts) {
            if (Integer.parseInt(part)>255 || (part.length()>1 && part.startsWith("0"))) return null;
        }
        int a=Integer.parseInt(parts[0]), b=Integer.parseInt(parts[1]);
        if (a!=10 && !(a==172 && b>=16 && b<=31) && !(a==192 && b==168)) return null;
        return HttpUrl.parse(raw);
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
