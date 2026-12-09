package com.hbx.music

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.net.URLEncoder

class BrowserActivity : Activity() {

    private lateinit var web: WebView
    private lateinit var url: EditText
    private lateinit var bar: ProgressBar
    private var cleaned = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        if (!Vault.unlocked) { finish(); return }

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.background = screenBg()

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.setPadding(dp(8), dp(8), dp(8), dp(8))

        val back = label("‹", 28f, UI.ACCENT, true)
        back.gravity = Gravity.CENTER
        back.setOnClickListener { if (web.canGoBack()) web.goBack() else finish() }
        top.addView(back, LinearLayout.LayoutParams(dp(40), dp(40)))

        url = EditText(this)
        url.hint = "Search ba https:// link"
        url.setHintTextColor(UI.MUTED)
        url.setTextColor(UI.TEXT)
        url.textSize = 14f
        url.isSingleLine = true
        url.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        url.imeOptions = EditorInfo.IME_ACTION_GO
        url.background = rounded(UI.CARD, dp(20).toFloat())
        url.setPadding(dp(16), dp(8), dp(16), dp(8))
        url.setOnEditorActionListener { _, _, _ -> go(url.text.toString()); true }
        val ulp = LinearLayout.LayoutParams(0, -2, 1f)
        ulp.setMargins(dp(4), 0, dp(8), 0)
        top.addView(url, ulp)

        val goBtn = gradButton("Go")
        goBtn.setOnClickListener { go(url.text.toString()) }
        top.addView(goBtn)
        root.addView(top)

        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.max = 100
        bar.progressTintList = android.content.res.ColorStateList.valueOf(UI.ACCENT)
        bar.visibility = View.INVISIBLE
        root.addView(bar, LinearLayout.LayoutParams(-1, dp(3)))

        web = WebView(this)
        web.setBackgroundColor(Color.WHITE)
        setupWeb()
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        Toast.makeText(this, "Private mode: history/cookies exit korle muche jabe", Toast.LENGTH_SHORT).show()
        go("https://duckduckgo.com")
    }

    private fun setupWeb() {
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.cacheMode = WebSettings.LOAD_NO_CACHE
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.setGeolocationEnabled(false)
        s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        s.javaScriptCanOpenWindowsAutomatically = false
        s.setSupportMultipleWindows(false)
        s.safeBrowsingEnabled = true
        s.setSupportZoom(true)
        s.builtInZoomControls = true
        s.displayZoomControls = false

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false)

        web.setDownloadListener { _, _, _, _, _ ->
            Toast.makeText(this, "Download blocked (private mode)", Toast.LENGTH_SHORT).show()
        }

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val u = request.url
                return when (u.scheme?.lowercase()) {
                    "https" -> false
                    "http" -> {
                        view.loadUrl(u.buildUpon().scheme("https").build().toString())
                        true
                    }
                    else -> true
                }
            }

            override fun onPageStarted(view: WebView, pageUrl: String?, favicon: Bitmap?) {
                bar.visibility = View.VISIBLE
                if (pageUrl != null && !url.hasFocus()) url.setText(pageUrl)
            }

            override fun onPageFinished(view: WebView, pageUrl: String?) {
                bar.visibility = View.INVISIBLE
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                bar.progress = newProgress
            }
        }
    }

    private fun go(raw: String) {
        val t = raw.trim()
        if (t.isEmpty()) return
        val target = when {
            t.contains(" ") || !t.contains(".") ->
                "https://duckduckgo.com/?q=" + URLEncoder.encode(t, "UTF-8")
            t.startsWith("https://") -> t
            t.startsWith("http://") -> "https://" + t.removePrefix("http://")
            t.contains("://") -> {
                Toast.makeText(this, "Ei link allowed na", Toast.LENGTH_SHORT).show()
                return
            }
            else -> "https://$t"
        }
        url.clearFocus()
        web.loadUrl(target)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    private fun wipe() {
        if (cleaned) return
        cleaned = true
        try {
            web.stopLoading()
            web.clearCache(true)
            web.clearHistory()
            web.clearFormData()
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            (web.parent as? ViewGroup)?.removeView(web)
            web.destroy()
        } catch (e: Exception) { }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            Vault.unlocked = false
            wipe()
            finish()
        }
    }

    override fun onDestroy() {
        if (::web.isInitialized) wipe()
        super.onDestroy()
    }
}
