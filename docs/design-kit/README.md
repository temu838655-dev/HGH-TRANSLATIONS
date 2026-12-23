# Bộ Design Kit nhập vào Canva — HGH Translator (Pearl-Silver × Xanh Băng)

## 1. Ảnh nền gốc (kéo thẳng vào Canva)

![Ảnh nền Pearl-Silver anime & núi tuyết](./hghbackdrop.jpg)

- **File ảnh nền:** [hghbackdrop.jpg](./hghbackdrop.jpg) (456 KB, tỷ lệ dọc `9:16`, sạch — không chữ, không icon).
- **Cỡ khung Canva khuyến nghị:** `1080 × 1920 px` (*Mobile Video / Instagram Story*).
- **Cách đặt nền:** Kéo `hghbackdrop.jpg` phủ kín khung, khóa layer nền (*Lock*). Phủ thêm 1 lớp chữ nhật trắng mờ `#EDF4FC` độ trong suốt `20%` để thẻ kính nổi rõ hơn.

---

## 2. Bảng màu chuẩn (Copy mã HEX vào Canva)

| Thành phần | Mã HEX | Độ trong suốt | Ghi chú |
|---|---|---|---|
| Nền sáng chính | `#EDF4FC` | `100%` | Khớp màu sương mù giữa ảnh nền |
| Nền thẻ kính mờ (Card) | `#FFFFFF` → `#EBF4FD` | `78% – 86%` | Gradient chéo Top-Left → Bottom-Right |
| Viền thẻ kính (Border) | `#FFFFFF` / `#BFDBFE` | `85%` | Nét mảnh `2 px` trên canvas `1080×1920` |
| Thanh chuyển tab nền | `#E0EBF7` | `85%` | Kiểu rãnh chìm sáng |
| Nút chính / Tab đang chọn | `#60A5FA` → `#2F7CF6` → `#1D5ED6` | `100%` | Gradient Xanh Sapphire |
| Chữ tiêu đề chính | `#0F172A` | `100%` | Đen xám sâu, rất rõ trên kính trắng |
| Chữ mô tả phụ | `#475569` | `100%` | Xám xanh thanh lịch |
| Nhãn mục nhỏ (Micro label) | `#2563EB` | `100%` | In hoa, giãn chữ `+140` |
| Chữ trên nút xanh | `#FFFFFF` | `100%` | Độ tương phản cao |
| Nhãn `PRO` / điểm nhấn | `#FBBF24` → `#F59E0B` | `100%` | Chỉ dùng cho badge nhỏ |
| Nhãn `MỚI` | `#EF4444` | `100%` | Chỉ dùng cho badge nhỏ |

---

## 3. Font chữ tiếng Việt (có sẵn trong Canva)

- **Chính (đẹp, gọn, chuẩn dấu Việt):** **`Be Vietnam Pro`** hoặc **`Inter`**.
- **Tỷ lệ chữ trên khung `1080 × 1920`:**
  - Tên app (`HGH Translator`): `46 px` · Bold
  - Tagline (`Tiếng Việt trong từng màn chơi`): `26 px` · Regular
  - Nhãn mục (`ĐIỀU KHIỂN CHÍNH` / `CÔNG CỤ & CẤU HÌNH`): `20 px` · SemiBold · Letter spacing `140`
  - Tiêu đề thẻ (`PS5`, `Phụ đề trên TV`, ...): `30 px` · Bold
  - Mô tả phụ dưới thẻ: `22 px` · Regular

---

## 4. Công thức làm “thẻ kính mờ 3D” trong Canva

1. Chọn **Elements → Shapes → Rounded Rectangle** (bo góc khoảng `32–40 px`).
2. Tô màu **Gradient** `#FFFFFF` → `#EBF4FD`, chỉnh **Transparency** `82%`.
3. **Border style:** viền mảnh `2 px`, màu `#FFFFFF` (hoặc `#93C5FD` cho thẻ chính `PS5`).
4. **Shadow:** kiểu **Drop** (màu `#0F172A`, **Blur** `35`, **Distance** `12`, **Transparency** `14%`).
5. Nhấn **Duplicate** cho tất cả thẻ để đồng bộ khoảng cách (`Padding` lề ngoài `44 px`, khoảng cách giữa các thẻ `24 px`).

---

## 5. Nội dung chuẩn từng thẻ (đã bỏ Telegram / Facebook)

1. **Header:** Icon tay cầm + `HGH Translator` / `Tiếng Việt trong từng màn chơi` + 2 nút tròn (`Thông báo` / `Cài đặt`).
2. **Thanh chuyển chế độ (Segmented Pill):** `Chưa ghép nối` | **`Dịch`** *(xanh sapphire)* | `Thuyết minh` | `?`.
3. **Thẻ chính Console:**
   - Dòng trên: Icon PS5 + `PS5` / `Chưa ghép nối`
   - Nút nổi xanh sapphire bên dưới: **`Ghép và chơi PS4 / PS5`**
   - Dòng phụ gọn (tùy chọn): `Xbox One / Series X|S`
4. **2 thẻ ngang:**
   - `Phụ đề trên TV` — *Google TV · LG webOS · Samsung Tizen* (`PRO`)
   - `Dịch video trên web` — *Mở video, tự dịch & thuyết minh* (`MIỄN PHÍ`)
5. **Lưới 2×2:**
   - `Cách dịch` — *Dịch AI* (`AI`)
   - `Giọng đọc` — *Sherpa / VieNeu · 3 miền*
   - `Kho game` — *Mặc định* (`MỚI`)
   - `Ghép nối` — *Chưa ghép nối*

---

## 6. Công thức tạo hiệu ứng **động** ngay trong Canva

| Layer / Thành phần | Hiệu ứng Canva (**Animate**) | Tốc độ / Kiểu |
|---|---|---|
| Ảnh nền `hghbackdrop.jpg` | **Photo Zoom** (hoặc **Pan** nhẹ) | Chậm, mượt xuyên suốt `6–8s` |
| Lớp hạt sáng ngọc trai | Tìm trong Elements: *“glowing white particles”* hoặc *“snow bokeh overlay”* (nền trong suốt, `Transparency 35%`) | Tự chuyển động liên tục |
| Thẻ chính `PS5` & nút xanh | **Rise** (khi vào) → **Pulse** nhẹ (on loop) | Mềm mại, tinh tế |
| 2 thẻ ngang (`TV`, `Web Video`) | **Fade** + **Drift** nhẹ | Trễ nhịp `0.15s` so với thẻ chính |
| Lưới 2×2 | **Rise** theo thứ tự từng ô | Trễ `0.1s` mỗi ô |
| Sóng âm trong ô `Giọng đọc` | Tìm Elements → Graphics: *“blue audio waveform animated”* | Nhấp nháy theo giọng nói |

- **Xuất file:** Nhấn **Share → Download → MP4 Video (1080p)** nếu muốn clip động sắc nét, hoặc **GIF** để xem lặp liên tục.
