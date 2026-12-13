const express = require('express');
const router = express.Router();
const seatController = require('../controllers/seatController');
const { authenticateToken, optionalAuthenticateToken } = require('../middleware/auth');

router.get('/:tripId', optionalAuthenticateToken, seatController.getTripSeats);
router.post('/:tripId/hold', authenticateToken, seatController.holdSeats);
router.post('/:tripId/release', authenticateToken, seatController.releaseSeats);

module.exports = router;
