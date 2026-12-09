package com.hbx.music

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.util.Size
import java.util.concurrent.Executors

object Art {
    private val cache = LruCache<Long, Bitmap>(48)
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    fun load(ctx: Context, t: Player.Track, px: Int, cb: (Bitmap?) -> Unit) {
        val key = t.id xor (px.toLong() shl 40)
        val hit = cache.get(key)
        if (hit != null) { cb(hit); return }
        val app = ctx.applicationContext
        pool.execute {
            val b = try {
                app.contentResolver.loadThumbnail(t.uri, Size(px, px), null)
            } catch (e: Exception) {
                null
            }
            if (b != null) cache.put(key, b)
            main.post { cb(b) }
        }
    }
}
