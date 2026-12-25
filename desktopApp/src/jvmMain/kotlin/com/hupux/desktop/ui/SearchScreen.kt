package com.hupux.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hupux.data.model.PostSearchHit
import com.hupux.data.model.SearchSort
import com.hupux.data.model.UserProfile
import com.hupux.data.model.Zone
import com.hupux.data.scraper.HupuDesktopScraper
import com.hupux.data.scraper.HupuScraper
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class SearchScope(val label: String) { POSTS("帖子"), ZONES("专区"), USERS("用户") }

private enum class SearchSortOption(val label: String, val sort: SearchSort) {
    GENERAL("综合", SearchSort.GENERAL),
    LATEST("最新", SearchSort.LATEST),
    HOT("最热", SearchSort.HOT)
}

/**
 * 搜索（对应 Mac SearchView）：搜索历史（本地持久化）、热门搜索，
 * 帖子（综合/最新/最热）/ 专区 / 用户三种范围，滑到底分页加载。
 * onZoneClick/onUserClick/desktopScraper 为可选参数，App 层接线后
 * 专区/用户结果可点进对应页面；desktopScraper 用于按 ID 精确补用户。
 */
@Composable
fun SearchScreen(
    scraper: HupuScraper,
    onPostClick: (String) -> Unit,
    onZoneClick: (Zone) -> Unit = {},
    onUserClick: (String) -> Unit = {},
    desktopScraper: HupuDesktopScraper? = null
) {
    var query by remember { mutableStateOf("") }
    var searchedQuery by remember { mutableStateOf("") }
    var scopeTab by remember { mutableStateOf(SearchScope.POSTS) }
    var sort by remember { mutableStateOf(SearchSortOption.GENERAL) }
    var hotSearches by remember { mutableStateOf<List<String>>(emptyList()) }
    var history by remember { mutableStateOf(SearchHistoryStore.load()) }
    var postHits by remember { mutableStateOf<List<PostSearchHit>>(emptyList()) }
    var zones by remember { mutableStateOf<List<Zone>>(emptyList()) }
    var users by remember { mutableStateOf<List<UserProfile>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var page by remember { mutableStateOf(1) }
    var generation by remember { mutableStateOf(0) }
    val coroutineScope = rememberCoroutineScope()

    suspend fun loadPage(gen: Int, requestPage: Int) {
        val requestScope = scopeTab
        val requestSort = sort
        val requestQuery = searchedQuery
        if (requestPage == 1) loading = true else loadingMore = true
        error = null
        try {
            when (requestScope) {
                SearchScope.POSTS -> {
                    val result = withContext(Dispatchers.IO) {
                        scraper.searchPosts(requestQuery, requestPage, requestSort.sort)
                    }
                    if (gen != generation) return
                    val seen = postHits.map { it.post.tid }.toMutableSet()
                    postHits = postHits + result.hits.filter { seen.add(it.post.tid) }
                    hasMore = result.hasMore
                }
                SearchScope.ZONES -> {
                    val categories = withContext(Dispatchers.IO) { scraper.fetchZoneList() }
                    if (gen != generation) return
                    val seen = mutableSetOf<Int>()
                    zones = categories.flatMap { it.zones }
                        .filter { it.topicName.contains(requestQuery, ignoreCase = true) }
                        .filter { seen.add(it.topicId) }
                    hasMore = false
                }
                SearchScope.USERS -> {
                    val result = withContext(Dispatchers.IO) {
                        scraper.searchUsers(requestQuery, requestPage)
                    }
                    if (gen != generation) return
                    var matches = result.users
                    if (requestPage == 1 && desktopScraper != null) {
                        val exact = runCatching {
                            withContext(Dispatchers.IO) {
                                desktopScraper.fetchUserProfile(requestQuery)
                            }
                        }.getOrNull()
                        if (exact != null && exact.nickname.isNotEmpty() &&
                            matches.none { it.uid == exact.uid }
                        ) {
                            matches = listOf(exact) + matches
                        }
                    }
                    if (gen != generation) return
                    val seen = users.map { it.uid }.toMutableSet()
                    users = users + matches.filter { seen.add(it.uid) }
                    hasMore = result.hasMore
                }
            }
            if (gen == generation) page = requestPage + 1
        } catch (e: Exception) {
            if (gen != generation) return
            if (postHits.isEmpty() && zones.isEmpty() && users.isEmpty()) {
                error = e.message ?: "搜索失败"
            }
            hasMore = false
        } finally {
            if (gen == generation) {
                loading = false
                loadingMore = false
            }
        }
    }

    fun doSearch(term: String) {
        val trimmed = term.trim()
        if (trimmed.isEmpty()) return
        generation++
        val gen = generation
        query = trimmed
        searchedQuery = trimmed
        history = SearchHistoryStore.add(trimmed)
        page = 1
        postHits = emptyList()
        zones = emptyList()
        users = emptyList()
        hasMore = false
        coroutineScope.launch { loadPage(gen, 1) }
    }

    fun clearSearch() {
        generation++
        query = ""
        searchedQuery = ""
        postHits = emptyList()
        zones = emptyList()
        users = emptyList()
        hasMore = false
        error = null
        loading = false
        loadingMore = false
        page = 1
    }

    fun loadMore() {
        if (!hasMore || loading || loadingMore) return
        val gen = generation
        val requestPage = page
        coroutineScope.launch { loadPage(gen, requestPage) }
    }

    LaunchedEffect(Unit) {
        if (hotSearches.isEmpty()) {
            hotSearches = runCatching {
                withContext(Dispatchers.IO) { scraper.fetchHotSearches() }
            }.getOrDefault(emptyList())
        }
    }

    val currentIsEmpty = when (scopeTab) {
        SearchScope.POSTS -> postHits.isEmpty()
        SearchScope.ZONES -> zones.isEmpty()
        SearchScope.USERS -> users.isEmpty()
    }

    Column(Modifier.fillMaxSize()) {
        // 搜索框行：顶行统一 44 高，内容限宽 860 居中（Mac 同）
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(
                Modifier.widthIn(max = 860.dp).fillMaxWidth().height(44.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                            RoundedCornerShape(50)
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("⌕", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text("搜索帖子、专区、用户", fontSize = 14.sp, color = TextSecondary)
                        }
                        androidx.compose.foundation.text.BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            cursorBrush = SolidColor(HupuRed),
                            textStyle = TextStyle(fontSize = 14.sp, color = TextPrimary),
                            modifier = Modifier.fillMaxWidth().onKeyEvent { e ->
                                if (e.type == KeyEventType.KeyUp && e.key == Key.Enter) {
                                    doSearch(query); true
                                } else false
                            }
                        )
                    }
                    if (query.isNotEmpty()) {
                        Text(
                            "✕", fontSize = 13.sp, color = TextSecondary,
                            modifier = Modifier.clickable { clearSearch() }.padding(2.dp)
                        )
                    }
                }
                Button(
                    onClick = { doSearch(query) },
                    enabled = query.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = HupuRed),
                    shape = RoundedCornerShape(50)
                ) { Text("搜索") }
            }
        }
        // 范围/排序标签行
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SearchScope.values().forEach { item ->
                PillChip(item.label, selected = scopeTab == item) {
                    if (scopeTab != item) {
                        scopeTab = item
                        if (searchedQuery.isNotEmpty()) doSearch(searchedQuery)
                    }
                }
            }
            if (scopeTab == SearchScope.POSTS) {
                Box(
                    Modifier.width(1.dp).height(18.dp)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f))
                )
                SearchSortOption.values().forEach { item ->
                    PillChip(item.label, selected = sort == item, small = true) {
                        if (sort != item) {
                            sort = item
                            if (searchedQuery.isNotEmpty()) doSearch(searchedQuery)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        HorizontalDivider(thickness = 0.5.dp)

        when {
            searchedQuery.isEmpty() -> {
                if (history.isEmpty() && hotSearches.isEmpty()) {
                    EmptyStateOfficial("搜索虎扑", "帖子、专区、用户，输入关键词开始搜索")
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 220.dp),
                            modifier = Modifier.widthIn(max = 860.dp).fillMaxSize(),
                            contentPadding = PaddingValues(20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (history.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        SectionHeaderOfficial("搜索历史")
                                        Spacer(Modifier.weight(1f))
                                        TextButton(onClick = {
                                            SearchHistoryStore.clear()
                                            history = emptyList()
                                        }) { Text("清空", fontSize = 12.sp, color = TextSecondary) }
                                    }
                                }
                                gridItems(history, key = { "history-$it" }) { term ->
                                    Row(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                                            .background(
                                                MaterialTheme.colorScheme.onSurface
                                                    .copy(alpha = 0.07f)
                                            )
                                            .border(
                                                1.dp,
                                                MaterialTheme.colorScheme.onSurface
                                                    .copy(alpha = 0.14f),
                                                RoundedCornerShape(50)
                                            )
                                            .clickable { doSearch(term) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("◷", fontSize = 11.sp, color = TextSecondary)
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            term, fontSize = 13.sp, color = TextPrimary,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (hotSearches.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Column {
                                        Spacer(Modifier.height(16.dp))
                                        SectionHeaderOfficial("热门搜索", "大家都在搜")
                                    }
                                }
                                gridItems(
                                    hotSearches.withIndex().toList(),
                                    key = { "hot-${it.index}" }
                                ) { indexed ->
                                    val index = indexed.index
                                    val term = indexed.value
                                    Row(
                                        Modifier.fillMaxWidth().officialCard(cornerRadius = 10.dp)
                                            .clickable { doSearch(term) }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "${index + 1}", fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (index < 3) HupuRed else TextSecondary,
                                            modifier = Modifier.width(22.dp)
                                        )
                                        Text(
                                            term, fontSize = 13.sp,
                                            fontWeight = if (index < 3) FontWeight.SemiBold
                                                else FontWeight.Normal,
                                            color = TextPrimary, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (index < 3) {
                                            Text("🔥", fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            loading && postHits.isEmpty() && zones.isEmpty() && users.isEmpty() ->
                LoadingStateOfficial()
            error != null -> ErrorStateOfficial(error ?: "搜索失败") { doSearch(searchedQuery) }
            currentIsEmpty -> EmptyStateOfficial(
                "未找到「$searchedQuery」相关${scopeTab.label}",
                "换个关键词，或切换上方分类试试"
            )
            else -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        Modifier.widthIn(max = 860.dp).fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (scopeTab) {
                            SearchScope.POSTS -> {
                                itemsIndexed(postHits, key = { _, hit -> hit.post.tid }) { index, hit ->
                                    Column {
                                        PostCardOfficial(hit.post, alternate = index % 2 == 1) {
                                            recordBrowseHistory(
                                                hit.post.tid, hit.post.title,
                                                author = hit.post.username
                                            )
                                            onPostClick(hit.post.tid)
                                        }
                                        if (hit.excerpt.isNotEmpty()) {
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                stripHtmlOfficial(hit.excerpt),
                                                fontSize = 12.sp, color = TextSecondary,
                                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            SearchScope.ZONES -> {
                                itemsIndexed(zones, key = { _, zone -> zone.topicId }) { _, zone ->
                                    Row(
                                        Modifier.fillMaxWidth().officialCard()
                                            .clickable { onZoneClick(zone) }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RemoteImageOfficial(zone.topicLogo, 44.dp, 10.dp)
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                zone.topicName, fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = TextPrimary, maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (zone.count.isNotEmpty()) {
                                                Text(
                                                    "${zone.count} 人关注", fontSize = 11.sp,
                                                    color = TextSecondary
                                                )
                                            }
                                        }
                                        Text("›", fontSize = 16.sp, color = TextSecondary)
                                    }
                                }
                            }
                            SearchScope.USERS -> {
                                itemsIndexed(users, key = { _, user -> user.uid }) { _, user ->
                                    Row(
                                        Modifier.fillMaxWidth().officialCard()
                                            .clickable { onUserClick(user.uid) }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            Modifier.clip(RoundedCornerShape(50))
                                                .border(1.dp, HupuRed.copy(alpha = 0.35f),
                                                    RoundedCornerShape(50))
                                        ) {
                                            RemoteImageOfficial(user.avatar, 44.dp, circle = true)
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                user.nickname, fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = TextPrimary, maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "ID ${user.uid}", fontSize = 11.sp,
                                                color = TextSecondary
                                            )
                                        }
                                        if (user.levelDesc.isNotEmpty()) {
                                            StatusBadgeOfficial(user.levelDesc, Color(0xFFFF9500))
                                        }
                                    }
                                }
                            }
                        }
                        if (hasMore) {
                            item(key = "load-more-$page") {
                                LoadMoreFooter(loadingMore, hasMore, key = page) { loadMore() }
                            }
                        }
                    }
                }
            }
        }
    }
}
