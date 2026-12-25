package com.hupux.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.google.gson.JsonObject
import com.hupux.desktop.ui.theme.AppBg
import com.hupux.desktop.ui.theme.DividerColor
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import kotlin.math.floor
import kotlin.math.roundToInt

// ─────────────────────────────────────────────────────────────────────────────
// 球员详情（复刻 Mac 版 PlayerDetailView.swift + PlayerDetailService.swift）
//
// shared 没有球员详情接口，故在 Kotlin 侧用 HttpURLConnection 直连与 Swift
// PlayerDetailService 完全相同的虎扑接口：
//   games.mobileapi.hupu.com/1/8.2.10/basketballapi 下的
//   playerPageHeadInfo / playerInfo / playerSeasonStats / shootHotMap /
//   playerAllSeasonStats / playerCareerStats / playerAwardList /
//   playerAllMatchStats / news/v3/playerNewsById / playerInjuryList
// 请求头（iPhone UA + Referer offline-download.hupu.com）与 Swift 一致。
// 未移植（Mac 版同样未移植）：单项排名/获奖名单/同属性/选秀/薪资榜弹窗、梗标签。
// ─────────────────────────────────────────────────────────────────────────────

internal data class MxPlayerTeamHistory(
    val teamId: String,
    val leagueType: String,
    val teamName: String,
    val teamFullName: String,
    val logoLink: String
)

internal data class MxPlayerProfile(
    val playerId: String,
    val name: String,
    val alias: String,
    val engName: String,
    val photo: String,
    val bigPhoto: String,
    val position: String,
    val number: String,
    val age: String,
    val height: String,
    val weight: String,
    val wingspan: String,
    val standingReach: String,
    val birthDate: String,
    val country: String,
    val nativePlace: String,
    val collegeSchool: String,
    val highSchool: String,
    val draftYear: String,
    val draftRound: Int?,
    val draftPick: Int?,
    val cbaDraftYear: String,
    val cbaDraftRound: Int?,
    val cbaDraftPick: Int?,
    val salary: Long?,
    val wage: String,
    val contractDetails: String,
    val cbaContractDetails: String,
    val bioInfo: String,
    val teamId: String,
    val teamName: String,
    val teamLogoLink: String,
    val teamInfoList: List<MxPlayerTeamHistory>
) {
    /** 竖版头像 URL：去掉原有 OSS 缩略参数，统一 240 高居中裁切（Swift 同逻辑）。 */
    val displayAvatar: String
        get() {
            val raw = mxHttps(bigPhoto.ifEmpty { photo })
            if (raw.isEmpty() || !raw.contains("hoopchina.com.cn")) return raw
            return raw.substringBefore("?") +
                "?x-oss-process=image/resize,m_lfit,h_240/crop,w_195,g_center"
        }

    val formattedHeight: String get() = mxFormatCm(height)
    val formattedWingspan: String get() = mxFormatCm(wingspan)
    val formattedStandingReach: String get() = mxFormatCm(standingReach)

    val formattedWeight: String
        get() {
            val s = weight.trim()
            if (s.isEmpty() || s == "0" || s == "0.0") return ""
            if (s.lowercase().contains("kg") || s.contains("公斤")) return s
            val v = s.toDoubleOrNull() ?: return s
            if (v <= 0) return ""
            return if (v == floor(v)) "${v.toInt()}kg"
            else String.format(java.util.Locale.CHINA, "%.1fkg", v)
        }

    val draftDisplayText: String
        get() {
            if (draftYear.isNotEmpty() && draftYear != "0") {
                val r = draftRound
                val p = draftPick
                return if (r != null && p != null && r > 0 && p > 0)
                    "${draftYear}年 第${r}轮第${p}顺位" else "${draftYear}年"
            }
            if (cbaDraftYear.isNotEmpty() && cbaDraftYear != "0") {
                val r = cbaDraftRound
                val p = cbaDraftPick
                return if (r != null && p != null && r > 0 && p > 0)
                    "CBA ${cbaDraftYear}年 第${r}轮第${p}顺位" else "CBA ${cbaDraftYear}年"
            }
            return ""
        }

    val formattedSalary: String
        get() {
            val s = salary
            if (s != null && s > 0) {
                if (s >= 10_000) {
                    val wan = s / 10_000.0
                    return if (wan == floor(wan)) "${wan.toInt()}万美元"
                    else String.format(java.util.Locale.CHINA, "%.0f万美元", wan)
                }
                return "${s}美元"
            }
            return wage
        }

    val contractLines: List<String>
        get() {
            val raw = contractDetails.ifEmpty { cbaContractDetails }
            if (raw.isEmpty()) return emptyList()
            return raw.lines()
                .map { it.trim().removePrefix("#").trim() }
                .filter { it.isNotEmpty() }
        }
}

internal fun mxFormatCm(raw: String): String {
    val s = raw.trim()
    if (s.isEmpty() || s == "0" || s == "0.0" || s == "0.00") return ""
    if (s.lowercase().contains("cm") || s.contains("米")) return s
    val v = s.toDoubleOrNull() ?: return s
    if (v <= 0) return ""
    return if (v < 10) "${(v * 100).roundToInt()}cm" else "${v.roundToInt()}cm"
}

internal fun mxStageLabel(code: String): String = when (code.uppercase()) {
    "PRESEASON" -> "季前赛"
    "REGULAR" -> "常规赛"
    "PLAYOFF" -> "季后赛"
    "ALLSTAR" -> "全明星赛"
    "RELEGATION" -> "保级赛"
    "IN_SEASON", "NBA_CUP" -> "季中赛"
    else -> code
}

internal data class MxPlayerHead(
    val player: MxPlayerProfile,
    val tagName: String,
    val tagThreadCount: Int
)

internal data class MxStatMetric(
    val cnName: String,
    val quota: String,
    val rank: Int?
)

internal data class MxStatDimension(
    val key: String,
    val cnName: String,
    val stageMetrics: Map<String, List<MxStatMetric>>
)

internal data class MxSeasonStats(
    val season: String,
    val anchorStage: String,
    val dimensions: List<MxStatDimension>,
    val availableStages: List<String>
)

internal data class MxCareerStats(
    val anchorStage: String,
    val dimensions: List<MxStatDimension>,
    val availableStages: List<String>
)

internal data class MxHotZone(
    val areaIndex: Int,
    val fgs: String,
    val fgm: String,
    val fgp: String,
    val level: Int
)

internal data class MxHotMap(
    val season: String,
    val stage: String,
    val lastUpdate: String,
    val zones: List<MxHotZone>
)

internal data class MxStatsTable(
    val headers: List<String>,
    val rows: List<List<String>>
)

internal data class MxAllSeasons(
    val stages: Map<String, Map<String, MxStatsTable>>,
    val orderedStages: List<String>
)

internal data class MxGameLog(
    val season: String,
    val orderedStages: List<String>,
    val tablesByStage: Map<String, MxStatsTable>
)

internal data class MxAward(
    val awardName: String,
    val awardDesc: String,
    val awardCount: Int,
    val seasons: List<String>
)

