> **Lưu trữ** — Hướng dẫn bên dưới chỉ dành cho bản thử nghiệm cũ. Ứng dụng hiện dùng một giao thức ghép theo [đầu nhận web](../tv-web/README.md) và [Android TV](../tv-android/README.md). Mã Lab cũ nằm trong tests/legacy, ngoài bản build di động.

# HGH TV Lab 0.3 • Thử nghiệm LAN

APK điện thoại độc lập chỉ gửi câu mẫu. Chưa có TTS trên TV. Samsung có chế độ thử TVWindow chưa kiểm chứng trên thiết bị thật. Không cần đăng nhập HGH. Không cài đè bản HGH chính.

Trong gói 0.3, cài HGH-Android-Full.apk thay cho APK gửi mẫu. Không cần biên dịch lại để thử. Để tái tạo bản đầy đủ, sau khi build native-core theo hướng dẫn gốc với NDK 27.2.12479018, đặt sample.h264 vào app/android/src/main/assets và chạy gradle -p app/android -PtvLab assembleDebug từ thư mục gốc. Ký APK đầu ra bằng khóa thử riêng qua apksigner.

## Thử HDMI Samsung và bản dịch trực tiếp

- Dùng HGH-Tizen-0.2-unsigned.wgt đã ký lại theo hướng dẫn Samsung bên dưới. Cắm console đang xuất hình trước khi mở ứng dụng. Ghép TV trước, nhấn xuống từ nút Ngắt kết nối, trái/phải chọn HDMI rồi OK. Chỉ các cổng HDMI được VIDEOSOURCE.connected trả về mới xuất hiện. Nếu MAIN hỗ trợ BEHIND, giao diện điều khiển ẩn đi và nền ứng dụng trở nên trong suốt. Gửi câu mẫu để kiểm tra cả hình lẫn chữ. BACK quay về giao diện và yêu cầu phục hồi nguồn trước đó. Nếu không khôi phục được, chọn nguồn bằng remote.
- Nếu TV báo lỗi, màn hình đen, mất âm thanh hoặc game bị thoát, ghi model, firmware và mã lỗi. So sánh Game Mode, độ phân giải, tần số quét, HDR và VRR trước và sau. Không suy luận hỗ trợ HDMI từ kết quả kiểm thử giả lập.
- Để thử bản dịch game cần build bản **debug đầy đủ** theo README ở gốc repo với native-core và ML Kit. APK HGH-Phone.apk không kèm lõi PS. Trong bản đầy đủ, mở HGH Translations và chọn Phụ đề trên TV · LAN thử nghiệm, ghép TV rồi bấm Bắt đầu dịch khi chơi PS4 / PS5 và xác nhận chia sẻ. Chọn ngôn ngữ và chế độ OCR hoặc nhận diện âm thanh trong màn hình Play. Có thể thử H.264 và Vietsub trước khi ghép PS. Chỉ văn bản kết quả được chuyển tiếp, giới hạn 500 đơn vị UTF-16 mỗi câu. Dừng chơi sẽ gửi lệnh xóa nếu đang chơi. Quay về Lab để đóng phiên. Mở Play theo luồng chính sẽ không kích hoạt gửi TV.
- Dùng mạng thử tách biệt và nội dung không nhạy cảm, không sử dụng trong môi trường phát hành. Bản này chưa bảo mật WSS. Chưa tích hợp iOS hoặc lớp phủ HDMI LG và Android.
- Kiểm thử tích hợp giả lập chạy như mục JVM cuối tài liệu với biến TIZEN_FIXTURE=1. Fixture chỉ nằm trong tests, không nằm trong WGT. Kiểm tra trình tự API, từ chối quyền, hiển thị văn bản động và khôi phục nguồn, không mô phỏng hình HDMI.

## Cách thử

1. Dùng mạng Wi-Fi thử nghiệm riêng, không bật cô lập thiết bị. Cài HGH-Phone.apk trên điện thoại Android 8 trở lên. Mở HGH TV Lab và giữ ứng dụng mở. Nếu không thấy IPv4 riêng, kiểm tra Wi-Fi và VPN rồi mở lại.
2. Chọn đúng gói Receiver bên dưới. Trên TV mở HGH TV, nhập IPv4 điện thoại rồi chọn Ghép nối. Với remote, dùng phím xuống để tới nút. Cổng TCP 18765 chỉ dùng trong LAN.
3. TV hiển thị mã 8 số. Trên điện thoại nhập mã hoặc quét QR qua ứng dụng ZXing Barcode Scanner nếu đã cài, sau đó bấm Xác nhận ghép TV. Mỗi lần chỉ một TV. Sau 120 giây hoặc 5 lần sai cần ghép lại.
4. Gửi câu mẫu hai lần cách nhau 1 giây. Câu mới phải thay câu cũ và tự ẩn sau 3,5 giây. Thử nút Xóa phụ đề. Thời gian ACK gồm khứ hồi và chờ callback khung hình, không đo được lúc pixel thực sự sáng hay độ trễ LAN một chiều.
5. Tắt rồi bật Wi-Fi trên TV. Khi mất kết nối bất thường, Receiver thử lại sau 1, 2, 4 và 8 giây. Xác nhận mã mới. Nếu IP thay đổi, ngắt kết nối và nhập lại IP. Kết thúc bằng Đóng phiên trên điện thoại.

