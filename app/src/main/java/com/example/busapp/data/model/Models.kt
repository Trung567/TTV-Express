package com.example.busapp.data.model

import com.google.gson.annotations.SerializedName

data class BaseResponse<T>(
    val success: Boolean,
    val message: String? = null,
    val data: T? = null
)

enum class UserRole {
    KHACH_HANG,
    TAI_XE,
    PHU_XE
}

data class User(
    val id: Int,
    val name: String,
    val phone: String? = null,
    val email: String? = null,
    val role: String, // 'KHACH_HANG', 'TAI_XE', 'PHU_XE', 'DIEU_HANH'
    val driver_license: String? = null,
    val membership_tier: String? = "CHUA_XEP_HANG",
    val qualifying_trips_6m: Int = 0,
    val total_hours_driven: Double = 0.0,
    val total_trips_completed: Int = 0,
    val total_trips_assisted: Int = 0,
    val on_time_rate: Double = 100.0
)

data class AuthData(
    val user: User,
    val token: String
)

data class LoginRequest(
    val identifier: String,
    val phone: String = identifier,
    val password: String
)

data class RegisterRequest(
    val name: String,
    val phone: String,
    val email: String,
    val password: String,
    val role: String = "KHACH_HANG"
)

data class UpdateProfileRequest(
    val name: String,
    val phone: String,
    val email: String
)

data class ChangePasswordRequest(
    val current_password: String,
    val new_password: String,
    val confirm_password: String
)

data class RouteStop(
    val id: Int,
    val route_id: Int,
    val stop_name: String,
    val address: String? = null,
    val stop_order: Int,
    val estimated_offset_minutes: Int = 0,
    val estimated_time: String? = null,
    val pickup_allowed: Boolean = true,
    val dropoff_allowed: Boolean = true
)

data class Route(
    val id: Int,
    val code: String? = null,
    val name: String,
    val origin_province: String? = null,
    val destination_province: String? = null,
    val origin: String,
    val destination: String,
    val direction: String,
    val distance_km: Int = 0,
    val estimated_duration_minutes: Int,
    val base_price: Double = 0.0,
    val base_price_thuong: Double = 0.0,
    val base_price_vip: Double = 0.0,
    val stops: List<RouteStop>? = null
)

data class Trip(
    val id: Int,
    val trip_code: String? = null,
    val route_id: Int,
    val route_name: String,
    val origin: String,
    val destination: String,
    val direction: String,
    val bus_id: Int,
    val plate_number: String,
    val model_name: String? = null,
    val bus_class: String? = "THUONG",
    val seat_capacity: Int = 40,
    val driver_id: Int?,
    val driver_name: String?,
    val driver_phone: String?,
    val assistant_id: Int? = null,
    val assistant_name: String? = null,
    val assistant_phone: String? = null,
    val departure_time: String,
    val arrival_time: String,
    val departure_iso: String? = null,
    val departure_timestamp_millis: Long? = null,
    val price: Double,
    val status: String,
    val available_seats_count: Int = 0,
    val stops: List<RouteStop>? = null,
    val operator_name: String = "TTV Express",
    val bus_type_detail: String = "Thường",
    val rating: Double = 4.9,
    val review_count: Int = 0,
    val pickup_point: String = "",
    val dropoff_point: String = "",
    val duration_text: String = "",
    val ribbon_title: String? = null,
    val ribbon_subtitle: String? = null,
    val ribbon_color_type: String? = null,
    val original_price: Double? = null,
    val discount_percent: Int? = null,
    val coupon_tag: String? = null,
    val is_favorite: Boolean = false
)

data class SeatItem(
    val id: Int,
    val seat_number: Int,
    val seat_code: String,
    val floor: Int,
    val status: String, // 'TRONG', 'DANG_GIU', 'DA_DAT'
    val is_held_by_me: Boolean = false,
    val expires_at: String? = null
)

data class SeatLayoutData(
    val trip_id: Int,
    val total_seats: Int = 40,
    val floor1_seats: List<SeatItem>,
    val floor2_seats: List<SeatItem>
)

