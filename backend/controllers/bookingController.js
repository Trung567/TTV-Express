const db = require('../config/db');
const { releaseExpiredSeatLocks } = require('../utils/seatLock');

const formatTimeHHMM = (dateObj) => {
  const d = new Date(dateObj);
  return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
};

const formatDateDMY = (dateObj) => {
  const d = new Date(dateObj);
  return `${String(d.getDate()).padStart(2, '0')}/${String(d.getMonth() + 1).padStart(2, '0')}/${d.getFullYear()}`;
};

const formatDateTimeVN = (dateObj) => {
  if (!dateObj) return null;
  const d = new Date(dateObj);
  if (Number.isNaN(d.getTime())) return null;
  return `${formatTimeHHMM(d)} • ${formatDateDMY(d)}`;
};

const computeOffsetHHMM = (departureTime, offsetMinutes, fallbackTime) => {
  if (offsetMinutes !== null && offsetMinutes !== undefined && Number(offsetMinutes) > 0) {
    const d = new Date(new Date(departureTime).getTime() + Number(offsetMinutes) * 60000);
    return formatTimeHHMM(d);
  }
  return fallbackTime ? formatTimeHHMM(fallbackTime) : formatTimeHHMM(departureTime);
};

const formatTicketDeparture = (dateObj) => {
  const d = new Date(dateObj);
  const now = new Date();
  const isToday = d.getFullYear() === now.getFullYear() &&
    d.getMonth() === now.getMonth() &&
    d.getDate() === now.getDate();
  const tomorrow = new Date(now);
  tomorrow.setDate(now.getDate() + 1);
  const isTomorrow = d.getFullYear() === tomorrow.getFullYear() &&
    d.getMonth() === tomorrow.getMonth() &&
    d.getDate() === tomorrow.getDate();

  const dayStr = isToday ? 'hôm nay' : (isTomorrow ? 'ngày mai' : formatDateDMY(d));
  return `${formatTimeHHMM(d)} ${dayStr}`;
};

const mapTicketStatusLabel = (status, isPickedUp = false, isDroppedOff = false) => {
  if (status === 'DA_HUY') return 'ĐÃ HỦY';
  if (isDroppedOff || status === 'DA_DI') return 'ĐÃ ĐI';
  if (isPickedUp) return 'ĐANG ĐI';
  return 'ĐÃ ĐẶT';
};

const getHoldMinutesByTier = () => parseInt(process.env.SEAT_HOLD_DURATION_MINUTES || '1', 10);

