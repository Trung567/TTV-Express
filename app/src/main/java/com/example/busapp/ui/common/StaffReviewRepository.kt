package com.example.busapp.ui.common

import android.content.Context
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.data.model.StaffHistoryTripDto
import com.example.busapp.data.model.StaffPublicProfileResponse
import com.example.busapp.data.model.StaffReviewDto
import com.example.busapp.data.model.StaffStatsResponse
import com.example.busapp.data.model.SubmitReviewRequest
import java.util.Calendar
import java.util.Locale

enum class StaffRoleType(val label: String) {
    DRIVER("Tài xế"),
    ASSISTANT("Phụ xe")
}

data class StaffReview(
    val id: String,
    val roleType: StaffRoleType,
    val staffName: String,
    val customerName: String,
    val routeName: String,
    val tripTime: String,
    val rating: Int,
    val comment: String,
    val createdAt: String,
    val ticketId: Int? = null
)

data class CompletedStaffTrip(
    val route: String,
    val shortTitle: String,
    val date: String,
    val timeRange: String,
    val startTime: String,
    val passengerSummary: String,
    val assistantRating: String,
    val tripId: Int = 0
)

data class StaffPublicProfile(
    val staffId: Int,
    val staffName: String,
    val staffPhone: String?,
    val roleType: StaffRoleType,
    val totalCompletedTrips: Int,
    val onTimeRate: String,
    val averageRating: Double,
    val totalReviews: Int,
    val reviews: List<StaffReview>
)

object StaffReviewRepository {

    var totalCompletedTrips: Int = 0
        private set
    var onTimeRate: String = "100%"
        private set
    var averageRating: Double = 0.0
        private set
    var totalReviews: Int = 0
        private set

    private val recentCompletedTrips = mutableListOf<CompletedStaffTrip>()
    private val completedTripsByDateIso = mutableMapOf<String, List<CompletedStaffTrip>>()
    private val reviews = mutableListOf<StaffReview>()
    private val myReviewsByKey = mutableMapOf<Pair<Int, StaffRoleType>, StaffReview>()
    private val submittedTicketIds = mutableSetOf<Int>()

    fun clearCache() {
        totalCompletedTrips = 0
        onTimeRate = "100%"
        averageRating = 0.0
        totalReviews = 0
        recentCompletedTrips.clear()
        completedTripsByDateIso.clear()
        reviews.clear()
        myReviewsByKey.clear()
        submittedTicketIds.clear()
    }

    private fun parseRoleType(rawRole: String?): StaffRoleType {
        return if (rawRole.equals("ASSISTANT", ignoreCase = true) ||
            rawRole.equals("PHU_XE", ignoreCase = true)
        ) {
            StaffRoleType.ASSISTANT
        } else {
            StaffRoleType.DRIVER
        }
    }

    private fun mapReviewDto(dto: StaffReviewDto): StaffReview {
        return StaffReview(
            id = dto.id,
            roleType = parseRoleType(dto.staff_role),
            staffName = dto.staff_name,
            customerName = dto.customer_name,
            routeName = dto.route_name,
            tripTime = dto.trip_time,
            rating = dto.rating,
            comment = dto.comment,
            createdAt = dto.created_at,
            ticketId = dto.ticket_id
        )
    }

    private fun mapHistoryTrip(dto: StaffHistoryTripDto): CompletedStaffTrip {
        return CompletedStaffTrip(
            route = dto.route,
            shortTitle = dto.short_title,
            date = dto.date,
            timeRange = dto.time_range,
            startTime = dto.start_time,
            passengerSummary = dto.passenger_summary,
            assistantRating = dto.assistant_rating,
            tripId = dto.trip_id
        )
    }

