package com.hupux.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.HupuXTheme
import com.hupux.data.model.Zone
import com.hupux.data.repository.FollowedZonesRepository
import com.hupux.data.repository.HomeRepository
import com.hupux.data.repository.MessageRepository
import com.hupux.data.repository.ProfileRepository
import com.hupux.data.repository.ZoneRepository
import com.hupux.data.UpdateChecker
import com.hupux.data.scraper.HupuDesktopScraper
import com.hupux.data.model.MatchItem
import com.hupux.data.scraper.HupuMatchScraper
import com.hupux.data.scraper.HupuScraper
import com.hupux.desktop.data.DesktopCookieStorage
import com.hupux.desktop.data.DesktopImageUploader
import com.hupux.desktop.ui.*

private sealed class Screen {
    object Home : Screen()
    object ZoneList : Screen()
    object Search : Screen()
    object Profile : Screen()
    object Settings : Screen()
    object Messages : Screen()
    object Score : Screen()
    data class MatchDetail(val match: MatchItem) : Screen()
    data class PostDetail(val tid: String) : Screen()
    data class ZoneDetail(val zone: Zone) : Screen()
    data class TopicDetail(val tagId: Long, val tagName: String) : Screen()
    data class UserThreadList(val uid: String) : Screen()
    data class UserReplyList(val uid: String) : Screen()
    data class UserRecommendList(val uid: String) : Screen()
    data class UserSpace(val uid: String) : Screen()
    object UserFavoriteList : Screen()
}

private val tabs = listOf(
    Pair(Screen.Home,      "⌂  首页"),
    Pair(Screen.ZoneList,  "▦  发现"),
    Pair(Screen.Score,     "★  评分"),
    Pair(Screen.Search,    "⌕  搜索"),
    Pair(Screen.Profile,   "☺  我的"),
    Pair(Screen.Settings,  "⚙  设置")
)

