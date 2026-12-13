package com.example.busapp.ui.booking

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.busapp.R
import com.example.busapp.databinding.ItemStopSelectionBinding

data class StopItem(
    val id: Int,
    val time: String,
    val name: String,
    val address: String,
    val distance: String,
    val isTransfer: Boolean = false,
    val note: String? = null
)

class StopAdapter(
    private var stops: List<StopItem>,
    private var selectedId: Int = -1,
    private val onStopSelected: (StopItem) -> Unit
) : RecyclerView.Adapter<StopAdapter.StopViewHolder>() {

    inner class StopViewHolder(val binding: ItemStopSelectionBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StopViewHolder {
        val binding = ItemStopSelectionBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return StopViewHolder(binding)
    }

    override fun onBindViewHolder(holder: StopViewHolder, position: Int) {
        val stop = stops[position]
        val b = holder.binding
        val context = holder.itemView.context

        b.tvStopTime.text = stop.time
        b.tvStopName.text = stop.name
        b.tvStopAddress.text = stop.address
        b.tvDistance.visibility = View.GONE
        b.tvTransferBadge.visibility = View.GONE
        b.tvImportantNote.visibility = View.GONE

        // Selected state styling
        val isSelected = (stop.id == selectedId)
        if (isSelected) {
            b.ivRadio.setImageResource(R.drawable.ic_check_circle)
            b.ivRadio.setColorFilter(ContextCompat.getColor(context, R.color.primary_red))
            b.root.setBackgroundColor(ContextCompat.getColor(context, R.color.bg_light))
        } else {
            b.ivRadio.setImageResource(R.drawable.bg_circle_icon)
            b.ivRadio.setColorFilter(ContextCompat.getColor(context, R.color.seat_available_border))
            b.root.setBackgroundColor(ContextCompat.getColor(context, R.color.white))
        }

        b.root.setOnClickListener {
            selectedId = stop.id
            notifyDataSetChanged()
            onStopSelected(stop)
        }
    }

    override fun getItemCount(): Int = stops.size

    fun getSelectedStop(): StopItem? = stops.find { it.id == selectedId }

    fun setSelectedId(id: Int) {
        selectedId = id
        notifyDataSetChanged()
    }
}