// Tạo đơn đặt vé (hỗ trợ voucher, email, ghi chú, kiểm tra giữ ghế)
exports.createBooking = async (req, res) => {
  try {
    await releaseExpiredSeatLocks();
    const {
      trip_id,
      pickup_stop_id,
      dropoff_stop_id,
      seat_codes,
      passenger_name,
      passenger_phone,
      passenger_email,
      passenger_note,
      voucher_code
    } = req.body;
    const userId = req.user.id;

    const normalizedSeats = (seat_codes || []).map((s) => String(s).trim().toUpperCase()).filter(Boolean);
    if (!trip_id || normalizedSeats.length === 0) {
      return res.status(400).json({ success: false, message: 'Vui lòng cung cấp chuyến xe và danh sách ghế.' });
    }

    const client = await db.pool.connect();
    try {
      await client.query('BEGIN');

      // 1. Lấy thông tin chuyến & tuyến
      const tripRes = await client.query(
        `SELECT id, route_id, price::float, status, departure_time FROM trips WHERE id = $1`,
        [trip_id]
      );
      if (tripRes.rows.length === 0) {
        await client.query('ROLLBACK');
        return res.status(404).json({ success: false, message: 'Chuyến xe không tồn tại.' });
      }
      const trip = tripRes.rows[0];

      // Nếu không truyền pickup_stop_id / dropoff_stop_id, tự lấy điểm đầu / điểm cuối của tuyến
      let finalPickupId = pickup_stop_id || null;
      let finalDropoffId = dropoff_stop_id || null;
      if (!finalPickupId) {
        const pRes = await client.query(
          'SELECT id FROM route_stops WHERE route_id = $1 AND pickup_allowed = TRUE ORDER BY stop_order ASC LIMIT 1',
          [trip.route_id]
        );
        finalPickupId = pRes.rows[0]?.id || null;
      }
      if (!finalDropoffId) {
        const dRes = await client.query(
          'SELECT id FROM route_stops WHERE route_id = $1 AND dropoff_allowed = TRUE ORDER BY stop_order DESC LIMIT 1',
          [trip.route_id]
        );
        finalDropoffId = dRes.rows[0]?.id || null;
      }

      // 2. Khóa ghế và kiểm tra hợp lệ (TRONG hoặc DANG_GIU bởi chính user này)
      const seatsRes = await client.query(
        `SELECT seat_code, seat_number, status, held_by_user_id, hold_expires_at
         FROM trip_seats
         WHERE trip_id = $1 AND seat_code = ANY($2::varchar[])
         FOR UPDATE`,
        [trip_id, normalizedSeats]
      );
      if (seatsRes.rows.length !== normalizedSeats.length) {
        await client.query('ROLLBACK');
        return res.status(400).json({ success: false, message: 'Một hoặc nhiều ghế không tồn tại.' });
      }

      for (const seat of seatsRes.rows) {
        if (seat.status === 'DA_DAT') {
          await client.query('ROLLBACK');
          return res.status(409).json({ success: false, message: `Ghế ${seat.seat_code} đã có người đặt.` });
        }
        if (seat.status === 'DANG_GIU' && seat.held_by_user_id && seat.held_by_user_id !== userId) {
          await client.query('ROLLBACK');
          return res.status(409).json({ success: false, message: `Ghế ${seat.seat_code} đang được người khác giữ chỗ.` });
        }
      }

      // Lấy thông tin user để xác định thời gian giữ ghế theo hạng thành viên & fallback passenger
      const userRes = await client.query(
        'SELECT name, phone, email, membership_tier, qualifying_trips_6m FROM users WHERE id = $1',
        [userId]
      );
      const fallbackUser = userRes.rows[0] || { membership_tier: 'CHUA_XEP_HANG', qualifying_trips_6m: 0 };

      // Đảm bảo ghế đang ở trạng thái DANG_GIU bởi user này đúng thời hạn giữ ghế của hạng thành viên
      const holdMinutes = getHoldMinutesByTier(fallbackUser.membership_tier);
      const holdUntil = new Date(Date.now() + holdMinutes * 60 * 1000);
      await client.query(
        `UPDATE trip_seats
         SET status = 'DANG_GIU', held_by_user_id = $1, hold_expires_at = $2
         WHERE trip_id = $3 AND seat_code = ANY($4::varchar[])`,
        [userId, holdUntil, trip_id, normalizedSeats]
      );

      // 3. Tính tiền & xác thực đầy đủ điều kiện Voucher (nếu có)
      const originalAmount = Number(trip.price) * normalizedSeats.length;
      const seatCount = normalizedSeats.length;
      let voucherId = null;
      let finalVoucherCode = null;
      let discountAmount = 0;

      if (voucher_code && String(voucher_code).trim()) {
        const codeUpper = String(voucher_code).trim().toUpperCase();
        const vRes = await client.query(
          `SELECT v.*, uv.is_used AS user_is_used
           FROM vouchers v
           LEFT JOIN user_vouchers uv ON uv.voucher_id = v.id AND uv.user_id = $2
           WHERE UPPER(v.code) = $1 AND v.is_active = TRUE
             AND CURRENT_DATE BETWEEN v.valid_from AND v.valid_to
             AND v.used_count < v.max_usage`,
          [codeUpper, userId]
        );
        if (vRes.rows.length === 0) {
          await client.query('ROLLBACK');
          return res.status(400).json({ success: false, message: `Mã giảm giá ${codeUpper} không tồn tại hoặc đã hết hạn.` });
        }

        const v = vRes.rows[0];
        if (v.user_is_used) {
          await client.query('ROLLBACK');
          return res.status(400).json({ success: false, message: `Bạn đã sử dụng mã giảm giá ${v.code} trước đó.` });
        }

        if (v.category === 'MEMBERSHIP') {
          if (v.required_tier && v.required_tier !== fallbackUser.membership_tier) {
            await client.query('ROLLBACK');
            return res.status(400).json({ success: false, message: `Mã ${v.code} không áp dụng cho hạng thành viên hiện tại.` });
          }
          if (v.exclude_peak_holidays) {
            const peakRes = await client.query(
              `SELECT name FROM peak_holidays WHERE DATE($1::timestamp) BETWEEN start_date AND end_date LIMIT 1`,
              [trip.departure_time]
            );
            if (peakRes.rows.length > 0) {
              await client.query('ROLLBACK');
              return res.status(400).json({
                success: false,
                message: `Mã ${v.code} không áp dụng vào dịp cao điểm ${peakRes.rows[0].name}.`
              });
            }
          }
        } else if (v.category === 'NEW_CUSTOMER') {
          const confirmedCntRes = await client.query(
            `SELECT COUNT(*)::int AS cnt FROM bookings WHERE user_id = $1 AND status = 'CONFIRMED'`,
            [userId]
          );
          const isNewCustomer = (fallbackUser.qualifying_trips_6m === 0) && (confirmedCntRes.rows[0].cnt === 0);
          if (!isNewCustomer) {
            await client.query('ROLLBACK');
            return res.status(400).json({ success: false, message: `Mã ${v.code} chỉ áp dụng cho khách hàng mới.` });
          }
          if (originalAmount < Number(v.min_order_amount || 0)) {
            await client.query('ROLLBACK');
            return res.status(400).json({ success: false, message: `Đơn hàng chưa đạt giá trị tối thiểu cho mã ${v.code}.` });
          }
        } else if (v.category === 'ORDER_CONDITION') {
          if (seatCount < Number(v.min_seat_count || 1)) {
            await client.query('ROLLBACK');
            return res.status(400).json({ success: false, message: `Mã ${v.code} yêu cầu đặt tối thiểu ${v.min_seat_count} ghế.` });
          }
          if (originalAmount < Number(v.min_order_amount || 0)) {
            await client.query('ROLLBACK');
            return res.status(400).json({ success: false, message: `Đơn hàng chưa đạt giá trị tối thiểu cho mã ${v.code}.` });
          }
        }

        voucherId = v.id;
        finalVoucherCode = v.code;
        if (v.discount_type === 'PERCENTAGE') {
          const raw = (originalAmount * Number(v.discount_value)) / 100.0;
          discountAmount = v.max_discount ? Math.min(raw, Number(v.max_discount)) : raw;
        } else {
          discountAmount = Number(v.discount_value);
        }
        discountAmount = Math.min(discountAmount, originalAmount);
      }

      const totalAmount = Math.max(0, originalAmount - discountAmount);
      const bookingCode = 'BK' + Date.now().toString().slice(-8);

      const bookingRes = await client.query(
        `INSERT INTO bookings (
           booking_code, user_id, trip_id, pickup_stop_id, dropoff_stop_id,
           passenger_name, passenger_phone, passenger_email, passenger_note,
           original_amount, voucher_id, voucher_code, discount_amount, total_amount,
           channel, status
         ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,'ONLINE','PENDING_PAYMENT')
         RETURNING id, booking_code, trip_id, original_amount::float, discount_amount::float, total_amount::float, voucher_code, status`,
        [
          bookingCode,
          userId,
          trip_id,
          finalPickupId,
          finalDropoffId,
          passenger_name || fallbackUser.name || 'Hành khách',
          passenger_phone || fallbackUser.phone || '',
          passenger_email || fallbackUser.email || null,
          passenger_note || null,
          originalAmount,
          voucherId,
          finalVoucherCode,
          discountAmount,
          totalAmount
        ]
      );
      const booking = bookingRes.rows[0];

      for (const seat of seatsRes.rows) {
        await client.query(
          `INSERT INTO booking_seats (booking_id, seat_code, seat_number) VALUES ($1, $2, $3)`,
          [booking.id, seat.seat_code, seat.seat_number]
        );
      }

      await client.query('COMMIT');
      return res.status(201).json({
        success: true,
        message: 'Tạo đơn đặt vé thành công.',
        data: {
          booking,
          seat_codes: normalizedSeats
        }
      });
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
    }
  } catch (error) {
    console.error('createBooking error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tạo đơn đặt vé.' });
  }
};

