const db = require('../config/db');

const formatRelativeTime = (dateVal) => {
  const diffMin = Math.max(1, Math.floor((Date.now() - new Date(dateVal).getTime()) / 60000));
  if (diffMin < 60) return `${diffMin} phút trước`;
  const diffHours = Math.floor(diffMin / 60);
  if (diffHours < 24) return `${diffHours} giờ trước`;
  const diffDays = Math.floor(diffHours / 24);
  return `${diffDays} ngày trước`;
};

const formatDateDMY = (dateVal) => {
  const d = new Date(dateVal);
  return `${String(d.getDate()).padStart(2, '0')}/${String(d.getMonth() + 1).padStart(2, '0')}/${d.getFullYear()}`;
};

// ===================== THÔNG BÁO =====================
exports.getNotifications = async (req, res) => {
  try {
    const result = await db.query(
      `SELECT id, category_tag, title, message, is_unread, action_type, reference_id, created_at
       FROM notifications
       WHERE user_id = $1
       ORDER BY created_at DESC
       LIMIT 50`,
      [req.user.id]
    );
    const data = result.rows.map((n) => ({
      id: String(n.id),
      time_label: formatRelativeTime(n.created_at),
      category_tag: n.category_tag,
      title: n.title,
      message: n.message,
      is_unread: Boolean(n.is_unread),
      action_type: n.action_type || 'NONE',
      reference_id: n.reference_id
    }));
    return res.json({ success: true, data });
  } catch (error) {
    console.error('getNotifications error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải thông báo.' });
  }
};

exports.markNotificationRead = async (req, res) => {
  try {
    await db.query(
      `UPDATE notifications SET is_unread = FALSE WHERE id = $1 AND user_id = $2`,
      [req.params.id, req.user.id]
    );
    return res.json({ success: true, message: 'Đã đánh dấu đã đọc.' });
  } catch (error) {
    return res.status(500).json({ success: false, message: 'Lỗi khi cập nhật thông báo.' });
  }
};

exports.markAllNotificationsRead = async (req, res) => {
  try {
    await db.query(
      `UPDATE notifications SET is_unread = FALSE WHERE user_id = $1 AND is_unread = TRUE`,
      [req.user.id]
    );
    return res.json({ success: true, message: 'Đã đánh dấu tất cả là đã đọc.' });
  } catch (error) {
    return res.status(500).json({ success: false, message: 'Lỗi khi cập nhật thông báo.' });
  }
};

// ===================== ĐÁNH GIÁ TÀI XẾ / PHỤ XE =====================
const upsertReview = async (tripId, ticketId, customerId, staffId, staffRole, rating, comment) => {
  const existing = await db.query(
    `SELECT id FROM trip_reviews
     WHERE ticket_id = $1 AND customer_id = $2 AND staff_role = $3
     LIMIT 1`,
    [ticketId, customerId, staffRole]
  );
  if (existing.rows.length > 0) {
    await db.query(
      `UPDATE trip_reviews
       SET rating = $1, comment = $2, created_at = CURRENT_TIMESTAMP
       WHERE id = $3`,
      [rating, comment || '', existing.rows[0].id]
    );
  } else {
    await db.query(
      `INSERT INTO trip_reviews (trip_id, ticket_id, customer_id, staff_id, staff_role, rating, comment)
       VALUES ($1, $2, $3, $4, $5, $6, $7)`,
      [tripId, ticketId, customerId, staffId, staffRole, rating, comment || '']
    );
  }
};

