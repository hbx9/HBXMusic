package com.hbx.music

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.Message
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.MimeTypeMap
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import java.util.concurrent.Executor
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

/**
 * Private browser that lives inside the vault.
 * Multi-tab, desktop mode, popup support, file upload, fullscreen video,
 * HTTPS-first with HTTP fallback, SSL "proceed anyway", simple ad block,
 * and downloads go straight into the encrypted vault.
 * Everything (cookies, cache, history) is wiped when you leave.
 */
class BrowserActivity : Activity() {

    companion object {
        const val HOME = "hbx:home"
        const val HOME_BASE = "https://hbx.home/"
        private const val REQ_FILE = 21
        private const val MAX_TABS = 8

        private val AD_HOSTS = arrayOf(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
            "adnxs.com", "taboola.com", "outbrain.com", "popads.net", "propellerads.com", "adsterra.com",
            "exoclick.com", "juicyads.com", "trafficjunky.com", "mgid.com", "revcontent.com",
            "pubmatic.com", "rubiconproject.com", "openx.net", "criteo.com", "smartadserver.com",
            "adform.net", "moatads.com", "scorecardresearch.com", "2mdn.net", "zedo.com", "popcash.net",
            "clickadu.com", "hilltopads.net", "onclickads.net", "admaven.com", "ad-maven.com",
            "bidvertiser.com", "adcash.com", "monetag.com", "adskeeper.com", "yandexadexchange.net",
            "amazon-adsystem.com", "casalemedia.com", "contextweb.com", "serving-sys.com"
        )
    }

    private class Tab(val web: WebView) {
        var title = ""
        var autoHttps: String? = null
        var home = false
    }

    private val engines = arrayOf(
        "DuckDuckGo" to "https://duckduckgo.com/?q=",
        "Google" to "https://www.google.com/search?q=",
        "Bing" to "https://www.bing.com/search?q=",
        "Brave" to "https://search.brave.com/search?q="
    )

    private val tabs = ArrayList<Tab>()
    private var cur = 0
    private var ready = false
    private var cleaned = false
    private var busy = false
    private var desktop = false
    private var adblock = true
    private var engine = 0
    private var doh = true
    private var dnsMode = 0
    private var frag = true
    private var upstreamStr = ""
    private val sslOk = HashSet<String>()
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private var customView: View? = null
    private var customCb: WebChromeClient.CustomViewCallback? = null

    private lateinit var rootFrame: FrameLayout
    private lateinit var holder: FrameLayout
    private lateinit var urlBar: EditText
    private lateinit var bar: ProgressBar
    private lateinit var tabBtn: TextView

    private val baseUa: String by lazy { WebSettings.getDefaultUserAgent(this) }

    private fun mobileUa(): String = baseUa.replace("; wv", "").replace("Version/4.0 ", "")

