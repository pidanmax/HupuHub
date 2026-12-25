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

// ─────────────────────────────────────────────────────────────────────────────
// 球队专区 + 联赛榜单（复刻 Mac 版 TeamZoneView/TeamZoneService、
// LeagueStandingsView/LeagueData/SportsLeague）
//
// shared 没有球队专区与联赛榜单接口，故在 Kotlin 侧用 HttpURLConnection
// 直连与 Swift 完全相同的数据源：
//  - 球队专区：m.hupu.com/{nba|cba}/team/entry/{teamId} 的 __NEXT_DATA__
//    （TeamZoneService 同款，单次请求含资讯/赛程/球员/数据/薪资/队史）；
//    入口按队名解析（Swift 按 topicId，桌面签名给 teamName，故内置
//    30 支 NBA + 20 支 CBA 队名→teamId 映射，teamId 与 Swift 表一致）。
//    entry 页抓取失败时用 shared matchScraper 赛程兜底出赛程页。
//  - 联赛榜单：懂球帝公开联赛页（dataID 与 SportsLeague 一致）、ESPN
//    （NFL/MLB/NCAA/网球）、LEGGENDS（LPL/LCK/英雄联盟选手榜）、
//    Riot GPR（英雄联盟/无畏契约战力榜）、PUBG 赛事中心、Valve VRS（CS2）、
//    CUBAL/王者荣耀用 shared 虎扑赛程现算（LeagueResults 同逻辑）。
//    例外：Swift 的 NBA 榜单/球员榜无数据源（直接报「暂未公布」），
//    桌面改走 ESPN basketball/nba 同款接口补上，队名/球员名为英文。
// ─────────────────────────────────────────────────────────────────────────────

// ── 球队专区数据模型（与 Swift TeamZoneService 字段对应）──────────────────────

internal data class MxTeamTarget(val league: String, val teamId: String, val name: String)

internal data class MxTeamHeader(
    val teamId: String,
    val name: String,
    val fullName: String,
    val enName: String,
    val arena: String,
    val rank: Int?,
    val area: String,
    val wins: Int?,
    val losses: Int?,
    val homeWins: Int?,
    val homeLosses: Int?,
    val awayWins: Int?,
    val awayLosses: Int?,
    val logoLink: String,
    val followedUserNum: Int
) {
    val rankDisplayText: String
        get() {
            val r = rank
            if (r == null || r <= 0) return "-"
            return when (area.uppercase()) {
                "W" -> "西部第 $r"
                "E" -> "东部第 $r"
                else -> "第 $r"
            }
        }
    val hasStandingRecord: Boolean
        get() = rank != null || (wins != null && losses != null)
}

internal data class MxTeamNews(
    val id: String,
    val tid: String,
    val title: String,
    val img: String,
    val replies: Int,
    val lights: Int,
    val publishTime: String
)

internal data class MxTeamMatch(
    val matchId: String,
    val dayKey: String,
    val dayBlock: String,
    val matchStatus: String,
    val matchStatusChinese: String,
    val frontStatusDesc: String,
    val matchTime: String,
    val startTimeMillis: Long,
    val homeTeamId: String,
    val awayTeamId: String,
    val homeTeamName: String,
    val awayTeamName: String,
    val homeTeamLogo: String,
    val awayTeamLogo: String,
    val homeScore: Int,
    val awayScore: Int,
    val leagueType: String,
    val competitionStageDesc: String,
    val liveUrl: String
) {
    val isFinished: Boolean get() = matchStatus == "COMPLETED" || matchStatus == "END"
    val isLive: Boolean
        get() = matchStatus == "INPROGRESS" || matchStatus == "LIVING" ||
            matchStatus == "IN_PROGRESS"
    val isUpcoming: Boolean get() = !isFinished && !isLive

    val liveStatusText: String
        get() {
            val front = frontStatusDesc.trim()
            if (front.isNotEmpty() && front != "进行中") return front
            return matchStatusChinese.trim().ifEmpty { "进行中" }
        }

    val headerTimeText: String
        get() {
            val trimmed = frontStatusDesc.trim()
            if (trimmed.isNotEmpty()) {
                if (trimmed.startsWith("今天") && !trimmed.startsWith("今天 ") &&
                    trimmed.length > 2
                ) return "今天 " + trimmed.drop(2)
                if (trimmed.startsWith("明天") && !trimmed.startsWith("明天 ") &&
                    trimmed.length > 2
                ) return "明天 " + trimmed.drop(2)
                return trimmed
            }
            if (matchTime.length >= 16) {
                val parts = matchTime.split(" ")
                if (parts.size >= 2) {
                    val dateParts = parts[0].split("-")
                    val hm = parts[1].take(5)
                    if (dateParts.size == 3) {
                        val month = dateParts[1].toIntOrNull()
                        val day = dateParts[2].toIntOrNull()
                        if (month != null && day != null) return "${month}月${day}日 $hm"
                    }
                    return hm
                }
            }
            return dayBlock
        }

    val shortDateText: String
        get() {
            if (dayBlock.startsWith("今天") || dayBlock.startsWith("明天") ||
                dayBlock.startsWith("昨天")
            ) return dayBlock
            if (matchTime.length >= 10) {
                val dateParts = matchTime.take(10).split("-")
                if (dateParts.size == 3) {
                    val month = dateParts[1].toIntOrNull()
                    val day = dateParts[2].toIntOrNull()
                    if (month != null && day != null) return "${month}月${day}日"
                }
            }
            return dayBlock
        }

    val timeOnlyText: String
        get() = if (matchTime.length >= 16) matchTime.drop(11).take(5) else ""

    val monthKey: String
        get() {
            if (dayKey.length >= 6) {
                val year = dayKey.take(4)
                val month = dayKey.drop(4).take(2).toIntOrNull() ?: 0
                if (month > 0) return "${year}年${month}月"
            }
            if (matchTime.length >= 7) {
                val year = matchTime.take(4)
                val month = matchTime.drop(5).take(2).toIntOrNull() ?: 0
                if (month > 0) return "${year}年${month}月"
            }
            return "赛程"
        }

    /** 转换为 shared MatchItem，点击直达完整比赛详情。 */
    fun toMatchItem(): MatchItem {
        val away = MatchSide(
            name = awayTeamName, logo = awayTeamLogo,
            score = if (isUpcoming) "" else "$awayScore",
            seriesScore = "", memberId = awayTeamId
        )
        val home = MatchSide(
            name = homeTeamName, logo = homeTeamLogo,
            score = if (isUpcoming) "" else "$homeScore",
            seriesScore = "", memberId = homeTeamId
        )
        val winnerId = if (isFinished) {
            if (homeScore >= awayScore) homeTeamId else awayTeamId
        } else ""
        val competition = if (competitionStageDesc.isEmpty()) leagueType
        else "$leagueType$competitionStageDesc"
        return MatchItem(
            matchId = matchId,
            status = matchStatus,
            statusDesc = matchStatusChinese.ifEmpty { frontStatusDesc },
            startTimeMillis = startTimeMillis,
            competition = competition,
            sides = listOf(away, home),
            winnerMemberId = winnerId,
            scoreCountText = "",
            topScoreName = "",
            topScoreNum = "",
            topScoreComment = "",
            topScoreLogo = "",
            scoreBizType = "",
            scoreBizNo = "",
            businessType = "basketball",
            subBusinessType = "basketball",
            liveRoomLink = liveUrl,
            matchDate = if (matchTime.length >= 10) matchTime.take(10) else ""
        )
    }
}

