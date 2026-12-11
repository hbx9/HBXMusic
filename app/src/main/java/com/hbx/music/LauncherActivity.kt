package com.hbx.music

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.IOException

/**
 * HBX Launcher: home screen with wallpaper, app search, All Apps / Hidden Apps (PIN protected).
 * Hidden Apps = built-in private tools (Gallery, Files, Videos, Music, Calculator, Settings,
 * Browser, Trash) + any installed apps you choose to hide.
 */
open class LauncherActivity : Activity() {

    /** true when opened right after the PIN (hidden space); false when used as the phone home screen. */
    protected open val vaultMode: Boolean = false

    companion object {
        private const val REQ_WALL = 31
        private val WALLS = intArrayOf(
            R.drawable.wp_01, R.drawable.wp_02, R.drawable.wp_03,
            R.drawable.wp_04, R.drawable.wp_05, R.drawable.wp_06,
            R.drawable.wp_07, R.drawable.wp_08, R.drawable.wp_09
        )
        private const val GREY = 0xFFB9B9C2.toInt()
    }

    private class App(val label: String, val pkg: String, val cls: String, val icon: Drawable)
    private class Tool(val id: String, val label: String, val res: Int)
    private class Entry(val label: String, val icon: Drawable?, val res: Int, val tool: String?, val app: App?)
    private class VH(val root: View, val iv: ImageView, val name: TextView)

    private val tools = listOf(
        Tool("gallery", "Gallery", R.drawable.t_gallery),
        Tool("files", "Files", R.drawable.t_files),
        Tool("videos", "Videos", R.drawable.t_videos),
        Tool("music", "Music", R.drawable.t_music),
        Tool("calc", "Calculator", R.drawable.t_calc),
        Tool("settings", "Settings", R.drawable.t_settings),
        Tool("browser", "HBX Browser", R.drawable.t_browser),
        Tool("trash", "Trash", R.drawable.t_trash),
        Tool("player", "HBX Player", R.drawable.logo)
    )

    private var apps: List<App> = emptyList()
    private var shown: List<Entry> = emptyList()
    private var hiddenPkgs: Set<String> = emptySet()
    private var tab = 0
    private var query = ""
    private var listMode = false
    private var hiddenOpen = false
    private var launching = false

