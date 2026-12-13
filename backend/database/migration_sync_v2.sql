-- ============================================================================
-- MIGRATION ĐỒNG BỘ V2 (Chạy an toàn trên database busapp_db đã nạp schema.sql)
-- ============================================================================

-- 1. Thêm cột đánh dấu từng ghế đã sử dụng lượt đổi ghế miễn phí (1 lần/ghế)
ALTER TABLE tickets
    ADD COLUMN IF NOT EXISTS is_seat_exchanged BOOLEAN DEFAULT FALSE;

-- 2. Đồng bộ trạng thái ghế trên các chuyến sắp chạy: trả về TRONG các ghế DA_DAT/DANG_GIU không gắn booking thật
UPDATE trip_seats ts
SET status = 'TRONG',
    held_by_user_id = NULL,
    hold_expires_at = NULL
FROM trips t
WHERE ts.trip_id = t.id
  AND t.status IN ('CHO_NHAN', 'DA_NHAN')
  AND t.departure_time >= CURRENT_DATE
  AND ts.status IN ('DA_DAT', 'DANG_GIU')
  AND ts.held_by_user_id IS NULL
  AND NOT EXISTS (
      SELECT 1
      FROM bookings b
      JOIN booking_seats bs ON bs.booking_id = b.id
      WHERE b.trip_id = ts.trip_id
        AND bs.seat_code = ts.seat_code
        AND b.status IN ('CONFIRMED', 'PENDING_PAYMENT')
  );

-- 3. Bổ sung trường "booking" vào qr_code_data của các vé cũ để quét QR gom đủ toàn bộ ghế cùng đơn
UPDATE tickets tk
SET qr_code_data = json_build_object(
        'code', tk.ticket_code,
        'booking', b.booking_code,
        'seat', tk.seat_code,
        'phone', tk.passenger_phone
    )::text
FROM bookings b
WHERE tk.booking_id = b.id
  AND tk.qr_code_data NOT LIKE '%"booking"%';

-- 4. Đồng bộ user_vouchers đã dùng với các đơn CONFIRMED đã áp dụng voucher
INSERT INTO user_vouchers (user_id, voucher_id, is_used, used_at, booking_id)
SELECT b.user_id, b.voucher_id, TRUE, b.created_at, b.id
FROM bookings b
WHERE b.voucher_id IS NOT NULL
  AND b.status = 'CONFIRMED'
ON CONFLICT (user_id, voucher_id)
DO UPDATE SET
    is_used = TRUE,
    used_at = COALESCE(user_vouchers.used_at, EXCLUDED.used_at),
    booking_id = COALESCE(user_vouchers.booking_id, EXCLUDED.booking_id);
