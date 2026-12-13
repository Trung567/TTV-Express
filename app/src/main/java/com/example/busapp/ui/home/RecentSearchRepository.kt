package com.example.busapp.ui.home

import android.content.Context
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.data.model.AddRecentSearchRequest
import java.util.Locale

data class RecentSearchItem(
    val origin: String,
    val destination: String,
    val departureDate: String,
    val busClass: String,
    val departureIso: String? = null
)

object RecentSearchRepository {

    private const val MAX_ITEMS = 6
    private val items = mutableListOf<RecentSearchItem>()

    fun clearCache() {
        items.clear()
    }

    fun getRecentSearches(): List<RecentSearchItem> = items.toList()

    suspend fun refreshFromApi(context: Context): List<RecentSearchItem> {
        return try {
            val response = RetrofitClient.getInstance(context).getRecentSearches()
            if (response.isSuccessful && response.body()?.success == true) {
                val remote = response.body()?.data.orEmpty().map { dto ->
                    RecentSearchItem(
                        origin = dto.origin,
                        destination = dto.destination,
                        departureDate = dto.departure_date,
                        busClass = if (dto.bus_class.equals("VIP", ignoreCase = true)) "VIP" else "Thường",
                        departureIso = dto.departure_iso
                    )
                }
                items.clear()
                items.addAll(remote.take(MAX_ITEMS))
            }
            items.toList()
        } catch (_: Exception) {
            items.toList()
        }
    }

    fun addSearch(item: RecentSearchItem) {
        items.removeAll {
            it.origin.equals(item.origin, ignoreCase = true) &&
                it.destination.equals(item.destination, ignoreCase = true) &&
                it.busClass.equals(item.busClass, ignoreCase = true)
        }
        items.add(0, item)
        while (items.size > MAX_ITEMS) {
            items.removeAt(items.lastIndex)
        }
    }

    suspend fun addSearchAsync(
        context: Context,
        item: RecentSearchItem,
        departureIsoDate: String? = null
    ) {
        addSearch(item.copy(departureIso = departureIsoDate ?: item.departureIso))
        try {
            val iso = departureIsoDate ?: parseDisplayDateToIso(item.departureDate)
            val busClassCode = if (item.busClass.equals("VIP", ignoreCase = true)) "VIP" else "THUONG"
            RetrofitClient.getInstance(context).addRecentSearch(
                AddRecentSearchRequest(
                    origin = item.origin,
                    destination = item.destination,
                    bus_class = busClassCode,
                    departure_date = iso
                )
            )
        } catch (_: Exception) {
            // Bỏ qua lỗi mạng khi lưu lịch sử tìm kiếm
        }
    }

    fun clearAll() {
        items.clear()
    }

    suspend fun clearAllAsync(context: Context) {
        items.clear()
        try {
            RetrofitClient.getInstance(context).clearRecentSearches()
        } catch (_: Exception) {
        }
    }

    fun parseDisplayDateToIso(displayDate: String): String? {
        val match = Regex("(\\d{1,2})/(\\d{1,2})/(\\d{4})").find(displayDate) ?: return null
        val day = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val year = match.groupValues[3].toIntOrNull() ?: return null
        return String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
    }
}
