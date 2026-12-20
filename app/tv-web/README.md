# Đầu nhận TV web

Cùng một giao diện dùng được ở `/tv/pair` và trong ứng dụng web cài lên TV. Xem [hướng dẫn ghép](../../companion-server/TV.md). Mỗi gói chỉ lấy tệp dành cho hệ điều hành đó.

### LG webOS

Chép `index.html`, `icon.png` và `appinfo.json` vào thư mục sạch tên `receiver`. Dùng webOS CLI chạy `ares-package receiver`. Trên LG bật Developer Mode và thêm TV trong webOS CLI, sau đó cài bằng `ares-install --device TEN_TV vn.hgh.captions_1.0.0_all.ipk`. IPK là đầu nhận hiển thị độc lập. Không sử dụng API hệ thống riêng để thay đổi nguồn HDMI.

### Samsung Tizen

Trong Tizen Studio có TV Extension và Samsung Certificate Extension, tạo dự án TV Web Basic rồi thay nội dung bằng `index.html`, `icon.png` và `config.xml`. Đặt chứng chỉ tác giả và chứng chỉ nhà phân phối dành cho thiết bị của bạn. Bật Developer Mode, kết nối TV với Device Manager, cấp quyền cài ứng dụng thử nghiệm, dùng **Build Signed Package**, sau đó **Run As → Tizen Web Application**. Gói mã nguồn chưa ký không cài trực tiếp như tệp WGT.

Khi TV trả về danh sách cổng HDMI đã kết nối, chọn cổng trước khi ghép. Ứng dụng dùng [Samsung TVWindow](https://developer.samsung.com/smarttv/develop/api-references/tizen-web-device-api-references/tvwindow-api.html) để đặt hình sau lớp chữ. Nếu không có API hoặc không được phép, ứng dụng vẫn hiển thị phụ đề trên màn hình riêng. Dùng OK hoặc Back để đóng phiên. Một số TV cũ không hỗ trợ chuỗi chứng chỉ TLS mới.
