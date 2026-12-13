package com.example.busapp.ui.driver

import android.content.Context
import com.example.busapp.data.api.RetrofitClient
import com.example.busapp.data.model.StaffShiftDto
import java.util.Calendar
import java.util.Locale

data class DriverPassenger(
    val bookingId: Int = 0,
    val seatCodes: List<String>,
    val name: String,
    val phone: String,
    val pickupPoint: String,
    val dropoffPoint: String,
    val note: String,
    val pickupOrder: Int = 999,
    val dropoffOrder: Int = 999,
    val isPickedUp: Boolean = false,
    val pickedUpAt: String? = null,
    val isDroppedOff: Boolean = false,
    val droppedOffAt: String? = null
) {
    val seatCode: String
        get() = seatCodes.joinToString(", ")
}

data class DriverShift(
    val id: String,
    val hour: Int,
    val minute: Int,
    val route: String,
    val busInfo: String,
    val assistantName: String,
    val assistantPhone: String,
    val totalSeats: Int = 40,
    val bookedSeatCodes: List<String> = emptyList(),
    val holdingSeatCodes: List<String> = emptyList(),
    val passengers: List<DriverPassenger>,
    val tripId: Int = 0,
    val dateIso: String = "",
    val driverName: String = "",
    val driverPhone: String = "",
    val plateNumber: String = "",
    val status: String = "DA_NHAN",
    val pickupStops: List<String> = emptyList(),
    val dropoffStops: List<String> = emptyList()
) {
    val timeText: String
        get() = String.format(Locale.getDefault(), "%02d:%02d", hour, minute)

    val bookedCount: Int
        get() = maxOf(passengers.sumOf { it.seatCodes.size }, bookedSeatCodes.size)

    val holdingCount: Int
        get() = holdingSeatCodes.size

    val availableSeats: Int
        get() = (totalSeats - bookedCount - holdingCount).coerceAtLeast(0)
}

data class NearestShiftResult(
    val shift: DriverShift,
    val dayLabel: String,
    val dayIndexInWeek: Int
)

object DriverScheduleRepository {

    private val shiftsByDateIso = mutableMapOf<String, List<DriverShift>>()
    private val allLoadedShifts = mutableListOf<DriverShift>()

    private val inspectedSeatsByShift = mutableMapOf<String, MutableSet<String>>()
    private val scannedPassengersByShift = mutableMapOf<String, MutableList<DriverPassenger>>()

    fun clearCache() {
        shiftsByDateIso.clear()
        allLoadedShifts.clear()
        inspectedSeatsByShift.clear()
        scannedPassengersByShift.clear()
    }

    fun formatIsoDate(cal: Calendar): String {
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    private fun mapDto(dto: StaffShiftDto): DriverShift {
        val passengers = dto.passengers.map { p ->
            DriverPassenger(
                bookingId = p.booking_id,
                seatCodes = p.seat_codes,
                name = p.name,
                phone = p.phone,
                pickupPoint = p.pickup_point,
                dropoffPoint = p.dropoff_point,
                note = p.note,
                pickupOrder = p.pickup_order,
                dropoffOrder = p.dropoff_order,
                isPickedUp = p.is_picked_up || p.picked_up_seat_codes.isNotEmpty() || !p.picked_up_at.isNullOrBlank(),
                pickedUpAt = p.picked_up_at,
                isDroppedOff = p.is_dropped_off,
                droppedOffAt = p.dropped_off_at
            )
        }
        val shift = DriverShift(
            id = dto.id.ifBlank { dto.trip_id.toString() },
            hour = dto.hour,
            minute = dto.minute,
            route = dto.route,
            busInfo = dto.bus_info,
            assistantName = dto.assistant_name.ifBlank { "Chưa phân công" },
            assistantPhone = dto.assistant_phone,
            totalSeats = dto.total_seats,
            bookedSeatCodes = dto.booked_seat_codes,
            holdingSeatCodes = dto.holding_seat_codes,
            passengers = passengers,
            tripId = dto.trip_id,
            dateIso = dto.date,
            driverName = dto.driver_name.orEmpty(),
            driverPhone = dto.driver_phone.orEmpty(),
            plateNumber = dto.plate_number.orEmpty(),
            status = dto.status,
            pickupStops = dto.pickup_stops,
            dropoffStops = dto.dropoff_stops
        )
        // Đồng bộ trạng thái ghế đã soát vé từ database
        val pickedSeats = dto.passengers
            .flatMap { p ->
                when {
                    p.picked_up_seat_codes.isNotEmpty() -> p.picked_up_seat_codes
                    p.is_picked_up -> p.seat_codes
                    else -> emptyList()
                }
            }
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() }
            .toMutableSet()
        inspectedSeatsByShift[shift.id] = pickedSeats
        return shift
    }

