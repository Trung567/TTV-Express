package com.example.busapp.ui.profile

import android.os.Bundle
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.example.busapp.R
import com.example.busapp.data.repository.SessionManager
import com.example.busapp.databinding.ActivityAccountSettingsBinding
import com.example.busapp.ui.auth.AuthRepository
import com.example.busapp.ui.auth.AuthResult
import com.example.busapp.ui.auth.SimpleActionResult
import kotlinx.coroutines.launch

class AccountSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAccountSettingsBinding
    private lateinit var sessionManager: SessionManager

    private var isCurrentPasswordVisible = false
    private var isNewPasswordVisible = false
    private var isConfirmPasswordVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAccountSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sessionManager = SessionManager(this)
        applyBottomInsets()
        bindInitialProfile()
        setupListeners()
    }

    private fun applyBottomInsets() {
        val baseBottom = binding.scrollSettings.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollSettings) { v, insets ->
            val bottomInset = insets.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime()
            ).bottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, baseBottom + bottomInset)
            insets
        }
    }

    private fun bindInitialProfile() {
        val user = sessionManager.getUser() ?: return
        binding.etSettingsName.setText(user.name)
        binding.etSettingsPhone.setText(user.phone.orEmpty())
        binding.etSettingsEmail.setText(user.email.orEmpty())
    }

    private fun setupListeners() {
        binding.btnSettingsBack.setOnClickListener { finish() }

        binding.etSettingsEmail.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitProfileUpdate()
                true
            } else {
                false
            }
        }

        binding.btnSaveProfile.setOnClickListener {
            submitProfileUpdate()
        }

        binding.btnToggleCurrentPassword.setOnClickListener {
            isCurrentPasswordVisible = !isCurrentPasswordVisible
            togglePasswordVisibility(
                binding.etCurrentPassword,
                binding.btnToggleCurrentPassword,
                isCurrentPasswordVisible
            )
        }

        binding.btnToggleNewPassword.setOnClickListener {
            isNewPasswordVisible = !isNewPasswordVisible
            togglePasswordVisibility(
                binding.etNewPassword,
                binding.btnToggleNewPassword,
                isNewPasswordVisible
            )
        }

        binding.btnToggleConfirmPassword.setOnClickListener {
            isConfirmPasswordVisible = !isConfirmPasswordVisible
            togglePasswordVisibility(
                binding.etConfirmPassword,
                binding.btnToggleConfirmPassword,
                isConfirmPasswordVisible
            )
        }

        binding.etConfirmPassword.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitPasswordChange()
                true
            } else {
                false
            }
        }

        binding.btnChangePassword.setOnClickListener {
            submitPasswordChange()
        }
    }

    private fun togglePasswordVisibility(editText: EditText, toggleView: ImageView, visible: Boolean) {
        if (visible) {
            editText.transformationMethod = HideReturnsTransformationMethod.getInstance()
            toggleView.setImageResource(R.drawable.ic_auth_eye_open)
        } else {
            editText.transformationMethod = PasswordTransformationMethod.getInstance()
            toggleView.setImageResource(R.drawable.ic_auth_eye_off)
        }
        editText.setSelection(editText.text?.length ?: 0)
    }

    private fun submitProfileUpdate() {
        val name = binding.etSettingsName.text.toString().trim()
        val phone = binding.etSettingsPhone.text.toString().trim()
        val email = binding.etSettingsEmail.text.toString().trim().lowercase()

        val currentUser = sessionManager.getUser()
        if (currentUser != null &&
            name == currentUser.name &&
            phone == currentUser.phone.orEmpty() &&
            email.equals(currentUser.email.orEmpty(), ignoreCase = true)
        ) {
            Toast.makeText(this, "Bạn chưa thay đổi thông tin nào.", Toast.LENGTH_SHORT).show()
            return
        }

        binding.btnSaveProfile.isEnabled = false
        binding.btnSaveProfile.text = "Đang lưu..."

        lifecycleScope.launch {
            when (val result = AuthRepository.updateProfile(this@AccountSettingsActivity, name, phone, email)) {
                is AuthResult.Success -> {
                    sessionManager.saveAuth(result.token, result.user)
                    if (sessionManager.isRememberMeEnabled()) {
                        val prevId = sessionManager.getRememberedIdentifier().orEmpty()
                        val updatedIdentifier = if (prevId.contains("@")) {
                            result.user.email.orEmpty()
                        } else {
                            result.user.phone.orEmpty()
                        }
                        if (updatedIdentifier.isNotBlank()) {
                            sessionManager.saveRememberMe(true, updatedIdentifier)
                        }
                    }
                    binding.etSettingsName.setText(result.user.name)
                    binding.etSettingsPhone.setText(result.user.phone.orEmpty())
                    binding.etSettingsEmail.setText(result.user.email.orEmpty())
                    Toast.makeText(
                        this@AccountSettingsActivity,
                        "Cập nhật thông tin tài khoản thành công!",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                is AuthResult.Error -> {
                    Toast.makeText(this@AccountSettingsActivity, result.message, Toast.LENGTH_LONG).show()
                }
            }
            binding.btnSaveProfile.isEnabled = true
            binding.btnSaveProfile.text = "Lưu thông tin"
        }
    }

    private fun submitPasswordChange() {
        val currentPassword = binding.etCurrentPassword.text.toString()
        val newPassword = binding.etNewPassword.text.toString()
        val confirmPassword = binding.etConfirmPassword.text.toString()

        binding.btnChangePassword.isEnabled = false
        binding.btnChangePassword.text = "Đang cập nhật..."

        lifecycleScope.launch {
            when (
                val result = AuthRepository.changePassword(
                    this@AccountSettingsActivity,
                    currentPassword,
                    newPassword,
                    confirmPassword
                )
            ) {
                is SimpleActionResult.Success -> {
                    binding.etCurrentPassword.text?.clear()
                    binding.etNewPassword.text?.clear()
                    binding.etConfirmPassword.text?.clear()
                    Toast.makeText(this@AccountSettingsActivity, result.message, Toast.LENGTH_SHORT).show()
                }
                is SimpleActionResult.Error -> {
                    Toast.makeText(this@AccountSettingsActivity, result.message, Toast.LENGTH_LONG).show()
                }
            }
            binding.btnChangePassword.isEnabled = true
            binding.btnChangePassword.text = "Đổi mật khẩu"
        }
    }
}
