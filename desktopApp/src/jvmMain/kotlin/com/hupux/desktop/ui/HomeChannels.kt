package com.hupux.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.hupux.data.model.MatchDay
import com.hupux.data.model.Post
import com.hupux.data.repository.ZoneRepository
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import kotlin.math.roundToInt
import java.util.Properties
import java.util.concurrent.TimeUnit

/**
 * 首页频道（对齐 Mac 版 HomeChannelService.swift）：
 * 默认展示 13 个频道、默认落点 NBA；英超/欧冠为可选扩展频道，
 * 可在频道管理弹窗中开启。Mac 版已隐藏的 AI工坊不在此列。
 */
enum class HomeChannel(
    val id: String,
    val title: String,
    /** basketballapi/news/v2/newsList 的 tagCode；null 表示走专用接口 */
    val newsTagCode: String?,
    /** 顶部赛程条对应的 MatchTag.businessId；null 表示无赛程条 */
    val scheduleBusinessId: String?,
    val scheduleLabel: String?,
    val glyph: String,
    /** 资讯接口不可用时，按名称在专区列表里匹配兜底专区的关键词 */
    val zoneKeywords: List<String>
) {
    HOT("hot", "热榜", null, null, null, "♨", emptyList()),
    RECOMMEND("recommend", "推荐", null, null, null, "✦", emptyList()),
    NBA("nba", "NBA", "nba", "nba", "NBA", "●", listOf("NBA")),
    FIFA("fifa", "国际足球", "fifa", "epl", "英超", "◎", listOf("国际足球", "足球")),
    LOL("lol", "英雄联盟", "lol", "lol", "英雄联盟", "◆", listOf("英雄联盟", "LOL")),
    CBA("cba", "CBA", "cba", "cba", "CBA", "◐", listOf("CBA")),
    CSL("csl", "中国足球", "csl", null, null, "▲", listOf("中国足球", "中超")),
    GAMBIA("gambia", "步行街", null, null, null, "❝", listOf("步行街")),
    KOG("kog", "王者荣耀", "kog", "kog", "王者荣耀", "♛", listOf("王者荣耀")),
    VAL("val", "无畏契约", "val", "val", "无畏契约", "⌖", listOf("无畏契约")),
    PUBG("pubg", "绝地求生", "pubg", "pubg", "绝地求生", "◎", listOf("绝地求生")),
    DIGITAL("digital", "数码", "digital", null, null, "▣", listOf("数码")),
    GAMES("games", "游戏", "games", null, null, "✚", listOf("游戏")),
    EPL("epl", "英超", "epl", "epl", "英超", "◎", listOf("英超")),
    CHLG("chlg", "欧冠", "chlg", "chlg", "欧冠", "★", listOf("欧冠"));

    /** 不可关闭的核心频道（保证默认 NBA / 推荐 / 热榜始终可用） */
    val isCore: Boolean get() = this == NBA || this == RECOMMEND || this == HOT

    companion object {
        val defaultEnabled: List<HomeChannel> = listOf(
            HOT, RECOMMEND, NBA, FIFA, LOL, CBA, CSL, GAMBIA,
            KOG, VAL, PUBG, DIGITAL, GAMES
        )

        fun fromId(id: String): HomeChannel? = entries.firstOrNull { it.id == id }
    }
}

// ── 资讯模型（对齐 Mac 版 HomeNewsItem / HomeNewsBadge）──────────────────

data class HomeNewsBadge(val name: String, val colorHex: String)

data class HomeNewsItem(
    val nid: String,
    val tid: String,
    val title: String,
    val img: String,
    val replies: Int,
    val lights: Int,
    val isPinned: Boolean,
    val badges: List<HomeNewsBadge>,
    val isVideo: Boolean,
    val publishTime: String,
    val addTime: Long
) {
    val key: String get() = tid.ifEmpty { nid }
}

data class HomeNewsPage(val items: List<HomeNewsItem>, val rawCount: Int, val hasMore: Boolean)
data class HomeWalkingPage(val posts: List<Post>, val nextCursor: String?, val hasMore: Boolean)

