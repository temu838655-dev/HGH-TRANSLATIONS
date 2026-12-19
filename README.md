# HGH Translations
Ứng dụng Android và iOS thử nghiệm. Dò PlayStation trong LAN, chọn ảnh hoặc nhập câu, nhận dạng chữ, dịch sang tiếng Việt rồi đọc bằng giọng hệ thống hoặc qua Companion với sáu lựa chọn Bắc, Trung, Nam. Chưa ghép console, chưa truyền game, chưa hỗ trợ Xbox, WAN hoặc dịch trực tiếp từ video. DESIGN.md mô tả lộ trình. Companion chạy riêng, xem companion-server/README.md.

## Android
Gradle 8.9, JDK 17, SDK 35, NDK và CMake. Chạy gradle -p app/android assembleDebug và gradle -p app/android connectedDebugAndroidTest với giả lập. ML Kit cần tải model dịch lần đầu. APK Lite chỉ dò mạng và nghe thử, xem app/android/build-lite.ps1. Không chia sẻ khóa debug.

## iOS
Dùng Xcode 16 trở lên và XcodeGen trong app/ios. Chạy xcodegen generate và mở HGH.xcodeproj. Cần Team và provisioning để cài lên iPhone. Dịch cần iOS 18 và cặp ngôn ngữ được hệ thống hỗ trợ. Ưu tiên IP thủ công khi chưa có quyền multicast.

## Kiểm tra
Để dùng máy chủ, nhập địa chỉ HTTPS và mã truy cập trong màn hình dịch. Chỉ nút Gửi câu tới Companion gửi văn bản. Lỗi kết nối sẽ kích hoạt dịch cục bộ nếu có hỗ trợ. Ảnh và âm thanh chưa được gửi từ ứng dụng.

Nhập IPv4 hoặc bấm Dò trong mạng. Đối chiếu IP và trạng thái với console thật. Phản hồi UDP chưa xác thực. Chọn ngôn ngữ trước khi mở ảnh, kiểm tra câu OCR rồi bấm dịch. Tiếng Việt được chuyển thẳng sang màn hình đọc. Giọng phụ thuộc thiết bị. GitHub Actions lưu APK debug và bản iOS Simulator, không phải IPA đã ký.
