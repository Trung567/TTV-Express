-- ============================================================================
-- HỆ THỐNG QUẢN LÝ VÀ ĐẶT VÉ XE KHÁCH - BUS APP (POSTGRESQL)
-- Phiên bản đồng bộ hoàn chỉnh (Full Schema + Dữ liệu tinh gọn 09/12 - 12/12):
--   1. Đầy đủ 16 bảng, ràng buộc khóa ngoại, CHECK constraint và index tối ưu
--   2. Tài khoản mẫu: 1 Tài xế, 1 Phụ xe, 1 Khách hàng (mật khẩu: 123456)
--   3. Đội xe: Xe Thường (40 chỗ: A01..A20, B01..B20) & Xe VIP (30 chỗ: A01..A15, B01..B15)
--   4. 12 tuyến đường liên tỉnh (6 cặp 2 chiều) + đầy đủ điểm đón/trả dọc tuyến
--   5. Chuyến xe từ 09/12/2026 đến 12/12/2026: mỗi tuyến 1 ca Thường (08:00) & 1 ca VIP (14:00)
--   6. Voucher (Hạng thành viên, Khách mới, Điều kiện đơn) + Ngày lễ cao điểm
--   7. Đặt vé, Đổi ghế (1 lần/ghế), Vé điện tử QR (offline Bitmap), Thanh toán VietQR
--   8. Trạng thái soát vé 3 bước (Chưa soát / Đã soát / Đã đến) + thời gian lên/xuống xe
--   9. Vé của tôi 4 mục (Đã đặt / Đang đi / Đã đi / Đã hủy), Đánh giá, Thông báo, Tìm kiếm gần đây
-- ============================================================================

-- Xóa toàn bộ bảng cũ theo thứ tự phụ thuộc để nạp sạch từ đầu
DROP TABLE IF EXISTS chat_messages CASCADE;
DROP TABLE IF EXISTS chat_conversations CASCADE;
DROP TABLE IF EXISTS recent_searches CASCADE;
DROP TABLE IF EXISTS notifications CASCADE;
DROP TABLE IF EXISTS trip_reviews CASCADE;
DROP TABLE IF EXISTS payments CASCADE;
DROP TABLE IF EXISTS tickets CASCADE;
DROP TABLE IF EXISTS booking_seats CASCADE;
DROP TABLE IF EXISTS user_vouchers CASCADE;
DROP TABLE IF EXISTS bookings CASCADE;
DROP TABLE IF EXISTS vouchers CASCADE;
DROP TABLE IF EXISTS peak_holidays CASCADE;
DROP TABLE IF EXISTS trip_seats CASCADE;
DROP TABLE IF EXISTS trips CASCADE;
DROP TABLE IF EXISTS route_stops CASCADE;
DROP TABLE IF EXISTS routes CASCADE;
DROP TABLE IF EXISTS buses CASCADE;
DROP TABLE IF EXISTS users CASCADE;

-- ============================================================================
-- PHẦN 1: ĐỊNH NGHĨA CẤU TRÚC CƠ SỞ DỮ LIỆU (16 BẢNG ĐẦY ĐỦ)
-- ============================================================================

-- 1. Người dùng (Khách hàng, Tài xế, Phụ xe, Điều hành)
CREATE TABLE users (
    id SERIAL PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    phone VARCHAR(20) UNIQUE NOT NULL,
    email VARCHAR(120) UNIQUE NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL CHECK (role IN ('KHACH_HANG', 'DIEU_HANH', 'TAI_XE', 'PHU_XE')),
    driver_license VARCHAR(50),
    membership_tier VARCHAR(20) DEFAULT 'CHUA_XEP_HANG' CHECK (
        membership_tier IN ('CHUA_XEP_HANG', 'BAC', 'VANG', 'KIM_CUONG')
    ),
    qualifying_trips_6m INT DEFAULT 0,
    total_hours_driven NUMERIC(10, 2) DEFAULT 0.00,
    total_trips_completed INT DEFAULT 0,
    total_trips_assisted INT DEFAULT 0,
    on_time_rate NUMERIC(5, 2) DEFAULT 100.00,
    is_active BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 2. Đội xe (Hạng Thường 40 chỗ & Hạng VIP 30 giường nằm)
CREATE TABLE buses (
    id SERIAL PRIMARY KEY,
    plate_number VARCHAR(30) UNIQUE NOT NULL,
    bus_class VARCHAR(20) NOT NULL CHECK (bus_class IN ('THUONG', 'VIP')),
    seat_capacity INT NOT NULL CHECK (seat_capacity IN (30, 40)),
    seat_floors INT NOT NULL DEFAULT 2 CHECK (seat_floors IN (1, 2)),
    model_name VARCHAR(120) NOT NULL,
    status VARCHAR(20) DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'MAINTENANCE', 'INACTIVE')),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 3. Tuyến đường liên tỉnh
