# HGH-TRAÁNLATOR TV

Đầu nhận dành cho Android TV và Google TV chạy Android 9 trở lên. TV hiển thị văn bản qua cửa sổ nổi. TV không quay màn hình và không cần API key Gemini.

## Cài thử

Dùng JDK 17, Gradle 8.9 và Android SDK 35. Từ thư mục gốc của repo chạy

```sh
gradle -p app/tv-android assembleDebug
adb install -r app/tv-android/build/outputs/apk/debug/*-debug.apk
```

Nếu tên APK trên máy khác, lấy tệp trong thư mục debug. Chỉ cài trên TV đã cho phép kết nối ADB của bạn.

1. Mở HGH-TRAÁNLATOR TV. Chọn **Cho phép hiển thị**, tìm HGH-TRAÁNLATOR TV trong cài đặt hệ thống, bật quyền hiển thị trên ứng dụng khác rồi quay lại.
2. Nhập địa chỉ gốc HTTPS của Companion, ví dụ `https://tv.example.com:8443`. Cần chứng chỉ được TV tin cậy, proxy hỗ trợ WebSocket và giữ nguyên Host.
3. Chọn **Lấy mã kết nối**. Nhập mã tám chữ số trên điện thoại dùng cùng máy chủ. Chờ TV báo đã ghép trước khi chuyển ứng dụng.
4. Phát thử một câu trên điện thoại. Kiểm tra phụ đề, kích cỡ và viền. Mỗi câu tự ẩn sau sáu giây. Chọn **Dừng** trong ứng dụng để gỡ cửa sổ và đóng kết nối. Nếu mất mạng hoặc mã hết hạn, lấy mã mới.

## Giới hạn

Ứng dụng dùng dịch vụ foreground loại specialUse do người dùng chủ động bật. Trước khi phát hành qua Play cần khai báo và được duyệt quyền. Một số TV chặn hoàn toàn cửa sổ nổi, đặc biệt khi xem đầu vào HDMI, nội dung được bảo vệ hoặc giao diện hệ thống. Android TV box gắn vào cổng HDMI khác không thể vẽ lên tín hiệu console. Dùng trình duyệt ở màn hình riêng nếu TV không hỗ trợ.

OkHttp dùng HTTPS để bắt tay WebSocket bảo mật tại `/tv/live`. Origin là địa chỉ HTTPS gốc. Máy khách gửi `PAIR`, chờ `code` rồi `ready`. TV chỉ lưu địa chỉ máy chủ, không lưu mã ghép hay câu thoại.
