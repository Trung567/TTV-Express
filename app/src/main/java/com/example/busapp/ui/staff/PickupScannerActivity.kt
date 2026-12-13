package com.example.busapp.ui.staff

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.databinding.ActivityPickupScannerBinding
import com.example.busapp.ui.driver.DriverPassenger
import com.example.busapp.ui.driver.DriverScheduleRepository
import com.google.zxing.BarcodeFormat
import com.google.zxing.ResultPoint
import com.google.zxing.client.android.BeepManager
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PickupScannerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPickupScannerBinding
    private lateinit var beepManager: BeepManager

    private var isProcessingQr = false
    private var isResultVisible = false
    private var isTorchOn = false

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            binding.layoutCameraPermission.visibility = View.GONE
            binding.tvCameraHint.visibility = View.VISIBLE
            startLiveQrScanning()
        } else {
            binding.layoutCameraPermission.visibility = View.VISIBLE
            binding.tvCameraHint.visibility = View.GONE
            Toast.makeText(
                this,
                "Vui lòng cấp quyền Camera để quét mã QR vé của khách hàng.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val barcodeCallback = object : BarcodeCallback {
        override fun barcodeResult(result: BarcodeResult?) {
            val rawContent = result?.text?.trim().orEmpty()
            if (rawContent.isEmpty() || isProcessingQr) return

            isProcessingQr = true
            binding.barcodeScanner.pause()
            try {
                beepManager.playBeepSoundAndVibrate()
            } catch (_: Exception) {
            }
            handleScannedQrContent(rawContent)
        }

        override fun possibleResultPoints(resultPoints: MutableList<ResultPoint>?) = Unit
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPickupScannerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        beepManager = BeepManager(this)

        binding.barcodeScanner.barcodeView.decoderFactory =
            DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE))
        binding.barcodeScanner.setStatusText("")

        binding.btnPickupBack.setOnClickListener { finish() }
        binding.btnGrantCamera.setOnClickListener { requestCameraPermission() }
        binding.btnScanNext.setOnClickListener { resumeNextScan() }
        binding.btnToggleTorch.setOnClickListener { toggleTorch() }

        if (hasCameraPermission()) {
            binding.layoutCameraPermission.visibility = View.GONE
            binding.tvCameraHint.visibility = View.VISIBLE
            startLiveQrScanning()
        } else {
            binding.layoutCameraPermission.visibility = View.VISIBLE
            binding.tvCameraHint.visibility = View.GONE
            requestCameraPermission()
        }
    }

    override fun onResume() {
        super.onResume()
        if (hasCameraPermission() && !isProcessingQr && !isResultVisible) {
            binding.layoutCameraPermission.visibility = View.GONE
            binding.tvCameraHint.visibility = View.VISIBLE
            startLiveQrScanning()
        }
    }

    override fun onPause() {
        super.onPause()
        if (isTorchOn) {
            isTorchOn = false
            binding.barcodeScanner.setTorchOff()
            binding.btnToggleTorch.text = "Bật đèn"
        }
        binding.barcodeScanner.pause()
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestCameraPermission() {
        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun startLiveQrScanning() {
        binding.barcodeScanner.decodeSingle(barcodeCallback)
        binding.barcodeScanner.resume()
    }

    private fun resumeNextScan() {
        isResultVisible = false
        isProcessingQr = false
        binding.cardPassengerResult.visibility = View.GONE
        binding.tvCameraHint.visibility = View.VISIBLE
        if (hasCameraPermission()) {
            startLiveQrScanning()
        } else {
            requestCameraPermission()
        }
    }

    private fun toggleTorch() {
        if (!hasCameraPermission()) return
        isTorchOn = !isTorchOn
        if (isTorchOn) {
            binding.barcodeScanner.setTorchOn()
            binding.btnToggleTorch.text = "Tắt đèn"
        } else {
            binding.barcodeScanner.setTorchOff()
            binding.btnToggleTorch.text = "Bật đèn"
        }
    }

    private fun handleScannedQrContent(rawContent: String) {
        var qrQuery = rawContent
        var phoneQuery: String? = null

        if (rawContent.startsWith("{")) {
            try {
                val json = JSONObject(rawContent)
                val booking = json.optString("booking", "").trim()
                val code = json.optString("code", "").trim()
                val phone = json.optString("phone", "").trim()
                if (booking.isNotEmpty()) {
                    qrQuery = booking
                } else if (code.isNotEmpty()) {
                    qrQuery = code
                }
                if (phone.isNotEmpty()) phoneQuery = phone
            } catch (_: Exception) {
            }
        } else if (rawContent.startsWith("TICKET|", ignoreCase = true)) {
            val parts = rawContent.split("|")
            val code = parts.getOrNull(1)?.trim().orEmpty()
            if (code.isNotEmpty()) qrQuery = code
        }

        binding.layoutScanLoading.visibility = View.VISIBLE
        binding.tvCameraHint.visibility = View.GONE

        lifecycleScope.launch {
            try {
                val api = RetrofitClient.getInstance(this@PickupScannerActivity)
                val response = api.searchTickets(
                    phone = phoneQuery,
                    qrCode = qrQuery,
                    tripId = null
                )

                val tickets = if (response.isSuccessful && response.body()?.success == true) {
                    response.body()?.data.orEmpty()
                } else {
                    emptyList()
                }

                if (tickets.isEmpty()) {
                    showResultCard(
                        badgeText = "MÃ QR KHÔNG HỢP LỆ",
                        badgeTextColor = "#B91C1C",
                        badgeBgColor = "#FEE2E2",
                        ticketCode = qrQuery.take(24),
                        passengerName = "Không tìm thấy vé hợp lệ trên hệ thống",
                        passengerPhone = "Nội dung QR: $rawContent",
                        routeAndSeat = "Vui lòng kiểm tra lại mã QR vé của khách hàng",
                        buttonText = "QUÉT LẠI MÃ QR"
                    )
                    return@launch
                }

                val first = tickets.first()
                val allSeats = tickets.flatMap { it.allSeats() }.distinct()
                val alreadyPickedUp = tickets.all { it.is_picked_up }
                val isCancelled = first.ticket_status.contains("HỦY", ignoreCase = true) ||
                    first.ticket_status.contains("HUỶ", ignoreCase = true)

                val seatDisplay = allSeats.joinToString(", ").ifBlank { "--" }
                val pickupStop = first.pickup_stop_name.ifBlank { first.origin }
                val dropoffStop = first.dropoff_stop_name.ifBlank { first.destination }
                val routeInfo = "Tuyến: ${first.route_name} • ${first.departure_time}\n" +
                    "Ghế (${allSeats.size}): $seatDisplay • Điểm đón: $pickupStop"

                if (isCancelled) {
                    showResultCard(
                        badgeText = "VÉ ĐÃ HỦY - KHÔNG HỢP LỆ",
                        badgeTextColor = "#B91C1C",
                        badgeBgColor = "#FEE2E2",
                        ticketCode = first.booking_code,
                        passengerName = "Khách hàng: ${first.passenger_name ?: "Hành khách"}",
                        passengerPhone = "Số điện thoại: ${first.passenger_phone ?: "--"}",
                        routeAndSeat = routeInfo,
                        buttonText = "QUÉT MÃ QR TIẾP THEO"
                    )
                    return@launch
                }

                // Tự động soát vé toàn bộ ghế của đơn này lên backend
                val unpickedTickets = tickets.filter { !it.is_picked_up }
                var allMarkedOk = true
                for (t in unpickedTickets) {
                    try {
                        val markResp = api.markPickedUp(t.ticket_id)
                        if (!markResp.isSuccessful || markResp.body()?.success != true) {
                            allMarkedOk = false
                        }
                    } catch (_: Exception) {
                        allMarkedOk = false
                    }
                }

                val checkedInTimeText = first.picked_up_at?.takeIf { it.isNotBlank() }
                    ?: SimpleDateFormat("HH:mm • dd/MM/yyyy", Locale.getDefault()).format(Date())

                // Đồng bộ ngay ghế đã soát cho đúng ca xe đó trong bộ nhớ & tải lại lịch phân công
                if (first.trip_id > 0 && allSeats.isNotEmpty()) {
                    val passengerInfo = DriverPassenger(
                        bookingId = first.booking_id,
                        seatCodes = allSeats,
                        name = first.passenger_name ?: "Hành khách",
                        phone = first.passenger_phone ?: "--",
                        pickupPoint = pickupStop,
                        dropoffPoint = dropoffStop,
                        note = "Vé ${first.booking_code}",
                        isPickedUp = true,
                        pickedUpAt = checkedInTimeText,
                        isDroppedOff = first.is_dropped_off,
                        droppedOffAt = first.dropped_off_at
                    )
                    DriverScheduleRepository.markSeatsInspected(
                        shiftId = first.trip_id.toString(),
                        seatCodes = allSeats,
                        passenger = passengerInfo
                    )
                }
                DriverScheduleRepository.refreshFromApi(this@PickupScannerActivity)

                val statusBadge = when {
                    alreadyPickedUp -> "✓ VÉ ĐÃ ĐƯỢC SOÁT TRƯỚC ĐÓ"
                    allMarkedOk -> "✓ ĐÃ SOÁT VÉ THÀNH CÔNG"
                    else -> "✓ ĐÃ ĐÁNH DẤU SOÁT VÉ"
                }

                val detailedRouteInfo = "$routeInfo\nThời gian soát vé (lên xe): $checkedInTimeText"

                showResultCard(
                    badgeText = statusBadge,
                    badgeTextColor = "#15803D",
                    badgeBgColor = "#DCFCE7",
                    ticketCode = first.booking_code,
                    passengerName = "Khách hàng: ${first.passenger_name ?: "Hành khách"}",
                    passengerPhone = "Số điện thoại: ${first.passenger_phone ?: "--"}",
                    routeAndSeat = detailedRouteInfo,
                    buttonText = "QUÉT MÃ QR TIẾP THEO"
                )
            } catch (e: Exception) {
                binding.layoutScanLoading.visibility = View.GONE
                Toast.makeText(
                    this@PickupScannerActivity,
                    "Lỗi kết nối máy chủ khi tra cứu vé: ${e.localizedMessage}",
                    Toast.LENGTH_LONG
                ).show()
                resumeNextScan()
            }
        }
    }

    private fun showResultCard(
        badgeText: String,
        badgeTextColor: String,
        badgeBgColor: String,
        ticketCode: String,
        passengerName: String,
        passengerPhone: String,
        routeAndSeat: String,
        buttonText: String
    ) {
        binding.layoutScanLoading.visibility = View.GONE
        isProcessingQr = false
        isResultVisible = true

        binding.tvPickupStatusBadge.text = badgeText
        binding.tvPickupStatusBadge.setTextColor(Color.parseColor(badgeTextColor))
        binding.tvPickupStatusBadge.backgroundTintList =
            ColorStateList.valueOf(Color.parseColor(badgeBgColor))
        binding.tvTicketCode.text = ticketCode
        binding.tvPassengerName.text = passengerName
        binding.tvPassengerPhone.text = passengerPhone
        binding.tvPickupRouteAndSeat.text = routeAndSeat
        binding.btnScanNext.text = buttonText
        binding.cardPassengerResult.visibility = View.VISIBLE
    }
}
