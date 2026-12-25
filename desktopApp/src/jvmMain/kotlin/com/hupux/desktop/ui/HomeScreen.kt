package com.hupux.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.hupux.data.model.HotItem
import com.hupux.data.model.MatchItem
import com.hupux.data.model.Post
import com.hupux.data.repository.FollowedZonesRepository
import com.hupux.data.repository.HomeRepository
import com.hupux.data.repository.ZoneRepository
import com.hupux.data.scraper.HupuMatchScraper
import com.hupux.desktop.ui.theme.AppBg
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 首页（对齐 Mac 版 HomeView.swift）：
 * 官方多频道胶囊栏（默认 NBA）+ 频道管理 + 频道赛程条 +
 * 资讯/步行街/推荐/热榜列表，滑到底自动加载更多。
 *
 * [followedRepo] 为保持旧签名兼容而保留（Mac 版首页无「关注」频道，不再使用）。
 * [onLeagueClick] 在点击赛程标题时回调（同时内部打开完整赛程页，App 未接线时为无操作）；
 * [onTeamClick] 预留给球队页接线，当前赛程卡点击仍进比赛详情（与 Mac 版一致），暂未触发。
 */
@Composable
fun HomeScreen(
    homeRepo: HomeRepository,
    zoneRepo: ZoneRepository,
    followedRepo: FollowedZonesRepository,
    onPostClick: (String) -> Unit,
    onTopicClick: (Long, String) -> Unit = { _, _ -> },
    matchScraper: HupuMatchScraper? = null,
    onMatchClick: (MatchItem) -> Unit = {},
    onZoneClick: (String, String) -> Unit = { _, _ -> },
    onTeamClick: (String) -> Unit = {},
    onLeagueClick: (String) -> Unit = {}
) {
    val ordered = remember {
        mutableStateListOf<HomeChannel>().apply {
            addAll(HomeChannelPreferences.loadOrder())
        }
    }
    val enabled = remember {
        mutableStateListOf<HomeChannel>().apply {
            addAll(HomeChannelPreferences.loadEnabled())
        }
    }
    var channel by remember { mutableStateOf(HomeContentCache.channel) }
    var showChannelManage by remember { mutableStateOf(false) }
    var scheduleChannel by remember { mutableStateOf<HomeChannel?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    val visibleChannels = ordered.filter { it in enabled }
        .ifEmpty { HomeChannel.defaultEnabled }

    fun persistPreferences() {
        HomeChannelPreferences.save(ordered.toList(), enabled.toSet())
    }

    fun selectChannel(next: HomeChannel) {
        channel = next
        HomeContentCache.channel = next
    }

    // 当前频道被隐藏时切回 NBA（核心频道不可隐藏，NBA 始终可见）
    LaunchedEffect(visibleChannels) {
        if (channel !in visibleChannels) selectChannel(HomeChannel.NBA)
    }

    val scheduleTarget = scheduleChannel
    if (scheduleTarget != null && scheduleTarget.scheduleBusinessId != null) {
        ScheduleListScreen(
            tagLabel = scheduleTarget.scheduleLabel ?: scheduleTarget.title,
            businessId = scheduleTarget.scheduleBusinessId,
            matchScraper = matchScraper,
            onMatchClick = onMatchClick,
            onBack = { scheduleChannel = null }
        )
        return
    }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        // 顶行统一 44 高：频道胶囊栏（左键拖动横滑）+ 频道管理 + 刷新
        Row(
            Modifier.fillMaxWidth().height(44.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HomeChannelBar(
                visibleChannels = visibleChannels,
                selected = channel,
                onSelect = { selectChannel(it) },
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { showChannelManage = true },
                modifier = Modifier.size(28.dp)
            ) {
                Text("☰", fontSize = 15.sp, color = TextPrimary)
            }
            IconButton(
                onClick = {
                    HomeContentCache.pendingRefresh.add(channel.id)
                    reloadKey++
                },
                modifier = Modifier.size(28.dp)
            ) {
                Text("↻", fontSize = 16.sp, color = TextPrimary)
            }
            Spacer(Modifier.width(12.dp))
        }
        HorizontalDivider(thickness = 0.5.dp)

        // 频道专属赛程条（绝不跨联赛混放）
        val businessId = channel.scheduleBusinessId
        if (businessId != null && matchScraper != null) {
            key(channel.id) {
                HomeScheduleStrip(
                    tagLabel = channel.scheduleLabel ?: channel.title,
                    businessId = businessId,
                    matchScraper = matchScraper,
                    onMatchClick = onMatchClick,
                    onTitleClick = { scheduleChannel = channel }
                )
            }
        }

        AnimatedContent(
            targetState = channel,
            transitionSpec = {
                (fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 24 })
                    .togetherWith(fadeOut(tween(160)))
            },
            label = "homeChannelContent",
            modifier = Modifier.weight(1f)
        ) { current ->
            when (current) {
                HomeChannel.HOT -> HotContent(homeRepo, reloadKey, onTopicClick)
                HomeChannel.RECOMMEND -> RecommendContent(
                    homeRepo, reloadKey, onPostClick, onZoneClick
                )
                HomeChannel.GAMBIA -> WalkingContent(
                    zoneRepo, reloadKey, onPostClick, onZoneClick
                )
                else -> NewsContent(current, zoneRepo, reloadKey, onPostClick)
            }
        }
    }

    if (showChannelManage) {
        HomeChannelManageDialog(
            ordered = ordered.toList(),
            enabled = enabled.toSet(),
            onMove = { target, delta ->
                val index = ordered.indexOf(target)
                val next = index + delta
                if (index >= 0 && next in ordered.indices) {
                    val tmp = ordered[index]
                    ordered[index] = ordered[next]
                    ordered[next] = tmp
                    persistPreferences()
                }
            },
            onToggle = { target, isEnabled ->
                if (!isEnabled && target.isCore) return@HomeChannelManageDialog
                if (isEnabled) {
                    if (target !in enabled) enabled.add(target)
                } else {
                    enabled.remove(target)
                }
                persistPreferences()
            },
            onReset = {
                ordered.clear()
                ordered.addAll(HomeChannel.entries)
                enabled.clear()
                enabled.addAll(HomeChannel.defaultEnabled)
                HomeChannelPreferences.reset()
            },
            onDismiss = { showChannelManage = false }
        )
    }
}

