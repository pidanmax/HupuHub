package com.hupux.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.hupux.data.model.Comment
import com.hupux.data.model.PostDetail
import com.hupux.data.scraper.HupuDesktopScraper
import com.hupux.data.scraper.HupuScraper
import com.hupux.desktop.data.DesktopCookieStorage
import com.hupux.desktop.data.DesktopImageUploader
import com.hupux.desktop.data.pickImageFile
import com.hupux.desktop.ui.theme.AppBg
import com.hupux.desktop.ui.theme.BgGray
import com.hupux.desktop.ui.theme.CardBg
import com.hupux.desktop.ui.theme.DividerColor
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import com.hupux.desktop.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.awt.Desktop
import java.net.URI

/**
 * 帖子详情：正文（HTML）+ 评论（正序楼层、滑到底分页、楼中楼内联展开），
 * 底部固定回复栏 + 虎扑表情面板，收藏/推荐/点亮防连点、失败提示不假成功。
 * 与 Mac 版 PostDetailView.swift / HTMLBodyView.swift 对应；
 * 正文不用 WebView，用 Jsoup 解析成段落/内联表情小图/限宽大图块渲染。
 * 保留桌面版已有的评论排序（正序/倒序/最热）与回复带图。
 */
@Composable
fun PostDetailScreen(
    tid: String,
    scraper: HupuScraper,
    desktopScraper: HupuDesktopScraper,
    cookieStorage: DesktopCookieStorage,
    imageUploader: DesktopImageUploader,
    onOpenUser: (puid: String) -> Unit = {},
    onBack: () -> Unit = {}
) {
    // 换帖子时整页状态重置，避免串帖
    key(tid) {
        PostDetailContent(
            tid = tid,
            scraper = scraper,
            desktopScraper = desktopScraper,
            cookieStorage = cookieStorage,
            imageUploader = imageUploader,
            onOpenUser = onOpenUser,
            onBack = onBack
        )
    }
}

/** 评论排序方式（桌面版已有功能，Mac 版无此项，保留不冲突） */
private enum class CommentSort { DEFAULT, REVERSED, BY_LIKES }

