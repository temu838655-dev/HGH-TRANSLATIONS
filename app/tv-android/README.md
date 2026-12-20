# HGH Translator

Đầu nhận dành cho Android TV và Google TV chạy Android 9 trở lên. TV hiển thị văn bản qua cửa sổ nổi. TV không quay màn hình và không cần API key Gemini.

## Cài thử

Dùng JDK 17, Gradle 8.9 và Android SDK 35. Từ thư mục gốc của repo chạy

```sh
gradle -p app/tv-android assembleDebug
adb install -r app/tv-android/build/outputs/apk/debug/*-debug.apk
```

Nếu tên APK trên máy khác, lấy tệp trong thư mục debug. Chỉ cài trên TV đã cho phép kết nối ADB của bạn.

1. Mở HGH Translator. Chọn **Cho phép hiển thị**, tìm HGH Translator trong cài đặt hệ thống, bật quyền hiển thị trên ứng dụng khác rồi quay lại.
2. Kết nối TV và điện thoại với cùng Wi-Fi riêng đáng tin cậy. Nhập địa chỉ HTTP và cổng hiển thị trên điện thoại, ví dụ `http://192.168.1.20:8765`. Dữ liệu truyền không mã hóa, chỉ dùng mạng riêng.
3. Chọn **Lấy mã kết nối**. Xác nhận trên điện thoại khi cả hai cùng hiển thị mã tám chữ số. Chờ TV báo đã ghép trước khi chuyển ứng dụng.
4. Phát thử một câu trên điện thoại. Kiểm tra phụ đề, kích cỡ và viền. Mỗi câu tự ẩn sau sáu giây. Chọn **Dừng** trong ứng dụng để gỡ cửa sổ và đóng kết nối. Nếu mất mạng hoặc mã hết hạn, lấy mã mới.

## Giới hạn

Ứng dụng dùng dịch vụ foreground loại specialUse do người dùng chủ động bật. Trước khi phát hành qua Play cần khai báo và được duyệt quyền. Một số TV chặn hoàn toàn cửa sổ nổi, đặc biệt khi xem đầu vào HDMI, nội dung được bảo vệ hoặc giao diện hệ thống. Android TV box gắn vào cổng HDMI khác không thể vẽ lên tín hiệu console. Dùng trình duyệt ở màn hình riêng nếu TV không hỗ trợ.

TV chỉ lưu địa chỉ điện thoại, không lưu mã ghép hay câu thoại. TV kiểm tra phụ đề mới sau mỗi 350 ms và bỏ qua câu trùng số thứ tự.
