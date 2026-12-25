package com.hupux.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hupux.data.model.Post
import com.hupux.data.model.Zone
import com.hupux.data.model.ZoneDetail
import com.hupux.data.model.ZoneSort
import com.hupux.data.repository.FollowedZonesRepository
import com.hupux.data.repository.ZoneRepository
import com.hupux.data.scraper.HupuDesktopScraper
import com.hupux.desktop.data.DesktopCookieStorage
import com.hupux.desktop.data.DesktopImageUploader
import com.hupux.desktop.data.pickImageFile
import com.hupux.desktop.data.pickVideoFile
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Base64

/**
 * 专区帖子列表（对应 Mac ZoneDetailView）：顶行 44 高最左小返回钮，
 * 专区头部、最新回复/最新发布排序、关注、发帖入口、滑到底分页。
 * onBack 为可选参数（默认空实现），App 层接线后返回上一页。
 * 球队/联赛入口需对应页面回调，未接线时不显示（见 onTeamClick/onLeagueClick）。
 */
@Composable
fun ZoneDetailScreen(
    zone: Zone,
    repo: ZoneRepository,
    followedRepo: FollowedZonesRepository,
    desktopScraper: HupuDesktopScraper,
    imageUploader: DesktopImageUploader,
    cookieStorage: DesktopCookieStorage,
    onPostClick: (String) -> Unit,
    onBack: () -> Unit = {},
    onTeamClick: (() -> Unit)? = null,
    onLeagueClick: (() -> Unit)? = null
) {
    val topicId = zone.topicId
    var sort by remember(topicId) { mutableStateOf(ZoneSort.REPLY) }
    var detail by remember(topicId) { mutableStateOf<ZoneDetail?>(null) }
    var posts by remember(topicId) { mutableStateOf<List<Post>>(emptyList()) }
    var cursor by remember(topicId) { mutableStateOf<String?>(null) }
    var loading by remember(topicId) { mutableStateOf(true) }
    var loadingMore by remember(topicId) { mutableStateOf(false) }
    var error by remember(topicId) { mutableStateOf<String?>(null) }
    var notice by remember(topicId) { mutableStateOf<String?>(null) }
    var togglingFollow by remember(topicId) { mutableStateOf(false) }
    var showNewPostDialog by remember { mutableStateOf(false) }
    var posting by remember { mutableStateOf(false) }
    var showNewVideoDialog by remember { mutableStateOf(false) }
    var generation by remember(topicId) { mutableStateOf(0) }
    val followedIds by followedRepo.getAllIds().collectAsState(initial = emptySet())
    val isFollowed = topicId in followedIds
    val scope = rememberCoroutineScope()
    // 按专区+排序重置滚动位置：切排序时帖子先清空走 loading，
    // 若沿用旧 state，新列表会停在旧下标处而不是顶部
    val listState = remember(topicId, sort) { LazyListState() }
    var lastSortClickAt by remember(topicId) { mutableLongStateOf(0L) }
    val displayName = detail?.name?.takeIf { it.isNotEmpty() } ?: zone.topicName

    fun loadFirst() {
        generation++
        val gen = generation
        val requestSort = sort
        loading = true
        error = null
        cursor = null
        scope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    repo.getZonePosts(topicId, null, requestSort)
                }
                if (gen != generation) return@launch
                if (requestSort == ZoneSort.REPLY) detail = page.zoneDetail
                val seen = mutableSetOf<String>()
                posts = page.posts.filter { seen.add(it.tid) }
                cursor = page.nextCursor
            } catch (e: Exception) {
                if (gen == generation && posts.isEmpty()) {
                    error = e.message ?: "加载失败"
                }
            } finally {
                if (gen == generation) loading = false
            }
        }
    }

    fun loadMore() {
        val current = cursor ?: return
        if (loading || loadingMore) return
        val gen = generation
        val requestSort = sort
        loadingMore = true
        scope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    repo.getZonePosts(topicId, current, requestSort)
                }
                if (gen != generation) return@launch
                val seen = posts.map { it.tid }.toMutableSet()
                posts = posts + page.posts.filter { seen.add(it.tid) }
                cursor = page.nextCursor
            } catch (_: Exception) {
                // 加载失败保留 cursor，哨兵处可点按重试
            } finally {
                if (gen == generation) loadingMore = false
            }
        }
    }

    // 刷新并回顶部（↻ 按钮、双击当前排序标签、下拉刷新共用）
    fun refreshAndTop() {
        loadFirst()
        if (posts.isNotEmpty()) {
            scope.launch { runCatching { listState.animateScrollToItem(0) } }
        }
    }

    LaunchedEffect(topicId, sort) {
        posts = emptyList()
        loadFirst()
    }

    if (showNewPostDialog) {
        NewPostDialog(
            zoneName = displayName,
            imageUploader = imageUploader,
            cookieStorage = cookieStorage,
            onDismiss = { showNewPostDialog = false },
            onSend = sendPost@{ title, htmlContent ->
                if (posting) return@sendPost
                posting = true
                scope.launch {
                    try {
                        val newTid = withContext(Dispatchers.IO) {
                            desktopScraper.createThread(topicId, title, htmlContent)
                        }
                        showNewPostDialog = false
                        loadFirst()
                        if (newTid > 0) onPostClick(newTid.toString())
                    } catch (e: Exception) {
                        notice = "发帖失败：${e.message ?: "未知错误"}"
                    } finally { posting = false }
                }
            }
        )
    }

    if (showNewVideoDialog) {
        NewVideoDialog(
            zoneName = displayName,
            imageUploader = imageUploader,
            desktopScraper = desktopScraper,
            onDismiss = { showNewVideoDialog = false },
            onSend = sendVideo@{ title, desc, videoUrl, coverUrl, objectKey, creationType ->
                if (posting) return@sendVideo
                posting = true
                scope.launch {
                    try {
                        val newTid = withContext(Dispatchers.IO) {
                            val key = Base64.getEncoder()
                                .encodeToString((objectKey + System.currentTimeMillis()).toByteArray())
                            desktopScraper.createVideoThread(
                                topicId, title, desc, videoUrl, coverUrl, key, creationType, 0
                            )
                        }
                        showNewVideoDialog = false
                        loadFirst()
                        if (newTid > 0) onPostClick(newTid.toString())
                    } catch (e: Exception) {
                        notice = "发视频失败：${e.message ?: "未知错误"}"
                    } finally { posting = false }
                }
            }
        )
    }

    Column(Modifier.fillMaxSize()) {
        TopBar44(title = displayName, onBack = onBack)

        detail?.let { d ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RemoteImageOfficial(
                    url = d.logo.ifEmpty { zone.topicLogo }, size = 56.dp, cornerRadius = 12.dp
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        d.name.ifEmpty { zone.topicName }, fontSize = 17.sp,
                        fontWeight = FontWeight.Bold, color = TextPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    if (d.desc.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            d.desc, fontSize = 12.sp, color = TextSecondary,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (d.followedUserNum.isNotEmpty() || d.allThreadNum.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (d.followedUserNum.isNotEmpty()) {
                                Text("关注 ${d.followedUserNum}", fontSize = 11.sp, color = TextSecondary)
                            }
                            if (d.allThreadNum.isNotEmpty()) {
                                Text("帖子 ${d.allThreadNum}", fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp)
        }

        // 操作行：球队/联赛（接线后显示）· 发帖 · 关注 · 刷新
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Spacer(Modifier.weight(1f))
            if (onTeamClick != null) {
                TextButton(onClick = onTeamClick) { Text("球队", color = TextPrimary, fontSize = 13.sp) }
            }
            if (onLeagueClick != null) {
                TextButton(onClick = onLeagueClick) { Text("榜单", color = TextPrimary, fontSize = 13.sp) }
            }
            TextButton(onClick = {
                if (cookieStorage.isLoggedIn) showNewPostDialog = true
                else notice = "登录后可发帖"
            }) { Text("✎ 发帖", color = TextPrimary, fontSize = 13.sp) }
            if (cookieStorage.isLoggedIn) {
                TextButton(onClick = { showNewVideoDialog = true }) {
                    Text("＋ 视频", color = TextPrimary, fontSize = 13.sp)
                }
            }
            TextButton(
                enabled = !togglingFollow,
                onClick = {
                    if (togglingFollow) return@TextButton
                    togglingFollow = true
                    scope.launch {
                        try {
                            followedRepo.toggle(
                                Zone(
                                    topicId = topicId,
                                    topicName = detail?.name ?: zone.topicName,
                                    topicLogo = detail?.logo ?: zone.topicLogo,
                                    count = ""
                                )
                            )
                            notice = null
                        } catch (e: Exception) {
                            notice = "关注操作失败：${e.message ?: "未知错误"}"
                        }
                        togglingFollow = false
                    }
                }
            ) {
                Text(
                    if (isFollowed) "已关注" else "关注",
                    color = if (isFollowed) HupuRed else TextPrimary, fontSize = 13.sp,
                    fontWeight = if (isFollowed) FontWeight.SemiBold else FontWeight.Normal
                )
            }
            TextButton(onClick = { refreshAndTop() }) {
                Text("↻", color = TextPrimary, fontSize = 16.sp)
            }
        }

        // 排序：最新回复 / 最新发布（Mac 同款分段）
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(
                Modifier.widthIn(max = 280.dp).fillMaxWidth()
                    .padding(vertical = 10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                listOf(ZoneSort.REPLY to "最新回复", ZoneSort.POST to "最新发布")
                    .forEach { (value, label) ->
                        val selected = sort == value
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(50))
                                .background(if (selected) HupuRed else Color.Transparent)
                                .clickable {
                                    if (sort != value) {
                                        lastSortClickAt = 0L
                                        sort = value
                                    } else {
                                        // 双击当前排序标签：刷新回顶部（手动计时，
                                        // 避免 combinedClickable 延迟单击切排序）
                                        val now = System.currentTimeMillis()
                                        if (now - lastSortClickAt <= 450) {
                                            lastSortClickAt = 0L
                                            refreshAndTop()
                                        } else {
                                            lastSortClickAt = now
                                        }
                                    }
                                }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label, fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.White else TextPrimary
                            )
                        }
                    }
            }
        }

        notice?.let { msg ->
            Text(
                msg, fontSize = 12.sp, color = HupuRed,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }

        PullRefreshContainer(
            refreshing = loading && posts.isNotEmpty(),
            atTop = {
                listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0
            },
            onRefresh = { if (!loading) refreshAndTop() },
            modifier = Modifier.weight(1f)
        ) {
        when {
            loading && posts.isEmpty() -> LoadingStateOfficial()
            error != null && posts.isEmpty() ->
                ErrorStateOfficial(error ?: "加载失败") { loadFirst() }
            posts.isEmpty() -> EmptyStateOfficial("这个专区暂时没有帖子")
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(posts, key = { _, post -> post.tid }) { index, post ->
                    PostCardOfficial(post, alternate = index % 2 == 1) {
                        recordBrowseHistory(post.tid, post.title, displayName, post.username)
                        onPostClick(post.tid)
                    }
                }
                if (cursor != null) {
                    item(key = "load-more-$cursor") {
                        LoadMoreFooter(loadingMore, cursor != null, key = cursor) { loadMore() }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun NewPostDialog(
    zoneName: String,
    imageUploader: DesktopImageUploader,
    cookieStorage: DesktopCookieStorage,
    onDismiss: () -> Unit,
    onSend: (String, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var uploadStatus by remember { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("在「$zoneName」发帖") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it },
                    label = { Text("标题（4-40字）") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = content, onValueChange = { content = it },
                    label = { Text("正文") }, modifier = Modifier.fillMaxWidth().height(140.dp), maxLines = 8)
                // 图片上传
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = {
                            scope.launch(Dispatchers.IO) {
                                uploading = true; uploadStatus = "选择图片中…"
                                val file = pickImageFile()
                                if (file == null) { uploading = false; uploadStatus = null; return@launch }
                                uploadStatus = "上传中…"
                                try {
                                    val url = imageUploader.upload(file)
                                    // 把图片 URL 插入正文（虎扑自定义格式）
                                    content += "\n<center class=\"hupu-img\" src=\"$url\"></center>"
                                    uploadStatus = "✓ 图片已插入"
                                } catch (e: Exception) {
                                    uploadStatus = "上传失败：${e.message}"
                                }
                                uploading = false
                            }
                        },
                        enabled = !uploading
                    ) {
                        Text(if (uploading) "上传中…" else "添加图片")
                    }
                    uploadStatus?.let { status ->
                        Spacer(Modifier.width(8.dp))
                        Text(status, fontSize = 12.sp,
                            color = if (status.startsWith("✓")) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val htmlContent = content.trim().lines()
                        .joinToString("") { line ->
                            if (line.startsWith("<center")) line else "<p>$line</p>"
                        }
                    onSend(title.trim(), htmlContent)
                },
                enabled = title.trim().length >= 4 && content.isNotBlank() && !uploading
            ) { Text("发布") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun NewVideoDialog(
    zoneName: String,
    imageUploader: DesktopImageUploader,
    desktopScraper: HupuDesktopScraper,
    onDismiss: () -> Unit,
    onSend: (title: String, desc: String, videoUrl: String, coverUrl: String, objectKey: String, creationType: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var creationType by remember { mutableStateOf("REPRINT") }
    var videoUrl by remember { mutableStateOf<String?>(null) }
    var coverUrl by remember { mutableStateOf<String?>(null) }
    var objectKey by remember { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("在「$zoneName」发视频") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = {
                            scope.launch(Dispatchers.IO) {
                                uploading = true; status = "选择视频中…"
                                val file = pickVideoFile()
                                if (file == null) { uploading = false; status = null; return@launch }
                                status = "上传中… 0%"
                                try {
                                    val up = imageUploader.uploadVideo(file) { uploaded, total ->
                                        val pct = if (total > 0) uploaded * 100 / total else 0
                                        status = "上传中… $pct%"
                                    }
                                    status = "获取封面中…"
                                    val cover = desktopScraper.getVideoCover(up.videoUrl)
                                    videoUrl = up.videoUrl; coverUrl = cover; objectKey = up.objectKey
                                    status = "✓ 视频已就绪"
                                } catch (e: Exception) {
                                    status = "上传失败：${e.message}"
                                }
                                uploading = false
                            }
                        },
                        enabled = !uploading
                    ) {
                        Text(if (videoUrl != null) "重新选择视频" else if (uploading) "处理中…" else "选择视频")
                    }
                    status?.let {
                        Spacer(Modifier.width(8.dp))
                        Text(it, fontSize = 12.sp,
                            color = if (it.startsWith("✓")) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                OutlinedTextField(value = title, onValueChange = { title = it },
                    label = { Text("标题（4-40字）") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = desc, onValueChange = { desc = it },
                    label = { Text("简介（选填）") }, modifier = Modifier.fillMaxWidth().height(80.dp), maxLines = 4)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("类型：", fontSize = 13.sp)
                    Spacer(Modifier.width(8.dp))
                    if (creationType == "REPRINT")
                        Button(onClick = { creationType = "REPRINT" },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)) { Text("转载") }
                    else
                        OutlinedButton(onClick = { creationType = "REPRINT" },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)) { Text("转载") }
                    Spacer(Modifier.width(8.dp))
                    if (creationType == "ORIGINAL")
                        Button(onClick = { creationType = "ORIGINAL" },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)) { Text("原创") }
                    else
                        OutlinedButton(onClick = { creationType = "ORIGINAL" },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)) { Text("原创") }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSend(title.trim(), desc.trim(), videoUrl!!, coverUrl!!, objectKey!!, creationType) },
                enabled = title.trim().length >= 4 && videoUrl != null && coverUrl != null &&
                          objectKey != null && !uploading
            ) { Text("发布") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
