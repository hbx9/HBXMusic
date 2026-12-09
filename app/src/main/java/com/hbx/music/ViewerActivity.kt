package com.hbx.music

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.MediaController
import android.widget.VideoView
import java.io.File

class ViewerActivity : Activity() {

    private var path: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        if (!Vault.unlocked) { finish(); return }
        val p = intent.getStringExtra("path")
        if (p == null) { finish(); return }
        path = p
        val mime = intent.getStringExtra("mime") ?: ""

        val frame = FrameLayout(this)
        frame.setBackgroundColor(Color.BLACK)
        if (mime.startsWith("image/")) {
            val iv = ImageView(this)
            iv.scaleType = ImageView.ScaleType.FIT_CENTER
            val bmp = decode(p)
            if (bmp != null) iv.setImageBitmap(bmp)
            frame.addView(iv, FrameLayout.LayoutParams(-1, -1))
        } else {
            val vv = VideoView(this)
            val mc = MediaController(this)
            mc.setAnchorView(vv)
            vv.setMediaController(mc)
            vv.setVideoPath(p)
            vv.setOnPreparedListener { vv.start() }
            frame.addView(vv, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        }
        setContentView(frame)
    }

    private fun decode(p: String): Bitmap? {
        return try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(p, o)
            var s = 1
            while (o.outWidth / s > 2048 || o.outHeight / s > 2048) s *= 2
            val bmp = BitmapFactory.decodeFile(p, BitmapFactory.Options().apply { inSampleSize = s })
                ?: return null
            val deg = try {
                when (ExifInterface(p).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } catch (e: Exception) { 0 }
            if (deg == 0) bmp else {
                val m = Matrix().apply { postRotate(deg.toFloat()) }
                Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
        } catch (e: Exception) {
            null
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            Vault.unlocked = false
            finish()
        }
    }

    override fun onDestroy() {
        path?.let { try { File(it).delete() } catch (e: Exception) { } }
        super.onDestroy()
    }
}
