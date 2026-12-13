const jwt = require('jsonwebtoken');
const db = require('../config/db');

const JWT_SECRET = process.env.JWT_SECRET || 'super_secret_bus_jwt_key_2026';

const ROLE_ALIASES = {
  KHACH_HANG: ['KHACH_HANG', 'CUSTOMER'],
  CUSTOMER: ['KHACH_HANG', 'CUSTOMER'],
  TAI_XE: ['TAI_XE', 'DRIVER'],
  DRIVER: ['TAI_XE', 'DRIVER'],
  PHU_XE: ['PHU_XE', 'ASSISTANT'],
  ASSISTANT: ['PHU_XE', 'ASSISTANT'],
  DIEU_HANH: ['DIEU_HANH', 'STAFF'],
  STAFF: ['DIEU_HANH', 'STAFF']
};

const resolveActiveDbUser = async (decoded) => {
  if (!decoded) return null;
  if (decoded.id) {
    const byId = await db.query(
      'SELECT id, name, phone, email, role FROM users WHERE id = $1 AND is_active = TRUE LIMIT 1',
      [decoded.id]
    );
    if (byId.rows.length > 0) {
      const u = byId.rows[0];
      const matchesIdentity = (!decoded.phone || u.phone === decoded.phone) &&
        (!decoded.email || u.email.toLowerCase() === String(decoded.email).toLowerCase());
      if (matchesIdentity) return u;
    }
  }
  if (decoded.phone || decoded.email) {
    const byContact = await db.query(
      `SELECT id, name, phone, email, role
       FROM users
       WHERE is_active = TRUE
         AND (($1::text <> '' AND phone = $1) OR ($2::text <> '' AND LOWER(email) = LOWER($2)))
       LIMIT 1`,
      [decoded.phone || '', decoded.email || '']
    );
    if (byContact.rows.length > 0) return byContact.rows[0];
  }
  return null;
};

const authenticateToken = (req, res, next) => {
  const authHeader = req.headers['authorization'];
  const token = authHeader && authHeader.split(' ')[1];

  if (!token) {
    return res.status(401).json({ success: false, message: 'Yêu cầu đăng nhập để truy cập tài nguyên.' });
  }

  jwt.verify(token, JWT_SECRET, async (err, decoded) => {
    if (err) {
      return res.status(403).json({ success: false, message: 'Phiên đăng nhập đã hết hạn hoặc không hợp lệ.' });
    }
    try {
      const activeUser = await resolveActiveDbUser(decoded);
      if (!activeUser) {
        return res.status(401).json({ success: false, message: 'Tài khoản không tồn tại hoặc đã bị khóa. Vui lòng đăng nhập lại.' });
      }
      req.user = activeUser;
      next();
    } catch (dbErr) {
      console.error('authenticateToken DB error:', dbErr);
      return res.status(500).json({ success: false, message: 'Lỗi xác thực tài khoản.' });
    }
  });
};

const optionalAuthenticateToken = (req, res, next) => {
  const authHeader = req.headers['authorization'];
  const token = authHeader && authHeader.split(' ')[1];
  if (!token) {
    return next();
  }
  jwt.verify(token, JWT_SECRET, async (err, decoded) => {
    if (!err && decoded) {
      try {
        const activeUser = await resolveActiveDbUser(decoded);
        if (activeUser) req.user = activeUser;
      } catch (_) {
        // Bỏ qua lỗi khi xác thực tùy chọn
      }
    }
    next();
  });
};

const authorizeRoles = (...allowedRoles) => {
  const expanded = new Set();
  allowedRoles.forEach((r) => {
    const aliases = ROLE_ALIASES[r] || [r];
    aliases.forEach((a) => expanded.add(a));
  });

  return (req, res, next) => {
    if (!req.user || !expanded.has(req.user.role)) {
      return res.status(403).json({
        success: false,
        message: `Bạn không có quyền thực hiện hành động này. Vai trò yêu cầu: ${allowedRoles.join(', ')}`
      });
    }
    next();
  };
};

module.exports = {
  authenticateToken,
  optionalAuthenticateToken,
  authorizeRoles,
  JWT_SECRET
};