    private fun desktopUa(): String {
        val v = Regex("Chrome/([0-9.]+)").find(baseUa)?.groupValues?.get(1) ?: "120.0.0.0"
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$v Safari/537.36"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        if (!Vault.unlocked) { finish(); return }
        engine = getSharedPreferences("hbx_prefs", MODE_PRIVATE).getInt("engine", 0)
            .coerceIn(0, engines.size - 1)
        val sp = getSharedPreferences("hbx_prefs", MODE_PRIVATE)
        doh = sp.getBoolean("doh", true)
        dnsMode = sp.getInt("dns_mode", 0).coerceIn(0, 3)
        frag = sp.getBoolean("frag", true)
        upstreamStr = sp.getString("upstream", "") ?: ""
        applyDoh()

        rootFrame = FrameLayout(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.background = screenBg()

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.setPadding(dp(6), dp(8), dp(6), dp(8))

        val back = label("‹", 30f, UI.TEXT, true)
        back.gravity = Gravity.CENTER
        back.isClickable = true
        back.setOnClickListener { goBack() }
        top.addView(back, LinearLayout.LayoutParams(dp(38), dp(40)))

        urlBar = EditText(this)
        urlBar.hint = "Search ba link likho"
        urlBar.setHintTextColor(UI.MUTED)
        urlBar.setTextColor(UI.TEXT)
        urlBar.textSize = 14f
        urlBar.isSingleLine = true
        urlBar.setSelectAllOnFocus(true)
        urlBar.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        urlBar.imeOptions = EditorInfo.IME_ACTION_GO
        urlBar.background = glassCard(dp(21).toFloat())
        urlBar.setPadding(dp(16), 0, dp(16), 0)
        urlBar.setOnEditorActionListener { _, _, _ -> go(urlBar.text.toString()); true }
        val ulp = LinearLayout.LayoutParams(0, dp(42), 1f)
        ulp.setMargins(dp(2), 0, dp(8), 0)
        top.addView(urlBar, ulp)

        tabBtn = label("1", 13f, UI.TEXT, true)
        tabBtn.gravity = Gravity.CENTER
        tabBtn.background = glassCard(dp(10).toFloat(), true)
        tabBtn.isClickable = true
        tabBtn.setOnClickListener { tabsDialog() }
        top.addView(tabBtn, LinearLayout.LayoutParams(dp(32), dp(32)))

        val more = label("⋮", 24f, UI.TEXT, true)
        more.gravity = Gravity.CENTER
        more.isClickable = true
        more.setOnClickListener { menu() }
        top.addView(more, LinearLayout.LayoutParams(dp(40), dp(40)))
        col.addView(top)

        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.max = 100
        bar.progressTintList = android.content.res.ColorStateList.valueOf(UI.ACCENT)
        bar.visibility = View.INVISIBLE
        col.addView(bar, LinearLayout.LayoutParams(-1, dp(3)))

        holder = FrameLayout(this)
        col.addView(holder, LinearLayout.LayoutParams(-1, 0, 1f))
        rootFrame.addView(col, FrameLayout.LayoutParams(-1, -1))
        setContentView(rootFrame)
        ready = true

        addTab(HOME)
        Toast.makeText(this, "Private mode: exit korle sob muche jabe", Toast.LENGTH_SHORT).show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---------------- tabs ----------------

    private fun curWeb(): WebView? = tabs.getOrNull(cur)?.web

    private fun isCur(t: Tab): Boolean = tabs.getOrNull(cur) === t

    private fun makeWeb(): WebView {
        val w = WebView(this)
        w.setBackgroundColor(Color.WHITE)
        val s = w.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.cacheMode = WebSettings.LOAD_DEFAULT
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.setGeolocationEnabled(false)
        s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        s.javaScriptCanOpenWindowsAutomatically = true
        s.setSupportMultipleWindows(true)
        s.safeBrowsingEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.setSupportZoom(true)
        s.builtInZoomControls = true
        s.displayZoomControls = false
        applyUa(w)
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(s, emptySet())
            }
        } catch (e: Exception) { }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
        return w
    }

    private fun applyDoh() {
        try {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
            val ex = Executor { it.run() }
            DohProxy.dnsMode = dnsMode
            DohProxy.fragment = frag
            DohProxy.upstream = DohProxy.parseUpstream(upstreamStr)
            DohProxy.clearCache()
            if (doh) {
                val p = DohProxy.start()
                val cfg = ProxyConfig.Builder()
                    .addProxyRule("127.0.0.1:$p")
                    .addDirect()
                    .build()
                ProxyController.getInstance().setProxyOverride(cfg, ex, Runnable { })
            } else {
                ProxyController.getInstance().clearProxyOverride(ex, Runnable { })
            }
        } catch (e: Exception) { }
    }

    private fun applyUa(w: WebView) {
        val s = w.settings
        s.userAgentString = if (desktop) desktopUa() else mobileUa()
        s.useWideViewPort = true
        s.loadWithOverviewMode = desktop
    }

    private fun addTab(load: String?): Tab {
        val w = makeWeb()
        val t = Tab(w)
        w.webViewClient = client(t)
        w.webChromeClient = chrome(t)
        w.setDownloadListener { u, ua, cd, mime, _ -> askDownload(u, ua, cd, mime) }
        w.setOnLongClickListener { v -> onLongPress(v as WebView) }
        tabs.add(t)
        select(tabs.size - 1)
        if (load == HOME) openHome(t) else if (load != null) w.loadUrl(load)
        return t
    }

    private fun select(i: Int) {
        if (i !in tabs.indices) return
        for (k in tabs.indices) if (k != i) tabs[k].web.onPause()
        cur = i
        holder.removeAllViews()
        val w = tabs[i].web
        (w.parent as? ViewGroup)?.removeView(w)
        holder.addView(w, FrameLayout.LayoutParams(-1, -1))
        w.onResume()
        urlBar.clearFocus()
        showUrl(if (tabs[i].home) null else w.url)
        bar.visibility = View.INVISIBLE
        tabBtn.text = tabs.size.toString()
    }

