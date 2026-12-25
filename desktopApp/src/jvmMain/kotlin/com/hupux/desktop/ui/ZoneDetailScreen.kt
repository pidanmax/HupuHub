package com.hupux.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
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
import com.hupux.desktop.ui.theme.DividerColor
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Base64

/** 精华门槛：推荐数 ≥ 20（与安卓 ZoneDetailViewModel / Mac 版一致） */
private const val ESSENCE_MIN_RECOMMEND = 20

/**
 * 专区界面（官方 App 风格，对应 Mac ZoneDetailView）：顶行 44 高最左小返回钮，
 * 专区头部卡（图标/名称/简介/关注·帖子数/关注按钮）、
 * 最新回复 / 最新发布 / 精华标签（选中虎扑红粗体 + 红下划条，
 * 精华 = 最新回复列表筛推荐数 ≥ 20，不另发请求）、帖子卡片、滑到底分页。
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
    // 精华是最新回复数据的本地筛选（sort 仍为 REPLY），单独记一面旗
    var essence by remember(topicId) { mutableStateOf(false) }
    var essenceAutoLoads by remember(topicId) { mutableIntStateOf(0) }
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
    var generation by remember(topicId) { mutableIntStateOf(0) }
    val followedIds by followedRepo.getAllIds().collectAsState(initial = emptySet())
    val isFollowed = topicId in followedIds
    val scope = rememberCoroutineScope()
    // 按专区+标签重置滚动位置：切标签时新列表从顶部开始，
    // 若沿用旧 state，新列表会停在旧下标处而不是顶部
    val listState = remember(topicId, sort, essence) { LazyListState() }
    var lastTabClickAt by remember(topicId) { mutableLongStateOf(0L) }
    val displayName = detail?.name?.takeIf { it.isNotEmpty() } ?: zone.topicName
    val displayedPosts = if (essence) {
        posts.filter { it.recommendNum >= ESSENCE_MIN_RECOMMEND }
    } else {
        posts
    }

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

    // 刷新并回顶部（↻ 按钮、双击当前标签、下拉刷新共用）
    fun refreshAndTop() {
        essenceAutoLoads = 0
        loadFirst()
        if (displayedPosts.isNotEmpty()) {
            scope.launch { runCatching { listState.animateScrollToItem(0) } }
        }
    }

    // 标签切换：0 最新回复 / 1 最新发布 / 2 精华。
    // 最新回复 ↔ 精华共用同一份数据本地切换；涉及最新发布才换 sort 重拉
    // （LaunchedEffect(sort) 负责清空 + 加载）。双击当前标签刷新回顶部
    // （手动计时，避免 combinedClickable 延迟单击切标签）。
    fun selectTab(index: Int) {
        val current = when {
            essence -> 2
            sort == ZoneSort.POST -> 1
            else -> 0
        }
        if (index == current) {
            val now = System.currentTimeMillis()
            if (now - lastTabClickAt <= 450) {
                lastTabClickAt = 0L
                refreshAndTop()
            } else {
                lastTabClickAt = now
            }
            return
        }
        lastTabClickAt = 0L
        essenceAutoLoads = 0
        when (index) {
            1 -> {
                essence = false
                sort = ZoneSort.POST
            }
            2 -> {
                essence = true
                if (sort != ZoneSort.REPLY) sort = ZoneSort.REPLY
            }
            else -> {
                essence = false
                if (sort != ZoneSort.REPLY) sort = ZoneSort.REPLY
            }
        }
    }

    fun toggleFollow() {
        if (togglingFollow) return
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

    LaunchedEffect(topicId, sort) {
        posts = emptyList()
        loadFirst()
    }

    // 精华筛完为空时自动往后翻（最多 3 页），避免空列表无从下手
    LaunchedEffect(essence, displayedPosts.isEmpty(), cursor, loading) {
        if (essence && displayedPosts.isEmpty() && posts.isNotEmpty() &&
            cursor != null && !loading && essenceAutoLoads < 3
        ) {
            essenceAutoLoads++
            loadMore()
        }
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

        // ── 专区头部卡：浅红渐变底 + 图标/名称/简介/关注·帖子数 + 关注胶囊钮。
        // detail 未回来时用路由带的名称/图标占位，避免头部跳动、关注钮缺席。
        Row(
            Modifier.fillMaxWidth()
                .padding(horizontal = 14.dp).padding(top = 12.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        listOf(HupuRed.copy(alpha = 0.07f),
                               MaterialTheme.colorScheme.onSurface.copy(alpha = 0.03f))
                    )
                )
                .border(1.dp, HupuRed.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ZoneHeaderIcon(
                url = detail?.logo?.takeIf { it.isNotEmpty() } ?: zone.topicLogo,
                name = displayName
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    displayName, fontSize = 19.sp,
                    fontWeight = FontWeight.Bold, color = TextPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                detail?.desc?.takeIf { it.isNotEmpty() }?.let { desc ->
                    Spacer(Modifier.height(5.dp))
                    Text(
                        desc, fontSize = 12.5.sp, color = TextSecondary,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        lineHeight = 17.sp
                    )
                }
                val followedNum = detail?.followedUserNum.orEmpty()
                val threadNum = detail?.allThreadNum.orEmpty()
                if (followedNum.isNotEmpty() || threadNum.isNotEmpty()) {
                    Spacer(Modifier.height(7.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        if (followedNum.isNotEmpty()) ZoneStat(followedNum, "关注")
                        if (threadNum.isNotEmpty()) ZoneStat(threadNum, "帖子")
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            // 关注按钮：未关注虎扑红实心，已关注浅红底红字描边
            Box(
                Modifier.clip(CircleShape)
                    .background(if (isFollowed) HupuRed.copy(alpha = 0.10f) else HupuRed)
                    .then(
                        if (isFollowed) {
                            Modifier.border(1.dp, HupuRed.copy(alpha = 0.35f), CircleShape)
                        } else {
                            Modifier
                        }
                    )
                    .clickable(enabled = !togglingFollow) { toggleFollow() }
                    .padding(horizontal = 16.dp, vertical = 7.dp)
            ) {
                Text(
                    if (isFollowed) "✓ 已关注" else "＋ 关注",
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = if (isFollowed) HupuRed else Color.White,
                    maxLines = 1
                )
            }
        }

        // ── 标签行：最新回复 / 最新发布 / 精华（官方下划条样式）+ 右侧操作 ──
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            listOf("最新回复", "最新发布", "精华").forEachIndexed { index, label ->
                val selected = when (index) {
                    2 -> essence
                    1 -> !essence && sort == ZoneSort.POST
                    else -> !essence && sort == ZoneSort.REPLY
                }
                Column(
                    Modifier.clickable { selectTab(index) }
                        .padding(top = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        label, fontSize = 15.sp, maxLines = 1,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) HupuRed else TextSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier.width(22.dp).height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (selected) HupuRed else Color.Transparent)
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (onTeamClick != null) {
                TextButton(onClick = onTeamClick, modifier = Modifier.height(36.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text("球队", color = TextSecondary, fontSize = 13.sp)
                }
            }
            if (onLeagueClick != null) {
                TextButton(onClick = onLeagueClick, modifier = Modifier.height(36.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text("榜单", color = TextSecondary, fontSize = 13.sp)
                }
            }
            // 发帖：浅红底红字描边胶囊
            Box(
                Modifier.clip(CircleShape)
                    .background(HupuRed.copy(alpha = 0.08f))
                    .border(1.dp, HupuRed.copy(alpha = 0.30f), CircleShape)
                    .clickable {
                        if (cookieStorage.isLoggedIn) showNewPostDialog = true
                        else notice = "登录后可发帖"
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    "✎ 发帖", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = HupuRed, maxLines = 1
                )
            }
            if (cookieStorage.isLoggedIn) {
                TextButton(onClick = { showNewVideoDialog = true },
                    modifier = Modifier.height(36.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text("＋ 视频", color = TextSecondary, fontSize = 13.sp)
                }
            }
            TextButton(onClick = { refreshAndTop() }, modifier = Modifier.height(36.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                Text("↻", color = TextSecondary, fontSize = 16.sp)
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = DividerColor)

        notice?.let { msg ->
            Text(
                msg, fontSize = 12.sp, color = HupuRed,
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 20.dp).padding(top = 8.dp)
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
            displayedPosts.isEmpty() && essence && loadingMore ->
                LoadingStateOfficial()
            displayedPosts.isEmpty() -> Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.weight(1f)) {
                    EmptyStateOfficial(
                        title = if (essence) {
                            "暂无精华帖（推荐 ≥ $ESSENCE_MIN_RECOMMEND）"
                        } else {
                            "这个专区暂时没有帖子"
                        }
                    )
                }
                if (essence && cursor != null) {
                    OutlinedButton(onClick = { loadMore() }) {
                        Text("加载更多继续筛选", color = HupuRed, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(displayedPosts, key = { _, post -> post.tid }) { index, post ->
                    ZonePostCard(post, alternate = index % 2 == 1) {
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

/** 专区头部图标：64 圆角方图 + 红描边；无图时浅红底 + 首字。 */
@Composable
private fun ZoneHeaderIcon(url: String, name: String) {
    Box(
        Modifier.size(64.dp).clip(RoundedCornerShape(16.dp))
            .background(HupuRed.copy(alpha = 0.08f))
            .border(1.dp, HupuRed.copy(alpha = 0.15f), RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (url.isNotEmpty()) {
            AsyncImage(
                model = url, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                name.take(1), fontSize = 24.sp, fontWeight = FontWeight.Bold,
                color = HupuRed.copy(alpha = 0.65f)
            )
        }
    }
}

/** 头部统计：粗体数字 + 灰色标签（关注 / 帖子）。 */
@Composable
private fun ZoneStat(value: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            value, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            color = TextPrimary, maxLines = 1
        )
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 11.sp, color = TextSecondary, maxLines = 1)
    }
}

