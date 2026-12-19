# Console Translator & Remote AI

## 1. Kiến trúc

Mục tiêu là chơi ngay trong ứng dụng, giữ vòng điều khiển độc lập với dịch và giọng đọc. Dự án có sẵn hai giao diện native. Bản này giữ Java và SwiftUI để tái sử dụng bộ giải mã, ghép máy và lưu khóa. C dùng chung logic điều khiển và mạng. Chưa có Flutter hoặc React Native.

```mermaid
flowchart LR
  PS[PS4 / PS5 qua LAN hoặc VPN trên 5G] --> C[Chiaki + Opus]
  C --> D[H.264 MediaCodec / VideoToolbox]
  D --> V[Màn hình game]
  D --> R[Vùng phụ đề]
  R --> O[ML Kit / Vision]
  O --> L[Dịch trên thiết bị]
  O -->|Bật gửi chữ| B[Companion]
  C -->|Bật gửi audio| A[VAD + ASR]
  A --> B
  B --> P[Kho game và tách tên]
  P -->|Không khớp| G[Cache / Gemini]
  P -->|Khớp| S[Lời Việt + nhân vật]
  G --> S
  S --> TV[WSS tới trình duyệt TV]
  S --> U[Phụ đề trong app]
  L --> U
  S --> T[Cast + ViNeu hoặc TTS hệ thống]
  T --> M[Phát giọng và giảm âm game]
  C --> M
  H[Tay cầm vật lý] --> K[Remap và deadzone]
  K --> E[Chiaki controller state]
  I[Nút ảo] --> E
  E --> PS
  X[Xbox qua gateway riêng] -.-> W[WebRTC trong WebView]
  PC[PC Sunshine dự kiến] -.-> N[Moonlight dự kiến]
```

Đường dịch đang gắn vào trình phát PS. Android dùng PixelCopy từ SurfaceView của app, iOS dùng CVPixelBuffer. Ba dải quét trên, giữa, dưới cách nhau theo chiều dọc. Lấy mẫu tối đa khoảng 3 lần/giây. Android băm điểm ảnh, cả hai loại câu trùng, bỏ kết quả cũ theo số thứ tự. Cần quyền chủ máy để ghép PS bằng Account ID và PIN. Không có luồng đăng nhập PSN tự động. Xbox cần gateway được cấp quyền. Chưa tích hợp Moonlight, HEVC hay relay tự động.

## 2. Mã nguồn và thư viện

| Thư mục | Thành phần |
|---|---|
| native-core | deps.sh khóa phiên bản Chiaki, Opus và thư viện mật mã. ps.c quản lý phiên, hàng đợi và đầu vào. vad.h tách PCM. abr.h tính cấu hình |
| app/android | Java, Gradle, SDK 35, NDK/CMake, libhgh.so qua play.c JNI, MediaCodec, AudioTrack, ML Kit OCR Latin/Nhật/Hàn/Trung và dịch, Android Keystore |
| app/ios | SwiftUI, GameController, Objective-C Playback.m, VideoToolbox, AVFoundation, Vision, Translation từ iOS 18, Keychain và ChiakiCore.xcframework qua Bridge.h |
| app/controller.h | Logic nút dùng chung qua JNI và Swift bridging header |
| app/xbox | WebRTC, WebView, giao diện gateway mô tả trong README riêng |
| companion-server | Python 3.12, FastAPI, HTTPX, Pydantic, WebSocket, tùy chọn faster-whisper, ViNeu, Piper |
| .github/workflows/build.yml | Build mobile, chạy Android Emulator và iOS Simulator, test Companion và Xbox |

Nếu thêm Flutter, đặt giao diện chọn máy, cấu hình và quản lý giọng ở Dart. Dùng PlatformView cho màn hình game, MethodChannel cho open, pair, stop và EventChannel cho trạng thái. Giữ video, PCM và điều khiển tần số cao ở native. Xem README để dựng bản hiện tại và REMOTE-PLAY.md để rà soát giấy phép trước phát hành.

## 3. Cách chạy và kiểm tra module

### Gemini và kho game