internal data class MxRosterPlayer(
    val id: String,
    val name: String,
    val avatar: String,
    val number: String,
    val position: String,
    val isInjured: Boolean,
    val gamesPlayedStart: String,
    val minutes: String,
    val pts: String,
    val reb: String,
    val ast: String,
    val fgp: String,
    val tpp: String,
    val ftp: String,
    val stl: String,
    val blk: String,
    val turnover: String
) {
    val ptsDouble: Double get() = pts.toDoubleOrNull() ?: -1.0
}

internal data class MxTeamManager(
    val id: String,
    val name: String,
    val engName: String,
    val categoryName: String,
    val photo: String
)

internal data class MxTeamMetric(
    val name: String,
    val cnName: String,
    val quota: String,
    val rank: Int,
    val leagueAvgValue: String,
    val leagueMaxValue: String,
    val category: String
)

internal data class MxSalaryPlate(
    val title: String,
    val value: String,
    val allianceRankingNum: Int?,
    val details: List<Pair<String, String>>
)

internal data class MxSalaryCell(
    val seasonSalary: String,
    val salaryOption: String
)

internal data class MxSalaryPlayer(
    val id: String,
    val playerName: String,
    val avatarUrl: String,
    val age: String,
    val seasonSalaries: List<MxSalaryCell>
)

internal data class MxTeamSalary(
    val lastModifyDate: String,
    val plates: List<MxSalaryPlate>,
    val seasonHeads: List<String>,
    val items: List<MxSalaryPlayer>
) {
    val hasContent: Boolean get() = plates.isNotEmpty() || items.isNotEmpty()
}

internal data class MxTeamRecord(
    val chineseName: String,
    val playerName: String,
    val photo: String,
    val value: String
)

internal data class MxTeamHonor(
    val title: String,
    val seasons: List<String>
)

internal data class MxRetiredPlayer(
    val id: String,
    val shirtNumber: String,
    val playerName: String,
    val position: String,
    val careerTime: String,
    val retiredTime: String
)

internal data class MxTeamData(
    val league: String,
    val teamId: String,
    val header: MxTeamHeader,
    val anchorMatchId: String,
    val anchorMatch: MxTeamMatch?,
    val news: List<MxTeamNews>,
    val matches: List<MxTeamMatch>,
    val players: List<MxRosterPlayer>,
    val managers: List<MxTeamManager>,
    val currentSeason: String,
    val regularStats: List<MxTeamMetric>,
    val playoffStats: List<MxTeamMetric>,
    val historyAvgRegular: List<List<String>>,
    val historyAvgPlayoff: List<List<String>>,
    val historySumRegular: List<List<String>>,
    val historySumPlayoff: List<List<String>>,
    val salary: MxTeamSalary,
    val recordsRegular: List<MxTeamRecord>,
    val recordsPlayoff: List<MxTeamRecord>,
    val honors: List<MxTeamHonor>,
    val retiredPlayers: List<MxRetiredPlayer>
)

// ── 队名 → 球队专区映射（teamId 与 Swift TeamZoneService.topicToTeam 一致）──

internal val mxTeamTargets: List<MxTeamTarget> = listOf(
    // NBA 30 队
    MxTeamTarget("nba", "1901000000501311", "火箭"),
    MxTeamTarget("nba", "1901000000501331", "勇士"),
    MxTeamTarget("nba", "1901000000501288", "骑士"),
    MxTeamTarget("nba", "1901000000501317", "马刺"),
    MxTeamTarget("nba", "1901000000501323", "湖人"),
    MxTeamTarget("nba", "1901000000501263", "凯尔特人"),
    MxTeamTarget("nba", "1901000000501329", "雷霆"),
    MxTeamTarget("nba", "1901000000501333", "快船"),
    MxTeamTarget("nba", "1901000000501315", "森林狼"),
    MxTeamTarget("nba", "1901000000501300", "独行侠"),
    MxTeamTarget("nba", "1901000000501273", "尼克斯"),
    MxTeamTarget("nba", "1901000000501286", "公牛"),
    MxTeamTarget("nba", "1901000000501336", "篮网"),
    MxTeamTarget("nba", "1901000000501281", "76人"),
    MxTeamTarget("nba", "1901000000501320", "爵士"),
    MxTeamTarget("nba", "1901000000501292", "步行者"),
    MxTeamTarget("nba", "1901000000501325", "开拓者"),
    MxTeamTarget("nba", "1901000000501267", "热火"),
    MxTeamTarget("nba", "1901000000501327", "太阳"),
    MxTeamTarget("nba", "1901000000501313", "灰熊"),
    MxTeamTarget("nba", "1901000000501283", "奇才"),
    MxTeamTarget("nba", "1901000000501296", "鹈鹕"),
    MxTeamTarget("nba", "1901000000501294", "雄鹿"),
    MxTeamTarget("nba", "1901000000501321", "国王"),
    MxTeamTarget("nba", "1901000000501298", "猛龙"),
    MxTeamTarget("nba", "1901000000501301", "掘金"),
    MxTeamTarget("nba", "1901000000501284", "老鹰"),
    MxTeamTarget("nba", "1901000000501334", "黄蜂"),
    MxTeamTarget("nba", "1901000000501290", "活塞"),
    MxTeamTarget("nba", "1901000000501279", "魔术"),
    // CBA 20 队（广厦排在浙江前，含「浙江广厦」时先命中广厦）
    MxTeamTarget("cba", "1902000003703693", "广东"),
    MxTeamTarget("cba", "1902000003703827", "辽宁"),
    MxTeamTarget("cba", "1902000003703794", "新疆"),
    MxTeamTarget("cba", "1902000003703898", "上海"),
    MxTeamTarget("cba", "1902000003703393", "山东"),
    MxTeamTarget("cba", "1902000003703741", "北京"),
    MxTeamTarget("cba", "1902000003704000", "北控"),
    MxTeamTarget("cba", "1902000003703766", "江苏"),
    MxTeamTarget("cba", "1902000003703513", "山西"),
    MxTeamTarget("cba", "1902000003703554", "广厦"),
    MxTeamTarget("cba", "1902000003703468", "深圳"),
    MxTeamTarget("cba", "1902000003703643", "四川"),
    MxTeamTarget("cba", "1902000003703965", "福建"),
    MxTeamTarget("cba", "1902000003703870", "吉林"),
    MxTeamTarget("cba", "1902000003703430", "广州"),
    MxTeamTarget("cba", "1902000003703922", "南京"),
    MxTeamTarget("cba", "1902000003703242", "浙江"),
    MxTeamTarget("cba", "1902000003703612", "青岛"),
    MxTeamTarget("cba", "1902000003703584", "天津"),
    MxTeamTarget("cba", "896450245704024064", "宁波")
)