data class HoldSeatsRequest(
    val seatCodes: List<String>
)

data class HoldSeatsData(
    val seat_codes: List<String>,
    val hold_minutes: Int,
    val expires_at: String
)

data class BookingRequest(
    val trip_id: Int,
    val pickup_stop_id: Int? = null,
    val dropoff_stop_id: Int? = null,
    val seat_codes: List<String>,
    val passenger_name: String,
    val passenger_phone: String,
    val passenger_email: String? = null,
    val passenger_note: String? = null,
    val voucher_code: String? = null
)

data class BookingData(
    val booking: BookingInfo,
    val seat_codes: List<String>
)

data class BookingInfo(
    val id: Int,
    val booking_code: String,
    val trip_id: Int,
    val original_amount: Double = 0.0,
    val discount_amount: Double = 0.0,
    val total_amount: Double,
    val voucher_code: String? = null,
    val status: String
)

data class ExchangeSeatsRequest(
    val old_seat_codes: List<String>,
    val new_seat_codes: List<String>
)

data class CancelBookingData(
    val booking_code: String,
    val refund_amount: Double
)

data class Ticket(
    val ticket_id: Int,
    val booking_id: Int = 0,
    val trip_id: Int = 0,
    val driver_id: Int? = null,
    val assistant_id: Int? = null,
    val ticket_code: String,
    val seat_code: String,
    val seat_number: Int = 0,
    @SerializedName(value = "qr_code_data", alternate = ["ma_qr"])
    val qr_code_data: String? = "",
    val is_picked_up: Boolean,
    val picked_up_at: String? = null,
    val is_dropped_off: Boolean = false,
    val dropped_off_at: String? = null,
    val estimated_pickup_time: String? = null,
    val estimated_dropoff_time: String? = null,
    val ticket_status: String, // 'ĐÃ ĐẶT', 'ĐANG ĐI', 'ĐÃ ĐI', 'ĐÃ HỦY'
    val booking_code: String,
    val total_amount: Double,
    val departure_time: String,
    val arrival_time: String,
    val route_name: String,
    val origin: String,
    val destination: String,
    val pickup_stop_name: String,
    val dropoff_stop_name: String = "",
    val plate_number: String,
    val driver_name: String?,
    val driver_phone: String?,
    val assistant_name: String? = null,
    val assistant_phone: String? = null,
    val passenger_name: String? = null,
    val passenger_phone: String? = null,
    val refund_amount: Double? = null,
    val seat_exchange_count: Int = 0,
    val departure_timestamp_millis: Long? = null,
    val seat_codes: List<String>? = emptyList(),
    val exchanged_seats: Set<String>? = emptySet()
) {
    /** Chuỗi `ma_qr` hợp lệ của vé điện tử (ưu tiên dữ liệu QR, dự phòng bằng mã vé). */
    val ma_qr: String
        get() = qr_code_data.orEmpty().trim().ifEmpty { ticket_code.trim() }

    fun allSeats(): List<String> =
        seat_codes?.takeIf { it.isNotEmpty() }
            ?: seat_code.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    fun isSeatExchanged(code: String): Boolean =
        exchanged_seats?.any { it.equals(code, ignoreCase = true) } == true

    fun remainingExchangeableSeats(): List<String> =
        allSeats().filter { !isSeatExchanged(it) }
}

data class PassengerManifestItem(
    val ticket_id: Int,
    val passenger_name: String,
    val passenger_phone: String,
    val seat_code: String,
    val pickup_stop: String,
    val dropoff_stop: String,
    var is_picked_up: Boolean = false
)

data class SandboxPaymentRequest(
    val booking_id: Int,
    val action: String = "SUCCESS",
    val payment_method: String = "VIETQR_ONLINE"
)

data class CreatedTicketDto(
    val ticket_id: Int = 0,
    val ticket_code: String = "",
    val seat_code: String = "",
    val seat_number: Int = 0,
    val qr_code_data: String? = null,
    val is_picked_up: Boolean = false,
    val ticket_status: String? = null
)

data class PaymentResultData(
    val transaction_id: String,
    val booking_code: String,
    val tickets: List<CreatedTicketDto>? = null
)

