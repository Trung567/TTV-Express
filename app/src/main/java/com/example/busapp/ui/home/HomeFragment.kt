package com.example.busapp.ui.home

import android.app.DatePickerDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.busapp.MainActivity
import com.example.busapp.R
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.data.repository.SessionManager
import com.example.busapp.databinding.FragmentHomeBinding
import com.example.busapp.ui.booking.TripListActivity
import com.example.busapp.ui.common.StaffRoleType
import com.example.busapp.ui.driver.DriverScheduleRepository
import com.example.busapp.ui.driver.DriverShiftDetailActivity
import com.example.busapp.ui.driver.DriverStatsActivity
import com.example.busapp.ui.driver.DriverTripsActivity
import com.example.busapp.ui.driver.StaffTripHistoryActivity
import com.example.busapp.ui.membership.MembershipActivity
import com.example.busapp.ui.membership.MembershipRepository
import com.example.busapp.ui.membership.MembershipTier
import com.example.busapp.ui.staff.AssistantStatsActivity
import com.example.busapp.ui.staff.PickupScannerActivity
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private lateinit var sessionManager: SessionManager

    private var selectedBusClass = "Thường"
    private var departureDateString = ""
    private val departureCalendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        departureDateString = formatVietnameseDate(departureCalendar)
        binding.tvDepartureDate.text = departureDateString

        binding.btnUserGreeting.setOnClickListener {
            (activity as? MainActivity)?.selectTab(3)
        }

        setupCustomerSearchCard()
        renderRoleSpecificUI()
    }

    private fun setupCustomerSearchCard() {
        binding.tabClassSeater.setOnClickListener { selectBusClass(0) }
        binding.tabClassSleeper.setOnClickListener { selectBusClass(1) }

        binding.btnPickOrigin.setOnClickListener {
            showProvincePickerDialog("Chọn Nơi Xuất Phát") { province ->
                binding.tvOriginName.text = province
            }
        }

        binding.btnPickDestination.setOnClickListener {
            showProvincePickerDialog("Bạn Muốn Đi Đâu?") { province ->
                binding.tvDestinationName.text = province
            }
        }

        binding.btnSwapLocations.setOnClickListener {
            val currentOrigin = binding.tvOriginName.text.toString()
            val currentDest = binding.tvDestinationName.text.toString()

            binding.btnSwapLocations.animate().rotationBy(180f).setDuration(250).start()
            binding.tvOriginName.text = currentDest
            binding.tvDestinationName.text = currentOrigin
            Toast.makeText(requireContext(), "Đã đảo chiều chuyến đi!", Toast.LENGTH_SHORT).show()
        }

        binding.btnPickDate.setOnClickListener { showDepartureDatePicker() }

        binding.btnCustomerSearch.setOnClickListener {
            val origin = binding.tvOriginName.text.toString()
            val dest = binding.tvDestinationName.text.toString()
            openTripList(origin, dest)
        }

        binding.btnClearRecentSearches.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                RecentSearchRepository.clearAllAsync(requireContext())
                if (_binding != null) {
                    renderRecentSearches()
                    Toast.makeText(requireContext(), "Đã xóa lịch sử tìm kiếm gần đây", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.cardRoute1.setOnClickListener { openTripList("Nam Định", "Hà Nội") }
        binding.cardRoute2.setOnClickListener { openTripList("Hà Nội", "Hải Phòng") }
        binding.cardRoute3.setOnClickListener { openTripList("Hà Nội", "Thanh Hóa") }
    }

    private fun selectBusClass(index: Int) {
        val activeColor = ContextCompat.getColor(requireContext(), R.color.primary_red)
        val inactiveColor = ContextCompat.getColor(requireContext(), R.color.text_secondary)

        binding.ivClassSleeper.setColorFilter(inactiveColor)
        binding.tvClassSleeper.setTextColor(inactiveColor)
        binding.lineClassSleeper.setBackgroundColor(Color.TRANSPARENT)

        binding.ivClassSeater.setColorFilter(inactiveColor)
        binding.tvClassSeater.setTextColor(inactiveColor)
        binding.lineClassSeater.setBackgroundColor(Color.TRANSPARENT)

        when (index) {
            0 -> {
                selectedBusClass = "Thường"
                binding.ivClassSeater.setColorFilter(activeColor)
                binding.tvClassSeater.setTextColor(activeColor)
                binding.lineClassSeater.setBackgroundColor(activeColor)
            }
            1 -> {
                selectedBusClass = "VIP"
                binding.ivClassSleeper.setColorFilter(activeColor)
                binding.tvClassSleeper.setTextColor(activeColor)
                binding.lineClassSleeper.setBackgroundColor(activeColor)
            }
        }
    }

    private fun formatVietnameseDate(calendar: Calendar): String {
        val dayOfWeek = when (calendar.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "T2"
            Calendar.TUESDAY -> "T3"
            Calendar.WEDNESDAY -> "T4"
            Calendar.THURSDAY -> "T5"
            Calendar.FRIDAY -> "T6"
            Calendar.SATURDAY -> "T7"
            Calendar.SUNDAY -> "CN"
            else -> "T${calendar.get(Calendar.DAY_OF_WEEK)}"
        }
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val month = calendar.get(Calendar.MONTH) + 1
        val year = calendar.get(Calendar.YEAR)
        return String.format(Locale.getDefault(), "%s, %02d/%02d/%d", dayOfWeek, day, month, year)
    }

    private fun startOfDayMillis(calendar: Calendar): Long {
        return (calendar.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun showDepartureDatePicker() {
        val datePicker = DatePickerDialog(
            requireContext(),
            { _, selYear, selMonth, selDay ->
                departureCalendar.set(selYear, selMonth, selDay, 0, 0, 0)
                departureCalendar.set(Calendar.MILLISECOND, 0)
                departureDateString = formatVietnameseDate(departureCalendar)
                binding.tvDepartureDate.text = departureDateString
            },
            departureCalendar.get(Calendar.YEAR),
            departureCalendar.get(Calendar.MONTH),
            departureCalendar.get(Calendar.DAY_OF_MONTH)
        )
        datePicker.datePicker.minDate = startOfDayMillis(Calendar.getInstance())
        datePicker.show()
    }

    private fun openTripList(orig: String, dest: String) {
        val item = RecentSearchItem(
            origin = orig,
            destination = dest,
            departureDate = departureDateString,
            busClass = selectedBusClass
        )
        viewLifecycleOwner.lifecycleScope.launch {
            RecentSearchRepository.addSearchAsync(requireContext(), item)
            if (_binding != null) renderRecentSearches()
        }
        val intent = Intent(requireContext(), TripListActivity::class.java).apply {
            putExtra("ORIGIN", orig)
            putExtra("DESTINATION", dest)
            putExtra("DEPARTURE_DATE", departureDateString)
            putExtra("BUS_CLASS", selectedBusClass)
        }
        startActivity(intent)
    }

    private val mainLocations = mutableListOf(
        "Hà Nội",
        "Nam Định",
        "Hải Phòng",
        "Ninh Bình",
        "Thái Bình",
        "Quảng Ninh",
        "Thanh Hóa"
    )

    private fun showProvincePickerDialog(title: String, onSelect: (String) -> Unit) {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_select_province, null)
        val tvTitle = dialogView.findViewById<TextView>(R.id.tv_dialog_title)
        val btnClose = dialogView.findViewById<View>(R.id.btn_close_dialog)
        val etSearch = dialogView.findViewById<EditText>(R.id.et_search_province)
        val btnClear = dialogView.findViewById<ImageView>(R.id.btn_clear_search)
        val rvProvinces = dialogView.findViewById<RecyclerView>(R.id.rv_provinces)
        val tvListLabel = dialogView.findViewById<TextView>(R.id.tv_province_list_label)

        tvTitle.text = title
        tvListLabel?.text = "Danh sách ${mainLocations.size} địa điểm phục vụ"

        val dialog = android.app.Dialog(requireContext()).apply {
            requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            setContentView(dialogView)
            window?.setBackgroundDrawableResource(android.R.color.transparent)
            window?.setLayout(
                android.view.WindowManager.LayoutParams.MATCH_PARENT,
                android.view.WindowManager.LayoutParams.WRAP_CONTENT
            )
            window?.setDimAmount(0.55f)
        }

        btnClose.setOnClickListener { dialog.dismiss() }

        val adapter = ProvinceAdapter(mainLocations.toList()) { province ->
            onSelect(province)
            dialog.dismiss()
        }
        rvProvinces.layoutManager = LinearLayoutManager(requireContext())
        rvProvinces.adapter = adapter

        val chips = mapOf(
            R.id.chip_hanoi to "Hà Nội",
            R.id.chip_haiphong to "Hải Phòng",
            R.id.chip_thanhhoa to "Thanh Hóa",
            R.id.chip_namdinh to "Nam Định",
            R.id.chip_ninhbinh to "Ninh Bình",
            R.id.chip_thaibinh to "Thái Bình",
            R.id.chip_quangninh to "Quảng Ninh"
        )
        for ((chipId, provName) in chips) {
            dialogView.findViewById<TextView>(chipId)?.setOnClickListener {
                onSelect(provName)
                dialog.dismiss()
            }
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString() ?: ""
                btnClear.visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE
                adapter.filter(query)
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnClear.setOnClickListener { etSearch.setText("") }
        dialog.show()
    }

    private fun formatGreeting(fullName: String): String {
        val firstName = fullName.trim().split(Regex("\\s+")).lastOrNull().orEmpty()
        return if (firstName.isNotBlank()) "Chào $firstName" else "Chào bạn"
    }

    private fun setHeaderBottomPaddingDp(dp: Int) {
        val bottomPx = (dp * resources.displayMetrics.density).toInt()
        binding.llHomeHeader.setPadding(
            binding.llHomeHeader.paddingLeft,
            binding.llHomeHeader.paddingTop,
            binding.llHomeHeader.paddingRight,
            bottomPx
        )
    }

    private fun renderRoleSpecificUI() {
        val user = sessionManager.getUser() ?: return
        binding.tvUserName.text = formatGreeting(user.name)

        when (user.role) {
            "TAI_XE", "DRIVER" -> setupDriverUI()
            "PHU_XE", "ASSISTANT" -> setupAssistantUI()
            else -> setupCustomerUI()
        }
    }

    private fun syncDataFromApi() {
        val user = sessionManager.getUser() ?: return
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            when (user.role) {
                "TAI_XE", "DRIVER", "PHU_XE", "ASSISTANT" -> {
                    DriverScheduleRepository.refreshFromApi(ctx)
                }
                else -> {
                    MembershipRepository.refreshFromApi(ctx)
                    RecentSearchRepository.refreshFromApi(ctx)
                    try {
                        val routesResp = RetrofitClient.getInstance(ctx).getRoutes()
                        if (routesResp.isSuccessful && routesResp.body()?.success == true) {
                            val dynamicProvinces = routesResp.body()?.data.orEmpty()
                                .flatMap { listOfNotNull(it.origin_province, it.destination_province) }
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                                .distinct()
                            if (dynamicProvinces.isNotEmpty()) {
                                mainLocations.clear()
                                mainLocations.addAll(dynamicProvinces)
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }
            if (_binding != null) {
                renderRoleSpecificUI()
            }
        }
    }

    private fun setupCustomerUI() {
        setHeaderBottomPaddingDp(46)
        binding.containerCustomerView.visibility = View.VISIBLE
        binding.containerOperationalView.visibility = View.GONE

        val status = MembershipRepository.getCurrentStatus()
        val tier = status.tier
        val availableVouchers = MembershipRepository.getAvailableVouchersCount()

        binding.tvHomeMembershipTier.text = tier.displayName
        binding.tvHomeMembershipDesc.text = when {
            tier == MembershipTier.CHUA_XEP_HANG ->
                "Tích lũy chuyến đi để mở khóa ưu đãi thành viên"
            availableVouchers > 0 ->
                "Còn $availableVouchers mã ưu đãi tháng này"
            else ->
                "Đã sử dụng hết mã ưu đãi tháng này"
        }

        binding.cardCustomerMembership.setOnClickListener {
            startActivity(Intent(requireContext(), MembershipActivity::class.java))
        }

        renderRecentSearches()
    }

    private fun renderRecentSearches() {
        val recentList = RecentSearchRepository.getRecentSearches()
        if (recentList.isEmpty()) {
            binding.sectionRecentSearches.visibility = View.GONE
            return
        }

        binding.sectionRecentSearches.visibility = View.VISIBLE
        binding.llRecentSearchesContainer.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())

        recentList.forEachIndexed { idx, item ->
            val cardView = inflater.inflate(
                R.layout.item_recent_search,
                binding.llRecentSearchesContainer,
                false
            )
            if (idx == recentList.lastIndex) {
                (cardView.layoutParams as? ViewGroup.MarginLayoutParams)?.marginEnd = 0
            }

            cardView.findViewById<TextView>(R.id.tv_recent_bus_class).text = item.busClass
            cardView.findViewById<TextView>(R.id.tv_recent_route).text =
                "${item.origin} → ${item.destination}"
            cardView.findViewById<TextView>(R.id.tv_recent_date).text = item.departureDate

            cardView.setOnClickListener {
                binding.tvOriginName.text = item.origin
                binding.tvDestinationName.text = item.destination
                selectBusClass(if (item.busClass.equals("VIP", ignoreCase = true)) 1 else 0)
                val intent = Intent(requireContext(), TripListActivity::class.java).apply {
                    putExtra("ORIGIN", item.origin)
                    putExtra("DESTINATION", item.destination)
                    putExtra("DEPARTURE_DATE", item.departureDate)
                    putExtra("BUS_CLASS", item.busClass)
                }
                startActivity(intent)
            }

            binding.llRecentSearchesContainer.addView(cardView)
        }
    }

    private fun bindNearestShiftCard() {
        val nearest = DriverScheduleRepository.getNearestUpcomingShift(includeRunning = false)
        binding.llCardHeaderRow.visibility = View.GONE
        binding.tvSectionTitle.text = "Phiên xe sắp tới"

        if (nearest != null) {
            val nearestShift = nearest.shift
            binding.tvCardMainTitle.text = nearestShift.route
            binding.tvCardSubLeft.text = "Xuất bến: ${nearestShift.timeText} ${nearest.dayLabel}"
            binding.tvCardSubRight.text = "${nearestShift.bookedCount} ghế đã đặt • ${nearestShift.availableSeats} ghế trống"
            binding.pbCardProgress.max = nearestShift.totalSeats.coerceAtLeast(1)
            binding.pbCardProgress.progress = nearestShift.bookedCount
        } else {
            binding.tvCardMainTitle.text = "Chưa có phiên xe sắp tới"
            binding.tvCardSubLeft.text = "Đang đồng bộ lịch phân công từ hệ thống"
            binding.tvCardSubRight.text = "0 ghế đã đặt"
            binding.pbCardProgress.max = 40
            binding.pbCardProgress.progress = 0
        }

        binding.btnCardAction.text = "Xem lịch phân công"
        binding.btnCardAction.setOnClickListener { openDriverTrips() }
        binding.btnSeeAllTrips.setOnClickListener { openDriverTrips() }

        bindRunningShiftSection()
    }

    private fun bindRunningShiftSection() {
        val ctx = context ?: return
        val runningShifts = DriverScheduleRepository.getRunningShifts()
        binding.llHomeRunningContainer.removeAllViews()
        val density = resources.displayMetrics.density

        if (runningShifts.isEmpty()) {
            binding.llHomeRunningSection.visibility = View.GONE
            return
        }

        val role = sessionManager.getUser()?.role
        val isDriver = role == "TAI_XE" || role == "DRIVER"

        binding.llHomeRunningSection.visibility = View.VISIBLE
        binding.tvHomeRunningTitle.text = "Phiên xe đang chạy (${runningShifts.size})"
        val padH = (16 * density).toInt()
        val padV = (14 * density).toInt()

        runningShifts.forEachIndexed { idx, shift ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_running_trip_card)
                setPadding(padH, padV, padH, padV)
                elevation = 3 * density
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx < runningShifts.lastIndex) {
                        bottomMargin = (10 * density).toInt()
                    }
                }
            }

            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val tvLiveBadge = TextView(ctx).apply {
                text = "ĐANG CHẠY"
                setTextColor(Color.parseColor("#15803D"))
                textSize = 11.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_rounded_card)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#DCFCE7"))
                setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
            }

            val displayDate = DriverScheduleRepository.formatDisplayDateFromIso(shift.dateIso)
            val tvDateTime = TextView(ctx).apply {
                text = if (displayDate.isNotBlank()) "${shift.timeText} • $displayDate" else shift.timeText
                setTextColor(Color.parseColor("#166534"))
                textSize = 13f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (10 * density).toInt()
                }
            }

            topRow.addView(tvLiveBadge)
            topRow.addView(tvDateTime)

            val tvRoute = TextView(ctx).apply {
                text = shift.route
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (8 * density).toInt()
                }
            }

            val footer = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.parseColor("#DCFCE7"))
                setPadding((12 * density).toInt(), (9 * density).toInt(), (12 * density).toInt(), (9 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (10 * density).toInt()
                }
            }

            val tvSummary = TextView(ctx).apply {
                text = "${shift.bookedCount}/${shift.totalSeats} ghế đã đặt • ${shift.passengers.size} khách"
                setTextColor(Color.parseColor("#166534"))
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val tvDetailLink = TextView(ctx).apply {
                text = if (isDriver) "Chi tiết / Kết thúc  ›" else "Xem chi tiết  ›"
                setTextColor(Color.parseColor("#15803D"))
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            footer.addView(tvSummary)
            footer.addView(tvDetailLink)

            card.addView(topRow)
            card.addView(tvRoute)
            card.addView(footer)

            card.setOnClickListener {
                val intent = Intent(ctx, DriverShiftDetailActivity::class.java).apply {
                    putExtra("SHIFT_ID", shift.id)
                    putExtra("DAY_DISPLAY", if (displayDate.isNotBlank()) "${shift.timeText} • $displayDate" else shift.timeText)
                }
                startActivity(intent)
            }

            binding.llHomeRunningContainer.addView(card)
        }
    }

    private fun setupDriverUI() {
        setHeaderBottomPaddingDp(18)
        binding.containerCustomerView.visibility = View.GONE
        binding.containerOperationalView.visibility = View.VISIBLE

        bindNearestShiftCard()

        binding.tvFeaturesTitle.text = "Chức năng"
        binding.llOperationalActions.weightSum = 3f

        binding.btnAction1.visibility = View.VISIBLE
        binding.ivAction1.setImageResource(R.drawable.ic_calendar)
        binding.tvAction1.text = "Lịch\nphân công"
        binding.btnAction1.setOnClickListener { openDriverTrips() }

        binding.btnAction2.visibility = View.VISIBLE
        binding.ivAction2.setImageResource(R.drawable.ic_chart)
        binding.tvAction2.text = "Thống kê"
        binding.btnAction2.setOnClickListener { openDriverStats() }

        binding.btnAction3.visibility = View.VISIBLE
        binding.ivAction3.setImageResource(R.drawable.ic_time)
        binding.tvAction3.text = "Lịch sử\nchuyến xe"
        binding.btnAction3.setOnClickListener { openStaffTripHistory(StaffRoleType.DRIVER) }

        binding.btnAction4.visibility = View.GONE
    }

    private fun setupAssistantUI() {
        setHeaderBottomPaddingDp(18)
        binding.containerCustomerView.visibility = View.GONE
        binding.containerOperationalView.visibility = View.VISIBLE

        bindNearestShiftCard()

        binding.tvFeaturesTitle.text = "Chức năng"
        binding.llOperationalActions.weightSum = 4f

        binding.btnAction1.visibility = View.VISIBLE
        binding.ivAction1.setImageResource(R.drawable.ic_qr_scan)
        binding.tvAction1.text = "Quét mã QR\nsoát vé"
        binding.btnAction1.setOnClickListener { openAssistantQrScanner() }

        binding.btnAction2.visibility = View.VISIBLE
        binding.ivAction2.setImageResource(R.drawable.ic_calendar)
        binding.tvAction2.text = "Lịch\nphân công"
        binding.btnAction2.setOnClickListener { openDriverTrips() }

        binding.btnAction3.visibility = View.VISIBLE
        binding.ivAction3.setImageResource(R.drawable.ic_chart)
        binding.tvAction3.text = "Thống kê"
        binding.btnAction3.setOnClickListener { openAssistantStats() }

        binding.btnAction4.visibility = View.VISIBLE
        binding.ivAction4.setImageResource(R.drawable.ic_time)
        binding.tvAction4.text = "Lịch sử\nchuyến xe"
        binding.btnAction4.setOnClickListener { openStaffTripHistory(StaffRoleType.ASSISTANT) }
    }

    private fun openDriverTrips() {
        startActivity(Intent(requireContext(), DriverTripsActivity::class.java))
    }

    private fun openDriverStats() {
        startActivity(Intent(requireContext(), DriverStatsActivity::class.java))
    }

    private fun openAssistantQrScanner() {
        startActivity(Intent(requireContext(), PickupScannerActivity::class.java))
    }

    private fun openAssistantStats() {
        startActivity(Intent(requireContext(), AssistantStatsActivity::class.java))
    }

    private fun openStaffTripHistory(roleType: StaffRoleType) {
        startActivity(StaffTripHistoryActivity.createIntent(requireContext(), roleType))
    }

    override fun onResume() {
        super.onResume()
        renderRoleSpecificUI()
        syncDataFromApi()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
