package com.example.busapp.ui.notifications

import android.content.Context
import com.example.busapp.data.api.RetrofitClient

enum class NotificationAction {
    NONE,
    OPEN_SCHEDULE,
    OPEN_SHIFT_DETAIL,
    OPEN_TICKETS,
    OPEN_MEMBERSHIP
}

data class AppNotification(
    val id: String,
    val timeLabel: String,
    val categoryTag: String,
    val title: String,
    val message: String,
    var isUnread: Boolean,
    val action: NotificationAction = NotificationAction.NONE,
    val shiftId: String? = null
)

object NotificationRepository {

    private val notifications = mutableListOf<AppNotification>()

    fun clearCache() {
        notifications.clear()
    }

    suspend fun refreshFromApi(context: Context): List<AppNotification> {
        return try {
            val response = RetrofitClient.getInstance(context).getNotifications()
            if (response.isSuccessful && response.body()?.success == true) {
                val mapped = response.body()?.data.orEmpty().map { dto ->
                    val action = when (dto.action_type.uppercase()) {
                        "OPEN_SCHEDULE" -> NotificationAction.OPEN_SCHEDULE
                        "OPEN_SHIFT_DETAIL" -> NotificationAction.OPEN_SHIFT_DETAIL
                        "OPEN_TICKETS" -> NotificationAction.OPEN_TICKETS
                        "OPEN_MEMBERSHIP" -> NotificationAction.OPEN_MEMBERSHIP
                        else -> NotificationAction.NONE
                    }
                    AppNotification(
                        id = dto.id,
                        timeLabel = dto.time_label,
                        categoryTag = dto.category_tag,
                        title = dto.title,
                        message = dto.message,
                        isUnread = dto.is_unread,
                        action = action,
                        shiftId = dto.reference_id
                    )
                }
                notifications.clear()
                notifications.addAll(mapped)
            }
            notifications.toList()
        } catch (_: Exception) {
            notifications.toList()
        }
    }

    fun getNotificationsForRole(role: String?): MutableList<AppNotification> = notifications

    fun getUnreadCount(role: String?): Int = notifications.count { it.isUnread }

    fun markAsRead(role: String?, notificationId: String) {
        notifications.find { it.id == notificationId }?.isUnread = false
    }

    suspend fun markAsReadAsync(context: Context, notificationId: String) {
        notifications.find { it.id == notificationId }?.isUnread = false
        try {
            RetrofitClient.getInstance(context).markNotificationRead(notificationId)
        } catch (_: Exception) {
        }
    }

    fun markAllAsRead(role: String?) {
        notifications.forEach { it.isUnread = false }
    }

    suspend fun markAllAsReadAsync(context: Context) {
        notifications.forEach { it.isUnread = false }
        try {
            RetrofitClient.getInstance(context).markAllNotificationsRead()
        } catch (_: Exception) {
        }
    }
}
