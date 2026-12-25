package com.hupux.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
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
 * - 板块切换瞬间替换无动画；
 * - 切换性能：selection/visited 只以 State 形式下传，各板块用
 *   derivedStateOf 只订阅自己的显隐，父层不读 selection/visited/登录态，
 *   故切换只重组侧边栏与新旧两个板块的浅层外壳；回调全部 remember 稳定，
 *   未切换的保活板块因参数不变被跳过重组（其内部读 Cookie/文件/图片的
 *   组合代码不会在切换时重跑）；隐藏板块与被覆盖层不测量、不放置，
 *   只保留组合状态，避免六个 Lazy 列表在每次切换时全量 measure。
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

/**
 * 依赖在外壳生命周期内永不更换。标 @Immutable 后 SectionRoot/RouteContent
 * 的 deps 参数按结构相等判定可跳过重组；否则每次父层重组都会连带
 * 重组全部保活板块（内部含同步读 prefs/文件与图片组合）。
 */
@Immutable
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

    // 登录态/未读数：绑定 Session，并周期同步设置页/我的页直接写入 prefs 的
    // Cookie（绕过 snapshot state，只能轮询发现），使侧边栏底部状态即时生效。
    // 外观/字体/显示模式由设置页经 DesktopPrefs 的 state 直接写入、已即时
    // 生效，不再每 5 秒 prefs.sync() 读 Windows 注册表做无谓同步。
    // 轮询与未读数网络请求全走 IO 线程，值未变时不写 state、不触发重组，
    // 因此轮询本身不会在切换帧抢 UI 线程。
    remember { DesktopSession.bind(cookieStorage, profileRepo) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            DesktopSession.refreshUnreadCount()
        }
        while (true) {
            delay(5000)
            val loginChanged = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                DesktopSession.refreshLoginState()
            }
            if (loginChanged) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    DesktopSession.refreshUnreadCount()
                }
            }
        }
    }

    // selection/visited 只以 State 对象下传：App 与内容容器不读其值，
    // 切换时不会使整棵外壳重组；各板块/侧边栏在自己的作用域里读，
    // 板块再用 derivedStateOf 收窄到「自己是否选中/已访问」布尔。
    val selectionState = remember { mutableStateOf(Section.Home) }
    // 已访问过的板块常驻保活（Mac visited 集合）
    val visitedState = remember { mutableStateOf(setOf(Section.Home)) }
    // 每板块独立导航栈：空栈 = 停在根页面
    val stacks = remember {
        Section.values().associateWith { mutableStateListOf<Route>() }
    }
    // 返回钮显隐只订阅布尔结果：切换到同为「有/无详情栈」的板块时
    // 侧边栏/悬浮返回钮不因 selection 变化而重组。
    val canBackState = remember {
        derivedStateOf { stacks.getValue(selectionState.value).isNotEmpty() }
    }
    val focusManager = LocalFocusManager.current
    val rootFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { rootFocusRequester.requestFocus() } }

    // 回调只捕获稳定的 State/栈对象并 remember 住：身份不变，
    // 子板块才能凭参数相等跳过重组（此前每次重组新建 lambda，
    // 六个保活板块全部连带重组，含其内部同步 IO 与图片组合）。
    val selectSection: (Section) -> Unit = remember(focusManager, rootFocusRequester) {
        { section ->
            if (selectionState.value != section) {
                // 只改 selection：已访问板块下一帧直接显隐；
                // 首次访问的板块由下方 effect 延迟一帧再加入常驻集合组合，
                // 使侧边栏高亮先画出来，首访组合里的同步读 prefs/文件
                // 与首帧 measure 不堵点击反馈（快速连点跳过的板块不加载）
                selectionState.value = section
                // 隐藏板块的文本框不能继续抢焦点/快捷键/光标闪烁帧，
                // 焦点收回外壳根节点，Esc / Alt+← 仍可用
                focusManager.clearFocus()
                runCatching { rootFocusRequester.requestFocus() }
            }
        }
    }
    val backCurrent: () -> Unit = remember {
        {
            val stack = stacks.getValue(selectionState.value)
            if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
            Unit
        }
    }

    // 首次访问延迟一帧组合（见 selectSection 注释）。snapshotFlow 只在
    // selection 真正变化时发射，不使 App 本身订阅 selection 重组；
    // 延迟期间用户已切走则不组合、不触发该板块的加载。
    LaunchedEffect(Unit) {
        snapshotFlow { selectionState.value }.collect { section ->
            if (section !in visitedState.value) {
                withFrameNanos { }
                if (selectionState.value == section &&
                    section !in visitedState.value
                ) {
                    visitedState.value = visitedState.value + section
                }
            }
        }
    }

    HupuXTheme {
        ShellContent(
            deps = deps,
            selectionState = selectionState,
            visitedState = visitedState,
            stacks = stacks,
            canBackState = canBackState,
            selectSection = selectSection,
            backCurrent = backCurrent,
            rootFocusRequester = rootFocusRequester,
            onDisplayModeChange = onDisplayModeChange
        )
    }
}