internal data class MxPlayerNews(
    val id: String,
    val tid: String,
    val title: String,
    val img: String,
    val replies: Int,
    val lights: Int,
    val publishTime: String
)

internal data class MxInjury(
    val date: String,
    val detail: String,
    val status: String,
    val part: String
)

/** 等价 Swift PlayerDetailService 的网络层（阻塞调用，放 Dispatchers.IO）。 */
internal object MxPlayerService {
    private const val BASE = "https://games.mobileapi.hupu.com/1/8.2.10/basketballapi"

    private fun request(path: String, query: Map<String, String>): JsonObject {
        val qs = query.entries.joinToString("&") { (k, v) ->
            "$k=${URLEncoder.encode(v, "UTF-8").replace("+", "%20")}"
        }
        val body = mxHttpGet(
            "$BASE/$path?$qs",
            userAgent = MX_IPHONE_UA,
            referer = "https://offline-download.hupu.com/"
        )
        return mxParseJson(body) ?: throw Exception("数据格式异常")
    }

    fun fetchHead(playerId: String, league: String): MxPlayerHead {
        val json = request(
            "playerPageHeadInfo",
            mapOf("playerId" to playerId, "leagueType" to league.uppercase())
        )
        val res = json.mxChild("result") ?: throw Exception("未获取到球员资料")
        val playerDict = res.mxChild("player") ?: throw Exception("未获取到球员资料")
        return MxPlayerHead(
            player = parseProfile(playerDict, playerId),
            tagName = res.mxStr("tagName"),
            tagThreadCount = res.mxInt("tagThreadCount") ?: 0
        )
    }

    fun fetchPlayerInfo(playerId: String, league: String): MxPlayerProfile {
        val json = request(
            "playerInfo",
            mapOf("playerId" to playerId, "leagueType" to league.uppercase())
        )
        val res = json.mxChild("result") ?: throw Exception("暂无球员详细资料")
        return parseProfile(res, playerId)
    }

    fun fetchSeasonStats(playerId: String, league: String): MxSeasonStats {
        val lg = league.uppercase()
        val json = request(
            "playerSeasonStats",
            mapOf(
                "competitionLeagueType" to lg,
                "competitionType" to lg,
                "playerId" to playerId
            )
        )
        val res = json.mxChild("result")
        val anchor = res.mxStr("anchorCompetitionStageType", "REGULAR")
        val (dimensions, stages) = parseDimensions(
            res.mxChild("dataDimensionMap"),
            preferred = listOf("basic", "advanced", "criticalMoment", "hustle"),
            stageMapKeys = listOf("competitionStagePackListMap"),
            defaultName = { if (it == "basic") "基础数据" else "进阶数据" }
        )
        val ordered = orderStages(stages, listOf("PRESEASON", "REGULAR", "PLAYOFF", "ALLSTAR"))
        val resolved = when {
            ordered.contains(anchor) -> anchor
            ordered.contains("REGULAR") -> "REGULAR"
            else -> ordered.firstOrNull() ?: "REGULAR"
        }
        return MxSeasonStats(res.mxStr("season"), resolved, dimensions, ordered)
    }

    fun fetchCareerStats(playerId: String, league: String): MxCareerStats {
        val lg = league.uppercase()
        val json = request(
            "playerCareerStats",
            mapOf(
                "competitionLeagueType" to lg,
                "competitionType" to lg,
                "playerId" to playerId
            )
        )
        val res = json.mxChild("result")
        val anchor = res.mxStr("anchorCompetitionStageType", "REGULAR")
        val (dimensions, stages) = parseDimensions(
            res.mxChild("dataDimensionMap"),
            preferred = listOf("max", "basic"),
            stageMapKeys = listOf(
                "competitionStageTypePackListMap", "competitionStagePackListMap"
            ),
            defaultName = { if (it == "max") "生涯最高" else "生涯总数" }
        )
        val ordered = orderStages(stages, listOf("REGULAR", "PLAYOFF", "ALLSTAR"))
        val resolved = if (ordered.contains(anchor)) anchor
        else ordered.firstOrNull() ?: "REGULAR"
        return MxCareerStats(resolved, dimensions, ordered)
    }

    fun fetchShootHotMap(playerId: String, league: String): MxHotMap {
        val lg = league.uppercase()
        val json = request(
            "shootHotMap",
            mapOf(
                "playerId" to playerId,
                "competitionType" to lg,
                "competitionLeagueType" to lg
            )
        )
        val res = json.mxChild("result")
        val zones = res.mxObjects("shootAreaDTOList").mapIndexed { index, area ->
            val areaId = area.mxStr("areaId", "${index + 1}")
            MxHotZone(
                areaIndex = (areaId.toIntOrNull() ?: (index + 1)) - 1,
                fgs = area.mxStr("fgs", "0"),
                fgm = area.mxStr("fgm", "0"),
                fgp = area.mxStr("fgp", "0.0%"),
                level = area.mxInt("level") ?: 2
            )
        }.sortedBy { it.areaIndex }
        val stageObj = res.mxChild("competitionSeasonStageType")
        val seasonObj = stageObj.mxChild("competitionSeasonType")
        return MxHotMap(
            season = seasonObj.mxStr("season"),
            stage = stageObj.mxStr("competitionStageTypeName", "REGULAR"),
            lastUpdate = res.mxStr("last_update"),
            zones = zones
        )
    }

    fun fetchAllSeasonStats(playerId: String, league: String): MxAllSeasons {
        val lg = league.uppercase()
        val json = request(
            "playerAllSeasonStats",
            mapOf(
                "competitionLeagueType" to lg,
                "competitionType" to lg,
                "playerId" to playerId
            )
        )
        val stageMap = json.mxChild("result").mxChild("competitionStageMap")
        val stages = mutableMapOf<String, Map<String, MxStatsTable>>()
        if (stageMap != null) {
            for ((stageKey, stageEl) in stageMap.entrySet()) {
                val classifyMap = stageEl.mxObj().mxChild("statsClassifyMap") ?: continue
                val tables = mutableMapOf<String, MxStatsTable>()
                for ((classifyKey, tableEl) in classifyMap.entrySet()) {
                    val tableObj = tableEl.mxObj() ?: continue
                    val table = parseStatsTable(tableObj)
                    if (table.rows.isNotEmpty()) tables[classifyKey] = table
                }
                if (tables.isNotEmpty()) stages[stageKey] = tables
            }
        }
        val ordered = orderStages(
            stages.keys.toSet(), listOf("REGULAR", "PLAYOFF", "ALLSTAR", "PRESEASON")
        )
        return MxAllSeasons(stages, ordered)
    }

