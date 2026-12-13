const db = require('../config/db');
const { releaseExpiredSeatLocks } = require('../utils/seatLock');

const getHoldMinutesByTier = () => parseInt(process.env.SEAT_HOLD_DURATION_MINUTES || '1', 10);

const getSePayConfig = () => {
  const bankCode = (process.env.SEPAY_BANK_CODE || 'MBBank').trim();
  const accountNumber = (process.env.SEPAY_ACCOUNT_NUMBER || '').trim();
  const accountName = (process.env.SEPAY_ACCOUNT_NAME || 'NGUYEN THIEN TRUNG').trim();
  const qrBaseUrl = (process.env.SEPAY_QR_BASE_URL || 'https://vietqr.app/img').trim().replace(/\/+$/, '');
  const codePrefix = (process.env.SEPAY_CODE_PREFIX || 'BK').trim().toUpperCase();
  const apiToken = (process.env.SEPAY_API_TOKEN || '').trim();
  const webhookApiKey = (process.env.SEPAY_WEBHOOK_API_KEY || '').trim();
  return { bankCode, accountNumber, accountName, qrBaseUrl, codePrefix, apiToken, webhookApiKey };
};

const buildSePayInfo = (booking) => {
  const { bankCode, accountNumber, accountName, qrBaseUrl } = getSePayConfig();
  const amount = Math.max(0, Math.round(Number(booking.total_amount || 0)));
  const transferContent = String(booking.booking_code || '').trim().toUpperCase();

  const params = new URLSearchParams({
    bank: bankCode,
    acc: accountNumber,
    amount: String(amount),
    des: transferContent,
    template: 'compact',
    showinfo: 'true',
    holder: accountName
  });
  const qrUrl = `${qrBaseUrl}?${params.toString()}`;

  return {
    bank_code: bankCode,
    account_number: accountNumber,
    account_name: accountName,
    amount,
    transfer_content: transferContent,
    qr_url: qrUrl
  };
};

// Chuẩn hóa chuỗi để so khớp mã đơn (loại bỏ dấu gạch ngang, khoảng trắng, ký tự đặc biệt do ngân hàng thay đổi)
const normalizeAlphaNum = (str) => String(str || '').toUpperCase().replace(/[^A-Z0-9]/g, '');

const parseSePayLocalDate = (dateStr) => {
  if (!dateStr) return null;
  // SePay trả về dạng "YYYY-MM-DD HH:mm:ss" theo giờ Việt Nam (UTC+7)
  const iso = String(dateStr).trim().replace(' ', 'T');
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? null : d;
};

const resolveVoucherForBooking = async (client, { userId, trip, seatCount, originalAmount, voucherCode, fallbackUser }) => {
  if (!voucherCode || !String(voucherCode).trim()) {
    return { voucherId: null, finalVoucherCode: null, discountAmount: 0 };
  }

  const codeUpper = String(voucherCode).trim().toUpperCase();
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
    throw { statusCode: 400, message: `Mã giảm giá ${codeUpper} không tồn tại hoặc đã hết hạn.` };
  }

  const v = vRes.rows[0];
  if (v.user_is_used) {
    throw { statusCode: 400, message: `Bạn đã sử dụng mã giảm giá ${v.code} trước đó.` };
  }

  if (v.category === 'MEMBERSHIP') {
    if (v.required_tier && v.required_tier !== fallbackUser.membership_tier) {
      throw { statusCode: 400, message: `Mã ${v.code} không áp dụng cho hạng thành viên hiện tại.` };
    }
    if (v.exclude_peak_holidays) {
      const peakRes = await client.query(
        `SELECT name FROM peak_holidays WHERE DATE($1::timestamp) BETWEEN start_date AND end_date LIMIT 1`,
        [trip.departure_time]
      );
      if (peakRes.rows.length > 0) {
        throw { statusCode: 400, message: `Mã ${v.code} không áp dụng vào dịp cao điểm ${peakRes.rows[0].name}.` };
      }
    }
  } else if (v.category === 'NEW_CUSTOMER') {
    const confirmedCntRes = await client.query(
      `SELECT COUNT(*)::int AS cnt FROM bookings WHERE user_id = $1 AND status = 'CONFIRMED'`,
      [userId]
    );
    const isNewCustomer = (fallbackUser.qualifying_trips_6m === 0) && (confirmedCntRes.rows[0].cnt === 0);
    if (!isNewCustomer) {
      throw { statusCode: 400, message: `Mã ${v.code} chỉ áp dụng cho khách hàng mới.` };
    }
    if (originalAmount < Number(v.min_order_amount || 0)) {
      throw { statusCode: 400, message: `Đơn hàng chưa đạt giá trị tối thiểu cho mã ${v.code}.` };
    }
  } else if (v.category === 'ORDER_CONDITION') {
    if (seatCount < Number(v.min_seat_count || 1)) {
      throw { statusCode: 400, message: `Mã ${v.code} yêu cầu đặt tối thiểu ${v.min_seat_count} ghế.` };
    }
    if (originalAmount < Number(v.min_order_amount || 0)) {
      throw { statusCode: 400, message: `Đơn hàng chưa đạt giá trị tối thiểu cho mã ${v.code}.` };
    }
  }

  let discountAmount = 0;
  if (v.discount_type === 'PERCENTAGE') {
    const raw = (originalAmount * Number(v.discount_value)) / 100.0;
    discountAmount = v.max_discount ? Math.min(raw, Number(v.max_discount)) : raw;
  } else {
    discountAmount = Number(v.discount_value);
  }
  discountAmount = Math.min(discountAmount, originalAmount);

  return {
    voucherId: v.id,
    finalVoucherCode: v.code,
    discountAmount
  };
};

