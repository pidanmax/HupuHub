package com.example.hupuhub

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import org.json.JSONObject

class MainActivity : FlutterActivity() {
    private var pendingResult: MethodChannel.Result? = null
    private var pendingKind: String = ""
    private var hiddenWebView: WebView? = null
    private var webWriteDispatched = false
    private var webWriteFinished = false
    private val handler = Handler(Looper.getMainLooper())

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "hupuhub/native")
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    // 应用私有持久目录（升级保留登录/设置），勿用 cacheDir
                    "appDir" -> result.success(filesDir.absolutePath)
                    "pickImages" -> {
                        if (pendingResult != null) {
                            result.error("busy", "已有操作进行中", null)
                            return@setMethodCallHandler
                        }
                        pendingResult = result
                        pendingKind = "pick"
                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "image/*"
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                        }
                        try {
                            startActivityForResult(intent, 4101)
                        } catch (e: Exception) {
                            pendingResult = null
                            result.error("no_picker", "无法打开图片选择器", null)
                        }
                    }
                    "refreshCookies" -> {
                        if (pendingResult != null) {
                            result.error("busy", "已有操作进行中", null)
                            return@setMethodCallHandler
                        }
                        pendingResult = result
                        pendingKind = "login"
                        try {
                            startActivityForResult(
                                Intent(this, LoginActivity::class.java)
                                    .putExtra("mode", "refresh")
                                    .putExtra(
                                        "cookie",
                                        call.argument<String>("cookie") ?: ""
                                    ), 4102
                            )
                        } catch (e: Exception) {
                            pendingResult = null
                            result.error("no_login", "无法打开安全校验页", null)
                        }
                    }
                    "webWrite" -> {
                        if (pendingResult != null) {
                            result.error("busy", "已有操作进行中", null)
                            return@setMethodCallHandler
                        }
                        pendingResult = result
                        pendingKind = "webwrite"
                        val args = mutableMapOf<String, String>()
                        (call.arguments as? Map<*, *>)?.forEach { (k, v) ->
                            args[k.toString()] = v?.toString() ?: ""
                        }
                        startHiddenWebWrite(args)
                    }
                    "webLogin" -> {
                        if (pendingResult != null) {
                            result.error("busy", "已有操作进行中", null)
                            return@setMethodCallHandler
                        }
                        pendingResult = result
                        pendingKind = "login"
                        try {
                            startActivityForResult(
                                Intent(this, LoginActivity::class.java), 4102
                            )
                        } catch (e: Exception) {
                            pendingResult = null
                            result.error("no_login", "无法打开登录页", null)
                        }
                    }
                    "openUrl" -> {
                        try {
                            startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(call.argument<String>("url") ?: "")
                                )
                            )
                            result.success(true)
                        } catch (e: Exception) {
                            result.success(false)
                        }
                    }
                    "installApk" -> {
                        // Android 8+ 需「安装未知应用」授权，未授权回 no_permission 引导
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                            !packageManager.canRequestPackageInstalls()
                        ) {
                            result.success("no_permission")
                        } else {
                            try {
                                val file = File(call.argument<String>("path") ?: "")
                                val uri = FileProvider.getUriForFile(
                                    this, "$packageName.fileprovider", file
                                )
                                startActivity(
                                    Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(
                                            uri,
                                            "application/vnd.android.package-archive"
                                        )
                                        addFlags(
                                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                                Intent.FLAG_ACTIVITY_NEW_TASK
                                        )
                                    }
                                )
                                result.success("ok")
                            } catch (e: Exception) {
                                result.success("error")
                            }
                        }
                    }
                    "requestInstallPermission" -> {
                        try {
                            startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:$packageName")
                                )
                            )
                            result.success(true)
                        } catch (e: Exception) {
                            result.success(false)
                        }
                    }
                    else -> result.notImplemented()
                }
            }
    }


    // 无感写操作：当前 Activity 内 1px 透明 WebView 离屏执行，
    // 用户停留在帖子页，不打开新页面、不闪屏。
    private fun startHiddenWebWrite(args: Map<String, String>) {
        webWriteDispatched = false
        webWriteFinished = false
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        val wv = WebView(this)
        hiddenWebView = wv
        cm.setAcceptThirdPartyCookies(wv, true)
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.settings.userAgentString =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        wv.alpha = 0f
        val decor = window.decorView as ViewGroup
        decor.addView(wv, FrameLayout.LayoutParams(1, 1))
        args["cookie"]?.let { raw ->
            for (part in raw.split(";")) {
                val pair = part.trim()
                if (pair.contains("=")) {
                    cm.setCookie("https://bbs.hupu.com", "$pair; Domain=.hupu.com; Path=/")
                }
            }
            cm.flush()
        }
        wv.addJavascriptInterface(object {
            @JavascriptInterface
            fun postResult(json: String) {
                handler.post { finishHiddenWebWrite(json) }
            }
        }, "HupuBridge")
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url == null || url.contains("passport.hupu.com")) return
                if (!webWriteDispatched) waitReadyHidden(args, 0)
            }
        }
        val tid = args["tid"] ?: ""
        val url = if (args["action"] == "createThread") {
            "https://bbs.hupu.com/newpost?tabkey=1"
        } else {
            "https://bbs.hupu.com/$tid-1.html"
        }
        wv.loadUrl(url)
        handler.postDelayed({
            if (!webWriteFinished) {
                val stage = if (webWriteDispatched) "fetch_timeout" else "page_timeout"
                finishHiddenWebWrite(
                    JSONObject().put("stage", stage)
                        .put("sent", webWriteDispatched).toString()
                )
            }
        }, 30000)
    }

    private fun waitReadyHidden(args: Map<String, String>, n: Int) {
        val wv = hiddenWebView ?: return
        if (webWriteFinished || webWriteDispatched) return
        wv.evaluateJavascript(
            "(function(){var m=document.cookie.match(/(?:^|; )smidV2=([^;]*)/);" +
                "return m?m[1].length:0;})()"
        ) { v ->
            val len = v?.trim('"')?.toIntOrNull() ?: 0
            if (len >= 20 || n >= 12) {
                if (!webWriteFinished && !webWriteDispatched) {
                    webWriteDispatched = true
                    hiddenWebView?.evaluateJavascript(
                        WebWrite.buildJs(args["action"] ?: "", args), null
                    )
                }
            } else {
                handler.postDelayed({ waitReadyHidden(args, n + 1) }, 500)
            }
        }
    }

    private fun finishHiddenWebWrite(json: String) {
        if (webWriteFinished) return
        webWriteFinished = true
        val result = pendingResult
        pendingResult = null
        pendingKind = ""
        hiddenWebView?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.destroy()
        }
        hiddenWebView = null
        result?.success(json)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val result = pendingResult ?: return
        if (requestCode == 4101 && pendingKind == "pick") {
            pendingResult = null
            if (resultCode != Activity.RESULT_OK || data == null) {
                result.success(emptyList<ByteArray>())
                return
            }
            val uris = mutableListOf<Uri>()
            val clip = data.clipData
            if (clip != null) {
                for (i in 0 until clip.itemCount) {
                    clip.getItemAt(i).uri?.let { uris.add(it) }
                }
            } else {
                data.data?.let { uris.add(it) }
            }
            Thread {
                val images = mutableListOf<ByteArray>()
                for (uri in uris.take(9)) {
                    try {
                        contentResolver.openInputStream(uri)?.use { input ->
                            images.add(input.readBytes())
                        }
                    } catch (_: Exception) {
                    }
                }
                runOnUiThread { result.success(images) }
            }.start()
        } else if (requestCode == 4103 && pendingKind == "webwrite") {
            pendingResult = null
            if (resultCode == Activity.RESULT_OK) {
                result.success(data?.getStringExtra("web_result") ?: "")
            } else {
                result.success("")
            }
        } else if (requestCode == 4102 && pendingKind == "login") {
            pendingResult = null
            if (resultCode == Activity.RESULT_OK) {
                val status = data?.getStringExtra("risk_status") ?: "ok"
                result.success("$status\n" + (data?.getStringExtra("cookie") ?: ""))
            } else {
                result.success("")
            }
        }
    }
}