/**
 * 首页常驻缓存（对齐 Mac 版 HomeStore/HomeChannelStore 单例）：
 * 切到其他板块再切回首页不重建数据、不重新拉取；点刷新才重拉。
 */
object HomeContentCache {
    var channel: HomeChannel = HomeChannel.NBA
    var recommendPosts: List<Post> = emptyList()
    var recommendHasMore: Boolean = false
    var hotItems: List<com.hupux.data.model.HotItem> = emptyList()
    val newsItems = mutableMapOf<HomeChannel, List<HomeNewsItem>>()
    val newsPreCount = mutableMapOf<HomeChannel, Int>()
    val newsHasMore = mutableMapOf<HomeChannel, Boolean>()
    /** 资讯接口失败后改走专区兜底的频道：记录专区 cursor，续拉同一来源 */
    val newsZoneCursor = mutableMapOf<HomeChannel, String?>()
    var walkingPosts: List<Post> = emptyList()
    var walkingCursor: String? = null
    var walkingHasMore: Boolean = false
    var walkingZoneCursor: String? = null
    var walkingFromZone: Boolean = false
    val scheduleDays = mutableMapOf<String, List<MatchDay>>()
    /** 已改走专区兜底的资讯频道 */
    val newsFromZone = mutableSetOf<HomeChannel>()
    /** 点刷新后待重拉的频道 id（只刷新当前频道，切回不重复拉） */
    val pendingRefresh = mutableSetOf<String>()
}

// ── 频道顺序/显隐偏好：本地持久化 ~/.hupux/home-channels.properties ─────

object HomeChannelPreferences {
    private val file: File
        get() = File(System.getProperty("user.home"), ".hupux/home-channels.properties")

    fun loadOrder(): List<HomeChannel> {
        val saved = readProps().getProperty("order").orEmpty()
            .split(",").mapNotNull { HomeChannel.fromId(it.trim()) }.distinct()
        return saved + HomeChannel.entries.filter { it !in saved }
    }

    fun loadEnabled(): Set<HomeChannel> {
        val raw = readProps().getProperty("enabled") ?: return HomeChannel.defaultEnabled.toSet()
        val set = raw.split(",").mapNotNull { HomeChannel.fromId(it.trim()) }.toMutableSet()
        set.add(HomeChannel.NBA)
        set.add(HomeChannel.RECOMMEND)
        set.add(HomeChannel.HOT)
        return set
    }

    fun save(order: List<HomeChannel>, enabled: Set<HomeChannel>) {
        runCatching {
            file.parentFile?.mkdirs()
            val props = readProps()
            props.setProperty("order", order.joinToString(",") { it.id })
            props.setProperty("enabled", enabled.joinToString(",") { it.id })
            file.outputStream().use { props.store(it, "HupuX home channels") }
        }
    }

    fun reset() {
        runCatching {
            val props = readProps()
            props.remove("order")
            props.remove("enabled")
            file.parentFile?.mkdirs()
            file.outputStream().use { props.store(it, "HupuX home channels") }
        }
    }

    /** 移动端推荐流的设备级 clientId（持久化，维持推荐去重游标） */
    fun mobileClientId(): String {
        val props = readProps()
        props.getProperty("mobileClientId")?.takeIf { it.isNotBlank() }?.let { return it }
        val id = (System.currentTimeMillis() % 1_000_000_000_000L).toString()
        runCatching {
            file.parentFile?.mkdirs()
            props.setProperty("mobileClientId", id)
            file.outputStream().use { props.store(it, "HupuX home channels") }
        }
        return id
    }

    private fun readProps(): Properties {
        val props = Properties()
        runCatching {
            if (file.exists()) file.inputStream().use { props.load(it) }
        }
        return props
    }
}

// ── 官方分频道资讯 / 步行街抓取（Kotlin 侧复刻 Mac 版 HomeFeedService）──
// shared 层没有 newsList / walkingStreet 接口（已 grep 确认），
// 这里用 desktop 已有的 OkHttp+Gson 直连与 Swift 版相同的官方接口、
// 相同的过滤规则（剔除小游戏/活动/广告等非帖子条目）。
// 失败或为空时由调用方改走 shared 专区帖子兜底（见 fetchZoneFallback*）。
// 注：Swift 版会带登录 Cookie；HomeScreen 签名里没有 cookie 入参，此处匿名拉取。

