const express = require('express');
const cors = require('cors');
require('dotenv').config();

const { startSeatLockMonitor } = require('./utils/seatLock');
const authRoutes = require('./routes/authRoutes');
const routeRoutes = require('./routes/routeRoutes');
const tripRoutes = require('./routes/tripRoutes');
const seatRoutes = require('./routes/seatRoutes');
const bookingRoutes = require('./routes/bookingRoutes');
const paymentRoutes = require('./routes/paymentRoutes');
const voucherRoutes = require('./routes/voucherRoutes');
const socialRoutes = require('./routes/socialRoutes');
const adminRoutes = require('./routes/adminRoutes');
const chatRoutes = require('./routes/chatRoutes');

const app = express();
const PORT = process.env.PORT || 5000;

app.use(cors());
app.use(express.json());

// Routes
app.use('/api/auth', authRoutes);
app.use('/api/routes', routeRoutes);
app.use('/api/trips', tripRoutes);
app.use('/api/seats', seatRoutes);
app.use('/api/bookings', bookingRoutes);
app.use('/api/payments', paymentRoutes);
app.use('/api/vouchers', voucherRoutes);
app.use('/api/admin', adminRoutes);
app.use('/api/chat', chatRoutes);
app.use('/api', socialRoutes);

// Health check
app.get('/', (req, res) => {
  res.json({
    message: 'Bus Management & Booking API Server is running.',
    version: '2.0.0',
    endpoints: [
      '/api/auth',
      '/api/routes',
      '/api/trips',
      '/api/seats',
      '/api/bookings',
      '/api/payments',
      '/api/vouchers',
      '/api/admin',
      '/api/notifications',
      '/api/reviews',
      '/api/recent-searches'
    ]
  });
});

// Khởi chạy monitor tự động hủy giữ chỗ ghế quá hạn
startSeatLockMonitor(5000);

app.listen(PORT, '0.0.0.0', () => {
  console.log(`=======================================================`);
  console.log(`🚌 Bus App Backend Server running at: http://localhost:${PORT}`);
  console.log(`📱 For Android Emulator: http://10.0.2.2:${PORT}/api/`);
  console.log(`=======================================================`);
});
