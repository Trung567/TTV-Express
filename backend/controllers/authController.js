const db = require('../config/db');
const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const { JWT_SECRET } = require('../middleware/auth');

const normalizeRole = (role) => {
  const raw = (role || 'KHACH_HANG').toString().trim().toUpperCase();
  if (raw === 'CUSTOMER' || raw === 'KHACH_HANG') return 'KHACH_HANG';
  if (raw === 'DRIVER' || raw === 'TAI_XE') return 'TAI_XE';
  if (raw === 'ASSISTANT' || raw === 'PHU_XE') return 'PHU_XE';
  if (raw === 'STAFF' || raw === 'DIEU_HANH') return 'DIEU_HANH';
  return null;
};

const PHONE_REGEX = /^0[0-9]{9}$/;
const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

exports.register = async (req, res) => {
  try {
    const { name, phone, email, password, role = 'KHACH_HANG', driverLicense } = req.body;

    const trimmedName = (name || '').toString().trim();
    const rawPassword = (password || '').toString();
    const resolvedPhone = (phone || '').toString().trim();
    const resolvedEmail = (email || '').toString().trim().toLowerCase();

    if (!trimmedName || !resolvedPhone || !resolvedEmail || !rawPassword) {
      return res.status(400).json({
        success: false,
        message: 'Vui lòng cung cấp đầy đủ họ tên, số điện thoại, email và mật khẩu.'
      });
    }

    if (!PHONE_REGEX.test(resolvedPhone)) {
      return res.status(400).json({
        success: false,
        message: 'Số điện thoại không hợp lệ (gồm 10 chữ số, bắt đầu bằng 0).'
      });
    }

    if (!EMAIL_REGEX.test(resolvedEmail)) {
      return res.status(400).json({
        success: false,
        message: 'Địa chỉ email không hợp lệ.'
      });
    }

    if (rawPassword.length < 6) {
      return res.status(400).json({
        success: false,
        message: 'Mật khẩu cần tối thiểu 6 ký tự.'
      });
    }

    // Đăng ký công khai luôn tạo tài khoản Khách hàng (Nhân sự/Điều hành được tạo qua Admin Panel)
    const normalizedRole = 'KHACH_HANG';

    const existingPhone = await db.query('SELECT id FROM users WHERE phone = $1', [resolvedPhone]);
    if (existingPhone.rows.length > 0) {
      return res.status(400).json({ success: false, message: 'Số điện thoại này đã được đăng ký.' });
    }

    const existingEmail = await db.query('SELECT id FROM users WHERE LOWER(email) = LOWER($1)', [resolvedEmail]);
    if (existingEmail.rows.length > 0) {
      return res.status(400).json({ success: false, message: 'Email này đã được đăng ký.' });
    }

    const salt = await bcrypt.genSalt(10);
    const passwordHash = await bcrypt.hash(rawPassword, salt);

    const result = await db.query(
      `INSERT INTO users (name, phone, email, password_hash, role, driver_license, membership_tier, qualifying_trips_6m)
       VALUES ($1, $2, $3, $4, $5, $6, 'CHUA_XEP_HANG', 0)
       RETURNING id, name, phone, email, role, driver_license,
                 membership_tier, qualifying_trips_6m,
                 total_hours_driven::float, total_trips_completed, total_trips_assisted, on_time_rate::float`,
      [trimmedName, resolvedPhone, resolvedEmail, passwordHash, normalizedRole, driverLicense || null]
    );

    const user = result.rows[0];
    const token = jwt.sign(
      { id: user.id, name: user.name, phone: user.phone || '', email: user.email || '', role: user.role },
      JWT_SECRET,
      { expiresIn: '30d' }
    );

    // Tạo thông báo chào mừng khách hàng mới
    if (user.role === 'KHACH_HANG') {
      await db.query(
        `INSERT INTO notifications (user_id, category_tag, title, message, is_unread, action_type)
         VALUES ($1, 'Chào mừng thành viên mới', 'Tặng mã KHACHMOI20 giảm 20.000đ',
                 'Chào mừng bạn đến với TTV Express! Nhập hoặc chọn mã KHACHMOI20 tại trang thanh toán cho chuyến đi đầu tiên.',
                 TRUE, 'OPEN_MEMBERSHIP')`,
        [user.id]
      );
    }

    return res.status(201).json({
      success: true,
      message: 'Đăng ký tài khoản thành công.',
      data: { user, token }
    });
  } catch (error) {
    console.error('Register error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi máy chủ khi đăng ký tài khoản.' });
  }
};

