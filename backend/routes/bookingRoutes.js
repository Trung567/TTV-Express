const express = require('express');
const router = express.Router();
const bookingController = require('../controllers/bookingController');
const { authenticateToken, authorizeRoles } = require('../middleware/auth');

// Khách hàng đặt vé, xem vé, hủy vé, đổi ghế
router.post('/', authenticateToken, bookingController.createBooking);
router.get('/my-tickets', authenticateToken, bookingController.getMyTickets);
router.post('/:bookingCode/cancel', authenticateToken, bookingController.cancelBooking);
router.post('/:bookingCode/exchange-seats', authenticateToken, bookingController.exchangeSeats);

// Phụ xe / Tài xế / Điều hành soát vé & đón/trả khách
router.get('/search-tickets', authenticateToken, authorizeRoles('PHU_XE', 'TAI_XE', 'DIEU_HANH'), bookingController.searchPassengerTickets);
router.put('/tickets/:ticketId/pick-up', authenticateToken, authorizeRoles('PHU_XE', 'TAI_XE', 'DIEU_HANH'), bookingController.markPassengerPickedUp);
router.put('/tickets/:ticketId/drop-off', authenticateToken, authorizeRoles('PHU_XE', 'TAI_XE', 'DIEU_HANH'), bookingController.markPassengerDroppedOff);
router.put('/bookings/:bookingId/drop-off', authenticateToken, authorizeRoles('PHU_XE', 'TAI_XE', 'DIEU_HANH'), bookingController.markBookingDroppedOff);
router.put('/bookings/:bookingId/passenger-status', authenticateToken, authorizeRoles('PHU_XE', 'DIEU_HANH'), bookingController.updateBookingPassengerStatus);

module.exports = router;