    fun fetchAwards(playerId: String, league: String): List<MxAward> {
        val lg = league.uppercase()
        val json = runCatching {
            request(
                "playerAwardList",
                mapOf(
                    "playerId" to playerId,
                    "competitionType" to lg,
                    "competitionLeagueType" to lg
                )
            )
        }.getOrNull() ?: return emptyList()
        val list = json.mxChild("result").mxObjects("awardSummaryList")
        return list.mapNotNull { award ->
            val desc = award.mxStr("awardDesc")
            if (desc.isEmpty()) return@mapNotNull null
            val seasons = award.mxObjects("awardDetailList").mapNotNull { detail ->
                val date = detail.mxStr("awardDate")
                val season = detail.mxStr("season")
                date.ifEmpty { season }.ifEmpty { null }
            }
            MxAward(
                awardName = award.mxStr("awardName"),
                awardDesc = desc,
                awardCount = award.mxInt("awardCount") ?: seasons.size,
                seasons = seasons
            )
        }.sortedWith(
            compareBy<MxAward> { awardOrderIndex(it.awardName) }
                .thenByDescending { it.awardCount }
        )
    }

    fun fetchGameLog(playerId: String, league: String): MxGameLog {
        val lg = league.uppercase()
        val json = request(
            "playerAllMatchStats",
            mapOf(
                "playerId" to playerId,
                "competitionType" to lg,
                "competitionLeagueType" to lg
            )
        )
        val res = json.mxChild("result")
        val tables = mutableMapOf<String, MxStatsTable>()
        val stages = mutableListOf<String>()
        for (item in res.mxObjects("statsClassifyList")) {
            val classify = item.mxStr("classify")
            if (classify.isEmpty()) continue
            val table = parseStatsTable(item)
            if (table.rows.isNotEmpty()) {
                tables[classify] = table
                if (!stages.contains(classify)) stages.add(classify)
            }
        }
        return MxGameLog(res.mxStr("season"), stages, tables)
    }

    fun fetchNews(playerId: String, page: Int): Pair<List<MxPlayerNews>, Int> {
        val json = request(
            "news/v3/playerNewsById",
            mapOf(
                "cateGoryCode" to "basketball",
                "playerId" to playerId,
                "page" to page.toString()
            )
        )
        val res = json.mxChild("result")
        val items = res.mxObjects("data").mapNotNull { news ->
            val tid = news.mxStr("tid")
            val title = news.mxStr("title")
            if (tid.isEmpty() || title.isEmpty()) return@mapNotNull null
            MxPlayerNews(
                id = "${news.mxStr("nid", tid)}-$tid",
                tid = tid,
                title = title,
                img = mxHttps(news.mxStr("img")),
                replies = news.mxInt("replies") ?: 0,
                lights = news.mxInt("lights") ?: 0,
                publishTime = news.mxStr("publishTime")
            )
        }
        val nextPage = res.mxInt("nextPage") ?: (page + 1)
        return items to nextPage
    }

    fun fetchInjuries(playerId: String, league: String): List<MxInjury> {
        val lg = league.uppercase()
        val json = runCatching {
            request(
                "playerInjuryList",
                mapOf(
                    "leagueType" to lg,
                    "competitionType" to lg,
                    "playerId" to playerId
                )
            )
        }.getOrNull() ?: return emptyList()
        val list = json.mxChild("result").mxObjects("playerInjuryDTOList")
        return list.mapNotNull { item ->
            val detail = item.mxStr(
                "injuryDetail", item.mxStr("detail", item.mxStr("reason"))
            )
            val part = item.mxStr("injuryPart", item.mxStr("part"))
            val date = item.mxStr(
                "injuryDate", item.mxStr("date", item.mxStr("updateTime"))
            )
            val status = item.mxStr(
                "injuryStatus", item.mxStr("status", item.mxStr("statusDesc"))
            )
            if (detail.isEmpty() && part.isEmpty() && date.isEmpty()) null
            else MxInjury(date, detail, status, part)
        }
    }

    // ── 解析 ────────────────────────────────────────────────────────────────

    private fun parseProfile(d: JsonObject, fallbackPlayerId: String): MxPlayerProfile {
        val teams = d.mxObjects("teamInfoList").mapNotNull { team ->
            val name = team.mxStr("teamName")
            if (name.isEmpty()) return@mapNotNull null
            MxPlayerTeamHistory(
                teamId = team.mxStr("teamId"),
                leagueType = team.mxStr("leagueType"),
                teamName = name,
                teamFullName = team.mxStr("teamFullName"),
                logoLink = mxHttps(team.mxStr("logoLink"))
            )
        }
        val primary = teams.firstOrNull()
        return MxPlayerProfile(
            playerId = d.mxStr("playerId", fallbackPlayerId),
            name = d.mxStr("name"),
            alias = d.mxStr("alias"),
            engName = d.mxStr("eng_name"),
            photo = mxHttps(d.mxStr("photo")),
            bigPhoto = mxHttps(d.mxStr("big_photo")),
            position = d.mxStr("position"),
            number = d.mxStr("number"),
            age = d.mxStr("age"),
            height = d.mxStr("height"),
            weight = d.mxStr("weight"),
            wingspan = d.mxStr("wingspan"),
            standingReach = d.mxStr("standing_reach"),
            birthDate = d.mxStr("birth_date"),
            country = d.mxStr("country"),
            nativePlace = d.mxStr("nativePlace"),
            collegeSchool = d.mxStr("college_school"),
            highSchool = d.mxStr("high_school"),
            draftYear = d.mxStr("draft_year"),
            draftRound = d.mxInt("draftRound"),
            draftPick = d.mxInt("draftPick"),
            cbaDraftYear = d.mxStr("cbaDraftYear"),
            cbaDraftRound = d.mxInt("cbaDraftRound"),
            cbaDraftPick = d.mxInt("cbaDraftPick"),
            salary = d.mxLong("salary"),
            wage = d.mxStr("wage"),
            contractDetails = d.mxStr("contractDetails"),
            cbaContractDetails = d.mxStr("cbaContractDetails"),
            bioInfo = d.mxStr("info"),
            teamId = d.mxStr("team_id", primary?.teamId ?: ""),
            teamName = d.mxStr("teamName", primary?.teamName ?: ""),
            teamLogoLink = mxHttps(d.mxStr("teamLogoLink", primary?.logoLink ?: "")),
            teamInfoList = teams
        )
    }

    private fun parseDimensions(
        dimMap: JsonObject?,
        preferred: List<String>,
        stageMapKeys: List<String>,
        defaultName: (String) -> String
    ): Pair<List<MxStatDimension>, Set<String>> {
        if (dimMap == null) return emptyList<MxStatDimension>() to emptySet()
        val keys = preferred.filter { dimMap.has(it) } +
            dimMap.keySet().sorted().filter { !preferred.contains(it) }
        val stageSet = mutableSetOf<String>()
        val dimensions = mutableListOf<MxStatDimension>()
        for (dimKey in keys) {
            val dimValue = dimMap.get(dimKey).mxObj() ?: continue
            val cnName = dimValue.mxStr("cnName", defaultName(dimKey))
            var stageMap: JsonObject? = null
            for (stageKey in stageMapKeys) {
                stageMap = dimValue.mxChild(stageKey)
                if (stageMap != null) break
            }
            if (stageMap == null) continue
            val parsed = mutableMapOf<String, List<MxStatMetric>>()
            for ((stage, rawArr) in stageMap.entrySet()) {
                val arr = rawArr.mxArr() ?: continue
                if (arr.size() == 0) continue
                val metrics = arr.mapNotNull { el ->
                    val metric = el.mxObj() ?: return@mapNotNull null
                    val cn = metric.mxStr("cnName")
                    if (cn.isEmpty()) return@mapNotNull null
                    val rank = metric.mxInt("rank")
                    MxStatMetric(
                        cnName = cn,
                        quota = metric.mxStr("quota", "-"),
                        rank = if (rank != null && rank > 0) rank else null
                    )
                }
                if (metrics.isNotEmpty()) {
                    parsed[stage] = metrics
                    stageSet.add(stage)
                }
            }
            if (parsed.isNotEmpty()) {
                dimensions.add(MxStatDimension(dimKey, cnName, parsed))
            }
        }
        return dimensions to stageSet
    }