data class SePayPrepareRequest(
    val booking_id: Int? = null,
    val trip_id: Int,
    val pickup_stop_id: Int? = null,
    val dropoff_stop_id: Int? = null,
    val seat_codes: List<String>,
    val passenger_name: String,
    val passenger_phone: String,
    val passenger_email: String? = null,
    val passenger_note: String? = null,
    val voucher_code: String? = null
)

data class SePayInfoDto(
    val bank_code: String = "",
    val account_number: String = "",
    val account_name: String = "",
    val amount: Long = 0L,
    val transfer_content: String = "",
    val qr_url: String = ""
)

data class SePayPrepareData(
    val booking: BookingInfo,
    val seat_codes: List<String> = emptyList(),
    val sepay: SePayInfoDto,
    val tickets: List<CreatedTicketDto>? = null
)

data class SePayStatusData(
    val booking_id: Int,
    val booking_code: String,
    val status: String,
    val is_paid: Boolean = false,
    val original_amount: Double = 0.0,
    val discount_amount: Double = 0.0,
    val total_amount: Double = 0.0,
    val voucher_code: String? = null,
    val payment_status: String = "PENDING",
    val transaction_id: String? = null,
    val paid_at: String? = null,
    val sepay: SePayInfoDto? = null,
    val tickets: List<CreatedTicketDto>? = null
)

// ==================== VOUCHER & MEMBERSHIP ====================

data class VoucherOptionDto(
    val id: String,
    val voucher_id: Int,
    val code: String,
    val title: String,
    val condition_text: String,
    val category: String, // MEMBERSHIP, NEW_CUSTOMER, ORDER_CONDITION
    val discount_type: String,
    val discount_value: Double,
    val max_discount: Double? = null,
    val discount_amount: Double,
    val is_eligible: Boolean,
    val ineligible_reason: String? = null,
    val valid_period_text: String? = null
)

data class AvailableVouchersResponse(
    val membership_tier: String,
    val peak_holiday_name: String? = null,
    val vouchers: List<VoucherOptionDto>
)

data class MembershipVoucherDto(
    val id: String,
    val code: String,
    val title: String,
    val subtitle: String,
    val discount_type: String,
    val discount_value: Double,
    val max_discount: Double? = null,
    val tier: String,
    val valid_period_text: String,
    val is_used: Boolean
)

data class PeakHolidayDto(
    val name: String,
    val start_date: String,
    val end_date: String
)

data class VoucherUsageHistoryDto(
    val voucher_id: String,
    val voucher_code: String,
    val voucher_title: String,
    val saved_amount: Double,
    val used_date: String,
    val booking_code: String? = null
)

data class MembershipMeResponse(
    val tier: String,
    val tier_display_name: String,
    val qualifying_trips_6m: Int,
    val hold_minutes: Int,
    val next_tier: String? = null,
    val trips_to_next_tier: Int = 0,
    val total_saved_amount: Double = 0.0,
    val total_used_vouchers: Int = 0,
    val usage_history: List<VoucherUsageHistoryDto> = emptyList(),
    val vouchers: List<MembershipVoucherDto> = emptyList(),
    val peak_holidays: List<PeakHolidayDto> = emptyList()
)

// ==================== STAFF SCHEDULE, HISTORY, STATS, REVIEWS ====================

data class StaffPassengerDto(
    val booking_id: Int = 0,
    val seat_codes: List<String> = emptyList(),
    val picked_up_seat_codes: List<String> = emptyList(),
    val name: String = "",
    val phone: String = "",
    val pickup_point: String = "",
    val pickup_order: Int = 999,
    val dropoff_point: String = "",
    val dropoff_order: Int = 999,
    val note: String = "",
    val is_picked_up: Boolean = false,
    val picked_up_at: String? = null,
    val is_dropped_off: Boolean = false,
    val dropped_off_at: String? = null
)

