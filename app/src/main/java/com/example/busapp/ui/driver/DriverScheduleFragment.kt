package com.example.busapp.ui.driver

import android.app.DatePickerDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.busapp.R
import com.example.busapp.data.repository.SessionManager
import com.example.busapp.databinding.ActivityDriverTripsBinding
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

class DriverScheduleFragment : Fragment() {

    private var _binding: ActivityDriverTripsBinding? = null
    private val binding get() = _binding!!

    private val dayFullNames = listOf(
        "Thứ Hai",
        "Thứ Ba",
        "Thứ Tư",
        "Thứ Năm",
        "Thứ Sáu",
        "Thứ Bảy",
        "Chủ Nhật"
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = ActivityDriverTripsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnDriverBack.visibility = View.GONE
        (binding.tvDriverTripsTitle.layoutParams as? ViewGroup.MarginLayoutParams)?.marginStart = 0
        binding.tvDriverTripsTitle.textSize = 19f

        setupCalendar()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) {
            onDateSelected(binding.scheduleCalendarView.getSelectedDate())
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
        DatePickerDialog(
            requireContext(),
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
        val ctx = context ?: return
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

        viewLifecycleOwner.lifecycleScope.launch {
            DriverScheduleRepository.refreshFromApi(ctx, dateIso = isoDate)
            if (_binding != null) {
                renderRunningTrips()
                renderUpcomingShifts(dayName, dateStr, DriverScheduleRepository.getShiftsForDate(cal))
            }
        }
    }

    private fun renderRunningTrips() {
        val ctx = context ?: return
        val runningShifts = DriverScheduleRepository.getRunningShifts()
        binding.llRunningTripsContainer.removeAllViews()
        val density = resources.displayMetrics.density

        if (runningShifts.isEmpty()) {
            binding.llRunningTripsSection.visibility = View.GONE
            return
        }

        val role = SessionManager(ctx).getUser()?.role
        val isDriver = role == "TAI_XE" || role == "DRIVER"

        binding.llRunningTripsSection.visibility = View.VISIBLE
        binding.tvRunningTripsHeader.text = "Phiên xe đang chạy (${runningShifts.size})"
        val padH = (16 * density).toInt()
        val padV = (14 * density).toInt()
        val marginBottomPx = (10 * density).toInt()

        runningShifts.forEach { shift ->
            val card = LinearLayout(ctx).apply {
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

            val tvTime = TextView(ctx).apply {
                val dateLabel = DriverScheduleRepository.formatDisplayDateFromIso(shift.dateIso)
                text = "${shift.timeText} • $dateLabel"
                setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (10 * density).toInt()
                }
            }

            topRow.addView(tvLiveBadge)
            topRow.addView(tvTime)

            val tvRoute = TextView(ctx).apply {
                text = shift.route
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                textSize = 15.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (8 * density).toInt()
                }
            }

            val footerRow = LinearLayout(ctx).apply {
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

            val tvPassengerCount = TextView(ctx).apply {
                text = "${shift.bookedCount}/${shift.totalSeats} ghế đã đặt • ${shift.passengers.size} khách"
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val tvActionHint = TextView(ctx).apply {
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
                val intent = Intent(ctx, DriverShiftDetailActivity::class.java).apply {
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
        val ctx = requireContext()

        if (shifts.isEmpty()) {
            binding.tvSelectedDayHeader.text = "$dayName, $dateStr: Không có phiên xe sắp tới"

            val emptyCard = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_rounded_card)
                setPadding(48, 64, 48, 64)
            }

            val tvEmptyTitle = TextView(ctx).apply {
                text = "Không có phiên xe sắp tới"
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
            }

            val tvEmptySub = TextView(ctx).apply {
                text = "Các phiên xe trong ngày này đã qua hoặc chưa có lịch mới."
                setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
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
            val card = LinearLayout(ctx).apply {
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

            val headerRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val tvTime = TextView(ctx).apply {
                text = shift.timeText
                setTextColor(ContextCompat.getColor(ctx, R.color.primary_red))
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_rounded_card)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FFEBEE"))
                setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
            }

            val tvRoute = TextView(ctx).apply {
                text = shift.route
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (10 * density).toInt()
                }
            }

            headerRow.addView(tvTime)
            headerRow.addView(tvRoute)

            val footerRow = LinearLayout(ctx).apply {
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

            val tvPassengerCount = TextView(ctx).apply {
                text = "${shift.bookedCount}/${shift.totalSeats} ghế đã đặt • ${shift.passengers.size} khách"
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val tvViewDetail = TextView(ctx).apply {
                text = "Xem chi tiết  ›"
                setTextColor(ContextCompat.getColor(ctx, R.color.primary_red))
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            footerRow.addView(tvPassengerCount)
            footerRow.addView(tvViewDetail)

            card.addView(headerRow)
            card.addView(footerRow)

            card.setOnClickListener {
                val intent = Intent(ctx, DriverShiftDetailActivity::class.java).apply {
                    putExtra("SHIFT_ID", shift.id)
                    putExtra("DAY_DISPLAY", "$dayName ($dateStr)")
                }
                startActivity(intent)
            }

            binding.llAssignedTripsContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
