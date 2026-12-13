package com.example.busapp.ui.booking

import java.util.Calendar

sealed class BookingAvailability {
    object Available : BookingAvailability()
    data class WithinCutoff(val remainingMinutes: Int) : BookingAvailability()
    object AlreadyDeparted : BookingAvailability()
}

sealed class PaymentAvailability {
    data class Available(val millisUntilPaymentCutoff: Long) : PaymentAvailability()
    object CutoffReached : PaymentAvailability()
    object AlreadyDeparted : PaymentAvailability()
}

object BookingTimeHelper {

    /** Không thể đặt thêm ghế trong vòng 30 phút trước khi xe khởi hành */
    const val MIN_BOOKING_LEAD_MINUTES = 30L
    private const val MIN_BOOKING_LEAD_MILLIS = MIN_BOOKING_LEAD_MINUTES * 60L * 1000L

    /** Không thể thanh toán trong vòng 20 phút trước khi xe khởi hành & tự động giải phóng ghế đang giữ */
    const val MIN_PAYMENT_LEAD_MINUTES = 20L
    private const val MIN_PAYMENT_LEAD_MILLIS = MIN_PAYMENT_LEAD_MINUTES * 60L * 1000L

    private val dateRegex = Regex("""(\d{1,2})/(\d{1,2})/(\d{4})""")
    private val shortDateRegex = Regex("""(\d{1,2})/(\d{1,2})""")
    private val timeRegex = Regex("""(\d{1,2}):(\d{2})""")

    fun parseDepartureMillis(departureDate: String, departureTime: String): Long? {
        val dateMatch = dateRegex.find(departureDate) ?: return null
        val timeMatch = timeRegex.find(departureTime) ?: return null

        val day = dateMatch.groupValues[1].toIntOrNull() ?: return null
        val month = dateMatch.groupValues[2].toIntOrNull() ?: return null
        val year = dateMatch.groupValues[3].toIntOrNull() ?: return null
        val hour = timeMatch.groupValues[1].toIntOrNull() ?: return null
        val minute = timeMatch.groupValues[2].toIntOrNull() ?: return null

        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun isToday(departureDate: String, now: Calendar = Calendar.getInstance()): Boolean {
        val match = dateRegex.find(departureDate) ?: return false
        val day = match.groupValues[1].toIntOrNull() ?: return false
        val month = match.groupValues[2].toIntOrNull() ?: return false
        val year = match.groupValues[3].toIntOrNull() ?: return false
        return day == now.get(Calendar.DAY_OF_MONTH) &&
            (month - 1) == now.get(Calendar.MONTH) &&
            year == now.get(Calendar.YEAR)
    }

    /**
     * Kiểm tra điều kiện đặt / thêm ghế:
     * Khách hàng không thể đặt thêm ghế trong vòng 30 phút trước khi chuyến xe khởi hành.
     */
    fun checkBookingAvailability(
        departureDate: String,
        departureTime: String,
        nowMillis: Long = System.currentTimeMillis()
    ): BookingAvailability {
        val departureMillis = parseDepartureMillis(departureDate, departureTime)
            ?: return BookingAvailability.Available

        val remainingMillis = departureMillis - nowMillis
        return when {
            remainingMillis <= 0L -> BookingAvailability.AlreadyDeparted
            remainingMillis < MIN_BOOKING_LEAD_MILLIS -> {
                val minsLeft = ((remainingMillis + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
                BookingAvailability.WithinCutoff(minsLeft)
            }
            else -> BookingAvailability.Available
        }
    }

    /**
     * Kiểm tra điều kiện thanh toán:
     * Khách hàng không thể thanh toán trong vòng 20 phút trước khi chuyến xe khởi hành.
     */
    fun checkPaymentAvailability(
        departureDate: String,
        departureTime: String,
        nowMillis: Long = System.currentTimeMillis()
    ): PaymentAvailability {
        val departureMillis = parseDepartureMillis(departureDate, departureTime)
            ?: return PaymentAvailability.Available(Long.MAX_VALUE)

        val remainingMillis = departureMillis - nowMillis
        return when {
            remainingMillis <= 0L -> PaymentAvailability.AlreadyDeparted
            remainingMillis <= MIN_PAYMENT_LEAD_MILLIS -> PaymentAvailability.CutoffReached
            else -> PaymentAvailability.Available(remainingMillis - MIN_PAYMENT_LEAD_MILLIS)
        }
    }

    /**
     * Kể từ mốc 20 phút trước khi chuyến xe khởi hành trở đi, tất cả ghế đang giữ
     * sẽ tự động chuyển về trạng thái ghế trống do quá thời gian cho phép.
     */
    fun shouldAutoReleaseHoldingSeats(
        departureDate: String,
        departureTime: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val status = checkPaymentAvailability(departureDate, departureTime, nowMillis)
        return status !is PaymentAvailability.Available
    }

    /**
     * Kiểm tra mốc tự động giải phóng ghế đang giữ (<= 20 phút trước giờ chạy) cho ca xe phân công.
     */
    fun shouldAutoReleaseHoldingSeatsForShift(
        hour: Int,
        minute: Int,
        dayDisplay: String,
        now: Calendar = Calendar.getInstance()
    ): Boolean {
        val shiftCal = Calendar.getInstance().apply {
            timeInMillis = now.timeInMillis
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val shortMatch = shortDateRegex.find(dayDisplay)
        if (shortMatch != null) {
            val day = shortMatch.groupValues[1].toIntOrNull()
            val month = shortMatch.groupValues[2].toIntOrNull()
            if (day != null && month != null) {
                shiftCal.set(Calendar.MONTH, month - 1)
                shiftCal.set(Calendar.DAY_OF_MONTH, day)
            }
        }
        val remainingMillis = shiftCal.timeInMillis - now.timeInMillis
        return remainingMillis <= MIN_PAYMENT_LEAD_MILLIS
    }
}