// Khách hàng: Lấy danh sách vé của tôi (gom theo đơn để hỗ trợ đổi 1 hoặc nhiều ghế trong đơn)
exports.getMyTickets = async (req, res) => {
  try {
    const userId = req.user.id;
    const query = `
      SELECT
        MIN(tk.id) AS ticket_id,
        MIN(tk.ticket_code) AS ticket_code,
        ARRAY_AGG(tk.seat_code ORDER BY tk.seat_number) AS seat_codes,
        COALESCE(ARRAY_AGG(tk.seat_code ORDER BY tk.seat_number) FILTER (WHERE COALESCE(tk.is_seat_exchanged, FALSE) = TRUE), ARRAY[]::varchar[]) AS exchanged_seats,
        MIN(tk.seat_number) AS seat_number,
        MIN(tk.qr_code_data) AS qr_code_data,
        BOOL_AND(COALESCE(tk.is_picked_up, FALSE)) AS is_picked_up,
        MAX(tk.picked_up_at) AS picked_up_at,
        BOOL_AND(COALESCE(tk.is_dropped_off, FALSE)) AS is_dropped_off,
        MAX(tk.dropped_off_at) AS dropped_off_at,
        MIN(tk.status) AS raw_status,
        COALESCE(SUM(tk.refund_amount), 0)::float AS refund_amount,
        b.id AS booking_id,
        b.booking_code,
        b.total_amount::float,
        b.seat_exchange_count,
        b.passenger_name,
        b.passenger_phone,
        t.id AS trip_id,
        t.driver_id,
        t.assistant_id,
        t.departure_time,
        t.arrival_time,
        r.name AS route_name,
        r.origin,
        r.destination,
        COALESCE(ps.stop_name, r.origin) AS pickup_stop_name,
        COALESCE(ps.estimated_offset_minutes, 0) AS pickup_offset_min,
        COALESCE(ds.stop_name, r.destination) AS dropoff_stop_name,
        COALESCE(ds.estimated_offset_minutes, 0) AS dropoff_offset_min,
        bs.plate_number,
        d.name AS driver_name,
        d.phone AS driver_phone,
        a.name AS assistant_name,
        a.phone AS assistant_phone
      FROM tickets tk
      JOIN bookings b ON tk.booking_id = b.id
      JOIN trips t ON b.trip_id = t.id
      JOIN routes r ON t.route_id = r.id
      LEFT JOIN route_stops ps ON b.pickup_stop_id = ps.id
      LEFT JOIN route_stops ds ON b.dropoff_stop_id = ds.id
      JOIN buses bs ON t.bus_id = bs.id
      LEFT JOIN users d ON t.driver_id = d.id
      LEFT JOIN users a ON t.assistant_id = a.id
      WHERE b.user_id = $1
      GROUP BY b.id, t.id, r.id, ps.stop_name, ps.estimated_offset_minutes, ds.stop_name, ds.estimated_offset_minutes, bs.plate_number, d.name, d.phone, a.name, a.phone
      ORDER BY b.created_at DESC
    `;
    const result = await db.query(query, [userId]);

    const tickets = result.rows.map((row) => {
      const seats = row.seat_codes || [];
      const exchanged = row.exchanged_seats || [];
      const isPickedUp = Boolean(row.is_picked_up);
      const isDroppedOff = Boolean(row.is_dropped_off);
      const computedStatus = mapTicketStatusLabel(row.raw_status, isPickedUp, isDroppedOff);
      return {
        ticket_id: row.ticket_id,
        booking_id: row.booking_id,
        trip_id: row.trip_id,
        driver_id: row.driver_id,
        assistant_id: row.assistant_id,
        ticket_code: row.ticket_code,
        seat_code: seats.join(', '),
        seat_codes: seats,
        exchanged_seats: exchanged,
        seat_number: row.seat_number || 0,
        qr_code_data: row.qr_code_data,
        is_picked_up: isPickedUp,
        picked_up_at: formatDateTimeVN(row.picked_up_at),
        is_dropped_off: isDroppedOff,
        dropped_off_at: formatDateTimeVN(row.dropped_off_at),
        estimated_pickup_time: computeOffsetHHMM(row.departure_time, row.pickup_offset_min, row.departure_time),
        estimated_dropoff_time: computeOffsetHHMM(row.departure_time, row.dropoff_offset_min, row.arrival_time),
        ticket_status: computedStatus,
        booking_code: row.booking_code,
        total_amount: row.total_amount,
        departure_time: formatTicketDeparture(row.departure_time),
        arrival_time: formatTimeHHMM(row.arrival_time),
        departure_timestamp_millis: new Date(row.departure_time).getTime(),
        route_name: row.route_name,
        origin: row.origin,
        destination: row.destination,
        pickup_stop_name: row.pickup_stop_name,
        dropoff_stop_name: row.dropoff_stop_name,
        plate_number: row.plate_number,
        driver_name: row.driver_name,
        driver_phone: row.driver_phone,
        assistant_name: row.assistant_name,
        assistant_phone: row.assistant_phone,
        passenger_name: row.passenger_name,
        passenger_phone: row.passenger_phone,
        refund_amount: row.refund_amount > 0 ? row.refund_amount : null,
        seat_exchange_count: row.seat_exchange_count || 0
      };
    });

    return res.json({ success: true, data: tickets });
  } catch (error) {
    console.error('getMyTickets error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải danh sách vé của bạn.' });
  }
};

