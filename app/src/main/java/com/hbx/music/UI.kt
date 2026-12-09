package com.hbx.music

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

object UI {
    val BG = 0xFF05030A.toInt()
    val PANEL = 0xFF120B24.toInt()
    val CARD = 0xFF1A1030.toInt()
    val ACCENT = 0xFFB14DFF.toInt()
    val PINK = 0xFF6A1BFF.toInt()
    val TEXT = 0xFFF1EEF9.toInt()
    val MUTED = 0xFF9A8FB8.toInt()
    val STROKE = 0x55B14DFF
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun rounded(color: Int, radius: Float): GradientDrawable =
    GradientDrawable().apply { setColor(color); cornerRadius = radius }

fun glassCard(radius: Float, glow: Boolean = false): GradientDrawable =
    GradientDrawable().apply {
        setColor(UI.CARD)
        cornerRadius = radius
        setStroke(if (glow) 3 else 2, if (glow) UI.ACCENT else UI.STROKE)
    }

fun grad(radius: Float): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(UI.ACCENT, UI.PINK))
        .apply { cornerRadius = radius }

fun circleGrad(): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(UI.ACCENT, UI.PINK))
        .apply { shape = GradientDrawable.OVAL }

fun screenBg(): GradientDrawable =
    GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(0xFF22094A.toInt(), 0xFF0B0618.toInt(), UI.BG)
    )

fun View.roundClip(radius: Float) {
    clipToOutline = true
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
    }
}

fun fmtTime(ms: Int): String {
    val s = maxOf(0, ms) / 1000
    return String.format("%d:%02d", s / 60, s % 60)
}

/** Shows album art in [iv], or the neon placeholder when [bmp] is null. */
fun setArt(iv: ImageView, bmp: android.graphics.Bitmap?) {
    if (bmp != null) {
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        iv.clearColorFilter()
        iv.setImageBitmap(bmp)
    } else {
        iv.scaleType = ImageView.ScaleType.CENTER_INSIDE
        iv.setColorFilter(Color.WHITE)
        iv.setImageResource(R.drawable.ic_note)
    }
}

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
        setPadding(dp(9), dp(9), dp(9), dp(9))
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

fun Context.gradButton(s: String): TextView =
    TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(Color.WHITE)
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
        background = glassCard(dp(20).toFloat())
        setPadding(dp(14), dp(10), dp(14), dp(10))
        isClickable = true
    }

/** A chip: selected = gradient, otherwise glass. */
fun Context.chip(s: String, selected: Boolean): TextView =
    TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(8), dp(16), dp(8))
        isClickable = true
        style(selected)
    }

fun TextView.style(selected: Boolean) {
    val r = (resources.displayMetrics.density * 18f)
    if (selected) {
        background = grad(r)
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
    } else {
        background = glassCard(r)
        setTextColor(UI.MUTED)
        typeface = Typeface.DEFAULT
    }
}