    private fun closeTab(i: Int) {
        if (i !in tabs.indices) return
        val t = tabs.removeAt(i)
        (t.web.parent as? ViewGroup)?.removeView(t.web)
        try { t.web.stopLoading(); t.web.destroy() } catch (e: Exception) { }
        if (tabs.isEmpty()) { finish(); return }
        select(if (i > 0) i - 1 else 0)
    }

    private fun tabsDialog() {
        val names = Array(tabs.size) { i ->
            val t = tabs[i]
            val name = if (t.home) "Home" else t.title.ifBlank { t.web.url ?: "Tab ${i + 1}" }
            (if (i == cur) "● " else "    ") + name.take(48)
        }
        AlertDialog.Builder(this)
            .setTitle("Tabs (${tabs.size})")
            .setItems(names) { _, w -> select(w) }
            .setPositiveButton("New tab") { _, _ -> addTab(HOME) }
            .setNegativeButton("Close this tab") { _, _ -> closeTab(cur) }
            .show()
    }

    // ---------------- navigation ----------------

    private fun showUrl(u: String?) {
        if (urlBar.hasFocus()) return
        urlBar.setText(u ?: "")
        urlBar.setTextColor(if (u != null && u.startsWith("http://")) 0xFFFFB04D.toInt() else UI.TEXT)
    }

