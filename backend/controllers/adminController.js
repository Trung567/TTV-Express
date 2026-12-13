const db = require('../config/db');
const bcrypt = require('bcryptjs');
const { releaseExpiredSeatLocks } = require('../utils/seatLock');

const PHONE_REGEX = /^0[0-9]{9}$/;
const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

const parseIntSafe = (val, fallback = null) => {
  const n = parseInt(val, 10);
  return Number.isNaN(n) ? fallback : n;
};

// ============================================================================
// 1. DASHBOARD & ANALYTICS
// ============================================================================
exports.getDashboard = async (req, res) => {
  try {
    await releaseExpiredSeatLocks();

    const [
      revenueRes,
      bookingsStatsRes,
      tripsStatsRes,
      usersStatsRes,
      busesStatsRes,
      occupancyRes,
      revenueChartRes,
      runningTripsRes,
      recentBookingsRes,
      recentReviewsRes
    ] = await Promise.all([
      db.query(`
        SELECT
          COALESCE(SUM(CASE WHEN status = 'SUCCESS' THEN amount ELSE 0 END), 0)::float AS total_revenue,
          COALESCE(SUM(CASE WHEN status = 'SUCCESS' AND DATE(COALESCE(paid_at, created_at)) = CURRENT_DATE THEN amount ELSE 0 END), 0)::float AS today_revenue,
          COALESCE(SUM(CASE WHEN status = 'REFUNDED' THEN amount ELSE 0 END), 0)::float AS refunded_volume
        FROM payments
      `),
      db.query(`
        SELECT
          COUNT(*)::int AS total_bookings,
          COUNT(*) FILTER (WHERE status = 'CONFIRMED')::int AS confirmed_bookings,
          COUNT(*) FILTER (WHERE status = 'PENDING_PAYMENT')::int AS pending_bookings,
          COUNT(*) FILTER (WHERE status IN ('CANCELLED', 'REFUNDED'))::int AS cancelled_bookings,
          COUNT(*) FILTER (WHERE channel = 'TONG_DAI')::int AS call_center_bookings
        FROM bookings
      `),
      db.query(`
        SELECT
          COUNT(*)::int AS total_trips,
          COUNT(*) FILTER (WHERE status = 'DANG_CHAY')::int AS running_trips,
          COUNT(*) FILTER (WHERE status IN ('CHO_NHAN', 'DA_NHAN') AND departure_time >= CURRENT_DATE)::int AS upcoming_trips,
          COUNT(*) FILTER (WHERE status = 'HOAN_THANH')::int AS completed_trips,
          COUNT(*) FILTER (WHERE status = 'HUY')::int AS cancelled_trips
        FROM trips
      `),
      db.query(`
        SELECT
          COUNT(*) FILTER (WHERE role = 'KHACH_HANG')::int AS customers,
          COUNT(*) FILTER (WHERE role = 'TAI_XE')::int AS drivers,
          COUNT(*) FILTER (WHERE role = 'PHU_XE')::int AS assistants,
          COUNT(*) FILTER (WHERE role = 'DIEU_HANH')::int AS admins
        FROM users
      `),
      db.query(`
        SELECT
          COUNT(*)::int AS total_buses,
          COUNT(*) FILTER (WHERE status = 'ACTIVE')::int AS active_buses,
          COUNT(*) FILTER (WHERE status = 'MAINTENANCE')::int AS maintenance_buses
        FROM buses
      `),
      db.query(`
        SELECT
          COUNT(*)::int AS total_seats,
          COUNT(*) FILTER (WHERE ts.status = 'DA_DAT')::int AS booked_seats,
          COUNT(*) FILTER (WHERE ts.status = 'DANG_GIU')::int AS holding_seats
        FROM trip_seats ts
        JOIN trips t ON t.id = ts.trip_id
        WHERE t.status != 'HUY'
      `),
      db.query(`
        SELECT
          TO_CHAR(d.day, 'DD/MM') AS label,
          TO_CHAR(d.day, 'YYYY-MM-DD') AS date_iso,
          COALESCE(SUM(CASE WHEN b.status = 'CONFIRMED' THEN b.total_amount ELSE 0 END), 0)::float AS revenue,
          COUNT(b.id) FILTER (WHERE b.status = 'CONFIRMED')::int AS bookings_count
        FROM (
          SELECT generate_series(CURRENT_DATE - INTERVAL '6 days', CURRENT_DATE, INTERVAL '1 day')::date AS day
        ) d
        LEFT JOIN bookings b ON DATE(b.created_at) = d.day
        GROUP BY d.day
        ORDER BY d.day ASC
      `),
      db.query(`
        SELECT
          t.id, t.trip_code, t.bus_class, t.departure_time, t.arrival_time,
          t.actual_departure_time, t.status, t.price::float,
          r.name AS route_name, bs.plate_number, bs.seat_capacity,
          d.name AS driver_name, d.phone AS driver_phone,
          a.name AS assistant_name,
          (SELECT COUNT(*)::int FROM trip_seats ts WHERE ts.trip_id = t.id AND ts.status = 'DA_DAT') AS booked_seats
        FROM trips t
        JOIN routes r ON r.id = t.route_id
        JOIN buses bs ON bs.id = t.bus_id
        LEFT JOIN users d ON d.id = t.driver_id
        LEFT JOIN users a ON a.id = t.assistant_id
        WHERE t.status = 'DANG_CHAY'
        ORDER BY t.actual_departure_time DESC NULLS LAST, t.departure_time ASC
        LIMIT 10
      `),
      db.query(`
        SELECT
          b.id, b.booking_code, b.passenger_name, b.passenger_phone,
          b.total_amount::float, b.discount_amount::float, b.channel, b.status, b.created_at,
          r.name AS route_name, t.departure_time, t.bus_class,
          COALESCE(ARRAY_AGG(DISTINCT bs.seat_code) FILTER (WHERE bs.seat_code IS NOT NULL), ARRAY[]::varchar[]) AS seat_codes,
          CASE
            WHEN b.status IN ('CANCELLED', 'REFUNDED') OR COALESCE(MIN(tk.status), '') = 'DA_HUY' THEN 'DA_HUY'
            WHEN COALESCE(BOOL_AND(COALESCE(tk.is_dropped_off, FALSE)), FALSE) OR COALESCE(MIN(tk.status), '') = 'DA_DI' OR t.status = 'HOAN_THANH' THEN 'DA_DI'
            WHEN COALESCE(BOOL_AND(COALESCE(tk.is_picked_up, FALSE)), FALSE) THEN 'DANG_DI'
            ELSE 'DA_DAT'
          END AS ticket_status
        FROM bookings b
        JOIN trips t ON t.id = b.trip_id
        JOIN routes r ON r.id = t.route_id
        LEFT JOIN booking_seats bs ON bs.booking_id = b.id
        LEFT JOIN tickets tk ON tk.booking_id = b.id
        GROUP BY b.id, r.name, t.departure_time, t.bus_class, t.status
        ORDER BY b.created_at DESC
        LIMIT 8
      `),
      db.query(`
        SELECT
          tr.id, tr.rating, tr.comment, tr.staff_role, tr.created_at,
          c.name AS customer_name, s.name AS staff_name, r.name AS route_name
        FROM trip_reviews tr
        JOIN users c ON c.id = tr.customer_id
        JOIN users s ON s.id = tr.staff_id
        JOIN trips t ON t.id = tr.trip_id
        JOIN routes r ON r.id = t.route_id
        ORDER BY tr.created_at DESC
        LIMIT 6
      `)
    ]);

    const occ = occupancyRes.rows[0] || { total_seats: 0, booked_seats: 0, holding_seats: 0 };
    const occupancyRate = occ.total_seats > 0 ? Number(((occ.booked_seats / occ.total_seats) * 100).toFixed(1)) : 0;

    return res.json({
      success: true,
      data: {
        revenue: revenueRes.rows[0],
        bookings: bookingsStatsRes.rows[0],
        trips: tripsStatsRes.rows[0],
        users: usersStatsRes.rows[0],
        buses: busesStatsRes.rows[0],
        occupancy: { ...occ, rate: occupancyRate },
        revenue_chart: revenueChartRes.rows,
        running_trips: runningTripsRes.rows,
        recent_bookings: recentBookingsRes.rows,
        recent_reviews: recentReviewsRes.rows
      }
    });
  } catch (error) {
    console.error('admin.getDashboard error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải dữ liệu tổng quan.' });
  }
};

// ============================================================================
// 2. TRIPS & DISPATCH MANAGEMENT
// ============================================================================
exports.getTrips = async (req, res) => {
  try {
    await releaseExpiredSeatLocks();
    const { date, from_date, to_date, status, route_id, bus_class, search } = req.query;

    const params = [];
    const conditions = [];

    if (date) {
      params.push(date);
      conditions.push(`DATE(t.departure_time) = $${params.length}::date`);
    } else if (from_date && to_date) {
      params.push(from_date, to_date);
      conditions.push(`DATE(t.departure_time) BETWEEN $${params.length - 1}::date AND $${params.length}::date`);
    }
    if (status && status !== 'ALL') {
      params.push(status);
      conditions.push(`t.status = $${params.length}`);
    }
    if (route_id) {
      const rid = parseIntSafe(route_id);
      if (rid) {
        params.push(rid);
        conditions.push(`t.route_id = $${params.length}`);
      }
    }
    if (bus_class && bus_class !== 'ALL') {
      params.push(bus_class);
      conditions.push(`t.bus_class = $${params.length}`);
    }
    if (search && search.trim()) {
      params.push(`%${search.trim()}%`);
      conditions.push(`(t.trip_code ILIKE $${params.length} OR r.name ILIKE $${params.length} OR bs.plate_number ILIKE $${params.length} OR COALESCE(d.name, '') ILIKE $${params.length})`);
    }

    const whereClause = conditions.length > 0 ? `WHERE ${conditions.join(' AND ')}` : '';
    const result = await db.query(
      `SELECT
         t.id, t.trip_code, t.route_id, t.bus_id, t.driver_id, t.assistant_id,
         t.bus_class, t.departure_time, t.arrival_time,
         t.actual_departure_time, t.actual_arrival_time,
         t.price::float, t.status, t.cancellation_reason, t.created_at,
         r.name AS route_name, r.code AS route_code, r.origin, r.destination,
         bs.plate_number, bs.seat_capacity, bs.model_name,
         d.name AS driver_name, d.phone AS driver_phone,
         a.name AS assistant_name, a.phone AS assistant_phone,
         (SELECT COUNT(*)::int FROM trip_seats ts WHERE ts.trip_id = t.id AND ts.status = 'DA_DAT') AS booked_seats,
         (SELECT COUNT(*)::int FROM trip_seats ts WHERE ts.trip_id = t.id AND ts.status = 'DANG_GIU') AS holding_seats,
         (SELECT COALESCE(SUM(b.total_amount), 0)::float FROM bookings b WHERE b.trip_id = t.id AND b.status = 'CONFIRMED') AS trip_revenue
       FROM trips t
       JOIN routes r ON r.id = t.route_id
       JOIN buses bs ON bs.id = t.bus_id
       LEFT JOIN users d ON d.id = t.driver_id
       LEFT JOIN users a ON a.id = t.assistant_id
       ${whereClause}
       ORDER BY t.departure_time ASC, t.id ASC
       LIMIT 300`,
      params
    );

    return res.json({ success: true, data: result.rows });
  } catch (error) {
    console.error('admin.getTrips error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải danh sách chuyến xe.' });
  }
};

