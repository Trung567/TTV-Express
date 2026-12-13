const express = require('express');
const router = express.Router();
const adminController = require('../controllers/adminController');
const { authenticateToken, authorizeRoles } = require('../middleware/auth');

// Toàn bộ Admin API yêu cầu đăng nhập bằng vai trò Điều hành / Quản trị (DIEU_HANH)
router.use(authenticateToken, authorizeRoles('DIEU_HANH'));

// Dashboard
router.get('/dashboard', adminController.getDashboard);

// Chuyến xe & Điều phối
router.get('/trips', adminController.getTrips);
router.get('/trips/:id/seats', adminController.getTripDetailSeats);
router.post('/trips', adminController.createTrip);
router.put('/trips/:id', adminController.updateTrip);
router.delete('/trips/:id', adminController.deleteTrip);
router.get('/staff-schedule', adminController.getStaffScheduleOverview);

// Đơn vé & Tổng đài
router.get('/bookings', adminController.getBookings);
router.get('/bookings/:id', adminController.getBookingDetail);
router.post('/bookings/call-center', adminController.createCallCenterBooking);
router.post('/bookings/:id/cancel', adminController.cancelBookingAdmin);
router.put('/bookings/:id/passenger-status', adminController.updateBookingPassengerStatus);

// Tuyến đường & Điểm dừng
router.get('/routes', adminController.getRoutes);
router.post('/routes', adminController.createRoute);
router.put('/routes/:id', adminController.updateRoute);
router.delete('/routes/:id', adminController.deleteRoute);
router.post('/routes/:routeId/stops', adminController.createStop);
router.put('/routes/:routeId/stops-times', adminController.updateRouteStopsTimes);
router.put('/stops/:stopId', adminController.updateStop);
router.delete('/stops/:stopId', adminController.deleteStop);

// Đội xe
router.get('/buses', adminController.getBuses);
router.post('/buses', adminController.createBus);
router.put('/buses/:id', adminController.updateBus);
router.delete('/buses/:id', adminController.deleteBus);

// Người dùng & Nhân sự
router.get('/users', adminController.getUsers);
router.post('/users', adminController.createUser);
router.put('/users/:id', adminController.updateUser);
router.post('/users/:id/reset-password', adminController.resetUserPassword);

// Voucher & Ngày lễ
router.get('/vouchers', adminController.getVouchers);
router.post('/vouchers', adminController.createVoucher);
router.put('/vouchers/:id', adminController.updateVoucher);
router.delete('/vouchers/:id', adminController.deleteVoucher);
router.get('/peak-holidays', adminController.getPeakHolidays);
router.post('/peak-holidays', adminController.createPeakHoliday);
router.delete('/peak-holidays/:id', adminController.deletePeakHoliday);

// Đánh giá & Thông báo
router.get('/reviews', adminController.getReviews);
router.delete('/reviews/:id', adminController.deleteReview);
router.get('/notifications', adminController.getNotifications);
router.post('/notifications/broadcast', adminController.broadcastNotification);

module.exports = router;
