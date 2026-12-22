# HGH Translator

Ứng dụng cho Android và iOS. Điện thoại xử lý phụ đề và kết nối trực tiếp với TV trong mạng riêng. Xem [kiến trúc](ARCHITECTURE-VI.md), [quy trình dựng](.github/workflows/build.yml) và [giấy phép Remote Play](REMOTE-PLAY.md).

## Xbox One và Series X|S

1. Trên Xbox, vào **Settings → Devices & connections → Remote features**, bật **Enable remote features** và chạy **Test remote play**. Chọn chế độ **Sleep** để đánh thức từ xa. Ghép tay cầm với điện thoại.
2. Chọn **Xbox One / Series X|S** và hướng màn hình. **Đăng nhập bằng mã** dùng trình phát WebRTC tích hợp. Cần [ID ứng dụng Microsoft có quyền Xbox và xHome](app/xbox/README.md). Xác nhận mã tại Microsoft trên thiết bị tin cậy. Chọn máy trong danh sách của tài khoản. Không cần nhập IP.
3. **Xbox Remote Play** mở trang chính thức ngay bên trong ứng dụng bằng phiên web riêng. Microsoft có thể giới hạn đăng nhập hoặc phát game trong khung web. Cả hai cách cần được xác minh trên máy thật.
4. Cả Android và iOS đều có **Dịch** trong trình phát Xbox. Android chia sẻ cửa sổ sau khi đã vào game; dừng dịch trước khi xem nội dung riêng. Khi chia sẻ toàn màn hình, chữ ở ứng dụng khác cũng có thể bị đọc. iOS chỉ đọc hình của chính ứng dụng, không thu micro và không thấy ứng dụng khác. Máy ảo không hỗ trợ bước này. Mặc định dịch Anh → Việt trên máy. Nếu bật Gemini, chữ trong vùng quét được gửi đến Google. Phụ đề đặt phía đối diện vùng quét để không tự đọc lại bản Việt.

## Thử trước khi ghép máy
Mở **Ghép và chơi PS4 / PS5 → Thử H.264 và Vietsub**. Ứng dụng lặp khung H.264 có chữ “Xin chào Việt Nam”. Chữ trên lớp phụ đề do OCR tạo từ khung hình. Chọn **Kết thúc** để quay lại. Mẫu không dùng mạng, không kiểm tra khả năng ghép hoặc độ trễ chơi game.

## Chơi PlayStation
1. Bật Remote Play trên console của bạn. Trong cùng LAN, dò IP ở màn hình chính hoặc nhập IPv4 thủ công. Trên iPhone dùng IP thủ công nếu thiết bị không cho broadcast.
2. Trong màn hình chơi, chọn PS4 hoặc PS5. Nhập PSN Account ID dạng Base64 của 8 byte và PIN 8 chữ số do console hiển thị khi liên kết. Không nhập mật khẩu PSN. Khóa ghép lưu theo loại máy và IP trong Keychain hoặc được mã hóa bằng khóa Android Keystore. Dùng IP cố định trong LAN. Quên máy trước khi chuyển IP này cho console khác.
3. Bắt đầu tại 720p30 H.264, sau đó thử 540p, 1080p hoặc 60 fps nếu console hỗ trợ. Bitrate có thể để trống. Dùng tay cầm Bluetooth hoặc nút ảo. Kết thúc phiên trước khi rời ứng dụng. Đánh thức cần bật chế độ chờ có kết nối mạng.
4. Qua mạng khác, ưu tiên VPN riêng có định tuyến đến LAN. Nhập địa chỉ dự phòng của chính console đã ghép nếu cần. Khi mất phiên, app thử lại sau 1, 2, 4, 8 giây theo vòng LAN, WAN/DDNS, VPN, bỏ địa chỉ trống. Không có tự cài VPN, UPnP, PSN relay hoặc TURN cho PS. Không cần mở cổng nếu đã định tuyến qua VPN.

## Chọn game và chiều màn hình

Mở **Kho game**, chọn **PS4** hoặc **PS5** rồi tìm tựa game. Có 3.610 mục PS4 và 1.153 mục PS5, tương ứng 4.298 tên riêng sau khi gộp theo tên. Các mục mô tả trò chơi, không bao gồm tệp cài game.

