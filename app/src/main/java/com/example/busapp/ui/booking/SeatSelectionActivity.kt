package com.example.busapp.ui.booking

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.view.View
import android.widget.GridLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.busapp.R
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.data.model.HoldSeatsRequest
import com.example.busapp.data.model.SeatItem
import com.example.busapp.data.repository.SessionManager
import com.example.busapp.databinding.ActivitySeatSelectionBinding
import com.example.busapp.ui.common.AppPopupDialog
import com.example.busapp.ui.common.PopupBadgeStyle
import com.example.busapp.ui.common.PopupRow
import com.example.busapp.ui.membership.MembershipRepository
import com.example.busapp.ui.notifications.NotificationRepository
import com.example.busapp.ui.ticket.SeatExchangeEligibility
import com.example.busapp.ui.ticket.TicketRepository
import kotlinx.coroutines.launch
import java.text.DecimalFormat
import java.util.Locale

class SeatSelectionActivity : AppCompatActivity() {

    companion object {
        const val MAX_SEATS_PER_BOOKING = 5
        const val EXTRA_IS_EXCHANGE_MODE = "IS_EXCHANGE_MODE"
        const val EXTRA_TICKET_ID = "TICKET_ID"
        const val EXTRA_TICKET_CODE = "TICKET_CODE"
        const val EXTRA_BOOKING_CODE = "BOOKING_CODE"
        const val EXTRA_OLD_SEAT_CODE = "OLD_SEAT_CODE"
        const val EXTRA_OLD_SEAT_CODES = "OLD_SEAT_CODES"
        const val EXTRA_KEPT_SEAT_CODES = "KEPT_SEAT_CODES"
    }

    private lateinit var binding: ActivitySeatSelectionBinding
    private lateinit var sessionManager: SessionManager

    private var currentStep = 1

    // Chế độ Đổi ghế
    private var isExchangeMode = false
    private var exchangeTicketId = -1
    private var exchangeTicketCode = ""
    private var exchangeBookingCode = ""
    private var oldSeatCode = ""
    private var oldSeatCodes: List<String> = emptyList()
    private var keptSeatCodes: Set<String> = emptySet()

    // Dữ liệu ghế từ PostgreSQL
    private val selectedSeatCodes = mutableSetOf<String>()
    private val bookedSeatCodes = mutableSetOf<String>()
    private val holdingSeatCodes = mutableSetOf<String>()
    private val seatViews = mutableMapOf<String, TextView>()
    private var floor1Seats: List<SeatItem> = emptyList()
    private var floor2Seats: List<SeatItem> = emptyList()

    // Dữ liệu chuyến
    private var tripId: Int = 0
    private var tripPrice: Double = 0.0
    private var routeName: String = ""
    private var busType: String = "Thường"
    private var departureTime: String = ""
    private var departureDate: String = ""

    // Dữ liệu điểm đón & điểm trả từ PostgreSQL
    private var pickupAdapter: StopAdapter? = null
    private var dropoffAdapter: StopAdapter? = null
    private val pickupStops = mutableListOf<StopItem>()
    private val dropoffStops = mutableListOf<StopItem>()

    private var countDownTimer: CountDownTimer? = null
    private val moneyFormatter = DecimalFormat("#,###")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySeatSelectionBinding.inflate(layoutInflater)
        setContentView(binding.root)
        sessionManager = SessionManager(this)

        isExchangeMode = intent.getBooleanExtra(EXTRA_IS_EXCHANGE_MODE, false)
        exchangeTicketId = intent.getIntExtra(EXTRA_TICKET_ID, -1)
        exchangeTicketCode = intent.getStringExtra(EXTRA_TICKET_CODE) ?: ""
        exchangeBookingCode = intent.getStringExtra(EXTRA_BOOKING_CODE)
            ?: TicketRepository.getUpcomingTicketById(exchangeTicketId)?.booking_code.orEmpty()
        oldSeatCode = intent.getStringExtra(EXTRA_OLD_SEAT_CODE) ?: ""
        val passedOldSeats = intent.getStringArrayListExtra(EXTRA_OLD_SEAT_CODES)
        oldSeatCodes = when {
            !passedOldSeats.isNullOrEmpty() -> passedOldSeats.toList()
            oldSeatCode.isNotEmpty() -> listOf(oldSeatCode)
            else -> emptyList()
        }
        keptSeatCodes = intent.getStringArrayListExtra(EXTRA_KEPT_SEAT_CODES)?.toSet() ?: emptySet()