exports.getTripDetailSeats = async (req, res) => {
  try {
    await releaseExpiredSeatLocks();
    const tripId = parseIntSafe(req.params.id);
    if (!tripId) return res.status(400).json({ success: false, message: 'ID chuyến xe không hợp lệ.' });

    const tripRes = await db.query(
      `SELECT
         t.*, t.price::float,
         r.name AS route_name, r.origin, r.destination,
         bs.plate_number, bs.seat_capacity, bs.model_name,
         d.name AS driver_name, d.phone AS driver_phone,
         a.name AS assistant_name, a.phone AS assistant_phone
       FROM trips t
       JOIN routes r ON r.id = t.route_id
       JOIN buses bs ON bs.id = t.bus_id
       LEFT JOIN users d ON d.id = t.driver_id
       LEFT JOIN users a ON a.id = t.assistant_id
       WHERE t.id = $1`,
      [tripId]
    );
    if (tripRes.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy chuyến xe.' });
    }
    const trip = tripRes.rows[0];

    const [seatsRes, stopsRes, passengersRes] = await Promise.all([
      db.query(
        `SELECT
           ts.id, ts.seat_code, ts.seat_floor, ts.seat_number, ts.status, ts.hold_expires_at,
           u.name AS held_by_name,
           tk.id AS ticket_id, tk.ticket_code, tk.passenger_name, tk.passenger_phone,
           tk.is_picked_up, tk.picked_up_at, tk.is_dropped_off, tk.dropped_off_at, tk.status AS ticket_status,
           b.id AS booking_id, b.booking_code, b.channel
         FROM trip_seats ts
         LEFT JOIN users u ON u.id = ts.held_by_user_id
         LEFT JOIN tickets tk ON tk.seat_code = ts.seat_code
           AND tk.status != 'DA_HUY'
           AND tk.booking_id IN (SELECT id FROM bookings WHERE trip_id = $1 AND status = 'CONFIRMED')
         LEFT JOIN bookings b ON b.id = tk.booking_id
         WHERE ts.trip_id = $1
         ORDER BY ts.seat_floor ASC, ts.seat_number ASC`,
        [tripId]
      ),
      db.query(
        `SELECT id, stop_name, address, stop_order, estimated_offset_minutes, pickup_allowed, dropoff_allowed
         FROM route_stops WHERE route_id = $1 ORDER BY stop_order ASC`,
        [trip.route_id]
      ),
      db.query(
        `SELECT
           b.id AS booking_id, b.booking_code, b.passenger_name, b.passenger_phone, b.passenger_note,
           b.total_amount::float, b.channel, b.status,
           ps.stop_name AS pickup_stop, ds.stop_name AS dropoff_stop,
           ARRAY_AGG(bs.seat_code ORDER BY bs.seat_number) AS seat_codes,
           BOOL_AND(COALESCE(tk.is_picked_up, FALSE)) AS is_picked_up,
           BOOL_AND(COALESCE(tk.is_dropped_off, FALSE)) AS is_dropped_off
         FROM bookings b
         JOIN booking_seats bs ON bs.booking_id = b.id
         LEFT JOIN tickets tk ON tk.booking_id = b.id AND tk.seat_code = bs.seat_code
         LEFT JOIN route_stops ps ON ps.id = b.pickup_stop_id
         LEFT JOIN route_stops ds ON ds.id = b.dropoff_stop_id
         WHERE b.trip_id = $1 AND b.status = 'CONFIRMED'
         GROUP BY b.id, ps.stop_name, ds.stop_name
         ORDER BY b.id ASC`,
        [tripId]
      )
    ]);

    return res.json({
      success: true,
      data: {
        trip,
        seats: seatsRes.rows,
        stops: stopsRes.rows,
        passengers: passengersRes.rows
      }
    });
  } catch (error) {
    console.error('admin.getTripDetailSeats error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải sơ đồ ghế chuyến xe.' });
  }
};

const insertTripWithSeats = async (client, { route_id, bus_id, driver_id, assistant_id, bus_class, departure_time, arrival_time, price, force = false }) => {
  if (!driver_id || !assistant_id) {
    throw { statusCode: 400, message: 'Mỗi chuyến xe bắt buộc phải phân công đủ 1 Tài xế và 1 Phụ xe.' };
  }

  const staffRes = await client.query(
    `SELECT id, role, name FROM users WHERE id = ANY($1::int[]) AND is_active = TRUE`,
    [[Number(driver_id), Number(assistant_id)]]
  );
  const driverRow = staffRes.rows.find((u) => u.id === Number(driver_id) && u.role === 'TAI_XE');
  const assistantRow = staffRes.rows.find((u) => u.id === Number(assistant_id) && u.role === 'PHU_XE');
  if (!driverRow) throw { statusCode: 400, message: 'Tài xế được chọn không hợp lệ hoặc đang bị khóa.' };
  if (!assistantRow) throw { statusCode: 400, message: 'Phụ xe được chọn không hợp lệ hoặc đang bị khóa.' };

  const busRes = await client.query('SELECT id, plate_number, bus_class, seat_capacity, status FROM buses WHERE id = $1', [bus_id]);
  if (busRes.rows.length === 0) throw { statusCode: 404, message: 'Không tìm thấy xe được chọn.' };
  const bus = busRes.rows[0];
  if (bus.status !== 'ACTIVE') throw { statusCode: 400, message: 'Xe được chọn hiện không ở trạng thái hoạt động (ACTIVE).' };

  const routeRes = await client.query('SELECT id, name, estimated_duration_minutes, base_price_thuong, base_price_vip FROM routes WHERE id = $1', [route_id]);
  if (routeRes.rows.length === 0) throw { statusCode: 404, message: 'Không tìm thấy tuyến đường.' };
  const route = routeRes.rows[0];

  const resolvedClass = bus_class || bus.bus_class || 'THUONG';
  const depDate = new Date(departure_time);
  if (Number.isNaN(depDate.getTime())) throw { statusCode: 400, message: 'Thời gian khởi hành không hợp lệ.' };
  const arrDate = arrival_time
    ? new Date(arrival_time)
    : new Date(depDate.getTime() + route.estimated_duration_minutes * 60000);
  if (arrDate <= depDate) throw { statusCode: 400, message: 'Thời gian đến phải sau thời gian khởi hành.' };

  const resolvedPrice = price !== undefined && price !== null && price !== ''
    ? Number(price)
    : Number(resolvedClass === 'VIP' ? route.base_price_vip : route.base_price_thuong);

  if (!force) {
    const conflicts = await client.query(
      `SELECT id, trip_code, bus_id, driver_id, assistant_id
       FROM trips
       WHERE status NOT IN ('HOAN_THANH', 'HUY')
         AND departure_time < $2 AND arrival_time > $1
         AND (
           bus_id = $3
           OR driver_id = $4
           OR assistant_id = $5
         )
       LIMIT 1`,
      [depDate, arrDate, bus_id, Number(driver_id), Number(assistant_id)]
    );
    if (conflicts.rows.length > 0) {
      const c = conflicts.rows[0];
      const reasons = [];
      if (c.bus_id === Number(bus_id)) reasons.push('Xe');
      if (c.driver_id === Number(driver_id)) reasons.push('Tài xế');
      if (c.assistant_id === Number(assistant_id)) reasons.push('Phụ xe');
      throw {
        statusCode: 409,
        message: `Trùng lịch ${reasons.join(', ')} với chuyến ${c.trip_code}.`
      };
    }
  }

  // Mặc định cả Tài xế & Phụ xe nhận chuyến luôn (DA_NHAN)
  const tripCode = `TRP-${Date.now().toString().slice(-6)}-${Math.floor(Math.random() * 900 + 100)}`;
  const tripInsert = await client.query(
    `INSERT INTO trips (trip_code, route_id, bus_id, driver_id, assistant_id, bus_class, departure_time, arrival_time, price, status)
     VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, 'DA_NHAN')
     RETURNING *`,
    [tripCode, route_id, bus_id, Number(driver_id), Number(assistant_id), resolvedClass, depDate, arrDate, resolvedPrice]
  );
  const newTrip = tripInsert.rows[0];

  const halfCap = Math.floor(bus.seat_capacity / 2);
  await client.query(
    `INSERT INTO trip_seats (trip_id, seat_code, seat_floor, seat_number, status)
     SELECT $1::int, 'A' || LPAD(s::TEXT, 2, '0'), 1, s, 'TRONG' FROM generate_series(1, $2::int) AS s
     UNION ALL
     SELECT $1::int, 'B' || LPAD(s::TEXT, 2, '0'), 2, s + $2::int, 'TRONG' FROM generate_series(1, $2::int) AS s`,
    [Number(newTrip.id), halfCap]
  );

  // Tự động gửi thông báo phân công cho cả Tài xế và Phụ xe
  const depText = `${String(depDate.getHours()).padStart(2, '0')}:${String(depDate.getMinutes()).padStart(2, '0')} ngày ${String(depDate.getDate()).padStart(2, '0')}/${String(depDate.getMonth() + 1).padStart(2, '0')}`;
  await client.query(
    `INSERT INTO notifications (user_id, category_tag, title, message, is_unread, action_type, reference_id)
     VALUES
       ($1::int, 'Phân công chuyến xe', $3::varchar, $4::text, TRUE, 'OPEN_SCHEDULE', $5::varchar),
       ($2::int, 'Phân công chuyến xe', $3::varchar, $4::text, TRUE, 'OPEN_SCHEDULE', $5::varchar)`,
    [
      Number(driver_id),
      Number(assistant_id),
      `Phân công chuyến ${route.name} (${depText})`,
      `Mã chuyến ${tripCode} • Xe ${bus.plate_number} (${resolvedClass}) • Tài xế: ${driverRow.name} • Phụ xe: ${assistantRow.name}. Chuyến đã được xác nhận vào lịch phân công của bạn.`,
      String(newTrip.id)
    ]
  );

  return newTrip;
};

