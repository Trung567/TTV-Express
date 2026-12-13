const db = require('../config/db');

const TIER_INFO = {
  CHUA_XEP_HANG: {
    display_name: 'Chưa xếp hạng',
    hold_minutes: 1,
    min_trips: 0,
    next_tier: 'BAC',
    next_tier_trips: 5
  },
  BAC: {
    display_name: 'Hạng Bạc',
    hold_minutes: 1,
    min_trips: 5,
    next_tier: 'VANG',
    next_tier_trips: 12
  },
  VANG: {
    display_name: 'Hạng Vàng',
    hold_minutes: 1,
    min_trips: 12,
    next_tier: 'KIM_CUONG',
    next_tier_trips: 24
  },
  KIM_CUONG: {
    display_name: 'Hạng Kim Cương',
    hold_minutes: 1,
    min_trips: 24,
    next_tier: null,
    next_tier_trips: null
  }
};

const calculateDiscount = (voucher, orderAmount) => {
  if (orderAmount <= 0) return 0;
  const val = Number(voucher.discount_value || 0);
  if (voucher.discount_type === 'PERCENTAGE') {
    const raw = (orderAmount * val) / 100.0;
    const capped = voucher.max_discount ? Math.min(raw, Number(voucher.max_discount)) : raw;
    return Math.min(capped, orderAmount);
  }
  return Math.min(val, orderAmount);
};

const formatDateDMY = (dateVal) => {
  const d = new Date(dateVal);
  return `${String(d.getDate()).padStart(2, '0')}/${String(d.getMonth() + 1).padStart(2, '0')}/${d.getFullYear()}`;
};

// Lấy danh sách voucher khả dụng + điều kiện cho trang thanh toán
exports.getAvailableVouchers = async (req, res) => {
  try {
    const userId = req.user.id;
    const orderAmount = parseFloat(req.query.order_amount || '0');
    const seatCount = parseInt(req.query.seat_count || '1', 10);
    const departureDate = req.query.departure_date || null; // YYYY-MM-DD

    const userRes = await db.query(
      'SELECT membership_tier, qualifying_trips_6m FROM users WHERE id = $1',
      [userId]
    );
    const user = userRes.rows[0] || { membership_tier: 'CHUA_XEP_HANG', qualifying_trips_6m: 0 };

    // Kiểm tra có phải khách hàng mới không (0 chuyến & chưa từng có đơn CONFIRMED)
    const bookingCountRes = await db.query(
      `SELECT COUNT(*)::int AS cnt FROM bookings WHERE user_id = $1 AND status = 'CONFIRMED'`,
      [userId]
    );
    const isNewCustomer = (user.qualifying_trips_6m === 0) && (bookingCountRes.rows[0].cnt === 0);

    // Kiểm tra ngày lễ cao điểm nếu có departure_date
    let peakHolidayName = null;
    if (departureDate) {
      const peakRes = await db.query(
        `SELECT name FROM peak_holidays WHERE $1::date BETWEEN start_date AND end_date LIMIT 1`,
        [departureDate]
      );
      if (peakRes.rows.length > 0) {
        peakHolidayName = peakRes.rows[0].name;
      }
    }

    // Lấy toàn bộ voucher active còn hạn kèm trạng thái user_vouchers
    const vouchersRes = await db.query(
      `SELECT v.*,
              uv.is_used AS user_is_used
       FROM vouchers v
       LEFT JOIN user_vouchers uv ON uv.voucher_id = v.id AND uv.user_id = $1
       WHERE v.is_active = TRUE
         AND CURRENT_DATE BETWEEN v.valid_from AND v.valid_to
         AND v.used_count < v.max_usage
       ORDER BY v.id ASC`,
      [userId]
    );

    const options = [];
    for (const v of vouchersRes.rows) {
      // Với voucher hạng thành viên: chỉ hiện các voucher đúng hạng của người dùng và chưa dùng
      if (v.category === 'MEMBERSHIP') {
        if (v.required_tier !== user.membership_tier) continue;
        if (v.user_is_used) continue;
      }

      let isEligible = true;
      let ineligibleReason = null;

      if (v.category === 'MEMBERSHIP') {
        if (v.exclude_peak_holidays && peakHolidayName) {
          isEligible = false;
          ineligibleReason = `Không áp dụng cao điểm ${peakHolidayName}`;
        }
      } else if (v.user_is_used) {
        isEligible = false;
        ineligibleReason = 'Bạn đã sử dụng mã giảm giá này trước đó';
      } else if (v.category === 'NEW_CUSTOMER') {
        if (!isNewCustomer) {
          isEligible = false;
          ineligibleReason = 'Chỉ áp dụng cho tài khoản khách mới';
        } else if (orderAmount < Number(v.min_order_amount || 0)) {
          isEligible = false;
          const missing = Number(v.min_order_amount) - orderAmount;
          ineligibleReason = `Cần thêm ${missing.toLocaleString('en-US')}đ để áp dụng`;
        }
      } else if (v.category === 'ORDER_CONDITION') {
        const minOrder = Number(v.min_order_amount || 0);
        const minSeats = Number(v.min_seat_count || 1);
        if (seatCount < minSeats) {
          isEligible = false;
          ineligibleReason = `Cần đặt thêm ${minSeats - seatCount} ghế để đủ điều kiện`;
        } else if (orderAmount < minOrder) {
          isEligible = false;
          const missing = minOrder - orderAmount;
          ineligibleReason = `Cần thêm ${missing.toLocaleString('en-US')}đ để áp dụng`;
        }
      }

      const discountAmount = calculateDiscount(v, orderAmount);
      options.push({
        id: String(v.id),
        voucher_id: v.id,
        code: v.code,
        title: v.title,
        condition_text: v.category === 'MEMBERSHIP'
          ? `${TIER_INFO[user.membership_tier]?.display_name || 'Thành viên'} • Đơn từ 01 vé • HSD: ${formatDateDMY(v.valid_from)} - ${formatDateDMY(v.valid_to)}`
          : v.description,
        category: v.category,
        discount_type: v.discount_type,
        discount_value: Number(v.discount_value),
        max_discount: v.max_discount ? Number(v.max_discount) : null,
        discount_amount: discountAmount,
        is_eligible: isEligible,
        ineligible_reason: ineligibleReason,
        valid_period_text: `${formatDateDMY(v.valid_from)} - ${formatDateDMY(v.valid_to)}`
      });
    }

    // Sắp xếp: đủ điều kiện lên đầu, mức giảm cao nhất lên đầu
    options.sort((a, b) => {
      if (a.is_eligible !== b.is_eligible) return a.is_eligible ? -1 : 1;
      return b.discount_amount - a.discount_amount;
    });

    return res.json({
      success: true,
      data: {
        membership_tier: user.membership_tier,
        peak_holiday_name: peakHolidayName,
        vouchers: options
      }
    });
  } catch (error) {
    console.error('getAvailableVouchers error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải danh sách voucher.' });
  }
};

