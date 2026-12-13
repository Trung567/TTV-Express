const db = require('../config/db');
const { releaseExpiredSeatLocks } = require('../utils/seatLock');

const formatTimeHHMM = (dateObj) => {
  const d = new Date(dateObj);
  const hh = String(d.getHours()).padStart(2, '0');
  const mm = String(d.getMinutes()).padStart(2, '0');
  return `${hh}:${mm}`;
};

const formatDateDDMMYYYY = (dateObj) => {
  const d = new Date(dateObj);
  const dd = String(d.getDate()).padStart(2, '0');
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  const yyyy = d.getFullYear();
  return `${dd}/${mm}/${yyyy}`;
};

const formatDateTimeVN = (dateObj) => {
  if (!dateObj) return null;
  const d = new Date(dateObj);
  if (Number.isNaN(d.getTime())) return null;
  return `${formatTimeHHMM(d)} • ${formatDateDDMMYYYY(d)}`;
};

const formatDurationText = (minutes) => {
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  if (h <= 0) return `${m}p`;
  if (m === 0) return `${h}h`;
  return `${h}h ${m}p`;
};

const computeEstimatedStopTime = (departureTime, offsetMinutes) => {
  const d = new Date(new Date(departureTime).getTime() + (offsetMinutes || 0) * 60000);
  return formatTimeHHMM(d);
};

// Tìm kiếm chuyến xe theo điểm đi, điểm đến, ngày đi (YYYY-MM-DD) và hạng xe (THUONG / VIP)
exports.searchTrips = async (req, res) => {
  try {
    await releaseExpiredSeatLocks();
    const { origin, destination, date, bus_class } = req.query;

    let query = `
      SELECT
        t.id, t.trip_code, t.route_id, t.bus_id, t.bus_class,
        t.driver_id, t.assistant_id,
        t.departure_time, t.arrival_time, t.price::float, t.status,
        r.name AS route_name, r.origin_province, r.destination_province,
        r.origin, r.destination, r.direction, r.estimated_duration_minutes,
        b.plate_number, b.model_name, b.seat_capacity,
        d.name AS driver_name, d.phone AS driver_phone,
        a.name AS assistant_name, a.phone AS assistant_phone,
        COUNT(CASE WHEN s.status = 'TRONG' THEN 1 END)::int AS available_seats_count
      FROM trips t
      JOIN routes r ON t.route_id = r.id
      JOIN buses b ON t.bus_id = b.id
      LEFT JOIN users d ON t.driver_id = d.id
      LEFT JOIN users a ON t.assistant_id = a.id
      LEFT JOIN trip_seats s ON s.trip_id = t.id
      WHERE t.status != 'HUY'
    `;
    const params = [];

    if (origin && origin.trim()) {
      params.push(`%${origin.trim()}%`);
      query += ` AND (r.origin_province ILIKE $${params.length} OR r.origin ILIKE $${params.length})`;
    }
    if (destination && destination.trim()) {
      params.push(`%${destination.trim()}%`);
      query += ` AND (r.destination_province ILIKE $${params.length} OR r.destination ILIKE $${params.length})`;
    }
    if (date && date.trim()) {
      params.push(date.trim());
      query += ` AND DATE(t.departure_time) = $${params.length}::date`;
    } else {
      query += ` AND DATE(t.departure_time) >= CURRENT_DATE`;
    }
    if (bus_class && bus_class.trim()) {
      const normalizedClass = bus_class.trim().toUpperCase().includes('VIP') ? 'VIP' : 'THUONG';
      params.push(normalizedClass);
      query += ` AND t.bus_class = $${params.length}`;
    }

    query += `
      GROUP BY t.id, r.id, b.id, d.id, a.id
      ORDER BY t.departure_time ASC
      LIMIT 60
    `;

    const tripsRes = await db.query(query, params);
    const routeIds = [...new Set(tripsRes.rows.map((row) => row.route_id))];

    const stopsByRoute = {};
    if (routeIds.length > 0) {
      const stopsRes = await db.query(
        `SELECT id, route_id, stop_name, address, stop_order,
                estimated_offset_minutes, pickup_allowed, dropoff_allowed
         FROM route_stops
         WHERE route_id = ANY($1::int[])
         ORDER BY route_id ASC, stop_order ASC`,
        [routeIds]
      );
      for (const st of stopsRes.rows) {
        if (!stopsByRoute[st.route_id]) stopsByRoute[st.route_id] = [];
        stopsByRoute[st.route_id].push(st);
      }
    }

    const formatted = tripsRes.rows.map((row) => {
      const routeStops = (stopsByRoute[row.route_id] || []).map((st) => ({
        ...st,
        estimated_time: computeEstimatedStopTime(row.departure_time, st.estimated_offset_minutes)
      }));
      const firstPickup = routeStops.find((s) => s.pickup_allowed) || routeStops[0];
      const lastDropoff = [...routeStops].reverse().find((s) => s.dropoff_allowed) || routeStops[routeStops.length - 1];

      return {
        id: row.id,
        trip_code: row.trip_code,
        route_id: row.route_id,
        route_name: row.route_name,
        origin: row.origin_province || row.origin,
        destination: row.destination_province || row.destination,
        direction: row.direction,
        bus_id: row.bus_id,
        plate_number: row.plate_number,
        model_name: row.model_name,
        bus_class: row.bus_class,
        seat_capacity: row.seat_capacity,
        driver_id: row.driver_id,
        driver_name: row.driver_name,
        driver_phone: row.driver_phone,
        assistant_id: row.assistant_id,
        assistant_name: row.assistant_name,
        assistant_phone: row.assistant_phone,
        departure_time: formatTimeHHMM(row.departure_time),
        arrival_time: formatTimeHHMM(row.arrival_time),
        departure_iso: row.departure_time,
        departure_timestamp_millis: new Date(row.departure_time).getTime(),
        price: row.price,
        status: row.status,
        available_seats_count: row.available_seats_count,
        stops: routeStops,
        operator_name: 'TTV Express',
        bus_type_detail: row.bus_class === 'VIP' ? 'VIP' : 'Thường',
        pickup_point: firstPickup ? firstPickup.stop_name : row.origin,
        dropoff_point: lastDropoff ? lastDropoff.stop_name : row.destination,
        duration_text: formatDurationText(row.estimated_duration_minutes || 90)
      };
    });

    return res.json({ success: true, data: formatted });
  } catch (error) {
    console.error('searchTrips error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tìm kiếm chuyến xe.' });
  }
};

