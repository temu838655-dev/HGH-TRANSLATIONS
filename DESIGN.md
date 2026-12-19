# HGH Translations • Kiến trúc đích

## 1. Stack
Chọn UI native Java/Android và SwiftUI/iOS, chia sẻ logic phiên bằng C ABI. Đổi lại phải duy trì hai giao diện. Flutter giảm công việc UI nhưng vẫn phải quản lý texture, vòng đời và tay cầm native. KMP chia sẻ nghiệp vụ tốt nhưng vẫn cần cầu nối C. Không chuyển khung hình qua bridge UI.

| Tầng | Android | iOS |
|---|---|---|
| PS | NDK CMake → libhgh.so JNI, arm64 và x86_64 | C interop, gom libchiaki và phụ thuộc thành XCFramework arm64 thiết bị và simulator riêng |
| Xbox | libwebrtc AAR | WebRTC XCFramework cùng revision |
| H.264, HEVC | MediaCodec → Surface | VideoToolbox → CVPixelBuffer → Metal |
| Opus → PCM | AudioTrack hoặc Oboe | AVAudioEngine |
| Input và khóa | InputDevice, Android Keystore bọc khóa AES-GCM | GameController, Keychain ThisDeviceOnly |
| OCR và TtsProvider | ML Kit theo script, TextToSpeech | Vision theo available languages, AVSpeechSynthesizer |

Ưu tiên H.264 SDR 720p30. Chỉ bật HDR nếu console, decoder và display đều hỗ trợ. Khóa revision từng phụ thuộc và build riêng theo ABI trước khi liên kết.

## 2. Luồng dữ liệu dự kiến
```mermaid
flowchart LR
 PS[PS4 / PS5] <--> C[libchiaki]
 X[Xbox One / Series] <--> W[WebRTC]
 C <--> S[Lõi phiên C]
 W <--> S
 S --> A[Android Surface / AudioTrack]
 S --> I[iOS Metal / AVAudioEngine]
 A & I --> F[ROI hoặc PCM trước mixer]
 F --> L[OCR / STT trên máy]
 F --> R[Companion WSS tùy chọn]
 R & L --> D[Dịch Việt + TtsProvider]
 D --> O[Overlay và mixer native]
 G[Gamepad / cảm ứng] --> S
```
## 3. Monorepo
- app/android/ chứa Gradle, src/main/AndroidManifest.xml và java/vn/hgh/ cho Activity, JNI, input.
- app/ios/ chứa project.yml, SwiftUI, bridging header và Info.plist sinh từ XcodeGen.
- native-core/ chứa giao thức dò LAN, kiểm thử C. Tách session, ps, xbox và audio khi tích hợp.
- companion-server/ dành cho API, worker OCR, ASR, dịch, voice và kiểm thử.
- .github/workflows/ kiểm tra từng nền tảng độc lập.

## 4. Mốc nghiệm thu song song
1. Android và iOS dò DDP qua UDP hoặc IP nhập tay. Sau đó ghép PSN Account ID và PIN 8 chữ số trong RAM, lưu khóa đăng ký, wake theo giao thức PS khi console bật Remote Play trong Rest Mode. Kiểm thử từng PS4/PS5 với 540/720/1080p tùy máy, 30/60 fps, bitrate thích nghi. Đo p95 input đến hiển thị, mất gói và lệch A/V trong 30 phút. Map DualShock, DualSense, Xbox, Backbone/MFi, cảm ứng và rung theo khả năng. Dừng input khi mất focus.
2. Xbox dùng OAuth Authorization Code + PKCE trình duyệt hệ thống, XSTS và signaling khi ứng dụng có quyền dịch vụ. Xác minh quyền trước khi làm wake, WebRTC và data channel. Thử One, Series S/X. Cả hai OS chọn LAN → địa chỉ WAN/DDNS đã cấu hình → mesh VPN. UPnP chỉ khi chủ mạng bật. STUN tìm candidate, TURN cần hai đầu tương thích ICE hoặc gateway riêng, không relay PS tùy ý. Theo dõi ConnectivityManager/NWPathMonitor, hủy phiên cũ và reconnect 1/2/4/8 giây kèm jitter. Kiểm tra Wi-Fi ↔ 5G, CGNAT và thu hồi token.
3. Cả hai OS kéo ROI theo tọa độ chuẩn hóa, loại letterbox, lấy luma mỗi 300 ms, bỏ ảnh gần trùng, hàng đợi một frame mới nhất. Kiểm thử EN/JA/ZH/KO/VI, bỏ qua dịch nếu VI. PCM trước mixer → VAD → whisper.cpp. Giảm game 6 dB khi đọc. Dịch bằng API người dùng chọn hoặc LM Studio/Ollama qua proxy mDNS _hgh-ai._tcp, xác nhận endpoint trước khi gửi dữ liệu. Không cần quyền quay màn hình. Test mất server, thoại chồng và nóng máy.
   
   Companion FastAPI WSS xác thực từng máy, nhận ROI JPEG hoặc PCM mono 16 kHz kèm session, seq, deadline. GPU OCR hoặc ASR → Qwen/Gemma → audio theo chunk. Prefetch một câu, bỏ kết quả muộn. Khi đứt mạng chuyển local, thử nối lại có backoff. TtsProvider có listVoices, preview, speak, cancel. Lọc Bắc/Trung/Nam, giới tính và tốc độ theo metadata thực. Lưu voice ID theo game. VieNeu hoặc Piper → API Vbee/VietSpeech nếu đã cho phép → giọng hệ thống. Chỉ clone với quyền sử dụng. Overlay trong safe area có vị trí, nền, font, lọc từ và phím tắt.

## 5. Phát hành
Android debug APK cho thử nghiệm, release ký keystore riêng, AAB cho Play. iOS cần Apple Team, bundle ID và provisioning tương ứng. Simulator không cài lên iPhone. IPA ad hoc chỉ dành cho thiết bị đã đăng ký. TestFlight cần App Store Connect và có thể cần duyệt beta. Đánh giá [quy định Apple 4.2.7](https://developer.apple.com/app-store/review/guidelines/) trước khi hứa hỗ trợ WAN trên Store. Bonjour chỉ dùng cho companion, UDP broadcast iOS cần entitlement multicast được cấp trên thiết bị.

[chiaki-ng](https://github.com/chiaki-ng/chiaki-ng) công bố AGPL-3.0. Trước khi nhúng cần kiểm tra từng file, nghĩa vụ cung cấp nguồn tương ứng, sửa đổi phục vụ qua mạng và tương thích điều khoản phân phối. Không mặc định liên kết động miễn nghĩa vụ. Giữ thông báo MIT, Apache-2.0 và NOTICE nếu có. Kiểm riêng [trọng số VieNeu](https://huggingface.co/pnnbao-ump/VieNeu-TTS-v3-Turbo), giọng, codec, WebRTC và điều khoản Sony/Microsoft. Không mặc định mọi model đều cho thương mại.

## 6. Khởi tạo
Xem README để build và đối chiếu phạm vi chạy thực tế.