object HomeFeedService {
    private const val MOBILE_APP_UA =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 " +
            "(KHTML, like Gecko) Mobile/15E148 kanqiu/8.2.99"
    private const val MOBILE_WEB_UA =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 " +
            "(KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(18, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .build()
    }

    /** 阻塞调用，须在 IO 线程执行。 */
    fun fetchNewsChannel(tagCode: String, preCount: Int = 0, pageSize: Int = 20): HomeNewsPage {
        val encoded = URLEncoder.encode(tagCode, "UTF-8")
        val url = "https://games.mobileapi.hupu.com/1/8.2.99/basketballapi/news/v2/newsList" +
            "?tagCode=$encoded&preCount=$preCount&pageSize=$pageSize"
        val root = getJson(url, MOBILE_APP_UA) ?: return HomeNewsPage(emptyList(), 0, false)
        val arr = root.objOrNull("result")?.arrOrNull("data")
            ?: return HomeNewsPage(emptyList(), 0, false)
        val items = mutableListOf<HomeNewsItem>()
        val seen = mutableSetOf<String>()
        for (el in arr) {
            val obj = el as? JsonObject ?: continue
            val item = parseNewsItem(obj) ?: continue
            if (seen.add(item.tid)) items.add(item)
        }
        return HomeNewsPage(items, arr.size, arr.size >= maxOf(6, pageSize / 2))
    }

    private fun parseNewsItem(obj: JsonObject): HomeNewsItem? {
        val linkType = obj.strOrNull("linkType")?.uppercase().orEmpty()
        val link = obj.strOrNull("link")?.trim().orEmpty()
        if (linkType == "CUSTOM" || linkType == "GAME" || linkType == "AD") return null
        if (link.contains("activity-static.hupu.com") || link.contains("minigame")) return null

        val tid = obj.strOrNull("tid") ?: extractTid(link) ?: return null
        if (tid.isEmpty() || !tid.all { it.isDigit() }) return null
        val title = obj.strOrNull("title")?.trim().orEmpty()
        if (title.isEmpty()) return null

        var isPinned = obj.boolOrNull("top") ?: (obj.strOrNull("is_top") == "1")
        val badges = mutableListOf<HomeNewsBadge>()
        obj.arrOrNull("badge")?.forEach { el ->
            val b = el as? JsonObject ?: return@forEach
            val name = b.strOrNull("name")?.trim().orEmpty()
            if (name.isEmpty()) return@forEach
            if (name == "置顶" || name == "顶") {
                isPinned = true
                return@forEach
            }
            if (name == "广告" || name == "推广") return null
            val hex = b.strOrNull("v2DayColor") ?: b.strOrNull("color") ?: "2A9DF4"
            badges.add(HomeNewsBadge(name, hex))
        }

        val rawType = obj.strOrNull("type")?.uppercase().orEmpty()
        return HomeNewsItem(
            nid = obj.strOrNull("nid") ?: tid,
            tid = tid,
            title = title,
            img = normalizeUrl(obj.strOrNull("img").orEmpty()),
            replies = obj.intOrNull("replies") ?: 0,
            lights = obj.intOrNull("lights") ?: 0,
            isPinned = isPinned,
            badges = badges,
            isVideo = rawType == "VIDEO" || obj.intOrNull("img_show_play") == 1,
            publishTime = obj.strOrNull("publishTime").orEmpty(),
            addTime = obj.longOrNull("addTime") ?: 0L
        )
    }

    /** 步行街官方移动端流。阻塞调用，须在 IO 线程执行。 */
    fun fetchWalkingStreet(cursor: String?): HomeWalkingPage {
        var url = "https://m.hupu.com/api/v2/bbs/walkingStreet/threads"
        if (!cursor.isNullOrEmpty()) {
            url += "?cursor=" + URLEncoder.encode(cursor, "UTF-8")
        }
        val root = getJson(url, MOBILE_WEB_UA) ?: return HomeWalkingPage(emptyList(), null, false)
        val data = root.objOrNull("data") ?: return HomeWalkingPage(emptyList(), null, false)
        val list = data.arrOrNull("threadList") ?: return HomeWalkingPage(emptyList(), null, false)

        val posts = mutableListOf<Post>()
        val seen = mutableSetOf<String>()
        var lastCursor: String? = null
        for (el in list) {
            val item = el as? JsonObject ?: continue
            val tid = item.strOrNull("tid")?.takeIf { it.isNotEmpty() } ?: continue
            if (!seen.add(tid)) continue
            val title = item.strOrNull("title")?.trim().orEmpty()
            if (title.isEmpty()) continue
            val pics = mutableListOf<String>()
            item.arrOrNull("picList")?.forEach { p ->
                val u = normalizeUrl((p as? JsonObject)?.strOrNull("url").orEmpty())
                if (u.isNotEmpty()) pics.add(u)
            }
            val rec = item.intOrNull("recommendCount") ?: 0
            posts.add(
                Post(
                    tid = tid,
                    title = title,
                    url = "https://m.hupu.com/bbs/$tid.html",
                    label = item.strOrNull("topicName") ?: "步行街",
                    lights = rec,
                    replies = item.intOrNull("replies") ?: 0,
                    images = pics,
                    username = item.strOrNull("userName").orEmpty(),
                    recommendNum = rec,
                    time = item.strOrNull("time").orEmpty(),
                    isVideo = item.boolOrNull("videoThread") ?: false,
                    topicId = item.intOrNull("topicId") ?: 1
                )
            )
            (item.strOrNull("lastPostTime") ?: item.strOrNull("createTime"))
                ?.let { lastCursor = it }
        }
        val nextPage = data.boolOrNull("nextPage") ?: false
        val stampCursor = data.strOrNull("stamp")?.takeIf { it != "0" }
        val nextCursor = stampCursor ?: lastCursor
            ?: if (posts.isEmpty()) null
            else (System.currentTimeMillis() / 1000 - posts.size * 120L).toString()
        return HomeWalkingPage(posts, nextCursor, nextPage && posts.isNotEmpty())
    }

    private fun getJson(url: String, ua: String): JsonObject? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return null
            return runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
        }
    }

    private fun extractTid(link: String): String? =
        Regex("""(?:topic|bbs)/(\d+)""").find(link)?.groupValues?.getOrNull(1)

    private fun normalizeUrl(raw: String): String {
        val s = raw.trim()
        return when {
            s.startsWith("https://") -> s
            s.startsWith("http://") -> "https://" + s.drop(7)
            s.startsWith("//") -> "https:$s"
            else -> ""
        }
    }
}

