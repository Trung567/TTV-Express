const express = require('express');
const router = express.Router();
const routeController = require('../controllers/routeController');

router.get('/', routeController.getAllRoutes);
router.get('/:routeId/stops', routeController.getRouteStops);

module.exports = router;
