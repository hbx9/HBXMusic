package com.hbx.music

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaScannerConnection
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.text.format.Formatter
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Pick files from the phone and HIDE them: they are encrypted into the vault and the
 * originals are deleted, so they disappear from Gallery / file managers.
 * (Unhide in the vault puts them back where they came from.)
 */
class PickerActivity : Activity() {

    companion object {
        private val IMG = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
        private val VID = setOf("mp4", "mkv", "3gp", "webm", "mov", "avi", "m4v", "ts", "flv", "wmv")
        private val AUD = setOf("mp3", "m4a", "aac", "wav", "ogg", "opus", "flac", "amr", "wma")
    }

    private class F(val file: File, val dir: Boolean) {
        var sel = false
    }

    private class VH(
        val root: View,
        val iv: ImageView,
        val tag: TextView,
        val check: TextView,
        val name: TextView?,
        val meta: TextView?
    ) {
        var path = ""
    }

    private var kind = "files"
    private var list: List<F> = emptyList()
    private val base: File = Environment.getExternalStorageDirectory()
    private var cur: File = base
    private var busy = false
    private var loaded = false
    private var asking = false
    private var working: AlertDialog? = null

    private lateinit var grid: GridView
    private lateinit var pathView: TextView
    private lateinit var hideBtn: TextView
    private lateinit var empty: TextView
    private var adapter: Adapter? = null

    private val thumbs = LruCache<String, Bitmap>(150)
    private val pool = Executors.newFixedThreadPool(2)
    private val ui = Handler(Looper.getMainLooper())

    private val gridMode: Boolean get() = kind == "photos" || kind == "videos"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        if (!Vault.unlocked) {
            finish()
            return
        }
        kind = intent.getStringExtra("kind") ?: "files"
        build()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun build() {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.background = screenBg()

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(dp(8), dp(14), dp(14), dp(6))
        val back = label("‹", 32f, UI.TEXT, true)
        back.gravity = Gravity.CENTER
        back.isClickable = true
        back.setOnClickListener { onBackPressed() }
        head.addView(back, LinearLayout.LayoutParams(dp(40), dp(44)))
        val tcol = LinearLayout(this)
        tcol.orientation = LinearLayout.VERTICAL
        val heading = when (kind) {
            "photos" -> "Hide photos"
            "videos" -> "Hide videos"
            "audio" -> "Hide music"
            else -> "Hide files"
        }
        tcol.addView(label(heading, 20f, UI.TEXT, true))
        pathView = label("", 11f, UI.MUTED)
        pathView.isSingleLine = true
        pathView.ellipsize = TextUtils.TruncateAt.START
        tcol.addView(pathView)
        head.addView(tcol, LinearLayout.LayoutParams(0, -2, 1f))
        val selAll = softButton("Select all")
        selAll.setOnClickListener { selectAll() }
        head.addView(selAll)
        col.addView(head)

        if (kind == "files") {
            val chips = LinearLayout(this)
            chips.orientation = LinearLayout.HORIZONTAL
            chips.setPadding(dp(14), dp(2), dp(14), dp(6))
            val names = arrayOf("Storage", "DCIM", "Pictures", "Download", "Documents", "Movies", "Music")
            for (n in names) {
                val c = chip(n, false)
                c.setOnClickListener { goTo(if (n == "Storage") base else File(base, n)) }
                val lp = LinearLayout.LayoutParams(-2, -2)
                lp.rightMargin = dp(8)
                chips.addView(c, lp)
            }
            val hs = HorizontalScrollView(this)
            hs.isHorizontalScrollBarEnabled = false
            hs.addView(chips)
            col.addView(hs)
        }

        val frame = FrameLayout(this)
        grid = GridView(this)
        grid.numColumns = if (gridMode) 3 else 1
        grid.verticalSpacing = dp(if (gridMode) 4 else 8)
        grid.horizontalSpacing = dp(4)
        grid.selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        grid.isVerticalScrollBarEnabled = false
        grid.setPadding(dp(8), dp(6), dp(8), dp(8))
        grid.clipToPadding = false
        val ad = Adapter()
        adapter = ad
        grid.adapter = ad
        grid.setOnItemClickListener { _, _, pos, _ ->
            val f = list.getOrNull(pos)
            if (f != null) {
                if (f.dir) {
                    goTo(f.file)
                } else {
                    f.sel = !f.sel
                    adapter?.notifyDataSetChanged()
                    updateBtn()
                }
            }
        }
        frame.addView(grid, FrameLayout.LayoutParams(-1, -1))
        empty = label("", 14f, UI.MUTED)
        empty.gravity = Gravity.CENTER
        empty.visibility = View.GONE
        frame.addView(empty, FrameLayout.LayoutParams(-1, -1))
        col.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        hideBtn = goldButton("Select files to hide", 16f)
        hideBtn.setPadding(dp(18), dp(14), dp(18), dp(14))
        hideBtn.setOnClickListener { hideSelected() }
        val blp = LinearLayout.LayoutParams(-1, -2)
        blp.setMargins(dp(14), dp(6), dp(14), dp(14))
        col.addView(hideBtn, blp)
        setContentView(col)
    }

