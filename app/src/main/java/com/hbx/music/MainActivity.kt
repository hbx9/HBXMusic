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
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView

class MainActivity : Activity() {

    private var all: List<Player.Track> = emptyList()
    private var shown: List<Player.Track> = emptyList()
    private var loaded = false
    private var tabFav = false
    private var query = ""

    private lateinit var adapter: TrackAdapter
    private lateinit var empty: TextView
    private lateinit var subtitle: TextView
    private lateinit var tabSongs: TextView
    private lateinit var tabFavs: TextView
    private lateinit var mini: LinearLayout
    private lateinit var miniTitle: TextView
    private lateinit var miniArtist: TextView
    private lateinit var miniArt: ImageView
    private lateinit var miniProg: ProgressBar
    private lateinit var btnPlay: ImageButton
    private var miniArtId = -1L

    private var taps = 0
    private var lastTap = 0L

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            updateProgress()
            handler.postDelayed(this, 500)
        }
    }
    private val changed: () -> Unit = { refreshMini() }

    private class Holder(
        val root: LinearLayout,
        val art: ImageView,
        val title: TextView,
        val artist: TextView,
        val heart: ImageView
    ) {
        var id = -1L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Player.init(this)
        buildUi()
        ensurePerms()
    }

    private fun openVault() {
        startActivity(Intent(this, CalculatorActivity::class.java).putExtra("from_music", true))
    }

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.background = screenBg()

        // ---- Header: logo (secret: tap 3 times quickly) + title + shuffle-all ----
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(18), dp(18), dp(14), dp(8))

        val logo = ImageView(this)
        logo.setImageResource(R.drawable.logo)
        logo.scaleType = ImageView.ScaleType.CENTER_CROP
        logo.roundClip(dp(13).toFloat())
        logo.setOnClickListener { v ->
            val now = SystemClock.uptimeMillis()
            taps = if (now - lastTap < 550) taps + 1 else 1
            lastTap = now
            if (taps >= 3) {
                taps = 0
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                openVault()
            }
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(50), dp(50)))

        val titleCol = LinearLayout(this)
        titleCol.orientation = LinearLayout.VERTICAL
        val title = label("HBX Music", 24f, UI.TEXT, true)
        title.paint.shader = LinearGradient(
            0f, 0f, title.paint.measureText("HBX Music"), 0f,
            UI.TEXT, UI.ACCENT, Shader.TileMode.CLAMP
        )
        subtitle = label("", 12f, UI.MUTED)
        val titleRow = LinearLayout(this)
        titleRow.orientation = LinearLayout.HORIZONTAL
        titleRow.gravity = Gravity.CENTER_VERTICAL
        titleRow.addView(title)
        val badge = goldBadge("PREMIUM")
        val blp = LinearLayout.LayoutParams(-2, -2)
        blp.leftMargin = dp(8)
        titleRow.addView(badge, blp)
        titleCol.addView(titleRow)
        titleCol.addView(subtitle)
        val tlp = LinearLayout.LayoutParams(0, -2, 1f)
        tlp.leftMargin = dp(12)
        header.addView(titleCol, tlp)

        val shuf = iconBtn(R.drawable.ic_shuffle, Color.WHITE, 46)
        shuf.background = circleGrad()
        shuf.setOnClickListener {
            val src = if (shown.isNotEmpty()) shown else all
            Player.playShuffled(this@MainActivity, src)
        }
        val homeBtn = iconBtn(R.drawable.ic_home, UI.GOLD, 44)
        homeBtn.setOnClickListener {
            startActivity(Intent(this, LauncherActivity::class.java))
        }
        header.addView(homeBtn)
        header.addView(shuf)
        root.addView(header)

        // ---- Search ----
        val search = EditText(this)
        search.hint = "Gaan ba artist khojo"
        search.setHintTextColor(UI.MUTED)
        search.setTextColor(UI.TEXT)
        search.textSize = 15f
        search.inputType = InputType.TYPE_CLASS_TEXT
        search.imeOptions = EditorInfo.IME_ACTION_SEARCH
        search.isSingleLine = true
        search.background = glassCard(dp(24).toFloat())
        search.setPadding(dp(18), dp(10), dp(18), dp(10))
        val sp = LinearLayout.LayoutParams(-1, -2)
        sp.setMargins(dp(16), dp(8), dp(16), dp(6))
        root.addView(search, sp)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                query = s?.toString().orEmpty()
                applyFilter()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        // Secret code: type it in search and press the search key
        search.setOnEditorActionListener { v, _, _ ->
            if (v.text.toString().trim() == "#hbxvault") {
                search.setText("")
                openVault()
            }
            false
        }

        // ---- Tabs ----
        val tabs = LinearLayout(this)
        tabs.orientation = LinearLayout.HORIZONTAL
        tabs.setPadding(dp(16), dp(4), dp(16), dp(4))
        tabSongs = chip("Songs", true)
        tabFavs = chip("♥ Favorites", false)
        tabSongs.setOnClickListener { selectTab(false) }
        tabFavs.setOnClickListener { selectTab(true) }
        val cl = LinearLayout.LayoutParams(-2, -2)
        cl.rightMargin = dp(8)
        tabs.gravity = Gravity.CENTER_VERTICAL
        tabs.addView(tabSongs, LinearLayout.LayoutParams(cl))
        tabs.addView(tabFavs)
        tabs.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val playAll = goldButton("▶  Play all")
        playAll.setOnClickListener {
            if (shown.isNotEmpty()) {
                Player.tracks = shown
                Player.play(this@MainActivity, 0)
            }
        }
        tabs.addView(playAll)
        root.addView(tabs)

        // ---- List ----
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
        empty.setPadding(dp(32), 0, dp(32), 0)
        frame.addView(empty, FrameLayout.LayoutParams(-1, -1))
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        // ---- Mini player ----
        mini = LinearLayout(this)
        mini.orientation = LinearLayout.VERTICAL
        mini.background = glassCard(dp(24).toFloat(), true)
        mini.setPadding(dp(12), dp(10), dp(8), dp(8))
        mini.visibility = View.GONE
        mini.setOnClickListener {
            startActivity(Intent(this@MainActivity, NowPlayingActivity::class.java))
        }
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        miniArt = ImageView(this)
        miniArt.background = grad(dp(12).toFloat())
        miniArt.roundClip(dp(12).toFloat())
        setArt(miniArt, null)
        row.addView(miniArt, LinearLayout.LayoutParams(dp(46), dp(46)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        miniTitle = label("", 15f, UI.TEXT, true)
        miniTitle.isSingleLine = true
        miniTitle.ellipsize = TextUtils.TruncateAt.END
        miniArtist = label("", 12f, UI.MUTED)
        miniArtist.isSingleLine = true
        miniArtist.ellipsize = TextUtils.TruncateAt.END
        col.addView(miniTitle)
        col.addView(miniArtist)
        val clp = LinearLayout.LayoutParams(0, -2, 1f)
        clp.leftMargin = dp(12)
        row.addView(col, clp)
        btnPlay = iconBtn(R.drawable.ic_play, Color.WHITE, 46)
        btnPlay.background = circleGrad()
        val next = iconBtn(R.drawable.ic_next, UI.TEXT)
        btnPlay.setOnClickListener { Player.toggle(this@MainActivity) }
        next.setOnClickListener { Player.next(this@MainActivity) }
        row.addView(btnPlay)
        row.addView(next)
        mini.addView(row)
        miniProg = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        miniProg.progressTintList = ColorStateList.valueOf(UI.ACCENT)
        miniProg.progressBackgroundTintList = ColorStateList.valueOf(0x33FFFFFF)
        val plp = LinearLayout.LayoutParams(-1, dp(3))
        plp.setMargins(0, dp(8), dp(4), dp(2))
        mini.addView(miniProg, plp)
        val mlp = LinearLayout.LayoutParams(-1, -2)
        mlp.setMargins(dp(12), dp(4), dp(12), dp(12))
        root.addView(mini, mlp)

        setContentView(root)
    }

    private fun selectTab(fav: Boolean) {
        tabFav = fav
        tabSongs.style(!fav)
        tabFavs.style(fav)
        applyFilter()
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
                loaded = true
                applyFilter()
            }
        }.start()
    }

    private fun applyFilter() {
        var l: List<Player.Track> = all
        if (tabFav) l = l.filter { Player.isFav(it.id) }
        if (query.isNotBlank()) {
            l = l.filter { it.title.contains(query, true) || it.artist.contains(query, true) }
        }
        shown = l
        adapter.notifyDataSetChanged()
        subtitle.text = if (loaded) "${all.size} songs" else ""
        if (!loaded) {
            empty.text = "Gaan khujhchi..."
            empty.visibility = View.VISIBLE
        } else {
            empty.text = if (tabFav && all.isNotEmpty() && l.isEmpty())
                "Kono favorite nai.\nGaan er ♡ chape add koro"
            else "Kono gaan paoa jai nai"
            empty.visibility = if (l.isEmpty()) View.VISIBLE else View.GONE
        }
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
            if (miniArtId != t.id) {
                miniArtId = t.id
                setArt(miniArt, null)
                Art.load(this, t, 160) { b ->
                    if (Player.current?.id == t.id) setArt(miniArt, b)
                }
            }
        }
        if (tabFav) applyFilter() else adapter.notifyDataSetChanged()
    }

    private fun updateProgress() {
        if (Player.current == null) return
        miniProg.max = Player.duration
        miniProg.progress = Player.position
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
            h.id = t.id
            h.title.text = t.title
            h.artist.text = t.artist
            val cur = Player.current?.id == t.id
            h.title.setTextColor(if (cur) UI.ACCENT else UI.TEXT)
            h.root.background = glassCard(dp(18).toFloat(), cur)
            val fav = Player.isFav(t.id)
            h.heart.setImageResource(if (fav) R.drawable.ic_heart else R.drawable.ic_heart_o)
            h.heart.setColorFilter(if (fav) UI.ACCENT else UI.MUTED)
            h.heart.setOnClickListener { Player.toggleFav(this@MainActivity, t.id) }
            setArt(h.art, null)
            Art.load(this@MainActivity, t, 128) { b ->
                if (h.id == t.id) setArt(h.art, b)
            }
            return v
        }

        private fun buildRow(): Holder {
            val row = LinearLayout(this@MainActivity)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(10), dp(10), dp(6), dp(10))

            val art = ImageView(this@MainActivity)
            art.background = grad(dp(14).toFloat())
            art.roundClip(dp(14).toFloat())
            row.addView(art, LinearLayout.LayoutParams(dp(52), dp(52)))

            val col = LinearLayout(this@MainActivity)
            col.orientation = LinearLayout.VERTICAL
            val tt = label("", 15f, UI.TEXT, true)
            tt.isSingleLine = true
            tt.ellipsize = TextUtils.TruncateAt.END
            val ar = label("", 12f, UI.MUTED)
            ar.isSingleLine = true
            ar.ellipsize = TextUtils.TruncateAt.END
            col.addView(tt)
            col.addView(ar)
            val lp = LinearLayout.LayoutParams(0, -2, 1f)
            lp.leftMargin = dp(12)
            row.addView(col, lp)

            val heart = ImageView(this@MainActivity)
            heart.scaleType = ImageView.ScaleType.CENTER_INSIDE
            heart.setPadding(dp(11), dp(11), dp(11), dp(11))
            heart.isClickable = true
            row.addView(heart, LinearLayout.LayoutParams(dp(44), dp(44)))
            return Holder(row, art, tt, ar, heart)
        }
    }
}
