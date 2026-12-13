package com.example.busapp.ui.chat

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.busapp.R
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.data.model.ChatMessageDto
import com.example.busapp.data.model.SendChatMessageRequest
import com.example.busapp.databinding.ActivityChatBinding
import com.example.busapp.databinding.ItemChatMessageBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class ChatActivity : AppCompatActivity() {

    companion object {
        const val MODE_AI = "AI_BOT"
        const val MODE_ADMIN = "ADMIN"
        const val EXTRA_INITIAL_MODE = "INITIAL_MODE"
    }

    private lateinit var binding: ActivityChatBinding
    private lateinit var adapter: ChatMessageAdapter
    private val messages = mutableListOf<ChatMessageDto>()

    private var currentMode: String = MODE_AI
    private var isSending = false
    private var pollingJob: Job? = null

    private val quickPrompts = listOf(
        "Các tuyến xe & giá vé hiện có?",
        "Hôm nay và sắp tới có chuyến nào còn ghế?",
        "Kiểm tra vé của tôi",
        "Có mã giảm giá nào đang áp dụng?",
        "Hướng dẫn thanh toán VietQR",
        "Chuyển sang Chat với Admin"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityChatBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val initial = intent.getStringExtra(EXTRA_INITIAL_MODE)
        if (initial == MODE_ADMIN) {
            currentMode = MODE_ADMIN
        }

        setupHeader()
        setupRecyclerView()
        setupModeTabs()
        setupQuickPrompts()
        setupInputBar()
        applyModeUI(loadFromServer = true)
    }

    override fun onResume() {
        super.onResume()
        startPollingIfNeeded()
        refreshAdminUnreadBadge()
    }

    override fun onPause() {
        super.onPause()
        pollingJob?.cancel()
    }

    private fun setupHeader() {
        binding.btnBack.setOnClickListener { finish() }
    }

    private fun setupRecyclerView() {
        adapter = ChatMessageAdapter(messages)
        binding.rvChatMessages.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        binding.rvChatMessages.adapter = adapter
    }

    private fun setupModeTabs() {
        binding.tabModeAi.setOnClickListener {
            if (currentMode != MODE_AI) {
                currentMode = MODE_AI
                applyModeUI(loadFromServer = true)
            }
        }
        binding.tabModeAdmin.setOnClickListener {
            if (currentMode != MODE_ADMIN) {
                currentMode = MODE_ADMIN
                applyModeUI(loadFromServer = true)
            }
        }
    }

    private fun setupQuickPrompts() {
        binding.llQuickPrompts.removeAllViews()
        val density = resources.displayMetrics.density
        quickPrompts.forEach { prompt ->
            val isSwitchAdmin = prompt.contains("Admin", ignoreCase = true)
            val chip = TextView(this).apply {
                text = prompt
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(
                    if (isSwitchAdmin) Color.parseColor("#1D4ED8")
                    else ContextCompat.getColor(this@ChatActivity, R.color.primary_red)
                )
                setBackgroundResource(R.drawable.bg_rounded_card)
                backgroundTintList = ColorStateList.valueOf(
                    if (isSwitchAdmin) Color.parseColor("#EFF6FF")
                    else Color.parseColor("#FFF1F2")
                )
                setPadding(
                    (12 * density).toInt(),
                    (7 * density).toInt(),
                    (12 * density).toInt(),
                    (7 * density).toInt()
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = (8 * density).toInt()
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (isSwitchAdmin) {
                        currentMode = MODE_ADMIN
                        applyModeUI(loadFromServer = true)
                    } else {
                        sendMessageText(prompt)
                    }
                }
            }
            binding.llQuickPrompts.addView(chip)
        }
    }

    private fun setupInputBar() {
        binding.btnSendChat.setOnClickListener {
            val text = binding.etChatInput.text.toString().trim()
            if (text.isNotEmpty()) {
                sendMessageText(text)
            }
        }
        binding.etChatInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                val text = binding.etChatInput.text.toString().trim()
                if (text.isNotEmpty()) sendMessageText(text)
                true
            } else {
                false
            }
        }
    }

    private fun applyModeUI(loadFromServer: Boolean) {
        val redColor = ContextCompat.getColor(this, R.color.primary_red)
        val inactiveBg = Color.parseColor("#F1F5F9")
        val textPrimary = ContextCompat.getColor(this, R.color.text_primary)

        if (currentMode == MODE_AI) {
            binding.scrollQuickPrompts.visibility = View.VISIBLE
            binding.etChatInput.hint = "Hỏi Trợ lý AI về tuyến, chuyến, giá vé, voucher..."

            binding.tabModeAi.backgroundTintList = ColorStateList.valueOf(redColor)
            binding.tvModeAi.setTextColor(Color.WHITE)
            binding.tabModeAdmin.backgroundTintList = ColorStateList.valueOf(inactiveBg)
            binding.tvModeAdmin.setTextColor(textPrimary)
        } else {
            binding.scrollQuickPrompts.visibility = View.GONE
            binding.tvAdminTabBadge.visibility = View.GONE
            binding.etChatInput.hint = "Nhắn tin cho Quản trị viên nhà xe..."

            binding.tabModeAdmin.backgroundTintList = ColorStateList.valueOf(redColor)
            binding.tvModeAdmin.setTextColor(Color.WHITE)
            binding.tabModeAi.backgroundTintList = ColorStateList.valueOf(inactiveBg)
            binding.tvModeAi.setTextColor(textPrimary)
        }

        binding.layoutTyping.visibility = View.GONE
        if (loadFromServer) {
            loadMessages(silent = false)
        }
        startPollingIfNeeded()
    }

    private fun startPollingIfNeeded() {
        pollingJob?.cancel()
        pollingJob = lifecycleScope.launch {
            while (isActive) {
                delay(2500L)
                if (currentMode == MODE_ADMIN && !isSending) {
                    loadMessages(silent = true)
                } else if (currentMode == MODE_AI) {
                    refreshAdminUnreadBadge()
                }
            }
        }
    }

    private fun refreshAdminUnreadBadge() {
        if (currentMode == MODE_ADMIN) {
            binding.tvAdminTabBadge.visibility = View.GONE
            return
        }
        lifecycleScope.launch {
            try {
                val resp = RetrofitClient.getInstance(this@ChatActivity).getChatUnreadCount()
                val cnt = resp.body()?.data?.unread_count ?: 0
                if (cnt > 0 && currentMode != MODE_ADMIN) {
                    binding.tvAdminTabBadge.visibility = View.VISIBLE
                    binding.tvAdminTabBadge.text = if (cnt > 9) "9+" else cnt.toString()
                } else {
                    binding.tvAdminTabBadge.visibility = View.GONE
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun loadMessages(silent: Boolean) {
        val modeSnapshot = currentMode
        if (!silent) {
            binding.pbLoadingChat.visibility = View.VISIBLE
        }
        lifecycleScope.launch {
            try {
                val resp = RetrofitClient.getInstance(this@ChatActivity).getChatMessages(modeSnapshot)
                if (modeSnapshot != currentMode) return@launch
                if (resp.isSuccessful && resp.body()?.success == true) {
                    val serverList = resp.body()?.data?.messages.orEmpty()
                    val shouldScroll = !silent || serverList.size != messages.size
                    messages.clear()
                    messages.addAll(serverList)
                    adapter.notifyDataSetChanged()
                    if (shouldScroll && messages.isNotEmpty()) {
                        binding.rvChatMessages.scrollToPosition(messages.size - 1)
                    }
                }
            } catch (_: Exception) {
                if (!silent) {
                    Toast.makeText(this@ChatActivity, "Không thể tải tin nhắn. Vui lòng thử lại.", Toast.LENGTH_SHORT).show()
                }
            } finally {
                if (!silent) {
                    binding.pbLoadingChat.visibility = View.GONE
                }
            }
        }
    }

    private fun sendMessageText(text: String) {
        if (isSending) return
        val modeSnapshot = currentMode
        isSending = true
        binding.etChatInput.setText("")
        binding.btnSendChat.alpha = 0.5f

        // Hiển thị ngay tin nhắn khách vừa gửi để cảm giác mượt mà tức thì
        val optimisticMsg = ChatMessageDto(
            id = -System.currentTimeMillis().toInt(),
            sender_type = "CUSTOMER",
            content = text,
            created_at = null
        )
        messages.add(optimisticMsg)
        adapter.notifyItemInserted(messages.size - 1)
        binding.rvChatMessages.scrollToPosition(messages.size - 1)

        if (modeSnapshot == MODE_AI) {
            binding.tvTypingLabel.text = "Trợ lý AI đang tra cứu dữ liệu hệ thống..."
            binding.layoutTyping.visibility = View.VISIBLE
        }

        lifecycleScope.launch {
            try {
                val resp = RetrofitClient.getInstance(this@ChatActivity).sendChatMessage(
                    SendChatMessageRequest(mode = modeSnapshot, content = text)
                )
                if (modeSnapshot != currentMode) return@launch

                if (resp.isSuccessful && resp.body()?.success == true) {
                    val data = resp.body()?.data
                    val idx = messages.indexOfFirst { it.id == optimisticMsg.id }
                    if (data?.user_message != null && idx >= 0) {
                        messages[idx] = data.user_message
                        adapter.notifyItemChanged(idx)
                    }
                    if (data?.reply_message != null) {
                        messages.add(data.reply_message)
                        adapter.notifyItemInserted(messages.size - 1)
                        binding.rvChatMessages.scrollToPosition(messages.size - 1)
                    }
                } else {
                    val err = RetrofitClient.extractErrorMessage(resp, "Gửi tin nhắn thất bại")
                    Toast.makeText(this@ChatActivity, err, Toast.LENGTH_SHORT).show()
                    val idx = messages.indexOfFirst { it.id == optimisticMsg.id }
                    if (idx >= 0) {
                        messages.removeAt(idx)
                        adapter.notifyItemRemoved(idx)
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(this@ChatActivity, "Lỗi kết nối máy chủ khi gửi tin nhắn", Toast.LENGTH_SHORT).show()
                val idx = messages.indexOfFirst { it.id == optimisticMsg.id }
                if (idx >= 0) {
                    messages.removeAt(idx)
                    adapter.notifyItemRemoved(idx)
                }
            } finally {
                isSending = false
                binding.btnSendChat.alpha = 1f
                binding.layoutTyping.visibility = View.GONE
            }
        }
    }

    private class ChatMessageAdapter(
        private val items: List<ChatMessageDto>
    ) : RecyclerView.Adapter<ChatMessageAdapter.VH>() {

        class VH(val binding: ItemChatMessageBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val binding = ItemChatMessageBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return VH(binding)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val msg = items[position]
            val timeText = formatMessageTime(msg.created_at)

            if (msg.sender_type == "CUSTOMER") {
                holder.binding.layoutMsgMe.visibility = View.VISIBLE
                holder.binding.layoutMsgOther.visibility = View.GONE
                holder.binding.tvMsgMeContent.text = msg.content
                holder.binding.tvMsgMeTime.text = timeText
            } else {
                holder.binding.layoutMsgMe.visibility = View.GONE
                holder.binding.layoutMsgOther.visibility = View.VISIBLE
                holder.binding.tvMsgOtherSender.text = when (msg.sender_type) {
                    "AI_BOT" -> "Trợ lý AI TTV Express"
                    else -> msg.sender_name?.takeIf { it.isNotBlank() } ?: "Quản trị viên"
                }
                holder.binding.tvMsgOtherContent.text = msg.content
                holder.binding.tvMsgOtherTime.text = timeText
            }
        }

        private fun formatMessageTime(iso: String?): String {
            if (iso.isNullOrBlank()) return "Vừa xong"
            return try {
                val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val clean = iso.substringBefore(".").substringBefore("Z")
                val date = parser.parse(clean) ?: return ""
                SimpleDateFormat("HH:mm • dd/MM", Locale.getDefault()).format(date)
            } catch (_: Exception) {
                ""
            }
        }
    }
}
