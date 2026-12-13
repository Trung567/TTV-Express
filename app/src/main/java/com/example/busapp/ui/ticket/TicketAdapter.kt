package com.example.busapp.ui.ticket

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.busapp.R
import com.example.busapp.data.model.Ticket
import com.example.busapp.databinding.ItemTicketBinding
import com.example.busapp.ui.booking.SeatSelectionActivity
import com.example.busapp.ui.common.AppPopupDialog
import com.example.busapp.ui.common.PopupBadgeStyle
import com.example.busapp.ui.common.PopupRow
import com.example.busapp.ui.common.StaffReviewPopupHelper
import com.example.busapp.ui.common.StaffReviewRepository
import com.example.busapp.ui.common.StaffRoleType
import com.google.android.material.bottomsheet.BottomSheetDialog

class TicketAdapter(
    private val tickets: MutableList<Ticket>,
    private val context: Context,
    private val onTicketsChanged: (() -> Unit)? = null
) : RecyclerView.Adapter<TicketAdapter.TicketViewHolder>() {

    class TicketViewHolder(val binding: ItemTicketBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TicketViewHolder {
        val binding = ItemTicketBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return TicketViewHolder(binding)
    }

    override fun onBindViewHolder(holder: TicketViewHolder, position: Int) {
        val ticket = tickets[position]
        val b = holder.binding
        val allSeats = ticket.allSeats()

        b.tvTicketCode.text = "MÃ VÉ: ${ticket.ticket_code}"
        b.tvTicketRoute.text = "${ticket.origin} → ${ticket.destination}"
        b.tvTicketTime.text = "Khởi hành: ${ticket.departure_time} • Xe ${ticket.plate_number}"
        b.tvTicketSeat.text = if (allSeats.size > 1) {
            "Số ghế (${allSeats.size} ghế): ${allSeats.joinToString(", ")}"
        } else {
            "Số ghế: ${ticket.seat_code}"
        }
        b.tvTicketPickup.text = "Đón tại: ${ticket.pickup_stop_name}"
        if (ticket.dropoff_stop_name.isNotBlank()) {
            b.tvTicketDropoff.visibility = View.VISIBLE
            b.tvTicketDropoff.text = "Trả tại: ${ticket.dropoff_stop_name}"
        } else {
            b.tvTicketDropoff.visibility = View.GONE
        }

        // Phân loại 4 trạng thái vé:
        // - Đã đặt: chưa soát vé lên xe -> hiện QR + nút Đổi ghế / Huỷ vé
        // - Đang đi: khách đã được soát vé lên xe -> hiện badge ĐANG ĐI (xanh lá), ẩn QR & nút Đổi ghế / Huỷ vé
        // - Đã đi: phụ xe đã nhấn Đã đến / hoàn thành chuyến -> ẩn QR & Đổi/Huỷ, hiện nút Đánh giá Tài xế & Phụ xe
        // - Đã huỷ: khách huỷ vé -> hiện badge ĐÃ HUỶ, ẩn QR, thời gian & các nút thao tác
        val isCancelled = TicketRepository.isCancelledTicket(ticket)
        val isCompleted = TicketRepository.isCompletedTicket(ticket)
        val isInProgress = TicketRepository.isInProgressTicket(ticket)
        val shouldShowQr = !isCancelled && !isCompleted && !isInProgress

        // Thời gian soát vé (lên xe) & thời gian xuống xe cụ thể
        if (isCancelled) {
            b.llTicketBoardingTimes.visibility = View.GONE
        } else {
            b.llTicketBoardingTimes.visibility = View.VISIBLE
            val pickedAt = ticket.picked_up_at?.trim().orEmpty()
            if (pickedAt.isNotEmpty()) {
                b.tvTicketPickedUpAt.text = pickedAt
                b.tvTicketPickedUpAt.setTextColor(Color.parseColor("#15803D"))
            } else {
                val estPickup = ticket.estimated_pickup_time?.trim().orEmpty()
                b.tvTicketPickedUpAt.text = if (estPickup.isNotEmpty()) {
                    "Chưa soát vé (dự kiến $estPickup)"
                } else {
                    "Chưa soát vé"
                }
                b.tvTicketPickedUpAt.setTextColor(Color.parseColor("#64748B"))
            }

            val droppedAt = ticket.dropped_off_at?.trim().orEmpty()
            if (droppedAt.isNotEmpty()) {
                b.tvTicketDroppedOffAt.text = droppedAt
                b.tvTicketDroppedOffAt.setTextColor(Color.parseColor("#1D4ED8"))
            } else {
                val estDropoff = ticket.estimated_dropoff_time?.trim().orEmpty()
                b.tvTicketDroppedOffAt.text = if (estDropoff.isNotEmpty()) {
                    "Chưa xuống xe (dự kiến $estDropoff)"
                } else {
                    "Chưa xuống xe"
                }
                b.tvTicketDroppedOffAt.setTextColor(Color.parseColor("#64748B"))
            }
        }

        if (isCancelled) {
            b.tvTicketStatus.visibility = View.VISIBLE
            b.tvTicketStatus.text = "ĐÃ HUỶ"
            b.tvTicketStatus.setTextColor(Color.parseColor("#B91C1C"))
            b.tvTicketStatus.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FEE2E2"))
            b.llTicketActions.visibility = View.GONE
            b.llTicketQrContainer.visibility = View.GONE
        } else if (isCompleted) {
            b.tvTicketStatus.visibility = View.GONE
            b.llTicketActions.visibility = View.GONE
            b.llTicketQrContainer.visibility = View.GONE
        } else if (isInProgress) {
            b.tvTicketStatus.visibility = View.VISIBLE
            b.tvTicketStatus.text = "ĐANG ĐI"
            b.tvTicketStatus.setTextColor(Color.parseColor("#15803D"))
            b.tvTicketStatus.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#DCFCE7"))
            b.llTicketActions.visibility = View.GONE
            b.llTicketQrContainer.visibility = View.GONE
        } else {
            b.tvTicketStatus.visibility = View.GONE
            b.llTicketActions.visibility = View.VISIBLE
            b.llTicketQrContainer.visibility = View.VISIBLE
        }

        // Thông tin Tài xế
        val driverName = ticket.driver_name ?: "Chưa phân công"
        b.tvTicketDriverName.text = "Tài xế: $driverName"
        b.tvTicketDriverPhone.text = "SĐT: ${ticket.driver_phone ?: "Đang cập nhật"}"

        // Thông tin Phụ xe
        val assistantName = ticket.assistant_name ?: "Chưa phân công"
        b.tvTicketAssistantName.text = "Phụ xe: $assistantName"
        b.tvTicketAssistantPhone.text = "SĐT: ${ticket.assistant_phone ?: "Đang cập nhật"}"

        // Bấm vào dòng Tài xế / Phụ xe -> xem số chuyến hoàn thành, tỷ lệ xuất bến đúng giờ (Tài xế), đánh giá
        b.rowTicketDriver.setOnClickListener {
            StaffReviewPopupHelper.showStaffProfilePopup(
                context = context,
                roleType = StaffRoleType.DRIVER,
                staffName = driverName,
                staffPhone = ticket.driver_phone,
                staffId = ticket.driver_id
            )
        }
        b.rowTicketAssistant.setOnClickListener {
            StaffReviewPopupHelper.showStaffProfilePopup(
                context = context,
                roleType = StaffRoleType.ASSISTANT,
                staffName = assistantName,
                staffPhone = ticket.assistant_phone,
                staffId = ticket.assistant_id
            )
        }

        val routeDisplay = "${ticket.origin} → ${ticket.destination}"

        when {
            isCompleted -> {
                // Chuyến đã đi: tách biệt nút Đánh giá Tài xế và Phụ xe
                val driverReview = StaffReviewRepository.getCustomerReviewForTicket(
                    ticket.ticket_id,
                    StaffRoleType.DRIVER
                )
                b.ivTicketDriverChevron.visibility = View.GONE
                b.btnCallDriver.visibility = View.VISIBLE
                if (driverReview != null) {
                    b.btnCallDriver.text = "Đã đánh giá ${driverReview.rating}★"
                    b.btnCallDriver.backgroundTintList =
                        ColorStateList.valueOf(Color.parseColor("#16A34A"))
                } else {
                    b.btnCallDriver.text = "Đánh giá"
                    b.btnCallDriver.backgroundTintList =
                        ColorStateList.valueOf(Color.parseColor("#F59E0B"))
                }
                b.btnCallDriver.setOnClickListener {
                    StaffReviewPopupHelper.showSubmitReviewPopup(
                        context = context,
                        ticketId = ticket.ticket_id,
                        roleType = StaffRoleType.DRIVER,
                        staffName = driverName,
                        routeName = routeDisplay
                    ) {
                        val pos = holder.adapterPosition
                        if (pos != RecyclerView.NO_POSITION) {
                            notifyItemChanged(pos)
                        }
                    }
                }

                val assistantReview = StaffReviewRepository.getCustomerReviewForTicket(
                    ticket.ticket_id,
                    StaffRoleType.ASSISTANT
                )
                b.ivTicketAssistantChevron.visibility = View.GONE
                b.btnCallAssistant.visibility = View.VISIBLE
                if (assistantReview != null) {
                    b.btnCallAssistant.text = "Đã đánh giá ${assistantReview.rating}★"
                    b.btnCallAssistant.backgroundTintList =
                        ColorStateList.valueOf(Color.parseColor("#16A34A"))
                } else {
                    b.btnCallAssistant.text = "Đánh giá"
                    b.btnCallAssistant.backgroundTintList =
                        ColorStateList.valueOf(Color.parseColor("#F59E0B"))
                }
                b.btnCallAssistant.setOnClickListener {
                    StaffReviewPopupHelper.showSubmitReviewPopup(
                        context = context,
                        ticketId = ticket.ticket_id,
                        roleType = StaffRoleType.ASSISTANT,
                        staffName = assistantName,
                        routeName = routeDisplay
                    ) {
                        val pos = holder.adapterPosition
                        if (pos != RecyclerView.NO_POSITION) {
                            notifyItemChanged(pos)
                        }
                    }
                }
            }
            else -> {
                // Chuyến đã đặt hoặc đã huỷ: bỏ nút Gọi Tài Xế / Gọi Phụ Xe, hiện mũi tên bấm xem thông tin nhân sự
                b.btnCallDriver.visibility = View.GONE
                b.btnCallAssistant.visibility = View.GONE
                b.ivTicketDriverChevron.visibility = View.VISIBLE
                b.ivTicketAssistantChevron.visibility = View.VISIBLE
            }
        }

        // Ẩn dòng trạng thái dưới mã QR theo yêu cầu
        b.tvPickupStatus.visibility = View.GONE

        // Chỉ tạo & hiển thị mã QR (Bitmap offline từ chuỗi ma_qr) với vé Đã đặt (chưa soát vé)
        if (shouldShowQr) {
            val qrBitmap = QrCodeGenerator.generateQrBitmap(ticket.ma_qr)
            if (qrBitmap != null) {
                b.llTicketQrContainer.visibility = View.VISIBLE
                b.ivTicketQr.setImageBitmap(qrBitmap)
            } else {
                b.ivTicketQr.setImageDrawable(null)
                b.llTicketQrContainer.visibility = View.GONE
            }
        } else {
            b.ivTicketQr.setImageDrawable(null)
            b.llTicketQrContainer.visibility = View.GONE
        }

        // Cập nhật giao diện nút Đổi ghế theo điều kiện (miễn phí 1 lần/ghế & trước giờ chạy >= 4 tiếng)
        val eligibility = TicketRepository.checkSeatExchangeEligibility(ticket)
        val remainingCount = ticket.remainingExchangeableSeats().size
        if (eligibility is SeatExchangeEligibility.Eligible) {
            b.btnExchangeTicket.text = "Đổi ghế"
            b.btnExchangeTicket.backgroundTintList =
                ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
        } else {
            b.btnExchangeTicket.text = when {
                allSeats.size > 1 && remainingCount == 0 -> "Đã đổi (${allSeats.size}/${allSeats.size})"
                allSeats.size <= 1 && ticket.seat_exchange_count >= TicketRepository.MAX_FREE_SEAT_EXCHANGES ->
                    "Đã đổi ghế (1/1)"
                else -> "Đổi ghế"
            }
            b.btnExchangeTicket.backgroundTintList =
                ColorStateList.valueOf(Color.parseColor("#94A3B8"))
        }

        // Đổi ghế:
        // - Nếu đặt nhiều ghế (2..5 ghế): hiển thị toàn bộ danh sách ghế để khách tùy chọn đổi 1 hoặc nhiều ghế.
        // - Nếu đặt 1 ghế: xác nhận đổi ghế trực tiếp.
        b.btnExchangeTicket.setOnClickListener {
            when (val check = TicketRepository.checkSeatExchangeEligibility(ticket)) {
                is SeatExchangeEligibility.Blocked -> {
                    AppPopupDialog.show(
                        context = context,
                        title = check.title,
                        message = check.reason,
                        primaryButtonText = "Đã hiểu"
                    )
                }
                is SeatExchangeEligibility.Eligible -> {
                    if (allSeats.size > 1) {
                        showMultiSeatExchangePicker(ticket, allSeats)
                    } else {
                        showConfirmExchangeDialog(
                            ticket = ticket,
                            selectedOldSeats = allSeats,
                            keptSeats = emptyList()
                        )
                    }
                }
            }
        }

        // Huỷ vé: Yêu cầu khách hàng liên hệ trực tiếp tổng đài nhà xe
        b.btnCancelTicket.setOnClickListener {
            AppPopupDialog.show(
                context = context,
                title = "Liên Hệ Tổng Đài Huỷ Vé",
                rows = listOf(
                    PopupRow("Mã vé", ticket.ticket_code, PopupBadgeStyle.BLUE),
                    PopupRow("Ghế đã đặt", ticket.seat_code),
                    PopupRow("Tuyến xe", "${ticket.origin} → ${ticket.destination}"),
                    PopupRow("Tổng đài 24/7", "1900 6067", PopupBadgeStyle.RED)
                ),
                message = "Để được hỗ trợ huỷ vé và xử lý hoàn tiền nhanh chóng, quý khách vui lòng liên hệ trực tiếp Tổng đài Nhà xe.",
                primaryButtonText = "Gọi tổng đài (1900 6067)",
                onPrimaryClick = {
                    val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:19006067"))
                    context.startActivity(dialIntent)
                }
            )
        }
    }

    /**
     * Hiển thị toàn bộ các ghế đã đặt (vd: cả 5 ghế) để khách tùy chọn đổi 1 hoặc nhiều ghế trong đó.
     */
    private fun showMultiSeatExchangePicker(ticket: Ticket, allSeats: List<String>) {
        val density = context.resources.displayMetrics.density
        val selectedSeats = linkedSetOf<String>()
        val sheet = BottomSheetDialog(context)

        val baseBottomPadding = (24 * density).toInt()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(
                (18 * density).toInt(),
                (14 * density).toInt(),
                (18 * density).toInt(),
                baseBottomPadding
            )
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, baseBottomPadding + navBottom)
            insets
        }

        // Thanh kéo ở đỉnh BottomSheet
        val handle = View(context).apply {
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

        val tvTitle = TextView(context).apply {
            text = "Chọn ghế muốn đổi (${allSeats.size} ghế đã đặt)"
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, (14 * density).toInt())
        }
        root.addView(tvTitle)

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        lateinit var btnContinue: Button
        fun refreshContinueButton() {
            if (selectedSeats.isEmpty()) {
                btnContinue.text = "Chọn ít nhất 1 ghế để đổi"
                btnContinue.isEnabled = false
                btnContinue.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#CBD5E1"))
            } else {
                btnContinue.text =
                    "Tiếp tục đổi ${selectedSeats.size} ghế (${selectedSeats.joinToString(", ")})"
                btnContinue.isEnabled = true
                btnContinue.backgroundTintList =
                    ContextCompat.getColorStateList(context, R.color.primary_red)
            }
        }

        allSeats.forEachIndexed { idx, seatCode ->
            val alreadyExchanged = ticket.isSeatExchanged(seatCode)

            val rowCard = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_rounded_card)
                backgroundTintList = ColorStateList.valueOf(
                    if (alreadyExchanged) Color.parseColor("#F1F5F9") else Color.parseColor("#F8FAFC")
                )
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
                    if (idx < allSeats.lastIndex) bottomMargin = (8 * density).toInt()
                }
            }

            val tvBadge = TextView(context).apply {
                text = seatCode
                setTextColor(if (alreadyExchanged) Color.parseColor("#64748B") else Color.WHITE)
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_rounded_card)
                backgroundTintList = ColorStateList.valueOf(
                    if (alreadyExchanged) Color.parseColor("#E2E8F0")
                    else ContextCompat.getColor(context, R.color.primary_red)
                )
                layoutParams = LinearLayout.LayoutParams(
                    (52 * density).toInt(),
                    (36 * density).toInt()
                )
            }

            val infoCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    marginStart = (12 * density).toInt()
                    marginEnd = (8 * density).toInt()
                }
            }

            val tvSeatTitle = TextView(context).apply {
                text = "Ghế $seatCode"
                setTextColor(
                    if (alreadyExchanged) Color.parseColor("#94A3B8")
                    else ContextCompat.getColor(context, R.color.text_primary)
                )
                textSize = 14.5f
                setTypeface(null, Typeface.BOLD)
            }

            infoCol.addView(tvSeatTitle)
            if (alreadyExchanged) {
                val tvSeatStatus = TextView(context).apply {
                    text = "Đã đổi ghế (1/1)"
                    setTextColor(Color.parseColor("#94A3B8"))
                    textSize = 12f
                }
                infoCol.addView(tvSeatStatus)
            }

            val checkBox = CheckBox(context).apply {
                isEnabled = !alreadyExchanged
                isChecked = false
                isClickable = false
                isFocusable = false
                buttonTintList = ContextCompat.getColorStateList(context, R.color.primary_red)
            }

            rowCard.addView(tvBadge)
            rowCard.addView(infoCol)
            rowCard.addView(checkBox)

            if (!alreadyExchanged) {
                rowCard.isClickable = true
                rowCard.isFocusable = true
                rowCard.setOnClickListener {
                    if (selectedSeats.contains(seatCode)) {
                        selectedSeats.remove(seatCode)
                        checkBox.isChecked = false
                        rowCard.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F8FAFC"))
                    } else {
                        selectedSeats.add(seatCode)
                        checkBox.isChecked = true
                        rowCard.backgroundTintList =
                            ContextCompat.getColorStateList(context, R.color.primary_red_light)
                    }
                    refreshContinueButton()
                }
            }

            listContainer.addView(rowCard)
        }

        scroll.addView(listContainer)
        root.addView(scroll)

        btnContinue = Button(context).apply {
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (48 * density).toInt()
            ).apply {
                topMargin = (14 * density).toInt()
            }
            setOnClickListener {
                if (selectedSeats.isEmpty()) return@setOnClickListener
                val chosenList = allSeats.filter { selectedSeats.contains(it) }
                val keptList = allSeats.filter { !selectedSeats.contains(it) }
                sheet.dismiss()
                showConfirmExchangeDialog(
                    ticket = ticket,
                    selectedOldSeats = chosenList,
                    keptSeats = keptList
                )
            }
        }
        refreshContinueButton()
        root.addView(btnContinue)

        sheet.setContentView(root)
        sheet.show()
    }

    private fun showConfirmExchangeDialog(
        ticket: Ticket,
        selectedOldSeats: List<String>,
        keptSeats: List<String>
    ) {
        val seatsText = selectedOldSeats.joinToString(", ")
        val rows = buildList {
            add(PopupRow("Mã vé", ticket.ticket_code, PopupBadgeStyle.BLUE))
            add(PopupRow("Ghế cần đổi", "${selectedOldSeats.size} ghế ($seatsText)", PopupBadgeStyle.AMBER))
            if (keptSeats.isNotEmpty()) {
                add(PopupRow("Ghế giữ nguyên", keptSeats.joinToString(", "), PopupBadgeStyle.GREEN))
            }
            add(PopupRow("Phí đổi ghế", "Miễn phí (1 lần/ghế)", PopupBadgeStyle.GREEN))
        }

        AppPopupDialog.show(
            context = context,
            title = "Xác Nhận Đổi Ghế",
            rows = rows,
            message = "Ghế $seatsText sẽ tự động giải phóng về trạng thái trống sau khi bạn xác nhận. Điểm đón, điểm trả và thông tin hành khách sẽ được giữ nguyên.",
            primaryButtonText = "Xác nhận đổi ghế",
            onPrimaryClick = {
                Toast.makeText(
                    context,
                    "Đã giải phóng ghế $seatsText về trạng thái trống. Vui lòng chọn ghế mới trên sơ đồ!",
                    Toast.LENGTH_SHORT
                ).show()
                val intent = Intent(context, SeatSelectionActivity::class.java).apply {
                    putExtra(SeatSelectionActivity.EXTRA_IS_EXCHANGE_MODE, true)
                    putExtra(SeatSelectionActivity.EXTRA_TICKET_ID, ticket.ticket_id)
                    putExtra(SeatSelectionActivity.EXTRA_TICKET_CODE, ticket.ticket_code)
                    putExtra(SeatSelectionActivity.EXTRA_BOOKING_CODE, ticket.booking_code)
                    putExtra(SeatSelectionActivity.EXTRA_OLD_SEAT_CODE, selectedOldSeats.first())
                    putStringArrayListExtra(
                        SeatSelectionActivity.EXTRA_OLD_SEAT_CODES,
                        ArrayList(selectedOldSeats)
                    )
                    putStringArrayListExtra(
                        SeatSelectionActivity.EXTRA_KEPT_SEAT_CODES,
                        ArrayList(keptSeats)
                    )
                    putExtra("TRIP_ID", ticket.trip_id)
                    putExtra("TRIP_NAME", "${ticket.origin} → ${ticket.destination}")
                    putExtra("PRICE", ticket.total_amount)
                }
                context.startActivity(intent)
            },
            secondaryButtonText = "Hủy"
        )
    }

    override fun getItemCount(): Int = tickets.size
}