// Hủy vé & hoàn tiền (trả ghế về TRONG)
exports.cancelBooking = async (req, res) => {
  try {
    const { bookingCode } = req.params;
    const userId = req.user.id;

    const client = await db.pool.connect();
    try {
      await client.query('BEGIN');

      const bRes = await client.query(
        `SELECT b.*, t.departure_time, r.name AS route_name
         FROM bookings b
         JOIN trips t ON b.trip_id = t.id
         JOIN routes r ON t.route_id = r.id
         WHERE b.booking_code = $1 AND b.user_id = $2
         FOR UPDATE`,
        [bookingCode, userId]
      );
      if (bRes.rows.length === 0) {
        await client.query('ROLLBACK');
        return res.status(404).json({ success: false, message: 'Không tìm thấy đơn vé.' });
      }
      const booking = bRes.rows[0];
      if (booking.status === 'CANCELLED' || booking.status === 'REFUNDED') {
        await client.query('ROLLBACK');
        return res.status(400).json({ success: false, message: 'Đơn vé này đã được hủy trước đó.' });
      }

      const diffHours = (new Date(booking.departure_time).getTime() - Date.now()) / (1000 * 60 * 60);
      if (diffHours < 2) {
        await client.query('ROLLBACK');
        return res.status(400).json({
          success: false,
          message: 'Không thể hủy vé online trong vòng 2 giờ trước giờ xe xuất bến.'
        });
      }

      const refundRate = diffHours >= 24 ? 0.9 : 0.7;
      const refundAmount = Math.round(Number(booking.total_amount) * refundRate);

      // Trả ghế về TRONG
      await client.query(
        `UPDATE trip_seats ts
         SET status = 'TRONG', held_by_user_id = NULL, hold_expires_at = NULL
         FROM booking_seats bs
         WHERE bs.booking_id = $1 AND ts.trip_id = $2 AND ts.seat_code = bs.seat_code`,
        [booking.id, booking.trip_id]
      );

      await client.query(
        `UPDATE bookings SET status = 'REFUNDED', updated_at = CURRENT_TIMESTAMP WHERE id = $1`,
        [booking.id]
      );

      // Chia đều số tiền hoàn vào các vé thuộc đơn
      const tkRes = await client.query('SELECT id FROM tickets WHERE booking_id = $1', [booking.id]);
      const perTicketRefund = tkRes.rows.length > 0 ? Math.round(refundAmount / tkRes.rows.length) : refundAmount;

      await client.query(
        `UPDATE tickets
         SET status = 'DA_HUY', refund_amount = $1, cancelled_at = CURRENT_TIMESTAMP
         WHERE booking_id = $2`,
        [perTicketRefund, booking.id]
      );

      await client.query(
        `UPDATE payments SET status = 'REFUNDED' WHERE booking_id = $1`,
        [booking.id]
      );

      await client.query(
        `INSERT INTO notifications (user_id, category_tag, title, message, is_unread, action_type, reference_id)
         VALUES ($1, 'Hủy vé & Hoàn tiền', $2, $3, TRUE, 'OPEN_TICKETS', $4)`,
        [
          userId,
          `Đã hủy vé ${booking.booking_code} (${booking.route_name})`,
          `Số tiền hoàn dự kiến ${refundAmount.toLocaleString('en-US')}đ (${Math.round(refundRate * 100)}%) sẽ được chuyển về tài khoản của bạn.`,
          booking.booking_code
        ]
      );

      await client.query('COMMIT');
      return res.json({
        success: true,
        message: 'Hủy vé thành công.',
        data: { booking_code: booking.booking_code, refund_amount: refundAmount }
      });
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
    }
  } catch (error) {
    console.error('cancelBooking error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi hủy vé.' });
  }
};

