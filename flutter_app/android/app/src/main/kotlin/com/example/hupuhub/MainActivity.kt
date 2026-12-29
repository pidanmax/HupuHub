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
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.graphics.Color
import android.view.Gravity
import android.content.res.Configuration
import org.json.JSONObject
import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : FlutterActivity() {
    private var pendingResult: MethodChannel.Result? = null
    private var pendingKind: String = ""
    private var hiddenWebView: WebView? = null
    private var webWriteOverlay: FrameLayout? = null
    private var webWriteDispatched = false
    private var webWriteFinished = false
    private val handler = Handler(Looper.getMainLooper())
    // 写操作独立队列：与登录/选图 pendingResult 完全分离，
    // 任一残留不再让点亮报 busy 卡死；连续点亮多条排队依次执行。
    private data class WebWriteTask(
        val args: Map<String, String>, val result: MethodChannel.Result
    )
    private val webWriteQueue = ArrayDeque<WebWriteTask>()
    private var webWriteRunning = false
    private var webWriteGeneration = 0
    private var webWriteTimeout: Runnable? = null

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
                        val args = mutableMapOf<String, String>()
                        (call.arguments as? Map<*, *>)?.forEach { (k, v) ->
                            args[k.toString()] = v?.toString() ?: ""
                        }
                        webWriteQueue.addLast(WebWriteTask(args, result))
                        processNextWebWrite()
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
                    "requestNotificationPermission" -> {
                        if (Build.VERSION.SDK_INT < 33 ||
                            ContextCompat.checkSelfPermission(
                                this, Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            result.success(true)
                        } else {
                            pendingResult = result
                            pendingKind = "notify"
                            ActivityCompat.requestPermissions(
                                this,
                                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                                4103
                            )
                        }
                    }
                    "openNotificationSettings" -> {
                        try {
                            startActivity(
                                Intent(
                                    Settings.ACTION_APP_NOTIFICATION_SETTINGS
                                ).putExtra(
                                    Settings.EXTRA_APP_PACKAGE, packageName
                                )
                            )
                            result.success(true)
                        } catch (e: Exception) {
                            result.success(false)
                        }
                    }
                    "showNotification" -> {
                        MatchNotifyReceiver.show(
                            this,
                            call.argument<Int>("id") ?: 0,
                            call.argument<String>("title") ?: "比赛提醒",
                            call.argument<String>("body") ?: ""
                        )
                        result.success(true)
                    }
                    "scheduleNotifications" -> {
                        // 全量重排：先取消旧闹钟（id 列表存 prefs），再排新的
                        val prefs = getSharedPreferences(
                            "match_notify", Context.MODE_PRIVATE)
                        val alarm = getSystemService(Context.ALARM_SERVICE)
                            as AlarmManager
                        prefs.getStringSet("ids", emptySet())?.forEach { old ->
                            val pi = PendingIntent.getBroadcast(
                                this, old.toIntOrNull() ?: 0,
                                Intent(this, MatchNotifyReceiver::class.java),
                                PendingIntent.FLAG_NO_CREATE or
                                    PendingIntent.FLAG_IMMUTABLE
                            )
                            if (pi != null) {
                                alarm.cancel(pi)
                                pi.cancel()
                            }
                        }
                        val ids = mutableSetOf<String>()
                        val list = call.arguments as? List<*> ?: emptyList<Any>()
                        for (item in list) {
                            val map = item as? Map<*, *> ?: continue
                            val id = (map["id"] as? Number)?.toInt() ?: continue
                            val at = (map["at"] as? Number)?.toLong() ?: continue
                            if (at <= System.currentTimeMillis()) continue
                            val intent = Intent(
                                this, MatchNotifyReceiver::class.java
                            ).apply {
                                putExtra("id", id)
                                putExtra("title", map["title"]?.toString())
                                putExtra("body", map["body"]?.toString())
                            }
                            val pi = PendingIntent.getBroadcast(
                                this, id, intent,
                                PendingIntent.FLAG_UPDATE_CURRENT or
                                    PendingIntent.FLAG_IMMUTABLE
                            )
                            // 非精确闹钟：免 SCHEDULE_EXACT_ALARM 权限，
                            // 开赛前 10 分钟提醒允许系统小幅合并延迟
                            alarm.setAndAllowWhileIdle(
                                AlarmManager.RTC_WAKEUP, at, pi)
                            ids.add(id.toString())
                        }
                        prefs.edit().putStringSet("ids", ids).apply()
                        result.success(true)
                    }
                    "cancelNotifications" -> {
                        val prefs = getSharedPreferences(
                            "match_notify", Context.MODE_PRIVATE)
                        val alarm = getSystemService(Context.ALARM_SERVICE)
                            as AlarmManager
                        prefs.getStringSet("ids", emptySet())?.forEach { old ->
                            val pi = PendingIntent.getBroadcast(
                                this, old.toIntOrNull() ?: 0,
                                Intent(this, MatchNotifyReceiver::class.java),
                                PendingIntent.FLAG_NO_CREATE or
                                    PendingIntent.FLAG_IMMUTABLE
                            )
                            if (pi != null) {
                                alarm.cancel(pi)
                                pi.cancel()
                            }
                        }
                        prefs.edit().remove("ids").apply()
                        result.success(true)
                    }
                    else -> result.notImplemented()
                }
            }
    }


    // 无感写操作：当前 Activity 内 1px 透明 WebView 离屏执行，
    // 用户停留在帖子页，不打开新页面、不闪屏。
    // 锁生命周期：队列串行，成功/失败/超时(20s)/异常/页面错误/
    // Activity 销毁每条路径都走 finishHiddenWebWrite 释放并处理下一条。
    private fun processNextWebWrite() {
        if (webWriteRunning) return
        val task = webWriteQueue.removeFirstOrNull() ?: return
        webWriteRunning = true
        val gen = ++webWriteGeneration
        webWriteDispatched = false
        webWriteFinished = false
        try {
            startHiddenWebWrite(task, gen)
        } catch (e: Exception) {
            finishHiddenWebWrite(
                task, gen,
                JSONObject().put("stage", "page_error")
                    .put("sent", false).toString()
            )
        }
    }

    private fun startHiddenWebWrite(task: WebWriteTask, gen: Int) {
        val args = task.args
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
        // 全屏真实尺寸挂载保证 JS/fetch 不被离屏节流；
        // 上覆不透明原生遮罩，用户只见轻量指示，绝不见网页版。
        val decor = window.decorView as ViewGroup
        decor.addView(wv, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT))
        val night = (resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(if (night) Color.BLACK else Color.WHITE)
            isClickable = true
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        box.addView(ProgressBar(this))
        box.addView(TextView(this).apply {
            text = "正在处理…"
            textSize = 15f
            setTextColor(if (night) Color.WHITE else Color.DKGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        })
        overlay.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        decor.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT))
        webWriteOverlay = overlay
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
                handler.post { finishHiddenWebWrite(task, gen, json) }
            }
        }, "HupuBridge")
        wv.webViewClient = object : WebViewClient() {
            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                if (gen != webWriteGeneration || webWriteFinished) return
                if (url == null || !url.contains("bbs.hupu.com")) return
                if (!webWriteDispatched) waitReadyHidden(task, gen, 0)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (gen != webWriteGeneration || webWriteFinished) return
                if (url == null || url.contains("passport.hupu.com")) return
                if (!webWriteDispatched) waitReadyHidden(task, gen, 0)
            }

            @Deprecated("Deprecated in Java")
            override fun onReceivedError(
                view: WebView?, errorCode: Int, description: String?,
                failingUrl: String?
            ) {
                // 主页面加载失败且 fetch 未发出：释放锁，Dart 可回退原生
                if (!webWriteDispatched &&
                    failingUrl != null && failingUrl.contains("bbs.hupu.com")
                ) {
                    finishHiddenWebWrite(
                        task, gen,
                        JSONObject().put("stage", "page_error")
                            .put("sent", false).toString()
                    )
                }
            }
        }
        val tid = args["tid"] ?: ""
        val url = if (args["action"] == "createThread") {
            "https://bbs.hupu.com/newpost?tabkey=1"
        } else {
            "https://bbs.hupu.com/$tid-1.html"
        }
        // 20 秒强制回收：无论页面/JS 卡在哪一步都销毁 WebView 释放锁
        val timeout = Runnable {
            if (gen == webWriteGeneration && !webWriteFinished) {
                val stage =
                    if (webWriteDispatched) "fetch_timeout" else "page_timeout"
                finishHiddenWebWrite(
                    task, gen,
                    JSONObject().put("stage", stage)
                        .put("sent", webWriteDispatched).toString()
                )
            }
        }
        webWriteTimeout = timeout
        handler.postDelayed(timeout, 15000)
        wv.loadUrl(url)
    }

    private fun waitReadyHidden(task: WebWriteTask, gen: Int, n: Int) {
        // 已有 smidV2（Dart Cookie 注入）跳过数美等待，直接发 fetch
        val rawCookie = task.args["cookie"] ?: ""
        val smid = Regex("smidV2=([^;]*)").find(rawCookie)?.groupValues?.get(1) ?: ""
        if (smid.length >= 20) {
            if (gen == webWriteGeneration && !webWriteFinished &&
                !webWriteDispatched) {
                webWriteDispatched = true
                hiddenWebView?.evaluateJavascript(
                    WebWrite.buildJs(task.args["action"] ?: "", task.args), null)
            }
            return
        }
        val wv = hiddenWebView ?: return
        if (gen != webWriteGeneration || webWriteFinished || webWriteDispatched) return
        wv.evaluateJavascript(
            "(function(){var m=document.cookie.match(/(?:^|; )smidV2=([^;]*)/);" +
                "return m?m[1].length:0;})()"
        ) { v ->
            if (gen != webWriteGeneration || webWriteFinished) return@evaluateJavascript
            val len = v?.trim('"')?.toIntOrNull() ?: 0
            if (len >= 20 || n >= 8) {
                if (!webWriteFinished && !webWriteDispatched) {
                    webWriteDispatched = true
                    hiddenWebView?.evaluateJavascript(
                        WebWrite.buildJs(task.args["action"] ?: "", task.args), null
                    )
                }
            } else {
                handler.postDelayed({ waitReadyHidden(task, gen, n + 1) }, 250)
            }
        }
    }

    private fun finishHiddenWebWrite(task: WebWriteTask, gen: Int, json: String) {
        if (gen != webWriteGeneration || webWriteFinished) return
        webWriteFinished = true
        webWriteTimeout?.let { handler.removeCallbacks(it) }
        webWriteTimeout = null
        try {
            webWriteOverlay?.let { ov ->
                (ov.parent as? ViewGroup)?.removeView(ov)
            }
            webWriteOverlay = null
            hiddenWebView?.let { wv ->
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.stopLoading()
                wv.destroy()
            }
        } catch (_: Exception) {
        }
        hiddenWebView = null
        webWriteRunning = false
        try {
            task.result.success(json)
        } catch (_: Exception) {
        }
        processNextWebWrite()
    }

    override fun onDestroy() {
        // 页面销毁：回收 WebView、释放锁、排队任务逐个回未发出，
        // 不让任何 Result 悬空（悬空即下次 busy 卡死根源之一）。
        webWriteTimeout?.let { handler.removeCallbacks(it) }
        webWriteTimeout = null
        try {
            webWriteOverlay?.let { ov ->
                (ov.parent as? ViewGroup)?.removeView(ov)
            }
            webWriteOverlay = null
            hiddenWebView?.let { wv ->
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.stopLoading()
                wv.destroy()
            }
        } catch (_: Exception) {
        }
        hiddenWebView = null
        webWriteRunning = false
        webWriteFinished = true
        webWriteGeneration++
        while (true) {
            val t = webWriteQueue.removeFirstOrNull() ?: break
            try {
                t.result.success(
                    JSONObject().put("stage", "page_error")
                        .put("sent", false).toString()
                )
            } catch (_: Exception) {
            }
        }
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 4103 && pendingKind == "notify") {
            val result = pendingResult
            pendingResult = null
            pendingKind = ""
            result?.success(
                grantResults.isNotEmpty() &&
                    grantResults[0] == PackageManager.PERMISSION_GRANTED
            )
        }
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