exports.createTrip = async (req, res) => {
  const client = await db.pool.connect();
  try {
    await client.query('BEGIN');
    const newTrip = await insertTripWithSeats(client, req.body);
    await client.query('COMMIT');
    return res.status(201).json({ success: true, message: 'Tạo chuyến xe thành công.', data: newTrip });
  } catch (error) {
    await client.query('ROLLBACK');
    if (error.statusCode) {
      return res.status(error.statusCode).json({ success: false, message: error.message });
    }
    console.error('admin.createTrip error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tạo chuyến xe.' });
  } finally {
    client.release();
  }
};

exports.bulkGenerateTrips = async (req, res) => {
  const client = await db.pool.connect();
  try {
    const { from_date, to_date, route_ids, departure_time = '08:00', bus_id, driver_id, assistant_id, bus_class, force = false } = req.body;
    if (!from_date || !to_date || !Array.isArray(route_ids) || route_ids.length === 0 || !bus_id || !driver_id || !assistant_id) {
      return res.status(400).json({ success: false, message: 'Vui lòng chọn khoảng ngày, tuyến đường, xe, 1 Tài xế và 1 Phụ xe.' });
    }
    const start = new Date(`${from_date}T00:00:00`);
    const end = new Date(`${to_date}T00:00:00`);
    if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime()) || end < start) {
      return res.status(400).json({ success: false, message: 'Khoảng ngày không hợp lệ.' });
    }
    const diffDays = Math.floor((end - start) / 86400000) + 1;
    if (diffDays > 31) {
      return res.status(400).json({ success: false, message: 'Chỉ hỗ trợ sinh lịch tối đa 31 ngày mỗi lần.' });
    }

    const created = [];
    const skipped = [];

    for (let d = 0; d < diffDays; d++) {
      const cur = new Date(start.getTime() + d * 86400000);
      const iso = `${cur.getFullYear()}-${String(cur.getMonth() + 1).padStart(2, '0')}-${String(cur.getDate()).padStart(2, '0')}`;
      const depStr = `${iso}T${departure_time}:00`;

      for (const rid of route_ids) {
        try {
          await client.query('BEGIN');
          const t = await insertTripWithSeats(client, {
            route_id: Number(rid),
            bus_id: Number(bus_id),
            driver_id: driver_id ? Number(driver_id) : null,
            assistant_id: assistant_id ? Number(assistant_id) : null,
            bus_class,
            departure_time: depStr,
            force: Boolean(force)
          });
          await client.query('COMMIT');
          created.push(t.trip_code);
        } catch (err) {
          await client.query('ROLLBACK');
          skipped.push({ date: iso, route_id: rid, reason: err.message || 'Lỗi không xác định' });
        }
      }
    }

    return res.status(201).json({
      success: true,
      message: `Đã tạo ${created.length} chuyến xe${skipped.length > 0 ? `, bỏ qua ${skipped.length} chuyến trùng/lỗi` : ''}.`,
      data: { created_count: created.length, skipped_count: skipped.length, skipped }
    });
  } catch (error) {
    console.error('admin.bulkGenerateTrips error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tạo lịch hàng loạt.' });
  } finally {
    client.release();
  }
};

exports.updateTrip = async (req, res) => {
  const client = await db.pool.connect();
  try {
    const tripId = parseIntSafe(req.params.id);
    if (!tripId) return res.status(400).json({ success: false, message: 'ID chuyến xe không hợp lệ.' });

    const { bus_id, driver_id, assistant_id, price, departure_time, arrival_time, status, cancellation_reason } = req.body;

    await client.query('BEGIN');
    const existingRes = await client.query('SELECT * FROM trips WHERE id = $1 FOR UPDATE', [tripId]);
    if (existingRes.rows.length === 0) {
      await client.query('ROLLBACK');
      return res.status(404).json({ success: false, message: 'Không tìm thấy chuyến xe.' });
    }
    const existing = existingRes.rows[0];
    const resolvedDriverId = driver_id !== undefined ? Number(driver_id) : existing.driver_id;
    const resolvedAssistantId = assistant_id !== undefined ? Number(assistant_id) : existing.assistant_id;
    if (!resolvedDriverId || !resolvedAssistantId) {
      await client.query('ROLLBACK');
      return res.status(400).json({ success: false, message: 'Mỗi chuyến xe bắt buộc phải phân công đủ 1 Tài xế và 1 Phụ xe.' });
    }
    const resolvedStatus = status === 'CHO_NHAN' ? 'DA_NHAN' : (status || null);

    const updated = await client.query(
      `UPDATE trips
       SET bus_id = COALESCE($1, bus_id),
           driver_id = $2,
           assistant_id = $3,
           price = COALESCE($4, price),
           departure_time = COALESCE($5, departure_time),
           arrival_time = COALESCE($6, arrival_time),
           status = COALESCE($7, status),
           cancellation_reason = COALESCE($8, cancellation_reason),
           actual_departure_time = CASE WHEN $7 = 'DANG_CHAY' AND actual_departure_time IS NULL THEN CURRENT_TIMESTAMP ELSE actual_departure_time END,
           actual_arrival_time = CASE WHEN $7 = 'HOAN_THANH' AND actual_arrival_time IS NULL THEN CURRENT_TIMESTAMP ELSE actual_arrival_time END
       WHERE id = $9
       RETURNING *`,
      [
        bus_id || null,
        resolvedDriverId,
        resolvedAssistantId,
        price !== undefined && price !== '' ? Number(price) : null,
        departure_time ? new Date(departure_time) : null,
        arrival_time ? new Date(arrival_time) : null,
        resolvedStatus,
        cancellation_reason !== undefined ? cancellation_reason : null,
        tripId
      ]
    );

    // Nếu hủy chuyến -> thông báo cho toàn bộ hành khách đã đặt
    if (status === 'HUY' && existing.status !== 'HUY') {
      const affected = await client.query(
        `SELECT DISTINCT user_id, booking_code FROM bookings WHERE trip_id = $1 AND status = 'CONFIRMED'`,
        [tripId]
      );
      for (const b of affected.rows) {
        await client.query(
          `INSERT INTO notifications (user_id, category_tag, title, message, is_unread, action_type, reference_id)
           VALUES ($1, 'Thông báo hủy chuyến', $2, $3, TRUE, 'OPEN_TICKETS', $4)`,
          [
            b.user_id,
            `Chuyến ${existing.trip_code} đã bị hủy`,
            `Đơn ${b.booking_code} bị ảnh hưởng. Lý do: ${cancellation_reason || 'Điều chỉnh vận hành'}. Vui lòng liên hệ tổng đài 1900 6067 để đổi chuyến hoặc hoàn tiền.`,
            b.booking_code
          ]
        );
      }
    }

    await client.query('COMMIT');
    return res.json({ success: true, message: 'Cập nhật chuyến xe thành công.', data: updated.rows[0] });
  } catch (error) {
    await client.query('ROLLBACK');
    console.error('admin.updateTrip error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi cập nhật chuyến xe.' });
  } finally {
    client.release();
  }
};

exports.deleteTrip = async (req, res) => {
  try {
    const tripId = parseIntSafe(req.params.id);
    if (!tripId) return res.status(400).json({ success: false, message: 'ID không hợp lệ.' });

    const booked = await db.query(
      `SELECT COUNT(*)::int AS cnt FROM bookings WHERE trip_id = $1 AND status IN ('CONFIRMED', 'PENDING_PAYMENT')`,
      [tripId]
    );
    if (booked.rows[0].cnt > 0) {
      return res.status(409).json({
        success: false,
        message: 'Không thể xóa chuyến xe đang có đơn đặt vé. Hãy chuyển trạng thái sang HỦY (HUY).'
      });
    }

    const del = await db.query('DELETE FROM trips WHERE id = $1 RETURNING id', [tripId]);
    if (del.rows.length === 0) return res.status(404).json({ success: false, message: 'Không tìm thấy chuyến xe.' });
    return res.json({ success: true, message: 'Đã xóa chuyến xe.' });
  } catch (error) {
    console.error('admin.deleteTrip error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi xóa chuyến xe.' });
  }
};

