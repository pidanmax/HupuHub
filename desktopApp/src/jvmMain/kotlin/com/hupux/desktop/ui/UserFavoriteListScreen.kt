package com.hupux.desktop.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hupux.data.model.UserThread
import com.hupux.data.repository.ProfileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 我的收藏（对应 Mac UserFavoriteListView）。 */
@Composable
fun UserFavoriteListScreen(
    profileRepo: ProfileRepository,
    onPostClick: (String) -> Unit,
    showHeader: Boolean = true,
    onBack: () -> Unit = {}
) {
    var items by remember { mutableStateOf<List<UserThread>>(emptyList()) }
    var maxTime by remember { mutableStateOf(0L) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    suspend fun load(reset: Boolean) {
        if (reset) loading = true else loadingMore = true
        error = null
        try {
            val page = withContext(Dispatchers.IO) {
                profileRepo.fetchFavoriteList(if (reset) 0L else maxTime)
            }
            val seen = (if (reset) emptyList() else items).map { it.tid }.toMutableSet()
            val fresh = page.threads.filter { seen.add(it.tid) }
            items = if (reset) fresh else items + fresh
            maxTime = page.nextMaxTime
            hasMore = page.hasMore
        } catch (e: Exception) {
            if (items.isEmpty()) error = e.message ?: "加载失败"
        } finally {
            loading = false
            loadingMore = false
        }
    }

    LaunchedEffect(reloadKey) {
        if (items.isEmpty() || reloadKey > 0) load(reset = true)
    }

    Column(Modifier.fillMaxSize()) {
        if (showHeader) TopBar44(title = "我的收藏", onBack = onBack)
        when {
            loading && items.isEmpty() -> LoadingStateOfficial()
            error != null && items.isEmpty() ->
                ErrorStateOfficial(error ?: "加载失败") { reloadKey++ }
            items.isEmpty() -> EmptyStateOfficial("暂无收藏")
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items, key = { it.tid }) { item ->
                    ThreadRowOfficial(item.title, item.topicName, item.replies, item.lights) {
                        recordBrowseHistory(item.tid.toString(), item.title, item.topicName)
                        onPostClick(item.tid.toString())
                    }
                }
                if (hasMore) {
                    item(key = "load-more-$maxTime") {
                        LoadMoreFooter(loadingMore, hasMore, key = maxTime) {
                            if (!loadingMore) scope.launch { load(reset = false) }
                        }
                    }
                }
            }
        }
    }
}
