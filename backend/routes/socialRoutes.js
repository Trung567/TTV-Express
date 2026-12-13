const express = require('express');
const router = express.Router();
const socialController = require('../controllers/socialController');
const { authenticateToken } = require('../middleware/auth');

// Notifications
router.get('/notifications', authenticateToken, socialController.getNotifications);
router.put('/notifications/read-all', authenticateToken, socialController.markAllNotificationsRead);
router.put('/notifications/:id/read', authenticateToken, socialController.markNotificationRead);

// Reviews
router.post('/reviews', authenticateToken, socialController.submitReview);
router.get('/reviews/my-ticket-ids', authenticateToken, socialController.getMySubmittedReviewTicketIds);
router.get('/reviews/my-reviews', authenticateToken, socialController.getMyReviews);
router.get('/reviews/staff/:staffId', authenticateToken, socialController.getStaffPublicProfile);

// Recent searches
router.get('/recent-searches', authenticateToken, socialController.getRecentSearches);
router.post('/recent-searches', authenticateToken, socialController.addRecentSearch);
router.delete('/recent-searches', authenticateToken, socialController.clearRecentSearches);

module.exports = router;
