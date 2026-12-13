package com.example.busapp.ui.auth

import android.content.Context
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.data.model.ChangePasswordRequest
import com.example.busapp.data.model.LoginRequest
import com.example.busapp.data.model.RegisterRequest
import com.example.busapp.data.model.UpdateProfileRequest
import com.example.busapp.data.model.User

sealed class AuthResult {
    data class Success(val user: User, val token: String) : AuthResult()
    data class Error(val message: String) : AuthResult()
}

sealed class SimpleActionResult {
    data class Success(val message: String) : SimpleActionResult()
    data class Error(val message: String) : SimpleActionResult()
}

object AuthRepository {

    private val PHONE_REGEX = Regex("^0[0-9]{9}$")
    private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    suspend fun login(context: Context, identifier: String, password: String): AuthResult {
        val trimmedId = identifier.trim()
        val trimmedPass = password.trim()

        if (trimmedId.isEmpty()) {
            return AuthResult.Error("Vui lòng nhập số điện thoại hoặc email.")
        }
        if (trimmedPass.isEmpty()) {
            return AuthResult.Error("Vui lòng nhập mật khẩu.")
        }

        return try {
            val api = RetrofitClient.getInstance(context)
            val response = api.login(LoginRequest(identifier = trimmedId, phone = trimmedId, password = trimmedPass))
            val body = response.body()
            if (response.isSuccessful && body?.success == true && body.data != null) {
                AuthResult.Success(body.data.user, body.data.token)
            } else {
                val msg = body?.message
                    ?: RetrofitClient.extractErrorMessage(response, "Số điện thoại/email hoặc mật khẩu không chính xác.")
                AuthResult.Error(msg)
            }
        } catch (e: Exception) {
            AuthResult.Error("Không thể kết nối máy chủ (${RetrofitClient.BASE_URL}). Vui lòng kiểm tra backend đã chạy chưa.")
        }
    }

    suspend fun register(
        context: Context,
        fullName: String,
        phone: String,
        email: String,
        password: String
    ): AuthResult {
        val trimmedName = fullName.trim()
        val trimmedPhone = phone.trim()
        val trimmedEmail = email.trim().lowercase()
        val trimmedPass = password.trim()

        if (trimmedName.length < 2) {
            return AuthResult.Error("Vui lòng nhập họ và tên hợp lệ.")
        }

        if (!PHONE_REGEX.matches(trimmedPhone)) {
            return AuthResult.Error("Vui lòng nhập số điện thoại hợp lệ (10 số, bắt đầu bằng 0).")
        }

        if (!EMAIL_REGEX.matches(trimmedEmail)) {
            return AuthResult.Error("Vui lòng nhập địa chỉ email hợp lệ.")
        }

        if (trimmedPass.length < 6) {
            return AuthResult.Error("Mật khẩu cần tối thiểu 6 ký tự.")
        }

        return try {
            val api = RetrofitClient.getInstance(context)
            val response = api.register(
                RegisterRequest(
                    name = trimmedName,
                    phone = trimmedPhone,
                    email = trimmedEmail,
                    password = trimmedPass,
                    role = "KHACH_HANG"
                )
            )
            val body = response.body()
            if (response.isSuccessful && body?.success == true && body.data != null) {
                AuthResult.Success(body.data.user, body.data.token)
            } else {
                val msg = body?.message
                    ?: RetrofitClient.extractErrorMessage(response, "Đăng ký không thành công.")
                AuthResult.Error(msg)
            }
        } catch (e: Exception) {
            AuthResult.Error("Không thể kết nối máy chủ. Vui lòng kiểm tra backend đã chạy chưa.")
        }
    }

    suspend fun updateProfile(
        context: Context,
        fullName: String,
        phone: String,
        email: String
    ): AuthResult {
        val trimmedName = fullName.trim()
        val trimmedPhone = phone.trim()
        val trimmedEmail = email.trim().lowercase()

        if (trimmedName.length < 2 || trimmedName.length > 100) {
            return AuthResult.Error("Họ và tên phải từ 2 đến 100 ký tự.")
        }

        if (!PHONE_REGEX.matches(trimmedPhone)) {
            return AuthResult.Error("Số điện thoại không hợp lệ (10 chữ số, bắt đầu bằng 0).")
        }

        if (!EMAIL_REGEX.matches(trimmedEmail)) {
            return AuthResult.Error("Địa chỉ Gmail/Email không hợp lệ.")
        }

        return try {
            val api = RetrofitClient.getInstance(context)
            val response = api.updateProfile(
                UpdateProfileRequest(
                    name = trimmedName,
                    phone = trimmedPhone,
                    email = trimmedEmail
                )
            )
            val body = response.body()
            if (response.isSuccessful && body?.success == true && body.data != null) {
                AuthResult.Success(body.data.user, body.data.token)
            } else {
                val msg = body?.message
                    ?: RetrofitClient.extractErrorMessage(response, "Cập nhật thông tin thất bại.")
                AuthResult.Error(msg)
            }
        } catch (e: Exception) {
            AuthResult.Error("Không thể kết nối máy chủ. Vui lòng kiểm tra kết nối mạng.")
        }
    }

    suspend fun changePassword(
        context: Context,
        currentPassword: String,
        newPassword: String,
        confirmPassword: String
    ): SimpleActionResult {
        if (currentPassword.isEmpty()) {
            return SimpleActionResult.Error("Vui lòng nhập mật khẩu hiện tại.")
        }
        if (newPassword.length < 6) {
            return SimpleActionResult.Error("Mật khẩu mới cần tối thiểu 6 ký tự.")
        }
        if (newPassword != confirmPassword) {
            return SimpleActionResult.Error("Mật khẩu xác nhận không khớp.")
        }
        if (newPassword == currentPassword) {
            return SimpleActionResult.Error("Mật khẩu mới phải khác mật khẩu hiện tại.")
        }

        return try {
            val api = RetrofitClient.getInstance(context)
            val response = api.changePassword(
                ChangePasswordRequest(
                    current_password = currentPassword,
                    new_password = newPassword,
                    confirm_password = confirmPassword
                )
            )
            val body = response.body()
            if (response.isSuccessful && body?.success == true) {
                SimpleActionResult.Success(body.message ?: "Đổi mật khẩu thành công.")
            } else {
                val msg = body?.message
                    ?: RetrofitClient.extractErrorMessage(response, "Đổi mật khẩu thất bại.")
                SimpleActionResult.Error(msg)
            }
        } catch (e: Exception) {
            SimpleActionResult.Error("Không thể kết nối máy chủ. Vui lòng kiểm tra kết nối mạng.")
        }
    }
}
