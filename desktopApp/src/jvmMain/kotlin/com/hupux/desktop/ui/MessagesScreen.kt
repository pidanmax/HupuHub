package com.hupux.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hupux.data.model.MessageItem
import com.hupux.data.repository.MessageRepository
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 消息中心（对应 Mac MessageView）：顶行 44 高最左小返回钮，
 * 回复 / @我 / 点亮三标签，滑到底分页；点头像进网友个人中心
 * （onUserClick 可选参数，App 层接线）。
 */
@Composable
fun MessagesScreen(
    repo: MessageRepository,
    onPostClick: (String) -> Unit,
    onBack: () -> Unit = {},
    onUserClick: (String) -> Unit = {}
) {
    val tabs = listOf(2 to "回复", 1 to "@我", 3 to "点亮")
    var selected by remember { mutableStateOf(2) }
    var items by remember { mutableStateOf<List<MessageItem>>(emptyList()) }
    var pageStr by remember { mutableStateOf<String?>(null) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var generation by remember { mutableStateOf(0) }
    var reloadKey by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    fun messageKey(item: MessageItem): String =
        "${item.msgType}/${item.tid}/${item.pid}/${item.updateTime}"

    suspend fun reload() {
        generation++
        val gen = generation
        val tab = selected
        loading = true
        error = null
        items = emptyList()
        hasMore = false
        pageStr = null
        try {
            val page = withContext(Dispatchers.IO) { repo.fetchMessages(tab, null) }
            if (gen != generation) return
            val seen = mutableSetOf<String>()
            items = page.items.filter { seen.add(messageKey(it)) }
            hasMore = page.hasNextPage
            pageStr = page.nextPageStr
        } catch (e: Exception) {
            if (gen == generation && items.isEmpty()) error = e.message ?: "加载失败"
        } finally {
            if (gen == generation) loading = false
        }
    }

    fun loadMore() {
        val current = pageStr ?: return
        if (loading || loadingMore || !hasMore) return
        val gen = generation
        val tab = selected
        loadingMore = true
        scope.launch {
            try {
                val page = withContext(Dispatchers.IO) { repo.fetchMessages(tab, current) }
                if (gen != generation) return@launch
                val seen = items.map { messageKey(it) }.toMutableSet()
                items = items + page.items.filter { seen.add(messageKey(it)) }
                hasMore = page.hasNextPage
                pageStr = page.nextPageStr
            } catch (_: Exception) {
                // 保留 pageStr，哨兵处可点按重试
            } finally {
                loadingMore = false
            }
        }
    }

    LaunchedEffect(selected, reloadKey) { reload() }

    Column(Modifier.fillMaxSize()) {
        TopBar44(title = "消息中心", onBack = onBack)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(
                Modifier.widthIn(max = 320.dp).fillMaxWidth()
                    .padding(vertical = 10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                tabs.forEach { (key, label) ->
                    val isSelected = selected == key
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(50))
                            .background(if (isSelected) HupuRed else Color.Transparent)
                            .clickable { if (selected != key) selected = key }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label, fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) Color.White else TextPrimary
                        )
                    }
                }
            }
        }

        when {
            loading && items.isEmpty() -> LoadingStateOfficial()
            error != null && items.isEmpty() ->
                ErrorStateOfficial(error ?: "加载失败") { reloadKey++ }
            items.isEmpty() -> EmptyStateOfficial("暂无消息")
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(
                    items,
                    key = { index, item -> "${messageKey(item)}-$index" }
                ) { _, item ->
                    MessageRowOfficial(
                        item = item,
                        onPostClick = {
                            if (item.tid > 0) {
                                recordBrowseHistory(
                                    item.tid.toString(),
                                    item.threadTitle.ifEmpty {
                                        stripHtmlOfficial(item.postContent)
                                    },
                                    author = item.username
                                )
                                onPostClick(item.tid.toString())
                            }
                        },
                        onUserClick = {
                            if (item.puid > 0) onUserClick(item.puid.toString())
                        }
                    )
                }
                if (hasMore) {
                    item(key = "load-more-$pageStr") {
                        LoadMoreFooter(loadingMore, hasMore, key = pageStr) { loadMore() }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageRowOfficial(
    item: MessageItem,
    onPostClick: () -> Unit,
    onUserClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().officialCard()
            .clickable(enabled = item.tid > 0, onClick = onPostClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(Modifier.clickable(enabled = item.puid > 0, onClick = onUserClick)) {
            RemoteImageOfficial(item.headerUrl, 36.dp, circle = true)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.username, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(
                        enabled = item.puid > 0, onClick = onUserClick
                    )
                )
                if (item.publishTime.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(item.publishTime, fontSize = 11.sp, color = TextSecondary)
                }
                Spacer(Modifier.weight(1f))
                if (item.lightNum > 0) {
                    Text("👍 ${item.lightNum}", fontSize = 11.sp, color = TextSecondary)
                }
            }
            val quote = item.quoteContent
            if (!quote.isNullOrEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    stripHtmlOfficial(quote), fontSize = 12.sp, color = TextSecondary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            if (item.postContent.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    stripHtmlOfficial(item.postContent), fontSize = 14.sp,
                    color = TextPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis
                )
            }
            if (item.threadTitle.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    item.threadTitle, fontSize = 11.sp, color = TextSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
