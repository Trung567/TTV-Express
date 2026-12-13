package com.example.busapp.ui.payment

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.CountDownTimer
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.busapp.R
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.data.model.CreatedTicketDto
import com.example.busapp.data.model.HoldSeatsRequest
import com.example.busapp.data.model.SePayInfoDto
import com.example.busapp.data.model.SePayPrepareRequest
import com.example.busapp.data.model.VoucherOptionDto
import com.example.busapp.databinding.ActivityPaymentBinding
import com.example.busapp.ui.booking.BookingTimeHelper
import com.example.busapp.ui.booking.PaymentAvailability
import com.example.busapp.ui.common.AppPopupDialog
import com.example.busapp.ui.common.PopupBadgeStyle
import com.example.busapp.ui.common.PopupRow
import com.example.busapp.ui.home.RecentSearchRepository
import com.example.busapp.ui.membership.MembershipRepository
import com.example.busapp.ui.notifications.NotificationRepository
import com.example.busapp.ui.ticket.TicketRepository
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.DecimalFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

class PaymentActivity : AppCompatActivity() {

    private enum class VoucherCategory(
        val badgeLabel: String,
        val bgHex: String,
        val textHex: String
    ) {
        MEMBERSHIP("HẠNG THÀNH VIÊN", "#FEE2E2", "#C8102E"),
        NEW_CUSTOMER("KHÁCH MỚI", "#DCFCE7", "#15803D"),
        ORDER_CONDITION("ĐIỀU KIỆN ĐƠN", "#EFF6FF", "#1D4ED8");

        companion object {
            fun fromCode(code: String?): VoucherCategory {
                return when (code?.uppercase(Locale.US)) {
                    "MEMBERSHIP" -> MEMBERSHIP
                    "NEW_CUSTOMER" -> NEW_CUSTOMER
                    else -> ORDER_CONDITION
                }
            }
        }
    }

    private data class PaymentVoucherOption(
        val id: String,
        val code: String,
        val title: String,
        val conditionText: String,
        val category: VoucherCategory,
        val discountAmount: Double,
        val isEligible: Boolean,
        val ineligibleReason: String? = null
    )

    private lateinit var binding: ActivityPaymentBinding

    private var tripId: Int = 0
    private var pickupStopId: Int = -1
    private var dropoffStopId: Int = -1
    private var originalAmount: Double = 0.0
    private var discountAmount: Double = 0.0
    private var selectedVoucher: PaymentVoucherOption? = null
    private var voucherOptions: List<PaymentVoucherOption> = emptyList()
    private val voucherRadios = mutableMapOf<String, RadioButton>()

    private var routeName: String = ""
    private var pickupStop: String = ""
    private var dropoffStop: String = ""
    private var passengerName: String = ""
    private var passengerPhone: String = ""
    private var passengerEmail: String = ""
    private var passengerNote: String = ""
    private var departureTime: String = ""
    private var departureDate: String = ""
    private var holdMinutes: Int = 1
    private var seatCodes = arrayListOf<String>()

    // Trạng thái đơn chờ thanh toán SePay & vòng lặp tự động kiểm tra
    private var currentBookingId: Int? = null
    private var currentBookingCode: String = ""
    private var currentBookingTotal: Double = 0.0
    private var currentSePayInfo: SePayInfoDto? = null
    private var prepareJob: Job? = null
    private var qrLoadJob: Job? = null
    private var pollingJob: Job? = null

    private var paymentCompleted = false
    private var seatsReleased = false
    private var isExpired = false
    private var countDownTimer: CountDownTimer? = null
    private val moneyFormatter = DecimalFormat("#,###")

    private val qrHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPaymentBinding.inflate(layoutInflater)
        setContentView(binding.root)

        tripId = intent.getIntExtra("TRIP_ID", 0)
        pickupStopId = intent.getIntExtra("PICKUP_STOP_ID", -1)
        dropoffStopId = intent.getIntExtra("DROPOFF_STOP_ID", -1)
        originalAmount = intent.getDoubleExtra("TOTAL_AMOUNT", 0.0)
        routeName = intent.getStringExtra("ROUTE_NAME") ?: ""
        pickupStop = intent.getStringExtra("PICKUP_STOP") ?: ""
        dropoffStop = intent.getStringExtra("DROPOFF_STOP") ?: ""
        passengerName = intent.getStringExtra("PASSENGER_NAME") ?: ""
        passengerPhone = intent.getStringExtra("PASSENGER_PHONE") ?: ""
        passengerEmail = intent.getStringExtra("PASSENGER_EMAIL") ?: ""
        passengerNote = intent.getStringExtra("PASSENGER_NOTE") ?: ""
        departureTime = intent.getStringExtra("DEPARTURE_TIME") ?: ""
        departureDate = intent.getStringExtra("DEPARTURE_DATE") ?: ""
        holdMinutes = intent.getIntExtra("HOLD_MINUTES", 1).coerceIn(1, 1)
        seatCodes = intent.getStringArrayListExtra("SEAT_CODES") ?: arrayListOf()

