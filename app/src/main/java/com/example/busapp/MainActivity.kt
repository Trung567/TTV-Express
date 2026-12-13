package com.example.busapp

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.data.repository.SessionManager
import com.example.busapp.databinding.ActivityMainBinding
import com.example.busapp.ui.auth.LoginActivity
import com.example.busapp.ui.chat.ChatActivity
import com.example.busapp.ui.driver.DriverScheduleFragment
import com.example.busapp.ui.home.HomeFragment
import com.example.busapp.ui.notifications.NotificationRepository
import com.example.busapp.ui.notifications.NotificationsFragment
import com.example.busapp.ui.profile.ProfileFragment
import com.example.busapp.ui.ticket.TicketsFragment
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var sessionManager: SessionManager

    private val homeFragment = HomeFragment()
    private val ticketsFragment = TicketsFragment()
    private val driverScheduleFragment = DriverScheduleFragment()
    private val notificationsFragment = NotificationsFragment()
    private val profileFragment = ProfileFragment()

    private var currentTabIndex = 0
    private var chatUnreadPollingJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        sessionManager = SessionManager(this)
        if (!sessionManager.isLoggedIn() || sessionManager.getUser() == null) {
            val intent = Intent(this, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
            return
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupBottomNavigation()
        setupFloatingChatBubble()
        refreshBottomNavForRole()
        selectTab(0)
    }

    override fun onResume() {
        super.onResume()
        refreshBottomNavForRole()
        lifecycleScope.launch {
            NotificationRepository.refreshFromApi(this@MainActivity)
            updateNotificationBadge()
        }
        startChatUnreadPolling()
    }

    override fun onPause() {
        super.onPause()
        chatUnreadPollingJob?.cancel()
    }

    private fun setupFloatingChatBubble() {
        binding.btnFloatingChat.setOnClickListener {
            startActivity(Intent(this, ChatActivity::class.java))
        }
    }

    private fun startChatUnreadPolling() {
        chatUnreadPollingJob?.cancel()
        if (isDriverOrAssistantRole()) {
            binding.fabChatContainer.visibility = View.GONE
            return
        }
        binding.fabChatContainer.visibility = View.VISIBLE
        chatUnreadPollingJob = lifecycleScope.launch {
            while (isActive) {
                refreshChatUnreadBadge()
                delay(10_000L)
            }
        }
    }

    private suspend fun refreshChatUnreadBadge() {
        if (isDriverOrAssistantRole()) return
        try {
            val resp = RetrofitClient.getInstance(this).getChatUnreadCount()
            val count = resp.body()?.data?.unread_count ?: 0
            if (count > 0) {
                binding.tvChatBadge.visibility = View.VISIBLE
                binding.tvChatBadge.text = if (count > 9) "9+" else count.toString()
            } else {
                binding.tvChatBadge.visibility = View.GONE
            }
        } catch (_: Exception) {
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("GO_HOME", false)) {
            selectTab(0)
        }
    }

    private fun setupBottomNavigation() {
        binding.tabHome.setOnClickListener { selectTab(0) }
        binding.tabTickets.setOnClickListener { selectTab(1) }
        binding.tabNotifications.setOnClickListener { selectTab(2) }
        binding.tabProfile.setOnClickListener { selectTab(3) }
    }

    private fun isDriverOrAssistantRole(): Boolean {
        val role = sessionManager.getUser()?.role
        return role == "TAI_XE" || role == "DRIVER" || role == "PHU_XE" || role == "ASSISTANT"
    }

    fun refreshBottomNavForRole() {
        if (isDriverOrAssistantRole()) {
            binding.ivTabTickets.setImageResource(R.drawable.ic_calendar)
            binding.tvTabTickets.text = "Lịch phân công"
            binding.fabChatContainer.visibility = View.GONE
        } else {
            binding.ivTabTickets.setImageResource(R.drawable.ic_ticket)
            binding.tvTabTickets.text = "Vé của tôi"
            binding.fabChatContainer.visibility = View.VISIBLE
        }

        if (currentTabIndex == 1) {
            selectTab(1)
        } else {
            updateTabColors(currentTabIndex)
        }
        updateNotificationBadge()
    }

    fun updateNotificationBadge() {
        val unreadCount = NotificationRepository.getUnreadCount(sessionManager.getUser()?.role)
        if (unreadCount > 0) {
            binding.tvNotificationsBadge.visibility = View.VISIBLE
            binding.tvNotificationsBadge.text = if (unreadCount > 9) "9+" else unreadCount.toString()
        } else {
            binding.tvNotificationsBadge.visibility = View.GONE
        }
    }

    private fun updateTabColors(index: Int) {
        val activeColor = ContextCompat.getColor(this, R.color.primary_red)
        val inactiveColor = ContextCompat.getColor(this, R.color.text_secondary)

        binding.ivTabHome.setColorFilter(inactiveColor)
        binding.tvTabHome.setTextColor(inactiveColor)
        binding.ivTabTickets.setColorFilter(inactiveColor)
        binding.tvTabTickets.setTextColor(inactiveColor)
        binding.ivTabNotifications.setColorFilter(inactiveColor)
        binding.tvTabNotifications.setTextColor(inactiveColor)
        binding.ivTabProfile.setColorFilter(inactiveColor)
        binding.tvTabProfile.setTextColor(inactiveColor)

        when (index) {
            0 -> {
                binding.ivTabHome.setColorFilter(activeColor)
                binding.tvTabHome.setTextColor(activeColor)
            }
            1 -> {
                binding.ivTabTickets.setColorFilter(activeColor)
                binding.tvTabTickets.setTextColor(activeColor)
            }
            2 -> {
                binding.ivTabNotifications.setColorFilter(activeColor)
                binding.tvTabNotifications.setTextColor(activeColor)
            }
            3 -> {
                binding.ivTabProfile.setColorFilter(activeColor)
                binding.tvTabProfile.setTextColor(activeColor)
            }
        }
    }

    fun selectTab(index: Int) {
        currentTabIndex = index
        updateTabColors(index)

        val targetFragment: Fragment = when (index) {
            0 -> homeFragment
            1 -> if (isDriverOrAssistantRole()) driverScheduleFragment else ticketsFragment
            2 -> notificationsFragment
            3 -> profileFragment
            else -> homeFragment
        }

        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_container, targetFragment)
            .commit()
    }
}