        val ticketForTrip = if (isExchangeMode && exchangeTicketId != -1) {
            TicketRepository.getUpcomingTicketById(exchangeTicketId)
        } else null

        tripId = intent.getIntExtra("TRIP_ID", ticketForTrip?.trip_id ?: 0)
        tripPrice = intent.getDoubleExtra("PRICE", 0.0)
        routeName = intent.getStringExtra("TRIP_NAME") ?: ticketForTrip?.route_name.orEmpty()
        busType = intent.getStringExtra("BUS_TYPE") ?: "Thường"
        departureTime = intent.getStringExtra("DEPARTURE_TIME") ?: ticketForTrip?.departure_time.orEmpty()
        departureDate = intent.getStringExtra("DEPARTURE_DATE") ?: ""

        setupHeader()
        setupBreadcrumbs()
        if (!isExchangeMode) {
            setupPassengerInfoForm()
        }
        setupBottomBar()
        setupBackPressHandler()
        startHoldCountdownTimer()

        if (isExchangeMode) {
            setupExchangeModeUI()
        } else {
            updateStepUI(1)
            updateTotalPriceDisplay()
        }

        loadSeatsAndStopsFromApi()
    }

    private fun loadSeatsAndStopsFromApi() {
        if (tripId <= 0) {
            Toast.makeText(this, "Không tìm thấy mã chuyến xe!", Toast.LENGTH_SHORT).show()
            return
        }

        lifecycleScope.launch {
            val api = RetrofitClient.getInstance(this@SeatSelectionActivity)

            // 1. Tải sơ đồ ghế trực tiếp từ bảng trip_seats
            try {
                val seatResp = api.getTripSeats(tripId)
                if (seatResp.isSuccessful && seatResp.body()?.success == true) {
                    val data = seatResp.body()?.data
                    floor1Seats = data?.floor1_seats.orEmpty()
                    floor2Seats = data?.floor2_seats.orEmpty()
                    applySeatStatesFromServer()
                    renderSeatMapFromServer()
                } else {
                    val msg = RetrofitClient.extractErrorMessage(seatResp, "Không tải được sơ đồ ghế")
                    Toast.makeText(this@SeatSelectionActivity, msg, Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(
                    this@SeatSelectionActivity,
                    "Lỗi kết nối khi tải sơ đồ ghế: ${e.localizedMessage}",
                    Toast.LENGTH_LONG
                ).show()
            }

            // 2. Tải danh sách điểm đón / điểm trả thật từ bảng route_stops
            if (!isExchangeMode) {
                try {
                    val tripResp = api.getTripById(tripId)
                    if (tripResp.isSuccessful && tripResp.body()?.success == true) {
                        val trip = tripResp.body()?.data
                        if (trip != null) {
                            if (tripPrice <= 0.0) {
                                tripPrice = trip.price
                                updateTotalPriceDisplay()
                                binding.tvLegendPriceVip.text = "Ghế trống\n${moneyFormatter.format(tripPrice)}đ"
                            }
                            bindStopsFromServer(trip.stops.orEmpty())
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun applySeatStatesFromServer() {
        bookedSeatCodes.clear()
        holdingSeatCodes.clear()

        val autoReleaseHold = !isExchangeMode &&
            departureDate.isNotBlank() &&
            departureTime.isNotBlank() &&
            BookingTimeHelper.shouldAutoReleaseHoldingSeats(departureDate, departureTime)

        (floor1Seats + floor2Seats).forEach { seat ->
            when (seat.status.uppercase(Locale.US)) {
                "DA_DAT" -> bookedSeatCodes.add(seat.seat_code)
                "DANG_GIU" -> if (!autoReleaseHold && !seat.is_held_by_me) {
                    holdingSeatCodes.add(seat.seat_code)
                }
            }
        }

        if (isExchangeMode) {
            keptSeatCodes.forEach { bookedSeatCodes.remove(it) }
            oldSeatCodes.forEach { released ->
                bookedSeatCodes.remove(released)
                holdingSeatCodes.remove(released)
            }
        }
    }

    private fun renderSeatMapFromServer() {
        binding.tvLegendPriceVip.text = if (isExchangeMode) {
            "Ghế trống"
        } else {
            "Ghế trống\n${moneyFormatter.format(tripPrice)}đ"
        }
        seatViews.clear()
        renderSeatGrid(binding.gridLeftSeats, floor1Seats)
        renderSeatGrid(binding.gridRightSeats, floor2Seats)
    }

    private fun renderSeatGrid(grid: GridLayout, seats: List<SeatItem>) {
        grid.removeAllViews()
        val seatMargin = (6 * resources.displayMetrics.density).toInt()
        val seatPadding = (8 * resources.displayMetrics.density).toInt()

        seats.forEach { seat ->
            val seatCode = seat.seat_code
            val tvSeat = TextView(this).apply {
                text = seatCode
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, seatPadding, 0, seatPadding)

                val params = GridLayout.LayoutParams().apply {
                    width = 0
                    height = (48 * resources.displayMetrics.density).toInt()
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(seatMargin, seatMargin, seatMargin, seatMargin)
                }
                layoutParams = params

                when {
                    keptSeatCodes.contains(seatCode) -> {
                        setBackgroundColor(Color.parseColor("#DBEAFE"))
                        setTextColor(Color.parseColor("#1D4ED8"))
                        text = "$seatCode ✓"
                        isClickable = false
                    }
                    bookedSeatCodes.contains(seatCode) -> {
                        setBackgroundColor(Color.parseColor("#E2E8F0"))
                        setTextColor(Color.parseColor("#94A3B8"))
                        text = "$seatCode ✕"
                        isClickable = false
                    }
                    holdingSeatCodes.contains(seatCode) -> {
                        setBackgroundColor(Color.parseColor("#FEF3C7"))
                        setTextColor(Color.parseColor("#D97706"))
                        text = seatCode
                        isClickable = false
                    }
                    selectedSeatCodes.contains(seatCode) -> {
                        setBackgroundColor(ContextCompat.getColor(this@SeatSelectionActivity, R.color.primary_red))
                        setTextColor(Color.WHITE)
                        setOnClickListener { toggleSeatSelection(seatCode, this) }
                    }
                    else -> {
                        setBackgroundResource(R.drawable.bg_coupon_tag)
                        setTextColor(ContextCompat.getColor(this@SeatSelectionActivity, R.color.text_primary))
                        setOnClickListener { toggleSeatSelection(seatCode, this) }
                    }
                }
            }
            seatViews[seatCode] = tvSeat
            grid.addView(tvSeat)
        }

        // Nếu số ghế lẻ (vd: 15 ghế mỗi bên trên xe VIP 30 chỗ), thêm ô trống giữ cân đối 2 cột
        if (seats.size % 2 != 0) {
            val spacer = View(this).apply {
                visibility = View.INVISIBLE
                isClickable = false
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = (48 * resources.displayMetrics.density).toInt()
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(seatMargin, seatMargin, seatMargin, seatMargin)
                }
            }
            grid.addView(spacer)
        }
    }

    private fun bindStopsFromServer(stops: List<com.example.busapp.data.model.RouteStop>) {
        pickupStops.clear()
        dropoffStops.clear()

        stops.filter { it.pickup_allowed }.forEach { s ->
            pickupStops.add(
                StopItem(
                    id = s.id,
                    time = s.estimated_time ?: departureTime,
                    name = s.stop_name,
                    address = s.address.orEmpty(),
                    distance = ""
                )
            )
        }

        stops.filter { it.dropoff_allowed }.forEach { s ->
            dropoffStops.add(
                StopItem(
                    id = s.id,
                    time = s.estimated_time ?: departureTime,
                    name = s.stop_name,
                    address = s.address.orEmpty(),
                    distance = ""
                )
            )
        }

        val defaultPickupId = pickupStops.firstOrNull()?.id ?: -1
        pickupAdapter = StopAdapter(pickupStops, selectedId = defaultPickupId) { selectedStop ->
            Toast.makeText(this, "Đã chọn điểm đón: ${selectedStop.name}", Toast.LENGTH_SHORT).show()
        }
        binding.rvPickupStops.layoutManager = LinearLayoutManager(this)
        binding.rvPickupStops.adapter = pickupAdapter

        val defaultDropoffId = dropoffStops.firstOrNull()?.id ?: -1
        dropoffAdapter = StopAdapter(dropoffStops, selectedId = defaultDropoffId) { selectedStop ->
            Toast.makeText(this, "Đã chọn điểm trả: ${selectedStop.name}", Toast.LENGTH_SHORT).show()
        }
        binding.rvDropoffStops.layoutManager = LinearLayoutManager(this)
        binding.rvDropoffStops.adapter = dropoffAdapter
    }

    private fun setupExchangeModeUI() {
        currentStep = 1
        val exchangeCount = oldSeatCodes.size.coerceAtLeast(1)
        val releasedText = oldSeatCodes.joinToString(", ")
        binding.tvHeaderRouteTitle.text = "Đổi ghế • $routeName"
        binding.layoutStepBar.visibility = View.GONE

        binding.containerStep1Seat.visibility = View.VISIBLE
        binding.containerStep2Pickup.visibility = View.GONE
        binding.containerStep3Dropoff.visibility = View.GONE
        binding.containerStep4Info.visibility = View.GONE

        binding.llExchangeBanner.visibility = View.VISIBLE
        binding.tvExchangeBannerTitle.text = "ĐỔI $exchangeCount GHẾ CHO VÉ $exchangeTicketCode"
        binding.tvExchangeBannerDesc.text = if (keptSeatCodes.isNotEmpty()) {
            "Ghế $releasedText sẽ được giải phóng về trạng thái trống sau khi xác nhận. Các ghế giữ nguyên (${keptSeatCodes.sorted().joinToString(", ")}) được đánh dấu màu xanh. Vui lòng chọn đúng $exchangeCount ghế mới."
        } else {
            "Vui lòng chọn đúng $exchangeCount ghế mới trên sơ đồ bên dưới rồi bấm Xác nhận đổi ghế."
        }

        binding.tvBottomLabel.text = "Ghế muốn đổi: $releasedText"
        binding.tvPriceArrow.visibility = View.GONE
        binding.btnPriceBreakdown.isClickable = false
        binding.btnProceedBooking.text = "Xác nhận đổi ghế"
        updateExchangeSeatDisplay()
    }

    private fun setupHeader() {
        binding.tvHeaderRouteTitle.text = routeName
        binding.btnBack.setOnClickListener { handleBackNavigation() }
    }

    private fun setupBreadcrumbs() {
        binding.stepIndicator1.setOnClickListener { if (currentStep > 1) updateStepUI(1) }
        binding.stepIndicator2.setOnClickListener { if (currentStep > 2) updateStepUI(2) }
        binding.stepIndicator3.setOnClickListener { if (currentStep > 3) updateStepUI(3) }
    }

    private fun updateStepUI(step: Int) {
        currentStep = step

        binding.containerStep1Seat.visibility = if (step == 1) View.VISIBLE else View.GONE
        binding.containerStep2Pickup.visibility = if (step == 2) View.VISIBLE else View.GONE
        binding.containerStep3Dropoff.visibility = if (step == 3) View.VISIBLE else View.GONE
        binding.containerStep4Info.visibility = if (step == 4) View.VISIBLE else View.GONE

        applyStepStyle(binding.stepIndicator1, 1, step, "❶", "Chọn ghế")
        applyStepStyle(binding.stepIndicator2, 2, step, "❷", "Chọn điểm đón")
        applyStepStyle(binding.stepIndicator3, 3, step, "❸", "Chọn điểm trả")
        applyStepStyle(binding.stepIndicator4, 4, step, "❹", "Nhập thông tin")

        val activeView = when (step) {
            1 -> binding.stepIndicator1
            2 -> binding.stepIndicator2
            3 -> binding.stepIndicator3
            else -> binding.stepIndicator4
        }
        binding.scrollBreadcrumbs.post {
            val targetX = (activeView.left - (24 * resources.displayMetrics.density).toInt()).coerceAtLeast(0)
            binding.scrollBreadcrumbs.smoothScrollTo(targetX, 0)
        }

        binding.btnProceedBooking.text = if (step == 4) "Xác nhận & Thanh toán" else "Tiếp tục"
    }

    private fun applyStepStyle(
        textView: TextView,
        stepIndex: Int,
        currentStep: Int,
        numberIcon: String,
        label: String
    ) {
        val density = resources.displayMetrics.density
        val padHActive = (10 * density).toInt()
        val padHNormal = (8 * density).toInt()
        val padV = (4 * density).toInt()

        when {
            currentStep > stepIndex -> {
                textView.text = "✔ $label"
                textView.setBackgroundResource(R.drawable.bg_step_done)
                textView.setTextColor(Color.parseColor("#15803D"))
                textView.paint.isFakeBoldText = true
                textView.setPadding(padHActive, padV, padHActive, padV)
            }
            currentStep == stepIndex -> {
                textView.text = "$numberIcon $label"
                textView.setBackgroundResource(R.drawable.bg_step_active)
                textView.setTextColor(ContextCompat.getColor(this, R.color.primary_red))
                textView.paint.isFakeBoldText = true
                textView.setPadding(padHActive, padV, padHActive, padV)
            }
            else -> {
                textView.text = "$numberIcon $label"
                textView.background = null
                textView.setTextColor(Color.parseColor("#64748B"))
                textView.paint.isFakeBoldText = false
                textView.setPadding(padHNormal, padV, padHNormal, padV)
            }
        }
        textView.invalidate()
    }

    private fun handleBackNavigation() {
        if (!isExchangeMode && currentStep > 1) {
            updateStepUI(currentStep - 1)
        } else {
            finish()
        }
    }

    private fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackNavigation()
            }
        })
    }

    private fun toggleSeatSelection(seatCode: String, view: TextView) {
        if (isExchangeMode) {
            val requiredCount = oldSeatCodes.size.coerceAtLeast(1)
            if (selectedSeatCodes.contains(seatCode)) {
                selectedSeatCodes.remove(seatCode)
                view.setBackgroundResource(R.drawable.bg_coupon_tag)
                view.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            } else if (requiredCount == 1) {
                selectedSeatCodes.forEach { prevCode ->
                    seatViews[prevCode]?.apply {
                        setBackgroundResource(R.drawable.bg_coupon_tag)
                        setTextColor(ContextCompat.getColor(this@SeatSelectionActivity, R.color.text_primary))
                    }
                }
                selectedSeatCodes.clear()
                selectedSeatCodes.add(seatCode)
                view.setBackgroundColor(ContextCompat.getColor(this, R.color.primary_red))
                view.setTextColor(Color.WHITE)
            } else {
                if (selectedSeatCodes.size >= requiredCount) {
                    Toast.makeText(
                        this,
                        "Bạn đang đổi $requiredCount ghế. Hãy bỏ chọn 1 ghế mới để chọn ghế khác!",
                        Toast.LENGTH_SHORT
                    ).show()
                    return
                }
                selectedSeatCodes.add(seatCode)
                view.setBackgroundColor(ContextCompat.getColor(this, R.color.primary_red))
                view.setTextColor(Color.WHITE)
            }
            updateExchangeSeatDisplay()
            return
        }

        if (selectedSeatCodes.contains(seatCode)) {
            selectedSeatCodes.remove(seatCode)
            view.setBackgroundResource(R.drawable.bg_coupon_tag)
            view.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        } else {
            if (departureDate.isNotBlank() &&
                BookingTimeHelper.checkBookingAvailability(departureDate, departureTime) !is BookingAvailability.Available
            ) {
                Toast.makeText(
                    this,
                    "Không thể đặt thêm ghế trong vòng ${BookingTimeHelper.MIN_BOOKING_LEAD_MINUTES} phút trước khi chuyến xe khởi hành!",
                    Toast.LENGTH_LONG
                ).show()
                return
            }
            if (selectedSeatCodes.size >= MAX_SEATS_PER_BOOKING) {
                Toast.makeText(
                    this,
                    "Mỗi lần đặt chỉ được chọn tối đa $MAX_SEATS_PER_BOOKING ghế!",
                    Toast.LENGTH_SHORT
                ).show()
                return
            }
            selectedSeatCodes.add(seatCode)
            view.setBackgroundColor(ContextCompat.getColor(this, R.color.primary_red))
            view.setTextColor(Color.WHITE)
        }
        updateTotalPriceDisplay()
    }

    private fun updateExchangeSeatDisplay() {
        val requiredCount = oldSeatCodes.size.coerceAtLeast(1)
        binding.tvTotalPrice.text = if (selectedSeatCodes.isEmpty()) {
            "Chưa chọn ghế mới (0/$requiredCount)"
        } else if (requiredCount == 1) {
            "Ghế mới: ${selectedSeatCodes.first()}"
        } else {
            "Ghế mới (${selectedSeatCodes.size}/$requiredCount): ${selectedSeatCodes.sorted().joinToString(", ")}"
        }
    }

    private fun updateTotalPriceDisplay() {
        val totalAmount = tripPrice * selectedSeatCodes.size
        binding.tvBottomLabel.text = if (selectedSeatCodes.isEmpty()) {
            "Tạm tính (Tối đa $MAX_SEATS_PER_BOOKING ghế/lần đặt)"
        } else {
            "Đã chọn ${selectedSeatCodes.size}/$MAX_SEATS_PER_BOOKING ghế"
        }
        binding.tvTotalPrice.text = "${moneyFormatter.format(totalAmount)} đ"
    }

    private fun startHoldCountdownTimer() {
        countDownTimer?.cancel()
        val holdMinutes = MembershipRepository.getHoldDurationMinutes()
        val tierHoldMillis = holdMinutes * 60 * 1000L
        val effectiveMillis = if (!isExchangeMode && departureDate.isNotBlank()) {
            when (val payStatus = BookingTimeHelper.checkPaymentAvailability(departureDate, departureTime)) {
                is PaymentAvailability.Available -> minOf(tierHoldMillis, payStatus.millisUntilPaymentCutoff)
                else -> 0L
            }
        } else {
            tierHoldMillis
        }

        if (effectiveMillis <= 0L) return

        countDownTimer = object : CountDownTimer(effectiveMillis, 1000L) {
            override fun onTick(millisUntilFinished: Long) {}
            override fun onFinish() {
                selectedSeatCodes.clear()
                holdingSeatCodes.clear()
                Toast.makeText(
                    this@SeatSelectionActivity,
                    "Đã quá thời gian giữ chỗ. Vui lòng chọn lại ghế!",
                    Toast.LENGTH_LONG
                ).show()
                finish()
            }
        }.start()
    }

    private fun setupPassengerInfoForm() {
        val user = sessionManager.getUser()
        if (user != null) {
            binding.etPassengerName.setText(user.name)
            binding.etPassengerPhone.setText(user.phone.orEmpty())
            binding.etPassengerEmail.setText(user.email ?: "")
        }

        binding.btnQuickAutofill.setOnClickListener {
            val currentUser = sessionManager.getUser()
            if (currentUser != null) {
                binding.etPassengerName.setText(currentUser.name)
                binding.etPassengerPhone.setText(currentUser.phone.orEmpty())
                binding.etPassengerEmail.setText(currentUser.email ?: "")
                Toast.makeText(this, "Đã tự động điền thông tin tài khoản!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupBottomBar() {
        binding.btnPriceBreakdown.setOnClickListener {
            if (isExchangeMode) return@setOnClickListener

            val seatCount = selectedSeatCodes.size
            val total = seatCount * tripPrice
            val seatListStr = if (selectedSeatCodes.isEmpty()) "Chưa chọn" else selectedSeatCodes.sorted().joinToString(", ")

            AppPopupDialog.show(
                context = this,
                title = "Chi Tiết Giá Vé",
                rows = listOf(
                    PopupRow("Số lượng chỗ", "$seatCount chỗ", PopupBadgeStyle.BLUE),
                    PopupRow("Mã ghế đã chọn", seatListStr),
                    PopupRow("Đơn giá", "${moneyFormatter.format(tripPrice)} đ/ghế"),
                    PopupRow("Bảo hiểm hành khách", "Miễn phí", PopupBadgeStyle.GREEN),
                    PopupRow("Khăn lạnh, nước uống", "Miễn phí", PopupBadgeStyle.GREEN),
                    PopupRow("Tổng tiền tạm tính", "${moneyFormatter.format(total)} đ", PopupBadgeStyle.RED)
                )
            )
        }

        binding.btnProceedBooking.setOnClickListener {
            if (isExchangeMode) {
                handleConfirmSeatExchange()
                return@setOnClickListener
            }

            val availability = BookingTimeHelper.checkBookingAvailability(departureDate, departureTime)
            if (availability !is BookingAvailability.Available) {
                val msg = if (availability is BookingAvailability.AlreadyDeparted) {
                    "Chuyến xe lúc $departureTime ($departureDate) đã xuất bến. Vui lòng quay lại và chọn ca xe khác!"
                } else {
                    "Chuyến xe lúc $departureTime ($departureDate) sắp xuất bến trong vòng ${BookingTimeHelper.MIN_BOOKING_LEAD_MINUTES} phút tới. Hệ thống đã ngưng nhận đặt vé cho ca xe này!"
                }
                AppPopupDialog.show(
                    context = this,
                    title = "Đã Đóng Đặt Vé",
                    message = msg,
                    primaryButtonText = "Chọn ca khác",
                    onPrimaryClick = { finish() },
                    onCloseClick = { finish() },
                    cancelable = false
                )
                return@setOnClickListener
            }

            when (currentStep) {
                1 -> {
                    if (selectedSeatCodes.isEmpty()) {
                        Toast.makeText(this, "Vui lòng chọn ít nhất 1 ghế trên sơ đồ!", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    updateStepUI(2)
                }
                2 -> {
                    if (pickupAdapter?.getSelectedStop() == null) {
                        Toast.makeText(this, "Vui lòng chọn 1 điểm đón trên tuyến!", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    updateStepUI(3)
                }
                3 -> {
                    if (dropoffAdapter?.getSelectedStop() == null) {
                        Toast.makeText(this, "Vui lòng chọn 1 điểm trả trên tuyến!", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    updateStepUI(4)
                }
                4 -> holdSeatsAndProceedToConfirmation()
            }
        }
    }

    private fun holdSeatsAndProceedToConfirmation() {
        val name = binding.etPassengerName.text.toString().trim()
        val phone = binding.etPassengerPhone.text.toString().trim()
        val email = binding.etPassengerEmail.text.toString().trim()
        val note = binding.etPassengerNote.text.toString().trim()

        if (name.isEmpty() || phone.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập đầy đủ họ tên và SĐT hành khách!", Toast.LENGTH_SHORT).show()
            return
        }

        val pickupStopObj = pickupAdapter?.getSelectedStop()
        val dropoffStopObj = dropoffAdapter?.getSelectedStop()
        val sortedSeats = selectedSeatCodes.sorted()

        binding.btnProceedBooking.isEnabled = false
        binding.btnProceedBooking.text = "Đang giữ ghế..."

        lifecycleScope.launch {
            try {
                val holdResp = RetrofitClient.getInstance(this@SeatSelectionActivity)
                    .holdSeats(tripId, HoldSeatsRequest(sortedSeats))

                binding.btnProceedBooking.isEnabled = true
                binding.btnProceedBooking.text = "Xác nhận & Thanh toán"

                if (holdResp.isSuccessful && holdResp.body()?.success == true) {
                    val holdMinutes = holdResp.body()?.data?.hold_minutes
                        ?: MembershipRepository.getHoldDurationMinutes()
                    val pickupFull = "${pickupStopObj?.time ?: departureTime} • ${pickupStopObj?.name.orEmpty()}"
                    val dropoffFull = "${dropoffStopObj?.time ?: ""} • ${dropoffStopObj?.name.orEmpty()}"
                    val totalAmount = tripPrice * sortedSeats.size

                    val intent = Intent(this@SeatSelectionActivity, BookingConfirmationActivity::class.java).apply {
                        putExtra("TRIP_ID", tripId)
                        putStringArrayListExtra("SEAT_CODES", ArrayList(sortedSeats))
                        putExtra("TOTAL_AMOUNT", totalAmount)
                        putExtra("ROUTE_NAME", routeName)
                        putExtra("PICKUP_STOP_ID", pickupStopObj?.id ?: -1)
                        putExtra("DROPOFF_STOP_ID", dropoffStopObj?.id ?: -1)
                        putExtra("PICKUP_STOP", pickupFull)
                        putExtra("DROPOFF_STOP", dropoffFull)
                        putExtra("PICKUP_ADDRESS", pickupStopObj?.address.orEmpty())
                        putExtra("DROPOFF_ADDRESS", dropoffStopObj?.address.orEmpty())
                        putExtra("PASSENGER_NAME", name)
                        putExtra("PASSENGER_PHONE", phone)
                        putExtra("PASSENGER_EMAIL", email)
                        putExtra("PASSENGER_NOTE", note)
                        putExtra("BUS_TYPE", busType)
                        putExtra("DEPARTURE_TIME", departureTime)
                        putExtra("DEPARTURE_DATE", departureDate)
                        putExtra("HOLD_MINUTES", holdMinutes)
                    }
                    startActivity(intent)
                } else {
                    val errMsg = RetrofitClient.extractErrorMessage(
                        holdResp,
                        "Ghế đã có người khác giữ hoặc đặt. Vui lòng chọn ghế khác!"
                    )
                    Toast.makeText(this@SeatSelectionActivity, errMsg, Toast.LENGTH_LONG).show()
                    selectedSeatCodes.clear()
                    updateStepUI(1)
                    updateTotalPriceDisplay()
                    loadSeatsAndStopsFromApi()
                }
            } catch (e: Exception) {
                binding.btnProceedBooking.isEnabled = true
                binding.btnProceedBooking.text = "Xác nhận & Thanh toán"
                Toast.makeText(
                    this@SeatSelectionActivity,
                    "Lỗi kết nối máy chủ khi giữ ghế: ${e.localizedMessage}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun handleConfirmSeatExchange() {
        val requiredCount = oldSeatCodes.size.coerceAtLeast(1)
        val newSeatList = selectedSeatCodes.sorted()
        if (newSeatList.size < requiredCount) {
            Toast.makeText(this, "Vui lòng chọn đủ $requiredCount ghế mới trên sơ đồ!", Toast.LENGTH_SHORT).show()
            return
        }

        val unchangedSeats = newSeatList.filter { newCode ->
            oldSeatCodes.any { it.equals(newCode, ignoreCase = true) }
        }
        if (unchangedSeats.isNotEmpty()) {
            Toast.makeText(
                this,
                "Ghế ${unchangedSeats.joinToString(", ")} trùng với ghế cũ. Vui lòng chọn ghế trống khác!",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (exchangeTicketId != -1) {
            val ticket = TicketRepository.getUpcomingTicketById(exchangeTicketId)
            if (ticket != null) {
                val eligibility = TicketRepository.checkSeatsExchangeEligibility(ticket, oldSeatCodes)
                if (eligibility is SeatExchangeEligibility.Blocked) {
                    AppPopupDialog.show(
                        context = this,
                        title = eligibility.title,
                        message = eligibility.reason,
                        onCloseClick = { finish() },
                        cancelable = false
                    )
                    return
                }
            }
        }

        if (exchangeBookingCode.isBlank()) {
            Toast.makeText(this, "Không tìm thấy mã đơn đặt vé để đổi ghế!", Toast.LENGTH_SHORT).show()
            return
        }

        binding.btnProceedBooking.isEnabled = false
        binding.btnProceedBooking.text = "Đang đổi ghế..."

        lifecycleScope.launch {
            val result = TicketRepository.exchangeSeatsApi(
                context = this@SeatSelectionActivity,
                bookingCode = exchangeBookingCode,
                oldSeatCodes = oldSeatCodes,
                newSeatCodes = newSeatList
            )

            binding.btnProceedBooking.isEnabled = true
            binding.btnProceedBooking.text = "Xác nhận đổi ghế"

            result.onSuccess {
                NotificationRepository.refreshFromApi(this@SeatSelectionActivity)
                val oldSeatsText = oldSeatCodes.joinToString(", ")
                val newSeatsText = newSeatList.joinToString(", ")
                val rows = listOf(
                    PopupRow("Mã vé", exchangeTicketCode.ifBlank { exchangeBookingCode }, PopupBadgeStyle.BLUE),
                    PopupRow("Tuyến xe", routeName),
                    PopupRow("Ghế cũ (đã trả trống)", oldSeatsText),
                    PopupRow("Ghế mới", newSeatsText, PopupBadgeStyle.GREEN),
                    PopupRow("Phí đổi ghế", "Miễn phí (1/1)", PopupBadgeStyle.GREEN)
                )
                AppPopupDialog.show(
                    context = this@SeatSelectionActivity,
                    title = "Đổi Ghế Thành Công",
                    rows = rows,
                    message = "Điểm đón, điểm trả, thông tin hành khách và mã QR vé đã được cập nhật tự động.",
                    primaryButtonText = "Về Vé của tôi",
                    onPrimaryClick = { finish() },
                    onCloseClick = { finish() },
                    cancelable = false
                )
            }.onFailure { err ->
                Toast.makeText(
                    this@SeatSelectionActivity,
                    err.message ?: "Đổi ghế thất bại",
                    Toast.LENGTH_LONG
                ).show()
                loadSeatsAndStopsFromApi()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        countDownTimer?.cancel()
    }
}