exports.getTripById = async (req, res) => {
  try {
    await releaseExpiredSeatLocks();
    const { id } = req.params;

    const tripRes = await db.query(
      `SELECT
         t.*, t.price::float,
         r.name AS route_name, r.origin_province, r.destination_province,
         r.origin, r.destination, r.direction, r.estimated_duration_minutes,
         b.plate_number, b.model_name, b.seat_capacity,
         d.name AS driver_name, d.phone AS driver_phone,
         a.name AS assistant_name, a.phone AS assistant_phone,
         COUNT(CASE WHEN s.status = 'TRONG' THEN 1 END)::int AS available_seats_count
       FROM trips t
       JOIN routes r ON t.route_id = r.id
       JOIN buses b ON t.bus_id = b.id
       LEFT JOIN users d ON t.driver_id = d.id
       LEFT JOIN users a ON t.assistant_id = a.id
       LEFT JOIN trip_seats s ON s.trip_id = t.id
       WHERE t.id = $1
       GROUP BY t.id, r.id, b.id, d.id, a.id`,
      [id]
    );
    if (tripRes.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy chuyến xe.' });
    }

    const row = tripRes.rows[0];
    const stopsRes = await db.query(
      `SELECT id, route_id, stop_name, address, stop_order,
              estimated_offset_minutes, pickup_allowed, dropoff_allowed
       FROM route_stops
       WHERE route_id = $1
       ORDER BY stop_order ASC`,
      [row.route_id]
    );

    const stops = stopsRes.rows.map((st) => ({
      ...st,
      estimated_time: computeEstimatedStopTime(row.departure_time, st.estimated_offset_minutes)
    }));
    const firstPickup = stops.find((s) => s.pickup_allowed) || stops[0];
    const lastDropoff = [...stops].reverse().find((s) => s.dropoff_allowed) || stops[stops.length - 1];

    return res.json({
      success: true,
      data: {
        ...row,
        origin: row.origin_province || row.origin,
        destination: row.destination_province || row.destination,
        departure_time: formatTimeHHMM(row.departure_time),
        arrival_time: formatTimeHHMM(row.arrival_time),
        departure_iso: row.departure_time,
        departure_timestamp_millis: new Date(row.departure_time).getTime(),
        available_seats_count: row.available_seats_count,
        operator_name: 'TTV Express',
        duration_text: formatDurationText(row.estimated_duration_minutes || 90),
        bus_type_detail: row.bus_class === 'VIP' ? 'VIP' : 'Thường',
        pickup_point: firstPickup ? firstPickup.stop_name : row.origin,
        dropoff_point: lastDropoff ? lastDropoff.stop_name : row.destination,
        stops
      }
    });
  } catch (error) {
    console.error('getTripById error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi lấy chi tiết chuyến xe.' });
  }
};