    private fun parseStatsTable(dict: JsonObject): MxStatsTable {
        val headers = dict.get("headerStrList").mxArr()?.map { el ->
            if (el.isJsonPrimitive) el.asString.trim() else ""
        } ?: emptyList()
        val rows = dict.mxObjects("statsRowList").mapNotNull { row ->
            val quotas = row.get("quotaList").mxArr() ?: return@mapNotNull null
            if (quotas.size() == 0) return@mapNotNull null
            quotas.map { el ->
                val value = if (el.isJsonPrimitive) el.asString.trim() else ""
                value.ifEmpty { "-" }
            }
        }
        return MxStatsTable(headers, rows)
    }

    private fun orderStages(stages: Set<String>, preferred: List<String>): List<String> =
        preferred.filter { stages.contains(it) } +
            stages.sorted().filter { !preferred.contains(it) }

    private val awardOrder = listOf(
        "NBA_Total_champion", "CBA_Total_champion",
        "NBA_Most_Valuable_Player", "CBA_Most_Valuable_Player",
        "NBA_Finals_Most_Valuable_Player", "CBA_Finals_Most_Valuable_Player",
        "NBA_All_Star_Most_Valuable_Player", "CBA_All_Star_Most_Valuable_Player",
        "NBA_Defensive_Player_of_the_Year", "CBA_Defensive_Player_of_the_Year",
        "NBA_Sixth_Man_of_the_Year", "NBA_Most_Improved_Player", "All_Rookie",
        "All_NBA_1", "All_NBA_2", "All_NBA_3",
        "All_Defensive_Team_1", "All_Defensive_Team_2",
        "All_Rookie_Team_1", "All_Rookie_Team_2",
        "NBA_pts_king", "NBA_reb_king", "NBA_assists_king", "NBA_stl_king", "NBA_blk_king",
        "NBA_ALL_STAR", "CBA_ALL_STAR",
        "NBA_Player_of_the_Month", "NBA_Player_of_the_Week", "NBA_Rookie_of_the_Month",
        "NBA_All_star_three_point_contest_champion",
        "NBA_All_star_dunk_contest_champion",
        "NBA_The_winner_of_the_all_star_skills_contest",
        "Hall_of_Fame_Inductee"
    )

    private fun awardOrderIndex(name: String): Int {
        val index = awardOrder.indexOf(name)
        return if (index < 0) 999 else index
    }
}

// ── 球员详情页：数据 / 投篮 / 生涯 / 比赛 / 动态 / 资料 ──────────────────────