internal val mxTeamAliases: Map<String, String> = mapOf(
    "北京北控" to "北控", "浙江广厦" to "广厦", "同曦" to "南京",
    "费城" to "76人", "费城76人" to "76人"
)

/** 按队名/全称/teamId 解析球队专区；解析不到返回 null（仅支持 NBA/CBA）。 */
internal fun mxResolveTeam(teamName: String, teamId: String = ""): MxTeamTarget? {
    if (teamId.isNotEmpty()) {
        mxTeamTargets.firstOrNull { it.teamId == teamId }?.let { return it }
    }
    val name = teamName.trim().removeSuffix("专区").trim()
    if (name.isEmpty()) return null
    mxTeamTargets.firstOrNull { it.teamId == name }?.let { return it }
    mxTeamTargets.firstOrNull { it.name == name }?.let { return it }
    mxTeamAliases[name]?.let { alias ->
        mxTeamTargets.firstOrNull { it.name == alias }?.let { return it }
    }
    // 全称含简称（如「洛杉矶湖人」「广东宏远」）：取最长命中，同长取先出现
    var best: MxTeamTarget? = null
    for (target in mxTeamTargets) {
        if (name.contains(target.name)) {
            if (best == null || target.name.length > best.name.length) best = target
        }
    }
    if (best != null) return best
    return mxTeamTargets.firstOrNull { it.name.contains(name) }
}

// ── 球队专区抓取（等价 Swift TeamZoneService.fetch + parse）──────────────────

