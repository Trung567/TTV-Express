package com.example.busapp.ui.common

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Locale

object StaffReviewPopupHelper {

    fun showStaffProfilePopup(
        context: Context,
        roleType: StaffRoleType,
        staffName: String,
        staffPhone: String?,
        staffId: Int? = null
    ) {
        if (staffId != null && staffId > 0) {
            CoroutineScope(Dispatchers.Main).launch {
                val result = StaffReviewRepository.fetchStaffPublicProfile(context, staffId)
                result.onSuccess { profile ->
                    renderStaffProfileDialog(
                        context = context,
                        roleType = roleType,
                        staffName = profile.staffName.ifBlank { staffName },
                        staffPhone = profile.staffPhone ?: staffPhone,
                        totalTrips = profile.totalCompletedTrips,
                        onTimeRate = profile.onTimeRate,
                        avgRating = profile.averageRating,
                        reviewCount = profile.totalReviews,
                        reviews = profile.reviews
                    )
                }.onFailure {
                    renderStaffProfileDialog(
                        context = context,
                        roleType = roleType,
                        staffName = staffName,
                        staffPhone = staffPhone,
                        totalTrips = StaffReviewRepository.totalCompletedTrips,
                        onTimeRate = StaffReviewRepository.onTimeRate,
                        avgRating = StaffReviewRepository.getAverageRating(roleType),
                        reviewCount = StaffReviewRepository.getReviewCount(roleType),
                        reviews = StaffReviewRepository.getReviewsForRole(roleType)
                    )
                }
            }
        } else {
            renderStaffProfileDialog(
                context = context,
                roleType = roleType,
                staffName = staffName,
                staffPhone = staffPhone,
                totalTrips = StaffReviewRepository.totalCompletedTrips,
                onTimeRate = StaffReviewRepository.onTimeRate,
                avgRating = StaffReviewRepository.getAverageRating(roleType),
                reviewCount = StaffReviewRepository.getReviewCount(roleType),
                reviews = StaffReviewRepository.getReviewsForRole(roleType)
            )
        }
    }

    private fun renderStaffProfileDialog(
        context: Context,
        roleType: StaffRoleType,
        staffName: String,
        staffPhone: String?,
        totalTrips: Int,
        onTimeRate: String,
        avgRating: Double,
        reviewCount: Int,
        reviews: List<StaffReview>
    ) {
        val ratingText = if (reviewCount > 0) {
            String.format(Locale.getDefault(), "%.1f ★ / 5 (%d lượt)", avgRating, reviewCount)
        } else {
            "Chưa có đánh giá"
        }

        val rows = buildList {
            add(PopupRow(roleType.label, staffName))
            if (!staffPhone.isNullOrBlank()) {
                add(PopupRow("Số điện thoại", staffPhone))
            }
            if (totalTrips > 0) {
                add(PopupRow("Chuyến đã hoàn thành", "$totalTrips chuyến"))
            }
            if (roleType == StaffRoleType.DRIVER) {
                add(PopupRow("Tỷ lệ xuất bến đúng giờ", onTimeRate))
            }
            add(PopupRow("Đánh giá từ khách", ratingText))
        }

        AppPopupDialog.show(
            context = context,
            title = "Thông Tin ${roleType.label}",
            rows = rows,
            primaryButtonText = "Xem nhận xét khách hàng",
            onPrimaryClick = {
                showAllReviewsPopup(
                    context = context,
                    roleType = roleType,
                    titleOverride = "Đánh Giá ${roleType.label}",
                    reviewsOverride = reviews,
                    avgOverride = avgRating
                )
            }
        )
    }