@Composable
private fun PostDetailContent(
    tid: String,
    scraper: HupuScraper,
    desktopScraper: HupuDesktopScraper,
    cookieStorage: DesktopCookieStorage,
    imageUploader: DesktopImageUploader,
    onOpenUser: (String) -> Unit,
    onBack: () -> Unit
) {
    var post by remember { mutableStateOf<PostDetail?>(null) }
    var comments by remember { mutableStateOf<List<Comment>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var hasMoreComments by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var commentPage by remember { mutableStateOf(1) }
    var usingDesktopPages by remember { mutableStateOf(false) }

    var subRepliesMap by remember { mutableStateOf<Map<String, List<Comment>>>(emptyMap()) }
    var expandedPids by remember { mutableStateOf<Set<String>>(emptySet()) }
    var subLoadingPids by remember { mutableStateOf<Set<String>>(emptySet()) }
    var subErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    var isCollected by remember { mutableStateOf(false) }
    var isRecommended by remember { mutableStateOf(false) }
    var collecting by remember { mutableStateOf(false) }
    var recommending by remember { mutableStateOf(false) }
    var likedPids by remember { mutableStateOf<Set<String>>(emptySet()) }
    var likingPids by remember { mutableStateOf<Set<String>>(emptySet()) }

    var replyText by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<Comment?>(null) }
    var sendingReply by remember { mutableStateOf(false) }
    var replyImages by remember { mutableStateOf(listOf<String>()) }
    var replyImageUploading by remember { mutableStateOf(false) }
    var replyImageStatus by remember { mutableStateOf<String?>(null) }
    var showEmojiPanel by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var viewerUrl by remember { mutableStateOf<String?>(null) }

    var sortMode by remember { mutableStateOf(CommentSort.DEFAULT) }
    var sortedComments by remember { mutableStateOf<List<Comment>>(emptyList()) }
    var sortedDisplayCount by remember { mutableStateOf(0) }
    var isLoadingSort by remember { mutableStateOf(false) }
    var fullComments by remember { mutableStateOf<List<Comment>>(emptyList()) }

    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val replyFocus = remember { FocusRequester() }
    val isLoggedIn = cookieStorage.isLoggedIn
    val sortPageSize = 20

    fun requireLogin(): Boolean {
        if (isLoggedIn) return true
        notice = "请先在「我的」页登录"
        return false
    }

    fun load() {
        if (loading && post != null) return
        scope.launch {
            loading = true
            error = null
            try {
                val base = withContext(Dispatchers.IO) { scraper.fetchPost(tid) }
                // 桌面版分页带 fid/topicId/是否已推荐/作者 puid，写操作要用；
                // 拉不到就退回移动版首屏（与 Mac 版一致的 initialReplies）。
                val desktop = runCatching {
                    withContext(Dispatchers.IO) { desktopScraper.fetchPostReplies(tid, 1) }
                }.getOrNull()
                if (desktop != null) {
                    usingDesktopPages = true
                    commentPage = 1
                    hasMoreComments = desktop.currentPage < desktop.totalPages
                    isRecommended = desktop.isRecommended
                    comments = desktop.comments.distinctBy { it.pid }
                    post = base.copy(
                        comments = comments,
                        hasMoreComments = hasMoreComments,
                        desktopTotalPages = desktop.totalPages,
                        fid = desktop.fid,
                        topicId = desktop.topicId,
                        isRecommended = desktop.isRecommended
                    )
                } else {
                    usingDesktopPages = false
                    commentPage = 1
                    val initial = base.initialReplies.ifEmpty { base.comments }
                    comments = initial.distinctBy { it.pid }
                    hasMoreComments = base.hasMoreComments || base.replies > comments.size
                    isRecommended = base.isRecommended
                    post = base
                }
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            }
            loading = false
        }
    }

    LaunchedEffect(tid) { load() }

    fun loadMoreComments() {
        if (loadingMore || !hasMoreComments || post == null) return
        if (sortMode != CommentSort.DEFAULT) {
            if (sortedDisplayCount < sortedComments.size) {
                sortedDisplayCount = minOf(sortedDisplayCount + sortPageSize, sortedComments.size)
            }
            return
        }
        scope.launch {
            loadingMore = true
            loadMoreError = null
            val nextPage = commentPage + 1
            try {
                val (pageComments, hasMore) = withContext(Dispatchers.IO) {
                    if (usingDesktopPages) {
                        val desktop = desktopScraper.fetchPostReplies(tid, nextPage)
                        desktop.comments to (desktop.currentPage < desktop.totalPages)
                    } else {
                        scraper.fetchReplyList(tid, nextPage)
                    }
                }
                val seen = comments.map { it.pid }.toHashSet()
                val more = pageComments.filter { it.pid !in seen }
                // 服务端有时忽略 page 重复返回第一页：没有新楼层就停，避免死循环翻页
                if (more.isEmpty()) {
                    hasMoreComments = false
                } else {
                    comments = comments + more
                    hasMoreComments = hasMore
                    commentPage = nextPage
                }
            } catch (e: Exception) {
                // 失败不动页码、不自动重试，哨兵处手动重试
                loadMoreError = "加载更多失败：${e.message ?: e.javaClass.simpleName}"
            }
            loadingMore = false
        }
    }

    // 滑到底（最后可见项接近列表尾）自动加载下一页
    val nearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 3
        }
    }
    val hasMoreToLoad = if (sortMode == CommentSort.DEFAULT) {
        hasMoreComments
    } else {
        sortedDisplayCount < sortedComments.size
    }
    LaunchedEffect(nearBottom, hasMoreToLoad, loadingMore, loadMoreError, comments.size, sortedDisplayCount) {
        if (nearBottom && hasMoreToLoad && !loadingMore && loadMoreError == null && post != null) {
            loadMoreComments()
        }
    }

    fun applySort(list: List<Comment>, mode: CommentSort): List<Comment> = when (mode) {
        CommentSort.REVERSED -> list.reversed()
        CommentSort.BY_LIKES -> list.sortedByDescending { it.lights }
        CommentSort.DEFAULT -> list
    }

    fun setSort(mode: CommentSort) {
        if (sortMode == mode || isLoadingSort) return
        if (mode == CommentSort.DEFAULT) {
            sortMode = CommentSort.DEFAULT
            sortedComments = emptyList()
            sortedDisplayCount = 0
            return
        }
        val cached = fullComments.ifEmpty { null }
            ?: if (!hasMoreComments) comments else null
        if (cached != null) {
            val sorted = applySort(cached, mode)
            sortedComments = sorted
            sortedDisplayCount = minOf(sortPageSize, sorted.size)
            sortMode = mode
            return
        }
        // 还有没拉完的分页：全部拉下来再本地重排，并缓存全量
        isLoadingSort = true
        scope.launch {
            try {
                val all = comments.toMutableList()
                var page = commentPage
                var more = hasMoreComments
                while (more) {
                    page++
                    val (pageComments, hasMore) = withContext(Dispatchers.IO) {
                        if (usingDesktopPages) {
                            val desktop = desktopScraper.fetchPostReplies(tid, page)
                            desktop.comments to (desktop.currentPage < desktop.totalPages)
                        } else {
                            scraper.fetchReplyList(tid, page)
                        }
                    }
                    val seen = all.map { it.pid }.toHashSet()
                    val fresh = pageComments.filter { it.pid !in seen }
                    if (fresh.isEmpty()) break
                    all.addAll(fresh)
                    more = hasMore
                }
                fullComments = all
                comments = all
                commentPage = page
                hasMoreComments = false
                val sorted = applySort(all, mode)
                sortedComments = sorted
                sortedDisplayCount = minOf(sortPageSize, sorted.size)
                sortMode = mode
            } catch (e: Exception) {
                notice = "排序加载失败：${e.message ?: e.javaClass.simpleName}"
            }
            isLoadingSort = false
        }
    }

    fun loadSubReplies(parentPid: String) {
        if (parentPid in subLoadingPids) return
        subLoadingPids = subLoadingPids + parentPid
        subErrors = subErrors - parentPid
        scope.launch {
            try {
                // 桌面版子回复 API 拉全量；失败/为空再退移动版接口
                var subs = runCatching {
                    withContext(Dispatchers.IO) {
                        desktopScraper.fetchDesktopSubReplies(tid, parentPid)
                    }
                }.getOrNull().orEmpty()
                if (subs.isEmpty()) {
                    subs = withContext(Dispatchers.IO) {
                        scraper.fetchSubReplies(tid, parentPid)
                    }
                }
                val merged = ((subRepliesMap[parentPid] ?: emptyList()) + subs)
                    .distinctBy { it.pid }
                    .sortedBy { it.pid.toLongOrNull() ?: 0L }
                subRepliesMap = subRepliesMap + (parentPid to merged)
            } catch (e: Exception) {
                subErrors = subErrors + (parentPid to
                    "回复加载失败：${e.message ?: e.javaClass.simpleName}")
            }
            subLoadingPids = subLoadingPids - parentPid
        }
    }

    fun toggleSubReplies(comment: Comment) {
        if (comment.pid in expandedPids) {
            expandedPids = expandedPids - comment.pid
            return
        }
        expandedPids = expandedPids + comment.pid
        if (subRepliesMap[comment.pid] == null) loadSubReplies(comment.pid)
    }

    fun toggleCollect() {
        if (collecting || !requireLogin()) return
        val tidValue = tid.toLongOrNull() ?: return
        collecting = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (isCollected) desktopScraper.uncollectThread(tidValue)
                    else desktopScraper.collectThread(tidValue)
                }
                // 成功后才翻状态，不假成功
                isCollected = !isCollected
                notice = if (isCollected) "已收藏" else "已取消收藏"
            } catch (e: Exception) {
                notice = "操作失败：${e.message ?: e.javaClass.simpleName}"
            }
            collecting = false
        }
    }

    fun toggleRecommend() {
        if (recommending || !requireLogin()) return
        val tidValue = tid.toLongOrNull() ?: return
        val fidValue = post?.fid?.toLongOrNull()
        if (fidValue == null) {
            notice = "缺少版块信息，无法推荐"
            return
        }
        recommending = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    desktopScraper.recommendThread(
                        tidValue, fidValue, if (isRecommended) 0 else 1
                    )
                }
                isRecommended = !isRecommended
                notice = if (isRecommended) "已推荐" else "已取消推荐"
            } catch (e: Exception) {
                notice = "操作失败：${e.message ?: e.javaClass.simpleName}"
            }
            recommending = false
        }
    }

    fun toggleLike(comment: Comment) {
        if (comment.pid in likingPids || !requireLogin()) return
        val tidValue = tid.toLongOrNull() ?: return
        likingPids = likingPids + comment.pid
        scope.launch {
            try {
                val pid = comment.pid.toLongOrNull() ?: 0L
                // puid 是被点亮评论作者的 puid（与 Mac 版一致）
                val puid = comment.authorPuid.toLongOrNull() ?: 0L
                val fid = post?.fid?.toLongOrNull() ?: 0L
                val wasLiked = comment.pid in likedPids
                withContext(Dispatchers.IO) {
                    if (wasLiked) desktopScraper.cancelLightReply(pid, tidValue, puid, fid)
                    else desktopScraper.lightReply(pid, tidValue, puid, fid)
                }
                likedPids = if (wasLiked) likedPids - comment.pid else likedPids + comment.pid
            } catch (e: Exception) {
                notice = "点亮失败：${e.message ?: e.javaClass.simpleName}"
            }
            likingPids = likingPids - comment.pid
        }
    }

    fun submitReply() {
        // 连点/连按时只发一次
        if (sendingReply) return
        val detail = post ?: return
        val text = replyText.trim()
        if (text.isEmpty() && replyImages.isEmpty()) return
        if (!requireLogin()) return
        sendingReply = true
        notice = null
        scope.launch {
            try {
                val signature = cookieStorage.replySignature.trim()
                val full = when {
                    text.isEmpty() -> signature
                    signature.isEmpty() -> text
                    else -> "$text\n$signature"
                }
                val textHtml = if (full.isNotEmpty()) {
                    "<p>" + escapeHtml(full).replace("\n", "<br>") + "</p>"
                } else {
                    ""
                }
                val imgHtml = replyImages.joinToString("") { """<img src="$it" />""" }
                withContext(Dispatchers.IO) {
                    desktopScraper.createReply(
                        tid = tid,
                        fid = detail.fid,
                        topicId = detail.topicId,
                        quoteId = replyTarget?.pid ?: "0",
                        content = textHtml + imgHtml
                    )
                }
                replyText = ""
                replyTarget = null
                replyImages = emptyList()
                replyImageStatus = null
                showEmojiPanel = false
                notice = "回复已发布"
                // 不整页重拉（会丢已加载分页/滚动位置）：只把没见过的新楼层并入
                runCatching {
                    val fresh = withContext(Dispatchers.IO) {
                        if (usingDesktopPages && detail.desktopTotalPages > 0) {
                            val last = desktopScraper.fetchPostReplies(
                                tid, detail.desktopTotalPages
                            ).comments
                            val seen = comments.map { it.pid }.toHashSet()
                            if (last.any { it.pid !in seen }) {
                                last
                            } else {
                                // 新回复可能已翻到新的一页
                                runCatching {
                                    desktopScraper.fetchPostReplies(
                                        tid, detail.desktopTotalPages + 1
                                    ).comments
                                }.getOrDefault(last)
                            }
                        } else {
                            scraper.fetchPost(tid).initialReplies
                        }
                    }
                    val seen = comments.map { it.pid }.toHashSet()
                    val newOnes = fresh.filter { it.pid !in seen }
                    if (newOnes.isNotEmpty()) {
                        comments = comments + newOnes
                        fullComments = emptyList()
                        if (sortMode != CommentSort.DEFAULT) {
                            sortMode = CommentSort.DEFAULT
                            sortedComments = emptyList()
                            sortedDisplayCount = 0
                        }
                    }
                }
            } catch (e: Exception) {
                notice = "回复失败，草稿已保留：${e.message ?: e.javaClass.simpleName}"
            }
            sendingReply = false
        }
    }

    fun addReplyImage() {
        if (replyImageUploading || sendingReply || !requireLogin()) return
        replyImageUploading = true
        replyImageStatus = "选择图片中…"
        scope.launch {
            try {
                val url = withContext(Dispatchers.IO) {
                    val file = pickImageFile() ?: return@withContext null
                    imageUploader.upload(file, "reply-oss", "/reply")
                }
                if (url == null) {
                    replyImageStatus = null
                } else {
                    replyImages = replyImages + url
                    replyImageStatus = "✓ 已添加"
                }
            } catch (e: Exception) {
                replyImageStatus = "上传失败：${e.message ?: e.javaClass.simpleName}"
            }
            replyImageUploading = false
        }
    }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        // ── 顶行 44：返回钮最左 + 标题 + 收藏/推荐/浏览器 ──────────
        Row(
            Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onBack,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(28.dp)
            ) {
                Text("‹ 返回", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = HupuRed)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                "帖子详情",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { toggleCollect() }, enabled = !collecting && post != null) {
                Text(
                    if (isCollected) "★" else "☆",
                    fontSize = 17.sp,
                    color = if (isCollected) HupuRed else TextSecondary
                )
            }
            TextButton(onClick = { toggleRecommend() }, enabled = !recommending && post != null) {
                Text(
                    "👍",
                    fontSize = 15.sp,
                    color = if (isRecommended) HupuRed else TextSecondary
                )
            }
            TextButton(onClick = {
                if (!openInBrowser("https://bbs.hupu.com/$tid.html")) {
                    notice = "浏览器打开失败"
                }
            }) {
                Text("🌐", fontSize = 15.sp, color = TextSecondary)
            }
        }
        HorizontalDivider(color = DividerColor)

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading && post == null -> Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text("加载中…", fontSize = 12.sp, color = TextSecondary)
                }

                error != null && post == null -> Column(
                    Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("⚠", fontSize = 26.sp, color = TextSecondary)
                    Text(error ?: "加载失败", fontSize = 13.sp, color = TextSecondary)
                    Button(onClick = { load() }) { Text("重试") }
                }

                post != null -> {
                    val detail = post!!
                    val displayed = if (sortMode == CommentSort.DEFAULT) {
                        comments
                    } else {
                        sortedComments.take(sortedDisplayCount)
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        item(key = "header") {
                            Centered860 { PostHeader(detail, comments, onOpenUser) }
                        }
                        item(key = "body") {
                            Centered860 {
                                val blocks = remember(detail.content) {
                                    parseHtmlBlocks(detail.content)
                                }
                                if (blocks.isEmpty()) {
                                    Text("（无正文）", fontSize = 15.sp, color = TextTertiary)
                                } else {
                                    HtmlBlocksView(
                                        blocks = blocks,
                                        fontSize = 16.sp,
                                        lineHeight = 26.sp,
                                        imageMaxWidth = 560,
                                        centerImages = true,
                                        onImageTap = { viewerUrl = it }
                                    )
                                }
                            }
                        }
                        item(key = "divider") {
                            Centered860 { HorizontalDivider(color = DividerColor) }
                        }
                        item(key = "commentsHeader") {
                            Centered860 {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier.size(width = 4.dp, height = 16.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(HupuRed)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "全部评论",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "${detail.replies} 条",
                                        fontSize = 11.sp,
                                        color = TextTertiary
                                    )
                                    Spacer(Modifier.weight(1f))
                                    if (isLoadingSort) {
                                        CircularProgressIndicator(
                                            Modifier.size(16.dp), strokeWidth = 2.dp
                                        )
                                    } else {
                                        SortChip("正序", sortMode == CommentSort.DEFAULT) {
                                            setSort(CommentSort.DEFAULT)
                                        }
                                        SortChip("倒序", sortMode == CommentSort.REVERSED) {
                                            setSort(CommentSort.REVERSED)
                                        }
                                        SortChip("最热", sortMode == CommentSort.BY_LIKES) {
                                            setSort(CommentSort.BY_LIKES)
                                        }
                                    }
                                }
                            }
                        }
                        if (displayed.isEmpty()) {
                            item(key = "emptyComments") {
                                Centered860 {
                                    Box(
                                        Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                        Alignment.Center
                                    ) {
                                        Text(
                                            "暂无评论，来抢沙发",
                                            fontSize = 13.sp,
                                            color = TextTertiary
                                        )
                                    }
                                }
                            }
                        }
                        itemsIndexed(displayed, key = { _, c -> c.pid }) { index, comment ->
                            Centered860 {
                                CommentRow(
                                    comment = comment,
                                    alternate = index % 2 == 1,
                                    depth = 0,
                                    likedPids = likedPids,
                                    likingPids = likingPids,
                                    expandedPids = expandedPids,
                                    subRepliesMap = subRepliesMap,
                                    subLoadingPids = subLoadingPids,
                                    subErrors = subErrors,
                                    onToggleSubReplies = { toggleSubReplies(it) },
                                    onRetrySubReplies = { loadSubReplies(it) },
                                    onLike = { toggleLike(it) },
                                    onReply = {
                                        replyTarget = it
                                        notice = null
                                        runCatching { replyFocus.requestFocus() }
                                    },
                                    onOpenUser = onOpenUser,
                                    onImageTap = { viewerUrl = it }
                                )
                            }
                        }
                        item(key = "sentinel") {
                            Centered860 {
                                when {
                                    loadMoreError != null -> Column(
                                        Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            loadMoreError ?: "",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        OutlinedButton(onClick = {
                                            loadMoreError = null
                                            loadMoreComments()
                                        }) { Text("重试加载") }
                                    }

                                    hasMoreToLoad -> Row(
                                        Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (loadingMore) {
                                            CircularProgressIndicator(
                                                Modifier.size(18.dp), strokeWidth = 2.dp
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                "加载中…",
                                                fontSize = 12.sp,
                                                color = TextSecondary
                                            )
                                        } else {
                                            // 滑到底会自动触发；按钮兜底（内容不足一屏等）
                                            TextButton(onClick = { loadMoreComments() }) {
                                                Text("加载更多评论", fontSize = 12.sp)
                                            }
                                        }
                                    }

                                    displayed.isNotEmpty() -> Box(
                                        Modifier.fillMaxWidth().padding(vertical = 14.dp),
                                        Alignment.Center
                                    ) {
                                        Text(
                                            "没有更多评论了",
                                            fontSize = 11.sp,
                                            color = TextTertiary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                else -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
        }

        // ── 底部固定回复栏 ──────────────────────────────────────────
        if (post != null) {
            Surface(color = CardBg, shadowElevation = 8.dp) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    replyTarget?.let { target ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "回复 ${target.username}：${htmlToPlainText(target.content)}",
                                fontSize = 12.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { replyTarget = null }) {
                                Text("取消", fontSize = 12.sp)
                            }
                        }
                    }
                    notice?.let {
                        Text(it, fontSize = 12.sp, color = HupuRed)
                    }
                    if (replyImages.isNotEmpty()) {
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            replyImages.forEach { url ->
                                Box(Modifier.size(56.dp)) {
                                    AsyncImage(
                                        model = url,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(BgGray)
                                            .clickable { viewerUrl = url }
                                    )
                                    Box(
                                        Modifier.align(Alignment.TopEnd).padding(2.dp)
                                            .size(18.dp).clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.5f))
                                            .clickable(enabled = !sendingReply) {
                                                replyImages = replyImages - url
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("✕", fontSize = 10.sp, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                    if (showEmojiPanel) {
                        HupuEmojiPanel(
                            onPick = { emoji -> replyText += emoji.marker },
                            onClose = { showEmojiPanel = false }
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TextButton(onClick = { showEmojiPanel = !showEmojiPanel }) {
                            Text(
                                "☺",
                                fontSize = 19.sp,
                                color = if (showEmojiPanel) HupuRed else TextSecondary
                            )
                        }
                        TextButton(
                            onClick = { addReplyImage() },
                            enabled = !replyImageUploading && !sendingReply
                        ) {
                            Text(
                                if (replyImageUploading) "…" else "🖼",
                                fontSize = 16.sp,
                                color = TextSecondary
                            )
                        }
                        OutlinedTextField(
                            value = replyText,
                            onValueChange = { replyText = it },
                            placeholder = {
                                Text(
                                    if (isLoggedIn) "写下你的回复…" else "登录后可回复",
                                    color = TextTertiary
                                )
                            },
                            maxLines = 4,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).focusRequester(replyFocus)
                        )
                        Button(
                            onClick = { submitReply() },
                            enabled = !sendingReply &&
                                (replyText.isNotBlank() || replyImages.isNotEmpty()),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(if (sendingReply) "发送中…" else "回复")
                        }
                    }
                    replyImageStatus?.let { status ->
                        Text(
                            status,
                            fontSize = 11.sp,
                            color = if (status.startsWith("✓")) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                        )
                    }
                }
            }
        }
    }

    viewerUrl?.let { url ->
        ImageViewerDialog(url = url, onDismiss = { viewerUrl = null })
    }
}

/** 内容区限宽 860 居中，左右留白 20（与 Mac 版一致） */
@Composable
private fun Centered860(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier.widthIn(max = 860.dp).fillMaxWidth().padding(horizontal = 20.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SortChip(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) HupuRed else TextSecondary
        )
    }
}

@Composable
private fun PostHeader(
    detail: PostDetail,
    comments: List<Comment>,
    onOpenUser: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SelectionContainer {
            Text(
                detail.title,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }
        // 作者 uid 从楼主评论的 authorPuid 取（详情模型未带）
        val authorUid = comments.firstOrNull { it.isAuthor }?.authorPuid.orEmpty()
        val canOpenAuthor = authorUid.isNotEmpty() && authorUid != "0"
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = if (canOpenAuthor) {
                    Modifier.clickable { onOpenUser(authorUid) }
                } else {
                    Modifier
                }
            ) {
                if (detail.authorAvatar.isNotEmpty()) {
                    AsyncImage(
                        model = detail.authorAvatar,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(BgGray)
                    )
                }
                Text(
                    detail.author,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
            }
            Column {
                val meta = listOf(
                    detail.topicName,
                    detail.time,
                    detail.location,
                    "浏览 ${detail.views}",
                    "回复 ${detail.replies}"
                ).filter { it.isNotBlank() }.joinToString("  ")
                Text(meta, fontSize = 12.sp, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun CommentRow(
    comment: Comment,
    alternate: Boolean,
    depth: Int,
    likedPids: Set<String>,
    likingPids: Set<String>,
    expandedPids: Set<String>,
    subRepliesMap: Map<String, List<Comment>>,
    subLoadingPids: Set<String>,
    subErrors: Map<String, String>,
    onToggleSubReplies: (Comment) -> Unit,
    onRetrySubReplies: (String) -> Unit,
    onLike: (Comment) -> Unit,
    onReply: (Comment) -> Unit,
    onOpenUser: (String) -> Unit,
    onImageTap: (String) -> Unit
) {
    val canOpenUser = comment.authorPuid.isNotEmpty() && comment.authorPuid != "0"
    val liked = comment.pid in likedPids
    val expanded = comment.pid in expandedPids
    val subReplies = subRepliesMap[comment.pid] ?: emptyList()

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = BgGray.copy(alpha = if (alternate) 0.95f else 0.55f),
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, TextTertiary.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(BgGray)
                    .then(
                        if (canOpenUser) {
                            Modifier.clickable { onOpenUser(comment.authorPuid) }
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (comment.avatar.isNotEmpty()) {
                    AsyncImage(
                        model = comment.avatar,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                } else {
                    Text(
                        comment.username.take(1),
                        fontSize = 13.sp,
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        comment.username,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        modifier = if (canOpenUser) {
                            Modifier.clickable { onOpenUser(comment.authorPuid) }
                        } else {
                            Modifier
                        }
                    )
                    if (comment.isAuthor) {
                        Spacer(Modifier.width(6.dp))
                        Surface(color = HupuRed, shape = RoundedCornerShape(3.dp)) {
                            Text(
                                "楼主",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = { onLike(comment) },
                        enabled = comment.pid !in likingPids,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "👍 ${comment.lights + if (liked) 1 else 0}",
                            fontSize = 12.sp,
                            color = if (liked) HupuRed else TextSecondary
                        )
                    }
                }

                val quote = comment.quoteContent
                if (!quote.isNullOrEmpty()) {
                    Surface(
                        color = TextSecondary.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            Modifier.padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            val quoteUsername = comment.quoteUsername
                            if (!quoteUsername.isNullOrEmpty()) {
                                Text(
                                    quoteUsername,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                            }
                            Text(
                                htmlToPlainText(quote),
                                fontSize = 13.sp,
                                color = TextSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                val blocks = remember(comment.content) { parseHtmlBlocks(comment.content) }
                if (blocks.isNotEmpty()) {
                    HtmlBlocksView(
                        blocks = blocks,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        imageMaxWidth = 360,
                        centerImages = false,
                        onImageTap = onImageTap
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (comment.time.isNotEmpty()) {
                        Text(comment.time, fontSize = 12.sp, color = TextSecondary)
                    }
                    if (comment.location.isNotEmpty()) {
                        Text(comment.location, fontSize = 12.sp, color = TextSecondary)
                    }
                    TextButton(
                        onClick = { onReply(comment) },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text("回复", fontSize = 12.sp, color = HupuRed)
                    }
                    if (comment.replyCount > 0 && depth < 4) {
                        TextButton(
                            onClick = { onToggleSubReplies(comment) },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text(
                                if (expanded) "收起回复" else "${comment.replyCount} 条回复",
                                fontSize = 12.sp,
                                color = HupuRed
                            )
                        }
                    }
                }

                if (expanded) {
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        Box(
                            Modifier.width(2.dp).fillMaxHeight()
                                .background(TextSecondary.copy(alpha = 0.25f))
                        )
                        Column(
                            Modifier.padding(start = 12.dp).weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when {
                                comment.pid in subLoadingPids && subReplies.isEmpty() -> Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(vertical = 6.dp)
                                ) {
                                    CircularProgressIndicator(
                                        Modifier.size(14.dp), strokeWidth = 2.dp
                                    )
                                    Text(
                                        "加载中…",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }

                                subErrors[comment.pid] != null && subReplies.isEmpty() -> Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(vertical = 6.dp)
                                ) {
                                    Text(
                                        subErrors[comment.pid] ?: "",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    TextButton(onClick = { onRetrySubReplies(comment.pid) }) {
                                        Text("重试", fontSize = 11.sp)
                                    }
                                }

                                subReplies.isEmpty() -> Text(
                                    "暂无回复",
                                    fontSize = 11.sp,
                                    color = TextTertiary,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                            }
                            subReplies.forEachIndexed { subIndex, sub ->
                                CommentRow(
                                    comment = sub,
                                    alternate = subIndex % 2 == 1,
                                    depth = depth + 1,
                                    likedPids = likedPids,
                                    likingPids = likingPids,
                                    expandedPids = expandedPids,
                                    subRepliesMap = subRepliesMap,
                                    subLoadingPids = subLoadingPids,
                                    subErrors = subErrors,
                                    onToggleSubReplies = onToggleSubReplies,
                                    onRetrySubReplies = onRetrySubReplies,
                                    onLike = onLike,
                                    onReply = onReply,
                                    onOpenUser = onOpenUser,
                                    onImageTap = onImageTap
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ── HTML 正文解析与渲染 ────────────────────────────────────────────────────

private sealed interface HtmlBlock {
    /** 段落：富文本 + 内联表情小图（id → url） */
    data class Paragraph(
        val text: AnnotatedString,
        val inlineImages: Map<String, String>
    ) : HtmlBlock

    /** 大图：displayUrl 展示，viewerUrl 点开大图（GIF 原图优先） */
    data class Image(val displayUrl: String, val viewerUrl: String) : HtmlBlock

    /** 视频/嵌入：点击在浏览器打开 */
    data class Video(val url: String, val posterUrl: String?) : HtmlBlock
}

@Composable
private fun HtmlBlocksView(
    blocks: List<HtmlBlock>,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    imageMaxWidth: Int,
    centerImages: Boolean,
    onImageTap: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        blocks.forEach { block ->
            when (block) {
                is HtmlBlock.Paragraph -> HtmlParagraph(block, fontSize, lineHeight)
                is HtmlBlock.Image -> Box(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    contentAlignment = if (centerImages) {
                        Alignment.Center
                    } else {
                        Alignment.CenterStart
                    }
                ) {
                    AsyncImage(
                        model = block.displayUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .widthIn(max = imageMaxWidth.dp)
                            .heightIn(max = if (centerImages) 720.dp else 320.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgGray)
                            .clickable { onImageTap(block.viewerUrl) }
                    )
                }

                is HtmlBlock.Video -> Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(vertical = 3.dp)
                ) {
                    if (!block.posterUrl.isNullOrEmpty()) {
                        Box(
                            Modifier.widthIn(max = imageMaxWidth.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { openInBrowser(block.url) },
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = block.posterUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.widthIn(max = imageMaxWidth.dp)
                                    .background(BgGray)
                            )
                            Text("▶", fontSize = 34.sp, color = Color.White.copy(alpha = 0.9f))
                        }
                    }
                    Text(
                        "▶ 视频（点击在浏览器打开）",
                        fontSize = 13.sp,
                        color = HupuRed,
                        modifier = Modifier.clickable { openInBrowser(block.url) }
                    )
                }
            }
        }
    }
}

@Composable
private fun HtmlParagraph(
    block: HtmlBlock.Paragraph,
    fontSize: TextUnit,
    lineHeight: TextUnit
) {
    val inlineContent = block.inlineImages.mapValues { (_, url) ->
        InlineTextContent(
            Placeholder(
                width = 22.sp,
                height = 22.sp,
                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
            )
        ) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
    val hasLink = block.text.getStringAnnotations("URL", 0, block.text.length).isNotEmpty()
    if (!hasLink) {
        SelectionContainer {
            Text(
                text = block.text,
                inlineContent = inlineContent,
                fontSize = fontSize,
                lineHeight = lineHeight,
                color = TextPrimary
            )
        }
    } else {
        var layout by remember(block.text) { mutableStateOf<TextLayoutResult?>(null) }
        Text(
            text = block.text,
            inlineContent = inlineContent,
            fontSize = fontSize,
            lineHeight = lineHeight,
            color = TextPrimary,
            onTextLayout = { layout = it },
            modifier = Modifier.pointerInput(block.text) {
                detectTapGestures { position ->
                    val offset = layout?.getOffsetForPosition(position) ?: return@detectTapGestures
                    block.text.getStringAnnotations("URL", offset, offset)
                        .firstOrNull()?.let { openInBrowser(it.item) }
                }
            }
        )
    }
}

private class HtmlBlockBuilder {
    val blocks = mutableListOf<HtmlBlock>()
    private var builder = AnnotatedString.Builder()
    private var inlineImages = mutableMapOf<String, String>()
    private var inlineSeq = 0
    private var styleDepth = 0
    var preDepth = 0

    fun appendText(text: String) {
        if (text.isEmpty()) return
        val normalized = if (preDepth > 0) {
            text.replace('\u00A0', ' ')
        } else {
            text.replace('\u00A0', ' ').replace(Regex("[ \\t\\r\\n]+"), " ")
        }
        builder.append(normalized)
    }

    fun appendNewline() {
        builder.append("\n")
    }

    fun appendInlineImage(url: String) {
        val id = "emoji${inlineSeq++}"
        inlineImages[id] = url
        builder.appendInlineContent(id, "[表情]")
    }

    fun pushStyle(style: SpanStyle) {
        builder.pushStyle(style)
        styleDepth++
    }

    fun pop() {
        // 段落 flush 会重置 builder 并清栈，跨段落的 pop 直接忽略防崩
        if (styleDepth > 0) {
            builder.pop()
            styleDepth--
        }
    }

    fun pushLink(url: String) {
        builder.pushStyle(
            SpanStyle(color = HupuRed, textDecoration = TextDecoration.Underline)
        )
        builder.pushStringAnnotation("URL", url)
        styleDepth += 2
    }

    fun popLink() {
        pop() // annotation
        pop() // style
    }

    fun flushParagraph() {
        val text = builder.toAnnotatedString()
        if (text.text.isNotBlank() || inlineImages.isNotEmpty()) {
            blocks.add(HtmlBlock.Paragraph(text, inlineImages.toMap()))
        }
        builder = AnnotatedString.Builder()
        inlineImages = mutableMapOf()
        styleDepth = 0
    }

    fun addImage(displayUrl: String, viewerUrl: String) {
        flushParagraph()
        blocks.add(HtmlBlock.Image(displayUrl, viewerUrl))
    }

    fun addVideo(url: String, posterUrl: String?) {
        flushParagraph()
        blocks.add(HtmlBlock.Video(url, posterUrl))
    }
}

private val BLOCK_TAGS = setOf(
    "p", "div", "section", "article", "header", "footer", "blockquote",
    "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "table", "figure",
    "figcaption", "center", "pre", "hr"
)

private fun parseHtmlBlocks(html: String): List<HtmlBlock> {
    if (html.isBlank()) return emptyList()
    val builder = HtmlBlockBuilder()
    val body = Jsoup.parseBodyFragment(html).body()
    body.childNodes().forEach { walkNode(it, builder) }
    builder.flushParagraph()
    return builder.blocks
}

private fun walkNode(node: Node, builder: HtmlBlockBuilder) {
    when (node) {
        is TextNode -> builder.appendText(node.wholeText)
        is Element -> walkElement(node, builder)
        else -> Unit
    }
}

private fun walkChildren(element: Element, builder: HtmlBlockBuilder) {
    element.childNodes().forEach { walkNode(it, builder) }
}

private fun walkElement(element: Element, builder: HtmlBlockBuilder) {
    // 桌面编辑器图片格式 <center class="hupu-img" src="...">（本端发帖产物）
    if (element.hasClass("hupu-img") && element.attr("src").isNotEmpty()) {
        handleImage(element, builder)
        return
    }
    when (element.tagName().lowercase()) {
        "script", "style", "head", "noscript" -> Unit
        "br" -> builder.appendNewline()
        "hr" -> builder.flushParagraph()
        "img" -> handleImage(element, builder)
        "video" -> {
            val src = normalizeUrl(
                element.attr("src").ifEmpty {
                    element.selectFirst("source")?.attr("src") ?: ""
                }
            )
            val poster = normalizeUrl(element.attr("poster")).ifEmpty { null }
            if (src.isNotEmpty()) builder.addVideo(src, poster)
            else if (poster != null) builder.addImage(poster, poster)
        }

        "iframe" -> {
            val src = normalizeUrl(element.attr("src"))
            if (src.isNotEmpty()) builder.addVideo(src, null)
        }

        "a" -> {
            // 链接里包图片：按图片处理（点图大图查看），不走链接
            val img = element.selectFirst("img")
            if (img != null && element.text().isBlank()) {
                handleImage(img, builder)
                return
            }
            val href = normalizeUrl(element.attr("href"))
            if (href.startsWith("http")) {
                builder.pushLink(href)
                walkChildren(element, builder)
                builder.popLink()
            } else {
                walkChildren(element, builder)
            }
        }

        "h1", "h2", "h3", "h4", "h5", "h6" -> {
            builder.flushParagraph()
            val size = when (element.tagName().lowercase()) {
                "h1" -> 22.sp
                "h2" -> 20.sp
                "h3" -> 18.sp
                else -> 16.sp
            }
            styled(
                element, builder,
                SpanStyle(fontSize = size, fontWeight = FontWeight.Bold)
            )
            builder.flushParagraph()
        }

        "blockquote" -> {
            builder.flushParagraph()
            styled(element, builder, SpanStyle(fontStyle = FontStyle.Italic))
            builder.flushParagraph()
        }

        "strong", "b" -> styled(element, builder, SpanStyle(fontWeight = FontWeight.Bold))
        "em", "i" -> styled(element, builder, SpanStyle(fontStyle = FontStyle.Italic))
        "u" -> styled(
            element, builder, SpanStyle(textDecoration = TextDecoration.Underline)
        )

        "s", "strike", "del" -> styled(
            element, builder, SpanStyle(textDecoration = TextDecoration.LineThrough)
        )

        "code" -> styled(element, builder, SpanStyle(fontFamily = FontFamily.Monospace))
        "font", "span" -> {
            val color = parseCssColor(
                element.attr("color").ifEmpty {
                    Regex("color\\s*:\\s*([^;]+)").find(element.attr("style"))
                        ?.groupValues?.get(1)?.trim() ?: ""
                }
            )
            if (color != null) {
                styled(element, builder, SpanStyle(color = color))
            } else {
                walkChildren(element, builder)
            }
        }

        "li" -> {
            builder.flushParagraph()
            builder.appendText("• ")
            walkChildren(element, builder)
            builder.flushParagraph()
        }

        "tr" -> {
            builder.flushParagraph()
            val cells = element.children().filter {
                it.tagName().lowercase() in setOf("td", "th")
            }
            cells.forEachIndexed { index, cell ->
                if (index > 0) builder.appendText(" | ")
                walkChildren(cell, builder)
            }
            builder.flushParagraph()
        }

        "pre" -> {
            builder.flushParagraph()
            builder.preDepth++
            walkChildren(element, builder)
            builder.preDepth--
            builder.flushParagraph()
        }

        in BLOCK_TAGS -> {
            builder.flushParagraph()
            walkChildren(element, builder)
            builder.flushParagraph()
        }

        else -> walkChildren(element, builder)
    }
}

private fun styled(element: Element, builder: HtmlBlockBuilder, style: SpanStyle) {
    builder.pushStyle(style)
    walkChildren(element, builder)
    builder.pop()
}

private fun handleImage(element: Element, builder: HtmlBlockBuilder) {
    val rawSrc = element.attr("src")
        .ifEmpty { element.attr("data-src") }
        .ifEmpty { element.attr("data-original") }
    val src = normalizeUrl(rawSrc)
    if (src.isEmpty() || !src.startsWith("http")) {
        val alt = element.attr("alt")
        if (alt.isNotBlank()) builder.appendText(alt)
        return
    }
    // GIF 原图在 data-gif（与 Mac 版点图逻辑一致）
    val gif = normalizeUrl(element.attr("data-gif"))
    val viewerUrl = gif.ifEmpty { src }
    if (isEmojiImage(element, src)) {
        builder.appendInlineImage(src)
    } else {
        builder.addImage(src, viewerUrl)
    }
}

/**
 * 表情小图判定（对应 Mac 版按原图宽高 ≤160 内联的规则，
 * 这里拿不到原图尺寸，用 class/尺寸属性/URL 特征推断）。
 */
private fun isEmojiImage(element: Element, src: String): Boolean {
    val classAndId = (element.className() + " " + element.id()).lowercase()
    if (listOf("emoji", "emoticon", "emotion", "face").any { it in classAndId }) {
        return true
    }
    val width = element.attr("width").filter { it.isDigit() }.toIntOrNull()
    val height = element.attr("height").filter { it.isDigit() }.toIntOrNull()
    if (width != null && height != null && width <= 160 && height <= 160) return true
    if (width != null && width in 1..64) return true
    val styleWidth = Regex("width\\s*:\\s*(\\d+)px").find(element.attr("style"))
        ?.groupValues?.get(1)?.toIntOrNull()
    if (styleWidth != null && styleWidth <= 64) return true
    val lowerSrc = src.lowercase()
    if (listOf("/emotion/", "/emoji/", "emoticon").any { it in lowerSrc }) return true
    val dims = Regex("_w_(\\d+)_h_(\\d+)").find(lowerSrc)
    if (dims != null) {
        val w = dims.groupValues[1].toIntOrNull() ?: Int.MAX_VALUE
        val h = dims.groupValues[2].toIntOrNull() ?: Int.MAX_VALUE
        if (w <= 160 && h <= 160) return true
    }
    return false
}

private fun normalizeUrl(url: String): String {
    val trimmed = url.trim()
    return when {
        trimmed.isEmpty() -> ""
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("/") -> "https://m.hupu.com$trimmed"
        else -> trimmed
    }
}

private fun parseCssColor(value: String): Color? {
    val v = value.trim().lowercase()
    if (!v.startsWith("#")) return null
    val hex = v.removePrefix("#")
    return try {
        when (hex.length) {
            3 -> {
                val r = hex[0].toString().repeat(2).toInt(16)
                val g = hex[1].toString().repeat(2).toInt(16)
                val b = hex[2].toString().repeat(2).toInt(16)
                Color(0xFF000000L or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong())
            }

            6 -> Color(0xFF000000L or hex.toLong(16))
            8 -> Color(hex.toLong(16))
            else -> null
        }
    } catch (_: Exception) {
        null
    }
}

private fun htmlToPlainText(html: String): String =
    Jsoup.parseBodyFragment(html).text().trim()

private fun escapeHtml(s: String): String = s
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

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