data class StaffShiftDto(
    val id: String,
    val trip_id: Int,
    val trip_code: String? = null,
    val date: String,
    val date_display: String? = null,
    val hour: Int,
    val minute: Int,
    val time_text: String,
    val arrival_time: String? = null,
    val route: String,
    val bus_info: String,
    val plate_number: String? = null,
    val driver_name: String? = null,
    val driver_phone: String? = null,
    val assistant_name: String = "",
    val assistant_phone: String = "",
    val total_seats: Int = 40,
    val booked_count: Int = 0,
    val booked_seat_codes: List<String> = emptyList(),
    val holding_seat_codes: List<String> = emptyList(),
    val pickup_stops: List<String> = emptyList(),
    val dropoff_stops: List<String> = emptyList(),
    val status: String = "DA_NHAN",
    val passengers: List<StaffPassengerDto> = emptyList()
)

data class StaffHistoryTripDto(
    val trip_id: Int = 0,
    val trip_code: String? = null,
    val route: String,
    val short_title: String,
    val date: String,
    val time_range: String,
    val start_time: String,
    val passenger_summary: String,
    val assistant_rating: String,
    val plate_number: String? = null
)

data class StaffReviewDto(
    val id: String,
    val staff_role: String,
    val staff_name: String,
    val customer_name: String,
    val route_name: String,
    val trip_time: String,
    val rating: Int,
    val comment: String,
    val created_at: String,
    val ticket_id: Int? = null
)

data class StaffStatsResponse(
    val total_completed_trips: Int,
    val on_time_rate: String,
    val average_rating: Double,
    val total_reviews: Int,
    val recent_completed_trips: List<StaffHistoryTripDto> = emptyList(),
    val reviews: List<StaffReviewDto> = emptyList()
)

data class SubmitReviewRequest(
    val ticket_id: Int,
    val driver_rating: Int?,
    val driver_comment: String?,
    val assistant_rating: Int?,
    val assistant_comment: String?
)

data class MyReviewItemDto(
    val id: String,
    val ticket_id: Int,
    val staff_role: String,
    val staff_name: String,
    val route_name: String,
    val rating: Int,
    val comment: String = "",
    val created_at: String = ""
)

data class StaffPublicProfileResponse(
    val staff_id: Int,
    val staff_name: String,
    val staff_phone: String? = null,
    val staff_role: String,
    val total_completed_trips: Int = 0,
    val on_time_rate: String = "98.5%",
    val average_rating: Double = 0.0,
    val total_reviews: Int = 0,
    val reviews: List<StaffReviewDto> = emptyList()
)

// ==================== NOTIFICATIONS & RECENT SEARCHES ====================

data class NotificationDto(
    val id: String,
    val time_label: String,
    val category_tag: String,
    val title: String,
    val message: String,
    val is_unread: Boolean,
    val action_type: String = "NONE",
    val reference_id: String? = null
)

data class RecentSearchDto(
    val id: Int = 0,
    val origin: String,
    val destination: String,
    val bus_class: String,
    val departure_date: String,
    val departure_iso: String? = null
)

data class AddRecentSearchRequest(
    val origin: String,
    val destination: String,
    val bus_class: String,
    val departure_date: String? = null
)

// ==================== CHAT (AI BOT & ADMIN SUPPORT) ====================

data class ChatConversationDto(
    val id: Int = 0,
    val customer_id: Int = 0,
    val mode: String = "AI_BOT",
    val last_message: String? = null,
    val last_message_at: String? = null,
    val unread_for_customer: Int = 0
)

data class ChatMessageDto(
    val id: Int = 0,
    val conversation_id: Int = 0,
    val sender_type: String = "CUSTOMER",
    val sender_id: Int? = null,
    val sender_name: String? = null,
    val content: String = "",
    val created_at: String? = null
)

data class ChatMessagesResponse(
    val conversation: ChatConversationDto? = null,
    val messages: List<ChatMessageDto> = emptyList()
)

data class SendChatMessageRequest(
    val mode: String,
    val content: String
)

data class SendChatMessageResponse(
    val user_message: ChatMessageDto? = null,
    val reply_message: ChatMessageDto? = null,
    val ai_source: String? = null
)

data class ChatUnreadCountResponse(
    val unread_count: Int = 0
)
