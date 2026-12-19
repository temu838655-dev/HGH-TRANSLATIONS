# Companion dự kiến
WSS /v1/session qua TLS. Xác thực trong header, không ghi log nội dung, khóa hoặc địa chỉ thiết bị. Chưa có dịch vụ triển khai.
Ví dụ metadata đầu vào: {"seq":42,"kind":"pcm_s16le","sample_rate":16000,"channels":1,"ttl_ms":1800}
Theo sau là một binary message tối đa 512 KiB. Mỗi kết quả phải trả đúng seq. Khi hủy phiên, bỏ toàn bộ kết quả còn lại. Không gửi hình hoặc âm thanh nếu người dùng chưa bật chế độ server.
