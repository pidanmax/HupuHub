package com.hupux.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hupux.data.local.FollowedZoneEntity
import com.hupux.data.model.Zone
import com.hupux.data.model.ZoneCategory
import com.hupux.data.repository.FollowedZonesRepository
import com.hupux.data.repository.ZoneRepository
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 发现（对应 Mac DiscoverView）：顶行 44 高，搜索专区 + 分类筛选 + 刷新；
 * 顶部「我的关注」区块 + 各分类多列网格专区。
 *
 * followedRepo 为可选参数（App 层接线后传入本地关注记录，与专区页「关注」
 * 同一份数据）；未传入时「我的关注」显示空提示。onLeagueClick 非空时才
 * 显示 Mac 版的「联赛榜单」入口。
 */
@Composable
fun ZoneListScreen(
    repo: ZoneRepository,
    onZoneClick: (Zone) -> Unit,
    followedRepo: FollowedZonesRepository? = null,
    onLeagueClick: (() -> Unit)? = null
) {
    var categories by remember { mutableStateOf<List<ZoneCategory>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<Int?>(null) }
    var categoryMenuOpen by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    // 刷新并回顶部（↻ 按钮与双击顶栏空白区共用）
    val refreshAndTop: () -> Unit = {
        reloadKey++
        scope.launch { runCatching { gridState.animateScrollToItem(0) } }
    }
    val latestRefreshAndTop by rememberUpdatedState(refreshAndTop)

    val followed: List<FollowedZoneEntity> = if (followedRepo != null) {
        val state by followedRepo.getAll().collectAsState(initial = emptyList())
        state
    } else {
        emptyList()
    }

    LaunchedEffect(reloadKey) {
        loading = true
        error = null
        try {
            categories = withContext(Dispatchers.IO) { repo.getZoneList() }
        } catch (e: Exception) {
            if (categories.isEmpty()) error = e.message ?: "加载失败"
        }
        loading = false
    }

    val followedMatches = if (query.isBlank()) followed
        else followed.filter { it.topicName.contains(query.trim()) }
    val visibleCategories = categories.filter { category ->
        (selectedCategoryId == null || category.categoryId == selectedCategoryId) &&
            (query.isBlank() || category.zones.any { it.topicName.contains(query.trim()) })
    }
    val selectedCategoryName = categories.firstOrNull { it.categoryId == selectedCategoryId }?.name
        ?: "全部"

    Column(Modifier.fillMaxSize()) {
        // 顶行统一 44 高：搜索专区（限宽 260）+ 联赛榜单 + 分类 + 刷新
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    Modifier.widthIn(max = 260.dp).weight(1f, fill = false)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("⌕", fontSize = 14.sp, color = TextSecondary)
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text("搜索专区", fontSize = 13.sp, color = TextSecondary)
                        }
                        androidx.compose.foundation.text.BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            cursorBrush = SolidColor(HupuRed),
                            textStyle = androidx.compose.ui.text.TextStyle(
                                fontSize = 13.sp, color = TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (query.isNotEmpty()) {
                        Text(
                            "✕", fontSize = 12.sp, color = TextSecondary,
                            modifier = Modifier.clickable { query = "" }.padding(2.dp)
                        )
                    }
                }
                // 顶栏空白区双击刷新回顶部（发现页无频道标签，分类钮单击要开菜单，
                // 故双击入口放在顶栏空白处，与首页双击当前标签行为一致）
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = { latestRefreshAndTop() }
                            )
                        }
                )
                if (onLeagueClick != null) {
                    TextButton(onClick = onLeagueClick) {
                        Text("☰ 联赛榜单", fontSize = 13.sp, color = TextPrimary)
                    }
                }
                Box {
                    TextButton(onClick = { categoryMenuOpen = true }) {
                        Text("分类：$selectedCategoryName ▾", fontSize = 13.sp, color = TextPrimary)
                    }
                    DropdownMenu(
                        expanded = categoryMenuOpen,
                        onDismissRequest = { categoryMenuOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("全部") },
                            onClick = { selectedCategoryId = null; categoryMenuOpen = false }
                        )
                        categories.forEach { category ->
                            DropdownMenuItem(
                                text = { Text(category.name) },
                                onClick = {
                                    selectedCategoryId = category.categoryId
                                    categoryMenuOpen = false
                                }
                            )
                        }
                    }
                }
                TextButton(onClick = { refreshAndTop() }) {
                    Text("↻", fontSize = 16.sp, color = TextPrimary)
                }
            }
            HorizontalDivider(thickness = 0.5.dp)
        }

        PullRefreshContainer(
            refreshing = loading && categories.isNotEmpty(),
            atTop = {
                gridState.firstVisibleItemIndex == 0 &&
                    gridState.firstVisibleItemScrollOffset == 0
            },
            onRefresh = { if (!loading) reloadKey++ },
            modifier = Modifier.weight(1f)
        ) {
        when {
            loading && categories.isEmpty() -> LoadingStateOfficial()
            error != null && categories.isEmpty() ->
                ErrorStateOfficial(error ?: "加载失败") { reloadKey++ }
            visibleCategories.isEmpty() && followedMatches.isEmpty() &&
                (selectedCategoryId != null || query.isNotBlank() || categories.isEmpty()) -> {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        when {
                            query.isNotBlank() -> "没有找到「${query.trim()}」相关专区"
                            selectedCategoryId != null -> "这个分类暂时没有专区"
                            else -> "暂无专区"
                        },
                        fontSize = 13.sp, color = TextSecondary
                    )
                    if (query.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = { query = "" }) { Text("清除搜索", color = HupuRed) }
                    }
                }
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 190.dp),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedCategoryId == null &&
                        (query.isBlank() || followedMatches.isNotEmpty())
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column {
                                SectionHeaderOfficial(
                                    title = "我的关注",
                                    subtitle = if (followedMatches.isEmpty()) ""
                                        else "${followedMatches.size} 个专区"
                                )
                                Spacer(Modifier.height(12.dp))
                                if (followedMatches.isEmpty()) {
                                    Row(
                                        Modifier.fillMaxWidth().officialCard()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("★", fontSize = 14.sp, color = Color(0xFFFF9500))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            "暂无关注专区，进入任意专区点「关注」后会显示在这里",
                                            fontSize = 12.sp, color = TextSecondary
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                }
                            }
                        }
                        items(followedMatches, key = { "followed-${it.topicId}" }) { zone ->
                            ZoneCardOfficial(
                                name = zone.topicName, logo = zone.topicLogo,
                                subtitle = "已关注", subtitleColor = HupuRed
                            ) {
                                onZoneClick(Zone(zone.topicId, zone.topicName, zone.topicLogo, ""))
                            }
                        }
                    }
                    visibleCategories.forEach { category ->
                        val zones = if (query.isBlank()) category.zones
                            else category.zones.filter { it.topicName.contains(query.trim()) }
                        item(span = { GridItemSpan(maxLineSpan) }, key = "cat-${category.categoryId}") {
                            Column {
                                Spacer(Modifier.height(12.dp))
                                SectionHeaderOfficial(
                                    title = category.name,
                                    subtitle = "${zones.size} 个专区"
                                )
                                Spacer(Modifier.height(2.dp))
                            }
                        }
                        items(zones, key = { "zone-${category.categoryId}-${it.topicId}" }) { zone ->
                            ZoneCardOfficial(
                                name = zone.topicName, logo = zone.topicLogo,
                                subtitle = zone.count, subtitleColor = TextSecondary
                            ) { onZoneClick(zone) }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ZoneCardOfficial(
    name: String,
    logo: String,
    subtitle: String,
    subtitleColor: Color,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().height(62.dp).officialCard()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RemoteImageOfficial(url = logo, size = 38.dp, cornerRadius = 9.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    subtitle, fontSize = 11.sp, color = subtitleColor,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
