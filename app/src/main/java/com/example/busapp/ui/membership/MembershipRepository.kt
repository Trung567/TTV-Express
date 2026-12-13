package com.example.busapp.ui.membership

import android.content.Context
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.data.model.PeakHolidayDto
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.min

enum class MembershipTier(
    val code: String,
    val displayName: String,
    val shortName: String,
    val minTrips: Int,
    val maxTrips: Int?,
    val holdMinutes: Int,
    val badgeBgHex: String,
    val badgeTextHex: String,
    val benefitSummary: String
) {
    CHUA_XEP_HANG(
        code = "CHUA_XEP_HANG",
        displayName = "Chưa xếp hạng",
        shortName = "Chưa xếp hạng",
        minTrips = 0,
        maxTrips = 4,
        holdMinutes = 1,
        badgeBgHex = "#F1F5F9",
        badgeTextHex = "#475569",
        benefitSummary = "Giữ ghế chờ thanh toán 1 phút • Hoàn thành đủ 5 chuyến trong 6 tháng để lên Hạng Bạc"
    ),
    BAC(
        code = "BAC",
        displayName = "Hạng Bạc",
        shortName = "Bạc",
        minTrips = 5,
        maxTrips = 11,
        holdMinutes = 1,
        badgeBgHex = "#E2E8F0",
        badgeTextHex = "#334155",
        benefitSummary = "01 mã giảm 15.000đ/tháng • Giữ ghế chờ thanh toán 1 phút"
    ),
    VANG(
        code = "VANG",
        displayName = "Hạng Vàng",
        shortName = "Vàng",
        minTrips = 12,
        maxTrips = 23,
        holdMinutes = 1,
        badgeBgHex = "#FEF3C7",
        badgeTextHex = "#B45309",
        benefitSummary = "02 mã giảm 20.000đ/tháng • Giữ ghế chờ thanh toán 1 phút"
    ),
    KIM_CUONG(
        code = "KIM_CUONG",
        displayName = "Hạng Kim Cương",
        shortName = "Kim Cương",
        minTrips = 24,
        maxTrips = null,
        holdMinutes = 1,
        badgeBgHex = "#DBEAFE",
        badgeTextHex = "#1D4ED8",
        benefitSummary = "01 mã giảm 50% (tối đa 80.000đ) + 02 mã giảm 20.000đ/tháng • Giữ ghế chờ thanh toán 1 phút"
    );

    companion object {
        fun fromCode(code: String?): MembershipTier {
            return entries.find { it.code.equals(code, ignoreCase = true) } ?: CHUA_XEP_HANG
        }
    }
}

enum class VoucherDiscountType {
    FIXED_AMOUNT,
    PERCENTAGE
}

data class MembershipVoucher(
    val id: String,
    val code: String,
    val title: String,
    val subtitle: String,
    val discountType: VoucherDiscountType,
    val discountValue: Double,
    val maxDiscount: Double? = null,
    val tier: MembershipTier,
    val validPeriodText: String,
    var isUsed: Boolean = false
) {
    fun calculateDiscount(orderAmount: Double): Double {
        if (orderAmount <= 0.0) return 0.0
        return when (discountType) {
            VoucherDiscountType.FIXED_AMOUNT -> min(discountValue, orderAmount)
            VoucherDiscountType.PERCENTAGE -> {
                val raw = orderAmount * (discountValue / 100.0)
                val capped = maxDiscount?.let { min(raw, it) } ?: raw
                min(capped, orderAmount)
            }
        }
    }
}

data class VoucherUsageRecord(
    val voucherId: String,
    val voucherCode: String,
    val voucherTitle: String,
    val savedAmount: Double,
    val usedDateText: String
)

data class MembershipStatus(
    val tier: MembershipTier,
    val qualifyingTripsIn6Months: Int,
    val nextTier: MembershipTier?,
    val tripsNeededForNextTier: Int,
    val cycleRangeText: String,
    val cycleEndDateText: String,
    val holdMinutes: Int
)

object MembershipRepository {

    const val CYCLE_MONTHS = 6
    const val MAX_QUALIFYING_TICKETS_PER_TRIP = 2
    const val STATUS_COMPLETED = "HOAN_THANH"

    private val moneyFormatter = DecimalFormat("#,###")

    private var cachedTier: MembershipTier = MembershipTier.CHUA_XEP_HANG
    private var cachedQualifyingTrips: Int = 0
    private var cachedHoldMinutes: Int = 1
    private val cachedMonthlyVouchers = mutableListOf<MembershipVoucher>()
    private val cachedPeakHolidays = mutableListOf<PeakHolidayDto>()
    private val voucherUsageHistory = mutableListOf<VoucherUsageRecord>()

    fun clearCache() {
        cachedTier = MembershipTier.CHUA_XEP_HANG
        cachedQualifyingTrips = 0
        cachedHoldMinutes = 1
        cachedMonthlyVouchers.clear()
        cachedPeakHolidays.clear()
        voucherUsageHistory.clear()
    }