// Hàm dùng chung: chốt ghế DA_DAT, đổi đơn CONFIRMED, phát hành vé QR, đánh dấu voucher & thông báo
const finalizeBookingPayment = async (
  client,
  booking,
  { paymentMethod = 'VIETQR_ONLINE', transactionId, paidAmount, vietqrPayload = null }
) => {
  const seatsRes = await client.query(
    'SELECT seat_code, seat_number FROM booking_seats WHERE booking_id = $1 ORDER BY seat_number ASC',
    [booking.id]
  );
  const seatCodes = seatsRes.rows.map((r) => r.seat_code);

  // Kiểm tra xung đột ghế (nếu hết thời gian giữ và người khác đã đặt mất)
  const currentSeats = await client.query(
    `SELECT seat_code, status, held_by_user_id
     FROM trip_seats
     WHERE trip_id = $1 AND seat_code = ANY($2::varchar[])
     FOR UPDATE`,
    [booking.trip_id, seatCodes]
  );
  const hasConflict = currentSeats.rows.some(
    (s) => s.status === 'DA_DAT' || (s.status === 'DANG_GIU' && s.held_by_user_id && s.held_by_user_id !== booking.user_id)
  );

  if (hasConflict) {
    const refundTxId = transactionId || ('REFUND_' + Date.now());
    const pendingPay = await client.query(
      `SELECT id FROM payments WHERE booking_id = $1 AND status = 'PENDING' ORDER BY id DESC LIMIT 1`,
      [booking.id]
    );
    if (pendingPay.rows.length > 0) {
      await client.query(
        `UPDATE payments SET status = 'REFUNDED', transaction_id = $1, paid_at = CURRENT_TIMESTAMP WHERE id = $2`,
        [refundTxId, pendingPay.rows[0].id]
      );
    } else {
      await client.query(
        `INSERT INTO payments (booking_id, amount, payment_method, transaction_id, status, paid_at)
         VALUES ($1, $2, $3, $4, 'REFUNDED', CURRENT_TIMESTAMP)`,
        [booking.id, paidAmount ?? booking.total_amount, paymentMethod, refundTxId]
      );
    }
    await client.query(`UPDATE bookings SET status = 'REFUNDED', updated_at = CURRENT_TIMESTAMP WHERE id = $1`, [booking.id]);
    return { conflict: true, transaction_id: refundTxId };
  }

  // Chốt ghế DA_DAT & đơn CONFIRMED
  await client.query(
    `UPDATE trip_seats
     SET status = 'DA_DAT', held_by_user_id = NULL, hold_expires_at = NULL
     WHERE trip_id = $1 AND seat_code = ANY($2::varchar[])`,
    [booking.trip_id, seatCodes]
  );
  await client.query(
    `UPDATE bookings SET status = 'CONFIRMED', updated_at = CURRENT_TIMESTAMP WHERE id = $1`,
    [booking.id]
  );

  // Ghi nhận giao dịch thành công
  const txId = transactionId || ('VQR' + Date.now());
  const finalPaidAmount = paidAmount !== undefined && paidAmount !== null ? Number(paidAmount) : Number(booking.total_amount);
  const pendingPay = await client.query(
    `SELECT id FROM payments WHERE booking_id = $1 AND status = 'PENDING' ORDER BY id DESC LIMIT 1`,
    [booking.id]
  );
  if (pendingPay.rows.length > 0) {
    await client.query(
      `UPDATE payments
       SET amount = $1,
           payment_method = $2,
           transaction_id = $3,
           vietqr_payload = COALESCE($4, vietqr_payload),
           status = 'SUCCESS',
           paid_at = CURRENT_TIMESTAMP
       WHERE id = $5`,
      [finalPaidAmount, paymentMethod, txId, vietqrPayload, pendingPay.rows[0].id]
    );
  } else {
    await client.query(
      `INSERT INTO payments (booking_id, amount, payment_method, transaction_id, vietqr_payload, status, paid_at)
       VALUES ($1, $2, $3, $4, $5, 'SUCCESS', CURRENT_TIMESTAMP)`,
      [booking.id, finalPaidAmount, paymentMethod, txId, vietqrPayload]
    );
  }

  // Sinh vé điện tử QR cho từng ghế
  const createdTickets = [];
  for (const s of seatsRes.rows) {
    const ticketCode = `TCK-${booking.id}-${s.seat_code}`;
    const qrData = JSON.stringify({
      code: ticketCode,
      booking: booking.booking_code,
      seat: s.seat_code,
      phone: booking.passenger_phone
    });
    const tkRes = await client.query(
      `INSERT INTO tickets (
         ticket_code, booking_id, passenger_name, passenger_phone,
         seat_code, seat_number, qr_code_data, is_picked_up, status
       ) VALUES ($1,$2,$3,$4,$5,$6,$7,FALSE,'SAP_DI')
       ON CONFLICT (ticket_code) DO UPDATE SET status = EXCLUDED.status
       RETURNING id AS ticket_id, ticket_code, seat_code, seat_number, qr_code_data, is_picked_up, status AS ticket_status`,
      [ticketCode, booking.id, booking.passenger_name, booking.passenger_phone, s.seat_code, s.seat_number, qrData]
    );
    createdTickets.push(tkRes.rows[0]);
  }

  // Đánh dấu voucher đã sử dụng (nếu có)
  if (booking.voucher_id) {
    await client.query(`UPDATE vouchers SET used_count = used_count + 1 WHERE id = $1`, [booking.voucher_id]);
    await client.query(
      `INSERT INTO user_vouchers (user_id, voucher_id, is_used, used_at, booking_id)
       VALUES ($1, $2, TRUE, CURRENT_TIMESTAMP, $3)
       ON CONFLICT (user_id, voucher_id)
       DO UPDATE SET is_used = TRUE, used_at = CURRENT_TIMESTAMP, booking_id = $3`,
      [booking.user_id, booking.voucher_id, booking.id]
    );
  }

  // Tạo thông báo đặt vé thành công
  await client.query(
    `INSERT INTO notifications (user_id, category_tag, title, message, is_unread, action_type, reference_id)
     VALUES ($1, 'Thanh toán thành công', $2, $3, TRUE, 'OPEN_TICKETS', $4)`,
    [
      booking.user_id,
      `Đặt vé thành công ${booking.route_name || ''}`.trim(),
      `Mã đặt chỗ ${booking.booking_code} • Ghế ${seatCodes.join(', ')} • Tổng thanh toán ${Number(booking.total_amount).toLocaleString('en-US')}đ.`,
      booking.booking_code
    ]
  );

  return {
    conflict: false,
    transaction_id: txId,
    booking_code: booking.booking_code,
    tickets: createdTickets
  };
};

