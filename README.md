# HGH Translations • 0.1 LAN
Bản thử phát hiện PS4/PS5. Chưa ghép nối, phát game, hỗ trợ Xbox hoặc dịch tự động. Xem DESIGN.md để phân biệt lộ trình với phần đã làm.

## Android
APK Lite dùng Java, không yêu cầu NDK. Trong PowerShell 7 đặt JAVA_HOME tới JDK 21+, ANDROID_HOME tới Android SDK có platform android-37.0 và Build Tools 36.0.0. Chạy app/android/build-lite.ps1 sau đó app/android/test-lite.ps1 từ gốc kho. APK nằm dưới app/android/build/lite. Không chia sẻ debug.jks.

Bản JNI cần Gradle 8.9, JDK 17, SDK 35, NDK và CMake. Chạy gradle -p app/android assembleDebug. Bản này chưa được kiểm thử. Bản Lite sao chép quy tắc dò máy trong Java để build độc lập.

## iOS
Trên Mac cài XcodeGen và Xcode, vào app/ios chạy xcodegen generate rồi mở HGH.xcodeproj. Chọn Team và bundle ID riêng nếu chạy thiết bị. Ưu tiên IP thủ công khi chưa có entitlement multicast. Chưa build hoặc chạy thử.

## Kiểm tra thực tế
Cùng Wi-Fi với console bật Remote Play, nhập IPv4 hoặc để trống và bấm Dò trong mạng. Đối chiếu IP và trạng thái với máy thật. Nếu không thấy, kiểm tra cách ly Wi-Fi và quyền LAN. Gói UDP không xác thực, không coi phản hồi là bằng chứng ghép nối. Nghe thử cần giọng vi-VN trên máy. Android hiển thị nút tay cầm, iOS kiểm tra tên thiết bị. Không truyền input đến máy chơi game.

Đã kiểm tra chữ ký APK Lite v2/v3 và phản hồi UDP giả lập loopback cho hai trạng thái, gói lỗi, timeout. Chưa có kết quả thiết bị thật.
Android Emulator API 37 đã cài và mở APK Lite, kiểm tra trạng thái không thấy máy, lệnh nghe thử được chấp nhận và sự kiện KEYCODE_BUTTON_A mô phỏng. Giả lập tắt âm thanh. Chưa xác minh phát âm.
