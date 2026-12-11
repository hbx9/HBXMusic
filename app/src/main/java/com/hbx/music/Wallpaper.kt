package com.hbx.music

import android.content.Context
import android.graphics.BitmapFactory
import android.view.View
import android.widget.ImageView
import java.io.File

/** Shared wallpaper loader (same wallpaper on the hidden home and the file screens). */
object Wallpaper {
    private val RES = intArrayOf(
        R.drawable.wp_01, R.drawable.wp_02, R.drawable.wp_03,
        R.drawable.wp_04, R.drawable.wp_05, R.drawable.wp_06,
        R.drawable.wp_07, R.drawable.wp_08, R.drawable.wp_09
    )

    fun apply(c: Context, iv: ImageView, dim: View) {
        val p = c.getSharedPreferences("hbx_launcher", Context.MODE_PRIVATE)
        val w = p.getString("wall", "res:2") ?: "res:2"
        var set = false
        if (w == "custom") {
            val f = File(c.filesDir, "wall.jpg")
            if (f.exists()) {
                val b = try { BitmapFactory.decodeFile(f.absolutePath) } catch (e: Throwable) { null }
                if (b != null) {
                    iv.setImageBitmap(b)
                    set = true
                }
            }
        }
        if (!set) {
            val idx = (w.substringAfter("res:", "2").toIntOrNull() ?: 2).coerceIn(1, RES.size)
            iv.setImageResource(RES[idx - 1])
        }
        dim.alpha = p.getInt("dim", 25) / 100f
    }
}