    // ---------------- permission + loading ----------------

    override fun onResume() {
        super.onResume()
        busy = false
        Vault.closeHome = false
        if (!Vault.unlocked) {
            finish()
            return
        }
        if (hasAllFiles(this)) {
            if (!loaded) load()
        } else if (!asking) {
            asking = true
            askAccess()
        }
    }

    private fun askAccess() {
        AlertDialog.Builder(this)
            .setTitle("All files access")
            .setMessage("Phone er photo/video/file hide korte (ar unhide korle ager jaygay fire pathate) \"All files access\" allow korte hobe.")
            .setCancelable(false)
            .setPositiveButton("Allow") { _, _ ->
                asking = false
                openAccessSettings()
            }
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .show()
    }

    @Suppress("DEPRECATION")
    private fun openAccessSettings() {
        busy = true
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                startActivity(
                    android.content.Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            } else {
                requestPermissions(
                    arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), 5
                )
            }
        } catch (e: Exception) {
            try {
                startActivity(android.content.Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            } catch (x: Exception) {
                busy = false
                toast("Settings khola gelo na")
            }
        }
    }

    private fun load() {
        loaded = true
        if (kind == "files") {
            cur = base
            listDir()
        } else {
            scan()
        }
    }

    private fun extsFor(k: String): Set<String> = when (k) {
        "photos" -> IMG
        "videos" -> VID
        else -> AUD
    }

    private fun scan() {
        empty.text = "Scan hocche..."
        empty.visibility = View.VISIBLE
        pathView.text = "Phone er sob jaygay khujchi"
        Thread {
            val exts = extsFor(kind)
            val found = ArrayList<File>()
            try {
                val seq = base.walkTopDown().onEnter { d ->
                    d == base || !(d.name == "Android" || d.name.startsWith("."))
                }
                for (f in seq) {
                    if (f.isFile) {
                        val e = f.name.substringAfterLast('.', "").lowercase()
                        if (exts.contains(e) && f.length() > 0) {
                            found.add(f)
                            if (found.size >= 6000) break
                        }
                    }
                }
            } catch (e: Exception) { }
            found.sortByDescending { it.lastModified() }
            val out = ArrayList<F>()
            for (f in found) out.add(F(f, false))
            runOnUiThread {
                list = out
                pathView.text = "${out.size} ta paoa gelo"
                empty.text = "Kichu paoa jai nai"
                empty.visibility = if (out.isEmpty()) View.VISIBLE else View.GONE
                adapter?.notifyDataSetChanged()
                updateBtn()
            }
        }.start()
    }

    private fun goTo(d: File) {
        if (d.isDirectory) {
            cur = d
            listDir()
        } else {
            toast("Ei folder nai")
        }
    }

    private fun listDir() {
        val rel = cur.absolutePath.removePrefix(base.absolutePath)
        pathView.text = "Internal storage" + rel
        val fs: Array<File> = (try { cur.listFiles() } catch (e: Exception) { null }) ?: emptyArray()
        val dirs = fs.filter { it.isDirectory && !it.name.startsWith(".") && it.name != "Android" }
            .sortedBy { it.name.lowercase() }
        val files = fs.filter { it.isFile && !it.name.startsWith(".") }
            .sortedByDescending { it.lastModified() }
        val out = ArrayList<F>()
        for (d in dirs) out.add(F(d, true))
        for (f in files) out.add(F(f, false))
        list = out
        empty.text = "Folder khali"
        empty.visibility = if (out.isEmpty()) View.VISIBLE else View.GONE
        adapter?.notifyDataSetChanged()
        grid.setSelection(0)
        updateBtn()
    }

    private fun selectAll() {
        val files = list.filter { !it.dir }
        if (files.isEmpty()) return
        val all = files.all { it.sel }
        for (f in files) f.sel = !all
        adapter?.notifyDataSetChanged()
        updateBtn()
    }

    private fun selectedCount(): Int = list.count { it.sel && !it.dir }

    private fun updateBtn() {
        val n = selectedCount()
        hideBtn.text = if (n == 0) "Select files to hide" else "Hide $n file" + (if (n > 1) "s" else "") + " from phone"
        hideBtn.alpha = if (n == 0) 0.5f else 1f
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (kind == "files" && cur != base) {
            cur = cur.parentFile ?: base
            listDir()
        } else {
            finish()
        }
    }

    // ---------------- hide ----------------

    private fun hideSelected() {
        val sel = list.filter { it.sel && !it.dir }.map { it.file }
        if (sel.isEmpty()) {
            toast("Age file select koro")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Hide ${sel.size} file?")
            .setMessage("File gulo encrypt hoye vault e jabe ar phone (gallery / file manager) theke muche jabe. Unhide korle abar ager jaygay fire ashbe.")
            .setPositiveButton("Hide") { _, _ -> doHide(sel) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun doHide(sel: List<File>) {
        working?.dismiss()
        working = AlertDialog.Builder(this).setMessage("Encrypt hocche... 0 / ${sel.size}").setCancelable(false).show()
        val app = applicationContext
        Thread {
            var ok = 0
            var failed = 0
            val gone = ArrayList<String>()
            for ((i, file) in sel.withIndex()) {
                val id = UUID.randomUUID().toString()
                var added = false
                try {
                    val size = file.inputStream().use { Vault.store(app, it, id) }
                    if (size != file.length()) throw IOException("size mismatch")
                    val ext = file.extension.lowercase()
                    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                    Vault.add(app, Vault.Item(id, file.name, mime, size, 0L, file.absolutePath))
                    added = true
                    if (!file.delete()) throw IOException("delete failed")
                    gone.add(file.absolutePath)
                    ok++
                } catch (e: Exception) {
                    failed++
                    if (added) Vault.remove(app, id) else Vault.discard(app, id)
                }
                val n = i + 1
                runOnUiThread { working?.setMessage("Encrypt hocche... $n / ${sel.size}") }
            }
            try {
                MediaScannerConnection.scanFile(app, gone.toTypedArray(), null, null)
            } catch (e: Exception) { }
            runOnUiThread {
                working?.dismiss()
                var msg = "$ok ta file vault e gelo, phone theke muche gelo"
                if (failed > 0) msg += ". $failed ta fail (original thakbe)"
                toast(msg)
                if (ok > 0) finish() else {
                    loaded = false
                    load()
                }
            }
        }.start()
    }

    // ---------------- thumbnails / adapter ----------------

    private fun makeThumb(file: File): Bitmap? {
        val ext = file.extension.lowercase()
        if (VID.contains(ext)) return ThumbnailUtils.createVideoThumbnail(file, Size(256, 256), null)
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.absolutePath, o)
        var s = 1
        while (o.outWidth / (s * 2) >= 256 && o.outHeight / (s * 2) >= 256) s *= 2
        val o2 = BitmapFactory.Options()
        o2.inSampleSize = s
        return BitmapFactory.decodeFile(file.absolutePath, o2)
    }

    private fun loadThumb(file: File, h: VH) {
        val path = file.absolutePath
        try {
            pool.execute {
                val b = try { makeThumb(file) } catch (e: Throwable) { null }
                if (b != null) thumbs.put(path, b)
                ui.post {
                    if (b != null && h.path == path) {
                        h.iv.setImageBitmap(b)
                        h.tag.visibility = View.GONE
                    }
                }
            }
        } catch (e: Exception) { }
    }

    private fun tagFor(f: File): String {
        val e = f.extension.lowercase()
        return when {
            IMG.contains(e) -> "IMG"
            VID.contains(e) -> "▶"
            AUD.contains(e) -> "♪"
            e.isEmpty() || e.length > 4 -> "FILE"
            else -> e.uppercase()
        }
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = list.size
        override fun getItem(position: Int): Any = list[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val h: VH
            val v: View
            if (convertView == null) {
                h = if (gridMode) buildTile() else buildRow()
                v = h.root
                v.tag = h
            } else {
                v = convertView
                h = convertView.tag as VH
            }
            val f = list[position]
            val path = f.file.absolutePath
            h.path = path
            h.name?.text = f.file.name
            h.meta?.text = if (f.dir) "Folder" else Formatter.formatShortFileSize(this@PickerActivity, f.file.length())
            h.check.visibility = if (f.sel && !f.dir) View.VISIBLE else View.GONE
            if (gridMode) h.root.alpha = if (f.sel) 0.7f else 1f
            h.iv.setImageDrawable(null)
            if (f.dir) {
                h.tag.text = "DIR"
                h.tag.visibility = View.VISIBLE
            } else {
                val cached = thumbs.get(path)
                if (cached != null) {
                    h.iv.setImageBitmap(cached)
                    h.tag.visibility = View.GONE
                } else {
                    h.tag.text = tagFor(f.file)
                    h.tag.visibility = View.VISIBLE
                    val e = f.file.extension.lowercase()
                    if (IMG.contains(e) || VID.contains(e)) loadThumb(f.file, h)
                }
            }
            return v
        }
    }

    private fun checkBadge(): TextView {
        val c = label("✓", 14f, Color.WHITE, true)
        c.gravity = Gravity.CENTER
        val g = android.graphics.drawable.GradientDrawable()
        g.shape = android.graphics.drawable.GradientDrawable.OVAL
        g.setColor(UI.RED)
        c.background = g
        c.visibility = View.GONE
        return c
    }

    private fun buildTile(): VH {
        val sz = (resources.displayMetrics.widthPixels - dp(16) - dp(8)) / 3
        val fr = FrameLayout(this)
        fr.layoutParams = AbsListView.LayoutParams(sz, sz)
        fr.background = rounded(0xFF1D0C12.toInt(), dp(10).toFloat())
        fr.roundClip(dp(10).toFloat())
        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        fr.addView(iv, FrameLayout.LayoutParams(-1, -1))
        val tg = label("", 12f, Color.WHITE, true)
        tg.gravity = Gravity.CENTER
        fr.addView(tg, FrameLayout.LayoutParams(-1, -1))
        val ck = checkBadge()
        val clp = FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP or Gravity.END)
        clp.setMargins(0, dp(6), dp(6), 0)
        fr.addView(ck, clp)
        return VH(fr, iv, tg, ck, null, null)
    }

    private fun buildRow(): VH {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.background = glassCard(dp(16).toFloat())
        row.setPadding(dp(10), dp(8), dp(12), dp(8))
        val box = FrameLayout(this)
        box.background = grad(dp(12).toFloat())
        box.roundClip(dp(12).toFloat())
        val iv = ImageView(this)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        box.addView(iv, FrameLayout.LayoutParams(-1, -1))
        val tg = label("", 12f, Color.WHITE, true)
        tg.gravity = Gravity.CENTER
        box.addView(tg, FrameLayout.LayoutParams(-1, -1))
        row.addView(box, LinearLayout.LayoutParams(dp(48), dp(48)))
        val tcol = LinearLayout(this)
        tcol.orientation = LinearLayout.VERTICAL
        val n = label("", 14f, UI.TEXT, true)
        n.isSingleLine = true
        n.ellipsize = TextUtils.TruncateAt.MIDDLE
        val m = label("", 11f, UI.MUTED)
        m.isSingleLine = true
        tcol.addView(n)
        tcol.addView(m)
        val lp = LinearLayout.LayoutParams(0, -2, 1f)
        lp.leftMargin = dp(12)
        row.addView(tcol, lp)
        val ck = checkBadge()
        row.addView(ck, LinearLayout.LayoutParams(dp(26), dp(26)))
        return VH(row, iv, tg, ck, n, m)
    }

    override fun onStop() {
        super.onStop()
        if (!busy && !isChangingConfigurations) {
            Vault.unlocked = false
            finish()
        }
    }

    override fun onDestroy() {
        working?.dismiss()
        pool.shutdownNow()
        thumbs.evictAll()
        super.onDestroy()
    }
}