internal object MxTeamService {
    fun fetch(target: MxTeamTarget): MxTeamData {
        val html = mxHttpGet(
            "https://m.hupu.com/${target.league}/team/entry/${target.teamId}",
            userAgent = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) " +
                "AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148"
        )
        return parse(html, target)
    }

    private fun parse(html: String, target: MxTeamTarget): MxTeamData {
        val marker = "<script id=\"__NEXT_DATA__\" type=\"application/json\">"
        val start = html.indexOf(marker)
        if (start < 0) throw Exception("未找到球队数据")
        val jsonStart = start + marker.length
        val end = html.indexOf("</script>", jsonStart)
        if (end < 0) throw Exception("未找到球队数据")
        val root = mxParseJson(html.substring(jsonStart, end))
            ?: throw Exception("球队数据解析失败")
        val pp = root.mxChild("props").mxChild("pageProps")
            ?: throw Exception("球队数据解析失败")

        val hd = pp.mxChild("headerData")
        val header = MxTeamHeader(
            teamId = hd.mxStr("teamId", target.teamId),
            name = hd.mxStr("name"),
            fullName = hd.mxStr("full_name", hd.mxStr("name")),
            enName = hd.mxStr("en_name"),
            arena = hd.mxStr("arena"),
            rank = hd.mxInt("rank"),
            area = hd.mxStr("area"),
            wins = hd.mxInt("wins"),
            losses = hd.mxInt("losses"),
            homeWins = hd.mxInt("homeWins"),
            homeLosses = hd.mxInt("homeLosses"),
            awayWins = hd.mxInt("awayWins"),
            awayLosses = hd.mxInt("awayLosses"),
            logoLink = mxHttps(hd.mxStr("logoLink")),
            followedUserNum = hd.mxInt("followedUserNum") ?: 0
        )

        val anchorMatchId = pp.mxStr("anchorMatchId")
        val allMatches = mutableListOf<MxTeamMatch>()
        var anchorMatch: MxTeamMatch? = null
        for (day in pp.mxObjects("gameList")) {
            val dayKey = day.mxStr("day")
            val dayBlock = day.mxStr("dayBlock")
            for (m in day.mxObjects("matchList")) {
                val mid = m.mxStr("matchId")
                if (mid.isEmpty()) continue
                val front = m.mxChild("frontEndMatchStatus")
                val item = MxTeamMatch(
                    matchId = mid,
                    dayKey = dayKey,
                    dayBlock = dayBlock,
                    matchStatus = m.mxStr("matchStatus"),
                    matchStatusChinese = m.mxStr("matchStatusChinese"),
                    frontStatusDesc = front.mxStr("desc"),
                    matchTime = m.mxStr("matchTime"),
                    startTimeMillis = m.mxLong("chinaStartTime")
                        ?: ((m.mxLong("beginTime") ?: 0L) * 1000),
                    homeTeamId = m.mxStr("homeTeamId"),
                    awayTeamId = m.mxStr("awayTeamId"),
                    homeTeamName = m.mxStr("homeTeamName"),
                    awayTeamName = m.mxStr("awayTeamName"),
                    homeTeamLogo = mxHttps(m.mxStr("homeTeamLogo")),
                    awayTeamLogo = mxHttps(m.mxStr("awayTeamLogo")),
                    homeScore = m.mxInt("homeScore") ?: 0,
                    awayScore = m.mxInt("awayScore") ?: 0,
                    leagueType = m.mxStr("leagueType", target.league.uppercase()),
                    competitionStageDesc = m.mxStr("competitionStageDesc"),
                    liveUrl = m.mxStr("liveUrl")
                )
                allMatches.add(item)
                if (anchorMatchId.isNotEmpty() && mid == anchorMatchId) {
                    anchorMatch = item
                }
            }
        }
        if (anchorMatch == null) {
            anchorMatch = allMatches.firstOrNull { it.isLive || it.isUpcoming }
                ?: allMatches.lastOrNull()
        }

        val news = pp.mxObjects("newData").mapNotNull { n ->
            val tid = n.mxStr("tid")
            val title = n.mxStr("title")
            if (tid.isEmpty() || title.isEmpty()) return@mapNotNull null
            MxTeamNews(
                id = n.mxStr("nid", tid),
                tid = tid,
                title = title,
                img = mxHttps(n.mxStr("img")),
                replies = n.mxInt("replies") ?: 0,
                lights = n.mxInt("lights") ?: 0,
                publishTime = n.mxStr("publishTime")
            )
        }

        val players = pp.mxObjects("players").mapIndexedNotNull { index, p ->
            val name = p.mxStr("player_name")
            if (name.isEmpty()) return@mapIndexedNotNull null
            MxRosterPlayer(
                id = p.mxStr("playerId", "$index-$name"),
                name = name,
                avatar = mxHttps(p.mxStr("player_header", p.mxStr("player_header_big"))),
                number = p.mxStr("number"),
                position = p.mxStr("position"),
                isInjured = (p.mxInt("is_injured") ?: 0) != 0,
                gamesPlayedStart = p.mxStr("game_played_start"),
                minutes = p.mxStr("min", "-"),
                pts = p.mxStr("pts", "-"),
                reb = p.mxStr("reb", "-"),
                ast = p.mxStr("asts", "-"),
                fgp = p.mxStr("fgp", "-"),
                tpp = p.mxStr("tpp", "-"),
                ftp = p.mxStr("ftp", "-"),
                stl = p.mxStr("stl", "-"),
                blk = p.mxStr("blk", "-"),
                turnover = p.mxStr("to", "-")
            )
        }

        val managers = pp.mxObjects("managers").mapIndexedNotNull { index, m ->
            val name = m.mxStr("name")
            if (name.isEmpty()) return@mapIndexedNotNull null
            MxTeamManager(
                id = m.mxStr("id", "$index-$name"),
                name = name,
                engName = m.mxStr("eng_name"),
                categoryName = m.mxStr("category_name", "教练"),
                photo = mxHttps(m.mxStr("photo"))
            )
        }

        val currentData = pp.mxChild("currentData")
        val history = pp.mxChild("historyData")
        val historyAvg = history.mxChild("avg")
        val historySum = history.mxChild("sum")

        val rawSalary = pp.mxChild("salaryData")
        val plates = rawSalary.mxObjects("salaryGeneralViewPlate").map { plate ->
            MxSalaryPlate(
                title = plate.mxStr("leftTitle", plate.mxStr("title")),
                value = plate.mxStr("value"),
                allianceRankingNum = plate.mxInt("allianceRankingNum"),
                details = plate.mxObjects("items").map {
                    it.mxStr("name") to it.mxStr("value")
                }
            )
        }
        val seasonHeads = rawSalary?.get("seasonSalaryHeads").mxArr()?.map { el ->
            if (el.isJsonPrimitive) el.asString.trim() else ""
        } ?: emptyList()
        val salaryPlayers = rawSalary.mxObjects("items").mapIndexedNotNull { index, sp ->
            val name = sp.mxStr("playerName")
            if (name.isEmpty()) return@mapIndexedNotNull null
            MxSalaryPlayer(
                id = sp.mxStr("playerId", "$index-$name"),
                playerName = name,
                avatarUrl = mxHttps(sp.mxStr("playerAvatarUrl")),
                age = sp.mxStr("age"),
                seasonSalaries = sp.mxObjects("seasonSalaryInfos").map { cell ->
                    MxSalaryCell(
                        seasonSalary = cell.mxStr("seasonSalary", "-"),
                        salaryOption = cell.mxStr("salaryOption")
                    )
                }
            )
        }

        val records = pp.mxChild("teamRecords")
        val honors = pp.mxObjects("teamHonor").mapNotNull { honor ->
            val title = honor.mxStr("cnTeamAwardType")
            val seasons = honor.get("seasonList").mxArr()?.mapNotNull { el ->
                if (el.isJsonPrimitive) el.asString.trim().ifEmpty { null } else null
            } ?: emptyList()
            if (title.isEmpty() || seasons.isEmpty()) null
            else MxTeamHonor(title, seasons)
        }
        val retired = pp.mxObjects("playerRetired").mapIndexedNotNull { index, r ->
            val name = r.mxStr("player_name")
            if (name.isEmpty()) return@mapIndexedNotNull null
            MxRetiredPlayer(
                id = r.mxStr("id", "$index-$name"),
                shirtNumber = r.mxStr("shirt_number"),
                playerName = name,
                position = r.mxStr("positionZhName"),
                careerTime = r.mxStr("careertime"),
                retiredTime = r.mxStr("retiredtime")
            )
        }

        return MxTeamData(
            league = target.league,
            teamId = target.teamId,
            header = header,
            anchorMatchId = anchorMatchId,
            anchorMatch = anchorMatch,
            news = news,
            matches = allMatches,
            players = players,
            managers = managers,
            currentSeason = currentData.mxStr("season"),
            regularStats = parseMetrics(currentData.mxObjects("regular")),
            playoffStats = parseMetrics(currentData.mxObjects("playoff")),
            historyAvgRegular = parseMatrix(historyAvg?.get("regular")),
            historyAvgPlayoff = parseMatrix(historyAvg?.get("playoff")),
            historySumRegular = parseMatrix(historySum?.get("regular")),
            historySumPlayoff = parseMatrix(historySum?.get("playoff")),
            salary = MxTeamSalary(
                lastModifyDate = rawSalary.mxStr("lastModifyDate"),
                plates = plates,
                seasonHeads = seasonHeads,
                items = salaryPlayers
            ),
            recordsRegular = parseRecords(records.mxObjects("regular")),
            recordsPlayoff = parseRecords(records.mxObjects("playoff")),
            honors = honors,
            retiredPlayers = retired
        )
    }

    private fun parseMetrics(raw: List<JsonObject>): List<MxTeamMetric> =
        raw.mapNotNull { item ->
            val cnName = item.mxStr("cnName")
            if (cnName.isEmpty()) return@mapNotNull null
            MxTeamMetric(
                name = item.mxStr("name"),
                cnName = cnName,
                quota = item.mxStr("quota", "-"),
                rank = item.mxInt("rank") ?: 0,
                leagueAvgValue = item.mxStr("leagueAvgValue"),
                leagueMaxValue = item.mxStr("leagueMaxValue"),
                category = item.mxStr("category", "其他数据")
            )
        }

    private fun parseRecords(raw: List<JsonObject>): List<MxTeamRecord> =
        raw.mapNotNull { record ->
            val cn = record.mxStr("chineseName")
            if (cn.isEmpty()) return@mapNotNull null
            MxTeamRecord(
                chineseName = cn,
                playerName = record.mxStr("playerName"),
                photo = mxHttps(record.mxStr("photo")),
                value = record.mxStr("value")
            )
        }

    private fun parseMatrix(raw: com.google.gson.JsonElement?): List<List<String>> {
        val rows = raw.mxArr() ?: return emptyList()
        return rows.mapNotNull { rowEl ->
            val row = rowEl.mxArr() ?: return@mapNotNull null
            row.map { cell ->
                if (cell.isJsonPrimitive) cell.asString.trim() else ""
            }
        }
    }
}