exports.getStaffScheduleOverview = async (req, res) => {
  try {
    const { date, role = 'ALL', staff_id } = req.query;

    const userParams = [];
    const userConds = [`u.role IN ('TAI_XE', 'PHU_XE')`, `u.is_active = TRUE`];
    if (role === 'TAI_XE' || role === 'PHU_XE') {
      userParams.push(role);
      userConds.push(`u.role = $${userParams.length}`);
    }
    if (staff_id) {
      const sid = parseIntSafe(staff_id);
      if (sid) {
        userParams.push(sid);
        userConds.push(`u.id = $${userParams.length}`);
      }
    }

    const staffRes = await db.query(
      `SELECT u.id, u.name, u.phone, u.email, u.role, u.driver_license,
              u.total_trips_completed, u.total_trips_assisted, u.on_time_rate::float
       FROM users u
       WHERE ${userConds.join(' AND ')}
       ORDER BY CASE WHEN u.role = 'TAI_XE' THEN 0 ELSE 1 END, u.name ASC`,
      userParams
    );

    const staffIds = staffRes.rows.map((s) => s.id);
    const tripsByStaff = {};
    for (const id of staffIds) tripsByStaff[id] = [];

    if (staffIds.length > 0) {
      const tripParams = [staffIds];
      const tripConds = [`(t.driver_id = ANY($1::int[]) OR t.assistant_id = ANY($1::int[]))`, `t.status != 'HUY'`];
      if (date) {
        tripParams.push(date);
        tripConds.push(`DATE(t.departure_time) = $${tripParams.length}::date`);
      }

      const tripsRes = await db.query(
        `SELECT
           t.id, t.trip_code, t.route_id, t.bus_id, t.driver_id, t.assistant_id,
           t.bus_class, t.departure_time, t.arrival_time, t.status, t.price::float,
           r.name AS route_name, bs.plate_number, bs.seat_capacity,
           d.name AS driver_name, a.name AS assistant_name,
           (SELECT COUNT(*)::int FROM trip_seats ts WHERE ts.trip_id = t.id AND ts.status = 'DA_DAT') AS booked_seats
         FROM trips t
         JOIN routes r ON r.id = t.route_id
         JOIN buses bs ON bs.id = t.bus_id
         LEFT JOIN users d ON d.id = t.driver_id
         LEFT JOIN users a ON a.id = t.assistant_id
         WHERE ${tripConds.join(' AND ')}
         ORDER BY t.departure_time ASC, t.id ASC`,
        tripParams
      );

      for (const t of tripsRes.rows) {
        if (t.driver_id && tripsByStaff[t.driver_id]) {
          tripsByStaff[t.driver_id].push({ ...t, assigned_as: 'TAI_XE', partner_name: t.assistant_name || '—' });
        }
        if (t.assistant_id && tripsByStaff[t.assistant_id]) {
          tripsByStaff[t.assistant_id].push({ ...t, assigned_as: 'PHU_XE', partner_name: t.driver_name || '—' });
        }
      }
    }

    // Đánh dấu các chuyến bị trùng khung giờ cho từng nhân sự
    const data = staffRes.rows.map((s) => {
      const list = tripsByStaff[s.id] || [];
      const annotated = list.map((item, idx) => {
        const s1 = new Date(item.departure_time).getTime();
        const e1 = new Date(item.arrival_time).getTime();
        const hasOverlap = list.some((other, j) => {
          if (idx === j) return false;
          if (other.status === 'HOAN_THANH' || item.status === 'HOAN_THANH') return false;
          const s2 = new Date(other.departure_time).getTime();
          const e2 = new Date(other.arrival_time).getTime();
          return s1 < e2 && e1 > s2;
        });
        return { ...item, has_overlap: hasOverlap };
      });
      return {
        ...s,
        trips_count: annotated.length,
        running_count: annotated.filter((x) => x.status === 'DANG_CHAY').length,
        overlap_count: annotated.filter((x) => x.has_overlap).length,
        trips: annotated
      };
    });

    return res.json({ success: true, data });
  } catch (error) {
    console.error('admin.getStaffScheduleOverview error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải lịch phân công nhân sự.' });
  }
};

// ============================================================================
// 3. BOOKINGS, CALL CENTER & REFUND MANAGEMENT
// ============================================================================
exports.getBookings = async (req, res) => {
  try {
    const { search, ticket_status, channel, date, trip_id } = req.query;
    const params = [];
    const conditions = [];

    if (channel && channel !== 'ALL') {
      params.push(channel);
      conditions.push(`b.channel = $${params.length}`);
    }
    if (date) {
      params.push(date);
      conditions.push(`DATE(t.departure_time) = $${params.length}::date`);
    }
    if (trip_id) {
      const tid = parseIntSafe(trip_id);
      if (tid) {
        params.push(tid);
        conditions.push(`b.trip_id = $${params.length}`);
      }
    }
    if (search && search.trim()) {
      params.push(`%${search.trim()}%`);
      conditions.push(`(b.booking_code ILIKE $${params.length} OR b.passenger_name ILIKE $${params.length} OR b.passenger_phone ILIKE $${params.length} OR r.name ILIKE $${params.length})`);
    }

    const whereClause = conditions.length > 0 ? `WHERE ${conditions.join(' AND ')}` : '';
    const havingStatusClause =
      ticket_status && ['DA_DAT', 'DANG_DI', 'DA_DI', 'DA_HUY'].includes(String(ticket_status))
        ? `WHERE sub.ticket_status = '${String(ticket_status)}'`
        : '';

    const result = await db.query(
      `SELECT * FROM (
         SELECT
           b.id, b.booking_code, b.user_id, b.trip_id,
           b.passenger_name, b.passenger_phone, b.passenger_email, b.passenger_note,
           b.original_amount::float, b.voucher_code, b.discount_amount::float, b.total_amount::float,
           b.channel, b.status, b.seat_exchange_count, b.created_at,
           t.trip_code, t.departure_time, t.arrival_time, t.bus_class, t.status AS trip_status,
           r.name AS route_name, bs.plate_number,
           ps.stop_name AS pickup_stop_name, ds.stop_name AS dropoff_stop_name,
           COALESCE(ARRAY_AGG(DISTINCT bse.seat_code) FILTER (WHERE bse.seat_code IS NOT NULL), ARRAY[]::varchar[]) AS seat_codes,
           COALESCE(BOOL_AND(COALESCE(tk.is_picked_up, FALSE)), FALSE) AS all_picked_up,
           COALESCE(BOOL_AND(COALESCE(tk.is_dropped_off, FALSE)), FALSE) AS all_dropped_off,
           CASE
             WHEN b.status IN ('CANCELLED', 'REFUNDED') OR COALESCE(MIN(tk.status), '') = 'DA_HUY' THEN 'DA_HUY'
             WHEN COALESCE(BOOL_AND(COALESCE(tk.is_dropped_off, FALSE)), FALSE) OR COALESCE(MIN(tk.status), '') = 'DA_DI' OR t.status = 'HOAN_THANH' THEN 'DA_DI'
             WHEN COALESCE(BOOL_AND(COALESCE(tk.is_picked_up, FALSE)), FALSE) THEN 'DANG_DI'
             ELSE 'DA_DAT'
           END AS ticket_status,
           (SELECT p.payment_method FROM payments p WHERE p.booking_id = b.id ORDER BY p.id DESC LIMIT 1) AS payment_method
         FROM bookings b
         JOIN trips t ON t.id = b.trip_id
         JOIN routes r ON r.id = t.route_id
         JOIN buses bs ON bs.id = t.bus_id
         LEFT JOIN route_stops ps ON ps.id = b.pickup_stop_id
         LEFT JOIN route_stops ds ON ds.id = b.dropoff_stop_id
         LEFT JOIN booking_seats bse ON bse.booking_id = b.id
         LEFT JOIN tickets tk ON tk.booking_id = b.id
         ${whereClause}
         GROUP BY b.id, t.id, r.name, bs.plate_number, ps.stop_name, ds.stop_name
       ) sub
       ${havingStatusClause}
       ORDER BY sub.created_at DESC
       LIMIT 200`,
      params
    );

    return res.json({ success: true, data: result.rows });
  } catch (error) {
    console.error('admin.getBookings error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải danh sách đơn vé.' });
  }
};

exports.getBookingDetail = async (req, res) => {
  try {
    const bookingId = parseIntSafe(req.params.id);
    if (!bookingId) return res.status(400).json({ success: false, message: 'ID đơn vé không hợp lệ.' });

    const [bookingRes, ticketsRes, paymentsRes] = await Promise.all([
      db.query(
        `SELECT b.*, b.original_amount::float, b.discount_amount::float, b.total_amount::float,
                t.trip_code, t.departure_time, t.arrival_time, t.bus_class, t.status AS trip_status,
                r.name AS route_name, bs.plate_number,
                ps.stop_name AS pickup_stop_name, ds.stop_name AS dropoff_stop_name
         FROM bookings b
         JOIN trips t ON t.id = b.trip_id
         JOIN routes r ON r.id = t.route_id
         JOIN buses bs ON bs.id = t.bus_id
         LEFT JOIN route_stops ps ON ps.id = b.pickup_stop_id
         LEFT JOIN route_stops ds ON ds.id = b.dropoff_stop_id
         WHERE b.id = $1`,
        [bookingId]
      ),
      db.query(`SELECT *, refund_amount::float FROM tickets WHERE booking_id = $1 ORDER BY seat_number ASC`, [bookingId]),
      db.query(`SELECT *, amount::float FROM payments WHERE booking_id = $1 ORDER BY id DESC`, [bookingId])
    ]);

    if (bookingRes.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy đơn đặt vé.' });
    }

    return res.json({
      success: true,
      data: {
        booking: bookingRes.rows[0],
        tickets: ticketsRes.rows,
        payments: paymentsRes.rows
      }
    });
  } catch (error) {
    console.error('admin.getBookingDetail error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải chi tiết đơn vé.' });
  }
};