// Tạo chuyến xe mới (Điều hành) & tự sinh 30/40 ghế theo loại xe
exports.createTrip = async (req, res) => {
  try {
    const { route_id, bus_id, driver_id, assistant_id, departure_time, arrival_time, price } = req.body;
    if (!route_id || !bus_id || !departure_time || !arrival_time || !price) {
      return res.status(400).json({ success: false, message: 'Vui lòng cung cấp đầy đủ thông tin chuyến xe.' });
    }

    const client = await db.pool.connect();
    try {
      await client.query('BEGIN');

      const busRes = await client.query('SELECT bus_class, seat_capacity FROM buses WHERE id = $1', [bus_id]);
      if (busRes.rows.length === 0) {
        await client.query('ROLLBACK');
        return res.status(404).json({ success: false, message: 'Không tìm thấy xe.' });
      }
      const { bus_class, seat_capacity } = busRes.rows[0];
      const half = seat_capacity / 2;
      const tripCode = `TRP-${Date.now().toString().slice(-8)}`;

      const tripRes = await client.query(
        `INSERT INTO trips (trip_code, route_id, bus_id, driver_id, assistant_id, bus_class, departure_time, arrival_time, price, status)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, 'CHO_NHAN')
         RETURNING *`,
        [tripCode, route_id, bus_id, driver_id || null, assistant_id || null, bus_class, departure_time, arrival_time, price]
      );
      const newTrip = tripRes.rows[0];

      await client.query(
        `INSERT INTO trip_seats (trip_id, seat_code, seat_floor, seat_number, status)
         SELECT $1, 'A' || LPAD(s::TEXT, 2, '0'), 1, s, 'TRONG' FROM generate_series(1, $2) AS s
         UNION ALL
         SELECT $1, 'B' || LPAD(s::TEXT, 2, '0'), 2, s + $2, 'TRONG' FROM generate_series(1, $2) AS s`,
        [newTrip.id, half]
      );

      await client.query('COMMIT');
      return res.status(201).json({
        success: true,
        message: `Tạo chuyến xe và khởi tạo ${seat_capacity} ghế thành công.`,
        data: newTrip
      });
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
    }
  } catch (error) {
    console.error('createTrip error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tạo chuyến xe.' });
  }
};

