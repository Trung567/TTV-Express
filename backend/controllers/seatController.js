const db = require('../config/db');
const { releaseExpiredSeatLocks } = require('../utils/seatLock');

const getHoldMinutesByTier = () => parseInt(process.env.SEAT_HOLD_DURATION_MINUTES || '1', 10);

// Lấy sơ đồ ghế (40 ghế Thường hoặc 30 ghế VIP) phân tách Tầng 1 & Tầng 2
exports.getTripSeats = async (req, res) => {
  try {
    await releaseExpiredSeatLocks();
    const { tripId } = req.params;
    const currentUserId = req.user ? req.user.id : null;

    const tripRes = await db.query(
      `SELECT t.id, b.seat_capacity
       FROM trips t
       JOIN buses b ON t.bus_id = b.id
       WHERE t.id = $1`,
      [tripId]
    );
    if (tripRes.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy chuyến xe.' });
    }

    const seatsRes = await db.query(
      `SELECT id, seat_code, seat_floor, seat_number, status, held_by_user_id, hold_expires_at
       FROM trip_seats
       WHERE trip_id = $1
       ORDER BY seat_number ASC`,
      [tripId]
    );

    const floor1 = [];
    const floor2 = [];

    for (const seat of seatsRes.rows) {
      const isHeldByMe = seat.status === 'DANG_GIU' && currentUserId && seat.held_by_user_id === currentUserId;
      const item = {
        id: seat.id,
        seat_number: seat.seat_number,
        seat_code: seat.seat_code,
        floor: seat.seat_floor,
        status: seat.status,
        is_held_by_me: Boolean(isHeldByMe),
        expires_at: seat.hold_expires_at
      };
      if (seat.seat_floor === 1) floor1.push(item);
      else floor2.push(item);
    }

    return res.json({
      success: true,
      data: {
        trip_id: parseInt(tripId, 10),
        total_seats: tripRes.rows[0].seat_capacity,
        floor1_seats: floor1,
        floor2_seats: floor2
      }
    });
  } catch (error) {
    console.error('getTripSeats error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi tải sơ đồ ghế.' });
  }
};

// Giữ chỗ tạm thời (tối đa 5 ghế, giữ 10/15/20 phút tùy hạng thành viên)
exports.holdSeats = async (req, res) => {
  try {
    await releaseExpiredSeatLocks();
    const { tripId } = req.params;
    const seatCodes = (req.body.seatCodes || req.body.seat_codes || []).map((s) => String(s).trim().toUpperCase());
    const userId = req.user.id;

    if (!Array.isArray(seatCodes) || seatCodes.length === 0) {
      return res.status(400).json({ success: false, message: 'Vui lòng chọn ít nhất 1 ghế.' });
    }
    if (seatCodes.length > 5) {
      return res.status(400).json({ success: false, message: 'Mỗi lần đặt chỉ được chọn tối đa 5 ghế.' });
    }

    const userRes = await db.query('SELECT membership_tier FROM users WHERE id = $1', [userId]);
    const holdMinutes = getHoldMinutesByTier(userRes.rows[0]?.membership_tier);

    const client = await db.pool.connect();
    try {
      await client.query('BEGIN');

      const checkRes = await client.query(
        `SELECT seat_code, status, held_by_user_id
         FROM trip_seats
         WHERE trip_id = $1 AND seat_code = ANY($2::varchar[])
         FOR UPDATE`,
        [tripId, seatCodes]
      );

      if (checkRes.rows.length !== seatCodes.length) {
        await client.query('ROLLBACK');
        return res.status(404).json({ success: false, message: 'Một hoặc nhiều mã ghế không tồn tại trên chuyến này.' });
      }

      const unavailable = [];
      for (const row of checkRes.rows) {
        if (row.status === 'DA_DAT') {
          unavailable.push(row.seat_code);
        } else if (row.status === 'DANG_GIU' && row.held_by_user_id !== userId) {
          unavailable.push(row.seat_code);
        }
      }

      if (unavailable.length > 0) {
        await client.query('ROLLBACK');
        return res.status(409).json({
          success: false,
          message: `Ghế ${unavailable.join(', ')} đã có người khác chọn hoặc giữ chỗ. Vui lòng chọn ghế khác.`
        });
      }

      const expiresAt = new Date(Date.now() + holdMinutes * 60 * 1000);
      await client.query(
        `UPDATE trip_seats
         SET status = 'DANG_GIU',
             held_by_user_id = $1,
             hold_expires_at = $2
         WHERE trip_id = $3 AND seat_code = ANY($4::varchar[])`,
        [userId, expiresAt, tripId, seatCodes]
      );

      await client.query('COMMIT');
      return res.json({
        success: true,
        message: `Đã giữ ghế ${seatCodes.join(', ')} trong ${holdMinutes} phút.`,
        data: {
          seat_codes: seatCodes,
          hold_minutes: holdMinutes,
          expires_at: expiresAt.toISOString()
        }
      });
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
    }
  } catch (error) {
    console.error('holdSeats error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi giữ chỗ ghế.' });
  }
};

// Nhả ghế đang giữ về trạng thái TRONG
exports.releaseSeats = async (req, res) => {
  try {
    const { tripId } = req.params;
    const seatCodes = (req.body.seatCodes || req.body.seat_codes || []).map((s) => String(s).trim().toUpperCase());
    const userId = req.user.id;

    if (seatCodes.length === 0) {
      await db.query(
        `UPDATE trip_seats
         SET status = 'TRONG', held_by_user_id = NULL, hold_expires_at = NULL
         WHERE trip_id = $1 AND status = 'DANG_GIU' AND held_by_user_id = $2`,
        [tripId, userId]
      );
    } else {
      await db.query(
        `UPDATE trip_seats
         SET status = 'TRONG', held_by_user_id = NULL, hold_expires_at = NULL
         WHERE trip_id = $1 AND seat_code = ANY($2::varchar[]) AND status = 'DANG_GIU' AND held_by_user_id = $3`,
        [tripId, seatCodes, userId]
      );
    }

    return res.json({ success: true, message: 'Đã trả ghế giữ về trạng thái trống.' });
  } catch (error) {
    console.error('releaseSeats error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi khi nhả ghế.' });
  }
};
