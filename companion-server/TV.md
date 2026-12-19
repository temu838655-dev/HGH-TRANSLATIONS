# Phụ đề trên trình duyệt TV

Tính năng thử nghiệm dành cho **một người chơi trên một máy chủ Companion riêng**. Mặc định tắt. Mọi TV được cấp mã sẽ nhận toàn bộ phụ đề qua Companion cùng mã game, kể cả từ bản dịch ảnh hoặc văn bản thủ công. Dịch hoàn toàn trên điện thoại sẽ không gửi phụ đề đến TV.

1. Trên máy chủ riêng, đặt `HGH_TV_GAME=default` hoặc mã game khớp với ứng dụng. Đặt `HGH_TV_TOKEN` là chuỗi ngẫu nhiên ít nhất 24 ký tự, khác `HGH_TOKEN`. Có thể tạo bằng `openssl rand -hex 16`. Khởi động lại Companion với một worker.
2. Giới hạn đường dẫn `/tv` và `/tv/live` trong LAN hoặc VPN riêng bằng tường lửa hoặc reverse proxy. Dùng HTTPS với chứng chỉ được TV tin cậy. Proxy phải cho phép WebSocket Upgrade tới `/tv/live`, giữ nguyên Host gồm cả cổng và Origin. Giới hạn tốc độ kết nối ở proxy. Không mở cổng TV ra Internet.
3. Trong trình duyệt TV, mở `https://ten-may-chu/tv`, nhập mã TV rồi chọn **Kết nối**. Mã chỉ gửi trong gói WSS đầu tiên. Khi mất kết nối, nhập lại mã. Đổi mã và khởi động lại để thu hồi quyền.
4. Thử dịch câu `Jason: Wait up!` với gói mặc định qua Companion. Trang hiển thị câu dịch trong 6 giây. Mỗi kết nối chỉ giữ câu mới nhất trong hàng đợi. Luồng TV chỉ nhận văn bản, không có âm thanh hay khung hình.

Trình duyệt cần hỗ trợ WebSocket, JavaScript và TLS phù hợp. Trang web hiển thị trên màn hình riêng. Không thể tự vẽ đè lên nguồn HDMI bằng trang web thông thường. Muốn xem đồng thời, dùng màn hình phụ hoặc chế độ chia màn hình nếu TV hỗ trợ. Chưa xác minh trên Android TV, webOS hoặc Tizen đời 2017.

Chạy `python -m unittest -v test_tv` từ thư mục companion-server để thử mã xác thực, bộ lọc game, hàng đợi và luồng WSS mô phỏng.