    suspend fun refreshFromApi(context: Context): Result<MembershipStatus> {
        return try {
            val response = RetrofitClient.getInstance(context).getMyMembership()
            if (response.isSuccessful && response.body()?.success == true) {
                val data = response.body()?.data
                if (data != null) {
                    cachedTier = MembershipTier.fromCode(data.tier)
                    cachedQualifyingTrips = data.qualifying_trips_6m
                    cachedHoldMinutes = data.hold_minutes

                    cachedMonthlyVouchers.clear()
                    cachedMonthlyVouchers.addAll(
                        data.vouchers.map { dto ->
                            MembershipVoucher(
                                id = dto.id,
                                code = dto.code,
                                title = dto.title,
                                subtitle = dto.subtitle,
                                discountType = if (dto.discount_type.equals("PERCENTAGE", ignoreCase = true)) {
                                    VoucherDiscountType.PERCENTAGE
                                } else {
                                    VoucherDiscountType.FIXED_AMOUNT
                                },
                                discountValue = dto.discount_value,
                                maxDiscount = dto.max_discount,
                                tier = MembershipTier.fromCode(dto.tier),
                                validPeriodText = dto.valid_period_text,
                                isUsed = dto.is_used
                            )
                        }
                    )

                    cachedPeakHolidays.clear()
                    cachedPeakHolidays.addAll(data.peak_holidays)

                    voucherUsageHistory.clear()
                    if (data.usage_history.isNotEmpty()) {
                        data.usage_history.forEach { item ->
                            voucherUsageHistory.add(
                                VoucherUsageRecord(
                                    voucherId = item.voucher_id,
                                    voucherCode = item.voucher_code,
                                    voucherTitle = item.voucher_title,
                                    savedAmount = item.saved_amount,
                                    usedDateText = item.used_date
                                )
                            )
                        }
                    } else {
                        cachedMonthlyVouchers.filter { it.isUsed }.forEach { used ->
                            val estimated = if (used.discountType == VoucherDiscountType.FIXED_AMOUNT) {
                                used.discountValue
                            } else {
                                used.maxDiscount ?: 50000.0
                            }
                            voucherUsageHistory.add(
                                VoucherUsageRecord(
                                    voucherId = used.id,
                                    voucherCode = used.code,
                                    voucherTitle = "${used.title} (${used.tier.displayName})",
                                    savedAmount = estimated,
                                    usedDateText = used.validPeriodText
                                )
                            )
                        }
                    }
                }
                Result.success(getCurrentStatus())
            } else {
                Result.failure(
                    Exception(RetrofitClient.extractErrorMessage(response, "Không thể tải thông tin hạng thành viên"))
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getCurrentStatus(now: Calendar = Calendar.getInstance()): MembershipStatus {
        val currentTier = cachedTier
        val qualifyingTrips = cachedQualifyingTrips
        val nextTier = when (currentTier) {
            MembershipTier.CHUA_XEP_HANG -> MembershipTier.BAC
            MembershipTier.BAC -> MembershipTier.VANG
            MembershipTier.VANG -> MembershipTier.KIM_CUONG
            MembershipTier.KIM_CUONG -> null
        }
        val tripsNeeded = nextTier?.let { (it.minTrips - qualifyingTrips).coerceAtLeast(0) } ?: 0

        val startCycle = (now.clone() as Calendar).apply { add(Calendar.MONTH, -CYCLE_MONTHS) }
        val cycleRange = String.format(
            Locale.getDefault(),
            "%02d/%02d/%d - %02d/%02d/%d",
            startCycle.get(Calendar.DAY_OF_MONTH),
            startCycle.get(Calendar.MONTH) + 1,
            startCycle.get(Calendar.YEAR),
            now.get(Calendar.DAY_OF_MONTH),
            now.get(Calendar.MONTH) + 1,
            now.get(Calendar.YEAR)
        )

        val currentMonth = now.get(Calendar.MONTH) + 1
        val currentYear = now.get(Calendar.YEAR)
        val cycleEndDateText = if (currentMonth <= 6) "30/06/$currentYear" else "31/12/$currentYear"

        return MembershipStatus(
            tier = currentTier,
            qualifyingTripsIn6Months = qualifyingTrips,
            nextTier = nextTier,
            tripsNeededForNextTier = tripsNeeded,
            cycleRangeText = cycleRange,
            cycleEndDateText = cycleEndDateText,
            holdMinutes = cachedHoldMinutes
        )
    }

    fun getCurrentTier(): MembershipTier = cachedTier

    fun getHoldDurationMinutes(): Int = cachedHoldMinutes

    fun getMonthlyVouchers(now: Calendar = Calendar.getInstance()): List<MembershipVoucher> {
        return cachedMonthlyVouchers.toList()
    }

    fun getRemainingVouchersForCurrentMonth(now: Calendar = Calendar.getInstance()): List<MembershipVoucher> {
        return cachedMonthlyVouchers.filter { !it.isUsed }
    }

    fun getAvailableVouchersCount(now: Calendar = Calendar.getInstance()): Int {
        return getRemainingVouchersForCurrentMonth(now).size
    }

    fun getTotalSavedAmount(): Double = voucherUsageHistory.sumOf { it.savedAmount }

    fun getTotalUsedVouchersCount(): Int = voucherUsageHistory.size

    fun getVoucherUsageHistory(): List<VoucherUsageRecord> = voucherUsageHistory.toList()

    fun getPeakHolidayName(departureDateText: String): String? {
        val match = Regex("(\\d{1,2})/(\\d{1,2})/(\\d{4})").find(departureDateText)
        if (match != null && cachedPeakHolidays.isNotEmpty()) {
            val iso = String.format(
                Locale.US,
                "%04d-%02d-%02d",
                match.groupValues[3].toInt(),
                match.groupValues[2].toInt(),
                match.groupValues[1].toInt()
            )
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val targetTime = runCatching { sdf.parse(iso)?.time }.getOrNull()
            if (targetTime != null) {
                for (holiday in cachedPeakHolidays) {
                    val start = runCatching { sdf.parse(holiday.start_date.take(10))?.time }.getOrNull()
                    val end = runCatching { sdf.parse(holiday.end_date.take(10))?.time }.getOrNull()
                    if (start != null && end != null && targetTime in start..end) {
                        return holiday.name
                    }
                }
            }
        }
        return null
    }

    fun formatMoney(amount: Double): String = "${moneyFormatter.format(amount).replace(',', '.')}đ"
}