exports.submitReview = async (req, res) => {
  try {
    const customerId = req.user.id;
    const { ticket_id, driver_rating, driver_comment, assistant_rating, assistant_comment } = req.body;

    if (!ticket_id) {
      return res.status(400).json({ success: false, message: 'Thiếu mã vé để đánh giá.' });
    }

    const tkRes = await db.query(
      `SELECT tk.id AS ticket_id, b.trip_id, t.driver_id, t.assistant_id
       FROM tickets tk
       JOIN bookings b ON tk.booking_id = b.id
       JOIN trips t ON b.trip_id = t.id
       WHERE tk.id = $1 AND b.user_id = $2`,
      [ticket_id, customerId]
    );
    if (tkRes.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy vé hợp lệ để đánh giá.' });
    }
    const { trip_id, driver_id, assistant_id } = tkRes.rows[0];

    if (driver_rating && driver_id) {
      await upsertReview(trip_id, ticket_id, customerId, driver_id, 'TAI_XE', driver_rating, driver_comment);
    }
    if (assistant_rating && assistant_id) {
      await upsertReview(trip_id, ticket_id, customerId, assistant_id, 'PHU_XE', assistant_rating, assistant_comment);
    }

    return res.status(201).json({ success: true, message: 'Cảm ơn bạn đã gửi đánh giá chuyến đi!' });
  } catch (error) {
    console.error('submitReview error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi gửi đánh giá.' });
  }
};

exports.getMySubmittedReviewTicketIds = async (req, res) => {
  try {
    const resIds = await db.query(
      `SELECT DISTINCT ticket_id FROM trip_reviews WHERE customer_id = $1 AND ticket_id IS NOT NULL`,
      [req.user.id]
    );
    return res.json({ success: true, data: resIds.rows.map((r) => r.ticket_id) });
  } catch (error) {
    return res.status(500).json({ success: false, message: 'Lỗi khi tải trạng thái đánh giá.' });
  }
};

// Chi tiết các đánh giá của khách hàng hiện tại (tách riêng TAI_XE và PHU_XE theo từng ticket_id)
exports.getMyReviews = async (req, res) => {
  try {
    const result = await db.query(
      `SELECT rv.id, rv.ticket_id, rv.staff_role, rv.rating, rv.comment, rv.created_at,
              s.name AS staff_name, r.name AS route_name, t.departure_time
       FROM trip_reviews rv
       JOIN users s ON rv.staff_id = s.id
       JOIN trips t ON rv.trip_id = t.id
       JOIN routes r ON t.route_id = r.id
       WHERE rv.customer_id = $1 AND rv.ticket_id IS NOT NULL
       ORDER BY rv.created_at DESC`,
      [req.user.id]
    );
    const data = result.rows.map((rv) => ({
      id: String(rv.id),
      ticket_id: rv.ticket_id,
      staff_role: rv.staff_role,
      staff_name: rv.staff_name,
      route_name: rv.route_name,
      rating: rv.rating,
      comment: rv.comment || '',
      created_at: formatDateDMY(rv.created_at)
    }));
    return res.json({ success: true, data });
  } catch (error) {
    console.error('getMyReviews error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải lịch sử đánh giá.' });
  }
};

