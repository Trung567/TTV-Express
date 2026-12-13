require('dotenv').config();
const bcrypt = require('bcryptjs');
const db = require('../config/db');

(async () => {
  try {
    const hash = await bcrypt.hash('123456', 10);
    const res = await db.query(
      `INSERT INTO users (
         name, phone, email, password_hash, role, membership_tier,
         qualifying_trips_6m, total_hours_driven, total_trips_completed, total_trips_assisted, on_time_rate
       ) VALUES ($1, $2, $3, $4, 'DIEU_HANH', 'CHUA_XEP_HANG', 0, 0, 0, 0, 100)
       ON CONFLICT (phone) DO UPDATE SET role = 'DIEU_HANH', is_active = TRUE
       RETURNING id, name, phone, email, role`,
      ['Nguyễn Quản Trị', '0988000001', 'admin@busapp.vn', hash]
    );
    console.log('ADMIN_READY:', JSON.stringify(res.rows[0]));
    process.exit(0);
  } catch (err) {
    console.error('SEED_ADMIN_ERROR:', err.message);
    process.exit(1);
  }
})();