// ── 专区兜底（shared 已有接口：getZoneList 按名匹配专区 + getZonePosts）─

private val zoneIdCache = mutableMapOf<HomeChannel, Int>()

suspend fun resolveFallbackZoneId(zoneRepo: ZoneRepository, channel: HomeChannel): Int? {
    zoneIdCache[channel]?.let { return it }
    if (channel.zoneKeywords.isEmpty()) return null
    val zones = runCatching { zoneRepo.getZoneList() }.getOrNull()
        ?.flatMap { it.zones } ?: return null
    for (keyword in channel.zoneKeywords) {
        val hit = zones.firstOrNull { it.topicName == keyword }
            ?: zones.firstOrNull { it.topicName.contains(keyword) }
        if (hit != null && hit.topicId > 0) {
            zoneIdCache[channel] = hit.topicId
            return hit.topicId
        }
    }
    return null
}

/** 资讯频道兜底：专区帖子映射成资讯卡片。返回 (条目, 下一页 cursor)。 */
suspend fun fetchZoneFallbackNews(
    zoneRepo: ZoneRepository,
    channel: HomeChannel,
    cursor: String?
): Pair<List<HomeNewsItem>, String?> {
    val topicId = resolveFallbackZoneId(zoneRepo, channel) ?: return emptyList<HomeNewsItem>() to null
    val page = zoneRepo.getZonePosts(topicId, cursor)
    val items = page.posts.map { post ->
        HomeNewsItem(
            nid = post.tid,
            tid = post.tid,
            title = post.title,
            img = post.images.firstOrNull().orEmpty(),
            replies = post.replies,
            lights = maxOf(post.lights, post.recommendNum),
            isPinned = false,
            badges = emptyList(),
            isVideo = post.isVideo,
            publishTime = post.time,
            addTime = 0L
        )
    }
    return items to page.nextCursor
}

