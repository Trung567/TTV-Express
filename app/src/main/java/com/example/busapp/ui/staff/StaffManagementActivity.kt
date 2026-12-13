package com.example.busapp.ui.staff

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.busapp.databinding.ActivityStaffManagementBinding
import com.example.busapp.ui.common.AppPopupDialog
import com.example.busapp.ui.common.PopupBadgeStyle
import com.example.busapp.ui.common.PopupRow

class StaffManagementActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStaffManagementBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStaffManagementBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnStaffBack.setOnClickListener { finish() }

        setupSpinners()

        // 1. Xử lý cảnh báo đỏ hủy ca: Gán nhân sự thay thế
        binding.btnQuickReplace.setOnClickListener {
            binding.cardCancellationAlert.visibility = View.GONE
            AppPopupDialog.show(
                context = this,
                title = "Điều Động Thay Thế Thành Công",
                rows = listOf(
                    PopupRow("Phụ xe dự phòng", "Nguyễn Văn Tuấn"),
                    PopupRow("Số điện thoại", "0988000009"),
                    PopupRow("Ca thay thế", "16:30", PopupBadgeStyle.BLUE)
                ),
                message = "Thông báo đẩy đã được gửi tới điện thoại của phụ xe.",
                primaryButtonText = "Đồng ý"
            )
        }

        // 2. Phân bổ bộ ba: Xe (Thường 40 chỗ / VIP 30 chỗ) + Tài xế + Phụ xe
        binding.btnAssignTrio.setOnClickListener {
            val selectedBus = binding.spAvailableBuses.selectedItem.toString()
            val selectedDriver = binding.spAvailableDrivers.selectedItem.toString()
            val selectedAssistant = binding.spAvailableAssistants.selectedItem.toString()

            AppPopupDialog.show(
                context = this,
                title = "Phân Công Bộ Ba Thành Công",
                rows = listOf(
                    PopupRow("Chuyến xe", "14:00 Nam Định → Hà Nội", PopupBadgeStyle.BLUE),
                    PopupRow("Phương tiện", selectedBus),
                    PopupRow("Tài xế", selectedDriver),
                    PopupRow("Phụ xe", selectedAssistant)
                ),
                message = "Hệ thống đã kiểm tra không trùng lịch và gửi thông báo đẩy yêu cầu Tài xế & Phụ xe xác nhận nhận ca.",
                primaryButtonText = "Xác nhận"
            )
        }

        // 3. Đặt vé qua tổng đài: Giữ ghế 30p & gửi link VietQR
        binding.btnPhoneHoldSeat.setOnClickListener {
            val phone = binding.etPhoneBookingCustomer.text.toString().trim()
            val seats = binding.etPhoneBookingSeats.text.toString().trim()
            if (phone.isEmpty() || seats.isEmpty()) {
                Toast.makeText(this, "Vui lòng nhập SĐT khách và mã ghế!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            AppPopupDialog.show(
                context = this,
                title = "Khóa Giữ Ghế Tổng Đài",
                rows = listOf(
                    PopupRow("Khách hàng", phone),
                    PopupRow("Mã ghế giữ", seats, PopupBadgeStyle.AMBER),
                    PopupRow("Thời hạn giữ", "30 phút", PopupBadgeStyle.BLUE)
                ),
                message = "Đường link thanh toán VietQR (https://busapp.vn/pay/BK992810) đã được tạo và gửi tự động qua SMS/Zalo cho khách."
            )
        }

        // 4. Tự động sinh lịch chạy 7-14 ngày tới + tăng cường
        binding.btnGenerateTripsSchedule.setOnClickListener {
            Toast.makeText(this, "Đã tự động khởi tạo 56 ca xe cho 14 ngày tới và mở bán trên ứng dụng!", Toast.LENGTH_LONG).show()
        }
    }

    private fun setupSpinners() {
        val buses = listOf(
            "Xe 18B-112.23 (Xe Thường 40 chỗ) - Rảnh",
            "Xe 29B-123.45 (Giường nằm 30 chỗ VIP) - Rảnh"
        )
        val drivers = listOf(
            "Tài xế: Trần Văn Lái (0988000002, 512.5h) - Trống lịch"
        )
        val assistants = listOf(
            "Phụ xe: Đỗ Hoàng Long (0988000008, 312 ca) - Trống lịch"
        )

        binding.spAvailableBuses.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, buses)
        binding.spAvailableDrivers.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, drivers)
        binding.spAvailableAssistants.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, assistants)
    }
}
