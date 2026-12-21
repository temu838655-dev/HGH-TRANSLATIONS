package vn.hgh;

import android.app.Activity;
import android.content.*;
import android.net.*;
import android.os.*;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.*;
import java.net.*;

public class TvLab extends Activity {
    private TvHub hub;
    private EditText code;
    private TextView status;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable timer = new Runnable() {
        public void run() {
            if (hub == null) return;
            hub.tick();
            ui.postDelayed(this, 1000);
        }
    };

    private InetAddress wifi() {
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        Network net = cm.getActiveNetwork();
        NetworkCapabilities caps = cm.getNetworkCapabilities(net);
        LinkProperties link = cm.getLinkProperties(net);
        if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && link != null)
            for (LinkAddress addr : link.getLinkAddresses())
                if (addr.getAddress() instanceof Inet4Address && addr.getAddress().isSiteLocalAddress())
                    return addr.getAddress();
        return null;
    }

    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48,80,48,48);
        scroll.addView(box);
        setContentView(scroll);
        TextView info = new TextView(this);
        info.setTextSize(22);
        box.addView(info);
        InetAddress ip = wifi();
        if (ip == null) {
            info.setText("Hãy kết nối Wi-Fi IPv4 riêng rồi mở lại HGH TV Lab.");
            return;
        }
        info.setText("HGH TV Lab  •  LAN thử nghiệm chưa mã hóa\nNhập IP này trên TV\n" + ip.getHostAddress());
        status = new TextView(this);
        box.addView(status);
        code = new EditText(this);
        code.setHint("Mã 8 số trên TV");
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        code.setSaveEnabled(false);
        box.addView(code);
        hub = new TvHub(new InetSocketAddress(ip, 18765), msg -> ui.post(() -> status.setText(msg)));
        button(box, "Quét QR bằng ZXing", () -> {
            try {
                startActivityForResult(new Intent("com.google.zxing.client.android.SCAN")
                    .setPackage("com.google.zxing.client.android").putExtra("SCAN_MODE","QR_CODE_MODE"), 1);
            } catch (ActivityNotFoundException e) { status.setText("Chưa có ZXing Scanner · Hãy nhập mã"); }
        });
        button(box, "Xác nhận ghép TV", () -> {
            hub.approve(code.getText().toString());
            code.setText("");
        });
        button(box, "Gửi câu mẫu", () -> hub.sample(false));
        button(box, "Xóa phụ đề", () -> hub.sample(true));
        Intent play = new Intent().setClassName(this, "vn.hgh.Play");
        if (!getPackageManager().queryIntentActivities(play, 0).isEmpty()) {
            button(box, "Bắt đầu dịch khi chơi PS4 / PS5", () -> {
                if (!hub.connected()) {
                    status.setText("Ghép TV trước khi chơi");
                    return;
                }
                new android.app.AlertDialog.Builder(this)
                    .setMessage("Gửi bản dịch qua Wi-Fi chưa mã hóa tới TV đã ghép? Chỉ dùng trên mạng thử riêng với nội dung không nhạy cảm.")
                    .setNegativeButton("Hủy", null)
                    .setPositiveButton("Gửi phụ đề", (dialog, which) -> {
                        play.putExtra("vn.hgh.TV_OUTPUT", new ResultReceiver(ui) {
                            protected void onReceiveResult(int result, Bundle data) {
                                if (hub != null && result == 1)
                                    hub.caption(data.getString("text"), data.getString("source"));
                            }
                        });
                        startActivity(play);
                    }).show();
            });
        }
        button(box, "Đóng phiên", this::finish);
        hub.start();
        ui.post(timer);
    }
    private void button(LinearLayout box, String label, Runnable run) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(v -> run.run());
        box.addView(b);
    }
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if (request == 1 && result == RESULT_OK && data != null) {
            String value = data.getStringExtra("SCAN_RESULT");
            if (value != null && value.matches("HGH1:[0-9]{8}")) code.setText(value.substring(5));
        }
    }
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        TvHub old = hub;
        hub = null;
        if (old != null) new Thread(() -> {
            try { old.stop(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }).start();
        super.onDestroy();
    }
}