/** 步行街兜底：步行街专区帖子。返回 (帖子, 下一页 cursor)。 */
suspend fun fetchZoneFallbackPosts(
    zoneRepo: ZoneRepository,
    channel: HomeChannel,
    cursor: String?
): Pair<List<Post>, String?> {
    val topicId = resolveFallbackZoneId(zoneRepo, channel) ?: return emptyList<Post>() to null
    val page = zoneRepo.getZonePosts(topicId, cursor)
    return page.posts.map { it.copy(label = it.label.ifEmpty { channel.title }) } to page.nextCursor
}

// ── Gson 小工具（文件私有，避免与同包其他文件重名）────────────────────

private fun JsonObject.objOrNull(key: String): JsonObject? =
    get(key)?.takeIf { it.isJsonObject }?.asJsonObject

private fun JsonObject.arrOrNull(key: String): List<JsonElement>? =
    get(key)?.takeIf { it.isJsonArray }?.asJsonArray?.toList()

private fun JsonObject.strOrNull(key: String): String? {
    val el = get(key) ?: return null
    if (el.isJsonNull) return null
    return runCatching {
        if (el.isJsonPrimitive && el.asJsonPrimitive.isNumber) {
            val n = el.asJsonPrimitive.asNumber
            val d = n.toDouble()
            if (d == d.toLong().toDouble()) d.toLong().toString() else n.toString()
        } else {
            el.asString
        }
    }.getOrNull()
}

private fun JsonObject.intOrNull(key: String): Int? =
    strOrNull(key)?.toDoubleOrNull()?.toInt()

private fun JsonObject.longOrNull(key: String): Long? =
    strOrNull(key)?.toDoubleOrNull()?.toLong()

private fun JsonObject.boolOrNull(key: String): Boolean? {
    val el = get(key) ?: return null
    if (el.isJsonNull) return null
    return runCatching {
        if (el.isJsonPrimitive && el.asJsonPrimitive.isBoolean) el.asBoolean
        else el.asString == "1" || el.asString.equals("true", ignoreCase = true)
    }.getOrNull()
}

// ── 左键拖动横滑（对齐 Mac 版 DraggableHBar：拖动防误点、无滚动条）──────

/**
 * 给横向 LazyRow 加鼠标左键拖动滑动。拖动超过阈值后 [setSuppressTap] 置 true，
 * 松手后 300ms 内仍为 true，内部卡片/胶囊点击应先检查它再执行，防拖动误点。
 */
fun Modifier.horizontalDragScroll(
    state: LazyListState,
    setSuppressTap: (Boolean) -> Unit
): Modifier = this
    .pointerHoverIcon(PointerIcon.Hand)
    .pointerInput(state) {
        detectHorizontalDragGestures(
            onDragStart = { setSuppressTap(true) },
            onDragEnd = { setSuppressTap(false) },
            onDragCancel = { setSuppressTap(false) }
        ) { change, dragAmount ->
            change.consume()
            state.dispatchRawDelta(-dragAmount)
        }
    }

/** 拖动防误点状态：拖动中及松手后 300ms 内为 true。 */
@Composable
fun rememberSuppressTap(): Pair<State<Boolean>, (Boolean) -> Unit> {
    val suppress = remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val setter: (Boolean) -> Unit = remember {
        { value: Boolean ->
            if (value) {
                suppress.value = true
            } else {
                scope.launch {
                    delay(300)
                    suppress.value = false
                }
            }
        }
    }
    return suppress to setter
}

// ── 下拉刷新（桌面端鼠标拖拽，官方风格指示器）──────────────────────────

