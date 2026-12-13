package com.example.busapp.ui.ticket

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.busapp.MainActivity
import com.example.busapp.R
import com.example.busapp.databinding.FragmentTicketsBinding
import com.example.busapp.ui.common.StaffReviewRepository
import kotlinx.coroutines.launch

class TicketsFragment : Fragment() {

    private var _binding: FragmentTicketsBinding? = null
    private val binding get() = _binding!!
    private var selectedTab = TicketListActivity.TAB_BOOKED

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTicketsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.rvTickets.layoutManager = LinearLayoutManager(requireContext())
        updateTabCounts()
        showTab(selectedTab)

        binding.tabBookedTickets.setOnClickListener { showTab(TicketListActivity.TAB_BOOKED) }
        binding.tabInProgressTickets.setOnClickListener { showTab(TicketListActivity.TAB_IN_PROGRESS) }
        binding.tabCompletedTickets.setOnClickListener { showTab(TicketListActivity.TAB_COMPLETED) }
        binding.tabCancelledTickets.setOnClickListener { showTab(TicketListActivity.TAB_CANCELLED) }

        binding.btnTicketBack.setOnClickListener {
            (activity as? MainActivity)?.selectTab(0)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshTicketsFromApi()
    }

    private fun refreshTicketsFromApi() {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            TicketRepository.refreshFromApi(ctx)
            StaffReviewRepository.refreshMyReviews(ctx)
            if (_binding != null) {
                updateTabCounts()
                showTab(selectedTab)
            }
        }
    }

    private fun updateTabCounts() {
        binding.tabBookedTickets.text = "Đã đặt (${TicketRepository.upcomingTickets.size})"
        binding.tabInProgressTickets.text = "Đang đi (${TicketRepository.inProgressTickets.size})"
        binding.tabCompletedTickets.text = "Đã đi (${TicketRepository.completedTickets.size})"
        binding.tabCancelledTickets.text = "Đã huỷ (${TicketRepository.cancelledTickets.size})"
    }

    private fun showTab(tabIndex: Int) {
        selectedTab = tabIndex
        val ctx = context ?: return
        val activeBg = Color.parseColor("#FFEBEE")
        val activeText = ContextCompat.getColor(ctx, R.color.primary_red)
        val inactiveText = ContextCompat.getColor(ctx, R.color.text_secondary)

        val tabs: List<Pair<Int, TextView>> = listOf(
            TicketListActivity.TAB_BOOKED to binding.tabBookedTickets,
            TicketListActivity.TAB_IN_PROGRESS to binding.tabInProgressTickets,
            TicketListActivity.TAB_COMPLETED to binding.tabCompletedTickets,
            TicketListActivity.TAB_CANCELLED to binding.tabCancelledTickets
        )
        tabs.forEach { (idx, tv) ->
            val isActive = idx == tabIndex
            tv.setBackgroundColor(if (isActive) activeBg else Color.WHITE)
            tv.setTextColor(if (isActive) activeText else inactiveText)
        }

        val (list, emptyMessage) = when (tabIndex) {
            TicketListActivity.TAB_IN_PROGRESS ->
                TicketRepository.inProgressTickets to "Chưa có chuyến xe nào đang đi."
            TicketListActivity.TAB_COMPLETED ->
                TicketRepository.completedTickets to "Chưa có chuyến xe nào đã hoàn thành."
            TicketListActivity.TAB_CANCELLED ->
                TicketRepository.cancelledTickets to "Chưa có vé nào đã huỷ."
            else ->
                TicketRepository.upcomingTickets to "Chưa có vé nào đã đặt."
        }

        binding.rvTickets.adapter = TicketAdapter(list, requireActivity()) {
            updateTabCounts()
        }
        binding.tvTicketsEmpty.text = emptyMessage
        binding.tvTicketsEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