// ── 滑到底加载更多哨兵 ──────────────────────────────────────────────────

@Composable
private fun LoadMoreEffect(
    listState: LazyListState,
    hasMore: Boolean,
    loadingMore: Boolean,
    onLoadMore: () -> Unit
) {
    val latestOnLoadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(listState, hasMore, loadingMore) {
        if (!hasMore || loadingMore) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            last to info.totalItemsCount
        }.collect { (last, total) ->
            if (total > 0 && last >= total - 3) latestOnLoadMore()
        }
    }
}

@Composable
private fun LoadMoreFooter() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            color = HupuRed,
            strokeWidth = 2.dp
        )
        Spacer(Modifier.width(8.dp))
        Text("加载中…", fontSize = 12.sp, color = TextSecondary)
    }
}

// ── 推荐频道 ────────────────────────────────────────────────────────────

@Composable
private fun RecommendContent(
    homeRepo: HomeRepository,
    reloadKey: Int,
    onPostClick: (String) -> Unit,
    onZoneClick: (String, String) -> Unit
) {
    var posts by remember { mutableStateOf(HomeContentCache.recommendPosts) }
    var hasMore by remember { mutableStateOf(HomeContentCache.recommendHasMore) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    suspend fun load(reset: Boolean) {
        if (reset) loading = posts.isEmpty() else loadingMore = true
        error = null
        try {
            // 与 Mac 版一致：移动端推荐流，首次 3 批、翻页 2 批，失败自动网页兜底
            val batch = homeRepo.getMobileRecommend(
                clientId = HomeChannelPreferences.mobileClientId(),
                cookie = "",
                batches = if (reset) 3 else 2,
                allowFallback = true
            )
            val seen = if (reset) mutableSetOf() else posts.map { it.tid }.toMutableSet()
            val fresh = batch.posts.filter { seen.add(it.tid) }
            posts = if (reset) fresh else posts + fresh
            hasMore = batch.hasMore && fresh.isNotEmpty()
            HomeContentCache.recommendPosts = posts
            HomeContentCache.recommendHasMore = hasMore
            if (posts.isEmpty()) error = "暂时没有推荐内容"
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
            if (posts.isEmpty()) error = e.message ?: "加载失败"
            hasMore = false
        }
        loading = false
        loadingMore = false
    }

    LaunchedEffect(reloadKey) {
        val refresh = HomeContentCache.pendingRefresh.remove(HomeChannel.RECOMMEND.id)
        if (posts.isEmpty() || refresh) load(reset = true)
    }
    LoadMoreEffect(listState, hasMore, loadingMore || loading) {
        scope.launch { load(reset = false) }
    }

    HomeListScaffold(
        loading = loading && posts.isEmpty(),
        error = if (posts.isEmpty()) error else null,
        emptyText = if (posts.isEmpty() && !loading && error == null) "暂无内容" else null,
        onRetry = { scope.launch { load(reset = true) } }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(posts, key = { _, post -> post.tid }) { index, post ->
                PostCard(post, onPostClick, alternate = index % 2 == 1, onZoneClick = onZoneClick)
            }
            if (hasMore) {
                item(key = "load-more") { LoadMoreFooter() }
            }
        }
    }
}

