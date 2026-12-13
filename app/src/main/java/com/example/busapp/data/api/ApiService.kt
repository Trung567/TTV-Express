package com.example.busapp.data.api

import com.example.busapp.data.model.*
import retrofit2.Response
import retrofit2.http.*

interface ApiService {

    // ==================== AUTH ====================
    @POST("auth/register")
    suspend fun register(@Body request: RegisterRequest): Response<BaseResponse<AuthData>>

    @POST("auth/login")
    suspend fun login(@Body request: LoginRequest): Response<BaseResponse<AuthData>>

    @GET("auth/profile")
    suspend fun getProfile(): Response<BaseResponse<User>>

    @PUT("auth/profile")
    suspend fun updateProfile(@Body request: UpdateProfileRequest): Response<BaseResponse<AuthData>>

    @PUT("auth/change-password")
    suspend fun changePassword(@Body request: ChangePasswordRequest): Response<BaseResponse<Any>>

    // ==================== ROUTES & TRIPS ====================
    @GET("routes")
    suspend fun getRoutes(): Response<BaseResponse<List<Route>>>

    @GET("trips/search")
    suspend fun searchTrips(
        @Query("origin") origin: String? = null,
        @Query("destination") destination: String? = null,
        @Query("date") date: String? = null,
        @Query("bus_class") busClass: String? = null
    ): Response<BaseResponse<List<Trip>>>

    @GET("trips/{id}")
    suspend fun getTripById(@Path("id") tripId: Int): Response<BaseResponse<Trip>>

    // ==================== SEATS ====================
    @GET("seats/{tripId}")
    suspend fun getTripSeats(@Path("tripId") tripId: Int): Response<BaseResponse<SeatLayoutData>>

    @POST("seats/{tripId}/hold")
    suspend fun holdSeats(
        @Path("tripId") tripId: Int,
        @Body request: HoldSeatsRequest
    ): Response<BaseResponse<HoldSeatsData>>

    @POST("seats/{tripId}/release")
    suspend fun releaseSeats(
        @Path("tripId") tripId: Int,
        @Body request: HoldSeatsRequest
    ): Response<BaseResponse<Any>>

    // ==================== VOUCHERS & MEMBERSHIP ====================
    @GET("vouchers/available")
    suspend fun getAvailableVouchers(
        @Query("order_amount") orderAmount: Double,
        @Query("seat_count") seatCount: Int,
        @Query("departure_date") departureDate: String? = null
    ): Response<BaseResponse<AvailableVouchersResponse>>

    @GET("vouchers/membership/me")
    suspend fun getMyMembership(): Response<BaseResponse<MembershipMeResponse>>

    // ==================== BOOKINGS, TICKETS & PAYMENTS ====================
    @POST("bookings")
    suspend fun createBooking(@Body request: BookingRequest): Response<BaseResponse<BookingData>>

    @GET("bookings/my-tickets")
    suspend fun getMyTickets(): Response<BaseResponse<List<Ticket>>>

    @POST("bookings/{bookingCode}/cancel")
    suspend fun cancelBooking(@Path("bookingCode") bookingCode: String): Response<BaseResponse<CancelBookingData>>

    @POST("bookings/{bookingCode}/exchange-seats")
    suspend fun exchangeSeats(
        @Path("bookingCode") bookingCode: String,
        @Body request: ExchangeSeatsRequest
    ): Response<BaseResponse<Any>>

    @POST("payments/sepay/prepare")
    suspend fun prepareSePayPayment(@Body request: SePayPrepareRequest): Response<BaseResponse<SePayPrepareData>>

    @GET("payments/sepay/status/{bookingId}")
    suspend fun getSePayBookingStatus(
        @Path("bookingId") bookingId: Int,
        @Query("force") force: Int? = null
    ): Response<BaseResponse<SePayStatusData>>

    @POST("payments/sepay/cancel/{bookingId}")
    suspend fun cancelPendingSePayBooking(@Path("bookingId") bookingId: Int): Response<BaseResponse<Any>>

    @POST("payments/sandbox/process")
    suspend fun processPayment(@Body request: SandboxPaymentRequest): Response<BaseResponse<PaymentResultData>>

