package com.hupux.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hupux.data.UpdateChecker
import com.hupux.data.model.MatchItem
import com.hupux.data.model.Zone
import com.hupux.data.repository.FollowedZonesRepository
import com.hupux.data.repository.HomeRepository
import com.hupux.data.repository.MessageRepository
import com.hupux.data.repository.ProfileRepository
import com.hupux.data.repository.ZoneRepository
import com.hupux.data.scraper.HupuDesktopScraper
import com.hupux.data.scraper.HupuMatchScraper
import com.hupux.data.scraper.HupuScraper
import com.hupux.desktop.data.DesktopCookieStorage
import com.hupux.desktop.data.DesktopImageUploader
import com.hupux.desktop.data.DesktopPrefs
import com.hupux.desktop.data.DesktopSession
import com.hupux.desktop.data.DisplayModeSetting
import com.hupux.desktop.ui.*
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.HupuXTheme
import kotlinx.coroutines.delay

/**
 * 桌面外壳，一比一复刻 Mac 版 RootView：
 * - 180dp 侧边栏（红底字标 + HupuHub + Windows 版、单色图标文字、
 *   选中浅底 + 红竖条、底部登录状态 + 未读数 + 版本号）；
 * - 六板块常驻保活：访问过的板块只换显隐不重建，滚动/数据状态保留；
 * - 每板块独立导航栈：详情页 push 覆盖根页面，侧边栏切换直接换板块，
 *   各板块栈互不影响（Mac 自定义分栏同理）；
 * - 竖屏窄窗（宽 < 760 或宽 < 高，受显示模式设置覆盖）收起侧边栏，
 *   改底部悬浮胶囊菜单，并为内容预留底部空间不遮挡回复栏等底栏；
 * - 顶行统一 44dp（见 ui/DesignSystem.kt 的 TopBarHeight），
 *   侧边栏头部与详情页顶栏同高、分隔线对齐；
 * - 普通动画：push 时新页右滑淡入、被覆盖页淡出，板块切换瞬间替换无动画。
 */

private enum class Section(val label: String, val glyph: String) {
    Home("首页", "⌂"),
    Discover("发现", "▦"),
    Score("评分", "★"),
    Search("搜索", "⌕"),
    Profile("我的", "☺"),
    Settings("设置", "⚙")
}

private sealed class Route {
    data class PostDetail(val tid: String) : Route()
    data class TopicDetail(val tagId: Long, val tagName: String) : Route()
    data class ZoneDetail(val zone: Zone) : Route()
    data class MatchDetail(val match: MatchItem) : Route()
    object Messages : Route()
    data class UserThreadList(val uid: String) : Route()
    data class UserReplyList(val uid: String) : Route()
    data class UserRecommendList(val uid: String) : Route()
    data class UserSpace(val uid: String) : Route()
    object UserFavoriteList : Route()
    // ── 新页面路由（签名约定见汇报，父代理整合时对齐）──
    data class PlayerDetail(val playerId: String, val playerName: String, val league: String) : Route()
    data class TeamZone(val teamName: String) : Route()
    data class LeagueStandings(val leagueLabel: String) : Route()
    object History : Route()
    data class NewPost(val zoneId: Int, val zoneName: String) : Route()
    data class ScheduleList(val tagLabel: String, val businessId: String) : Route()
}