/**
 * 列表顶部下拉刷新：Compose Desktop 鼠标拖拽不滚动 LazyColumn/LazyGrid，
 * 故不用 material3 pullRefresh（依赖触摸 nested scroll，滚轮/鼠标都不可靠），
 * 改为在容器上 detectVerticalDragGestures：仅当 [atTop] 且未在刷新时接管
 * 向下拖拽，内容随拖拽下移（带阻尼），松手超过阈值触发 [onRefresh] 并停在
 * 露出指示器的高度，[refreshing] 变 false 后回弹。指示器为官方风格白圆 +
 * 红箭头（拉满翻转）/ 红转圈。点击不受影响：拖拽需过 touch slop 才接管，
 * 接管后 consume 移动事件，卡片点击随之取消，不会误点。
 * offset 只在 layout/draw 阶段读取（Modifier.offset lambda / graphicsLayer），
 * 拖拽逐帧不重组内容列表。
 */
@Composable
fun PullRefreshContainer(
    refreshing: Boolean,
    atTop: () -> Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val thresholdPx = with(density) { 64.dp.toPx() }
    val maxPx = with(density) { 110.dp.toPx() }
    val holdPx = with(density) { 52.dp.toPx() }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val latestAtTop by rememberUpdatedState(atTop)
    val latestOnRefresh by rememberUpdatedState(onRefresh)
    val latestRefreshing by rememberUpdatedState(refreshing)
    // 拖拽累积量同步维护（snapTo 需协程，逐事件读 offset.value 会读到旧值）
    val drag = remember {
        object {
            var active = false
            var accumulated = 0f
        }
    }

    LaunchedEffect(refreshing) {
        offset.animateTo(if (refreshing) holdPx else 0f, tween(220))
    }

    Box(
        modifier
            .clipToBounds()
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = {
                        drag.active = latestAtTop() && !latestRefreshing
                        drag.accumulated = offset.value
                        if (drag.active) scope.launch { offset.stop() }
                    },
                    onDragEnd = {
                        if (drag.active) {
                            if (drag.accumulated >= thresholdPx) {
                                latestOnRefresh()
                                scope.launch {
                                    offset.animateTo(holdPx, tween(180))
                                    // 父级未真正进入刷新（如被 loading 守卫挡下）时自行回弹；
                                    // 已进入刷新则由 LaunchedEffect(refreshing) 接管回弹
                                    if (!latestRefreshing) {
                                        offset.animateTo(0f, tween(220))
                                    }
                                }
                            } else {
                                scope.launch { offset.animateTo(0f, tween(220)) }
                            }
                        }
                        drag.active = false
                    },
                    onDragCancel = {
                        if (drag.active && !latestRefreshing) {
                            scope.launch { offset.animateTo(0f, tween(220)) }
                        }
                        drag.active = false
                    }
                ) { change, dragAmount ->
                    if (drag.active) {
                        if (drag.accumulated <= 0f && dragAmount < 0f) {
                            // 顶部向上拖是想往下翻列表：放行不 consume，
                            // 交给列表自身的滚动手势（若平台支持鼠标拖拽滚动）
                            drag.active = false
                        } else {
                            change.consume()
                            drag.accumulated = (drag.accumulated + dragAmount * 0.55f)
                                .coerceIn(0f, maxPx)
                            val target = drag.accumulated
                            scope.launch { offset.snapTo(target) }
                        }
                    }
                }
            }
    ) {
        Box(
            Modifier.fillMaxSize()
                .offset { IntOffset(0, offset.value.roundToInt()) }
        ) {
            content()
        }
        // 官方风格指示器：白圆底 + 红箭头/红转圈，随下拉从顶部滑入
        Box(
            Modifier.align(Alignment.TopCenter)
                .offset { IntOffset(0, (offset.value - 46.dp.toPx()).roundToInt()) }
                .size(36.dp)
                .graphicsLayer {
                    alpha = (offset.value / thresholdPx).coerceIn(0f, 1f)
                }
                .background(Color.White, CircleShape)
                .border(1.dp, Color.Black.copy(alpha = 0.08f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (refreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = HupuRed,
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    "↓",
                    color = HupuRed,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.graphicsLayer {
                        rotationZ = (offset.value / thresholdPx).coerceIn(0f, 1f) * 180f
                    }
                )
            }
        }
    }
}