- Tìm **GTA 6** trên PS5, mở **Grand Theft Auto VI** để xem ảnh bìa và tên nhân vật. Trên iPhone chạm tên để đặt giọng. Trên Android dùng **Chọn game và gán giọng**. Khi chọn lại game, phân vai đã chỉnh được giữ lại.
- Một số ảnh bìa đã đóng gói sẵn, các ảnh khác dùng Wikipedia và Wikimedia nếu có dữ liệu. Ảnh và tên có thể khác giữa các phiên bản. Đối với game thiếu tên nhân vật, nhập tên trong phụ đề hoặc dùng **Tìm nhân vật bằng Gemini**. Việc tra cứu gửi tên game và hệ máy đến Google bằng khóa cá nhân, có thể phát sinh phí. Kiểm tra gợi ý trước khi lưu.
- [Nguồn dữ liệu](app/catalog/SOURCES.md) và danh sách nhân vật chưa bao quát mọi nhân vật hoặc ngôn ngữ. Sáu hồ sơ còn có menu và hướng dẫn chơi bằng tiếng Việt. Kiểm tra quyền sử dụng hình ảnh với nhà phát hành trước khi phân phối thương mại.

Ứng dụng mở theo chiều dọc. Có thể chọn dọc hoặc ngang trước khi chơi hoặc đổi trong phiên. Kết thúc phiên để trở về chiều dọc. Mục kết nối Xbox vẫn nằm trên màn hình chính.

## Cách dịch

Chọn **Dịch máy** với ML Kit trên Android hoặc Apple Translation từ iOS 18. Tải ngôn ngữ cần dùng trước khi chơi. **Thuyết minh** đọc chữ tiếng Việt. Dịch video trên web đọc phụ đề tiếng Anh HTML5 đang bật, có thể không đọc được nội dung nhúng từ nguồn khác hoặc chữ gắn cứng vào hình.

## OpenAI trong phiên PlayStation

1. Mở **Cách dịch → OpenAI · PlayStation**. Thêm khóa API OpenAI của bạn vào đúng mục OpenAI. Khóa Gemini và OpenAI được lưu riêng.
2. Bấm **Kiểm tra khóa và chọn model OpenAI**. Danh sách lấy từ API Models theo quyền của khóa. Chọn model văn bản hỗ trợ Responses API. Danh sách không xác nhận khả năng dịch hoặc hạn mức.
3. Bắt đầu phiên thật. Chữ OCR, tên game, hướng dẫn phong cách và số câu trước đã chọn được gửi tới OpenAI. Có thể phát sinh phí. HGH đặt `store: false` cho Responses API. Chính sách lưu giữ dữ liệu của nhà cung cấp vẫn áp dụng.
4. Nếu lỗi, ứng dụng có thể thử khóa khác của cùng nhà cung cấp hoặc dịch trên máy. HGH không tự chuyển hội thoại giữa OpenAI và Google. Để tắt gửi chữ, chọn **Dịch máy** trước khi vào phiên.

Phạm vi OpenAI hiện là dịch trực tiếp PlayStation. Xbox, web, ảnh và chức năng tra nhân vật có thiết lập riêng. Chưa xác nhận API thực tế bằng tài khoản trả phí.

## Dịch trực tiếp với khóa Gemini cá nhân

Khi nâng cấp, hãy chọn model một lần trong **Cách dịch**. HGH lấy danh sách từ Google qua khóa của bạn. Danh sách chỉ gồm các model Gemini có khai báo `generateContent` ở trang đầu tiên (tối đa 100 mục). Khả năng dịch văn bản và hạn mức cần kiểm tra bằng một lần dịch thật.

