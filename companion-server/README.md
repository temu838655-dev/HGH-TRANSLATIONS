# HGH Companion
Python 3.12. Trong thư mục này chạy pip install -r requirements.txt rồi python -m unittest -v. Đặt HGH_TOKEN là chuỗi bí mật ngẫu nhiên tối thiểu 24 ký tự. Chạy python -m uvicorn main:app --host 127.0.0.1 --port 8787 --ws-max-size 750000. Đặt proxy HTTPS/WSS giới hạn request 750 KB phía trước khi dùng từ điện thoại. Không mở trực tiếp cổng HTTP ra Internet.

POST /v1/cue hoặc WebSocket /v1/session, header Authorization Bearer theo chuẩn HTTP. Mỗi message là JSON chứa seq tăng dần, source (vi, en, ja, ko, zh), kind (text, jpeg, pcm), data (văn bản hoặc base64), voice và speed tùy chọn. PCM mono signed 16 bit LE 16 kHz tối đa 10 giây. Trả seq, text và tùy chọn wav base64 hoặc fallback system. Thử không cần model bằng {"seq":1,"source":"vi","data":"Xin chào"}.

HGH_BACKEND mặc định http://127.0.0.1:1234/v1/ tương thích OpenAI. HGH_MODEL phải hỗ trợ ảnh nếu nhận JPEG. Cần endpoint audio/transcriptions cho ASR_MODEL và audio/speech trả WAV cho TTS_MODEL. Cấu hình HGH_VOICES bằng danh sách ID cách nhau bởi dấu phẩy. MODEL_TOKEN chỉ đặt trên máy chủ. Xác minh quyền dùng từng giọng trước khi bật. API trả cả câu, chưa stream audio theo chunk. Kiểm thử dùng backend mô phỏng.
