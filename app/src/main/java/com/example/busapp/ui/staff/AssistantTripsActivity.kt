package com.example.busapp.ui.staff

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.busapp.databinding.ActivityAssistantTripsBinding
import com.example.busapp.ui.common.AppPopupDialog
import com.example.busapp.ui.common.PopupBadgeStyle
import com.example.busapp.ui.common.PopupRow
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder

class AssistantTripsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAssistantTripsBinding
    private val barcodeEncoder = BarcodeEncoder()
    private var totalPickedPassengers = 384

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAssistantTripsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnAssistantBack.setOnClickListener { finish() }

        // 1. Nhận ca
        binding.btnAsstAcceptShift.setOnClickListener {
            binding.tvAsstShiftStatus.text = "ĐÃ NHẬN CA"
            binding.tvAsstShiftStatus.setTextColor(Color.parseColor("#C8102E"))
            binding.tvAsstShiftStatus.setBackgroundColor(Color.parseColor("#FFF1F2"))
            binding.llAsstActions.visibility = View.GONE
            Toast.makeText(this, "Bạn đã nhận ca phục vụ chuyến 14:00 Nam Định - Giáp Bát!", Toast.LENGTH_LONG).show()
        }

        // 2. Hủy ca (kèm lý do)
        binding.btnAsstRejectShift.setOnClickListener {
            AppPopupDialog.show(
                context = this,
                title = "Báo Bận / Hủy Ca Phục Vụ",
                message = "Bạn có việc đột xuất muốn hủy ca làm việc này?\nHệ thống sẽ gửi cảnh báo đỏ cho Điều hành viên để điều động phụ xe khác thay thế.",
                primaryButtonText = "Xác nhận Hủy ca",
                onPrimaryClick = {
                    binding.tvAsstShiftStatus.text = "ĐÃ HỦY CA"
                    binding.tvAsstShiftStatus.setTextColor(Color.parseColor("#64748B"))
                    binding.tvAsstShiftStatus.setBackgroundColor(Color.parseColor("#F1F5F9"))
                    binding.llAsstActions.visibility = View.GONE
                    Toast.makeText(this, "Đã gửi thông báo hủy ca tới điều hành viên.", Toast.LENGTH_LONG).show()
                },
                secondaryButtonText = "Quay lại"
            )
        }

        // 3. Gọi điện trực tiếp cho khách tại điểm đón
        binding.btnCallPassenger1.setOnClickListener {
            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:0988000005"))
            startActivity(dialIntent)
        }

        // 4. Bấm đã đón khách
        binding.btnPickPassenger1.setOnClickListener {
            binding.btnPickPassenger1.isEnabled = false
            binding.btnPickPassenger1.text = "Đã lên"
            binding.btnPickPassenger1.setBackgroundColor(Color.parseColor("#334155"))
            totalPickedPassengers += 1
            binding.tvAsstTotalPassengers.text = "$totalPickedPassengers"
            Toast.makeText(this, "Đã xác nhận đón khách Nguyễn Thiên Trung lên ghế A05!", Toast.LENGTH_SHORT).show()
        }

        // 5. Mở quét QR soát vé
        binding.btnAsstScanQr.setOnClickListener {
            startActivity(Intent(this, PickupScannerActivity::class.java))
        }

        // 6. Bán vé nhanh cho khách lên dọc đường (Xuất VietQR tại chỗ)
        binding.btnGenerateOnRoadQr.setOnClickListener {
            val seat = binding.etOnRoadSeat.text.toString().trim()
            val phone = binding.etOnRoadPhone.text.toString().trim()
            if (seat.isEmpty()) {
                Toast.makeText(this, "Vui lòng nhập số ghế trống!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Tạo VietQR Payload mô phỏng: 00020101021238540010A0000007270124...
            val qrPayload = "VIETQR|BUSAPP|TK_NHA_XE_998877|AMOUNT=110000|SEAT=$seat|PHONE=$phone"
            try {
                val bitmap = barcodeEncoder.encodeBitmap(qrPayload, BarcodeFormat.QR_CODE, 360, 360)
                binding.ivOnRoadVietqr.setImageBitmap(bitmap)
                binding.containerVietqrOnRoad.visibility = View.VISIBLE
                Toast.makeText(this, "Đã tạo mã VietQR thanh toán 110.000 đ cho ghế $seat!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        binding.btnConfirmOnRoadPaid.setOnClickListener {
            val seat = binding.etOnRoadSeat.text.toString().trim()
            binding.containerVietqrOnRoad.visibility = View.GONE
            totalPickedPassengers += 1
            binding.tvAsstTotalPassengers.text = "$totalPickedPassengers"

            AppPopupDialog.show(
                context = this,
                title = "Xuất Vé & Đón Khách Thành Công",
                rows = listOf(
                    PopupRow("Mã ghế", seat, PopupBadgeStyle.BLUE),
                    PopupRow("Số tiền VietQR", "110.000 đ", PopupBadgeStyle.GREEN),
                    PopupRow("Trạng thái", "ĐÃ BÁN • ĐÃ ĐÓN", PopupBadgeStyle.GREEN)
                ),
                primaryButtonText = "Đồng ý"
            )
        }
    }
}
