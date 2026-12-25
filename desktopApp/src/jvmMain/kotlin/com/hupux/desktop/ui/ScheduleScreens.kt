package com.hupux.desktop.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.hupux.data.model.MatchDay
import com.hupux.data.model.MatchItem
import com.hupux.data.scraper.HupuMatchScraper
import com.hupux.data.scraper.MatchTag
import com.hupux.desktop.ui.theme.AppBg
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * 赛程相关界面（对齐 Mac 版 HomeView.swift 的 HomeScheduleStrip / ScheduleListView）：
 * 首页频道顶部赛程条 + 点标题进入的完整赛程页。
 * 数据走 shared 已有 HupuMatchScraper.fetchSchedule(MatchTag)。
 */

/** businessId 对应的赛程分区；英雄联盟合并 LOL/LPL/LCK，避免只看到一部分。 */
private fun scheduleTagsFor(businessId: String): List<MatchTag> =
    if (businessId == "lol") {
        listOf(MatchTag.LOL, MatchTag.LPL, MatchTag.LCK)
    } else {
        MatchTag.entries.filter { it.businessId == businessId }
    }

/** 拉取并按日期合并多分区赛程（按 matchId 去重），全量返回。 */
private suspend fun fetchMergedSchedule(
    matchScraper: HupuMatchScraper,
    businessId: String
): List<MatchDay> {
    val byDate = linkedMapOf<String, MatchDay>()
    val seen = mutableSetOf<String>()
    var lastError: Exception? = null
    var anySuccess = false
    for (tag in scheduleTagsFor(businessId)) {
        try {
            val schedule = matchScraper.fetchSchedule(tag)
            anySuccess = true
            for (day in schedule.days) {
                val fresh = day.matches.filter { seen.add(it.matchId) }
                if (fresh.isEmpty()) continue
                val existing = byDate[day.date]
                byDate[day.date] = if (existing != null) {
                    MatchDay(day.date, existing.label, existing.matches + fresh)
                } else {
                    MatchDay(day.date, day.label, fresh)
                }
            }
        } catch (e: Exception) {
            lastError = e
        }
    }
    if (!anySuccess && lastError != null) throw lastError
    return byDate.values.sortedBy { it.date }
}

private fun dateString(offsetDays: Int): String {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, offsetDays)
    return SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(cal.time)
}

// ── 首页赛程条 ──────────────────────────────────────────────────────────

/**
 * 频道顶部赛程条：近 30 天 + 全部未来赛程横向滑动，
 * 左键拖动 + 左右箭头，标题点击进入完整赛程页。
 * 加载中先占位骨架卡（不下跳下方列表），确无赛程才整条隐藏。
 */
@Composable
fun HomeScheduleStrip(
    tagLabel: String,
    businessId: String,
    matchScraper: HupuMatchScraper,
    onMatchClick: (MatchItem) -> Unit,
    onTitleClick: () -> Unit
) {
    var days by remember(businessId) {
        mutableStateOf(HomeContentCache.scheduleDays[businessId].orEmpty())
    }
    var loaded by remember(businessId) { mutableStateOf(days.isNotEmpty()) }
    val listState = rememberLazyListState()
    val (suppressTap, setSuppressTap) = rememberSuppressTap()
    val scope = rememberCoroutineScope()

    LaunchedEffect(businessId) {
        // 先用缓存立即渲染（切回首页零等待），再后台刷新；不清空，避免布局跳动
        val allDays = withContext(Dispatchers.IO) {
            runCatching { fetchMergedSchedule(matchScraper, businessId) }
                .getOrDefault(emptyList())
        }
        loaded = true
        if (allDays.isNotEmpty()) {
            val monthAgo = dateString(-30)
            // 近 30 天 + 全部未来赛程；休赛期无未来时显示最近 30 天
            val window = allDays.filter { it.date >= monthAgo }
            val fresh = window.ifEmpty { allDays.takeLast(30) }
            HomeContentCache.scheduleDays[businessId] = fresh
            days = fresh
        }
    }

    if (loaded && days.isEmpty()) return

    val flatMatches = remember(days) {
        days.flatMap { day -> day.matches.map { day to it } }
    }

    Column(
        Modifier.fillMaxWidth().animateContentSize()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.clip(RoundedCornerShape(6.dp))
                    .clickable { onTitleClick() }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("◎", color = HupuRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(4.dp))
                Text("赛程", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Spacer(Modifier.width(2.dp))
                Text("›", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
            }
            Spacer(Modifier.weight(1f))
            ScheduleArrowButton("‹", enabled = days.isNotEmpty()) {
                scope.launch { runCatching { listState.animateScrollBy(-3 * 230f) } }
            }
            ScheduleArrowButton("›", enabled = days.isNotEmpty()) {
                scope.launch { runCatching { listState.animateScrollBy(3 * 230f) } }
            }
        }
        LazyRow(
            state = listState,
            userScrollEnabled = false,
            modifier = Modifier.fillMaxWidth()
                .horizontalDragScroll(listState, setSuppressTap),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (flatMatches.isEmpty()) {
                // 占位骨架：与真实卡片同宽同高
                items(3) {
                    Box(
                        Modifier.size(width = 220.dp, height = 96.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            )
                    )
                }
            }
            items(flatMatches, key = { it.second.matchId }) { (day, match) ->
                ScheduleMatchCard(match, day.label) {
                    if (!suppressTap.value) onMatchClick(match)
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp)
    }
}

@Composable
private fun ScheduleArrowButton(glyph: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
        modifier = Modifier.size(28.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                glyph,
                fontSize = 16.sp,
                color = if (enabled) TextSecondary
                else TextSecondary.copy(alpha = 0.4f)
            )
        }
    }
}

