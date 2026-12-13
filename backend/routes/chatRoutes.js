const express = require('express');
const router = express.Router();
const chatController = require('../controllers/chatController');
const { authenticateToken, authorizeRoles } = require('../middleware/auth');

// === CUSTOMER CHAT (2 modes: AI_BOT & ADMIN) ===
router.get('/messages', authenticateToken, chatController.getCustomerMessages);
router.post('/messages', authenticateToken, chatController.sendCustomerMessage);
router.delete('/messages/ai', authenticateToken, chatController.clearAiHistory);
router.get('/unread-count', authenticateToken, chatController.getCustomerUnreadCount);

// === ADMIN SUPPORT CHAT ===
router.get('/admin/conversations', authenticateToken, authorizeRoles('DIEU_HANH'), chatController.getAdminConversations);
router.get('/admin/conversations/:id/messages', authenticateToken, authorizeRoles('DIEU_HANH'), chatController.getAdminConversationMessages);
router.post('/admin/conversations/:id/messages', authenticateToken, authorizeRoles('DIEU_HANH'), chatController.sendAdminReply);
router.get('/admin/unread-count', authenticateToken, authorizeRoles('DIEU_HANH'), chatController.getAdminUnreadCount);

module.exports = router;
