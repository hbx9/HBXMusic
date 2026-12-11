package com.hbx.music

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.format.Formatter
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

class VaultActivity : Activity() {

    private lateinit var root: FrameLayout
    private lateinit var body: FrameLayout
    private var busy = false
    private var items: List<Vault.Item> = emptyList()
    private var shownItems: List<Vault.Item> = emptyList()
    private var filterIdx = 0
    private var countView: TextView? = null
    private var adapter: ItemAdapter? = null
    private var emptyView: TextView? = null
    private var working: AlertDialog? = null
    private var trashMode = false
    private var screenTitle = "Private Vault"

    private val thumbs = LruCache<String, Bitmap>(80)
    private val pool = Executors.newFixedThreadPool(2)
    private val ui = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        val wallIv = ImageView(this)
        wallIv.scaleType = ImageView.ScaleType.CENTER_CROP
        val dimV = View(this)
        dimV.setBackgroundColor(Color.BLACK)
        Wallpaper.apply(this, wallIv, dimV)
        root.addView(wallIv, FrameLayout.LayoutParams(-1, -1))
        val scrim = View(this)
        scrim.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xCC000000.toInt(), 0xE6000000.toInt())
        )
        root.addView(scrim, FrameLayout.LayoutParams(-1, -1))
        root.addView(dimV, FrameLayout.LayoutParams(-1, -1))
        body = FrameLayout(this)
        root.addView(body, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        File(cacheDir, "open").deleteRecursively()
        filterIdx = intent.getIntExtra("filter", 0)
        trashMode = intent.getBooleanExtra("trash", false)
        screenTitle = intent.getStringExtra("title") ?: (if (trashMode) "Trash" else "Private Vault")
        Thread {
            try { Vault.purgeTrash(applicationContext, 30L * 24 * 3600 * 1000) } catch (e: Exception) { }
        }.start()
    }

    override fun onResume() {
        super.onResume()
        busy = false
        Vault.closeHome = false
        if (!Vault.unlocked) {
            finish()
            return
        }
        showMain()
    }

    override fun onStop() {
        super.onStop()
        if (!busy && !isChangingConfigurations) {
            Vault.unlocked = false
            thumbs.evictAll()
            finish()
        }
    }

    override fun onDestroy() {
        if (isFinishing) Vault.unlocked = false
        working?.dismiss()
        pool.shutdownNow()
        thumbs.evictAll()
        super.onDestroy()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun pinField(): EditText {
        val e = EditText(this)
        e.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        e.filters = arrayOf(InputFilter.LengthFilter(8))
        e.gravity = Gravity.CENTER
        e.textSize = 22f
        e.setTextColor(UI.TEXT)
        e.setHintTextColor(UI.MUTED)
        e.background = rounded(UI.CARD, dp(18).toFloat())
        e.setPadding(dp(16), dp(12), dp(16), dp(12))
        e.imeOptions = EditorInfo.IME_ACTION_DONE
        return e
    }

    // ---------------- Main vault screen ----------------

    private fun showMain() {
        body.removeAllViews()
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL

        // ---- header ----
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(dp(18), dp(16), dp(12), dp(8))

        val badge = ImageView(this)
        badge.setImageResource(R.drawable.ic_lock)
        badge.setColorFilter(0xFF2A1A00.toInt())
        badge.scaleType = ImageView.ScaleType.CENTER_INSIDE
        badge.setPadding(dp(11), dp(11), dp(11), dp(11))
        badge.background = goldCircle()
        head.addView(badge, LinearLayout.LayoutParams(dp(46), dp(46)))

        val titleCol = LinearLayout(this)
        titleCol.orientation = LinearLayout.VERTICAL
        titleCol.addView(label(screenTitle, 22f, UI.TEXT, true))
        val cv = label("", 12f, UI.MUTED)
        countView = cv
        titleCol.addView(cv)
        val tlp = LinearLayout.LayoutParams(0, -2, 1f)
        tlp.leftMargin = dp(12)
        head.addView(titleCol, tlp)

        val more = label("⋮", 26f, UI.TEXT, true)
        more.gravity = Gravity.CENTER
        more.isClickable = true
        more.setOnClickListener { settingsMenu() }
        head.addView(more, LinearLayout.LayoutParams(dp(42), dp(42)))
        val lock = softButton("Lock")
        lock.setOnClickListener { Vault.unlocked = false; finish() }
        head.addView(lock)
        col.addView(head)

        // ---- actions ----
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        actions.setPadding(dp(14), dp(2), dp(14), dp(8))
        if (trashMode) {
            val clear = softButton("Empty trash")
            clear.setOnClickListener {
                AlertDialog.Builder(this)
                    .setMessage("Trash er sob file permanently delete hobe. Thik ache?")
                    .setPositiveButton("Empty") { _, _ ->
                        Vault.emptyTrash(this)
                        thumbs.evictAll()
                        reload()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            actions.addView(clear, LinearLayout.LayoutParams(-1, -2))
        } else {
            val add = gradButton("Hide from phone")
            val browser = softButton("Browser")
            add.setOnClickListener { hideFlow() }
            browser.setOnClickListener {
                busy = true
                startActivity(Intent(this, BrowserActivity::class.java))
            }
            val a1 = LinearLayout.LayoutParams(0, -2, 1f)
            a1.rightMargin = dp(8)
            actions.addView(add, a1)
            actions.addView(browser, LinearLayout.LayoutParams(0, -2, 1f))
        }
        col.addView(actions)

        // ---- filter chips ----
        val names = arrayOf("All", "Photos", "Videos", "Audio", "Files")
        val chips = ArrayList<TextView>()
        val chipRow = LinearLayout(this)
        chipRow.orientation = LinearLayout.HORIZONTAL
        chipRow.setPadding(dp(14), dp(2), dp(14), dp(4))
        for (i in names.indices) {
            val c = chip(names[i], i == filterIdx)
            c.setOnClickListener {
                filterIdx = i
                for (j in chips.indices) chips[j].style(j == i)
                reload()
            }
            chips.add(c)
            val lp = LinearLayout.LayoutParams(-2, -2)
            lp.rightMargin = dp(8)
            chipRow.addView(c, lp)
        }
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        hs.addView(chipRow)
        col.addView(hs)

        // ---- list ----
        val frame = FrameLayout(this)
        val list = ListView(this)
        list.divider = null
        list.dividerHeight = dp(8)
        list.setPadding(dp(14), dp(8), dp(14), dp(14))
        list.clipToPadding = false
        list.selector = android.graphics.drawable.ColorDrawable(0)
        list.isVerticalScrollBarEnabled = false
        val a = ItemAdapter()
        adapter = a
        list.adapter = a
        list.setOnItemClickListener { _, _, pos, _ -> itemMenu(shownItems[pos]) }
        frame.addView(list, FrameLayout.LayoutParams(-1, -1))
        val e = label(if (trashMode) "Trash khali." else "Kichu hide kora nai.\n\"Hide from phone\" chape phone er file hide koro.", 14f, UI.MUTED)
        e.gravity = Gravity.CENTER
        e.setPadding(dp(32), 0, dp(32), 0)
        emptyView = e
        frame.addView(e, FrameLayout.LayoutParams(-1, -1))
        col.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        body.addView(col, FrameLayout.LayoutParams(-1, -1))
        reload()
    }

    private fun matchesFilter(m: String): Boolean = when (filterIdx) {
        1 -> m.startsWith("image/")
        2 -> m.startsWith("video/")
        3 -> m.startsWith("audio/")
        4 -> !(m.startsWith("image/") || m.startsWith("video/") || m.startsWith("audio/"))
        else -> true
    }

    private fun reload() {
        items = if (trashMode) Vault.trashed(this) else Vault.active(this)
        shownItems = items.filter { matchesFilter(it.mime) }
        adapter?.notifyDataSetChanged()
        emptyView?.visibility = if (shownItems.isEmpty()) View.VISIBLE else View.GONE
        val total = items.sumOf { it.size }
        countView?.text = "${items.size} files · " + Formatter.formatShortFileSize(this, total) +
            (if (trashMode) " · 30 din pore auto delete" else " · encrypted")
    }

    // ---------------- settings ----------------

    private fun calcIconOn(): Boolean =
        packageManager.getComponentEnabledSetting(ComponentName(this, "com.hbx.music.CalcAlias")) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    private fun setDisguise(calc: Boolean) {
        val pm = packageManager
        val calcC = ComponentName(this, "com.hbx.music.CalcAlias")
        val musicC = ComponentName(this, "com.hbx.music.MusicAlias")
        pm.setComponentEnabledSetting(
            if (calc) calcC else musicC,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
        )
        pm.setComponentEnabledSetting(
            if (calc) musicC else calcC,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP
        )
    }

    private fun settingsMenu() {
        val calc = calcIconOn()
        val opts = arrayOf(
            "Change PIN",
            if (calc) "App icon: Calculator (ON) - HBX Musix e ferao" else "Hide app icon as Calculator",
            "Open HBX Musix player"
        )
        AlertDialog.Builder(this)
            .setTitle("Vault settings")
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> changePin()
                    1 -> disguiseDialog(calc)
                    2 -> {
                        Vault.unlocked = false
                        startActivity(Intent(this, MainActivity::class.java))
                        finish()
                    }
                    else -> {
                    }
                }
            }
            .show()
    }

    private fun disguiseDialog(calcNow: Boolean) {
        val msg = if (calcNow)
            "Launcher icon abar HBX Musix hoye jabe."
        else
            "Launcher e app er icon + naam \"Calculator\" hoye jabe. Ota khulle ekta asol calculator dekhabe; " +
                "PIN likhe = chaple vault khulbe.\n\nMusic player khulte: vault e dhuke \"Open HBX Musix player\".\n\n" +
                "Note: phone Settings > Apps e asol naam (HBX Musix) dekha jabe. Launcher e icon bodlate kichu second lagte pare."
        AlertDialog.Builder(this)
            .setTitle(if (calcNow) "Show as HBX Musix?" else "Hide as Calculator?")
            .setMessage(msg)
            .setPositiveButton("Confirm") { _, _ ->
                try {
                    setDisguise(!calcNow)
                    toast(if (calcNow) "Icon: HBX Musix" else "Icon: Calculator")
                } catch (e: Exception) {
                    toast("Icon bodlano gelo na")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun changePin() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        val old = pinField()
        old.hint = "Ager PIN"
        val nw = pinField()
        nw.hint = "Notun PIN (4-8 digit)"
        box.addView(old, LinearLayout.LayoutParams(-1, -2))
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.topMargin = dp(10)
        box.addView(nw, lp)
        AlertDialog.Builder(this)
            .setTitle("PIN change")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val o = old.text.toString()
                val n = nw.text.toString()
                when {
                    n.length < 4 -> toast("Notun PIN kom pokkhe 4 digit hote hobe")
                    !Vault.verify(this, o) -> toast("Ager PIN vul")
                    else -> {
                        Vault.setPin(this, n)
                        toast("PIN change hoyeche")
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showWorking(msg: String) {
        working?.dismiss()
        working = AlertDialog.Builder(this).setMessage(msg).setCancelable(false).show()
    }

    // ---------------- Import ----------------

    private fun pickFiles() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        busy = true
        @Suppress("DEPRECATION")
        startActivityForResult(i, 10)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 10 || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (k in 0 until clip.itemCount) uris.add(clip.getItemAt(k).uri)
        } else data.data?.let { uris.add(it) }
        if (uris.isNotEmpty()) importAll(uris)
    }

    private fun displayName(u: Uri): String {
        try {
            contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getString(0)
                    if (!n.isNullOrBlank()) return n
                }
            }
        } catch (e: Exception) { }
        return "file_" + System.currentTimeMillis()
    }

    private fun importAll(uris: List<Uri>) {
        showWorking("Encrypt hocche, wait koro...")
        Thread {
            var ok = 0
            var deleted = 0
            var failed = 0
            for (u in uris) {
                val id = UUID.randomUUID().toString()
                try {
                    val name = displayName(u)
                    val mime = contentResolver.getType(u) ?: "application/octet-stream"
                    val input = contentResolver.openInputStream(u) ?: throw java.io.IOException("open failed")
                    val size = input.use { Vault.store(this, it, id) }
                    Vault.add(this, Vault.Item(id, name, mime, size))
                    ok++
                    try {
                        if (DocumentsContract.deleteDocument(contentResolver, u)) deleted++
                    } catch (e: Exception) { }
                } catch (e: Exception) {
                    failed++
                    Vault.discard(this, id)
                }
            }
            runOnUiThread {
                working?.dismiss()
                reload()
                var msg = "$ok ta file vault e gelo"
                if (failed > 0) msg += ", $failed ta fail"
                if (ok > deleted) msg += ".\n${ok - deleted} ta original file auto delete hoy nai, gallery/file manager theke nijei delete koro"
                toast(msg)
            }
        }.start()
    }

    // ---------------- Item actions ----------------

    private fun itemMenu(item: Vault.Item) {
        if (trashMode) {
            AlertDialog.Builder(this)
                .setTitle(item.name)
                .setItems(arrayOf("Restore to vault", "Delete forever")) { _, which ->
                    if (which == 0) {
                        Vault.setTrashed(this, item.id, 0L)
                        reload()
                        toast("Vault e fire gelo")
                    } else {
                        AlertDialog.Builder(this)
                            .setMessage("\"${item.name}\" permanently delete hobe. Thik ache?")
                            .setPositiveButton("Delete") { _, _ ->
                                Vault.remove(this, item.id)
                                thumbs.remove(item.id)
                                reload()
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                }
                .show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(item.name)
            .setItems(arrayOf("Open", "Unhide (phone e fire pathao)", "Move to Trash")) { _, which ->
                when (which) {
                    0 -> openItem(item)
                    1 -> restoreItem(item)
                    2 -> {
                        Vault.setTrashed(this, item.id, System.currentTimeMillis())
                        reload()
                        toast("Trash e gelo (30 din pore delete hobe)")
                    }
                    else -> {
                    }
                }
            }
            .show()
    }

    private fun openItem(item: Vault.Item) {
        val ok = item.mime.startsWith("image/") || item.mime.startsWith("video/") || item.mime.startsWith("audio/")
        if (!ok) { toast("Ei type vault e dekha jabe na. Restore koro."); return }
        showWorking("Decrypt hocche...")
        Thread {
            try {
                val dir = File(cacheDir, "open").apply { mkdirs() }
                val ext = item.name.substringAfterLast('.', "").filter { ch -> ch.isLetterOrDigit() }.take(6)
                val f = File(dir, if (ext.isEmpty()) item.id else item.id + "." + ext)
                f.outputStream().buffered().use { o -> Vault.load(this, item.id, o) }
                runOnUiThread {
                    working?.dismiss()
                    busy = true
                    startActivity(
                        Intent(this, ViewerActivity::class.java)
                            .putExtra("path", f.absolutePath)
                            .putExtra("mime", item.mime)
                    )
                }
            } catch (e: Exception) {
                runOnUiThread { working?.dismiss(); toast("Open kora gelo na") }
            }
        }.start()
    }

    private fun hideFlow() {
        val kind = when (filterIdx) {
            1 -> "photos"
            2 -> "videos"
            3 -> "audio"
            4 -> "files"
            else -> ""
        }
        if (kind.isNotEmpty()) {
            openPicker(kind)
            return
        }
        val opts = arrayOf("Photos", "Videos", "Music / Audio", "Files & folders", "Other (system picker)")
        AlertDialog.Builder(this)
            .setTitle("Ki hide korbe?")
            .setItems(opts) { _, w ->
                when (w) {
                    0 -> openPicker("photos")
                    1 -> openPicker("videos")
                    2 -> openPicker("audio")
                    3 -> openPicker("files")
                    4 -> pickFiles()
                    else -> {
                    }
                }
            }
            .show()
    }

    private fun openPicker(kind: String) {
        busy = true
        startActivity(Intent(this, PickerActivity::class.java).putExtra("kind", kind))
    }

    /** Unhide: put the file back on the phone (original folder when known) and remove it from the vault. */
    private fun restoreItem(item: Vault.Item) {
        showWorking("Phone e fire pathachhi...")
        val app = applicationContext
        Thread {
            try {
                val where = restoreToOriginal(item) ?: restoreToMediaStore(item)
                Vault.remove(app, item.id)
                runOnUiThread {
                    working?.dismiss()
                    thumbs.remove(item.id)
                    reload()
                    toast("Phone e fire gelo: $where")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    working?.dismiss()
                    toast("Unhide fail holo")
                }
            }
        }.start()
    }

    private fun restoreToOriginal(item: Vault.Item): String? {
        if (item.orig.isEmpty() || !hasAllFiles(this)) return null
        var f = File(item.orig)
        try {
            f.parentFile?.mkdirs()
            if (f.exists()) {
                val dot = f.name.lastIndexOf('.')
                val stem = if (dot > 0) f.name.substring(0, dot) else f.name
                val ext = if (dot > 0) f.name.substring(dot) else ""
                var n = 1
                while (File(f.parentFile, "$stem ($n)$ext").exists()) n++
                f = File(f.parentFile, "$stem ($n)$ext")
            }
            f.outputStream().buffered().use { o -> Vault.load(this, item.id, o) }
            MediaScannerConnection.scanFile(this, arrayOf(f.absolutePath), null, null)
            return f.absolutePath
        } catch (e: Exception) {
            try { f.delete() } catch (x: Exception) { }
            return null
        }
    }

    private fun restoreToMediaStore(item: Vault.Item): String {
        var created: Uri? = null
        try {
            val coll: Uri
            val rel: String
            if (item.mime.startsWith("image/")) {
                coll = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                rel = "Pictures/HBX"
            } else if (item.mime.startsWith("video/")) {
                coll = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                rel = "Movies/HBX"
            } else if (item.mime.startsWith("audio/")) {
                coll = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                rel = "Music/HBX"
            } else {
                coll = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                rel = "Download/HBX"
            }
            val cv = ContentValues()
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
            cv.put(MediaStore.MediaColumns.MIME_TYPE, item.mime)
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
            cv.put(MediaStore.MediaColumns.IS_PENDING, 1)
            val uri = contentResolver.insert(coll, cv) ?: throw java.io.IOException("insert failed")
            created = uri
            val out = contentResolver.openOutputStream(uri) ?: throw java.io.IOException("out failed")
            out.buffered().use { o -> Vault.load(this, item.id, o) }
            val done = ContentValues()
            done.put(MediaStore.MediaColumns.IS_PENDING, 0)
            contentResolver.update(uri, done, null, null)
            return rel
        } catch (e: Exception) {
            created?.let { u -> try { contentResolver.delete(u, null, null) } catch (x: Exception) { } }
            throw e
        }
    }

    // ---------------- Thumbnails ----------------

    private fun makeThumb(item: Vault.Item): Bitmap? {
        if (!item.mime.startsWith("image/") || item.size > 12L * 1024 * 1024) return null
        val bos = ByteArrayOutputStream()
        Vault.load(this, item.id, bos)
        val bytes = bos.toByteArray()
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        var s = 1
        while (o.outWidth / (s * 2) >= 200 && o.outHeight / (s * 2) >= 200) s *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = s }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun loadThumb(item: Vault.Item, h: VH) {
        try {
            pool.execute {
                val b = try { makeThumb(item) } catch (e: Throwable) { null }
                if (b != null) thumbs.put(item.id, b)
                ui.post {
                    if (b != null && h.id == item.id) {
                        h.iv.setImageBitmap(b)
                        h.tag.visibility = View.GONE
                    }
                }
            }
        } catch (e: Exception) { }
    }

    private fun tagFor(item: Vault.Item): String = when {
        item.mime.startsWith("image/") -> "IMG"
        item.mime.startsWith("video/") -> "▶"
        item.mime.startsWith("audio/") -> "♪"
        else -> {
            val ext = item.name.substringAfterLast('.', "").uppercase()
            if (ext.isEmpty() || ext.length > 4) "FILE" else ext
        }
    }

    // ---------------- Adapter ----------------

    private class VH(
        val root: LinearLayout,
        val iv: ImageView,
        val tag: TextView,
        val name: TextView,
        val meta: TextView
    ) {
        var id = ""
    }

    private inner class ItemAdapter : BaseAdapter() {
        override fun getCount() = shownItems.size
        override fun getItem(position: Int): Any = shownItems[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val h: VH
            val v: View
            if (convertView == null) {
                h = build()
                v = h.root
                v.tag = h
            } else {
                v = convertView
                h = convertView.tag as VH
            }
            val item = shownItems[position]
            h.id = item.id
            h.name.text = item.name
            h.meta.text = Formatter.formatShortFileSize(this@VaultActivity, item.size) + " · " +
                item.mime.substringAfter('/').take(12)
            h.iv.setImageDrawable(null)
            h.tag.visibility = View.VISIBLE
            h.tag.text = tagFor(item)
            if (item.mime.startsWith("image/")) {
                val c = thumbs.get(item.id)
                if (c != null) {
                    h.iv.setImageBitmap(c)
                    h.tag.visibility = View.GONE
                } else {
                    loadThumb(item, h)
                }
            }
            return v
        }

        private fun build(): VH {
            val ctx = this@VaultActivity
            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.background = glassCard(ctx.dp(18).toFloat())
            row.setPadding(ctx.dp(10), ctx.dp(10), ctx.dp(14), ctx.dp(10))

            val box = FrameLayout(ctx)
            box.background = grad(ctx.dp(14).toFloat())
            box.roundClip(ctx.dp(14).toFloat())
            val iv = ImageView(ctx)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            box.addView(iv, FrameLayout.LayoutParams(-1, -1))
            val tg = ctx.label("", 13f, Color.WHITE, true)
            tg.gravity = Gravity.CENTER
            box.addView(tg, FrameLayout.LayoutParams(-1, -1))
            row.addView(box, LinearLayout.LayoutParams(ctx.dp(54), ctx.dp(54)))

            val col = LinearLayout(ctx)
            col.orientation = LinearLayout.VERTICAL
            val n = ctx.label("", 15f, UI.TEXT, true)
            n.isSingleLine = true
            n.ellipsize = TextUtils.TruncateAt.MIDDLE
            val m = ctx.label("", 12f, UI.MUTED)
            m.isSingleLine = true
            col.addView(n)
            col.addView(m)
            val lp = LinearLayout.LayoutParams(0, -2, 1f)
            lp.leftMargin = ctx.dp(12)
            row.addView(col, lp)
            return VH(row, iv, tg, n, m)
        }
    }
}
