# HGH TV • Ký và cài bản thử

## Samsung TV

Gói HGH-Tizen-0.2-unsigned.wgt cần ký trên máy có tài khoản Samsung Developer và hồ sơ cấp cho TV đích. Không giải nén hoặc đổi tên đuôi tệp để cài. Không gửi tệp P12 hoặc mật khẩu qua chat.

1. Cài Tizen Studio, Samsung TV Extension và Samsung Certificate Extension. Cài Python 3.9 trở lên nếu dùng script. Thêm thư mục tools/ide/bin của Tizen Studio vào PATH.
2. Trên TV mở Apps, nhập 12345 nếu model hỗ trợ, bật Developer Mode và nhập địa chỉ LAN của máy tính ký vào Host PC IP. Khởi động lại TV. Mở Device Manager trên máy tính, thêm IP TV rồi kết nối.
3. Trong Certificate Manager chọn hồ sơ Samsung loại TV. Nếu đã từng phát hành hoặc cài ứng dụng cùng ID, giữ chứng chỉ Author cũ để cập nhật. Với ứng dụng mới, tạo Author trong trình hướng dẫn và sao lưu an toàn. Tạo Distributor cấp Public có DUID của TV đang kết nối. Đặt tên hồ sơ HGH_TV. Nếu có nhiều TV, thêm DUID tương ứng khi cấp chứng chỉ.
4. Trong Device Manager chọn Permit to install applications nếu có. Dùng tizen version để kiểm tra CLI. Tại thư mục chứa script và WGT, chạy lệnh dưới đây. Trên Windows có thể thay python3 bằng py -3 và dùng --cli với đường dẫn đầy đủ tới tizen.bat.

```
python3 sign_samsung.py HGH_TV --input HGH-Tizen-0.2-unsigned.wgt
```

Script gọi CLI chính thức với hồ sơ cục bộ. Script kiểm tra nội dung và sự hiện diện của các trường chữ ký Author và Distributor. Việc xác nhận TV tin cậy chuỗi chứng chỉ và DUID cần cài thật. Nếu CLI không chạy, dùng Tizen Studio nhập WGT vào dự án TV Web và đóng gói lại với hồ sơ vừa tạo.

5. Chỉ khi đã có HGH-Samsung-signed.wgt, chạy lệnh sau, thay TV_NAME bằng tên thiết bị đã kết nối.

```
tizen install -n HGH-Samsung-signed.wgt -t TV_NAME
```

Chọn HDMI sau khi ghép TV. BACK quay về màn hình ghép. Kiểm tra hình, tiếng, Game Mode và HDR trước khi kết luận hỗ trợ.

## Android

Đây là khóa ký thử nghiệm riêng, không phải khóa phát hành của ứng dụng hiện có. APK sử dụng chữ ký Android v2 và v3, minSdk 26. Dùng apksigner verify --verbose --print-certs với từng tệp và so sánh SHA-256 chứng chỉ với fingerprint trong báo cáo. Không gỡ bản HGH cũ. Tên gói dành riêng cho bản thử giúp tránh ghi đè dữ liệu cũ.

## LG

IPK đóng gói bằng webOS CLI cho Developer Mode, không dùng chứng chỉ Samsung hay khóa APK. Bản này chưa được LG xét duyệt phát hành. Cài theo hướng dẫn trong README.

## Bảo mật

Dùng Wi-Fi thử nghiệm riêng. Ký gói cài đặt không mã hóa WebSocket LAN. Chỉ thử nội dung không nhạy cảm. Không nhập khóa console, token hay mật khẩu vào Receiver.
