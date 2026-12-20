# HGH-TRAÁNLATOR

Xem [bản triển khai, cấu hình Gemini và lộ trình](ARCHITECTURE-VI.md) cùng [phụ đề TV](companion-server/TV.md).

Bản thử nghiệm Android và iOS cho PS4/PS5. Xem [quy trình build](.github/workflows/build.yml), [lõi Remote Play và giấy phép](REMOTE-PLAY.md), [Companion](companion-server/README.md) và [kiến trúc đích](DESIGN.md).

## Thử trước khi ghép máy
Mở **Ghép và chơi PS4 / PS5 → Thử H.264 và Vietsub**. Ứng dụng lặp khung H.264 có chữ “Xin chào Việt Nam”. Chữ trên lớp phụ đề do OCR tạo từ khung hình. Chọn **Kết thúc** để quay lại. Mẫu không dùng mạng, không kiểm tra khả năng ghép hoặc độ trễ chơi game.

## Chơi PlayStation
1. Bật Remote Play trên console của bạn. Trong cùng LAN, dò IP ở màn hình chính hoặc nhập IPv4 thủ công. Trên iPhone dùng IP thủ công nếu thiết bị không cho broadcast.
2. Trong màn hình chơi, chọn PS4 hoặc PS5. Nhập PSN Account ID dạng Base64 của 8 byte và PIN 8 chữ số do console hiển thị khi liên kết. Không nhập mật khẩu PSN. Khóa ghép lưu theo loại máy và IP trong Keychain hoặc được mã hóa bằng khóa Android Keystore. Dùng IP cố định trong LAN. Quên máy trước khi chuyển IP này cho console khác.
3. Bắt đầu tại 720p30 H.264, sau đó thử 540p, 1080p hoặc 60 fps nếu console hỗ trợ. Bitrate có thể để trống. Dùng tay cầm Bluetooth hoặc nút ảo. Kết thúc phiên trước khi rời ứng dụng. Đánh thức cần bật chế độ chờ có kết nối mạng.
4. Qua mạng khác, ưu tiên VPN riêng có định tuyến đến LAN. Nhập địa chỉ dự phòng của chính console đã ghép nếu cần. Khi mất phiên, app thử lại sau 1, 2, 4, 8 giây theo vòng LAN, WAN/DDNS, VPN, bỏ địa chỉ trống. Không có tự cài VPN, UPnP, PSN relay hoặc TURN cho PS. Không cần mở cổng nếu đã định tuyến qua VPN.

## Dịch trực tiếp
- Chọn ngôn ngữ và vùng trên, giữa hoặc dưới trước khi kết nối. Android dùng ML Kit. iOS dùng Vision và cần iOS 18 trở lên cùng gói ngôn ngữ tương thích để dịch. Tải model bằng màn hình dịch ảnh trước khi chơi. Chữ Việt được giữ nguyên. Giọng hệ thống tùy thiết bị.
- Chế độ dịch âm thanh là tùy chọn riêng thay OCR. Khi bật, các đoạn PCM game được gửi qua HTTPS đến Companion bạn chỉ định, không thu micro. Cần backend ASR, dịch và tùy chọn dịch vụ tổng hợp giọng. Sáu lựa chọn giọng được mô tả trong tài liệu máy chủ. Bộ tách câu theo âm lượng có thể lấy cả tiếng nhạc hoặc hiệu ứng.
- Thử ảnh tĩnh và văn bản ở màn hình chính. Có thể dùng API Companion hoặc dịch trên thiết bị.

## Xbox One và Series X|S

**Đăng nhập bằng mã** cần bản dựng đã cấu hình XBOX_CLIENT_ID cho ứng dụng của bạn. Nhập mã hiển thị tại trang Microsoft, kiểm tra tên ứng dụng rồi mới xác nhận. Chọn Đăng xuất trên thiết bị để xóa phiên cục bộ. Phiên này chưa tự cấp quyền xHome hay đăng nhập thay cho trình duyệt. Xem [cấu hình](app/xbox/README.md).

