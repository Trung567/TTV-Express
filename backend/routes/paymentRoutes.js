const express = require('express');
const router = express.Router();
const paymentController = require('../controllers/paymentController');
const { authenticateToken } = require('../middleware/auth');

// Thanh toán tự động SePay (Khởi tạo VietQR, Tự động đối soát qua SePay API, Hủy đơn chờ)
router.post('/sepay/prepare', authenticateToken, paymentController.prepareSePayPayment);
router.get('/sepay/status/:bookingId', authenticateToken, paymentController.getSePayBookingStatus);
router.post('/sepay/cancel/:bookingId', authenticateToken, paymentController.cancelPendingSePayBooking);

// Webhook SePay (Hỗ trợ song song khi deploy thật / bật ngrok)
router.post('/sepay/webhook', paymentController.handleSePayWebhook);

// Tương thích ngược Sandbox
router.post('/sandbox/process', authenticateToken, paymentController.processSandboxPayment);

module.exports = router;
