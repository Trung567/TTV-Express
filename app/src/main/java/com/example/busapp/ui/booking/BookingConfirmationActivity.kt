package com.example.busapp.ui.booking

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.busapp.R
import com.example.busapp.databinding.ActivityBookingConfirmationBinding
import com.example.busapp.ui.common.AppPopupDialog
import com.example.busapp.ui.common.PopupBadgeStyle
import com.example.busapp.ui.common.PopupRow
import com.example.busapp.ui.payment.PaymentActivity
import java.text.DecimalFormat

class BookingConfirmationActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBookingConfirmationBinding

    private var tripId: Int = 0
    private var baseAmount: Double = 0.0
    private var routeName: String = ""
    private var pickupStopId: Int = -1
    private var dropoffStopId: Int = -1
    private var pickupStop: String = ""
    private var dropoffStop: String = ""
    private var pickupAddress: String = ""
    private var dropoffAddress: String = ""
    private var passengerName: String = ""
    private var passengerPhone: String = ""
    private var passengerEmail: String = ""
    private var passengerNote: String = ""
    private var departureTime: String = ""
    private var departureDate: String = ""
    private var busType: String = "Thường"
    private var holdMinutes: Int = 1
    private var seatCodes = arrayListOf<String>()

    private val moneyFormatter = DecimalFormat("#,###")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBookingConfirmationBinding.inflate(layoutInflater)
        setContentView(binding.root)

        tripId = intent.getIntExtra("TRIP_ID", 0)
        baseAmount = intent.getDoubleExtra("TOTAL_AMOUNT", 0.0)
        routeName = intent.getStringExtra("ROUTE_NAME") ?: ""
        pickupStopId = intent.getIntExtra("PICKUP_STOP_ID", -1)
        dropoffStopId = intent.getIntExtra("DROPOFF_STOP_ID", -1)
        pickupStop = intent.getStringExtra("PICKUP_STOP") ?: ""
        dropoffStop = intent.getStringExtra("DROPOFF_STOP") ?: ""
        pickupAddress = intent.getStringExtra("PICKUP_ADDRESS") ?: ""
        dropoffAddress = intent.getStringExtra("DROPOFF_ADDRESS") ?: ""
        passengerName = intent.getStringExtra("PASSENGER_NAME") ?: ""
        passengerPhone = intent.getStringExtra("PASSENGER_PHONE") ?: ""
        passengerEmail = intent.getStringExtra("PASSENGER_EMAIL") ?: ""
        passengerNote = intent.getStringExtra("PASSENGER_NOTE") ?: ""
        departureTime = intent.getStringExtra("DEPARTURE_TIME") ?: ""
        departureDate = intent.getStringExtra("DEPARTURE_DATE") ?: ""
        busType = intent.getStringExtra("BUS_TYPE") ?: "Thường"
        holdMinutes = intent.getIntExtra("HOLD_MINUTES", 1).coerceIn(1, 1)
        seatCodes = intent.getStringArrayListExtra("SEAT_CODES") ?: arrayListOf()

        setupViews()
        setupListeners()
        updateTotalCalculation()
    }

    private fun setupViews() {
        binding.tvConfirmRoute.text = routeName
        binding.tvConfirmTime.text = "$departureTime • $departureDate"
        binding.tvConfirmBusType.text = busType
        binding.tvTripDateBadge.text = departureDate
        binding.tvConfirmSeatCodes.text = "${seatCodes.size} hành khách • Ghế: ${seatCodes.joinToString(", ")}"

        binding.tvConfirmPickupTimeName.text = pickupStop
        if (pickupAddress.isNotBlank()) {
            binding.tvConfirmPickupAddress.text = pickupAddress
            binding.tvConfirmPickupAddress.visibility = View.VISIBLE
        } else {
            binding.tvConfirmPickupAddress.visibility = View.GONE
        }

        binding.tvConfirmDropoffTimeName.text = dropoffStop
        if (dropoffAddress.isNotBlank()) {
            binding.tvConfirmDropoffAddress.text = dropoffAddress
            binding.tvConfirmDropoffAddress.visibility = View.VISIBLE
        } else {
            binding.tvConfirmDropoffAddress.visibility = View.GONE
        }

        binding.tvContactName.text = passengerName
        binding.tvContactPhone.text = passengerPhone
        binding.tvContactEmail.text = passengerEmail.ifBlank { "Chưa cập nhật" }

        if (passengerNote.isNotEmpty()) {
            binding.tvConfirmNote.text = passengerNote
            binding.tvConfirmNote.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        } else {
            binding.tvConfirmNote.text = "Không có ghi chú"
            binding.tvConfirmNote.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        }

        binding.btnBack.setOnClickListener { finish() }
    }

    private fun setupListeners() {
        binding.btnEditContact.setOnClickListener { finish() }

        binding.btnToPayment.setOnClickListener {
            val paymentCheck = BookingTimeHelper.checkPaymentAvailability(departureDate, departureTime)
            if (paymentCheck !is PaymentAvailability.Available) {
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
                    message = "Khách hàng không thể thanh toán trong vòng ${BookingTimeHelper.MIN_PAYMENT_LEAD_MINUTES} phút trước khi chuyến xe khởi hành. Tất cả các ghế đang giữ đã tự động chuyển về trạng thái ghế trống.",
                    primaryButtonText = "Đã hiểu",
                    onPrimaryClick = { finish() },
                    onCloseClick = { finish() },
                    cancelable = false
                )
                return@setOnClickListener
            }

            val intent = Intent(this, PaymentActivity::class.java).apply {
                putExtra("TRIP_ID", tripId)
                putExtra("TOTAL_AMOUNT", baseAmount)
                putExtra("ROUTE_NAME", routeName)
                putExtra("PICKUP_STOP_ID", pickupStopId)
                putExtra("DROPOFF_STOP_ID", dropoffStopId)
                putExtra("PICKUP_STOP", pickupStop)
                putExtra("DROPOFF_STOP", dropoffStop)
                putExtra("PASSENGER_NAME", passengerName)
                putExtra("PASSENGER_PHONE", passengerPhone)
                putExtra("PASSENGER_EMAIL", passengerEmail)
                putExtra("PASSENGER_NOTE", passengerNote)
                putExtra("DEPARTURE_TIME", departureTime)
                putExtra("DEPARTURE_DATE", departureDate)
                putExtra("HOLD_MINUTES", holdMinutes)
                putStringArrayListExtra("SEAT_CODES", seatCodes)
            }
            startActivity(intent)
        }
    }

    private fun updateTotalCalculation() {
        binding.tvConfirmTotalPrice.text = "${moneyFormatter.format(baseAmount)} đ"
    }
}
