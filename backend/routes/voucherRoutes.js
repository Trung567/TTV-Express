const express = require('express');
const router = express.Router();
const voucherController = require('../controllers/voucherController');
const { authenticateToken } = require('../middleware/auth');

router.get('/available', authenticateToken, voucherController.getAvailableVouchers);
router.get('/membership/me', authenticateToken, voucherController.getMyMembership);

module.exports = router;
