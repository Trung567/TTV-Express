package com.example.busapp.ui.membership

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.example.busapp.R
import com.example.busapp.data.repository.SessionManager
import com.example.busapp.databinding.ActivityMembershipBinding
import com.example.busapp.ui.common.AppPopupDialog
import com.example.busapp.ui.common.PopupBadgeStyle
import com.example.busapp.ui.common.PopupRow
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

class MembershipActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMembershipBinding
    private lateinit var sessionManager: SessionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMembershipBinding.inflate(layoutInflater)
        setContentView(binding.root)

        @Suppress("DEPRECATION")
        window.statusBarColor = Color.parseColor("#15356B")
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false

        sessionManager = SessionManager(this)
        binding.cardMembershipVisual.clipToOutline = true

        binding.btnMembershipBack.setOnClickListener { finish() }
        // Ẩn nút demo chuyển hạng giả — hạng thành viên đồng bộ hoàn toàn từ PostgreSQL
        binding.btnDemoSwitchTier.visibility = View.GONE
        binding.btnSeeMoreOffers.setOnClickListener { showRemainingVouchersBottomSheet() }
        binding.layoutStatSavings.setOnClickListener { showVoucherUsageHistoryDialog() }
        binding.layoutStatUsed.setOnClickListener { showVoucherUsageHistoryDialog() }

        renderMembershipUI()
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            MembershipRepository.refreshFromApi(this@MembershipActivity)
            renderMembershipUI()
        }
    }

    private fun renderMembershipUI() {
        val now = Calendar.getInstance()
        val user = sessionManager.getUser()
        val customerName = user?.name ?: "Khách hàng"

        val status = MembershipRepository.getCurrentStatus(now)
        val tier = status.tier
        val totalSaved = MembershipRepository.getTotalSavedAmount()
        val totalUsedCount = MembershipRepository.getTotalUsedVouchersCount()

        binding.tvGreetingName.text = "Thân chào $customerName,"
        binding.tvGreetingTier.text = when (tier) {
            MembershipTier.CHUA_XEP_HANG -> "Bạn hiện chưa xếp hạng thành viên!"
            else -> "Bạn đang là thành viên hạng ${tier.shortName}!"
        }

        val (cardBgRes, watermarkLetter, cardTag) = when (tier) {
            MembershipTier.BAC -> Triple(R.drawable.bg_loyalty_card_silver, "B", "HẠNG BẠC")
            MembershipTier.VANG -> Triple(R.drawable.bg_loyalty_card_gold, "V", "HẠNG VÀNG")
            MembershipTier.KIM_CUONG -> Triple(R.drawable.bg_loyalty_card_diamond, "KC", "HẠNG KIM CƯƠNG")
            MembershipTier.CHUA_XEP_HANG -> Triple(R.drawable.bg_loyalty_card_unranked, "TV", "THÀNH VIÊN MỚI")
        }
        binding.cardMembershipVisual.setBackgroundResource(cardBgRes)
        binding.tvCardWatermarkLetter.text = watermarkLetter
        binding.tvCardTierTag.text = cardTag
        binding.tvCardUsername.text = customerName
        binding.tvCardValidUntil.text = status.cycleEndDateText

        binding.tvCycleHeadline.text = when (tier) {
            MembershipTier.KIM_CUONG -> "Đỉnh cao đặc quyền Kim Cương!"
            MembershipTier.CHUA_XEP_HANG -> "Khởi động hành trình tích lũy!"
            else -> "Khởi động chu kỳ mới!"
        }
        binding.tvCycleDesc.text = buildCycleDescription(status)

        binding.tvTotalSaved.text = MembershipRepository.formatMoney(totalSaved)
        binding.tvTotalUsedVouchers.text = "$totalUsedCount voucher"
    }

    private fun buildCycleDescription(status: MembershipStatus): CharSequence {
        val builder = SpannableStringBuilder()
        val tier = status.tier
        val nextTier = status.nextTier

        if (tier == MembershipTier.CHUA_XEP_HANG) {
            builder.append("Bạn hiện chưa xếp hạng thành viên (${status.qualifyingTripsIn6Months} chuyến). Tích lũy thêm ")
            appendBold(builder, "${status.tripsNeededForNextTier} chuyến")
            builder.append(" để đạt ")
            appendBold(builder, "hạng Bạc")
            builder.append(" và nhận ưu đãi mỗi tháng!")
        } else if (nextTier != null) {
            builder.append("Thứ hạng hiện tại của bạn là ")
            appendBold(builder, tier.shortName)
            builder.append(" (${status.qualifyingTripsIn6Months} chuyến). Tích lũy thêm ")
            appendBold(builder, "${status.tripsNeededForNextTier} chuyến")
            builder.append(" để nâng lên hạng ")
            appendBold(builder, nextTier.shortName)
            builder.append(" và nhận thêm nhiều ưu đãi hơn!")
        } else {
            builder.append("Bạn đang là thành viên hạng ")
            appendBold(builder, "Kim Cương")
            builder.append(" (${status.qualifyingTripsIn6Months} chuyến). Hãy tiếp tục đồng hành để duy trì hạng và tận hưởng ưu đãi cao cấp nhất mỗi tháng!")
        }
        return builder
    }

    private fun appendBold(builder: SpannableStringBuilder, text: String) {
        val start = builder.length
        builder.append(text)
        builder.setSpan(StyleSpan(Typeface.BOLD), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun showRemainingVouchersBottomSheet() {
        val now = Calendar.getInstance()
        val month = now.get(Calendar.MONTH) + 1
        val year = now.get(Calendar.YEAR)
        val status = MembershipRepository.getCurrentStatus(now)
        val tier = status.tier
        val remainingVouchers = MembershipRepository.getRemainingVouchersForCurrentMonth(now)
        val density = resources.displayMetrics.density

        val sheet = BottomSheetDialog(this)
        val baseBottomPadding = (24 * density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(
                (18 * density).toInt(),
                (16 * density).toInt(),
                (18 * density).toInt(),
                baseBottomPadding
            )
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, baseBottomPadding + navBottom)
            insets
        }

        val handle = LinearLayout(this).apply {
            setBackgroundResource(R.drawable.bg_rounded_card)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#CBD5E1"))
            layoutParams = LinearLayout.LayoutParams(
                (42 * density).toInt(),
                (4 * density).toInt()
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = (14 * density).toInt()
            }
        }
        root.addView(handle)

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val tvSheetTitle = TextView(this).apply {
            text = "Ưu đãi còn lại • ${tier.displayName}"
            setTextColor(ContextCompat.getColor(this@MembershipActivity, R.color.text_primary))
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val tvCountPill = TextView(this).apply {
            text = "Còn ${remainingVouchers.size} mã"
            setTextColor(ContextCompat.getColor(this@MembershipActivity, R.color.primary_red))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.bg_rounded_card)
            backgroundTintList = ContextCompat.getColorStateList(this@MembershipActivity, R.color.primary_red_light)
            setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
        }

        headerRow.addView(tvSheetTitle)
        headerRow.addView(tvCountPill)
        root.addView(headerRow)

        val tvSubInfo = TextView(this).apply {
            text = String.format(
                Locale.getDefault(),
                "Cấp tự động ngày 01/%02d/%d • Áp dụng đơn từ 01 vé • Không áp dụng cao điểm Lễ, Tết.",
                month,
                year
            )
            setTextColor(ContextCompat.getColor(this@MembershipActivity, R.color.text_secondary))
            textSize = 12f
            setPadding(0, (6 * density).toInt(), 0, (14 * density).toInt())
        }
        root.addView(tvSubInfo)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        if (remainingVouchers.isEmpty()) {
            val emptyBox = TextView(this).apply {
                text = if (tier == MembershipTier.CHUA_XEP_HANG) {
                    "Tài khoản Chưa xếp hạng (0–04 chuyến) chưa có voucher định kỳ.\n\nHoàn thành đủ 05 chuyến trong 06 tháng gần nhất để đạt Hạng Bạc và nhận 01 mã giảm 15.000đ mỗi tháng."
                } else {
                    "Bạn đã sử dụng hết toàn bộ voucher của ${tier.displayName} trong tháng này.\n\nHệ thống sẽ tự động cấp lại bộ mã ưu đãi mới vào ngày mùng 01 tháng sau."
                }
                setTextColor(ContextCompat.getColor(this@MembershipActivity, R.color.text_secondary))
                textSize = 13f
                setBackgroundResource(R.drawable.bg_rounded_card)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F8FAFC"))
                setPadding(
                    (14 * density).toInt(),
                    (14 * density).toInt(),
                    (14 * density).toInt(),
                    (14 * density).toInt()
                )
            }
            listContainer.addView(emptyBox)
        } else {
            remainingVouchers.forEachIndexed { idx, voucher ->
                val vCard = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundResource(R.drawable.bg_rounded_card)
                    backgroundTintList = ContextCompat.getColorStateList(this@MembershipActivity, R.color.primary_red_light)
                    setPadding(
                        (14 * density).toInt(),
                        (12 * density).toInt(),
                        (14 * density).toInt(),
                        (12 * density).toInt()
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (idx < remainingVouchers.lastIndex) {
                            bottomMargin = (10 * density).toInt()
                        }
                    }
                }

                val topLine = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }

                val tvCode = TextView(this).apply {
                    text = "${voucher.tier.displayName.uppercase(Locale.getDefault())} • ${voucher.code}"
                    setTextColor(Color.WHITE)
                    textSize = 10.5f
                    setTypeface(null, Typeface.BOLD)
                    setBackgroundResource(R.drawable.bg_rounded_card)
                    backgroundTintList = ContextCompat.getColorStateList(this@MembershipActivity, R.color.primary_red)
                    setPadding((8 * density).toInt(), (3 * density).toInt(), (8 * density).toInt(), (3 * density).toInt())
                }

                val tvStatus = TextView(this).apply {
                    text = "Còn hiệu lực"
                    setTextColor(ContextCompat.getColor(this@MembershipActivity, R.color.primary_red))
                    textSize = 11.5f
                    setTypeface(null, Typeface.BOLD)
                    gravity = Gravity.END
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                topLine.addView(tvCode)
                topLine.addView(tvStatus)

                val tvDiscountTitle = TextView(this).apply {
                    text = voucher.title
                    setTextColor(ContextCompat.getColor(this@MembershipActivity, R.color.text_primary))
                    textSize = 16f
                    setTypeface(null, Typeface.BOLD)
                    setPadding(0, (8 * density).toInt(), 0, (2 * density).toInt())
                }

                val tvDetail = TextView(this).apply {
                    text = "Hiệu lực: ${voucher.validPeriodText}"
                    setTextColor(ContextCompat.getColor(this@MembershipActivity, R.color.text_secondary))
                    textSize = 12f
                }

                vCard.addView(topLine)
                vCard.addView(tvDiscountTitle)
                vCard.addView(tvDetail)
                listContainer.addView(vCard)
            }
        }

        val btnPolicy = TextView(this).apply {
            text = "Xem quyền lợi & chính sách hạng thành viên"
            setTextColor(ContextCompat.getColor(this@MembershipActivity, R.color.primary_red))
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, (18 * density).toInt(), 0, (10 * density).toInt())
            isClickable = true
            isFocusable = true
            setOnClickListener {
                sheet.dismiss()
                showFullMembershipPolicyDialog()
            }
        }
        listContainer.addView(btnPolicy)

        scroll.addView(listContainer)
        root.addView(scroll)

        sheet.setContentView(root)
        sheet.show()
    }

    private fun showVoucherUsageHistoryDialog() {
        val history = MembershipRepository.getVoucherUsageHistory()
        val totalSaved = MembershipRepository.formatMoney(MembershipRepository.getTotalSavedAmount())

        if (history.isEmpty()) {
            AppPopupDialog.show(
                context = this,
                title = "Thống Kê Sử Dụng Voucher",
                message = "Bạn chưa sử dụng voucher hạng thành viên nào.\n\nHãy đặt vé và áp dụng mã ưu đãi tại bước Thanh toán để bắt đầu tiết kiệm!"
            )
            return
        }

        val rows = buildList {
            add(PopupRow("Tổng voucher đã dùng", "${history.size} voucher", PopupBadgeStyle.BLUE))
            add(PopupRow("Tổng tiền đã tiết kiệm", totalSaved, PopupBadgeStyle.GREEN))
            history.forEach { record ->
                add(
                    PopupRow(
                        label = "${record.voucherCode} (${record.usedDateText})",
                        value = "-${MembershipRepository.formatMoney(record.savedAmount)}"
                    )
                )
            }
        }

        AppPopupDialog.show(
            context = this,
            title = "Thống Kê Sử Dụng Voucher",
            rows = rows
        )
    }

    private fun showFullMembershipPolicyDialog() {
        val policyText = buildString {
            appendLine("1. Nguyên tắc xét hạng (chu kỳ 06 tháng):")
            appendLine("• Tính theo số chuyến đi hoàn thành thực tế (trạng thái HOAN_THANH và đã đón khách) trong 06 tháng gần nhất.")
            appendLine("• Tài khoản mới từ 0–04 chuyến mặc định Chưa xếp hạng.")
            appendLine("• Tích lũy tối đa 02 vé trên cùng một chuyến xe.")
            appendLine("• Tự động rà soát duy trì / nâng hạng / hạ hạng sau mỗi chu kỳ 06 tháng.")
            appendLine()
            appendLine("2. Quyền lợi 03 hạng thành viên:")
            appendLine("• Hạng Bạc (BAC • 05–11 chuyến): 01 mã giảm 15.000đ/tháng; giữ ghế chờ thanh toán 1 phút.")
            appendLine("• Hạng Vàng (VANG • 12–23 chuyến): 02 mã giảm 20.000đ/tháng; giữ ghế chờ thanh toán 1 phút.")
            appendLine("• Hạng Kim Cương (KIM_CUONG • từ 24 chuyến): 01 mã giảm 50% (tối đa 80.000đ) + 02 mã giảm 20.000đ/tháng; giữ ghế chờ thanh toán 1 phút.")
            appendLine()
            appendLine("3. Điều kiện áp dụng:")
            appendLine("• Mã ưu đãi cấp tự động vào ngày mùng 01 hằng tháng, hiệu lực trong tháng đó (đơn từ 01 vé).")
            append("• Không áp dụng mã giảm giá hạng thành viên vào giai đoạn cao điểm Lễ, Tết.")
        }

        AppPopupDialog.show(
            context = this,
            title = "Chính Sách Hạng Thành Viên",
            message = policyText,
            primaryButtonText = "Đã hiểu"
        )
    }
}
