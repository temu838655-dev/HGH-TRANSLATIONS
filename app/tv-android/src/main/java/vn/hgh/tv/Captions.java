package vn.hgh.tv;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Icon;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import org.json.JSONObject;
import okhttp3.*;
import java.util.concurrent.TimeUnit;

public class Captions extends Service {
    static String status = "Cho phép hiển thị trên ứng dụng khác rồi nhập địa chỉ Companion.";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final OkHttpClient client = new OkHttpClient.Builder()
        .followRedirects(false).pingInterval(20,TimeUnit.SECONDS).build();
    private WebSocket active;
    private WindowManager manager;
    private Subtitle overlay;
    private boolean ready;
    private final Runnable clear = () -> { if (overlay != null) overlay.setVisibility(View.GONE); };

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if ("stop".equals(intent.getAction())) {
            status = "Đã dừng";
            stopSelf();
            return START_NOT_STICKY;
        }
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel("tv","Phụ đề TV",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this,0,new Intent(this,Home.class),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this,1,new Intent(this,Captions.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        startForeground(1,new Notification.Builder(this,"tv").setSmallIcon(R.drawable.mark)
            .setContentTitle("HGH-TRAÁNLATOR · Phụ đề TV").setContentIntent(open).setOngoing(true)
            .addAction(new Notification.Action.Builder(Icon.createWithResource(this,R.drawable.mark),"Dừng",stop).build()).build());

        detach();
        if (!Settings.canDrawOverlays(this)) {
            fail("Thiếu quyền hiển thị trên ứng dụng khác");
            return START_NOT_STICKY;
        }
        String base = intent.getStringExtra("url");
        status = "Đang kết nối…";
        Request request = new Request.Builder().url(base + "tv/live")
            .header("Origin",base.substring(0,base.length()-1)).build();
        active = client.newWebSocket(request,new WebSocketListener() {
            @Override public void onOpen(WebSocket ws, Response response) { ws.send("PAIR"); }
            @Override public void onMessage(WebSocket ws, String message) {
                ui.post(() -> { if (ws == active) receive(message); });
            }
            @Override public void onClosing(WebSocket ws, int code, String reason) {
                ws.close(1000,null);
                disconnected(ws);
            }
            @Override public void onFailure(WebSocket ws, Throwable error, Response response) {
                disconnected(ws);
            }
            private void disconnected(WebSocket ws) {
                ui.post(() -> { if (ws == active) fail("Đã ngắt kết nối. Kiểm tra mạng và lấy mã mới."); });
            }
        });
        return START_NOT_STICKY;
    }

    private void receive(String message) {
        try {
            JSONObject data = new JSONObject(message);
            if (!ready && data.optString("code").matches("[0-9]{8}")) {
                status = "Nhập mã này trên điện thoại\n" + data.getString("code");
            } else if (!ready && data.optBoolean("ready")) {
                manager = getSystemService(WindowManager.class);
                WindowManager.LayoutParams params = new WindowManager.LayoutParams(-1,-2,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT);
                params.gravity = Gravity.BOTTOM;
                params.y = getResources().getDisplayMetrics().heightPixels / 12;
                params.alpha = 0.8f;
                Subtitle view = new Subtitle(this);
                view.setVisibility(View.GONE);
                manager.addView(view,params);
                overlay = view;
                ready = true;
                status = "Đã ghép · Chuyển sang game để xem phụ đề";
            } else if (ready && data.has("text")) {
                ui.removeCallbacks(clear);
                String text = data.getString("text").trim();
                if (text.isEmpty()) clear.run();
                else {
                    overlay.show(text.substring(0,Math.min(4096,text.length())),data.optJSONObject("style"));
                    ui.postDelayed(clear,6000);
                }
            }
        } catch (Exception e) {
            fail("Kiểm tra quyền hiển thị và phiên bản Companion");
        }
    }

    private void fail(String message) {
        status = message;
        detach();
        stopSelf();
    }

    private void detach() {
        ready = false;
        if (active != null) { active.cancel(); active = null; }
        ui.removeCallbacks(clear);
        if (overlay != null) {
            if (overlay.isAttachedToWindow()) manager.removeViewImmediate(overlay);
            overlay = null;
        }
    }

    @Override public void onDestroy() {
        detach();
        client.connectionPool().evictAll();
        client.dispatcher().executorService().shutdown();
        super.onDestroy();
    }

    static class Subtitle extends View {
        private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private StaticLayout layout;
        private int color, outline, stroke;
        Subtitle(Context context) {
            super(context);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
        }
        static int color(String value, int fallback) {
            return value.matches("#[a-fA-F0-9]{6}") ? Color.parseColor(value) : fallback;
        }
        void show(String text, JSONObject style) {
            if (style == null) style = new JSONObject();
            color = color(style.optString("color"),Color.WHITE);
            outline = color(style.optString("outline"),Color.BLACK);
            stroke = Math.max(0,Math.min(12,style.optInt("width",2)));
            int size = Math.max(40,Math.min(250,style.optInt("size",100)));
            paint.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
                size * 0.24f,getResources().getDisplayMetrics()));
            int width = getResources().getDisplayMetrics().widthPixels * 9 / 10;
            layout = StaticLayout.Builder.obtain(text,0,text.length(),paint,width)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(4)
                .setEllipsize(TextUtils.TruncateAt.END).build();
            setVisibility(VISIBLE);
            requestLayout();
            invalidate();
        }
        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w),resolveSize(layout==null ? 0 : layout.getHeight()+2*stroke,h));
        }
        @Override protected void onDraw(Canvas canvas) {
            if (layout == null) return;
            canvas.translate((getWidth()-layout.getWidth())/2f,stroke);
            if (stroke > 0) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeWidth(stroke*2f);
                paint.setColor(outline);
                layout.draw(canvas);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            layout.draw(canvas);
        }
    }
}