Chạy trong companion-server. Đặt HGH_TOKEN ngẫu nhiên tối thiểu 24 ký tự và GEMINI_API_KEY bằng trình quản lý bí mật trên máy chủ. Không nhập khóa Google vào app. GEMINI_MODEL mặc định gemini-2.5-flash-lite, có thể đổi sang model khả dụng hỗ trợ JSON schema. Nếu thiếu khóa, câu chưa khớp sẽ dùng HGH_BACKEND tương thích OpenAI. Ảnh JPEG gửi thủ công vẫn cần backend hỗ trợ ảnh.

```sh
python -m pip install -r requirements.txt
python -m unittest -v
python -m uvicorn main:app --host 127.0.0.1 --port 8787 --ws-max-size 750000
```

Đặt proxy HTTPS/WSS riêng như hướng dẫn Companion. Trong màn hình ghép PS chọn Anh, bật gửi chữ OCR đến Companion, điền HTTPS, mã Companion và mã game default. Chỉ bật gửi âm thanh khi muốn thay OCR bằng ASR. Văn bản không có trong kho có thể rời mạng LAN và phát sinh phí Google. Mỗi máy chủ dành cho một người chơi. Trong chế độ cục bộ, tải trước gói dịch trên Wi-Fi.

Thử dữ liệu mẫu qua POST /v1/cue có Bearer HGH_TOKEN.

```json
{"seq":1,"kind":"text","source":"en","data":"Jason: Wait up!","game":"default","voice":"Mai Anh","speed":1.0}
```

Kết quả dự kiến là “Jason: Này, đợi đã!”. Tệp packs/default.json ghi đè giọng thành Minh Quân. Sao chép thành packs/<mã-game>.json, chỉnh context, lines theo ngôn ngữ và cast theo tên, rồi khởi động lại. Dùng chữ Latin, số, gạch ngang hoặc gạch dưới cho mã. Câu khớp vẫn cần một lượt mạng đến Companion. Thử câu khác để gọi Gemini. dialogue.py giữ kết nối HTTP, giảm mức suy luận trên Flash 2.5, yêu cầu speaker, text, emotion và nhớ tối đa 512 kết quả theo model, game, nguồn, câu. Chưa đánh giá tốc độ hay độ chính xác với API thật.

### Giọng nói và TV

main.py tách tên trước dấu hai chấm hoặc gạch ngang có khoảng trắng. Chọn giọng trên app mới bật đọc. Đặt TTS_BACKEND, TTS_TOKEN và HGH_VOICES theo [hướng dẫn](companion-server/README.md). Có sáu lựa chọn gắn nhãn Bắc, Trung, Nam. Cần nghe thử đúng phiên bản model để kiểm chứng vùng miền. Cache RAM tối đa 32 đoạn WAV ngắn. Sau 800 ms chờ tổng hợp, server trả phụ đề kèm yêu cầu dùng giọng hệ thống. Hạn này không tính ASR, Gemini và đường truyền. Tác vụ local đã chạy trong thread có thể tiếp tục sau timeout. Bản ViNeu local chưa chỉnh tốc độ. Android Spoken.java và iOS Live.swift phát WAV, giảm âm game khi đọc rồi khôi phục. TV nhận câu trước khi chờ giọng, điện thoại hiện nhận chung một phản hồi. Xem [cấu hình TV](companion-server/TV.md). Trang TV không thể tự phủ chữ lên HDMI.

### Điều khiển và mạng

PadSettings.java và PadSettings.swift lưu theo game. Mở đổi nút để chỉnh 16 phím, vùng chết 0–35% và bật Share + Menu thành nhấn Pad, Share + L1 thành PS. Nút ảo có thể ẩn nhanh. Hỗ trợ phụ thuộc hệ điều hành, chưa xác nhận từng mẫu Bluetooth/USB, rung hay vuốt cảm ứng.

