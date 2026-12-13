package com.example.busapp.ui.driver

import android.app.DatePickerDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.busapp.R
import com.example.busapp.data.repository.SessionManager
import com.example.busapp.databinding.ActivityDriverTripsBinding
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

class DriverTripsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDriverTripsBinding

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
        binding = ActivityDriverTripsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnDriverBack.setOnClickListener { finish() }
        setupCalendar()
    }

    override fun onResume() {
        super.onResume()
        onDateSelected(binding.scheduleCalendarView.getSelectedDate())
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
        DatePickerDialog(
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
        ).show()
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
        val isoDate = DriverScheduleRepository.formatIsoDate(cal)
        renderRunningTrips()
        renderUpcomingShifts(dayName, dateStr, DriverScheduleRepository.getShiftsForDate(cal))

        lifecycleScope.launch {
            DriverScheduleRepository.refreshFromApi(this@DriverTripsActivity, dateIso = isoDate)
            renderRunningTrips()
            renderUpcomingShifts(dayName, dateStr, DriverScheduleRepository.getShiftsForDate(cal))
        }
    }

    private fun renderRunningTrips() {
        val runningShifts = DriverScheduleRepository.getRunningShifts()
        binding.llRunningTripsContainer.removeAllViews()
        val density = resources.displayMetrics.density

        if (runningShifts.isEmpty()) {
            binding.llRunningTripsSection.visibility = View.GONE
            return
        }

        val role = SessionManager(this).getUser()?.role
        val isDriver = role == "TAI_XE" || role == "DRIVER"

        binding.llRunningTripsSection.visibility = View.VISIBLE
        binding.tvRunningTripsHeader.text = "Phiên xe đang chạy (${runningShifts.size})"
        val padH = (16 * density).toInt()
        val padV = (14 * density).toInt()
        val marginBottomPx = (10 * density).toInt()

        runningShifts.forEach { shift ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_running_trip_card)
                setPadding(padH, padV, padH, padV)
                elevation = 2 * density
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = marginBottomPx
                }
                isClickable = true
                isFocusable = true
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val tvLiveBadge = TextView(this).apply {
                text = "ĐANG CHẠY"
                setTextColor(Color.parseColor("#15803D"))
                textSize = 11.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_rounded_card)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#DCFCE7"))
                setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
            }

            val tvTime = TextView(this).apply {
                val dateLabel = DriverScheduleRepository.formatDisplayDateFromIso(shift.dateIso)
                text = "${shift.timeText} • $dateLabel"
                setTextColor(ContextCompat.getColor(this@DriverTripsActivity, R.color.text_secondary))
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (10 * density).toInt()
                }
            }

            topRow.addView(tvLiveBadge)
            topRow.addView(tvTime)

            val tvRoute = TextView(this).apply {
                text = shift.route
                setTextColor(ContextCompat.getColor(this@DriverTripsActivity, R.color.text_primary))
                textSize = 15.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (8 * density).toInt()
                }
            }

            val footerRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_rounded_card)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F0FDF4"))
                setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (10 * density).toInt()
                }
            }

            val tvPassengerCount = TextView(this).apply {
                text = "${shift.bookedCount}/${shift.totalSeats} ghế đã đặt • ${shift.passengers.size} khách"
                setTextColor(ContextCompat.getColor(this@DriverTripsActivity, R.color.text_primary))
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val tvActionHint = TextView(this).apply {
                text = if (isDriver) "Chi tiết / Kết thúc  ›" else "Xem chi tiết  ›"
                setTextColor(Color.parseColor("#15803D"))
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            footerRow.addView(tvPassengerCount)
            footerRow.addView(tvActionHint)

            card.addView(topRow)
            card.addView(tvRoute)
            card.addView(footerRow)

            card.setOnClickListener {
                val dateLabel = DriverScheduleRepository.formatDisplayDateFromIso(shift.dateIso)
                val intent = Intent(this, DriverShiftDetailActivity::class.java).apply {
                    putExtra("SHIFT_ID", shift.id)
                    putExtra("DAY_DISPLAY", dateLabel)
                }
                startActivity(intent)
            }

            binding.llRunningTripsContainer.addView(card)
        }
    }

    private fun renderUpcomingShifts(dayName: String, dateStr: String, shifts: List<DriverShift>) {
        binding.llAssignedTripsContainer.removeAllViews()

        if (shifts.isEmpty()) {
            binding.tvSelectedDayHeader.text = "$dayName, $dateStr: Không có phiên xe sắp tới"

            val emptyCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_rounded_card)
                setPadding(48, 64, 48, 64)
            }

            val tvEmptyTitle = TextView(this).apply {
                text = "Không có phiên xe sắp tới"
                setTextColor(ContextCompat.getColor(this@DriverTripsActivity, R.color.text_primary))
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
            }

            val tvEmptySub = TextView(this).apply {
                text = "Các phiên xe trong ngày này đã qua hoặc chưa có lịch mới."
                setTextColor(ContextCompat.getColor(this@DriverTripsActivity, R.color.text_secondary))
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(0, 12, 0, 0)
            }

            emptyCard.addView(tvEmptyTitle)
            emptyCard.addView(tvEmptySub)
            binding.llAssignedTripsContainer.addView(emptyCard)
            return
        }

        binding.tvSelectedDayHeader.text = "$dayName, $dateStr (${shifts.size} phiên xe)"

        val density = resources.displayMetrics.density
        val padH = (16 * density).toInt()
        val padV = (14 * density).toInt()
        val marginBottomPx = (12 * density).toInt()

        shifts.forEach { shift ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_rounded_card)
                setPadding(padH, padV, padH, padV)
                elevation = 2 * density
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = marginBottomPx
                }
                isClickable = true
                isFocusable = true
            }

            val headerRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val tvTime = TextView(this).apply {
                text = shift.timeText
                setTextColor(ContextCompat.getColor(this@DriverTripsActivity, R.color.primary_red))
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_rounded_card)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FFEBEE"))
                setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
            }

            val tvRoute = TextView(this).apply {
                text = shift.route
                setTextColor(ContextCompat.getColor(this@DriverTripsActivity, R.color.text_primary))
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (10 * density).toInt()
                }
            }

            headerRow.addView(tvTime)
            headerRow.addView(tvRoute)

            val footerRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_rounded_card)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F8F9FA"))
                setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (10 * density).toInt()
                }
            }

            val tvPassengerCount = TextView(this).apply {
                text = "${shift.bookedCount}/${shift.totalSeats} ghế đã đặt • ${shift.passengers.size} khách"
                setTextColor(ContextCompat.getColor(this@DriverTripsActivity, R.color.text_primary))
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val tvViewDetail = TextView(this).apply {
                text = "Xem chi tiết  ›"
                setTextColor(ContextCompat.getColor(this@DriverTripsActivity, R.color.primary_red))
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            footerRow.addView(tvPassengerCount)
            footerRow.addView(tvViewDetail)

            card.addView(headerRow)
            card.addView(footerRow)

            card.setOnClickListener {
                val intent = Intent(this, DriverShiftDetailActivity::class.java).apply {
                    putExtra("SHIFT_ID", shift.id)
                    putExtra("DAY_DISPLAY", "$dayName ($dateStr)")
                }
                startActivity(intent)
            }

            binding.llAssignedTripsContainer.addView(card)
        }
    }
}