/**
 * 外壳布局层：只读显示模式与窗口约束，不读 selection/visited/登录态，
 * 因此板块切换、未读数变化都不会使本层（及内容容器）重组；
 * 窗口 resize 时 BoxWithConstraints 内容会重跑，但各板块参数不变被跳过，
 * 只有当前可见板块参与重新 measure。
 */
@Composable
private fun ShellContent(
    deps: ShellDeps,
    selectionState: State<Section>,
    visitedState: State<Set<Section>>,
    stacks: Map<Section, MutableList<Route>>,
    canBackState: State<Boolean>,
    selectSection: (Section) -> Unit,
    backCurrent: () -> Unit,
    rootFocusRequester: FocusRequester,
    onDisplayModeChange: ((DisplayModeSetting) -> Unit)?
) {
    // 显示模式变化时通知窗口层（首次组合不触发，与 Mac onChange 一致）
    val displayMode = DesktopPrefs.displayMode
    val previousDisplayModeState = remember { mutableStateOf<DisplayModeSetting?>(null) }
    LaunchedEffect(displayMode) {
        val previous = previousDisplayModeState.value
        if (previous != null && previous != displayMode) {
            onDisplayModeChange?.invoke(displayMode)
        }
        previousDisplayModeState.value = displayMode
    }

    // 键处理 lambda 身份稳定，避免 modifier 链每次重组都换新元素触发 relayout；
    // 事件发生时才读当前 selection/栈，不在组合期订阅。
    val keyHandler: (KeyEvent) -> Boolean = remember(backCurrent) {
        { event ->
            val isBackKey = event.type == KeyEventType.KeyDown &&
                (event.key == Key.Escape ||
                    (event.isAltPressed && event.key == Key.DirectionLeft))
            if (isBackKey && stacks.getValue(selectionState.value).isNotEmpty()) {
                backCurrent()
                true
            } else false
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent(keyHandler)
    ) {
        val detectedPortrait = maxWidth < 760.dp || maxWidth < maxHeight
        val isPortrait = when (displayMode) {
            DisplayModeSetting.AUTO -> detectedPortrait
            DisplayModeSetting.PORTRAIT -> true
            DisplayModeSetting.LANDSCAPE -> false
        }

            Row(Modifier.fillMaxSize()) {
                if (!isPortrait) {
                    Sidebar(
                        selectionState = selectionState,
                        canBackState = canBackState,
                        onSelect = selectSection,
                        onBack = backCurrent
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
                        // 固定枚举顺序、每板块一个稳定 key 槽位：切换时绝不
                        // 重排子项（此前把选中板块挪到最后，六个保活子树的
                        // layout 节点每次切换都被移动并重新 measure/place）。
                        // 隐藏板块不测量不放置，故无需靠绘制顺序保证选中层
                        // 在最上接事件。未访问板块只占空槽位、不组合不加载。
                        Section.values().forEach { section ->
                            key(section) {
                                SectionPane(
                                    section = section,
                                    deps = deps,
                                    selectionState = selectionState,
                                    visitedState = visitedState,
                                    stack = stacks.getValue(section),
                                    selectSection = selectSection
                                )
                            }
                        }
                    }

                    if (isPortrait) {
                        // 竖屏无侧边栏时的兜底返回（详情页自带顶栏返回后可移除）
                        PortraitBackButton(
                            canBackState = canBackState,
                            onBack = backCurrent,
                            modifier = Modifier.align(Alignment.TopStart)
                                .padding(12.dp)
                        )
                        FloatingMenu(
                            selectionState = selectionState,
                            onSelect = selectSection,
                            modifier = Modifier.align(Alignment.BottomCenter)
                                .padding(bottom = 14.dp)
                        )
                    }
                }
            }
    }
}

/**
 * 单个保活板块的外壳：用 derivedStateOf 只订阅「自己是否已访问/被选中」，
 * 切换时只有新旧两个板块的本层重组，其余四个完全不动；根页面与详情层
 * 参数（deps/回调身份）不变时被跳过重组，内部 LaunchedEffect 不重启、
 * 不重跑同步 IO/网络/图片组合。隐藏时整层不测量不放置（见
 * [HiddenPaneModifier]），组合状态（滚动/数据/图片 painter）保留。
 */
@Composable
private fun SectionPane(
    section: Section,
    deps: ShellDeps,
    selectionState: State<Section>,
    visitedState: State<Set<Section>>,
    stack: MutableList<Route>,
    selectSection: (Section) -> Unit
) {
    val isVisited by remember(section) {
        derivedStateOf { section in visitedState.value }
    }
    val selected by remember(section) {
        derivedStateOf { selectionState.value == section }
    }
    // push/back 身份按栈稳定，子页面凭参数相等跳过重组
    val push: (Route) -> Unit = remember(stack) {
        { route -> pushRoute(stack, route) }
    }
    val back: () -> Unit = remember(stack) {
        {
            if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
            Unit
        }
    }

    if (!isVisited) return

    Box(
        Modifier.fillMaxSize()
            .then(if (selected) Modifier else HiddenPaneModifier)
    ) {
        // 根页面常驻保活，详情页在其上逐层 push 覆盖；
        // 非交互层（被覆盖的根页/非顶详情/隐藏板块的全部层）不测量
        NavLayer(interactive = selected && stack.isEmpty()) {
            SectionRoot(section, deps, push = push, selectSection = selectSection)
        }
        stack.forEachIndexed { index, route ->
            // 同一路由可重复入栈（如帖子→用户→同一帖子），
            // key 必须带 index 保证唯一
            key(index, route) {
                NavLayer(interactive = selected && index == stack.lastIndex) {
                    RouteContent(route, deps,
                        push = push, back = back, selectSection = selectSection)
                }
            }
        }
    }
}

/** 竖屏兜底返回钮：只在自己的作用域读 canBack 布尔。 */
@Composable
private fun PortraitBackButton(
    canBackState: State<Boolean>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!canBackState.value) return
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier
            .shadow(4.dp, CircleShape)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onBack
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("‹ 返回", fontSize = 13.sp,
            fontWeight = FontWeight.Medium, color = HupuRed)
    }
}