// Đổi ghế miễn phí 1 lần trên cùng chuyến (tối thiểu trước 4 giờ)
exports.exchangeSeats = async (req, res) => {
  try {
    const { bookingCode } = req.params;
    const { old_seat_codes, new_seat_codes } = req.body;
    const userId = req.user.id;

    const oldSeats = (old_seat_codes || []).map((s) => String(s).trim().toUpperCase());
    const newSeats = (new_seat_codes || []).map((s) => String(s).trim().toUpperCase());

    if (oldSeats.length === 0 || oldSeats.length !== newSeats.length) {
      return res.status(400).json({ success: false, message: 'Số lượng ghế mới phải bằng số lượng ghế cần đổi.' });
    }

    const client = await db.pool.connect();
    try {
      await client.query('BEGIN');

      const bRes = await client.query(
        `SELECT b.*, t.departure_time, r.name AS route_name
         FROM bookings b
         JOIN trips t ON b.trip_id = t.id
         JOIN routes r ON t.route_id = r.id
         WHERE b.booking_code = $1 AND b.user_id = $2
         FOR UPDATE`,
        [bookingCode, userId]
      );
      if (bRes.rows.length === 0) {
        await client.query('ROLLBACK');
        return res.status(404).json({ success: false, message: 'Không tìm thấy đơn vé.' });
      }
      const booking = bRes.rows[0];
      const diffHours = (new Date(booking.departure_time).getTime() - Date.now()) / (1000 * 60 * 60);
      if (diffHours < 4) {
        await client.query('ROLLBACK');
        return res.status(400).json({ success: false, message: 'Chỉ được đổi ghế trước giờ xuất bến ít nhất 4 tiếng.' });
      }

      // Kiểm tra từng ghế cần đổi có thuộc đơn vé & còn lượt đổi miễn phí (1 lần/ghế) không
      const existingTicketsRes = await client.query(
        `SELECT id, ticket_code, seat_code, COALESCE(is_seat_exchanged, FALSE) AS is_seat_exchanged
         FROM tickets
         WHERE booking_id = $1 AND seat_code = ANY($2::varchar[])
         FOR UPDATE`,
        [booking.id, oldSeats]
      );
      if (existingTicketsRes.rows.length !== oldSeats.length) {
        await client.query('ROLLBACK');
        return res.status(400).json({ success: false, message: 'Ghế cần đổi không thuộc đơn đặt vé này.' });
      }
      const alreadyUsedSeats = existingTicketsRes.rows.filter((t) => t.is_seat_exchanged).map((t) => t.seat_code);
      if (alreadyUsedSeats.length > 0) {
        await client.query('ROLLBACK');
        return res.status(400).json({
          success: false,
          message: `Ghế ${alreadyUsedSeats.join(', ')} đã sử dụng lượt đổi ghế miễn phí (1/1).`
        });
      }

      // Kiểm tra ghế mới còn TRONG
      const targetSeatsRes = await client.query(
        `SELECT seat_code, seat_number, status
         FROM trip_seats
         WHERE trip_id = $1 AND seat_code = ANY($2::varchar[])
         FOR UPDATE`,
        [booking.trip_id, newSeats]
      );
      if (targetSeatsRes.rows.length !== newSeats.length) {
        await client.query('ROLLBACK');
        return res.status(400).json({ success: false, message: 'Ghế mới không tồn tại.' });
      }
      for (const s of targetSeatsRes.rows) {
        if (s.status !== 'TRONG' && !oldSeats.includes(s.seat_code)) {
          await client.query('ROLLBACK');
          return res.status(409).json({ success: false, message: `Ghế ${s.seat_code} đã có người chọn.` });
        }
      }

      const seatNumMap = {};
      targetSeatsRes.rows.forEach((s) => { seatNumMap[s.seat_code] = s.seat_number; });
      const ticketByOldSeat = {};
      existingTicketsRes.rows.forEach((t) => { ticketByOldSeat[t.seat_code] = t; });

      // Trả ghế cũ về TRONG và khóa ghế mới thành DA_DAT
      await client.query(
        `UPDATE trip_seats SET status = 'TRONG', held_by_user_id = NULL, hold_expires_at = NULL
         WHERE trip_id = $1 AND seat_code = ANY($2::varchar[])`,
        [booking.trip_id, oldSeats]
      );
      await client.query(
        `UPDATE trip_seats SET status = 'DA_DAT', held_by_user_id = NULL, hold_expires_at = NULL
         WHERE trip_id = $1 AND seat_code = ANY($2::varchar[])`,
        [booking.trip_id, newSeats]
      );

      for (let i = 0; i < oldSeats.length; i++) {
        const oCode = oldSeats[i];
        const nCode = newSeats[i];
        const nNum = seatNumMap[nCode];
        const tk = ticketByOldSeat[oCode];
        const updatedQr = JSON.stringify({
          code: tk.ticket_code,
          booking: booking.booking_code,
          seat: nCode,
          phone: booking.passenger_phone
        });

        await client.query(
          `UPDATE booking_seats SET seat_code = $1, seat_number = $2
           WHERE booking_id = $3 AND seat_code = $4`,
          [nCode, nNum, booking.id, oCode]
        );
        await client.query(
          `UPDATE tickets
           SET seat_code = $1, seat_number = $2, qr_code_data = $3, is_seat_exchanged = TRUE
           WHERE id = $4`,
          [nCode, nNum, updatedQr, tk.id]
        );
      }

      await client.query(
        `UPDATE bookings
         SET seat_exchange_count = seat_exchange_count + $1, updated_at = CURRENT_TIMESTAMP
         WHERE id = $2`,
        [oldSeats.length, booking.id]
      );

      await client.query(
        `INSERT INTO notifications (user_id, category_tag, title, message, is_unread, action_type, reference_id)
         VALUES ($1, 'Đổi ghế thành công', $2, $3, TRUE, 'OPEN_TICKETS', $4)`,
        [
          userId,
          `Đổi ghế thành công (${booking.route_name})`,
          `Đơn ${booking.booking_code}: đã đổi ghế ${oldSeats.join(', ')} → ${newSeats.join(', ')} miễn phí. Mã QR vé đã được cập nhật.`,
          booking.booking_code
        ]
      );

      await client.query('COMMIT');
      return res.json({
        success: true,
        message: `Đổi ghế ${oldSeats.join(', ')} → ${newSeats.join(', ')} thành công.`
      });
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
    }
  } catch (error) {
    console.error('exchangeSeats error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi đổi ghế.' });
  }
};

