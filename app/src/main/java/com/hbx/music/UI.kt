package com.hbx.music

import android.content.Context
import android.content.res.Resources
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
    val BG = 0xFF07040F.toInt()
    val PANEL = 0xFF110A22.toInt()
    val CARD = 0xFF170F29.toInt()
    val CARD2 = 0xFF221739.toInt()
    val ACCENT = 0xFFB65CFF.toInt()
    val PINK = 0xFF6A1BFF.toInt()
    val GOLD = 0xFFFFD98A.toInt()
    val GOLD2 = 0xFFE3A33B.toInt()
    val TEXT = 0xFFF4F0FF.toInt()
    val MUTED = 0xFF9E92BE.toInt()
    val STROKE = 0x40B65CFF
    val DANGER = 0xFFFF5D73.toInt()
    val RED = 0xFFFF1A35.toInt()
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

private fun px(v: Float): Int =
    maxOf(1, (v * Resources.getSystem().displayMetrics.density).toInt())

fun rounded(color: Int, radius: Float): GradientDrawable =
    GradientDrawable().apply { setColor(color); cornerRadius = radius }

/** Premium glass card: soft diagonal fill + thin violet outline (glow = brighter outline). */
fun glassCard(radius: Float, glow: Boolean = false): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(UI.CARD2, UI.CARD)).apply {
        cornerRadius = radius
        setStroke(if (glow) px(1.6f) else px(1f), if (glow) UI.ACCENT else UI.STROKE)
    }

fun grad(radius: Float): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(UI.ACCENT, UI.PINK))
        .apply { cornerRadius = radius }

fun goldGrad(radius: Float): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(UI.GOLD, UI.GOLD2))
        .apply { cornerRadius = radius }

fun circleGrad(): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(UI.ACCENT, UI.PINK))
        .apply { shape = GradientDrawable.OVAL }

fun goldCircle(): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(UI.GOLD, UI.GOLD2))
        .apply { shape = GradientDrawable.OVAL }

fun screenBg(): GradientDrawable =
    GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(0xFF230B4E.toInt(), 0xFF0C0619.toInt(), UI.BG)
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
        setPadding(dp(18), dp(11), dp(18), dp(11))
        isClickable = true
    }

/** Gold "premium" button / pill. */
fun Context.goldButton(s: String, sp: Float = 13f): TextView =
    TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(0xFF2A1A00.toInt())
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        background = goldGrad(dp(18).toFloat())
        setPadding(dp(14), dp(7), dp(14), dp(7))
        isClickable = true
    }

fun Context.goldBadge(s: String): TextView =
    TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
        setTextColor(0xFF2A1A00.toInt())
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.12f
        gravity = Gravity.CENTER
        background = goldGrad(dp(8).toFloat())
        setPadding(dp(7), dp(2), dp(7), dp(2))
    }

fun Context.softButton(s: String): TextView =
    TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTextColor(UI.TEXT)
        gravity = Gravity.CENTER
        background = glassCard(dp(22).toFloat())
        setPadding(dp(16), dp(11), dp(16), dp(11))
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
