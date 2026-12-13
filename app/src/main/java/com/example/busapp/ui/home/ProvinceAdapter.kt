package com.example.busapp.ui.home

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.busapp.databinding.ItemProvinceBinding

class ProvinceAdapter(
    private var provinces: List<String>,
    private val onProvinceClick: (String) -> Unit
) : RecyclerView.Adapter<ProvinceAdapter.ProvinceViewHolder>() {

    private var filteredList = provinces.toList()

    inner class ProvinceViewHolder(val binding: ItemProvinceBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ProvinceViewHolder {
        val binding = ItemProvinceBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ProvinceViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ProvinceViewHolder, position: Int) {
        val province = filteredList[position]
        holder.binding.tvProvinceName.text = province
        holder.binding.root.setOnClickListener {
            onProvinceClick(province)
        }
    }

    override fun getItemCount(): Int = filteredList.size

    fun filter(query: String) {
        filteredList = if (query.trim().isEmpty()) {
            provinces
        } else {
            provinces.filter {
                it.contains(query.trim(), ignoreCase = true)
            }
        }
        notifyDataSetChanged()
    }
}
