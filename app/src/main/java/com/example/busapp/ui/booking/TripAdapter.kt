package com.example.busapp.ui.booking

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.busapp.R
import com.example.busapp.data.model.Trip
import com.example.busapp.databinding.ItemTripCardBinding
import java.text.DecimalFormat

class TripAdapter(
    private var trips: List<Trip>,
    private var departureDateProvider: () -> String = { "" },
    private val onSelectSeat: (Trip) -> Unit
) : RecyclerView.Adapter<TripAdapter.TripViewHolder>() {

    private val moneyFormatter = DecimalFormat("#,###")

    inner class TripViewHolder(val binding: ItemTripCardBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TripViewHolder {
        val binding = ItemTripCardBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return TripViewHolder(binding)
    }

    override fun onBindViewHolder(holder: TripViewHolder, position: Int) {
        val trip = trips[position]
        val b = holder.binding
        val context = holder.itemView.context

        // 1. Thời gian & Điểm đón/trả
        b.tvDepartureTime.text = trip.departure_time
        b.tvArrivalTime.text = trip.arrival_time
        b.tvPickupPoint.text = trip.pickup_point
        b.tvDropoffPoint.text = trip.dropoff_point
        b.tvDuration.text = trip.duration_text

        // 2. Giá vé
        b.tvTripPrice.text = "${moneyFormatter.format(trip.price)}đ"
        if (trip.original_price != null && trip.discount_percent != null) {
            b.tvOriginalPrice.visibility = View.VISIBLE
            b.tvOriginalPrice.text = "${moneyFormatter.format(trip.original_price)}đ -${trip.discount_percent}%"
            b.tvOriginalPrice.paintFlags = b.tvOriginalPrice.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        } else {
            b.tvOriginalPrice.visibility = View.GONE
        }

        // 3. Loại xe
        b.tvBusType.text = trip.bus_type_detail

        // 4. Kiểm tra quy định ngưng đặt vé trước giờ xuất chuyến 30 phút
        val availability = BookingTimeHelper.checkBookingAvailability(
            departureDate = departureDateProvider(),
            departureTime = trip.departure_time
        )

        when (availability) {
            is BookingAvailability.Available -> {
                b.tvAvailableSeats.text = "${trip.available_seats_count} chỗ trống"
                b.tvAvailableSeats.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                b.btnSelectSeat.text = "CHỌN CHỖ"
                b.btnSelectSeat.backgroundTintList = null
                b.btnSelectSeat.setBackgroundResource(R.drawable.bg_yellow_btn)
                b.root.alpha = 1.0f
            }
            is BookingAvailability.WithinCutoff -> {
                b.tvAvailableSeats.text = "Ngưng đặt (< 30 phút)"
                b.tvAvailableSeats.setTextColor(ContextCompat.getColor(context, R.color.primary_red))
                b.btnSelectSeat.text = "ĐÓNG ĐẶT VÉ"
                b.btnSelectSeat.setBackgroundResource(R.drawable.bg_rounded_card)
                b.btnSelectSeat.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#94A3B8"))
                b.root.alpha = 0.85f
            }
            is BookingAvailability.AlreadyDeparted -> {
                b.tvAvailableSeats.text = "Xe đã xuất bến"
                b.tvAvailableSeats.setTextColor(Color.parseColor("#94A3B8"))
                b.btnSelectSeat.text = "ĐÃ XUẤT BẾN"
                b.btnSelectSeat.setBackgroundResource(R.drawable.bg_rounded_card)
                b.btnSelectSeat.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#94A3B8"))
                b.root.alpha = 0.72f
            }
        }

        // 5. Nút Chọn chỗ & Click cả thẻ
        b.btnSelectSeat.setOnClickListener {
            onSelectSeat(trip)
        }
        b.root.setOnClickListener {
            onSelectSeat(trip)
        }
    }

    override fun getItemCount(): Int = trips.size

    fun updateData(newTrips: List<Trip>) {
        trips = newTrips
        notifyDataSetChanged()
    }
}
