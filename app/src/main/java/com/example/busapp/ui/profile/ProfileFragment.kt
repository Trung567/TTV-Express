package com.example.busapp.ui.profile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.data.repository.SessionManager
import com.example.busapp.databinding.FragmentProfileBinding
import com.example.busapp.ui.auth.LoginActivity
import com.example.busapp.ui.common.AppPopupDialog
import com.example.busapp.ui.common.PopupBadgeStyle
import com.example.busapp.ui.common.PopupRow
import com.example.busapp.ui.common.StaffReviewRepository
import com.example.busapp.ui.common.StaffRoleType
import com.example.busapp.ui.driver.DriverScheduleRepository
import com.example.busapp.ui.driver.DriverStatsActivity
import com.example.busapp.ui.driver.StaffTripHistoryActivity
import com.example.busapp.ui.home.RecentSearchRepository
import com.example.busapp.ui.membership.MembershipActivity
import com.example.busapp.ui.membership.MembershipRepository
import com.example.busapp.ui.notifications.NotificationRepository
import com.example.busapp.ui.staff.AssistantStatsActivity
import com.example.busapp.ui.ticket.TicketListActivity
import com.example.busapp.ui.ticket.TicketRepository
import kotlinx.coroutines.launch

class ProfileFragment : Fragment() {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!
    private lateinit var sessionManager: SessionManager

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        updateProfileUI()

        binding.rowMembership.setOnClickListener {
            startActivity(Intent(requireContext(), MembershipActivity::class.java))
        }

        binding.rowMyTickets.setOnClickListener {
            val intent = Intent(requireContext(), TicketListActivity::class.java).apply {
                putExtra(TicketListActivity.EXTRA_INITIAL_TAB, TicketListActivity.TAB_UPCOMING)
                putExtra(TicketListActivity.EXTRA_RETURN_TO_PREVIOUS, true)
            }
            startActivity(intent)
        }

        binding.rowSettings.setOnClickListener {
            startActivity(Intent(requireContext(), AccountSettingsActivity::class.java))
        }

        binding.rowAccountInfo.setOnClickListener {
            val user = sessionManager.getUser()
            val roleLabel = formatRoleName(user?.role)
            val rows = buildList {
                add(PopupRow("Họ và tên", user?.name ?: "Chưa cập nhật"))
                add(PopupRow("Số điện thoại", user?.phone?.takeIf { it.isNotBlank() } ?: "Chưa cập nhật"))
                val userEmail = user?.email
                if (!userEmail.isNullOrBlank()) {
                    add(PopupRow("Email", userEmail))
                }
                add(PopupRow("Vai trò", roleLabel, PopupBadgeStyle.BLUE))
                if (isDriverOrAssistant(user?.role)) {
                    val assignedBus = DriverScheduleRepository.getNearestUpcomingShift()?.shift?.busInfo
                        ?.removePrefix("Xe: ")
                    if (!assignedBus.isNullOrBlank()) {
                        add(PopupRow("Xe phụ trách", assignedBus))
                    }
                    if (!user?.driver_license.isNullOrBlank()) {
                        add(PopupRow("Bằng lái", user?.driver_license.orEmpty()))
                    }
                } else if (isCustomer(user?.role)) {
                    val status = MembershipRepository.getCurrentStatus()
                    add(PopupRow("Hạng thành viên", status.tier.displayName, PopupBadgeStyle.AMBER))
                    add(PopupRow("Số chuyến (6 tháng)", "${status.qualifyingTripsIn6Months} chuyến"))
                    add(PopupRow("Giữ ghế thanh toán", "${status.holdMinutes} phút"))
                }
                add(PopupRow("Trạng thái", "Đang hoạt động", PopupBadgeStyle.GREEN))
            }
            AppPopupDialog.show(
                context = requireContext(),
                title = "Thông Tin Tài Khoản",
                rows = rows
            )
        }

        binding.rowStaffStats.setOnClickListener {
            when (sessionManager.getUser()?.role) {
                "TAI_XE", "DRIVER" -> startActivity(Intent(requireContext(), DriverStatsActivity::class.java))
                "PHU_XE", "ASSISTANT" -> startActivity(Intent(requireContext(), AssistantStatsActivity::class.java))
            }
        }