// ── 频道胶囊栏 ──────────────────────────────────────────────────────────

@Composable
fun HomeChannelBar(
    visibleChannels: List<HomeChannel>,
    selected: HomeChannel,
    onSelect: (HomeChannel) -> Unit,
    modifier: Modifier = Modifier,
    /** 双击当前已选频道时回调（官方行为：刷新并回顶部） */
    onReselect: (HomeChannel) -> Unit = {}
) {
    val listState = rememberLazyListState()
    val (suppressTap, setSuppressTap) = rememberSuppressTap()
    // 双击判定手动计时：combinedClickable 会为等双击而延迟单击，切频道会变钝；
    // 单击已选频道本来无动作，450ms 内第二次单击即视为双击
    var lastSelectedClickAt by remember { mutableLongStateOf(0L) }
    var lastSelectedClickChannel by remember { mutableStateOf<HomeChannel?>(null) }

    // 选中频道不在可视区时滚到它（首次布局不滚，避免隐藏热榜/推荐）
    LaunchedEffect(selected, visibleChannels) {
        val idx = visibleChannels.indexOf(selected)
        val visible = listState.layoutInfo.visibleItemsInfo.map { it.index }
        if (idx >= 0 && visible.isNotEmpty() && idx !in visible) {
            runCatching { listState.animateScrollToItem(idx) }
        }
    }

    LazyRow(
        state = listState,
        userScrollEnabled = false,
        modifier = modifier
            .fillMaxHeight()
            .horizontalDragScroll(listState, setSuppressTap),
        contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(visibleChannels, key = { it.id }, contentType = { "channel" }) { channel ->
            val isSelected = channel == selected
            // 不做颜色动画：切频道时 13 个胶囊 × 2 个 animateColorAsState 会在
            // 列表切换的同一时段逐帧重组，与新列表首帧绘制抢主线程
            val bg = if (isSelected) HupuRed
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
            val fg = if (isSelected) Color.White else TextPrimary
            Surface(
                onClick = {
                    if (!suppressTap.value) {
                        if (channel == selected) {
                            val now = System.currentTimeMillis()
                            if (lastSelectedClickChannel == channel &&
                                now - lastSelectedClickAt <= 450
                            ) {
                                lastSelectedClickAt = 0L
                                lastSelectedClickChannel = null
                                onReselect(channel)
                            } else {
                                lastSelectedClickAt = now
                                lastSelectedClickChannel = channel
                            }
                        } else {
                            lastSelectedClickChannel = null
                            onSelect(channel)
                        }
                    }
                },
                shape = CircleShape,
                color = bg,
                modifier = Modifier.height(30.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Text(
                        channel.title,
                        color = fg,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 14.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

// ── 频道管理弹窗（显隐 / 排序 / 恢复默认）──────────────────────────────

@Composable
fun HomeChannelManageDialog(
    ordered: List<HomeChannel>,
    enabled: Set<HomeChannel>,
    onMove: (HomeChannel, Int) -> Unit,
    onToggle: (HomeChannel, Boolean) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.width(460.dp).heightIn(max = 560.dp)
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("频道管理", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = TextPrimary)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onReset) { Text("恢复默认") }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = HupuRed)
                    ) { Text("完成") }
                }
                HorizontalDivider(thickness = 0.5.dp)
                LazyColumn(Modifier.fillMaxWidth()) {
                    itemsIndexed(
                        ordered,
                        key = { _, channel -> channel.id },
                        contentType = { _, _ -> "channelManage" }
                    ) { index, channel ->
                        Row(
                            Modifier.fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(channel.glyph, fontSize = 14.sp, color = TextSecondary,
                                modifier = Modifier.width(22.dp))
                            Text(channel.title, fontSize = 14.sp, color = TextPrimary)
                            if (channel.isCore) {
                                Spacer(Modifier.width(8.dp))
                                Text("核心", fontSize = 11.sp, color = TextSecondary)
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(
                                onClick = { onMove(channel, -1) },
                                enabled = index > 0,
                                modifier = Modifier.size(32.dp)
                            ) { Text("↑", fontSize = 15.sp) }
                            IconButton(
                                onClick = { onMove(channel, 1) },
                                enabled = index < ordered.lastIndex,
                                modifier = Modifier.size(32.dp)
                            ) { Text("↓", fontSize = 15.sp) }
                            Switch(
                                checked = channel in enabled,
                                onCheckedChange = { onToggle(channel, it) },
                                enabled = !channel.isCore,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = HupuRed
                                )
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

// ── 通用小组件：状态徽标 / 区块标题 / 加载错误空状态 / 骨架 ────────────

@Composable
fun HomeStatusBadge(text: String, color: Color) {
    Text(
        text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            // background 带 shape 直接画圆角，不用 clip 建离屏图层（赛程条每卡都有徽标）
            .background(color.copy(alpha = 0.12f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/** 区块标题：左侧红竖条 + 粗体标题（官方 App 风格，对齐 Mac 版） */
@Composable
fun HomeSectionHeader(title: String, subtitle: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(4.dp).height(16.dp)
                .background(HupuRed, RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(8.dp))
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary,
            maxLines = 1, softWrap = false)
        if (subtitle.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(subtitle, fontSize = 11.sp, color = TextSecondary,
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.weight(1f))
    }
}

/** 加载中 / 出错重试 / 空状态，绝不纯空白（对齐 Mac 版 LoadingErrorView） */
@Composable
fun HomeLoadingErrorView(
    error: String? = null,
    emptyText: String? = null,
    onRetry: (() -> Unit)? = null
) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        when {
            error != null -> {
                Text("⚠", fontSize = 26.sp, color = TextSecondary)
                Spacer(Modifier.height(12.dp))
                Text(error, fontSize = 13.sp, color = TextSecondary)
                if (onRetry != null) {
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(containerColor = HupuRed)
                    ) { Text("重试") }
                }
            }
            emptyText != null -> Text(emptyText, fontSize = 13.sp, color = TextSecondary)
            else -> {
                CircularProgressIndicator(color = HupuRed)
                Spacer(Modifier.height(12.dp))
                Text("加载中…", fontSize = 12.sp, color = TextSecondary)
                Spacer(Modifier.height(16.dp))
                HomeSkeletonRows(Modifier.widthIn(max = 560.dp).fillMaxWidth())
            }
        }
    }
}

/** 加载骨架：三行静态灰条占位，无闪烁动画（对齐 Mac 版 SkeletonRows） */
@Composable
fun HomeSkeletonRows(modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(3) {
            Row(
                Modifier.fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier.fillMaxWidth().height(14.dp)
                            .background(
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
                                RoundedCornerShape(5.dp)
                            )
                    )
                    Box(
                        Modifier.width(180.dp).height(11.dp)
                            .background(
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.11f),
                                RoundedCornerShape(5.dp)
                            )
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.size(width = 112.dp, height = 62.dp)
                        .background(
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.13f),
                            RoundedCornerShape(10.dp)
                        )
                )
            }
        }
    }
}

private val HomeFeedCardShape = RoundedCornerShape(12.dp)

/**
 * 资讯/帖子卡片外观：浅底 + 细描边 + 圆角，alternate 时底色略深。
 * 不用 Modifier.clip：clip = graphicsLayer(clip=true)，信息流每张卡一个
 * 整卡宽的离屏图层，滚动时逐项分配/合成，是 Windows 滑动卡顿的主因之一。
 * background(color, shape) 直接画圆角矩形、无图层（与 DesignSystem
 * .feedCardStyle 一致）；代价仅点击水波纹四角不裁圆角，桌面端几乎不可见。
 * 全程无 shadowElevation，阴影不是这里的开销。
 */
@Composable
fun Modifier.homeFeedCard(alternate: Boolean): Modifier {
    val base = MaterialTheme.colorScheme.onSurface
    val bg = base.copy(alpha = if (alternate) 0.10f else 0.045f)
    return this
        .background(bg, HomeFeedCardShape)
        .border(1.dp, base.copy(alpha = 0.20f), HomeFeedCardShape)
}
