package com.hupux.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CornerRadius
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RoundRect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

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

    // 刷新当前频道并回顶部（↻ 按钮与双击当前频道标签共用；
    // 各频道内容收到 pendingRefresh 后自行 animateScrollToItem(0)）
    fun refreshCurrent() {
        HomeContentCache.pendingRefresh.add(channel.id)
        reloadKey++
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
                modifier = Modifier.weight(1f),
                onReselect = { refreshCurrent() }
            )
            IconButton(
                onClick = { showChannelManage = true },
                modifier = Modifier.size(28.dp)
            ) {
                Text("☰", fontSize = 15.sp, color = TextPrimary)
            }
            IconButton(
                onClick = { refreshCurrent() },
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
                // 只做短淡入淡出：整列滑动会对整个 LazyColumn 做图层变换，
                // 且过渡期间新旧两列同时绘制，Windows 上切换频道明显掉帧
                fadeIn(tween(150)).togetherWith(fadeOut(tween(100)))
            },
            label = "homeChannelContent",
            modifier = Modifier.weight(1f)
        ) { current ->
            // 显式按频道 key：AnimatedContent 过渡期新旧两列并存，
            // 每个频道必须有独立组合槽（remember/LaunchedEffect/listState
            // 互不串扰），不依赖 AnimatedContent 内部是否按 targetState 分槽。
            // 否则切频道可能复用旧槽、旧频道的在途 scope 请求回写新列表，
            // 表现为赛程条已更新而资讯列表卡在旧频道（Mac 版同款 bug）。
            key(current.id) {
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

// ── 平滑惯性 ────────────────────────────────────────────────────────────

/**
 * 信息流 fling：指数衰减、摩擦略低于默认（0.85），松手后滑行更顺、
 * 不突然刹停；初速封顶 8000px/s，避免猛甩时一帧要组合/解码
 * 大量新项；速度降到 50px/s 直接停，不留长时间蠕动尾巴。
 * 普通克制：无回弹、无吸附、无额外动画。
 */
private class HomeFlingBehavior(
    private val decay: DecayAnimationSpec<Float>
) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val startVelocity = initialVelocity.coerceIn(-8000f, 8000f)
        if (abs(startVelocity) <= 50f) return initialVelocity
        var lastValue = 0f
        var velocityLeft = startVelocity
        AnimationState(initialValue = 0f, initialVelocity = startVelocity)
            .animateDecay(decay) {
                val delta = value - lastValue
                val consumed = scrollBy(delta)
                lastValue = value
                velocityLeft = velocity
                if (abs(delta - consumed) > 0.5f || abs(velocity) < 50f) {
                    cancelAnimation()
                }
            }
        return velocityLeft
    }
}

@Composable
private fun rememberHomeFlingBehavior(): FlingBehavior = remember {
    HomeFlingBehavior(exponentialDecay(frictionMultiplier = 0.85f))
}

// ── 图片预加载 ──────────────────────────────────────────────────────────

/**
 * 预取可见区下方 12 项的缩略图进 Coil 内存/磁盘缓存，滚动到时直接命中。
 * 请求尺寸与 [FeedThumbnail] 完全一致（同 dp × 同密度上限），
 * 否则内存缓存键对不上、预取白做。滚动降负：collectLatest + 60ms
 * 防抖，快速 fling 期间末项下标不断变化、预取一直被推迟，
 * 不与可见项抢解码；滑速放缓/停下才补预取。同一 URL 只请求一次。
 * [urls] 与列表下标对齐（无图项为 null）。
 */