// Thông tin hạng thành viên & kho ưu đãi cá nhân
exports.getMyMembership = async (req, res) => {
  try {
    const userId = req.user.id;
    const userRes = await db.query(
      'SELECT id, name, phone, membership_tier, qualifying_trips_6m FROM users WHERE id = $1',
      [userId]
    );
    if (userRes.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy người dùng.' });
    }
    const u = userRes.rows[0];
    const info = TIER_INFO[u.membership_tier] || TIER_INFO.CHUA_XEP_HANG;

    const vouchersRes = await db.query(
      `SELECT v.id, v.code, v.title, v.description, v.discount_type,
              v.discount_value::float, v.max_discount::float,
              v.required_tier, v.valid_from, v.valid_to,
              COALESCE(uv.is_used, FALSE) AS is_used
       FROM vouchers v
       LEFT JOIN user_vouchers uv ON uv.voucher_id = v.id AND uv.user_id = $1
       WHERE v.category = 'MEMBERSHIP'
         AND v.required_tier = $2
         AND v.is_active = TRUE
       ORDER BY v.id ASC`,
      [userId, u.membership_tier]
    );

    // Lịch sử sử dụng voucher thật kèm số tiền tiết kiệm thực tế từ bảng bookings
    const usageRes = await db.query(
      `SELECT uv.voucher_id, v.code, v.title, v.category,
              uv.used_at,
              COALESCE(b.discount_amount, v.discount_value)::float AS saved_amount,
              b.booking_code
       FROM user_vouchers uv
       JOIN vouchers v ON v.id = uv.voucher_id
       LEFT JOIN bookings b ON b.id = uv.booking_id
       WHERE uv.user_id = $1 AND uv.is_used = TRUE
       ORDER BY COALESCE(uv.used_at, uv.assigned_at) DESC`,
      [userId]
    );

    const usageHistory = usageRes.rows.map((r) => ({
      voucher_id: String(r.voucher_id),
      voucher_code: r.code,
      voucher_title: r.title,
      saved_amount: Number(r.saved_amount || 0),
      used_date: r.used_at ? formatDateDMY(r.used_at) : formatDateDMY(new Date()),
      booking_code: r.booking_code || null
    }));
    const totalSavedAmount = usageHistory.reduce((sum, item) => sum + item.saved_amount, 0);

    const holidaysRes = await db.query(
      'SELECT name, start_date, end_date FROM peak_holidays ORDER BY start_date ASC'
    );

    return res.json({
      success: true,
      data: {
        tier: u.membership_tier,
        tier_display_name: info.display_name,
        qualifying_trips_6m: u.qualifying_trips_6m,
        hold_minutes: info.hold_minutes,
        next_tier: info.next_tier,
        trips_to_next_tier: info.next_tier_trips ? Math.max(0, info.next_tier_trips - u.qualifying_trips_6m) : 0,
        total_saved_amount: totalSavedAmount,
        total_used_vouchers: usageHistory.length,
        usage_history: usageHistory,
        vouchers: vouchersRes.rows.map((v) => ({
          id: String(v.id),
          code: v.code,
          title: v.title,
          subtitle: v.description,
          discount_type: v.discount_type,
          discount_value: v.discount_value,
          max_discount: v.max_discount,
          tier: v.required_tier,
          valid_period_text: `${formatDateDMY(v.valid_from)} - ${formatDateDMY(v.valid_to)}`,
          is_used: v.is_used
        })),
        peak_holidays: holidaysRes.rows
      }
    });
  } catch (error) {
    console.error('getMyMembership error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải thông tin hạng thành viên.' });
  }
};