    private lateinit var wall: ImageView
    private lateinit var dimView: View
    private lateinit var content: LinearLayout
    private lateinit var search: EditText
    private lateinit var grid: GridView
    private lateinit var empty: TextView
    private lateinit var tabAllT: TextView
    private lateinit var tabAllU: View
    private lateinit var tabHidT: TextView
    private lateinit var tabHidU: View
    private var adapter: Adapter? = null

    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            loadApps()
        }
    }

    private fun sp() = getSharedPreferences("hbx_launcher", MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (vaultMode) {
            if (!Vault.unlocked) {
                finish()
                return
            }
            window.setFlags(
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE
            )
            hiddenOpen = true
            tab = 1
            Vault.closeHome = false
        }
        setupWindow()
        hiddenPkgs = HashSet<String>(sp().getStringSet("hidden", emptySet()) ?: emptySet())
        listMode = sp().getBoolean("list", false)
        build()
        applyWallpaper()
        refreshAll()
        loadApps()
        try {
            val f = IntentFilter()
            f.addAction(Intent.ACTION_PACKAGE_ADDED)
            f.addAction(Intent.ACTION_PACKAGE_REMOVED)
            f.addAction(Intent.ACTION_PACKAGE_CHANGED)
            f.addDataScheme("package")
            registerReceiver(pkgReceiver, f)
        } catch (e: Exception) { }
    }

    @Suppress("DEPRECATION")
    private fun setupWindow() {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    @Suppress("DEPRECATION")
    private fun applyInsets(ins: WindowInsets) {
        content.setPadding(0, ins.systemWindowInsetTop, 0, ins.systemWindowInsetBottom)
    }

    // ---------------- UI ----------------

    private fun tileBg(): GradientDrawable {
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF22090F.toInt(), 0xFF0A0306.toInt()))
        g.cornerRadius = dp(19).toFloat()
        g.setStroke(dp(1) + 1, 0xFF7A1F2E.toInt())
        return g
    }

    private fun build() {
        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        wall = ImageView(this)
        wall.scaleType = ImageView.ScaleType.CENTER_CROP
        root.addView(wall, FrameLayout.LayoutParams(-1, -1))

        val scrim = View(this)
        scrim.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x00000000, 0x33000000, 0xE6000000.toInt())
        )
        root.addView(scrim, FrameLayout.LayoutParams(-1, -1))

        dimView = View(this)
        dimView.setBackgroundColor(Color.BLACK)
        root.addView(dimView, FrameLayout.LayoutParams(-1, -1))

        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        root.addView(content, FrameLayout.LayoutParams(-1, -1))
        content.addView(View(this), LinearLayout.LayoutParams(-1, 0, 0.34f))

        val block = LinearLayout(this)
        block.orientation = LinearLayout.VERTICAL
        content.addView(block, LinearLayout.LayoutParams(-1, 0, 0.66f))

        // ---- search bar ----
        val sbar = LinearLayout(this)
        sbar.orientation = LinearLayout.HORIZONTAL
        sbar.gravity = Gravity.CENTER_VERTICAL
        sbar.setPadding(dp(18), 0, dp(6), 0)
        val bg = GradientDrawable()
        bg.setColor(0xB3080406.toInt())
        bg.cornerRadius = dp(28).toFloat()
        bg.setStroke(dp(1), 0x66FFFFFF)
        sbar.background = bg
        val sIcon = ImageView(this)
        sIcon.setImageResource(R.drawable.ic_search)
        sIcon.setColorFilter(0xFFDDDDDD.toInt())
        sbar.addView(sIcon, LinearLayout.LayoutParams(dp(24), dp(24)))
        search = EditText(this)
        search.hint = "Search apps..."
        search.setHintTextColor(0xFF9A9AA2.toInt())
        search.setTextColor(Color.WHITE)
        search.textSize = 16f
        search.isSingleLine = true
        search.background = null
        search.setPadding(dp(14), 0, dp(8), 0)
        search.inputType = InputType.TYPE_CLASS_TEXT
        search.imeOptions = EditorInfo.IME_ACTION_SEARCH
        search.setOnEditorActionListener { _, _, _ -> hideKeyboard(); true }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                query = s?.toString().orEmpty()
                refreshAll()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        sbar.addView(search, LinearLayout.LayoutParams(0, -1, 1f))
        val more = label("⋮", 26f, Color.WHITE, true)
        more.gravity = Gravity.CENTER
        more.isClickable = true
        more.setOnClickListener { menu() }
        sbar.addView(more, LinearLayout.LayoutParams(dp(44), dp(44)))
        val slp = LinearLayout.LayoutParams(-1, dp(54))
        slp.setMargins(dp(18), 0, dp(18), 0)
        block.addView(sbar, slp)

        // ---- tabs ----
        val tabs = LinearLayout(this)
        tabs.orientation = LinearLayout.HORIZONTAL
        tabs.gravity = Gravity.CENTER_VERTICAL
        tabs.setPadding(dp(22), dp(14), dp(22), dp(4))

        tabAllT = label("All Apps", 17f, GREY)
        tabAllU = View(this)
        tabAllU.setBackgroundColor(UI.RED)
        tabHidT = label("Hidden Apps", 17f, GREY)
        tabHidU = View(this)
        tabHidU.setBackgroundColor(UI.RED)
        tabs.addView(tabColumn(tabAllT, tabAllU) { showAll() })
        val gapLp = LinearLayout.LayoutParams(dp(26), 1)
        tabs.addView(View(this), gapLp)
        tabs.addView(tabColumn(tabHidT, tabHidU) { showHidden() })
        tabs.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val toggle = ImageView(this)
        toggle.setImageResource(R.drawable.ic_apps)
        toggle.setColorFilter(0xFFE6E6EA.toInt())
        toggle.setPadding(dp(4), dp(4), dp(4), dp(4))
        toggle.isClickable = true
        toggle.setOnClickListener { toggleMode() }
        tabs.addView(toggle, LinearLayout.LayoutParams(dp(34), dp(34)))
        block.addView(tabs, LinearLayout.LayoutParams(-1, -2))

        // ---- grid ----
        val frame = FrameLayout(this)
        grid = GridView(this)
        grid.numColumns = if (listMode) 1 else 4
        grid.verticalSpacing = dp(10)
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.selector = ColorDrawable(Color.TRANSPARENT)
        grid.overScrollMode = View.OVER_SCROLL_NEVER
        grid.isVerticalScrollBarEnabled = false
        grid.setPadding(dp(12), dp(14), dp(12), dp(8))
        grid.clipToPadding = false
        val ad = Adapter()
        adapter = ad
        grid.adapter = ad
        grid.setOnItemClickListener { _, _, pos, _ ->
            shown.getOrNull(pos)?.let { onOpen(it) }
        }
        grid.setOnItemLongClickListener { _, _, pos, _ ->
            shown.getOrNull(pos)?.let { onMenu(it) }
            true
        }
        frame.addView(grid, FrameLayout.LayoutParams(-1, -1))
        empty = label("Kono app paoa jai nai", 14f, GREY)
        empty.gravity = Gravity.CENTER
        empty.visibility = View.GONE
        frame.addView(empty, FrameLayout.LayoutParams(-1, -1))
        block.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        // ---- bottom pill ----
        val pill = LinearLayout(this)
        pill.orientation = LinearLayout.HORIZONTAL
        pill.gravity = Gravity.CENTER_VERTICAL
        pill.setPadding(dp(18), 0, dp(14), 0)
        val pbg = GradientDrawable()
        pbg.setColor(0xCC0A0508.toInt())
        pbg.cornerRadius = dp(28).toFloat()
        pbg.setStroke(dp(1) + 1, UI.RED)
        pill.background = pbg
        pill.isClickable = true
        pill.setOnClickListener { showHidden() }
        val eye = ImageView(this)
        eye.setImageResource(R.drawable.ic_eye_off)
        eye.setColorFilter(UI.RED)
        pill.addView(eye, LinearLayout.LayoutParams(dp(30), dp(30)))
        val pt = label("Hidden Apps", 17f, Color.WHITE)
        pt.gravity = Gravity.CENTER
        pill.addView(pt, LinearLayout.LayoutParams(0, -2, 1f))
        val chev = ImageView(this)
        chev.setImageResource(R.drawable.ic_chev)
        chev.setColorFilter(Color.WHITE)
        pill.addView(chev, LinearLayout.LayoutParams(dp(26), dp(26)))
        val plp = LinearLayout.LayoutParams(dp(300), dp(54))
        plp.gravity = Gravity.CENTER_HORIZONTAL
        plp.topMargin = dp(6)
        block.addView(pill, plp)

        // ---- bottom nav ----
        val nav = LinearLayout(this)
        nav.orientation = LinearLayout.HORIZONTAL
        nav.gravity = Gravity.CENTER_VERTICAL
        nav.addView(navItem(R.drawable.ic_apps, GREY, false) { showAll() }, LinearLayout.LayoutParams(0, -2, 1f))
        nav.addView(navItem(R.drawable.ic_home, UI.RED, true) { goHome() }, LinearLayout.LayoutParams(0, -2, 1f))
        nav.addView(navItem(R.drawable.ic_shield, GREY, false) { showHidden() }, LinearLayout.LayoutParams(0, -2, 1f))
        val nlp = LinearLayout.LayoutParams(-1, -2)
        nlp.topMargin = dp(8)
        nlp.bottomMargin = dp(4)
        block.addView(nav, nlp)

        setContentView(root)
        root.setOnApplyWindowInsetsListener { _, ins ->
            applyInsets(ins)
            ins
        }
    }

    private fun tabColumn(t: TextView, u: View, onClick: () -> Unit): View {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.gravity = Gravity.CENTER_HORIZONTAL
        c.isClickable = true
        c.setOnClickListener { onClick() }
        t.setPadding(dp(4), dp(8), dp(4), dp(6))
        c.addView(t, LinearLayout.LayoutParams(-2, -2))
        c.addView(u, LinearLayout.LayoutParams(-1, dp(2) + 1))
        return c
    }

    private fun navItem(res: Int, tint: Int, underline: Boolean, onClick: () -> Unit): View {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.gravity = Gravity.CENTER_HORIZONTAL
        c.isClickable = true
        c.setOnClickListener { onClick() }
        val iv = ImageView(this)
        iv.setImageResource(res)
        iv.setColorFilter(tint)
        iv.setPadding(dp(3), dp(3), dp(3), dp(3))
        c.addView(iv, LinearLayout.LayoutParams(dp(34), dp(34)))
        val u = View(this)
        if (underline) u.setBackgroundColor(UI.RED)
        val ulp = LinearLayout.LayoutParams(dp(120), dp(2))
        ulp.topMargin = dp(8)
        c.addView(u, ulp)
        return c
    }

    private fun hideKeyboard() {
        try {
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(search.windowToken, 0)
            search.clearFocus()
        } catch (e: Exception) { }
    }

    // ---------------- grid adapter ----------------

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int): Any = shown[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (listMode) 1 else 0

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val h: VH
            val v: View
            if (convertView == null) {
                h = if (listMode) buildList() else buildGrid()
                v = h.root
                v.tag = h
            } else {
                v = convertView
                h = convertView.tag as VH
            }
            val e = shown[position]
            h.name.text = e.label
            val pad = if (e.icon != null) (if (listMode) dp(7) else dp(9)) else (if (listMode) dp(11) else dp(15))
            h.iv.setPadding(pad, pad, pad, pad)
            if (e.icon != null) h.iv.setImageDrawable(e.icon) else h.iv.setImageResource(e.res)
            return v
        }
    }

    private fun buildGrid(): VH {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER_HORIZONTAL
        root.setPadding(0, dp(4), 0, dp(6))
        val iv = ImageView(this)
        iv.background = tileBg()
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        root.addView(iv, LinearLayout.LayoutParams(dp(64), dp(64)))
        val name = label("", 12.5f, Color.WHITE)
        name.gravity = Gravity.CENTER
        name.isSingleLine = true
        name.ellipsize = TextUtils.TruncateAt.END
        name.setShadowLayer(5f, 0f, 1f, Color.BLACK)
        val nlp = LinearLayout.LayoutParams(-1, -2)
        nlp.topMargin = dp(7)
        nlp.setMargins(dp(2), dp(7), dp(2), 0)
        root.addView(name, nlp)
        return VH(root, iv, name)
    }

    private fun buildList(): VH {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.HORIZONTAL
        root.gravity = Gravity.CENTER_VERTICAL
        root.setPadding(dp(8), dp(4), dp(8), dp(4))
        val iv = ImageView(this)
        iv.background = tileBg()
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        root.addView(iv, LinearLayout.LayoutParams(dp(50), dp(50)))
        val name = label("", 16f, Color.WHITE)
        name.isSingleLine = true
        name.ellipsize = TextUtils.TruncateAt.END
        name.setShadowLayer(5f, 0f, 1f, Color.BLACK)
        val nlp = LinearLayout.LayoutParams(0, -2, 1f)
        nlp.leftMargin = dp(16)
        root.addView(name, nlp)
        return VH(root, iv, name)
    }

    // ---------------- data ----------------

    private fun loadApps() {
        Thread {
            val pm = packageManager
            val list = ArrayList<App>()
            try {
                val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                for (ri in pm.queryIntentActivities(q, 0)) {
                    val ai = ri.activityInfo ?: continue
                    list.add(App(ri.loadLabel(pm).toString(), ai.packageName, ai.name, ri.loadIcon(pm)))
                }
            } catch (e: Exception) { }
            list.sortBy { it.label.lowercase() }
            runOnUiThread {
                apps = list
                refreshAll()
            }
        }.start()
    }

    private fun entries(): List<Entry> {
        val q = query.trim()
        val out = ArrayList<Entry>()
        if (tab == 1) {
            for (t in tools) {
                if (q.isEmpty() || t.label.contains(q, true)) out.add(Entry(t.label, null, t.res, t.id, null))
            }
            for (a in apps) {
                if (hiddenPkgs.contains(a.pkg) && (q.isEmpty() || a.label.contains(q, true))) {
                    out.add(Entry(a.label, a.icon, 0, null, a))
                }
            }
        } else {
            for (a in apps) {
                if (!hiddenPkgs.contains(a.pkg) && (q.isEmpty() || a.label.contains(q, true))) {
                    out.add(Entry(a.label, a.icon, 0, null, a))
                }
            }
        }
        return out
    }

    private fun refreshAll() {
        shown = entries()
        tabAllT.setTextColor(if (tab == 0) UI.RED else GREY)
        tabAllT.typeface = if (tab == 0) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
        tabAllU.visibility = if (tab == 0) View.VISIBLE else View.INVISIBLE
        tabHidT.setTextColor(if (tab == 1) UI.RED else GREY)
        tabHidT.typeface = if (tab == 1) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
        tabHidU.visibility = if (tab == 1) View.VISIBLE else View.INVISIBLE
        adapter?.notifyDataSetChanged()
        empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showAll() {
        tab = 0
        refreshAll()
    }

    private fun showHidden() {
        if (hiddenOpen) {
            tab = 1
            refreshAll()
            return
        }
        hideKeyboard()
        PinUi.gate(this) {
            hiddenOpen = true
            tab = 1
            refreshAll()
        }
    }

    private fun goHome() {
        search.setText("")
        hideKeyboard()
        grid.smoothScrollToPosition(0)
    }

    private fun lockHidden() {
        hiddenOpen = false
    }

    private fun toggleMode() {
        listMode = !listMode
        sp().edit().putBoolean("list", listMode).apply()
        grid.numColumns = if (listMode) 1 else 4
        val ad = Adapter()
        adapter = ad
        grid.adapter = ad
        refreshAll()
    }

    // ---------------- open / menus ----------------

    private fun onOpen(e: Entry) {
        val t = e.tool
        if (t != null) openTool(t) else e.app?.let { launchApp(it) }
    }

    private fun launchApp(a: App) {
        val i = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(a.pkg, a.cls))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(i)
        } catch (e: Exception) {
            toast("Open kora gelo na")
        }
    }

    private fun openTool(id: String) {
        Vault.unlocked = true
        launching = true
        try {
            when (id) {
                "gallery" -> startActivity(
                    Intent(this, VaultActivity::class.java).putExtra("filter", 1).putExtra("title", "Gallery")
                )
                "files" -> startActivity(
                    Intent(this, VaultActivity::class.java).putExtra("filter", 4).putExtra("title", "Files")
                )
                "videos" -> startActivity(
                    Intent(this, VaultActivity::class.java).putExtra("filter", 2).putExtra("title", "Videos")
                )
                "trash" -> startActivity(
                    Intent(this, VaultActivity::class.java).putExtra("trash", true).putExtra("title", "Trash")
                )
                "browser" -> startActivity(Intent(this, BrowserActivity::class.java))
                "music" -> startActivity(
                    Intent(this, VaultActivity::class.java).putExtra("filter", 3).putExtra("title", "Music")
                )
                "player" -> startActivity(Intent(this, MainActivity::class.java))
                "calc" -> startActivity(Intent(this, CalculatorActivity::class.java))
                "settings" -> {
                    launching = false
                    settingsDialog()
                }
            }
        } catch (e: Exception) {
            launching = false
            toast("Open kora gelo na")
        }
    }

    private fun onMenu(e: Entry) {
        val a = e.app ?: return
        val hidden = hiddenPkgs.contains(a.pkg)
        val opts = arrayOf(if (hidden) "Unhide app" else "Hide app", "App info", "Uninstall")
        show(
            AlertDialog.Builder(this)
                .setTitle(a.label)
                .setItems(opts) { _, w ->
                    when (w) {
                        0 -> toggleHidden(a.pkg)
                        1 -> externalIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg)))
                        2 -> externalIntent(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg)))
                        else -> {
                        }
                    }
                }
        )
    }

    private fun externalIntent(i: Intent) {
        launching = true
        try {
            startActivity(i)
        } catch (e: Exception) {
            launching = false
            toast("Open kora gelo na")
        }
    }

    private fun toggleHidden(pkg: String) {
        val s = HashSet<String>(hiddenPkgs)
        val nowHidden = s.add(pkg)
        if (!nowHidden) s.remove(pkg)
        hiddenPkgs = s
        sp().edit().putStringSet("hidden", HashSet<String>(s)).apply()
        refreshAll()
        toast(if (nowHidden) "Hidden Apps e gelo" else "Unhide holo")
    }

    private fun menu() {
        val items = ArrayList<String>()
        items.add("Wallpaper")
        items.add(if (listMode) "Grid view" else "List view")
        items.add("Make default launcher")
        if (vaultMode) items.add("Lock & exit") else if (hiddenOpen) items.add("Lock hidden apps")
        show(
            AlertDialog.Builder(this)
                .setItems(items.toTypedArray()) { _, w ->
                    when (items[w]) {
                        "Wallpaper" -> wallpaperDialog()
                        "Grid view", "List view" -> toggleMode()
                        "Make default launcher" -> {
                            launching = true
                            askDefaultLauncher()
                        }
                        "Lock hidden apps" -> {
                            lockHidden()
                            showAll()
                        }
                        "Lock & exit" -> {
                            Vault.unlocked = false
                            finish()
                        }
                        else -> {
                        }
                    }
                }
        )
    }

    private fun settingsDialog() {
        val calc = Disguise.isCalc(this)
        val items = arrayOf(
            "Wallpaper",
            "Change PIN",
            if (calc) "App icon: Calculator (tap to show HBX Musix)" else "Hide app icon as Calculator",
            "Make default launcher",
            "Unhide all apps"
        )
        show(
            AlertDialog.Builder(this)
                .setTitle("Settings")
                .setItems(items) { _, w ->
                    when (w) {
                        0 -> wallpaperDialog()
                        1 -> PinUi.change(this)
                        2 -> {
                            try {
                                Disguise.set(this, !calc)
                                toast(if (calc) "Icon: HBX Musix" else "Icon: Calculator (kichu second lagte pare)")
                            } catch (e: Exception) {
                                toast("Icon bodlano gelo na")
                            }
                        }
                        3 -> {
                            launching = true
                            askDefaultLauncher()
                        }
                        4 -> {
                            hiddenPkgs = HashSet<String>()
                            sp().edit().remove("hidden").apply()
                            refreshAll()
                            toast("Sob app unhide holo")
                        }
                        else -> {
                        }
                    }
                }
        )
    }

    private fun show(b: AlertDialog.Builder): AlertDialog {
        val d = b.create()
        val g = GradientDrawable()
        g.setColor(0xFF120709.toInt())
        g.cornerRadius = dp(22).toFloat()
        g.setStroke(dp(1), 0x66FF1A35)
        d.window?.setBackgroundDrawable(g)
        d.show()
        return d
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---------------- wallpaper ----------------

    private fun applyWallpaper() {
        val p = sp()
        val w = p.getString("wall", "res:2") ?: "res:2"
        var set = false
        if (w == "custom") {
            val f = File(filesDir, "wall.jpg")
            if (f.exists()) {
                val b = try { BitmapFactory.decodeFile(f.absolutePath) } catch (e: Throwable) { null }
                if (b != null) {
                    wall.setImageBitmap(b)
                    set = true
                }
            }
        }
        if (!set) {
            val idx = (w.substringAfter("res:", "2").toIntOrNull() ?: 2).coerceIn(1, WALLS.size)
            wall.setImageResource(WALLS[idx - 1])
        }
        dimView.alpha = p.getInt("dim", 25) / 100f
    }

    private fun thumb(key: String, w: Int): Bitmap? {
        return try {
            val o = BitmapFactory.Options()
            o.inSampleSize = 4
            if (key == "custom") {
                BitmapFactory.decodeFile(File(filesDir, "wall.jpg").absolutePath, o)
            } else {
                val idx = (key.substringAfter("res:", "1").toIntOrNull() ?: 1).coerceIn(1, WALLS.size)
                BitmapFactory.decodeResource(resources, WALLS[idx - 1], o)
            }
        } catch (e: Throwable) {
            null
        }
    }

    private fun wallpaperDialog() {
        val sc = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(14), dp(10), dp(14), dp(8))
        sc.addView(col)

        val keys = ArrayList<String>()
        keys.add("pick")
        if (File(filesDir, "wall.jpg").exists()) keys.add("custom")
        for (i in 1..WALLS.size) keys.add("res:$i")

        val tw = (resources.displayMetrics.widthPixels - dp(100)) / 3
        val th = tw * 16 / 10
        val frames = ArrayList<Pair<String, FrameLayout>>()

        fun highlight() {
            val cur = sp().getString("wall", "res:2") ?: "res:2"
            for ((k, fr) in frames) {
                if (k == cur) {
                    val g = GradientDrawable()
                    g.setColor(Color.TRANSPARENT)
                    g.cornerRadius = dp(12).toFloat()
                    g.setStroke(dp(2), UI.RED)
                    fr.background = g
                } else {
                    fr.background = null
                }
            }
        }

        var row: LinearLayout? = null
        for ((idx, key) in keys.withIndex()) {
            if (idx % 3 == 0) {
                val r = LinearLayout(this)
                r.orientation = LinearLayout.HORIZONTAL
                col.addView(r)
                row = r
            }
            val fr = FrameLayout(this)
            fr.setPadding(dp(3), dp(3), dp(3), dp(3))
            if (key == "pick") {
                val t = label("+\nGallery", 13f, Color.WHITE, true)
                t.gravity = Gravity.CENTER
                t.background = rounded(0xFF1D0C12.toInt(), dp(10).toFloat())
                t.setOnClickListener { pickCustom() }
                fr.addView(t, FrameLayout.LayoutParams(-1, -1))
            } else {
                val iv = ImageView(this)
                iv.scaleType = ImageView.ScaleType.CENTER_CROP
                iv.roundClip(dp(10).toFloat())
                val b = thumb(key, tw)
                if (b != null) iv.setImageBitmap(b)
                iv.setOnClickListener {
                    sp().edit().putString("wall", key).apply()
                    applyWallpaper()
                    highlight()
                }
                fr.addView(iv, FrameLayout.LayoutParams(-1, -1))
                frames.add(Pair(key, fr))
            }
            row?.addView(fr, LinearLayout.LayoutParams(tw + dp(6), th + dp(6)))
        }
        highlight()

        val dimLabel = label("Dim (background kalo kora)", 12f, GREY)
        dimLabel.setPadding(dp(4), dp(14), 0, 0)
        col.addView(dimLabel)
        val seek = SeekBar(this)
        seek.max = 70
        seek.progress = sp().getInt("dim", 25)
        seek.progressTintList = ColorStateList.valueOf(UI.RED)
        seek.thumbTintList = ColorStateList.valueOf(UI.RED)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) {
                    sp().edit().putInt("dim", p).apply()
                    dimView.alpha = p / 100f
                }
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        col.addView(seek, LinearLayout.LayoutParams(-1, -2))

        show(
            AlertDialog.Builder(this)
                .setTitle("Wallpaper")
                .setView(sc)
                .setPositiveButton("Done", null)
        )
    }

    @Suppress("DEPRECATION")
    private fun pickCustom() {
        launching = true
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "image/*"
        try {
            startActivityForResult(i, REQ_WALL)
        } catch (e: Exception) {
            launching = false
            toast("Gallery khola gelo na")
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_WALL && resultCode == RESULT_OK) {
            data?.data?.let { saveCustom(it) }
        }
    }

    private fun saveCustom(u: Uri) {
        Thread {
            try {
                val o = BitmapFactory.Options()
                o.inJustDecodeBounds = true
                contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
                var s = 1
                while (o.outWidth / (s * 2) >= 1600 || o.outHeight / (s * 2) >= 1600) s *= 2
                val opts = BitmapFactory.Options()
                opts.inSampleSize = s
                val bmp = contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, opts) }
                    ?: throw IOException("decode failed")
                val deg = try {
                    contentResolver.openInputStream(u)?.use { ins ->
                        when (ExifInterface(ins).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                            ExifInterface.ORIENTATION_ROTATE_90 -> 90
                            ExifInterface.ORIENTATION_ROTATE_180 -> 180
                            ExifInterface.ORIENTATION_ROTATE_270 -> 270
                            else -> 0
                        }
                    } ?: 0
                } catch (e: Exception) {
                    0
                }
                val out = if (deg == 0) bmp else {
                    val m = Matrix()
                    m.postRotate(deg.toFloat())
                    Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                }
                File(filesDir, "wall.jpg").outputStream().use { fo ->
                    out.compress(Bitmap.CompressFormat.JPEG, 90, fo)
                }
                sp().edit().putString("wall", "custom").apply()
                runOnUiThread {
                    applyWallpaper()
                    toast("Wallpaper set holo")
                }
            } catch (e: Throwable) {
                runOnUiThread { toast("Wallpaper set kora gelo na") }
            }
        }.start()
    }

    // ---------------- lifecycle ----------------

    override fun onStart() {
        super.onStart()
        if (vaultMode && Vault.closeHome) {
            Vault.unlocked = false
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        launching = false
        if (tab == 1 && !hiddenOpen) {
            tab = 0
            refreshAll()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!launching) {
            lockHidden()
            if (vaultMode) {
                Vault.unlocked = false
                finish()
            }
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        lockHidden()
        tab = 0
        if (::search.isInitialized) {
            search.setText("")
            hideKeyboard()
        }
        refreshAll()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // A launcher never closes. Back only clears search / hidden view.
        if (query.isNotEmpty()) {
            search.setText("")
            hideKeyboard()
        } else if (vaultMode) {
            Vault.unlocked = false
            finish()
        } else if (tab == 1) {
            showAll()
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(pkgReceiver) } catch (e: Exception) { }
        super.onDestroy()
    }
}