    suspend fun refreshFromApi(
        context: Context,
        dateIso: String? = null,
        fromDateIso: String? = null,
        toDateIso: String? = null
    ): Result<List<DriverShift>> {
        return try {
            val response = RetrofitClient.getInstance(context).getStaffSchedule(
                date = dateIso,
                fromDate = fromDateIso,
                toDate = toDateIso
            )
            if (response.isSuccessful && response.body()?.success == true) {
                val mapped = response.body()?.data.orEmpty().map(::mapDto)
                    .sortedWith(compareBy<DriverShift> { it.dateIso }.thenBy { it.hour * 60 + it.minute })

                if (dateIso != null) {
                    val forDate = mapped.filter { it.dateIso == dateIso }
                    shiftsByDateIso[dateIso] = forDate
                    val mappedIds = mapped.map { it.id }.toSet()
                    allLoadedShifts.removeAll { it.dateIso == dateIso || it.status == "DANG_CHAY" || it.id in mappedIds }
                    allLoadedShifts.addAll(mapped)
                    allLoadedShifts.sortWith(compareBy<DriverShift> { it.dateIso }.thenBy { it.hour * 60 + it.minute })
                } else {
                    allLoadedShifts.clear()
                    allLoadedShifts.addAll(mapped)
                    shiftsByDateIso.clear()
                    mapped.groupBy { it.dateIso }.forEach { (d, list) ->
                        shiftsByDateIso[d] = list
                    }
                }
                Result.success(mapped)
            } else {
                Result.failure(
                    Exception(RetrofitClient.extractErrorMessage(response, "Không thể tải lịch phân công"))
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun startTrip(context: Context, tripId: Int): Result<DriverShift?> {
        return try {
            val response = RetrofitClient.getInstance(context).startTrip(tripId)
            if (response.isSuccessful && response.body()?.success == true) {
                val updated = updateLocalShiftStatus(tripId, "DANG_CHAY")
                Result.success(updated)
            } else {
                Result.failure(
                    Exception(RetrofitClient.extractErrorMessage(response, "Không thể bắt đầu chuyến xe"))
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun completeTrip(context: Context, tripId: Int): Result<Unit> {
        return try {
            val response = RetrofitClient.getInstance(context).completeTrip(tripId)
            if (response.isSuccessful && response.body()?.success == true) {
                updateLocalShiftStatus(tripId, "HOAN_THANH")
                Result.success(Unit)
            } else {
                Result.failure(
                    Exception(RetrofitClient.extractErrorMessage(response, "Không thể kết thúc chuyến xe"))
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun updateLocalShiftStatus(tripId: Int, newStatus: String): DriverShift? {
        var updatedShift: DriverShift? = null
        for (i in allLoadedShifts.indices) {
            val item = allLoadedShifts[i]
            if (item.tripId == tripId || item.id == tripId.toString()) {
                val copy = item.copy(status = newStatus)
                allLoadedShifts[i] = copy
                updatedShift = copy
            }
        }
        shiftsByDateIso.keys.toList().forEach { key ->
            val list = shiftsByDateIso[key].orEmpty()
            if (list.any { it.tripId == tripId || it.id == tripId.toString() }) {
                shiftsByDateIso[key] = list.map { item ->
                    if (item.tripId == tripId || item.id == tripId.toString()) {
                        item.copy(status = newStatus)
                    } else {
                        item
                    }
                }
            }
        }
        return updatedShift
    }

    fun getAllLoadedShifts(): List<DriverShift> = allLoadedShifts.toList()

    fun getRunningShifts(): List<DriverShift> {
        return allLoadedShifts
            .filter { it.status == "DANG_CHAY" }
            .sortedWith(compareBy<DriverShift> { it.dateIso }.thenBy { it.hour * 60 + it.minute })
    }

    fun getShiftById(shiftId: String): DriverShift? {
        return allLoadedShifts.find {
            it.id == shiftId || it.tripId.toString() == shiftId
        }
    }

    fun getTodayWeekIndex(now: Calendar = Calendar.getInstance()): Int {
        return when (now.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 0
            Calendar.TUESDAY -> 1
            Calendar.WEDNESDAY -> 2
            Calendar.THURSDAY -> 3
            Calendar.FRIDAY -> 4
            Calendar.SATURDAY -> 5
            Calendar.SUNDAY -> 6
            else -> 0
        }
    }

    fun getCurrentWeekDates(now: Calendar = Calendar.getInstance()): List<Calendar> {
        val todayIndex = getTodayWeekIndex(now)
        val monday = (now.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, -todayIndex)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return (0..6).map { offset ->
            (monday.clone() as Calendar).apply {
                add(Calendar.DAY_OF_MONTH, offset)
            }
        }
    }

    fun getShiftsForDate(targetDate: Calendar, now: Calendar = Calendar.getInstance()): List<DriverShift> {
        val targetIso = formatIsoDate(targetDate)
        val todayIso = formatIsoDate(now)
        val shifts = shiftsByDateIso[targetIso].orEmpty()
            .filter { it.status != "HOAN_THANH" && it.status != "HUY" && it.status != "DANG_CHAY" }
        if (targetIso == todayIso) {
            val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            return shifts.filter { (it.hour * 60 + it.minute) >= nowMinutes }
        }
        return shifts
    }

    fun hasShiftsOnDate(targetDate: Calendar, now: Calendar = Calendar.getInstance()): Boolean {
        val targetIso = formatIsoDate(targetDate)
        if (allLoadedShifts.any { it.dateIso == targetIso && it.status == "DANG_CHAY" }) {
            return true
        }
        return getShiftsForDate(targetDate, now).isNotEmpty()
    }

    fun getNearestUpcomingShift(
        now: Calendar = Calendar.getInstance(),
        includeRunning: Boolean = true
    ): NearestShiftResult? {
        val activeShifts = allLoadedShifts.filter {
            it.status != "HOAN_THANH" &&
                it.status != "HUY" &&
                (includeRunning || it.status != "DANG_CHAY")
        }
        if (activeShifts.isEmpty()) return null
        val todayIso = formatIsoDate(now)
        val tomorrowCal = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
        val tomorrowIso = formatIsoDate(tomorrowCal)
        val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)

        val running = if (includeRunning) activeShifts.firstOrNull { it.status == "DANG_CHAY" } else null
        val upcoming = running ?: activeShifts.firstOrNull { shift ->
            shift.dateIso > todayIso ||
                (shift.dateIso == todayIso && (shift.hour * 60 + shift.minute) >= nowMinutes)
        } ?: activeShifts.firstOrNull() ?: return null

        val label = when (upcoming.dateIso) {
            todayIso -> "hôm nay"
            tomorrowIso -> "ngày mai"
            else -> formatDisplayDateFromIso(upcoming.dateIso)
        }
        return NearestShiftResult(upcoming, label, getTodayWeekIndex(now))
    }

    fun formatDisplayDateFromIso(iso: String): String {
        val parts = iso.split("-")
        return if (parts.size == 3) "${parts[2]}/${parts[1]}/${parts[0]}" else iso
    }

    fun getInspectedSeats(shiftId: String): Set<String> =
        inspectedSeatsByShift[shiftId]?.toSet() ?: emptySet()

    fun isSeatInspected(shiftId: String, seatCode: String): Boolean =
        inspectedSeatsByShift[shiftId]?.any { it.equals(seatCode, ignoreCase = true) } == true

    fun markSeatsInspected(
        shiftId: String,
        seatCodes: List<String>,
        passenger: DriverPassenger? = null
    ) {
        val cleaned = seatCodes.map { it.trim().uppercase() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return

        val set = inspectedSeatsByShift.getOrPut(shiftId) { mutableSetOf() }
        set.addAll(cleaned)

        if (passenger != null) {
            val extraList = scannedPassengersByShift.getOrPut(shiftId) { mutableListOf() }
            extraList.removeAll { existing ->
                existing.seatCodes.any { s -> cleaned.any { it.equals(s, ignoreCase = true) } }
            }
            extraList.add(passenger.copy(seatCodes = cleaned, isPickedUp = true))
        }
    }

    fun updateLocalPassengerStatus(
        shiftId: String,
        bookingId: Int,
        seatCodes: List<String>,
        status: String,
        nowFormatted: String
    ) {
        val cleanedSeats = seatCodes.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
        val inspectedSet = inspectedSeatsByShift.getOrPut(shiftId) { mutableSetOf() }

        when (status.uppercase(Locale.getDefault())) {
            "CHUA_SOAT" -> inspectedSet.removeAll(cleanedSeats)
            "DA_SOAT", "DA_DEN" -> inspectedSet.addAll(cleanedSeats)
        }

        fun transformShift(item: DriverShift): DriverShift {
            if (item.id != shiftId && item.tripId.toString() != shiftId) return item
            val updatedPassengers = item.passengers.map { p ->
                val matches = (bookingId > 0 && p.bookingId == bookingId) ||
                    p.seatCodes.any { it.trim().uppercase() in cleanedSeats }
                if (!matches) return@map p
                when (status.uppercase(Locale.getDefault())) {
                    "CHUA_SOAT" -> p.copy(
                        isPickedUp = false,
                        pickedUpAt = null,
                        isDroppedOff = false,
                        droppedOffAt = null
                    )
                    "DA_SOAT" -> p.copy(
                        isPickedUp = true,
                        pickedUpAt = p.pickedUpAt ?: nowFormatted,
                        isDroppedOff = false,
                        droppedOffAt = null
                    )
                    else -> p.copy(
                        isPickedUp = true,
                        pickedUpAt = p.pickedUpAt ?: nowFormatted,
                        isDroppedOff = true,
                        droppedOffAt = p.droppedOffAt ?: nowFormatted
                    )
                }
            }
            return item.copy(passengers = updatedPassengers)
        }

        for (i in allLoadedShifts.indices) {
            allLoadedShifts[i] = transformShift(allLoadedShifts[i])
        }
        shiftsByDateIso.keys.toList().forEach { key ->
            shiftsByDateIso[key] = shiftsByDateIso[key].orEmpty().map(::transformShift)
        }
    }

    fun getAllPassengersForInspection(shift: DriverShift): List<DriverPassenger> {
        val extras = scannedPassengersByShift[shift.id].orEmpty()
        if (extras.isEmpty()) return shift.passengers
        val extraSeatSet = extras.flatMap { it.seatCodes }.map { it.uppercase() }.toSet()
        val baseWithoutOverlap = shift.passengers.mapNotNull { p ->
            val kept = p.seatCodes.filter { it.uppercase() !in extraSeatSet }
            if (kept.isEmpty()) null else p.copy(seatCodes = kept)
        }
        return baseWithoutOverlap + extras
    }
}