exports.createCallCenterBooking = async (req, res) => {
  const client = await db.pool.connect();
  try {
    await releaseExpiredSeatLocks();
    const {
      trip_id,
      seat_codes,
      pickup_stop_id,
      dropoff_stop_id,
      passenger_name,
      passenger_phone,
      passenger_email,
      passenger_note,
      payment_method = 'CASH_ON_BOARD',
      channel = 'TONG_DAI'
    } = req.body;

    const tripId = parseIntSafe(trip_id);
    if (!tripId || !Array.isArray(seat_codes) || seat_codes.length === 0 || !passenger_name || !passenger_phone) {
      return res.status(400).json({ success: false, message: 'Vui lòng cung cấp chuyến xe, ghế, tên và SĐT hành khách.' });
    }

    const normalizedSeats = [...new Set(seat_codes.map((s) => String(s).trim().toUpperCase()).filter(Boolean))];

    await client.query('BEGIN');

    const tripRes = await client.query(
      `SELECT t.*, r.name AS route_name FROM trips t JOIN routes r ON r.id = t.route_id WHERE t.id = $1`,
      [tripId]
    );
    if (tripRes.rows.length === 0) {
      await client.query('ROLLBACK');
      return res.status(404).json({ success: false, message: 'Không tìm thấy chuyến xe.' });
    }
    const trip = tripRes.rows[0];
    if (['HOAN_THANH', 'HUY'].includes(trip.status)) {
      await client.query('ROLLBACK');
      return res.status(400).json({ success: false, message: 'Không thể đặt vé cho chuyến đã hoàn thành hoặc đã hủy.' });
    }

    const seatsRes = await client.query(
      `SELECT id, seat_code, seat_number, status
       FROM trip_seats
       WHERE trip_id = $1 AND seat_code = ANY($2::varchar[])
       ORDER BY seat_code ASC
       FOR UPDATE`,
      [tripId, normalizedSeats]
    );
    if (seatsRes.rows.length !== normalizedSeats.length) {
      await client.query('ROLLBACK');
      return res.status(400).json({ success: false, message: 'Một hoặc nhiều mã ghế không tồn tại trên chuyến xe.' });
    }
    const unavailable = seatsRes.rows.filter((s) => s.status !== 'TRONG');
    if (unavailable.length > 0) {
      await client.query('ROLLBACK');
      return res.status(409).json({
        success: false,
        message: `Ghế ${unavailable.map((s) => s.seat_code).join(', ')} đã có người đặt hoặc đang giữ.`
      });
    }

    // Gắn user_id nếu khách đã có tài khoản app (vé tự hiện trong app khách!)
    const userLookup = await client.query('SELECT id FROM users WHERE phone = $1 LIMIT 1', [passenger_phone.trim()]);
    const ownerUserId = userLookup.rows.length > 0 ? userLookup.rows[0].id : req.user.id;

    const originalAmount = Number(trip.price) * normalizedSeats.length;
    const bookingCode = `BK${Date.now().toString().slice(-8)}`;

    const bookingInsert = await client.query(
      `INSERT INTO bookings (
         booking_code, user_id, trip_id, pickup_stop_id, dropoff_stop_id,
         passenger_name, passenger_phone, passenger_email, passenger_note,
         original_amount, discount_amount, total_amount, channel, status
       ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, 0, $10, $11, 'CONFIRMED')
       RETURNING *`,
      [
        bookingCode,
        ownerUserId,
        tripId,
        pickup_stop_id || null,
        dropoff_stop_id || null,
        passenger_name.trim(),
        passenger_phone.trim(),
        passenger_email || null,
        passenger_note || 'Đặt vé qua Tổng đài 1900 6067',
        originalAmount,
        ['ONLINE', 'TONG_DAI', 'DOC_DUONG'].includes(channel) ? channel : 'TONG_DAI'
      ]
    );
    const booking = bookingInsert.rows[0];

    await client.query(
      `UPDATE trip_seats SET status = 'DA_DAT', held_by_user_id = NULL, hold_expires_at = NULL
       WHERE trip_id = $1 AND seat_code = ANY($2::varchar[])`,
      [tripId, normalizedSeats]
    );

    const createdTickets = [];
    for (const s of seatsRes.rows) {
      await client.query(
        `INSERT INTO booking_seats (booking_id, seat_code, seat_number) VALUES ($1, $2, $3)`,
        [booking.id, s.seat_code, s.seat_number]
      );
      const ticketCode = `TCK-${booking.id}-${s.seat_code}`;
      const qrData = JSON.stringify({
        code: ticketCode,
        booking: bookingCode,
        seat: s.seat_code,
        phone: passenger_phone.trim()
      });
      const tkRes = await client.query(
        `INSERT INTO tickets (ticket_code, booking_id, passenger_name, passenger_phone, seat_code, seat_number, qr_code_data, status)
         VALUES ($1, $2, $3, $4, $5, $6, $7, 'SAP_DI')
         RETURNING *`,
        [ticketCode, booking.id, passenger_name.trim(), passenger_phone.trim(), s.seat_code, s.seat_number, qrData]
      );
      createdTickets.push(tkRes.rows[0]);
    }

    const txId = `ADM${Date.now()}${Math.floor(Math.random() * 90 + 10)}`;
    await client.query(
      `INSERT INTO payments (booking_id, amount, payment_method, transaction_id, status, paid_at)
       VALUES ($1, $2, $3, $4, 'SUCCESS', CURRENT_TIMESTAMP)`,
      [
        booking.id,
        originalAmount,
        ['VIETQR_ONLINE', 'SANDBOX_ONLINE', 'CASH_ON_BOARD'].includes(payment_method) ? payment_method : 'CASH_ON_BOARD',
        txId
      ]
    );

    if (userLookup.rows.length > 0) {
      await client.query(
        `INSERT INTO notifications (user_id, category_tag, title, message, is_unread, action_type, reference_id)
         VALUES ($1, 'Đặt vé Tổng đài', $2, $3, TRUE, 'OPEN_TICKETS', $4)`,
        [
          ownerUserId,
          `Tổng đài đã xuất vé đơn ${bookingCode}`,
          `Tuyến ${trip.route_name} • Ghế ${normalizedSeats.join(', ')} • Tổng tiền ${originalAmount.toLocaleString('vi-VN')}đ.`,
          bookingCode
        ]
      );
    }

    await client.query('COMMIT');
    return res.status(201).json({
      success: true,
      message: `Xuất vé tổng đài ${bookingCode} thành công.`,
      data: { booking, tickets: createdTickets }
    });
  } catch (error) {
    await client.query('ROLLBACK');
    console.error('admin.createCallCenterBooking error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi đặt vé hộ qua tổng đài.' });
  } finally {
    client.release();
  }
};

exports.cancelBookingAdmin = async (req, res) => {
  const client = await db.pool.connect();
  try {
    const bookingId = parseIntSafe(req.params.id);
    if (!bookingId) return res.status(400).json({ success: false, message: 'ID đơn vé không hợp lệ.' });

    const { reason } = req.body || {};

    await client.query('BEGIN');
    const bRes = await client.query(
      `SELECT b.*, t.departure_time, r.name AS route_name
       FROM bookings b
       JOIN trips t ON t.id = b.trip_id
       JOIN routes r ON r.id = t.route_id
       WHERE b.id = $1 FOR UPDATE`,
      [bookingId]
    );
    if (bRes.rows.length === 0) {
      await client.query('ROLLBACK');
      return res.status(404).json({ success: false, message: 'Không tìm thấy đơn đặt vé.' });
    }
    const booking = bRes.rows[0];
    if (['CANCELLED', 'REFUNDED'].includes(booking.status)) {
      await client.query('ROLLBACK');
      return res.status(400).json({ success: false, message: 'Đơn đặt vé này đã ở trạng thái Đã huỷ.' });
    }

    // Trả ghế về TRONG
    const seatsRes = await client.query('SELECT seat_code FROM booking_seats WHERE booking_id = $1', [bookingId]);
    const seatCodes = seatsRes.rows.map((r) => r.seat_code);
    if (seatCodes.length > 0) {
      await client.query(
        `UPDATE trip_seats SET status = 'TRONG', held_by_user_id = NULL, hold_expires_at = NULL
         WHERE trip_id = $1 AND seat_code = ANY($2::varchar[])`,
        [booking.trip_id, seatCodes]
      );
    }

    await client.query(
      `UPDATE bookings SET status = 'CANCELLED', updated_at = CURRENT_TIMESTAMP WHERE id = $1`,
      [bookingId]
    );

    await client.query(
      `UPDATE tickets SET status = 'DA_HUY', refund_amount = 0, cancelled_at = CURRENT_TIMESTAMP WHERE booking_id = $1`,
      [bookingId]
    );

    await client.query(
      `INSERT INTO notifications (user_id, category_tag, title, message, is_unread, action_type, reference_id)
       VALUES ($1, 'Hủy vé', $2, $3, TRUE, 'OPEN_TICKETS', $4)`,
      [
        booking.user_id,
        `Đơn ${booking.booking_code} đã bị hủy`,
        `Tổng đài đã chuyển vé đơn ${booking.booking_code} (${booking.route_name}) sang trạng thái Đã huỷ.${reason ? ` Lý do: ${reason}` : ''}`,
        booking.booking_code
      ]
    );

    await client.query('COMMIT');
    return res.json({
      success: true,
      message: `Đã hủy đơn ${booking.booking_code} và giải phóng ghế về trạng thái trống.`,
      data: { booking_code: booking.booking_code, ticket_status: 'DA_HUY' }
    });
  } catch (error) {
    await client.query('ROLLBACK');
    console.error('admin.cancelBookingAdmin error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi hủy đơn vé.' });
  } finally {
    client.release();
  }
};

exports.updateBookingPassengerStatus = async (req, res) => {
  try {
    const bookingId = parseIntSafe(req.params.id);
    const status = String(req.body?.status || '').trim().toUpperCase();
    if (!bookingId || !['CHUA_SOAT', 'DA_SOAT', 'DA_DEN'].includes(status)) {
      return res.status(400).json({ success: false, message: 'Trạng thái không hợp lệ (CHUA_SOAT, DA_SOAT, DA_DEN).' });
    }

    let query;
    if (status === 'CHUA_SOAT') {
      query = `UPDATE tickets SET status = 'SAP_DI', is_picked_up = FALSE, picked_up_at = NULL, picked_up_by_user_id = NULL, is_dropped_off = FALSE, dropped_off_at = NULL, dropped_off_by_user_id = NULL WHERE booking_id = $1 AND status != 'DA_HUY' RETURNING id`;
    } else if (status === 'DA_SOAT') {
      query = `UPDATE tickets SET status = 'SAP_DI', is_picked_up = TRUE, picked_up_at = COALESCE(picked_up_at, CURRENT_TIMESTAMP), picked_up_by_user_id = COALESCE(picked_up_by_user_id, $2), is_dropped_off = FALSE, dropped_off_at = NULL, dropped_off_by_user_id = NULL WHERE booking_id = $1 AND status != 'DA_HUY' RETURNING id`;
    } else {
      query = `UPDATE tickets SET status = 'DA_DI', is_picked_up = TRUE, picked_up_at = COALESCE(picked_up_at, CURRENT_TIMESTAMP), picked_up_by_user_id = COALESCE(picked_up_by_user_id, $2), is_dropped_off = TRUE, dropped_off_at = COALESCE(dropped_off_at, CURRENT_TIMESTAMP), dropped_off_by_user_id = $2 WHERE booking_id = $1 AND status != 'DA_HUY' RETURNING id`;
    }

    const params = status === 'CHUA_SOAT' ? [bookingId] : [bookingId, req.user.id];
    const updated = await db.query(query, params);
    if (updated.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy vé hợp lệ trong đơn này.' });
    }
    return res.json({ success: true, message: `Đã cập nhật trạng thái hành khách sang ${status}.` });
  } catch (error) {
    console.error('admin.updateBookingPassengerStatus error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi cập nhật trạng thái hành khách.' });
  }
};

// ============================================================================
// 4. ROUTES & STOPS CRUD
// ============================================================================
exports.getRoutes = async (req, res) => {
  try {
    const routesRes = await db.query(
      `SELECT r.*, r.base_price_thuong::float, r.base_price_vip::float,
              (SELECT COUNT(*)::int FROM trips t WHERE t.route_id = r.id) AS trips_count
       FROM routes r
       ORDER BY r.id ASC`
    );
    const stopsRes = await db.query(
      `SELECT * FROM route_stops ORDER BY route_id ASC, stop_order ASC`
    );
    const stopsMap = {};
    for (const s of stopsRes.rows) {
      if (!stopsMap[s.route_id]) stopsMap[s.route_id] = [];
      stopsMap[s.route_id].push(s);
    }
    const data = routesRes.rows.map((r) => ({ ...r, stops: stopsMap[r.id] || [] }));
    return res.json({ success: true, data });
  } catch (error) {
    console.error('admin.getRoutes error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải danh sách tuyến đường.' });
  }
};