1. Tạo khóa tại [Google AI Studio](https://aistudio.google.com/apikey). Giới hạn quyền cho Gemini API và kiểm tra hạn mức của dự án Google.
2. Mở **Cách dịch → Google Gemini**, dán khóa và lưu. Android mã hóa khóa bằng Android Keystore. iPhone lưu trong Keychain. Có thể thêm tối đa tám khóa được phép sử dụng hoặc xóa từng khóa. Khóa cũ được giữ khi nâng cấp. Lưu thành công chỉ xác nhận lưu trữ trên máy.
3. Nhấn **Kiểm tra khóa và chọn model Gemini**, chọn model văn bản phù hợp, rồi mở **Dịch phụ đề từ ảnh hoặc văn bản**, nhập “Wait for me!” rồi chọn dịch với Gemini để kiểm tra kết nối. Google có thể tính phí theo tài khoản API. Chọn Dịch máy để dịch cục bộ.
4. Chỉ văn bản và ngữ cảnh được gửi trực tiếp đến Google. Chất lượng và tốc độ tùy mô hình, hạn mức và kết nối mạng.

### Tự chuyển khóa Gemini

- Sau khi thêm khóa đầu tiên, nhập các khóa dự phòng trong cùng màn hình. Ứng dụng chỉ hiện bốn ký tự cuối. Chức năng dịch và tra nhân vật dùng chung danh sách này.
- Khi Google trả về lỗi hạn mức HTTP 429, ứng dụng giữ nguyên nội dung cần dịch, tạm dừng khóa vừa dùng và thử khóa khả dụng tiếp theo. Thời gian chờ dựa trên Retry-After hoặc RetryInfo của Google, mặc định 60 giây. Khóa Google xác nhận không hợp lệ hoặc đã thu hồi sẽ bị bỏ qua.
- Mỗi yêu cầu thử mỗi khóa tối đa một lần và có giới hạn thời gian. Lỗi mạng, lỗi nội dung hoặc giới hạn chung của dịch vụ không kích hoạt chuyển khóa. Khóa thuộc cùng dự án Google có thể dùng chung hạn mức. Nếu tất cả khóa đều phải chờ, ứng dụng chỉ thử lại khi có yêu cầu mới và đã hết thời gian chờ.

## Dùng khi chơi

Xem [bảng tương thích và kiểm thử](docs/HGH-MOBILE-TV.md). Chọn máy đã ghép rồi bấm **Dịch khi chơi TV** để chạy Remote Play trên điện thoại. Bạn có thể kết nối TV trong phiên. Chọn **Nhận diện/OCR** để đặt tần suất 1–5 lần mỗi giây. Ngữ cảnh Gemini có thể đặt từ 0 tới 10 câu dịch trước, mặc định 4. Chọn 0 nếu không muốn gửi các câu trước.


- **Phụ đề trên TV** dùng mạng Wi-Fi riêng. Mở địa chỉ do điện thoại hiển thị trên TV. Chọn **Ghép TV** rồi xác nhận trên điện thoại khi mã tám chữ số khớp. Phiên HTTP không mã hóa. Xem [Android TV](app/tv-android/README.md), [LG và Samsung](app/tv-web/README.md).
- Khi bật OCR, mở **CC → Chỉnh vùng quét** trong phiên PS, kéo khung hoặc góc để chọn vùng và nhấn **Xong**. **Hủy** giữ vùng cũ. Trên Xbox Android, dùng **Vùng quét** ở lớp dịch nổi khi chia sẻ cửa sổ.
- **Phụ đề** có bản xem thử cỡ chữ, màu chữ, màu và độ dày viền. Đặt độ dày về 0 để tắt viền.
- **Hồ sơ game** lưu riêng phong cách Gemini cho từng game. Chọn Tự nhiên, Sát nghĩa, Ngắn gọn, Điện ảnh, Đời thường, Trang trọng, Kỳ ảo, Quân sự, Hài hước, Anh–em, Bụi bặm, Cao bồi, Podcast, Thuyết minh, Tin tức, Học tập hoặc tự viết chỉ dẫn tối đa 1.000 ký tự. Ví dụ “Giữ nguyên tên vũ khí. Xưng ta và ngươi trong hội thoại. Dùng động từ ngắn cho menu.” Không đưa bí mật vào chỉ dẫn.
- **Giọng đọc → Giọng theo nhân vật** cho phép gán giọng, đặt cao độ và nghe thử. Tên được nhận từ nhãn như `Jason: Wait!` hoặc `Jason – Wait!`. Giọng trên máy tùy gói ngôn ngữ đã cài. ViNeu cần URL HTTPS của dịch vụ tổng hợp giọng tương thích và khóa nếu dịch vụ yêu cầu. Nội dung cần đọc sẽ được gửi đến dịch vụ đã chọn.

## Dựng ứng dụng

- Cài Git, Node.js và npm, chạy `bash app/prepare-assets.sh` để đóng gói trình phát Xbox và trang ghép TV.
- Chạy lệnh từ thư mục gốc. Trước tiên chạy bash native-core/deps.sh android trên Linux hoặc bash native-core/deps.sh ios trên Mac ARM64. Các revision được khóa trong script. Quy trình CI dựng bộ thư viện và cache theo nội dung script.
- Tạo mẫu bằng bash native-core/fixture.sh trên Ubuntu có FFmpeg và fonts-dejavu-core. Chép sample.h264 vào app/android/src/main/assets/ và app/ios/Sources/. Bản CI đã làm sẵn.
- Android cần JDK 17, Gradle 8.9, SDK 35 và NDK. Chạy gradle -p app/android assembleDebug và gradle -p app/android connectedDebugAndroidTest. APK debug trên CI dùng khóa tạm, có thể không cài đè được bản khác chữ ký. Gỡ cài đặt sẽ mất dữ liệu ghép.
- iOS dùng Xcode 16.4+, XcodeGen và Apple Silicon. Chạy xcodegen generate trong app/ios. Chọn Team, provisioning và bundle ID phù hợp để cài thiết bị. Bản Simulator và .app chưa ký không phải IPA cài trực tiếp.
- Sau mỗi lần đẩy mã lên nhánh, xem kết quả và tải tệp ở mục Artifacts trong GitHub Actions. Cần đăng nhập GitHub.

Các bài thử giả lập không đại diện cho thử nghiệm console thật, mạng di động hay xác nhận chất lượng giọng của nhà cung cấp.
