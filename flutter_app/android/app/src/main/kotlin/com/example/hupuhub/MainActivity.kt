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

class MainActivity : FlutterActivity() {
    private var pendingResult: MethodChannel.Result? = null
    private var pendingKind: String = ""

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
                        try {
                            val intent = Intent(this, LoginActivity::class.java)
                                .putExtra("mode", "webwrite")
                            val args = call.arguments as? Map<*, *>
                            args?.forEach { (k, v) ->
                                intent.putExtra(k.toString(), v?.toString() ?: "")
                            }
                            startActivityForResult(intent, 4103)
                        } catch (e: Exception) {
                            pendingResult = null
                            result.error("no_login", "无法打开校验页", null)
                        }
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