@Composable
fun PlayerDetailScreen(
    playerId: String,
    playerName: String,
    league: String = "NBA",
    onBack: () -> Unit = {},
    onPostClick: (String) -> Unit = {},
    onTeamClick: (String) -> Unit = {},
    onClose: (() -> Unit)? = null
) {
    val leagueCode = league.ifEmpty { "NBA" }.uppercase()
    val tabs = listOf("数据", "投篮", "生涯", "比赛", "动态", "资料")
    var tab by remember(playerId, leagueCode) { mutableStateOf(0) }
    var head by remember(playerId, leagueCode) { mutableStateOf<MxPlayerHead?>(null) }
    var loading by remember(playerId, leagueCode) { mutableStateOf(true) }
    var error by remember(playerId, leagueCode) { mutableStateOf<String?>(null) }
    var reloadKey by remember(playerId, leagueCode) { mutableStateOf(0) }
    var tabLoading by remember(playerId, leagueCode) { mutableStateOf(false) }
    val loadedTabs = remember(playerId, leagueCode, reloadKey) { mutableSetOf<Int>() }

    var seasonStats by remember(playerId, leagueCode) { mutableStateOf<MxSeasonStats?>(null) }
    var dataStage by remember(playerId, leagueCode) { mutableStateOf("REGULAR") }
    var hotMap by remember(playerId, leagueCode) { mutableStateOf<MxHotMap?>(null) }
    var allSeasons by remember(playerId, leagueCode) { mutableStateOf<MxAllSeasons?>(null) }
    var careerStats by remember(playerId, leagueCode) { mutableStateOf<MxCareerStats?>(null) }
    var awards by remember(playerId, leagueCode) { mutableStateOf<List<MxAward>>(emptyList()) }
    var gameLog by remember(playerId, leagueCode) { mutableStateOf<MxGameLog?>(null) }
    var news by remember(playerId, leagueCode) { mutableStateOf<List<MxPlayerNews>>(emptyList()) }
    var newsPage by remember(playerId, leagueCode) { mutableStateOf(1) }
    var loadingMoreNews by remember(playerId, leagueCode) { mutableStateOf(false) }
    var injuries by remember(playerId, leagueCode) { mutableStateOf<List<MxInjury>>(emptyList()) }
    var infoProfile by remember(playerId, leagueCode) { mutableStateOf<MxPlayerProfile?>(null) }
    val scope = rememberCoroutineScope()

    suspend fun loadTab(index: Int) {
        if (loadedTabs.contains(index)) return
        loadedTabs.add(index)
        tabLoading = true
        try {
            withContext(Dispatchers.IO) {
                when (index) {
                    0 -> {
                        val stats = runCatching {
                            MxPlayerService.fetchSeasonStats(playerId, leagueCode)
                        }.getOrNull()
                        seasonStats = stats
                        if (stats != null && stats.anchorStage.isNotEmpty()) {
                            dataStage = stats.anchorStage
                        }
                    }
                    1 -> hotMap = runCatching {
                        MxPlayerService.fetchShootHotMap(playerId, leagueCode)
                    }.getOrNull()
                    2 -> {
                        allSeasons = runCatching {
                            MxPlayerService.fetchAllSeasonStats(playerId, leagueCode)
                        }.getOrNull()
                        careerStats = runCatching {
                            MxPlayerService.fetchCareerStats(playerId, leagueCode)
                        }.getOrNull()
                        awards = MxPlayerService.fetchAwards(playerId, leagueCode)
                    }
                    3 -> gameLog = runCatching {
                        MxPlayerService.fetchGameLog(playerId, leagueCode)
                    }.getOrNull()
                    4 -> {
                        val page = runCatching {
                            MxPlayerService.fetchNews(playerId, 1)
                        }.getOrNull()
                        if (page != null) {
                            news = page.first
                            newsPage = if (page.first.isEmpty()) 0 else page.second
                        }
                    }
                    else -> {
                        injuries = MxPlayerService.fetchInjuries(playerId, leagueCode)
                        // 资料页用 playerInfo 补全薪资/合同等字段，失败则用头部资料
                        infoProfile = runCatching {
                            MxPlayerService.fetchPlayerInfo(playerId, leagueCode)
                        }.getOrNull()
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            tabLoading = false
        }
    }

    LaunchedEffect(playerId, leagueCode, reloadKey) {
        loading = true
        error = null
        try {
            head = withContext(Dispatchers.IO) {
                MxPlayerService.fetchHead(playerId, leagueCode)
            }
            loadTab(0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "加载失败"
        }
        loading = false
    }

    LaunchedEffect(tab, head) {
        if (head != null) loadTab(tab)
    }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        MxTopBar(
            title = head?.player?.name?.ifEmpty { playerName } ?: playerName,
            onBack = onBack
        ) {
            if (onClose != null) {
                TextButton(onClick = onClose) { Text("关闭") }
            }
        }
        val currentHead = head
        when {
            loading && currentHead == null -> MxLoadingError()
            error != null && currentHead == null -> MxLoadingError(error) { reloadKey++ }
            currentHead == null -> MxLoadingError()
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    Modifier.widthIn(max = 920.dp).fillMaxWidth().fillMaxHeight()
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    contentPadding = PaddingValues(vertical = 20.dp)
                ) {
                    item(key = "header") {
                        MxPlayerHeader(currentHead, onTeamClick)
                    }
                    item(key = "tabs") {
                        MxSegmented(
                            labels = tabs,
                            selected = tab,
                            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                        ) { tab = it }
                    }
                    if (tabLoading) {
                        item(key = "tab-loading") {
                            Box(
                                Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = HupuRed, modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                    item(key = "tab-$tab") {
                        when (tab) {
                            0 -> MxPlayerDataTab(
                                stats = seasonStats,
                                stage = dataStage,
                                tabLoading = tabLoading,
                                onStage = { dataStage = it }
                            )
                            1 -> MxPlayerShotTab(hotMap, tabLoading)
                            2 -> MxPlayerCareerTab(
                                awards, careerStats, allSeasons, tabLoading
                            )
                            3 -> MxPlayerGamesTab(gameLog, tabLoading)
                            4 -> MxPlayerNewsTab(
                                news = news,
                                tabLoading = tabLoading,
                                canLoadMore = newsPage > 0 && news.isNotEmpty(),
                                loadingMore = loadingMoreNews,
                                onPostClick = onPostClick,
                                onLoadMore = {
                                    if (!loadingMoreNews && newsPage > 0) {
                                        loadingMoreNews = true
                                        scope.launch {
                                            val page = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    MxPlayerService.fetchNews(playerId, newsPage)
                                                }.getOrNull()
                                            }
                                            if (page != null) {
                                                val existing = news.map { it.id }.toSet()
                                                news = news + page.first.filter {
                                                    !existing.contains(it.id)
                                                }
                                                newsPage = if (page.first.isEmpty()) 0
                                                else page.second
                                            }
                                            loadingMoreNews = false
                                        }
                                    }
                                }
                            )
                            else -> MxPlayerInfoTab(
                                profile = infoProfile ?: currentHead.player,
                                injuries = injuries,
                                onTeamClick = onTeamClick
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MxPlayerHeader(head: MxPlayerHead, onTeamClick: (String) -> Unit) {
    val profile = head.player
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Box(
            Modifier.width(104.dp).height(128.dp).clip(RoundedCornerShape(10.dp))
                .background(TextSecondary.copy(alpha = 0.12f))
        ) {
            if (profile.displayAvatar.isNotEmpty()) {
                AsyncImage(
                    model = profile.displayAvatar, contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                )
            }
        }
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    profile.name, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    color = TextPrimary, maxLines = 1
                )
                if (profile.number.isNotEmpty()) {
                    Text(
                        "#${profile.number}", fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold, color = HupuRed
                    )
                }
            }
            if (profile.engName.isNotEmpty()) {
                Text(profile.engName, fontSize = 13.sp, color = TextSecondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (profile.teamName.isNotEmpty()) {
                    Text(
                        profile.teamName, fontSize = 12.sp, color = TextPrimary,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp))
                            .clickable { onTeamClick(profile.teamName) }
                    )
                }
                if (profile.position.isNotEmpty()) {
                    Text(profile.position, fontSize = 12.sp, color = TextPrimary)
                }
                if (profile.age.isNotEmpty()) {
                    Text("${profile.age}岁", fontSize = 12.sp, color = TextPrimary)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (profile.formattedHeight.isNotEmpty()) {
                    Text(
                        "身高 ${profile.formattedHeight}", fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
                if (profile.formattedWeight.isNotEmpty()) {
                    Text(
                        "体重 ${profile.formattedWeight}", fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
                if (profile.formattedWingspan.isNotEmpty()) {
                    Text(
                        "臂展 ${profile.formattedWingspan}", fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
                if (profile.formattedSalary.isNotEmpty()) {
                    Text(
                        "年薪 ${profile.formattedSalary}", fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
            }
            if (head.tagName.isNotEmpty()) {
                Text(
                    "${head.tagName} · ${head.tagThreadCount} 帖", fontSize = 11.sp,
                    color = TextPrimary,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(TextSecondary.copy(alpha = 0.10f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

// ── 数据 ─────────────────────────────────────────────────────────────────────

@Composable
private fun MxPlayerDataTab(
    stats: MxSeasonStats?,
    stage: String,
    tabLoading: Boolean,
    onStage: (String) -> Unit
) {
    if (stats == null) {
        if (!tabLoading) Text("暂无赛季数据", fontSize = 13.sp, color = TextSecondary)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "${stats.season} 赛季", fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold, color = TextPrimary
            )
            if (stats.availableStages.size > 1) {
                MxSegmented(
                    labels = stats.availableStages.map { mxStageLabel(it) },
                    selected = stats.availableStages.indexOf(stage).coerceAtLeast(0),
                    modifier = Modifier.width(320.dp)
                ) { onStage(stats.availableStages[it]) }
            }
        }
        var shownAny = false
        stats.dimensions.forEach { dimension ->
            val metrics = dimension.stageMetrics[stage]
            if (!metrics.isNullOrEmpty()) {
                shownAny = true
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        dimension.cnName, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold, color = TextPrimary
                    )
                    MxMetricGrid(metrics)
                }
            }
        }
        if (!shownAny && !tabLoading) {
            Text("暂无赛季数据", fontSize = 13.sp, color = TextSecondary)
        }
    }
}

/** 指标网格：每行 4 格（Mac 版 adaptive minimum 120 的近似）。 */
@Composable
internal fun MxMetricGrid(metrics: List<MxStatMetric>, columns: Int = 4) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        metrics.chunked(columns).forEach { rowMetrics ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rowMetrics.forEach { metric ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                            .background(TextSecondary.copy(alpha = 0.06f))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            metric.cnName, fontSize = 11.sp, color = TextSecondary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                metric.quota, fontSize = 15.sp,
                                fontWeight = FontWeight.Bold, color = TextPrimary,
                                maxLines = 1
                            )
                            if (metric.rank != null) {
                                Text(
                                    "联盟第${metric.rank}", fontSize = 10.sp,
                                    color = HupuRed, maxLines = 1
                                )
                            }
                        }
                    }
                }
                repeat(columns - rowMetrics.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

// ── 投篮热图 ─────────────────────────────────────────────────────────────────

@Composable
private fun MxPlayerShotTab(hotMap: MxHotMap?, tabLoading: Boolean) {
    if (hotMap == null || hotMap.zones.isEmpty()) {
        if (!tabLoading) Text("暂无投篮数据", fontSize = 13.sp, color = TextSecondary)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "${hotMap.season} · ${mxStageLabel(hotMap.stage)} 投篮分布",
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary
        )
        MxHotMapCanvas(
            zones = hotMap.zones,
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MxLegendDot(Color(1.0f, 0.47f, 0.18f), "高于平均")
            MxLegendDot(Color(1.0f, 0.84f, 0.0f), "平均")
            MxLegendDot(Color(0.27f, 0.71f, 0.96f), "低于平均")
            Text("颜色越深命中率越高", fontSize = 11.sp, color = TextSecondary)
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(
                    "区域", fontSize = 11.sp, color = TextSecondary,
                    modifier = Modifier.width(80.dp)
                )
                Text("命中/出手", fontSize = 11.sp, color = TextSecondary,
                    modifier = Modifier.width(90.dp))
                Text("命中率", fontSize = 11.sp, color = TextSecondary,
                    modifier = Modifier.width(80.dp))
                Text("水平", fontSize = 11.sp, color = TextSecondary)
            }
            hotMap.zones.forEach { zone ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Text(
                        "区域 ${zone.areaIndex + 1}", fontSize = 12.sp,
                        color = TextPrimary, modifier = Modifier.width(80.dp)
                    )
                    Text(
                        "${zone.fgm}/${zone.fgs}", fontSize = 12.sp,
                        color = TextPrimary, modifier = Modifier.width(90.dp)
                    )
                    Text(
                        zone.fgp, fontSize = 12.sp, color = TextPrimary,
                        modifier = Modifier.width(80.dp)
                    )
                    Text(
                        when (zone.level) {
                            1 -> "高于平均"
                            3 -> "低于平均"
                            else -> "平均"
                        },
                        fontSize = 12.sp,
                        color = when (zone.level) {
                            1 -> MxOrange
                            3 -> MxBlue
                            else -> TextSecondary
                        }
                    )
                }
            }
        }
        if (hotMap.lastUpdate.isNotEmpty()) {
            Text(
                "更新于 ${hotMap.lastUpdate}", fontSize = 11.sp, color = TextSecondary
            )
        }
    }
}

@Composable
private fun MxLegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            Modifier.size(9.dp).clip(RoundedCornerShape(50)).background(color)
        )
        Text(label, fontSize = 11.sp, color = TextPrimary)
    }
}

/**
 * 官方 14 分区半场投篮热图（750×616 坐标系，路径与标注坐标
 * 与 Mac 版 PlayerHotMapCanvas 逐项一致）。
 */
@Composable
private fun MxHotMapCanvas(zones: List<MxHotZone>, modifier: Modifier = Modifier) {
    val textMeasurer = rememberTextMeasurer()
    fun zoneAt(index: Int): MxHotZone? =
        zones.firstOrNull { it.areaIndex == index } ?: zones.getOrNull(index)

    fun fillColor(zone: MxHotZone?): Color {
        if (zone == null) return Color(0.90f, 0.91f, 0.92f)
        // 命中率越高颜色越深（0.45...1.0 不透明度）
        val pct = zone.fgp.replace("%", "").toDoubleOrNull() ?: 0.0
        val depth = (0.45 + pct.coerceIn(0.0, 55.0) / 55.0 * 0.55).toFloat()
        return when (zone.level) {
            1 -> Color(1.0f, 0.47f, 0.18f).copy(alpha = depth)
            3 -> Color(0.27f, 0.71f, 0.96f).copy(alpha = depth)
            else -> Color(1.0f, 0.84f, 0.0f).copy(alpha = depth)
        }
    }

    Canvas(
        modifier.aspectRatio(750f / 616f)
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, TextSecondary.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
    ) {
        val sx = size.width / 750f
        val sy = size.height / 616f
        fun pt(x: Float, y: Float) = Offset(x * sx, y * sy)
        fun build(block: Path.() -> Unit): Path = Path().apply(block)

        // 9 / 10 / 11 / 12 / 13 外线三分 5 区
        val p9 = build {
            moveTo(pt(0f, 0f).x, pt(0f, 0f).y)
            lineTo(65f * sx, 0f); lineTo(65f * sx, 113f * sy); lineTo(0f, 113f * sy)
            close()
        }
        val p10 = build {
            moveTo(210f * sx, 616f * sy); lineTo(0f, 616f * sy)
            lineTo(0f, 113f * sy); lineTo(65f * sx, 113f * sy)
            quadraticBezierTo(80f * sx, 320f * sy, 275f * sx, 400f * sy)
            close()
        }
        val p11 = build {
            moveTo(474f * sx, 400f * sy); lineTo(540f * sx, 616f * sy)
            lineTo(210f * sx, 616f * sy); lineTo(275f * sx, 400f * sy)
            quadraticBezierTo(375f * sx, 430f * sy, 475f * sx, 400f * sy)
            close()
        }
        val p12 = build {
            moveTo(750f * sx, 113f * sy); lineTo(750f * sx, 616f * sy)
            lineTo(540f * sx, 616f * sy); lineTo(474f * sx, 400f * sy)
            quadraticBezierTo(665f * sx, 325f * sy, 685f * sx, 113f * sy)
            close()
        }
        val p13 = build {
            moveTo(750f * sx, 0f); lineTo(750f * sx, 113f * sy)
            lineTo(685f * sx, 113f * sy); lineTo(685f * sx, 0f)
            close()
        }
        // 4 / 5 / 6 / 7 / 8 中距离 5 区
        val p4 = build {
            moveTo(690f * sx, 0f)
            quadraticBezierTo(697f * sx, 200f * sy, 650f * sx, 251f * sy)
            lineTo(575f * sx, 208f * sy)
            quadraticBezierTo(630f * sx, 110f * sy, 594f * sx, 0f)
            close()
        }
        val p5 = build {
            moveTo(645f * sx, 250f * sy)
            quadraticBezierTo(660f * sx, 290f * sy, 490f * sx, 400f * sy)
            lineTo(465f * sx, 300f * sy)
            quadraticBezierTo(540f * sx, 265f * sy, 575f * sx, 205f * sy)
            close()
        }
        val p6 = build {
            moveTo(500f * sx, 390f * sy)
            quadraticBezierTo(360f * sx, 430f * sy, 245f * sx, 390f * sy)
            lineTo(285f * sx, 300f * sy)
            quadraticBezierTo(375f * sx, 335f * sy, 460f * sx, 300f * sy)
            close()
        }
        val p7 = build {
            moveTo(250f * sx, 390f * sy)
            quadraticBezierTo(160f * sx, 360f * sy, 100f * sx, 255f * sy)
            lineTo(175f * sx, 205f * sy)
            quadraticBezierTo(215f * sx, 272f * sy, 285f * sx, 300f * sy)
            close()
        }
        val p8 = build {
            moveTo(100f * sx, 255f * sy)
            quadraticBezierTo(50f * sx, 145f * sy, 65f * sx, 0f)
            lineTo(155f * sx, 0f)
            quadraticBezierTo(120f * sx, 110f * sy, 175f * sx, 205f * sy)
            close()
        }
        // 1 / 2 / 3 近框三区
        val p1 = build {
            moveTo(265f * sx, 295f * sy)
            quadraticBezierTo(90f * sx, 175f * sy, 155f * sx, 0f)
            lineTo(276f * sx, 0f)
            quadraticBezierTo(203f * sx, 117f * sy, 315f * sx, 195f * sy)
            close()
        }
        val p2 = build {
            moveTo(485f * sx, 295f * sy)
            quadraticBezierTo(377f * sx, 340f * sy, 264f * sx, 295f * sy)
            lineTo(315f * sx, 195f * sy)
            quadraticBezierTo(367f * sx, 220f * sy, 435f * sx, 195f * sy)
            close()
        }
        val p3 = build {
            moveTo(594f * sx, 0f)
            quadraticBezierTo(660f * sx, 180f * sy, 485f * sx, 295f * sy)
            lineTo(435f * sx, 195f * sy)
            quadraticBezierTo(545f * sx, 115f * sy, 472f * sx, 0f)
            close()
        }
        // 0 合理冲撞区 / 篮下圆弧
        val p0 = build {
            addOval(
                Rect(
                    offset = Offset((375f - 129f) * sx, (80f - 129f) * sy),
                    size = Size(258f * sx, 258f * sy)
                )
            )
        }

        val ordered = listOf(
            9 to p9, 10 to p10, 11 to p11, 12 to p12, 13 to p13,
            4 to p4, 5 to p5, 6 to p6, 7 to p7, 8 to p8,
            1 to p1, 2 to p2, 3 to p3, 0 to p0
        )
        for ((index, path) in ordered) {
            drawPath(path, fillColor(zoneAt(index)))
            drawPath(path, Color.White.copy(alpha = 0.92f), style = Stroke(1.5f))
        }

        // 标准篮球场白线：三秒区、罚球圈、篮板与篮筐
        val lineColor = Color.White.copy(alpha = 0.88f)
        drawRect(
            color = lineColor,
            topLeft = Offset(255f * sx, 0f),
            size = Size(240f * sx, 285f * sy),
            style = Stroke(1.6f)
        )
        drawCircle(
            color = lineColor.copy(alpha = 0.75f),
            radius = 90f * sx,
            center = Offset(375f * sx, 285f * sy),
            style = Stroke(1.4f)
        )
        drawLine(
            color = Color.White,
            start = Offset(330f * sx, 52f * sy),
            end = Offset(420f * sx, 52f * sy),
            strokeWidth = 2.2f
        )
        drawCircle(
            color = Color.White,
            radius = 14f * sx,
            center = Offset(375f * sx, 70f * sy),
            style = Stroke(2.0f)
        )

        // 14 个区域文字标注（命中率 + 命中/出手），按官方坐标校准
        val labelSpecs = listOf(
            Triple(0, 375f, 152f) to 11.5f,
            Triple(1, 204f, 92f) to 11.0f,
            Triple(2, 375f, 248f) to 11.0f,
            Triple(3, 548f, 92f) to 11.0f,
            Triple(4, 646f, 92f) to 10.5f,
            Triple(5, 556f, 296f) to 11.0f,
            Triple(6, 375f, 352f) to 11.0f,
            Triple(7, 196f, 296f) to 11.0f,
            Triple(8, 104f, 92f) to 10.5f,
            Triple(9, 33f, 56f) to 8.5f,
            Triple(10, 128f, 495f) to 11.5f,
            Triple(11, 375f, 550f) to 11.5f,
            Triple(12, 624f, 495f) to 11.5f,
            Triple(13, 717f, 56f) to 8.5f
        )
        val ink = Color(0.10f, 0.11f, 0.14f)
        val scale = (size.width / 345.dp.toPx()).coerceIn(0.78f, 1.12f)
        for ((spec, fontSize) in labelSpecs) {
            val (index, lx, ly) = spec
            val zone = zoneAt(index) ?: continue
            val pctStyle = TextStyle(
                fontSize = (fontSize * scale).sp,
                fontWeight = FontWeight.Bold, color = ink
            )
            val cntStyle = TextStyle(
                fontSize = ((fontSize - 1.5f) * scale).sp,
                fontWeight = FontWeight.Medium, color = ink.copy(alpha = 0.82f)
            )
            val pctLayout = textMeasurer.measure(zone.fgp, pctStyle)
            drawText(
                pctLayout,
                topLeft = Offset(
                    lx * sx - pctLayout.size.width / 2f,
                    (ly - 9f) * sy - pctLayout.size.height / 2f
                )
            )
            val cntLayout = textMeasurer.measure("${zone.fgm}/${zone.fgs}", cntStyle)
            drawText(
                cntLayout,
                topLeft = Offset(
                    lx * sx - cntLayout.size.width / 2f,
                    (ly + 14f) * sy - cntLayout.size.height / 2f
                )
            )
        }
    }
}

// ── 生涯 / 比赛 ──────────────────────────────────────────────────────────────

@Composable
private fun MxPlayerCareerTab(
    awards: List<MxAward>,
    careerStats: MxCareerStats?,
    allSeasons: MxAllSeasons?,
    tabLoading: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (awards.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "荣誉", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                awards.forEach { award ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Mac 版显示 awardName（英文代码），桌面显示中文 awardDesc
                        Text(
                            award.awardDesc.ifEmpty { award.awardName },
                            fontSize = 13.sp, fontWeight = FontWeight.Medium,
                            color = TextPrimary
                        )
                        if (award.awardCount > 1) {
                            Text(
                                "×${award.awardCount}", fontSize = 13.sp, color = HupuRed
                            )
                        }
                        Text(
                            award.seasons.joinToString("、"), fontSize = 12.sp,
                            color = TextSecondary, maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        if (careerStats != null) {
            careerStats.dimensions.forEach { dimension ->
                val metrics = dimension.stageMetrics[careerStats.anchorStage]
                if (!metrics.isNullOrEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "生涯 · ${dimension.cnName}", fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold, color = TextPrimary
                        )
                        MxMetricGrid(metrics)
                    }
                }
            }
        }
        if (allSeasons != null) {
            allSeasons.orderedStages.forEach { stage ->
                val table = allSeasons.stages[stage]?.get("AVG")
                if (table != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "历年赛季 · ${mxStageLabel(stage)}（场均）",
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        MxStatsTableView(table)
                    }
                }
            }
        }
        if (awards.isEmpty() && careerStats == null && allSeasons == null && !tabLoading) {
            Text("暂无生涯数据", fontSize = 13.sp, color = TextSecondary)
        }
    }
}

@Composable
private fun MxPlayerGamesTab(gameLog: MxGameLog?, tabLoading: Boolean) {
    if (gameLog == null) {
        if (!tabLoading) Text("暂无比赛记录", fontSize = 13.sp, color = TextSecondary)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            "${gameLog.season} 赛季逐场", fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold, color = TextPrimary
        )
        gameLog.orderedStages.forEach { stage ->
            val table = gameLog.tablesByStage[stage]
            if (table != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        mxStageLabel(stage), fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold, color = TextPrimary
                    )
                    MxStatsTableView(table)
                }
            }
        }
        if (gameLog.tablesByStage.isEmpty() && !tabLoading) {
            Text("暂无比赛记录", fontSize = 13.sp, color = TextSecondary)
        }
    }
}

/** 通用数据表：灰表头 + 斑马纹，列多时横向滚动。 */
@Composable
internal fun MxStatsTableView(
    table: MxStatsTable,
    firstColumnWidth: Int = 140,
    columnWidth: Int = 76,
    onRowClick: ((List<String>) -> Unit)? = null
) {
    val columnCount = maxOf(
        table.headers.size,
        table.rows.maxOfOrNull { it.size } ?: 0
    )
    if (columnCount == 0) return
    MxTableCard {
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Row(
                Modifier.height(44.dp)
                    .background(TextSecondary.copy(alpha = 0.10f))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                for (index in 0 until columnCount) {
                    Text(
                        table.headers.getOrNull(index) ?: "",
                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        color = TextSecondary, maxLines = 1,
                        textAlign = if (index == 0) TextAlign.Start else TextAlign.End,
                        modifier = Modifier.width(
                            if (index == 0) firstColumnWidth.dp else columnWidth.dp
                        )
                    )
                }
            }
            table.rows.forEachIndexed { rowIndex, row ->
                Row(
                    Modifier
                        .background(
                            if (rowIndex % 2 == 1) TextSecondary.copy(alpha = 0.05f)
                            else Color.Transparent
                        )
                        .clickable(enabled = onRowClick != null) { onRowClick?.invoke(row) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    for (index in 0 until columnCount) {
                        Text(
                            row.getOrNull(index) ?: "-",
                            fontSize = 12.sp, maxLines = 1,
                            color = if (index == 0 && onRowClick != null) HupuRed
                            else TextPrimary,
                            fontWeight = if (index == 0) FontWeight.Medium
                            else FontWeight.Normal,
                            textAlign = if (index == 0) TextAlign.Start else TextAlign.End,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(
                                if (index == 0) firstColumnWidth.dp else columnWidth.dp
                            )
                        )
                    }
                }
                if (rowIndex < table.rows.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp, color = DividerColor,
                        modifier = Modifier.padding(start = 14.dp)
                    )
                }
            }
        }
    }
}

// ── 动态 / 资料 ──────────────────────────────────────────────────────────────

@Composable
private fun MxPlayerNewsTab(
    news: List<MxPlayerNews>,
    tabLoading: Boolean,
    canLoadMore: Boolean,
    loadingMore: Boolean,
    onPostClick: (String) -> Unit,
    onLoadMore: () -> Unit
) {
    if (news.isEmpty()) {
        if (!tabLoading) Text("暂无动态", fontSize = 13.sp, color = TextSecondary)
        return
    }
    Column {
        news.forEach { item ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .clickable { onPostClick(item.tid) }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.img.isNotEmpty()) {
                    Box(
                        Modifier.width(88.dp).height(60.dp)
                            .clip(RoundedCornerShape(6.dp))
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
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        item.title, fontSize = 14.sp, color = TextPrimary,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (item.publishTime.isNotEmpty()) {
                            Text(
                                item.publishTime, fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                        Text("回复 ${item.replies}", fontSize = 11.sp, color = TextSecondary)
                        if (item.lights > 0) {
                            Text("亮了 ${item.lights}", fontSize = 11.sp, color = TextSecondary)
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = DividerColor)
        }
        if (canLoadMore) {
            Box(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                OutlinedButton(enabled = !loadingMore, onClick = onLoadMore) {
                    Text(if (loadingMore) "加载中…" else "加载更多")
                }
            }
        }
    }
}

@Composable
private fun MxPlayerInfoTab(
    profile: MxPlayerProfile,
    injuries: List<MxInjury>,
    onTeamClick: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "个人资料", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            MxInfoRow("出生日期", profile.birthDate)
            MxInfoRow("国籍/地区", profile.country)
            MxInfoRow("籍贯", profile.nativePlace)
            MxInfoRow("大学", profile.collegeSchool)
            MxInfoRow("高中", profile.highSchool)
            MxInfoRow("选秀", profile.draftDisplayText)
            MxInfoRow("身高", profile.formattedHeight)
            MxInfoRow("体重", profile.formattedWeight)
            MxInfoRow("臂展", profile.formattedWingspan)
            MxInfoRow("站立摸高", profile.formattedStandingReach)
            MxInfoRow("年薪", profile.formattedSalary)
            profile.contractLines.forEach { line -> MxInfoRow("合同", line) }
            if (profile.bioInfo.isNotEmpty()) {
                SelectionContainer {
                    Text(
                        profile.bioInfo, fontSize = 12.sp, color = TextSecondary,
                        lineHeight = 19.sp, modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
        if (profile.teamInfoList.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "效力球队", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                profile.teamInfoList.forEach { history ->
                    Row(
                        Modifier.clip(RoundedCornerShape(6.dp))
                            .clickable { onTeamClick(history.teamName) }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MxLogo(history.logoLink, size = 24)
                        Text(
                            history.teamFullName.ifEmpty { history.teamName },
                            fontSize = 12.sp, color = TextPrimary
                        )
                        Text(
                            history.leagueType, fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
        if (injuries.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "伤病记录", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                injuries.forEach { injury ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            injury.date, fontSize = 12.sp, color = TextPrimary,
                            modifier = Modifier.width(100.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val main = listOf(injury.part, injury.detail)
                                .filter { it.isNotEmpty() }.joinToString(" · ")
                            if (main.isNotEmpty()) {
                                Text(main, fontSize = 12.sp, color = TextPrimary)
                            }
                            if (injury.status.isNotEmpty()) {
                                Text(
                                    injury.status, fontSize = 11.sp,
                                    color = TextSecondary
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
internal fun MxInfoRow(label: String, value: String) {
    if (value.isEmpty()) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            label, fontSize = 12.sp, color = TextSecondary,
            modifier = Modifier.width(80.dp)
        )
        SelectionContainer {
            Text(value, fontSize = 12.sp, color = TextPrimary)
        }
    }
}
