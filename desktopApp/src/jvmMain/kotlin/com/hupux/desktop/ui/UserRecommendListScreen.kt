package com.hupux.desktop.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hupux.data.model.UserRecommendPost
import com.hupux.data.scraper.HupuDesktopScraper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 我的推荐（对应 Mac UserRecommendListView）。 */
@Composable
fun UserRecommendListScreen(
    uid: String,
    scraper: HupuDesktopScraper,
    onPostClick: (String) -> Unit,
    showHeader: Boolean = true,
    onBack: () -> Unit = {}
) {
    var items by remember(uid) { mutableStateOf<List<UserRecommendPost>>(emptyList()) }
    var page by remember(uid) { mutableStateOf(1) }
    var hasMore by remember(uid) { mutableStateOf(true) }
    var loading by remember(uid) { mutableStateOf(true) }
    var loadingMore by remember(uid) { mutableStateOf(false) }
    var error by remember(uid) { mutableStateOf<String?>(null) }
    var reloadKey by remember(uid) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    suspend fun loadMore(first: Boolean = false) {
        if (loadingMore || !hasMore) return
        if (first) loading = true else loadingMore = true
        error = null
        try {
            val list = withContext(Dispatchers.IO) { scraper.fetchRecommendList(uid, page) }
            val seen = items.map { it.tid }.toMutableSet()
            items = items + list.filter { seen.add(it.tid) }
            hasMore = list.isNotEmpty()
            page += 1
        } catch (e: Exception) {
            if (items.isEmpty()) error = e.message ?: "加载失败"
        } finally {
            loading = false
            loadingMore = false
        }
    }

    LaunchedEffect(uid, reloadKey) {
        if (items.isEmpty()) {
            page = 1
            hasMore = true
            loadMore(first = true)
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (showHeader) TopBar44(title = "我的推荐", onBack = onBack)
        when {
            loading && items.isEmpty() -> LoadingStateOfficial()
            error != null && items.isEmpty() ->
                ErrorStateOfficial(error ?: "加载失败") { reloadKey++ }
            items.isEmpty() -> EmptyStateOfficial("暂无推荐")
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items, key = { it.tid }) { item ->
                    ThreadRowOfficial(item.title, item.topicName, item.replies, item.lights) {
                        recordBrowseHistory(
                            item.tid.toString(), item.title, item.topicName, item.nickname
                        )
                        onPostClick(item.tid.toString())
                    }
                }
                if (hasMore) {
                    item(key = "load-more-$page") {
                        LoadMoreFooter(loadingMore, hasMore, key = page) {
                            scope.launch { loadMore() }
                        }
                    }
                }
            }
        }
    }
}
