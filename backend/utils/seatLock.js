const db = require('../config/db');

/**
 * Tự động giải phóng các ghế đang giữ chỗ (DANG_GIU) đã quá hạn (hold_expires_at <= NOW)
 */
const releaseExpiredSeatLocks = async () => {
  try {
    const query = `
      UPDATE trip_seats
      SET status = 'TRONG',
          held_by_user_id = NULL,
          hold_expires_at = NULL
      WHERE status = 'DANG_GIU'
        AND hold_expires_at IS NOT NULL
        AND hold_expires_at <= CURRENT_TIMESTAMP
      RETURNING trip_id, seat_code;
    `;
    const result = await db.query(query);
    if (result.rowCount > 0) {
      console.log(`[SeatLock] Đã tự động giải phóng ${result.rowCount} ghế hết hạn giữ chỗ.`);
    }
  } catch (error) {
    console.error('[SeatLock] Lỗi kiểm tra ghế hết hạn:', error.message);
  }
};

const startSeatLockMonitor = (intervalMs = 15000) => {
  setInterval(releaseExpiredSeatLocks, intervalMs);
};

module.exports = {
  releaseExpiredSeatLocks,
  startSeatLockMonitor
};