// Cache ngắn (2 giây) để tránh spam SePay API vượt rate limit (3 req/s)
let cachedSePayTxList = [];
let cachedSePayFetchedAt = 0;

const fetchRecentSePayTransactions = async (forceRefresh = false) => {
  const { apiToken, accountNumber } = getSePayConfig();
  if (!apiToken || !accountNumber) return [];

  const now = Date.now();
  if (!forceRefresh && now - cachedSePayFetchedAt < 2000 && cachedSePayTxList.length > 0) {
    return cachedSePayTxList;
  }

  const endpoints = [
    `https://userapi.sepay.vn/v2/transactions?account_number=${encodeURIComponent(accountNumber)}&per_page=20`,
    `https://my.sepay.vn/userapi/transactions/list?account_number=${encodeURIComponent(accountNumber)}&limit=20`
  ];

  for (const url of endpoints) {
    try {
      const resp = await fetch(url, {
        method: 'GET',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${apiToken}`
        },
        signal: AbortSignal.timeout(6000)
      });
      if (!resp.ok) {
        console.warn(`[SePay API] ${url} -> HTTP ${resp.status}`);
        continue;
      }
      const json = await resp.json();
      const list = Array.isArray(json?.data)
        ? json.data
        : (Array.isArray(json?.transactions) ? json.transactions : []);
      cachedSePayTxList = list;
      cachedSePayFetchedAt = Date.now();
      return list;
    } catch (err) {
      console.warn(`[SePay API] Lỗi gọi ${url}:`, err.message);
    }
  }
  return cachedSePayTxList;
};

// Gọi SePay API kiểm tra giao dịch tiền vào khớp mã đơn & số tiền -> tự chốt đơn
const checkSePayApiAndConfirmBooking = async (booking, forceRefresh = false) => {
  if (!booking || booking.status !== 'PENDING_PAYMENT') return false;

  const transactions = await fetchRecentSePayTransactions(forceRefresh);
  if (!transactions || transactions.length === 0) return false;

  const targetCodeNorm = normalizeAlphaNum(booking.booking_code);
  const expectedAmount = Math.round(Number(booking.total_amount || 0));
  const bookingCreatedMs = booking.created_at ? new Date(booking.created_at).getTime() : 0;

  // Tìm giao dịch tiền vào khớp mã đơn, đủ số tiền và diễn ra từ lúc tạo đơn (trừ sai lệch đồng hồ 5 phút)
  const matchedTx = transactions.find((tx) => {
    const amtIn = Number(tx.amount_in || 0);
    if (!Number.isFinite(amtIn) || amtIn <= 0 || amtIn < expectedAmount) return false;
    if (tx.transfer_type && String(tx.transfer_type).toLowerCase() !== 'in') return false;

    const haystack = normalizeAlphaNum(
      `${tx.code || ''} ${tx.transaction_content || ''} ${tx.reference_number || ''}`
    );
    if (!haystack.includes(targetCodeNorm)) return false;

    const txDate = parseSePayLocalDate(tx.transaction_date);
    if (txDate && bookingCreatedMs > 0 && txDate.getTime() < bookingCreatedMs - 5 * 60 * 1000) {
      return false;
    }
    return true;
  });

  if (!matchedTx) return false;

  const txId = matchedTx.reference_number
    ? `SEPAY_${matchedTx.reference_number}`
    : (matchedTx.id ? `SEPAY_${matchedTx.id}` : `SEPAY_${Date.now()}`);

  const client = await db.pool.connect();
  try {
    await client.query('BEGIN');

    // Chống trùng lặp giao dịch đã dùng cho đơn khác
    const dupCheck = await client.query(
      `SELECT id, booking_id FROM payments WHERE transaction_id = $1 AND status = 'SUCCESS' LIMIT 1`,
      [txId]
    );
    if (dupCheck.rows.length > 0) {
      await client.query('COMMIT');
      return dupCheck.rows[0].booking_id === booking.id;
    }

    const lockedRes = await client.query(
      `SELECT b.*, t.departure_time, r.name AS route_name
       FROM bookings b
       JOIN trips t ON t.id = b.trip_id
       JOIN routes r ON r.id = t.route_id
       WHERE b.id = $1
       FOR UPDATE`,
      [booking.id]
    );
    if (lockedRes.rows.length === 0) {
      await client.query('COMMIT');
      return false;
    }
    const lockedBooking = lockedRes.rows[0];
    if (lockedBooking.status === 'CONFIRMED') {
      await client.query('COMMIT');
      return true;
    }
    if (lockedBooking.status !== 'PENDING_PAYMENT') {
      await client.query('COMMIT');
      return false;
    }

    const fin = await finalizeBookingPayment(client, lockedBooking, {
      paymentMethod: 'VIETQR_ONLINE',
      transactionId: txId,
      paidAmount: Number(matchedTx.amount_in),
      vietqrPayload: JSON.stringify({
        source: 'SEPAY_API',
        sepay_id: matchedTx.id || null,
        bank: matchedTx.bank_brand_name || null,
        reference_number: matchedTx.reference_number || null,
        transaction_date: matchedTx.transaction_date || null,
        content: matchedTx.transaction_content || null
      })
    });

    await client.query('COMMIT');
    if (!fin.conflict) {
      console.log(
        `[SePay API] Tự động xác nhận đơn ${lockedBooking.booking_code} • ${matchedTx.amount_in}đ • tx=${txId}`
      );
      return true;
    }
    return false;
  } catch (err) {
    await client.query('ROLLBACK');
    console.error('[SePay API] Lỗi chốt đơn:', err);
    return false;
  } finally {
    client.release();
  }
};

// ============================================================================
// 1. KHỞI TẠO / CẬP NHẬT MÃ VIETQR SEPAY CHO ĐƠN ĐẶT VÉ
// ============================================================================
exports.prepareSePayPayment = async (req, res) => {
  const client = await db.pool.connect();
  try {
    await releaseExpiredSeatLocks();
    const userId = req.user.id;
    const {
      booking_id,
      trip_id,
      pickup_stop_id,
      dropoff_stop_id,
      seat_codes,
      passenger_name,
      passenger_phone,
      passenger_email,
      passenger_note,
      voucher_code
    } = req.body || {};

    await client.query('BEGIN');

    // Trường hợp 1: Khách đổi voucher trên màn hình thanh toán -> cập nhật số tiền & mã QR của đơn PENDING hiện tại
    if (booking_id) {
      const existingRes = await client.query(
        `SELECT b.*, t.departure_time, t.price::float AS trip_price, r.name AS route_name
         FROM bookings b
         JOIN trips t ON t.id = b.trip_id
         JOIN routes r ON r.id = t.route_id
         WHERE b.id = $1 AND b.user_id = $2
         FOR UPDATE`,
        [booking_id, userId]
      );

      if (existingRes.rows.length > 0 && existingRes.rows[0].status === 'PENDING_PAYMENT') {
        const existing = existingRes.rows[0];
        const seatsRes = await client.query(
          'SELECT seat_code FROM booking_seats WHERE booking_id = $1 ORDER BY seat_number ASC',
          [existing.id]
        );
        const seatCodes = seatsRes.rows.map((r) => r.seat_code);

        const userRes = await client.query(
          'SELECT membership_tier, qualifying_trips_6m FROM users WHERE id = $1',
          [userId]
        );
        const fallbackUser = userRes.rows[0] || { membership_tier: 'CHUA_XEP_HANG', qualifying_trips_6m: 0 };

        const originalAmount = Number(existing.original_amount);
        const { voucherId, finalVoucherCode, discountAmount } = await resolveVoucherForBooking(client, {
          userId,
          trip: { departure_time: existing.departure_time },
          seatCount: seatCodes.length,
          originalAmount,
          voucherCode: voucher_code,
          fallbackUser
        });

        const totalAmount = Math.max(0, originalAmount - discountAmount);
        const updRes = await client.query(
          `UPDATE bookings
           SET voucher_id = $1, voucher_code = $2, discount_amount = $3, total_amount = $4, updated_at = CURRENT_TIMESTAMP
           WHERE id = $5
           RETURNING *`,
          [voucherId, finalVoucherCode, discountAmount, totalAmount, existing.id]
        );
        const updatedBooking = { ...updRes.rows[0], route_name: existing.route_name };
        const sepay = buildSePayInfo(updatedBooking);

        await client.query(
          `UPDATE payments
           SET amount = $1, vietqr_payload = $2
           WHERE booking_id = $3 AND status = 'PENDING'`,
          [totalAmount, sepay.qr_url, existing.id]
        );

        let tickets = [];
        if (totalAmount === 0) {
          const fin = await finalizeBookingPayment(client, updatedBooking, {
            paymentMethod: 'VIETQR_ONLINE',
            transactionId: 'VOUCHER_FREE_' + Date.now(),
            paidAmount: 0,
            vietqrPayload: sepay.qr_url
          });
          if (!fin.conflict) {
            updatedBooking.status = 'CONFIRMED';
            tickets = fin.tickets;
          }
        }

        await client.query('COMMIT');
        return res.json({
          success: true,
          message: 'Đã cập nhật mã VietQR theo voucher mới.',
          data: {
            booking: {
              id: updatedBooking.id,
              booking_code: updatedBooking.booking_code,
              trip_id: updatedBooking.trip_id,
              original_amount: Number(updatedBooking.original_amount),
              discount_amount: Number(updatedBooking.discount_amount),
              total_amount: Number(updatedBooking.total_amount),
              voucher_code: updatedBooking.voucher_code,
              status: updatedBooking.status
            },
            seat_codes: seatCodes,
            sepay,
            tickets
          }
        });
      }
    }

    // Trường hợp 2: Khởi tạo đơn PENDING_PAYMENT mới + mã QR VietQR SePay
    const normalizedSeats = (seat_codes || []).map((s) => String(s).trim().toUpperCase()).filter(Boolean);
    if (!trip_id || normalizedSeats.length === 0) {
      await client.query('ROLLBACK');
      return res.status(400).json({ success: false, message: 'Vui lòng cung cấp chuyến xe và danh sách ghế.' });
    }

    const tripRes = await client.query(
      `SELECT t.id, t.route_id, t.price::float, t.status, t.departure_time, r.name AS route_name
       FROM trips t
       JOIN routes r ON r.id = t.route_id
       WHERE t.id = $1`,
      [trip_id]
    );
    if (tripRes.rows.length === 0) {
      await client.query('ROLLBACK');
      return res.status(404).json({ success: false, message: 'Chuyến xe không tồn tại.' });
    }
    const trip = tripRes.rows[0];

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

    const userRes = await client.query(
      'SELECT name, phone, email, membership_tier, qualifying_trips_6m FROM users WHERE id = $1',
      [userId]
    );
    const fallbackUser = userRes.rows[0] || { membership_tier: 'CHUA_XEP_HANG', qualifying_trips_6m: 0 };

    const holdMinutes = getHoldMinutesByTier(fallbackUser.membership_tier);
    const holdUntil = new Date(Date.now() + holdMinutes * 60 * 1000);
    await client.query(
      `UPDATE trip_seats
       SET status = 'DANG_GIU', held_by_user_id = $1, hold_expires_at = $2
       WHERE trip_id = $3 AND seat_code = ANY($4::varchar[])`,
      [userId, holdUntil, trip_id, normalizedSeats]
    );

    const originalAmount = Number(trip.price) * normalizedSeats.length;
    const { voucherId, finalVoucherCode, discountAmount } = await resolveVoucherForBooking(client, {
      userId,
      trip,
      seatCount: normalizedSeats.length,
      originalAmount,
      voucherCode: voucher_code,
      fallbackUser
    });

    const totalAmount = Math.max(0, originalAmount - discountAmount);
    const { codePrefix } = getSePayConfig();
    const bookingCode = codePrefix + Date.now().toString().slice(-8);

    const bookingInsert = await client.query(
      `INSERT INTO bookings (
         booking_code, user_id, trip_id, pickup_stop_id, dropoff_stop_id,
         passenger_name, passenger_phone, passenger_email, passenger_note,
         original_amount, voucher_id, voucher_code, discount_amount, total_amount,
         channel, status
       ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,'ONLINE','PENDING_PAYMENT')
       RETURNING *`,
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
    const newBooking = { ...bookingInsert.rows[0], route_name: trip.route_name };

    for (const s of seatsRes.rows) {
      await client.query(
        'INSERT INTO booking_seats (booking_id, seat_code, seat_number) VALUES ($1, $2, $3)',
        [newBooking.id, s.seat_code, s.seat_number]
      );
    }

    const sepay = buildSePayInfo(newBooking);

    await client.query(
      `INSERT INTO payments (booking_id, amount, payment_method, vietqr_payload, status)
       VALUES ($1, $2, 'VIETQR_ONLINE', $3, 'PENDING')`,
      [newBooking.id, totalAmount, sepay.qr_url]
    );

    let tickets = [];
    if (totalAmount === 0) {
      const fin = await finalizeBookingPayment(client, newBooking, {
        paymentMethod: 'VIETQR_ONLINE',
        transactionId: 'VOUCHER_FREE_' + Date.now(),
        paidAmount: 0,
        vietqrPayload: sepay.qr_url
      });
      if (!fin.conflict) {
        newBooking.status = 'CONFIRMED';
        tickets = fin.tickets;
      }
    }

    await client.query('COMMIT');
    return res.status(201).json({
      success: true,
      message: 'Đã tạo mã VietQR thanh toán.',
      data: {
        booking: {
          id: newBooking.id,
          booking_code: newBooking.booking_code,
          trip_id: newBooking.trip_id,
          original_amount: Number(newBooking.original_amount),
          discount_amount: Number(newBooking.discount_amount),
          total_amount: Number(newBooking.total_amount),
          voucher_code: newBooking.voucher_code,
          status: newBooking.status
        },
        seat_codes: normalizedSeats,
        sepay,
        tickets
      }
    });
  } catch (error) {
    await client.query('ROLLBACK');
    if (error.statusCode) {
      return res.status(error.statusCode).json({ success: false, message: error.message });
    }
    console.error('prepareSePayPayment error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi máy chủ khi khởi tạo mã QR thanh toán.' });
  } finally {
    client.release();
  }
};

// ============================================================================
// 2. APP ANDROID TỰ ĐỘNG KIỂM TRA TRẠNG THÁI CHUYỂN KHOẢN (GỌI SEPAY API + DB)
// ============================================================================
exports.getSePayBookingStatus = async (req, res) => {
  try {
    const bookingId = parseInt(req.params.bookingId, 10);
    if (!Number.isInteger(bookingId) || bookingId <= 0) {
      return res.status(400).json({ success: false, message: 'Mã đơn không hợp lệ.' });
    }
    const forceRefresh = req.query.force === '1' || req.query.force === 'true';

    const fetchBookingRow = async () => {
      const r = await db.query(
        `SELECT b.*,
                p.status AS payment_status,
                p.transaction_id,
                p.paid_at
         FROM bookings b
         LEFT JOIN LATERAL (
           SELECT status, transaction_id, paid_at
           FROM payments
           WHERE booking_id = b.id
           ORDER BY id DESC
           LIMIT 1
         ) p ON TRUE
         WHERE b.id = $1 AND b.user_id = $2`,
        [bookingId, req.user.id]
      );
      return r.rows[0] || null;
    };

    let booking = await fetchBookingRow();
    if (!booking) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy đơn đặt vé.' });
    }

    // Nếu đơn vẫn đang PENDING_PAYMENT -> chủ động kiểm tra lịch sử giao dịch từ SePay API
    if (booking.status === 'PENDING_PAYMENT') {
      const justConfirmed = await checkSePayApiAndConfirmBooking(booking, forceRefresh);
      if (justConfirmed) {
        booking = await fetchBookingRow();
      }
    }

    const sepay = buildSePayInfo(booking);

    let tickets = [];
    if (booking.status === 'CONFIRMED') {
      const tkRes = await db.query(
        `SELECT id AS ticket_id, ticket_code, seat_code, seat_number, qr_code_data, is_picked_up, status AS ticket_status
         FROM tickets
         WHERE booking_id = $1
         ORDER BY seat_number ASC`,
        [booking.id]
      );
      tickets = tkRes.rows;
    }

    return res.json({
      success: true,
      data: {
        booking_id: booking.id,
        booking_code: booking.booking_code,
        status: booking.status,
        is_paid: booking.status === 'CONFIRMED',
        original_amount: Number(booking.original_amount),
        discount_amount: Number(booking.discount_amount),
        total_amount: Number(booking.total_amount),
        voucher_code: booking.voucher_code,
        payment_status: booking.payment_status || 'PENDING',
        transaction_id: booking.transaction_id || null,
        paid_at: booking.paid_at || null,
        sepay,
        tickets
      }
    });
  } catch (error) {
    console.error('getSePayBookingStatus error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi kiểm tra trạng thái thanh toán.' });
  }
};

// ============================================================================
// 3. HỦY ĐƠN CHỜ THANH TOÁN KHI KHÁCH THOÁT HOẶC HẾT GIỜ GIỮ GHẾ
// ============================================================================
exports.cancelPendingSePayBooking = async (req, res) => {
  const client = await db.pool.connect();
  try {
    const bookingId = parseInt(req.params.bookingId, 10);
    if (!Number.isInteger(bookingId) || bookingId <= 0) {
      return res.status(400).json({ success: false, message: 'Mã đơn không hợp lệ.' });
    }

    await client.query('BEGIN');
    const bRes = await client.query(
      `SELECT id, trip_id, user_id, status FROM bookings WHERE id = $1 AND user_id = $2 FOR UPDATE`,
      [bookingId, req.user.id]
    );
    if (bRes.rows.length === 0) {
      await client.query('ROLLBACK');
      return res.status(404).json({ success: false, message: 'Không tìm thấy đơn đặt vé.' });
    }
    const booking = bRes.rows[0];
    if (booking.status !== 'PENDING_PAYMENT') {
      await client.query('ROLLBACK');
      return res.json({ success: true, message: 'Đơn không ở trạng thái chờ thanh toán.', data: { status: booking.status } });
    }

    const seatsRes = await client.query('SELECT seat_code FROM booking_seats WHERE booking_id = $1', [booking.id]);
    const seatCodes = seatsRes.rows.map((r) => r.seat_code);
    if (seatCodes.length > 0) {
      await client.query(
        `UPDATE trip_seats
         SET status = 'TRONG', held_by_user_id = NULL, hold_expires_at = NULL
         WHERE trip_id = $1 AND seat_code = ANY($2::varchar[]) AND status = 'DANG_GIU' AND held_by_user_id = $3`,
        [booking.trip_id, seatCodes, req.user.id]
      );
    }

    await client.query(`UPDATE bookings SET status = 'CANCELLED', updated_at = CURRENT_TIMESTAMP WHERE id = $1`, [booking.id]);
    await client.query(`UPDATE payments SET status = 'FAILED' WHERE booking_id = $1 AND status = 'PENDING'`, [booking.id]);

    await client.query('COMMIT');
    return res.json({ success: true, message: 'Đã hủy đơn chờ thanh toán và trả ghế về trống.' });
  } catch (error) {
    await client.query('ROLLBACK');
    console.error('cancelPendingSePayBooking error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi hủy đơn chờ thanh toán.' });
  } finally {
    client.release();
  }
};

// ============================================================================
// 4. WEBHOOK SEPAY (Hỗ trợ song song nếu sau này cấu hình thêm Webhook)
// ============================================================================
exports.handleSePayWebhook = async (req, res) => {
  const { webhookApiKey, codePrefix } = getSePayConfig();

  if (webhookApiKey) {
    const authHeader = String(req.headers['authorization'] || '').trim();
    const matched = authHeader.match(/^(?:Apikey|Bearer)\s+(.+)$/i);
    const incomingKey = matched ? matched[1].trim() : '';
    if (!incomingKey || incomingKey !== webhookApiKey) {
      console.warn('[SePay Webhook] Rejected invalid API key.');
      return res.status(401).json({ success: false, message: 'Invalid SePay Webhook API Key.' });
    }
  }

  const payload = req.body || {};
  const {
    id: sepayId,
    gateway,
    accountNumber,
    code,
    content,
    description,
    transferType,
    transferAmount,
    referenceCode
  } = payload;

  if (String(transferType || '').toLowerCase() !== 'in') {
    return res.status(200).json({ success: true, ignored: true, reason: 'not_incoming_transfer' });
  }

  const amountNum = Number(transferAmount || 0);
  if (!Number.isFinite(amountNum) || amountNum <= 0) {
    return res.status(200).json({ success: true, ignored: true, reason: 'invalid_amount' });
  }

  const txId = referenceCode
    ? `SEPAY_${referenceCode}`
    : (sepayId ? `SEPAY_${sepayId}` : `SEPAY_${Date.now()}`);

  const escapedPrefix = codePrefix.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const codeRegex = new RegExp(`(${escapedPrefix}\\d{6,12})`, 'i');
  const candidates = [code, content, description].filter(Boolean).map((s) => String(s));
  let extractedBookingCode = null;
  for (const text of candidates) {
    const m = text.match(codeRegex);
    if (m && m[1]) {
      extractedBookingCode = m[1].toUpperCase();
      break;
    }
  }

  if (!extractedBookingCode) {
    return res.status(200).json({ success: true, matched: false });
  }

  const client = await db.pool.connect();
  try {
    await client.query('BEGIN');

    const dupCheck = await client.query(
      `SELECT id FROM payments WHERE transaction_id = $1 AND status = 'SUCCESS' LIMIT 1`,
      [txId]
    );
    if (dupCheck.rows.length > 0) {
      await client.query('COMMIT');
      return res.status(200).json({ success: true, duplicate: true, transaction_id: txId });
    }

    const bookingRes = await client.query(
      `SELECT b.*, t.departure_time, r.name AS route_name
       FROM bookings b
       JOIN trips t ON t.id = b.trip_id
       JOIN routes r ON r.id = t.route_id
       WHERE UPPER(b.booking_code) = $1
       FOR UPDATE`,
      [extractedBookingCode]
    );
    if (bookingRes.rows.length === 0) {
      await client.query('COMMIT');
      return res.status(200).json({ success: true, matched: false, booking_code: extractedBookingCode });
    }

    const booking = bookingRes.rows[0];
    if (booking.status === 'CONFIRMED') {
      await client.query('COMMIT');
      return res.status(200).json({ success: true, already_confirmed: true, booking_code: booking.booking_code });
    }
    if (booking.status !== 'PENDING_PAYMENT') {
      await client.query('COMMIT');
      return res.status(200).json({ success: true, skipped: true, booking_status: booking.status });
    }

    const expectedAmount = Math.round(Number(booking.total_amount));
    if (amountNum < expectedAmount) {
      await client.query('COMMIT');
      return res.status(200).json({ success: true, underpaid: true, received: amountNum, expected: expectedAmount });
    }

    const fin = await finalizeBookingPayment(client, booking, {
      paymentMethod: 'VIETQR_ONLINE',
      transactionId: txId,
      paidAmount: amountNum,
      vietqrPayload: JSON.stringify({
        source: 'SEPAY_WEBHOOK',
        gateway: gateway || null,
        accountNumber: accountNumber || null,
        referenceCode: referenceCode || null,
        content: content || null
      })
    });

    await client.query('COMMIT');
    return res.status(200).json({
      success: true,
      matched: true,
      booking_code: booking.booking_code,
      transaction_id: fin.transaction_id
    });
  } catch (error) {
    await client.query('ROLLBACK');
    console.error('handleSePayWebhook error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi máy chủ khi xử lý Webhook SePay.' });
  } finally {
    client.release();
  }
};

// ============================================================================
// 5. THANH TOÁN SANDBOX / MÔ PHỎNG (Giữ lại để tương thích ngược)
// ============================================================================
exports.processSandboxPayment = async (req, res) => {
  try {
    const { booking_id, action = 'SUCCESS', payment_method = 'VIETQR_ONLINE' } = req.body;
    const userId = req.user.id;

    const client = await db.pool.connect();
    try {
      await client.query('BEGIN');

      const bookingRes = await client.query(
        `SELECT b.*, t.departure_time, r.name AS route_name
         FROM bookings b
         JOIN trips t ON b.trip_id = t.id
         JOIN routes r ON t.route_id = r.id
         WHERE b.id = $1 AND b.user_id = $2
         FOR UPDATE`,
        [booking_id, userId]
      );
      if (bookingRes.rows.length === 0) {
        await client.query('ROLLBACK');
        return res.status(404).json({ success: false, message: 'Đơn đặt vé không tồn tại.' });
      }
      const booking = bookingRes.rows[0];

      if (booking.status === 'CONFIRMED') {
        await client.query('ROLLBACK');
        return res.status(400).json({ success: false, message: 'Đơn vé này đã được thanh toán trước đó.' });
      }

      const seatsRes = await client.query(
        'SELECT seat_code, seat_number FROM booking_seats WHERE booking_id = $1 ORDER BY seat_number ASC',
        [booking.id]
      );
      const seatCodes = seatsRes.rows.map((r) => r.seat_code);

      if (action === 'FAIL') {
        await client.query(
          `UPDATE trip_seats
           SET status = 'TRONG', held_by_user_id = NULL, hold_expires_at = NULL
           WHERE trip_id = $1 AND seat_code = ANY($2::varchar[]) AND held_by_user_id = $3`,
          [booking.trip_id, seatCodes, userId]
        );
        await client.query(`UPDATE bookings SET status = 'CANCELLED', updated_at = CURRENT_TIMESTAMP WHERE id = $1`, [booking.id]);
        await client.query(
          `INSERT INTO payments (booking_id, amount, payment_method, transaction_id, status)
           VALUES ($1, $2, $3, $4, 'FAILED')`,
          [booking.id, booking.total_amount, payment_method, 'TX_FAIL_' + Date.now()]
        );
        await client.query('COMMIT');
        return res.json({
          success: false,
          message: 'Thanh toán không thành công. Ghế đã được hoàn trả về trạng thái trống.'
        });
      }

      const fin = await finalizeBookingPayment(client, booking, {
        paymentMethod: payment_method,
        transactionId: 'VQR' + Date.now(),
        paidAmount: booking.total_amount
      });

      await client.query('COMMIT');

      if (fin.conflict) {
        return res.status(409).json({
          success: false,
          message: 'Ghế đã có hành khách khác đặt do hết thời gian giữ chỗ. Hệ thống đã tự động hoàn tiền cho bạn.'
        });
      }

      return res.json({
        success: true,
        message: 'Thanh toán thành công! Vé điện tử đã được phát hành.',
        data: {
          transaction_id: fin.transaction_id,
          booking_code: fin.booking_code,
          tickets: fin.tickets
        }
      });
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
    }
  } catch (error) {
    console.error('processSandboxPayment error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi máy chủ khi xử lý thanh toán.' });
  }
};
