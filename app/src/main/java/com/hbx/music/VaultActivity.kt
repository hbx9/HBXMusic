package com.hbx.music

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.InputFilter
import android.text.InputType
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.UUID

class VaultActivity : Activity() {

    private lateinit var root: FrameLayout
    private var busy = false
    private var items: List<Vault.Item> = emptyList()
    private var adapter: ItemAdapter? = null
    private var emptyView: TextView? = null
    private var working: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        root = FrameLayout(this)
        root.setBackgroundColor(UI.BG)
        setContentView(root)
        File(cacheDir, "open").deleteRecursively()
    }

    override fun onResume() {
        super.onResume()
        busy = false
        if (!Vault.unlocked) showPin() else showMain()
    }

    override fun onStop() {
        super.onStop()
        if (!busy && !isChangingConfigurations) {
            Vault.unlocked = false
            finish()
        }
    }

    override fun onDestroy() {
        if (isFinishing) Vault.unlocked = false
        working?.dismiss()
        super.onDestroy()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    // ---------------- PIN screen ----------------

    private fun pinField(): EditText {
        val e = EditText(this)
        e.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        e.filters = arrayOf(InputFilter.LengthFilter(8))
        e.gravity = Gravity.CENTER
        e.textSize = 26f
        e.setTextColor(UI.TEXT)
        e.setHintTextColor(UI.MUTED)
        e.hint = "••••"
        e.background = rounded(UI.CARD, dp(18).toFloat())
        e.setPadding(dp(16), dp(14), dp(16), dp(14))
        e.imeOptions = EditorInfo.IME_ACTION_DONE
        return e
    }

    private fun showPin() {
        root.removeAllViews()
        val setup = !Vault.hasPin(this)
        var first: String? = null

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        col.setPadding(dp(36), dp(24), dp(36), dp(24))

        val icon = label("🔒", 44f, UI.TEXT)
        icon.gravity = Gravity.CENTER
        val title = label(if (setup) "Notun PIN set koro" else "PIN dao", 22f, UI.TEXT, true)
        title.gravity = Gravity.CENTER
        val sub = label(if (setup) "4 theke 8 digit" else "Vault unlock korte", 14f, UI.MUTED)
        sub.gravity = Gravity.CENTER
        val input = pinField()
        val ok = gradButton(if (setup) "Continue" else "Unlock")

        col.addView(icon)
        col.addView(title)
        col.addView(sub)
        val ilp = LinearLayout.LayoutParams(-1, -2)
        ilp.topMargin = dp(24)
        col.addView(input, ilp)
        val blp = LinearLayout.LayoutParams(-1, -2)
        blp.topMargin = dp(16)
        col.addView(ok, blp)
        root.addView(col, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))

        ok.setOnClickListener {
            val p = input.text.toString()
            if (p.length < 4) { toast("Kom pokkhe 4 digit dao"); return@setOnClickListener }
            if (setup) {
                val f = first
                if (f == null) {
                    first = p
                    title.text = "PIN abar dao"
                    input.setText("")
                } else if (f == p) {
                    Vault.setPin(this, p)
                    Vault.unlocked = true
                    showMain()
                } else {
                    first = null
                    title.text = "Notun PIN set koro"
                    input.setText("")
                    toast("PIN mile nai, abar koro")
                }
            } else {
                val left = Vault.lockLeft(this)
                if (left > 0) {
                    toast("Ar ${left / 1000 + 1} second pore try koro")
                } else if (Vault.verify(this, p)) {
                    Vault.unlocked = true
                    showMain()
                } else {
                    input.setText("")
                    val l2 = Vault.lockLeft(this)
                    toast(if (l2 > 0) "Onek bar vul. ${l2 / 1000 + 1} second wait koro" else "Vul PIN")
                }
            }
        }
        input.setOnEditorActionListener { _, _, _ -> ok.performClick(); true }
        input.requestFocus()
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    // ---------------- Main vault screen ----------------

    private fun showMain() {
        root.removeAllViews()
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL

        val head = label("🔒 Vault", 26f, UI.TEXT, true)
        head.setPadding(dp(20), dp(18), dp(20), dp(8))
        col.addView(head)

        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        actions.setPadding(dp(14), 0, dp(14), dp(8))
        val add = gradButton("+ File add")
        val browser = softButton("🌐 Browser")
        val pin = softButton("PIN")
        add.setOnClickListener { pickFiles() }
        browser.setOnClickListener {
            busy = true
            startActivity(Intent(this, BrowserActivity::class.java))
        }
        pin.setOnClickListener { changePin() }
        val m = LinearLayout.LayoutParams(-2, -2)
        m.rightMargin = dp(8)
        actions.addView(add, LinearLayout.LayoutParams(m))
        actions.addView(browser, LinearLayout.LayoutParams(m))
        actions.addView(pin)
        col.addView(actions)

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
        list.setOnItemClickListener { _, _, pos, _ -> itemMenu(items[pos]) }
        frame.addView(list, FrameLayout.LayoutParams(-1, -1))
        val e = label("Vault khali.\n\"+ File add\" diye photo, video, gaan ba kono file hide koro.", 14f, UI.MUTED)
        e.gravity = Gravity.CENTER
        e.setPadding(dp(32), 0, dp(32), 0)
        emptyView = e
        frame.addView(e, FrameLayout.LayoutParams(-1, -1))
        col.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        root.addView(col, FrameLayout.LayoutParams(-1, -1))
        reload()
    }

    private fun reload() {
        items = Vault.items(this)
        adapter?.notifyDataSetChanged()
        emptyView?.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun changePin() {
        val input = pinField()
        input.hint = "Notun PIN"
        AlertDialog.Builder(this)
            .setTitle("PIN change")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val p = input.text.toString()
                if (p.length < 4) toast("Kom pokkhe 4 digit dao")
                else { Vault.setPin(this, p); toast("PIN change hoyeche") }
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

    private fun itemMenu(it: Vault.Item) {
        AlertDialog.Builder(this)
            .setTitle(it.name)
            .setItems(arrayOf("Open", "Restore (vault theke ber koro)", "Delete")) { _, which ->
                when (which) {
                    0 -> openItem(it)
                    1 -> restoreItem(it)
                    2 -> AlertDialog.Builder(this)
                        .setMessage("\"${it.name}\" permanently delete hobe. Thik ache?")
                        .setPositiveButton("Delete") { _, _ -> Vault.remove(this, it.id); reload() }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
            .show()
    }

    private fun openItem(it: Vault.Item) {
        val ok = it.mime.startsWith("image/") || it.mime.startsWith("video/") || it.mime.startsWith("audio/")
        if (!ok) { toast("Ei type vault e dekha jabe na. Restore koro."); return }
        showWorking("Decrypt hocche...")
        Thread {
            try {
                val dir = File(cacheDir, "open").apply { mkdirs() }
                val ext = it.name.substringAfterLast('.', "").filter { ch -> ch.isLetterOrDigit() }.take(6)
                val f = File(dir, if (ext.isEmpty()) it.id else it.id + "." + ext)
                f.outputStream().buffered().use { o -> Vault.load(this, it.id, o) }
                runOnUiThread {
                    working?.dismiss()
                    busy = true
                    startActivity(
                        Intent(this, ViewerActivity::class.java)
                            .putExtra("path", f.absolutePath)
                            .putExtra("mime", it.mime)
                    )
                }
            } catch (e: Exception) {
                runOnUiThread { working?.dismiss(); toast("Open kora gelo na") }
            }
        }.start()
    }

    private fun restoreItem(it: Vault.Item) {
        showWorking("Restore hocche...")
        Thread {
            var created: Uri? = null
            try {
                val (coll, rel) = when {
                    it.mime.startsWith("image/") ->
                        Pair(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "Pictures/HBX")
                    it.mime.startsWith("video/") ->
                        Pair(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "Movies/HBX")
                    it.mime.startsWith("audio/") ->
                        Pair(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "Music/HBX")
                    else -> Pair(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "Download/HBX")
                }
                val cv = ContentValues()
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, it.name)
                cv.put(MediaStore.MediaColumns.MIME_TYPE, it.mime)
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
                cv.put(MediaStore.MediaColumns.IS_PENDING, 1)
                val uri = contentResolver.insert(coll, cv) ?: throw java.io.IOException("insert failed")
                created = uri
                val out = contentResolver.openOutputStream(uri) ?: throw java.io.IOException("out failed")
                out.buffered().use { o -> Vault.load(this, it.id, o) }
                val done = ContentValues()
                done.put(MediaStore.MediaColumns.IS_PENDING, 0)
                contentResolver.update(uri, done, null, null)
                Vault.remove(this, it.id)
                runOnUiThread {
                    working?.dismiss()
                    reload()
                    toast("Restore holo: $rel")
                }
            } catch (e: Exception) {
                created?.let { u -> try { contentResolver.delete(u, null, null) } catch (x: Exception) { } }
                runOnUiThread { working?.dismiss(); toast("Restore fail holo") }
            }
        }.start()
    }

    // ---------------- Adapter ----------------

    private fun emoji(mime: String) = when {
        mime.startsWith("image/") -> "🖼"
        mime.startsWith("video/") -> "🎬"
        mime.startsWith("audio/") -> "🎵"
        else -> "📄"
    }

    private inner class ItemAdapter : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val it = items[position]
            val row = LinearLayout(this@VaultActivity)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.background = rounded(UI.CARD, dp(16).toFloat())
            row.setPadding(dp(14), dp(12), dp(14), dp(12))
            val ic = label(emoji(it.mime), 24f, UI.TEXT)
            row.addView(ic)
            val col = LinearLayout(this@VaultActivity)
            col.orientation = LinearLayout.VERTICAL
            val n = label(it.name, 15f, UI.TEXT, true)
            n.isSingleLine = true
            n.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            val s = label(Formatter.formatShortFileSize(this@VaultActivity, it.size), 12f, UI.MUTED)
            col.addView(n)
            col.addView(s)
            val lp = LinearLayout.LayoutParams(0, -2, 1f)
            lp.leftMargin = dp(12)
            row.addView(col, lp)
            return row
        }
    }
}