// ── 球队专区页：资讯 / 赛程 / 球员 / 数据 / 薪资 / 队史 六标签 ───────────────

internal data class MxDetailSheet(
    val title: String,
    val subtitle: String,
    val lines: List<Pair<String, String>>
)

@Composable
fun TeamZoneScreen(
    teamName: String,
    matchScraper: HupuMatchScraper,
    onBack: () -> Unit = {},
    onPostClick: (String) -> Unit = {},
    onMatchClick: (MatchItem) -> Unit = {},
    onPlayerClick: (playerId: String, playerName: String, league: String) -> Unit =
        { _, _, _ -> },
    teamId: String = ""
) {
    val target = remember(teamName, teamId) { mxResolveTeam(teamName, teamId) }
    val tabs = listOf("资讯", "赛程", "球员", "数据", "薪资", "队史")
    var tab by remember(teamName, teamId) { mutableStateOf(0) }
    var data by remember(teamName, teamId) { mutableStateOf<MxTeamData?>(null) }
    var loading by remember(teamName, teamId) { mutableStateOf(false) }
    var error by remember(teamName, teamId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(teamName, teamId) { mutableStateOf(0) }
    var detailSheet by remember(teamName, teamId) { mutableStateOf<MxDetailSheet?>(null) }

    LaunchedEffect(teamName, teamId, reloadKey) {
        if (target == null) {
            error = "该球队暂无专区数据（球队专区仅支持 NBA / CBA 球队）"
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            data = withContext(Dispatchers.IO) {
                try {
                    MxTeamService.fetch(target)
                } catch (e: Exception) {
                    // entry 页失败时用 shared 赛程兜底，至少赛程标签可用
                    mxTeamFallbackFromSchedule(matchScraper, target) ?: throw e
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (data == null) error = e.message ?: "加载失败"
        }
        loading = false
    }

    fun openPlayer(
        id: String,
        name: String,
        teamData: MxTeamData,
        fallbackLines: List<Pair<String, String>>
    ) {
        val trimmed = id.trim()
        if (trimmed.isNotEmpty() && trimmed.all { it.isDigit() }) {
            onPlayerClick(trimmed, name, teamData.league.uppercase())
        } else {
            detailSheet = MxDetailSheet(name, teamData.header.fullName, fallbackLines)
        }
    }

    fun openDetail(
        title: String,
        subtitle: String,
        lines: List<Pair<String, String>>
    ) {
        detailSheet = MxDetailSheet(title, subtitle, lines.filter { it.second.isNotEmpty() })
    }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        MxTopBar(
            title = data?.header?.fullName?.ifEmpty { "球队专区" } ?: "球队专区",
            onBack = onBack
        ) {
            MxRefreshButton { reloadKey++ }
        }
        val current = data
        when {
            loading && current == null -> MxLoadingError()
            error != null && current == null -> MxLoadingError(error) { reloadKey++ }
            current == null -> MxLoadingError()
            else -> Column(Modifier.fillMaxSize()) {
                MxTeamHeaderView(
                    data = current,
                    onRankClick = { tab = 3 },
                    onAnchorClick = { match -> onMatchClick(match.toMatchItem()) }
                )
                HorizontalDivider(thickness = 0.5.dp, color = DividerColor)
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    MxSegmented(
                        labels = tabs,
                        selected = tab,
                        modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) { tab = it }
                }
                HorizontalDivider(thickness = 0.5.dp, color = DividerColor)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (tab) {
                        0 -> MxTeamNewsTab(current, onPostClick)
                        1 -> MxTeamScheduleTab(current, onMatchClick)
                        2 -> MxTeamPlayersTab(
                            data = current,
                            onPlayer = { id, name, lines ->
                                openPlayer(id, name, current, lines)
                            },
                            onDetail = { title, subtitle, lines ->
                                openDetail(title, subtitle, lines)
                            }
                        )
                        3 -> MxTeamStatsTab(current) { title, subtitle, lines ->
                            openDetail(title, subtitle, lines)
                        }
                        4 -> MxTeamSalaryTab(
                            data = current,
                            onPlayer = { id, name, lines ->
                                openPlayer(id, name, current, lines)
                            },
                            onDetail = { title, subtitle, lines ->
                                openDetail(title, subtitle, lines)
                            }
                        )
                        else -> MxTeamHistoryTab(
                            data = current,
                            onPlayer = { id, name, lines ->
                                openPlayer(id, name, current, lines)
                            },
                            onDetail = { title, subtitle, lines ->
                                openDetail(title, subtitle, lines)
                            }
                        )
                    }
                }
            }
        }
    }

    detailSheet?.let { sheet ->
        MxDetailDialog(
            title = sheet.title,
            subtitle = sheet.subtitle,
            lines = sheet.lines,
            onClose = { detailSheet = null }
        )
    }
}

