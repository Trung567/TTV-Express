package com.example.busapp.ui.ticket

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.busapp.MainActivity
import com.example.busapp.R
import com.example.busapp.databinding.ActivityTicketListBinding
import com.example.busapp.ui.common.StaffReviewRepository
import kotlinx.coroutines.launch

class TicketListActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_INITIAL_TAB = "EXTRA_INITIAL_TAB"
        const val EXTRA_RETURN_TO_PREVIOUS = "EXTRA_RETURN_TO_PREVIOUS"
        const val TAB_BOOKED = 0
        const val TAB_IN_PROGRESS = 1
        const val TAB_COMPLETED = 2
        const val TAB_CANCELLED = 3

        // Alias giữ tương thích các màn hình khác
        const val TAB_UPCOMING = TAB_BOOKED
        const val TAB_PAST = TAB_COMPLETED
    }

    private lateinit var binding: ActivityTicketListBinding
    private var selectedTab = TAB_BOOKED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTicketListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val returnToPrevious = intent.getBooleanExtra(EXTRA_RETURN_TO_PREVIOUS, false)

        binding.btnTicketBack.setOnClickListener {
            if (returnToPrevious) {
                finish()
            } else {
                val intent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra("GO_HOME", true)
                }
                startActivity(intent)
                finish()
            }
        }

        binding.rvTickets.layoutManager = LinearLayoutManager(this)
        updateTabCounts()

        selectedTab = intent.getIntExtra(EXTRA_INITIAL_TAB, TAB_BOOKED)
            .coerceIn(TAB_BOOKED, TAB_CANCELLED)
        showTab(selectedTab)

        binding.tabBookedTickets.setOnClickListener { showTab(TAB_BOOKED) }
        binding.tabInProgressTickets.setOnClickListener { showTab(TAB_IN_PROGRESS) }
        binding.tabCompletedTickets.setOnClickListener { showTab(TAB_COMPLETED) }
        binding.tabCancelledTickets.setOnClickListener { showTab(TAB_CANCELLED) }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            TicketRepository.refreshFromApi(this@TicketListActivity)
            StaffReviewRepository.refreshMyReviews(this@TicketListActivity)
            updateTabCounts()
            showTab(selectedTab)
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
        val activeBg = Color.parseColor("#FFEBEE")
        val activeText = ContextCompat.getColor(this, R.color.primary_red)
        val inactiveText = ContextCompat.getColor(this, R.color.text_secondary)

        val tabs: List<Pair<Int, TextView>> = listOf(
            TAB_BOOKED to binding.tabBookedTickets,
            TAB_IN_PROGRESS to binding.tabInProgressTickets,
            TAB_COMPLETED to binding.tabCompletedTickets,
            TAB_CANCELLED to binding.tabCancelledTickets
        )
        tabs.forEach { (idx, tv) ->
            val isActive = idx == tabIndex
            tv.setBackgroundColor(if (isActive) activeBg else Color.WHITE)
            tv.setTextColor(if (isActive) activeText else inactiveText)
        }

        val (list, emptyMessage) = when (tabIndex) {
            TAB_IN_PROGRESS ->
                TicketRepository.inProgressTickets to "Chưa có chuyến xe nào đang đi."
            TAB_COMPLETED ->
                TicketRepository.completedTickets to "Chưa có chuyến xe nào đã hoàn thành."
            TAB_CANCELLED ->
                TicketRepository.cancelledTickets to "Chưa có vé nào đã huỷ."
            else ->
                TicketRepository.upcomingTickets to "Chưa có vé nào đã đặt."
        }

        binding.rvTickets.adapter = TicketAdapter(list, this) {
            updateTabCounts()
        }
        binding.tvTicketsEmpty.text = emptyMessage
        binding.tvTicketsEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }
}