// Phụ xe / Tài xế / Điều hành: Tra cứu vé bằng SĐT, mã vé/QR hoặc trip_id
// Nếu tìm theo qr_code -> tự động trả về TOÀN BỘ vé cùng booking_id (hỗ trợ đơn nhiều ghế dùng 1 mã QR chung)
exports.searchPassengerTickets = async (req, res) => {
  try {
    const { phone, qr_code, trip_id } = req.query;

    const baseSelect = `
      SELECT
        tk.id AS ticket_id, tk.booking_id, tk.ticket_code, tk.seat_code, tk.seat_number,
        tk.qr_code_data, tk.is_picked_up, tk.picked_up_at,
        COALESCE(tk.is_dropped_off, FALSE) AS is_dropped_off, tk.dropped_off_at,
        COALESCE(tk.is_seat_exchanged, FALSE) AS is_seat_exchanged,
        COALESCE(tk.refund_amount, 0)::float AS refund_amount,
        tk.status AS raw_status,
        tk.passenger_name, tk.passenger_phone,
        b.booking_code, b.total_amount::float, b.seat_exchange_count,
        t.id AS trip_id, t.driver_id, t.assistant_id, t.departure_time, t.arrival_time,
        r.name AS route_name, r.origin, r.destination,
        COALESCE(ps.stop_name, r.origin) AS pickup_stop_name,
        COALESCE(ps.estimated_offset_minutes, 0) AS pickup_offset_min,
        COALESCE(ds.stop_name, r.destination) AS dropoff_stop_name,
        COALESCE(ds.estimated_offset_minutes, 0) AS dropoff_offset_min,
        bs.plate_number,
        d.name AS driver_name, d.phone AS driver_phone,
        a.name AS assistant_name, a.phone AS assistant_phone
      FROM tickets tk
      JOIN bookings b ON tk.booking_id = b.id
      JOIN trips t ON b.trip_id = t.id
      JOIN routes r ON t.route_id = r.id
      LEFT JOIN route_stops ps ON b.pickup_stop_id = ps.id
      LEFT JOIN route_stops ds ON b.dropoff_stop_id = ds.id
      JOIN buses bs ON t.bus_id = bs.id
      LEFT JOIN users d ON t.driver_id = d.id
      LEFT JOIN users a ON t.assistant_id = a.id
      WHERE 1 = 1
    `;

    const buildSearchQuery = (useTripFilter) => {
      let q = baseSelect;
      const params = [];
      if (qr_code && qr_code.trim()) {
        params.push(`%${qr_code.trim()}%`);
        // Lấy toàn bộ vé thuộc cùng booking_id với vé/mã QR khớp (gồm cả vé đã hủy để app báo rõ trạng thái)
        q += ` AND tk.booking_id IN (
          SELECT tk2.booking_id
          FROM tickets tk2
          JOIN bookings b2 ON tk2.booking_id = b2.id
          WHERE tk2.qr_code_data ILIKE $${params.length}
             OR tk2.ticket_code ILIKE $${params.length}
             OR b2.booking_code ILIKE $${params.length}
        )`;
      } else {
        q += ` AND tk.status != 'DA_HUY'`;
        if (phone && phone.trim()) {
          params.push(`%${phone.trim()}%`);
          q += ` AND (tk.passenger_phone ILIKE $${params.length} OR b.booking_code ILIKE $${params.length} OR tk.ticket_code ILIKE $${params.length})`;
        }
      }
      if (useTripFilter && trip_id) {
        params.push(parseInt(trip_id, 10));
        q += ` AND t.id = $${params.length}`;
      }
      q += ` ORDER BY tk.is_picked_up ASC, tk.seat_number ASC LIMIT 100`;
      return { q, params };
    };

    let { q, params } = buildSearchQuery(Boolean(trip_id));
    let result = await db.query(q, params);

    // Fallback: nếu quét QR/tìm SĐT theo trip_id mà không khớp ca hiện tại, tìm trên toàn hệ thống để hiển thị đúng chuyến
    if (result.rows.length === 0 && trip_id && ((qr_code && qr_code.trim()) || (phone && phone.trim()))) {
      ({ q, params } = buildSearchQuery(false));
      result = await db.query(q, params);
    }

    const data = result.rows.map((r) => ({
      ticket_id: r.ticket_id,
      booking_id: r.booking_id,
      trip_id: r.trip_id,
      driver_id: r.driver_id,
      assistant_id: r.assistant_id,
      ticket_code: r.ticket_code,
      seat_code: r.seat_code,
      seat_codes: r.seat_code ? [r.seat_code] : [],
      exchanged_seats: r.is_seat_exchanged && r.seat_code ? [r.seat_code] : [],
      seat_number: r.seat_number,
      qr_code_data: r.qr_code_data,
      is_picked_up: Boolean(r.is_picked_up),
      picked_up_at: formatDateTimeVN(r.picked_up_at),
      is_dropped_off: Boolean(r.is_dropped_off),
      dropped_off_at: formatDateTimeVN(r.dropped_off_at),
      estimated_pickup_time: computeOffsetHHMM(r.departure_time, r.pickup_offset_min, r.departure_time),
      estimated_dropoff_time: computeOffsetHHMM(r.departure_time, r.dropoff_offset_min, r.arrival_time),
      ticket_status: mapTicketStatusLabel(r.raw_status, Boolean(r.is_picked_up), Boolean(r.is_dropped_off)),
      booking_code: r.booking_code,
      total_amount: r.total_amount,
      departure_time: formatTicketDeparture(r.departure_time),
      arrival_time: formatTimeHHMM(r.arrival_time),
      departure_timestamp_millis: new Date(r.departure_time).getTime(),
      route_name: r.route_name,
      origin: r.origin,
      destination: r.destination,
      pickup_stop_name: r.pickup_stop_name,
      dropoff_stop_name: r.dropoff_stop_name,
      plate_number: r.plate_number,
      driver_name: r.driver_name,
      driver_phone: r.driver_phone,
      assistant_name: r.assistant_name,
      assistant_phone: r.assistant_phone,
      passenger_name: r.passenger_name,
      passenger_phone: r.passenger_phone,
      refund_amount: r.refund_amount > 0 ? r.refund_amount : null,
      seat_exchange_count: r.seat_exchange_count || 0
    }));

    return res.json({ success: true, data });
  } catch (error) {
    console.error('searchPassengerTickets error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tra cứu vé hành khách.' });
  }
};

