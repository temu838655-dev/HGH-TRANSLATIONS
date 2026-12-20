# Xbox trong HGH Translator

Chạy `bash app/prepare-assets.sh` từ thư mục gốc, sau đó dựng ứng dụng. Trình phát WebRTC được đóng gói trong `xbox.html`. Dùng `node --test app/xbox/test.mjs` để kiểm tra trình tự kết nối với phản hồi mô phỏng.

- **Kết nối trực tiếp** cần ứng dụng Microsoft dạng public client cho tài khoản cá nhân, hỗ trợ đăng nhập bằng mã thiết bị và được phép dùng Xbox cùng xHome. Đặt UUID công khai vào biến dựng `XBOX_CLIENT_ID` hoặc nhập trên điện thoại nếu bản dựng chưa có ID. Không nhúng bí mật ứng dụng. Xác nhận mã qua Microsoft trên thiết bị tin cậy, kiểm tra tên ứng dụng và tài khoản trước khi cho phép. IP của Xbox không thay thế bước này.
- Android và iOS xử lý đăng nhập, danh sách máy, cấp phiên, trao đổi SDP và ICE qua HTTPS. Trình phát chỉ nhận thông tin máy và dữ liệu thiết lập WebRTC. Khóa đăng nhập được bảo vệ bằng Android Keystore hoặc iOS Keychain. Đăng xuất để xóa phiên đã lưu.
- **Mở Xbox Remote Play** hiển thị trang chính thức của Xbox bên trong ứng dụng, tách khỏi trình phát nội bộ. Không có cầu nối JavaScript đến chức năng đăng nhập gốc trong trang này. Phiên web và phiên đăng nhập bằng mã là hai phiên riêng.
- Khả năng cấp quyền, đăng nhập nhúng và phát hình tùy Microsoft, thiết bị và mạng. Cần kiểm tra trên Xbox thật trước khi phát hành.
