# Kiểm tra HGH Translator trên điện thoại và TV

## Phạm vi tương thích

Chưa có model TV vật lý nào được xác nhận trong lần kiểm tra này. Các dòng dưới ghi cơ chế trong mã và điều kiện cần thử. Hãy ghi mã model, phiên bản hệ điều hành, firmware và nguồn vào khi báo kết quả.

| Hãng | Model | Hệ điều hành | Cách nhận phụ đề | Khi xem HDMI |
| --- | --- | --- | --- | --- |
| Samsung | Chưa thử | Tizen, gói khai báo từ 3.0 | WGT ký cho TV, hoặc trình duyệt | Chỉ ứng dụng có TVWindow và cổng do VIDEOSOURCE trả về mới thử được MAIN/BEHIND. Phải kiểm tra đồng thời tín hiệu và chữ. |
| LG | Chưa thử | webOS, cần đối chiếu CLI và đời TV | IPK hoặc trình duyệt | Màn hình riêng. Chưa có API phủ HDMI được xác minh. |
| Android TV, Google TV | Chưa thử | Android 9 trở lên với APK | Ứng dụng có quyền hiển thị trên ứng dụng khác | Phụ thuộc hệ thống, đầu vào vật lý và nội dung bảo vệ. TV box cắm vào cổng khác không phủ lên hình console. |
| Hãng khác | Chưa thử | Trình duyệt hỗ trợ Fetch và chặn chuyển hướng | Trang do điện thoại phục vụ | Màn hình riêng. |

Phương án khi không ghép được hình HDMI và chữ là dùng màn hình điện thoại, màn hình thứ hai hoặc bộ trộn có đầu vào hình và phụ đề phù hợp. Chưa có bộ trộn đã kiểm chứng. Xem [đầu nhận web](../app/tv-web/README.md) và [Android TV](../app/tv-android/README.md).

## Kết nối và quyền riêng tư

- Dò PS4/PS5 dùng UDP và giới hạn thời gian. iOS có mô tả quyền mạng cục bộ. Cần thử quyền broadcast trên thiết bị đã ký, kiểm tra entitlement multicast nếu bị chặn. Có thể nhập IPv4. Bản ghi Keystore hoặc Keychain chỉ xác nhận đã ghép.
- Xbox dùng danh sách máy của tài khoản sau khi đăng nhập và đồng ý, hoặc trang Xbox chính thức. Bản APK dựng khi không có Client ID cần ID ứng dụng được Microsoft cho phép nếu muốn dùng xHome. Không có dò LAN Xbox độc lập.
- Dò TV trên Android và iOS dùng SSDP MediaRenderer. Đầu phát có thể không phải TV. Kết quả không chứng minh máy đã cài HGH. TV chủ động mở địa chỉ điện thoại. iOS cần kiểm tra quyền multicast và provisioning trên máy thật. Nếu hệ thống chặn multicast, nhập địa chỉ điện thoại trên đầu nhận.
- Chỉ bật HTTP trên Wi-Fi riêng đáng tin cậy. Người quan sát mạng có thể thấy phụ đề và thông tin phiên. Đối chiếu tám chữ số khi ghép. Mã chờ hết hạn sau ba phút. Dừng chia sẻ khi xong. Chưa có TLS, QR hay ghép lại qua phiên mới.
- Đầu nhận web và Android TV mới gửi lại số thứ tự sau khi xử lý câu. Điện thoại chỉ xác nhận số đã gửi cho phiên đó. Vẫn cần kiểm tra hình và chữ trên màn hình thật. Hết 15 giây không có truy vấn hợp lệ, điện thoại đóng phiên và yêu cầu ghép lại. Đầu nhận cũ không gửi xác nhận vẫn có thể đọc phụ đề.

## Kiểm tra trên thiết bị trước khi phát hành

1. Thử không có Wi-Fi, từ chối quyền, máy nghỉ, dò lại, nhiều console và nhập IP. Chọn máy, thử PIN sai rồi ghép đúng. Khởi động lại, chuyển máy và quên máy. Kiểm tra khóa không lộ trong log.
2. Chọn Dịch khi chơi TV khi chưa ghép TV. Xác minh hình thật, OCR, vùng quét và giọng Việt. Thử mất mạng và kết nối lại. Chơi trên điện thoại phải nhận lệnh tay cầm.
3. Dịch cùng câu nhiều lần, đổi game, thử ngữ cảnh 0 và 10, khóa sai, hết hạn mức, model không dịch được và gói offline chưa tải. Đo độ trễ từng bước và mức tiêu thụ pin.
4. Ghép từng TV, thử mã sai, hết hạn, mất Wi-Fi và dừng phiên. Kiểm tra hai cỡ chữ độc lập. Trên Samsung ghi lại cổng, tín hiệu HDMI, hình và chữ sau khi đổi nguồn. Thử đóng và mở lại ứng dụng.
5. Trên macOS, chạy XcodeGen, build cho simulator và iPhone, kiểm tra Vision, Translation, Keychain, AVSpeech và thiết bị đã ký. Xem quy trình trong [Mobile](../.github/workflows/build.yml).
