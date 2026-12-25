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
    static String status = "Cho phép hiển thị trên ứng dụng khác rồi nhập địa chỉ trên điện thoại.";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final OkHttpClient client = new OkHttpClient.Builder()
        .followRedirects(false).proxy(java.net.Proxy.NO_PROXY).callTimeout(5,TimeUnit.SECONDS).build();
    private final java.util.concurrent.ExecutorService network = java.util.concurrent.Executors.newSingleThreadExecutor();
    private String base, session;
    private Long lastSeq;
    private boolean ackSupported;
    private Call active;
    private final Runnable poll = () -> request("caption",session);
    private WindowManager manager;
    private Subtitle overlay;
    private boolean ready;
    private android.speech.tts.TextToSpeech tts;
    private boolean ttsReady;
    private final Runnable clear = () -> { if (overlay != null) overlay.setVisibility(View.GONE); };

    @Override public IBinder onBind(Intent intent) { return null; }

    private void ensureTts() {
        if (tts != null) return;
        tts = new android.speech.tts.TextToSpeech(this, code -> ui.post(() -> {
            if (tts == null || code != android.speech.tts.TextToSpeech.SUCCESS) return;
            tts.setAudioAttributes(new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                .build());
            ttsReady = tts.setLanguage(java.util.Locale.forLanguageTag("vi-VN")) >= 0;
        }));
    }

    private void speak(String text, JSONObject style) {
        if (!ttsReady || tts == null || text == null || text.isEmpty()) return;
        if (style != null && !style.optBoolean("speak", false)) return;
        float speed = style == null ? 1f : (float) Math.max(0.8, Math.min(2.0, style.optDouble("speed", 1.0)));
        float pitch = 1.0f, vol = 1.0f;
        boolean emotion = style == null || style.optBoolean("emotion", true);
        if (emotion) {
            String low = text.toLowerCase(java.util.Locale.ROOT);
            if (low.contains("thì thầm") || low.contains("suỵt") || low.contains("nói nhỏ")) {
                pitch = 0.93f; speed *= 0.84f; vol = 0.62f;
            } else if (low.contains("?!") || low.contains("!?") || low.contains("trời ơi") || low.contains("không thể nào")) {
                pitch = 1.22f; speed *= 1.08f;
            } else if (low.contains("tức giận") || low.contains("chết tiệt") || low.contains("khốn kiếp") || low.contains("im đi") || low.contains("biến đi")) {
                pitch = 0.90f; speed *= 1.12f;
            } else if (low.contains("sợ") || low.contains("cứu") || low.contains("nguy hiểm") || low.contains("chạy mau")) {
                pitch = 1.14f; speed *= 1.14f; vol = 0.96f;
            } else if (low.contains("!!") || low.contains("hét") || low.contains("dừng lại!")) {
                pitch = 1.18f; speed *= 1.16f;
            } else if (low.contains("buồn") || low.contains("khóc") || low.contains("xin lỗi") || low.contains("tạm biệt") || text.endsWith("...") || text.endsWith("…")) {
                pitch = 0.86f; speed *= 0.86f; vol = 0.88f;
            } else if (low.contains("vui") || low.contains("hạnh phúc") || low.contains("tuyệt vời") || low.contains("chúc mừng") || low.contains("cảm ơn") || low.contains("ha ha")) {
                pitch = 1.12f; speed *= 1.06f;
            } else if (text.endsWith("?") || text.endsWith("？")) {
                pitch = 1.12f;
            } else if (text.endsWith("!") || text.endsWith("！")) {
                pitch = 1.06f; speed *= 1.08f;
            }
        }
        tts.setPitch(Math.max(0.65f, Math.min(1.65f, pitch)));
        tts.setSpeechRate(Math.max(0.65f, Math.min(2.0f, speed)));
        android.os.Bundle bundle = new android.os.Bundle();
        bundle.putFloat(android.speech.tts.TextToSpeech.Engine.KEY_PARAM_VOLUME, vol);
        tts.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, bundle, "tv-" + System.nanoTime());
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || "stop".equals(intent.getAction())) {
            status = "Đã dừng";
            stopSelf();
            return START_NOT_STICKY;
        }
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel("tv","Phụ đề TV",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this,0,new Intent(this,Home.class),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this,1,new Intent(this,Captions.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        startForeground(1,new Notification.Builder(this,"tv").setSmallIcon(R.drawable.mark)
            .setContentTitle("HGH Translator").setContentIntent(open).setOngoing(true)
            .addAction(new Notification.Action.Builder(Icon.createWithResource(this,R.drawable.mark),"Dừng",stop).build()).build());

        detach();
        if (!Settings.canDrawOverlays(this)) {
            fail("Thiếu quyền hiển thị trên ứng dụng khác");
            return START_NOT_STICKY;
        }
        base = intent.getStringExtra("url");
        if (base == null || HttpUrl.parse(base+"tv/pair") == null) {
            fail("Địa chỉ kết nối không hợp lệ");
            return START_NOT_STICKY;
        }
        ensureTts();
        status = "Đang kết nối…";
        request("pair",null);
        return START_NOT_STICKY;
    }

    private void request(String path, String key) {
        HttpUrl parsed = base == null ? null : HttpUrl.parse(base+"tv/"+path);
        if (parsed == null) { fail("Địa chỉ kết nối không hợp lệ"); return; }
        HttpUrl.Builder url = parsed.newBuilder();
        if (key!=null) url.addQueryParameter("session",key);
        if (path.equals("caption") && ackSupported && lastSeq!=null)
            url.addQueryParameter("ack",Long.toString(lastSeq));
        Request.Builder builder = new Request.Builder().url(url.build()).header("Cache-Control","no-store");
        if (!path.equals("caption")) builder.post(RequestBody.create(MediaType.get("text/plain"),"{}"));
        Call call = client.newCall(builder.build());
        boolean disconnect = path.equals("disconnect");
        if (!disconnect) active = call;
        network.execute(() -> {
            String payload = null;
            try (Response response = call.execute()) {
                ResponseBody body = response.body();
                if (!disconnect && response.code()==200 && body!=null && !body.source().request(65537)) {
                    payload = body.string();
                }
            } catch (java.io.IOException ignored) {}
            if (disconnect) return;
            String message = payload;
            ui.post(() -> {
                if (active != call) return;
                active = null;
                if (message==null) fail("Đã ngắt kết nối. Kiểm tra Wi-Fi và lấy mã mới.");
                else receive(message);
            });
        });
    }

    private void receive(String message) {
        try {
            JSONObject data = new JSONObject(message);
            if (session==null) {
                String token=data.getString("session");
                String code=data.getString("code");
                if (!code.matches("[0-9]{8}") || token.isEmpty()) throw new IllegalArgumentException();
                session=token;
                ackSupported=data.optBoolean("ackSupported",false);
                status = "Xác nhận mã trùng khớp trên điện thoại\n" + code;
            } else if (!ready && data.getBoolean("ready")) {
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
            }
            long seq = data.getLong("seq");
            if (ready && seq >= 0 && (lastSeq == null || seq > lastSeq)) {
                lastSeq = seq;
                ui.removeCallbacks(clear);
                String text = data.getString("text").trim();
                if (text.isEmpty()) clear.run();
                else {
                    JSONObject style=data.optJSONObject("style");
                    int position=style==null?2:style.optInt("position",2);
                    WindowManager.LayoutParams layout=(WindowManager.LayoutParams)overlay.getLayoutParams();
                    int gravity=position==0?Gravity.TOP:position==1?Gravity.CENTER:Gravity.BOTTOM;
                    if(layout.gravity!=gravity){
                        layout.gravity=gravity;
                        layout.y=position==1?0:getResources().getDisplayMetrics().heightPixels/12;
                        manager.updateViewLayout(overlay,layout);
                    }
                    String clipped = text.substring(0,Math.min(4096,text.length()));
                    boolean audioOnly = style != null && style.optBoolean("audioOnly", false);
                    if (audioOnly) {
                        overlay.setVisibility(View.GONE);
                    } else {
                        overlay.show(clipped,style);
                        ui.postDelayed(clear,8000);
                    }
                    speak(clipped,style);
                }
            }
            ui.postDelayed(poll,350);
        } catch (Exception e) {
            fail("Kiểm tra quyền hiển thị và ứng dụng trên điện thoại");
        }
    }

    private void fail(String message) {
        status = message;
        detach();
        stopSelf();
    }

    private void detach() {
        ready = false;
        ui.removeCallbacks(poll);
        if (session!=null) request("disconnect",session);
        session=null;
        lastSeq=null;
        ackSupported=false;
        if (active != null) { active.cancel(); active = null; }
        ui.removeCallbacks(clear);
        if (tts != null) tts.stop();
        if (overlay != null) {
            if (overlay.isAttachedToWindow()) manager.removeViewImmediate(overlay);
            overlay = null;
        }
    }

    @Override public void onDestroy() {
        detach();
        if (tts != null) {
            tts.shutdown();
            tts = null;
            ttsReady = false;
        }
        network.execute(() -> client.connectionPool().evictAll());
        network.shutdown();
        client.dispatcher().executorService().shutdown();
        super.onDestroy();
    }

    static class Subtitle extends View {
        private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private StaticLayout layout;
        private int color, outline, stroke, theme;
        private boolean overlayBox;
        private float cornerRadius = 18f;
        private static final int[] THEME_BG = {
            0xc80a0a0e, // 0 default overlay
            0xe004182a, // 1 Neon biển
            0xdc0e0a1c, // 2 Viền neon
            0xeb142848, // 3 Dải màu (gradient)
            0xf2f8f3e6, // 4 Nền kem
            0xb80a0a0e, // 5 Tối giản
            0xeb0d121a, // 6 Khung game
            0xdc000000, // 7 Điện ảnh
            0xeb100e0b, // 8 Viền vàng
            0xe6071613, // 9 HUD
            0x990c0c10  // 10 Viền mảnh
        };
        private static final int[] THEME_BORDER = {
            0x00000000,
            0xff22d3ee,
            0xffe879f9,
            0x3dffffff,
            0xffd6c7a1,
            0x00000000,
            0xff60a5fa,
            0x2effffff,
            0xffe8cb93,
            0xff34d399,
            0x57ffffff
        };
        private static final float[] THEME_RADIUS = {18f, 18f, 18f, 18f, 18f, 12f, 6f, 3f, 18f, 8f, 14f};

        Subtitle(Context context) {
            super(context);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            bgPaint.setColor(0xc80a0a0e);
            borderPaint.setStyle(Paint.Style.STROKE);
        }
        static int color(String value, int fallback) {
            return value.matches("#[a-fA-F0-9]{6}") ? Color.parseColor(value) : fallback;
        }
        void show(String text, JSONObject style) {
            if (style == null) style = new JSONObject();
            paint.setTypeface(Typeface.create(style.optBoolean("handwriting",false)?"cursive":"sans-serif",
                style.optBoolean("bold",true)?Typeface.BOLD:Typeface.NORMAL));
            theme = Math.max(0, Math.min(10, style.optInt("theme", 0)));
            color = theme == 4 ? 0xff1b1814 : color(style.optString("color"),Color.WHITE);
            outline = color(style.optString("outline"),Color.BLACK);
            stroke = theme == 4 ? 0 : Math.max(0,Math.min(12,style.optInt("width",2)));
            overlayBox = theme > 0 || style.optBoolean("overlay",false);
            cornerRadius = THEME_RADIUS[theme];
            bgPaint.setShader(null);
            bgPaint.setColor(THEME_BG[theme]);
            borderPaint.setColor(THEME_BORDER[theme]);
            borderPaint.setStrokeWidth(theme == 10 || theme == 7 || theme == 3 ? 2f : 4f);
            boolean numbered = style.optBoolean("numbered",false);
            int size = Math.max(40,Math.min(250,style.optInt("size",100)));
            paint.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
                size * 0.24f,getResources().getDisplayMetrics()));
            int width = getResources().getDisplayMetrics().widthPixels * 9 / 10;
            layout = StaticLayout.Builder.obtain(text,0,text.length(),paint,width)
                .setAlignment(numbered?Layout.Alignment.ALIGN_NORMAL:Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(numbered?8:4)
                .setEllipsize(TextUtils.TruncateAt.END).build();
            setVisibility(VISIBLE);
            requestLayout();
            invalidate();
        }
        @Override protected void onMeasure(int w, int h) {
            int pad = overlayBox ? 28 : 0;
            setMeasuredDimension(MeasureSpec.getSize(w),resolveSize(layout==null ? 0 : layout.getHeight()+2*stroke+pad,h));
        }
        @Override protected void onDraw(Canvas canvas) {
            if (layout == null) return;
            if (overlayBox) {
                float padX = 24f, padY = 14f;
                float left = Math.max(8f, (getWidth()-layout.getWidth())/2f - padX);
                float right = Math.min(getWidth()-8f, left + layout.getWidth() + padX*2f);
                float bottom = layout.getHeight()+2*stroke+padY*2f;
                if (theme == 3) {
                    bgPaint.setShader(new LinearGradient(left, 0f, right, 0f,
                        new int[]{0xeb1c103a, 0xeb102c4a, 0xeb381630}, null, Shader.TileMode.CLAMP));
                }
                canvas.drawRoundRect(left, 2f, right, bottom - 2f, cornerRadius, cornerRadius, bgPaint);
                if (THEME_BORDER[theme] != 0) {
                    canvas.drawRoundRect(left, 2f, right, bottom - 2f, cornerRadius, cornerRadius, borderPaint);
                }
                canvas.translate((getWidth()-layout.getWidth())/2f, stroke + padY);
            } else {
                canvas.translate((getWidth()-layout.getWidth())/2f,stroke);
            }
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