        setupHeader()
        setupCountdown()
        setupPaymentMethods()
        setupCopyActions()
        setupBottomBar()
        binding.btnEnterVoucher.setOnClickListener { showEnterVoucherCodeDialog() }
        updateFinalAmount()
        loadVouchersFromApi()
    }

    private fun setupHeader() {
        binding.tvPayRoute.text = routeName
        binding.btnBack.setOnClickListener { finish() }
    }

    private fun setupCopyActions() {
        binding.rowCopyAccount.setOnClickListener {
            val acc = currentSePayInfo?.account_number.orEmpty()
            if (acc.isNotBlank()) copyToClipboard("Số tài khoản", acc)
        }
        binding.rowCopyContent.setOnClickListener {
            val content = currentSePayInfo?.transfer_content.orEmpty()
            if (content.isNotBlank()) copyToClipboard("Nội dung chuyển khoản", content)
        }
    }

    private fun copyToClipboard(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(this, "Đã sao chép $label: $text", Toast.LENGTH_SHORT).show()
    }

    private fun setupCountdown() {
        countDownTimer?.cancel()
        val paymentStatus = BookingTimeHelper.checkPaymentAvailability(departureDate, departureTime)
        if (paymentStatus !is PaymentAvailability.Available) {
            handlePaymentCutoffExpired(showDialog = true)
            return
        }

        val tierHoldMillis = holdMinutes * 60 * 1000L
        val effectiveDurationMillis = minOf(tierHoldMillis, paymentStatus.millisUntilPaymentCutoff)
        val limitedByDeparture = paymentStatus.millisUntilPaymentCutoff < tierHoldMillis
        val suffix = if (limitedByDeparture) " • Đóng thanh toán trước giờ chạy 20p" else ""

        countDownTimer = object : CountDownTimer(effectiveDurationMillis, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val minutes = (millisUntilFinished / 1000) / 60
                val seconds = (millisUntilFinished / 1000) % 60
                binding.tvPaymentCountdown.text = String.format(
                    Locale.getDefault(),
                    "Thời gian thanh toán còn lại: %02d:%02d%s",
                    minutes,
                    seconds,
                    suffix
                )
            }

            override fun onFinish() {
                handlePaymentCutoffExpired(showDialog = true)
            }
        }.start()
    }

    private fun cancelPendingBookingAndReleaseSeatsAsync() {
        if (paymentCompleted || seatsReleased) return
        seatsReleased = true
        val appCtx = applicationContext
        val bookingIdToCancel = currentBookingId
        val tId = tripId
        val seats = seatCodes.toList()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val api = RetrofitClient.getInstance(appCtx)
                if (bookingIdToCancel != null && bookingIdToCancel > 0) {
                    api.cancelPendingSePayBooking(bookingIdToCancel)
                }
                if (tId > 0 && seats.isNotEmpty()) {
                    api.releaseSeats(tId, HoldSeatsRequest(seats))
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun handlePaymentCutoffExpired(showDialog: Boolean) {
        isExpired = true
        countDownTimer?.cancel()
        pollingJob?.cancel()
        cancelPendingBookingAndReleaseSeatsAsync()
        binding.tvPaymentCountdown.text =
            "Đã quá hạn thanh toán • Ghế giữ đã trả về trống"
        binding.pbAutoCheck.visibility = View.GONE
        binding.tvPaymentAutoStatus.text = "Phiên thanh toán đã hết hạn"
        binding.tvPaymentAutoStatus.setTextColor(Color.parseColor("#B91C1C"))
        binding.layoutAutoCheckBanner.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FEE2E2"))
        binding.btnPayNow.isEnabled = false
        binding.btnPayNow.text = "ĐÃ QUÁ HẠN"
        binding.btnPayNow.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#94A3B8"))

        if (showDialog && !isFinishing) {
            AppPopupDialog.show(
                context = this,
                title = "Đã Quá Thời Hạn Thanh Toán",
                rows = listOf(
                    PopupRow(
                        label = "Ghế đã trả về trống",
                        value = seatCodes.joinToString(", "),
                        badge = PopupBadgeStyle.RED
                    )
                ),
                message = "Phiên giữ chỗ đã hết thời hạn thanh toán. Tất cả các ghế đang giữ đã tự động chuyển về trạng thái ghế trống.",
                onCloseClick = { finish() },
                cancelable = false
            )
        }
    }

    private fun loadVouchersFromApi() {
        binding.tvVoucherStatusBanner.text = "Đang kiểm tra voucher khả dụng cho đơn hàng..."
        val isoDate = RecentSearchRepository.parseDisplayDateToIso(departureDate)

        lifecycleScope.launch {
            try {
                val response = RetrofitClient.getInstance(this@PaymentActivity).getAvailableVouchers(
                    orderAmount = originalAmount,
                    seatCount = seatCodes.size.coerceAtLeast(1),
                    departureDate = isoDate
                )
                if (response.isSuccessful && response.body()?.success == true) {
                    val dtos: List<VoucherOptionDto> = response.body()?.data?.vouchers.orEmpty()
                    voucherOptions = dtos.map { dto ->
                        PaymentVoucherOption(
                            id = dto.id,
                            code = dto.code,
                            title = dto.title,
                            conditionText = dto.condition_text,
                            category = VoucherCategory.fromCode(dto.category),
                            discountAmount = dto.discount_amount,
                            isEligible = dto.is_eligible,
                            ineligibleReason = dto.ineligible_reason
                        )
                    }
                    renderVoucherCards()
                } else {
                    voucherOptions = emptyList()
                    renderVoucherCards()
                }
            } catch (_: Exception) {
                voucherOptions = emptyList()
                renderVoucherCards()
            }
        }
    }

    private fun renderVoucherCards() {
        binding.llPaymentVouchersRow.removeAllViews()
        voucherRadios.clear()

        val bestEligible = voucherOptions.firstOrNull { it.isEligible }
        selectedVoucher = bestEligible
        discountAmount = bestEligible?.discountAmount ?: 0.0

        val density = resources.displayMetrics.density
        val cardWidth = (248 * density).toInt()
        val cardMarginEnd = (10 * density).toInt()
        val cardPad = (12 * density).toInt()

        voucherOptions.forEach { voucher ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_rounded_card)
                elevation = 2 * density
                alpha = if (voucher.isEligible) 1f else 0.62f
                setPadding(cardPad, cardPad, cardPad, cardPad)
                layoutParams = LinearLayout.LayoutParams(
                    cardWidth,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = cardMarginEnd
                }
                isClickable = true
                isFocusable = true
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val tvTag = TextView(this).apply {
                text = "${voucher.category.badgeLabel} • ${voucher.code}"
                setTextColor(Color.parseColor(voucher.category.textHex))
                textSize = 10f
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setBackgroundResource(R.drawable.bg_rounded_card)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor(voucher.category.bgHex))
                setPadding(
                    (7 * density).toInt(),
                    (2 * density).toInt(),
                    (7 * density).toInt(),
                    (2 * density).toInt()
                )
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (4 * density).toInt()
                }
            }

            val rb = RadioButton(this).apply {
                isChecked = selectedVoucher?.id == voucher.id
                isEnabled = voucher.isEligible
            }
            voucherRadios[voucher.id] = rb

            topRow.addView(tvTag)
            topRow.addView(rb)

            val tvTitle = TextView(this).apply {
                text = voucher.title
                setTextColor(
                    if (voucher.isEligible) {
                        ContextCompat.getColor(this@PaymentActivity, R.color.primary_red)
                    } else {
                        Color.parseColor("#64748B")
                    }
                )
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, (4 * density).toInt(), 0, 0)
            }

            val tvCondition = TextView(this).apply {
                text = voucher.conditionText
                setTextColor(ContextCompat.getColor(this@PaymentActivity, R.color.text_secondary))
                textSize = 11.5f
                minLines = 2
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, (2 * density).toInt(), 0, 0)
            }

            val tvStatus = TextView(this).apply {
                if (voucher.isEligible) {
                    text = "Đủ điều kiện • Giảm ${moneyFormatter.format(voucher.discountAmount)}đ"
                    setTextColor(Color.parseColor("#15803D"))
                } else {
                    text = voucher.ineligibleReason ?: "Chưa đủ điều kiện áp dụng"
                    setTextColor(Color.parseColor("#B45309"))
                }
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, (4 * density).toInt(), 0, 0)
            }

            val onSelectClick = {
                if (paymentCompleted || isExpired) {
                    // Đã thanh toán hoặc hết hạn thì không đổi voucher
                } else if (!voucher.isEligible) {
                    Toast.makeText(
                        this,
                        voucher.ineligibleReason ?: "Đơn hàng chưa đủ điều kiện áp dụng mã ${voucher.code}",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    if (selectedVoucher?.id == voucher.id) {
                        selectedVoucher = null
                        discountAmount = 0.0
                        Toast.makeText(this, "Đã bỏ chọn mã ${voucher.code}", Toast.LENGTH_SHORT).show()
                    } else {
                        selectedVoucher = voucher
                        discountAmount = voucher.discountAmount
                        Toast.makeText(
                            this,
                            "Đã áp dụng mã ${voucher.code} (-${moneyFormatter.format(discountAmount)}đ)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    syncVoucherSelectionUI(syncQrWithServer = true)
                }
            }

            card.setOnClickListener { onSelectClick() }
            rb.setOnClickListener { onSelectClick() }

            card.addView(topRow)
            card.addView(tvTitle)
            card.addView(tvCondition)
            card.addView(tvStatus)
            binding.llPaymentVouchersRow.addView(card)
        }

        syncVoucherSelectionUI(syncQrWithServer = true)
    }

    private fun syncVoucherSelectionUI(syncQrWithServer: Boolean) {
        voucherRadios.forEach { (id, radio) ->
            radio.isChecked = (selectedVoucher?.id == id)
        }

        val eligibleCount = voucherOptions.count { it.isEligible }
        val chosen = selectedVoucher
        if (chosen != null) {
            binding.tvVoucherStatusBanner.text =
                "Đang áp dụng mã ${chosen.code} (${chosen.category.badgeLabel}) • Tiết kiệm ${moneyFormatter.format(discountAmount)}đ"
            binding.tvVoucherStatusBanner.setTextColor(Color.parseColor("#15803D"))
            binding.tvVoucherStatusBanner.backgroundTintList =
                ColorStateList.valueOf(Color.parseColor("#DCFCE7"))
        } else if (eligibleCount > 0) {
            binding.tvVoucherStatusBanner.text =
                "Có $eligibleCount voucher đủ điều kiện cho đơn hàng này • Chạm vào thẻ để áp dụng"
            binding.tvVoucherStatusBanner.setTextColor(ContextCompat.getColor(this, R.color.primary_red))
            binding.tvVoucherStatusBanner.backgroundTintList =
                ContextCompat.getColorStateList(this, R.color.primary_red_light)
        } else {
            binding.tvVoucherStatusBanner.text =
                "Hiện chưa có voucher đủ điều kiện cho đơn hàng này"
            binding.tvVoucherStatusBanner.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            binding.tvVoucherStatusBanner.backgroundTintList =
                ColorStateList.valueOf(Color.parseColor("#F1F5F9"))
        }

        updateFinalAmount()
        if (syncQrWithServer && !isExpired && !paymentCompleted) {
            prepareSePayBookingAndQr()
        }
    }

    private fun showEnterVoucherCodeDialog() {
        if (paymentCompleted || isExpired) return
        val density = resources.displayMetrics.density
        val input = EditText(this).apply {
            hint = "VD: VANG20K1, KHACHMOI20, DON100K, DI2VE15"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setSingleLine(true)
            setTextColor(ContextCompat.getColor(this@PaymentActivity, R.color.text_primary))
            setHintTextColor(Color.parseColor("#94A3B8"))
            setBackgroundResource(R.drawable.bg_auth_input_card)
            setPadding(
                (14 * density).toInt(),
                (12 * density).toInt(),
                (14 * density).toInt(),
                (12 * density).toInt()
            )
            textSize = 14f
        }

        AppPopupDialog.show(
            context = this,
            title = "Nhập Mã Giảm Giá",
            subtitle = "Hỗ trợ mã hạng thành viên, khách mới và ưu đãi theo đơn hàng",
            customView = input,
            primaryButtonText = "Áp dụng",
            onPrimaryClick = {
                val entered = input.text.toString().trim().uppercase(Locale.getDefault())
                if (entered.isEmpty()) {
                    Toast.makeText(this, "Vui lòng nhập mã giảm giá", Toast.LENGTH_SHORT).show()
                    return@show
                }
                val match = voucherOptions.firstOrNull { it.code.equals(entered, ignoreCase = true) }
                when {
                    match == null -> {
                        Toast.makeText(this, "Mã \"$entered\" không tồn tại hoặc đã hết hạn", Toast.LENGTH_SHORT).show()
                    }
                    !match.isEligible -> {
                        Toast.makeText(
                            this,
                            match.ineligibleReason ?: "Đơn hàng chưa đủ điều kiện áp dụng mã $entered",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    else -> {
                        selectedVoucher = match
                        discountAmount = match.discountAmount
                        syncVoucherSelectionUI(syncQrWithServer = true)
                        Toast.makeText(
                            this,
                            "Áp dụng thành công mã ${match.code} (-${moneyFormatter.format(discountAmount)}đ)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            secondaryButtonText = "Đóng"
        )
    }

    private fun setupPaymentMethods() {
        binding.optionVietqr.setBackgroundResource(R.color.primary_red_light)
        binding.rbMethodVietqr.isChecked = true
        binding.layoutVietqrCodeBox.visibility = View.VISIBLE
    }

    /**
     * Khởi tạo (hoặc cập nhật khi đổi voucher) đơn PENDING_PAYMENT trên Backend
     * để lấy mã VietQR SePay đúng số tiền & bắt đầu vòng lặp tự động kiểm tra giao dịch.
     */
    private fun prepareSePayBookingAndQr() {
        prepareJob?.cancel()
        prepareJob = lifecycleScope.launch {
            binding.pbQrLoading.visibility = View.VISIBLE
            binding.pbAutoCheck.visibility = View.VISIBLE
            binding.tvPaymentAutoStatus.text = if (currentBookingId == null) {
                "Đang tạo mã VietQR chuyển khoản..."
            } else {
                "Đang cập nhật mã VietQR theo số tiền mới..."
            }
            binding.tvPaymentAutoStatus.setTextColor(Color.parseColor("#1D4ED8"))
            binding.layoutAutoCheckBanner.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#EFF6FF"))

            try {
                val api = RetrofitClient.getInstance(this@PaymentActivity)
                val resp = api.prepareSePayPayment(
                    SePayPrepareRequest(
                        booking_id = currentBookingId,
                        trip_id = tripId,
                        pickup_stop_id = pickupStopId.takeIf { it > 0 },
                        dropoff_stop_id = dropoffStopId.takeIf { it > 0 },
                        seat_codes = seatCodes,
                        passenger_name = passengerName,
                        passenger_phone = passengerPhone,
                        passenger_email = passengerEmail.ifBlank { null },
                        passenger_note = passengerNote.ifBlank { null },
                        voucher_code = selectedVoucher?.code
                    )
                )

                if (!resp.isSuccessful || resp.body()?.success != true || resp.body()?.data == null) {
                    val errMsg = RetrofitClient.extractErrorMessage(resp, "Không thể khởi tạo mã QR thanh toán")
                    binding.pbQrLoading.visibility = View.GONE
                    binding.pbAutoCheck.visibility = View.GONE
                    binding.tvPaymentAutoStatus.text = errMsg
                    binding.tvPaymentAutoStatus.setTextColor(Color.parseColor("#B91C1C"))
                    binding.layoutAutoCheckBanner.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FEE2E2"))
                    Toast.makeText(this@PaymentActivity, errMsg, Toast.LENGTH_LONG).show()
                    return@launch
                }

                val data = resp.body()!!.data!!
                currentBookingId = data.booking.id
                currentBookingCode = data.booking.booking_code
                currentBookingTotal = data.booking.total_amount
                currentSePayInfo = data.sepay

                // Đồng bộ số tiền chính xác từ server
                discountAmount = data.booking.discount_amount
                updateFinalAmount()
                bindSePayInfoUI(data.sepay)

                // Nếu tổng tiền = 0đ (voucher giảm 100%) -> đã CONFIRMED ngay
                if (data.booking.status.equals("CONFIRMED", ignoreCase = true)) {
                    handlePaymentConfirmed(
                        bookingCode = data.booking.booking_code,
                        totalAmount = data.booking.total_amount,
                        tickets = data.tickets.orEmpty()
                    )
                    return@launch
                }

                // Tải ảnh VietQR thật từ https://vietqr.app/img?...
                loadVietQrImage(data.sepay.qr_url, data.sepay.transfer_content)

                // Bắt đầu tự động kiểm tra giao dịch mỗi 3 giây
                binding.pbAutoCheck.visibility = View.VISIBLE
                binding.tvPaymentAutoStatus.text = "Đang tự động kiểm tra chuyển khoản..."
                startAutoPollingPaymentStatus()
            } catch (e: Exception) {
                binding.pbQrLoading.visibility = View.GONE
                binding.pbAutoCheck.visibility = View.GONE
                binding.tvPaymentAutoStatus.text = "Lỗi kết nối máy chủ. Bấm Kiểm tra ngay để thử lại."
                binding.tvPaymentAutoStatus.setTextColor(Color.parseColor("#B91C1C"))
                binding.layoutAutoCheckBanner.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FEE2E2"))
            }
        }
    }

    private fun bindSePayInfoUI(info: SePayInfoDto) {
        binding.tvSepayBank.text = info.bank_code
        binding.tvSepayAccount.text = info.account_number
        binding.tvSepayAccountName.text = info.account_name
        binding.tvSepayAmount.text = "${moneyFormatter.format(info.amount)} đ"
        binding.tvSepayContent.text = info.transfer_content
    }

    private fun loadVietQrImage(qrUrl: String, fallbackContent: String) {
        qrLoadJob?.cancel()
        qrLoadJob = lifecycleScope.launch {
            binding.pbQrLoading.visibility = View.VISIBLE
            val bitmap: Bitmap? = withContext(Dispatchers.IO) {
                try {
                    val req = Request.Builder().url(qrUrl).build()
                    qrHttpClient.newCall(req).execute().use { response ->
                        if (response.isSuccessful) {
                            response.body?.byteStream()?.use { stream ->
                                BitmapFactory.decodeStream(stream)
                            }
                        } else {
                            null
                        }
                    }
                } catch (_: Exception) {
                    null
                }
            }

            if (isFinishing || isDestroyed) return@launch
            binding.pbQrLoading.visibility = View.GONE

            if (bitmap != null) {
                binding.ivDynamicVietqr.setImageBitmap(bitmap)
            } else {
                // Dự phòng nếu máy ảo không có mạng ra vietqr.app
                try {
                    val fallbackBmp = BarcodeEncoder().encodeBitmap(
                        qrUrl.ifBlank { fallbackContent },
                        BarcodeFormat.QR_CODE,
                        420,
                        420
                    )
                    binding.ivDynamicVietqr.setImageBitmap(fallbackBmp)
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * Tự động kiểm tra trạng thái chuyển khoản qua SePay API (Backend) mỗi 3 giây.
     * Ngay khi phát hiện đã chuyển khoản đủ -> tự động chuyển sang màn hình Thành công.
     */
    private fun startAutoPollingPaymentStatus() {
        pollingJob?.cancel()
        pollingJob = lifecycleScope.launch {
            while (isActive && !paymentCompleted && !isExpired && !isFinishing) {
                delay(3000L)
                val bId = currentBookingId ?: continue
                checkPaymentStatusOnce(bookingId = bId, forceRefresh = false, showNotYetToast = false)
            }
        }
    }

    private suspend fun checkPaymentStatusOnce(
        bookingId: Int,
        forceRefresh: Boolean,
        showNotYetToast: Boolean
    ) {
        if (paymentCompleted || isExpired || isFinishing) return
        try {
            val api = RetrofitClient.getInstance(this@PaymentActivity)
            val resp = api.getSePayBookingStatus(
                bookingId = bookingId,
                force = if (forceRefresh) 1 else null
            )
            if (!resp.isSuccessful || resp.body()?.success != true || resp.body()?.data == null) {
                if (showNotYetToast) {
                    Toast.makeText(
                        this@PaymentActivity,
                        "Không kiểm tra được trạng thái lúc này, hệ thống sẽ tự thử lại.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                return
            }

            val data = resp.body()!!.data!!
            if (data.is_paid || data.status.equals("CONFIRMED", ignoreCase = true)) {
                handlePaymentConfirmed(
                    bookingCode = data.booking_code,
                    totalAmount = data.total_amount,
                    tickets = data.tickets.orEmpty()
                )
            } else if (data.status.equals("CANCELLED", ignoreCase = true)) {
                handlePaymentCutoffExpired(showDialog = false)
            } else if (showNotYetToast) {
                Toast.makeText(
                    this@PaymentActivity,
                    "Chưa thấy giao dịch ${data.booking_code} về tài khoản. Hệ thống vẫn đang tự động kiểm tra mỗi 3 giây.",
                    Toast.LENGTH_LONG
                ).show()
            }
        } catch (_: Exception) {
            if (showNotYetToast) {
                Toast.makeText(
                    this@PaymentActivity,
                    "Đang kết nối lại máy chủ để kiểm tra giao dịch...",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private suspend fun handlePaymentConfirmed(
        bookingCode: String,
        totalAmount: Double,
        tickets: List<CreatedTicketDto>
    ) {
        if (paymentCompleted) return
        paymentCompleted = true
        countDownTimer?.cancel()
        pollingJob?.cancel()
        prepareJob?.cancel()

        binding.pbAutoCheck.visibility = View.GONE
        binding.tvPaymentAutoStatus.text = "✔ Đã nhận chuyển khoản! Đang xuất vé..."
        binding.tvPaymentAutoStatus.setTextColor(Color.parseColor("#15803D"))
        binding.layoutAutoCheckBanner.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#DCFCE7"))
        binding.btnPayNow.isEnabled = false
        binding.btnPayNow.text = "ĐÃ THANH TOÁN"

        // Đồng bộ lại dữ liệu thật từ DB trước khi chuyển màn hình
        try {
            TicketRepository.refreshFromApi(this@PaymentActivity)
            NotificationRepository.refreshFromApi(this@PaymentActivity)
            MembershipRepository.refreshFromApi(this@PaymentActivity)
        } catch (_: Exception) {
        }

        val firstQrData = tickets.firstOrNull()?.qr_code_data
        val intent = Intent(this@PaymentActivity, PaymentSuccessActivity::class.java).apply {
            putExtra("BOOKING_CODE", bookingCode)
            putExtra("TOTAL_AMOUNT", totalAmount)
            putExtra("PAYMENT_METHOD", "Chuyển khoản VietQR (SePay)")
            putExtra("ROUTE_NAME", routeName)
            putExtra("PICKUP_STOP", pickupStop)
            putExtra("DROPOFF_STOP", dropoffStop)
            putExtra("PASSENGER_NAME", passengerName)
            putExtra("PASSENGER_PHONE", passengerPhone)
            putExtra("PASSENGER_EMAIL", passengerEmail)
            putExtra("DEPARTURE_TIME", departureTime)
            putExtra("DEPARTURE_DATE", departureDate)
            putExtra("QR_DATA", firstQrData)
            putStringArrayListExtra("SEAT_CODES", seatCodes)
        }
        startActivity(intent)
        finish()
    }

    private fun updateFinalAmount() {
        val finalAmount = (originalAmount - discountAmount).coerceAtLeast(0.0)
        binding.tvFinalAmount.text = if (discountAmount > 0.0) {
            "${moneyFormatter.format(finalAmount)} đ\n(-${moneyFormatter.format(discountAmount)}đ)"
        } else {
            "${moneyFormatter.format(finalAmount)} đ"
        }
    }

    private fun setupBottomBar() {
        binding.btnPayNow.text = "KIỂM TRA NGAY"
        binding.btnPayNow.setOnClickListener {
            if (paymentCompleted) return@setOnClickListener
            if (BookingTimeHelper.checkPaymentAvailability(departureDate, departureTime) !is PaymentAvailability.Available) {
                handlePaymentCutoffExpired(showDialog = true)
                return@setOnClickListener
            }

            val bId = currentBookingId
            if (bId == null) {
                prepareSePayBookingAndQr()
                return@setOnClickListener
            }

            binding.btnPayNow.isEnabled = false
            binding.btnPayNow.text = "ĐANG KIỂM TRA..."
            lifecycleScope.launch {
                checkPaymentStatusOnce(bookingId = bId, forceRefresh = true, showNotYetToast = true)
                if (!paymentCompleted && !isExpired) {
                    binding.btnPayNow.isEnabled = true
                    binding.btnPayNow.text = "KIỂM TRA NGAY"
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        countDownTimer?.cancel()
        pollingJob?.cancel()
        prepareJob?.cancel()
        qrLoadJob?.cancel()
        if (isFinishing && !paymentCompleted) {
            cancelPendingBookingAndReleaseSeatsAsync()
        }
    }
}