CREATE TABLE routes (
    id SERIAL PRIMARY KEY,
    code VARCHAR(30) UNIQUE NOT NULL,
    name VARCHAR(150) NOT NULL,
    origin_province VARCHAR(80) NOT NULL,
    destination_province VARCHAR(80) NOT NULL,
    origin VARCHAR(150) NOT NULL,
    destination VARCHAR(150) NOT NULL,
    direction VARCHAR(20) NOT NULL CHECK (direction IN ('OUTBOUND', 'INBOUND')),
    distance_km INT NOT NULL,
    estimated_duration_minutes INT NOT NULL,
    base_price_thuong NUMERIC(12, 2) NOT NULL,
    base_price_vip NUMERIC(12, 2) NOT NULL,
    is_active BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 4. Điểm đón / Điểm trả dọc tuyến
CREATE TABLE route_stops (
    id SERIAL PRIMARY KEY,
    route_id INT NOT NULL REFERENCES routes(id) ON DELETE CASCADE,
    stop_name VARCHAR(150) NOT NULL,
    address VARCHAR(255) NOT NULL,
    stop_order INT NOT NULL,
    estimated_offset_minutes INT NOT NULL DEFAULT 0,
    pickup_allowed BOOLEAN DEFAULT TRUE,
    dropoff_allowed BOOLEAN DEFAULT TRUE,
    UNIQUE (route_id, stop_order)
);

-- 5. Chuyến xe (gán Tuyến + Xe + Tài xế + Phụ xe)
CREATE TABLE trips (
    id SERIAL PRIMARY KEY,
    trip_code VARCHAR(40) UNIQUE NOT NULL,
    route_id INT NOT NULL REFERENCES routes(id) ON DELETE CASCADE,
    bus_id INT NOT NULL REFERENCES buses(id),
    driver_id INT REFERENCES users(id),
    assistant_id INT REFERENCES users(id),
    bus_class VARCHAR(20) NOT NULL CHECK (bus_class IN ('THUONG', 'VIP')),
    departure_time TIMESTAMP NOT NULL,
    arrival_time TIMESTAMP NOT NULL,
    actual_departure_time TIMESTAMP,
    actual_arrival_time TIMESTAMP,
    price NUMERIC(12, 2) NOT NULL,
    status VARCHAR(30) DEFAULT 'DA_NHAN' CHECK (status IN (
        'CHO_NHAN',    -- Chờ nhân sự xác nhận ca
        'DA_NHAN',     -- Tài xế/Phụ xe đã nhận chuyến
        'DANG_CHAY',   -- Xe đang di chuyển
        'HOAN_THANH',  -- Đã hoàn thành chuyến
        'HUY'          -- Chuyến bị hủy
    )),
    cancellation_reason TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 6. Sơ đồ ghế theo chuyến (Thường 40 chỗ: A01..A20, B01..B20 | VIP 30 chỗ: A01..A15, B01..B15)
CREATE TABLE trip_seats (
    id SERIAL PRIMARY KEY,
    trip_id INT NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
    seat_code VARCHAR(10) NOT NULL,
    seat_floor INT NOT NULL CHECK (seat_floor IN (1, 2)),
    seat_number INT NOT NULL CHECK (seat_number BETWEEN 1 AND 40),
    status VARCHAR(20) DEFAULT 'TRONG' CHECK (status IN ('TRONG', 'DANG_GIU', 'DA_DAT')),
    held_by_user_id INT REFERENCES users(id),
    hold_expires_at TIMESTAMP,
    UNIQUE (trip_id, seat_code),
    UNIQUE (trip_id, seat_number)
);

-- 7. Ngày lễ cao điểm (áp dụng điều kiện loại trừ voucher hạng thành viên)
CREATE TABLE peak_holidays (
    id SERIAL PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    note TEXT
);

-- 8. Kho Voucher / Mã giảm giá
CREATE TABLE vouchers (
    id SERIAL PRIMARY KEY,
    code VARCHAR(30) UNIQUE NOT NULL,
    title VARCHAR(120) NOT NULL,
    description TEXT NOT NULL,
    category VARCHAR(30) NOT NULL CHECK (
        category IN ('MEMBERSHIP', 'NEW_CUSTOMER', 'ORDER_CONDITION')
    ),
    required_tier VARCHAR(20) CHECK (
        required_tier IS NULL OR required_tier IN ('CHUA_XEP_HANG', 'BAC', 'VANG', 'KIM_CUONG')
    ),
    discount_type VARCHAR(20) NOT NULL CHECK (discount_type IN ('FIXED_AMOUNT', 'PERCENTAGE')),
    discount_value NUMERIC(12, 2) NOT NULL,
    max_discount NUMERIC(12, 2),
    min_order_amount NUMERIC(12, 2) DEFAULT 0,
    min_seat_count INT DEFAULT 1,
    valid_from DATE NOT NULL,
    valid_to DATE NOT NULL,
    exclude_peak_holidays BOOLEAN DEFAULT FALSE,
    max_usage INT DEFAULT 1000,
    used_count INT DEFAULT 0,
    is_active BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 9. Đơn đặt vé (Bookings)
CREATE TABLE bookings (
    id SERIAL PRIMARY KEY,
    booking_code VARCHAR(30) UNIQUE NOT NULL,
    user_id INT NOT NULL REFERENCES users(id),
    trip_id INT NOT NULL REFERENCES trips(id),
    pickup_stop_id INT REFERENCES route_stops(id),
    dropoff_stop_id INT REFERENCES route_stops(id),
    passenger_name VARCHAR(100) NOT NULL,
    passenger_phone VARCHAR(20) NOT NULL,
    passenger_email VARCHAR(120),
    passenger_note TEXT,
    original_amount NUMERIC(12, 2) NOT NULL,
    voucher_id INT REFERENCES vouchers(id),
    voucher_code VARCHAR(30),
    discount_amount NUMERIC(12, 2) DEFAULT 0,
    total_amount NUMERIC(12, 2) NOT NULL,
    channel VARCHAR(20) DEFAULT 'ONLINE' CHECK (channel IN ('ONLINE', 'TONG_DAI', 'DOC_DUONG')),
    status VARCHAR(30) DEFAULT 'PENDING_PAYMENT' CHECK (status IN (
        'PENDING_PAYMENT',
        'CONFIRMED',
        'CANCELLED',
        'REFUNDED'
    )),
    seat_exchange_count INT DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 10. Voucher cấp riêng / theo dõi lịch sử sử dụng của từng khách hàng
CREATE TABLE user_vouchers (
    id SERIAL PRIMARY KEY,
    user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    voucher_id INT NOT NULL REFERENCES vouchers(id) ON DELETE CASCADE,
    is_used BOOLEAN DEFAULT FALSE,
    used_at TIMESTAMP,
    booking_id INT REFERENCES bookings(id) ON DELETE SET NULL,
    assigned_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (user_id, voucher_id)
);

-- 11. Chi tiết ghế thuộc đơn đặt vé
CREATE TABLE booking_seats (
    id SERIAL PRIMARY KEY,
    booking_id INT NOT NULL REFERENCES bookings(id) ON DELETE CASCADE,
    seat_code VARCHAR(10) NOT NULL,
    seat_number INT NOT NULL,
    UNIQUE (booking_id, seat_code)
);

-- 12. Vé điện tử QR & trạng thái hành khách (Chưa soát / Đã soát / Đã đến / Đã hủy)
CREATE TABLE tickets (
    id SERIAL PRIMARY KEY,
    ticket_code VARCHAR(50) UNIQUE NOT NULL,
    booking_id INT NOT NULL REFERENCES bookings(id) ON DELETE CASCADE,
    passenger_name VARCHAR(100) NOT NULL,
    passenger_phone VARCHAR(20) NOT NULL,
    seat_code VARCHAR(10) NOT NULL,
    seat_number INT NOT NULL,
    qr_code_data VARCHAR(255) NOT NULL,
    is_picked_up BOOLEAN DEFAULT FALSE,
    picked_up_at TIMESTAMP,
    picked_up_by_user_id INT REFERENCES users(id),
    is_dropped_off BOOLEAN DEFAULT FALSE,
    dropped_off_at TIMESTAMP,
    dropped_off_by_user_id INT REFERENCES users(id),
    is_seat_exchanged BOOLEAN DEFAULT FALSE,
    status VARCHAR(20) DEFAULT 'SAP_DI' CHECK (status IN ('SAP_DI', 'DA_DI', 'DA_HUY')),
    refund_amount NUMERIC(12, 2) DEFAULT 0,
    cancelled_at TIMESTAMP,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 13. Giao dịch thanh toán (VietQR / Sandbox / Tiền mặt)
CREATE TABLE payments (
    id SERIAL PRIMARY KEY,
    booking_id INT NOT NULL REFERENCES bookings(id) ON DELETE CASCADE,
    amount NUMERIC(12, 2) NOT NULL,
    payment_method VARCHAR(50) DEFAULT 'VIETQR_ONLINE' CHECK (
        payment_method IN ('VIETQR_ONLINE', 'SANDBOX_ONLINE', 'CASH_ON_BOARD')
    ),
    transaction_id VARCHAR(100) UNIQUE,
    vietqr_payload TEXT,
    status VARCHAR(30) DEFAULT 'PENDING' CHECK (
        status IN ('PENDING', 'SUCCESS', 'FAILED', 'REFUNDED')
    ),
    paid_at TIMESTAMP,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 14. Đánh giá Tài xế & Phụ xe từ hành khách
CREATE TABLE trip_reviews (
    id SERIAL PRIMARY KEY,
    trip_id INT NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
    ticket_id INT REFERENCES tickets(id) ON DELETE SET NULL,
    customer_id INT NOT NULL REFERENCES users(id),
    staff_id INT NOT NULL REFERENCES users(id),
    staff_role VARCHAR(20) NOT NULL CHECK (staff_role IN ('TAI_XE', 'PHU_XE')),
    rating INT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 15. Thông báo trong ứng dụng
CREATE TABLE notifications (
    id SERIAL PRIMARY KEY,
    user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    category_tag VARCHAR(80) NOT NULL,
    title VARCHAR(200) NOT NULL,
    message TEXT NOT NULL,
    is_unread BOOLEAN DEFAULT TRUE,
    action_type VARCHAR(30) DEFAULT 'NONE' CHECK (
        action_type IN ('NONE', 'OPEN_SCHEDULE', 'OPEN_SHIFT_DETAIL', 'OPEN_TICKETS', 'OPEN_MEMBERSHIP')
    ),
    reference_id VARCHAR(60),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 16. Lịch sử tìm kiếm gần đây của khách hàng
CREATE TABLE recent_searches (
    id SERIAL PRIMARY KEY,
    user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    origin_province VARCHAR(80) NOT NULL,
    destination_province VARCHAR(80) NOT NULL,
    bus_class VARCHAR(20) NOT NULL CHECK (bus_class IN ('THUONG', 'VIP')),
    departure_date DATE NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 17. Hội thoại Chat hỗ trợ (2 chế độ riêng biệt: ADMIN và AI_BOT)
CREATE TABLE chat_conversations (
    id SERIAL PRIMARY KEY,
    customer_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    mode VARCHAR(20) NOT NULL CHECK (mode IN ('ADMIN', 'AI_BOT')),
    last_message TEXT,
    last_message_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    unread_for_admin INT DEFAULT 0,
    unread_for_customer INT DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (customer_id, mode)
);

-- 18. Chi tiết tin nhắn trong hội thoại
CREATE TABLE chat_messages (
    id SERIAL PRIMARY KEY,
    conversation_id INT NOT NULL REFERENCES chat_conversations(id) ON DELETE CASCADE,
    sender_type VARCHAR(20) NOT NULL CHECK (sender_type IN ('CUSTOMER', 'ADMIN', 'AI_BOT')),
    sender_id INT REFERENCES users(id) ON DELETE SET NULL,
    content TEXT NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- ============================================================================
-- INDEX TỐI ƯU TRUY VẤN
-- ============================================================================
CREATE INDEX idx_trips_route_departure ON trips(route_id, departure_time);
CREATE INDEX idx_trips_driver_departure ON trips(driver_id, departure_time);
CREATE INDEX idx_trips_assistant_departure ON trips(assistant_id, departure_time);
CREATE INDEX idx_trips_status ON trips(status);
CREATE INDEX idx_trip_seats_trip_status ON trip_seats(trip_id, status);
CREATE INDEX idx_bookings_user ON bookings(user_id, created_at DESC);
CREATE INDEX idx_bookings_trip ON bookings(trip_id);
CREATE INDEX idx_tickets_booking ON tickets(booking_id);
CREATE INDEX idx_tickets_phone ON tickets(passenger_phone);
CREATE INDEX idx_tickets_status ON tickets(status);
CREATE INDEX idx_trip_reviews_staff ON trip_reviews(staff_id, created_at DESC);
CREATE INDEX idx_notifications_user_unread ON notifications(user_id, is_unread, created_at DESC);
CREATE INDEX idx_chat_conv_mode_time ON chat_conversations(mode, last_message_at DESC);
CREATE INDEX idx_chat_messages_conv ON chat_messages(conversation_id, created_at ASC);

-- ============================================================================
-- PHẦN 2: DỮ LIỆU KHỞI TẠO TINH GỌN & ĐỒNG BỘ
--   • 1 Tài xế    : 0988000002 / taixe@busapp.vn     (Mật khẩu: 123456)
--   • 1 Phụ xe    : 0988000008 / phuxe@busapp.vn     (Mật khẩu: 123456)
--   • 1 Khách     : 0988000005 / khachhang@busapp.vn (Mật khẩu: 123456)
--   • 1 Điều hành : 0988000001 / admin@busapp.vn     (Mật khẩu: 123456)
-- ============================================================================

-- 1. Tài khoản (Đúng 1 Tài xế, 1 Phụ xe, 1 Khách hàng - bcrypt hash hợp lệ cho "123456")
INSERT INTO users (
    name, phone, email, password_hash, role, driver_license,
    membership_tier, qualifying_trips_6m, total_hours_driven,
    total_trips_completed, total_trips_assisted, on_time_rate
) VALUES
-- id = 1: Tài xế
('Trần Văn Lái',       '0988000002', 'taixe@busapp.vn',     '$2a$10$zS/j4VjxaApfNVrmuKztnuQK4eYu.tsTCGF9FPWlPdmgxhWm6ksOS', 'TAI_XE',     'E-998877', 'CHUA_XEP_HANG',  0, 512.50, 328,   0, 98.50),
-- id = 2: Phụ xe
('Đỗ Hoàng Long',      '0988000008', 'phuxe@busapp.vn',     '$2a$10$zS/j4VjxaApfNVrmuKztnuQK4eYu.tsTCGF9FPWlPdmgxhWm6ksOS', 'PHU_XE',     NULL,       'CHUA_XEP_HANG',  0,   0.00,   0, 312, 99.00),
-- id = 3: Khách hàng (Hạng Vàng)
('Nguyễn Thiên Trung', '0988000005', 'khachhang@busapp.vn', '$2a$10$zS/j4VjxaApfNVrmuKztnuQK4eYu.tsTCGF9FPWlPdmgxhWm6ksOS', 'KHACH_HANG', NULL,       'VANG',          14,   0.00,   0,   0, 100.00),
-- id = 4: Quản trị / Điều hành (Admin Web Panel)
('Nguyễn Quản Trị',    '0988000001', 'admin@busapp.vn',     '$2a$10$zS/j4VjxaApfNVrmuKztnuQK4eYu.tsTCGF9FPWlPdmgxhWm6ksOS', 'DIEU_HANH',  NULL,       'CHUA_XEP_HANG',  0,   0.00,   0,   0, 100.00);

-- 2. Đội xe (1 xe Thường 40 chỗ + 1 xe VIP 30 giường nằm)
INSERT INTO buses (plate_number, bus_class, seat_capacity, seat_floors, model_name, status) VALUES
('18B-112.23', 'THUONG', 40, 2, 'Thaco Bluesky 40 chỗ tiêu chuẩn',   'ACTIVE'),
('29B-123.45', 'VIP',    30, 2, 'Thaco Mobihome 30 Giường nằm VIP',  'ACTIVE');

-- 3. 12 tuyến đường liên tỉnh (6 cặp tuyến 2 chiều)
INSERT INTO routes (
    code, name, origin_province, destination_province, origin, destination,
    direction, distance_km, estimated_duration_minutes, base_price_thuong, base_price_vip
) VALUES
-- Cặp 1: Nam Định <-> Hà Nội (id = 1, 2)
('ND-HN', 'Nam Định → Hà Nội',   'Nam Định',   'Hà Nội',     'Bến xe Nam Định',           'Bến xe Giáp Bát (Hà Nội)',  'OUTBOUND',  92,  90, 110000, 150000),
('HN-ND', 'Hà Nội → Nam Định',   'Hà Nội',     'Nam Định',   'Bến xe Giáp Bát (Hà Nội)',  'Bến xe Nam Định',           'INBOUND',   92,  90, 110000, 150000),

-- Cặp 2: Hà Nội <-> Hải Phòng (id = 3, 4)
('HN-HP', 'Hà Nội → Hải Phòng',  'Hà Nội',     'Hải Phòng',  'Bến xe Gia Lâm (Hà Nội)',   'Bến xe Thượng Lý (HP)',     'OUTBOUND', 105, 105, 130000, 180000),
('HP-HN', 'Hải Phòng → Hà Nội',  'Hải Phòng',  'Hà Nội',     'Bến xe Thượng Lý (HP)',     'Bến xe Gia Lâm (Hà Nội)',   'INBOUND',  105, 105, 130000, 180000),

-- Cặp 3: Hà Nội <-> Ninh Bình (id = 5, 6)
('HN-NB', 'Hà Nội → Ninh Bình',  'Hà Nội',     'Ninh Bình',  'Bến xe Giáp Bát (Hà Nội)',  'Bến xe Ninh Bình',          'OUTBOUND',  96,  95, 115000, 160000),
('NB-HN', 'Ninh Bình → Hà Nội',  'Ninh Bình',  'Hà Nội',     'Bến xe Ninh Bình',          'Bến xe Giáp Bát (Hà Nội)',  'INBOUND',   96,  95, 115000, 160000),

-- Cặp 4: Hà Nội <-> Thái Bình (id = 7, 8)
('HN-TB', 'Hà Nội → Thái Bình',  'Hà Nội',     'Thái Bình',  'Bến xe Nước Ngầm (HN)',     'Bến xe Thái Bình',          'OUTBOUND', 110, 120, 120000, 170000),
('TB-HN', 'Thái Bình → Hà Nội',  'Thái Bình',  'Hà Nội',     'Bến xe Thái Bình',          'Bến xe Nước Ngầm (HN)',     'INBOUND',  110, 120, 120000, 170000),

-- Cặp 5: Hà Nội <-> Quảng Ninh (id = 9, 10)
('HN-QN', 'Hà Nội → Quảng Ninh', 'Hà Nội',     'Quảng Ninh', 'Bến xe Mỹ Đình (Hà Nội)',   'Bến xe Bãi Cháy (Hạ Long)', 'OUTBOUND', 158, 165, 190000, 260000),
('QN-HN', 'Quảng Ninh → Hà Nội', 'Quảng Ninh', 'Hà Nội',     'Bến xe Bãi Cháy (Hạ Long)', 'Bến xe Mỹ Đình (Hà Nội)',   'INBOUND',  158, 165, 190000, 260000),

-- Cặp 6: Hà Nội <-> Thanh Hóa (id = 11, 12)
('HN-TH', 'Hà Nội → Thanh Hóa',  'Hà Nội',     'Thanh Hóa',  'Bến xe Nước Ngầm (HN)',     'Bến xe phía Bắc Thanh Hóa', 'OUTBOUND', 160, 180, 170000, 240000),
('TH-HN', 'Thanh Hóa → Hà Nội',  'Thanh Hóa',  'Hà Nội',     'Bến xe phía Bắc Thanh Hóa', 'Bến xe Nước Ngầm (HN)',     'INBOUND',  160, 180, 170000, 240000);

-- 4. Điểm đón / Điểm trả chi tiết cho toàn bộ 12 tuyến
INSERT INTO route_stops (route_id, stop_name, address, stop_order, estimated_offset_minutes, pickup_allowed, dropoff_allowed) VALUES
-- Tuyến 1: Nam Định -> Hà Nội
(1, 'Bến xe Nam Định',          'Xã Lộc An, TP. Nam Định',                    1,  0, TRUE,  FALSE),
(1, 'Ngã tư Đệ Tứ',             'Đường Trần Hưng Đạo, TP. Nam Định',          2, 15, TRUE,  FALSE),
(1, 'Trạm thu phí Cao Bồ',      'Huyện Ý Yên, Tỉnh Nam Định',                 3, 30, TRUE,  FALSE),
(1, 'Nút giao Liêm Tuyền',      'TP. Phủ Lý, Tỉnh Hà Nam',                    4, 45, TRUE,  TRUE),
(1, 'Bến xe Nước Ngầm',         'Số 1 Ngọc Hồi, Hoàng Mai, Hà Nội',           5, 75, FALSE, TRUE),
(1, 'Bến xe Giáp Bát',          'Km6 Giải Phóng, Hoàng Mai, Hà Nội',          6, 90, FALSE, TRUE),

-- Tuyến 2: Hà Nội -> Nam Định
(2, 'Bến xe Giáp Bát',          'Km6 Giải Phóng, Hoàng Mai, Hà Nội',          1,  0, TRUE,  FALSE),
(2, 'Bến xe Nước Ngầm',         'Số 1 Ngọc Hồi, Hoàng Mai, Hà Nội',           2, 15, TRUE,  FALSE),
(2, 'Nút giao Vực Vòng',        'TX. Duy Tiên, Tỉnh Hà Nam',                  3, 40, TRUE,  TRUE),
(2, 'Nút giao Liêm Tuyền',      'TP. Phủ Lý, Tỉnh Hà Nam',                    4, 55, TRUE,  TRUE),
(2, 'Ngã tư Đệ Tứ',             'Đường Trần Hưng Đạo, TP. Nam Định',          5, 75, FALSE, TRUE),
(2, 'Bến xe Nam Định',          'Xã Lộc An, TP. Nam Định',                    6, 90, FALSE, TRUE),

-- Tuyến 3: Hà Nội -> Hải Phòng
(3, 'Bến xe Gia Lâm',           'Số 9 Ngô Gia Khảm, Long Biên, Hà Nội',       1,  0, TRUE,  FALSE),
(3, 'Trạm dừng Cổ Linh',        'Đường Cổ Linh, Long Biên, Hà Nội',           2, 15, TRUE,  FALSE),
(3, 'Trạm dừng nghỉ V52',       'Cao tốc Hà Nội - Hải Phòng, Hải Dương',      3, 55, TRUE,  TRUE),
(3, 'Nút giao Quán Toan',       'Hồng Bàng, TP. Hải Phòng',                   4, 90, FALSE, TRUE),
(3, 'Bến xe Thượng Lý',         'Số 52 Đường Hà Nội, Hồng Bàng, Hải Phòng',   5,105, FALSE, TRUE),

-- Tuyến 4: Hải Phòng -> Hà Nội
(4, 'Bến xe Thượng Lý',         'Số 52 Đường Hà Nội, Hồng Bàng, Hải Phòng',   1,  0, TRUE,  FALSE),
(4, 'Nút giao Quán Toan',       'Hồng Bàng, TP. Hải Phòng',                   2, 15, TRUE,  FALSE),
(4, 'Trạm dừng nghỉ V52',       'Cao tốc Hà Nội - Hải Phòng, Hải Dương',      3, 50, TRUE,  TRUE),
(4, 'Trạm dừng Cổ Linh',        'Đường Cổ Linh, Long Biên, Hà Nội',           4, 90, FALSE, TRUE),
(4, 'Bến xe Gia Lâm',           'Số 9 Ngô Gia Khảm, Long Biên, Hà Nội',       5,105, FALSE, TRUE),

-- Tuyến 5: Hà Nội -> Ninh Bình
(5, 'Bến xe Giáp Bát',          'Km6 Giải Phóng, Hoàng Mai, Hà Nội',          1,  0, TRUE,  FALSE),
(5, 'Bến xe Nước Ngầm',         'Số 1 Ngọc Hồi, Hoàng Mai, Hà Nội',           2, 15, TRUE,  FALSE),
(5, 'Nút giao Liêm Tuyền',      'TP. Phủ Lý, Tỉnh Hà Nam',                    3, 55, TRUE,  TRUE),
(5, 'Cầu Gián Khẩu',            'Gia Viễn, Tỉnh Ninh Bình',                   4, 80, FALSE, TRUE),
(5, 'Bến xe Ninh Bình',         'Đường Lê Đại Hành, TP. Ninh Bình',           5, 95, FALSE, TRUE),

-- Tuyến 6: Ninh Bình -> Hà Nội
(6, 'Bến xe Ninh Bình',         'Đường Lê Đại Hành, TP. Ninh Bình',           1,  0, TRUE,  FALSE),
(6, 'Cầu Gián Khẩu',            'Gia Viễn, Tỉnh Ninh Bình',                   2, 15, TRUE,  FALSE),
(6, 'Nút giao Liêm Tuyền',      'TP. Phủ Lý, Tỉnh Hà Nam',                    3, 45, TRUE,  TRUE),
(6, 'Bến xe Nước Ngầm',         'Số 1 Ngọc Hồi, Hoàng Mai, Hà Nội',           4, 80, FALSE, TRUE),
(6, 'Bến xe Giáp Bát',          'Km6 Giải Phóng, Hoàng Mai, Hà Nội',          5, 95, FALSE, TRUE),

-- Tuyến 7: Hà Nội -> Thái Bình
(7, 'Bến xe Nước Ngầm',         'Số 1 Ngọc Hồi, Hoàng Mai, Hà Nội',           1,  0, TRUE,  FALSE),
(7, 'Nút giao Vực Vòng',        'TX. Duy Tiên, Tỉnh Hà Nam',                  2, 40, TRUE,  FALSE),
(7, 'Cầu Thái Hà',              'Hưng Hà, Tỉnh Thái Bình',                    3, 85, TRUE,  TRUE),
(7, 'Ngã tư Gia Lễ',            'Đông Hưng, Tỉnh Thái Bình',                  4,105, FALSE, TRUE),
(7, 'Bến xe Thái Bình',         'Phường Phú Khánh, TP. Thái Bình',            5,120, FALSE, TRUE),

-- Tuyến 8: Thái Bình -> Hà Nội
(8, 'Bến xe Thái Bình',         'Phường Phú Khánh, TP. Thái Bình',            1,  0, TRUE,  FALSE),
(8, 'Ngã tư Gia Lễ',            'Đông Hưng, Tỉnh Thái Bình',                  2, 15, TRUE,  FALSE),
(8, 'Cầu Thái Hà',              'Hưng Hà, Tỉnh Thái Bình',                    3, 35, TRUE,  TRUE),
(8, 'Nút giao Vực Vòng',        'TX. Duy Tiên, Tỉnh Hà Nam',                  4, 80, FALSE, TRUE),
(8, 'Bến xe Nước Ngầm',         'Số 1 Ngọc Hồi, Hoàng Mai, Hà Nội',           5,120, FALSE, TRUE),

-- Tuyến 9: Hà Nội -> Quảng Ninh
(9, 'Bến xe Mỹ Đình',           'Số 20 Phạm Hùng, Nam Từ Liêm, Hà Nội',       1,  0, TRUE,  FALSE),
(9, 'Nút giao Cổ Linh',         'Long Biên, Hà Nội',                          2, 25, TRUE,  FALSE),
(9, 'Trạm dừng nghỉ V52',       'Cao tốc Hà Nội - Hải Phòng, Hải Dương',      3, 75, TRUE,  TRUE),
(9, 'Cầu Bạch Đằng',            'TX. Quảng Yên, Tỉnh Quảng Ninh',             4,135, FALSE, TRUE),
(9, 'Bến xe Bãi Cháy',          'Phường Giếng Đáy, TP. Hạ Long, Quảng Ninh',  5,165, FALSE, TRUE),

-- Tuyến 10: Quảng Ninh -> Hà Nội
(10,'Bến xe Bãi Cháy',          'Phường Giếng Đáy, TP. Hạ Long, Quảng Ninh',  1,  0, TRUE,  FALSE),
(10,'Cầu Bạch Đằng',            'TX. Quảng Yên, Tỉnh Quảng Ninh',             2, 30, TRUE,  FALSE),
(10,'Trạm dừng nghỉ V52',       'Cao tốc Hà Nội - Hải Phòng, Hải Dương',      3, 90, TRUE,  TRUE),
(10,'Nút giao Cổ Linh',         'Long Biên, Hà Nội',                          4,140, FALSE, TRUE),
(10,'Bến xe Mỹ Đình',           'Số 20 Phạm Hùng, Nam Từ Liêm, Hà Nội',       5,165, FALSE, TRUE),

-- Tuyến 11: Hà Nội -> Thanh Hóa
(11,'Bến xe Nước Ngầm',         'Số 1 Ngọc Hồi, Hoàng Mai, Hà Nội',           1,  0, TRUE,  FALSE),
(11,'Nút giao Liêm Tuyền',      'TP. Phủ Lý, Tỉnh Hà Nam',                    2, 50, TRUE,  FALSE),
(11,'Trạm dừng nghỉ Ninh Bình', 'Cao tốc Cầu Giẽ - Ninh Bình',                3, 95, TRUE,  TRUE),
(11,'TX. Bỉm Sơn',              'Quốc lộ 1A, TX. Bỉm Sơn, Thanh Hóa',         4,140, FALSE, TRUE),
(11,'Bến xe phía Bắc Thanh Hóa','Phường Đông Thọ, TP. Thanh Hóa',             5,180, FALSE, TRUE),

-- Tuyến 12: Thanh Hóa -> Hà Nội
(12,'Bến xe phía Bắc Thanh Hóa','Phường Đông Thọ, TP. Thanh Hóa',             1,  0, TRUE,  FALSE),
(12,'TX. Bỉm Sơn',              'Quốc lộ 1A, TX. Bỉm Sơn, Thanh Hóa',         2, 40, TRUE,  FALSE),
(12,'Trạm dừng nghỉ Ninh Bình', 'Cao tốc Cầu Giẽ - Ninh Bình',                3, 85, TRUE,  TRUE),
(12,'Nút giao Liêm Tuyền',      'TP. Phủ Lý, Tỉnh Hà Nam',                    4,130, FALSE, TRUE),
(12,'Bến xe Nước Ngầm',         'Số 1 Ngọc Hồi, Hoàng Mai, Hà Nội',           5,180, FALSE, TRUE);

-- 5. Ngày lễ cao điểm
INSERT INTO peak_holidays (name, start_date, end_date, note) VALUES
('Tết Dương Lịch',    DATE '2026-12-31', DATE '2027-01-03', 'Cao điểm nghỉ Tết Dương Lịch'),
('Tết Nguyên Đán',    DATE '2027-02-01', DATE '2027-02-15', 'Cao điểm Tết Nguyên Đán'),
('Giỗ Tổ Hùng Vương', DATE '2027-04-15', DATE '2027-04-18', 'Cao điểm nghỉ lễ 10/3 âm lịch'),
('Lễ 30/4 - 01/5',    DATE '2027-04-29', DATE '2027-05-03', 'Cao điểm nghỉ lễ 30/4 - 1/5'),
('Quốc Khánh 02/9',   DATE '2027-09-01', DATE '2027-09-04', 'Cao điểm nghỉ lễ 2/9');

-- 6. Kho Voucher đầy đủ 3 nhóm (Hạng thành viên, Khách mới, Điều kiện đơn hàng)
INSERT INTO vouchers (
    code, title, description, category, required_tier,
    discount_type, discount_value, max_discount,
    min_order_amount, min_seat_count, valid_from, valid_to, exclude_peak_holidays
) VALUES
-- Nhóm 1: Voucher theo Hạng thành viên
('BAC15K',       'Giảm 15.000đ',           'Ưu đãi định kỳ tháng dành cho thành viên Hạng Bạc',                       'MEMBERSHIP',      'BAC',       'FIXED_AMOUNT', 15000, NULL,  0,      1, LEAST(CURRENT_DATE - 5, DATE '2026-12-01'), GREATEST(CURRENT_DATE + 60, DATE '2027-03-31'), TRUE),
('VANG20K1',     'Giảm 20.000đ',           'Ưu đãi định kỳ tháng (#1) dành cho thành viên Hạng Vàng',                  'MEMBERSHIP',      'VANG',      'FIXED_AMOUNT', 20000, NULL,  0,      1, LEAST(CURRENT_DATE - 5, DATE '2026-12-01'), GREATEST(CURRENT_DATE + 60, DATE '2027-03-31'), TRUE),
('VANG20K2',     'Giảm 20.000đ',           'Ưu đãi định kỳ tháng (#2) dành cho thành viên Hạng Vàng',                  'MEMBERSHIP',      'VANG',      'FIXED_AMOUNT', 20000, NULL,  0,      1, LEAST(CURRENT_DATE - 5, DATE '2026-12-01'), GREATEST(CURRENT_DATE + 60, DATE '2027-03-31'), TRUE),
('KIMCUONG50',   'Giảm 50% (tối đa 80K)',  'Đặc quyền tháng Hạng Kim Cương • Giảm 50% tối đa 80.000đ',                 'MEMBERSHIP',      'KIM_CUONG', 'PERCENTAGE',      50, 80000, 0,      1, LEAST(CURRENT_DATE - 5, DATE '2026-12-01'), GREATEST(CURRENT_DATE + 60, DATE '2027-03-31'), TRUE),
('KIMCUONG20K1', 'Giảm 20.000đ',           'Ưu đãi định kỳ tháng (#1) dành cho thành viên Hạng Kim Cương',             'MEMBERSHIP',      'KIM_CUONG', 'FIXED_AMOUNT', 20000, NULL,  0,      1, LEAST(CURRENT_DATE - 5, DATE '2026-12-01'), GREATEST(CURRENT_DATE + 60, DATE '2027-03-31'), TRUE),
('KIMCUONG20K2', 'Giảm 20.000đ',           'Ưu đãi định kỳ tháng (#2) dành cho thành viên Hạng Kim Cương',             'MEMBERSHIP',      'KIM_CUONG', 'FIXED_AMOUNT', 20000, NULL,  0,      1, LEAST(CURRENT_DATE - 5, DATE '2026-12-01'), GREATEST(CURRENT_DATE + 60, DATE '2027-03-31'), TRUE),

-- Nhóm 2: Voucher dành cho Khách hàng mới
('KHACHMOI20',   'Giảm 20.000đ',           'Chào mừng khách mới đặt chuyến xe đầu tiên trên Bus App',                  'NEW_CUSTOMER',    NULL,        'FIXED_AMOUNT', 20000, NULL,  0,      1, LEAST(CURRENT_DATE - 5, DATE '2026-12-01'), GREATEST(CURRENT_DATE + 90, DATE '2027-03-31'), FALSE),
('WELCOME15',    'Giảm 15% (tối đa 30K)',  'Ưu đãi thành viên mới đăng ký tài khoản trong 30 ngày đầu',                'NEW_CUSTOMER',    NULL,        'PERCENTAGE',      15, 30000, 100000, 1, LEAST(CURRENT_DATE - 5, DATE '2026-12-01'), GREATEST(CURRENT_DATE + 90, DATE '2027-03-31'), FALSE),

-- Nhóm 3: Voucher theo Điều kiện đơn hàng
('DON100K',      'Giảm 10.000đ',           'Áp dụng cho mọi đơn hàng có tổng giá trị từ 100.000đ',                     'ORDER_CONDITION', NULL,        'FIXED_AMOUNT', 10000, NULL,  100000, 1, LEAST(CURRENT_DATE - 5, DATE '2026-12-01'), GREATEST(CURRENT_DATE + 60, DATE '2027-03-31'), FALSE),
('DI2VE15',      'Giảm 15.000đ',           'Ưu đãi đi cùng người thân • Áp dụng khi đặt từ 02 ghế trở lên',            'ORDER_CONDITION', NULL,        'FIXED_AMOUNT', 15000, NULL,  0,      2, LEAST(CURRENT_DATE - 5, DATE '2026-12-01'), GREATEST(CURRENT_DATE + 60, DATE '2027-03-31'), FALSE),
('DON200K',      'Giảm 25.000đ',           'Áp dụng cho đơn hàng có tổng giá trị từ 200.000đ',                         'ORDER_CONDITION', NULL,        'FIXED_AMOUNT', 25000, NULL,  200000, 1, LEAST(CURRENT_DATE - 5, DATE '2026-12-01'), GREATEST(CURRENT_DATE + 60, DATE '2027-03-31'), FALSE),
('NHOM4VE40',    'Giảm 40.000đ',           'Ưu đãi đi theo nhóm • Áp dụng khi đặt từ 04 ghế trở lên (đơn từ 400K)',    'ORDER_CONDITION', NULL,        'FIXED_AMOUNT', 40000, NULL,  400000, 4, LEAST(CURRENT_DATE - 5, DATE '2026-12-01'), GREATEST(CURRENT_DATE + 60, DATE '2027-03-31'), FALSE);

-- Gán voucher định kỳ tháng theo hạng thành viên cho khách hàng
INSERT INTO user_vouchers (user_id, voucher_id, is_used)
SELECT u.id, v.id, FALSE
FROM users u
JOIN vouchers v ON v.category = 'MEMBERSHIP' AND v.required_tier = u.membership_tier
WHERE u.role = 'KHACH_HANG';

-- ============================================================================
-- PHẦN 3: SINH CHUYẾN XE & SƠ ĐỒ GHẾ TỪ 09/12/2026 ĐẾN 12/12/2026
--   • Mỗi tuyến đường, mỗi ngày (09/12, 10/12, 11/12, 12/12):
--       - 1 ca xe Thường (40 chỗ: A01..A20, B01..B20) xuất phát lúc 08:00
--       - 1 ca xe VIP    (30 chỗ: A01..A15, B01..B15) xuất phát lúc 14:00
--   • Tổng: 12 tuyến × 4 ngày × 2 hạng xe = 96 chuyến (3.360 ghế)
-- ============================================================================
DO $$
DECLARE
    v_trip_date    DATE;
    v_route        RECORD;
    v_bus_class    VARCHAR(20);
    v_bus_id       INT;
    v_seat_cap     INT;
    v_half_cap     INT;
    v_slot         TIME;
    v_price        NUMERIC(12, 2);
    v_dep_ts       TIMESTAMP;
    v_arr_ts       TIMESTAMP;
    v_trip_id      INT;
    v_trip_code    VARCHAR(40);
    v_trip_counter INT := 0;
BEGIN
    FOREACH v_trip_date IN ARRAY ARRAY[
        DATE '2026-12-09',
        DATE '2026-12-10',
        DATE '2026-12-11',
        DATE '2026-12-12'
    ] LOOP
        FOR v_route IN SELECT * FROM routes ORDER BY id LOOP
            FOREACH v_bus_class IN ARRAY ARRAY['THUONG', 'VIP'] LOOP
                v_trip_counter := v_trip_counter + 1;

                IF v_bus_class = 'THUONG' THEN
                    v_bus_id   := 1;
                    v_seat_cap := 40;
                    v_slot     := TIME '08:00';
                    v_price    := v_route.base_price_thuong;
                ELSE
                    v_bus_id   := 2;
                    v_seat_cap := 30;
                    v_slot     := TIME '14:00';
                    v_price    := v_route.base_price_vip;
                END IF;

                v_dep_ts    := v_trip_date + v_slot;
                v_arr_ts    := v_dep_ts + (v_route.estimated_duration_minutes || ' minutes')::INTERVAL;
                v_trip_code := 'TRP-' || TO_CHAR(v_dep_ts, 'YYMMDD') || '-' || LPAD(v_trip_counter::TEXT, 3, '0');

                INSERT INTO trips (
                    trip_code, route_id, bus_id, driver_id, assistant_id, bus_class,
                    departure_time, arrival_time, price, status
                ) VALUES (
                    v_trip_code, v_route.id, v_bus_id, 1, 2, v_bus_class,
                    v_dep_ts, v_arr_ts, v_price, 'DA_NHAN'
                ) RETURNING id INTO v_trip_id;

                -- Khởi tạo sơ đồ ghế: Thường 40 chỗ (20 + 20) / VIP 30 chỗ (15 + 15)
                v_half_cap := v_seat_cap / 2;
                INSERT INTO trip_seats (trip_id, seat_code, seat_floor, seat_number, status)
                SELECT
                    v_trip_id,
                    'A' || LPAD(s::TEXT, 2, '0'),
                    1,
                    s,
                    'TRONG'
                FROM generate_series(1, v_half_cap) AS s
                UNION ALL
                SELECT
                    v_trip_id,
                    'B' || LPAD(s::TEXT, 2, '0'),
                    2,
                    s + v_half_cap,
                    'TRONG'
                FROM generate_series(1, v_half_cap) AS s;
            END LOOP;
        END LOOP;
    END LOOP;
END $$;

-- ============================================================================
-- PHẦN 4: DỮ LIỆU MẪU ĐẶT VÉ, VÉ ĐIỆN TỬ QR, THANH TOÁN, ĐÁNH GIÁ & THÔNG BÁO
-- ============================================================================
DO $$
DECLARE
    v_trip_nd_hn_thuong INT;
    v_trip_nd_hn_vip    INT;
    v_trip_hn_nd_thuong INT;
    v_pickup_1          INT;
    v_dropoff_1         INT;
    v_pickup_2          INT;
    v_dropoff_2         INT;
    v_voucher_don200    INT;
    v_booking_id        INT;
    v_seat_code         VARCHAR(10);
    v_seat_num          INT;
BEGIN
    -- Lấy 3 chuyến mẫu trong khung 09/12 - 10/12
    SELECT id INTO v_trip_nd_hn_thuong
    FROM trips WHERE route_id = 1 AND bus_class = 'THUONG' AND DATE(departure_time) = DATE '2026-12-09' LIMIT 1;

    SELECT id INTO v_trip_nd_hn_vip
    FROM trips WHERE route_id = 1 AND bus_class = 'VIP' AND DATE(departure_time) = DATE '2026-12-09' LIMIT 1;

    SELECT id INTO v_trip_hn_nd_thuong
    FROM trips WHERE route_id = 2 AND bus_class = 'THUONG' AND DATE(departure_time) = DATE '2026-12-10' LIMIT 1;

    -- Điểm đón/trả
    SELECT id INTO v_pickup_1  FROM route_stops WHERE route_id = 1 AND stop_order = 2;
    SELECT id INTO v_dropoff_1 FROM route_stops WHERE route_id = 1 AND stop_order = 6;
    SELECT id INTO v_pickup_2  FROM route_stops WHERE route_id = 2 AND stop_order = 1;
    SELECT id INTO v_dropoff_2 FROM route_stops WHERE route_id = 2 AND stop_order = 6;

    SELECT id INTO v_voucher_don200 FROM vouchers WHERE code = 'DON200K';

    -- ------------------------------------------------------------------------
    -- Đơn 1: Vé ĐÃ ĐẶT (Chưa soát) - Xe Thường 40 chỗ 08:00 09/12 (2 ghế A01, A02)
    -- ------------------------------------------------------------------------
    INSERT INTO bookings (
        booking_code, user_id, trip_id, pickup_stop_id, dropoff_stop_id,
        passenger_name, passenger_phone, passenger_email, passenger_note,
        original_amount, voucher_id, voucher_code, discount_amount, total_amount,
        channel, status
    ) VALUES (
        'BK2026120901', 3, v_trip_nd_hn_thuong, v_pickup_1, v_dropoff_1,
        'Nguyễn Thiên Trung', '0988000005', 'khachhang@busapp.vn', 'Đón tại Ngã tư Đệ Tứ đúng giờ',
        220000, v_voucher_don200, 'DON200K', 25000, 195000,
        'ONLINE', 'CONFIRMED'
    ) RETURNING id INTO v_booking_id;

    UPDATE vouchers SET used_count = used_count + 1 WHERE id = v_voucher_don200;
    INSERT INTO user_vouchers (user_id, voucher_id, is_used, used_at, booking_id)
    VALUES (3, v_voucher_don200, TRUE, CURRENT_TIMESTAMP - INTERVAL '1 hour', v_booking_id)
    ON CONFLICT (user_id, voucher_id) DO UPDATE SET is_used = TRUE, used_at = EXCLUDED.used_at, booking_id = EXCLUDED.booking_id;

    FOREACH v_seat_code IN ARRAY ARRAY['A01', 'A02'] LOOP
        SELECT seat_number INTO v_seat_num FROM trip_seats WHERE trip_id = v_trip_nd_hn_thuong AND seat_code = v_seat_code;
        INSERT INTO booking_seats (booking_id, seat_code, seat_number) VALUES (v_booking_id, v_seat_code, v_seat_num);
        UPDATE trip_seats SET status = 'DA_DAT' WHERE trip_id = v_trip_nd_hn_thuong AND seat_code = v_seat_code;
        INSERT INTO tickets (
            ticket_code, booking_id, passenger_name, passenger_phone,
            seat_code, seat_number, qr_code_data, is_picked_up, is_dropped_off, status
        ) VALUES (
            'TCK-' || v_booking_id || '-' || v_seat_code,
            v_booking_id, 'Nguyễn Thiên Trung', '0988000005',
            v_seat_code, v_seat_num,
            '{"code":"TCK-' || v_booking_id || '-' || v_seat_code || '","booking":"BK2026120901","seat":"' || v_seat_code || '","phone":"0988000005"}',
            FALSE, FALSE, 'SAP_DI'
        );
    END LOOP;

    INSERT INTO payments (booking_id, amount, payment_method, transaction_id, status, paid_at)
    VALUES (v_booking_id, 195000, 'VIETQR_ONLINE', 'VQR20261209001', 'SUCCESS', CURRENT_TIMESTAMP - INTERVAL '1 hour');

    -- ------------------------------------------------------------------------
    -- Đơn 2: Vé ĐÃ ĐẶT (Chưa soát) - Xe VIP 30 chỗ 14:00 09/12 (1 ghế A03)
    -- ------------------------------------------------------------------------
    INSERT INTO bookings (
        booking_code, user_id, trip_id, pickup_stop_id, dropoff_stop_id,
        passenger_name, passenger_phone, passenger_email, passenger_note,
        original_amount, voucher_id, voucher_code, discount_amount, total_amount,
        channel, status
    ) VALUES (
        'BK2026120902', 3, v_trip_nd_hn_vip, v_pickup_1, v_dropoff_1,
        'Nguyễn Thiên Trung', '0988000005', 'khachhang@busapp.vn', 'Mang theo 1 vali cỡ trung',
        150000, NULL, NULL, 0, 150000,
        'ONLINE', 'CONFIRMED'
    ) RETURNING id INTO v_booking_id;

    SELECT seat_number INTO v_seat_num FROM trip_seats WHERE trip_id = v_trip_nd_hn_vip AND seat_code = 'A03';
    INSERT INTO booking_seats (booking_id, seat_code, seat_number) VALUES (v_booking_id, 'A03', v_seat_num);
    UPDATE trip_seats SET status = 'DA_DAT' WHERE trip_id = v_trip_nd_hn_vip AND seat_code = 'A03';
    INSERT INTO tickets (
        ticket_code, booking_id, passenger_name, passenger_phone,
        seat_code, seat_number, qr_code_data, is_picked_up, is_dropped_off, status
    ) VALUES (
        'TCK-' || v_booking_id || '-A03',
        v_booking_id, 'Nguyễn Thiên Trung', '0988000005',
        'A03', v_seat_num,
        '{"code":"TCK-' || v_booking_id || '-A03","booking":"BK2026120902","seat":"A03","phone":"0988000005"}',
        FALSE, FALSE, 'SAP_DI'
    );

    INSERT INTO payments (booking_id, amount, payment_method, transaction_id, status, paid_at)
    VALUES (v_booking_id, 150000, 'VIETQR_ONLINE', 'VQR20261209002', 'SUCCESS', CURRENT_TIMESTAMP - INTERVAL '30 minutes');

    -- ------------------------------------------------------------------------
    -- Đơn 3: Vé ĐÃ HỦY (Hoàn 90%) - Hiển thị sẵn mục Đã hủy (ghế vẫn TRONG)
    -- ------------------------------------------------------------------------
    INSERT INTO bookings (
        booking_code, user_id, trip_id, pickup_stop_id, dropoff_stop_id,
        passenger_name, passenger_phone, passenger_email,
        original_amount, discount_amount, total_amount,
        channel, status, created_at
    ) VALUES (
        'BK2026121001', 3, v_trip_hn_nd_thuong, v_pickup_2, v_dropoff_2,
        'Nguyễn Thiên Trung', '0988000005', 'khachhang@busapp.vn',
        110000, 0, 110000,
        'ONLINE', 'REFUNDED', CURRENT_TIMESTAMP - INTERVAL '2 hours'
    ) RETURNING id INTO v_booking_id;

    SELECT seat_number INTO v_seat_num FROM trip_seats WHERE trip_id = v_trip_hn_nd_thuong AND seat_code = 'B02';
    INSERT INTO booking_seats (booking_id, seat_code, seat_number) VALUES (v_booking_id, 'B02', v_seat_num);
    INSERT INTO tickets (
        ticket_code, booking_id, passenger_name, passenger_phone,
        seat_code, seat_number, qr_code_data, is_picked_up, is_dropped_off, status, refund_amount, cancelled_at
    ) VALUES (
        'TCK-CANCEL-1210', v_booking_id, 'Nguyễn Thiên Trung', '0988000005',
        'B02', v_seat_num,
        '{"code":"TCK-CANCEL-1210","booking":"BK2026121001","seat":"B02","phone":"0988000005"}',
        FALSE, FALSE, 'DA_HUY', 99000, CURRENT_TIMESTAMP - INTERVAL '1 hour'
    );

    INSERT INTO payments (booking_id, amount, payment_method, transaction_id, status, paid_at)
    VALUES (v_booking_id, 110000, 'VIETQR_ONLINE', 'VQR20261210001', 'REFUNDED', CURRENT_TIMESTAMP - INTERVAL '2 hours');

    -- ------------------------------------------------------------------------
    -- Đánh giá mẫu cho Tài xế (id=1) và Phụ xe (id=2)
    -- ------------------------------------------------------------------------
    INSERT INTO trip_reviews (trip_id, customer_id, staff_id, staff_role, rating, comment, created_at) VALUES
    (v_trip_nd_hn_thuong, 3, 1, 'TAI_XE', 5, 'Tài xế chạy rất êm, đúng giờ và xử lý tình huống an toàn.', CURRENT_TIMESTAMP - INTERVAL '1 day'),
    (v_trip_nd_hn_thuong, 3, 2, 'PHU_XE', 5, 'Phụ xe hỗ trợ sắp xếp hành lý nhiệt tình, soát vé QR nhanh gọn.', CURRENT_TIMESTAMP - INTERVAL '1 day');

    -- ------------------------------------------------------------------------
    -- Lịch sử tìm kiếm gần đây của khách hàng (id=3)
    -- ------------------------------------------------------------------------
    INSERT INTO recent_searches (user_id, origin_province, destination_province, bus_class, departure_date) VALUES
    (3, 'Nam Định', 'Hà Nội',    'THUONG', DATE '2026-12-09'),
    (3, 'Nam Định', 'Hà Nội',    'VIP',    DATE '2026-12-09'),
    (3, 'Hà Nội',   'Hải Phòng', 'VIP',    DATE '2026-12-10');

    -- ------------------------------------------------------------------------
    -- Thông báo cho Khách hàng (id=3), Tài xế (id=1) và Phụ xe (id=2)
    -- ------------------------------------------------------------------------
    INSERT INTO notifications (user_id, category_tag, title, message, is_unread, action_type, reference_id, created_at) VALUES
    -- Khách hàng Nguyễn Thiên Trung
    (3, 'Nhắc lịch khởi hành',  'Chuyến xe Nam Định → Hà Nội 08:00 ngày 09/12', 'Mã đặt chỗ BK2026120901 (Ghế A01, A02 - Xe Thường 40 chỗ). Vui lòng có mặt tại Ngã tư Đệ Tứ trước giờ xe chạy 15 phút.', TRUE, 'OPEN_TICKETS', 'BK2026120901', CURRENT_TIMESTAMP - INTERVAL '30 minutes'),
    (3, 'Ưu đãi Hạng Vàng',     'Bạn còn 02 mã giảm 20.000đ tháng này',          'Áp dụng mã VANG20K1 hoặc VANG20K2 ngay tại màn hình thanh toán cho chuyến đi tiếp theo.', TRUE, 'OPEN_MEMBERSHIP', 'VANG20K1', CURRENT_TIMESTAMP - INTERVAL '2 hours'),
    (3, 'Thanh toán thành công','Xác nhận thanh toán đơn BK2026120901',          'Giao dịch VietQR 195.000đ (đã giảm 25.000đ từ mã DON200K) đã được xác nhận thành công.', FALSE, 'OPEN_TICKETS', 'BK2026120901', CURRENT_TIMESTAMP - INTERVAL '1 hour'),

    -- Tài xế Trần Văn Lái
    (1, 'Nhắc nhở chuyến xe sắp tới', 'Phân công ca lái Nam Định → Hà Nội (09/12)', 'Ca Thường 08:00 (Xe 18B-112.23 - 40 chỗ) và Ca VIP 14:00 (Xe 29B-123.45 - 30 chỗ). Vui lòng kiểm tra xe trước khi xuất bến.', TRUE, 'OPEN_SCHEDULE', v_trip_nd_hn_thuong::TEXT, CURRENT_TIMESTAMP - INTERVAL '25 minutes'),
    (1, 'Đánh giá mới 5 sao',         'Hành khách Nguyễn Thiên Trung đánh giá 5★',  '"Tài xế chạy rất êm, đúng giờ và xử lý tình huống an toàn."', FALSE, 'NONE', NULL, CURRENT_TIMESTAMP - INTERVAL '1 day'),

    -- Phụ xe Đỗ Hoàng Long
    (2, 'Nhắc nhở chuyến xe sắp tới', 'Phân công phụ xe tuyến Nam Định → Hà Nội (09/12)', 'Đi cùng Tài xế Trần Văn Lái (0988000002). Chuẩn bị quét mã QR soát vé và cập nhật trạng thái khách lên/xuống xe.', TRUE, 'OPEN_SCHEDULE', v_trip_nd_hn_thuong::TEXT, CURRENT_TIMESTAMP - INTERVAL '25 minutes'),
    (2, 'Đánh giá mới 5 sao',         'Hành khách Nguyễn Thiên Trung đánh giá 5★',        '"Phụ xe hỗ trợ sắp xếp hành lý nhiệt tình, soát vé QR nhanh gọn."', FALSE, 'NONE', NULL, CURRENT_TIMESTAMP - INTERVAL '1 day');
END $$;
