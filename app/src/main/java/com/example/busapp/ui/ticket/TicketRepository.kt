package com.example.busapp.ui.ticket

import android.content.Context
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.data.model.CancelBookingData
import com.example.busapp.data.model.ExchangeSeatsRequest
import com.example.busapp.data.model.Ticket

sealed class SeatExchangeEligibility {
    object Eligible : SeatExchangeEligibility()
    data class Blocked(val title: String, val reason: String) : SeatExchangeEligibility()
}

object TicketRepository {

    const val MAX_FREE_SEAT_EXCHANGES = 1
    const val MIN_HOURS_BEFORE_DEPARTURE_FOR_EXCHANGE = 4L
    private const val MIN_EXCHANGE_WINDOW_MILLIS =
        MIN_HOURS_BEFORE_DEPARTURE_FOR_EXCHANGE * 60L * 60L * 1000L

    val upcomingTickets: MutableList<Ticket> = mutableListOf()
    val inProgressTickets: MutableList<Ticket> = mutableListOf()
    val completedTickets: MutableList<Ticket> = mutableListOf()
    val cancelledTickets: MutableList<Ticket> = mutableListOf()
    val pastTickets: MutableList<Ticket> = mutableListOf()

    fun clearCache() {
        upcomingTickets.clear()
        inProgressTickets.clear()
        completedTickets.clear()
        cancelledTickets.clear()
        pastTickets.clear()
    }

    fun isCancelledTicket(ticket: Ticket): Boolean {
        val status = ticket.ticket_status.trim().uppercase()
        return status in setOf("ĐÃ HỦY", "ĐÃ HUỶ", "DA_HUY", "CANCELLED")
    }

    fun isCompletedTicket(ticket: Ticket): Boolean {
        if (isCancelledTicket(ticket)) return false
        val status = ticket.ticket_status.trim().uppercase()
        return ticket.is_dropped_off ||
            !ticket.dropped_off_at.isNullOrBlank() ||
            status in setOf("ĐÃ ĐI", "DA_DI", "HOAN_THANH", "COMPLETED")
    }

    fun isInProgressTicket(ticket: Ticket): Boolean {
        if (isCancelledTicket(ticket) || isCompletedTicket(ticket)) return false
        val status = ticket.ticket_status.trim().uppercase()
        return ticket.is_picked_up ||
            !ticket.picked_up_at.isNullOrBlank() ||
            status in setOf("ĐANG ĐI", "DANG_DI", "IN_PROGRESS")
    }

    suspend fun refreshFromApi(context: Context): Result<Unit> {
        return try {
            val response = RetrofitClient.getInstance(context).getMyTickets()
            if (response.isSuccessful && response.body()?.success == true) {
                val all = response.body()?.data.orEmpty()
                clearCache()
                all.forEach { ticket ->
                    when {
                        isCancelledTicket(ticket) -> {
                            cancelledTickets.add(ticket)
                            pastTickets.add(ticket)
                        }
                        isCompletedTicket(ticket) -> {
                            completedTickets.add(ticket)
                            pastTickets.add(ticket)
                        }
                        isInProgressTicket(ticket) -> {
                            inProgressTickets.add(ticket)
                        }
                        else -> {
                            upcomingTickets.add(ticket)
                        }
                    }
                }
                Result.success(Unit)
            } else {
                val msg = RetrofitClient.extractErrorMessage(response, "Không thể tải danh sách vé")
                Result.failure(Exception(msg))
            }
        } catch (e: Exception) {
            Result.failure(Exception("Lỗi kết nối máy chủ: ${e.localizedMessage}"))
        }
    }

    fun getUpcomingTicketById(ticketId: Int): Ticket? =
        upcomingTickets.find { it.ticket_id == ticketId }

    fun getUpcomingTicketByBookingCode(bookingCode: String): Ticket? =
        upcomingTickets.find { it.booking_code.equals(bookingCode, ignoreCase = true) }

