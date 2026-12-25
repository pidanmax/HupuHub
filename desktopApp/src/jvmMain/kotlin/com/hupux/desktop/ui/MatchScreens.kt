package com.hupux.desktop.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUpOrCanceled
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.hupux.data.model.BasketballPlayerBoxScore
import com.hupux.data.model.FootballTeamLineup
import com.hupux.data.model.MatchBattleReport
import com.hupux.data.model.MatchDetailData
import com.hupux.data.model.MatchItem
import com.hupux.data.model.MatchQuarterScore
import com.hupux.data.model.MatchSchedule
import com.hupux.data.model.MatchTeamStat
import com.hupux.data.model.ScoreComment
import com.hupux.data.model.ScoredItem
import com.hupux.data.scraper.HupuMatchScraper
import com.hupux.data.scraper.MatchTag
import com.hupux.desktop.ui.theme.AppBg
import com.hupux.desktop.ui.theme.CardBg
import com.hupux.desktop.ui.theme.DividerColor
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import com.hupux.desktop.ui.theme.TextTertiary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// ─────────────────────────────────────────────────────────────────────────────
// 评分 / 比赛详情（复刻 Mac 版 ScoreView.swift + MatchDetailView.swift）
//
// 数据全部走 shared 的 HupuMatchScraper：
//   fetchSchedule(tag) / fetchMatchDetail(match)（电竞多局评分聚合已在
//   shared 的 fetchScoreBoardByMatchNode 内完成，stats 带「第N局」前缀）/
//   fetchItemDetail / saveScore / deleteScore / publishComment /
//   lightComment / fetchHottestComments / fetchComments。
// 只有「讨论」标签例外：shared 的 searchPosts 在 HupuScraper 上，本页签名
// 只有 matchScraper，故在 Kotlin 侧用 HttpURLConnection 直连同样的虎扑
// 移动搜索接口 m.hupu.com/api/v2/search2（shared HupuScraper.mobileSearch
// 同款），解析字段与 shared SearchParser.posts 一致。
//
// 本文件同时放三页共用的内部组件（顶栏 44 / 徽标 / 表格卡 / HTTP / JSON），
// 供 PlayerScreens.kt、TeamLeagueScreens.kt 复用，均以 Mx 前缀避免撞名。
// ─────────────────────────────────────────────────────────────────────────────

internal val MxOrange = Color(0xFFFF9500)

/** 评分榜「其他」分组的哨兵 id（裁判/教练/无 teamId 条目）。 */
private const val OTHER_TEAM_ID = "__other__"
internal val MxBlue = Color(0xFF2196F3)
internal val MxScoreBlue = Color(0.13f, 0.55f, 0.95f)

/** Mac 版 DetailTopBar：固定 44 高，返回钮在左同位置 + 标题 + 右侧操作 + 分隔线。 */
@Composable
internal fun MxTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Column(Modifier.fillMaxWidth().background(CardBg)) {
        Row(
            Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) MxBackButton(onBack)
            if (title.isNotEmpty()) {
                Text(
                    title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = if (onBack != null) 2.dp else 4.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            trailing()
        }
        HorizontalDivider(thickness = 0.5.dp, color = DividerColor)
    }
}

/** Mac 版 SmallBackButton：chevron +「返回」，虎扑红。 */
@Composable
internal fun MxBackButton(onBack: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).clickable { onBack() }
            .height(28.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("‹", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = HupuRed)
        Spacer(Modifier.width(2.dp))
        Text("返回", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = HupuRed)
    }
}

@Composable
internal fun MxRefreshButton(onClick: () -> Unit) {
    Box(
        Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text("↻", fontSize = 16.sp, color = TextSecondary)
    }
}