exports.createRoute = async (req, res) => {
  try {
    const {
      code, name, origin_province, destination_province, origin, destination,
      direction = 'OUTBOUND', distance_km, estimated_duration_minutes,
      bus_class_option = 'BOTH', base_price_thuong, base_price_vip, is_active = true
    } = req.body;
    if (!code || !name || !origin_province || !destination_province || !origin || !destination) {
      return res.status(400).json({ success: false, message: 'Vui lòng nhập đầy đủ thông tin tuyến đường.' });
    }
    const priceThuong = bus_class_option === 'VIP'
      ? 0
      : (base_price_thuong !== undefined && base_price_thuong !== '' ? Number(base_price_thuong) : 120000);
    const priceVip = bus_class_option === 'THUONG'
      ? 0
      : (base_price_vip !== undefined && base_price_vip !== '' ? Number(base_price_vip) : 180000);

    const result = await db.query(
      `INSERT INTO routes (code, name, origin_province, destination_province, origin, destination, direction, distance_km, estimated_duration_minutes, base_price_thuong, base_price_vip, is_active)
       VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12)
       RETURNING *, base_price_thuong::float, base_price_vip::float`,
      [
        code.trim().toUpperCase(), name.trim(), origin_province.trim(), destination_province.trim(),
        origin.trim(), destination.trim(), direction,
        Number(distance_km || 100), Number(estimated_duration_minutes || 120),
        priceThuong, priceVip, Boolean(is_active)
      ]
    );
    return res.status(201).json({ success: true, message: 'Đã thêm tuyến đường mới.', data: result.rows[0] });
  } catch (error) {
    if (error.code === '23505') return res.status(409).json({ success: false, message: 'Mã tuyến đường đã tồn tại.' });
    console.error('admin.createRoute error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tạo tuyến đường.' });
  }
};

exports.updateRoute = async (req, res) => {
  try {
    const id = parseIntSafe(req.params.id);
    if (!id) return res.status(400).json({ success: false, message: 'ID tuyến không hợp lệ.' });
    const { code, name, origin_province, destination_province, origin, destination, direction, distance_km, estimated_duration_minutes, base_price_thuong, base_price_vip, is_active } = req.body;
    const result = await db.query(
      `UPDATE routes
       SET code = COALESCE($1, code),
           name = COALESCE($2, name),
           origin_province = COALESCE($3, origin_province),
           destination_province = COALESCE($4, destination_province),
           origin = COALESCE($5, origin),
           destination = COALESCE($6, destination),
           direction = COALESCE($7, direction),
           distance_km = COALESCE($8, distance_km),
           estimated_duration_minutes = COALESCE($9, estimated_duration_minutes),
           base_price_thuong = COALESCE($10, base_price_thuong),
           base_price_vip = COALESCE($11, base_price_vip),
           is_active = COALESCE($12, is_active)
       WHERE id = $13
       RETURNING *, base_price_thuong::float, base_price_vip::float`,
      [
        code ? code.trim().toUpperCase() : null, name || null, origin_province || null,
        destination_province || null, origin || null, destination || null, direction || null,
        distance_km !== undefined ? Number(distance_km) : null,
        estimated_duration_minutes !== undefined ? Number(estimated_duration_minutes) : null,
        base_price_thuong !== undefined ? Number(base_price_thuong) : null,
        base_price_vip !== undefined ? Number(base_price_vip) : null,
        is_active !== undefined ? Boolean(is_active) : null,
        id
      ]
    );
    if (result.rows.length === 0) return res.status(404).json({ success: false, message: 'Không tìm thấy tuyến.' });
    return res.json({ success: true, message: 'Cập nhật tuyến đường thành công.', data: result.rows[0] });
  } catch (error) {
    console.error('admin.updateRoute error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi cập nhật tuyến đường.' });
  }
};

exports.deleteRoute = async (req, res) => {
  try {
    const id = parseIntSafe(req.params.id);
    if (!id) return res.status(400).json({ success: false, message: 'ID tuyến không hợp lệ.' });

    const bookingCheck = await db.query(
      `SELECT COUNT(*)::int AS cnt
       FROM bookings b
       JOIN trips t ON t.id = b.trip_id
       WHERE t.route_id = $1`,
      [id]
    );
    if (bookingCheck.rows[0].cnt > 0) {
      return res.status(409).json({
        success: false,
        message: 'Tuyến đường này đã có lịch sử đơn đặt vé nên không thể xóa. Bạn có thể bấm "Ẩn tuyến" thay thế.'
      });
    }

    const del = await db.query('DELETE FROM routes WHERE id = $1 RETURNING id, name', [id]);
    if (del.rows.length === 0) return res.status(404).json({ success: false, message: 'Không tìm thấy tuyến đường.' });
    return res.json({ success: true, message: `Đã xóa tuyến "${del.rows[0].name}".` });
  } catch (error) {
    if (error.code === '23503') {
      return res.status(409).json({ success: false, message: 'Tuyến đang được tham chiếu bởi dữ liệu khác, không thể xóa.' });
    }
    console.error('admin.deleteRoute error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi xóa tuyến đường.' });
  }
};

exports.createStop = async (req, res) => {
  try {
    const routeId = parseIntSafe(req.params.routeId);
    const { stop_name, address, stop_order, estimated_offset_minutes = 0, pickup_allowed = true, dropoff_allowed = true } = req.body;
    if (!routeId || !stop_name || !address || !stop_order) {
      return res.status(400).json({ success: false, message: 'Vui lòng nhập tên điểm dừng, địa chỉ và thứ tự.' });
    }
    const result = await db.query(
      `INSERT INTO route_stops (route_id, stop_name, address, stop_order, estimated_offset_minutes, pickup_allowed, dropoff_allowed)
       VALUES ($1, $2, $3, $4, $5, $6, $7)
       RETURNING *`,
      [routeId, stop_name.trim(), address.trim(), Number(stop_order), Number(estimated_offset_minutes), Boolean(pickup_allowed), Boolean(dropoff_allowed)]
    );
    return res.status(201).json({ success: true, message: 'Đã thêm điểm dừng.', data: result.rows[0] });
  } catch (error) {
    if (error.code === '23505') return res.status(409).json({ success: false, message: 'Thứ tự điểm dừng (stop_order) đã tồn tại trên tuyến này.' });
    console.error('admin.createStop error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi thêm điểm dừng.' });
  }
};

exports.updateStop = async (req, res) => {
  try {
    const stopId = parseIntSafe(req.params.stopId);
    const { stop_name, address, stop_order, estimated_offset_minutes, pickup_allowed, dropoff_allowed } = req.body;
    const result = await db.query(
      `UPDATE route_stops
       SET stop_name = COALESCE($1, stop_name),
           address = COALESCE($2, address),
           stop_order = COALESCE($3, stop_order),
           estimated_offset_minutes = COALESCE($4, estimated_offset_minutes),
           pickup_allowed = COALESCE($5, pickup_allowed),
           dropoff_allowed = COALESCE($6, dropoff_allowed)
       WHERE id = $7 RETURNING *`,
      [
        stop_name || null, address || null,
        stop_order !== undefined ? Number(stop_order) : null,
        estimated_offset_minutes !== undefined ? Number(estimated_offset_minutes) : null,
        pickup_allowed !== undefined ? Boolean(pickup_allowed) : null,
        dropoff_allowed !== undefined ? Boolean(dropoff_allowed) : null,
        stopId
      ]
    );
    if (result.rows.length === 0) return res.status(404).json({ success: false, message: 'Không tìm thấy điểm dừng.' });
    return res.json({ success: true, message: 'Đã cập nhật điểm dừng.', data: result.rows[0] });
  } catch (error) {
    console.error('admin.updateStop error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi cập nhật điểm dừng.' });
  }
};

exports.deleteStop = async (req, res) => {
  try {
    const stopId = parseIntSafe(req.params.stopId);
    await db.query('DELETE FROM route_stops WHERE id = $1', [stopId]);
    return res.json({ success: true, message: 'Đã xóa điểm dừng.' });
  } catch (error) {
    if (error.code === '23503') return res.status(409).json({ success: false, message: 'Điểm dừng đang được gắn với đơn đặt vé, không thể xóa.' });
    console.error('admin.deleteStop error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi xóa điểm dừng.' });
  }
};

exports.updateRouteStopsTimes = async (req, res) => {
  const client = await db.pool.connect();
  try {
    const routeId = parseIntSafe(req.params.routeId);
    const { stops } = req.body || {};
    if (!routeId || !Array.isArray(stops) || stops.length === 0) {
      return res.status(400).json({ success: false, message: 'Vui lòng cung cấp danh sách thời gian điểm đón/trả.' });
    }

    await client.query('BEGIN');
    let maxOffset = 0;
    for (const s of stops) {
      const sid = parseIntSafe(s.id);
      const offset = parseIntSafe(s.estimated_offset_minutes, 0);
      if (!sid || offset < 0) {
        await client.query('ROLLBACK');
        return res.status(400).json({ success: false, message: 'Thời gian lệch (phút) phải là số nguyên không âm.' });
      }
      if (offset > maxOffset) maxOffset = offset;

      await client.query(
        `UPDATE route_stops
         SET estimated_offset_minutes = $1,
             pickup_allowed = COALESCE($2, pickup_allowed),
             dropoff_allowed = COALESCE($3, dropoff_allowed)
         WHERE id = $4 AND route_id = $5`,
        [
          offset,
          s.pickup_allowed !== undefined ? Boolean(s.pickup_allowed) : null,
          s.dropoff_allowed !== undefined ? Boolean(s.dropoff_allowed) : null,
          sid,
          routeId
        ]
      );
    }

    if (maxOffset > 0) {
      await client.query(
        `UPDATE routes SET estimated_duration_minutes = $1 WHERE id = $2`,
        [maxOffset, routeId]
      );
      await client.query(
        `UPDATE trips
         SET arrival_time = departure_time + ($1 || ' minutes')::INTERVAL
         WHERE route_id = $2 AND status IN ('DA_NHAN', 'CHO_NHAN')`,
        [maxOffset, routeId]
      );
    }

    const updatedStops = await client.query(
      `SELECT * FROM route_stops WHERE route_id = $1 ORDER BY stop_order ASC`,
      [routeId]
    );
    await client.query('COMMIT');
    return res.json({
      success: true,
      message: 'Đã cập nhật thời gian các điểm đón/trả và đồng bộ lịch tuyến.',
      data: updatedStops.rows
    });
  } catch (error) {
    await client.query('ROLLBACK');
    console.error('admin.updateRouteStopsTimes error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi cập nhật thời gian điểm dừng.' });
  } finally {
    client.release();
  }
};