/**
 * 专区帖子卡（官方样式，对应 Mac ZonePostCardView）：徽标行（置顶/精华/
 * 视频/投票）+ 标题 + 作者头像字/昵称/时间 + 回复/亮了·推荐，右侧图片缩略。
 * 注：专区接口暂不返回图片与置顶标记，缩略图/置顶徽标在数据具备时
 * 自动出现；精华按推荐数 ≥ 20 判定（与安卓一致）。
 */
@Composable
private fun ZonePostCard(post: Post, alternate: Boolean, onClick: () -> Unit) {
    val isPinned = post.label.contains("置顶") || post.type.contains("置顶")
    val isEssence = post.recommendNum >= ESSENCE_MIN_RECOMMEND ||
        post.label.contains("精华")
    val extraLabel = post.label.trim().takeIf {
        it.isNotEmpty() && !it.contains("置顶") && !it.contains("精华")
    }
    Row(
        Modifier.fillMaxWidth().officialCard(alternate = alternate)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isPinned || isEssence || post.isVideo || post.isVote ||
                extraLabel != null
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isPinned) ZoneBadge("置顶", solid = true)
                    if (isEssence) ZoneBadge("精华", solid = false)
                    if (post.isVideo) ZoneChip("视频")
                    if (post.isVote) ZoneChip("投票")
                    if (extraLabel != null) {
                        Text(
                            extraLabel, fontSize = 11.sp,
                            fontWeight = FontWeight.Medium, color = HupuRed,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Text(
                post.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                lineHeight = 20.sp
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (post.username.isNotEmpty()) {
                    Box(
                        Modifier.size(20.dp).clip(CircleShape)
                            .background(HupuRed.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            post.username.take(1), fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = HupuRed.copy(alpha = 0.8f), maxLines = 1
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        post.username, fontSize = 12.sp, color = TextSecondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                if (post.time.isNotEmpty()) {
                    Text(
                        post.time, fontSize = 12.sp, color = TextSecondary,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text(
                    "💬 ${post.replies}", fontSize = 12.sp,
                    color = TextSecondary, maxLines = 1
                )
                when {
                    post.lights > 0 -> {
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "🔥 亮了 ${post.lights}", fontSize = 12.sp,
                            color = TextSecondary, maxLines = 1
                        )
                    }
                    post.recommendNum > 0 -> {
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "🔥 推荐 ${post.recommendNum}", fontSize = 12.sp,
                            color = TextSecondary, maxLines = 1
                        )
                    }
                }
            }
        }
        val firstImage = post.images.firstOrNull()
        if (!firstImage.isNullOrEmpty()) {
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.width(112.dp).height(74.dp).clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            ) {
                AsyncImage(
                    model = firstImage, contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                )
                if (post.isVideo) {
                    Box(
                        Modifier.align(Alignment.Center).size(30.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("▶", fontSize = 13.sp, color = Color.White)
                    }
                }
                if (post.images.size > 1) {
                    Text(
                        "${post.images.size}图", fontSize = 10.sp,
                        fontWeight = FontWeight.Medium, color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.align(Alignment.BottomEnd)
                            .padding(5.dp).clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

/** 置顶（红实心）/ 精华（浅红底红字描边）胶囊徽标。 */
@Composable
private fun ZoneBadge(text: String, solid: Boolean) {
    Text(
        text, fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
        color = if (solid) Color.White else HupuRed, maxLines = 1,
        modifier = Modifier.clip(CircleShape)
            .background(if (solid) HupuRed else HupuRed.copy(alpha = 0.08f))
            .then(
                if (solid) Modifier
                else Modifier.border(1.dp, HupuRed.copy(alpha = 0.35f), CircleShape)
            )
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

/** 视频 / 投票灰色小标签。 */
@Composable
private fun ZoneChip(text: String) {
    Text(
        text, fontSize = 10.5.sp, fontWeight = FontWeight.Medium,
        color = TextSecondary, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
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