private class ShellDeps(
    val homeRepo: HomeRepository,
    val zoneRepo: ZoneRepository,
    val followedRepo: FollowedZonesRepository,
    val profileRepo: ProfileRepository,
    val messageRepo: MessageRepository,
    val scraper: HupuScraper,
    val desktopScraper: HupuDesktopScraper,
    val imageUploader: DesktopImageUploader,
    val cookieStorage: DesktopCookieStorage,
    val updateChecker: UpdateChecker,
    val matchScraper: HupuMatchScraper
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
    matchScraper:   HupuMatchScraper,
    /** 显示模式被改成强制竖/横屏时通知窗口层调整窗口比例（Mac resizeWindow）。 */
    onDisplayModeChange: ((DisplayModeSetting) -> Unit)? = null
) {
    val deps = remember {
        ShellDeps(homeRepo, zoneRepo, followedRepo, profileRepo, messageRepo,
            scraper, desktopScraper, imageUploader, cookieStorage,
            updateChecker, matchScraper)
    }

    // 登录态/未读数：绑定 Session，并周期同步设置页写入的 Cookie 与外观 prefs，
    // 使侧边栏底部状态、主题、显示模式改完即时生效。
    remember { DesktopSession.bind(cookieStorage, profileRepo) }
    LaunchedEffect(Unit) {
        DesktopSession.refreshUnreadCount()
        while (true) {
            delay(2500)
            DesktopPrefs.refresh()
            if (DesktopSession.refreshLoginState()) {
                DesktopSession.refreshUnreadCount()
            }
        }
    }

    // 显示模式变化时通知窗口层（首次组合不触发，与 Mac onChange 一致）
    val displayMode = DesktopPrefs.displayMode
    var previousDisplayMode by remember { mutableStateOf<DisplayModeSetting?>(null) }
    LaunchedEffect(displayMode) {
        val previous = previousDisplayMode
        if (previous != null && previous != displayMode) {
            onDisplayModeChange?.invoke(displayMode)
        }
        previousDisplayMode = displayMode
    }

    var selection by remember { mutableStateOf(Section.Home) }
    // 已访问过的板块常驻保活（Mac visited 集合）
    var visited by remember { mutableStateOf(setOf(Section.Home)) }
    // 每板块独立导航栈：空栈 = 停在根页面
    val stacks = remember {
        Section.values().associateWith { mutableStateListOf<Route>() }
    }
    val focusManager = LocalFocusManager.current

    fun select(section: Section) {
        if (section == selection) return
        // 先加入常驻集合再切换，避免首帧选中尚未插入的板块出现空白
        visited = visited + section
        selection = section
        // 隐藏板块的文本框不能继续抢焦点/快捷键
        focusManager.clearFocus()
    }

    fun back() {
        val stack = stacks.getValue(selection)
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
    }

    val rootFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { rootFocusRequester.requestFocus() } }

    HupuXTheme {
        BoxWithConstraints(
            Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .focusRequester(rootFocusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    val isBackKey = event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Escape ||
                            (event.isAltPressed && event.key == Key.DirectionLeft))
                    if (isBackKey && stacks.getValue(selection).isNotEmpty()) {
                        back()
                        true
                    } else false
                }
        ) {
            val detectedPortrait = maxWidth < 760.dp || maxWidth < maxHeight
            val isPortrait = when (displayMode) {
                DisplayModeSetting.AUTO -> detectedPortrait
                DisplayModeSetting.PORTRAIT -> true
                DisplayModeSetting.LANDSCAPE -> false
            }
            val canBack = stacks.getValue(selection).isNotEmpty()

            Row(Modifier.fillMaxSize()) {
                if (!isPortrait) {
                    Sidebar(
                        selection = selection,
                        isLoggedIn = DesktopSession.isLoggedIn,
                        unreadCount = DesktopSession.unreadCount,
                        canBack = canBack,
                        onSelect = { select(it) },
                        onBack = { back() }
                    )
                    VerticalDivider(thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant)
                }

                // ── 内容区：六板块常驻 ZStack，只换显隐 ──
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    Box(
                        Modifier.fillMaxSize()
                            // 竖屏悬浮菜单预留底部空间，底栏不被遮挡
                            .padding(bottom = if (isPortrait) 84.dp else 0.dp)
                    ) {
                        // 隐藏板块先画、选中板块最后画，保证选中层在最上接事件
                        val ordered = visited.filter { it != selection } + selection
                        ordered.forEach { section ->
                            key(section) {
                                val stack = stacks.getValue(section)
                                val sectionSelected = section == selection
                                Box(
                                    Modifier.fillMaxSize()
                                        .alpha(if (sectionSelected) 1f else 0f)
                                        .drawWithContent { if (sectionSelected) drawContent() }
                                        .then(
                                            if (sectionSelected) Modifier
                                            else Modifier.clearAndSetSemantics { }
                                        )
                                ) {
                                    // 根页面常驻保活，详情页在其上逐层 push 覆盖
                                    NavLayer(isTop = stack.isEmpty(),
                                        interactive = sectionSelected && stack.isEmpty()) {
                                        SectionRoot(section, deps,
                                            push = { route -> pushRoute(stack, route) },
                                            selectSection = { select(it) })
                                    }
                                    stack.forEachIndexed { index, route ->
                                        // 同一路由可重复入栈（如帖子→用户→同一帖子），
                                        // key 必须带 index 保证唯一
                                        key(index, route) {
                                            val isTop = index == stack.lastIndex
                                            NavLayer(isTop = isTop,
                                                interactive = sectionSelected && isTop) {
                                                RouteContent(route, deps,
                                                    push = { next -> pushRoute(stack, next) },
                                                    back = {
                                                        if (stack.isNotEmpty()) {
                                                            stack.removeAt(stack.lastIndex)
                                                        }
                                                    },
                                                    selectSection = { select(it) })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (isPortrait) {
                        if (canBack) {
                            // 竖屏无侧边栏时的兜底返回（详情页自带顶栏返回后可移除）
                            Row(
                                Modifier.align(Alignment.TopStart)
                                    .padding(12.dp)
                                    .shadow(4.dp, CircleShape)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                                    .clickable { back() }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("‹ 返回", fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium, color = HupuRed)
                            }
                        }
                        FloatingMenu(
                            selection = selection,
                            unreadCount = DesktopSession.unreadCount,
                            onSelect = { select(it) },
                            modifier = Modifier.align(Alignment.BottomCenter)
                                .padding(bottom = 14.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 导航层：push 时右滑淡入，被覆盖时淡出（普通动画）；
 * 非顶层/隐藏板块的层不接指针事件，避免看不见的页面抢点击。
 */
@Composable
private fun NavLayer(isTop: Boolean, interactive: Boolean, content: @Composable () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(isTop) {
        progress.animateTo(if (isTop) 1f else 0f, tween(durationMillis = 220))
    }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                alpha = progress.value
                translationX = (1f - progress.value) * 40.dp.toPx()
            }
            .background(MaterialTheme.colorScheme.background)
            .then(if (interactive) Modifier else Modifier.clearAndSetSemantics { })
    ) {
        content()
        if (!interactive) {
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                                .changes.forEach { it.consume() }
                        }
                    }
                }
            )
        }
    }
}

/** 侧边栏：顶部 App 标识、单色图标板块行、底部登录状态/版本号（Mac sidebar）。 */
@Composable
private fun Sidebar(
    selection: Section,
    isLoggedIn: Boolean,
    unreadCount: Int,
    canBack: Boolean,
    onSelect: (Section) -> Unit,
    onBack: () -> Unit
) {
    Column(
        Modifier.width(180.dp).fillMaxHeight()
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
    ) {
        Row(
            Modifier.fillMaxWidth().height(TopBarHeight)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 字标为白色，深浅模式都垫虎扑红圆角底才看得见
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(HupuRed),
                contentAlignment = Alignment.Center
            ) {
                Text("虎扑", color = Color.White, fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp, maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            Column {
                Text("HupuHub", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                Text("Windows 版", fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
        }
        HorizontalDivider(thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant)

        Column(
            Modifier.padding(horizontal = 10.dp).padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Section.values().forEach { section ->
                SidebarRow(
                    section = section,
                    selected = selection == section,
                    unreadCount = if (section == Section.Profile) unreadCount else 0,
                    onClick = { onSelect(section) }
                )
            }
        }

        Spacer(Modifier.weight(1f))

        if (canBack) {
            // 兜底返回：各详情页自带顶栏返回后可移除（Esc / Alt+← 同样可用）
            Row(
                Modifier.padding(horizontal = 10.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onBack() }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("‹", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = HupuRed)
                Spacer(Modifier.width(6.dp))
                Text("返回", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = HupuRed)
            }
            Spacer(Modifier.height(8.dp))
        }

        HorizontalDivider(
            Modifier.padding(horizontal = 14.dp), thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "☺", fontSize = 26.sp,
                color = if (isLoggedIn) HupuRed
                        else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (isLoggedIn) "已登录" else "未登录",
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface, maxLines = 1
                )
                Text(
                    when {
                        isLoggedIn && unreadCount > 0 -> "$unreadCount 条未读消息"
                        isLoggedIn -> "HupuHub"
                        else -> "点「我的」登录账号"
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Text("v1.0.0", fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun SidebarRow(
    section: Section,
    selected: Boolean,
    unreadCount: Int,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                else Color.Transparent
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            Text(
                section.glyph, fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) HupuRed
                        else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(11.dp))
        Text(
            section.label, fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        if (unreadCount > 0) {
            Text(
                "$unreadCount", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.clip(CircleShape).background(HupuRed)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        if (selected) {
            Box(
                Modifier.width(4.dp).height(18.dp)
                    .clip(RoundedCornerShape(2.dp)).background(HupuRed)
            )
        }
    }
}

/** 竖屏悬浮菜单：底部胶囊条，六大板块一键切换（Mac floatingMenu + LiquidGlassCapsule 回退样式）。 */
@Composable
private fun FloatingMenu(
    selection: Section,
    unreadCount: Int,
    onSelect: (Section) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier
            .shadow(8.dp, CircleShape)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Section.values().forEach { section ->
            val selected = selection == section
            Box(
                Modifier.width(56.dp)
                    .clip(CircleShape)
                    .background(if (selected) HupuRed.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable { onSelect(section) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        section.glyph, fontSize = 16.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) HupuRed else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        section.label, fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) HupuRed else MaterialTheme.colorScheme.onSurface
                    )
                }
                if (section == Section.Profile && unreadCount > 0) {
                    Box(
                        Modifier.align(Alignment.TopEnd)
                            .padding(end = 10.dp)
                            .size(8.dp).clip(CircleShape).background(HupuRed)
                    )
                }
            }
        }
    }
}

/** 板块根页面（常驻保活层）。调用保持现有签名，新回调靠默认值兜底。 */
@Composable
private fun SectionRoot(
    section: Section,
    deps: ShellDeps,
    push: (Route) -> Unit,
    selectSection: (Section) -> Unit
) {
    when (section) {
        Section.Home -> HomeScreen(
            deps.homeRepo, deps.zoneRepo, deps.followedRepo,
            onPostClick = { tid -> push(Route.PostDetail(tid)) },
            onTopicClick = { tagId, name -> push(Route.TopicDetail(tagId, name)) },
            matchScraper = deps.matchScraper,
            onMatchClick = { match -> push(Route.MatchDetail(match)) },
            onZoneClick = { id, name -> push(Route.ZoneDetail(Zone(id.toIntOrNull() ?: 0, name, "", ""))) },
            onTeamClick = { teamName -> push(Route.TeamZone(teamName)) },
            onLeagueClick = { label -> push(Route.LeagueStandings(label)) }
        )

        Section.Discover -> ZoneListScreen(
            repo = deps.zoneRepo,
            onZoneClick = { zone -> push(Route.ZoneDetail(zone)) },
            followedRepo = deps.followedRepo,
            onLeagueClick = { push(Route.LeagueStandings("NBA")) }
        )

        Section.Score -> ScoreScreen(
            deps.matchScraper,
            onPostClick = { tid -> push(Route.PostDetail(tid)) },
            onPlayerClick = { id, name, league -> push(Route.PlayerDetail(id, name, league)) },
            onTeamClick = { teamName -> push(Route.TeamZone(teamName)) }
        ) { match -> push(Route.MatchDetail(match)) }

        Section.Search -> SearchScreen(
            scraper = deps.scraper,
            onPostClick = { tid -> push(Route.PostDetail(tid)) },
            onZoneClick = { zone -> push(Route.ZoneDetail(zone)) },
            onUserClick = { uid -> push(Route.UserSpace(uid)) },
            desktopScraper = deps.desktopScraper
        )

        Section.Profile -> ProfileScreen(
            repo = deps.profileRepo,
            cookieStorage = deps.cookieStorage,
            onSettingsClick = { selectSection(Section.Settings) },
            onThreadsClick = { uid -> push(Route.UserThreadList(uid)) },
            onRepliesClick = { uid -> push(Route.UserReplyList(uid)) },
            onRecommendClick = { uid -> push(Route.UserRecommendList(uid)) },
            onMessagesClick = { push(Route.Messages) },
            onFavoritesClick = { push(Route.UserFavoriteList) },
            onZoneClick = { id, name -> push(Route.ZoneDetail(Zone(id, name, "", ""))) },
            onPostClick = { tid -> push(Route.PostDetail(tid)) }
        )

        Section.Settings -> SettingsScreen(deps.cookieStorage, deps.updateChecker)
    }
}

/** 详情页路由（push 覆盖层）。现有页面保持现有签名；新页面按约定签名接线。 */
@Composable
private fun RouteContent(
    route: Route,
    deps: ShellDeps,
    push: (Route) -> Unit,
    back: () -> Unit,
    selectSection: (Section) -> Unit
) {
    when (route) {
        is Route.PostDetail -> PostDetailScreen(
            tid = route.tid,
            scraper = deps.scraper,
            desktopScraper = deps.desktopScraper,
            cookieStorage = deps.cookieStorage,
            imageUploader = deps.imageUploader,
            onOpenUser = { puid -> push(Route.UserSpace(puid)) },
            onBack = back
        )

        is Route.TopicDetail -> TopicDetailScreen(
            tagId = route.tagId,
            tagName = route.tagName,
            homeRepo = deps.homeRepo,
            onPostClick = { tid -> push(Route.PostDetail(tid)) },
            onBack = back
        )

        is Route.ZoneDetail -> ZoneDetailScreen(
            zone = route.zone,
            repo = deps.zoneRepo,
            followedRepo = deps.followedRepo,
            desktopScraper = deps.desktopScraper,
            imageUploader = deps.imageUploader,
            cookieStorage = deps.cookieStorage,
            onPostClick = { tid -> push(Route.PostDetail(tid)) },
            onBack = back,
            onTeamClick = { push(Route.TeamZone(route.zone.topicName)) },
            onLeagueClick = { push(Route.LeagueStandings("NBA")) }
        )

        is Route.MatchDetail -> MatchDetailScreen(
            deps.matchScraper, route.match,
            onBack = back,
            onPostClick = { tid -> push(Route.PostDetail(tid)) },
            onPlayerClick = { id, name, league -> push(Route.PlayerDetail(id, name, league)) },
            onTeamClick = { teamName -> push(Route.TeamZone(teamName)) }
        )

        is Route.Messages -> MessagesScreen(
            deps.messageRepo,
            onPostClick = { tid -> push(Route.PostDetail(tid)) },
            onBack = back,
            onUserClick = { uid -> push(Route.UserSpace(uid)) }
        )

        is Route.UserThreadList -> UserThreadListScreen(
            uid = route.uid,
            scraper = deps.desktopScraper,
            onPostClick = { tid -> push(Route.PostDetail(tid)) },
            onBack = back
        )

        is Route.UserReplyList -> UserReplyListScreen(
            uid = route.uid,
            scraper = deps.desktopScraper,
            onPostClick = { tid -> push(Route.PostDetail(tid)) },
            onBack = back
        )

        is Route.UserRecommendList -> UserRecommendListScreen(
            uid = route.uid,
            scraper = deps.desktopScraper,
            onPostClick = { tid -> push(Route.PostDetail(tid)) },
            onBack = back
        )

        is Route.UserSpace -> UserSpaceScreen(
            uid = route.uid,
            scraper = deps.desktopScraper,
            onPostClick = { tid -> push(Route.PostDetail(tid)) },
            onBack = back
        )

        is Route.UserFavoriteList -> UserFavoriteListScreen(
            profileRepo = deps.profileRepo,
            onPostClick = { tid -> push(Route.PostDetail(tid)) },
            onBack = back
        )

        // ── 新页面（约定签名，见汇报）──
        is Route.PlayerDetail -> PlayerDetailScreen(
            playerId = route.playerId,
            playerName = route.playerName,
            league = route.league,
            onBack = back,
            onPostClick = { tid -> push(Route.PostDetail(tid)) },
            onTeamClick = { teamName -> push(Route.TeamZone(teamName)) }
        )

        is Route.TeamZone -> TeamZoneScreen(
            teamName = route.teamName,
            matchScraper = deps.matchScraper,
            onBack = back,
            onPostClick = { tid -> push(Route.PostDetail(tid)) },
            onMatchClick = { match -> push(Route.MatchDetail(match)) },
            onPlayerClick = { playerId, playerName, league ->
                push(Route.PlayerDetail(playerId, playerName, league))
            }
        )

        is Route.LeagueStandings -> LeagueStandingsScreen(
            leagueLabel = route.leagueLabel,
            matchScraper = deps.matchScraper,
            onBack = back,
            onTeamClick = { teamName -> push(Route.TeamZone(teamName)) },
            onPlayerClick = { playerId, playerName, league ->
                push(Route.PlayerDetail(playerId, playerName, league))
            }
        )

        is Route.History -> HistoryScreen(
            onBack = back,
            onPostClick = { tid -> push(Route.PostDetail(tid)) }
        )

        is Route.NewPost -> NewPostScreen(
            zoneId = route.zoneId,
            zoneName = route.zoneName,
            desktopScraper = deps.desktopScraper,
            imageUploader = deps.imageUploader,
            cookieStorage = deps.cookieStorage,
            onBack = back,
            onPosted = { tid ->
                back()
                if (tid > 0) push(Route.PostDetail(tid.toString()))
            }
        )

        is Route.ScheduleList -> ScheduleListScreen(
            tagLabel = route.tagLabel,
            businessId = route.businessId,
            matchScraper = deps.matchScraper,
            onMatchClick = { match -> push(Route.MatchDetail(match)) },
            onBack = back
        )
    }
}

/** push 防重复：双击卡片时相同路由 600ms 内只入栈一次。 */
private var lastPushRoute: Route? = null
private var lastPushAt: Long = 0L
private fun pushRoute(stack: MutableList<Route>, route: Route) {
    val now = System.currentTimeMillis()
    if (route == lastPushRoute && now - lastPushAt < 600) return
    lastPushRoute = route; lastPushAt = now
    stack.add(route)
}