// ============================================================================
// 5. BUSES CRUD
// ============================================================================
exports.getBuses = async (req, res) => {
  try {
    const result = await db.query(
      `SELECT b.*,
              (SELECT COUNT(*)::int FROM trips t WHERE t.bus_id = b.id AND t.status != 'HUY') AS trips_count
       FROM buses b ORDER BY b.id ASC`
    );
    return res.json({ success: true, data: result.rows });
  } catch (error) {
    console.error('admin.getBuses error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải đội xe.' });
  }
};

exports.createBus = async (req, res) => {
  try {
    const { plate_number, bus_class = 'THUONG', seat_capacity, seat_floors = 2, model_name, status = 'ACTIVE' } = req.body;
    if (!plate_number || !model_name) {
      return res.status(400).json({ success: false, message: 'Vui lòng nhập biển số và dòng xe.' });
    }
    const resolvedCap = Number(seat_capacity || (bus_class === 'VIP' ? 30 : 40));
    const result = await db.query(
      `INSERT INTO buses (plate_number, bus_class, seat_capacity, seat_floors, model_name, status)
       VALUES ($1, $2, $3, $4, $5, $6) RETURNING *`,
      [plate_number.trim().toUpperCase(), bus_class, resolvedCap, Number(seat_floors), model_name.trim(), status]
    );
    return res.status(201).json({ success: true, message: 'Đã thêm xe mới.', data: result.rows[0] });
  } catch (error) {
    if (error.code === '23505') return res.status(409).json({ success: false, message: 'Biển số xe đã tồn tại.' });
    console.error('admin.createBus error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi thêm xe.' });
  }
};

exports.updateBus = async (req, res) => {
  try {
    const id = parseIntSafe(req.params.id);
    const { plate_number, bus_class, seat_capacity, seat_floors, model_name, status } = req.body;
    const result = await db.query(
      `UPDATE buses
       SET plate_number = COALESCE($1, plate_number),
           bus_class = COALESCE($2, bus_class),
           seat_capacity = COALESCE($3, seat_capacity),
           seat_floors = COALESCE($4, seat_floors),
           model_name = COALESCE($5, model_name),
           status = COALESCE($6, status)
       WHERE id = $7 RETURNING *`,
      [
        plate_number ? plate_number.trim().toUpperCase() : null,
        bus_class || null,
        seat_capacity !== undefined ? Number(seat_capacity) : null,
        seat_floors !== undefined ? Number(seat_floors) : null,
        model_name || null,
        status || null,
        id
      ]
    );
    if (result.rows.length === 0) return res.status(404).json({ success: false, message: 'Không tìm thấy xe.' });
    return res.json({ success: true, message: 'Cập nhật thông tin xe thành công.', data: result.rows[0] });
  } catch (error) {
    console.error('admin.updateBus error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi cập nhật xe.' });
  }
};

exports.deleteBus = async (req, res) => {
  try {
    const id = parseIntSafe(req.params.id);
    const result = await db.query('DELETE FROM buses WHERE id = $1 RETURNING id', [id]);
    if (result.rows.length === 0) return res.status(404).json({ success: false, message: 'Không tìm thấy xe.' });
    return res.json({ success: true, message: 'Đã xóa xe.' });
  } catch (error) {
    if (error.code === '23503') return res.status(409).json({ success: false, message: 'Xe đang có chuyến được phân công, hãy chuyển sang trạng thái INACTIVE/MAINTENANCE.' });
    console.error('admin.deleteBus error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi xóa xe.' });
  }
};

// ============================================================================
// 6. USERS & STAFF MANAGEMENT
// ============================================================================
exports.getUsers = async (req, res) => {
  try {
    const { role, search, is_active } = req.query;
    const params = [];
    const conditions = [];

    if (role && role !== 'ALL') {
      params.push(role);
      conditions.push(`u.role = $${params.length}`);
    }
    if (is_active === 'true' || is_active === 'false') {
      params.push(is_active === 'true');
      conditions.push(`u.is_active = $${params.length}`);
    }
    if (search && search.trim()) {
      params.push(`%${search.trim()}%`);
      conditions.push(`(u.name ILIKE $${params.length} OR u.phone ILIKE $${params.length} OR u.email ILIKE $${params.length})`);
    }

    const whereClause = conditions.length > 0 ? `WHERE ${conditions.join(' AND ')}` : '';
    const result = await db.query(
      `SELECT u.id, u.name, u.phone, u.email, u.role, u.driver_license,
              u.membership_tier, u.qualifying_trips_6m,
              u.total_hours_driven::float, u.total_trips_completed, u.total_trips_assisted,
              u.on_time_rate::float, u.is_active, u.created_at,
              (SELECT COUNT(*)::int FROM bookings b WHERE b.user_id = u.id AND b.status = 'CONFIRMED') AS confirmed_bookings_count,
              (SELECT COALESCE(ROUND(AVG(tr.rating)::numeric, 1), 0)::float FROM trip_reviews tr WHERE tr.staff_id = u.id) AS avg_rating
       FROM users u
       ${whereClause}
       ORDER BY u.id ASC`,
      params
    );
    return res.json({ success: true, data: result.rows });
  } catch (error) {
    console.error('admin.getUsers error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải danh sách người dùng.' });
  }
};

exports.createUser = async (req, res) => {
  try {
    const { name, phone, email, password, role = 'KHACH_HANG', driver_license, membership_tier = 'CHUA_XEP_HANG' } = req.body;
    if (!name || !phone || !email || !password) {
      return res.status(400).json({ success: false, message: 'Vui lòng nhập đầy đủ họ tên, SĐT, email và mật khẩu.' });
    }
    if (!PHONE_REGEX.test(phone.trim())) {
      return res.status(400).json({ success: false, message: 'Số điện thoại không hợp lệ (10 chữ số, bắt đầu bằng 0).' });
    }
    if (!EMAIL_REGEX.test(email.trim())) {
      return res.status(400).json({ success: false, message: 'Email không hợp lệ.' });
    }
    if (String(password).length < 6) {
      return res.status(400).json({ success: false, message: 'Mật khẩu tối thiểu 6 ký tự.' });
    }

    const hash = await bcrypt.hash(String(password), 10);
    const result = await db.query(
      `INSERT INTO users (name, phone, email, password_hash, role, driver_license, membership_tier)
       VALUES ($1, $2, $3, $4, $5, $6, $7)
       RETURNING id, name, phone, email, role, driver_license, membership_tier, is_active, created_at`,
      [name.trim(), phone.trim(), email.trim().toLowerCase(), hash, role, driver_license || null, membership_tier]
    );
    return res.status(201).json({ success: true, message: 'Tạo tài khoản thành công.', data: result.rows[0] });
  } catch (error) {
    if (error.code === '23505') return res.status(409).json({ success: false, message: 'Số điện thoại hoặc email đã tồn tại.' });
    console.error('admin.createUser error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tạo tài khoản.' });
  }
};

exports.updateUser = async (req, res) => {
  try {
    const id = parseIntSafe(req.params.id);
    if (!id) return res.status(400).json({ success: false, message: 'ID không hợp lệ.' });
    const { name, phone, email, role, driver_license, membership_tier, qualifying_trips_6m, is_active } = req.body;

    if (id === req.user.id && is_active === false) {
      return res.status(400).json({ success: false, message: 'Không thể tự khóa tài khoản quản trị đang đăng nhập.' });
    }

    const result = await db.query(
      `UPDATE users
       SET name = COALESCE($1, name),
           phone = COALESCE($2, phone),
           email = COALESCE($3, email),
           role = COALESCE($4, role),
           driver_license = $5,
           membership_tier = COALESCE($6, membership_tier),
           qualifying_trips_6m = COALESCE($7, qualifying_trips_6m),
           is_active = COALESCE($8, is_active),
           updated_at = CURRENT_TIMESTAMP
       WHERE id = $9
       RETURNING id, name, phone, email, role, driver_license, membership_tier, qualifying_trips_6m, is_active`,
      [
        name || null, phone || null, email ? email.trim().toLowerCase() : null,
        role || null, driver_license !== undefined ? (driver_license || null) : null,
        membership_tier || null,
        qualifying_trips_6m !== undefined ? Number(qualifying_trips_6m) : null,
        is_active !== undefined ? Boolean(is_active) : null,
        id
      ]
    );
    if (result.rows.length === 0) return res.status(404).json({ success: false, message: 'Không tìm thấy người dùng.' });
    return res.json({ success: true, message: 'Cập nhật người dùng thành công.', data: result.rows[0] });
  } catch (error) {
    if (error.code === '23505') return res.status(409).json({ success: false, message: 'SĐT hoặc email bị trùng.' });
    console.error('admin.updateUser error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi cập nhật người dùng.' });
  }
};

exports.resetUserPassword = async (req, res) => {
  try {
    const id = parseIntSafe(req.params.id);
    const { new_password } = req.body || {};
    if (!id || !new_password || String(new_password).length < 6) {
      return res.status(400).json({ success: false, message: 'Mật khẩu mới cần tối thiểu 6 ký tự.' });
    }
    const hash = await bcrypt.hash(String(new_password), 10);
    const result = await db.query(
      `UPDATE users SET password_hash = $1, updated_at = CURRENT_TIMESTAMP WHERE id = $2 RETURNING id, name`,
      [hash, id]
    );
    if (result.rows.length === 0) return res.status(404).json({ success: false, message: 'Không tìm thấy người dùng.' });
    return res.json({ success: true, message: `Đã đặt lại mật khẩu cho ${result.rows[0].name}.` });
  } catch (error) {
    console.error('admin.resetUserPassword error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi đặt lại mật khẩu.' });
  }
};

// ============================================================================
// 7. VOUCHERS & PEAK HOLIDAYS
// ============================================================================
exports.getVouchers = async (req, res) => {
  try {
    const result = await db.query(
      `SELECT *, discount_value::float, max_discount::float, min_order_amount::float
       FROM vouchers ORDER BY id ASC`
    );
    return res.json({ success: true, data: result.rows });
  } catch (error) {
    console.error('admin.getVouchers error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải danh sách voucher.' });
  }
};