    fun showSubmitReviewPopup(
        context: Context,
        ticketId: Int,
        roleType: StaffRoleType,
        staffName: String,
        routeName: String,
        onSubmitted: () -> Unit
    ) {
        val density = context.resources.displayMetrics.density
        val dp = { v: Int -> (v * density).toInt() }

        val existing = StaffReviewRepository.getCustomerReviewForTicket(ticketId, roleType)
        var selectedRating = existing?.rating ?: 5

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val tvPrompt = TextView(context).apply {
            text = "Chọn mức độ hài lòng của bạn"
            setTextColor(Color.parseColor("#475569"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        container.addView(tvPrompt)

        val starsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }
        }

        val tvRatingCaption = TextView(context).apply {
            setTextColor(Color.parseColor("#111827"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
                bottomMargin = dp(12)
            }
        }

        val starViews = mutableListOf<TextView>()

        fun updateStarsUi() {
            starViews.forEachIndexed { idx, tv ->
                val filled = idx < selectedRating
                tv.text = "★"
                tv.setTextColor(
                    if (filled) Color.parseColor("#F59E0B") else Color.parseColor("#CBD5E1")
                )
            }
            val caption = when (selectedRating) {
                5 -> "5/5 ★ • Rất hài lòng"
                4 -> "4/5 ★ • Hài lòng"
                3 -> "3/5 ★ • Bình thường"
                2 -> "2/5 ★ • Chưa hài lòng"
                else -> "1/5 ★ • Không hài lòng"
            }
            tvRatingCaption.text = caption
        }

        for (i in 1..5) {
            val tvStar = TextView(context).apply {
                text = "★"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f)
                setPadding(dp(6), dp(2), dp(6), dp(2))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    selectedRating = i
                    updateStarsUi()
                }
            }
            starViews.add(tvStar)
            starsRow.addView(tvStar)
        }
        updateStarsUi()

        container.addView(starsRow)
        container.addView(tvRatingCaption)

        val tvCommentLabel = TextView(context).apply {
            text = "Nhận xét của bạn"
            setTextColor(Color.parseColor("#334155"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(6)
            }
        }
        container.addView(tvCommentLabel)

        val etComment = EditText(context).apply {
            hint = "Chia sẻ trải nghiệm về ${roleType.label.lowercase(Locale.getDefault())}..."
            setText(existing?.comment.orEmpty())
            setTextColor(Color.parseColor("#0F172A"))
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.TOP or Gravity.START
            minLines = 3
            maxLines = 5
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#F8FAFC"))
                setStroke(dp(1), Color.parseColor("#CBD5E1"))
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        container.addView(etComment)

        AppPopupDialog.show(
            context = context,
            title = "Đánh Giá ${roleType.label}",
            rows = listOf(
                PopupRow(roleType.label, staffName, PopupBadgeStyle.BLUE),
                PopupRow("Chuyến xe", routeName)
            ),
            customView = container,
            primaryButtonText = if (existing != null) "Cập nhật đánh giá" else "Gửi đánh giá",
            onPrimaryClick = {
                val commentText = etComment.text.toString().trim()
                val driverRating = if (roleType == StaffRoleType.DRIVER) selectedRating else null
                val driverComment = if (roleType == StaffRoleType.DRIVER) commentText else null
                val assistantRating = if (roleType == StaffRoleType.ASSISTANT) selectedRating else null
                val assistantComment = if (roleType == StaffRoleType.ASSISTANT) commentText else null

                CoroutineScope(Dispatchers.Main).launch {
                    val result = StaffReviewRepository.submitReviewApi(
                        context = context,
                        ticketId = ticketId,
                        driverRating = driverRating,
                        driverComment = driverComment,
                        assistantRating = assistantRating,
                        assistantComment = assistantComment,
                        staffName = staffName,
                        routeName = routeName
                    )
                    result.onSuccess {
                        Toast.makeText(
                            context,
                            "Cảm ơn bạn đã đánh giá $selectedRating★ cho ${roleType.label.lowercase(Locale.getDefault())} $staffName!",
                            Toast.LENGTH_SHORT
                        ).show()
                        onSubmitted()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: "Gửi đánh giá thất bại",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    fun showAllReviewsPopup(
        context: Context,
        roleType: StaffRoleType,
        titleOverride: String? = null,
        routeFilter: String? = null,
        reviewsOverride: List<StaffReview>? = null,
        avgOverride: Double? = null
    ) {
        val density = context.resources.displayMetrics.density
        val dp = { v: Int -> (v * density).toInt() }

        val allForRole = reviewsOverride ?: StaffReviewRepository.getReviewsForRole(roleType)
        val displayed = if (routeFilter.isNullOrBlank()) {
            allForRole
        } else {
            val matched = allForRole.filter {
                it.routeName.contains(routeFilter, ignoreCase = true)
            }
            matched.ifEmpty { allForRole }
        }

        val avg = when {
            displayed.isNotEmpty() -> displayed.map { it.rating }.average()
            avgOverride != null -> avgOverride
            else -> StaffReviewRepository.getAverageRating(roleType)
        }

        val listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        if (displayed.isEmpty()) {
            val tvEmpty = TextView(context).apply {
                text = "Chưa có đánh giá nào từ khách hàng."
                setTextColor(Color.parseColor("#64748B"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                setPadding(0, dp(16), 0, dp(16))
            }
            listContainer.addView(tvEmpty)
        } else {
            displayed.forEachIndexed { index, review ->
                val itemBox = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(12), 0, dp(12))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }

                val topRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }

                val reviewDateOnly = review.createdAt.substringBefore(" ")
                val headerLeft = if (review.customerName.isNotBlank()) {
                    "${review.customerName} • $reviewDateOnly"
                } else {
                    reviewDateOnly
                }
                val tvDate = TextView(context).apply {
                    text = headerLeft
                    setTextColor(Color.parseColor("#64748B"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setTypeface(null, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    ).apply {
                        marginEnd = dp(8)
                    }
                }

                val starsText = "★".repeat(review.rating) + "☆".repeat((5 - review.rating).coerceAtLeast(0))
                val tvStars = TextView(context).apply {
                    text = "$starsText ${review.rating}.0"
                    setTextColor(Color.parseColor("#111827"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    setTypeface(null, Typeface.BOLD)
                }

                topRow.addView(tvDate)
                topRow.addView(tvStars)
                itemBox.addView(topRow)

                val tvComment = TextView(context).apply {
                    text = review.comment.ifBlank { "Hành khách không để lại nhận xét." }
                    setTextColor(Color.parseColor("#111827"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setLineSpacing(dp(3).toFloat(), 1f)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = dp(6)
                    }
                }
                itemBox.addView(tvComment)

                listContainer.addView(itemBox)

                if (index < displayed.lastIndex) {
                    val divider = View(context).apply {
                        setBackgroundColor(Color.parseColor("#F1F5F9"))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            dp(1).coerceAtLeast(1)
                        )
                    }
                    listContainer.addView(divider)
                }
            }
        }

        AppPopupDialog.show(
            context = context,
            title = titleOverride ?: "Đánh Giá Từ Khách Hàng",
            rows = listOf(
                PopupRow(
                    label = "Điểm trung bình",
                    value = String.format(Locale.getDefault(), "%.1f ★ / 5", avg),
                    badge = PopupBadgeStyle.AMBER
                ),
                PopupRow(
                    label = "Tổng lượt đánh giá",
                    value = "${displayed.size} đánh giá",
                    badge = PopupBadgeStyle.BLUE
                )
            ),
            customView = listContainer
        )
    }
}
