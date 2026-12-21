# HGH Translator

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
  O -->|Chọn Gemini| G[Google Gemini qua HTTPS]
  G --> S[Lời Việt + nhân vật]
  L --> S
  S --> TV[HTTP trong Wi-Fi riêng có xác nhận trên điện thoại]
  S --> U[Phụ đề trong app]
  S --> T[Cast + ViNeu hoặc TTS hệ thống]
  T --> M[Phát giọng và giảm âm game]
  C --> M
  H[Tay cầm vật lý] --> K[Remap và deadzone]
  K --> E[Chiaki controller state]
  I[Nút ảo] --> E
  E --> PS
  X[Xbox qua xHome] --> W[Trình phát WebRTC tích hợp]
  PC[PC Sunshine dự kiến] -.-> N[Moonlight dự kiến]
```

Đường dịch PS dùng PixelCopy trên Android và CVPixelBuffer trên iOS. Xbox Android chụp cửa sổ người dùng chọn qua MediaProjection. iOS Xbox dùng ReplayKit chỉ trong ứng dụng, rồi đi cùng pipeline Live: OCR, Gemini hoặc Translation, giọng và phụ đề TV. Ba dải quét trên, giữa, dưới cách nhau theo chiều dọc. Lấy mẫu tối đa khoảng 3 lần/giây. Android băm điểm ảnh, cả hai loại câu trùng, bỏ kết quả cũ theo số thứ tự. Cần quyền chủ máy để ghép PS bằng Account ID và PIN. Không có luồng đăng nhập PSN tự động. Xbox cần ứng dụng Microsoft được cấp quyền xHome. Chưa tích hợp Moonlight, HEVC hay relay tự động.

## 2. Mã nguồn và thư viện

| Thư mục | Thành phần |
|---|---|
| native-core | deps.sh khóa phiên bản Chiaki, Opus và thư viện mật mã. ps.c quản lý phiên, hàng đợi và đầu vào. vad.h tách PCM. abr.h tính cấu hình |
| app/android | Java, Gradle, SDK 35, NDK/CMake, libhgh.so qua play.c JNI, MediaCodec, AudioTrack, ML Kit OCR Latin/Nhật/Hàn/Trung và dịch, Android Keystore |
| app/ios | SwiftUI, GameController, Objective-C Playback.m, VideoToolbox, AVFoundation, Vision, Translation từ iOS 18, Keychain và ChiakiCore.xcframework qua Bridge.h |
| app/controller.h | Logic nút dùng chung qua JNI và Swift bridging header |
| app/xbox | WebRTC, WebView, giao tiếp với Android và iOS mô tả trong README riêng |
| app/catalog | Danh mục trò chơi và hồ sơ ngoại tuyến |
| app/tv-web và app/tv-android | Đầu nhận phụ đề trong mạng riêng |
| .github/workflows/build.yml | Build mobile, chạy Android Emulator và iOS Simulator, kiểm tra tài nguyên và Xbox |

Nếu thêm Flutter, đặt giao diện chọn máy, cấu hình và quản lý giọng ở Dart. Dùng PlatformView cho màn hình game, MethodChannel cho open, pair, stop và EventChannel cho trạng thái. Giữ video, PCM và điều khiển tần số cao ở native. Xem README để dựng bản hiện tại và REMOTE-PLAY.md để rà soát giấy phép trước phát hành.

## 3. Cách chạy và kiểm tra module

### Dịch, đọc và phụ đề

[Hướng dẫn sử dụng](README.md) mô tả thiết lập dịch trên máy, Gemini và ViNeu. Dữ liệu game được đóng gói sẵn. Điện thoại mở cổng HTTP ở mạng riêng khi người dùng bật phụ đề TV. TV gửi yêu cầu ghép, người dùng xác nhận mã trên điện thoại trước khi TV nhận được phụ đề. Ngắt phiên khi dùng xong.

### Xbox

Xem [thiết lập Xbox](app/xbox/README.md). Trình phát WebRTC gọi các hàm gốc qua cầu nối thông điệp. Mỗi nền tảng tự giữ phiên Microsoft, kiểm tra địa chỉ vùng Xbox Live và giới hạn thao tác theo danh sách máy do dịch vụ trả về. Chế độ trang web chính thức dùng trình duyệt nhúng riêng, không có cầu nối này.

### Điều khiển và mạng

PadSettings.java và PadSettings.swift lưu theo game. Mở đổi nút để chỉnh 16 phím, vùng chết 0–35% và bật Share + Menu thành nhấn Pad, Share + L1 thành PS. Nút ảo có thể ẩn nhanh. Hỗ trợ phụ thuộc hệ điều hành, chưa xác nhận từng mẫu Bluetooth/USB, rung hay vuốt cảm ứng.

abr.h đo khung thiếu do Chiaki báo trong cửa sổ khoảng một giây. Mất từ 5% giảm 30%, từ 2% giảm 15%, năm cửa sổ ổn định tăng 10%. Giới hạn thông thường 2–50 Mbps. Khung thiếu không tương đương số gói IP mất. Chiaki xử lý phục hồi ở tầng giao thức. Khi bitrate để trống và mất phiên, app lấy đề xuất cho lần tự nối lại. Cấu hình vừa dùng giới hạn những lần thử tiếp theo. Bắt đầu thủ công đặt lại giới hạn. Chưa đổi encoder giữa phiên. Qua 5G dùng VPN có đường tới LAN, kiểm tra trước khả năng đánh thức qua địa chỉ riêng. Broadcast thường không đi qua VPN.

## 4. Lộ trình và tiêu chí nghiệm thu

1. **MVP PS**. Chạy CI trên nhánh thử. Kiểm tra mẫu H.264, ghép và đánh thức PS thật, test LAN và VPN, thử từng tay cầm. Đo P50/P95 từ lúc đưa frame vào decoder đến lúc render, mục tiêu P95 dưới 40 ms. Đo riêng input tới màn hình bằng camera tốc độ cao. Ghi riêng OCR, Gemini, tổng hợp, phát câu đầu. Chấm 200 câu/game với người biên tập cho tên, xưng hô, thuật ngữ và độ trễ.
2. **Độ bền**. Chạy 30 phút ở 720p30, 720p60 và 1080p60. Đo nhiệt, pin, khung trễ bằng Perfetto và Instruments. Khi nóng, giảm OCR từ 3 xuống 1 lần/giây, thu nhỏ vùng quét, dừng tải model và hạ chất lượng phiên sau. Thử mất gói 1/3/5%, jitter 20–80 ms và chuyển Wi-Fi sang 5G. Đo tuổi hàng đợi trước khi bổ sung jitter buffer. Chỉ điều chỉnh FEC hoặc bitrate trực tiếp nếu giao thức hỗ trợ.
3. **Mở rộng**. Thử HEVC theo khả năng từng thiết bị, ROI kéo thả, cỡ chữ, nền, điều khiển ảo tùy vị trí, pitch, quản lý cast và nghe thử từng giọng. Tách phản hồi phụ đề khỏi audio. Test trình duyệt webOS/Tizen/Google TV, đặc biệt TLS và WSS trên đời 2017. Xác minh quyền overlay từng hệ điều hành.
4. **Production**. Tích hợp Moonlight Common C với Sunshine đã ghép, xác minh quyền Xbox và ICE/STUN/TURN cho WebRTC. Đánh giá cấp quyền PSN theo luồng được hỗ trợ. Không tự mở cổng router. Rà soát giấy phép, giới hạn API, lưu bí mật, quyền dữ liệu, chính sách cửa hàng và bản ký phát hành.
