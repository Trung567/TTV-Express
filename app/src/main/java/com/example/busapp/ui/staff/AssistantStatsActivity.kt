package com.example.busapp.ui.staff

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.busapp.R
import com.example.busapp.databinding.ActivityAssistantStatsBinding
import com.example.busapp.ui.common.StaffReviewPopupHelper
import com.example.busapp.ui.common.StaffReviewRepository
import com.example.busapp.ui.common.StaffRoleType
import kotlinx.coroutines.launch
import java.util.Locale

class AssistantStatsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAssistantStatsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAssistantStatsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnAssistantStatsBack.setOnClickListener { finish() }
        binding.tvAssistantStatsMonthTitle.text = "THỐNG KÊ TOÀN BỘ THỜI GIAN LÀM VIỆC"

        binding.layoutAssistantRatingBox.setOnClickListener {
            StaffReviewPopupHelper.showAllReviewsPopup(
                context = this,
                roleType = StaffRoleType.ASSISTANT,
                titleOverride = "Đánh Giá Phụ Xe"
            )
        }

        bindStatsUI()
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            StaffReviewRepository.refreshStatsFromApi(this@AssistantStatsActivity)
            bindStatsUI()
        }
    }

    private fun bindStatsUI() {
        binding.tvAssistantTotalTrips.text = StaffReviewRepository.totalCompletedTrips.toString()
        renderRecentCompletedTrips()
        refreshRatingSummary()
    }

    private fun renderRecentCompletedTrips() {
        val trips = StaffReviewRepository.getRecentCompletedTrips(limit = 10)
        binding.llAssistantCompletedTrips.removeAllViews()

        val density = resources.displayMetrics.density
        val pad = (12 * density).toInt()
        val marginBottom = (10 * density).toInt()

        if (trips.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "Chưa có chuyến xe hoàn thành."
                setTextColor(ContextCompat.getColor(this@AssistantStatsActivity, R.color.text_secondary))
                textSize = 13.5f
                setPadding(pad, pad, pad, pad)
            }
            binding.llAssistantCompletedTrips.addView(emptyTv)
            return
        }

        trips.forEachIndexed { index, trip ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_rounded_card)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F8F9FA"))
                setPadding(pad, pad, pad, pad)
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index < trips.lastIndex) bottomMargin = marginBottom
                }
            }

            val tvRoute = TextView(this).apply {
                text = trip.route
                setTextColor(ContextCompat.getColor(this@AssistantStatsActivity, R.color.text_primary))
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
            }

            val tvDetail = TextView(this).apply {
                text = "${trip.date} • ${trip.startTime} • ${trip.passengerSummary} • Đánh giá: ${trip.assistantRating}"
                setTextColor(ContextCompat.getColor(this@AssistantStatsActivity, R.color.text_secondary))
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (4 * density).toInt()
                }
            }

            card.addView(tvRoute)
            card.addView(tvDetail)

            card.setOnClickListener {
                StaffReviewPopupHelper.showAllReviewsPopup(
                    context = this,
                    roleType = StaffRoleType.ASSISTANT,
                    titleOverride = "Đánh Giá • ${trip.shortTitle}",
                    routeFilter = trip.route
                )
            }

            binding.llAssistantCompletedTrips.addView(card)
        }
    }

    private fun refreshRatingSummary() {
        val avg = StaffReviewRepository.getAverageRating(StaffRoleType.ASSISTANT)
        val count = StaffReviewRepository.getReviewCount(StaffRoleType.ASSISTANT)
        binding.tvAssistantRating.text = String.format(Locale.getDefault(), "%.1f ★ / 5", avg)
        binding.tvAssistantRatingCount.text = String.format(
            Locale.getDefault(),
            "Đánh giá từ khách (%d) ›",
            count
        )
    }
}
