package com.hbx.music

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar
import android.widget.TextView

class MainActivity : Activity() {

    private var all: List<Player.Track> = emptyList()
    private var shown: List<Player.Track> = emptyList()
    private lateinit var adapter: TrackAdapter
    private lateinit var empty: TextView
    private lateinit var mini: LinearLayout
    private lateinit var miniTitle: TextView
    private lateinit var miniArtist: TextView
    private lateinit var seek: SeekBar
    private lateinit var btnPlay: ImageButton
    private var dragging = false

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            updateProgress()
            handler.postDelayed(this, 500)
        }
    }
    private val changed: () -> Unit = { refreshMini() }

    private class Holder(val root: View, val title: TextView, val artist: TextView)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        ensurePerms()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UI.BG)
        }

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(18), dp(12), dp(6))
        }
        val title = label("HBX Music", 28f, UI.TEXT, true)
        title.paint.shader = LinearGradient(
            0f, 0f, title.paint.measureText("HBX Music"), 0f,
            UI.ACCENT, UI.PINK, Shader.TileMode.CLAMP
        )
        header.addView(title)
        header.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))

        // Hidden vault button: a barely visible dot at the top right corner
        val dot = View(this)
        dot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x14FFFFFF)
        }
        dot.layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
        dot.setOnClickListener {
            startActivity(Intent(this@MainActivity, VaultActivity::class.java))
        }
        header.addView(dot)
        root.addView(header)

        // Search
        val search = EditText(this).apply {
            hint = "Gaan khojo..."
            setHintTextColor(UI.MUTED)
            setTextColor(UI.TEXT)
            textSize = 15f
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
            background = rounded(UI.CARD, dp(24).toFloat())
            setPadding(dp(18), dp(10), dp(18), dp(10))
        }
        val sp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        sp.setMargins(dp(16), dp(8), dp(16), dp(4))
        root.addView(search, sp)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                applyFilter(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        // List + empty text
        val frame = FrameLayout(this)
        adapter = TrackAdapter()
        val list = ListView(this)
        list.divider = null
        list.dividerHeight = dp(8)
        list.setPadding(dp(14), dp(8), dp(14), dp(8))
        list.clipToPadding = false
        list.selector = ColorDrawable(Color.TRANSPARENT)
        list.overScrollMode = View.OVER_SCROLL_NEVER
        list.isVerticalScrollBarEnabled = false
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ ->
            Player.tracks = shown
            Player.play(this@MainActivity, pos)
        }
        frame.addView(list, FrameLayout.LayoutParams(-1, -1))
        empty = label("Gaan khujhchi...", 15f, UI.MUTED)
        empty.gravity = Gravity.CENTER
        frame.addView(empty, FrameLayout.LayoutParams(-1, -1))
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        // Mini player
        mini = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val r = dp(22).toFloat()
            background = GradientDrawable().apply {
                setColor(UI.PANEL)
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            setPadding(dp(18), dp(12), dp(10), dp(10))
            visibility = View.GONE
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        miniTitle = label("", 16f, UI.TEXT, true)
        miniTitle.isSingleLine = true
        miniTitle.ellipsize = android.text.TextUtils.TruncateAt.END
        miniArtist = label("", 13f, UI.MUTED)
        miniArtist.isSingleLine = true
        col.addView(miniTitle)
        col.addView(miniArtist)
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))

        val prev = iconBtn(R.drawable.ic_prev, UI.TEXT)
        btnPlay = iconBtn(R.drawable.ic_play, UI.ACCENT, 52)
        val next = iconBtn(R.drawable.ic_next, UI.TEXT)
        prev.setOnClickListener { Player.prev(this@MainActivity) }
        btnPlay.setOnClickListener { Player.toggle(this@MainActivity) }
        next.setOnClickListener { Player.next(this@MainActivity) }
        row.addView(prev)
        row.addView(btnPlay)
        row.addView(next)
        mini.addView(row)

        seek = SeekBar(this)
        seek.progressTintList = ColorStateList.valueOf(UI.ACCENT)
        seek.thumbTintList = ColorStateList.valueOf(UI.PINK)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) Player.seekTo(p)
            }
            override fun onStartTrackingTouch(s: SeekBar?) { dragging = true }
            override fun onStopTrackingTouch(s: SeekBar?) { dragging = false }
        })
        mini.addView(seek, LinearLayout.LayoutParams(-1, -2))
        root.addView(mini, LinearLayout.LayoutParams(-1, -2))

        setContentView(root)
    }

    // ---------- permissions + loading ----------

    private fun audioPerm(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun ensurePerms() {
        val need = ArrayList<String>()
        if (checkSelfPermission(audioPerm()) != PackageManager.PERMISSION_GRANTED) need.add(audioPerm())
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) need.add(Manifest.permission.POST_NOTIFICATIONS)
        if (need.isEmpty()) loadTracks() else requestPermissions(need.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (checkSelfPermission(audioPerm()) == PackageManager.PERMISSION_GRANTED) {
            loadTracks()
        } else {
            empty.text = "Storage permission dao, tarpor app abar kholo"
            empty.visibility = View.VISIBLE
        }
    }

    private fun loadTracks() {
        Thread {
            val out = ArrayList<Player.Track>()
            try {
                val proj = arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST
                )
                contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj,
                    MediaStore.Audio.Media.IS_MUSIC + " != 0", null,
                    MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC"
                )?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        val uri = android.content.ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id
                        )
                        val artist = c.getString(2)
                        out.add(
                            Player.Track(
                                id, c.getString(1) ?: "Unknown",
                                if (artist == null || artist == "<unknown>") "Unknown artist" else artist,
                                uri
                            )
                        )
                    }
                }
            } catch (e: Exception) { }
            runOnUiThread {
                all = out
                shown = out
                adapter.notifyDataSetChanged()
                empty.text = "Kono gaan paoa jai nai"
                empty.visibility = if (out.isEmpty()) View.VISIBLE else View.GONE
            }
        }.start()
    }

    private fun applyFilter(q: String) {
        shown = if (q.isBlank()) all else all.filter {
            it.title.contains(q, true) || it.artist.contains(q, true)
        }
        adapter.notifyDataSetChanged()
        empty.text = "Kono gaan paoa jai nai"
        empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
    }

    // ---------- mini player ----------

    private fun refreshMini() {
        val t = Player.current
        if (t == null) {
            mini.visibility = View.GONE
        } else {
            mini.visibility = View.VISIBLE
            miniTitle.text = t.title
            miniArtist.text = t.artist
            btnPlay.setImageResource(if (Player.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
        }
        adapter.notifyDataSetChanged()
    }

    private fun updateProgress() {
        if (Player.current == null || dragging) return
        seek.max = Player.duration
        seek.progress = Player.position
    }

    override fun onStart() {
        super.onStart()
        Player.addListener(changed)
        handler.post(ticker)
        refreshMini()
    }

    override fun onStop() {
        Player.removeListener(changed)
        handler.removeCallbacks(ticker)
        super.onStop()
    }

    // ---------- list adapter ----------

    private inner class TrackAdapter : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int): Any = shown[position]
        override fun getItemId(position: Int): Long = shown[position].id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val h: Holder
            val v: View
            if (convertView == null) {
                h = buildRow()
                v = h.root
                v.tag = h
            } else {
                v = convertView
                h = convertView.tag as Holder
            }
            val t = shown[position]
            h.title.text = t.title
            h.artist.text = t.artist
            val cur = Player.current?.id == t.id
            h.title.setTextColor(if (cur) UI.ACCENT else UI.TEXT)
            return v
        }

        private fun buildRow(): Holder {
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(UI.CARD, dp(16).toFloat())
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }
            val iconBox = FrameLayout(this@MainActivity)
            iconBox.background = grad(dp(12).toFloat())
            val ic = ImageView(this@MainActivity)
            ic.setImageResource(R.drawable.ic_note)
            ic.setColorFilter(UI.BG)
            iconBox.addView(ic, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            row.addView(iconBox, LinearLayout.LayoutParams(dp(46), dp(46)))

            val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            val tt = label("", 15f, UI.TEXT, true)
            tt.isSingleLine = true
            tt.ellipsize = android.text.TextUtils.TruncateAt.END
            val ar = label("", 12f, UI.MUTED)
            ar.isSingleLine = true
            ar.ellipsize = android.text.TextUtils.TruncateAt.END
            col.addView(tt)
            col.addView(ar)
            val lp = LinearLayout.LayoutParams(0, -2, 1f)
            lp.leftMargin = dp(12)
            row.addView(col, lp)
            return Holder(row, tt, ar)
        }
    }
}
