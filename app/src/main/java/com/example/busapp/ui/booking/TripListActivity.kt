package com.example.busapp.ui.booking

import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.busapp.R
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.data.model.Trip
import com.example.busapp.databinding.ActivityTripListBinding
import com.example.busapp.ui.common.AppPopupDialog
import com.example.busapp.ui.common.PopupBadgeStyle
import com.example.busapp.ui.common.PopupRow
import com.example.busapp.ui.home.RecentSearchRepository
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

class TripListActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTripListBinding
    private lateinit var tripAdapter: TripAdapter

    private var origin = "Nam Định"
    private var destination = "Hà Nội"
    private var departureDate = ""
    private var selectedClassFilter = "THUONG" // "THUONG" hoặc "VIP"

    private val allTrips = mutableListOf<Trip>()
    private val displayedTrips = mutableListOf<Trip>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTripListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        origin = intent.getStringExtra("ORIGIN") ?: "Nam Định"
        destination = intent.getStringExtra("DESTINATION") ?: "Hà Nội"
        departureDate = intent.getStringExtra("DEPARTURE_DATE") ?: formatTodayDisplay()
        val initialClass = intent.getStringExtra("BUS_CLASS") ?: "Thường"

        setupHeader()
        setupClassTabs()
        setupRecyclerView()

        if (initialClass.contains("VIP", ignoreCase = true) || initialClass.contains("30")) {
            binding.tabFilterAll.visibility = View.GONE
            binding.tabFilterSeater.visibility = View.GONE
            binding.tabFilterSleeper.visibility = View.VISIBLE
            selectClassTab(2)
        } else {
            binding.tabFilterAll.visibility = View.GONE
            binding.tabFilterSeater.visibility = View.VISIBLE
            binding.tabFilterSleeper.visibility = View.GONE
            selectClassTab(1)
        }
    }

    private fun formatTodayDisplay(): String {
        val cal = Calendar.getInstance()
        val dow = when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "T2"
            Calendar.TUESDAY -> "T3"
            Calendar.WEDNESDAY -> "T4"
            Calendar.THURSDAY -> "T5"
            Calendar.FRIDAY -> "T6"
            Calendar.SATURDAY -> "T7"
            else -> "CN"
        }
        return String.format(
            Locale.getDefault(),
            "%s, %02d/%02d/%d",
            dow,
            cal.get(Calendar.DAY_OF_MONTH),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.YEAR)
        )
    }

    private fun setupHeader() {
        binding.tvRouteTitle.text = "$origin → $destination"
        binding.tvDateSubtitle.text = departureDate

        binding.btnBack.setOnClickListener { finish() }
        binding.btnChangeSearch.setOnClickListener { showChangeDateDialog() }
        binding.layoutRouteInfo.setOnClickListener { showChangeDateDialog() }
    }

    private fun showChangeDateDialog() {
        val calendar = Calendar.getInstance()
        val datePicker = DatePickerDialog(
            this,
            { _, year, month, day ->
                val selectedCal = Calendar.getInstance().apply {
                    set(year, month, day)
                }
                val dayOfWeek = when (selectedCal.get(Calendar.DAY_OF_WEEK)) {
                    Calendar.MONDAY -> "T2"
                    Calendar.TUESDAY -> "T3"
                    Calendar.WEDNESDAY -> "T4"
                    Calendar.THURSDAY -> "T5"
                    Calendar.FRIDAY -> "T6"
                    Calendar.SATURDAY -> "T7"
                    Calendar.SUNDAY -> "CN"
                    else -> "T${selectedCal.get(Calendar.DAY_OF_WEEK)}"
                }
                departureDate = String.format(Locale.getDefault(), "%s, %02d/%02d/%d", dayOfWeek, day, month + 1, year)
                binding.tvDateSubtitle.text = departureDate
                loadTripsFromApi()
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        )
        datePicker.datePicker.minDate = System.currentTimeMillis() - 1000
        datePicker.show()
    }

    private fun setupClassTabs() {
        binding.tabFilterSeater.setOnClickListener { selectClassTab(1) }
        binding.tabFilterSleeper.setOnClickListener { selectClassTab(2) }
    }

    private fun selectClassTab(index: Int) {
        val activeColor = ContextCompat.getColor(this, R.color.primary_red)
        val inactiveColor = ContextCompat.getColor(this, R.color.text_secondary)

        binding.tvTabSeater.setTextColor(inactiveColor)
        binding.lineTabSeater.setBackgroundColor(Color.TRANSPARENT)
        binding.tvTabSleeper.setTextColor(inactiveColor)
        binding.lineTabSleeper.setBackgroundColor(Color.TRANSPARENT)

        when (index) {
            1 -> {
                selectedClassFilter = "THUONG"
                binding.tvTabSeater.setTextColor(activeColor)
                binding.lineTabSeater.setBackgroundColor(activeColor)
            }
            2 -> {
                selectedClassFilter = "VIP"
                binding.tvTabSleeper.setTextColor(activeColor)
                binding.lineTabSleeper.setBackgroundColor(activeColor)
            }
        }
        loadTripsFromApi()
    }

    private fun loadTripsFromApi() {
        val isoDate = RecentSearchRepository.parseDisplayDateToIso(departureDate)
        lifecycleScope.launch {
            try {
                val response = RetrofitClient.getInstance(this@TripListActivity).searchTrips(
                    origin = origin,
                    destination = destination,
                    date = isoDate,
                    busClass = selectedClassFilter
                )
                if (response.isSuccessful && response.body()?.success == true) {
                    allTrips.clear()
                    allTrips.addAll(response.body()?.data.orEmpty())
                    displayedTrips.clear()
                    displayedTrips.addAll(allTrips)
                    tripAdapter.notifyDataSetChanged()
                    updateEmptyState()
                } else {
                    allTrips.clear()
                    displayedTrips.clear()
                    tripAdapter.notifyDataSetChanged()
                    updateEmptyState()
                    val msg = RetrofitClient.extractErrorMessage(response, "Không tải được danh sách chuyến xe")
                    Toast.makeText(this@TripListActivity, msg, Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                allTrips.clear()
                displayedTrips.clear()
                tripAdapter.notifyDataSetChanged()
                updateEmptyState()
                Toast.makeText(
                    this@TripListActivity,
                    "Không thể kết nối máy chủ: ${e.localizedMessage}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun setupRecyclerView() {
        tripAdapter = TripAdapter(
            trips = displayedTrips,
            departureDateProvider = { departureDate }
        ) { trip ->
            when (val availability = BookingTimeHelper.checkBookingAvailability(departureDate, trip.departure_time)) {
                is BookingAvailability.AlreadyDeparted -> {
                    AppPopupDialog.show(
                        context = this,
                        title = "Chuyến Xe Đã Xuất Bến",
                        rows = listOf(
                            PopupRow("Tuyến xe", "$origin → $destination"),
                            PopupRow("Giờ xuất bến", "${trip.departure_time} ($departureDate)", PopupBadgeStyle.RED)
                        ),
                        message = "Vui lòng chọn ca xe khởi hành sau thời điểm hiện tại ít nhất ${BookingTimeHelper.MIN_BOOKING_LEAD_MINUTES} phút!",
                        primaryButtonText = "Đã hiểu"
                    )
                    return@TripAdapter
                }
                is BookingAvailability.WithinCutoff -> {
                    AppPopupDialog.show(
                        context = this,
                        title = "Đã Đóng Đặt Vé Online",
                        rows = listOf(
                            PopupRow("Tuyến xe", "$origin → $destination"),
                            PopupRow("Giờ xuất bến", "${trip.departure_time} ($departureDate)"),
                            PopupRow("Thời gian còn lại", "~${availability.remainingMinutes} phút", PopupBadgeStyle.AMBER)
                        ),
                        message = "Khách hàng không thể đặt vé trong vòng ${BookingTimeHelper.MIN_BOOKING_LEAD_MINUTES} phút trước khi xe bắt đầu xuất chuyến. Vui lòng chọn ca xe muộn hơn!",
                        primaryButtonText = "Chọn ca khác"
                    )
                    return@TripAdapter
                }
                is BookingAvailability.Available -> {
                    val intent = Intent(this, SeatSelectionActivity::class.java).apply {
                        putExtra("TRIP_ID", trip.id)
                        putExtra("TRIP_NAME", "$origin → $destination")
                        putExtra("PRICE", trip.price)
                        putExtra("DEPARTURE_TIME", trip.departure_time)
                        putExtra("DEPARTURE_DATE", departureDate)
                        putExtra("BUS_TYPE", trip.bus_type_detail.ifBlank { trip.model_name ?: "Thường" })
                        putExtra("SEAT_CAPACITY", trip.seat_capacity)
                    }
                    startActivity(intent)
                }
            }
        }
        binding.rvTrips.layoutManager = LinearLayoutManager(this)
        binding.rvTrips.adapter = tripAdapter
    }

    private fun updateEmptyState() {
        if (displayedTrips.isEmpty()) {
            binding.layoutEmptyState.visibility = View.VISIBLE
            binding.rvTrips.visibility = View.GONE
        } else {
            binding.layoutEmptyState.visibility = View.GONE
            binding.rvTrips.visibility = View.VISIBLE
        }
    }
}