exports.login = async (req, res) => {
  try {
    const rawIdentifier = (req.body.identifier || req.body.phone || req.body.email || '').toString().trim();
    const password = (req.body.password || '').toString();

    if (!rawIdentifier || !password) {
      return res.status(400).json({
        success: false,
        message: 'Vui lòng nhập số điện thoại hoặc email và mật khẩu.'
      });
    }

    const result = await db.query(
      `SELECT id, name, phone, email, password_hash, role, driver_license, is_active,
              membership_tier, qualifying_trips_6m,
              total_hours_driven::float, total_trips_completed, total_trips_assisted, on_time_rate::float
       FROM users
       WHERE phone = $1 OR LOWER(email) = LOWER($1)
       LIMIT 1`,
      [rawIdentifier]
    );

    if (result.rows.length === 0) {
      return res.status(401).json({
        success: false,
        message: 'Số điện thoại/email hoặc mật khẩu không chính xác.'
      });
    }

    const user = result.rows[0];
    if (user.is_active === false) {
      return res.status(403).json({
        success: false,
        message: 'Tài khoản của bạn đang bị khóa. Vui lòng liên hệ quản trị viên.'
      });
    }

    const isMatch = await bcrypt.compare(password, user.password_hash);
    if (!isMatch) {
      return res.status(401).json({
        success: false,
        message: 'Số điện thoại/email hoặc mật khẩu không chính xác.'
      });
    }

    const token = jwt.sign(
      { id: user.id, name: user.name, phone: user.phone || '', email: user.email || '', role: user.role },
      JWT_SECRET,
      { expiresIn: '30d' }
    );

    delete user.password_hash;

    return res.json({
      success: true,
      message: 'Đăng nhập thành công.',
      data: { user, token }
    });
  } catch (error) {
    console.error('Login error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi máy chủ khi đăng nhập.' });
  }
};

exports.getProfile = async (req, res) => {
  try {
    const result = await db.query(
      `SELECT id, name, phone, email, role, driver_license,
              membership_tier, qualifying_trips_6m,
              total_hours_driven::float, total_trips_completed, total_trips_assisted,
              on_time_rate::float, created_at
       FROM users
       WHERE id = $1`,
      [req.user.id]
    );

    if (result.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy người dùng.' });
    }

    return res.json({ success: true, data: result.rows[0] });
  } catch (error) {
    console.error('getProfile error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi máy chủ khi lấy thông tin.' });
  }
};