@Composable
private fun FeedImagePrefetchEffect(
    listState: LazyListState,
    urls: List<String?>,
    width: Dp,
    height: Dp
) {
    val context = LocalPlatformContext.current
    val density = LocalDensity.current.density.coerceAtMost(2f)
    val decodeWidthPx = (width.value * density).toInt().coerceAtLeast(1)
    val decodeHeightPx = (height.value * density).toInt().coerceAtLeast(1)
    val requested = remember { mutableSetOf<String>() }
    val latestUrls by rememberUpdatedState(urls)
    LaunchedEffect(listState, decodeWidthPx, decodeHeightPx) {
        snapshotFlow {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: -1) to info.totalItemsCount
        }.distinctUntilChanged().collectLatest { (last, _) ->
            delay(60)
            val current = latestUrls
            if (current.isEmpty()) return@collectLatest
            val start = (last + 1).coerceIn(0, current.size)
            val end = minOf(current.size, start + 12)
            if (start >= end) return@collectLatest
            val loader = SingletonImageLoader.get(context)
            for (i in start until end) {
                val url = current[i]?.takeIf { it.isNotEmpty() } ?: continue
                if (!requested.add(url)) continue
                if (requested.size > 800) {
                    requested.clear()
                    requested.add(url)
                }
                loader.enqueue(
                    ImageRequest.Builder(context)
                        .data(url)
                        .size(decodeWidthPx, decodeHeightPx)
                        .build()
                )
            }
        }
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
        // distinctUntilChanged：滚动每帧 layoutInfo 都变，但只在末个可见项
        // 下标变化时才处理，避免每帧分配 Pair + 走 collect
        snapshotFlow {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: -1) to info.totalItemsCount
        }.distinctUntilChanged().collect { (last, total) ->
            // 提前 12 项（约一屏多）预取：快速滚动时在撞到底部
            //（转圈+等网络）之前就把下一页拉回来
            if (total > 0 && last >= total - 12) latestOnLoadMore()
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
    var refreshing by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val flingBehavior = rememberHomeFlingBehavior()
    val imageUrls = remember(posts) { posts.map { it.images.firstOrNull() } }
    FeedImagePrefetchEffect(listState, imageUrls, width = 112.dp, height = 74.dp)

    suspend fun load(reset: Boolean) {
        if (reset) {
            loading = posts.isEmpty()
            refreshing = true
        } else loadingMore = true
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
        } catch (e: kotlinx.coroutines.CancellationException) {
            refreshing = false
            throw e
        } catch (e: Exception) {
            if (posts.isEmpty()) error = e.message ?: "加载失败"
            hasMore = false
        }
        loading = false
        loadingMore = false
        refreshing = false
    }

    LaunchedEffect(reloadKey) {
        val refresh = HomeContentCache.pendingRefresh.remove(HomeChannel.RECOMMEND.id)
        if (posts.isEmpty() || refresh) {
            if (refresh && posts.isNotEmpty()) {
                scope.launch { runCatching { listState.animateScrollToItem(0) } }
            }
            load(reset = true)
        }
    }
    LoadMoreEffect(listState, hasMore, loadingMore || loading) {
        // 同步置位再 launch：否则协程真正运行前 collect 多次触发会并发拉多页
        if (!loadingMore && !loading) {
            loadingMore = true
            scope.launch { load(reset = false) }
        }
    }

    PullRefreshContainer(
        refreshing = refreshing && posts.isNotEmpty(),
        atTop = {
            listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset == 0
        },
        onRefresh = { if (!refreshing && !loading) scope.launch { load(reset = true) } }
    ) {
    HomeListScaffold(
        loading = loading && posts.isEmpty(),
        error = if (posts.isEmpty()) error else null,
        emptyText = if (posts.isEmpty() && !loading && error == null) "暂无内容" else null,
        onRetry = { scope.launch { load(reset = true) } }
    ) {
        LazyColumn(
            state = listState,
            flingBehavior = flingBehavior,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(posts, key = { _, post -> post.tid }, contentType = { _, _ -> "post" }) { index, post ->
                PostCard(post, onPostClick, alternate = index % 2 == 1, onZoneClick = onZoneClick, stableHeight = true)
            }
            if (hasMore) {
                item(key = "load-more", contentType = "footer") { LoadMoreFooter() }
            }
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
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val flingBehavior = rememberHomeFlingBehavior()
    val imageUrls = remember(hotItems) { hotItems.map { it.icon } }
    FeedImagePrefetchEffect(listState, imageUrls, width = 48.dp, height = 48.dp)

    suspend fun load() {
        loading = hotItems.isEmpty()
        refreshing = true
        error = null
        try {
            val seen = mutableSetOf<Long>()
            hotItems = homeRepo.getHotItems().filter { seen.add(it.tagId) }
            HomeContentCache.hotItems = hotItems
            if (hotItems.isEmpty()) error = "暂时没有热榜内容"
        } catch (e: kotlinx.coroutines.CancellationException) {
            refreshing = false
            throw e
        } catch (e: Exception) {
            if (hotItems.isEmpty()) error = e.message ?: "加载失败"
        }
        loading = false
        refreshing = false
    }

    LaunchedEffect(reloadKey) {
        val refresh = HomeContentCache.pendingRefresh.remove(HomeChannel.HOT.id)
        if (hotItems.isEmpty() || refresh) {
            if (refresh && hotItems.isNotEmpty()) {
                scope.launch { runCatching { listState.animateScrollToItem(0) } }
            }
            load()
        }
    }

    PullRefreshContainer(
        refreshing = refreshing && hotItems.isNotEmpty(),
        atTop = {
            listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset == 0
        },
        onRefresh = { if (!refreshing && !loading) scope.launch { load() } }
    ) {
    HomeListScaffold(
        loading = loading && hotItems.isEmpty(),
        error = if (hotItems.isEmpty()) error else null,
        emptyText = if (hotItems.isEmpty() && !loading && error == null) "暂无内容" else null,
        onRetry = { scope.launch { load() } }
    ) {
        LazyColumn(
            state = listState,
            flingBehavior = flingBehavior,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(hotItems, key = { _, item -> item.tagId }, contentType = { _, _ -> "hot" }) { index, item ->
                HotItemCard(item, alternate = index % 2 == 1) {
                    onTopicClick(item.tagId, item.tagName)
                }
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
    var refreshing by remember(channel) { mutableStateOf(false) }
    var loadingMore by remember(channel) { mutableStateOf(false) }
    var error by remember(channel) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // 滚动状态也按频道隔离，避免复用旧频道槽时新列表停在旧偏移
    val listState = remember(channel) { LazyListState() }
    val flingBehavior = rememberHomeFlingBehavior()
    val imageUrls = remember(items) { items.map { it.img } }
    FeedImagePrefetchEffect(listState, imageUrls, width = 124.dp, height = 82.dp)

    fun saveCache() {
        HomeContentCache.newsItems[channel] = items
        HomeContentCache.newsHasMore[channel] = hasMore
    }

    suspend fun loadFromZone(reset: Boolean) {
        val cursor = if (reset) null else HomeContentCache.newsZoneCursor[channel]
        val (zoneItems, nextCursor) = fetchZoneFallbackNews(zoneRepo, channel, cursor)
        // 已切走频道（组合销毁/scope 取消）时不再回写列表与缓存
        currentCoroutineContext().ensureActive()
        val seen = if (reset) mutableSetOf() else items.map { it.tid }.toMutableSet()
        val fresh = zoneItems.filter { seen.add(it.tid) }
        items = if (reset) fresh else items + fresh
        HomeContentCache.newsFromZone.add(channel)
        HomeContentCache.newsZoneCursor[channel] = nextCursor
        hasMore = nextCursor != null && fresh.isNotEmpty()
        saveCache()
    }

    suspend fun load(reset: Boolean) {
        if (reset) {
            loading = items.isEmpty()
            refreshing = true
        } else loadingMore = true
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
                currentCoroutineContext().ensureActive()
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
        } catch (e: kotlinx.coroutines.CancellationException) {
            refreshing = false
            throw e
        } catch (e: Exception) {
            if (reset && items.isEmpty()) {
                // 资讯接口失败：改走 shared 专区帖子兜底，兜底也失败才报错
                runCatching { loadFromZone(reset = true) }
                    .onFailure {
                        // runCatching 会吞 CancellationException：切频道取消后
                        // 必须重抛，否则已销毁组合还会继续写 error/缓存
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        error = e.message ?: "加载失败"
                    }
                if (items.isEmpty() && error == null) error = e.message ?: "加载失败"
            } else if (items.isEmpty()) {
                error = e.message ?: "加载失败"
            }
            if (items.isNotEmpty() && !reset) hasMore = false
            saveCache()
        }
        loading = false
        loadingMore = false
        refreshing = false
    }

    LaunchedEffect(channel, reloadKey) {
        val refresh = HomeContentCache.pendingRefresh.remove(channel.id)
        if (items.isEmpty() || refresh) {
            if (refresh && items.isNotEmpty()) {
                scope.launch { runCatching { listState.animateScrollToItem(0) } }
            }
            load(reset = true)
        }
    }
    LoadMoreEffect(listState, hasMore, loadingMore || loading) {
        // 同步置位再 launch：否则协程真正运行前 collect 多次触发会并发拉多页
        if (!loadingMore && !loading) {
            loadingMore = true
            scope.launch { load(reset = false) }
        }
    }

    PullRefreshContainer(
        refreshing = refreshing && items.isNotEmpty(),
        atTop = {
            listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset == 0
        },
        onRefresh = { if (!refreshing && !loading) scope.launch { load(reset = true) } }
    ) {
    HomeListScaffold(
        loading = loading && items.isEmpty(),
        error = if (items.isEmpty()) error else null,
        emptyText = if (items.isEmpty() && !loading && error == null) "暂无资讯" else null,
        onRetry = { scope.launch { load(reset = true) } }
    ) {
        LazyColumn(
            state = listState,
            flingBehavior = flingBehavior,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(items, key = { _, item -> item.key }, contentType = { _, _ -> "news" }) { index, item ->
                HomeNewsCard(item, alternate = index % 2 == 1) { onPostClick(item.tid) }
            }
            if (hasMore) {
                item(key = "load-more", contentType = "footer") { LoadMoreFooter() }
            }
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
    var refreshing by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val flingBehavior = rememberHomeFlingBehavior()
    val imageUrls = remember(posts) { posts.map { it.images.firstOrNull() } }
    FeedImagePrefetchEffect(listState, imageUrls, width = 112.dp, height = 74.dp)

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
        if (reset) {
            loading = posts.isEmpty()
            refreshing = true
        } else loadingMore = true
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
        } catch (e: kotlinx.coroutines.CancellationException) {
            refreshing = false
            throw e
        } catch (e: Exception) {
            if (reset && posts.isEmpty()) {
                runCatching { loadFromZone(reset = true) }
                    .onFailure {
                        // runCatching 会吞 CancellationException：切频道取消后
                        // 必须重抛，否则已销毁组合还会继续写 error/缓存
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        error = e.message ?: "加载失败"
                    }
                if (posts.isEmpty() && error == null) error = e.message ?: "加载失败"
            } else if (posts.isEmpty()) {
                error = e.message ?: "加载失败"
            }
            if (posts.isNotEmpty() && !reset) hasMore = false
            saveCache()
        }
        loading = false
        loadingMore = false
        refreshing = false
    }

    LaunchedEffect(reloadKey) {
        val refresh = HomeContentCache.pendingRefresh.remove(HomeChannel.GAMBIA.id)
        if (posts.isEmpty() || refresh) {
            if (refresh && posts.isNotEmpty()) {
                scope.launch { runCatching { listState.animateScrollToItem(0) } }
            }
            load(reset = true)
        }
    }
    LoadMoreEffect(listState, hasMore, loadingMore || loading) {
        // 同步置位再 launch：否则协程真正运行前 collect 多次触发会并发拉多页
        if (!loadingMore && !loading) {
            loadingMore = true
            scope.launch { load(reset = false) }
        }
    }

    PullRefreshContainer(
        refreshing = refreshing && posts.isNotEmpty(),
        atTop = {
            listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset == 0
        },
        onRefresh = { if (!refreshing && !loading) scope.launch { load(reset = true) } }
    ) {
    HomeListScaffold(
        loading = loading && posts.isEmpty(),
        error = if (posts.isEmpty()) error else null,
        emptyText = if (posts.isEmpty() && !loading && error == null) "暂无帖子" else null,
        onRetry = { scope.launch { load(reset = true) } }
    ) {
        LazyColumn(
            state = listState,
            flingBehavior = flingBehavior,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(posts, key = { _, post -> post.tid }, contentType = { _, _ -> "post" }) { index, post ->
                PostCard(post, onPostClick, alternate = index % 2 == 1, onZoneClick = onZoneClick, stableHeight = true)
            }
            if (hasMore) {
                item(key = "load-more", contentType = "footer") { LoadMoreFooter() }
            }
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
    onZoneClick: (String, String) -> Unit = { _, _ -> },
    /** 首页信息流传 true：标题恒两行、整卡恒高，滚动估高准确不跳动 */
    stableHeight: Boolean = false
) {
    val fontScale = LocalDensity.current.fontScale
    Row(
        Modifier.fillMaxWidth()
            .then(
                if (stableHeight) {
                    Modifier.heightIn(min = maxOf(98f, 56f * fontScale + 31f).dp)
                } else Modifier
            )
            .homeFeedCard(alternate)
            // 无水波纹：桌面端普通点击反馈即可，省每卡 indication 图层与动画
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick(post.tid) }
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
                overflow = TextOverflow.Ellipsis,
                modifier = if (stableHeight) {
                    Modifier.heightIn(min = (40f * fontScale).dp)
                } else Modifier
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = if (stableHeight) {
                    Modifier.heightIn(min = (16f * fontScale).dp)
                } else Modifier
            ) {
                if (post.label.isNotEmpty()) {
                    Text(
                        post.label,
                        fontSize = 12.sp,
                        color = HupuRed,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        // 不用 clip：clip 会给每张卡再建一个离屏图层，滚动时逐项合成
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                onZoneClick(post.topicId.toString(), post.label)
                            }
                            .padding(horizontal = 2.dp, vertical = 1.dp)
                    )
                }
                // 元信息合并成单个 Text：原来 4~5 个 Text 各做一次文本测量/布局，
                // 新项进入视口时逐项累积；合并后每卡只测一次
                Text(
                    buildList {
                        if (post.username.isNotEmpty()) add(post.username)
                        if (post.time.isNotEmpty()) add(post.time)
                        add("回复 ${post.replies}")
                        if (post.lights > 0) add("亮了 ${post.lights}")
                        if (post.isVideo) add("▶ 视频")
                    }.joinToString("   "),
                    fontSize = 12.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val image = post.images.firstOrNull()
        if (!image.isNullOrEmpty()) {
            Spacer(Modifier.width(12.dp))
            FeedThumbnail(image, width = 112.dp, height = 74.dp)
        }
    }
}

@Composable
private fun HomeNewsCard(item: HomeNewsItem, alternate: Boolean, onClick: () -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    Row(
        Modifier.fillMaxWidth()
            // 整卡恒高：徽标行/标题/元信息均占位定高（见下），滚动不跳动
            .heightIn(min = maxOf(106f, 73f * fontScale + 38f).dp)
            .homeFeedCard(alternate)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            // 徽标行恒占位，无徽标也留高
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.heightIn(min = (17f * fontScale).dp)
            ) {
                if (item.isPinned || item.badges.isNotEmpty()) {
                    if (item.isPinned) {
                        Text(
                            "置顶",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier
                                .background(HupuRed, CircleShape)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    // 徽标最多展示 3 个，避免异常数据把卡片撑高/多测文本
                    item.badges.take(3).forEach { badge ->
                        Text(
                            badge.name,
                            fontSize = 11.sp,
                            color = parseHexColor(badge.colorHex),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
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
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.heightIn(min = (40f * fontScale).dp)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.heightIn(min = (16f * fontScale).dp)
            ) {
                Text(
                    buildList {
                        if (item.publishTime.isNotEmpty()) add(item.publishTime)
                        add("回复 ${item.replies}")
                        if (item.lights > 0) add("亮了 ${item.lights}")
                        if (item.isVideo) add("▶ 视频")
                    }.joinToString("   "),
                    fontSize = 12.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (item.img.isNotEmpty()) {
            Spacer(Modifier.width(12.dp))
            FeedThumbnail(item.img, width = 124.dp, height = 82.dp)
        }
    }
}

@Composable
private fun HotItemCard(item: HotItem, alternate: Boolean, onClick: () -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = maxOf(70f, 56f * fontScale + 25f).dp)
            .homeFeedCard(alternate)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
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
            maxLines = 1,
            softWrap = false,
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
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.heightIn(min = (40f * fontScale).dp)
            )
            // 热度行恒占位，无热度也留高，整卡等高
            if (item.heat > 0) {
                Text("热度 ${item.heat}", fontSize = 12.sp, color = TextSecondary,
                    maxLines = 1, softWrap = false,
                    modifier = Modifier.heightIn(min = (16f * fontScale).dp))
            } else {
                Spacer(Modifier.height((16f * fontScale).dp))
            }
        }
        if (item.icon.isNotEmpty()) {
            FeedThumbnail(item.icon, width = 48.dp, height = 48.dp, cornerRadius = 8.dp)
        }
    }
}

/**
 * 信息流缩略图：请求时就把解码尺寸钉死为显示像素（dp × 当前密度，上限
 * 2 倍），资讯原图常为上千像素宽，不按原图尺寸解码进内存缓存、滚动时
 * 逐帧缩放大图。AsyncImage 传裸 URL 时虽也会按测量尺寸解码，但要等布局
 * 量出尺寸才发请求，新项进视口多一帧占位+状态重组；显式 size() 在组合
 * 期即可命中缓存/发请求，缓存键也稳定。磁盘缓存仍按 URL 共享原图字节。
 * 占位为固定尺寸的圆角底色（background 带 shape 直接绘制），图片未到时
 * 尺寸不变、列表不跳动；圆角用 draw 期 clipPath，不建离屏图层
 *（Modifier.clip = graphicsLayer(clip=true)，每项一个图层是滚动合成大头）。
 */
@Composable
private fun FeedThumbnail(
    url: String,
    width: Dp,
    height: Dp,
    cornerRadius: Dp = 10.dp
) {
    val context = LocalPlatformContext.current
    val density = LocalDensity.current.density.coerceAtMost(2f)
    val decodeWidthPx = (width.value * density).toInt().coerceAtLeast(1)
    val decodeHeightPx = (height.value * density).toInt().coerceAtLeast(1)
    val request = remember(url, decodeWidthPx, decodeHeightPx) {
        ImageRequest.Builder(context)
            .data(url)
            .size(decodeWidthPx, decodeHeightPx)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(width = width, height = height)
            .background(
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                RoundedCornerShape(cornerRadius)
            )
            .roundedClip(cornerRadius)
    )
}

/**
 * draw 期圆角裁剪：clipPath 不分配离屏图层，替代 Modifier.clip。
 * Path 复用同一个实例（reset 后重填）：此前每帧 draw 都新建 Path，
 * 滚动时可见项逐帧分配，是纯浪费。
 */
@Composable
private fun Modifier.roundedClip(radius: Dp): Modifier {
    val path = remember { Path() }
    return drawWithContent {
        val r = radius.toPx()
        path.reset()
        path.addRoundRect(
            RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r))
        )
        clipPath(path) { drawContent() }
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