abr.h đo khung thiếu do Chiaki báo trong cửa sổ khoảng một giây. Mất từ 5% giảm 30%, từ 2% giảm 15%, năm cửa sổ ổn định tăng 10%. Giới hạn thông thường 2–50 Mbps. Khung thiếu không tương đương số gói IP mất. Chiaki xử lý phục hồi ở tầng giao thức. Khi bitrate để trống và mất phiên, app lấy đề xuất cho lần tự nối lại. Cấu hình vừa dùng giới hạn những lần thử tiếp theo. Bắt đầu thủ công đặt lại giới hạn. Chưa đổi encoder giữa phiên. Qua 5G dùng VPN có đường tới LAN, kiểm tra trước khả năng đánh thức qua địa chỉ riêng. Broadcast thường không đi qua VPN.

## 4. Lộ trình và tiêu chí nghiệm thu

1. **MVP PS**. Chạy CI trên nhánh thử. Kiểm tra mẫu H.264, ghép và đánh thức PS thật, test LAN và VPN, thử từng tay cầm. Đo P50/P95 từ lúc đưa frame vào decoder đến lúc render, mục tiêu P95 dưới 40 ms. Đo riêng input tới màn hình bằng camera tốc độ cao. Ghi riêng OCR, Gemini, tổng hợp, phát câu đầu. Chấm 200 câu/game với người biên tập cho tên, xưng hô, thuật ngữ và độ trễ.
2. **Độ bền**. Chạy 30 phút ở 720p30, 720p60 và 1080p60. Đo nhiệt, pin, khung trễ bằng Perfetto và Instruments. Khi nóng, giảm OCR từ 3 xuống 1 lần/giây, thu nhỏ vùng quét, dừng tải model và hạ chất lượng phiên sau. Thử mất gói 1/3/5%, jitter 20–80 ms và chuyển Wi-Fi sang 5G. Đo tuổi hàng đợi trước khi bổ sung jitter buffer. Chỉ điều chỉnh FEC hoặc bitrate trực tiếp nếu giao thức hỗ trợ.
3. **Mở rộng**. Thử HEVC theo khả năng từng thiết bị, ROI kéo thả, cỡ chữ, nền, điều khiển ảo tùy vị trí, pitch, quản lý cast và nghe thử từng giọng. Tách phản hồi phụ đề khỏi audio. Test trình duyệt webOS/Tizen/Google TV, đặc biệt TLS và WSS trên đời 2017. Xác minh quyền overlay từng hệ điều hành.
4. **Production**. Tích hợp Moonlight Common C với Sunshine đã ghép, xác minh quyền Xbox và ICE/STUN/TURN cho WebRTC. Đánh giá cấp quyền PSN theo luồng được hỗ trợ. Không tự mở cổng router. Rà soát giấy phép, giới hạn API, lưu bí mật, quyền dữ liệu, chính sách cửa hàng và bản ký phát hành.

## 5. Chọn trò chơi

Mở màn hình ghép PS và chọn Kho game. Sáu hồ sơ cài sẵn trong catalog/games.json có nhân vật chính, bảng menu, mẹo chơi và phân vai mẫu. Chọn hệ máy rồi tìm tên ngay trên điện thoại, kể cả ngoại tuyến. Để tự tra cứu hồ sơ còn thiếu, cấu hình HTTPS và mã Companion rồi mở mục cần xem. Danh mục [có nguồn](companion-server/SOURCES.md) gồm 8.822 mục theo hệ máy, 5.774 chuỗi tên khác nhau.

GET /v1/games cần Bearer, platform, q và page. Mỗi trang tối đa 30 game. Mở mục chưa có hướng dẫn sẽ gọi GET /v1/games/{id}. Nếu máy chủ có GEMINI_API_KEY, máy chủ gửi tên game và hệ máy tới Gemini với Google Search. Đặt GEMINI_SEARCH_MODEL để đổi model mặc định gemini-2.5-flash. Tra cứu có thể phát sinh phí. Chỉ giữ kết quả có nguồn HTTPS và ghi nhãn AI. Nguồn không bảo đảm mọi chi tiết đúng. Kết quả nằm trong RAM tới khi khởi động lại. Khi không có kết quả, vẫn có thể chọn game để dịch theo tên. Chưa có quy trình kiểm duyệt tự động từng câu.