// Phụ xe / Tài xế xác nhận đã đón khách lên xe (ghi nhận thời gian soát vé cụ thể)
exports.markPassengerPickedUp = async (req, res) => {
  try {
    const { ticketId } = req.params;
    const staffId = req.user.id;

    const result = await db.query(
      `UPDATE tickets
       SET is_picked_up = TRUE,
           picked_up_at = COALESCE(picked_up_at, CURRENT_TIMESTAMP),
           picked_up_by_user_id = COALESCE(picked_up_by_user_id, $1)
       WHERE id = $2 AND status != 'DA_HUY'
       RETURNING id, ticket_code, seat_code, passenger_name, is_picked_up, picked_up_at`,
      [staffId, ticketId]
    );

    if (result.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy vé.' });
    }

    const row = result.rows[0];
    return res.json({
      success: true,
      message: `Đã xác nhận hành khách ${row.passenger_name} (Ghế ${row.seat_code}) lên xe.`,
      data: {
        ...row,
        picked_up_at: formatDateTimeVN(row.picked_up_at)
      }
    });
  } catch (error) {
    console.error('markPassengerPickedUp error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi cập nhật trạng thái đón khách.' });
  }
};

// Phụ xe / Tài xế xác nhận khách đã xuống xe theo từng vé (ghi nhận thời gian xuống xe cụ thể)
exports.markPassengerDroppedOff = async (req, res) => {
  try {
    const { ticketId } = req.params;
    const staffId = req.user.id;

    const result = await db.query(
      `UPDATE tickets
       SET status = 'DA_DI',
           is_picked_up = TRUE,
           picked_up_at = COALESCE(picked_up_at, CURRENT_TIMESTAMP),
           is_dropped_off = TRUE,
           dropped_off_at = COALESCE(dropped_off_at, CURRENT_TIMESTAMP),
           dropped_off_by_user_id = COALESCE(dropped_off_by_user_id, $1)
       WHERE id = $2 AND status != 'DA_HUY'
       RETURNING id, ticket_code, seat_code, passenger_name, is_dropped_off, dropped_off_at`,
      [staffId, ticketId]
    );

    if (result.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy vé.' });
    }

    const row = result.rows[0];
    return res.json({
      success: true,
      message: `Đã xác nhận hành khách ${row.passenger_name} (Ghế ${row.seat_code}) xuống xe.`,
      data: {
        ...row,
        dropped_off_at: formatDateTimeVN(row.dropped_off_at)
      }
    });
  } catch (error) {
    console.error('markPassengerDroppedOff error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi cập nhật trạng thái xuống xe.' });
  }
};