// Lịch phân công cho Tài xế / Phụ xe (theo ngày hoặc tuần hiện tại), kèm danh sách hành khách & ghế giữ
exports.getStaffSchedule = async (req, res) => {
  try {
    await releaseExpiredSeatLocks();
    const staffId = req.user.id;
    const { date, from_date, to_date } = req.query;

    let query = `
      SELECT
        t.id, t.route_id, t.trip_code, t.bus_class, t.departure_time, t.arrival_time, t.status, t.price::float,
        r.name AS route_name, r.origin, r.destination, r.origin_province, r.destination_province,
        b.plate_number, b.model_name, b.seat_capacity,
        d.name AS driver_name, d.phone AS driver_phone,
        a.name AS assistant_name, a.phone AS assistant_phone
      FROM trips t
      JOIN routes r ON t.route_id = r.id
      JOIN buses b ON t.bus_id = b.id
      LEFT JOIN users d ON t.driver_id = d.id
      LEFT JOIN users a ON t.assistant_id = a.id
      WHERE (t.driver_id = $1 OR t.assistant_id = $1)
        AND t.status NOT IN ('HUY', 'HOAN_THANH')
    `;
    const params = [staffId];

    if (date) {
      params.push(date);
      query += ` AND (DATE(t.departure_time) = $${params.length}::date OR t.status = 'DANG_CHAY')`;
    } else if (from_date && to_date) {
      params.push(from_date, to_date);
      query += ` AND (DATE(t.departure_time) BETWEEN $${params.length - 1}::date AND $${params.length}::date OR t.status = 'DANG_CHAY')`;
    } else {
      query += ` AND (DATE(t.departure_time) BETWEEN CURRENT_DATE AND (CURRENT_DATE + INTERVAL '7 days') OR t.status = 'DANG_CHAY')`;
    }

    query += ` ORDER BY t.departure_time ASC`;
    const tripsRes = await db.query(query, params);
    const tripIds = tripsRes.rows.map((t) => t.id);
    const routeIds = [...new Set(tripsRes.rows.map((t) => t.route_id))];

    const passengersByTrip = {};
    const holdingByTrip = {};
    const bookedSeatsByTrip = {};
    const bookedCountByTrip = {};
    const pickupStopsByRoute = {};
    const dropoffStopsByRoute = {};

    if (routeIds.length > 0) {
      const stopsRes = await db.query(
        `SELECT route_id, stop_name, stop_order, pickup_allowed, dropoff_allowed
         FROM route_stops
         WHERE route_id = ANY($1::int[])
         ORDER BY route_id ASC, stop_order ASC`,
        [routeIds]
      );
      for (const s of stopsRes.rows) {
        if (s.pickup_allowed) {
          if (!pickupStopsByRoute[s.route_id]) pickupStopsByRoute[s.route_id] = [];
          pickupStopsByRoute[s.route_id].push(s.stop_name);
        }
        if (s.dropoff_allowed) {
          if (!dropoffStopsByRoute[s.route_id]) dropoffStopsByRoute[s.route_id] = [];
          dropoffStopsByRoute[s.route_id].push(s.stop_name);
        }
      }
    }

    if (tripIds.length > 0) {
      // Ghế đang giữ và tổng ghế đã đặt
      const seatStatsRes = await db.query(
        `SELECT trip_id, seat_code, status
         FROM trip_seats
         WHERE trip_id = ANY($1::int[]) AND status IN ('DANG_GIU', 'DA_DAT')
         ORDER BY seat_number ASC`,
        [tripIds]
      );
      for (const row of seatStatsRes.rows) {
        if (row.status === 'DANG_GIU') {
          if (!holdingByTrip[row.trip_id]) holdingByTrip[row.trip_id] = [];
          holdingByTrip[row.trip_id].push(row.seat_code);
        } else if (row.status === 'DA_DAT') {
          if (!bookedSeatsByTrip[row.trip_id]) bookedSeatsByTrip[row.trip_id] = [];
          bookedSeatsByTrip[row.trip_id].push(row.seat_code);
          bookedCountByTrip[row.trip_id] = (bookedCountByTrip[row.trip_id] || 0) + 1;
        }
      }

      // Danh sách khách đã đặt đơn CONFIRMED
      const bookingsRes = await db.query(
        `SELECT
           b.id AS booking_id, b.trip_id, b.passenger_name, b.passenger_phone, b.passenger_note,
           ps.stop_name AS pickup_point, COALESCE(ps.stop_order, 999) AS pickup_order,
           ds.stop_name AS dropoff_point, COALESCE(ds.stop_order, 999) AS dropoff_order,
           ARRAY_AGG(bs.seat_code ORDER BY bs.seat_number) AS seat_codes,
           COALESCE(
             ARRAY_AGG(bs.seat_code ORDER BY bs.seat_number) FILTER (WHERE COALESCE(tk.is_picked_up, FALSE) = TRUE),
             '{}'
           ) AS picked_up_seat_codes,
           BOOL_AND(COALESCE(tk.is_picked_up, FALSE)) AS all_picked_up,
           MAX(tk.picked_up_at) AS picked_up_at,
           BOOL_AND(COALESCE(tk.is_dropped_off, FALSE)) AS all_dropped_off,
           MAX(tk.dropped_off_at) AS dropped_off_at
         FROM bookings b
         JOIN booking_seats bs ON bs.booking_id = b.id
         LEFT JOIN tickets tk ON tk.booking_id = b.id AND tk.seat_code = bs.seat_code
         LEFT JOIN route_stops ps ON b.pickup_stop_id = ps.id
         LEFT JOIN route_stops ds ON b.dropoff_stop_id = ds.id
         WHERE b.trip_id = ANY($1::int[]) AND b.status = 'CONFIRMED'
         GROUP BY b.id, ps.stop_name, ps.stop_order, ds.stop_name, ds.stop_order
         ORDER BY b.id ASC`,
        [tripIds]
      );
      for (const row of bookingsRes.rows) {
        if (!passengersByTrip[row.trip_id]) passengersByTrip[row.trip_id] = [];
        passengersByTrip[row.trip_id].push({
          booking_id: row.booking_id,
          seat_codes: row.seat_codes || [],
          picked_up_seat_codes: row.picked_up_seat_codes || [],
          name: row.passenger_name,
          phone: row.passenger_phone,
          pickup_point: row.pickup_point || 'Bến xuất phát',
          pickup_order: Number(row.pickup_order ?? 999),
          dropoff_point: row.dropoff_point || 'Bến cuối',
          dropoff_order: Number(row.dropoff_order ?? 999),
          note: row.passenger_note || 'Không có ghi chú',
          is_picked_up: row.all_picked_up || false,
          picked_up_at: formatDateTimeVN(row.picked_up_at),
          is_dropped_off: row.all_dropped_off || false,
          dropped_off_at: formatDateTimeVN(row.dropped_off_at)
        });
      }
    }

    const shifts = tripsRes.rows.map((t) => {
      const dep = new Date(t.departure_time);
      const passengers = passengersByTrip[t.id] || [];
      const holding = holdingByTrip[t.id] || [];
      const bookedSeatsTotal = Math.max(
        bookedCountByTrip[t.id] || 0,
        passengers.reduce((sum, p) => sum + p.seat_codes.length, 0)
      );

      return {
        id: String(t.id),
        trip_id: t.id,
        trip_code: t.trip_code,
        date: `${dep.getFullYear()}-${String(dep.getMonth() + 1).padStart(2, '0')}-${String(dep.getDate()).padStart(2, '0')}`,
        date_display: formatDateDDMMYYYY(dep),
        hour: dep.getHours(),
        minute: dep.getMinutes(),
        time_text: formatTimeHHMM(dep),
        arrival_time: formatTimeHHMM(t.arrival_time),
        route: t.route_name,
        bus_info: `Xe: ${t.plate_number} (${t.bus_class === 'VIP' ? 'VIP' : 'Thường'} ${t.seat_capacity} chỗ)`,
        plate_number: t.plate_number,
        driver_name: t.driver_name || 'Chưa phân công',
        driver_phone: t.driver_phone || '',
        assistant_name: t.assistant_name || 'Chưa phân công',
        assistant_phone: t.assistant_phone || '',
        total_seats: t.seat_capacity,
        booked_count: bookedSeatsTotal,
        booked_seat_codes: bookedSeatsByTrip[t.id] || [],
        holding_seat_codes: holding,
        pickup_stops: pickupStopsByRoute[t.route_id] || [],
        dropoff_stops: dropoffStopsByRoute[t.route_id] || [],
        status: t.status,
        passengers
      };
    });

    return res.json({ success: true, data: shifts });
  } catch (error) {
    console.error('getStaffSchedule error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải lịch phân công.' });
  }
};