/**
 * 隐藏层修饰符（单例，身份恒定，未变化的板块不会因 modifier 链换新
 * 元素而被标记 relayout）。
 *
 * 关键：不测量子项。此前的实现先 `measurable.measure(constraints)`
 * 再不放置——六个保活板块的 Lazy 列表/文本/图片在每次切换、每次
 * 父层 relayout 时仍被全量 measure，只是省了绘制，这是切换卡顿
 * 的主要来源。现在隐藏板块与被覆盖层只保留组合（remember 状态、
 * 滚动位置、LaunchedEffect、已解码图片 painter 都在），layout
 * 子树完全不参与测量/放置/绘制/命中；切回时只 measure 当前板块，
 * 且其子节点约束未变时可复用上次 measure 缓存。
 */
private val HiddenPaneModifier: Modifier = Modifier
    .layout { _, _ -> layout(0, 0) { } }
    .clearAndSetSemantics { }

/**
 * 导航层：push 瞬间替换（无全屏淡入/位移合成）；
 * 非交互层不测量、不绘制、不抢点击/滚轮，只保活组合状态。
 */
@Composable
private fun NavLayer(interactive: Boolean, content: @Composable () -> Unit) {
    val background = MaterialTheme.colorScheme.background
    Box(
        Modifier.fillMaxSize()
            .then(
                if (interactive) Modifier.background(background)
                else HiddenPaneModifier
            )
    ) {
        content()
    }
}

/**
 * 侧边栏：顶部 App 标识、单色图标板块行、底部登录状态/版本号（Mac sidebar）。
 * selection/登录态/未读数/canBack 只在本作用域读，变化只重组侧边栏本身，
 * 不连带内容区六个保活板块。
 */
@Composable
private fun Sidebar(
    selectionState: State<Section>,
    canBackState: State<Boolean>,
    onSelect: (Section) -> Unit,
    onBack: () -> Unit
) {
    val selection = selectionState.value
    val isLoggedIn = DesktopSession.isLoggedIn
    val unreadCount = DesktopSession.unreadCount
    val canBack = canBackState.value
    val backInteractionSource = remember { MutableInteractionSource() }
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
                    onSelect = onSelect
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
                    .clickable(
                        interactionSource = backInteractionSource,
                        indication = null,
                        onClick = onBack
                    )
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
    onSelect: (Section) -> Unit
) {
    // 点击回调与 interactionSource 身份稳定：未变化的行可跳过重组；
    // indication=null 去掉 ripple 动画帧，选中底色即时反馈（Mac 同理）
    val onClick = remember(section, onSelect) { { onSelect(section) } }
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                else Color.Transparent
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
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
    selectionState: State<Section>,
    onSelect: (Section) -> Unit,
    modifier: Modifier = Modifier
) {
    // 只在本作用域读 selection/未读数，变化不连带内容区重组
    val selection = selectionState.value
    val unreadCount = DesktopSession.unreadCount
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
            FloatingMenuItem(
                section = section,
                selected = selection == section,
                showUnreadDot = section == Section.Profile && unreadCount > 0,
                onSelect = onSelect
            )
        }
    }
}

@Composable
private fun FloatingMenuItem(
    section: Section,
    selected: Boolean,
    showUnreadDot: Boolean,
    onSelect: (Section) -> Unit
) {
    val onClick = remember(section, onSelect) { { onSelect(section) } }
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        Modifier.width(56.dp)
            .clip(CircleShape)
            .background(if (selected) HupuRed.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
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
        if (showUnreadDot) {
            Box(
                Modifier.align(Alignment.TopEnd)
                    .padding(end = 10.dp)
                    .size(8.dp).clip(CircleShape).background(HupuRed)
            )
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