/** entry 页抓取失败兜底：shared 赛程里过滤该队比赛，组装最小专区数据。 */
private suspend fun mxTeamFallbackFromSchedule(
    matchScraper: HupuMatchScraper,
    target: MxTeamTarget
): MxTeamData? {
    val tag = if (target.league == "cba") MatchTag.CBA else MatchTag.NBA
    val schedule = runCatching { matchScraper.fetchSchedule(tag) }.getOrNull()
        ?: return null
    val matches = schedule.days.flatMap { day ->
        day.matches.filter { match ->
            match.sides.any { side ->
                side.name.contains(target.name) || target.name.contains(side.name)
            }
        }.map { match ->
            val away = match.sides.getOrNull(0)
            val home = match.sides.getOrNull(1)
            MxTeamMatch(
                matchId = match.matchId,
                dayKey = day.date.replace("-", ""),
                dayBlock = day.label,
                matchStatus = match.status,
                matchStatusChinese = match.statusDesc,
                frontStatusDesc = "",
                matchTime = day.date,
                startTimeMillis = match.startTimeMillis,
                homeTeamId = home?.memberId ?: "",
                awayTeamId = away?.memberId ?: "",
                homeTeamName = home?.name ?: "",
                awayTeamName = away?.name ?: "",
                homeTeamLogo = home?.logo ?: "",
                awayTeamLogo = away?.logo ?: "",
                homeScore = home?.score?.toIntOrNull() ?: 0,
                awayScore = away?.score?.toIntOrNull() ?: 0,
                leagueType = target.league.uppercase(),
                competitionStageDesc = match.competition,
                liveUrl = match.liveRoomLink
            )
        }
    }
    if (matches.isEmpty()) return null
    val anchor = matches.firstOrNull { it.isLive || it.isUpcoming } ?: matches.last()
    val logo = matches.firstNotNullOfOrNull { match ->
        when {
            match.homeTeamName.contains(target.name) -> match.homeTeamLogo
            match.awayTeamName.contains(target.name) -> match.awayTeamLogo
            else -> null
        }
    } ?: ""
    return MxTeamData(
        league = target.league,
        teamId = target.teamId,
        header = MxTeamHeader(
            teamId = target.teamId, name = target.name, fullName = target.name,
            enName = "", arena = "", rank = null, area = "",
            wins = null, losses = null, homeWins = null, homeLosses = null,
            awayWins = null, awayLosses = null, logoLink = logo,
            followedUserNum = 0
        ),
        anchorMatchId = anchor.matchId,
        anchorMatch = anchor,
        news = emptyList(),
        matches = matches,
        players = emptyList(),
        managers = emptyList(),
        currentSeason = "",
        regularStats = emptyList(),
        playoffStats = emptyList(),
        historyAvgRegular = emptyList(),
        historyAvgPlayoff = emptyList(),
        historySumRegular = emptyList(),
        historySumPlayoff = emptyList(),
        salary = MxTeamSalary("", emptyList(), emptyList(), emptyList()),
        recordsRegular = emptyList(),
        recordsPlayoff = emptyList(),
        honors = emptyList(),
        retiredPlayers = emptyList()
    )
}

