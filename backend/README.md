# Hướng dẫn chạy Backend (Node.js + PostgreSQL)

### 1. Chuẩn bị Cơ sở dữ liệu PostgreSQL
- Tạo database tên `busapp_db` trong PostgreSQL:
  ```sql
  CREATE DATABASE busapp_db;
  ```
- Chạy toàn bộ file `database/schema.sql` vào `busapp_db` để tạo đủ 16 bảng và nạp dữ liệu đầy đủ (12 tuyến đường, 10 xe Thường/VIP, >1.200 chuyến lịch sử & tương lai, ghế, voucher, đặt vé, vé QR, đánh giá, thông báo):
  ```bash
  psql -U postgres -d busapp_db -f database/schema.sql
  ```

### 2. Cấu hình môi trường (.env)
- Tạo file `.env` từ file `.env.example`:
  ```ini
  PORT=5000
  DATABASE_URL=postgresql://postgres:your_password@localhost:5432/busapp_db
  JWT_SECRET=super_secret_bus_jwt_key_2026
  SEAT_HOLD_DURATION_MINUTES=10
  ```

### 3. Cài đặt thư viện & Chạy Server
Mở terminal trong thư mục `backend`:
```bash
npm install
npm start
```
- Khi chạy trên Android Emulator: địa chỉ API là `http://10.0.2.2:5000/api/`
- Khi chạy trên thiết bị thật: địa chỉ API là `http://<IP_MÁY_TÍNH_TRONG_LAN>:5000/api/`

### 4. Tài khoản có sẵn trong `database/schema.sql` (Mật khẩu chung: `123456`)
- **Điều hành:** `0988000001` (`dieuhanh@busapp.vn`)
- **Tài xế:** `0988000002` (Trần Văn Lái), `0988000003` (Lê Văn Tài), `0988000004` (Nguyễn Quang Hùng), `0988000010` (Phạm Đức Mạnh)
- **Phụ xe:** `0988000008` (Đỗ Hoàng Long), `0988000009` (Nguyễn Văn Tuấn), `0988000011` (Bùi Minh Quân), `0988000012` (Hoàng Quốc Bảo)
- **Khách hàng:**
  - `0988000005` — Nguyễn Thiên Trung (**Hạng Vàng**, 14 chuyến)
  - `0988000006` — Nguyễn Thị Minh Anh (**Khách mới**, 0 chuyến — dùng test mã `KHACHMOI20`)
  - `0988000007` — Lê Hoàng Nam (**Hạng Bạc**, 7 chuyến)
  - `0988000015` — Trần Thị Thu Hà (**Hạng Kim Cương**, 28 chuyến)