    private fun go(raw: String) {
        val t = raw.trim()
        if (t.isEmpty()) return
        val tab = tabs.getOrNull(cur) ?: return
        tab.autoHttps = null
        val target = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            t.contains("://") -> { toast("Ei link allowed na"); return }
            t.contains(' ') || (!t.contains('.') && !t.startsWith("localhost")) ->
                engines[engine].second + URLEncoder.encode(t, "UTF-8")
            else -> {
                tab.autoHttps = t.substringBefore('/').substringBefore(':')
                "https://$t"
            }
        }
        urlBar.clearFocus()
        try {
            getSystemService(InputMethodManager::class.java)
                .hideSoftInputFromWindow(urlBar.windowToken, 0)
        } catch (e: Exception) { }
        tab.home = false
        tab.web.loadUrl(target)
    }

    private fun goBack() {
        if (customView != null) { hideCustom(); return }
        val w = curWeb() ?: run { finish(); return }
        if (w.canGoBack()) w.goBack()
        else if (tabs.size > 1) closeTab(cur)
        else finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        goBack()
    }

    private fun openHome(t: Tab) {
        t.home = true
        t.web.loadDataWithBaseURL(HOME_BASE, homeHtml(), "text/html", "UTF-8", HOME_BASE)
        if (isCur(t)) showUrl(null)
    }

    private fun esc(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun homeHtml(): String {
        val e = engines[engine]
        val action = e.second.substringBefore("?q=")
        val sites = arrayOf(
            "Google" to "https://www.google.com",
            "YouTube" to "https://m.youtube.com",
            "Facebook" to "https://m.facebook.com",
            "Instagram" to "https://www.instagram.com",
            "X" to "https://x.com",
            "Reddit" to "https://www.reddit.com",
            "Wikipedia" to "https://www.wikipedia.org",
            "Maps" to "https://maps.google.com"
        )
        val tiles = StringBuilder()
        for (s in sites) {
            tiles.append("<a class=t href=\"").append(s.second).append("\"><i>")
                .append(s.first.substring(0, 1)).append("</i>").append(s.first).append("</a>")
        }
        return """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><style>
body{margin:0;background:linear-gradient(#2a0a12,#060304 55%);color:#f4f0ff;font-family:sans-serif;min-height:100vh}
.w{max-width:480px;margin:0 auto;padding:44px 20px}
h1{font-size:30px;margin:0 0 4px;text-align:center;background:linear-gradient(90deg,#fff,#ff1a35);-webkit-background-clip:text;color:transparent}
p{margin:0 0 26px;text-align:center;color:#9e92be;font-size:12px;letter-spacing:.18em}
form{margin-bottom:30px}
input{width:100%;box-sizing:border-box;padding:15px 20px;border-radius:30px;border:1px solid #5a1c28;background:#150a0e;color:#f4f0ff;font-size:16px;outline:none}
.g{display:grid;grid-template-columns:repeat(4,1fr);gap:18px 8px}
.t{display:flex;flex-direction:column;align-items:center;color:#cfc6ea;text-decoration:none;font-size:12px}
.t i{width:56px;height:56px;border-radius:18px;margin-bottom:8px;background:linear-gradient(135deg,#ff1a35,#b3001b);display:flex;align-items:center;justify-content:center;font-style:normal;font-weight:700;font-size:22px;color:#fff}
</style></head><body><div class=w><h1>HBX Browser</h1><p>PRIVATE &middot; NO TRACE</p>
<form action="$action" method="get"><input name="q" placeholder="Search ${e.first} or type a link" autocomplete="off"></form>
<div class=g>$tiles</div></div></body></html>"""
    }

    private fun errorHtml(u: String, d: String): String =
        "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>" +
            "<style>body{margin:0;background:#060304;color:#f4f0ff;font-family:sans-serif;padding:48px 24px;text-align:center}" +
            "h2{margin:24px 0 8px}p{color:#9e92be;word-break:break-all;font-size:14px}" +
            "a{display:inline-block;margin-top:24px;padding:12px 28px;border-radius:26px;background:linear-gradient(90deg,#ff1a35,#b3001b);color:#fff;text-decoration:none;font-weight:700}</style></head><body>" +
            "<h2>Page khola gelo na</h2><p>${esc(d)}</p><p>${esc(u)}</p>" +
            "<p style='font-size:12px'>Tip: ⋮ menu → Anti-block / Network theke DNS, DPI bypass ba proxy bodle dekho</p>" +
            "<a href=\"${esc(u)}\">Abar chesta koro</a></body></html>"

    // ---------------- web clients ----------------

    private fun isAd(host: String?): Boolean {
        if (host == null) return false
        for (d in AD_HOSTS) if (host == d || host.endsWith(".$d")) return true
        return false
    }

    private fun client(t: Tab) = object : WebViewClient() {

        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val u = request?.url ?: return true
            return when (u.scheme?.lowercase()) {
                "http", "https", "about", "blob", "data" -> false
                "intent" -> {
                    try {
                        val fb = Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME)
                            .getStringExtra("browser_fallback_url")
                        if (fb != null && (fb.startsWith("https://") || fb.startsWith("http://"))) {
                            view?.loadUrl(fb)
                        }
                    } catch (e: Exception) { }
                    true
                }
                else -> {
                    toast("Ei link app e khulbe na (private mode)")
                    true
                }
            }
        }

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            if (adblock && request != null && !request.isForMainFrame && isAd(request.url.host)) {
                return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
            }
            return super.shouldInterceptRequest(view, request)
        }

        override fun onPageStarted(view: WebView?, pageUrl: String?, favicon: Bitmap?) {
            super.onPageStarted(view, pageUrl, favicon)
            if (pageUrl != null) t.home = pageUrl.startsWith(HOME_BASE)
            if (isCur(t)) {
                bar.visibility = View.VISIBLE
                bar.progress = 5
                showUrl(if (t.home) null else pageUrl)
            }
        }

        override fun onPageFinished(view: WebView?, pageUrl: String?) {
            super.onPageFinished(view, pageUrl)
            t.title = view?.title ?: ""
            if (isCur(t)) {
                bar.visibility = View.INVISIBLE
                showUrl(if (t.home) null else (view?.url ?: pageUrl))
            }
        }

        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
            if (view == null || request == null || !request.isForMainFrame) return
            val u = request.url
            val host = u.host
            if (u.scheme == "https" && host != null &&
                t.autoHttps?.equals(host, ignoreCase = true) == true
            ) {
                t.autoHttps = null
                toast("HTTPS hoy nai, HTTP te chesta korchi")
                view.loadUrl(u.buildUpon().scheme("http").build().toString())
                return
            }
            val desc = error?.description?.toString() ?: "Unknown error"
            val us = u.toString()
            if (doh && desc.contains("PROXY", ignoreCase = true)) {
                doh = false
                applyDoh()
                toast("Secure DNS bondho kore abar chesta korchi")
                view.loadUrl(us)
                return
            }
            view.loadDataWithBaseURL(us, errorHtml(us, desc), "text/html", "UTF-8", us)
        }

        override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
            if (handler == null || error == null) return
            val host = Uri.parse(error.url).host ?: ""
            if (sslOk.contains(host)) {
                handler.proceed()
                return
            }
            AlertDialog.Builder(this@BrowserActivity)
                .setTitle("Certificate somoshya")
                .setMessage("$host er security certificate thik nai. Tobu chalu rakhbe?\n(Password / card info dewa thik na)")
                .setPositiveButton("Proceed") { _, _ -> sslOk.add(host); handler.proceed() }
                .setNegativeButton("Back") { _, _ -> handler.cancel() }
                .setOnCancelListener { handler.cancel() }
                .show()
        }
    }

    private fun chrome(t: Tab) = object : WebChromeClient() {

        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            if (isCur(t)) {
                bar.progress = newProgress
                bar.visibility = if (newProgress >= 100) View.INVISIBLE else View.VISIBLE
            }
        }

        override fun onReceivedTitle(view: WebView?, title: String?) {
            t.title = title ?: ""
        }

        override fun onCreateWindow(
            view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?
        ): Boolean {
            if (!isUserGesture || resultMsg == null || tabs.size >= MAX_TABS) return false
            val tr = resultMsg.obj as? WebView.WebViewTransport ?: return false
            val nt = addTab(null)
            tr.webView = nt.web
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView?) {
            holder.post {
                val i = tabs.indexOfFirst { it.web === window }
                if (i >= 0) closeTab(i)
            }
        }

        override fun onShowCustomView(view: View?, callback: WebChromeClient.CustomViewCallback?) {
            showCustom(view, callback)
        }

        override fun onHideCustomView() {
            hideCustom()
        }

        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: WebChromeClient.FileChooserParams?
        ): Boolean {
            fileCb?.onReceiveValue(null)
            fileCb = filePathCallback
            val i = Intent(Intent.ACTION_GET_CONTENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = "*/*"
            if (fileChooserParams?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            busy = true
            return try {
                @Suppress("DEPRECATION")
                startActivityForResult(i, REQ_FILE)
                true
            } catch (e: Exception) {
                busy = false
                fileCb?.onReceiveValue(null)
                fileCb = null
                false
            }
        }

        override fun onPermissionRequest(request: PermissionRequest?) {
            request?.deny()
        }

        override fun onGeolocationPermissionsShowPrompt(
            origin: String?, callback: GeolocationPermissions.Callback?
        ) {
            callback?.invoke(origin, false, false)
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_FILE) {
            val res = WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            fileCb?.onReceiveValue(res)
            fileCb = null
        }
    }

    // ---------------- fullscreen video ----------------

    @Suppress("DEPRECATION")
    private fun showCustom(v: View?, cb: WebChromeClient.CustomViewCallback?) {
        if (v == null) return
        if (customView != null) { cb?.onCustomViewHidden(); return }
        customView = v
        customCb = cb
        v.setBackgroundColor(Color.BLACK)
        rootFrame.addView(v, FrameLayout.LayoutParams(-1, -1))
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }

    @Suppress("DEPRECATION")
    private fun hideCustom() {
        val v = customView ?: return
        rootFrame.removeView(v)
        customView = null
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        customCb?.onCustomViewHidden()
        customCb = null
    }

    // ---------------- menu ----------------

    private fun menu() {
        val items = arrayOf(
            "New tab",
            "Home",
            "Reload",
            if (desktop) "Desktop site: ON" else "Desktop site: OFF",
            if (adblock) "Ad block: ON" else "Ad block: OFF",
            "Search engine: ${engines[engine].first}",
            "Copy link",
            "Clear cookies & cache",
            if (doh) "Anti-block / Network: ON" else "Anti-block / Network: OFF",
            "Find in page"
        )
        AlertDialog.Builder(this)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> addTab(HOME)
                    1 -> tabs.getOrNull(cur)?.let { openHome(it) }
                    2 -> curWeb()?.reload()
                    3 -> {
                        desktop = !desktop
                        for (t in tabs) applyUa(t.web)
                        curWeb()?.reload()
                        toast(if (desktop) "Desktop site ON" else "Desktop site OFF")
                    }
                    4 -> {
                        adblock = !adblock
                        curWeb()?.reload()
                        toast(if (adblock) "Ad block ON" else "Ad block OFF")
                    }
                    5 -> engineDialog()
                    6 -> {
                        val u = curWeb()?.url
                        if (u != null && !tabs[cur].home) copy(u) else toast("Copy korar moto link nai")
                    }
                    7 -> clearData()
                    8 -> netDialog()
                    9 -> findDialog()
                    else -> {
                    }
                }
            }
            .show()
    }

    private fun saveNet() {
        getSharedPreferences("hbx_prefs", MODE_PRIVATE).edit()
            .putBoolean("doh", doh).putInt("dns_mode", dnsMode)
            .putBoolean("frag", frag).putString("upstream", upstreamStr).apply()
        applyDoh()
        curWeb()?.reload()
    }

    private fun netDialog() {
        val dnsNames = arrayOf("Auto (Cloudflare + Google)", "Cloudflare", "Google", "System DNS")
        val up = DohProxy.parseUpstream(upstreamStr)
        val items = arrayOf(
            if (doh) "Anti-block: ON" else "Anti-block: OFF",
            "Secure DNS: ${dnsNames[dnsMode]}",
            if (frag) "DPI bypass (SNI split): ON" else "DPI bypass (SNI split): OFF",
            if (up == null) "Own proxy / VPN server: not set" else "Own proxy: ${up.host}:${up.port}",
            "Test connection"
        )
        AlertDialog.Builder(this)
            .setTitle("Anti-block / Network")
            .setItems(items) { _, w ->
                when (w) {
                    0 -> { doh = !doh; saveNet(); toast(if (doh) "Anti-block ON" else "Anti-block OFF") }
                    1 -> dnsDialog(dnsNames)
                    2 -> { frag = !frag; saveNet(); toast(if (frag) "DPI bypass ON" else "DPI bypass OFF") }
                    3 -> proxyDialog()
                    4 -> testNet()
                }
            }
            .show()
    }

    private fun dnsDialog(names: Array<String>) {
        AlertDialog.Builder(this)
            .setTitle("Secure DNS")
            .setSingleChoiceItems(names, dnsMode) { d, w ->
                dnsMode = w
                d.dismiss()
                saveNet()
                toast(names[w])
            }
            .show()
    }

    private fun proxyDialog() {
        val et = EditText(this)
        et.setText(upstreamStr)
        et.hint = "socks5://user:pass@host:port  ba  http://host:port"
        et.setSingleLine(true)
        et.setPadding(dp(20), dp(12), dp(20), dp(12))
        AlertDialog.Builder(this)
            .setTitle("Own proxy / VPN server")
            .setMessage("Tomar nijer SOCKS5 ba HTTP proxy server dile shob traffic oi server diye jabe (shudhu ei browser e).")
            .setView(et)
            .setPositiveButton("Save") { _, _ ->
                val v = et.text.toString().trim()
                if (v.isNotEmpty() && DohProxy.parseUpstream(v) == null) {
                    toast("Format thik na")
                } else {
                    upstreamStr = v
                    saveNet()
                    toast(if (v.isEmpty()) "Proxy bondho" else "Proxy set")
                }
            }
            .setNeutralButton("Clear") { _, _ -> upstreamStr = ""; saveNet(); toast("Proxy bondho") }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun testNet() {
        toast("Test cholche...")
        Thread {
            val r = try { DohProxy.test() } catch (e: Exception) { "Test fail: ${e.message}" }
            runOnUiThread {
                if (!isFinishing) {
                    AlertDialog.Builder(this)
                        .setTitle("Connection test")
                        .setMessage(r)
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }.start()
    }

    private fun findDialog() {
        val et = EditText(this)
        et.hint = "Page e khujo"
        et.setSingleLine(true)
        et.setPadding(dp(20), dp(12), dp(20), dp(12))
        AlertDialog.Builder(this)
            .setTitle("Find in page")
            .setView(et)
            .setPositiveButton("Find") { _, _ -> curWeb()?.findAllAsync(et.text.toString()) }
            .setNeutralButton("Next") { _, _ -> curWeb()?.findNext(true) }
            .setNegativeButton("Clear") { _, _ -> curWeb()?.clearMatches() }
            .show()
    }

    private fun engineDialog() {
        val names = Array(engines.size) { engines[it].first }
        AlertDialog.Builder(this)
            .setTitle("Search engine")
            .setSingleChoiceItems(names, engine) { d, w ->
                engine = w
                getSharedPreferences("hbx_prefs", MODE_PRIVATE).edit().putInt("engine", w).apply()
                d.dismiss()
                toast(engines[w].first)
            }
            .show()
    }

    private fun clearData() {
        try {
            for (t in tabs) {
                t.web.clearCache(true)
                t.web.clearHistory()
                t.web.clearFormData()
            }
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            toast("Cookies & cache muche gelo")
        } catch (e: Exception) { }
    }

    private fun copy(s: String) {
        try {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("link", s))
            toast("Copied")
        } catch (e: Exception) { }
    }

    // ---------------- long press + downloads ----------------

    private fun onLongPress(w: WebView): Boolean {
        val r = w.hitTestResult
        val ex = r.extra ?: return false
        return when (r.type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                AlertDialog.Builder(this)
                    .setTitle(ex.take(60))
                    .setItems(arrayOf("Open in new tab", "Copy link")) { _, i -> linkAction(i, ex) }
                    .show()
                true
            }
            WebView.HitTestResult.IMAGE_TYPE, WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                AlertDialog.Builder(this)
                    .setTitle(ex.take(60))
                    .setItems(arrayOf("Save image to Vault", "Open image in new tab")) { _, i -> imageAction(i, ex) }
                    .show()
                true
            }
            else -> false
        }
    }

    private fun linkAction(i: Int, link: String) {
        if (i == 0) {
            if (tabs.size < MAX_TABS) addTab(link) else toast("Onek tab khola")
        } else {
            copy(link)
        }
    }

    private fun imageAction(i: Int, img: String) {
        if (i == 0) {
            askDownload(img, null, null, null)
        } else if (tabs.size < MAX_TABS) {
            addTab(img)
        }
    }

    private fun askDownload(u: String, ua: String?, cd: String?, mime: String?) {
        if (!(u.startsWith("http://") || u.startsWith("https://"))) {
            toast("Ei type download support kore na")
            return
        }
        val name = URLUtil.guessFileName(u, cd, mime)
        AlertDialog.Builder(this)
            .setTitle("Vault e save korbo?")
            .setMessage(name)
            .setPositiveButton("Save") { _, _ -> download(u, ua, name, mime) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun download(u: String, ua: String?, name: String, mime: String?) {
        val app = applicationContext
        val referer = curWeb()?.url ?: u
        val agent = ua ?: mobileUa()
        toast("Download shuru: $name")
        Thread {
            val id = UUID.randomUUID().toString()
            try {
                val conn = URL(u).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("User-Agent", agent)
                conn.setRequestProperty("Referer", referer)
                val ck = CookieManager.getInstance().getCookie(u)
                if (ck != null) conn.setRequestProperty("Cookie", ck)
                val code = conn.responseCode
                if (code !in 200..299) throw IOException("HTTP $code")
                var type = (conn.contentType ?: mime ?: "application/octet-stream")
                    .substringBefore(';').trim()
                if (type.isEmpty() || type == "application/octet-stream") {
                    val ext = name.substringAfterLast('.', "").lowercase()
                    MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { type = it }
                }
                val size = conn.inputStream.use { Vault.store(app, it, id) }
                Vault.add(app, Vault.Item(id, name, type, size))
                runOnUiThread { toast("Vault e save holo: $name") }
            } catch (e: Exception) {
                Vault.discard(app, id)
                runOnUiThread { toast("Download fail holo") }
            }
        }.start()
    }

    // ---------------- lifecycle / wipe ----------------

    private fun wipe() {
        if (cleaned || !ready) return
        cleaned = true
        try {
            fileCb?.onReceiveValue(null)
            fileCb = null
            for (t in tabs) {
                t.web.stopLoading()
                t.web.clearCache(true)
                t.web.clearHistory()
                t.web.clearFormData()
            }
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            for (t in tabs) {
                (t.web.parent as? ViewGroup)?.removeView(t.web)
                t.web.destroy()
            }
            tabs.clear()
        } catch (e: Exception) { }
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                ProxyController.getInstance().clearProxyOverride(Executor { it.run() }, Runnable { })
            }
        } catch (e: Exception) { }
        DohProxy.stop()
    }

    override fun onResume() {
        super.onResume()
        busy = false
        Vault.closeHome = false
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !busy) {
            Vault.unlocked = false
            wipe()
            finish()
        }
    }

    override fun onDestroy() {
        wipe()
        super.onDestroy()
    }
}
