package com.example.busapp.ui.common

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.busapp.R

enum class PopupBadgeStyle(val bgColor: Int, val textColor: Int) {
    BLUE(Color.parseColor("#EFF6FF"), Color.parseColor("#1D4ED8")),
    GREEN(Color.parseColor("#DCFCE7"), Color.parseColor("#15803D")),
    AMBER(Color.parseColor("#FEF3C7"), Color.parseColor("#B45309")),
    RED(Color.parseColor("#FEE2E2"), Color.parseColor("#C8102E")),
    GRAY(Color.parseColor("#F1F5F9"), Color.parseColor("#475569"))
}

data class PopupRow(
    val label: String,
    val value: String,
    val badge: PopupBadgeStyle? = null
)

/**
 * Khung cửa sổ nhỏ popup dùng chung toàn ứng dụng:
 * - Nút đóng tròn trắng chứa dấu X nằm góc trên bên phải phía ngoài thẻ trắng.
 * - Khung thẻ trắng bo tròn lớn, tiêu đề đỏ căn giữa.
 * - Hỗ trợ bảng thông tin key-value có đường kẻ mảnh (kèm badge pill), văn bản thông báo,
 *   danh sách chọn đơn / chọn nhiều, và các nút hành động bo tròn hiện đại.
 */
object AppPopupDialog {

    fun show(
        context: Context,
        title: String,
        subtitle: String? = null,
        rows: List<PopupRow> = emptyList(),
        message: String? = null,
        items: List<String> = emptyList(),
        onItemClick: ((Int) -> Unit)? = null,
        multiChoiceItems: List<String> = emptyList(),
        multiChoiceChecked: BooleanArray? = null,
        customView: View? = null,
        primaryButtonText: String? = null,
        primaryButtonColor: Int = ContextCompat.getColor(context, R.color.primary_red),
        onPrimaryClick: (() -> Unit)? = null,
        secondaryButtonText: String? = null,
        onSecondaryClick: (() -> Unit)? = null,
        cancelable: Boolean = true,
        showCloseButton: Boolean = true,
        onCloseClick: (() -> Unit)? = null
    ): Dialog {
        val density = context.resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }

        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCancelable(cancelable)
        dialog.setCanceledOnTouchOutside(cancelable)