@Composable
private fun ScheduleMatchCard(match: MatchItem, dayLabel: String, onClick: () -> Unit) {
    Column(
        Modifier.width(220.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .border(
                1.dp,
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HomeStatusBadge(
                text = match.statusDesc.ifEmpty { match.competition },
                color = if (match.isLive) HupuRed else TextSecondary
            )
            Text(
                dayLabel,
                fontSize = 11.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        match.sides.forEach { side ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = side.logo,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(20.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    side.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    side.score.ifEmpty { "-" },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
        }
    }
}

// ── 完整赛程页 ──────────────────────────────────────────────────────────

/**
 * 完整赛程页：官方返回的全部场次都显示，打开定位到最近比赛日
 * （今天起第一个有比赛的日期；无未来赛程时定位最后一天），只定位一次。
 */
@Composable
fun ScheduleListScreen(
    tagLabel: String,
    businessId: String,
    matchScraper: HupuMatchScraper?,
    onMatchClick: (MatchItem) -> Unit,
    onBack: () -> Unit
) {
    var days by remember(businessId) { mutableStateOf<List<MatchDay>>(emptyList()) }
    var loading by remember(businessId) { mutableStateOf(true) }
    var error by remember(businessId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(businessId) { mutableStateOf(0) }
    var didInitialScroll by remember(businessId) { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(businessId, reloadKey) {
        if (matchScraper == null) {
            loading = false
            error = "赛程服务不可用"
            return@LaunchedEffect
        }
        if (scheduleTagsFor(businessId).isEmpty()) {
            loading = false
            error = "未知赛程分区：$businessId"
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            days = withContext(Dispatchers.IO) {
                fetchMergedSchedule(matchScraper, businessId)
            }
        } catch (e: Exception) {
            if (days.isEmpty()) error = e.message ?: "加载失败"
        }
        loading = false
    }

    // 只首次定位到最近比赛日，从比赛详情返回不重置滚动位置
    LaunchedEffect(days) {
        if (didInitialScroll || days.isEmpty()) return@LaunchedEffect
        didInitialScroll = true
        val today = dateString(0)
        var index = days.indexOfFirst { it.date >= today }
        if (index < 0) index = days.lastIndex
        // 每组 = 1 个日期头 + N 场比赛，换算成 LazyColumn 下标
        var flat = 0
        for (i in 0 until index) flat += 1 + days[i].matches.size
        runCatching { listState.scrollToItem(flat) }
    }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        // 顶行统一 44 高：小返回钮 + 标题
        Row(
            Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.clip(RoundedCornerShape(6.dp))
                    .clickable { onBack() }
                    .height(28.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("‹", color = HupuRed, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(2.dp))
                Text("返回", color = HupuRed, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.width(10.dp))
            Text(
                "${tagLabel}赛程",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(1f))
        }
        HorizontalDivider(thickness = 0.5.dp)

        Box(Modifier.fillMaxSize()) {
            when {
                loading && days.isEmpty() -> HomeLoadingErrorView()
                error != null && days.isEmpty() -> HomeLoadingErrorView(
                    error = error,
                    onRetry = { reloadKey++ }
                )
                days.isEmpty() -> HomeLoadingErrorView(emptyText = "这个分区暂时没有赛程")
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    days.forEach { day ->
                        item(key = "day-${day.date}") {
                            Box(Modifier.widthIn(max = 860.dp).fillMaxWidth()) {
                                HomeSectionHeader(
                                    title = day.label,
                                    subtitle = "${day.matches.size} 场"
                                )
                            }
                        }
                        items(day.matches, key = { it.matchId }) { match ->
                            Box(Modifier.widthIn(max = 860.dp).fillMaxWidth()) {
                                ScheduleMatchRow(match) { onMatchClick(match) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleMatchRow(match: MatchItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .border(
                1.dp,
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            match.sides.forEach { side ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = side.logo,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                            )
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        side.name,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        side.score.ifEmpty { "-" },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
            }
        }
        Box(
            Modifier.width(0.5.dp).height(44.dp)
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
        Column(
            Modifier.width(110.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            HomeStatusBadge(
                text = match.statusDesc.ifEmpty { "未开始" },
                color = if (match.isLive) HupuRed else TextSecondary
            )
            if (match.competition.isNotEmpty()) {
                Text(
                    match.competition,
                    fontSize = 11.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text("›", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
    }
}