exports.updateProfile = async (req, res) => {
  try {
    const userId = req.user.id;
    const trimmedName = (req.body.name || '').toString().trim();
    const resolvedPhone = (req.body.phone || '').toString().trim();
    const resolvedEmail = (req.body.email || '').toString().trim().toLowerCase();

    if (trimmedName.length < 2 || trimmedName.length > 100) {
      return res.status(400).json({
        success: false,
        message: 'Họ và tên phải từ 2 đến 100 ký tự.'
      });
    }

    if (!PHONE_REGEX.test(resolvedPhone)) {
      return res.status(400).json({
        success: false,
        message: 'Số điện thoại không hợp lệ (gồm 10 chữ số, bắt đầu bằng 0).'
      });
    }

    if (!EMAIL_REGEX.test(resolvedEmail)) {
      return res.status(400).json({
        success: false,
        message: 'Địa chỉ email không hợp lệ.'
      });
    }

    const existingPhone = await db.query(
      'SELECT id FROM users WHERE phone = $1 AND id <> $2',
      [resolvedPhone, userId]
    );
    if (existingPhone.rows.length > 0) {
      return res.status(400).json({
        success: false,
        message: 'Số điện thoại này đã được sử dụng bởi tài khoản khác.'
      });
    }

    const existingEmail = await db.query(
      'SELECT id FROM users WHERE LOWER(email) = LOWER($1) AND id <> $2',
      [resolvedEmail, userId]
    );
    if (existingEmail.rows.length > 0) {
      return res.status(400).json({
        success: false,
        message: 'Email này đã được sử dụng bởi tài khoản khác.'
      });
    }

    const result = await db.query(
      `UPDATE users
       SET name = $1,
           phone = $2,
           email = $3,
           updated_at = CURRENT_TIMESTAMP
       WHERE id = $4
       RETURNING id, name, phone, email, role, driver_license,
                 membership_tier, qualifying_trips_6m,
                 total_hours_driven::float, total_trips_completed, total_trips_assisted, on_time_rate::float`,
      [trimmedName, resolvedPhone, resolvedEmail, userId]
    );

    if (result.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy người dùng.' });
    }

    const user = result.rows[0];
    const token = jwt.sign(
      { id: user.id, name: user.name, phone: user.phone || '', email: user.email || '', role: user.role },
      JWT_SECRET,
      { expiresIn: '30d' }
    );

    return res.json({
      success: true,
      message: 'Cập nhật thông tin tài khoản thành công.',
      data: { user, token }
    });
  } catch (error) {
    console.error('updateProfile error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi máy chủ khi cập nhật thông tin.' });
  }
};

exports.changePassword = async (req, res) => {
  try {
    const userId = req.user.id;
    const currentPassword = (req.body.current_password ?? req.body.currentPassword ?? '').toString();
    const newPassword = (req.body.new_password ?? req.body.newPassword ?? '').toString();
    const confirmPassword = req.body.confirm_password ?? req.body.confirmPassword;

    if (!currentPassword || !newPassword) {
      return res.status(400).json({
        success: false,
        message: 'Vui lòng nhập đầy đủ mật khẩu hiện tại và mật khẩu mới.'
      });
    }

    if (newPassword.length < 6) {
      return res.status(400).json({
        success: false,
        message: 'Mật khẩu mới cần tối thiểu 6 ký tự.'
      });
    }

    if (confirmPassword !== undefined && confirmPassword !== null && newPassword !== confirmPassword.toString()) {
      return res.status(400).json({
        success: false,
        message: 'Mật khẩu xác nhận không khớp.'
      });
    }

    if (newPassword === currentPassword) {
      return res.status(400).json({
        success: false,
        message: 'Mật khẩu mới phải khác mật khẩu hiện tại.'
      });
    }

    const userRes = await db.query(
      'SELECT id, password_hash FROM users WHERE id = $1 AND is_active = TRUE',
      [userId]
    );
    if (userRes.rows.length === 0) {
      return res.status(404).json({ success: false, message: 'Không tìm thấy người dùng.' });
    }

    const isMatch = await bcrypt.compare(currentPassword, userRes.rows[0].password_hash);
    if (!isMatch) {
      return res.status(400).json({
        success: false,
        message: 'Mật khẩu hiện tại không chính xác.'
      });
    }

    const salt = await bcrypt.genSalt(10);
    const newHash = await bcrypt.hash(newPassword, salt);

    await db.query(
      'UPDATE users SET password_hash = $1, updated_at = CURRENT_TIMESTAMP WHERE id = $2',
      [newHash, userId]
    );

    return res.json({
      success: true,
      message: 'Đổi mật khẩu thành công.'
    });
  } catch (error) {
    console.error('changePassword error:', error);
    return res.status(500).json({ success: false, message: 'Lỗi máy chủ khi đổi mật khẩu.' });
  }
};
