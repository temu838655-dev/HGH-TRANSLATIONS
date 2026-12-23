# Giọng đọc AI tiếng Việt miễn phí (không tốn API key)

HGH Translator hỗ trợ **3 phương án** giọng AI tiếng Việt miễn phí:

| Phương án | Chất lượng | Cần server? | Cách dùng |
|---|---|---|---|
| **1. Sherpa-ONNX (offline trên máy)** | Tốt, chạy hoàn toàn offline | Không | Tích hợp sẵn `sherpa-onnx-2.0.3.aar` trong APK. Vào **Cài đặt → Giọng đọc → Tải model**. |
| **2. Edge Neural TTS (`HoaiMyNeural` / `NamMinhNeural`)** | Rất tự nhiên (Microsoft Neural) | Self-host Docker nhỏ | Dùng preset `Edge Neural · vi-VN-HoaiMyNeural` hoặc `vi-VN-NamMinhNeural` qua endpoint `/v1/audio/speech`. |
| **3. VieNeu-TTS v3 Turbo (48 kHz)** | Tự nhiên nhất, đủ 3 miền Bắc/Trung/Nam | Self-host Docker/Python | Dùng các giọng `Bắc · ...`, `Trung · ...`, `Nam · ...` qua endpoint `/v1/audio/speech`. |

> **Lưu ý:** Microsoft đã bật cơ chế kiểm tra `Sec-MS-GEC` v2 trên Edge Read Aloud, nên app **không** tích hợp vượt DRM trực tiếp. Thay vào đó, app tương thích chuẩn OpenAI `POST /v1/audio/speech` để bạn tự chạy `openai-edge-tts` hoặc `VieNeu-TTS` cục bộ an toàn và ổn định.

---

## 1. Sherpa-ONNX / Piper tiếng Việt (offline, không cần server)

1. Cài bản APK mới từ Releases (đã đóng gói sẵn `sherpa-onnx-2.0.3.aar`).
2. Mở **Cài đặt → Giọng đọc**.
3. Chọn **Nguồn giọng: Sherpa-ONNX (offline)**.
4. Bấm **Tải model tiếng Việt (~63 MB)** — app sẽ tự tải:
   - `vits-piper-vi_VN-vais1000-medium` (`model.onnx`, `tokens.txt`, `model.onnx.json`)
   - `espeak-ng-data.zip` (tự giải nén vào `files/sherpa-onnx/espeak-ng-data`)
5. Bấm **▶ Nghe thử** để xác nhận. Nếu có lỗi, app tự động fallback về giọng hệ thống `vi-VN`.

---

## 2. Self-host Edge Neural TTS (`travisvn/openai-edge-tts`)

Chạy được trên máy tính Windows/macOS/Linux hoặc VPS nhẹ (RAM ~256 MB, không cần GPU).

### `docker-compose.yml`

```yaml
services:
  edge-tts:
    image: travisvn/openai-edge-tts:latest
    container_name: hgh-edge-tts
    ports:
      - "5050:5050"
    environment:
      - API_KEY=your_optional_secret
      - DEFAULT_VOICE=vi-VN-HoaiMyNeural
      - DEFAULT_RESPONSE_FORMAT=wav
    restart: unless-stopped
```

Chạy:

```bash
docker compose up -d
```

Kiểm tra nhanh:

```bash
curl -sS http://localhost:5050/v1/audio/speech \
  -H "Content-Type: application/json" \
  -d '{"model":"tts-1","voice":"vi-VN-HoaiMyNeural","input":"Xin chào, tôi là giọng AI tiếng Việt.","response_format":"wav"}' \
  --output test.wav
```

Trong **HGH Translator → Cài đặt → Giọng đọc**:
- Nguồn giọng: **ViNeu v3 Nano/Turbo**
- Giọng: **Edge Neural · vi-VN-HoaiMyNeural** (Nữ) hoặc **Edge Neural · vi-VN-NamMinhNeural** (Nam)
- URL: `https://<domain-https-của-bạn>/v1/audio/speech`

---

## 3. Self-host VieNeu-TTS v3 Turbo (48 kHz, 3 miền)

Kho mã nguồn: `https://github.com/pnnbao97/VieNeu-TTS`

```bash
git clone https://github.com/pnnbao97/VieNeu-TTS.git
cd VieNeu-TTS
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
# Khởi chạy server tương thích OpenAI /v1/audio/speech (xem README của repo VieNeu-TTS)
```

Sau khi server chạy trên cổng cục bộ (ví dụ `http://localhost:8000/v1/audio/speech`), chọn:
- Nguồn giọng: **ViNeu v3 Nano/Turbo**
- Giọng: `Bắc · Minh Quân`, `Bắc · Mai Anh`, `Trung · Quang Sơn`, `Nam · Kim Thanh`, v.v.

---

## 4. Mở HTTPS miễn phí để điện thoại truy cập từ xa

HGH Translator yêu cầu **HTTPS** cho URL `/v1/audio/speech` (để bảo vệ khóa và dữ liệu lời thoại).

### Cách A: Cloudflare Tunnel (không cần mở port router)

```bash
# Cài cloudflared rồi chạy quick tunnel:
cloudflared tunnel --url http://localhost:5050
```

Sao chép URL `https://xxxx.trycloudflare.com` và điền vào app:
`https://xxxx.trycloudflare.com/v1/audio/speech`

### Cách B: Tailscale Funnel (cố định domain riêng)

```bash
tailscale funnel --bg 5050
```

Sao chép URL `https://<ten-may>.<tailnet>.ts.net/v1/audio/speech` và dán vào app.

> Khóa API ViNeu được mã hóa bằng **Android Keystore** (trên iOS chỉ giữ trong phiên). Để trống ô khóa nếu server nội bộ không bật xác thực.
