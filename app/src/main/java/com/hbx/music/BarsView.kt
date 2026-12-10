package com.hbx.music

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.sin

/** Animated equalizer bars, same look as the HBX logo. */
class BarsView(ctx: Context) : View(ctx) {
    var active = false
    private val n = 30
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val phase = FloatArray(n) { it * 0.77f }
    private val speed = FloatArray(n) { 1.4f + (it % 6) * 0.5f }
    private var level = 0.12f

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), UI.ACCENT, UI.PINK, Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        val t = SystemClock.uptimeMillis() / 1000f
        level += ((if (active) 1f else 0.1f) - level) * 0.08f
        val gap = width / n.toFloat()
        val bw = gap * 0.55f
        val h = height.toFloat()
        for (i in 0 until n) {
            val a = abs(sin(t * speed[i] + phase[i]))
            val bh = h * (0.08f + 0.92f * a * level)
            val x = i * gap + (gap - bw) / 2f
            c.drawRoundRect(x, h - bh, x + bw, h, bw / 2f, bw / 2f, paint)
        }
        postInvalidateOnAnimation()
    }
}
