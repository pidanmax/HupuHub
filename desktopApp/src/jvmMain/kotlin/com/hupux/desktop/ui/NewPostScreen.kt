package com.hupux.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.hupux.data.scraper.HupuDesktopScraper
import com.hupux.desktop.data.DesktopCookieStorage
import com.hupux.desktop.data.DesktopImageUploader
import com.hupux.desktop.data.pickImageFile
import com.hupux.desktop.data.pickVideoFile
import com.hupux.desktop.ui.theme.AppBg
import com.hupux.desktop.ui.theme.BgGray
import com.hupux.desktop.ui.theme.DividerColor
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import com.hupux.desktop.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Base64

/**
 * 发帖页：纯文字/图片走 createThread；带视频走 createVideoThread
 * （上传视频 → 取封面 → 算 key），与 Mac 版 NewPostView.swift 同一流程，
 * 文件选择用 AWT 原生选择器，上传复用 DesktopImageUploader。
 *
 * @param zoneId 专区 topicId（createThread 的 topicId）
 * @param onPosted 发布成功回调，参数为新帖 tid（服务端未返回时为 0）
 */
@Composable
fun NewPostScreen(
    zoneId: Int,
    zoneName: String,
    desktopScraper: HupuDesktopScraper,
    imageUploader: DesktopImageUploader,
    cookieStorage: DesktopCookieStorage,
    onBack: () -> Unit = {},
    onPosted: (tid: Long) -> Unit = {}
) {
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var imageUrls by remember { mutableStateOf(listOf<String>()) }
    var uploadingImages by remember { mutableStateOf(false) }

    var videoUrl by remember { mutableStateOf<String?>(null) }
    var coverUrl by remember { mutableStateOf<String?>(null) }
    var objectKey by remember { mutableStateOf<String?>(null) }
    var uploadingVideo by remember { mutableStateOf(false) }
    var videoProgress by remember { mutableStateOf(0f) }
    var creationType by remember { mutableStateOf("REPRINT") } // REPRINT=转载, ORIGINAL=原创

    var posting by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val hasVideo = videoUrl != null
    val isBusy = posting || uploadingVideo || uploadingImages
    val isLoggedIn = cookieStorage.isLoggedIn

    fun addImage() {
        if (uploadingImages || posting) return
        if (!isLoggedIn) {
            errorText = "请先在「我的」页登录"
            return
        }
        scope.launch(Dispatchers.IO) {
            uploadingImages = true
            errorText = null
            try {
                val file = pickImageFile()
                if (file != null) {
                    val uploaded = imageUploader.upload(file)
                    imageUrls = imageUrls + uploaded
                }
            } catch (e: Exception) {
                errorText = "图片上传失败：${e.message ?: e.javaClass.simpleName}"
            }
            uploadingImages = false
        }
    }

    fun addVideo() {
        if (uploadingVideo || posting) return
        if (!isLoggedIn) {
            errorText = "请先在「我的」页登录"
            return
        }
        scope.launch(Dispatchers.IO) {
            uploadingVideo = true
            videoProgress = 0f
            errorText = null
            try {
                val file = pickVideoFile()
                if (file != null) {
                    val uploaded = imageUploader.uploadVideo(file) { uploadedBytes, total ->
                        videoProgress =
                            if (total > 0) uploadedBytes.toFloat() / total.toFloat() else 0f
                    }
                    val cover = desktopScraper.getVideoCover(uploaded.videoUrl)
                    coverUrl = cover
                    videoUrl = uploaded.videoUrl
                    objectKey = uploaded.objectKey
                }
            } catch (e: Exception) {
                errorText = "视频上传失败：${e.message ?: e.javaClass.simpleName}"
            }
            uploadingVideo = false
        }
    }

    fun post() {
        if (isBusy) return
        if (!isLoggedIn) {
            errorText = "请先在「我的」页登录"
            return
        }
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) return
        posting = true
        errorText = null
        notice = null
        scope.launch {
            try {
                val desc = content.trim()
                val newTid = withContext(Dispatchers.IO) {
                    val vUrl = videoUrl
                    val cUrl = coverUrl
                    val oKey = objectKey
                    if (vUrl != null && cUrl != null && oKey != null) {
                        val key = Base64.getEncoder().encodeToString(
                            (oKey + System.currentTimeMillis()).toByteArray()
                        )
                        desktopScraper.createVideoThread(
                            topicId = zoneId,
                            title = trimmedTitle,
                            desc = desc,
                            videoUrl = vUrl,
                            coverUrl = cUrl,
                            videoInfoKey = key,
                            creationType = creationType,
                            containsAi = 0
                        )
                    } else {
                        // 桌面编辑器图片格式沿用现有 ZoneDetail 发帖的
                        // <center class="hupu-img">（已验证），正文逐行 <p> 并转义。
                        val textHtml = desc.lines()
                            .filter { it.isNotBlank() }
                            .joinToString("") { "<p>${escapeHtml(it.trim())}</p>" }
                        val imageHtml = imageUrls.joinToString("") {
                            """<center class="hupu-img" src="$it"></center>"""
                        }
                        desktopScraper.createThread(
                            topicId = zoneId,
                            title = trimmedTitle,
                            content = textHtml + imageHtml
                        )
                    }
                }
                posting = false
                // 导航由调用方在 onPosted 里决定（返回/打开新帖），这里不再调 onBack，
                // 避免调用方已 back()+push(新帖) 后又被多 pop 一层。
                onPosted(newTid)
            } catch (e: Exception) {
                // 失败保留草稿，不假成功
                errorText = "发布失败，草稿已保留：${e.message ?: e.javaClass.simpleName}"
                posting = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        // ── 顶行 44：返回最左 ────────────────────────────────────────
        Row(
            Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onBack,
                enabled = !isBusy,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(28.dp)
            ) {
                Text("‹ 返回", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = HupuRed)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                "发帖到「$zoneName」",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onBack, enabled = !isBusy) { Text("取消") }
            Button(
                onClick = { post() },
                enabled = !isBusy && title.isNotBlank()
            ) {
                Text(if (posting) "发布中…" else "发布")
            }
        }
        HorizontalDivider(color = DividerColor)

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!isLoggedIn) {
                Text(
                    "登录后可发帖，请先在「我的」页登录",
                    fontSize = 12.sp,
                    color = HupuRed
                )
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = { Text("标题", color = TextTertiary) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp)
            )
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                placeholder = { Text("正文…", color = TextTertiary) },
                modifier = Modifier.fillMaxWidth().height(180.dp),
                shape = RoundedCornerShape(8.dp)
            )

            if (!hasVideo) {
                // ── 图片区 ──────────────────────────────────────────
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { addImage() },
                            enabled = !uploadingImages && !posting
                        ) {
                            Text(if (uploadingImages) "图片上传中…" else "添加图片")
                        }
                        if (uploadingImages) {
                            Spacer(Modifier.width(8.dp))
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        }
                    }
                    imageUrls.chunked(4).forEach { rowUrls ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowUrls.forEach { url ->
                                Box(Modifier.size(width = 110.dp, height = 82.dp)) {
                                    AsyncImage(
                                        model = url,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(BgGray)
                                    )
                                    Box(
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.5f))
                                            .clickable(enabled = !isBusy) {
                                                // 按值删首个匹配，避免列表变化后误删
                                                val idx = imageUrls.indexOf(url)
                                                if (idx >= 0) {
                                                    imageUrls = imageUrls.toMutableList()
                                                        .also { it.removeAt(idx) }
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("✕", fontSize = 11.sp, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (imageUrls.isEmpty()) {
                // ── 视频区 ──────────────────────────────────────────
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val cover = coverUrl
                    if (hasVideo && cover != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(Modifier.size(width = 120.dp, height = 76.dp)) {
                                AsyncImage(
                                    model = cover,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(BgGray)
                                )
                                Text(
                                    "▶",
                                    fontSize = 22.sp,
                                    color = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                            Text("已添加视频", color = TextSecondary, fontSize = 13.sp)
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                onClick = {
                                    videoUrl = null
                                    coverUrl = null
                                    objectKey = null
                                },
                                enabled = !isBusy
                            ) { Text("✕") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("REPRINT" to "转载", "ORIGINAL" to "原创").forEach { (value, label) ->
                                if (creationType == value) {
                                    Button(
                                        onClick = { creationType = value },
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)
                                    ) { Text(label) }
                                } else {
                                    OutlinedButton(
                                        onClick = { creationType = value },
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)
                                    ) { Text(label) }
                                }
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = { addVideo() },
                                enabled = !uploadingVideo && !posting
                            ) {
                                Text(
                                    if (uploadingVideo) {
                                        "视频上传中 ${(videoProgress * 100).toInt()}%"
                                    } else {
                                        "添加视频"
                                    }
                                )
                            }
                            if (uploadingVideo) {
                                Spacer(Modifier.width(12.dp))
                                LinearProgressIndicator(
                                    progress = { videoProgress.coerceIn(0f, 1f) },
                                    modifier = Modifier.width(120.dp)
                                )
                            }
                        }
                    }
                }
            }

            notice?.let {
                Text(it, fontSize = 12.sp, color = HupuRed)
            }
            errorText?.let {
                Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

private fun escapeHtml(s: String): String = s
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
