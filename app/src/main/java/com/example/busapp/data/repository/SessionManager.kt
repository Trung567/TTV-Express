package com.example.busapp.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.example.busapp.data.model.User
import com.google.gson.Gson

class SessionManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("BusAppSession", Context.MODE_PRIVATE)
    private val gson = Gson()

    companion object {
        private const val KEY_TOKEN = "jwt_token"
        private const val KEY_USER = "user_info"
        private const val KEY_REMEMBER_ME = "remember_me"
        private const val KEY_REMEMBERED_ID = "remembered_identifier"
    }

    fun saveAuth(token: String, user: User) {
        prefs.edit().apply {
            putString(KEY_TOKEN, token)
            putString(KEY_USER, gson.toJson(user))
            apply()
        }
    }

    fun saveRememberMe(enabled: Boolean, identifier: String) {
        prefs.edit().apply {
            putBoolean(KEY_REMEMBER_ME, enabled)
            if (enabled && identifier.isNotBlank()) {
                putString(KEY_REMEMBERED_ID, identifier)
            } else if (!enabled) {
                remove(KEY_REMEMBERED_ID)
            }
            apply()
        }
    }

    fun isRememberMeEnabled(): Boolean = prefs.getBoolean(KEY_REMEMBER_ME, false)

    fun getRememberedIdentifier(): String? = prefs.getString(KEY_REMEMBERED_ID, null)

    fun getToken(): String? = prefs.getString(KEY_TOKEN, null)

    fun getUser(): User? {
        val userJson = prefs.getString(KEY_USER, null) ?: return null
        return try {
            gson.fromJson(userJson, User::class.java)
        } catch (e: Exception) {
            null
        }
    }

    fun isLoggedIn(): Boolean = getToken() != null

    fun clearSession() {
        val savedIdentifier = getRememberedIdentifier()
        prefs.edit().apply {
            remove(KEY_TOKEN)
            remove(KEY_USER)
            putBoolean(KEY_REMEMBER_ME, false)
            if (!savedIdentifier.isNullOrBlank()) {
                putString(KEY_REMEMBERED_ID, savedIdentifier)
            }
            apply()
        }
    }
}
