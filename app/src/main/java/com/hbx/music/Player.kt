package com.hbx.music

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import kotlin.random.Random

object Player {
    data class Track(val id: Long, val title: String, val artist: String, val uri: Uri)

    var tracks: List<Track> = emptyList()
    var index = -1
        private set

    var shuffle = false
        private set
    /** 0 = off, 1 = all, 2 = one */
    var repeat = 1
        private set
    val favs = HashSet<Long>()
    var bassStrength = 0
        private set
    private var eqLevels = ShortArray(0)

    private var mp: MediaPlayer? = null
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var focus: AudioFocusRequest? = null
    private var inited = false
    private var sleepAt = 0L
    private val main = Handler(Looper.getMainLooper())
    private val sleepRun = Runnable {
        sleepAt = 0L
        try { mp?.pause() } catch (e: Exception) { }
        notifyChanged()
    }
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
    val sleepLeftMs: Long
        get() = if (sleepAt == 0L) 0L else maxOf(0L, sleepAt - SystemClock.elapsedRealtime())

    fun addListener(l: () -> Unit) { if (!listeners.contains(l)) listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private fun notifyChanged() { ArrayList(listeners).forEach { it() } }

    // ---------- saved settings ----------

    private fun prefs(c: Context) =
        c.applicationContext.getSharedPreferences("hbx_prefs", Context.MODE_PRIVATE)

    fun init(c: Context) {
        if (inited) return
        inited = true
        val p = prefs(c)
        shuffle = p.getBoolean("shuffle", false)
        repeat = p.getInt("repeat", 1)
        bassStrength = p.getInt("bass", 0)
        p.getStringSet("favs", emptySet())?.forEach { s -> s.toLongOrNull()?.let { favs.add(it) } }
        eqLevels = (p.getString("eq", "") ?: "").split(",").mapNotNull { it.toShortOrNull() }.toShortArray()
    }

    fun isFav(id: Long) = favs.contains(id)

    fun toggleFav(c: Context, id: Long) {
        if (!favs.remove(id)) favs.add(id)
        prefs(c).edit().putStringSet("favs", favs.map { it.toString() }.toSet()).apply()
        notifyChanged()
    }

    fun toggleShuffle(c: Context) {
        shuffle = !shuffle
        prefs(c).edit().putBoolean("shuffle", shuffle).apply()
        notifyChanged()
    }

    fun cycleRepeat(c: Context) {
        repeat = (repeat + 1) % 3
        prefs(c).edit().putInt("repeat", repeat).apply()
        notifyChanged()
    }

    fun saveFx(c: Context) {
        prefs(c).edit()
            .putInt("bass", bassStrength)
            .putString("eq", eqLevels.joinToString(","))
            .apply()
    }

    // ---------- equalizer ----------

    private fun attachFx(session: Int) {
        try { eq?.release() } catch (e: Exception) { }
        try { bass?.release() } catch (e: Exception) { }
        eq = null
        bass = null
        try {
            val e = Equalizer(0, session)
            for (i in 0 until e.numberOfBands.toInt()) {
                e.setBandLevel(i.toShort(), (eqLevels.getOrNull(i) ?: 0.toShort()))
            }
            e.setEnabled(true)
            eq = e
        } catch (e: Exception) { }
        try {
            val b = BassBoost(0, session)
            if (bassStrength > 0) b.setStrength(bassStrength.toShort())
            b.setEnabled(bassStrength > 0)
            bass = b
        } catch (e: Exception) { }
    }

    fun bands(): Int = try { eq?.numberOfBands?.toInt() ?: 0 } catch (e: Exception) { 0 }

    fun bandMin(): Int = try { eq?.bandLevelRange?.get(0)?.toInt() ?: -1500 } catch (e: Exception) { -1500 }

    fun bandMax(): Int = try { eq?.bandLevelRange?.get(1)?.toInt() ?: 1500 } catch (e: Exception) { 1500 }

    fun bandHz(i: Int): Int = try { (eq?.getCenterFreq(i.toShort()) ?: 0) / 1000 } catch (e: Exception) { 0 }

    fun bandLevel(i: Int): Int = eqLevels.getOrNull(i)?.toInt() ?: 0

    fun setBand(i: Int, level: Int) {
        if (eqLevels.size <= i) eqLevels = eqLevels.copyOf(i + 1)
        eqLevels[i] = level.toShort()
        try { eq?.setBandLevel(i.toShort(), level.toShort()) } catch (e: Exception) { }
    }

    fun setBass(v: Int) {
        bassStrength = v
        try {
            if (v > 0) bass?.setStrength(v.toShort())
            bass?.setEnabled(v > 0)
        } catch (e: Exception) { }
    }

    // ---------- sleep timer ----------

    fun setSleep(minutes: Int) {
        main.removeCallbacks(sleepRun)
        if (minutes <= 0) {
            sleepAt = 0L
        } else {
            val ms = minutes * 60_000L
            sleepAt = SystemClock.elapsedRealtime() + ms
            main.postDelayed(sleepRun, ms)
        }
        notifyChanged()
    }

    // ---------- playback ----------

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
            p.setOnCompletionListener { onComplete(app) }
            attachFx(p.audioSessionId)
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

    fun playShuffled(ctx: Context, list: List<Track>) {
        if (list.isEmpty()) return
        tracks = list
        if (!shuffle) toggleShuffle(ctx)
        play(ctx, Random.nextInt(list.size))
    }

    private fun onComplete(ctx: Context) {
        when {
            repeat == 2 -> play(ctx, index)
            repeat == 0 && !shuffle && index == tracks.size - 1 -> {
                seekTo(0)
                try { mp?.pause() } catch (e: Exception) { }
                notifyChanged()
            }
            else -> next(ctx)
        }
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
        val n = if (shuffle && tracks.size > 1) {
            var r = Random.nextInt(tracks.size)
            while (r == index) r = Random.nextInt(tracks.size)
            r
        } else (index + 1) % tracks.size
        play(ctx, n)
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
        try { eq?.release() } catch (e: Exception) { }
        try { bass?.release() } catch (e: Exception) { }
        eq = null
        bass = null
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