        val outerWrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(18), dp(12), dp(18), dp(12))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // Nút tròn trắng dấu X ở góc trên bên phải phía trên card trắng
        if (showCloseButton) {
            val closeContainer = FrameLayout(context).apply {
                setBackgroundResource(R.drawable.bg_popup_close_circle)
                elevation = dp(6).toFloat()
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                    gravity = Gravity.END
                    bottomMargin = dp(10)
                }
                setOnClickListener {
                    dialog.dismiss()
                    onCloseClick?.invoke()
                }
            }
            val ivClose = ImageView(context).apply {
                setImageResource(R.drawable.ic_popup_close)
                layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
            }
            closeContainer.addView(ivClose)
            outerWrapper.addView(closeContainer)
        }

        // Khung card trắng bo tròn lớn
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_popup_card)
            elevation = dp(8).toFloat()
            setPadding(dp(20), dp(22), dp(20), dp(18))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // Tiêu đề màu đỏ đậm căn giữa
        val tvTitle = TextView(context).apply {
            text = title
            setTextColor(ContextCompat.getColor(context, R.color.primary_red))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18.5f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14)
            }
        }
        card.addView(tvTitle)

        // Vùng nội dung có thể cuộn với chiều cao tối đa 56% màn hình
        val maxBodyHeight = (context.resources.displayMetrics.heightPixels * 0.56f).toInt()
        val scrollView = object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val cappedHeightSpec = MeasureSpec.makeMeasureSpec(maxBodyHeight, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, cappedHeightSpec)
            }
        }.apply {
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val bodyContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // 1. Subtitle (nếu có)
        if (!subtitle.isNullOrBlank()) {
            val tvSubtitle = TextView(context).apply {
                text = subtitle
                setTextColor(Color.parseColor("#475569"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setLineSpacing(dp(4).toFloat(), 1f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(10)
                }
            }
            bodyContainer.addView(tvSubtitle)
        }

        // 2. Các dòng key-value ngăn cách bằng đường kẻ mảnh (giống ảnh mẫu)
        if (rows.isNotEmpty()) {
            rows.forEachIndexed { index, row ->
                val rowLayout = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(13), 0, dp(13))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }

                val tvLabel = TextView(context).apply {
                    text = row.label
                    setTextColor(Color.parseColor("#4B5563"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    ).apply {
                        marginEnd = dp(12)
                    }
                }

                val tvValue = TextView(context).apply {
                    text = row.value
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    gravity = Gravity.END
                    setTextColor(Color.parseColor("#111827"))
                    setTypeface(null, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }

                rowLayout.addView(tvLabel)
                rowLayout.addView(tvValue)
                bodyContainer.addView(rowLayout)

                if (index < rows.lastIndex) {
                    bodyContainer.addView(createDivider(context, dp))
                }
            }
        }

        // 3. Nội dung văn bản thông báo (nếu có)
        if (!message.isNullOrBlank()) {
            if (rows.isNotEmpty()) {
                bodyContainer.addView(createDivider(context, dp))
            }
            val tvMessage = TextView(context).apply {
                text = message
                setTextColor(Color.parseColor("#334155"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                setLineSpacing(dp(5).toFloat(), 1f)
                setPadding(0, if (rows.isNotEmpty()) dp(12) else dp(4), 0, dp(4))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            bodyContainer.addView(tvMessage)
        }

        // 4. Danh sách chọn 1 mục (Single-choice items)
        if (items.isNotEmpty()) {
            val selectableBg = TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, selectableBg, true)

            items.forEachIndexed { index, label ->
                val itemRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundResource(selectableBg.resourceId)
                    setPadding(dp(4), dp(14), dp(4), dp(14))
                    isClickable = true
                    isFocusable = true
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    setOnClickListener {
                        dialog.dismiss()
                        onItemClick?.invoke(index)
                    }
                }

                val tvItem = TextView(context).apply {
                    text = label
                    setTextColor(Color.parseColor("#1E293B"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    )
                }

                val tvArrow = TextView(context).apply {
                    text = "›"
                    setTextColor(Color.parseColor("#94A3B8"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                    setTypeface(null, Typeface.BOLD)
                }

                itemRow.addView(tvItem)
                itemRow.addView(tvArrow)
                bodyContainer.addView(itemRow)

                if (index < items.lastIndex) {
                    bodyContainer.addView(createDivider(context, dp))
                }
            }
        }

        // 5. Danh sách chọn nhiều mục (Multi-choice items)
        if (multiChoiceItems.isNotEmpty()) {
            val checkedState = multiChoiceChecked ?: BooleanArray(multiChoiceItems.size)
            val primaryRed = ContextCompat.getColor(context, R.color.primary_red)

            multiChoiceItems.forEachIndexed { index, label ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(10), 0, dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }

                val checkBox = CheckBox(context).apply {
                    isChecked = checkedState.getOrElse(index) { false }
                    buttonTintList = ColorStateList.valueOf(primaryRed)
                    setOnCheckedChangeListener { _, isChecked ->
                        if (index < checkedState.size) {
                            checkedState[index] = isChecked
                        }
                    }
                }

                val tvItem = TextView(context).apply {
                    text = label
                    setTextColor(Color.parseColor("#1E293B"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    ).apply {
                        marginStart = dp(6)
                    }
                }

                row.setOnClickListener { checkBox.isChecked = !checkBox.isChecked }
                row.addView(checkBox)
                row.addView(tvItem)
                bodyContainer.addView(row)

                if (index < multiChoiceItems.lastIndex) {
                    bodyContainer.addView(createDivider(context, dp))
                }
            }
        }

        // 6. Custom View nhúng trực tiếp vào phần thân popup (VD: chọn sao đánh giá, danh sách nhận xét)
        if (customView != null) {
            if (rows.isNotEmpty() || !message.isNullOrBlank()) {
                bodyContainer.addView(createDivider(context, dp))
            }
            bodyContainer.addView(customView)
        }

        scrollView.addView(bodyContainer)
        card.addView(scrollView)

        // 7. Các nút hành động xếp dọc gọn gàng (Bỏ nút "Đóng" vì đã có nút "X" ở góc trên bên phải)
        val effectivePrimaryText = primaryButtonText
            ?.takeIf { it.isNotBlank() }
            ?.takeUnless { showCloseButton && it.trim().equals("Đóng", ignoreCase = true) }
        val effectiveSecondaryText = secondaryButtonText
            ?.takeIf { it.isNotBlank() }
            ?.takeUnless { showCloseButton && it.trim().equals("Đóng", ignoreCase = true) }

        val hasPrimary = effectivePrimaryText != null
        val hasSecondary = effectiveSecondaryText != null
        if (hasPrimary || hasSecondary) {
            val buttonBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(16)
                }
            }

            if (hasPrimary) {
                val btnPrimary = Button(context).apply {
                    text = effectivePrimaryText
                    isAllCaps = false
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    setTypeface(null, Typeface.BOLD)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(12).toFloat()
                        setColor(primaryButtonColor)
                    }
                    stateListAnimator = null
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(46)
                    )
                    setOnClickListener {
                        dialog.dismiss()
                        onPrimaryClick?.invoke()
                    }
                }
                buttonBox.addView(btnPrimary)
            }

            if (hasSecondary) {
                val btnSecondary = Button(context).apply {
                    text = effectiveSecondaryText
                    isAllCaps = false
                    setTextColor(Color.parseColor("#334155"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    setTypeface(null, Typeface.BOLD)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(12).toFloat()
                        setColor(Color.parseColor("#F1F5F9"))
                    }
                    stateListAnimator = null
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(44)
                    ).apply {
                        if (hasPrimary) topMargin = dp(8)
                    }
                    setOnClickListener {
                        dialog.dismiss()
                        onSecondaryClick?.invoke()
                    }
                }
                buttonBox.addView(btnSecondary)
            }

            card.addView(buttonBox)
        }

        outerWrapper.addView(card)
        dialog.setContentView(outerWrapper)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT
            )
            setDimAmount(0.55f)
        }
        dialog.show()
        return dialog
    }

    private fun createDivider(context: Context, dp: (Int) -> Int): View {
        return View(context).apply {
            setBackgroundColor(Color.parseColor("#F1F5F9"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1).coerceAtLeast(1)
            )
        }
    }
}
