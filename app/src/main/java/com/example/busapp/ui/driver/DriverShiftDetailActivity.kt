package com.example.busapp.ui.driver

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.transition.TransitionManager
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.example.busapp.R
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.data.repository.SessionManager
import com.example.busapp.databinding.ActivityDriverShiftDetailBinding
import com.example.busapp.ui.booking.BookingTimeHelper
import com.example.busapp.ui.common.AppPopupDialog
import com.example.busapp.ui.common.PopupBadgeStyle
import com.example.busapp.ui.common.PopupRow
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DriverShiftDetailActivity : AppCompatActivity() {

    private sealed class PassengerSortMode {
        object Default : PassengerSortMode()
        data class FilterPickupStop(val stopName: String) : PassengerSortMode()
        data class FilterDropoffStop(val stopName: String) : PassengerSortMode()
    }

    private enum class PassengerBoardStatus(
        val apiCode: String,
        val label: String,
        val textColorHex: String,
        val bgColorHex: String,
        val strokeColorHex: String,
        val description: String
    ) {
        CHUA_SOAT(
            apiCode = "CHUA_SOAT",
            label = "Chưa soát",
            textColorHex = "#B45309",
            bgColorHex = "#FEF3C7",
            strokeColorHex = "#FCD34D",
            description = "Mặc định khi khách chưa được quét mã QR"
        ),
        DA_SOAT(
            apiCode = "DA_SOAT",
            label = "Đã soát",
            textColorHex = "#15803D",
            bgColorHex = "#DCFCE7",
            strokeColorHex = "#86EFAC",
            description = "Khách đã quét mã vé điện tử / đã lên xe"
        ),
        DA_DEN(
            apiCode = "DA_DEN",
            label = "Đã đến",
            textColorHex = "#1D4ED8",
            bgColorHex = "#DBEAFE",
            strokeColorHex = "#93C5FD",
            description = "Khách đã xuống xe tại điểm trả"
        )
    }

    private lateinit var binding: ActivityDriverShiftDetailBinding
    private var shift: DriverShift? = null
    private var passengerBySeat: Map<String, DriverPassenger> = emptyMap()
    private var currentDayDisplay: String = ""
    private var isSubmittingTripAction = false
    private var passengerSortMode: PassengerSortMode = PassengerSortMode.Default
    private var passengerSearchQuery: String = ""
    private var tripPickupStops: List<String> = emptyList()
    private var tripDropoffStops: List<String> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDriverShiftDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnDetailBack.setOnClickListener { finish() }
        binding.btnTripAction.setOnClickListener { onTripActionClicked() }
        binding.btnSortPassengers.setOnClickListener { showPassengerSortSheet() }
        setupPassengerSearch()

        val shiftId = intent.getStringExtra("SHIFT_ID").orEmpty()
        currentDayDisplay = intent.getStringExtra("DAY_DISPLAY").orEmpty()

        setupTabs()
        switchTab(0)

        val found = DriverScheduleRepository.getShiftById(shiftId)
            ?: DriverScheduleRepository.getNearestUpcomingShift()?.shift
        if (found != null) {
            bindShift(found)
        } else {
            lifecycleScope.launch {
                DriverScheduleRepository.refreshFromApi(this@DriverShiftDetailActivity)
                val loaded = DriverScheduleRepository.getShiftById(shiftId)
                    ?: DriverScheduleRepository.getNearestUpcomingShift()?.shift
                if (loaded != null) {
                    bindShift(loaded)
                } else {
                    Toast.makeText(
                        this@DriverShiftDetailActivity,
                        "Không tìm thấy dữ liệu phiên xe!",
                        Toast.LENGTH_SHORT
                    ).show()
                    finish()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val targetId = shift?.id ?: intent.getStringExtra("SHIFT_ID").orEmpty()
        if (targetId.isEmpty()) return

        DriverScheduleRepository.getShiftById(targetId)?.let { bindShift(it) }
        lifecycleScope.launch {
            DriverScheduleRepository.refreshFromApi(this@DriverShiftDetailActivity)
            DriverScheduleRepository.getShiftById(targetId)?.let { bindShift(it) }
        }
    }

    private fun bindShift(target: DriverShift) {
        shift = target
        passengerBySeat = buildMap {
            target.passengers.forEach { passenger ->
                passenger.seatCodes.forEach { seatCode ->
                    put(seatCode.trim().uppercase(Locale.getDefault()), passenger)
                }
            }
        }
        binding.tvDetailRoute.text = target.route
        tripPickupStops = target.pickupStops
        tripDropoffStops = target.dropoffStops
        if (tripPickupStops.isEmpty() && tripDropoffStops.isEmpty()) {
            loadStopsFallback(target)
        }
        updateTripActionButton()
        renderSeatMap()
        renderPassengerList()
    }

    private fun loadStopsFallback(target: DriverShift) {
        val tripId = target.tripId.takeIf { it > 0 } ?: target.id.toIntOrNull() ?: return
        lifecycleScope.launch {
            try {
                val resp = RetrofitClient.getInstance(this@DriverShiftDetailActivity).getTripById(tripId)
                val stops = resp.body()?.data?.stops.orEmpty().sortedBy { it.stop_order }
                if (stops.isNotEmpty()) {
                    tripPickupStops = stops.filter { it.pickup_allowed }.map { it.stop_name }
                    tripDropoffStops = stops.filter { it.dropoff_allowed }.map { it.stop_name }
                    if (passengerSortMode != PassengerSortMode.Default) {
                        renderPassengerList()
                    }
                }
            } catch (_: Exception) {
                // Giữ nguyên danh sách điểm đón/trả từ hành khách nếu mất mạng
            }
        }
    }

    private fun isDriverRole(): Boolean {
        val role = SessionManager(this).getUser()?.role
        return role == "TAI_XE" || role == "DRIVER"
    }

    private fun isAssistantRole(): Boolean {
        val role = SessionManager(this).getUser()?.role?.uppercase(Locale.getDefault())
        return role == "PHU_XE" || role == "ASSISTANT"
    }

    private fun resolvePassengerStatus(shiftId: String, passenger: DriverPassenger): PassengerBoardStatus {
        if (passenger.isDroppedOff || !passenger.droppedOffAt.isNullOrBlank()) {
            return PassengerBoardStatus.DA_DEN
        }
        val seatsInspected = shiftId.isNotEmpty() &&
            passenger.seatCodes.isNotEmpty() &&
            passenger.seatCodes.all { DriverScheduleRepository.isSeatInspected(shiftId, it) }
        if (passenger.isPickedUp || !passenger.pickedUpAt.isNullOrBlank() || seatsInspected) {
            return PassengerBoardStatus.DA_SOAT
        }
        return PassengerBoardStatus.CHUA_SOAT
    }

    private fun updateTripActionButton() {
        val current = shift ?: run {
            binding.btnTripAction.visibility = View.GONE
            return
        }

        // Phụ xe chỉ theo dõi phiên xe đang chạy, không thể bắt đầu/kết thúc chuyến
        if (!isDriverRole()) {
            binding.btnTripAction.visibility = View.GONE
            return
        }

        when (current.status) {
            "DANG_CHAY" -> {
                binding.btnTripAction.visibility = View.VISIBLE
                binding.btnTripAction.text = "Kết thúc"
                binding.btnTripAction.setBackgroundResource(R.drawable.bg_btn_end_trip)
                binding.btnTripAction.setTextColor(ContextCompat.getColor(this, R.color.primary_red))
                binding.btnTripAction.isEnabled = !isSubmittingTripAction
                binding.btnTripAction.alpha = if (isSubmittingTripAction) 0.6f else 1f
            }
            "HOAN_THANH", "HUY" -> {
                binding.btnTripAction.visibility = View.GONE
            }
            else -> {
                binding.btnTripAction.visibility = View.VISIBLE
                binding.btnTripAction.text = "Bắt đầu"
                binding.btnTripAction.setBackgroundResource(R.drawable.bg_btn_start_trip)
                binding.btnTripAction.setTextColor(ContextCompat.getColor(this, R.color.white))
                binding.btnTripAction.isEnabled = !isSubmittingTripAction
                binding.btnTripAction.alpha = if (isSubmittingTripAction) 0.6f else 1f
            }
        }
    }

    private fun onTripActionClicked() {
        if (!isDriverRole()) return
        val current = shift ?: return
        if (isSubmittingTripAction) return
        val tripId = current.tripId.takeIf { it > 0 } ?: current.id.toIntOrNull() ?: return

        if (current.status == "DANG_CHAY") {
            val arrivalTimeText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            AppPopupDialog.show(
                context = this,
                title = "Kết thúc chuyến xe",
                rows = listOf(
                    PopupRow(label = "Tuyến xe", value = current.route),
                    PopupRow(label = "Giờ cập bến", value = arrivalTimeText),
                    PopupRow(
                        label = "Hành khách",
                        value = "${current.bookedCount}/${current.totalSeats} ghế (${current.passengers.size} khách)",
                        badge = PopupBadgeStyle.BLUE
                    )
                ),
                primaryButtonText = "Kết thúc chuyến",
                secondaryButtonText = "Hủy",
                onPrimaryClick = { executeCompleteTrip(tripId) }
            )
        } else {
            val runningShift = DriverScheduleRepository.getRunningShifts()
                .firstOrNull { it.tripId != tripId && it.id != current.id }
            if (runningShift != null) {
                val runningTime = buildString {
                    append(runningShift.timeText)
                    val parts = runningShift.dateIso.split("-")
                    if (parts.size == 3) {
                        append(" • ${parts[2]}/${parts[1]}/${parts[0]}")
                    }
                }
                AppPopupDialog.show(
                    context = this,
                    title = "Không thể bắt đầu chuyến mới",
                    rows = listOf(
                        PopupRow(label = "Chuyến đang chạy", value = runningShift.route, badge = PopupBadgeStyle.GREEN),
                        PopupRow(label = "Giờ xuất bến", value = runningTime)
                    ),
                    primaryButtonText = "Mở chuyến đang chạy",
                    secondaryButtonText = "Đóng",
                    onPrimaryClick = {
                        val intent = Intent(this, DriverShiftDetailActivity::class.java).apply {
                            putExtra("SHIFT_ID", runningShift.id)
                            putExtra("DAY_DISPLAY", runningTime)
                        }
                        startActivity(intent)
                        finish()
                    }
                )
                return
            }

            AppPopupDialog.show(
                context = this,
                title = "Bắt đầu chuyến xe",
                rows = listOf(
                    PopupRow(label = "Tuyến xe", value = current.route),
                    PopupRow(label = "Giờ xuất bến", value = current.timeText, badge = PopupBadgeStyle.GREEN),
                    PopupRow(
                        label = "Hành khách",
                        value = "${current.bookedCount}/${current.totalSeats} ghế (${current.passengers.size} khách)"
                    )
                ),
                primaryButtonText = "Bắt đầu ngay",
                secondaryButtonText = "Hủy",
                onPrimaryClick = { executeStartTrip(tripId) }
            )
        }
    }

    private fun executeStartTrip(tripId: Int) {
        isSubmittingTripAction = true
        updateTripActionButton()

        lifecycleScope.launch {
            val result = DriverScheduleRepository.startTrip(this@DriverShiftDetailActivity, tripId)
            isSubmittingTripAction = false
            result.onSuccess { updated ->
                shift = updated ?: shift?.copy(status = "DANG_CHAY")
                updateTripActionButton()
                Toast.makeText(
                    this@DriverShiftDetailActivity,
                    "Đã bắt đầu chuyến xe!",
                    Toast.LENGTH_SHORT
                ).show()
            }.onFailure { err ->
                updateTripActionButton()
                AppPopupDialog.show(
                    context = this@DriverShiftDetailActivity,
                    title = "Không thể bắt đầu chuyến mới",
                    message = err.message ?: "Không thể bắt đầu chuyến xe. Vui lòng kết thúc chuyến hiện tại trước.",
                    primaryButtonText = "Đã hiểu"
                )
                // Đồng bộ lại danh sách chuyến đang chạy từ server
                DriverScheduleRepository.refreshFromApi(
                    this@DriverShiftDetailActivity,
                    dateIso = shift?.dateIso?.takeIf { it.isNotBlank() }
                )
            }
        }
    }

    private fun executeCompleteTrip(tripId: Int) {
        isSubmittingTripAction = true
        updateTripActionButton()

        lifecycleScope.launch {
            val result = DriverScheduleRepository.completeTrip(this@DriverShiftDetailActivity, tripId)
            isSubmittingTripAction = false
            result.onSuccess {
                Toast.makeText(
                    this@DriverShiftDetailActivity,
                    "Đã kết thúc chuyến xe thành công!",
                    Toast.LENGTH_SHORT
                ).show()
                finish()
            }.onFailure { err ->
                updateTripActionButton()
                Toast.makeText(
                    this@DriverShiftDetailActivity,
                    err.message ?: "Không thể kết thúc chuyến xe",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun setupTabs() {
        binding.tabSeatStatus.setOnClickListener { switchTab(0) }
        binding.tabPassengerList.setOnClickListener { switchTab(1) }
    }

    private fun switchTab(tabIndex: Int) {
        val activeColor = ContextCompat.getColor(this, R.color.primary_red)
        val inactiveColor = ContextCompat.getColor(this, R.color.text_secondary)

        if (tabIndex == 0) {
            binding.tvTabSeatStatus.setTextColor(activeColor)
            binding.tvTabSeatStatus.setTypeface(null, android.graphics.Typeface.BOLD)
            binding.indicatorSeatStatus.setBackgroundColor(activeColor)

            binding.tvTabPassengerList.setTextColor(inactiveColor)
            binding.tvTabPassengerList.setTypeface(null, android.graphics.Typeface.NORMAL)
            binding.indicatorPassengerList.setBackgroundColor(Color.TRANSPARENT)

            binding.layoutSeatStatus.visibility = View.VISIBLE
            binding.layoutPassengerList.visibility = View.GONE
            hideKeyboard()
        } else {
            binding.tvTabSeatStatus.setTextColor(inactiveColor)
            binding.tvTabSeatStatus.setTypeface(null, android.graphics.Typeface.NORMAL)
            binding.indicatorSeatStatus.setBackgroundColor(Color.TRANSPARENT)

            binding.tvTabPassengerList.setTextColor(activeColor)
            binding.tvTabPassengerList.setTypeface(null, android.graphics.Typeface.BOLD)
            binding.indicatorPassengerList.setBackgroundColor(activeColor)

            binding.layoutSeatStatus.visibility = View.GONE
            binding.layoutPassengerList.visibility = View.VISIBLE
        }
    }

    private fun setupPassengerSearch() {
        binding.etSearchPassenger.doAfterTextChanged { editable ->
            val query = editable?.toString().orEmpty()
            passengerSearchQuery = query
            binding.btnClearPassengerSearch.visibility =
                if (query.isNotEmpty()) View.VISIBLE else View.GONE
            renderPassengerList()
        }
        binding.etSearchPassenger.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard()
                true
            } else {
                false
            }
        }
        binding.btnClearPassengerSearch.setOnClickListener {
            binding.etSearchPassenger.setText("")
            binding.etSearchPassenger.requestFocus()
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        currentFocus?.windowToken?.let { token ->
            imm?.hideSoftInputFromWindow(token, 0)
        }
    }

    private fun normalizeSearchText(text: String): String {
        val normalized = Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
        return normalized
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace('đ', 'd')
            .replace('Đ', 'd')
            .lowercase(Locale.getDefault())
    }

    private fun matchesPassengerSearch(passenger: DriverPassenger, rawQuery: String): Boolean {
        val trimmedQuery = rawQuery.trim()
        if (trimmedQuery.isEmpty()) return true

        val normalizedQuery = normalizeSearchText(trimmedQuery)
        val normalizedName = normalizeSearchText(passenger.name)
        if (normalizedName.contains(normalizedQuery)) return true

        val rawPhone = passenger.phone.trim().lowercase(Locale.getDefault())
        if (rawPhone.contains(trimmedQuery.lowercase(Locale.getDefault()))) return true

        val queryDigits = trimmedQuery.filter { it.isDigit() }
        if (queryDigits.isNotEmpty()) {
            val phoneDigits = passenger.phone.filter { it.isDigit() }
            if (phoneDigits.contains(queryDigits)) return true
        }

        return false
    }

    private fun getEffectiveHoldingSeats(current: DriverShift): Set<String> {
        return if (BookingTimeHelper.shouldAutoReleaseHoldingSeatsForShift(
                hour = current.hour,
                minute = current.minute,
                dayDisplay = currentDayDisplay
            )
        ) {
            emptySet()
        } else {
            current.holdingSeatCodes.toSet()
        }
    }

    private fun renderSeatMap() {
        val current = shift ?: return
        val effectiveHoldingSeats = getEffectiveHoldingSeats(current)
        val inspectedSet = DriverScheduleRepository.getInspectedSeats(current.id)
        val bookedSeatSet = buildSet {
            current.bookedSeatCodes.forEach { add(it.trim().uppercase(Locale.getDefault())) }
            passengerBySeat.keys.forEach { add(it) }
        }
        val inspectedCount = bookedSeatSet.count { it in inspectedSet }
        val uninspectedBookedCount = (current.bookedCount - inspectedCount).coerceAtLeast(0)
        val effectiveAvailable = (current.totalSeats - current.bookedCount - effectiveHoldingSeats.size).coerceAtLeast(0)

        binding.tvLegendInspected.text = "Đã soát ($inspectedCount)"
        binding.tvLegendBooked.text = "Chưa soát ($uninspectedBookedCount)"
        binding.tvLegendHolding.text = "Đang giữ (${effectiveHoldingSeats.size})"
        binding.tvLegendAvailable.text = "Ghế trống ($effectiveAvailable)"

        val leftCount = current.totalSeats / 2
        val rightCount = current.totalSeats - leftCount
        renderSideGrid(binding.gridDriverLeftSeats, "A", leftCount, effectiveHoldingSeats, current.id)
        renderSideGrid(binding.gridDriverRightSeats, "B", rightCount, effectiveHoldingSeats, current.id)
    }

    private fun renderSideGrid(
        grid: GridLayout,
        prefix: String,
        count: Int,
        holdingSet: Set<String>,
        shiftId: String
    ) {
        grid.removeAllViews()
        val density = resources.displayMetrics.density
        val seatMargin = (6 * density).toInt()
        val seatPadding = (8 * density).toInt()

        val bookedSeatSet = (shift?.bookedSeatCodes.orEmpty()).map { it.uppercase(Locale.getDefault()) }.toSet()

        for (i in 1..count) {
            val seatCode = String.format(Locale.getDefault(), "%s%02d", prefix, i)
            val passenger = passengerBySeat[seatCode]
            val isBookedWithoutPassenger = passenger == null && bookedSeatSet.contains(seatCode)
            val isHolding = holdingSet.contains(seatCode)

            val tvSeat = TextView(this).apply {
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, seatPadding, 0, seatPadding)

                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = (48 * density).toInt()
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(seatMargin, seatMargin, seatMargin, seatMargin)
                }

                val isInspected = DriverScheduleRepository.isSeatInspected(shiftId, seatCode)
                when {
                    passenger != null && isInspected -> {
                        setBackgroundColor(Color.parseColor("#16A34A"))
                        setTextColor(Color.WHITE)
                        text = "$seatCode ✓"
                        setTypeface(null, android.graphics.Typeface.BOLD)
                        setOnClickListener { showPassengerSeatPopup(passenger, seatCode) }
                    }
                    passenger != null -> {
                        setBackgroundColor(Color.parseColor("#E2E8F0"))
                        setTextColor(Color.parseColor("#64748B"))
                        text = "$seatCode ✕"
                        setTypeface(null, android.graphics.Typeface.BOLD)
                        setOnClickListener { showPassengerSeatPopup(passenger, seatCode) }
                    }
                    isBookedWithoutPassenger && isInspected -> {
                        setBackgroundColor(Color.parseColor("#16A34A"))
                        setTextColor(Color.WHITE)
                        text = "$seatCode ✓"
                        setTypeface(null, android.graphics.Typeface.BOLD)
                        setOnClickListener {
                            Toast.makeText(
                                this@DriverShiftDetailActivity,
                                "Ghế $seatCode đã soát vé thành công",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    isBookedWithoutPassenger -> {
                        setBackgroundColor(Color.parseColor("#E2E8F0"))
                        setTextColor(Color.parseColor("#64748B"))
                        text = "$seatCode ✕"
                        setTypeface(null, android.graphics.Typeface.BOLD)
                        setOnClickListener {
                            Toast.makeText(
                                this@DriverShiftDetailActivity,
                                "Ghế $seatCode đã được đặt (chưa soát vé)",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    isHolding -> {
                        setBackgroundColor(Color.parseColor("#FEF3C7"))
                        setTextColor(Color.parseColor("#D97706"))
                        text = seatCode
                        setTypeface(null, android.graphics.Typeface.BOLD)
                        setOnClickListener {
                            Toast.makeText(
                                this@DriverShiftDetailActivity,
                                "Ghế $seatCode đang được khách giữ chỗ",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    else -> {
                        setBackgroundResource(R.drawable.bg_coupon_tag)
                        setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.text_primary))
                        text = seatCode
                        setOnClickListener {
                            Toast.makeText(
                                this@DriverShiftDetailActivity,
                                "Ghế $seatCode hiện đang trống",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }
            grid.addView(tvSeat)
        }

        // Nếu số ghế lẻ (vd: 15 ghế mỗi bên trên xe VIP 30 chỗ), thêm ô trống giữ cân đối 2 cột
        if (count % 2 != 0) {
            val spacer = View(this).apply {
                visibility = View.INVISIBLE
                isClickable = false
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = (48 * density).toInt()
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(seatMargin, seatMargin, seatMargin, seatMargin)
                }
            }
            grid.addView(spacer)
        }
    }

    private fun showPassengerSeatPopup(passenger: DriverPassenger, clickedSeatCode: String) {
        val currentShiftId = shift?.id.orEmpty()
        val boardStatus = resolvePassengerStatus(currentShiftId, passenger)
        val noteText = if (passenger.note.isNotBlank() && passenger.note != "Không có ghi chú") {
            passenger.note
        } else {
            "Không có ghi chú"
        }
        val statusBadgeStyle = when (boardStatus) {
            PassengerBoardStatus.CHUA_SOAT -> PopupBadgeStyle.AMBER
            PassengerBoardStatus.DA_SOAT -> PopupBadgeStyle.GREEN
            PassengerBoardStatus.DA_DEN -> PopupBadgeStyle.BLUE
        }

        val rows = buildList {
            add(
                PopupRow(
                    label = "Trạng thái",
                    value = boardStatus.label,
                    badge = statusBadgeStyle
                )
            )
            add(PopupRow(label = "Hành khách", value = passenger.name))
            add(PopupRow(label = "Số điện thoại", value = passenger.phone))
            if (passenger.seatCodes.size > 1) {
                add(
                    PopupRow(
                        label = "Tất cả ghế đã đặt",
                        value = "${passenger.seatCodes.size} ghế (${passenger.seatCodes.joinToString(", ")})",
                        badge = PopupBadgeStyle.BLUE
                    )
                )
            }
            add(PopupRow(label = "Điểm đón", value = passenger.pickupPoint))
            add(PopupRow(label = "Điểm trả", value = passenger.dropoffPoint))
            add(PopupRow(label = "Ghi chú", value = noteText))
        }

        val canEdit = isAssistantRole() && passenger.bookingId > 0
        if (canEdit) {
            AppPopupDialog.show(
                context = this,
                title = "Chi tiết ghế $clickedSeatCode",
                rows = rows,
                primaryButtonText = "Đổi trạng thái",
                primaryButtonColor = Color.parseColor("#1D4ED8"),
                onPrimaryClick = { showPassengerStatusSheet(passenger, boardStatus) },
                secondaryButtonText = "Gọi khách",
                onSecondaryClick = { dialPhone(passenger.phone) }
            )
        } else {
            AppPopupDialog.show(
                context = this,
                title = "Chi tiết ghế $clickedSeatCode",
                rows = rows,
                primaryButtonText = "Gọi khách",
                onPrimaryClick = { dialPhone(passenger.phone) }
            )
        }
    }

    private fun getEffectivePickupStops(current: DriverShift): List<String> {
        if (tripPickupStops.isNotEmpty()) return tripPickupStops
        return current.passengers
            .sortedBy { it.pickupOrder }
            .map { it.pickupPoint }
            .filter { it.isNotBlank() }
            .distinct()
    }

    private fun getEffectiveDropoffStops(current: DriverShift): List<String> {
        if (tripDropoffStops.isNotEmpty()) return tripDropoffStops
        return current.passengers
            .sortedBy { it.dropoffOrder }
            .map { it.dropoffPoint }
            .filter { it.isNotBlank() }
            .distinct()
    }

    private fun updateSortButtonUi() {
        val (label, isActive) = when (val mode = passengerSortMode) {
            is PassengerSortMode.Default -> "⇅ Sắp xếp" to false
            is PassengerSortMode.FilterPickupStop -> "Đón: ${mode.stopName}" to true
            is PassengerSortMode.FilterDropoffStop -> "Trả: ${mode.stopName}" to true
        }
        binding.btnSortPassengers.text = label
        if (isActive) {
            binding.btnSortPassengers.setBackgroundResource(R.drawable.bg_sort_pill_active)
            binding.btnSortPassengers.setTextColor(ContextCompat.getColor(this, R.color.primary_red))
        } else {
            binding.btnSortPassengers.setBackgroundResource(R.drawable.bg_sort_pill)
            binding.btnSortPassengers.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        }
    }

    private fun showPassengerSortSheet() {
        val current = shift ?: return
        val pickupStops = getEffectivePickupStops(current)
        val dropoffStops = getEffectiveDropoffStops(current)
        val density = resources.displayMetrics.density

        val dialog = BottomSheetDialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(
                (16 * density).toInt(),
                (14 * density).toInt(),
                (16 * density).toInt(),
                (20 * density).toInt()
            )
        }

        // Thanh kéo nhỏ trên đầu
        val handle = View(this).apply {
            setBackgroundColor(Color.parseColor("#CBD5E1"))
            layoutParams = LinearLayout.LayoutParams((40 * density).toInt(), (4 * density).toInt()).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = (14 * density).toInt()
            }
        }
        root.addView(handle)

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (14 * density).toInt()
            }
        }
        val tvTitle = TextView(this).apply {
            text = "Sắp xếp danh sách khách hàng"
            setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.text_primary))
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerRow.addView(tvTitle)

        if (passengerSortMode !is PassengerSortMode.Default) {
            val tvReset = TextView(this).apply {
                text = "Đặt lại"
                setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.primary_red))
                textSize = 13.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
                setOnClickListener {
                    passengerSortMode = PassengerSortMode.Default
                    renderPassengerList()
                    dialog.dismiss()
                }
            }
            headerRow.addView(tvReset)
        }

        val tvClose = TextView(this).apply {
            text = "Đóng"
            setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.text_secondary))
            textSize = 13.5f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding((10 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt())
            setOnClickListener { dialog.dismiss() }
        }
        headerRow.addView(tvClose)
        root.addView(headerRow)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        var pickupExpanded = passengerSortMode is PassengerSortMode.FilterPickupStop
        var dropoffExpanded = passengerSortMode is PassengerSortMode.FilterDropoffStop

        fun createStopRow(
            label: String,
            countText: String,
            selected: Boolean,
            onClick: () -> Unit
        ): LinearLayout {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(if (selected) R.drawable.bg_sort_pill_active else R.drawable.bg_rounded_card)
                setPadding(
                    (14 * density).toInt(),
                    (11 * density).toInt(),
                    (14 * density).toInt(),
                    (11 * density).toInt()
                )
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (8 * density).toInt()
                }
                setOnClickListener {
                    onClick()
                    dialog.dismiss()
                }
            }

            val tvLabel = TextView(this).apply {
                text = label
                setTextColor(
                    ContextCompat.getColor(
                        this@DriverShiftDetailActivity,
                        if (selected) R.color.primary_red else R.color.text_primary
                    )
                )
                textSize = 14f
                setTypeface(null, if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (8 * density).toInt()
                }
            }
            row.addView(tvLabel)

            val tvCount = TextView(this).apply {
                text = countText
                setTextColor(
                    ContextCompat.getColor(
                        this@DriverShiftDetailActivity,
                        if (selected) R.color.primary_red else R.color.text_secondary
                    )
                )
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            row.addView(tvCount)

            if (selected) {
                val tvCheck = TextView(this).apply {
                    text = "✓"
                    setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.primary_red))
                    textSize = 15f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setPadding((8 * density).toInt(), 0, 0, 0)
                }
                row.addView(tvCheck)
            }

            return row
        }

        fun buildDropdownSection(
            title: String,
            subtitle: String,
            isActive: Boolean,
            initialExpanded: Boolean,
            stops: List<String>,
            emptyText: String,
            isPickup: Boolean
        ): Triple<LinearLayout, LinearLayout, ImageView> {
            val headerBtn = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(if (isActive) R.drawable.bg_sort_pill_active else R.drawable.bg_rounded_card)
                setPadding(
                    (16 * density).toInt(),
                    (14 * density).toInt(),
                    (14 * density).toInt(),
                    (14 * density).toInt()
                )
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (8 * density).toInt()
                }
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (8 * density).toInt()
                }
            }

            val tvBtnTitle = TextView(this).apply {
                text = title
                setTextColor(
                    ContextCompat.getColor(
                        this@DriverShiftDetailActivity,
                        if (isActive) R.color.primary_red else R.color.text_primary
                    )
                )
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            val tvBtnSub = TextView(this).apply {
                text = subtitle
                setTextColor(
                    ContextCompat.getColor(
                        this@DriverShiftDetailActivity,
                        if (isActive) R.color.primary_red else R.color.text_secondary
                    )
                )
                textSize = 12.5f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (2 * density).toInt()
                }
            }

            textCol.addView(tvBtnTitle)
            textCol.addView(tvBtnSub)
            headerBtn.addView(textCol)

            val ivChevron = ImageView(this).apply {
                setImageResource(R.drawable.ic_arrow_right)
                setColorFilter(
                    if (isActive) ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.primary_red)
                    else Color.parseColor("#64748B")
                )
                rotation = if (initialExpanded) 270f else 90f
                layoutParams = LinearLayout.LayoutParams((22 * density).toInt(), (22 * density).toInt())
            }
            headerBtn.addView(ivChevron)

            val listContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                visibility = if (initialExpanded) View.VISIBLE else View.GONE
                setPadding((12 * density).toInt(), (2 * density).toInt(), (2 * density).toInt(), (6 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            if (stops.isEmpty()) {
                val tvEmpty = TextView(this).apply {
                    text = emptyText
                    setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.text_secondary))
                    textSize = 13f
                    setPadding((8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (10 * density).toInt())
                }
                listContainer.addView(tvEmpty)
            } else {
                stops.forEachIndexed { index, stopName ->
                    val count = if (isPickup) {
                        current.passengers.count { it.pickupPoint.equals(stopName, ignoreCase = true) }
                    } else {
                        current.passengers.count { it.dropoffPoint.equals(stopName, ignoreCase = true) }
                    }
                    val targetMode = if (isPickup) {
                        PassengerSortMode.FilterPickupStop(stopName)
                    } else {
                        PassengerSortMode.FilterDropoffStop(stopName)
                    }
                    val isSelected = passengerSortMode == targetMode

                    listContainer.addView(
                        createStopRow(
                            label = "${index + 1}. $stopName",
                            countText = "$count khách",
                            selected = isSelected
                        ) {
                            passengerSortMode = if (isSelected) PassengerSortMode.Default else targetMode
                            renderPassengerList()
                        }
                    )
                }
            }

            content.addView(headerBtn)
            content.addView(listContainer)
            return Triple(headerBtn, listContainer, ivChevron)
        }

        val activePickupName = (passengerSortMode as? PassengerSortMode.FilterPickupStop)?.stopName
        val activeDropoffName = (passengerSortMode as? PassengerSortMode.FilterDropoffStop)?.stopName

        val (pickupBtn, pickupContainer, pickupChevron) = buildDropdownSection(
            title = "Điểm đón",
            subtitle = activePickupName?.let { "Đang chọn: $it" } ?: "${pickupStops.size} điểm đón của chuyến xe",
            isActive = activePickupName != null,
            initialExpanded = pickupExpanded,
            stops = pickupStops,
            emptyText = "Chuyến xe này chưa cấu hình điểm đón.",
            isPickup = true
        )

        val (dropoffBtn, dropoffContainer, dropoffChevron) = buildDropdownSection(
            title = "Điểm trả",
            subtitle = activeDropoffName?.let { "Đang chọn: $it" } ?: "${dropoffStops.size} điểm trả của chuyến xe",
            isActive = activeDropoffName != null,
            initialExpanded = dropoffExpanded,
            stops = dropoffStops,
            emptyText = "Chuyến xe này chưa cấu hình điểm trả.",
            isPickup = false
        )

        fun applyAccordionState() {
            TransitionManager.beginDelayedTransition(content)
            pickupContainer.visibility = if (pickupExpanded) View.VISIBLE else View.GONE
            dropoffContainer.visibility = if (dropoffExpanded) View.VISIBLE else View.GONE
            pickupChevron.animate().rotation(if (pickupExpanded) 270f else 90f).setDuration(200).start()
            dropoffChevron.animate().rotation(if (dropoffExpanded) 270f else 90f).setDuration(200).start()
        }

        pickupBtn.setOnClickListener {
            pickupExpanded = !pickupExpanded
            if (pickupExpanded) dropoffExpanded = false
            applyAccordionState()
        }

        dropoffBtn.setOnClickListener {
            dropoffExpanded = !dropoffExpanded
            if (dropoffExpanded) pickupExpanded = false
            applyAccordionState()
        }

        scroll.addView(content)
        root.addView(scroll)
        dialog.setContentView(root)
        dialog.show()
    }

    private fun renderPassengerList() {
        val current = shift ?: return
        binding.tvPassengersSectionTitle.text = "DANH SÁCH KHÁCH HÀNG"
        updateSortButtonUi()
        binding.llPassengersContainer.removeAllViews()

        val density = resources.displayMetrics.density

        if (current.passengers.isEmpty()) {
            val emptyView = TextView(this).apply {
                text = "Chưa có hành khách đặt vé cho phiên xe này."
                setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.text_secondary))
                textSize = 13.5f
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_rounded_card)
                setPadding((20 * density).toInt(), (32 * density).toInt(), (20 * density).toInt(), (32 * density).toInt())
            }
            binding.llPassengersContainer.addView(emptyView)
            return
        }

        val filteredByStop = when (val mode = passengerSortMode) {
            is PassengerSortMode.Default -> current.passengers
            is PassengerSortMode.FilterPickupStop -> current.passengers.filter {
                it.pickupPoint.equals(mode.stopName, ignoreCase = true)
            }
            is PassengerSortMode.FilterDropoffStop -> current.passengers.filter {
                it.dropoffPoint.equals(mode.stopName, ignoreCase = true)
            }
        }

        val displayList = filteredByStop.filter { matchesPassengerSearch(it, passengerSearchQuery) }

        if (displayList.isEmpty()) {
            val hasSearch = passengerSearchQuery.trim().isNotEmpty()
            val hasStopFilter = passengerSortMode != PassengerSortMode.Default
            val emptyBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_rounded_card)
                setPadding((20 * density).toInt(), (28 * density).toInt(), (20 * density).toInt(), (24 * density).toInt())
            }
            val tvEmpty = TextView(this).apply {
                text = when {
                    hasSearch && hasStopFilter ->
                        "Không tìm thấy khách hàng \"${passengerSearchQuery.trim()}\" tại điểm đã chọn."
                    hasSearch ->
                        "Không tìm thấy khách hàng phù hợp với \"${passengerSearchQuery.trim()}\"."
                    else ->
                        "Không có hành khách nào tại điểm đã chọn."
                }
                setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.text_secondary))
                textSize = 13.5f
                gravity = Gravity.CENTER
            }
            val btnReset = TextView(this).apply {
                text = when {
                    hasSearch && hasStopFilter -> "Xóa tìm kiếm & bộ lọc"
                    hasSearch -> "Xóa từ khóa tìm kiếm"
                    else -> "Xem tất cả hành khách"
                }
                setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.primary_red))
                textSize = 13.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (4 * density).toInt())
                setOnClickListener {
                    passengerSortMode = PassengerSortMode.Default
                    if (hasSearch) {
                        passengerSearchQuery = ""
                        binding.etSearchPassenger.setText("")
                    } else {
                        renderPassengerList()
                    }
                }
            }
            emptyBox.addView(tvEmpty)
            emptyBox.addView(btnReset)
            binding.llPassengersContainer.addView(emptyBox)
            return
        }

        val canEditStatus = isAssistantRole()

        displayList.forEach { p ->
            val boardStatus = resolvePassengerStatus(current.id, p)

            val pCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_rounded_card)
                setPadding((16 * density).toInt(), (13 * density).toInt(), (14 * density).toInt(), (13 * density).toInt())
                elevation = 2 * density
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (10 * density).toInt()
                }
                setOnClickListener { showPassengerDetailPopup(p) }
            }

            val mainRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val tvName = TextView(this).apply {
                text = p.name
                setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.text_primary))
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (10 * density).toInt()
                }
            }

            val tvPhone = TextView(this).apply {
                text = p.phone
                setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.primary_red))
                textSize = 13.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            val tvArrow = TextView(this).apply {
                text = "›"
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 18f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding((10 * density).toInt(), 0, 0, 0)
            }

            mainRow.addView(tvName)
            mainRow.addView(tvPhone)
            mainRow.addView(tvArrow)
            pCard.addView(mainRow)

            // Hàng trạng thái: Ghế + Badge trạng thái (Chưa soát / Đã soát / Đã đến)
            val statusRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (8 * density).toInt()
                }
            }

            val tvSeatInfo = TextView(this).apply {
                text = if (p.seatCodes.isNotEmpty()) "Ghế: ${p.seatCode}" else "Chưa rõ ghế"
                setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.text_secondary))
                textSize = 12.5f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (8 * density).toInt()
                }
            }

            val pillDrawable = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(Color.parseColor(boardStatus.bgColorHex))
                setStroke((1 * density).toInt(), Color.parseColor(boardStatus.strokeColorHex))
            }

            val tvStatusBadge = TextView(this).apply {
                text = if (canEditStatus) "${boardStatus.label} ▾" else boardStatus.label
                setTextColor(Color.parseColor(boardStatus.textColorHex))
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                background = pillDrawable
                setPadding(
                    (11 * density).toInt(),
                    (5 * density).toInt(),
                    (11 * density).toInt(),
                    (5 * density).toInt()
                )
                if (canEditStatus) {
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        showPassengerStatusSheet(p, boardStatus)
                    }
                }
            }

            statusRow.addView(tvSeatInfo)
            statusRow.addView(tvStatusBadge)
            pCard.addView(statusRow)

            if (passengerSortMode != PassengerSortMode.Default) {
                val tvStops = TextView(this).apply {
                    text = "Đón: ${p.pickupPoint}  •  Trả: ${p.dropoffPoint}"
                    setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.text_secondary))
                    textSize = 12f
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = (6 * density).toInt()
                    }
                }
                pCard.addView(tvStops)
            }

            binding.llPassengersContainer.addView(pCard)
        }
    }

    private fun showPassengerStatusSheet(
        passenger: DriverPassenger,
        currentStatus: PassengerBoardStatus
    ) {
        val density = resources.displayMetrics.density
        val dialog = BottomSheetDialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding((18 * density).toInt(), (14 * density).toInt(), (18 * density).toInt(), (24 * density).toInt())
        }

        val handle = View(this).apply {
            setBackgroundColor(Color.parseColor("#CBD5E1"))
            layoutParams = LinearLayout.LayoutParams((42 * density).toInt(), (4 * density).toInt()).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = (14 * density).toInt()
            }
        }
        root.addView(handle)

        val tvTitle = TextView(this).apply {
            text = "Cập nhật trạng thái khách hàng"
            setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.text_primary))
            textSize = 16.5f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        val tvSub = TextView(this).apply {
            text = "${passenger.name} • ${passenger.phone} • Ghế ${passenger.seatCode}"
            setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.text_secondary))
            textSize = 12.5f
            setPadding(0, (4 * density).toInt(), 0, (14 * density).toInt())
        }
        root.addView(tvTitle)
        root.addView(tvSub)

        PassengerBoardStatus.entries.forEach { option ->
            val isSelected = option == currentStatus
            val rowBg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12 * density
                setColor(if (isSelected) Color.parseColor(option.bgColorHex) else Color.parseColor("#F8FAFC"))
                setStroke(
                    ((if (isSelected) 1.5f else 1f) * density).toInt(),
                    if (isSelected) Color.parseColor(option.strokeColorHex) else Color.parseColor("#E2E8F0")
                )
            }

            val optionRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rowBg
                isClickable = true
                isFocusable = true
                setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (10 * density).toInt()
                }
                setOnClickListener {
                    dialog.dismiss()
                    if (option != currentStatus) {
                        updatePassengerStatus(passenger, option)
                    }
                }
            }

            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(option.textColorHex))
                }
                layoutParams = LinearLayout.LayoutParams((10 * density).toInt(), (10 * density).toInt()).apply {
                    marginEnd = (12 * density).toInt()
                }
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val tvLabel = TextView(this).apply {
                text = option.label
                setTextColor(Color.parseColor(option.textColorHex))
                textSize = 14.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            val tvDesc = TextView(this).apply {
                text = option.description
                setTextColor(ContextCompat.getColor(this@DriverShiftDetailActivity, R.color.text_secondary))
                textSize = 12f
                setPadding(0, (2 * density).toInt(), 0, 0)
            }

            textCol.addView(tvLabel)
            textCol.addView(tvDesc)

            optionRow.addView(dot)
            optionRow.addView(textCol)

            if (isSelected) {
                val tvCheck = TextView(this).apply {
                    text = "✓"
                    setTextColor(Color.parseColor(option.textColorHex))
                    textSize = 16f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setPadding((8 * density).toInt(), 0, 0, 0)
                }
                optionRow.addView(tvCheck)
            }

            root.addView(optionRow)
        }

        dialog.setContentView(root)
        dialog.show()
    }

    private fun updatePassengerStatus(
        passenger: DriverPassenger,
        targetStatus: PassengerBoardStatus
    ) {
        val currentShiftId = shift?.id.orEmpty()
        if (passenger.bookingId <= 0) {
            Toast.makeText(this, "Không tìm thấy mã đơn của khách hàng.", Toast.LENGTH_SHORT).show()
            return
        }

        lifecycleScope.launch {
            try {
                val resp = RetrofitClient.getInstance(this@DriverShiftDetailActivity)
                    .updateBookingPassengerStatus(
                        bookingId = passenger.bookingId,
                        body = mapOf("status" to targetStatus.apiCode)
                    )
                if (resp.isSuccessful && resp.body()?.success == true) {
                    val nowText = SimpleDateFormat("HH:mm • dd/MM/yyyy", Locale.getDefault()).format(Date())
                    DriverScheduleRepository.updateLocalPassengerStatus(
                        shiftId = currentShiftId,
                        bookingId = passenger.bookingId,
                        seatCodes = passenger.seatCodes,
                        status = targetStatus.apiCode,
                        nowFormatted = nowText
                    )
                    DriverScheduleRepository.getShiftById(currentShiftId)?.let { bindShift(it) }
                    DriverScheduleRepository.refreshFromApi(this@DriverShiftDetailActivity)
                    DriverScheduleRepository.getShiftById(currentShiftId)?.let { bindShift(it) }
                    Toast.makeText(
                        this@DriverShiftDetailActivity,
                        "Đã chuyển trạng thái ${passenger.name} sang \"${targetStatus.label}\".",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    val errMsg = RetrofitClient.extractErrorMessage(
                        resp,
                        "Không thể cập nhật trạng thái khách hàng."
                    )
                    Toast.makeText(this@DriverShiftDetailActivity, errMsg, Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(
                    this@DriverShiftDetailActivity,
                    "Lỗi kết nối máy chủ: ${e.localizedMessage}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun showPassengerDetailPopup(passenger: DriverPassenger) {
        val currentShiftId = shift?.id.orEmpty()
        val boardStatus = resolvePassengerStatus(currentShiftId, passenger)
        val hasNote = passenger.note.isNotBlank() && passenger.note != "Không có ghi chú"
        val noteText = if (hasNote) passenger.note else "Không có ghi chú"
        val seatsValue = if (passenger.seatCodes.size > 1) {
            "${passenger.seatCodes.size} ghế (${passenger.seatCodes.joinToString(", ")})"
        } else {
            passenger.seatCodes.firstOrNull().orEmpty()
        }

        val statusBadgeStyle = when (boardStatus) {
            PassengerBoardStatus.CHUA_SOAT -> PopupBadgeStyle.AMBER
            PassengerBoardStatus.DA_SOAT -> PopupBadgeStyle.GREEN
            PassengerBoardStatus.DA_DEN -> PopupBadgeStyle.BLUE
        }

        val rows = listOf(
            PopupRow(
                label = "Trạng thái",
                value = boardStatus.label,
                badge = statusBadgeStyle
            ),
            PopupRow(label = "Số điện thoại", value = passenger.phone),
            PopupRow(label = "Ghế đã đặt", value = seatsValue, badge = PopupBadgeStyle.BLUE),
            PopupRow(label = "Điểm đón", value = passenger.pickupPoint),
            PopupRow(label = "Điểm trả", value = passenger.dropoffPoint),
            PopupRow(
                label = "Ghi chú",
                value = noteText,
                badge = if (hasNote) PopupBadgeStyle.AMBER else null
            )
        )

        val canEdit = isAssistantRole() && passenger.bookingId > 0
        if (canEdit) {
            AppPopupDialog.show(
                context = this,
                title = passenger.name,
                rows = rows,
                primaryButtonText = "Đổi trạng thái",
                primaryButtonColor = Color.parseColor("#1D4ED8"),
                onPrimaryClick = { showPassengerStatusSheet(passenger, boardStatus) },
                secondaryButtonText = "Gọi khách",
                onSecondaryClick = { dialPhone(passenger.phone) }
            )
        } else {
            AppPopupDialog.show(
                context = this,
                title = passenger.name,
                rows = rows,
                primaryButtonText = "Gọi khách",
                onPrimaryClick = { dialPhone(passenger.phone) }
            )
        }
    }

    private fun dialPhone(phoneNumber: String) {
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phoneNumber"))
        startActivity(dialIntent)
    }
}
