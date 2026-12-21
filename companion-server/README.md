# HGH Companion
## Xử lý trên CPU
Tạo môi trường ảo Python 3.11 rồi cài requirements.txt. Các model có thể cần tải dữ liệu trong lần đầu, nên chạy thử trước khi chơi.

- VieNeu v3 Turbo dùng `pip install -r requirements-vieneu.txt` và `HGH_LOCAL_TTS=vieneu`. Chạy `python check_voice.py` để tạo 23 tệp WAV, mỗi giọng một tệp. Bản này dùng tốc độ mặc định của VieNeu.
- Piper dùng `pip install piper-tts soundfile numpy`, `python -m piper.download_voices vi_VN-vais1000-medium`, đặt HGH_PIPER là đường dẫn tuyệt đối tới file onnx và HGH_LOCAL_TTS=piper. Khi dùng VieNeu, đặt thêm HGH_PIPER để dự phòng. Voice [VAIS 1000](https://huggingface.co/rhasspy/piper-voices/blob/main/vi/vi_VN/vais1000/medium/MODEL_CARD) sử dụng dữ liệu CC BY 4.0. Piper là một giọng dự phòng duy nhất.
- Nhận dạng tiếng nói cục bộ trên máy chủ bằng `pip install faster-whisper` và `HGH_WHISPER=small` hoặc đường dẫn model. Server chạy CPU int8. Nếu không đặt biến này, âm thanh sẽ chuyển tới endpoint ASR của HGH_BACKEND. Dịch từ Companion cần GEMINI_API_KEY trừ khi câu đã có trong kho. Không bật máy chủ bên ngoài khi bạn cần giữ dữ liệu trong LAN.

## Dịch vụ HTTP
Để dùng 23 giọng trong app, đặt HGH_VOICES bằng `Minh Quân,Mai Anh,Quang Sơn,Ngọc Trân,Adam,Kim Thanh,Anh Khôi,Minh Đức,Mạnh Dũng,Ngọc Huyền,Ngọc Linh,Phạm Tuyên,Quỳnh Anh,Thanh Bình,Trúc Ly,Xuân Vĩnh,Đoan Trang,Minh Triết,Mỹ Duyên,Thái Sơn,Thùy Dung,Thục Đoan,Đức Trí`. Với VieNeu cục bộ (`HGH_LOCAL_TTS=vieneu`), danh sách này đã là mặc định. Cấu hình TTS_BACKEND là URL gốc có /v1/ của dịch vụ giọng nói tương thích OpenAI và TTS_TOKEN nếu cần. TTS_MODEL mặc định vieneu-v3-turbo. Đối chiếu [danh mục giọng](https://huggingface.co/pnnbao-ump/VieNeu-TTS-v3-Turbo) với phiên bản đã cài. Máy chủ không tự tải model. Chọn Tiếng Việt và gửi một câu mẫu để nghe thử.

Python 3.12. Trong thư mục này chạy pip install -r requirements.txt rồi python -m unittest -v. Đặt HGH_TOKEN là chuỗi bí mật ngẫu nhiên tối thiểu 24 ký tự. Chạy python -m uvicorn main:app --host 127.0.0.1 --port 8787 --ws-max-size 750000. Đặt proxy HTTPS/WSS giới hạn request 750 KB phía trước khi dùng từ điện thoại. Không mở trực tiếp cổng HTTP ra Internet.

POST /v1/cue hoặc WebSocket /v1/session, header Authorization Bearer theo chuẩn HTTP. Mỗi message là JSON chứa seq tăng dần, source (vi, en, ja, ko, zh), kind (text, jpeg, pcm), data (văn bản hoặc base64), voice và speed tùy chọn. PCM mono signed 16 bit LE 16 kHz tối đa 10 giây. Trả seq, text và tùy chọn wav base64 hoặc fallback system. Thử không cần model bằng {"seq":1,"source":"vi","data":"Xin chào"}.

HGH_BACKEND mặc định http://127.0.0.1:1234/v1/ tương thích OpenAI. Dịch văn bản và JPEG dùng Gemini, đặt GEMINI_API_KEY trên máy chủ. Cần endpoint audio/transcriptions cho ASR_MODEL và audio/speech trả WAV cho TTS_MODEL. Cấu hình HGH_VOICES bằng danh sách ID cách nhau bởi dấu phẩy. MODEL_TOKEN chỉ đặt trên máy chủ. Xác minh quyền dùng từng giọng trước khi bật. API trả cả câu, chưa stream audio theo chunk. Kiểm thử dùng backend mô phỏng.
