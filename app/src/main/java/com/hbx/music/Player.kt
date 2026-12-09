package com.hbx.music

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.widget.Toast

object Player {
    data class Track(val id: Long, val title: String, val artist: String, val uri: Uri)

    var tracks: List<Track> = emptyList()
    var index = -1
        private set

    private var mp: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private val listeners = ArrayList<() -> Unit>()
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    val current: Track? get() = tracks.getOrNull(index)

    val isPlaying: Boolean
        get() = try { mp?.isPlaying == true } catch (e: IllegalStateException) { false }
    val position: Int
        get() = try { mp?.currentPosition ?: 0 } catch (e: IllegalStateException) { 0 }
    val duration: Int
        get() = try { mp?.duration ?: 0 } catch (e: IllegalStateException) { 0 }

    fun addListener(l: () -> Unit) { if (!listeners.contains(l)) listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private fun notifyChanged() { ArrayList(listeners).forEach { it() } }

    fun play(ctx: Context, i: Int) {
        if (i !in tracks.indices) return
        val app = ctx.applicationContext
        releasePlayer()
        index = i
        val p = MediaPlayer()
        try {
            p.setAudioAttributes(attrs)
            p.setDataSource(app, tracks[i].uri)
            p.prepare()
            p.setOnCompletionListener { next(app) }
            p.start()
            mp = p
            requestFocus(app)
        } catch (e: Exception) {
            p.release()
            mp = null
            Toast.makeText(app, "Ei gaan play kora jacche na", Toast.LENGTH_SHORT).show()
        }
        PlayService.start(app)
        notifyChanged()
    }

    fun toggle(ctx: Context) {
        val p = mp
        if (p == null) {
            if (current != null) play(ctx, index)
            return
        }
        try {
            if (p.isPlaying) p.pause() else { p.start(); requestFocus(ctx.applicationContext) }
        } catch (e: IllegalStateException) { }
        notifyChanged()
    }

    fun next(ctx: Context) {
        if (tracks.isEmpty()) return
        play(ctx, (index + 1) % tracks.size)
    }

    fun prev(ctx: Context) {
        if (tracks.isEmpty()) return
        if (position > 3000) { seekTo(0); return }
        play(ctx, (index - 1 + tracks.size) % tracks.size)
    }

    fun seekTo(ms: Int) {
        try { mp?.seekTo(ms) } catch (e: IllegalStateException) { }
    }

    fun stop() {
        releasePlayer()
        index = -1
        notifyChanged()
    }

    private fun releasePlayer() {
        try { mp?.release() } catch (e: Exception) { }
        mp = null
    }

    private fun requestFocus(ctx: Context) {
        val am = ctx.getSystemService(AudioManager::class.java)
        val req = focus ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { c ->
                if (c == AudioManager.AUDIOFOCUS_LOSS || c == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    try { mp?.pause() } catch (e: Exception) { }
                    notifyChanged()
                }
            }
            .build().also { focus = it }
        am.requestAudioFocus(req)
    }
}