@Composable
internal fun MxTeamHeaderView(
    data: MxTeamData,
    onRankClick: () -> Unit,
    onAnchorClick: (MxTeamMatch) -> Unit
) {
    val info = data.header
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MxLogo(info.logoLink, size = 72, corner = 8)
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    info.fullName, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    color = TextPrimary, maxLines = 1
                )
                if (info.enName.isNotEmpty()) {
                    Text(info.enName, fontSize = 13.sp, color = TextSecondary, maxLines = 1)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (info.hasStandingRecord) {
                    Text(
                        info.rankDisplayText, fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold, color = HupuRed,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp))
                            .clickable { onRankClick() }
                    )
                    if (info.wins != null && info.losses != null) {
                        Text(
                            "${info.wins} 胜 ${info.losses} 负", fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                    if (info.homeWins != null && info.homeLosses != null) {
                        Text(
                            "主场 ${info.homeWins}-${info.homeLosses}", fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                    if (info.awayWins != null && info.awayLosses != null) {
                        Text(
                            "客场 ${info.awayWins}-${info.awayLosses}", fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
                if (info.arena.isNotEmpty()) {
                    Text(info.arena, fontSize = 12.sp, color = TextSecondary, maxLines = 1)
                }
                if (info.followedUserNum > 0) {
                    Text(
                        "关注 ${info.followedUserNum}", fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
            }
            data.anchorMatch?.let { anchor ->
                Row(
                    Modifier.clip(RoundedCornerShape(6.dp))
                        .clickable { onAnchorClick(anchor) }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        anchor.headerTimeText, fontSize = 12.sp, color = TextSecondary
                    )
                    Text(
                        "${anchor.awayTeamName} @ ${anchor.homeTeamName}",
                        fontSize = 12.sp, color = TextPrimary, maxLines = 1
                    )
                    if (!anchor.isUpcoming) {
                        Text(
                            "${anchor.awayScore} : ${anchor.homeScore}",
                            fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                    Text(
                        if (anchor.isLive) anchor.liveStatusText
                        else anchor.matchStatusChinese,
                        fontSize = 12.sp,
                        color = if (anchor.isLive) HupuRed else TextSecondary
                    )
                    Text(
                        "›", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
internal fun MxTeamNewsTab(data: MxTeamData, onPostClick: (String) -> Unit) {
    if (data.news.isEmpty()) {
        MxEmpty("暂无资讯")
        return
    }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 14.dp)
    ) {
        itemsIndexed(data.news, key = { _, item -> item.id }) { index, item ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(
                        TextSecondary.copy(alpha = if (index % 2 == 1) 0.10f else 0.045f)
                    )
                    .border(1.dp, TextSecondary.copy(alpha = 0.20f), RoundedCornerShape(12.dp))
                    .clickable { onPostClick(item.tid) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.img.isNotEmpty()) {
                    Box(
                        Modifier.width(96.dp).height(64.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(TextSecondary.copy(alpha = 0.12f))
                    ) {
                        AsyncImage(
                            model = item.img, contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        item.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        color = TextPrimary, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, lineHeight = 21.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (item.publishTime.isNotEmpty()) {
                            Text(item.publishTime, fontSize = 12.sp, color = TextSecondary)
                        }
                        Text("回复 ${item.replies}", fontSize = 12.sp, color = TextSecondary)
                        if (item.lights > 0) {
                            Text("亮了 ${item.lights}", fontSize = 12.sp, color = TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MxTeamScheduleTab(data: MxTeamData, onMatchClick: (MatchItem) -> Unit) {
    if (data.matches.isEmpty()) {
        MxEmpty("暂无赛程")
        return
    }
    val grouped = data.matches.groupBy { it.monthKey }
    val months = grouped.keys.sorted()
    val listState = rememberLazyListState()
    // 打开定位到锚点比赛所在月份（Mac 版 List 无定位，桌面补上）
    LaunchedEffect(data.teamId, data.anchorMatchId) {
        val anchor = data.anchorMatch ?: return@LaunchedEffect
        var flat = 0
        for (month in months) {
            val monthMatches = grouped[month] ?: emptyList()
            val indexInMonth = monthMatches.indexOfFirst { it.matchId == anchor.matchId }
            if (indexInMonth >= 0) {
                runCatching { listState.scrollToItem(flat + 1 + indexInMonth) }
                break
            }
            flat += 1 + monthMatches.size
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp)
    ) {
        months.forEach { month ->
            item(key = "month-$month") {
                Text(
                    month, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    color = TextSecondary,
                    modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)
                )
            }
            items(grouped[month] ?: emptyList(), key = { it.matchId }) { match ->
                MxTeamScheduleRow(match, data.teamId) {
                    onMatchClick(match.toMatchItem())
                }
                HorizontalDivider(thickness = 0.5.dp, color = DividerColor)
            }
        }
    }
}

@Composable
internal fun MxTeamScheduleRow(
    match: MxTeamMatch,
    teamId: String,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onClick() }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.width(76.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                match.shortDateText, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                color = TextPrimary, maxLines = 1
            )
            Text(match.timeOnlyText, fontSize = 11.sp, color = TextSecondary)
        }
        MxTeamCell(match.awayTeamName, match.awayTeamLogo, match.awayTeamId == teamId)
        Text(
            if (match.isUpcoming) "vs" else "${match.awayScore} : ${match.homeScore}",
            fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary,
            textAlign = TextAlign.Center, modifier = Modifier.width(76.dp)
        )
        MxTeamCell(match.homeTeamName, match.homeTeamLogo, match.homeTeamId == teamId)
        Spacer(Modifier.weight(1f))
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                if (match.isLive) match.liveStatusText else match.matchStatusChinese,
                fontSize = 12.sp,
                color = if (match.isLive) HupuRed else TextSecondary,
                maxLines = 1
            )
            if (match.competitionStageDesc.isNotEmpty()) {
                Text(
                    match.competitionStageDesc, fontSize = 11.sp,
                    color = TextSecondary, maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun MxTeamCell(name: String, logo: String, highlight: Boolean) {
    Row(
        Modifier.width(150.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MxLogo(logo, size = 26)
        Text(
            name, fontSize = 13.sp, color = TextPrimary, maxLines = 1,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun MxTeamPlayersTab(
    data: MxTeamData,
    onPlayer: (String, String, List<Pair<String, String>>) -> Unit,
    onDetail: (String, String, List<Pair<String, String>>) -> Unit
) {
    val players = data.players.sortedByDescending { it.ptsDouble }
    if (players.isEmpty() && data.managers.isEmpty()) {
        MxEmpty("暂无球员数据")
        return
    }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(vertical = 20.dp)
    ) {
        if (data.managers.isNotEmpty()) {
            item(key = "managers") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "教练组", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        data.managers.forEach { manager ->
                            Column(
                                Modifier.clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        onDetail(
                                            manager.name, data.header.fullName,
                                            listOf(
                                                "职务" to manager.categoryName,
                                                "英文名" to manager.engName,
                                                "球队" to data.header.fullName
                                            )
                                        )
                                    }
                                    .padding(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                MxAvatar(manager.photo, size = 52)
                                Text(
                                    manager.name, fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium, color = TextPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    manager.categoryName, fontSize = 11.sp,
                                    color = TextSecondary, maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
        item(key = "roster") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "球员场均数据", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                MxTableCard {
                    Column(Modifier.horizontalScroll(rememberScrollState())) {
                        val headers = listOf(
                            "球员" to 150, "号码" to 52, "位置" to 64, "首发" to 76,
                            "时间" to 56, "得分" to 56, "篮板" to 56, "助攻" to 56,
                            "投篮%" to 64, "三分%" to 64, "罚球%" to 64, "抢断" to 56,
                            "盖帽" to 56, "失误" to 56
                        )
                        Row(
                            Modifier.height(44.dp)
                                .background(TextSecondary.copy(alpha = 0.10f))
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            headers.forEachIndexed { index, (label, width) ->
                                Text(
                                    label, fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextSecondary, maxLines = 1,
                                    textAlign = if (index == 0) TextAlign.Start
                                    else TextAlign.End,
                                    modifier = Modifier.width(width.dp)
                                )
                            }
                        }
                        players.forEachIndexed { index, player ->
                            Row(
                                Modifier
                                    .background(
                                        if (index % 2 == 1)
                                            TextSecondary.copy(alpha = 0.05f)
                                        else Color.Transparent
                                    )
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    Modifier.width(150.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        Modifier.clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                onPlayer(
                                                    player.id, player.name,
                                                    listOf(
                                                        "号码" to player.number,
                                                        "位置" to player.position,
                                                        "场均得分" to player.pts,
                                                        "场均篮板" to player.reb,
                                                        "场均助攻" to player.ast,
                                                        "球队" to data.header.fullName
                                                    )
                                                )
                                            },
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        MxAvatar(player.avatar, size = 26)
                                        Text(
                                            player.name, fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = HupuRed, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (player.isInjured) {
                                        Text(
                                            "伤", fontSize = 10.sp, color = Color.White,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(HupuRed)
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                MxValueCell(player.number, 52)
                                MxValueCell(player.position, 64)
                                MxValueCell(player.gamesPlayedStart, 76)
                                MxValueCell(player.minutes, 56)
                                MxValueCell(player.pts, 56, bold = true)
                                MxValueCell(player.reb, 56)
                                MxValueCell(player.ast, 56)
                                MxValueCell(player.fgp, 64)
                                MxValueCell(player.tpp, 64)
                                MxValueCell(player.ftp, 64)
                                MxValueCell(player.stl, 56)
                                MxValueCell(player.blk, 56)
                                MxValueCell(player.turnover, 56)
                            }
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
        }
    }
}

@Composable
internal fun MxValueCell(text: String, width: Int, bold: Boolean = false) {
    Text(
        text.ifEmpty { "-" }, fontSize = 12.sp, color = TextPrimary,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        textAlign = TextAlign.End, maxLines = 1,
        modifier = Modifier.width(width.dp)
    )
}

@Composable
internal fun MxTeamStatsTab(
    data: MxTeamData,
    onDetail: (String, String, List<Pair<String, String>>) -> Unit
) {
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        contentPadding = PaddingValues(vertical = 20.dp)
    ) {
        if (data.currentSeason.isNotEmpty()) {
            item(key = "season") {
                Text(
                    "${data.currentSeason} 赛季", fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, color = TextPrimary
                )
            }
        }
        item(key = "regular") {
            MxTeamMetricSection("常规赛球队数据", data.regularStats, onDetail)
        }
        item(key = "playoff") {
            MxTeamMetricSection("季后赛球队数据", data.playoffStats, onDetail)
        }
        item(key = "hist-avg-regular") {
            MxTeamMatrixSection("队史场均（常规赛）", data.historyAvgRegular, onDetail)
        }
        item(key = "hist-avg-playoff") {
            MxTeamMatrixSection("队史场均（季后赛）", data.historyAvgPlayoff, onDetail)
        }
        item(key = "hist-sum-regular") {
            MxTeamMatrixSection("队史总计（常规赛）", data.historySumRegular, onDetail)
        }
        item(key = "hist-sum-playoff") {
            MxTeamMatrixSection("队史总计（季后赛）", data.historySumPlayoff, onDetail)
        }
        if (data.regularStats.isEmpty() && data.playoffStats.isEmpty()) {
            item(key = "empty") {
                Text("暂无球队数据", fontSize = 13.sp, color = TextSecondary)
            }
        }
    }
}

@Composable
internal fun MxTeamMetricSection(
    title: String,
    metrics: List<MxTeamMetric>,
    onDetail: (String, String, List<Pair<String, String>>) -> Unit
) {
    if (metrics.isEmpty()) return
    val categories = metrics.groupBy { it.category }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        categories.keys.sorted().forEach { category ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    category, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                val categoryMetrics = categories[category] ?: emptyList()
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    categoryMetrics.chunked(3).forEach { rowMetrics ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowMetrics.forEach { metric ->
                                Column(
                                    Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                        .background(TextSecondary.copy(alpha = 0.06f))
                                        .clickable {
                                            onDetail(
                                                metric.cnName, category,
                                                listOf(
                                                    "球队数值" to metric.quota,
                                                    "联盟排名" to if (metric.rank > 0)
                                                        "第 ${metric.rank}" else "",
                                                    "联盟平均" to metric.leagueAvgValue,
                                                    "联盟最高" to metric.leagueMaxValue
                                                )
                                            )
                                        }
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        metric.cnName, fontSize = 11.sp,
                                        color = TextSecondary, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            metric.quota, fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary, maxLines = 1
                                        )
                                        if (metric.rank > 0) {
                                            Text(
                                                "联盟第 ${metric.rank}", fontSize = 11.sp,
                                                color = if (metric.rank <= 5) HupuRed
                                                else TextSecondary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    if (metric.leagueAvgValue.isNotEmpty()) {
                                        Text(
                                            "联盟平均 ${metric.leagueAvgValue}",
                                            fontSize = 10.sp, color = TextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            repeat(3 - rowMetrics.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MxTeamMatrixSection(
    title: String,
    rows: List<List<String>>,
    onDetail: (String, String, List<Pair<String, String>>) -> Unit
) {
    if (rows.size <= 1) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        MxStatsTableView(
            table = MxStatsTable(
                headers = rows.first(),
                rows = rows.drop(1)
            ),
            firstColumnWidth = 110,
            columnWidth = 72,
            onRowClick = { row ->
                val heads = rows.first()
                onDetail(
                    row.firstOrNull() ?: title, title,
                    row.mapIndexed { index, value ->
                        (heads.getOrNull(index) ?: "数据") to value
                    }
                )
            }
        )
    }
}

@Composable
internal fun MxTeamSalaryTab(
    data: MxTeamData,
    onPlayer: (String, String, List<Pair<String, String>>) -> Unit,
    onDetail: (String, String, List<Pair<String, String>>) -> Unit
) {
    if (!data.salary.hasContent) {
        MxEmpty("暂无薪资数据")
        return
    }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(vertical = 20.dp)
    ) {
        if (data.salary.plates.isNotEmpty()) {
            item(key = "plates") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    data.salary.plates.chunked(3).forEach { rowPlates ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowPlates.forEach { plate ->
                                Column(
                                    Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                        .background(TextSecondary.copy(alpha = 0.06f))
                                        .clickable {
                                            onDetail(
                                                plate.title, data.header.fullName,
                                                listOf(
                                                    "数值" to plate.value,
                                                    "联盟排名" to
                                                        (plate.allianceRankingNum
                                                            ?.let { "第 $it" } ?: "")
                                                ) + plate.details
                                            )
                                        }
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        plate.title, fontSize = 11.sp,
                                        color = TextSecondary, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            plate.value, fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary, maxLines = 1
                                        )
                                        val rank = plate.allianceRankingNum
                                        if (rank != null && rank > 0) {
                                            Text(
                                                "联盟第 $rank", fontSize = 11.sp,
                                                color = TextSecondary, maxLines = 1
                                            )
                                        }
                                    }
                                    plate.details.forEach { detail ->
                                        Row {
                                            Text(
                                                detail.first, fontSize = 11.sp,
                                                color = TextSecondary,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                detail.second, fontSize = 11.sp,
                                                color = TextPrimary, maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                            repeat(3 - rowPlates.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        if (data.salary.items.isNotEmpty()) {
            item(key = "salary-table") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "球员薪资", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    MxTableCard {
                        Column(Modifier.horizontalScroll(rememberScrollState())) {
                            Row(
                                Modifier.height(44.dp)
                                    .background(TextSecondary.copy(alpha = 0.10f))
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Text(
                                    "球员", fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextSecondary,
                                    modifier = Modifier.width(150.dp)
                                )
                                MxHeaderCell("年龄", 52)
                                data.salary.seasonHeads.forEach { head ->
                                    MxHeaderCell(head, 110)
                                }
                            }
                            data.salary.items.forEachIndexed { index, player ->
                                Row(
                                    Modifier
                                        .background(
                                            if (index % 2 == 1)
                                                TextSecondary.copy(alpha = 0.05f)
                                            else Color.Transparent
                                        )
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Row(
                                        Modifier.width(150.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                val heads = data.salary.seasonHeads
                                                onPlayer(
                                                    player.id, player.playerName,
                                                    listOf("年龄" to player.age) +
                                                        player.seasonSalaries
                                                            .mapIndexed { i, cell ->
                                                                (heads.getOrNull(i) ?: "赛季") to
                                                                    if (cell.salaryOption
                                                                            .isEmpty()
                                                                    ) cell.seasonSalary
                                                                    else "${cell.seasonSalary}" +
                                                                        "（${cell.salaryOption}）"
                                                            }
                                                )
                                            },
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        MxAvatar(player.avatarUrl, size = 26)
                                        Text(
                                            player.playerName, fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = HupuRed, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    MxValueCell(player.age, 52)
                                    player.seasonSalaries.forEach { cell ->
                                        Column(
                                            Modifier.width(110.dp),
                                            horizontalAlignment = Alignment.End,
                                            verticalArrangement = Arrangement.spacedBy(1.dp)
                                        ) {
                                            Text(
                                                cell.seasonSalary, fontSize = 12.sp,
                                                color = TextPrimary, maxLines = 1,
                                                textAlign = TextAlign.End
                                            )
                                            if (cell.salaryOption.isNotEmpty()) {
                                                Text(
                                                    cell.salaryOption, fontSize = 10.sp,
                                                    color = TextSecondary, maxLines = 1,
                                                    textAlign = TextAlign.End
                                                )
                                            }
                                        }
                                    }
                                }
                                if (index < data.salary.items.lastIndex) {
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
        if (data.salary.lastModifyDate.isNotEmpty()) {
            item(key = "salary-date") {
                Text(
                    "更新于 ${data.salary.lastModifyDate}", fontSize = 11.sp,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
