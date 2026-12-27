package com.example.hupuhub

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView

class LoginActivity : Activity() {
    private lateinit var webView: WebView
    private var finished = false
    private var waitingRisk = false
    private var polls = 0
    private val handler = Handler(Looper.getMainLooper())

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
        if (intent.getStringExtra("mode") == "refresh") {
            title.text = "安全校验"
            waitingRisk = true
            webView.loadUrl("https://bbs.hupu.com/")
            pollRisk()
        } else {
            webView.loadUrl("https://passport.hupu.com/pc/login?project=www&from=pc")
        }
    }

    private fun mergedCookies(): LinkedHashMap<String, String> {
        val manager = CookieManager.getInstance()
        val merged = linkedMapOf<String, String>()
        // 后写覆盖先写：bbs 最后，论坛域新值优先，避免 m 域旧 smidV2 覆盖
        val domains = listOf(
            "https://m.hupu.com",
            "https://passport.hupu.com",
            "https://my.hupu.com",
            "https://hupu.com",
            "https://bbs.hupu.com"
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
        return merged
    }

    private fun finishWith(merged: Map<String, String>, status: String = "ok") {
        if (finished) return
        finished = true
        val cookie = merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
        setResult(
            Activity.RESULT_OK,
            Intent().putExtra("cookie", cookie).putExtra("risk_status", status)
        )
        finish()
    }

    // smidV2 是数美 JS SDK 在页面里生成的 Cookie，服务器不下发；
    // 登录刚跳转就收 Cookie 必然缺失，写操作被判账号风险。
    // 登录后打开论坛页等 JS 生成（最多约 10 秒）再回带全部 Cookie。
    private fun pollRisk() {
        handler.postDelayed({
            if (finished) return@postDelayed
            polls++
            val merged = mergedCookies()
            val hasRisk = (merged["smidV2"]?.length ?: 0) >= 20
            if (hasRisk) {
                finishWith(merged, "ok")
            } else if (polls >= 20) {
                finishWith(merged, "timeout")
            } else {
                pollRisk()
            }
        }, 500)
    }

    private fun checkLogin() {
        if (finished || waitingRisk) return
        val merged = mergedCookies()
        val u = merged["u"]
        if (u.isNullOrEmpty()) return
        if ((merged["smidV2"]?.length ?: 0) >= 20) {
            finishWith(merged)
            return
        }
        waitingRisk = true
        webView.loadUrl("https://bbs.hupu.com/")
        pollRisk()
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
