package com.example.busapp.ui.services

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.example.busapp.databinding.FragmentServicesBinding
import com.example.busapp.ui.booking.SeatSelectionActivity
import com.example.busapp.ui.common.AppPopupDialog
import com.example.busapp.ui.common.PopupBadgeStyle
import com.example.busapp.ui.common.PopupRow
import com.example.busapp.ui.driver.DriverStatsActivity
import com.example.busapp.ui.driver.DriverTripsActivity
import com.example.busapp.ui.staff.PickupScannerActivity
import com.example.busapp.ui.ticket.TicketListActivity

class ServicesFragment : Fragment() {

    private var _binding: FragmentServicesBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentServicesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // 1. Đặt vé
        binding.btnSvcBook.setOnClickListener {
            val intent = Intent(requireContext(), SeatSelectionActivity::class.java).apply {
                putExtra("TRIP_ID", 1)
                putExtra("TRIP_NAME", "Nam Định → Hà Nội")
                putExtra("PRICE", 110000.0)
            }
            startActivity(intent)
        }

        // 2. Tra cứu tuyến
        binding.btnSvcRoutes.setOnClickListener {
            AppPopupDialog.show(
                context = requireContext(),
                title = "Lộ Trình Nam Định ↔ Hà Nội",
                rows = listOf(
                    PopupRow("Thời gian chạy", "90 phút (1.5 giờ)", PopupBadgeStyle.BLUE),
                    PopupRow("Giá vé", "110.000 đ/vé", PopupBadgeStyle.RED),
                    PopupRow("Điểm xuất phát", "Bến xe Nam Định"),
                    PopupRow("Điểm đến", "Bến xe Giáp Bát")
                ),
                message = "Các điểm đón trả dọc tuyến: Ngã tư Đệ Tứ → Trạm thu phí Mỹ Lộc → Liêm Tuyền → Vực Vòng."
            )
        }

        // 3. Lịch chạy xe
        binding.btnSvcSchedule.setOnClickListener {
            AppPopupDialog.show(
                context = requireContext(),
                title = "Lịch Khởi Hành Hàng Ngày",
                rows = listOf(
                    PopupRow("Buổi sáng", "06:00 • 08:30 • 10:30"),
                    PopupRow("Buổi chiều", "14:00 • 16:30 • 18:00"),
                    PopupRow("Đội xe", "Xe Thường 40 chỗ & VIP 30 chỗ", PopupBadgeStyle.BLUE)
                )
            )
        }

        // 4. Vé của tôi & QR
        binding.btnSvcTickets.setOnClickListener {
            startActivity(Intent(requireContext(), TicketListActivity::class.java))
        }

        // 5. Soát vé đón khách (Phụ xe)
        binding.btnSvcPickup.setOnClickListener {
            startActivity(Intent(requireContext(), PickupScannerActivity::class.java))
        }

        // 7. Chuyến xe tài xế
        binding.btnSvcDriverTrips.setOnClickListener {
            startActivity(Intent(requireContext(), DriverTripsActivity::class.java))
        }

        // 8. Thống kê giờ chạy
        binding.btnSvcDriverHours.setOnClickListener {
            startActivity(Intent(requireContext(), DriverStatsActivity::class.java))
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
