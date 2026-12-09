package com.hbx.music

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.content.res.ColorStateList

class NowPlayingActivity : Activity() {

    private lateinit var art: ImageView
    private lateinit var bars: BarsView
    private lateinit var title: TextView
    private lateinit var artist: TextView
    private lateinit var seek: SeekBar
    private lateinit var tCur: TextView
    private lateinit var tEnd: TextView
    private lateinit var btnPlay: ImageButton
    private lateinit var btnShuffle: ImageButton
    private lateinit var btnRepeat: ImageButton
    private lateinit var btnFav: ImageButton
    private lateinit var btnSleep: TextView
    private var dragging = false
    private var shownId = -1L

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, 400)
        }
    }
    private val changed: () -> Unit = { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Player.init(this)
        if (Player.current == null) { finish(); return }
        build()
    }

    private fun build() {
        val scroll = ScrollView(this)
        scroll.background = screenBg()
        scroll.isFillViewport = true
        scroll.isVerticalScrollBarEnabled = false

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(dp(22), dp(14), dp(22), dp(22))

        // top bar
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val down = iconBtn(R.drawable.ic_down, UI.TEXT, 44)
        down.setOnClickListener { finish() }
        val head = label("NOW PLAYING", 12f, UI.MUTED, true)
        head.gravity = Gravity.CENTER
        head.letterSpacing = 0.2f
        btnFav = iconBtn(R.drawable.ic_heart_o, UI.MUTED, 44)
        btnFav.setOnClickListener {
            Player.current?.let { t -> Player.toggleFav(this@NowPlayingActivity, t.id) }
        }
        top.addView(down)
        top.addView(head, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(btnFav)
        col.addView(top, LinearLayout.LayoutParams(-1, -2))

        // art
        val dm = resources.displayMetrics
        val size = minOf(dm.widthPixels - dp(70), (dm.heightPixels * 0.36f).toInt())
        art = ImageView(this)
        art.background = grad(dp(30).toFloat())
        art.roundClip(dp(30).toFloat())
        setArt(art, null)
        val alp = LinearLayout.LayoutParams(size, size)
        alp.topMargin = dp(18)
        col.addView(art, alp)

        // bars
        bars = BarsView(this)
        val blp = LinearLayout.LayoutParams(-1, dp(46))
        blp.topMargin = dp(20)
        col.addView(bars, blp)

        // title/artist
        title = label("", 22f, UI.TEXT, true)
        title.gravity = Gravity.CENTER
        title.isSingleLine = true
        title.ellipsize = TextUtils.TruncateAt.END
        artist = label("", 14f, UI.MUTED)
        artist.gravity = Gravity.CENTER
        artist.isSingleLine = true
        artist.ellipsize = TextUtils.TruncateAt.END
        val tlp = LinearLayout.LayoutParams(-1, -2)
        tlp.topMargin = dp(16)
        col.addView(title, tlp)
        col.addView(artist, LinearLayout.LayoutParams(-1, -2))

        // seek
        val srow = LinearLayout(this)
        srow.orientation = LinearLayout.HORIZONTAL
        srow.gravity = Gravity.CENTER_VERTICAL
        tCur = label("0:00", 12f, UI.MUTED)
        tEnd = label("0:00", 12f, UI.MUTED)
        seek = SeekBar(this)
        seek.progressTintList = ColorStateList.valueOf(UI.ACCENT)
        seek.thumbTintList = ColorStateList.valueOf(Color.WHITE)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) { Player.seekTo(p); tCur.text = fmtTime(p) }
            }
            override fun onStartTrackingTouch(s: SeekBar?) { dragging = true }
            override fun onStopTrackingTouch(s: SeekBar?) { dragging = false }
        })
        srow.addView(tCur)
        srow.addView(seek, LinearLayout.LayoutParams(0, -2, 1f))
        srow.addView(tEnd)
        val slp = LinearLayout.LayoutParams(-1, -2)
        slp.topMargin = dp(14)
        col.addView(srow, slp)

        // controls
        val ctr = LinearLayout(this)
        ctr.orientation = LinearLayout.HORIZONTAL
        ctr.gravity = Gravity.CENTER
        btnShuffle = iconBtn(R.drawable.ic_shuffle, UI.MUTED, 48)
        val prev = iconBtn(R.drawable.ic_prev, UI.TEXT, 52)
        btnPlay = iconBtn(R.drawable.ic_play, Color.WHITE, 72)
        btnPlay.background = circleGrad()
        btnPlay.setPadding(dp(18), dp(18), dp(18), dp(18))
        val next = iconBtn(R.drawable.ic_next, UI.TEXT, 52)
        btnRepeat = iconBtn(R.drawable.ic_repeat, UI.MUTED, 48)
        btnShuffle.setOnClickListener { Player.toggleShuffle(this@NowPlayingActivity) }
        prev.setOnClickListener { Player.prev(this@NowPlayingActivity) }
        btnPlay.setOnClickListener { Player.toggle(this@NowPlayingActivity) }
        next.setOnClickListener { Player.next(this@NowPlayingActivity) }
        btnRepeat.setOnClickListener { Player.cycleRepeat(this@NowPlayingActivity) }
        ctr.addView(btnShuffle)
        ctr.addView(prev)
        val plp = LinearLayout.LayoutParams(dp(72), dp(72))
        plp.setMargins(dp(10), 0, dp(10), 0)
        ctr.addView(btnPlay, plp)
        ctr.addView(next)
        ctr.addView(btnRepeat)
        val clp = LinearLayout.LayoutParams(-1, -2)
        clp.topMargin = dp(18)
        col.addView(ctr, clp)

        // extras
        val ex = LinearLayout(this)
        ex.orientation = LinearLayout.HORIZONTAL
        ex.gravity = Gravity.CENTER
        btnSleep = softButton("⏱ Sleep timer")
        val eqBtn = softButton("🎚 Equalizer")
        btnSleep.setOnClickListener { sleepDialog() }
        eqBtn.setOnClickListener { eqDialog() }
        val xl = LinearLayout.LayoutParams(-2, -2)
        xl.setMargins(dp(6), 0, dp(6), 0)
        ex.addView(btnSleep, LinearLayout.LayoutParams(xl))
        ex.addView(eqBtn, LinearLayout.LayoutParams(xl))
        val elp = LinearLayout.LayoutParams(-1, -2)
        elp.topMargin = dp(22)
        col.addView(ex, elp)

        scroll.addView(col, LinearLayout.LayoutParams(-1, -2))
        setContentView(scroll)
        refresh()
    }

    private fun refresh() {
        val t = Player.current
        if (t == null) { finish(); return }
        title.text = t.title
        artist.text = t.artist
        if (shownId != t.id) {
            shownId = t.id
            setArt(art, null)
            Art.load(this, t, 700) { b ->
                if (Player.current?.id == t.id) setArt(art, b)
            }
        }
        bars.active = Player.isPlaying
        btnPlay.setImageResource(if (Player.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
        val fav = Player.isFav(t.id)
        btnFav.setImageResource(if (fav) R.drawable.ic_heart else R.drawable.ic_heart_o)
        btnFav.setColorFilter(if (fav) UI.ACCENT else UI.MUTED)
        btnShuffle.setColorFilter(if (Player.shuffle) UI.ACCENT else UI.MUTED)
        btnRepeat.setImageResource(if (Player.repeat == 2) R.drawable.ic_repeat_one else R.drawable.ic_repeat)
        btnRepeat.setColorFilter(if (Player.repeat == 0) UI.MUTED else UI.ACCENT)
        val left = Player.sleepLeftMs
        btnSleep.text = if (left > 0) "⏱ " + (left / 60000 + 1) + " min baki" else "⏱ Sleep timer"
    }

    private fun tick() {
        if (dragging) return
        val d = Player.duration
        seek.max = d
        seek.progress = Player.position
        tCur.text = fmtTime(Player.position)
        tEnd.text = fmtTime(d)
        bars.active = Player.isPlaying
    }

    private fun sleepDialog() {
        val mins = intArrayOf(0, 15, 30, 45, 60)
        AlertDialog.Builder(this)
            .setTitle("Sleep timer")
            .setItems(arrayOf("Off", "15 min", "30 min", "45 min", "60 min")) { _, w ->
                Player.setSleep(mins[w])
                Toast.makeText(
                    this,
                    if (mins[w] == 0) "Sleep timer off" else "${mins[w]} min por gaan bondho hobe",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .show()
    }

    private fun eqDialog() {
        val n = Player.bands()
        if (n == 0) {
            Toast.makeText(this, "Equalizer ei phone e pawa jacche na", Toast.LENGTH_SHORT).show()
            return
        }
        val min = Player.bandMin()
        val max = Player.bandMax()
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(22), dp(8), dp(22), dp(8))

        fun addSlider(name: String, maxV: Int, cur: Int, on: (Int) -> Unit) {
            box.addView(label(name, 13f, UI.MUTED))
            val sb = SeekBar(this)
            sb.max = maxV
            sb.progress = cur
            sb.progressTintList = ColorStateList.valueOf(UI.ACCENT)
            sb.thumbTintList = ColorStateList.valueOf(UI.ACCENT)
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) on(p)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            box.addView(sb, LinearLayout.LayoutParams(-1, -2))
        }

        for (i in 0 until n) {
            val hz = Player.bandHz(i)
            val name = if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz"
            addSlider(name, max - min, Player.bandLevel(i) - min) { p -> Player.setBand(i, p + min) }
        }
        addSlider("Bass boost", 1000, Player.bassStrength) { p -> Player.setBass(p) }

        val sv = ScrollView(this)
        sv.addView(box)
        AlertDialog.Builder(this)
            .setTitle("Equalizer")
            .setView(sv)
            .setPositiveButton("Done") { _, _ -> Player.saveFx(this) }
            .setOnDismissListener { Player.saveFx(this) }
            .show()
    }

    override fun onStart() {
        super.onStart()
        if (Player.current == null) { finish(); return }
        Player.addListener(changed)
        handler.post(ticker)
        refresh()
    }

    override fun onStop() {
        Player.removeListener(changed)
        handler.removeCallbacks(ticker)
        super.onStop()
    }
}
