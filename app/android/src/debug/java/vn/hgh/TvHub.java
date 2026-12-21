package vn.hgh;

import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.util.*;
import java.util.function.Consumer;
import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;
import org.java_websocket.drafts.Draft_6455;
import org.json.JSONObject;

// Debug only, isolated LAN. Send only translated text after explicit opt-in.
public final class TvHub extends WebSocketServer {
    private final SecureRandom random = new SecureRandom();
    private final Consumer<String> status;
    private WebSocket pending, paired;
    private String pin;
    private long deadline, sequence, sentAt;
    private int failures;

    public TvHub(InetSocketAddress address, Consumer<String> status) {
        super(address, 1, Collections.singletonList(
            new Draft_6455(Collections.emptyList(), Collections.singletonList(
                new org.java_websocket.protocols.Protocol("")), 4096)));
        this.status = status;
        setReuseAddr(true);
        setConnectionLostTimeout(10);
    }

    public void onStart() { status.accept("Đang chờ TV"); }
    public void onError(WebSocket socket, Exception error) {
        status.accept("Lỗi mạng · " + error.getClass().getSimpleName());
    }
    public synchronized void onOpen(WebSocket socket, ClientHandshake request) {
        String origin = request.getFieldValue("Origin");
        if (!"/tv".equals(request.getResourceDescriptor()) ||
            !(origin.isEmpty() || origin.equals("null") || origin.startsWith("file://") ||
              origin.startsWith("app://") || origin.equals("https://hgh.invalid"))) {
            socket.close(1008, "Local app only");
            return;
        }
        if (paired != null || pending != null) {
            socket.close(1008, "Busy");
            return;
        }
        pending = socket;
        failures = 0;
        deadline = System.nanoTime() + 120_000_000_000L;
        pin = String.format(Locale.ROOT, "%08d", random.nextInt(100_000_000));
        socket.send("{\"version\":1,\"type\":\"pair_request\",\"pin\":\"" + pin + "\"}");
        status.accept("Nhập mã trên TV · " + socket.getRemoteSocketAddress());
    }

    public synchronized void approve(String code) {
        if (pending == null || !pending.isOpen()) return;
        if (System.nanoTime() >= deadline || !pin.equals(code)) {
            if (++failures >= 5 || System.nanoTime() >= deadline) pending.close(1008, "Expired");
            else status.accept("Sai mã · Còn " + (5 - failures) + " lần");
            return;
        }
        paired = pending;
        pending = null;
        pin = null;
        paired.send("{\"version\":1,\"type\":\"pair_confirm\"}");
        status.accept("Đã ghép TV · Gửi câu thử");
    }

    public synchronized void tick() {
        if (pending != null && System.nanoTime() >= deadline) pending.close(1008, "Expired");
    }

    public synchronized void sample(boolean clear) {
        if (paired == null || !paired.isOpen()) return;
        caption(clear ? "" : (sequence % 2 == 0 ? "Hãy ở gần tôi." : "Đi về phía trước, đừng quay lại!"), "en");
    }

    public synchronized boolean connected() {
        return paired != null && paired.isOpen();
    }

    public synchronized void caption(String text, String source) {
        if (!connected() || text == null || text.length() > 500) return;
        try {
            JSONObject msg = new JSONObject();
            msg.put("version", 1);
            msg.put("type", text.isEmpty() ? "subtitle_clear" : "subtitle");
            msg.put("sequence", ++sequence);
            msg.put("id", "lab-" + sequence);
            msg.put("timestamp", System.currentTimeMillis());
            msg.put("sourceLanguage", source);
            msg.put("targetLanguage", "vi");
            msg.put("durationMs", 3500);
            msg.put("translatedText", text);
            sentAt = System.nanoTime();
            paired.send(msg.toString());
        } catch (org.json.JSONException | org.java_websocket.exceptions.WebsocketNotConnectedException e) {
            status.accept("Không gửi được phụ đề");
        }
    }

    public synchronized void onMessage(WebSocket socket, String data) {
        if (socket != paired) return;
        try {
            JSONObject msg = new JSONObject(data);
            if (msg.optInt("version") == 1 && "ack".equals(msg.optString("type"))
                    && msg.optLong("sequence", -1) == sequence && sentAt != 0) {
                status.accept("Gửi → ACK sau cập nhật giao diện · "
                    + (System.nanoTime() - sentAt) / 1_000_000 + " ms");
                sentAt = 0;
            }
        } catch (Exception ignored) { socket.close(1008, "Invalid message"); }
    }

    public synchronized void onClose(WebSocket socket, int code, String reason, boolean remote) {
        if (socket != pending && socket != paired) return;
        pending = paired = null;
        pin = null;
        sentAt = 0;
        status.accept("Đã ngắt · Ghép lại để tiếp tục");
    }
}
