package com.example.busapp.ui.auth

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.busapp.MainActivity
import com.example.busapp.data.repository.SessionManager
import com.example.busapp.databinding.ActivitySplashBinding

class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private val handler = Handler(Looper.getMainLooper())
    private var navigated = false

    private val localNetworkPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        proceedToNextScreen()
    }

    private val navigateRunnable = Runnable {
        if (Build.VERSION.SDK_INT >= 37 &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_LOCAL_NETWORK
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            localNetworkPermissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        } else {
            proceedToNextScreen()
        }
    }

    private fun proceedToNextScreen() {
        if (navigated || isFinishing) return
        navigated = true

        val sessionManager = SessionManager(this)
        val token = sessionManager.getToken()
        // Xóa session cũ sử dụng mock token không phải JWT chuẩn (3 phần cách nhau bằng dấu chấm)
        if (!token.isNullOrBlank() && token.count { it == '.' } != 2) {
            sessionManager.clearSession()
        }

        val hasActiveSession = sessionManager.isLoggedIn() &&
            sessionManager.getUser() != null &&
            sessionManager.isRememberMeEnabled()

        val nextIntent = if (hasActiveSession) {
            Intent(this, MainActivity::class.java)
        } else {
            Intent(this, LoginActivity::class.java)
        }

        startActivity(nextIntent)
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.splashBrandContainer.alpha = 0f
        binding.splashBrandContainer.translationY = 24f
        binding.splashBrandContainer.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(550L)
            .start()

        handler.postDelayed(navigateRunnable, 1500L)
    }

    override fun onDestroy() {
        handler.removeCallbacks(navigateRunnable)
        super.onDestroy()
    }
}
