package com.example.hupuhub

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView

class LoginActivity : Activity() {
    private lateinit var webView: WebView
    private var finished = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        val title = TextView(this).apply {
            text = "虎扑登录"
            textSize = 18f
            setTextColor(Color.rgb(25, 25, 25))
            gravity = Gravity.CENTER_VERTICAL
            setPadding(48, 36, 48, 36)
        }
        webView = WebView(this)
        root.addView(
            title,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(
            webView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        setContentView(root)

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url == null || url.contains("passport.hupu.com")) return
                checkLogin()
            }
        }
        webView.loadUrl("https://passport.hupu.com/pc/login?project=www&from=pc")
    }

    private fun checkLogin() {
        if (finished) return
        val manager = CookieManager.getInstance()
        val merged = linkedMapOf<String, String>()
        val domains = listOf(
            "https://hupu.com",
            "https://bbs.hupu.com",
            "https://my.hupu.com",
            "https://passport.hupu.com",
            "https://m.hupu.com"
        )
        for (domain in domains) {
            val raw = manager.getCookie(domain) ?: continue
            for (part in raw.split(";")) {
                val pair = part.trim()
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    merged[pair.substring(0, eq)] = pair.substring(eq + 1)
                }
            }
        }
        val u = merged["u"]
        if (u.isNullOrEmpty()) return
        finished = true
        val cookie = merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
        setResult(Activity.RESULT_OK, Intent().putExtra("cookie", cookie))
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }
}
