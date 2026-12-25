package com.hupux.desktop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hupux.data.model.UserThread
import com.hupux.data.scraper.HupuDesktopScraper
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 发帖/推荐/收藏共用行卡片（对应 Mac ThreadRowView）。 */
@Composable
internal fun ThreadRowOfficial(
    title: String,
    topic: String,
    replies: Int,
    lights: Int,
    alternate: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().officialCard(alternate = alternate)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            title, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (topic.isNotEmpty()) {
                Text(topic, fontSize = 11.sp, color = TextSecondary, maxLines = 1)
            }
            Text("回复 $replies", fontSize = 11.sp, color = TextSecondary)
            if (lights > 0) {
                Text("亮了 $lights", fontSize = 11.sp, color = TextSecondary)
            }
        }
    }
}

/** 我的发帖 / 网友帖子（对应 Mac UserThreadListView）。 */
@Composable
fun UserThreadListScreen(
    uid: String,
    scraper: HupuDesktopScraper,
    onPostClick: (String) -> Unit,
    showHeader: Boolean = true,
    onBack: () -> Unit = {}
) {
    var items by remember(uid) { mutableStateOf<List<UserThread>>(emptyList()) }
    var maxTime by remember(uid) { mutableStateOf(0L) }
    var hasMore by remember(uid) { mutableStateOf(false) }
    var loading by remember(uid) { mutableStateOf(true) }
    var loadingMore by remember(uid) { mutableStateOf(false) }
    var error by remember(uid) { mutableStateOf<String?>(null) }
    var reloadKey by remember(uid) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    suspend fun load(reset: Boolean) {
        if (reset) loading = true else loadingMore = true
        error = null
        try {
            val page = withContext(Dispatchers.IO) {
                scraper.fetchThreadList(uid, if (reset) 0L else maxTime)
            }
            val seen = (if (reset) emptyList() else items).map { it.tid }.toMutableSet()
            val fresh = page.threads.filter { seen.add(it.tid) }
            items = if (reset) fresh else items + fresh
            maxTime = page.nextMaxTime
            hasMore = page.hasMore
        } catch (e: Exception) {
            if (items.isEmpty()) error = e.message ?: "加载失败"
            // 加载更多失败保留 hasMore/cursor，哨兵处可点按重试
        } finally {
            loading = false
            loadingMore = false
        }
    }

    LaunchedEffect(uid, reloadKey) {
        if (items.isEmpty() || reloadKey > 0) load(reset = true)
    }

    Column(Modifier.fillMaxSize()) {
        if (showHeader) TopBar44(title = "我的发帖", onBack = onBack)
        when {
            loading && items.isEmpty() -> LoadingStateOfficial()
            error != null && items.isEmpty() ->
                ErrorStateOfficial(error ?: "加载失败") { reloadKey++ }
            items.isEmpty() -> EmptyStateOfficial("暂无发帖")
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(items, key = { _, item -> item.tid }) { index, item ->
                    ThreadRowOfficial(
                        item.title, item.topicName, item.replies, item.lights,
                        alternate = index % 2 == 1
                    ) {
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