1. Trên Xbox chọn Settings → Devices & connections → Remote features, bật Enable remote features và chạy Test remote play. Dùng chế độ Sleep để máy có thể thức từ xa. Ghép tay cầm với điện thoại.
2. Trong ứng dụng chọn Xbox One / Series X|S → Mở Xbox Remote Play. Trình duyệt mở [trang Microsoft](https://play.xbox.com/remoteplay). Đăng nhập vào tài khoản có quyền chơi trên máy, chọn console. Không cần Companion cho cách này. Chỉ IP của máy không cấp quyền phát hình. Khả năng sử dụng tùy tài khoản, mạng, khu vực, thiết bị và trình duyệt.
3. Android có thể dịch phụ đề sau khi đăng nhập. Quay lại app, chọn vùng quét, cấp quyền hiển thị nổi rồi bấm Bật dịch nổi lần nữa. Chọn cửa sổ game nếu hệ thống hỗ trợ. Nếu chia sẻ toàn màn hình, mọi ứng dụng đang hiển thị đều có thể được đọc. Lần đầu cần tải gói Anh → Việt. Chọn Dừng dịch trước khi xem thông tin cá nhân. Nội dung được hệ thống bảo vệ có thể hiện màu đen. Dịch nổi mặc định dùng ML Kit. Khi có khóa Gemini, bạn có thể bật gửi chữ trong vùng quét tới Google cho từng lần chia sẻ. Ảnh vẫn được xử lý trên máy. Bản iOS không cung cấp lớp dịch trên trình duyệt.
4. Chế độ chơi trong ứng dụng dùng [WebRTC qua Companion](app/xbox/README.md), cần dịch vụ xHome tương thích đã cấp quyền hoặc gateway riêng. URL nhập là máy chủ HTTPS của bạn. Trình phát hỗ trợ nút ảo, hai cần analog, đổi chiều màn hình và kết thúc phiên. Chưa xác minh tính tương thích trên console thật.

Tham khảo [trang giới thiệu Console Translator](https://ps5tiengviet.com/) và [hướng dẫn Android](https://ps5tiengviet.com/android-guide.html) về cách hiển thị bản dịch nổi khi chơi từ xa.

## Build
- Chạy lệnh từ thư mục gốc. Trước tiên chạy bash native-core/deps.sh android trên Linux hoặc bash native-core/deps.sh ios trên Mac ARM64. Các revision được khóa trong script. Quy trình CI dựng bộ thư viện và cache theo nội dung script.
- Tạo mẫu bằng bash native-core/fixture.sh trên Ubuntu có FFmpeg và fonts-dejavu-core. Chép sample.h264 vào app/android/src/main/assets/ và app/ios/Sources/. Bản CI đã làm sẵn.
- Android cần JDK 17, Gradle 8.9, SDK 35 và NDK. Chạy gradle -p app/android assembleDebug và gradle -p app/android connectedDebugAndroidTest. APK debug trên CI dùng khóa tạm, có thể không cài đè được bản khác chữ ký. Gỡ cài đặt sẽ mất dữ liệu ghép. Bản Lite cũ chỉ để thử dò máy.
- iOS dùng Xcode 16.4+, XcodeGen và Apple Silicon. Chạy xcodegen generate trong app/ios. Chọn Team, provisioning và bundle ID phù hợp để cài thiết bị. Bản Simulator và .app chưa ký không phải IPA cài trực tiếp.
- Mỗi lần push lên main, xem kết quả và tải tệp ở mục Artifacts trong GitHub Actions. Cần đăng nhập GitHub.

Các bài thử giả lập không đại diện cho thử nghiệm console thật, mạng di động hay xác nhận chất lượng giọng của nhà cung cấp.

## Chọn game và chiều màn hình

Điện thoại mở theo chiều dọc. Trong phần ghép PS, mở **Kho game** và chọn hệ máy, tìm tên rồi chọn trò chơi để gắn mã game với phiên dịch và cấu hình tay cầm. Tên game được lưu trong chỉ mục ngoại tuyến. Mở trò chơi thiếu hồ sơ khi đã cấu hình Companion có thể gửi tên và hệ máy đến Gemini có Google Search, có thể phát sinh phí. Danh mục có cả game chưa phát hành. Xem [nguồn và giấy phép](companion-server/SOURCES.md).

Chọn chiều màn hình trước khi chơi hoặc đổi hướng ngay trong trình phát PS. Chế độ dọc giữ tỷ lệ video nên hình game sẽ nhỏ hơn. Thử bằng mẫu H.264 để kiểm tra nút đổi hướng và phụ đề mà không cần ghép console. Khi kết thúc, ứng dụng trở về màn hình dọc.

## Giao diện đại bàng vàng

Chọn **Cách dịch** để dùng Dịch máy (ML Kit hoặc Apple Translation trên iOS 18+) hay Google Gemini (khóa cá nhân hoặc Companion có GEMINI_API_KEY). Thuyết minh đọc nội dung tiếng Việt. Các mục Giọng đọc, Phụ đề và Hồ sơ game điều chỉnh cách đọc và hiển thị trong phiên chơi. Phong cách dịch và các câu trước chỉ gửi khi dùng Gemini. Dịch video trên web đọc phụ đề tiếng Anh HTML5 đang bật trong trang HTTPS. Không đọc các trình phát dùng khung nhúng khác nguồn hoặc chữ gắn cứng vào hình. Việc gửi phụ đề sang TV cần Companion.

## Dịch trực tiếp với khóa Gemini cá nhân

Ứng dụng dùng Gemini 3.5 Flash-Lite (`gemini-3.5-flash-lite`).

1. Tạo khóa tại [Google AI Studio](https://aistudio.google.com/apikey). Giới hạn quyền cho Gemini API và kiểm tra hạn mức của dự án Google.
2. Mở **Cách dịch → Google Gemini**, dán khóa và lưu. Android mã hóa khóa bằng Android Keystore. iPhone lưu trong Keychain. Có thể thay hoặc xóa khóa tại đây. Lưu thành công chỉ xác nhận lưu trữ trên máy.
3. Mở **Dịch phụ đề từ ảnh hoặc văn bản**, nhập “Wait for me!” rồi chọn dịch với Gemini để kiểm tra kết nối. Google có thể tính phí theo tài khoản API. Chọn Dịch máy để dịch cục bộ.
4. Chế độ trực tiếp gửi văn bản và ngữ cảnh game tới Google. Khóa cá nhân không chuyển qua Companion. Không nhập khóa Google vào ô mã Companion. Các tính năng máy chủ như ViNeu và phụ đề TV vẫn cần cấu hình Companion riêng.

## Dùng khi chơi

- **Phụ đề trên TV** hỗ trợ ghép mã 8 số qua Companion. Xem [cách cài theo hệ TV và các giới hạn HDMI](companion-server/TV.md).
- Khi bật OCR, mở **CC → Chỉnh vùng quét** trong phiên PS, kéo khung hoặc góc để chọn vùng và nhấn **Xong**. **Hủy** giữ vùng cũ. Trên Xbox Android, dùng **Vùng quét** ở lớp dịch nổi khi chia sẻ cửa sổ.
- **Phụ đề** có bản xem thử cỡ chữ, màu chữ, màu và độ dày viền. Đặt độ dày về 0 để tắt viền.
- **Hồ sơ game** lưu riêng phong cách Gemini cho từng game. Chọn Tự nhiên, Sát nghĩa, Ngắn gọn, Điện ảnh, Đời thường, Trang trọng, Kỳ ảo, Quân sự, Hài hước hoặc tự viết chỉ dẫn tối đa 1.000 ký tự. Ví dụ “Giữ nguyên tên vũ khí. Xưng ta và ngươi trong hội thoại. Dùng động từ ngắn cho menu.” Không đưa bí mật vào chỉ dẫn. Bản dịch biên tập sẵn trong Companion được ưu tiên khi câu khớp chính xác.
- **Giọng đọc → Giọng theo nhân vật** cho phép gán giọng và cao độ rồi nghe thử. Bật đọc phụ đề. Tên được nhận từ nhãn như `Jason: Wait!` hoặc `Jason – Wait!`. Một số game có sẵn danh sách, các game khác cho thêm thủ công. Giọng trên máy phụ thuộc ngôn ngữ đã cài. ViNeu cần Companion và chọn giọng máy chủ trong phiên.
