package com.hbx.music

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

object UI {
    val BG = 0xFF0B0B14.toInt()
    val PANEL = 0xFF151526.toInt()
    val CARD = 0xFF1C1C33.toInt()
    val ACCENT = 0xFF00E5FF.toInt()
    val PINK = 0xFFFF2E93.toInt()
    val TEXT = 0xFFF2F2FA.toInt()
    val MUTED = 0xFF8A8AA8.toInt()
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun rounded(color: Int, radius: Float): GradientDrawable =
    GradientDrawable().apply { setColor(color); cornerRadius = radius }

fun grad(radius: Float): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(UI.ACCENT, UI.PINK))
        .apply { cornerRadius = radius }

fun Context.label(s: String, sp: Float, color: Int, bold: Boolean = false): TextView =
    TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

fun Context.iconBtn(res: Int, tint: Int, sizeDp: Int = 44): ImageButton =
    ImageButton(this).apply {
        setImageResource(res)
        setColorFilter(tint)
        background = null
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        setPadding(dp(8), dp(8), dp(8), dp(8))
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

fun Context.gradButton(s: String): TextView =
    TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(UI.BG)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        background = grad(dp(22).toFloat())
        setPadding(dp(18), dp(10), dp(18), dp(10))
        isClickable = true
    }

fun Context.softButton(s: String): TextView =
    TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTextColor(UI.TEXT)
        gravity = Gravity.CENTER
        background = rounded(UI.CARD, dp(20).toFloat())
        setPadding(dp(14), dp(10), dp(14), dp(10))
        isClickable = true
    }
