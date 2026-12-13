package com.example.busapp.ui.driver

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.busapp.databinding.ActivityDriverIncidentBinding
import com.example.busapp.ui.common.AppPopupDialog
import com.example.busapp.ui.common.PopupBadgeStyle
import com.example.busapp.ui.common.PopupRow

class DriverIncidentActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDriverIncidentBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDriverIncidentBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnIncidentBack.setOnClickListener { finish() }

        binding.btnDirectCallSwitchboard.setOnClickListener {
            confirmAndDial("19006067", "Tổng Đài Nhà Xe 24/7")
        }

        binding.btnDirectCallDispatcher.setOnClickListener {
            confirmAndDial("0988000001", "Phòng Điều Hành Trực Ban")
        }

        binding.btnDirectCallRescue.setOnClickListener {
            confirmAndDial("0988000004", "Đội Cứu Hộ Kỹ Thuật")
        }
    }

    private fun confirmAndDial(phoneNumber: String, department: String) {
        AppPopupDialog.show(
            context = this,
            title = "Báo Cáo Sự Cố",
            rows = listOf(
                PopupRow("Bộ phận tiếp nhận", department),
                PopupRow("Đường dây nóng", phoneNumber, PopupBadgeStyle.RED),
                PopupRow("Thời gian trực", "24/7", PopupBadgeStyle.GREEN)
            ),
            primaryButtonText = "Gọi Ngay",
            onPrimaryClick = {
                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phoneNumber"))
                startActivity(dialIntent)
            },
            secondaryButtonText = "Hủy"
        )
    }
}