        binding.rowHistory.setOnClickListener {
            when (sessionManager.getUser()?.role) {
                "TAI_XE", "DRIVER" -> {
                    startActivity(StaffTripHistoryActivity.createIntent(requireContext(), StaffRoleType.DRIVER))
                }
                "PHU_XE", "ASSISTANT" -> {
                    startActivity(StaffTripHistoryActivity.createIntent(requireContext(), StaffRoleType.ASSISTANT))
                }
                else -> {
                    val intent = Intent(requireContext(), TicketListActivity::class.java).apply {
                        putExtra(TicketListActivity.EXTRA_INITIAL_TAB, TicketListActivity.TAB_PAST)
                        putExtra(TicketListActivity.EXTRA_RETURN_TO_PREVIOUS, true)
                    }
                    startActivity(intent)
                }
            }
        }

        binding.rowSupport.setOnClickListener {
            AppPopupDialog.show(
                context = requireContext(),
                title = "Hỗ Trợ & Tổng Đài 24/7",
                rows = listOf(
                    PopupRow("Hotline đặt / đổi / huỷ vé", "1900 6067", PopupBadgeStyle.RED),
                    PopupRow("Email hỗ trợ", "support@busapp.vn"),
                    PopupRow("Bến xe chính", "Nam Định / Giáp Bát")
                ),
                primaryButtonText = "Gọi tổng đài",
                onPrimaryClick = {
                    val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:19006067"))
                    startActivity(dialIntent)
                }
            )
        }

        binding.btnLogout.setOnClickListener {
            sessionManager.clearSession()
            TicketRepository.clearCache()
            MembershipRepository.clearCache()
            NotificationRepository.clearCache()
            DriverScheduleRepository.clearCache()
            StaffReviewRepository.clearCache()
            RecentSearchRepository.clearCache()

            Toast.makeText(requireContext(), "Đã đăng xuất tài khoản.", Toast.LENGTH_SHORT).show()
            val intent = Intent(requireContext(), LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            activity?.finish()
        }
    }

    private fun refreshProfileFromApi() {
        val ctx = context ?: return
        val token = sessionManager.getToken() ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val resp = RetrofitClient.getInstance(ctx).getProfile()
                if (resp.isSuccessful && resp.body()?.success == true) {
                    val freshUser = resp.body()?.data
                    if (freshUser != null) {
                        sessionManager.saveAuth(token, freshUser)
                    }
                }
            } catch (_: Exception) {
            }
            if (_binding != null) updateProfileUI()
        }
    }

    private fun isDriverOrAssistant(role: String?): Boolean {
        return role == "TAI_XE" || role == "DRIVER" || role == "PHU_XE" || role == "ASSISTANT"
    }

    private fun isCustomer(role: String?): Boolean = !isDriverOrAssistant(role)

    private fun formatRoleName(role: String?): String {
        return when (role) {
            "TAI_XE", "DRIVER" -> "Tài xế lái xe"
            "PHU_XE", "ASSISTANT" -> "Phụ xe phục vụ"
            else -> "Khách hàng"
        }
    }

    private fun updateProfileUI() {
        val user = sessionManager.getUser()

        if (user != null) {
            binding.tvProfileName.text = user.name
        }

        if (isDriverOrAssistant(user?.role)) {
            val isAssistant = user?.role == "PHU_XE" || user?.role == "ASSISTANT"
            binding.rowAccountInfo.visibility = View.VISIBLE
            binding.rowSettings.visibility = View.GONE
            binding.rowStaffStats.visibility = View.VISIBLE
            binding.tvRowStaffStatsTitle.text = if (isAssistant) "Thống kê phụ xe" else "Thống kê tài xế"
            binding.rowHistory.visibility = View.VISIBLE

            binding.rowMembership.visibility = View.GONE
            binding.rowMyTickets.visibility = View.GONE
            binding.rowSupport.visibility = View.GONE
        } else {
            binding.rowAccountInfo.visibility = View.VISIBLE
            binding.rowSettings.visibility = View.VISIBLE
            binding.rowStaffStats.visibility = View.GONE
            binding.rowMembership.visibility = View.VISIBLE
            binding.tvRowMembershipTitle.text = "Hạng thành viên"
            binding.rowMyTickets.visibility = View.VISIBLE
            binding.rowHistory.visibility = View.VISIBLE
            binding.rowSupport.visibility = View.VISIBLE
        }
    }

    override fun onResume() {
        super.onResume()
        updateProfileUI()
        refreshProfileFromApi()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
