package com.example.busapp.ui.payment

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.busapp.MainActivity
import com.example.busapp.databinding.ActivityPaymentSuccessBinding
import com.example.busapp.ui.ticket.TicketListActivity
import com.example.busapp.ui.ticket.TicketRepository
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import kotlinx.coroutines.launch
import java.text.DecimalFormat

class PaymentSuccessActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPaymentSuccessBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPaymentSuccessBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val bookingCode = intent.getStringExtra("BOOKING_CODE") ?: ""
        val totalAmount = intent.getDoubleExtra("TOTAL_AMOUNT", 0.0)
        val paymentMethod = intent.getStringExtra("PAYMENT_METHOD") ?: "Chuyển khoản VietQR"
        val routeName = intent.getStringExtra("ROUTE_NAME") ?: ""
        val passengerEmail = intent.getStringExtra("PASSENGER_EMAIL") ?: ""
        val departureTime = intent.getStringExtra("DEPARTURE_TIME") ?: ""
        val departureDate = intent.getStringExtra("DEPARTURE_DATE") ?: ""
        val seatCodes = intent.getStringArrayListExtra("SEAT_CODES") ?: arrayListOf()
        val qrData = intent.getStringExtra("QR_DATA")
            ?: "TICKET|$bookingCode|$routeName|${seatCodes.joinToString(",")}|$totalAmount"

        binding.tvSuccessBookingCode.text = bookingCode
        binding.tvSuccessPaymentMethod.text = paymentMethod
        binding.tvSuccessTotalAmount.text = "${DecimalFormat("#,###").format(totalAmount)} đ"
        binding.tvSuccessEmailMsg.text = if (passengerEmail.isNotBlank()) {
            "Thông tin chuyến đi đã được gửi đến email $passengerEmail, bạn hãy kiểm tra nhé!"
        } else {
            "Vé điện tử đã được lưu thành công trong mục Vé của tôi!"
        }

        binding.tvTicketTripName.text = routeName
        binding.tvTicketSeatsTime.text = "Ghế: ${seatCodes.joinToString(", ")} • Khởi hành: $departureTime, $departureDate"

        // Đảm bảo cache vé mới nhất đã đồng bộ từ DB
        lifecycleScope.launch {
            TicketRepository.refreshFromApi(this@PaymentSuccessActivity)
        }

        try {
            val encoder = BarcodeEncoder()
            val bitmap = encoder.encodeBitmap(qrData, BarcodeFormat.QR_CODE, 360, 360)
            binding.ivSuccessTicketQr.setImageBitmap(bitmap)
        } catch (_: Exception) {
        }

        binding.btnSuccessBack.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivity(intent)
            finish()
        }

        binding.btnBackHome.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivity(intent)
            finish()
        }

        binding.btnViewMyTickets.setOnClickListener {
            val intent = Intent(this, TicketListActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            startActivity(intent)
            finish()
        }
    }
}