/** Mac 版 LoadingErrorView：加载中（转圈 + 骨架行）/ 出错重试，绝不纯空白。 */
@Composable
internal fun MxLoadingError(error: String? = null, onRetry: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (error != null) {
            Text("⚠", fontSize = 26.sp, color = TextSecondary)
            Spacer(Modifier.height(12.dp))
            Text(error, fontSize = 13.sp, color = TextSecondary, textAlign = TextAlign.Center)
            if (onRetry != null) {
                Spacer(Modifier.height(12.dp))
                Button(onClick = onRetry) { Text("重试") }
            }
        } else {
            CircularProgressIndicator(color = HupuRed)
            Spacer(Modifier.height(10.dp))
            Text("加载中…", fontSize = 12.sp, color = TextSecondary)
            Spacer(Modifier.height(18.dp))
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                repeat(3) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(TextSecondary.copy(alpha = 0.06f)).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                Modifier.fillMaxWidth(0.7f).height(14.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(TextSecondary.copy(alpha = 0.16f))
                            )
                            Box(
                                Modifier.width(180.dp).height(11.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(TextSecondary.copy(alpha = 0.11f))
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Box(
                            Modifier.width(112.dp).height(62.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(TextSecondary.copy(alpha = 0.13f))
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun MxEmpty(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 13.sp, color = TextSecondary)
    }
}

@Composable
internal fun MxEmptyInline(text: String) {
    Text(
        text, fontSize = 13.sp, color = TextSecondary, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp)
    )
}

/** Mac 版 SectionHeaderView：左侧红竖条 + 粗体标题 + 副标题。 */
@Composable
internal fun MxSectionHeader(title: String, subtitle: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(4.dp).height(16.dp)
                .clip(RoundedCornerShape(2.dp)).background(HupuRed)
        )
        Spacer(Modifier.width(8.dp))
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        if (subtitle.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(subtitle, fontSize = 11.sp, color = TextSecondary, maxLines = 1)
        }
    }
}

/** Mac 版 StatusBadge：小号状态徽标。 */
@Composable
internal fun MxStatusBadge(text: String, color: Color) {
    Text(
        text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color,
        maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/** 队标/头像小图，加载失败显示占位底色（Mac 版 RemoteLogoView）。 */
@Composable
internal fun MxLogo(url: String, size: Int = 26, corner: Int = 6) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(corner.dp))
            .background(TextSecondary.copy(alpha = 0.12f))
    ) {
        if (url.isNotEmpty()) {
            AsyncImage(
                model = url, contentDescription = null,
                contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
internal fun MxAvatar(url: String, size: Int = 40, corner: Int = -1) {
    val shape = if (corner < 0) CircleShape else RoundedCornerShape(corner.dp)
    Box(
        Modifier.size(size.dp).clip(shape)
            .background(TextSecondary.copy(alpha = 0.12f))
    ) {
        if (url.isNotEmpty()) {
            AsyncImage(
                model = url, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Mac 版 cardStyle：浅底 + 细描边 + 圆角。 */
@Composable
internal fun MxCard(
    modifier: Modifier = Modifier,
    corner: Int = 12,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    var m = modifier.clip(RoundedCornerShape(corner.dp))
        .background(TextSecondary.copy(alpha = 0.06f))
        .border(1.dp, TextSecondary.copy(alpha = 0.12f), RoundedCornerShape(corner.dp))
    if (onClick != null) m = m.clickable { onClick() }
    Column(m, content = content)
}

/** 表格容器：卡片圆角描边 + 裁剪（表头灰底、斑马纹在行上做）。 */
@Composable
internal fun MxTableCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(TextSecondary.copy(alpha = 0.04f))
            .border(1.dp, TextSecondary.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
        content = content
    )
}

/** 表头行：灰底，固定 44 高（Mac 版表格头 topBarRow）。 */
@Composable
internal fun MxTableHeader(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(44.dp)
            .background(TextSecondary.copy(alpha = 0.10f))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
internal fun MxHeaderCell(text: String, width: Int) {
    Text(
        text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary,
        textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(width.dp)
    )
}

/** 分段选择器（Mac 版 Picker segmented）：灰底容器，选中白底加粗。 */
@Composable
internal fun MxSegmented(
    labels: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier.clip(RoundedCornerShape(10.dp))
            .background(TextSecondary.copy(alpha = 0.10f)).padding(4.dp)
    ) {
        labels.forEachIndexed { index, label ->
            val isSelected = index == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) CardBg else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 7.dp, horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label, fontSize = 13.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) TextPrimary else TextSecondary
                )
            }
        }
    }
}

/** 通用详情弹窗（Mac 版 TeamDetailSheetView）：顶行标题 + 关闭钮，键值行卡片。 */
@Composable
internal fun MxDetailDialog(
    title: String,
    subtitle: String = "",
    lines: List<Pair<String, String>>,
    onClose: () -> Unit
) {
    Dialog(onDismissRequest = onClose) {
        Surface(
            shape = RoundedCornerShape(14.dp), color = CardBg,
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                .heightIn(min = 320.dp, max = 640.dp)
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClose) { Text("关闭") }
                }
                HorizontalDivider(thickness = 0.5.dp, color = DividerColor)
                LazyColumn(
                    Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (subtitle.isNotEmpty()) {
                        item {
                            Text(
                                subtitle, fontSize = 13.sp, color = TextSecondary,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                    }
                    val shown = lines.filter { it.second.isNotEmpty() }
                    if (shown.isEmpty()) {
                        item { Text("暂无更多详情", fontSize = 13.sp, color = TextSecondary) }
                    }
                    itemsIndexed(shown) { index, line ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(
                                    TextSecondary.copy(alpha = if (index % 2 == 1) 0.10f else 0.045f)
                                )
                                .border(
                                    1.dp, TextSecondary.copy(alpha = 0.20f),
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                line.first, fontSize = 13.sp, color = TextSecondary,
                                modifier = Modifier.width(110.dp)
                            )
                            SelectionContainer {
                                Text(
                                    line.second, fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium, color = TextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ── 直连 HTTP / JSON 工具（shared 没有的接口在 Kotlin 侧等价实现）────────────

internal const val MX_IPHONE_UA =
    "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 " +
        "(KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"

/** 阻塞式 GET（调用方放 Dispatchers.IO）。失败抛异常，文案可直接展示。 */
internal fun mxHttpGet(
    url: String,
    userAgent: String = MX_IPHONE_UA,
    referer: String? = null
): String {
    val conn = URL(url).openConnection() as HttpURLConnection
    try {
        conn.connectTimeout = 15_000
        conn.readTimeout = 20_000
        conn.setRequestProperty("User-Agent", userAgent)
        conn.setRequestProperty("Accept", "application/json, text/plain, */*")
        conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
        if (referer != null) conn.setRequestProperty("Referer", referer)
        val code = conn.responseCode
        if (code !in 200..299) throw Exception("请求失败（HTTP $code）")
        return conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
    } finally {
        conn.disconnect()
    }
}

internal fun mxParseJson(text: String): JsonObject? =
    runCatching { JsonParser.parseString(text).takeIf { it.isJsonObject }?.asJsonObject }
        .getOrNull()

internal fun JsonElement?.mxObj(): JsonObject? =
    if (this != null && isJsonObject) asJsonObject else null

internal fun JsonElement?.mxArr(): JsonArray? =
    if (this != null && isJsonArray) asJsonArray else null

internal fun JsonObject?.mxStr(key: String, fallback: String = ""): String {
    val el = this?.get(key) ?: return fallback
    if (el.isJsonNull) return fallback
    val s = if (el.isJsonPrimitive) el.asString.trim() else return fallback
    return if (s.isEmpty() || s == "null" || s == "<null>") fallback else s
}

internal fun JsonObject?.mxInt(key: String): Int? {
    val el = this?.get(key) ?: return null
    if (!el.isJsonPrimitive) return null
    return runCatching { el.asInt }.getOrNull()
        ?: el.asString.trim().toIntOrNull()
}

internal fun JsonObject?.mxLong(key: String): Long? {
    val el = this?.get(key) ?: return null
    if (!el.isJsonPrimitive) return null
    return runCatching { el.asLong }.getOrNull()
        ?: el.asString.trim().toLongOrNull()
}

internal fun JsonObject?.mxObjects(key: String): List<JsonObject> =
    this?.get(key).mxArr()?.mapNotNull { it.mxObj() } ?: emptyList()

internal fun JsonObject?.mxChild(key: String): JsonObject? = this?.get(key).mxObj()

internal fun mxHttps(raw: String): String {
    val s = raw.trim()
    return when {
        s.startsWith("//") -> "https:$s"
        s.startsWith("http://") -> "https://" + s.drop(7)
        else -> s
    }
}

internal fun mxEncode(value: String): String =
    URLEncoder.encode(value, "UTF-8").replace("+", "%20")

/** 去掉搜索结果标题里的 font 高亮标签（等价 shared SearchParser.text）。 */
internal fun mxStripHtml(raw: String): String =
    raw.replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
        .trim()

internal fun mxFmt1(value: Double): String = String.format(Locale.CHINA, "%.1f", value)


/**
 * 下拉刷新（官方风格指示：顶部胶囊 + 旋转箭头/转圈 + 文案）。
 *
 * 桌面端列表靠滚轮滚动、鼠标拖动本身不滚列表，所以在容器层用
 * Initial pass 监听左键下拖：只有列表已在顶部（canPull）且下拖超过
 * touchSlop 才激活并消费事件（顺带取消卡片点击，防松手误进详情）；
 * 未激活时完全不消费，单击/滚轮不受影响。下拉距离带阻尼，
 * 超过阈值松手触发 onRefresh，指示在刷新期间停留、结束后回弹。
 */
@Composable
internal fun MxPullToRefresh(
    isRefreshing: Boolean,
    canPull: () -> Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var pullPx by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val thresholdPx = with(density) { 72.dp.toPx() }
    val holdPx = with(density) { 48.dp.toPx() }
    val scope = rememberCoroutineScope()

    fun animatePullTo(target: Float) {
        scope.launch {
            animate(pullPx, target) { value, _ -> pullPx = value }
        }
    }

    LaunchedEffect(isRefreshing) {
        if (!isRefreshing && pullPx > 0f) animatePullTo(0f)
    }

    Box(
        modifier.pointerInput(isRefreshing) {
            if (isRefreshing) return@pointerInput
            awaitPointerEventScope {
                while (true) {
                    val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                    if (!downEvent.buttons.isPrimaryPressed) continue
                    val down = downEvent.changes.firstOrNull { it.changedToDown() }
                        ?: continue
                    val start = down.position
                    var lastY = start.y
                    var totalDy = 0f
                    var active = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: break
                        if (change.changedToUpOrCanceled()) {
                            if (active) {
                                change.consume()
                                if (pullPx >= thresholdPx) {
                                    pullPx = holdPx
                                    onRefresh()
                                } else {
                                    animatePullTo(0f)
                                }
                            }
                            break
                        }
                        val dy = change.position.y - lastY
                        lastY = change.position.y
                        if (!active) {
                            totalDy += dy
                            val totalDx = change.position.x - start.x
                            if (canPull() && totalDy > viewConfiguration.touchSlop &&
                                totalDy > abs(totalDx)
                            ) {
                                active = true
                                pullPx = ((totalDy - viewConfiguration.touchSlop) * 0.5f)
                                    .coerceIn(0f, thresholdPx * 1.6f)
                                change.consume()
                            }
                        } else {
                            pullPx = (pullPx + dy * 0.5f)
                                .coerceIn(0f, thresholdPx * 1.6f)
                            change.consume()
                        }
                    }
                }
            }
        }
    ) {
        Box(Modifier.fillMaxSize().offset { IntOffset(0, pullPx.roundToInt()) }) {
            content()
        }
        if (pullPx > 1f || isRefreshing) {
            val ready = pullPx >= thresholdPx
            Surface(
                shape = RoundedCornerShape(50),
                color = CardBg,
                shadowElevation = 4.dp,
                modifier = Modifier.align(Alignment.TopCenter)
                    .padding(top = 8.dp)
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            color = HupuRed, modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            "↻", fontSize = 15.sp, color = HupuRed,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.graphicsLayer {
                                rotationZ = (pullPx / thresholdPx).coerceIn(0f, 1f) * 180f
                            }
                        )
                    }
                    Text(
                        when {
                            isRefreshing -> "刷新中…"
                            ready -> "松开刷新"
                            else -> "下拉刷新"
                        },
                        fontSize = 12.sp, color = TextSecondary
                    )
                }
            }
        }
    }
}

// ── 评分页：16 分区胶囊拖动 + 全量赛程按日分组，定位最近比赛日 ────────────────
//
// 签名兼容说明：新增参数带默认值且放在 onMatchClick 之前，保证现有
// ScoreScreen(matchScraper) { match -> ... } 尾随 lambda 调用不变。

@Composable
fun ScoreScreen(
    matchScraper: HupuMatchScraper,
    onBack: (() -> Unit)? = null,
    onPostClick: (String) -> Unit = {},
    onPlayerClick: (playerId: String, playerName: String, league: String) -> Unit = { _, _, _ -> },
    onTeamClick: (String) -> Unit = {},
    onMatchClick: (MatchItem) -> Unit
) {
    var tag by remember { mutableStateOf(MatchTag.NBA) }
    var schedule by remember { mutableStateOf<MatchSchedule?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    val cache = remember { mutableMapOf<String, MatchSchedule>() }
    // 已定位过的分区：每分区只首次滚到今天锚点（Mac 版 scrolledTagId）
    val scrolledTags = remember { mutableSetOf<String>() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // 强制刷新当前分区：清缓存再重拉（下拉/双击标签/刷新钮共用）
    fun refresh() {
        if (loading) return
        cache.remove(tag.businessId)
        reloadKey++
    }

    LaunchedEffect(tag, reloadKey) {
        val key = tag.businessId
        // 切分区时 schedule 已置空 → 用缓存；点刷新时 schedule 还在 → 强制重拉
        val cached = if (schedule == null) cache[key] else null
        if (cached != null) {
            schedule = cached
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            val fetched = withContext(Dispatchers.IO) { matchScraper.fetchSchedule(tag) }
            // 全量显示但做防御性整理：日期升序、非空 matchId 去重
            // （官方偶发同场重复/日期乱序时，LazyColumn key 冲突会整页崩掉）。
            val seen = mutableSetOf<String>()
            val normalized = fetched.copy(
                days = fetched.days.sortedBy { it.date }.mapNotNull { day ->
                    val matches = day.matches.filter {
                        it.matchId.isEmpty() || seen.add(it.matchId)
                    }
                    if (matches.isEmpty()) null else day.copy(matches = matches)
                }
            )
            cache[key] = normalized
            // 切换分区期间返回的旧结果不要覆盖新分区
            if (tag.businessId == key) schedule = normalized
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 旧分区的失败不要盖到新分区头上
            if (tag.businessId == key && schedule == null) {
                error = e.message ?: "加载失败"
            }
        }
        if (tag.businessId == key) loading = false
    }

    // 打开定位：今天 → 官方锚点所在日 → 最近一个已过比赛日 → 首日（Mac 版 anchorDate）
    LaunchedEffect(schedule, tag) {
        val days = schedule?.days ?: return@LaunchedEffect
        if (days.isEmpty() || scrolledTags.contains(tag.businessId)) return@LaunchedEffect
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
        val anchorId = schedule?.anchorMatchId.orEmpty()
        var index = days.indexOfFirst { it.date == today }
        if (index < 0 && anchorId.isNotEmpty()) {
            index = days.indexOfFirst { day -> day.matches.any { it.matchId == anchorId } }
        }
        if (index < 0) index = days.indexOfLast { it.date < today }
        if (index < 0) index = 0
        scrolledTags.add(tag.businessId)
        var flat = 0
        for (i in 0 until index) flat += 1 + days[i].matches.size
        runCatching { listState.scrollToItem(flat) }
    }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        // 顶行固定 44：分区胶囊可横向拖动 + 刷新钮
        Row(
            Modifier.fillMaxWidth().height(44.dp).background(CardBg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                Spacer(Modifier.width(4.dp))
                MxBackButton(onBack)
            }
            MxDraggableCapsules(
                labels = MatchTag.entries.map { it.label },
                selected = MatchTag.entries.indexOf(tag),
                modifier = Modifier.weight(1f),
                // 双击当前分区标签：刷新并回顶部
                onDoubleTapSelected = {
                    refresh()
                    scope.launch {
                        runCatching { listState.animateScrollToItem(0) }
                    }
                }
            ) { index ->
                val next = MatchTag.entries[index]
                if (next != tag) {
                    schedule = null
                    tag = next
                }
            }
            MxRefreshButton { refresh() }
            Spacer(Modifier.width(12.dp))
        }
        HorizontalDivider(thickness = 0.5.dp, color = DividerColor)

        val current = schedule
        Box(Modifier.fillMaxSize()) {
            when {
                loading && current == null -> MxLoadingError()
                error != null && current == null -> MxLoadingError(error) { refresh() }
                current == null -> MxLoadingError()
                current.days.isEmpty() -> MxEmpty("这个分区暂时没有赛程")
                else -> MxPullToRefresh(
                    isRefreshing = loading,
                    canPull = {
                        listState.firstVisibleItemIndex == 0 &&
                            listState.firstVisibleItemScrollOffset == 0
                    },
                    onRefresh = { refresh() },
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.widthIn(max = 980.dp).fillMaxWidth()
                            .fillMaxHeight().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 16.dp)
                    ) {
                        current.days.forEachIndexed { dayIndex, day ->
                            item(key = "day-$dayIndex-${day.date}") {
                                Row(
                                    Modifier.padding(top = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        day.label, fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (day.isToday) HupuRed else TextPrimary
                                    )
                                    if (day.isToday) {
                                        Spacer(Modifier.width(8.dp))
                                        MxStatusBadge("今天", HupuRed)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "${day.matches.size} 场", fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                            itemsIndexed(
                                day.matches,
                                key = { i, m -> "m-$dayIndex-${day.date}-${m.matchId}-$i" }
                            ) { _, match ->
                                MatchCard(match) { onMatchClick(match) }
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}

/**
 * Mac 版 DraggableHBar：按住左键横向拖动胶囊条，拖动后抑制误点，
 * 松手即停无惯性。胶囊选中虎扑红底白字，未选浅灰底描边。
 */
@Composable
internal fun MxDraggableCapsules(
    labels: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    onDoubleTapSelected: () -> Unit = {},
    onSelect: (Int) -> Unit
) {
    // 双击当前标签检测：只记录「点在已选中标签上」的时间，
    // 双击未选中标签是先切换、第二次点击不算双击当前标签。
    var lastSelectedTapAt by remember { mutableLongStateOf(0L) }
    var dragOffset by remember { mutableStateOf(0f) }
    var contentWidth by remember { mutableStateOf(0) }
    var containerWidth by remember { mutableStateOf(0) }
    var suppressTap by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun clamped(value: Float): Float {
        val minOffset = minOf(0, containerWidth - contentWidth).toFloat()
        return value.coerceIn(minOffset, 0f)
    }

    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(0.dp))
            .onSizeChanged { containerWidth = it.width }
    ) {
        Row(
            Modifier.offset { IntOffset(dragOffset.roundToInt(), 0) }
                .onSizeChanged {
                    contentWidth = it.width
                    dragOffset = clamped(dragOffset)
                }
                .pointerInput(labels.size) {
                    detectDragGestures(
                        onDragStart = { suppressTap = true },
                        onDragEnd = {
                            scope.launch {
                                delay(300)
                                suppressTap = false
                            }
                        },
                        onDragCancel = {
                            suppressTap = false
                        }
                    ) { change, dragAmount ->
                        change.consume()
                        // dragAmount 为相对上一事件的增量，累加后钳制在容器内
                        dragOffset = clamped(dragOffset + dragAmount.x)
                    }
                }
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            labels.forEachIndexed { index, label ->
                val isSelected = index == selected
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(
                            if (isSelected) HupuRed
                            else TextSecondary.copy(alpha = 0.10f)
                        )
                        .border(
                            1.dp,
                            if (isSelected) Color.Transparent
                            else TextSecondary.copy(alpha = 0.15f),
                            RoundedCornerShape(50)
                        )
                        .clickable {
                            if (!suppressTap) {
                                if (isSelected) {
                                    val now = System.currentTimeMillis()
                                    if (now - lastSelectedTapAt < 400L) {
                                        lastSelectedTapAt = 0L
                                        onDoubleTapSelected()
                                    } else {
                                        lastSelectedTapAt = now
                                    }
                                }
                                onSelect(index)
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                ) {
                    Text(
                        label, fontSize = 13.sp, maxLines = 1,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) Color.White else TextPrimary
                    )
                }
            }
        }
    }
}

/** 赛程卡片（Mac 版 MatchRowView）。 */
@Composable
fun MatchCard(match: MatchItem, onClick: () -> Unit) {
    MxCard(Modifier.fillMaxWidth(), corner = 14, onClick = onClick) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MxStatusBadge(
                    text = match.statusDesc.ifEmpty { match.status },
                    color = when {
                        match.isLive -> HupuRed
                        match.isFinished -> TextSecondary
                        else -> MxBlue
                    }
                )
                if (match.competition.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        match.competition, fontSize = 11.sp, color = TextSecondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                Spacer(Modifier.weight(1f))
                if (match.startTimeMillis > 0) {
                    Text(
                        SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
                            .format(Date(match.startTimeMillis)),
                        fontSize = 11.sp, color = TextSecondary
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text("›", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextTertiary)
            }
            match.sides.forEach { side ->
                val winner = match.isFinished && match.winnerMemberId.isNotEmpty() &&
                    side.memberId == match.winnerMemberId
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MxLogo(side.logo, size = 28)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        side.name, fontSize = 14.sp, color = TextPrimary,
                        fontWeight = if (winner) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (side.seriesScore.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Text(side.seriesScore, fontSize = 11.sp, color = TextSecondary)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        side.score.ifEmpty { "-" }, fontSize = 19.sp,
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.End,
                        color = when {
                            match.isLive -> HupuRed
                            winner -> TextPrimary
                            else -> TextSecondary
                        },
                        modifier = Modifier.width(64.dp)
                    )
                }
            }
            if (match.topScoreName.isNotEmpty() || match.scoreCountText.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(MxOrange.copy(alpha = 0.08f))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("★", fontSize = 11.sp, color = MxOrange)
                    Spacer(Modifier.width(6.dp))
                    if (match.topScoreName.isNotEmpty()) {
                        Text(
                            "${match.topScoreName} ${match.topScoreNum} 分" +
                                if (match.topScoreComment.isEmpty()) ""
                                else " · ${match.topScoreComment}",
                            fontSize = 12.sp, color = TextSecondary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (match.scoreCountText.isNotEmpty()) {
                        Text(
                            match.scoreCountText, fontSize = 11.sp, color = TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

// ── 比赛详情：战报 / 虎扑评分 / 统计 / 讨论 四标签（无数据标签隐藏）──────────

@Composable
fun MatchDetailScreen(
    matchScraper: HupuMatchScraper,
    match: MatchItem,
    onBack: (() -> Unit)? = null,
    onPostClick: (String) -> Unit = {},
    onPlayerClick: (playerId: String, playerName: String, league: String) -> Unit = { _, _, _ -> },
    onTeamClick: (String) -> Unit = {}
) {
    var detail by remember(match.matchId) { mutableStateOf<MatchDetailData?>(null) }
    var loading by remember(match.matchId) { mutableStateOf(false) }
    var error by remember(match.matchId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(match.matchId) { mutableStateOf(0) }
    var tab by remember(match.matchId) { mutableStateOf("虎扑评分") }
    var scoreItem by remember(match.matchId) { mutableStateOf<ScoredItem?>(null) }
    var scoreTeamId by remember(match.matchId) { mutableStateOf<String?>(null) }
    val detailListState = rememberLazyListState()

    LaunchedEffect(match.matchId, reloadKey) {
        if (detail != null && reloadKey == 0) return@LaunchedEffect
        loading = true
        error = null
        try {
            // Mac 版 20 秒超时兜底，避免无限转圈
            val fetched = withTimeoutOrNull(20_000) {
                withContext(Dispatchers.IO) { matchScraper.fetchMatchDetail(match) }
            }
            if (fetched == null) error = "加载超时，请重试" else detail = fetched
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "加载失败"
        }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        MxTopBar(title = detail?.competition ?: "比赛详情", onBack = onBack)
        val d = detail
        when {
            loading && d == null -> MxLoadingError()
            error != null && d == null -> MxLoadingError(error) { reloadKey++ }
            d == null -> MxLoadingError()
            else -> {
                val tabs = mutableListOf<String>()
                if (d.hasBattleReport) tabs.add("战报")
                if (d.scoreBoard != null && d.scoreBoard!!.items.isNotEmpty()) tabs.add("虎扑评分")
                if (d.quarterScore != null || d.teamStats.isNotEmpty() || d.hasBoxScore ||
                    d.homeLineup != null || d.awayLineup != null
                ) tabs.add("统计")
                tabs.add("讨论")
                val effectiveTab = if (tabs.contains(tab)) tab else tabs.first()

                MxPullToRefresh(
                    isRefreshing = loading,
                    canPull = {
                        detailListState.firstVisibleItemIndex == 0 &&
                            detailListState.firstVisibleItemScrollOffset == 0
                    },
                    onRefresh = { if (!loading) reloadKey++ },
                    modifier = Modifier.fillMaxSize()
                ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        state = detailListState,
                        modifier = Modifier.widthIn(max = 920.dp).fillMaxWidth()
                            .fillMaxHeight().padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        contentPadding = PaddingValues(vertical = 20.dp)
                    ) {
                        item(key = "scoreboard") {
                            MxScoreboard(d, onTeamClick)
                        }
                        item(key = "tabs") {
                            MxUnderlineTabs(tabs, effectiveTab) { tab = it }
                        }
                        item(key = "tab-$effectiveTab") {
                            when (effectiveTab) {
                                "战报" -> {
                                    val report = d.battleReport
                                    if (report != null) MxBattleReport(report)
                                    else MxEmptyInline("暂无战报")
                                }
                                "统计" -> MxStatsTab(
                                    d = d,
                                    onPlayerClick = onPlayerClick,
                                    onScoreItem = { scoreItem = it }
                                )
                                "讨论" -> MxMatchDiscussion(d.awayName, d.homeName, onPostClick)
                                else -> {
                                    val board = d.scoreBoard
                                    if (board != null && board.items.isNotEmpty()) {
                                        MxScoreBoard(
                                            d = d,
                                            selectedTeamId = scoreTeamId,
                                            onTeamSelect = { scoreTeamId = it },
                                            onItemClick = { scoreItem = it }
                                        )
                                    } else MxEmptyInline("暂无评分")
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }

    scoreItem?.let { item ->
        ScoreItemDialog(matchScraper, item) { scoreItem = null }
    }
}

/** 官方分类标签：文字 + 选中红下划线（Mac 版 tabBar）。 */
@Composable
private fun MxUnderlineTabs(labels: List<String>, selected: String, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            labels.forEach { label ->
                val isSelected = label == selected
                Column(
                    Modifier.width(IntrinsicSize.Max)
                        .clip(RoundedCornerShape(4.dp)).clickable { onSelect(label) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        label, fontSize = 15.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) TextPrimary else TextSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50))
                            .background(if (isSelected) HupuRed else Color.Transparent)
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = DividerColor)
    }
}

/** 记分牌（Mac 版 scoreboard）：赛事/阶段/状态 + 客队 - 比分 - 主队 + 时间场馆。 */
@Composable
private fun MxScoreboard(d: MatchDetailData, onTeamClick: (String) -> Unit) {
    MxCard(Modifier.fillMaxWidth(), corner = 16) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    d.competition, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = TextPrimary, maxLines = 1
                )
                if (d.stageDesc.isNotEmpty()) {
                    Text(d.stageDesc, fontSize = 13.sp, color = TextSecondary, maxLines = 1)
                }
                MxStatusBadge(
                    text = d.statusDesc.ifEmpty { d.status },
                    color = if (d.statusDesc.contains("进行") || d.status == "INPROGRESS")
                        HupuRed else TextSecondary
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                MxTeamColumn(d.awayName, d.awayLogo) { onTeamClick(d.awayName) }
                Text(
                    if (d.awayScore.isEmpty() && d.homeScore.isEmpty()) "VS"
                    else "${d.awayScore.ifEmpty { "-" }} - ${d.homeScore.ifEmpty { "-" }}",
                    fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary,
                    maxLines = 1, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                MxTeamColumn(d.homeName, d.homeLogo) { onTeamClick(d.homeName) }
            }
            val meta = listOf(d.matchTime, d.venue, d.attendance, d.costTime, d.raterText)
                .filter { it.isNotEmpty() }
            if (meta.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    meta.forEach {
                        Text(it, fontSize = 11.sp, color = TextSecondary, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun MxTeamColumn(name: String, logo: String, onClick: () -> Unit) {
    Column(
        Modifier.width(120.dp).clip(RoundedCornerShape(8.dp)).clickable { onClick() }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        MxLogo(logo, size = 56, corner = 8)
        Text(
            name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

// ── 战报 ─────────────────────────────────────────────────────────────────────

@Composable
private fun MxBattleReport(report: MatchBattleReport) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MxSectionHeader("战报")
        if (report.summary.isNotEmpty()) {
            SelectionContainer {
                Text(report.summary, fontSize = 14.sp, color = TextPrimary, lineHeight = 22.sp)
            }
        }
        if (report.lineupText.isNotEmpty()) {
            SelectionContainer {
                Text(report.lineupText, fontSize = 13.sp, color = TextSecondary, lineHeight = 20.sp)
            }
        }
        report.events.forEach { event ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val parts = listOf(event.time, event.title).filter { it.isNotEmpty() }
                Text(
                    (if (event.isKey) "★ " else "") + parts.joinToString(" · "),
                    fontSize = 12.sp, color = TextSecondary, lineHeight = 18.sp
                )
                // Mac 版不展示事件 GIF，桌面保留首图（数据来自 shared 战报）
                event.gifs.firstOrNull()?.takeIf { it.isNotEmpty() }?.let { gif ->
                    AsyncImage(
                        model = gif, contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
                            .height(220.dp).clip(RoundedCornerShape(10.dp))
                            .background(TextSecondary.copy(alpha = 0.12f))
                    )
                }
            }
        }
    }
}

// ── 虎扑评分榜 ───────────────────────────────────────────────────────────────

@Composable
private fun MxScoreBoard(
    d: MatchDetailData,
    selectedTeamId: String?,
    onTeamSelect: (String) -> Unit,
    onItemClick: (ScoredItem) -> Unit
) {
    val board = d.scoreBoard ?: return
    // 按队分组：优先评分榜 groups，否则用主客队 id 对 items.teamId（Mac 版同逻辑）。
    // 在 Mac 逻辑上补三处防丢数据：
    // 1) groups 按 teamId 去重（同队多子组会出重复页签）；
    // 2) 只保留确有条目的分组（空组选中后旧逻辑会把全部条目都显示出来）；
    // 3) teamId 为空/不属于任何分组的条目（裁判、教练、综合项等）归入
    //    「其他」组，而不是在按队过滤时被整批滤掉。
    var teams = board.groups
        .map { Triple(it.teamId, it.name, it.logo) }
        .filter { it.first.isNotEmpty() }
        .distinctBy { it.first }
        .filter { team -> board.items.any { it.teamId == team.first } }
    if (teams.size < 2) {
        teams = listOf(
            Triple(d.awayTeamId, d.awayName, d.awayLogo),
            Triple(d.homeTeamId, d.homeName, d.homeLogo)
        ).filter { team ->
            team.first.isNotEmpty() && board.items.any { it.teamId == team.first }
        }
    }
    val groupedIds = teams.map { it.first }.toSet()
    val ungrouped = board.items.filter { it.teamId !in groupedIds }
    if (teams.size >= 2 && ungrouped.isNotEmpty()) {
        teams = teams + Triple(OTHER_TEAM_ID, "其他", "")
    }
    val selectedId = selectedTeamId?.takeIf { id -> teams.any { it.first == id } }
        ?: teams.firstOrNull()?.first
    var items = board.items
    if (teams.size >= 2 && selectedId != null) {
        items = if (selectedId == OTHER_TEAM_ID) ungrouped
        else items.filter { it.teamId == selectedId }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MxSectionHeader("球员评分")
            if (board.raterText.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(board.raterText, fontSize = 11.sp, color = TextSecondary)
            }
        }
        if (teams.size >= 2) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(TextSecondary.copy(alpha = 0.10f)).padding(4.dp)
            ) {
                teams.forEach { team ->
                    val isSelected = team.first == selectedId
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) CardBg else Color.Transparent)
                            .clickable { onTeamSelect(team.first) }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MxLogo(team.third, size = 22)
                        Spacer(Modifier.width(7.dp))
                        Text(
                            team.second, fontSize = 14.sp, maxLines = 1,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) TextPrimary else TextSecondary
                        )
                    }
                }
            }
        }
        // 电竞多局：shared 已逐局聚合，stats 前缀为局次（如「第1局 · 9/2/6」），
        // 识别到多局时按局分组展示，组内按评分降序。
        val gamePattern = Regex("第\\s*\\d+\\s*局|(?i)game\\s*\\d+")
        val gameOf = { item: ScoredItem ->
            // shared 把局名拼在 stats 前缀（bo 节点 name），形态不止「第N局」，
            // 也可能是「BO5 第1局」「Game 1」；在首段里提取局次即可。
            gamePattern.find(item.stats.substringBefore(" · "))?.value
                ?.replace(" ", "") ?: ""
        }
        val games = items.map(gameOf).filter { it.isNotEmpty() }.distinct()
        if (games.size > 1) {
            games.forEach { game ->
                Text(
                    game, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = TextPrimary, modifier = Modifier.padding(top = 6.dp)
                )
                items.filter { gameOf(it) == game }
                    .sortedByDescending { it.score }
                    .forEach { item -> MxScoredItemRow(item, onItemClick) }
            }
            val rest = items.filter { gameOf(it).isEmpty() }
            if (rest.isNotEmpty()) {
                Text(
                    "其他", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = TextPrimary, modifier = Modifier.padding(top = 6.dp)
                )
                rest.sortedByDescending { it.score }
                    .forEach { item -> MxScoredItemRow(item, onItemClick) }
            }
        } else {
            items.sortedByDescending { it.score }
                .forEach { item -> MxScoredItemRow(item, onItemClick) }
        }
    }
}

/** 评分条目行（Mac 版 ScoredItemRowView）。 */
@Composable
private fun MxScoredItemRow(item: ScoredItem, onItemClick: (ScoredItem) -> Unit) {
    val clickable = item.bizType.isNotEmpty() && item.bizNo.isNotEmpty()
    MxCard(
        Modifier.fillMaxWidth(), corner = 12,
        onClick = if (clickable) ({ onItemClick(item) }) else null
    ) {
        Column(
            Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                MxAvatar(item.avatar, size = 56, corner = 8)
                Spacer(Modifier.width(12.dp))
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        item.name, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    if (item.stats.isNotEmpty()) {
                        Text(
                            item.stats, fontSize = 12.sp, color = TextSecondary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (item.label.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item.label.split(" ").filter { it.isNotEmpty() }.forEach { tag ->
                                Text(
                                    tag, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                                    color = MxOrange, maxLines = 1,
                                    modifier = Modifier.clip(RoundedCornerShape(4.dp))
                                        .background(MxOrange.copy(alpha = 0.14f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        (1..5).forEach { star ->
                            Text(
                                if (star * 2 <= item.score + 0.5) "★" else "☆",
                                fontSize = 13.sp, color = TextSecondary.copy(alpha = 0.55f)
                            )
                        }
                    }
                    Text(
                        mxFmt1(item.score), fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold, color = MxScoreBlue
                    )
                    Text("${item.scoreCount} JRs评分", fontSize = 11.sp, color = TextSecondary)
                }
            }
            if (item.hotComment.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                        .background(MxOrange.copy(alpha = 0.08f))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        item.hotComment, fontSize = 13.sp,
                        color = Color(0.62f, 0.36f, 0.22f),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("↗", fontSize = 12.sp, color = TextSecondary)
                }
            }
        }
    }
}

// ── 统计：单节比分 / 球队统计 / BoxScore 官方表格 / 足球阵容 ─────────────────

@Composable
private fun MxStatsTab(
    d: MatchDetailData,
    onPlayerClick: (String, String, String) -> Unit,
    onScoreItem: (ScoredItem) -> Unit
) {
    // 顺序要紧：WNBA 含 NBA、WCBA 含 CBA，先判长名再判短名，
    // 否则 WNBA/WCBA/CUBA 球员点进去会按 NBA/CBA 拉赛季数据，整页为空。
    val competitionUpper = d.competition.uppercase()
    val league = when {
        competitionUpper.contains("WNBA") -> "WNBA"
        competitionUpper.contains("WCBA") -> "WCBA"
        competitionUpper.contains("CUBAL") || competitionUpper.contains("CUBA") -> "CUBA"
        competitionUpper.contains("CBA") -> "CBA"
        else -> "NBA"
    }
    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        d.quarterScore?.let { MxQuarterTable(d, it) }
        if (d.teamStats.isNotEmpty()) MxTeamStats(d)
        if (d.hasBoxScore) {
            if (d.awayBoxScore.isNotEmpty()) {
                MxBoxScore(d.awayName, d.awayBoxScore, league, onPlayerClick)
            }
            if (d.homeBoxScore.isNotEmpty()) {
                MxBoxScore(d.homeName, d.homeBoxScore, league, onPlayerClick)
            }
        }
        // 足球阵容：Mac 版统计页未渲染，桌面保留（shared 已提供，点球员进打分）
        listOfNotNull(d.awayLineup, d.homeLineup).forEach { lineup ->
            MxFootballLineup(lineup, onScoreItem)
        }
        if (d.quarterScore == null && d.teamStats.isEmpty() && !d.hasBoxScore &&
            d.homeLineup == null && d.awayLineup == null
        ) {
            MxEmptyInline("暂无技术统计")
        }
    }
}

@Composable
private fun MxQuarterTable(d: MatchDetailData, quarter: MatchQuarterScore) {
    // 数据源 labels 可能已含「总分」列（末列即总分），剥离后单列展示，
    // 不能再自动求和加一列，否则出现双总分且一列翻倍（Mac 版同处理）。
    val hasTotal = quarter.labels.lastOrNull() == "总分"
    val labels = if (hasTotal) quarter.labels.dropLast(1) else quarter.labels
    val awayScores = if (hasTotal) quarter.awayScores.dropLast(1) else quarter.awayScores
    val homeScores = if (hasTotal) quarter.homeScores.dropLast(1) else quarter.homeScores
    val awayTotal = if (hasTotal) quarter.awayScores.lastOrNull() else null
    val homeTotal = if (hasTotal) quarter.homeScores.lastOrNull() else null

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MxSectionHeader("单节比分")
        MxTableCard {
            MxTableHeader {
                Text(
                    "球队", fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    color = TextSecondary, modifier = Modifier.weight(1f)
                )
                labels.forEach { MxHeaderCell(it, 46) }
                MxHeaderCell("总分", 56)
            }
            MxQuarterRow(
                d.awayName, awayScores, labels.size, zebra = false,
                totalText = awayTotal,
                winner = (d.awayScore.toIntOrNull() ?: 0) > (d.homeScore.toIntOrNull() ?: 0)
            )
            HorizontalDivider(
                thickness = 0.5.dp, color = DividerColor,
                modifier = Modifier.padding(start = 14.dp)
            )
            MxQuarterRow(
                d.homeName, homeScores, labels.size, zebra = true,
                totalText = homeTotal,
                winner = (d.homeScore.toIntOrNull() ?: 0) > (d.awayScore.toIntOrNull() ?: 0)
            )
        }
    }
}

@Composable
private fun MxQuarterRow(
    name: String,
    scores: List<String>,
    count: Int,
    zebra: Boolean,
    totalText: String?,
    winner: Boolean
) {
    val total = totalText ?: scores.sumOf { it.toIntOrNull() ?: 0 }.toString()
    Row(
        Modifier.fillMaxWidth()
            .background(if (zebra) TextSecondary.copy(alpha = 0.05f) else Color.Transparent)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            name, fontSize = 13.sp, color = TextPrimary, maxLines = 1,
            fontWeight = if (winner) FontWeight.Bold else FontWeight.Medium,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
        )
        for (i in 0 until count) {
            Text(
                scores.getOrNull(i) ?: "-", fontSize = 13.sp, color = TextSecondary,
                textAlign = TextAlign.End, modifier = Modifier.width(46.dp)
            )
        }
        Text(
            total, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            color = if (winner) HupuRed else TextPrimary,
            textAlign = TextAlign.End, modifier = Modifier.width(56.dp)
        )
    }
}

@Composable
private fun MxTeamStats(d: MatchDetailData) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MxSectionHeader("球队统计")
        MxTableCard {
            MxTableHeader {
                Text(
                    d.awayName, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    color = TextSecondary, textAlign = TextAlign.End, maxLines = 1,
                    modifier = Modifier.width(110.dp)
                )
                Text(
                    "统计项", fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    color = TextSecondary, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    d.homeName, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    color = TextSecondary, maxLines = 1, modifier = Modifier.width(110.dp)
                )
            }
            d.teamStats.forEachIndexed { index, stat ->
                MxStatRow(stat, zebra = index % 2 == 1)
                if (index < d.teamStats.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp, color = DividerColor,
                        modifier = Modifier.padding(start = 14.dp)
                    )
                }
            }
        }
    }
}

/** 一行统计：客队数值 | 标签+对比条 | 主队数值，领先方红字加粗。 */
@Composable
private fun MxStatRow(stat: MatchTeamStat, zebra: Boolean) {
    val away = mxNumericValue(stat.away)
    val home = mxNumericValue(stat.home)
    val total = maxOf(away + home, 0.0001)
    val awayShare = (away / total).toFloat()
    Row(
        Modifier.fillMaxWidth()
            .background(if (zebra) TextSecondary.copy(alpha = 0.05f) else Color.Transparent)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            stat.away, fontSize = 13.sp, maxLines = 1, textAlign = TextAlign.End,
            fontWeight = if (away > home) FontWeight.Bold else FontWeight.Normal,
            color = if (away > home) HupuRed else TextPrimary,
            modifier = Modifier.width(110.dp)
        )
        Column(
            Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(stat.name, fontSize = 11.sp, color = TextSecondary, maxLines = 1)
            Canvas(Modifier.fillMaxWidth().height(5.dp)) {
                val gap = 2.dp.toPx()
                val awayWidth = maxOf(size.width * awayShare - gap / 2, 0f)
                val radius = size.height / 2
                drawRoundRect(
                    color = HupuRed, topLeft = Offset(0f, 0f),
                    size = Size(awayWidth, size.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius)
                )
                if (size.width - awayWidth - gap > 0) {
                    drawRoundRect(
                        color = Color.Gray.copy(alpha = 0.35f),
                        topLeft = Offset(awayWidth + gap, 0f),
                        size = Size(size.width - awayWidth - gap, size.height),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius)
                    )
                }
            }
        }
        Text(
            stat.home, fontSize = 13.sp, maxLines = 1,
            fontWeight = if (home > away) FontWeight.Bold else FontWeight.Normal,
            color = if (home > away) HupuRed else TextPrimary,
            modifier = Modifier.width(110.dp)
        )
    }
}

/** "44.7%(34-76)" 这类取开头数字；无数字返回 0。 */
private fun mxNumericValue(text: String): Double {
    val digits = StringBuilder()
    for (ch in text) {
        if (ch.isDigit() || ch == '.') digits.append(ch)
        else if (digits.isNotEmpty()) break
    }
    return digits.toString().toDoubleOrNull() ?: 0.0
}

/**
 * BoxScore 官方表格：灰表头（44 高）+ 斑马纹 + 首发橙徽标 + 得分加粗。
 * 球员名点击进球员详情（Mac 版同行为）。
 */
@Composable
private fun MxBoxScore(
    title: String,
    players: List<BasketballPlayerBoxScore>,
    league: String,
    onPlayerClick: (String, String, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MxSectionHeader("$title · 球员数据")
        MxTableCard {
            MxTableHeader {
                Text(
                    "球员", fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    color = TextSecondary, modifier = Modifier.weight(1f)
                )
                MxHeaderCell("时间", 52)
                MxHeaderCell("得分", 44)
                MxHeaderCell("篮板", 40)
                MxHeaderCell("助攻", 40)
                MxHeaderCell("投篮", 62)
                MxHeaderCell("三分", 62)
                MxHeaderCell("罚球", 56)
                MxHeaderCell("抢断", 40)
                MxHeaderCell("盖帽", 40)
                MxHeaderCell("失误", 40)
                MxHeaderCell("犯规", 40)
                MxHeaderCell("+/-", 44)
            }
            players.forEachIndexed { index, player ->
                MxBoxScoreRow(player, league, zebra = index % 2 == 1, onPlayerClick)
                if (index < players.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp, color = DividerColor,
                        modifier = Modifier.padding(start = 14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MxBoxCell(text: String, width: Int, bold: Boolean = false, dimmed: Boolean = false) {
    Text(
        text, fontSize = 13.sp, textAlign = TextAlign.End, maxLines = 1,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        color = if (dimmed) TextSecondary else TextPrimary,
        modifier = Modifier.width(width.dp)
    )
}

@Composable
private fun MxBoxScoreRow(
    player: BasketballPlayerBoxScore,
    league: String,
    zebra: Boolean,
    onPlayerClick: (String, String, String) -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (zebra) TextSecondary.copy(alpha = 0.05f) else Color.Transparent)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                player.name, fontSize = 13.sp, maxLines = 1,
                fontWeight = if (player.starter) FontWeight.SemiBold else FontWeight.Normal,
                color = if (player.dnp) TextSecondary else TextPrimary,
                overflow = TextOverflow.Ellipsis,
                modifier = if (player.playerId.isNotEmpty()) {
                    Modifier.clip(RoundedCornerShape(4.dp)).clickable {
                        onPlayerClick(player.playerId, player.name, league)
                    }
                } else Modifier
            )
            if (player.starter) {
                Text(
                    "首发", fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                    color = MxOrange, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(MxOrange.copy(alpha = 0.15f))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
        MxBoxCell(if (player.dnp) "未上场" else player.mins, 52, dimmed = player.dnp)
        MxBoxCell("${player.pts}", 44, bold = !player.dnp, dimmed = player.dnp)
        MxBoxCell("${player.reb}", 40, dimmed = player.dnp)
        MxBoxCell("${player.ast}", 40, dimmed = player.dnp)
        // shared 已解析投篮/三分/罚球命中-出手与正负值，旧表没展示，看起来像数据缺失
        MxBoxCell(player.fg.ifEmpty { "-" }, 62, dimmed = player.dnp)
        MxBoxCell(player.threePt.ifEmpty { "-" }, 62, dimmed = player.dnp)
        MxBoxCell(player.ft.ifEmpty { "-" }, 56, dimmed = player.dnp)
        MxBoxCell("${player.stl}", 40, dimmed = player.dnp)
        MxBoxCell("${player.blk}", 40, dimmed = player.dnp)
        MxBoxCell("${player.to}", 40, dimmed = player.dnp)
        MxBoxCell("${player.pf}", 40, dimmed = player.dnp)
        MxBoxCell(player.plusMinus.ifEmpty { "-" }, 44, dimmed = player.dnp)
    }
}

@Composable
private fun MxFootballLineup(lineup: FootballTeamLineup, onScoreItem: (ScoredItem) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MxSectionHeader(
            "${lineup.teamName} 阵容",
            subtitle = lineup.formation
        )
        MxTableCard {
            MxTableHeader {
                Text(
                    "球员", fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    color = TextSecondary, modifier = Modifier.weight(1f)
                )
                MxHeaderCell("位置", 72)
                MxHeaderCell("事件", 120)
                MxHeaderCell("评分", 56)
            }
            val all = lineup.starters.map { it to true } + lineup.subs.map { it to false }
            all.forEachIndexed { index, (player, starter) ->
                Row(
                    Modifier.fillMaxWidth()
                        .background(
                            if (index % 2 == 1) TextSecondary.copy(alpha = 0.05f)
                            else Color.Transparent
                        )
                        .clickable(enabled = player.hasScorePage) {
                            onScoreItem(
                                ScoredItem(
                                    player.scoreBizType, player.scoreBizNo, player.name,
                                    player.avatar, "", player.rating.toDoubleOrNull() ?: 0.0,
                                    0, 0, "", ""
                                )
                            )
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MxAvatar(player.avatar, size = 28)
                        Text(
                            player.name, fontSize = 13.sp, color = TextPrimary, maxLines = 1,
                            fontWeight = if (starter) FontWeight.SemiBold else FontWeight.Normal,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (starter) {
                            Text(
                                "首发", fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                                color = MxOrange, maxLines = 1,
                                modifier = Modifier.clip(RoundedCornerShape(50))
                                    .background(MxOrange.copy(alpha = 0.15f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        player.position, fontSize = 12.sp, color = TextSecondary,
                        textAlign = TextAlign.End, maxLines = 1,
                        modifier = Modifier.width(72.dp)
                    )
                    Text(
                        player.events.joinToString(" "), fontSize = 12.sp,
                        color = TextSecondary, textAlign = TextAlign.End, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.width(120.dp)
                    )
                    Text(
                        player.rating.ifEmpty { "-" }, fontSize = 13.sp,
                        fontWeight = FontWeight.Bold, color = HupuRed,
                        textAlign = TextAlign.End, modifier = Modifier.width(56.dp)
                    )
                }
                if (index < all.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp, color = DividerColor,
                        modifier = Modifier.padding(start = 14.dp)
                    )
                }
            }
        }
    }
}

// ── 讨论：两队相关帖子（直连虎扑移动搜索，与 shared searchPosts 同接口）──────

private data class MxDiscussionPost(
    val tid: String,
    val title: String,
    val username: String,
    val replies: Int,
    val lights: Int,
    val time: String
)

@Composable
private fun MxMatchDiscussion(
    awayName: String,
    homeName: String,
    onPostClick: (String) -> Unit
) {
    var hits by remember(awayName, homeName) { mutableStateOf<List<MxDiscussionPost>>(emptyList()) }
    var loading by remember(awayName, homeName) { mutableStateOf(true) }

    LaunchedEffect(awayName, homeName) {
        loading = true
        hits = withContext(Dispatchers.IO) {
            runCatching { mxFetchDiscussion(awayName, homeName) }.getOrDefault(emptyList())
        }
        loading = false
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MxSectionHeader("相关讨论", subtitle = "$awayName vs $homeName")
        when {
            loading -> Box(
                Modifier.fillMaxWidth().padding(vertical = 30.dp),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator(color = HupuRed) }
            hits.isEmpty() -> MxEmptyInline("暂无相关讨论帖子")
            else -> hits.forEach { hit ->
                MxCard(Modifier.fillMaxWidth(), corner = 12, onClick = { onPostClick(hit.tid) }) {
                    Column(
                        Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            hit.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (hit.username.isNotEmpty()) {
                                Text(hit.username, fontSize = 11.sp, color = TextSecondary)
                            }
                            Text("回复 ${hit.replies}", fontSize = 11.sp, color = TextSecondary)
                            Text("亮了 ${hit.lights}", fontSize = 11.sp, color = TextSecondary)
                            if (hit.time.isNotEmpty()) {
                                Text(hit.time, fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 等价 shared HupuScraper.searchPosts(GENERAL)：m.hupu.com/api/v2/search2，
 * 解析 data.result.data[]，字段与 shared SearchParser.posts 一致。
 * Mac 版用「最热」排序（bbs 网页搜索），桌面无 HupuScraper 入参，
 * 这里用综合排序的移动接口，结果集相同、排序略有差异。
 */
private fun mxFetchDiscussion(awayName: String, homeName: String): List<MxDiscussionPost> {
    val query = mxEncode("$awayName $homeName")
    val body = mxHttpGet(
        "https://m.hupu.com/api/v2/search2?keyword=$query&puid=0&type=posts&topicId=0&page=1",
        referer = "https://m.hupu.com/"
    )
    val root = mxParseJson(body) ?: return emptyList()
    val result = root.mxChild("data")?.mxChild("result") ?: return emptyList()
    return result.mxObjects("data").mapNotNull { row ->
        val tid = row.mxLong("id")?.takeIf { it > 0 }?.toString() ?: return@mapNotNull null
        val title = mxStripHtml(row.mxStr("title"))
        if (title.isEmpty()) return@mapNotNull null
        MxDiscussionPost(
            tid = tid,
            title = title,
            username = mxStripHtml(row.mxStr("username")),
            replies = row.mxInt("replies") ?: 0,
            lights = row.mxInt("lights") ?: 0,
            time = row.mxStr("addTimeDisplay")
        )
    }.distinctBy { it.tid }
}

// ── 单人评分弹窗：五星打分（每星 2 分）+ 评分分布 + 评论（Mac 版 ScoreItemView）─

@Composable
fun ScoreItemDialog(matchScraper: HupuMatchScraper, item: ScoredItem, onClose: () -> Unit) {
    var detail by remember(item.bizType, item.bizNo) {
        mutableStateOf<com.hupux.data.model.ScoreItemDetail?>(null)
    }
    var comments by remember(item.bizType, item.bizNo) { mutableStateOf<List<ScoreComment>>(emptyList()) }
    var lightingIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var cursor by remember(item.bizType, item.bizNo) { mutableStateOf(0L) }
    var hasMore by remember(item.bizType, item.bizNo) { mutableStateOf(false) }
    var loading by remember(item.bizType, item.bizNo) { mutableStateOf(true) }
    var loadingMore by remember(item.bizType, item.bizNo) { mutableStateOf(false) }
    var error by remember(item.bizType, item.bizNo) { mutableStateOf<String?>(null) }
    var reloadKey by remember(item.bizType, item.bizNo) { mutableStateOf(0) }
    var notice by remember(item.bizType, item.bizNo) { mutableStateOf<String?>(null) }
    var draft by remember(item.bizType, item.bizNo) { mutableStateOf("") }
    var scoring by remember(item.bizType, item.bizNo) { mutableStateOf(false) }
    var publishing by remember(item.bizType, item.bizNo) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun loadComments(reset: Boolean) {
        if (!reset && (!hasMore || loadingMore)) return
        loadingMore = true
        try {
            var hottest: List<ScoreComment> = emptyList()
            if (reset) {
                hottest = withContext(Dispatchers.IO) {
                    runCatching {
                        matchScraper.fetchHottestComments(item.bizType, item.bizNo)
                    }.getOrDefault(emptyList())
                }
            }
            val page = withContext(Dispatchers.IO) {
                runCatching {
                    matchScraper.fetchComments(
                        item.bizType, item.bizNo, if (reset) 0L else cursor
                    )
                }.getOrNull()
            }
            if (page != null) {
                comments = if (reset) {
                    val top = hottest.map { it.commentId }.toSet()
                    hottest + page.comments.filter { !top.contains(it.commentId) }
                } else {
                    val existing = comments.map { it.commentId }.toSet()
                    comments + page.comments.filter { !existing.contains(it.commentId) }
                }
                cursor = page.cursor
                hasMore = page.hasMore
            }
        } finally {
            loadingMore = false
        }
    }

    suspend fun refreshDetail() {
        val refreshed = withContext(Dispatchers.IO) {
            runCatching { matchScraper.fetchItemDetail(item.bizType, item.bizNo) }.getOrNull()
        }
        if (refreshed != null) detail = refreshed
    }

    LaunchedEffect(item.bizType, item.bizNo, reloadKey) {
        loading = true
        error = null
        try {
            detail = withContext(Dispatchers.IO) {
                matchScraper.fetchItemDetail(item.bizType, item.bizNo)
            }
            loadComments(reset = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "加载失败"
        }
        loading = false
    }

    Dialog(onDismissRequest = onClose) {
        Surface(
            shape = RoundedCornerShape(14.dp), color = CardBg,
            modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                .fillMaxHeight(0.9f)
        ) {
            Column(Modifier.fillMaxSize()) {
                // 弹窗顶行 44 + 关闭钮（Mac 版 sheet 顶栏）
                Row(
                    Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        detail?.name?.ifEmpty { item.name } ?: item.name,
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClose) { Text("关闭") }
                }
                HorizontalDivider(thickness = 0.5.dp, color = DividerColor)

                val d = detail
                when {
                    loading && d == null -> MxLoadingError()
                    error != null && d == null -> MxLoadingError(error) { reloadKey++ }
                    d == null -> MxLoadingError()
                    else -> {
                        LazyColumn(
                            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            contentPadding = PaddingValues(vertical = 20.dp)
                        ) {
                            item(key = "header") { MxScoreItemHeader(d, item) }
                            item(key = "rating") {
                                MxRatingSection(
                                    detail = d,
                                    scoring = scoring,
                                    notice = notice,
                                    onScore = { stars ->
                                        if (!scoring) {
                                            scoring = true
                                            scope.launch {
                                                try {
                                                    val err = withContext(Dispatchers.IO) {
                                                        matchScraper.saveScore(
                                                            item.bizType, item.bizNo, stars * 2
                                                        )
                                                    }
                                                    notice = err ?: "已打 ${stars * 2} 分"
                                                    if (err == null) refreshDetail()
                                                } catch (e: CancellationException) {
                                                    throw e
                                                } catch (e: Exception) {
                                                    notice = "打分失败：${e.message ?: "请重试"}"
                                                }
                                                scoring = false
                                            }
                                        }
                                    },
                                    onCancel = {
                                        if (!scoring) {
                                            scoring = true
                                            scope.launch {
                                                try {
                                                    val err = withContext(Dispatchers.IO) {
                                                        matchScraper.deleteScore(
                                                            item.bizType, item.bizNo
                                                        )
                                                    }
                                                    notice = err ?: "已取消评分"
                                                    if (err == null) refreshDetail()
                                                } catch (e: CancellationException) {
                                                    throw e
                                                } catch (e: Exception) {
                                                    notice = "取消评分失败：${e.message ?: "请重试"}"
                                                }
                                                scoring = false
                                            }
                                        }
                                    }
                                )
                            }
                            item(key = "distribution") {
                                MxScoreDistribution(comments)
                            }
                            item(key = "comments-title") {
                                MxSectionHeader(
                                    "评论",
                                    subtitle = if (comments.isEmpty()) "" else "热门评论在前"
                                )
                            }
                            if (comments.isEmpty() && !loadingMore) {
                                item(key = "comments-empty") {
                                    Text(
                                        "暂无评论，来抢沙发", fontSize = 13.sp,
                                        color = TextSecondary, textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                            .padding(vertical = 18.dp)
                                    )
                                }
                            }
                            itemsIndexed(
                                comments,
                                key = { index, c -> "c-$index-${c.commentId}" }
                            ) { index, comment ->
                                MxCommentCard(
                                    comment = comment,
                                    alternate = index % 2 == 1,
                                    isHot = index < 3 && comment.lightCount > 0,
                                    onLight = light@{ 
                                        if (comment.commentId in lightingIds) return@light
                                        lightingIds = lightingIds + comment.commentId
                                        scope.launch {
                                            val on = !comment.hasLight
                                            val err = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    matchScraper.lightComment(
                                                        comment.subjectId, comment.commentId, on
                                                    )
                                                }.getOrElse { it.message }
                                            }
                                            if (err == null) {
                                                comments = comments.map {
                                                    if (it.commentId == comment.commentId) {
                                                        it.copy(
                                                            hasLight = on,
                                                            lightCount = it.lightCount +
                                                                if (on) 1 else -1
                                                        )
                                                    } else it
                                                }
                                            } else {
                                                notice = err
                                            }
                                            lightingIds = lightingIds - comment.commentId
                                        }
                                    }
                                )
                            }
                            if (hasMore) {
                                item(key = "comments-more") {
                                    Box(
                                        Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        OutlinedButton(
                                            enabled = !loadingMore,
                                            onClick = {
                                                scope.launch { loadComments(reset = false) }
                                            }
                                        ) {
                                            Text(if (loadingMore) "加载中…" else "加载更多评论")
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = DividerColor)
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            notice?.let {
                                Text(it, fontSize = 12.sp, color = HupuRed)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedTextField(
                                    value = draft,
                                    onValueChange = { draft = it },
                                    placeholder = {
                                        Text(
                                            if (!d.canComment) "该对象暂不可评论"
                                            else "写下你的评价…"
                                        )
                                    },
                                    enabled = d.canComment && !publishing,
                                    maxLines = 4,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    enabled = !publishing && d.canComment &&
                                        draft.trim().isNotEmpty(),
                                    onClick = {
                                        val content = draft.trim()
                                        publishing = true
                                        scope.launch {
                                            try {
                                                val err = withContext(Dispatchers.IO) {
                                                    matchScraper.publishComment(
                                                        item.bizType, item.bizNo, content
                                                    )
                                                }
                                                if (err == null) {
                                                    draft = ""
                                                    notice = "已发布"
                                                    refreshDetail()
                                                    loadComments(reset = true)
                                                } else {
                                                    // 失败保留草稿
                                                    notice = err
                                                }
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                notice = "发布失败，草稿已保留：${e.message ?: "请重试"}"
                                            }
                                            publishing = false
                                        }
                                    }
                                ) {
                                    Text(if (publishing) "发布中…" else "发布")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MxScoreItemHeader(
    detail: com.hupux.data.model.ScoreItemDetail,
    item: ScoredItem
) {
    MxCard(Modifier.fillMaxWidth(), corner = 16) {
        Row(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Box(
                    Modifier.size(88.dp).clip(CircleShape)
                        .background(TextSecondary.copy(alpha = 0.12f))
                        .border(2.dp, HupuRed.copy(alpha = 0.55f), CircleShape)
                ) {
                    val avatar = detail.avatar.ifEmpty { item.avatar }
                    if (avatar.isNotEmpty()) {
                        AsyncImage(
                            model = avatar, contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                if (detail.teamLogo.isNotEmpty()) {
                    Box(Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp)) {
                        MxLogo(detail.teamLogo, size = 32, corner = 16)
                    }
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        detail.name.ifEmpty { item.name }, fontSize = 22.sp,
                        fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1
                    )
                    val label = detail.label.ifEmpty { item.label }
                    if (label.isNotEmpty()) {
                        Text(
                            label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            color = MxOrange, maxLines = 1,
                            modifier = Modifier.clip(RoundedCornerShape(50))
                                .background(MxOrange.copy(alpha = 0.16f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                val stats = detail.stats.ifEmpty { item.stats }
                if (stats.isNotEmpty()) {
                    Text(
                        stats, fontSize = 13.sp, color = TextSecondary,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        "★ ${detail.scoreCount} 人评分", fontSize = 12.sp,
                        color = TextSecondary
                    )
                    Text(
                        "💬 ${detail.commentCount} 条评论", fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(
                Modifier.clip(RoundedCornerShape(14.dp))
                    .background(HupuRed.copy(alpha = 0.07f))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    mxFmt1(detail.scoreAvg), fontSize = 44.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (detail.scoreAvg >= 9) HupuRed else TextPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    (1..5).forEach { star ->
                        Text(
                            if (star * 2 <= detail.scoreAvg + 0.5) "★" else "☆",
                            fontSize = 12.sp, color = MxOrange
                        )
                    }
                }
                Text("平均分", fontSize = 11.sp, color = TextSecondary)
            }
        }
    }
}

/** 五星打分：每星 2 分，接口 10 分制。 */
@Composable
private fun MxRatingSection(
    detail: com.hupux.data.model.ScoreItemDetail,
    scoring: Boolean,
    notice: String?,
    onScore: (Int) -> Unit,
    onCancel: () -> Unit
) {
    val shownStars = detail.myScore / 2
    MxCard(Modifier.fillMaxWidth(), corner = 16) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MxSectionHeader(
                title = if (detail.myScore > 0) "我的评分 ${detail.myScore} 分" else "给 TA 打分",
                subtitle = if (!detail.canScore) "该对象暂不可评分" else ""
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..5).forEach { star ->
                        Text(
                            if (star <= shownStars) "★" else "☆",
                            fontSize = 30.sp,
                            color = if (star <= shownStars) MxOrange
                            else TextSecondary.copy(alpha = 0.45f),
                            modifier = Modifier.clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = detail.canScore && !scoring) {
                                    onScore(star)
                                }
                                .padding(horizontal = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    if (shownStars > 0) "${shownStars * 2} 分" else "点星星打分",
                    fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    color = if (shownStars > 0) MxOrange else TextSecondary
                )
                Spacer(Modifier.weight(1f))
                if (detail.myScore > 0) {
                    OutlinedButton(
                        onClick = onCancel,
                        enabled = detail.canScore && !scoring
                    ) { Text("取消评分") }
                }
            }
            if (notice != null) {
                Text(notice, fontSize = 12.sp, color = HupuRed)
            }
        }
    }
}

/** 评分分布（按已加载评论的打分统计，10 分制分档，Mac 版同逻辑）。 */
@Composable
private fun MxScoreDistribution(comments: List<ScoreComment>) {
    val scored = comments.map { it.score }.filter { it > 0 }
    if (scored.size < 5) return
    val buckets = listOf(
        "9-10 分" to scored.count { it >= 9 },
        "7-8 分" to scored.count { it in 7..8 },
        "5-6 分" to scored.count { it in 5..6 },
        "3-4 分" to scored.count { it in 3..4 },
        "1-2 分" to scored.count { it <= 2 }
    )
    val maxCount = maxOf(buckets.maxOf { it.second }, 1)
    MxCard(Modifier.fillMaxWidth(), corner = 16) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MxSectionHeader("评分分布", subtitle = "按已加载评论统计")
            buckets.forEach { (label, count) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        label, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                        color = TextPrimary, textAlign = TextAlign.End,
                        modifier = Modifier.width(56.dp)
                    )
                    Canvas(Modifier.weight(1f).height(12.dp)) {
                        val radius = size.height / 2
                        drawRoundRect(
                            color = Color.Gray.copy(alpha = 0.12f),
                            size = size,
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius)
                        )
                        val filled = size.width * count / maxCount
                        if (filled > 0) {
                            drawRoundRect(
                                color = HupuRed.copy(alpha = 0.85f),
                                size = Size(filled, size.height),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius)
                            )
                        }
                    }
                    Text(
                        "$count", fontSize = 12.sp, color = TextSecondary,
                        modifier = Modifier.width(40.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MxCommentCard(
    comment: ScoreComment,
    alternate: Boolean,
    isHot: Boolean,
    onLight: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(TextSecondary.copy(alpha = if (alternate) 0.10f else 0.045f))
            .border(1.dp, TextSecondary.copy(alpha = 0.20f), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MxAvatar(comment.userHead, size = 38)
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    comment.userName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = TextPrimary, maxLines = 1
                )
                if (comment.score > 0) {
                    Text(
                        "★ ${comment.score} 分", fontSize = 11.sp,
                        fontWeight = FontWeight.Bold, color = MxOrange,
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .background(MxOrange.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (isHot) {
                    Text(
                        "热门", fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .background(HupuRed)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                // 点亮/取消点亮（Mac 版只展示计数，桌面接 shared lightComment）
                Text(
                    "👍 ${comment.lightCount}", fontSize = 12.sp,
                    color = if (comment.hasLight) HupuRed
                    else HupuRed.copy(alpha = 0.85f),
                    modifier = Modifier.clip(RoundedCornerShape(6.dp))
                        .clickable { onLight() }.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
            SelectionContainer {
                Text(comment.content, fontSize = 15.sp, color = TextPrimary, lineHeight = 22.sp)
            }
            if (comment.images.isNotEmpty()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    comment.images.forEach { image ->
                        AsyncImage(
                            model = image, contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(96.dp).clip(RoundedCornerShape(8.dp))
                                .background(TextSecondary.copy(alpha = 0.12f))
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (comment.date.isNotEmpty()) {
                    Text(comment.date, fontSize = 12.sp, color = TextSecondary)
                }
                if (comment.ipLocation.isNotEmpty()) {
                    Text(comment.ipLocation, fontSize = 12.sp, color = TextSecondary)
                }
                if (comment.subCommentCount > 0) {
                    Text(
                        "${comment.subCommentCount} 条回复", fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}