    suspend fun cancelBookingApi(context: Context, bookingCode: String): Result<CancelBookingData> {
        return try {
            val response = RetrofitClient.getInstance(context).cancelBooking(bookingCode)
            if (response.isSuccessful && response.body()?.success == true) {
                val data = response.body()?.data ?: CancelBookingData(bookingCode, 0.0)
                refreshFromApi(context)
                Result.success(data)
            } else {
                val msg = RetrofitClient.extractErrorMessage(response, "Hủy vé thất bại")
                Result.failure(Exception(msg))
            }
        } catch (e: Exception) {
            Result.failure(Exception("Lỗi kết nối máy chủ: ${e.localizedMessage}"))
        }
    }

    suspend fun exchangeSeatsApi(
        context: Context,
        bookingCode: String,
        oldSeatCodes: List<String>,
        newSeatCodes: List<String>
    ): Result<String> {
        return try {
            val response = RetrofitClient.getInstance(context).exchangeSeats(
                bookingCode = bookingCode,
                request = ExchangeSeatsRequest(
                    old_seat_codes = oldSeatCodes,
                    new_seat_codes = newSeatCodes
                )
            )
            if (response.isSuccessful && response.body()?.success == true) {
                refreshFromApi(context)
                Result.success(response.body()?.message ?: "Đổi ghế thành công!")
            } else {
                val msg = RetrofitClient.extractErrorMessage(response, "Đổi ghế thất bại")
                Result.failure(Exception(msg))
            }
        } catch (e: Exception) {
            Result.failure(Exception("Lỗi kết nối máy chủ: ${e.localizedMessage}"))
        }
    }

    fun checkSeatExchangeEligibility(
        ticket: Ticket,
        nowMillis: Long = System.currentTimeMillis()
    ): SeatExchangeEligibility {
        val allSeats = ticket.allSeats()
        val remainingSeats = ticket.remainingExchangeableSeats()

        val allUsed = if (allSeats.size <= 1) {
            ticket.seat_exchange_count >= MAX_FREE_SEAT_EXCHANGES || remainingSeats.isEmpty()
        } else {
            remainingSeats.isEmpty()
        }

        if (allUsed) {
            val totalSeats = allSeats.size.coerceAtLeast(1)
            return SeatExchangeEligibility.Blocked(
                title = "Đã Hết Lượt Đổi Ghế Miễn Phí",
                reason = "Mỗi ghế chỉ được miễn phí đổi ghế tối đa $MAX_FREE_SEAT_EXCHANGES lần.\n\n" +
                    "Vé ${ticket.ticket_code} đã sử dụng hết lượt đổi ghế miễn phí ($totalSeats/$totalSeats ghế)."
            )
        }

        val departureMillis = ticket.departure_timestamp_millis
        if (departureMillis != null) {
            val remainingMillis = departureMillis - nowMillis
            if (remainingMillis < MIN_EXCHANGE_WINDOW_MILLIS) {
                return SeatExchangeEligibility.Blocked(
                    title = "Không Thể Đổi Ghế",
                    reason = "Không được đổi ghế trong vòng $MIN_HOURS_BEFORE_DEPARTURE_FOR_EXCHANGE tiếng trước giờ xuất phát.\n\n" +
                        "Chuyến xe khởi hành lúc ${ticket.departure_time} đã quá thời hạn cho phép đổi ghế."
                )
            }
        }

        return SeatExchangeEligibility.Eligible
    }

    fun checkSeatsExchangeEligibility(
        ticket: Ticket,
        selectedOldSeats: List<String>,
        nowMillis: Long = System.currentTimeMillis()
    ): SeatExchangeEligibility {
        val baseCheck = checkSeatExchangeEligibility(ticket, nowMillis)
        if (baseCheck is SeatExchangeEligibility.Blocked) return baseCheck

        val alreadyExchanged = selectedOldSeats.filter { ticket.isSeatExchanged(it) }
        if (alreadyExchanged.isNotEmpty()) {
            return SeatExchangeEligibility.Blocked(
                title = "Ghế Đã Hết Lượt Đổi Miễn Phí",
                reason = "Ghế ${alreadyExchanged.joinToString(", ")} đã sử dụng lượt đổi ghế miễn phí (1/1). " +
                    "Quý khách vui lòng chọn ghế khác trong vé chưa đổi."
            )
        }
        return SeatExchangeEligibility.Eligible
    }
}