// Lịch sử chuyến xe đã hoàn thành cho Tài xế / Phụ xe (lọc theo ngày YYYY-MM-DD hoặc lấy N chuyến gần nhất)
exports.getStaffTripHistory = async (req, res) => {
  try {
    const staffId = req.user.id;
    const { date, limit = 20 } = req.query;

    let query = `
      SELECT
        t.id, t.trip_code, t.departure_time, t.arrival_time, t.bus_class,
        r.name AS route_name, r.origin_province, r.destination_province,
        b.plate_number, b.seat_capacity,
        COUNT(DISTINCT CASE WHEN s.status = 'DA_DAT' THEN s.id END)::int AS booked_seats,
        COALESCE(ROUND(AVG(rv.rating)::numeric, 1), 5.0)::float AS avg_rating
      FROM trips t
      JOIN routes r ON t.route_id = r.id
      JOIN buses b ON t.bus_id = b.id
      LEFT JOIN trip_seats s ON s.trip_id = t.id
      LEFT JOIN trip_reviews rv ON rv.trip_id = t.id AND rv.staff_id = $1
      WHERE (t.driver_id = $1 OR t.assistant_id = $1)
        AND t.status = 'HOAN_THANH'
    `;
    const params = [staffId];

    if (date && date.trim()) {
      params.push(date.trim());
      query += ` AND DATE(t.departure_time) = $${params.length}::date`;
    }

    query += `
      GROUP BY t.id, r.id, b.id
      ORDER BY t.departure_time DESC
      LIMIT $${params.length + 1}
    `;
    params.push(parseInt(limit, 10) || 20);

    const resTrips = await db.query(query, params);
    const items = resTrips.rows.map((row) => ({
      trip_id: row.id,
      trip_code: row.trip_code,
      route: row.route_name,
      short_title: `${row.origin_province} → ${row.destination_province}`,
      date: formatDateDDMMYYYY(row.departure_time),
      time_range: `${formatTimeHHMM(row.departure_time)} - ${formatTimeHHMM(row.arrival_time)}`,
      start_time: formatTimeHHMM(row.departure_time),
      passenger_summary: `${row.booked_seats}/${row.seat_capacity} khách`,
      assistant_rating: `${Number(row.avg_rating || 5.0).toFixed(1)}/5`,
      plate_number: row.plate_number
    }));

    return res.json({ success: true, data: items });
  } catch (error) {
    console.error('getStaffTripHistory error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải lịch sử chuyến xe.' });
  }
};