exports.createVoucher = async (req, res) => {
  try {
    const {
      code, title, description, category = 'ORDER_CONDITION', required_tier = null,
      discount_type = 'FIXED_AMOUNT', discount_value, max_discount = null,
      min_order_amount = 0, min_seat_count = 1, valid_from, valid_to,
      exclude_peak_holidays = false, max_usage = 1000, is_active = true
    } = req.body;

    if (!code || !title || !description || !discount_value || !valid_from || !valid_to) {
      return res.status(400).json({ success: false, message: 'Vui lòng nhập đầy đủ thông tin mã giảm giá.' });
    }

    const result = await db.query(
      `INSERT INTO vouchers (code, title, description, category, required_tier, discount_type, discount_value, max_discount, min_order_amount, min_seat_count, valid_from, valid_to, exclude_peak_holidays, max_usage, is_active)
       VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,$15)
       RETURNING *, discount_value::float, max_discount::float, min_order_amount::float`,
      [
        code.trim().toUpperCase(), title.trim(), description.trim(), category,
        category === 'MEMBERSHIP' ? (required_tier || 'BAC') : null,
        discount_type, Number(discount_value),
        max_discount ? Number(max_discount) : null,
        Number(min_order_amount || 0), Number(min_seat_count || 1),
        valid_from, valid_to, Boolean(exclude_peak_holidays), Number(max_usage || 1000), Boolean(is_active)
      ]
    );
    return res.status(201).json({ success: true, message: 'Đã tạo voucher mới.', data: result.rows[0] });
  } catch (error) {
    if (error.code === '23505') return res.status(409).json({ success: false, message: 'Mã voucher đã tồn tại.' });
    console.error('admin.createVoucher error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tạo voucher.' });
  }
};

exports.updateVoucher = async (req, res) => {
  try {
    const id = parseIntSafe(req.params.id);
    const {
      title, description, category, required_tier, discount_type, discount_value,
      max_discount, min_order_amount, min_seat_count, valid_from, valid_to,
      exclude_peak_holidays, max_usage, is_active
    } = req.body;

    const result = await db.query(
      `UPDATE vouchers
       SET title = COALESCE($1, title),
           description = COALESCE($2, description),
           category = COALESCE($3, category),
           required_tier = $4,
           discount_type = COALESCE($5, discount_type),
           discount_value = COALESCE($6, discount_value),
           max_discount = $7,
           min_order_amount = COALESCE($8, min_order_amount),
           min_seat_count = COALESCE($9, min_seat_count),
           valid_from = COALESCE($10, valid_from),
           valid_to = COALESCE($11, valid_to),
           exclude_peak_holidays = COALESCE($12, exclude_peak_holidays),
           max_usage = COALESCE($13, max_usage),
           is_active = COALESCE($14, is_active)
       WHERE id = $15
       RETURNING *, discount_value::float, max_discount::float, min_order_amount::float`,
      [
        title || null, description || null, category || null,
        required_tier !== undefined ? (required_tier || null) : null,
        discount_type || null,
        discount_value !== undefined ? Number(discount_value) : null,
        max_discount !== undefined ? (max_discount ? Number(max_discount) : null) : null,
        min_order_amount !== undefined ? Number(min_order_amount) : null,
        min_seat_count !== undefined ? Number(min_seat_count) : null,
        valid_from || null, valid_to || null,
        exclude_peak_holidays !== undefined ? Boolean(exclude_peak_holidays) : null,
        max_usage !== undefined ? Number(max_usage) : null,
        is_active !== undefined ? Boolean(is_active) : null,
        id
      ]
    );
    if (result.rows.length === 0) return res.status(404).json({ success: false, message: 'Không tìm thấy voucher.' });
    return res.json({ success: true, message: 'Cập nhật voucher thành công.', data: result.rows[0] });
  } catch (error) {
    console.error('admin.updateVoucher error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi cập nhật voucher.' });
  }
};

exports.deleteVoucher = async (req, res) => {
  try {
    const id = parseIntSafe(req.params.id);
    await db.query('DELETE FROM vouchers WHERE id = $1', [id]);
    return res.json({ success: true, message: 'Đã xóa voucher.' });
  } catch (error) {
    if (error.code === '23503') return res.status(409).json({ success: false, message: 'Voucher đã gắn với đơn hàng, hãy tắt kích hoạt thay vì xóa.' });
    console.error('admin.deleteVoucher error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi xóa voucher.' });
  }
};

exports.getPeakHolidays = async (req, res) => {
  try {
    const result = await db.query('SELECT * FROM peak_holidays ORDER BY start_date ASC');
    return res.json({ success: true, data: result.rows });
  } catch (error) {
    console.error('admin.getPeakHolidays error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải ngày lễ cao điểm.' });
  }
};

exports.createPeakHoliday = async (req, res) => {
  try {
    const { name, start_date, end_date, note } = req.body;
    if (!name || !start_date || !end_date) {
      return res.status(400).json({ success: false, message: 'Vui lòng nhập tên dịp lễ, ngày bắt đầu và kết thúc.' });
    }
    const result = await db.query(
      `INSERT INTO peak_holidays (name, start_date, end_date, note) VALUES ($1, $2, $3, $4) RETURNING *`,
      [name.trim(), start_date, end_date, note || null]
    );
    return res.status(201).json({ success: true, message: 'Đã thêm ngày lễ cao điểm.', data: result.rows[0] });
  } catch (error) {
    console.error('admin.createPeakHoliday error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi thêm ngày lễ.' });
  }
};

exports.deletePeakHoliday = async (req, res) => {
  try {
    const id = parseIntSafe(req.params.id);
    await db.query('DELETE FROM peak_holidays WHERE id = $1', [id]);
    return res.json({ success: true, message: 'Đã xóa ngày lễ cao điểm.' });
  } catch (error) {
    console.error('admin.deletePeakHoliday error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi xóa ngày lễ.' });
  }
};

// ============================================================================
// 8. REVIEWS & NOTIFICATIONS BROADCAST
// ============================================================================
exports.getReviews = async (req, res) => {
  try {
    const { staff_role, rating } = req.query;
    const params = [];
    const conditions = [];
    if (staff_role && staff_role !== 'ALL') {
      params.push(staff_role);
      conditions.push(`tr.staff_role = $${params.length}`);
    }
    if (rating && rating !== 'ALL') {
      const rVal = parseIntSafe(rating);
      if (rVal) {
        params.push(rVal);
        conditions.push(`tr.rating = $${params.length}`);
      }
    }
    const whereClause = conditions.length > 0 ? `WHERE ${conditions.join(' AND ')}` : '';
    const result = await db.query(
      `SELECT tr.id, tr.trip_id, tr.ticket_id, tr.staff_role, tr.rating, tr.comment, tr.created_at,
              c.name AS customer_name, c.phone AS customer_phone,
              s.name AS staff_name, s.phone AS staff_phone,
              r.name AS route_name, t.trip_code, t.departure_time
       FROM trip_reviews tr
       JOIN users c ON c.id = tr.customer_id
       JOIN users s ON s.id = tr.staff_id
       JOIN trips t ON t.id = tr.trip_id
       JOIN routes r ON r.id = t.route_id
       ${whereClause}
       ORDER BY tr.created_at DESC
       LIMIT 200`,
      params
    );
    return res.json({ success: true, data: result.rows });
  } catch (error) {
    console.error('admin.getReviews error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải danh sách đánh giá.' });
  }
};

exports.deleteReview = async (req, res) => {
  try {
    const id = parseIntSafe(req.params.id);
    await db.query('DELETE FROM trip_reviews WHERE id = $1', [id]);
    return res.json({ success: true, message: 'Đã xóa đánh giá.' });
  } catch (error) {
    console.error('admin.deleteReview error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi xóa đánh giá.' });
  }
};

exports.getNotifications = async (req, res) => {
  try {
    const result = await db.query(
      `SELECT n.*, u.name AS user_name, u.phone AS user_phone, u.role AS user_role
       FROM notifications n
       JOIN users u ON u.id = n.user_id
       ORDER BY n.created_at DESC
       LIMIT 100`
    );
    return res.json({ success: true, data: result.rows });
  } catch (error) {
    console.error('admin.getNotifications error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải lịch sử thông báo.' });
  }
};

exports.broadcastNotification = async (req, res) => {
  try {
    const { target_type = 'ROLE', target_role = 'KHACH_HANG', user_id, trip_id, category_tag = 'Thông báo nhà xe', title, message, action_type = 'NONE' } = req.body;
    if (!title || !message) {
      return res.status(400).json({ success: false, message: 'Vui lòng nhập tiêu đề và nội dung thông báo.' });
    }

    let userIds = [];
    if (target_type === 'USER' && user_id) {
      userIds = [Number(user_id)];
    } else if (target_type === 'TRIP' && trip_id) {
      const r = await db.query(`SELECT DISTINCT user_id FROM bookings WHERE trip_id = $1 AND status = 'CONFIRMED'`, [Number(trip_id)]);
      userIds = r.rows.map((x) => x.user_id);
    } else {
      const r = target_role === 'ALL'
        ? await db.query('SELECT id FROM users WHERE is_active = TRUE')
        : await db.query('SELECT id FROM users WHERE role = $1 AND is_active = TRUE', [target_role]);
      userIds = r.rows.map((x) => x.id);
    }

    if (userIds.length === 0) {
      return res.status(400).json({ success: false, message: 'Không tìm thấy người nhận phù hợp.' });
    }

    const validAction = ['NONE', 'OPEN_SCHEDULE', 'OPEN_SHIFT_DETAIL', 'OPEN_TICKETS', 'OPEN_MEMBERSHIP'].includes(action_type) ? action_type : 'NONE';
    for (const uid of userIds) {
      await db.query(
        `INSERT INTO notifications (user_id, category_tag, title, message, is_unread, action_type)
         VALUES ($1, $2, $3, $4, TRUE, $5)`,
        [uid, category_tag.trim(), title.trim(), message.trim(), validAction]
      );
    }

    return res.status(201).json({
      success: true,
      message: `Đã gửi thông báo tới ${userIds.length} người dùng.`,
      data: { sent_count: userIds.length }
    });
  } catch (error) {
    console.error('admin.broadcastNotification error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi gửi thông báo.' });
  }
};
