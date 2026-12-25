package com.hupux.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.SubcomposeAsyncImage
import com.hupux.desktop.ui.theme.CardBg
import com.hupux.desktop.ui.theme.DividerColor
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * 图片大图查看弹窗：帖子正文 / 评论图片点击后查看，
 * 支持滚轮/双指缩放、按钮缩放、拖拽平移、双击切换、
 * 保存到本地（原生保存对话框）、复制图片链接、在浏览器打开原图。
 * 与 Mac 版 ImageViewerView.swift 对应。
 * 注：GIF 只显示静态帧，保存 / 浏览器打开的是原文件。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ImageViewerDialog(
    url: String,
    onDismiss: () -> Unit
) {
    var scale by remember(url) { mutableStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }
    var saving by remember(url) { mutableStateOf(false) }
    var notice by remember(url) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    fun clamped(value: Float): Float = value.coerceIn(0.25f, 8f)

    fun setScale(value: Float) {
        scale = clamped(value)
        if (scale <= 1f) offset = Offset.Zero
    }

    fun resetZoom() {
        scale = 1f
        offset = Offset.Zero
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.92f)
                .widthIn(max = 1100.dp)
                .heightIn(max = 860.dp),
            color = CardBg
        ) {
            Column(Modifier.fillMaxSize()) {
                // ── 工具栏 ──────────────────────────────────────────────
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { setScale(scale / 1.25f) },
                        enabled = scale > 0.25f
                    ) { Text("－") }
                    Text(
                        "${(scale * 100).toInt()}%",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        modifier = Modifier.width(52.dp)
                    )
                    OutlinedButton(
                        onClick = { setScale(scale * 1.25f) },
                        enabled = scale < 8f
                    ) { Text("＋") }
                    TextButton(onClick = { resetZoom() }) { Text("适应窗口") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(url))
                        notice = "图片链接已复制"
                    }) { Text("复制链接") }
                    TextButton(onClick = {
                        notice = if (openInBrowser(url)) null else "浏览器打开失败"
                    }) { Text("浏览器打开") }
                    Button(
                        onClick = {
                            if (saving) return@Button
                            saving = true
                            notice = null
                            scope.launch {
                                notice = saveImage(url)
                                saving = false
                            }
                        },
                        enabled = !saving
                    ) { Text(if (saving) "保存中…" else "保存图片") }
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                HorizontalDivider(color = DividerColor)

                // ── 图片区 ──────────────────────────────────────────────
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.88f))
                        .clipToBounds()
                        .onPointerEvent(PointerEventType.Scroll) { event ->
                            val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                            if (delta != 0f) {
                                // 滚轮上滚放大、下滚缩小
                                setScale(scale * if (delta < 0f) 1.1f else 0.9f)
                            }
                        }
                        .pointerInput(url) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = clamped(scale * zoom)
                                scale = newScale
                                offset = if (newScale > 1f) offset + pan else Offset.Zero
                            }
                        }
                        .pointerInput(url) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1f) resetZoom() else setScale(2f)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    SubcomposeAsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            },
                        loading = {
                            Box(Modifier.fillMaxSize(), Alignment.Center) {
                                CircularProgressIndicator(color = Color.White)
                            }
                        },
                        error = {
                            Column(
                                Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text("图片加载失败", color = Color.White, fontSize = 14.sp)
                                Spacer(Modifier.size(10.dp))
                                TextButton(onClick = {
                                    notice = if (openInBrowser(url)) null else "浏览器打开失败"
                                }) { Text("在浏览器打开") }
                            }
                        }
                    )
                }

                notice?.let { msg ->
                    HorizontalDivider(color = DividerColor)
                    Text(
                        msg,
                        fontSize = 12.sp,
                        color = TextSecondary,
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

private fun openInBrowser(url: String): Boolean = try {
    if (Desktop.isDesktopSupported()) {
        Desktop.getDesktop().browse(URI(url))
        true
    } else {
        false
    }
} catch (_: Exception) {
    false
}

/**
 * 先下载校验（状态码 / 非空，404 或防盗链错误页不能当图片存），
 * 再弹原生保存对话框写文件。返回提示文案；用户取消返回 null。
 */
private suspend fun saveImage(url: String): String? = withContext(Dispatchers.IO) {
    try {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        )
        connection.setRequestProperty("Referer", "https://bbs.hupu.com/")
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        val code = connection.responseCode
        if (code !in 200..299) {
            connection.disconnect()
            return@withContext "保存失败：服务器返回 $code"
        }
        val bytes = connection.inputStream.use { it.readBytes() }
        connection.disconnect()
        if (bytes.isEmpty()) return@withContext "保存失败：图片数据为空"

        val filename = url.substringBefore('?').substringAfterLast('/')
            .ifEmpty { "image.jpg" }
        val dialog = FileDialog(null as Frame?, "保存图片", FileDialog.SAVE)
        dialog.file = filename
        dialog.isVisible = true
        val name = dialog.file ?: return@withContext null // 用户取消
        val destination = File(dialog.directory, name)
        destination.writeBytes(bytes)
        "已保存到 ${destination.absolutePath}"
    } catch (e: Exception) {
        "保存失败：${e.message ?: e.javaClass.simpleName}"
    }
}