// Hồ sơ công khai & đánh giá của Tài xế / Phụ xe (cho khách hàng bấm xem từ thẻ vé)
exports.getStaffPublicProfile = async (req, res) => {
  try {
    const staffId = parseInt(req.params.staffId, 10);
    if (!staffId || Number.isNaN(staffId)) {
      return res.status(400).json({ success: false, message: 'Mã nhân sự không hợp lệ.' });
    }

    const userRes = await db.query(
      `SELECT id, name, phone, role, total_trips_completed, total_trips_assisted, on_time_rate::float
       FROM users
       WHERE id = $1`,
      [staffId]
    );
    if (userRes.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy nhân sự.' });
    }
    const u = userRes.rows[0];

    const completedCountRes = await db.query(
      `SELECT COUNT(*)::int AS cnt FROM trips WHERE (driver_id = $1 OR assistant_id = $1) AND status = 'HOAN_THANH'`,
      [staffId]
    );

    const reviewsRes = await db.query(
      `SELECT rv.id, rv.staff_role, rv.rating, rv.comment, rv.created_at, rv.ticket_id,
              c.name AS customer_name, s.name AS staff_name, r.name AS route_name, t.departure_time
       FROM trip_reviews rv
       JOIN users c ON rv.customer_id = c.id
       JOIN users s ON rv.staff_id = s.id
       JOIN trips t ON rv.trip_id = t.id
       JOIN routes r ON t.route_id = r.id
       WHERE rv.staff_id = $1
       ORDER BY rv.created_at DESC
       LIMIT 30`,
      [staffId]
    );

    const totalTrips = Math.max(
      completedCountRes.rows[0].cnt,
      u.role === 'PHU_XE' ? (u.total_trips_assisted || 0) : (u.total_trips_completed || 0)
    );
    const avgRating = reviewsRes.rows.length > 0
      ? Number((reviewsRes.rows.reduce((sum, r) => sum + r.rating, 0) / reviewsRes.rows.length).toFixed(1))
      : 0.0;

    return res.json({
      success: true,
      data: {
        staff_id: u.id,
        staff_name: u.name,
        staff_phone: u.phone,
        staff_role: u.role,
        total_completed_trips: totalTrips,
        on_time_rate: `${Number(u.on_time_rate || 98.5).toFixed(1)}%`,
        average_rating: avgRating,
        total_reviews: reviewsRes.rows.length,
        reviews: reviewsRes.rows.map((rv) => ({
          id: String(rv.id),
          staff_role: rv.staff_role,
          staff_name: rv.staff_name,
          customer_name: rv.customer_name,
          route_name: rv.route_name,
          trip_time: formatDateDMY(rv.departure_time),
          rating: rv.rating,
          comment: rv.comment || '',
          created_at: formatDateDMY(rv.created_at),
          ticket_id: rv.ticket_id
        }))
      }
    });
  } catch (error) {
    console.error('getStaffPublicProfile error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải hồ sơ nhân sự.' });
  }
};

// ===================== TÌM KIẾM GẦN ĐÂY =====================
exports.getRecentSearches = async (req, res) => {
  try {
    const result = await db.query(
      `SELECT id, origin_province, destination_province, bus_class, departure_date
       FROM recent_searches
       WHERE user_id = $1
       ORDER BY created_at DESC
       LIMIT 6`,
      [req.user.id]
    );
    const data = result.rows.map((r) => ({
      id: r.id,
      origin: r.origin_province,
      destination: r.destination_province,
      bus_class: r.bus_class === 'VIP' ? 'VIP' : 'Thường',
      departure_date: formatDateDMY(r.departure_date),
      departure_iso: r.departure_date
    }));
    return res.json({ success: true, data });
  } catch (error) {
    return res.status(500).json({ success: false, message: 'Lỗi khi tải lịch sử tìm kiếm.' });
  }
};

exports.addRecentSearch = async (req, res) => {
  try {
    const { origin, destination, bus_class, departure_date } = req.body;
    if (!origin || !destination) {
      return res.status(400).json({ success: false, message: 'Thiếu điểm đi hoặc điểm đến.' });
    }
    const normalizedClass = String(bus_class || 'THUONG').toUpperCase().includes('VIP') ? 'VIP' : 'THUONG';

    // Xóa trùng lặp cũ nếu có
    await db.query(
      `DELETE FROM recent_searches
       WHERE user_id = $1 AND origin_province = $2 AND destination_province = $3 AND bus_class = $4`,
      [req.user.id, origin, destination, normalizedClass]
    );

    await db.query(
      `INSERT INTO recent_searches (user_id, origin_province, destination_province, bus_class, departure_date)
       VALUES ($1, $2, $3, $4, COALESCE($5::date, CURRENT_DATE))`,
      [req.user.id, origin, destination, normalizedClass, departure_date || null]
    );

    return res.status(201).json({ success: true, message: 'Đã lưu lịch sử tìm kiếm.' });
  } catch (error) {
    console.error('addRecentSearch error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi lưu lịch sử tìm kiếm.' });
  }
};

exports.clearRecentSearches = async (req, res) => {
  try {
    await db.query('DELETE FROM recent_searches WHERE user_id = $1', [req.user.id]);
    return res.json({ success: true, message: 'Đã xóa lịch sử tìm kiếm.' });
  } catch (error) {
    return res.status(500).json({ success: false, message: 'Lỗi khi xóa lịch sử tìm kiếm.' });
  }
};
