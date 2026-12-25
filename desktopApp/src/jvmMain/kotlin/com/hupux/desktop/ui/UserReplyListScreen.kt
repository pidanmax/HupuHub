package com.hupux.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hupux.data.model.UserReply
import com.hupux.data.scraper.HupuDesktopScraper
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 我的回帖 / 网友回复（对应 Mac UserReplyListView）。 */
@Composable
fun UserReplyListScreen(
    uid: String,
    scraper: HupuDesktopScraper,
    onPostClick: (String) -> Unit,
    showHeader: Boolean = true,
    onBack: () -> Unit = {}
) {
    var items by remember(uid) { mutableStateOf<List<UserReply>>(emptyList()) }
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
                scraper.fetchReplyList(uid, if (reset) 0L else maxTime)
            }
            val seen = (if (reset) emptyList() else items).map { it.pid }.toMutableSet()
            val fresh = page.replies.filter { seen.add(it.pid) }
            items = if (reset) fresh else items + fresh
            maxTime = page.maxTime
            hasMore = page.hasMore
        } catch (e: Exception) {
            if (items.isEmpty()) error = e.message ?: "加载失败"
        } finally {
            loading = false
            loadingMore = false
        }
    }

    LaunchedEffect(uid, reloadKey) {
        if (items.isEmpty() || reloadKey > 0) load(reset = true)
    }

    Column(Modifier.fillMaxSize()) {
        if (showHeader) TopBar44(title = "我的回帖", onBack = onBack)
        when {
            loading && items.isEmpty() -> LoadingStateOfficial()
            error != null && items.isEmpty() ->
                ErrorStateOfficial(error ?: "加载失败") { reloadKey++ }
            items.isEmpty() -> EmptyStateOfficial("暂无回帖")
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(items, key = { _, item -> item.pid }) { index, item ->
                    Column(
                        Modifier.fillMaxWidth().officialCard(alternate = index % 2 == 1)
                            .clickable {
                                recordBrowseHistory(
                                    item.tid.toString(),
                                    item.threadTitle.ifEmpty { stripHtmlOfficial(item.content) }
                                )
                                onPostClick(item.tid.toString())
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        if (item.threadTitle.isNotEmpty()) {
                            Text(
                                item.threadTitle, fontSize = 11.sp, color = TextSecondary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(5.dp))
                        }
                        val quote = item.quoteContent
                        if (!quote.isNullOrEmpty()) {
                            Text(
                                stripHtmlOfficial(quote), fontSize = 12.sp,
                                color = TextSecondary, maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                    )
                                    .padding(8.dp)
                            )
                            Spacer(Modifier.height(5.dp))
                        }
                        Text(
                            stripHtmlOfficial(item.content), fontSize = 14.sp,
                            color = TextPrimary, maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.lightCount > 0) {
                            Spacer(Modifier.height(5.dp))
                            Text(
                                "👍 ${item.lightCount}", fontSize = 11.sp, color = TextSecondary
                            )
                        }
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
