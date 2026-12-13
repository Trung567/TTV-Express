# BusApp Web Admin Panel (`admin-web`)

Trang quản trị & điều hành hệ thống xe khách **BusApp**, kết nối trực tiếp tới `backend/` (`http://localhost:5000/api/admin`) và cơ sở dữ liệu PostgreSQL **`busapp`**.

## Tài khoản Quản trị mặc định (`DIEU_HANH`)
- **Số điện thoại:** `0988000001` (hoặc Email: `admin@busapp.vn`)
- **Mật khẩu:** `123456`

*(Nếu bạn vừa chạy lại `backend/database/schema.sql`, tài khoản này đã được tích hợp sẵn. Hoặc chạy `node scripts/seedAdmin.js` trong thư mục `backend/` để tạo riêng mà không mất dữ liệu.)*

## Cách chạy
1. Khởi chạy Backend (port `5000`):
   ```bash
   cd backend
   node server.js
   ```
2. Khởi chạy Web Admin (port `5173`):
   ```bash
   cd admin-web
   npm install
   npm run dev
   ```
3. Mở trình duyệt tại: http://localhost:5173
