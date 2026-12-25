package com.hupux.desktop.ui
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import com.google.gson.JsonObject
import com.hupux.data.model.MatchItem
import com.hupux.data.model.MatchSide
import com.hupux.data.scraper.HupuMatchScraper
import com.hupux.data.scraper.MatchTag
import com.hupux.desktop.ui.theme.AppBg
import com.hupux.desktop.ui.theme.CardBg
import com.hupux.desktop.ui.theme.DividerColor
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.Calendar

@Composable
internal fun MxTeamHistoryTab(
    data: MxTeamData,
    onPlayer: (String, String, List<Pair<String, String>>) -> Unit,
    onDetail: (String, String, List<Pair<String, String>>) -> Unit
) {
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        contentPadding = PaddingValues(vertical = 20.dp)
    ) {
        item(key = "records-regular") {
            MxTeamRecordSection("队史纪录（常规赛）", data.recordsRegular, data, onPlayer)
        }
        item(key = "records-playoff") {
            MxTeamRecordSection("队史纪录（季后赛）", data.recordsPlayoff, data, onPlayer)
        }
        if (data.honors.isNotEmpty()) {
            item(key = "honors") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "球队荣誉", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    data.honors.forEach { honor ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onDetail(
                                        honor.title, data.header.fullName,
                                        honor.seasons.mapIndexed { index, season ->
                                            "第 ${index + 1} 次" to season
                                        }
                                    )
                                }
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                honor.title, fontSize = 12.sp,
                                fontWeight = FontWeight.Medium, color = TextPrimary,
                                modifier = Modifier.width(160.dp)
                            )
                            Text(
                                honor.seasons.joinToString("、"), fontSize = 12.sp,
                                color = TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "›", fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        }
        if (data.retiredPlayers.isNotEmpty()) {
            item(key = "retired") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "退役球衣", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    MxTableCard {
                        Column(Modifier.horizontalScroll(rememberScrollState())) {
                            Row(
                                Modifier.height(44.dp)
                                    .background(TextSecondary.copy(alpha = 0.10f))
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Text(
                                    "号码", fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextSecondary,
                                    modifier = Modifier.width(56.dp)
                                )
                                Text(
                                    "球员", fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextSecondary,
                                    modifier = Modifier.width(150.dp)
                                )
                                MxHeaderCell("位置", 80)
                                MxHeaderCell("效力时间", 130)
                                MxHeaderCell("退役时间", 110)
                            }
                            data.retiredPlayers.forEachIndexed { index, player ->
                                Row(
                                    Modifier
                                        .background(
                                            if (index % 2 == 1)
                                                TextSecondary.copy(alpha = 0.05f)
                                            else Color.Transparent
                                        )
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Text(
                                        player.shirtNumber.ifEmpty { "-" },
                                        fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        modifier = Modifier.width(56.dp)
                                    )
                                    Text(
                                        player.playerName, fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium, color = HupuRed,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.width(150.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable {
                                                onPlayer(
                                                    player.id, player.playerName,
                                                    listOf(
                                                        "号码" to player.shirtNumber,
                                                        "位置" to player.position,
                                                        "效力时间" to player.careerTime,
                                                        "退役时间" to player.retiredTime,
                                                        "球队" to data.header.fullName
                                                    )
                                                )
                                            }
                                    )
                                    MxValueCell(player.position, 80)
                                    MxValueCell(player.careerTime, 130)
                                    MxValueCell(player.retiredTime, 110)
                                }
                                if (index < data.retiredPlayers.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 0.5.dp, color = DividerColor,
                                        modifier = Modifier.padding(start = 14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (data.recordsRegular.isEmpty() && data.honors.isEmpty() &&
            data.retiredPlayers.isEmpty()
        ) {
            item(key = "empty") {
                Text("暂无队史资料", fontSize = 13.sp, color = TextSecondary)
            }
        }
    }
}

@Composable
internal fun MxTeamRecordSection(
    title: String,
    records: List<MxTeamRecord>,
    data: MxTeamData,
    onPlayer: (String, String, List<Pair<String, String>>) -> Unit
) {
    if (records.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            records.chunked(3).forEach { rowRecords ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rowRecords.forEach { record ->
                        Row(
                            Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                .background(TextSecondary.copy(alpha = 0.06f))
                                .clickable {
                                    val rosterId = data.players
                                        .firstOrNull { it.name == record.playerName }
                                        ?.id ?: ""
                                    onPlayer(
                                        rosterId, record.playerName,
                                        listOf(
                                            "纪录" to record.chineseName,
                                            "数值" to record.value,
                                            "球队" to data.header.fullName
                                        )
                                    )
                                }
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MxAvatar(record.photo, size = 42)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    record.chineseName, fontSize = 11.sp,
                                    color = TextSecondary, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        record.playerName, fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        record.value, fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold, color = HupuRed,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    repeat(3 - rowRecords.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

// ── 联赛榜单数据模型（与 Swift LeagueData / SportsLeague 对应）────────────────

internal data class MxStandingRow(
    val rank: String,
    val name: String,
    val logo: String = "",
    val values: List<String>
)

internal data class MxStandingGroup(
    val title: String,
    val columns: List<String>,
    val rows: List<MxStandingRow>
)

internal data class MxStandings(
    val source: String,
    val groups: List<MxStandingGroup>
)

internal data class MxLeagueLeader(
    val id: String,
    val playerId: String = "",
    val rank: Int,
    val playerName: String,
    val photo: String = "",
    val teamName: String = "",
    val value: String,
    val detailLine: String = ""
)

internal data class MxLeagueCategory(
    val id: String,
    val name: String,
    val players: List<MxLeagueLeader>,
    val query: String = ""
)

internal data class MxSportsLeague(
    val id: String,
    val label: String,
    val dataId: Int? = null
) {
    val category: String
        get() = when (id) {
            "nba", "cba", "wnba", "wcba", "cuba", "asiacup", "nbl", "nblAustralia",
            "ncaa", "fiba", "fibaWomen", "fibaAsiaQualifying" -> "篮球"
            "lol", "lpl", "lck", "kog", "pubg", "val", "cs2" -> "电竞"
            "tennis" -> "网球"
            "nfl" -> "橄榄球"
            "mlb" -> "棒球"
            else -> "足球"
        }

    val tableTitle: String
        get() = when (id) {
            "nba", "wnba", "cuba", "nfl", "mlb", "ncaa" -> "战绩榜"
            "lol", "val" -> "战力榜"
            "tennis", "cs2" -> "世界排名"
            else -> "积分榜"
        }

    val hasPlayerStats: Boolean
        get() = when (id) {
            "nba", "cba", "wnba", "wcba", "ncaa", "nfl", "mlb",
            "lol", "lpl", "lck", "pubg" -> true
            else -> category == "足球"
        }
}

/** 顺序、label、懂球帝 dataID 与 Swift SportsLeague 一致。 */
internal val mxSportsLeagues: List<MxSportsLeague> = listOf(
    MxSportsLeague("nba", "NBA"),
    MxSportsLeague("cba", "CBA", 235),
    MxSportsLeague("epl", "英超", 1),
    MxSportsLeague("chlg", "欧冠", 5),
    MxSportsLeague("spain", "西甲", 3),
    MxSportsLeague("italy", "意甲", 2),
    MxSportsLeague("germany", "德甲", 4),
    MxSportsLeague("france", "法甲", 10),
    MxSportsLeague("csl", "中超", 231),
    MxSportsLeague("worldcup", "世界杯", 9),
    MxSportsLeague("asiacup", "男篮亚洲杯", 233408),
    MxSportsLeague("asianFootball", "足球亚洲杯", 28),
    MxSportsLeague("lol", "英雄联盟"),
    MxSportsLeague("lpl", "LPL"),
    MxSportsLeague("lck", "LCK"),
    MxSportsLeague("kog", "王者荣耀"),
    MxSportsLeague("pubg", "绝地求生"),
    MxSportsLeague("val", "无畏契约"),
    MxSportsLeague("tennis", "网球"),
    MxSportsLeague("wnba", "WNBA", 233458),
    MxSportsLeague("cuba", "CUBAL"),
    MxSportsLeague("wcba", "WCBA", 233454),
    MxSportsLeague("europa", "欧联", 6),
    MxSportsLeague("acl", "亚冠精英", 7),
    MxSportsLeague("chinaLeague", "中甲", 24),
    MxSportsLeague("netherlands", "荷甲", 16),
    MxSportsLeague("portugal", "葡超", 17),
    MxSportsLeague("saudi", "沙特联", 83),
    MxSportsLeague("mls", "美职联", 26),
    MxSportsLeague("cs2", "CS2"),
    MxSportsLeague("nfl", "NFL"),
    MxSportsLeague("mlb", "MLB"),
    MxSportsLeague("nbl", "中国 NBL", 233463),
    MxSportsLeague("nblAustralia", "澳洲 NBL", 233384),
    MxSportsLeague("ncaa", "NCAA 男篮"),
    MxSportsLeague("fiba", "男篮世界杯", 210),
    MxSportsLeague("fibaWomen", "女篮世界杯", 233409),
    MxSportsLeague("fibaAsiaQualifying", "男篮世亚预", 233370),
    MxSportsLeague("brazil", "巴甲", 20),
    MxSportsLeague("argentina", "阿超", 21),
    MxSportsLeague("leagueTwo", "中乙", 25),
    MxSportsLeague("championship", "英冠", 12),
    MxSportsLeague("euro", "欧洲杯", 46)
)

/** 按 label / businessId / 赛事名（如「NBA常规赛」「英超第5轮」）解析联赛。 */
internal fun mxResolveLeague(leagueLabel: String): MxSportsLeague {
    val label = leagueLabel.trim()
    if (label.isEmpty()) return mxSportsLeagues.first()
    mxSportsLeagues.firstOrNull { it.label == label }?.let { return it }
    mxSportsLeagues.firstOrNull { it.id.equals(label, ignoreCase = true) }?.let { return it }
    var best: MxSportsLeague? = null
    for (league in mxSportsLeagues) {
        if (label.contains(league.label, ignoreCase = true)) {
            if (best == null || league.label.length > best.label.length) best = league
        }
    }
    return best ?: mxSportsLeagues.first()
}

// ── 联赛榜单抓取（等价 Swift LeagueFeeds + LeagueData + LeagueResults）───────

internal object MxLeagueService {
    private const val UA =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 " +
            "(KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"

    private fun get(url: String): String = mxHttpGet(url, userAgent = UA)

    suspend fun standings(
        league: MxSportsLeague,
        matchScraper: HupuMatchScraper
    ): MxStandings {
        // CUBAL / 王者荣耀：虎扑赛果现算（Swift LeagueStandingsStore.loadTable）
        if (league.id == "cuba" || league.id == "kog") {
            val tag = if (league.id == "cuba") MatchTag.CUBA else MatchTag.KOG
            val schedule = matchScraper.fetchSchedule(tag)
            val games = schedule.days.flatMap { it.matches }.mapNotNull { match ->
                if (!match.isFinished || match.sides.size != 2) return@mapNotNull null
                val a = match.sides[0]
                val b = match.sides[1]
                val x = a.score.toIntOrNull() ?: return@mapNotNull null
                val y = b.score.toIntOrNull() ?: return@mapNotNull null
                if (x == y || a.name.isEmpty() || b.name.isEmpty()) {
                    return@mapNotNull null
                }
                MxLeagueGame(
                    stage = match.competition,
                    year = match.matchDate.take(4),
                    a = MxLeagueSide(a.name, a.logo, x),
                    b = MxLeagueSide(b.name, b.logo, y)
                )
            }
            return if (league.id == "cuba") collegeStandings(games)
            else kplStandings(games)
        }
        return withContext(Dispatchers.IO) {
            val dataId = league.dataId
            when {
                dataId != null -> dongqiudiStandings(
                    get("https://m.dongqiudi.com/stat/$dataId/rankingTeam"), dataId
                )
                league.id == "nfl" || league.id == "mlb" || league.id == "ncaa" ||
                    league.id == "nba" -> {
                    // NBA 为桌面补源：Swift 无 NBA 数据源，ESPN 接口同 NFL/MLB 模式
                    val path = espnPath(league.id)
                    espnStandings(
                        get("https://site.api.espn.com/apis/v2/sports/$path/standings"),
                        league.id
                    )
                }
                league.id == "cs2" -> counterStrikeStandings()
                league.id == "lpl" || league.id == "lck" -> esportsRegional(
                    get("https://leggends.lol/zh/competitions/${league.id}/"), league
                )
                league.id == "lol" || league.id == "val" -> {
                    val domain = if (league.id == "lol") "lolesports.com"
                    else "valorantesports.com"
                    esportsPower(get("https://$domain/en-US/gpr"))
                }
                league.id == "pubg" -> {
                    val root = "https://cn.pubgesports.com/esports"
                    val page = get(root)
                    val tournament = Regex("href=\"/esports/tournament/([a-z0-9-]+)\"")
                        .find(page)?.groupValues?.get(1)
                        ?: throw Exception("此赛事暂未公布数据")
                    val stats = get("$root/tournament/$tournament/stats?scope=finals")
                    esportsBattleRoyale(stats, tournament)
                }
                league.id == "tennis" -> {
                    val groups = listOf("ATP", "WTA").mapNotNull { tour ->
                        runCatching {
                            tennisGroup(
                                get(
                                    "https://site.api.espn.com/apis/site/v2/sports/" +
                                        "tennis/${tour.lowercase()}/rankings"
                                ), tour
                            )
                        }.getOrNull()
                    }
                    if (groups.isEmpty()) throw Exception("此赛事暂未公布数据")
                    MxStandings("ESPN", groups)
                }
                else -> throw Exception("此赛事暂未公布数据")
            }
        }
    }

    suspend fun players(league: MxSportsLeague): List<MxLeagueCategory> {
        val dataId = league.dataId
        if (dataId != null) {
            val categories = withContext(Dispatchers.IO) {
                val page = get("https://m.dongqiudi.com/stat/$dataId/rankingTeam")
                val index = dongqiudiPlayerIndex(page, dataId)
                    ?: throw Exception("此赛事暂未公布数据")
                dongqiudiPlayerCategories(get(index))
            }
            // Swift 只列目录、点「前 10」再取；桌面直接并行取全每类前 10
            return coroutineScope {
                categories.map { category ->
                    async(Dispatchers.IO) {
                        val leaders = runCatching { ranking(category.query) }
                            .getOrDefault(emptyList())
                        category.copy(players = leaders)
                    }
                }.awaitAll()
            }
        }
        return withContext(Dispatchers.IO) {
            when (league.id) {
                "nfl", "mlb", "ncaa", "nba" -> espnLeaders(
                    get(
                        "https://site.api.espn.com/apis/site/v3/sports/" +
                            "${espnPath(league.id)}/leaders"
                    ), league.id
                )
                "lol", "lpl", "lck" -> {
                    val query = if (league.id == "lol") "" else "?c=" + league.id
                    esportsPlayers(get("https://leggends.lol/zh/stats/players/$query"))
                }
                "pubg" -> {
                    val root = "https://cn.pubgesports.com/esports"
                    val tournament = Regex("href=\"/esports/tournament/([a-z0-9-]+)\"")
                        .find(get(root))?.groupValues?.get(1)
                        ?: throw Exception("此赛事暂未公布数据")
                    esportsBattleRoyalePlayers(
                        get("$root/tournament/$tournament/stats?scope=finals")
                    )
                }
                else -> throw Exception("此赛事暂未公布数据")
            }
        }
    }

    /** 懂球帝单项前 10（Swift LeagueData.players）。 */
    fun ranking(address: String): List<MxLeagueLeader> {
        val root = mxParseJson(get(address)) ?: throw Exception("赛事数据加载失败，请稍后重试")
        if (root.mxChild("content") == null) throw Exception("赛事数据加载失败，请稍后重试")
        return root.mxChild("content").mxObjects("data").take(10)
            .mapIndexedNotNull { index, row ->
                val name = row.mxStr("person_name")
                if (name.isEmpty()) return@mapIndexedNotNull null
                MxLeagueLeader(
                    id = "$index-" + row.mxStr("person_id"),
                    rank = row.mxStr("rank").toIntOrNull() ?: (index + 1),
                    playerName = name,
                    photo = mxHttps(row.mxStr("person_logo")),
                    teamName = row.mxStr("team_name"),
                    value = row.mxStr("count")
                )
            }
    }

    // ── 懂球帝 ──────────────────────────────────────────────────────────────

    private fun dongqiudiStore(html: String, id: Int): JsonObject {
        val marker = "window.__INITIAL_STATE__="
        val start = html.indexOf(marker)
        if (start < 0) throw Exception("赛事数据加载失败，请稍后重试")
        val jsonStart = start + marker.length
        val end = html.indexOf("</script>", jsonStart)
        if (end < 0) throw Exception("赛事数据加载失败，请稍后重试")
        var raw = html.substring(jsonStart, end)
        val cut = raw.indexOf(";(function")
        if (cut >= 0) raw = raw.substring(0, cut)
        raw = raw.trim().trim(';').trim()
        val root = mxParseJson(raw) ?: throw Exception("赛事数据加载失败，请稍后重试")
        val store = root.mxChild("statListStore")
            ?: throw Exception("赛事数据加载失败，请稍后重试")
        if (store.mxChild("statInfo").mxStr("id") != id.toString()) {
            throw Exception("赛事数据加载失败，请稍后重试")
        }
        return store
    }

    private fun dongqiudiStandings(html: String, id: Int): MxStandings {
        val store = dongqiudiStore(html, id)
        val season = store.mxChild("statInfo").mxChild("season").mxStr("title")
        val stages = store.mxObjects("statListFull")
        val multiStage = stages.count {
            it.mxStr("template") in listOf(
                "team_point_ranking_regular", "team_point_ranking_group",
                "ranking_template_common"
            )
        } > 1
        val groups = mutableListOf<MxStandingGroup>()
        for (stage in stages) {
            val content = stage.mxChild("content")
            fun title(label: String): String {
                val name = content.mxStr("name")
                if (label.isEmpty()) return name
                return if (multiStage && name.isNotEmpty()) "$name · $label" else label
            }
            val items = content.mxObjects("data")
            when (stage.mxStr("template")) {
                "team_point_ranking_regular" ->
                    groups.add(footballGroup(content.mxStr("name"), items))
                "team_point_ranking_group" ->
                    items.forEach { group ->
                        groups.add(
                            footballGroup(title(group.mxStr("name")), group.mxObjects("data"))
                        )
                    }
                "ranking_template_common" -> {
                    for (group in items) {
                        val labels = group.mxObjects("header").drop(1)
                            .map { it.mxStr("value") }
                        val rows = group.mxObjects("list").mapNotNull { row ->
                            val cells = row.mxObjects("data")
                            if (cells.size != labels.size + 2 || labels.isEmpty() ||
                                cells[1].mxStr("value").isEmpty()
                            ) return@mapNotNull null
                            MxStandingRow(
                                rank = cells[0].mxStr("value"),
                                name = cells[1].mxStr("value"),
                                logo = mxHttps(cells[1].mxStr("logo")),
                                values = cells.drop(2).map { it.mxStr("value") }
                            )
                        }
                        groups.add(
                            MxStandingGroup(title(group.mxStr("title")), labels, rows)
                        )
                    }
                }
                else -> Unit // 淘汰赛对阵不计入联赛和小组积分
            }
        }
        val shown = groups.filter { it.rows.isNotEmpty() }
        if (shown.isEmpty()) throw Exception("此赛事暂未公布数据")
        val source = listOf("懂球帝", season).filter { it.isNotEmpty() }
            .joinToString(" · ")
        return MxStandings(source, shown)
    }

    private fun footballGroup(name: String, teams: List<JsonObject>): MxStandingGroup {
        val rows = teams.mapNotNull { row ->
            if (row.mxStr("team_name").isEmpty() || row.mxStr("rank").isEmpty()) {
                return@mapNotNull null
            }
            val results = listOf("matches_won", "matches_draw", "matches_lost")
                .joinToString("/") { row.mxStr(it) }
            val scored = row.mxStr("goals_pro")
            val conceded = row.mxStr("goals_against")
            val difference = scored.toIntOrNull()?.let { a ->
                conceded.toIntOrNull()?.let { b -> (a - b).toString() }
            } ?: "–"
            MxStandingRow(
                rank = row.mxStr("rank"),
                name = row.mxStr("team_name"),
                logo = mxHttps(row.mxStr("team_logo")),
                values = listOf(
                    row.mxStr("matches_total"), results,
                    "$scored/$conceded", difference, row.mxStr("points")
                )
            )
        }
        return MxStandingGroup(
            name, listOf("赛", "胜/平/负", "进/失", "净胜", "积分"), rows
        )
    }

    private val footballStats = listOf(
        "射手榜", "助攻榜", "评分", "射门", "射正", "创造进球机会", "关键传球",
        "成功过人", "抢断", "拦截", "解围", "争顶成功", "扑救", "黄牌", "红牌", "身价"
    )
    private val basketballStats = listOf(
        "得分", "篮板", "助攻", "抢断", "盖帽", "投篮命中率", "三分命中率",
        "场均三分命中", "罚球命中率", "两双", "出场时间", "失误"
    )

    private fun validRankingUrl(address: String, path: String): String? {
        val url = runCatching { java.net.URL(address) }.getOrNull() ?: return null
        if (url.protocol != "https" || url.host != "sport-data.dongqiudi.com" ||
            url.path != "/soccer/biz/data/$path" || url.userInfo != null ||
            url.port != -1
        ) return null
        return address
    }

    private fun dongqiudiPlayerIndex(html: String, id: Int): String? {
        val store = dongqiudiStore(html, id)
        val tab = store.mxChild("statInfo").mxObjects("sub_tabs")
            .firstOrNull { it.mxStr("title") == "球员榜" } ?: return null
        return validRankingUrl(tab.mxStr("url"), "ranking/person")
    }

    private fun dongqiudiPlayerCategories(body: String): List<MxLeagueCategory> {
        val root = mxParseJson(body) ?: throw Exception("赛事数据加载失败，请稍后重试")
        val items = root.mxChild("content").mxObjects("data")
        val stats = if (items.any { it.mxStr("name") == "射手榜" }) footballStats
        else basketballStats
        val found = items.mapNotNull { item ->
            val name = item.mxStr("name")
            if (!stats.contains(name)) return@mapNotNull null
            val url = validRankingUrl(item.mxStr("url"), "person_ranking")
                ?: return@mapNotNull null
            MxLeagueCategory(id = name, name = name, players = emptyList(), query = url)
        }
        if (found.isEmpty()) throw Exception("此赛事暂未公布数据")
        return found.sortedBy { stats.indexOf(it.name) }
    }

    // ── ESPN ────────────────────────────────────────────────────────────────

    private fun espnPath(leagueId: String): String = when (leagueId) {
        "nfl" -> "football/nfl"
        "ncaa" -> "basketball/mens-college-basketball"
        "nba" -> "basketball/nba"
        else -> "baseball/mlb"
    }

    private fun espnStandings(body: String, leagueId: String): MxStandings {
        val root = mxParseJson(body) ?: throw Exception("赛事数据加载失败，请稍后重试")
        val names = mapOf(
            "American Football Conference" to "美联 AFC",
            "National Football Conference" to "国联 NFC",
            "American League" to "美联 AL",
            "National League" to "国联 NL",
            "Eastern Conference" to "东部",
            "Western Conference" to "西部"
        )
        val groups = root.mxObjects("children").mapNotNull { group ->
            val teams = mutableListOf<Triple<String, String, Map<String, String>>>()
            for (entry in group.mxChild("standings").mxObjects("entries")) {
                val team = entry.mxChild("team")
                val stats = mutableMapOf<String, String>()
                // NCAA 在总战绩后还会用同名字段返回主客场等分项，只取首次
                for (cell in entry.mxObjects("stats")) {
                    val key = cell.mxStr("name")
                    if (!stats.containsKey(key)) stats[key] = cell.mxStr("displayValue")
                }
                val name = team.mxStr("shortDisplayName")
                if (name.isEmpty() || !stats.containsKey("wins")) continue
                val logo = team.mxObjects("logos").firstOrNull().mxStr("href")
                teams.add(Triple(name, mxHttps(logo), stats))
            }
            if (teams.isEmpty()) return@mapNotNull null
            teams.sortByDescending { it.third["winPercent"]?.toDoubleOrNull() ?: 0.0 }
            val rows = teams.mapIndexed { index, entry ->
                val keys = if (leagueId == "nfl") listOf("wins", "losses", "ties")
                else listOf("wins", "losses")
                val record = keys.joinToString("/") { entry.third[it] ?: "–" }
                MxStandingRow(
                    rank = "${index + 1}",
                    name = entry.first,
                    logo = entry.second,
                    values = listOf(
                        record,
                        entry.third["pointDifferential"] ?: "–",
                        entry.third["winPercent"] ?: "–"
                    )
                )
            }
            val rawTitle = if (leagueId == "ncaa") group.mxStr("shortName")
            else group.mxStr("name")
            MxStandingGroup(
                title = names[rawTitle] ?: rawTitle,
                columns = listOf(
                    if (leagueId == "nfl") "胜/负/平" else "胜/负", "净胜", "胜率"
                ),
                rows = rows
            )
        }
        if (groups.isEmpty()) throw Exception("此赛事暂未公布数据")
        val season = root.mxObjects("children").firstOrNull()
            .mxChild("standings").mxStr("seasonDisplayName")
        return MxStandings("ESPN · $season 常规赛 · 按胜率", groups)
    }

    private fun espnLeaderNames(leagueId: String): List<Triple<String, String, String>> =
        when (leagueId) {
            "nfl" -> listOf(
                Triple("passingYards", "传球码数", "%.0f"),
                Triple("passingTouchdowns", "传球达阵", "%.0f"),
                Triple("rushingYards", "冲球码数", "%.0f"),
                Triple("rushingTouchdowns", "冲球达阵", "%.0f"),
                Triple("receivingYards", "接球码数", "%.0f"),
                Triple("receivingTouchdowns", "接球达阵", "%.0f"),
                Triple("receptions", "接球次数", "%.0f"),
                Triple("quarterbackRating", "四分卫评分", "%.1f"),
                Triple("totalTackles", "擒抱", "%.0f"),
                Triple("sacks", "擒杀", "%.1f"),
                Triple("interceptions", "抄截", "%.0f")
            )
            "mlb" -> listOf(
                Triple("homeRuns", "全垒打", "%.0f"),
                Triple("avg", "打击率", "%.3f"),
                Triple("RBIs", "打点", "%.0f"),
                Triple("hits", "安打", "%.0f"),
                Triple("runs", "得分", "%.0f"),
                Triple("stolenBases", "盗垒", "%.0f"),
                Triple("OPS", "OPS", "%.3f"),
                Triple("ERA", "防御率", "%.2f"),
                Triple("wins", "胜投", "%.0f"),
                Triple("strikeouts", "三振", "%.0f"),
                Triple("saves", "救援", "%.0f"),
                Triple("WHIP", "WHIP", "%.2f")
            )
            else -> listOf(
                Triple("pointsPerGame", "得分", "%.1f"),
                Triple("reboundsPerGame", "篮板", "%.1f"),
                Triple("assistsPerGame", "助攻", "%.1f"),
                Triple("stealsPerGame", "抢断", "%.1f"),
                Triple("blocksPerGame", "盖帽", "%.1f"),
                Triple("fieldGoalPercentage", "投篮命中率", "%.1f%%"),
                Triple("3PointsMadePerGame", "场均三分命中", "%.1f"),
                Triple("doubleDouble", "两双", "%.0f"),
                Triple("minutesPerGame", "出场时间", "%.1f")
            )
        }

    private fun espnLeaders(body: String, leagueId: String): List<MxLeagueCategory> {
        val root = mxParseJson(body) ?: throw Exception("赛事数据加载失败，请稍后重试")
        val source = root.mxChild("leaders").mxObjects("categories")
        val result = espnLeaderNames(leagueId).mapNotNull { (key, name, format) ->
            val items = source.firstOrNull { it.mxStr("name") == key }
                ?.mxObjects("leaders") ?: return@mapNotNull null
            val rows = items.mapNotNull { item ->
                val player = item.mxChild("athlete").mxStr("displayName")
                val valueEl = item.get("value")
                val value = if (valueEl != null && valueEl.isJsonPrimitive) {
                    runCatching { valueEl.asDouble }.getOrNull()
                } else null
                if (player.isEmpty() || value == null) return@mapNotNull null
                Triple(player, value, item)
            }
            val texts = rows.map {
                String.format(java.util.Locale.US, format, it.second)
            }
            val players = rows.take(10).mapIndexed { index, row ->
                MxLeagueLeader(
                    id = "$index-" + row.first,
                    rank = texts.indexOf(texts[index]) + 1,
                    playerName = row.first,
                    photo = mxHttps(
                        row.third.mxChild("athlete").mxChild("headshot").mxStr("href")
                    ),
                    teamName = row.third.mxChild("team").mxStr("shortDisplayName"),
                    value = texts[index]
                )
            }
            if (players.isEmpty()) null
            else MxLeagueCategory(id = name, name = name, players = players)
        }
        if (result.isEmpty()) throw Exception("此赛事暂未公布数据")
        return result
    }

    private fun tennisGroup(body: String, tour: String): MxStandingGroup {
        val root = mxParseJson(body) ?: throw Exception("赛事数据加载失败，请稍后重试")
        val result = root.mxObjects("rankings")
            .firstOrNull { it.mxStr("name") == tour }
            ?: throw Exception("赛事数据加载失败，请稍后重试")
        val rows = result.mxObjects("ranks").mapNotNull { row ->
            val name = row.mxChild("athlete").mxStr("displayName")
            if (name.isEmpty()) return@mapNotNull null
            MxStandingRow(
                rank = row.mxStr("current"),
                name = name,
                values = listOf(row.mxStr("previous"), row.mxStr("points"))
            )
        }
        if (rows.isEmpty()) throw Exception("此赛事暂未公布数据")
        return MxStandingGroup(
            title = "$tour 单打 · ${result.mxStr("update").take(10)}",
            columns = listOf("上期", "积分"),
            rows = rows
        )
    }

    // ── 电竞 / CS2 ──────────────────────────────────────────────────────────

    private fun captures(pattern: String, text: String): List<String> =
        Regex(pattern, setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .findAll(text).map { it.groupValues[1] }.toList()

    private fun plainHtml(html: String): String =
        html.replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&").replace("&#39;", "'")
            .split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    private fun htmlTables(html: String): List<String> =
        captures("""<table\b[^>]*>(.*?)</table>""", html)

    private fun htmlRows(table: String): List<List<String>> =
        captures("""<tr\b[^>]*>(.*?)</tr>""", table).map { row ->
            captures("""<td\b[^>]*>(.*?)</td>""", row)
        }

    private fun esportsRegional(html: String, league: MxSportsLeague): MxStandings {
        val groups = mutableListOf<MxStandingGroup>()
        for (table in htmlTables(html)) {
            val caption = captures("""<caption\b[^>]*>(.*?)</caption>""", table)
                .firstOrNull()?.let { plainHtml(it) } ?: continue
            if (!caption.contains("积分榜") || !caption.contains(league.label)) continue
            val teams = htmlRows(table).mapNotNull { cells ->
                if (cells.size != 6) return@mapNotNull null
                val rank = plainHtml(cells[0])
                if (rank.toIntOrNull() == null) return@mapNotNull null
                if (!plainHtml(cells[3]).contains("%")) return@mapNotNull null
                val name = plainHtml(cells[1]).split(" ").firstOrNull()
                    ?: return@mapNotNull null
                MxStandingRow(
                    rank = rank, name = name,
                    values = cells.drop(2).map { plainHtml(it) }
                )
            }
            if (teams.isNotEmpty()) {
                groups.add(
                    MxStandingGroup(
                        title = caption.replace("积分榜 · ", ""),
                        columns = listOf("大场", "胜率", "小局", "近况"),
                        rows = teams
                    )
                )
            }
        }
        if (groups.isEmpty()) throw Exception("此赛事暂未公布数据")
        return MxStandings("LEGGENDS", groups)
    }

    private data class MxLeaderRow(
        val name: String,
        val team: String,
        val detail: String,
        val text: String
    )

    private fun leaderboard(
        name: String,
        rows: List<MxLeaderRow>
    ): MxLeagueCategory? {
        fun number(text: String): Double =
            text.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0
        val top = rows.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<MxLeaderRow>> { number(it.value.text) }
                    .thenBy { it.index }
            )
            .take(10).map { it.value }
        if (top.isEmpty()) return null
        return MxLeagueCategory(
            id = name, name = name,
            players = top.mapIndexed { index, row ->
                MxLeagueLeader(
                    id = "$index-" + row.name,
                    rank = top.indexOfFirst { it.text == row.text } + 1,
                    playerName = row.name,
                    teamName = row.team,
                    value = row.text,
                    detailLine = row.detail
                )
            }
        )
    }

    /** 选手数据表：第 5 列起依次是局数、胜率、KDA、参团率、分均补刀、伤害、经济、视野。 */
    private fun esportsPlayers(html: String): List<MxLeagueCategory> {
        val table = htmlTables(html)
            .firstOrNull { it.contains("KDA") && it.contains("参团率") }
            ?: throw Exception("此赛事暂未公布数据")
        val players = htmlRows(table).map { row -> row.map { plainHtml(it) } }
            .filter { it.size == 12 && it[0].toIntOrNull() != null }
        val result = listOf(
            "KDA" to 6, "分均伤害" to 9, "参团率" to 7, "分均补刀" to 8,
            "分均经济" to 10, "分均视野" to 11, "胜率" to 5
        ).mapNotNull { (name, column) ->
            leaderboard(
                name,
                players.map {
                    MxLeaderRow(it[1], it[2], "${it[3]} · ${it[4]} 局", it[column])
                }
            )
        }
        if (result.isEmpty()) throw Exception("此赛事暂未公布数据")
        return result
    }

    private fun esportsBattleRoyalePlayers(html: String): List<MxLeagueCategory> {
        val table = htmlTables(html)
            .firstOrNull { it.contains("选手") && it.contains("伤害") }
            ?: throw Exception("此赛事暂未公布数据")
        val players = htmlRows(table).map { row -> row.map { plainHtml(it) } }
            .filter { it.size == 6 && it[2].toIntOrNull() != null }
        val result = listOf("淘汰" to 3, "伤害" to 4, "助攻" to 5)
            .mapNotNull { (name, column) ->
                leaderboard(
                    name,
                    players.map {
                        MxLeaderRow(it[0], it[1], "${it[2]} 局", it[column])
                    }
                )
            }
        if (result.isEmpty()) throw Exception("此赛事暂未公布数据")
        return result
    }

    private fun esportsPower(html: String): MxStandings {
        val table = htmlTables(html)
            .firstOrNull { it.contains("Power Score") }
            ?: throw Exception("此赛事暂未公布数据")
        val teams = htmlRows(table).mapNotNull { cells ->
            if (cells.size < 4) return@mapNotNull null
            val rank = plainHtml(cells[0]).split(" ").firstOrNull()
                ?: return@mapNotNull null
            if (rank.toIntOrNull() == null) return@mapNotNull null
            val names = captures("""<p\b[^>]*>(.*?)</p>""", cells[1])
                .map { plainHtml(it) }
            if (names.size < 3 || names[1].isEmpty()) return@mapNotNull null
            val points = plainHtml(cells[2]).replace(" pts", "")
            val record = plainHtml(cells[3]).substringBefore("(").replace(" ", "")
            MxStandingRow(
                rank = rank, name = names[1],
                values = listOf(names.last(), record, points)
            )
        }
        if (teams.isEmpty()) throw Exception("此赛事暂未公布数据")
        return MxStandings(
            "Riot Games",
            listOf(
                MxStandingGroup(
                    "全球战力排名 · GPR", listOf("赛区", "胜负", "战力分"), teams
                )
            )
        )
    }

    private fun esportsBattleRoyale(html: String, tournament: String): MxStandings {
        val table = htmlTables(html)
            .firstOrNull { it.contains("排名分") && it.contains("总分") }
            ?: throw Exception("此赛事暂未公布数据")
        val teams = htmlRows(table).mapNotNull { cells ->
            if (cells.size != 5) return@mapNotNull null
            val rank = plainHtml(cells[0])
            if (rank.toIntOrNull() == null) return@mapNotNull null
            MxStandingRow(
                rank = rank, name = plainHtml(cells[1]),
                values = cells.drop(2).map { plainHtml(it) }
            )
        }
        if (teams.isEmpty()) throw Exception("此赛事暂未公布数据")
        val title = tournament.uppercase().replace("-", " ")
        return MxStandings(
            "PUBG 赛事中心",
            listOf(
                MxStandingGroup(
                    "$title 总决赛", listOf("淘汰", "排名分", "总分"), teams
                )
            )
        )
    }

    private fun counterStrikeStandings(): MxStandings {
        val repo = "ValveSoftware/counter-strike_regional_standings"
        val year = Calendar.getInstance().get(Calendar.YEAR)
        for (y in listOf(year, year - 1)) {
            val indexBody = runCatching {
                get("https://api.github.com/repos/$repo/contents/live/$y")
            }.getOrNull() ?: continue
            val files = runCatching {
                com.google.gson.JsonParser.parseString(indexBody)
                    .takeIf { it.isJsonArray }?.asJsonArray
            }.getOrNull() ?: continue
            val name = files.mapNotNull { it.mxObj().mxStr("name").ifEmpty { null } }
                .filter {
                    it.matches(
                        Regex("""^standings_global_\d{4}_\d{2}_\d{2}\.md$""")
                    )
                }
                .maxOrNull() ?: continue
            val markdown = get(
                "https://raw.githubusercontent.com/$repo/main/live/$y/$name"
            )
            val rows = markdown.lines().mapNotNull { line ->
                val cells = line.split("|").map { it.trim() }
                if (cells.size < 3 || cells[0].toIntOrNull() == null ||
                    cells[1].toIntOrNull() == null
                ) return@mapNotNull null
                MxStandingRow(rank = cells[0], name = cells[2], values = listOf(cells[1]))
            }
            if (rows.isEmpty()) throw Exception("此赛事暂未公布数据")
            val date = name.removePrefix("standings_global_")
                .removeSuffix(".md").replace("_", "-")
            return MxStandings(
                "Valve · $date",
                listOf(MxStandingGroup("全球排名 VRS", listOf("积分"), rows))
            )
        }
        throw Exception("此赛事暂未公布数据")
    }

    // ── CUBAL / 王者荣耀现算（Swift LeagueResults 同逻辑）────────────────────

    private data class MxLeagueSide(val name: String, val logo: String, val score: Int)

    private data class MxLeagueGame(
        val stage: String,
        val year: String,
        val a: MxLeagueSide,
        val b: MxLeagueSide
    ) {
        val winner: MxLeagueSide get() = if (a.score > b.score) a else b
        val loser: MxLeagueSide get() = if (a.score > b.score) b else a
    }

    private fun collegeStandings(games: List<MxLeagueGame>): MxStandings {
        val finals = games.filter { it.stage == "CUBAL决赛" }
        val final = finals.maxByOrNull { it.year }
            ?: throw Exception("此赛事暂未公布数据")
        val bronze = games.firstOrNull {
            it.stage == "CUBAL季军赛" && it.year == final.year
        }
        val rows = mutableListOf<MxStandingRow>()
        for (game in listOfNotNull(final, bronze)) {
            for ((team, opponent) in listOf(
                game.winner to game.loser, game.loser to game.winner
            )) {
                rows.add(
                    MxStandingRow(
                        rank = "${rows.size + 1}",
                        name = team.name,
                        logo = team.logo,
                        values = listOf(
                            if (game.stage == "CUBAL决赛") "决赛" else "季军赛",
                            "${team.score}–${opponent.score}"
                        )
                    )
                )
            }
        }
        return MxStandings(
            "虎扑赛果 · ${final.year}",
            listOf(MxStandingGroup("全国赛 · 最终排位", listOf("场次", "比分"), rows))
        )
    }

    private class MxKplRecord(val team: MxLeagueSide) {
        var wins = 0
        var losses = 0
        var margin = 0
        var tiebreak = 0
    }

    private fun kplStandings(games: List<MxLeagueGame>): MxStandings {
        val stage = games.filter { it.stage == "KPL年度总决赛擂台赛" }
        val year = stage.maxOfOrNull { it.year }
            ?: throw Exception("此赛事暂未公布数据")
        val current = stage.filter { it.year == year }
        // 擂台赛 BO5 左列为大师组，右列为精英组。组内 BO1 加赛仅用于同分排序。
        val regular = current.filter { it.winner.score == 3 }
        val master = regular.map { it.a.name }.toSet()
        val elite = regular.map { it.b.name }.toSet()
        if (regular.isEmpty() || master.intersect(elite).isNotEmpty()) {
            throw Exception("此赛事暂未公布数据")
        }
        val records = mutableMapOf<String, MxKplRecord>()
        val pairs = mutableSetOf<Set<String>>()
        for (game in regular) {
            if (!pairs.add(setOf(game.a.name, game.b.name))) continue
            val winner = records.getOrPut(game.winner.name) { MxKplRecord(game.winner) }
            val loser = records.getOrPut(game.loser.name) { MxKplRecord(game.loser) }
            winner.wins++
            loser.losses++
            winner.margin += game.winner.score - game.loser.score
            loser.margin -= game.winner.score - game.loser.score
        }
        for (game in current.filter { it.winner.score == 1 && it.loser.score == 0 }) {
            records[game.winner.name]?.let { it.tiebreak++ }
        }
        fun group(name: String, members: Set<String>): MxStandingGroup {
            val sorted = members.mapNotNull { records[it] }.sortedWith(
                compareByDescending<MxKplRecord> { it.wins }
                    .thenByDescending { it.margin }
                    .thenByDescending { it.tiebreak }
                    .thenBy { it.team.name }
            )
            var rank = 0
            val rows = sorted.mapIndexed { index, record ->
                if (index == 0 || record.wins != sorted[index - 1].wins ||
                    record.margin != sorted[index - 1].margin ||
                    record.tiebreak != sorted[index - 1].tiebreak
                ) rank = index + 1
                MxStandingRow(
                    rank = "$rank",
                    name = record.team.name,
                    logo = record.team.logo,
                    values = listOf(
                        "${record.wins}/${record.losses}",
                        "${record.margin}", "${record.wins}"
                    )
                )
            }
            return MxStandingGroup(name, listOf("胜/负", "净胜局", "积分"), rows)
        }
        return MxStandings(
            "虎扑赛果统计 · $year KPL 年度总决赛擂台赛",
            listOf(group("大师组", master), group("精英组", elite))
        )
    }
}

// ── 联赛榜单页：榜单 / 球员榜 ────────────────────────────────────────────────

@Composable
fun LeagueStandingsScreen(
    leagueLabel: String,
    matchScraper: HupuMatchScraper,
    onBack: () -> Unit = {},
    onTeamClick: (String) -> Unit = {},
    onPlayerClick: (playerId: String, playerName: String, league: String) -> Unit =
        { _, _, _ -> }
) {
    var league by remember(leagueLabel) {
        mutableStateOf(mxResolveLeague(leagueLabel))
    }
    var standings by remember { mutableStateOf<MxStandings?>(null) }
    var playerCategories by remember {
        mutableStateOf<List<MxLeagueCategory>>(emptyList())
    }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var groupIndex by remember { mutableStateOf(0) }
    var tab by remember { mutableStateOf(0) } // 0 榜单 / 1 球员榜
    var leagueMenuExpanded by remember { mutableStateOf(false) }
    var loadedLeagueId by remember { mutableStateOf("") }

    LaunchedEffect(league, reloadKey) {
        // 切联赛清空旧数据；同联赛刷新保留旧数据直到新数据回来
        if (loadedLeagueId != league.id) {
            standings = null
            playerCategories = emptyList()
            groupIndex = 0
        }
        loading = true
        error = null
        try {
            standings = MxLeagueService.standings(league, matchScraper)
            loadedLeagueId = league.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            standings = null
            error = e.message ?: "加载失败"
        }
        // 球员榜独立加载，失败不影响积分榜
        playerCategories = try {
            MxLeagueService.players(league)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        // 顶行 44：返回 + 联赛选择 + 榜单/球员榜 + 刷新（Mac 版同布局）
        Column(Modifier.fillMaxWidth().background(CardBg)) {
            Row(
                Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MxBackButton(onBack)
                Box {
                    Row(
                        Modifier.width(200.dp).clip(RoundedCornerShape(8.dp))
                            .background(TextSecondary.copy(alpha = 0.10f))
                            .clickable { leagueMenuExpanded = true }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            league.label, fontSize = 13.sp,
                            fontWeight = FontWeight.Medium, color = TextPrimary,
                            maxLines = 1, modifier = Modifier.weight(1f)
                        )
                        Text("▾", fontSize = 12.sp, color = TextSecondary)
                    }
                    DropdownMenu(
                        expanded = leagueMenuExpanded,
                        onDismissRequest = { leagueMenuExpanded = false },
                        modifier = Modifier.heightIn(max = 480.dp)
                    ) {
                        mxSportsLeagues.forEach { item ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        item.label,
                                        fontWeight = if (item.id == league.id)
                                            FontWeight.Bold else FontWeight.Normal,
                                        color = if (item.id == league.id) HupuRed
                                        else TextPrimary
                                    )
                                },
                                onClick = {
                                    leagueMenuExpanded = false
                                    if (item.id != league.id) league = item
                                }
                            )
                        }
                    }
                }
                MxSegmented(
                    labels = listOf("榜单", "球员榜"),
                    selected = tab,
                    modifier = Modifier.width(200.dp)
                ) { tab = it }
                Spacer(Modifier.weight(1f))
                if (loading) {
                    CircularProgressIndicator(
                        color = HupuRed, modifier = Modifier.size(18.dp)
                    )
                }
                MxRefreshButton { reloadKey++ }
            }
            HorizontalDivider(thickness = 0.5.dp, color = DividerColor)
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (tab == 0) {
                MxStandingsTab(
                    league = league,
                    standings = standings,
                    loading = loading,
                    error = error,
                    groupIndex = groupIndex,
                    onGroup = { groupIndex = it },
                    onRetry = { reloadKey++ },
                    onTeamClick = onTeamClick
                )
            } else {
                MxLeaguePlayersTab(
                    league = league,
                    categories = playerCategories,
                    loading = loading,
                    onPlayerClick = onPlayerClick
                )
            }
        }
    }
}

@Composable
internal fun MxStandingsTab(
    league: MxSportsLeague,
    standings: MxStandings?,
    loading: Boolean,
    error: String?,
    groupIndex: Int,
    onGroup: (Int) -> Unit,
    onRetry: () -> Unit,
    onTeamClick: (String) -> Unit
) {
    when {
        loading && standings == null -> MxLoadingError()
        error != null && standings == null -> MxLoadingError(error, onRetry)
        standings != null && standings.groups.indices.contains(groupIndex) -> {
            val group = standings.groups[groupIndex]
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (standings.groups.size > 1) {
                        MxSegmented(
                            labels = standings.groups.map {
                                it.title.ifEmpty { league.tableTitle }
                            },
                            selected = groupIndex,
                            modifier = Modifier.widthIn(max = 560.dp).weight(1f, fill = false)
                        ) { onGroup(it) }
                    } else if (group.title.isNotEmpty()) {
                        Text(group.title, fontSize = 13.sp, color = TextSecondary)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(standings.source, fontSize = 11.sp, color = TextSecondary)
                }
                LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    item(key = "header") {
                        MxTableCard {
                            Column(Modifier.horizontalScroll(rememberScrollState())) {
                                Row(
                                    Modifier.height(44.dp)
                                        .background(TextSecondary.copy(alpha = 0.10f))
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        "#", fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextSecondary,
                                        modifier = Modifier.width(36.dp)
                                    )
                                    Text(
                                        if (league.id == "tennis") "球员" else "球队",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextSecondary,
                                        modifier = Modifier.width(210.dp)
                                    )
                                    group.columns.forEach { column ->
                                        MxHeaderCell(column, 72)
                                    }
                                }
                                group.rows.forEachIndexed { index, row ->
                                    MxStandingRowView(
                                        row = row,
                                        columns = group.columns,
                                        zebra = index % 2 == 1,
                                        onTeamClick = onTeamClick
                                    )
                                    if (index < group.rows.lastIndex) {
                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = DividerColor,
                                            modifier = Modifier.padding(start = 14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        else -> MxEmpty("暂无榜单数据")
    }
}

@Composable
internal fun MxStandingRowView(
    row: MxStandingRow,
    columns: List<String>,
    zebra: Boolean,
    onTeamClick: (String) -> Unit
) {
    // 只有能解析到 NBA/CBA 球队专区的行可点进专区（Mac 版按 teamId 同理）
    val clickable = mxResolveTeam(row.name) != null
    Row(
        Modifier
            .background(if (zebra) TextSecondary.copy(alpha = 0.05f) else Color.Transparent)
            .clickable(enabled = clickable) { onTeamClick(row.name) }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            row.rank, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            color = if ((row.rank.toIntOrNull() ?: 99) <= 3) HupuRed
            else TextSecondary,
            modifier = Modifier.width(36.dp)
        )
        Row(
            Modifier.width(210.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MxLogo(row.logo, size = 26)
            Text(
                row.name, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                color = if (clickable) HupuRed else TextPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        columns.forEachIndexed { index, column ->
            val highlight = column in listOf("积分", "总分", "战力分", "胜率")
            Text(
                row.values.getOrNull(index) ?: "-",
                fontSize = 13.sp,
                fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal,
                color = if (highlight) HupuRed else TextPrimary,
                textAlign = TextAlign.End, maxLines = 1,
                modifier = Modifier.width(72.dp)
            )
        }
    }
}

@Composable
internal fun MxLeaguePlayersTab(
    league: MxSportsLeague,
    categories: List<MxLeagueCategory>,
    loading: Boolean,
    onPlayerClick: (String, String, String) -> Unit
) {
    when {
        loading && categories.isEmpty() -> MxLoadingError()
        categories.isEmpty() -> MxEmpty(
            if (league.hasPlayerStats) "暂无球员榜数据" else "该赛事暂无球员单项榜"
        )
        else -> LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            items(categories.chunked(2), key = { row -> row.first().id }) { rowCategories ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    rowCategories.forEach { category ->
                        MxLeagueCategoryCard(
                            category = category,
                            league = league,
                            modifier = Modifier.weight(1f),
                            onPlayerClick = onPlayerClick
                        )
                    }
                    repeat(2 - rowCategories.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
internal fun MxLeagueCategoryCard(
    category: MxLeagueCategory,
    league: MxSportsLeague,
    modifier: Modifier = Modifier,
    onPlayerClick: (String, String, String) -> Unit
) {
    Column(
        modifier.clip(RoundedCornerShape(10.dp))
            .background(TextSecondary.copy(alpha = 0.06f))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            category.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        if (category.players.isEmpty()) {
            Text("暂无数据", fontSize = 12.sp, color = TextSecondary)
        }
        category.players.forEach { player ->
            val clickable = player.playerId.isNotEmpty() &&
                player.playerId.all { it.isDigit() }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = clickable) {
                        onPlayerClick(
                            player.playerId, player.playerName, league.label.uppercase()
                        )
                    }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${player.rank}", fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    color = if (player.rank <= 3) HupuRed else TextSecondary,
                    modifier = Modifier.width(28.dp)
                )
                MxAvatar(player.photo, size = 30)
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        player.playerName, fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (clickable) HupuRed else TextPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    val detail = listOf(player.teamName, player.detailLine)
                        .filter { it.isNotEmpty() }.joinToString(" · ")
                    if (detail.isNotEmpty()) {
                        Text(
                            detail, fontSize = 11.sp, color = TextSecondary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    player.value, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    color = TextPrimary, maxLines = 1
                )
            }
        }
    }
}