// ── 热榜频道 ────────────────────────────────────────────────────────────

@Composable
private fun HotContent(
    homeRepo: HomeRepository,
    reloadKey: Int,
    onTopicClick: (Long, String) -> Unit
) {
    var hotItems by remember { mutableStateOf(HomeContentCache.hotItems) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    suspend fun load() {
        loading = hotItems.isEmpty()
        error = null
        try {
            val seen = mutableSetOf<Long>()
            hotItems = homeRepo.getHotItems().filter { seen.add(it.tagId) }
            HomeContentCache.hotItems = hotItems
            if (hotItems.isEmpty()) error = "暂时没有热榜内容"
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
            if (hotItems.isEmpty()) error = e.message ?: "加载失败"
        }
        loading = false
    }

    LaunchedEffect(reloadKey) {
        val refresh = HomeContentCache.pendingRefresh.remove(HomeChannel.HOT.id)
        if (hotItems.isEmpty() || refresh) load()
    }

    HomeListScaffold(
        loading = loading && hotItems.isEmpty(),
        error = if (hotItems.isEmpty()) error else null,
        emptyText = if (hotItems.isEmpty() && !loading && error == null) "暂无内容" else null,
        onRetry = { scope.launch { load() } }
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(hotItems, key = { _, item -> item.tagId }) { index, item ->
                HotItemCard(item, alternate = index % 2 == 1) {
                    onTopicClick(item.tagId, item.tagName)
                }
            }
        }
    }
}

// ── 资讯频道（NBA/国际足球/英雄联盟/CBA/中国足球/王者荣耀/…）──────────

@Composable
private fun NewsContent(
    channel: HomeChannel,
    zoneRepo: ZoneRepository,
    reloadKey: Int,
    onPostClick: (String) -> Unit
) {
    var items by remember(channel) {
        mutableStateOf(HomeContentCache.newsItems[channel].orEmpty())
    }
    var hasMore by remember(channel) {
        mutableStateOf(HomeContentCache.newsHasMore[channel] ?: false)
    }
    var loading by remember(channel) { mutableStateOf(false) }
    var loadingMore by remember(channel) { mutableStateOf(false) }
    var error by remember(channel) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun saveCache() {
        HomeContentCache.newsItems[channel] = items
        HomeContentCache.newsHasMore[channel] = hasMore
    }

    suspend fun loadFromZone(reset: Boolean) {
        val cursor = if (reset) null else HomeContentCache.newsZoneCursor[channel]
        val (zoneItems, nextCursor) = fetchZoneFallbackNews(zoneRepo, channel, cursor)
        val seen = if (reset) mutableSetOf() else items.map { it.tid }.toMutableSet()
        val fresh = zoneItems.filter { seen.add(it.tid) }
        items = if (reset) fresh else items + fresh
        HomeContentCache.newsFromZone.add(channel)
        HomeContentCache.newsZoneCursor[channel] = nextCursor
        hasMore = nextCursor != null && fresh.isNotEmpty()
        saveCache()
    }

    suspend fun load(reset: Boolean) {
        if (reset) loading = items.isEmpty() else loadingMore = true
        error = null
        val tagCode = channel.newsTagCode
        try {
            if (tagCode == null || (!reset && channel in HomeContentCache.newsFromZone)) {
                loadFromZone(reset)
            } else {
                val preCount = if (reset) 0
                else HomeContentCache.newsPreCount[channel] ?: 0
                val page = withContext(Dispatchers.IO) {
                    HomeFeedService.fetchNewsChannel(tagCode, preCount)
                }
                if (page.items.isEmpty() && reset) {
                    // 资讯接口无数据：改走 shared 专区帖子兜底
                    loadFromZone(reset = true)
                } else {
                    val seen = if (reset) mutableSetOf()
                    else items.map { it.tid }.toMutableSet()
                    val fresh = page.items.filter { seen.add(it.tid) }
                    items = if (reset) fresh else items + fresh
                    HomeContentCache.newsFromZone.remove(channel)
                    HomeContentCache.newsPreCount[channel] = preCount + page.rawCount
                    hasMore = page.hasMore
                    saveCache()
                }
            }
            if (items.isEmpty()) error = "暂无资讯"
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
            if (reset && items.isEmpty()) {
                // 资讯接口失败：改走 shared 专区帖子兜底，兜底也失败才报错
                runCatching { loadFromZone(reset = true) }
                    .onFailure { error = e.message ?: "加载失败" }
                if (items.isEmpty() && error == null) error = e.message ?: "加载失败"
            } else if (items.isEmpty()) {
                error = e.message ?: "加载失败"
            }
            if (items.isNotEmpty() && !reset) hasMore = false
            saveCache()
        }
        loading = false
        loadingMore = false
    }

    LaunchedEffect(channel, reloadKey) {
        val refresh = HomeContentCache.pendingRefresh.remove(channel.id)
        if (items.isEmpty() || refresh) load(reset = true)
    }
    LoadMoreEffect(listState, hasMore, loadingMore || loading) {
        scope.launch { load(reset = false) }
    }

    HomeListScaffold(
        loading = loading && items.isEmpty(),
        error = if (items.isEmpty()) error else null,
        emptyText = if (items.isEmpty() && !loading && error == null) "暂无资讯" else null,
        onRetry = { scope.launch { load(reset = true) } }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
                HomeNewsCard(item, alternate = index % 2 == 1) { onPostClick(item.tid) }
            }
            if (hasMore) {
                item(key = "load-more") { LoadMoreFooter() }
            }
        }
    }
}

