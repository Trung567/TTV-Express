const db = require('../config/db');

exports.getAllRoutes = async (req, res) => {
  try {
    const routesRes = await db.query(
      `SELECT id, code, name, origin_province, destination_province,
              origin, destination, direction, distance_km,
              estimated_duration_minutes,
              base_price_thuong::float as base_price,
              base_price_thuong::float,
              base_price_vip::float
       FROM routes
       WHERE is_active = TRUE
       ORDER BY id ASC`
    );

    const stopsRes = await db.query(
      `SELECT id, route_id, stop_name, address, stop_order,
              estimated_offset_minutes, pickup_allowed, dropoff_allowed
       FROM route_stops
       ORDER BY route_id ASC, stop_order ASC`
    );

    const stopsByRoute = {};
    for (const stop of stopsRes.rows) {
      if (!stopsByRoute[stop.route_id]) stopsByRoute[stop.route_id] = [];
      stopsByRoute[stop.route_id].push(stop);
    }

    const data = routesRes.rows.map((route) => ({
      ...route,
      stops: stopsByRoute[route.id] || []
    }));

    return res.json({ success: true, data });
  } catch (error) {
    console.error('getAllRoutes error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải danh sách tuyến đường.' });
  }
};

exports.getRouteStops = async (req, res) => {
  try {
    const { routeId } = req.params;
    const result = await db.query(
      `SELECT id, route_id, stop_name, address, stop_order,
              estimated_offset_minutes, pickup_allowed, dropoff_allowed
       FROM route_stops
       WHERE route_id = $1
       ORDER BY stop_order ASC`,
      [routeId]
    );
    return res.json({ success: true, data: result.rows });
  } catch (error) {
    return res.status(500).json({ success: false, message: 'Lỗi khi tải danh sách điểm dừng.' });
  }
};