    suspend fun refreshStatsFromApi(context: Context): Result<StaffStatsResponse> {
        return try {
            val response = RetrofitClient.getInstance(context).getStaffStats()
            if (response.isSuccessful && response.body()?.success == true) {
                val data = response.body()?.data
                if (data != null) {
                    totalCompletedTrips = data.total_completed_trips
                    onTimeRate = data.on_time_rate
                    averageRating = data.average_rating
                    totalReviews = data.total_reviews

                    recentCompletedTrips.clear()
                    recentCompletedTrips.addAll(data.recent_completed_trips.map(::mapHistoryTrip))

                    reviews.clear()
                    reviews.addAll(data.reviews.map(::mapReviewDto))
                    return Result.success(data)
                }
            }
            Result.failure(
                Exception(RetrofitClient.extractErrorMessage(response, "Không thể tải thống kê nhân viên"))
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchStaffPublicProfile(
        context: Context,
        staffId: Int
    ): Result<StaffPublicProfile> {
        return try {
            val response = RetrofitClient.getInstance(context).getStaffPublicProfile(staffId)
            if (response.isSuccessful && response.body()?.success == true) {
                val dto: StaffPublicProfileResponse? = response.body()?.data
                if (dto != null) {
                    return Result.success(
                        StaffPublicProfile(
                            staffId = dto.staff_id,
                            staffName = dto.staff_name,
                            staffPhone = dto.staff_phone,
                            roleType = parseRoleType(dto.staff_role),
                            totalCompletedTrips = dto.total_completed_trips,
                            onTimeRate = dto.on_time_rate,
                            averageRating = dto.average_rating,
                            totalReviews = dto.total_reviews,
                            reviews = dto.reviews.map(::mapReviewDto)
                        )
                    )
                }
            }
            Result.failure(
                Exception(RetrofitClient.extractErrorMessage(response, "Không thể tải thông tin nhân sự"))
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchCompletedTripsForDate(
        context: Context,
        date: Calendar
    ): Result<List<CompletedStaffTrip>> {
        val dateIso = formatIsoDate(date)
        return try {
            val response = RetrofitClient.getInstance(context).getStaffTripHistory(date = dateIso, limit = 50)
            if (response.isSuccessful && response.body()?.success == true) {
                val mapped = response.body()?.data.orEmpty().map(::mapHistoryTrip)
                completedTripsByDateIso[dateIso] = mapped
                Result.success(mapped)
            } else {
                Result.failure(
                    Exception(RetrofitClient.extractErrorMessage(response, "Không thể tải lịch sử chuyến xe"))
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshMyReviews(context: Context): Result<Unit> {
        return try {
            val response = RetrofitClient.getInstance(context).getMyReviews()
            if (response.isSuccessful && response.body()?.success == true) {
                myReviewsByKey.clear()
                submittedTicketIds.clear()
                response.body()?.data.orEmpty().forEach { dto ->
                    val role = parseRoleType(dto.staff_role)
                    val review = StaffReview(
                        id = dto.id,
                        roleType = role,
                        staffName = dto.staff_name,
                        customerName = "",
                        routeName = dto.route_name,
                        tripTime = "",
                        rating = dto.rating,
                        comment = dto.comment,
                        createdAt = dto.created_at,
                        ticketId = dto.ticket_id
                    )
                    myReviewsByKey[dto.ticket_id to role] = review
                    submittedTicketIds.add(dto.ticket_id)
                }
                Result.success(Unit)
            } else {
                refreshSubmittedTicketIds(context)
                Result.failure(
                    Exception(RetrofitClient.extractErrorMessage(response, "Không thể tải lịch sử đánh giá"))
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshSubmittedTicketIds(context: Context): Set<Int> {
        return try {
            val response = RetrofitClient.getInstance(context).getMySubmittedReviewTicketIds()
            if (response.isSuccessful && response.body()?.success == true) {
                submittedTicketIds.clear()
                submittedTicketIds.addAll(response.body()?.data.orEmpty())
            }
            submittedTicketIds.toSet()
        } catch (_: Exception) {
            submittedTicketIds.toSet()
        }
    }

    suspend fun submitReviewApi(
        context: Context,
        ticketId: Int,
        driverRating: Int?,
        driverComment: String?,
        assistantRating: Int?,
        assistantComment: String?,
        staffName: String = "",
        routeName: String = ""
    ): Result<String> {
        return try {
            val response = RetrofitClient.getInstance(context).submitReview(
                SubmitReviewRequest(
                    ticket_id = ticketId,
                    driver_rating = driverRating,
                    driver_comment = driverComment,
                    assistant_rating = assistantRating,
                    assistant_comment = assistantComment
                )
            )
            if (response.isSuccessful && response.body()?.success == true) {
                submittedTicketIds.add(ticketId)
                if (driverRating != null) {
                    myReviewsByKey[ticketId to StaffRoleType.DRIVER] = StaffReview(
                        id = "local_${ticketId}_driver",
                        roleType = StaffRoleType.DRIVER,
                        staffName = staffName,
                        customerName = "",
                        routeName = routeName,
                        tripTime = "",
                        rating = driverRating,
                        comment = driverComment.orEmpty(),
                        createdAt = "",
                        ticketId = ticketId
                    )
                }
                if (assistantRating != null) {
                    myReviewsByKey[ticketId to StaffRoleType.ASSISTANT] = StaffReview(
                        id = "local_${ticketId}_assistant",
                        roleType = StaffRoleType.ASSISTANT,
                        staffName = staffName,
                        customerName = "",
                        routeName = routeName,
                        tripTime = "",
                        rating = assistantRating,
                        comment = assistantComment.orEmpty(),
                        createdAt = "",
                        ticketId = ticketId
                    )
                }
                Result.success(response.body()?.message ?: "Cảm ơn bạn đã gửi đánh giá!")
            } else {
                Result.failure(
                    Exception(RetrofitClient.extractErrorMessage(response, "Gửi đánh giá thất bại"))
                )
            }
        } catch (e: Exception) {
            Result.failure(Exception("Lỗi kết nối máy chủ: ${e.localizedMessage}"))
        }
    }

    fun getRecentCompletedTrips(limit: Int = 10): List<CompletedStaffTrip> =
        recentCompletedTrips.take(limit)

    fun getCompletedTripsForDate(date: Calendar): List<CompletedStaffTrip> {
        val dateIso = formatIsoDate(date)
        return completedTripsByDateIso[dateIso].orEmpty()
    }

    fun getReviewsForRole(roleType: StaffRoleType): List<StaffReview> =
        reviews.filter { it.roleType == roleType }

    fun getAverageRating(roleType: StaffRoleType): Double {
        val list = getReviewsForRole(roleType)
        if (list.isEmpty()) return averageRating
        return list.map { it.rating }.average()
    }

    fun getReviewCount(roleType: StaffRoleType): Int {
        val list = getReviewsForRole(roleType)
        return if (list.isNotEmpty()) list.size else totalReviews
    }

    fun getCustomerReviewForTicket(ticketId: Int, roleType: StaffRoleType): StaffReview? =
        myReviewsByKey[ticketId to roleType]
            ?: reviews.find { it.ticketId == ticketId && it.roleType == roleType }

    private fun formatIsoDate(date: Calendar): String {
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            date.get(Calendar.YEAR),
            date.get(Calendar.MONTH) + 1,
            date.get(Calendar.DAY_OF_MONTH)
        )
    }
}
