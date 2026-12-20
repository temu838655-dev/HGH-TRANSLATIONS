# HGH-TRAÁNLATOR TV

## Ghép bằng mã 8 số

1. Chạy Companion trên một máy trong mạng riêng. TV và điện thoại cùng truy cập được địa chỉ HTTPS của máy đó. Phần truyền phụ đề không yêu cầu khóa Gemini.
2. Mở ứng dụng nhận trên TV hoặc truy cập `https://tên-máy-chủ/tv/pair` trong trình duyệt. Chọn **Ghép TV** hoặc **Lấy mã kết nối**. Mã 8 số dùng một lần, hết hạn sau 3 phút.
3. Trên điện thoại, mở **Phụ đề trên TV**. Nhập địa chỉ HTTPS gốc, mã bí mật `HGH_TOKEN` của Companion và 8 chữ số trên TV, kể cả số 0 ở đầu. Chọn **Ghép TV**, rồi gửi thử. Chỉ nhập mã bí mật vào ứng dụng điện thoại, không nhập vào TV.
4. Vào **Phụ đề** để đổi cỡ, màu chữ, màu viền và độ dày. Kiểu chữ đi cùng câu tiếp theo. Kiểm tra bằng câu thử trước khi chuyển sang nguồn HDMI.
5. Khi xong hãy chọn **Ngắt kết nối TV** trên điện thoại. Phiên tự hết hạn sau 8 giờ, hoặc khi đầu nhận ngắt mạng. Cần ghép lại sau khi đóng ứng dụng.

Ứng dụng gửi văn bản hiển thị, bao gồm câu gốc nếu bật song ngữ, và kiểu chữ tới Companion của bạn. Áp dụng cho phụ đề game và video web kể cả khi dùng dịch máy hoặc khóa Gemini cá nhân. Kênh TV không mang khung video, khóa Google hay âm thanh. Khi mạng bận, chỉ giữ câu mới nhất. TV ẩn câu sau 6 giây.

## Chọn đầu nhận

| Thiết bị | Cách dùng | Giới hạn |
| --- | --- | --- |
| Android TV và Google TV 9+ | Cài [APK TV](../app/tv-android/README.md) và cấp quyền hiển thị trên ứng dụng khác | Nhà sản xuất có thể chặn lớp phủ trên HDMI hoặc giao diện được bảo vệ |
| Samsung Tizen 3.0+ | Dùng dự án web trong [tv-web](../app/tv-web/README.md), chọn cổng HDMI trong ứng dụng nếu có | Cần ký ứng dụng cho TV. Tính năng thử nghiệm phụ thuộc TVWindow, firmware và quyền trên máy |
| LG webOS | Cài gói IPK bằng Developer Mode hoặc dùng trình duyệt | Ứng dụng chạy ở phía trước, chưa phủ lên đầu vào HDMI |
| Hệ khác, PC hoặc màn hình phụ | Mở trang /tv/pair hỗ trợ HTTPS, JavaScript và WebSocket | Xem trên màn hình riêng hoặc chia màn hình nếu TV cho phép |

Ứng dụng web trên trình duyệt thường không thể tự chèn chữ lên cổng HDMI. Android Box cắm ở một cổng khác cũng không thể vẽ lên tín hiệu từ console.

## Chạy Companion

Trong thư mục `companion-server` của mã nguồn đầy đủ, giữ nguyên thư mục bên cạnh `app/tv-web`. Dùng Python 3.12 và chứng chỉ TLS hợp lệ cho tên miền máy chủ. Ví dụ khi đã có chứng chỉ và khóa riêng của máy chủ trong mạng nội bộ

```sh
python3 -m venv .venv
. .venv/bin/activate
python -m pip install -r requirements.txt
export HGH_TOKEN="$(openssl rand -hex 24)"
python -m uvicorn main:app --host 0.0.0.0 --port 8443 --workers 1 \
  --ssl-certfile /path/to/fullchain.pem --ssl-keyfile /path/to/privkey.pem
```

Giữ mã trong trình quản lý bí mật để tái sử dụng. Để xem mã vừa tạo, chạy `printf '%s\n' "$HGH_TOKEN"` trong cùng cửa sổ lệnh riêng tư trước khi khởi động. Máy chủ có thể chạy sau reverse proxy với một worker, giữ Host gồm cổng, Origin và WebSocket Upgrade. Giới hạn truy cập qua tường lửa LAN hoặc VPN riêng và giới hạn tần suất ghép. Không mở dịch vụ công khai. Không chấp nhận chứng chỉ không hợp lệ.

Mỗi phiên mới có hàng đợi riêng. `POST /tv/pair` cần mã Companion. `POST /tv/caption` và `POST /tv/disconnect` chỉ nhận mã phiên. Chạy `python -m unittest -v test_tv` để kiểm tra.

## Kênh cũ dùng chung theo game

Tính năng thử nghiệm dành cho **một người chơi trên một máy chủ Companion riêng**. Mặc định tắt. Mọi TV được cấp mã sẽ nhận toàn bộ phụ đề qua Companion cùng mã game, kể cả từ bản dịch ảnh hoặc văn bản thủ công. Dịch hoàn toàn trên điện thoại sẽ không gửi phụ đề đến TV.

1. Trên máy chủ riêng, đặt `HGH_TV_GAME=default` hoặc mã game khớp với ứng dụng. Đặt `HGH_TV_TOKEN` là chuỗi ngẫu nhiên ít nhất 24 ký tự, khác `HGH_TOKEN`. Có thể tạo bằng `openssl rand -hex 16`. Khởi động lại Companion với một worker.
2. Giới hạn đường dẫn `/tv` và `/tv/live` trong LAN hoặc VPN riêng bằng tường lửa hoặc reverse proxy. Dùng HTTPS với chứng chỉ được TV tin cậy. Proxy phải cho phép WebSocket Upgrade tới `/tv/live`, giữ nguyên Host gồm cả cổng và Origin. Giới hạn tốc độ kết nối ở proxy. Không mở cổng TV ra Internet.
3. Trong trình duyệt TV, mở `https://ten-may-chu/tv`, nhập mã TV rồi chọn **Kết nối**. Mã chỉ gửi trong gói WSS đầu tiên. Khi mất kết nối, nhập lại mã. Đổi mã và khởi động lại để thu hồi quyền.
4. Thử dịch câu `Jason: Wait up!` với gói mặc định qua Companion. Trang hiển thị câu dịch trong 6 giây. Mỗi kết nối chỉ giữ câu mới nhất trong hàng đợi. Luồng TV chỉ nhận văn bản, không có âm thanh hay khung hình.

Trình duyệt cần hỗ trợ WebSocket, JavaScript và TLS phù hợp. Trang web hiển thị trên màn hình riêng. Không thể tự vẽ đè lên nguồn HDMI bằng trang web thông thường. Muốn xem đồng thời, dùng màn hình phụ hoặc chế độ chia màn hình nếu TV hỗ trợ. Chưa xác minh trên Android TV, webOS hoặc Tizen đời 2017.
