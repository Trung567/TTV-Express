package com.example.busapp.ui.auth

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.busapp.MainActivity
import com.example.busapp.R
import com.example.busapp.data.repository.SessionManager
import com.example.busapp.databinding.ActivityLoginBinding
import com.example.busapp.ui.common.AppPopupDialog
import com.example.busapp.ui.common.PopupRow
import com.example.busapp.ui.common.StaffReviewRepository
import com.example.busapp.ui.driver.DriverScheduleRepository
import com.example.busapp.ui.home.RecentSearchRepository
import com.example.busapp.ui.membership.MembershipRepository
import com.example.busapp.ui.notifications.NotificationRepository
import com.example.busapp.ui.ticket.TicketRepository
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private lateinit var sessionManager: SessionManager
    private var isPasswordVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager(this)

        setupSwitchColors()
        prefillRememberedAccount()
        setupListeners()
    }

    private fun setupSwitchColors() {
        val primaryRed = ContextCompat.getColor(this, R.color.primary_red)
        val uncheckedGray = Color.parseColor("#CBD5E1")
        binding.switchRememberMe.trackTintList = ColorStateList(
            arrayOf(
                intArrayOf(android.R.attr.state_checked),
                intArrayOf()
            ),
            intArrayOf(primaryRed, uncheckedGray)
        )
    }

    private fun prefillRememberedAccount() {
        val savedId = sessionManager.getRememberedIdentifier()
        if (!savedId.isNullOrBlank()) {
            binding.etLoginIdentifier.setText(savedId)
        }
    }

    private fun setupListeners() {
        binding.btnToggleLoginPassword.setOnClickListener {
            isPasswordVisible = !isPasswordVisible
            if (isPasswordVisible) {
                binding.etLoginPassword.transformationMethod = HideReturnsTransformationMethod.getInstance()
                binding.btnToggleLoginPassword.setImageResource(R.drawable.ic_auth_eye_open)
            } else {
                binding.etLoginPassword.transformationMethod = PasswordTransformationMethod.getInstance()
                binding.btnToggleLoginPassword.setImageResource(R.drawable.ic_auth_eye_off)
            }
            binding.etLoginPassword.setSelection(binding.etLoginPassword.text?.length ?: 0)
        }

        binding.tvRememberLabel.setOnClickListener {
            binding.switchRememberMe.toggle()
        }

        binding.etLoginPassword.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                performLogin()
                true
            } else {
                false
            }
        }

        binding.btnLoginSubmit.setOnClickListener {
            performLogin()
        }

        binding.tvForgotPassword.setOnClickListener {
            AppPopupDialog.show(
                context = this,
                title = "Quên Mật Khẩu",
                rows = listOf(
                    PopupRow("Tổng đài hỗ trợ", "1900 6067"),
                    PopupRow("Email hỗ trợ", "support@busapp.vn")
                ),
                message = "Vui lòng liên hệ tổng đài nhà xe để xác minh số điện thoại và cấp lại mật khẩu tài khoản.",
                primaryButtonText = "Gọi tổng đài",
                onPrimaryClick = {
                    val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:19006067"))
                    startActivity(dialIntent)
                }
            )
        }

        binding.tvGoToRegister.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }
    }

    private fun clearLocalCaches() {
        TicketRepository.clearCache()
        MembershipRepository.clearCache()
        NotificationRepository.clearCache()
        DriverScheduleRepository.clearCache()
        StaffReviewRepository.clearCache()
        RecentSearchRepository.clearCache()
    }

    private fun performLogin() {
        val identifier = binding.etLoginIdentifier.text.toString().trim()
        val password = binding.etLoginPassword.text.toString()

        binding.btnLoginSubmit.isEnabled = false
        binding.btnLoginSubmit.text = "Đang đăng nhập..."

        lifecycleScope.launch {
            when (val result = AuthRepository.login(this@LoginActivity, identifier, password)) {
                is AuthResult.Error -> {
                    binding.btnLoginSubmit.isEnabled = true
                    binding.btnLoginSubmit.text = "Đăng nhập"
                    Toast.makeText(this@LoginActivity, result.message, Toast.LENGTH_LONG).show()
                }
                is AuthResult.Success -> {
                    clearLocalCaches()
                    val remember = binding.switchRememberMe.isChecked
                    sessionManager.saveAuth(result.token, result.user)
                    sessionManager.saveRememberMe(remember, if (remember) identifier else "")

                    val intent = Intent(this@LoginActivity, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)
                    finish()
                }
            }
        }
    }
}