// Thống kê tổng hợp cho Tài xế / Phụ xe (tổng chuyến, tỷ lệ đúng giờ, 10 chuyến gần nhất, đánh giá)
exports.getStaffStats = async (req, res) => {
  try {
    const staffId = req.user.id;

    const userRes = await db.query(
      `SELECT id, name, role, total_hours_driven::float, total_trips_completed, total_trips_assisted, on_time_rate::float
       FROM users WHERE id = $1`,
      [staffId]
    );
    if (userRes.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy tài khoản.' });
    }
    const u = userRes.rows[0];

    const completedCountRes = await db.query(
      `SELECT COUNT(*)::int AS cnt FROM trips WHERE (driver_id = $1 OR assistant_id = $1) AND status = 'HOAN_THANH'`,
      [staffId]
    );

    const recentRes = await db.query(
      `SELECT
         t.id, t.departure_time, t.arrival_time,
         r.name AS route_name, r.origin_province, r.destination_province,
         b.seat_capacity,
         COUNT(DISTINCT CASE WHEN s.status = 'DA_DAT' THEN s.id END)::int AS booked_seats,
         COALESCE(ROUND(AVG(rv.rating)::numeric, 1), 5.0)::float AS avg_rating
       FROM trips t
       JOIN routes r ON t.route_id = r.id
       JOIN buses b ON t.bus_id = b.id
       LEFT JOIN trip_seats s ON s.trip_id = t.id
       LEFT JOIN trip_reviews rv ON rv.trip_id = t.id AND rv.staff_id = $1
       WHERE (t.driver_id = $1 OR t.assistant_id = $1)
         AND t.status = 'HOAN_THANH'
       GROUP BY t.id, r.id, b.id
       ORDER BY t.departure_time DESC
       LIMIT 10`,
      [staffId]
    );

    const reviewsRes = await db.query(
      `SELECT
         rv.id, rv.staff_role, rv.rating, rv.comment, rv.created_at, rv.ticket_id,
         c.name AS customer_name,
         s.name AS staff_name,
         r.name AS route_name,
         t.departure_time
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

    const avgRating = reviewsRes.rows.length > 0
      ? Number((reviewsRes.rows.reduce((sum, r) => sum + r.rating, 0) / reviewsRes.rows.length).toFixed(1))
      : 5.0;

    const totalTrips = Math.max(
      completedCountRes.rows[0].cnt,
      u.role === 'PHU_XE' ? (u.total_trips_assisted || 0) : (u.total_trips_completed || 0)
    );

    return res.json({
      success: true,
      data: {
        total_completed_trips: totalTrips,
        on_time_rate: `${Number(u.on_time_rate || 98.5).toFixed(1)}%`,
        average_rating: avgRating,
        total_reviews: reviewsRes.rows.length,
        recent_completed_trips: recentRes.rows.map((row) => ({
          trip_id: row.id,
          route: row.route_name,
          short_title: `${row.origin_province} → ${row.destination_province}`,
          date: formatDateDDMMYYYY(row.departure_time),
          time_range: `${formatTimeHHMM(row.departure_time)} - ${formatTimeHHMM(row.arrival_time)}`,
          start_time: formatTimeHHMM(row.departure_time),
          passenger_summary: `${row.booked_seats}/${row.seat_capacity} khách`,
          assistant_rating: `${Number(row.avg_rating || 5.0).toFixed(1)}/5`
        })),
        reviews: reviewsRes.rows.map((rv) => ({
          id: String(rv.id),
          staff_role: rv.staff_role,
          staff_name: rv.staff_name,
          customer_name: rv.customer_name,
          route_name: rv.route_name,
          trip_time: `${formatTimeHHMM(rv.departure_time)} • ${formatDateDDMMYYYY(rv.departure_time)}`,
          rating: rv.rating,
          comment: rv.comment || '',
          created_at: formatDateDDMMYYYY(rv.created_at),
          ticket_id: rv.ticket_id
        }))
      }
    });
  } catch (error) {
    console.error('getStaffStats error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải thống kê.' });
  }
};

// Tài xế / Phụ xe nhận hoặc từ chối chuyến
exports.respondTrip = async (req, res) => {
  try {
    const { tripId } = req.params;
    const { action } = req.body; // 'ACCEPT' hoặc 'REJECT'
    const staffId = req.user.id;

    const newStatus = action === 'REJECT' ? 'CHO_NHAN' : 'DA_NHAN';
    const result = await db.query(
      `UPDATE trips SET status = $1
       WHERE id = $2 AND (driver_id = $3 OR assistant_id = $3)
       RETURNING *`,
      [newStatus, tripId, staffId]
    );
    if (result.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy chuyến phân công.' });
    }
    return res.json({ success: true, message: 'Đã cập nhật trạng thái chuyến xe.', data: result.rows[0] });
  } catch (error) {
    return res.status(500).json({ success: false, message: 'Lỗi khi phản hồi chuyến xe.' });
  }
};

// Chỉ Tài xế được bắt đầu chuyến xe (chuyển sang DANG_CHAY)
exports.startTrip = async (req, res) => {
  try {
    const { tripId } = req.params;
    const staffId = req.user.id;

    if (req.user.role !== 'TAI_XE') {
      return res.status(403).json({
        success: false,
        message: 'Chỉ tài xế mới có quyền bắt đầu chuyến xe.'
      });
    }

    const existingRes = await db.query(
      `SELECT * FROM trips WHERE id = $1 AND driver_id = $2`,
      [tripId, staffId]
    );
    if (existingRes.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy chuyến phân công của tài xế.' });
    }

    const current = existingRes.rows[0];
    if (current.status === 'HOAN_THANH' || current.status === 'HUY') {
      return res.status(400).json({
        success: false,
        message: 'Chuyến xe đã hoàn thành hoặc đã hủy, không thể bắt đầu.'
      });
    }
    if (current.status === 'DANG_CHAY') {
      return res.json({ success: true, message: 'Chuyến xe đang chạy.', data: current });
    }

    // Kiểm tra xem tài xế có đang chạy chuyến khác chưa kết thúc không
    const runningRes = await db.query(
      `SELECT t.id, t.departure_time, r.name AS route_name, r.origin_province, r.destination_province
       FROM trips t
       JOIN routes r ON t.route_id = r.id
       WHERE t.driver_id = $1
         AND t.status = 'DANG_CHAY'
         AND t.id <> $2
       ORDER BY t.departure_time ASC
       LIMIT 1`,
      [staffId, tripId]
    );
    if (runningRes.rows.length > 0) {
      const active = runningRes.rows[0];
      const activeRoute = active.origin_province && active.destination_province
        ? `${active.origin_province} → ${active.destination_province}`
        : active.route_name;
      const activeTime = `${formatTimeHHMM(active.departure_time)} • ${formatDateDDMMYYYY(active.departure_time)}`;
      return res.status(409).json({
        success: false,
        message: `Bạn đang chạy chuyến ${activeRoute} (${activeTime}). Vui lòng kết thúc chuyến hiện tại trước khi bắt đầu chuyến khác.`,
        active_trip_id: active.id
      });
    }

    const updatedRes = await db.query(
      `UPDATE trips
       SET status = 'DANG_CHAY',
           actual_departure_time = COALESCE(actual_departure_time, CURRENT_TIMESTAMP)
       WHERE id = $1
       RETURNING *`,
      [tripId]
    );

    return res.json({
      success: true,
      message: 'Đã bắt đầu chuyến xe.',
      data: updatedRes.rows[0]
    });
  } catch (error) {
    console.error('startTrip error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi bắt đầu chuyến xe.' });
  }
};

// Chỉ Tài xế được hoàn thành chuyến xe
exports.completeTrip = async (req, res) => {
  try {
    const { tripId } = req.params;
    const staffId = req.user.id;

    if (req.user.role !== 'TAI_XE') {
      return res.status(403).json({
        success: false,
        message: 'Chỉ tài xế mới có quyền kết thúc chuyến xe.'
      });
    }

    const client = await db.pool.connect();
    try {
      await client.query('BEGIN');
      const tripRes = await client.query(
        `UPDATE trips
         SET status = 'HOAN_THANH', actual_arrival_time = CURRENT_TIMESTAMP
         WHERE id = $1
           AND driver_id = $2
           AND status NOT IN ('HOAN_THANH', 'HUY')
         RETURNING *`,
        [tripId, staffId]
      );
      if (tripRes.rows.length === 0) {
        await client.query('ROLLBACK');
        return res.status(404).json({ success: false, message: 'Không tìm thấy chuyến xe hoặc chuyến đã hoàn thành.' });
      }
      const trip = tripRes.rows[0];

      // Cập nhật tất cả vé SAP_DI của chuyến sang DA_DI & ghi nhận thời gian xuống xe cho các vé chưa ghi nhận
      await client.query(
        `UPDATE tickets tk
         SET status = 'DA_DI',
             is_dropped_off = TRUE,
             dropped_off_at = COALESCE(tk.dropped_off_at, CURRENT_TIMESTAMP),
             dropped_off_by_user_id = COALESCE(tk.dropped_off_by_user_id, $2)
         FROM bookings b
         WHERE tk.booking_id = b.id AND b.trip_id = $1 AND tk.status = 'SAP_DI'`,
        [tripId, staffId]
      );

      // Cộng số chuyến tích lũy 6 tháng (tối đa 2 vé/khách/chuyến) & tự động nâng hạng thành viên cho khách hàng
      const customerQualifyingRes = await client.query(
        `SELECT b.user_id, LEAST(COUNT(tk.id), 2)::int AS added_trips
         FROM bookings b
         JOIN tickets tk ON tk.booking_id = b.id
         WHERE b.trip_id = $1
           AND b.status = 'CONFIRMED'
           AND tk.status != 'DA_HUY'
         GROUP BY b.user_id`,
        [tripId]
      );
      for (const row of customerQualifyingRes.rows) {
        const updatedUser = await client.query(
          `UPDATE users
           SET qualifying_trips_6m = qualifying_trips_6m + $1,
               updated_at = CURRENT_TIMESTAMP
           WHERE id = $2 AND role = 'KHACH_HANG'
           RETURNING id, qualifying_trips_6m`,
          [row.added_trips, row.user_id]
        );
        if (updatedUser.rows.length > 0) {
          const total6m = updatedUser.rows[0].qualifying_trips_6m;
          const newTier = total6m >= 24 ? 'KIM_CUONG'
            : total6m >= 12 ? 'VANG'
            : total6m >= 5 ? 'BAC'
            : 'CHUA_XEP_HANG';
          await client.query(
            `UPDATE users SET membership_tier = $1 WHERE id = $2`,
            [newTier, row.user_id]
          );
        }
      }

      // Cộng điểm chuyến hoàn thành cho tài xế & phụ xe
      if (trip.driver_id) {
        await client.query(
          `UPDATE users SET total_trips_completed = total_trips_completed + 1 WHERE id = $1`,
          [trip.driver_id]
        );
      }
      if (trip.assistant_id) {
        await client.query(
          `UPDATE users SET total_trips_assisted = total_trips_assisted + 1 WHERE id = $1`,
          [trip.assistant_id]
        );
      }

      await client.query('COMMIT');
      return res.json({ success: true, message: 'Đã hoàn thành chuyến xe.', data: trip });
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
    }
  } catch (error) {
    console.error('completeTrip error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi hoàn thành chuyến xe.' });
  }
};