@Composable
fun App(
    homeRepo:       HomeRepository,
    zoneRepo:       ZoneRepository,
    followedRepo:   FollowedZonesRepository,
    profileRepo:    ProfileRepository,
    messageRepo:    MessageRepository,
    scraper:        HupuScraper,
    desktopScraper: HupuDesktopScraper,
    imageUploader:  DesktopImageUploader,
    cookieStorage:  DesktopCookieStorage,
    updateChecker:  UpdateChecker,
    matchScraper:   HupuMatchScraper
) {
    val backStack = remember { mutableStateListOf<Screen>(Screen.Home) }
    val current by derivedStateOf { backStack.last() }

    fun push(screen: Screen) { backStack.add(screen) }
    fun back() { if (backStack.size > 1) backStack.removeLast() }

    val selectedTab by derivedStateOf {
        when (current) {
            is Screen.Home, is Screen.PostDetail, is Screen.TopicDetail -> 0
            is Screen.ZoneList, is Screen.ZoneDetail                -> 1
            is Screen.Score, is Screen.MatchDetail                  -> 2
            is Screen.Search                                        -> 3
            is Screen.Settings                                      -> 5
            else                                                    -> 4
        }
    }

    HupuXTheme {
        Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            // ── 简约侧边栏（与 Mac 版对齐：单色、选中浅底+红竖条）──
            Column(
                Modifier.width(208.dp).fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp)) {
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
                        .background(HupuRed), contentAlignment = Alignment.Center) {
                        Text("虎", color = Color.White, fontWeight = FontWeight.ExtraBold,
                            fontSize = 19.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("虎扑 X", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface)
                        Text("Windows 版", fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(20.dp))
                tabs.forEachIndexed { idx, (rootScreen, label) ->
                    val selected = selectedTab == idx
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected)
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                                else Color.Transparent)
                            .clickable { backStack.clear(); backStack.add(rootScreen) }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f))
                        if (selected) {
                            Box(Modifier.width(4.dp).height(18.dp)
                                .clip(RoundedCornerShape(2.dp)).background(HupuRed))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Spacer(Modifier.weight(1f))
                if (backStack.size > 1) {
                    OutlinedButton(onClick = { back() },
                        modifier = Modifier.fillMaxWidth()) { Text("← 返回") }
                    Spacer(Modifier.height(8.dp))
                }
                Text("v${BuildConfig.VERSION_NAME}", fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp))
            }
            VerticalDivider(thickness = 0.5.dp)

            // ── Content ──────────────────────────────────────────────────────
            Box(Modifier.weight(1f).fillMaxHeight()) {
            when (val s = current) {
                is Screen.Home -> HomeScreen(
                    homeRepo, zoneRepo, followedRepo,
                    onPostClick  = { tid -> push(Screen.PostDetail(tid)) },
                    onTopicClick = { tagId, name -> push(Screen.TopicDetail(tagId, name)) },
                    matchScraper = matchScraper,
                    onMatchClick = { match -> push(Screen.MatchDetail(match)) }
                )

                is Screen.Score -> ScoreScreen(matchScraper) { match ->
                    push(Screen.MatchDetail(match))
                }

                is Screen.MatchDetail -> MatchDetailScreen(matchScraper, s.match)

                is Screen.TopicDetail -> TopicDetailScreen(
                    tagId       = s.tagId,
                    tagName     = s.tagName,
                    homeRepo    = homeRepo,
                    onPostClick = { tid -> push(Screen.PostDetail(tid)) }
                )

                is Screen.ZoneList -> ZoneListScreen(zoneRepo) { zone -> push(Screen.ZoneDetail(zone)) }

                is Screen.ZoneDetail -> ZoneDetailScreen(
                    zone          = s.zone,
                    repo          = zoneRepo,
                    followedRepo  = followedRepo,
                    desktopScraper = desktopScraper,
                    imageUploader = imageUploader,
                    cookieStorage = cookieStorage,
                    onPostClick   = { tid -> push(Screen.PostDetail(tid)) }
                )

                is Screen.Search -> SearchScreen(scraper) { tid -> push(Screen.PostDetail(tid)) }


                is Screen.Profile -> ProfileScreen(
                    repo = profileRepo,
                    cookieStorage = cookieStorage,
                    onSettingsClick = { push(Screen.Settings) },
                    onThreadsClick = { uid -> push(Screen.UserThreadList(uid)) },
                    onRepliesClick = { uid -> push(Screen.UserReplyList(uid)) },
                    onRecommendClick = { uid -> push(Screen.UserRecommendList(uid)) },
                    onMessagesClick = { push(Screen.Messages) },
                    onFavoritesClick = { push(Screen.UserFavoriteList) },
                    onZoneClick = { id, name ->
                        push(Screen.ZoneDetail(Zone(id, name, "", "")))
                    }
                )

                is Screen.Settings -> SettingsScreen(cookieStorage, updateChecker)

                is Screen.Messages -> MessagesScreen(messageRepo) { tid -> push(Screen.PostDetail(tid)) }

                is Screen.PostDetail -> PostDetailScreen(
                    tid = s.tid,
                    scraper = scraper,
                    desktopScraper = desktopScraper,
                    cookieStorage = cookieStorage,
                    imageUploader = imageUploader,
                    onOpenUser = { puid -> push(Screen.UserSpace(puid)) }
                )

                is Screen.UserThreadList -> UserThreadListScreen(
                    uid = s.uid,
                    scraper = desktopScraper,
                    onPostClick = { tid -> push(Screen.PostDetail(tid)) }
                )

                is Screen.UserReplyList -> UserReplyListScreen(
                    uid = s.uid,
                    scraper = desktopScraper,
                    onPostClick = { tid -> push(Screen.PostDetail(tid)) }
                )

                is Screen.UserRecommendList -> UserRecommendListScreen(
                    uid = s.uid,
                    scraper = desktopScraper,
                    onPostClick = { tid -> push(Screen.PostDetail(tid)) }
                )

                is Screen.UserSpace -> UserSpaceScreen(
                    uid = s.uid,
                    scraper = desktopScraper,
                    onPostClick = { tid -> push(Screen.PostDetail(tid)) }
                )

                is Screen.UserFavoriteList -> UserFavoriteListScreen(
                    profileRepo = profileRepo,
                    onPostClick = { tid -> push(Screen.PostDetail(tid)) }
                )
            }
            }
        }
    }
}
