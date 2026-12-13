package com.example.busapp.ui.driver

import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.busapp.R
import com.example.busapp.data.repository.SessionManager
import com.example.busapp.databinding.ActivityStaffTripHistoryBinding
import com.example.busapp.ui.common.CompletedStaffTrip
import com.example.busapp.ui.common.StaffReviewRepository
import com.example.busapp.ui.common.StaffRoleType
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

class StaffTripHistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStaffTripHistoryBinding
    private lateinit var roleType: StaffRoleType

    private val dayFullNames = listOf(
        "Thứ Hai",
        "Thứ Ba",
        "Thứ Tư",
        "Thứ Năm",
        "Thứ Sáu",
        "Thứ Bảy",
        "Chủ Nhật"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStaffTripHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnHistoryBack.setOnClickListener { finish() }

        roleType = resolveRoleType()
        setupCalendar()
    }

    private fun resolveRoleType(): StaffRoleType {
        val extra = intent.getStringExtra(EXTRA_ROLE_TYPE)
        if (extra == ROLE_ASSISTANT) return StaffRoleType.ASSISTANT
        if (extra == ROLE_DRIVER) return StaffRoleType.DRIVER

        val sessionRole = SessionManager(this).getUser()?.role
        return if (sessionRole == "PHU_XE" || sessionRole == "ASSISTANT") {
            StaffRoleType.ASSISTANT
        } else {
            StaffRoleType.DRIVER
        }
    }

    private fun setupCalendar() {
        binding.scheduleCalendarView.onDateSelectedListener = { selectedCal ->
            onDateSelected(selectedCal)
        }
        binding.scheduleCalendarView.onSearchDateClickListener = {
            showDateSearchPicker()
        }
        onDateSelected(binding.scheduleCalendarView.getSelectedDate())
    }

    private fun showDateSearchPicker() {
        val current = binding.scheduleCalendarView.getSelectedDate()
        val dialog = DatePickerDialog(
            this,
            { _, year, month, dayOfMonth ->
                val picked = Calendar.getInstance().apply {
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month)
                    set(Calendar.DAY_OF_MONTH, dayOfMonth)
                }
                binding.scheduleCalendarView.setSelectedDate(picked, notifyListener = true)
            },
            current.get(Calendar.YEAR),
            current.get(Calendar.MONTH),
            current.get(Calendar.DAY_OF_MONTH)
        )
        dialog.datePicker.maxDate = System.currentTimeMillis()
        dialog.show()
    }

    private fun onDateSelected(cal: Calendar) {
        val dayIndex = DriverScheduleRepository.getTodayWeekIndex(cal)
        val dayName = dayFullNames[dayIndex]
        val dateStr = String.format(
            Locale.getDefault(),
            "%02d/%02d/%d",
            cal.get(Calendar.DAY_OF_MONTH),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.YEAR)
        )
        renderCompletedTrips(dayName, dateStr, StaffReviewRepository.getCompletedTripsForDate(cal))

        lifecycleScope.launch {
            val result = StaffReviewRepository.fetchCompletedTripsForDate(this@StaffTripHistoryActivity, cal)
            result.onSuccess { trips ->
                renderCompletedTrips(dayName, dateStr, trips)
            }
        }
    }

    private fun renderCompletedTrips(
        dayName: String,
        dateStr: String,
        trips: List<CompletedStaffTrip>
    ) {
        binding.llHistoryTripsContainer.removeAllViews()

        if (trips.isEmpty()) {
            binding.tvHistorySelectedDayHeader.text =
                "$dayName, $dateStr: Không có chuyến xe đã hoàn thành"

            val emptyCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_rounded_card)
                setPadding(48, 64, 48, 64)
            }

            val tvEmptyTitle = TextView(this).apply {
                text = "Không có chuyến xe đã hoàn thành"
                setTextColor(ContextCompat.getColor(this@StaffTripHistoryActivity, R.color.text_primary))
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
            }

            val tvEmptySub = TextView(this).apply {
                text = "Ngày này chưa có chuyến xe hoàn thành được ghi nhận."
                setTextColor(ContextCompat.getColor(this@StaffTripHistoryActivity, R.color.text_secondary))
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(0, 12, 0, 0)
            }

            emptyCard.addView(tvEmptyTitle)
            emptyCard.addView(tvEmptySub)
            binding.llHistoryTripsContainer.addView(emptyCard)
            return
        }

        binding.tvHistorySelectedDayHeader.text =
            "$dayName, $dateStr (${trips.size} chuyến xe)"

        val density = resources.displayMetrics.density
        val padH = (16 * density).toInt()
        val padV = (14 * density).toInt()
        val marginBottomPx = (12 * density).toInt()

        trips.forEach { trip ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_rounded_card)
                setPadding(padH, padV, padH, padV)
                elevation = 2 * density
                isClickable = false
                isFocusable = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = marginBottomPx
                }
            }

            val headerRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val tvTime = TextView(this).apply {
                text = trip.timeRange
                setTextColor(ContextCompat.getColor(this@StaffTripHistoryActivity, R.color.primary_red))
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_rounded_card)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FFEBEE"))
                setPadding(
                    (10 * density).toInt(),
                    (4 * density).toInt(),
                    (10 * density).toInt(),
                    (4 * density).toInt()
                )
            }

            val tvRoute = TextView(this).apply {
                text = trip.route
                setTextColor(ContextCompat.getColor(this@StaffTripHistoryActivity, R.color.text_primary))
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (10 * density).toInt()
                }
            }

            headerRow.addView(tvTime)
            headerRow.addView(tvRoute)

            val detailLine = if (roleType == StaffRoleType.ASSISTANT) {
                "${trip.passengerSummary} • Đánh giá: ${trip.assistantRating}"
            } else {
                trip.passengerSummary
            }

            val infoRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_rounded_card)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F8F9FA"))
                setPadding(
                    (12 * density).toInt(),
                    (10 * density).toInt(),
                    (12 * density).toInt(),
                    (10 * density).toInt()
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (10 * density).toInt()
                }
            }

            val tvInfo = TextView(this).apply {
                text = detailLine
                setTextColor(ContextCompat.getColor(this@StaffTripHistoryActivity, R.color.text_secondary))
                textSize = 13f
            }

            infoRow.addView(tvInfo)

            card.addView(headerRow)
            card.addView(infoRow)

            binding.llHistoryTripsContainer.addView(card)
        }
    }

    companion object {
        const val EXTRA_ROLE_TYPE = "EXTRA_ROLE_TYPE"
        const val ROLE_DRIVER = "DRIVER"
        const val ROLE_ASSISTANT = "ASSISTANT"

        fun createIntent(context: Context, roleType: StaffRoleType): Intent {
            return Intent(context, StaffTripHistoryActivity::class.java).apply {
                putExtra(
                    EXTRA_ROLE_TYPE,
                    if (roleType == StaffRoleType.ASSISTANT) ROLE_ASSISTANT else ROLE_DRIVER
                )
            }
        }
    }
}