// Phụ xe / Tài xế xác nhận toàn bộ ghế trong đơn đã xuống xe
exports.markBookingDroppedOff = async (req, res) => {
  try {
    const { bookingId } = req.params;
    const staffId = req.user.id;

    const result = await db.query(
      `UPDATE tickets
       SET status = 'DA_DI',
           is_picked_up = TRUE,
           picked_up_at = COALESCE(picked_up_at, CURRENT_TIMESTAMP),
           is_dropped_off = TRUE,
           dropped_off_at = COALESCE(dropped_off_at, CURRENT_TIMESTAMP),
           dropped_off_by_user_id = COALESCE(dropped_off_by_user_id, $1)
       WHERE booking_id = $2 AND status != 'DA_HUY'
       RETURNING id, ticket_code, seat_code, passenger_name, is_dropped_off, dropped_off_at`,
      [staffId, bookingId]
    );

    if (result.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy vé thuộc đơn này.' });
    }

    const first = result.rows[0];
    return res.json({
      success: true,
      message: `Đã xác nhận hành khách ${first.passenger_name} xuống xe.`,
      data: {
        booking_id: Number(bookingId),
        dropped_off_at: formatDateTimeVN(first.dropped_off_at),
        seats: result.rows.map((r) => r.seat_code)
      }
    });
  } catch (error) {
    console.error('markBookingDroppedOff error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi cập nhật trạng thái xuống xe.' });
  }
};

// Phụ xe chuyển trạng thái hành khách thủ công giữa 3 trạng thái: CHUA_SOAT | DA_SOAT | DA_DEN
exports.updateBookingPassengerStatus = async (req, res) => {
  try {
    const { bookingId } = req.params;
    const rawStatus = String(req.body?.status || '').trim().toUpperCase();
    const staffId = req.user.id;

    if (!['CHUA_SOAT', 'DA_SOAT', 'DA_DEN'].includes(rawStatus)) {
      return res.status(400).json({
        success: false,
        message: 'Trạng thái không hợp lệ. Chỉ chấp nhận: CHUA_SOAT, DA_SOAT, DA_DEN.'
      });
    }

    let query;
    let params;
    if (rawStatus === 'CHUA_SOAT') {
      query = `
        UPDATE tickets
        SET status = 'SAP_DI',
            is_picked_up = FALSE,
            picked_up_at = NULL,
            picked_up_by_user_id = NULL,
            is_dropped_off = FALSE,
            dropped_off_at = NULL,
            dropped_off_by_user_id = NULL
        WHERE booking_id = $1 AND status != 'DA_HUY'
        RETURNING id, ticket_code, seat_code, passenger_name,
                  is_picked_up, picked_up_at, is_dropped_off, dropped_off_at
      `;
      params = [bookingId];
    } else if (rawStatus === 'DA_SOAT') {
      query = `
        UPDATE tickets
        SET status = 'SAP_DI',
            is_picked_up = TRUE,
            picked_up_at = COALESCE(picked_up_at, CURRENT_TIMESTAMP),
            picked_up_by_user_id = COALESCE(picked_up_by_user_id, $1),
            is_dropped_off = FALSE,
            dropped_off_at = NULL,
            dropped_off_by_user_id = NULL
        WHERE booking_id = $2 AND status != 'DA_HUY'
        RETURNING id, ticket_code, seat_code, passenger_name,
                  is_picked_up, picked_up_at, is_dropped_off, dropped_off_at
      `;
      params = [staffId, bookingId];
    } else {
      query = `
        UPDATE tickets
        SET status = 'DA_DI',
            is_picked_up = TRUE,
            picked_up_at = COALESCE(picked_up_at, CURRENT_TIMESTAMP),
            picked_up_by_user_id = COALESCE(picked_up_by_user_id, $1),
            is_dropped_off = TRUE,
            dropped_off_at = COALESCE(dropped_off_at, CURRENT_TIMESTAMP),
            dropped_off_by_user_id = COALESCE(dropped_off_by_user_id, $1)
        WHERE booking_id = $2 AND status != 'DA_HUY'
        RETURNING id, ticket_code, seat_code, passenger_name,
                  is_picked_up, picked_up_at, is_dropped_off, dropped_off_at
      `;
      params = [staffId, bookingId];
    }

    const result = await db.query(query, params);
    if (result.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy vé thuộc đơn này.' });
    }

    const first = result.rows[0];
    const labelMap = {
      CHUA_SOAT: 'Chưa soát',
      DA_SOAT: 'Đã soát',
      DA_DEN: 'Đã đến'
    };

    return res.json({
      success: true,
      message: `Đã chuyển trạng thái hành khách ${first.passenger_name} sang "${labelMap[rawStatus]}".`,
      data: {
        booking_id: Number(bookingId),
        status: rawStatus,
        is_picked_up: Boolean(first.is_picked_up),
        picked_up_at: formatDateTimeVN(first.picked_up_at),
        is_dropped_off: Boolean(first.is_dropped_off),
        dropped_off_at: formatDateTimeVN(first.dropped_off_at),
        seats: result.rows.map((r) => r.seat_code)
      }
    });
  } catch (error) {
    console.error('updateBookingPassengerStatus error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi cập nhật trạng thái hành khách.' });
  }
};