Kênh ws:// chưa mã hóa. Người cùng mạng có thể quan sát hoặc can thiệp dữ liệu. PIN do điện thoại sinh cho socket đang chờ và chỉ hiện trên TV. QR chứa cùng mã. Không coi quy trình này là xác thực đủ cho sản phẩm. Không dùng mạng công cộng, dữ liệu riêng tư hoặc mở cổng Internet.

## Cài Receiver

- Android TV 8+ có WebView. Cho phép gỡ lỗi qua mạng nếu TV hỗ trợ. Trên máy tính dùng adb pair IP:PAIR_PORT khi TV yêu cầu, adb connect IP:DEBUG_PORT rồi adb install HGH-Receiver.apk. Dùng đúng cổng TV hiển thị, không dùng cổng HGH. Tắt gỡ lỗi sau khi cài.
- LG webOS. Cài Developer Mode, đăng nhập, bật chế độ phát triển, khởi động lại và bật Key Server. Trên máy tính dùng webOS CLI với profile tv, ares-setup-device để đặt tên lg, nhập IP TV, port 9922 và user prisoner. Dùng ares-novacom --device lg --getkey rồi nhập passphrase của TV. Chạy ares-install -d lg vn.hgh.tv.lab_0.1.0_all.ipk và ares-launch -d lg vn.hgh.tv.lab. Theo dõi thời gian còn lại của Developer Mode.
- Samsung. HGH-Tizen-0.2-unsigned.wgt là kho ZIP chưa ký. Không cài trực tiếp. Trong Apps mở Developer Mode bằng 12345 nếu model hỗ trợ, nhập Host PC IP của máy tính ký và cài, khởi động lại TV. Dùng Tizen Studio và Samsung TV Extension, kết nối IP TV qua Device Manager. Tạo hồ sơ chứng chỉ Samsung TV có DUID thiết bị, bật Permit to install applications nếu cần. Giải nén gói vào dự án TV Web, kiểm tra package ID và ký lại bằng hồ sơ đó trước khi Run As Tizen Web Application. Chưa xác minh SDK hoặc chứng chỉ trên TV thật. Mốc 4.0 trong config chỉ là cấu hình build.

## Build từ app/tv

- Node.js, npm ci --ignore-scripts, npm test, npm run stage. Mã web dùng qrcode-generator 1.4.4 (Kazuhiko Arase, MIT).
- webOS CLI 3.2.6 với profile tv. Chạy ares-package build/webos -o build --no-minify.
- Android độc lập dùng bash android/build.sh với JDK 17+, zip, BT trỏ thư mục Android build-tools 35, JAR trỏ android.jar API 35, LIB chứa Java-WebSocket-1.5.7.jar và slf4j-api-2.0.16.jar từ Maven Central. KEYSTORE trỏ keystore debug cục bộ mật khẩu android, không dùng khóa phát hành. Tệp nguồn Phone cũng nằm trong source set debug của HGH Android, có launcher riêng. Không cần build lõi PS khi dùng APK độc lập.
- Kiểm thử JVM trên Linux dùng thêm org.json:json:20240303 trong LIB. Không thêm android.jar vào classpath JVM. Cài Python Playwright và Chromium, đặt CHROMIUM nếu dùng executable hệ thống. Chạy từ app/tv sau khi stage.

```sh
mkdir -p build/test
javac -cp "$LIB/*" -d build/test tests/LabHarness.java tests/legacy/TvHub.java
LAB_CP="build/test:$LIB/*" python tests/smoke.py
```

Kiểm thử nạp HTML và JS vào Chromium trong bộ nhớ, chuyển địa chỉ Wi-Fi mẫu sang loopback. Không xác minh chính sách Origin của runtime TV. Khi thử trên TV thật ghi model, firmware, Wi-Fi, khả năng mở WebSocket, mã lỗi, hiển thị dấu và ACK. Không đánh dấu HDMI đã hỗ trợ khi mới thấy phụ đề trên nền ứng dụng.
