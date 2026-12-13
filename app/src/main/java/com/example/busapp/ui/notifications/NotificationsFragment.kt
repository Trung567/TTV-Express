package com.example.busapp.ui.notifications

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.busapp.MainActivity
import com.example.busapp.R
import com.example.busapp.data.repository.SessionManager
import com.example.busapp.databinding.FragmentNotificationsBinding
import com.example.busapp.ui.driver.DriverShiftDetailActivity
import com.example.busapp.ui.membership.MembershipActivity
import kotlinx.coroutines.launch

class NotificationsFragment : Fragment() {

    private var _binding: FragmentNotificationsBinding? = null
    private val binding get() = _binding!!
    private lateinit var sessionManager: SessionManager

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentNotificationsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        binding.btnMarkAllRead.setOnClickListener {
            val ctx = context ?: return@setOnClickListener
            viewLifecycleOwner.lifecycleScope.launch {
                NotificationRepository.markAllAsReadAsync(ctx)
                if (_binding != null) {
                    renderNotifications()
                    (activity as? MainActivity)?.updateNotificationBadge()
                }
            }
        }

        renderNotifications()
    }

    override fun onResume() {
        super.onResume()
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            NotificationRepository.refreshFromApi(ctx)
            if (_binding != null) {
                renderNotifications()
                (activity as? MainActivity)?.updateNotificationBadge()
            }
        }
    }

    private fun renderNotifications() {
        val ctx = requireContext()
        val role = sessionManager.getUser()?.role
        val items = NotificationRepository.getNotificationsForRole(role)
        val unreadCount = items.count { it.isUnread }

        binding.tvNotificationsSummary.text = if (unreadCount > 0) {
            "Bạn có $unreadCount thông báo chưa đọc"
        } else {
            "Tất cả thông báo đã được đọc"
        }
        binding.btnMarkAllRead.visibility = if (unreadCount > 0) View.VISIBLE else View.GONE

        binding.llNotificationsContainer.removeAllViews()

        val density = resources.displayMetrics.density
        val padPx = (16 * density).toInt()
        val marginBottomPx = (12 * density).toInt()

        if (items.isEmpty()) {
            val emptyView = TextView(ctx).apply {
                text = "Hiện chưa có thông báo mới."
                setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                textSize = 14f
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_rounded_card)
                setPadding(padPx, padPx * 2, padPx, padPx * 2)
            }
            binding.llNotificationsContainer.addView(emptyView)
            return
        }

        items.forEach { item ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_rounded_card)
                setPadding(padPx, padPx, padPx, padPx)
                elevation = 2 * density
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = marginBottomPx
                }
                isClickable = true
                isFocusable = true
            }

            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val tvMeta = TextView(ctx).apply {
                text = "${item.categoryTag} • ${item.timeLabel}"
                setTextColor(
                    if (item.isUnread) ContextCompat.getColor(ctx, R.color.primary_red)
                    else ContextCompat.getColor(ctx, R.color.text_secondary)
                )
                textSize = 12.5f
                if (item.isUnread) setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            topRow.addView(tvMeta)

            if (item.isUnread) {
                val unreadDot = View(ctx).apply {
                    val dotSize = (10 * density).toInt()
                    layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                        marginStart = (8 * density).toInt()
                    }
                    setBackgroundResource(R.drawable.bg_circle_icon)
                    backgroundTintList = ContextCompat.getColorStateList(ctx, R.color.badge_green)
                }
                topRow.addView(unreadDot)
            }

            val tvTitle = TextView(ctx).apply {
                text = item.title
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                textSize = 14.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, (6 * density).toInt(), 0, 0)
            }

            val tvBody = TextView(ctx).apply {
                text = item.message
                setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                textSize = 13f
                setPadding(0, (4 * density).toInt(), 0, 0)
            }

            card.addView(topRow)
            card.addView(tvTitle)
            card.addView(tvBody)

            card.setOnClickListener {
                if (item.isUnread) {
                    viewLifecycleOwner.lifecycleScope.launch {
                        NotificationRepository.markAsReadAsync(ctx, item.id)
                        if (_binding != null) {
                            renderNotifications()
                            (activity as? MainActivity)?.updateNotificationBadge()
                        }
                    }
                }
                handleNotificationClick(item)
            }

            binding.llNotificationsContainer.addView(card)
        }
    }

    private fun handleNotificationClick(item: AppNotification) {
        when (item.action) {
            NotificationAction.OPEN_SHIFT_DETAIL -> {
                val intent = Intent(requireContext(), DriverShiftDetailActivity::class.java).apply {
                    if (!item.shiftId.isNullOrBlank()) {
                        putExtra("SHIFT_ID", item.shiftId)
                    }
                }
                startActivity(intent)
            }
            NotificationAction.OPEN_SCHEDULE,
            NotificationAction.OPEN_TICKETS -> {
                (activity as? MainActivity)?.selectTab(1)
            }
            NotificationAction.OPEN_MEMBERSHIP -> {
                startActivity(Intent(requireContext(), MembershipActivity::class.java))
            }
            NotificationAction.NONE -> Unit
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