// ── 步行街频道 ──────────────────────────────────────────────────────────

@Composable
private fun WalkingContent(
    zoneRepo: ZoneRepository,
    reloadKey: Int,
    onPostClick: (String) -> Unit,
    onZoneClick: (String, String) -> Unit
) {
    var posts by remember { mutableStateOf(HomeContentCache.walkingPosts) }
    var hasMore by remember { mutableStateOf(HomeContentCache.walkingHasMore) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun saveCache() {
        HomeContentCache.walkingPosts = posts
        HomeContentCache.walkingHasMore = hasMore
    }

    suspend fun loadFromZone(reset: Boolean) {
        val cursor = if (reset) null else HomeContentCache.walkingZoneCursor
        val (zonePosts, nextCursor) =
            fetchZoneFallbackPosts(zoneRepo, HomeChannel.GAMBIA, cursor)
        val seen = if (reset) mutableSetOf() else posts.map { it.tid }.toMutableSet()
        val fresh = zonePosts.filter { seen.add(it.tid) }
        posts = if (reset) fresh else posts + fresh
        HomeContentCache.walkingFromZone = true
        HomeContentCache.walkingZoneCursor = nextCursor
        hasMore = nextCursor != null && fresh.isNotEmpty()
        saveCache()
    }

    suspend fun load(reset: Boolean) {
        if (reset) loading = posts.isEmpty() else loadingMore = true
        error = null
        try {
            if (!reset && HomeContentCache.walkingFromZone) {
                loadFromZone(reset = false)
            } else {
                val cursor = if (reset) null else HomeContentCache.walkingCursor
                val page = withContext(Dispatchers.IO) {
                    HomeFeedService.fetchWalkingStreet(cursor)
                }
                if (page.posts.isEmpty() && reset) {
                    loadFromZone(reset = true)
                } else {
                    val seen = if (reset) mutableSetOf()
                    else posts.map { it.tid }.toMutableSet()
                    val fresh = page.posts.filter { seen.add(it.tid) }
                    posts = if (reset) fresh else posts + fresh
                    HomeContentCache.walkingFromZone = false
                    HomeContentCache.walkingCursor = page.nextCursor
                    hasMore = page.hasMore
                    saveCache()
                }
            }
            if (posts.isEmpty()) error = "暂无帖子"
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
            if (reset && posts.isEmpty()) {
                runCatching { loadFromZone(reset = true) }
                    .onFailure { error = e.message ?: "加载失败" }
                if (posts.isEmpty() && error == null) error = e.message ?: "加载失败"
            } else if (posts.isEmpty()) {
                error = e.message ?: "加载失败"
            }
            if (posts.isNotEmpty() && !reset) hasMore = false
            saveCache()
        }
        loading = false
        loadingMore = false
    }

    LaunchedEffect(reloadKey) {
        val refresh = HomeContentCache.pendingRefresh.remove(HomeChannel.GAMBIA.id)
        if (posts.isEmpty() || refresh) load(reset = true)
    }
    LoadMoreEffect(listState, hasMore, loadingMore || loading) {
        scope.launch { load(reset = false) }
    }

    HomeListScaffold(
        loading = loading && posts.isEmpty(),
        error = if (posts.isEmpty()) error else null,
        emptyText = if (posts.isEmpty() && !loading && error == null) "暂无帖子" else null,
        onRetry = { scope.launch { load(reset = true) } }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(posts, key = { _, post -> post.tid }) { index, post ->
                PostCard(post, onPostClick, alternate = index % 2 == 1, onZoneClick = onZoneClick)
            }
            if (hasMore) {
                item(key = "load-more") { LoadMoreFooter() }
            }
        }
    }
}

