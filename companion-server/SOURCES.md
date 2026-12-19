# Nguồn danh mục trò chơi

Tệp titles.json lọc tên và thể loại, gộp hai phần bảng chữ cái và loại tên trùng trong từng hệ máy từ các danh sách của cộng đồng Wikipedia tiếng Anh. Các liên kết dưới đây dẫn đến bài viết và lịch sử tác giả. Phần dữ liệu chuyển thể phát hành theo [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).

- [PS4 A–L](https://en.wikipedia.org/wiki/List_of_PlayStation_4_games_(A–L)) và [M–Z](https://en.wikipedia.org/wiki/List_of_PlayStation_4_games_(M–Z))
- [PS5](https://en.wikipedia.org/wiki/List_of_PlayStation_5_games)
- [Xbox One A–L](https://en.wikipedia.org/wiki/List_of_Xbox_One_games_(A–L)) và [M–Z](https://en.wikipedia.org/wiki/List_of_Xbox_One_games_(M–Z))
- [Xbox Series X và S](https://en.wikipedia.org/wiki/List_of_Xbox_Series_X_and_Series_S_games)

Tạo lại trong companion-server bằng Python có lxml và chạy python build_index.py. Khởi động lại Companion sau khi đổi danh mục. Các danh sách có thể thiếu game, có game sắp ra mắt và không liệt kê đầy đủ khả năng tương thích ngược. Tên trùng chưa chắc là cùng phiên bản. Việc có trong kho dịch không bảo đảm chơi được qua mạng.

Sau khi tạo lại titles.json, chạy `python export_mobile.py` trong môi trường Companion rồi build lại cả hai app. Tệp catalog/index.json là bản rút gọn của cùng bộ dữ liệu, cùng giấy phép.
