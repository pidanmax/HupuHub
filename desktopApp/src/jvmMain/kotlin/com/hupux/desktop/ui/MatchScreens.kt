package com.hupux.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.hupux.data.model.MatchDetailData
import com.hupux.data.model.MatchItem
import com.hupux.data.model.MatchSchedule
import com.hupux.data.model.ScoreComment
import com.hupux.data.model.ScoredItem
import com.hupux.data.scraper.HupuMatchScraper
import com.hupux.data.scraper.MatchTag
import com.hupux.desktop.ui.theme.AppBg
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import com.hupux.desktop.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ── 评分页：赛事分区 + 全量赛程（与 Mac 版对齐，打开定位锚点/最近比赛日）──

@Composable
fun ScoreScreen(matchScraper: HupuMatchScraper, onMatchClick: (MatchItem) -> Unit) {
    var tag by remember { mutableStateOf(MatchTag.NBA) }
    var schedule by remember { mutableStateOf<MatchSchedule?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    val listState = rememberLazyListState()

    LaunchedEffect(tag, reloadKey) {
        loading = true; error = null
        try {
            schedule = withContext(Dispatchers.IO) { matchScraper.fetchSchedule(tag) }
        } catch (e: Exception) {
            error = e.message ?: "加载失败"
        }
        loading = false
    }

    // 打开定位：锚点比赛所在日期组，否则最近一个有比赛的日期
    LaunchedEffect(schedule) {
        val days = schedule?.days ?: return@LaunchedEffect
        if (days.isEmpty()) return@LaunchedEffect
        val anchor = schedule?.anchorMatchId.orEmpty()
        var index = days.indexOfFirst { day -> day.matches.any { it.matchId == anchor } }
        if (index < 0) {
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
            index = days.indexOfFirst { it.date >= today }
            if (index < 0) index = days.lastIndex
        }
        // 每组 = 1 个日期头 + N 场比赛，换算成 LazyColumn 下标
        var flat = 0
        for (i in 0 until index) flat += 1 + days[i].matches.size
        runCatching { listState.scrollToItem(flat) }
    }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        LazyRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(MatchTag.entries) { t ->
                val selected = t == tag
                Surface(
                    onClick = { tag = t },
                    shape = RoundedCornerShape(20.dp),
                    color = if (selected) HupuRed else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.height(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text(t.label,
                            color = if (selected) Color.White
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 14.sp)
                    }
                }
            }
        }

        Box(Modifier.fillMaxSize()) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                error != null -> Column(Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("加载失败：$error", color = TextSecondary)
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = { reloadKey++ }) { Text("重试") }
                }
                schedule == null || schedule!!.days.isEmpty() ->
                    Text("暂无赛程", Modifier.align(Alignment.Center), color = TextSecondary)
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    schedule!!.days.forEach { day ->
                        item(key = "day-${day.date}") {
                            Text(day.label, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                                color = if (day.isToday) HupuRed else TextPrimary,
                                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                        }
                        items(day.matches, key = { it.matchId }) { match ->
                            MatchCard(match) { onMatchClick(match) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MatchCard(match: MatchItem, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(match.competition, fontSize = 12.sp, color = TextTertiary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f))
                Text(
                    when {
                        match.isLive -> "直播中"
                        match.statusDesc.isNotEmpty() -> match.statusDesc
                        match.startTimeMillis > 0 ->
                            SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
                                .format(Date(match.startTimeMillis))
                        else -> ""
                    },
                    fontSize = 12.sp,
                    color = if (match.isLive) HupuRed else TextTertiary,
                    fontWeight = if (match.isLive) FontWeight.Bold else FontWeight.Normal
                )
            }
            Spacer(Modifier.height(8.dp))
            match.sides.forEach { side ->
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 3.dp)) {
                    AsyncImage(model = side.logo, contentDescription = null,
                        modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(side.name, fontSize = 15.sp, color = TextPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f))
                    if (side.seriesScore.isNotEmpty()) {
                        Text(side.seriesScore, fontSize = 13.sp, color = TextTertiary)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(side.score, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        color = TextPrimary)
                }
            }
            if (match.topScoreName.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(thickness = 0.5.dp)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("评分", fontSize = 11.sp, color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp))
                            .background(HupuRed)
                            .padding(horizontal = 5.dp, vertical = 2.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("${match.topScoreName} ${match.topScoreNum}",
                        fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                    if (match.topScoreComment.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Text(match.topScoreComment, fontSize = 12.sp, color = TextSecondary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

// ── 比赛详情：战报 / 虎扑评分 / 统计 三标签（无数据标签隐藏）──

@Composable
fun MatchDetailScreen(matchScraper: HupuMatchScraper, match: MatchItem) {
    var detail by remember { mutableStateOf<MatchDetailData?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var tab by remember { mutableStateOf(0) }
    var scoreItem by remember { mutableStateOf<ScoredItem?>(null) }

    LaunchedEffect(match.matchId, reloadKey) {
        loading = true; error = null
        try {
            detail = withContext(Dispatchers.IO) { matchScraper.fetchMatchDetail(match) }
        } catch (e: Exception) {
            error = e.message ?: "加载失败"
        }
        loading = false
    }

    Box(Modifier.fillMaxSize().background(AppBg)) {
        when {
            loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            error != null -> Column(Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("加载失败：$error", color = TextSecondary)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { reloadKey++ }) { Text("重试") }
            }
            detail != null -> {
                val d = detail!!
                val tabs = mutableListOf<String>()
                if (d.hasBattleReport) tabs.add("战报")
                if (d.scoreBoard != null && d.scoreBoard!!.items.isNotEmpty()) tabs.add("虎扑评分")
                if (d.hasStatsTab) tabs.add("统计")
                if (tabs.isEmpty()) tabs.add("虎扑评分")
                if (tab >= tabs.size) tab = 0

                Column(Modifier.fillMaxSize()) {
                    // 比赛头
                    Surface(color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(listOf(d.competition, d.stageDesc, d.matchTime)
                                .filter { it.isNotEmpty() }.joinToString(" · "),
                                fontSize = 12.sp, color = TextTertiary)
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()) {
                                TeamHead(d.awayName, d.awayLogo, Modifier.weight(1f))
                                Text(
                                    if (d.awayScore.isEmpty() && d.homeScore.isEmpty()) "VS"
                                    else "${d.awayScore} - ${d.homeScore}",
                                    fontSize = 28.sp, fontWeight = FontWeight.ExtraBold,
                                    color = TextPrimary)
                                TeamHead(d.homeName, d.homeLogo, Modifier.weight(1f))
                            }
                            if (d.statusDesc.isNotEmpty() || d.raterText.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text(listOf(d.statusDesc, d.raterText)
                                    .filter { it.isNotEmpty() }.joinToString(" · "),
                                    fontSize = 12.sp, color = TextSecondary)
                            }
                            d.quarterScore?.let { q ->
                                Spacer(Modifier.height(10.dp))
                                QuarterTable(q.labels, q.awayScores, q.homeScores, d.awayName, d.homeName)
                            }
                        }
                    }
                    // 标签栏
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        tabs.forEachIndexed { idx, label ->
                            val selected = tab == idx
                            Surface(onClick = { tab = idx },
                                shape = RoundedCornerShape(20.dp),
                                color = if (selected) HupuRed
                                        else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.height(34.dp)) {
                                Box(contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 18.dp)) {
                                    Text(label,
                                        color = if (selected) Color.White
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = if (selected) FontWeight.Bold
                                                     else FontWeight.Normal,
                                        fontSize = 14.sp)
                                }
                            }
                        }
                    }
                    when (tabs[tab]) {
                        "战报" -> BattleReportTab(d)
                        "统计" -> StatsTab(d) { bizType, bizNo, name ->
                            scoreItem = ScoredItem(bizType, bizNo, name, "", "", 0.0, 0, 0, "", "")
                        }
                        else -> ScoreBoardTab(d) { scoreItem = it }
                    }
                }
            }
        }
    }

    scoreItem?.let { item ->
        ScoreItemDialog(matchScraper, item) { scoreItem = null }
    }
}

@Composable
private fun TeamHead(name: String, logo: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(model = logo, contentDescription = null, modifier = Modifier.size(52.dp))
        Spacer(Modifier.height(6.dp))
        Text(name, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = TextPrimary,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun QuarterTable(labels: List<String>, away: List<String>, home: List<String>,
                         awayName: String, homeName: String) {
    Column(Modifier.fillMaxWidth()) {
        listOf(awayName to away, homeName to home).forEach { (name, scores) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontSize = 12.sp, color = TextSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(90.dp))
                scores.forEachIndexed { i, s ->
                    Text(s, fontSize = 12.sp, color = TextPrimary,
                        fontWeight = if (i == scores.lastIndex) FontWeight.Bold
                                     else FontWeight.Normal,
                        modifier = Modifier.weight(1f))
                }
            }
        }
        if (labels.isNotEmpty()) {
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(90.dp))
                labels.forEach { Text(it, fontSize = 11.sp, color = TextTertiary,
                    modifier = Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun BattleReportTab(d: MatchDetailData) {
    val report = d.battleReport
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 16.dp)) {
        if (report != null && report.summary.isNotEmpty()) {
            item {
                Surface(shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(report.summary, fontSize = 14.sp, color = TextPrimary,
                        lineHeight = 22.sp, modifier = Modifier.padding(14.dp))
                }
            }
        }
        items(report?.events ?: emptyList()) { ev ->
            Surface(shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row {
                        if (ev.time.isNotEmpty()) {
                            Text(ev.time, fontSize = 12.sp, color = HupuRed,
                                fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(ev.title, fontSize = 14.sp, color = TextPrimary,
                            lineHeight = 21.sp, modifier = Modifier.weight(1f))
                    }
                    ev.gifs.firstOrNull()?.let { gif ->
                        Spacer(Modifier.height(8.dp))
                        AsyncImage(model = gif, contentDescription = null,
                            modifier = Modifier.fillMaxWidth().height(220.dp)
                                .clip(RoundedCornerShape(10.dp)))
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreBoardTab(d: MatchDetailData, onItemClick: (ScoredItem) -> Unit) {
    val board = d.scoreBoard
    if (board == null || board.items.isEmpty()) {
        Box(Modifier.fillMaxSize()) {
            Text("暂无评分数据", Modifier.align(Alignment.Center), color = TextSecondary)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 16.dp)) {
        if (board.raterText.isNotEmpty()) {
            item { Text(board.raterText, fontSize = 12.sp, color = TextTertiary) }
        }
        items(board.items) { item ->
            Surface(
                modifier = Modifier.fillMaxWidth()
                    .clickable(enabled = item.bizType.isNotEmpty()) { onItemClick(item) },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(model = item.avatar, contentDescription = null,
                        modifier = Modifier.size(48.dp).clip(CircleShape))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(item.name, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                                color = TextPrimary)
                            if (item.label.isNotEmpty()) {
                                Spacer(Modifier.width(8.dp))
                                Text(item.label, fontSize = 11.sp, color = HupuRed,
                                    modifier = Modifier.clip(RoundedCornerShape(4.dp))
                                        .background(HupuRed.copy(alpha = 0.08f))
                                        .padding(horizontal = 5.dp, vertical = 2.dp))
                            }
                        }
                        if (item.stats.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text(item.stats, fontSize = 12.sp, color = TextSecondary,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (item.hotComment.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("“${item.hotComment}”", fontSize = 12.sp, color = TextTertiary,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(String.format(Locale.CHINA, "%.1f", item.score),
                            fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = HupuRed)
                        Text("${item.scoreCount}人评", fontSize = 11.sp, color = TextTertiary)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsTab(d: MatchDetailData, onPlayerClick: (String, String, String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 16.dp)) {
        if (d.teamStats.isNotEmpty()) {
            item { SectionTitle("球队统计") }
            items(d.teamStats) { stat ->
                Surface(shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(stat.away, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                            color = TextPrimary, modifier = Modifier.weight(1f))
                        Text(stat.name, fontSize = 12.sp, color = TextSecondary)
                        Text(stat.home, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                            color = TextPrimary, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        listOf(d.awayName to d.awayBoxScore, d.homeName to d.homeBoxScore)
            .filter { it.second.isNotEmpty() }
            .forEach { (teamName, players) ->
                item { SectionTitle("$teamName 球员数据") }
                items(players) { p ->
                    Surface(
                        modifier = Modifier.fillMaxWidth()
                            .clickable(enabled = p.hasScorePage) {
                                onPlayerClick(p.scoreBizType, p.scoreBizNo, p.name)
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
                        Row(Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(model = p.avatar, contentDescription = null,
                                modifier = Modifier.size(40.dp).clip(CircleShape))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name + if (p.starter) " · 首发" else "",
                                    fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                    color = TextPrimary)
                                Text("${p.mins} · 投篮${p.fg} 三分${p.threePt} 罚球${p.ft} +/-${p.plusMinus}",
                                    fontSize = 12.sp, color = TextSecondary,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text("${p.pts}分 ${p.reb}板 ${p.ast}助",
                                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        }
                    }
                }
            }
        listOfNotNull(d.awayLineup, d.homeLineup).forEach { lineup ->
            item { SectionTitle("${lineup.teamName} 阵容 ${lineup.formation}") }
            items(lineup.starters + lineup.subs) { p ->
                Surface(
                    modifier = Modifier.fillMaxWidth()
                        .clickable(enabled = p.scoreBizType.isNotEmpty()) {
                            onPlayerClick(p.scoreBizType, p.scoreBizNo, p.name)
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(model = p.avatar, contentDescription = null,
                            modifier = Modifier.size(40.dp).clip(CircleShape))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                color = TextPrimary)
                            Text(listOf(p.position, p.events.joinToString(" "))
                                .filter { it.isNotEmpty() }.joinToString(" · "),
                                fontSize = 12.sp, color = TextSecondary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (p.rating.isNotEmpty()) {
                            Text(p.rating, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                color = HupuRed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Row(Modifier.padding(top = 12.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(16.dp)
            .clip(RoundedCornerShape(2.dp)).background(HupuRed))
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
    }
}

// ── 单人评分弹窗：五星打分（每星 2 分）+ 评论分页 + 发评论 ──

@Composable
fun ScoreItemDialog(matchScraper: HupuMatchScraper, item: ScoredItem, onClose: () -> Unit) {
    var detail by remember { mutableStateOf<com.hupux.data.model.ScoreItemDetail?>(null) }
    var comments by remember { mutableStateOf<List<ScoreComment>>(emptyList()) }
    var cursor by remember { mutableStateOf(0L) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var myStars by remember { mutableStateOf(0) }
    var draft by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(item.bizType, item.bizNo) {
        loading = true
        try {
            detail = withContext(Dispatchers.IO) {
                matchScraper.fetchItemDetail(item.bizType, item.bizNo)
            }
            myStars = ((detail?.myScore ?: 0) + 1) / 2
            val page = withContext(Dispatchers.IO) {
                matchScraper.fetchComments(item.bizType, item.bizNo)
            }
            comments = page.comments; cursor = page.cursor; hasMore = page.hasMore
        } catch (e: Exception) {
            notice = e.message ?: "加载失败"
        }
        loading = false
    }

    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.width(560.dp).fillMaxHeight(0.85f)) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(model = detail?.avatar ?: item.avatar,
                        contentDescription = null,
                        modifier = Modifier.size(52.dp).clip(CircleShape))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(detail?.name?.ifEmpty { item.name } ?: item.name,
                            fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        val stats = detail?.stats?.ifEmpty { item.stats } ?: item.stats
                        if (stats.isNotEmpty()) {
                            Text(stats, fontSize = 12.sp, color = TextSecondary,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(String.format(Locale.CHINA, "%.1f",
                            detail?.scoreAvg ?: item.score),
                            fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = HupuRed)
                        Text("${detail?.scoreCount ?: item.scoreCount}人评",
                            fontSize = 11.sp, color = TextTertiary)
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = onClose) { Text("关闭") }
                }
                HorizontalDivider(thickness = 0.5.dp)
                // 五星打分
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("我的评分", fontSize = 13.sp, color = TextSecondary)
                    Spacer(Modifier.width(12.dp))
                    (1..5).forEach { star ->
                        Text(if (star <= myStars) "★" else "☆",
                            fontSize = 26.sp,
                            color = if (star <= myStars) Color(0xFFFF9500) else TextTertiary,
                            modifier = Modifier.clickable {
                                myStars = star
                                scope.launch {
                                    val err = withContext(Dispatchers.IO) {
                                        runCatching {
                                            matchScraper.saveScore(item.bizType, item.bizNo, star * 2)
                                        }.getOrElse { it.message }
                                    }
                                    notice = err ?: "打分成功"
                                }
                            }.padding(horizontal = 2.dp))
                    }
                    if (myStars > 0) {
                        Spacer(Modifier.width(10.dp))
                        TextButton(onClick = {
                            scope.launch {
                                val err = withContext(Dispatchers.IO) {
                                    runCatching {
                                        matchScraper.deleteScore(item.bizType, item.bizNo)
                                    }.getOrElse { it.message }
                                }
                                if (err == null) myStars = 0
                                notice = err ?: "已取消打分"
                            }
                        }) { Text("取消打分") }
                    }
                }
                notice?.let {
                    Text(it, fontSize = 12.sp, color = HupuRed,
                        modifier = Modifier.padding(horizontal = 16.dp))
                }
                // 评论列表
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (loading) {
                        CircularProgressIndicator(Modifier.align(Alignment.Center))
                    } else {
                        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(vertical = 10.dp)) {
                            items(comments) { c ->
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        AsyncImage(model = c.userHead, contentDescription = null,
                                            modifier = Modifier.size(30.dp).clip(CircleShape))
                                        Spacer(Modifier.width(8.dp))
                                        Text(c.userName, fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium, color = TextPrimary)
                                        if (c.score > 0) {
                                            Spacer(Modifier.width(8.dp))
                                            Text("★".repeat((c.score + 1) / 2),
                                                fontSize = 12.sp, color = Color(0xFFFF9500))
                                        }
                                        Spacer(Modifier.weight(1f))
                                        Text("亮了 ${c.lightCount}", fontSize = 11.sp,
                                            color = TextTertiary)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(c.content, fontSize = 14.sp, color = TextPrimary,
                                        lineHeight = 21.sp)
                                    if (c.date.isNotEmpty()) {
                                        Text(c.date, fontSize = 11.sp, color = TextTertiary)
                                    }
                                }
                            }
                            if (hasMore) {
                                item {
                                    Box(Modifier.fillMaxWidth(), Alignment.Center) {
                                        OutlinedButton(onClick = {
                                            scope.launch {
                                                val page = withContext(Dispatchers.IO) {
                                                    runCatching {
                                                        matchScraper.fetchComments(
                                                            item.bizType, item.bizNo, cursor)
                                                    }.getOrNull()
                                                }
                                                if (page != null) {
                                                    comments = comments + page.comments
                                                    cursor = page.cursor
                                                    hasMore = page.hasMore
                                                }
                                            }
                                        }) { Text("加载更多评论") }
                                    }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp)
                Row(Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = draft, onValueChange = { draft = it },
                        placeholder = { Text("写下你的评论…") },
                        modifier = Modifier.weight(1f), maxLines = 3)
                    Spacer(Modifier.width(10.dp))
                    Button(
                        enabled = draft.isNotBlank(),
                        onClick = {
                            val text = draft.trim()
                            scope.launch {
                                val err = withContext(Dispatchers.IO) {
                                    runCatching {
                                        matchScraper.publishComment(item.bizType, item.bizNo, text)
                                    }.getOrElse { it.message }
                                }
                                if (err == null) {
                                    draft = ""
                                    notice = "评论已发布"
                                    val page = withContext(Dispatchers.IO) {
                                        runCatching {
                                            matchScraper.fetchComments(item.bizType, item.bizNo)
                                        }.getOrNull()
                                    }
                                    if (page != null) {
                                        comments = page.comments
                                        cursor = page.cursor; hasMore = page.hasMore
                                    }
                                } else notice = err
                            }
                        }) { Text("发布") }
                }
            }
        }
    }
}
