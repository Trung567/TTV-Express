package com.example.busapp.ui.auth

import android.content.Intent
import android.os.Bundle
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.busapp.MainActivity
import com.example.busapp.R
import com.example.busapp.data.repository.SessionManager
import com.example.busapp.databinding.ActivityRegisterBinding
import com.example.busapp.ui.common.StaffReviewRepository
import com.example.busapp.ui.driver.DriverScheduleRepository
import com.example.busapp.ui.home.RecentSearchRepository
import com.example.busapp.ui.membership.MembershipRepository
import com.example.busapp.ui.notifications.NotificationRepository
import com.example.busapp.ui.ticket.TicketRepository
import kotlinx.coroutines.launch

class RegisterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRegisterBinding
    private lateinit var sessionManager: SessionManager
    private var isPasswordVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager(this)
        setupListeners()
    }

    private fun setupListeners() {
        binding.btnToggleRegisterPassword.setOnClickListener {
            isPasswordVisible = !isPasswordVisible
            if (isPasswordVisible) {
                binding.etRegisterPassword.transformationMethod = HideReturnsTransformationMethod.getInstance()
                binding.btnToggleRegisterPassword.setImageResource(R.drawable.ic_auth_eye_open)
            } else {
                binding.etRegisterPassword.transformationMethod = PasswordTransformationMethod.getInstance()
                binding.btnToggleRegisterPassword.setImageResource(R.drawable.ic_auth_eye_off)
            }
            binding.etRegisterPassword.setSelection(binding.etRegisterPassword.text?.length ?: 0)
        }

        binding.etRegisterPassword.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                performRegister()
                true
            } else {
                false
            }
        }

        binding.btnRegisterSubmit.setOnClickListener {
            performRegister()
        }

        binding.tvGoToLogin.setOnClickListener {
            finish()
        }
    }

    private fun performRegister() {
        val fullName = binding.etRegisterName.text.toString().trim()
        val phone = binding.etRegisterPhone.text.toString().trim()
        val email = binding.etRegisterEmail.text.toString().trim()
        val password = binding.etRegisterPassword.text.toString()

        binding.btnRegisterSubmit.isEnabled = false
        binding.btnRegisterSubmit.text = "Đang đăng ký..."

        lifecycleScope.launch {
            when (val result = AuthRepository.register(this@RegisterActivity, fullName, phone, email, password)) {
                is AuthResult.Error -> {
                    binding.btnRegisterSubmit.isEnabled = true
                    binding.btnRegisterSubmit.text = "Đăng ký"
                    Toast.makeText(this@RegisterActivity, result.message, Toast.LENGTH_LONG).show()
                }
                is AuthResult.Success -> {
                    TicketRepository.clearCache()
                    MembershipRepository.clearCache()
                    NotificationRepository.clearCache()
                    DriverScheduleRepository.clearCache()
                    StaffReviewRepository.clearCache()
                    RecentSearchRepository.clearCache()

                    sessionManager.saveAuth(result.token, result.user)
                    sessionManager.saveRememberMe(true, phone)

                    Toast.makeText(this@RegisterActivity, "Đăng ký tài khoản thành công!", Toast.LENGTH_SHORT).show()

                    val intent = Intent(this@RegisterActivity, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)
                    finish()
                }
            }
        }
    }
}
