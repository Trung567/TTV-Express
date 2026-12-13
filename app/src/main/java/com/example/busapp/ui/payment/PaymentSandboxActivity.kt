package com.example.busapp.ui.payment

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.busapp.databinding.ActivityPaymentSandboxBinding
import com.example.busapp.ui.common.AppPopupDialog
import com.example.busapp.ui.common.PopupBadgeStyle
import com.example.busapp.ui.common.PopupRow
import com.example.busapp.ui.ticket.TicketListActivity
import java.text.DecimalFormat

class PaymentSandboxActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPaymentSandboxBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPaymentSandboxBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val seatCodes = intent.getStringArrayListExtra("SEAT_CODES") ?: arrayListOf("A05")
        val totalAmount = intent.getDoubleExtra("TOTAL_AMOUNT", 110000.0)
        val routeName = intent.getStringExtra("ROUTE_NAME") ?: "Nam Định → Hà Nội"
        val pickupStop = intent.getStringExtra("PICKUP_STOP") ?: "14:00 - Bến xe Nam Định"
        val passengerName = intent.getStringExtra("PASSENGER_NAME") ?: "Nguyễn Thiên Trung"
        val passengerPhone = intent.getStringExtra("PASSENGER_PHONE") ?: "0988000005"
        val bookingCode = "BK" + (10000000 + (Math.random() * 89999999).toInt())

        binding.btnPayBack.setOnClickListener { finish() }

        binding.tvPayBookingCode.text = "Mã đơn: $bookingCode"
        binding.tvPayRoute.text = routeName
        binding.tvPaySeats.text = "Ghế " + seatCodes.joinToString(", ")
        binding.tvPayStop.text = pickupStop
        binding.tvPayAmount.text = DecimalFormat("#,### đ").format(totalAmount)

        // Mô phỏng THÀNH CÔNG: Chuyển ghế sang DA_DAT, xuất vé điện tử + QR
        binding.btnSimulateSuccess.setOnClickListener {
            AppPopupDialog.show(
                context = this,
                title = "Thanh Toán Thành Công",
                rows = listOf(
                    PopupRow("Trạng thái ghế", "ĐÃ ĐẶT", PopupBadgeStyle.GREEN),
                    PopupRow("Mã ghế", seatCodes.joinToString(", "), PopupBadgeStyle.BLUE)
                ),
                message = "Giao dịch trực tuyến thành công! Vé điện tử kèm Mã QR và thông tin Tài xế, Phụ xe đã sẵn sàng.",
                primaryButtonText = "Xem vé điện tử & Mã QR",
                onPrimaryClick = {
                    val intent = Intent(this, TicketListActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
                    startActivity(intent)
                    finish()
                },
                showCloseButton = false,
                cancelable = false
            )
        }

        // Mô phỏng THẤT BẠI / HẾT HẠN
        binding.btnSimulateFailure.setOnClickListener {
            AppPopupDialog.show(
                context = this,
                title = "Thanh Toán Thất Bại",
                rows = listOf(
                    PopupRow("Trạng thái ghế", "ĐÃ TRẢ TRỐNG", PopupBadgeStyle.RED)
                ),
                message = "Giao dịch bị hủy hoặc quá thời gian giữ chỗ. Các ghế đã tự động được giải phóng về trạng thái trống theo đúng quy định.",
                primaryButtonText = "Quay lại"
            )
        }
    }
}
