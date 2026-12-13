package com.example.busapp.ui.driver

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.busapp.R
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/**
 * Khung chọn mốc thời gian Ngày / Tuần / Tháng có thể vuốt lên/xuống để thu gọn (1 tuần)
 * hoặc mở rộng (cả tháng), và mũi tên < > để chuyển qua lại giữa các tháng.
 */
class ScheduleCalendarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val swipeThreshold = (28 * density)

    private val today: Calendar = normalizeDate(Calendar.getInstance())
    private var selectedDate: Calendar = normalizeDate(Calendar.getInstance())
    private var displayedYear: Int = today.get(Calendar.YEAR)
    private var displayedMonth: Int = today.get(Calendar.MONTH) // 0..11
    private var isExpanded: Boolean = false

    private val tvMonthLabel: TextView
    private val btnPrevMonth: ImageView
    private val btnNextMonth: ImageView
    private val btnSearchDate: ImageView
    private val daysGridContainer: LinearLayout
    private val handleContainer: LinearLayout

    private var downX = 0f
    private var downY = 0f
    private var isVerticalDragging = false

    var hasEventProvider: ((Calendar) -> Boolean)? = null
    var onDateSelectedListener: ((Calendar) -> Unit)? = null
    var onSearchDateClickListener: (() -> Unit)? = null
        set(value) {
            field = value
            btnSearchDate.visibility = if (value != null) View.VISIBLE else View.GONE
        }

    private val primaryRed = ContextCompat.getColor(context, R.color.primary_red)
    private val primaryRedLight = ContextCompat.getColor(context, R.color.primary_red_light)
    private val primaryRedBorder = ContextCompat.getColor(context, R.color.primary_red_border)
    private val textPrimary = Color.parseColor("#111827")
    private val textOutsideMonth = Color.parseColor("#94A3B8")

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.WHITE)

        // 1. Thanh điều hướng tháng (<  Tháng MM/YYYY  >) căn giữa + nút tìm kiếm ngày bên phải (tuỳ chọn)
        val monthBarContainer = FrameLayout(context).apply {
            setPadding(dp(12), dp(10), dp(12), dp(8))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }

        val monthNavRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }

        btnPrevMonth = ImageView(context).apply {
            layoutParams = LayoutParams(dp(40), dp(40))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setImageResource(R.drawable.ic_arrow_right)
            rotation = 180f
            imageTintList = ColorStateList.valueOf(Color.parseColor("#64748B"))
            isClickable = true
            isFocusable = true
            contentDescription = "Tháng trước"
            setOnClickListener { shiftMonth(-1) }
        }

        tvMonthLabel = TextView(context).apply {
            textSize = 17f
            setTextColor(primaryRed)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(10)
                marginEnd = dp(10)
            }
        }

        btnNextMonth = ImageView(context).apply {
            layoutParams = LayoutParams(dp(40), dp(40))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setImageResource(R.drawable.ic_arrow_right)
            imageTintList = ColorStateList.valueOf(Color.parseColor("#64748B"))
            isClickable = true
            isFocusable = true
            contentDescription = "Tháng sau"
            setOnClickListener { shiftMonth(1) }
        }

        monthNavRow.addView(btnPrevMonth)
        monthNavRow.addView(tvMonthLabel)
        monthNavRow.addView(btnNextMonth)

        btnSearchDate = ImageView(context).apply {
            layoutParams = FrameLayout.LayoutParams(dp(40), dp(40), Gravity.END or Gravity.CENTER_VERTICAL)
            setPadding(dp(9), dp(9), dp(9), dp(9))
            setImageResource(R.drawable.ic_search)
            imageTintList = ColorStateList.valueOf(textPrimary)
            isClickable = true
            isFocusable = true
            visibility = View.GONE
            contentDescription = "Tìm kiếm theo ngày tháng"
            setOnClickListener { onSearchDateClickListener?.invoke() }
        }

        monthBarContainer.addView(monthNavRow)
        monthBarContainer.addView(btnSearchDate)
        addView(monthBarContainer)

        // 2. Hàng tiêu đề các thứ trong tuần: T2 T3 T4 T5 T6 T7 CN
        val weekdayRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            weightSum = 7f
            setPadding(dp(8), dp(4), dp(8), dp(6))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }

        val weekdayLabels = listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN")
        weekdayLabels.forEach { label ->
            val tv = TextView(context).apply {
                text = label
                textSize = 13.5f
                setTextColor(textPrimary)
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            }
            weekdayRow.addView(tv)
        }
        addView(weekdayRow)

        // 3. Lưới ngày (1 hàng khi thu gọn tuần, 5-6 hàng khi mở rộng tháng)
        daysGridContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(8), dp(2), dp(8), dp(2))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        addView(daysGridContainer)

        // 4. Thanh kéo thu gọn / mở rộng ở đáy khung lịch
        handleContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(10))
            isClickable = true
            isFocusable = true
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            setOnClickListener {
                setExpanded(!isExpanded, animated = true)
            }
        }

        val handlePill = View(context).apply {
            layoutParams = LayoutParams(dp(40), dp(4))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(2).toFloat()
                setColor(Color.parseColor("#94A3B8"))
            }
        }
        handleContainer.addView(handlePill)
        addView(handleContainer)

        // Đường viền mỏng ngăn cách phía dưới
        val bottomDivider = View(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(1))
            setBackgroundColor(Color.parseColor("#E2E8F0"))
        }
        addView(bottomDivider)

        renderCalendar(animated = false)
    }

    fun getSelectedDate(): Calendar = (selectedDate.clone() as Calendar)

    fun setSelectedDate(date: Calendar, notifyListener: Boolean = true) {
        selectedDate = normalizeDate(date)
        displayedYear = selectedDate.get(Calendar.YEAR)
        displayedMonth = selectedDate.get(Calendar.MONTH)
        renderCalendar(animated = false)
        if (notifyListener) {
            onDateSelectedListener?.invoke(getSelectedDate())
        }
    }

    fun setExpanded(expanded: Boolean, animated: Boolean = true) {
        if (isExpanded == expanded) return
        isExpanded = expanded
        renderCalendar(animated = animated)
    }

    fun refreshDots() {
        renderCalendar(animated = false)
    }

    private fun shiftMonth(monthDelta: Int) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, displayedYear)
            set(Calendar.MONTH, displayedMonth)
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, monthDelta)
        }
        displayedYear = cal.get(Calendar.YEAR)
        displayedMonth = cal.get(Calendar.MONTH)

        // Nếu tháng đích là tháng hiện tại thì chọn hôm nay, ngược lại chọn mùng 1 tháng đó
        selectedDate = if (displayedYear == today.get(Calendar.YEAR) && displayedMonth == today.get(Calendar.MONTH)) {
            normalizeDate(today)
        } else {
            normalizeDate(cal)
        }

        renderCalendar(animated = true)
        onDateSelectedListener?.invoke(getSelectedDate())
    }

    private fun renderCalendar(animated: Boolean) {
        if (animated && parent is ViewGroup) {
            val transition = AutoTransition().apply {
                duration = 220
            }
            TransitionManager.beginDelayedTransition(parent as ViewGroup, transition)
        }

        tvMonthLabel.text = String.format(
            Locale.getDefault(),
            "Tháng %02d/%d",
            displayedMonth + 1,
            displayedYear
        )

        daysGridContainer.removeAllViews()

        val weeks = if (isExpanded) {
            buildMonthWeeks(displayedYear, displayedMonth)
        } else {
            listOf(buildWeekContaining(selectedDate))
        }

        weeks.forEach { weekDays ->
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                weightSum = 7f
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(2)
                    bottomMargin = dp(4)
                }
            }

            weekDays.forEach { dayCal ->
                row.addView(createDayCell(dayCal))
            }

            daysGridContainer.addView(row)
        }
    }

    private fun createDayCell(dayCal: Calendar): View {
        val isSelected = isSameDay(dayCal, selectedDate)
        val isToday = isSameDay(dayCal, today)
        val isInDisplayedMonth = dayCal.get(Calendar.YEAR) == displayedYear &&
            dayCal.get(Calendar.MONTH) == displayedMonth

        val cell = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(3), 0, dp(3))
            isClickable = true
            isFocusable = true
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val clicked = normalizeDate(dayCal)
                selectedDate = clicked
                displayedYear = clicked.get(Calendar.YEAR)
                displayedMonth = clicked.get(Calendar.MONTH)
                renderCalendar(animated = false)
                onDateSelectedListener?.invoke(getSelectedDate())
            }
        }

        val tvDay = TextView(context).apply {
            text = dayCal.get(Calendar.DAY_OF_MONTH).toString()
            textSize = 15f
            gravity = Gravity.CENTER
            layoutParams = LayoutParams(dp(34), dp(34))

            when {
                isSelected -> {
                    setTextColor(Color.WHITE)
                    setTypeface(null, Typeface.BOLD)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(primaryRed)
                    }
                }
                isToday -> {
                    setTextColor(primaryRed)
                    setTypeface(null, Typeface.BOLD)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(primaryRedLight)
                        setStroke(dp(1), primaryRedBorder)
                    }
                }
                isInDisplayedMonth -> {
                    setTextColor(textPrimary)
                    setTypeface(null, Typeface.NORMAL)
                    background = null
                }
                else -> {
                    setTextColor(textOutsideMonth)
                    setTypeface(null, Typeface.NORMAL)
                    background = null
                }
            }
        }

        cell.addView(tvDay)
        return cell
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                isVerticalDragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(ev.x - downX)
                val dy = abs(ev.y - downY)
                if (dy > touchSlop && dy > dx * 1.15f) {
                    isVerticalDragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isVerticalDragging = false
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                return true
            }
            MotionEvent.ACTION_UP -> {
                val dy = event.y - downY
                if (dy > swipeThreshold && !isExpanded) {
                    setExpanded(true, animated = true)
                    return true
                } else if (dy < -swipeThreshold && isExpanded) {
                    setExpanded(false, animated = true)
                    return true
                }
                isVerticalDragging = false
            }
            MotionEvent.ACTION_CANCEL -> {
                isVerticalDragging = false
            }
        }
        return super.onTouchEvent(event)
    }

    private fun buildWeekContaining(date: Calendar): List<Calendar> {
        val dayIndex = DriverScheduleRepository.getTodayWeekIndex(date)
        val monday = (normalizeDate(date).clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, -dayIndex)
        }
        return (0..6).map { offset ->
            (monday.clone() as Calendar).apply {
                add(Calendar.DAY_OF_MONTH, offset)
            }
        }
    }

    private fun buildMonthWeeks(year: Int, month: Int): List<List<Calendar>> {
        val firstOfMonth = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val firstDayOffset = DriverScheduleRepository.getTodayWeekIndex(firstOfMonth)
        val gridStart = (firstOfMonth.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, -firstDayOffset)
        }

        val lastOfMonth = (firstOfMonth.clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
        }
        val lastDayOffset = DriverScheduleRepository.getTodayWeekIndex(lastOfMonth)
        val totalDays = firstDayOffset + lastOfMonth.get(Calendar.DAY_OF_MONTH) + (6 - lastDayOffset)
        val weekCount = (totalDays / 7).coerceIn(4, 6)

        val weeks = mutableListOf<List<Calendar>>()
        val cursor = gridStart.clone() as Calendar
        for (w in 0 until weekCount) {
            val row = mutableListOf<Calendar>()
            for (d in 0 until 7) {
                row.add(cursor.clone() as Calendar)
                cursor.add(Calendar.DAY_OF_MONTH, 1)
            }
            weeks.add(row)
        }
        return weeks
    }

    private fun normalizeDate(cal: Calendar): Calendar {
        return (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    private fun isSameDay(a: Calendar, b: Calendar): Boolean {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}