    // ==================== STAFF (DRIVER / ASSISTANT) ====================
    @GET("bookings/search-tickets")
    suspend fun searchTickets(
        @Query("phone") phone: String? = null,
        @Query("qr_code") qrCode: String? = null,
        @Query("trip_id") tripId: Int? = null
    ): Response<BaseResponse<List<Ticket>>>

    @PUT("bookings/tickets/{ticketId}/pick-up")
    suspend fun markPickedUp(@Path("ticketId") ticketId: Int): Response<BaseResponse<Any>>

    @PUT("bookings/bookings/{bookingId}/drop-off")
    suspend fun markBookingDroppedOff(@Path("bookingId") bookingId: Int): Response<BaseResponse<Any>>

    @PUT("bookings/bookings/{bookingId}/passenger-status")
    suspend fun updateBookingPassengerStatus(
        @Path("bookingId") bookingId: Int,
        @Body body: Map<String, String>
    ): Response<BaseResponse<Any>>

    @GET("trips/staff/schedule")
    suspend fun getStaffSchedule(
        @Query("date") date: String? = null,
        @Query("from_date") fromDate: String? = null,
        @Query("to_date") toDate: String? = null
    ): Response<BaseResponse<List<StaffShiftDto>>>

    @GET("trips/staff/history")
    suspend fun getStaffTripHistory(
        @Query("date") date: String? = null,
        @Query("limit") limit: Int = 20
    ): Response<BaseResponse<List<StaffHistoryTripDto>>>

    @GET("trips/staff/stats")
    suspend fun getStaffStats(): Response<BaseResponse<StaffStatsResponse>>

    @GET("trips/driver/my-trips")
    suspend fun getDriverTrips(): Response<BaseResponse<List<StaffShiftDto>>>

    @POST("trips/{tripId}/respond")
    suspend fun respondTrip(
        @Path("tripId") tripId: Int,
        @Body body: Map<String, String>
    ): Response<BaseResponse<Any>>

    @POST("trips/{tripId}/start")
    suspend fun startTrip(@Path("tripId") tripId: Int): Response<BaseResponse<Any>>

    @POST("trips/{tripId}/complete")
    suspend fun completeTrip(@Path("tripId") tripId: Int): Response<BaseResponse<Any>>

    // ==================== REVIEWS, NOTIFICATIONS & RECENT SEARCHES ====================
    @POST("reviews")
    suspend fun submitReview(@Body request: SubmitReviewRequest): Response<BaseResponse<Any>>

    @GET("reviews/my-ticket-ids")
    suspend fun getMySubmittedReviewTicketIds(): Response<BaseResponse<List<Int>>>

    @GET("reviews/my-reviews")
    suspend fun getMyReviews(): Response<BaseResponse<List<MyReviewItemDto>>>

    @GET("reviews/staff/{staffId}")
    suspend fun getStaffPublicProfile(@Path("staffId") staffId: Int): Response<BaseResponse<StaffPublicProfileResponse>>

    @GET("notifications")
    suspend fun getNotifications(): Response<BaseResponse<List<NotificationDto>>>

    @PUT("notifications/{id}/read")
    suspend fun markNotificationRead(@Path("id") id: String): Response<BaseResponse<Any>>

    @PUT("notifications/read-all")
    suspend fun markAllNotificationsRead(): Response<BaseResponse<Any>>

    @GET("recent-searches")
    suspend fun getRecentSearches(): Response<BaseResponse<List<RecentSearchDto>>>

    @POST("recent-searches")
    suspend fun addRecentSearch(@Body request: AddRecentSearchRequest): Response<BaseResponse<Any>>

    @DELETE("recent-searches")
    suspend fun clearRecentSearches(): Response<BaseResponse<Any>>

    // ==================== CHAT (AI BOT & ADMIN SUPPORT) ====================
    @GET("chat/messages")
    suspend fun getChatMessages(
        @Query("mode") mode: String
    ): Response<BaseResponse<ChatMessagesResponse>>

    @POST("chat/messages")
    suspend fun sendChatMessage(
        @Body request: SendChatMessageRequest
    ): Response<BaseResponse<SendChatMessageResponse>>

    @DELETE("chat/messages/ai")
    suspend fun clearAiChatHistory(): Response<BaseResponse<Any>>

    @GET("chat/unread-count")
    suspend fun getChatUnreadCount(): Response<BaseResponse<ChatUnreadCountResponse>>
}
