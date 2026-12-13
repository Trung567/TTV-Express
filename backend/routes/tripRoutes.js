const express = require('express');
const router = express.Router();
const tripController = require('../controllers/tripController');
const { authenticateToken, authorizeRoles } = require('../middleware/auth');

// Public tra cứu chuyến xe
router.get('/search', tripController.searchTrips);

// Tài xế & Phụ xe: lịch phân công, lịch sử chuyến, thống kê
router.get('/staff/schedule', authenticateToken, authorizeRoles('TAI_XE', 'PHU_XE', 'DIEU_HANH'), tripController.getStaffSchedule);
router.get('/staff/history', authenticateToken, authorizeRoles('TAI_XE', 'PHU_XE', 'DIEU_HANH'), tripController.getStaffTripHistory);
router.get('/staff/stats', authenticateToken, authorizeRoles('TAI_XE', 'PHU_XE', 'DIEU_HANH'), tripController.getStaffStats);
router.get('/driver/my-trips', authenticateToken, authorizeRoles('TAI_XE', 'PHU_XE'), tripController.getStaffSchedule);

// Chi tiết chuyến theo ID (đặt sau các route tĩnh /search, /staff/*)
router.get('/:id', tripController.getTripById);

// Điều hành tạo chuyến mới
router.post('/', authenticateToken, authorizeRoles('DIEU_HANH'), tripController.createTrip);

// Tài xế / Phụ xe phản hồi; chỉ Tài xế có quyền bắt đầu và kết thúc chuyến
router.post('/:tripId/respond', authenticateToken, authorizeRoles('TAI_XE', 'PHU_XE'), tripController.respondTrip);
router.post('/:tripId/start', authenticateToken, authorizeRoles('TAI_XE'), tripController.startTrip);
router.post('/:tripId/complete', authenticateToken, authorizeRoles('TAI_XE'), tripController.completeTrip);

module.exports = router;