// ── 列表状态脚手架：loading / 错误 / 空 / 内容 ─────────────────────────

@Composable
private fun HomeListScaffold(
    loading: Boolean,
    error: String?,
    emptyText: String?,
    onRetry: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        when {
            loading -> HomeLoadingErrorView()
            error != null -> HomeLoadingErrorView(error = error, onRetry = onRetry)
            emptyText != null -> HomeLoadingErrorView(emptyText = emptyText)
            else -> content()
        }
    }
}

// ── 卡片（对齐 Mac 版 PostRowView / HomeNewsRowView / HotRowView）──────

@Composable
fun PostCard(
    post: Post,
    onClick: (String) -> Unit,
    alternate: Boolean = false,
    onZoneClick: (String, String) -> Unit = { _, _ -> }
) {
    Row(
        Modifier.fillMaxWidth()
            .homeFeedCard(alternate)
            .clickable { onClick(post.tid) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(
                post.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (post.label.isNotEmpty()) {
                    Text(
                        post.label,
                        fontSize = 12.sp,
                        color = HupuRed,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable {
                                onZoneClick(post.topicId.toString(), post.label)
                            }
                            .padding(horizontal = 2.dp, vertical = 1.dp)
                    )
                }
                if (post.username.isNotEmpty()) {
                    Text(post.username, fontSize = 12.sp, color = TextSecondary, maxLines = 1)
                }
                if (post.time.isNotEmpty()) {
                    Text(post.time, fontSize = 12.sp, color = TextSecondary, maxLines = 1)
                }
                Text("回复 ${post.replies}", fontSize = 12.sp, color = TextSecondary)
                if (post.lights > 0) {
                    Text("亮了 ${post.lights}", fontSize = 12.sp, color = TextSecondary)
                }
                if (post.isVideo) {
                    Text("▶ 视频", fontSize = 12.sp, color = TextSecondary)
                }
            }
        }
        val image = post.images.firstOrNull()
        if (!image.isNullOrEmpty()) {
            Spacer(Modifier.width(12.dp))
            AsyncImage(
                model = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(width = 112.dp, height = 74.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f))
            )
        }
    }
}

@Composable
private fun HomeNewsCard(item: HomeNewsItem, alternate: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .homeFeedCard(alternate)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            if (item.isPinned || item.badges.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.isPinned) {
                        Text(
                            "置顶",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(HupuRed)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    item.badges.forEach { badge ->
                        Text(
                            badge.name,
                            fontSize = 11.sp,
                            color = parseHexColor(badge.colorHex),
                            maxLines = 1
                        )
                    }
                }
            }
            Text(
                item.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.publishTime.isNotEmpty()) {
                    Text(item.publishTime, fontSize = 12.sp, color = TextSecondary, maxLines = 1)
                }
                Text("回复 ${item.replies}", fontSize = 12.sp, color = TextSecondary)
                if (item.lights > 0) {
                    Text("亮了 ${item.lights}", fontSize = 12.sp, color = TextSecondary)
                }
                if (item.isVideo) {
                    Text("▶ 视频", fontSize = 12.sp, color = TextSecondary)
                }
            }
        }
        if (item.img.isNotEmpty()) {
            Spacer(Modifier.width(12.dp))
            AsyncImage(
                model = item.img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(width = 124.dp, height = 82.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f))
            )
        }
    }
}

@Composable
private fun HotItemCard(item: HotItem, alternate: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .homeFeedCard(alternate)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            item.rank.toString(),
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (item.rank <= 3) HupuRed else TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(32.dp)
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                item.tagName,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (item.heat > 0) {
                Text("热度 ${item.heat}", fontSize = 12.sp, color = TextSecondary)
            }
        }
        if (item.icon.isNotEmpty()) {
            AsyncImage(
                model = item.icon,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f))
            )
        }
    }
}

private fun parseHexColor(hex: String): Color {
    val cleaned = hex.trim().removePrefix("#")
    val value = cleaned.toLongOrNull(16) ?: return Color(0xFF2A9DF4)
    return if (cleaned.length <= 6) {
        Color(0xFF000000L or value)
    } else {
        Color(value)
    }
}
