package com.hupux.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.hupux.data.model.Post
import com.hupux.desktop.data.DesktopSession
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import org.jsoup.Jsoup
import java.util.prefs.Preferences

/**
 * 本组页面（发现/搜索/我的/设置/个人中心）共用的官方风格组件与本地存储，
 * 对应 Mac 版 DesignSystem.swift + Session.swift 的 PostHistory。
 * 放在 HistoryScreen.kt 是因为本任务只允许新建这一个文件。
 */

// ── 本地偏好（设置页写入；主题/字号/显示模式需 App 层读取后全局生效）──
object DesktopUiPrefs {
    private val prefs: Preferences = Preferences.userRoot().node("hupux")

    fun getString(key: String, default: String): String =
        runCatching { prefs.get(key, default) }.getOrDefault(default)

    fun putString(key: String, value: String) {
        runCatching { prefs.put(key, value); prefs.flush() }
    }

    fun getBoolean(key: String, default: Boolean): Boolean =
        runCatching { prefs.getBoolean(key, default) }.getOrDefault(default)

    fun putBoolean(key: String, value: Boolean) {
        runCatching { prefs.putBoolean(key, value); prefs.flush() }
    }

    // 与 Mac 版 @AppStorage 同名键，方便对照
    val appearance: String get() = getString("appearance", "跟随系统")
    val amoled: Boolean get() = getBoolean("amoled_theme", false)
    val fontSize: String get() = getString("font_size", "标准")
    val displayMode: String get() = getString("display_mode", "自动")
}

// ── 浏览历史（本地记录，最多 300 条，对应 Mac PostHistory）──
data class BrowseHistoryEntry(
    val tid: String,
    val title: String,
    val topic: String = "",
    val author: String = "",
    val viewedAt: Long = System.currentTimeMillis()
)

object BrowseHistoryStore {
    const val LIMIT = 300

    fun load(): List<BrowseHistoryEntry> = DesktopSession.history.map { e ->
        BrowseHistoryEntry(e.tid, e.title, e.topic, e.author, e.viewedAtMillis)
    }

    fun record(tid: String, title: String, topic: String = "", author: String = "") =
        DesktopSession.recordHistory(tid, title, topic, author)

    fun remove(tid: String) = DesktopSession.removeHistory(tid)

    fun clear() = DesktopSession.clearHistory()
}

/** 打开帖子时调用：去重、置顶、持久化。 */
fun recordBrowseHistory(tid: String, title: String, topic: String = "", author: String = "") =
    BrowseHistoryStore.record(tid, title, topic, author)

// ── 搜索历史（本地持久化，最多 12 条，对应 Mac SearchStore）──
object SearchHistoryStore {
    private const val KEY = "search.history"
    private const val LIMIT = 12

    fun load(): List<String> =
        DesktopUiPrefs.getString(KEY, "").split("\n").map { it.trim() }
            .filter { it.isNotEmpty() }

    fun add(term: String): List<String> {
        val clean = term.trim().replace("\n", " ")
        if (clean.isEmpty()) return load()
        val next = (listOf(clean) + load().filter { it != clean }).take(LIMIT)
        DesktopUiPrefs.putString(KEY, next.joinToString("\n"))
        return next
    }

    fun clear() = DesktopUiPrefs.putString(KEY, "")
}

// ── 统一顶栏：固定 44 高，返回钮恒在最左（对应 Mac TopBar/DetailTopBar）──
@Composable
fun TopBar44(
    title: String = "",
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                Row(
                    Modifier.clip(RoundedCornerShape(6.dp)).clickable { onBack() }
                        .height(28.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("‹", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = HupuRed)
                    Spacer(Modifier.width(2.dp))
                    Text("返回", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = HupuRed)
                }
                Spacer(Modifier.width(2.dp))
            }
            if (title.isNotEmpty()) {
                Text(
                    title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.weight(1f))
            trailing()
        }
        HorizontalDivider(thickness = 0.5.dp)
    }
}

/** 板块根页顶栏（发现/搜索/我的/设置）：标题行同为 44 高。 */
@Composable
fun SectionTopBar44(title: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(Modifier.weight(1f))
            trailing()
        }
        HorizontalDivider(thickness = 0.5.dp)
    }
}

/** 区块标题：左侧红竖条 + 粗体标题（官方 App 风格）。 */
@Composable
fun SectionHeaderOfficial(title: String, subtitle: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(16.dp).clip(RoundedCornerShape(2.dp)).background(HupuRed))
        Spacer(Modifier.width(8.dp))
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        if (subtitle.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(subtitle, fontSize = 11.sp, color = TextSecondary)
        }
    }
}

/** 统一卡片外观：浅底 + 细描边 + 圆角（对应 Mac cardStyle/feedCardStyle）。 */
@Composable
fun Modifier.officialCard(cornerRadius: Dp = 12.dp, alternate: Boolean = false): Modifier {
    val bg = MaterialTheme.colorScheme.onSurface.copy(alpha = if (alternate) 0.10f else 0.045f)
    val stroke = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    return this.clip(RoundedCornerShape(cornerRadius))
        .background(bg)
        .border(1.dp, stroke, RoundedCornerShape(cornerRadius))
}

@Composable
fun StatusBadgeOfficial(text: String, color: Color) {
    Text(
        text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color,
        maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/** 胶囊标签（搜索范围/排序、个人中心帖子/回复等）。 */
@Composable
fun PillChip(label: String, selected: Boolean, small: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(
                if (selected) HupuRed
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
            )
            .border(
                1.dp,
                if (selected) Color.Transparent
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                RoundedCornerShape(50)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = if (small) 12.dp else 16.dp, vertical = if (small) 5.dp else 7.dp)
    ) {
        Text(
            label, fontSize = if (small) 12.sp else 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else TextPrimary, maxLines = 1
        )
    }
}

@Composable
fun RemoteImageOfficial(url: String, size: Dp, cornerRadius: Dp = 9.dp, circle: Boolean = false) {
    val shape = if (circle) CircleShape else RoundedCornerShape(cornerRadius)
    Box(
        Modifier.size(size).clip(shape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
    ) {
        if (url.isNotEmpty()) {
            AsyncImage(
                model = url, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun LoadingStateOfficial() {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(color = HupuRed)
        Spacer(Modifier.height(10.dp))
        Text("加载中…", fontSize = 12.sp, color = TextSecondary)
    }
}

@Composable
fun ErrorStateOfficial(message: String, onRetry: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("⚠", fontSize = 26.sp, color = TextSecondary)
        Spacer(Modifier.height(10.dp))
        Text(message, fontSize = 13.sp, color = TextSecondary)
        if (onRetry != null) {
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = HupuRed)
            ) { Text("重试") }
        }
    }
}

@Composable
fun EmptyStateOfficial(title: String, hint: String = "") {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(HupuRed.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center
        ) { Text("虎", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = HupuRed.copy(alpha = 0.6f)) }
        Spacer(Modifier.height(12.dp))
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
        if (hint.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(hint, fontSize = 12.sp, color = TextSecondary)
        }
    }
}

/**
 * 滑到底加载更多哨兵：作为 Lazy 列表最后一项，进入组合（接近视口）即触发；
 * key 变化（新 cursor/页码）才会再次自动触发，失败时可点按重试，避免死循环。
 */
@Composable
fun LoadMoreFooter(loadingMore: Boolean, hasMore: Boolean, key: Any?, onLoadMore: () -> Unit) {
    if (!hasMore) return
    LaunchedEffect(key) {
        if (!loadingMore) onLoadMore()
    }
    Box(
        Modifier.fillMaxWidth().clickable(enabled = !loadingMore) { onLoadMore() }
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        if (loadingMore) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), color = HupuRed, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("加载中…", fontSize = 12.sp, color = TextSecondary)
            }
        } else {
            Text("加载更多", fontSize = 12.sp, color = TextSecondary)
        }
    }
}

/** 帖子行卡片（对应 Mac PostRowView）。 */
@Composable
fun PostCardOfficial(post: Post, alternate: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().officialCard(alternate = alternate)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                post.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                lineHeight = 20.sp
            )
            Spacer(Modifier.height(7.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (post.label.isNotEmpty()) {
                    Text(post.label, fontSize = 12.sp, color = HupuRed, maxLines = 1)
                }
                if (post.username.isNotEmpty()) {
                    Text(post.username, fontSize = 12.sp, color = TextSecondary, maxLines = 1)
                }
                if (post.time.isNotEmpty()) {
                    Text(post.time, fontSize = 12.sp, color = TextSecondary, maxLines = 1)
                }
                Text("回复 ${post.replies}", fontSize = 12.sp, color = TextSecondary, maxLines = 1)
                if (post.lights > 0) {
                    Text("亮了 ${post.lights}", fontSize = 12.sp, color = TextSecondary, maxLines = 1)
                }
            }
        }
        val firstImage = post.images.firstOrNull()
        if (!firstImage.isNullOrEmpty()) {
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.width(112.dp).height(74.dp).clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            ) {
                AsyncImage(
                    model = firstImage, contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

fun stripHtmlOfficial(html: String): String =
    runCatching { Jsoup.parse(html).text() }.getOrDefault(html)

fun relativeTimeOfficial(viewedAt: Long): String {
    val diff = System.currentTimeMillis() - viewedAt
    return when {
        diff < 60_000L -> "刚刚"
        diff < 3_600_000L -> "${diff / 60_000L} 分钟前"
        diff < 86_400_000L -> "${diff / 3_600_000L} 小时前"
        diff < 7L * 86_400_000L -> "${diff / 86_400_000L} 天前"
        else -> java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(viewedAt))
    }
}

fun formatEpochSecondsOfficial(ts: Long): String {
    if (ts <= 0L) return ""
    return runCatching {
        java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(ts * 1000L))
    }.getOrDefault("")
}

/** 浏览历史页（对应 Mac PostHistoryView）：本地记录，可删单条/清空。 */
@Composable
fun HistoryScreen(
    onPostClick: (String) -> Unit,
    onBack: () -> Unit = {}
) {
    val entries = DesktopSession.history.map { e ->
        BrowseHistoryEntry(e.tid, e.title, e.topic, e.author, e.viewedAtMillis)
    }
    var showClearConfirm by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBar44(title = "浏览历史", onBack = onBack) {
            if (entries.isNotEmpty()) {
                TextButton(onClick = { showClearConfirm = true }) {
                    Text("清空", color = HupuRed, fontSize = 13.sp)
                }
            }
        }
        if (entries.isEmpty()) {
            EmptyStateOfficial(
                title = "暂无浏览历史",
                hint = "看过的帖子会保存在本机，最多保留最近 ${BrowseHistoryStore.LIMIT} 条。"
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(entries, key = { it.tid }) { entry ->
                    Row(
                        Modifier.fillMaxWidth().officialCard()
                            .clickable {
                                recordBrowseHistory(entry.tid, entry.title, entry.topic, entry.author)
                                onPostClick(entry.tid)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                entry.title, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                color = TextPrimary, maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (entry.topic.isNotEmpty()) {
                                    Text(entry.topic, fontSize = 11.sp, color = TextSecondary, maxLines = 1)
                                }
                                if (entry.author.isNotEmpty()) {
                                    Text(entry.author, fontSize = 11.sp, color = TextSecondary, maxLines = 1)
                                }
                                Text(
                                    relativeTimeOfficial(entry.viewedAt),
                                    fontSize = 11.sp, color = TextSecondary, maxLines = 1
                                )
                            }
                        }
                        TextButton(onClick = {
                            BrowseHistoryStore.remove(entry.tid)
                        }) { Text("删除", fontSize = 12.sp, color = TextSecondary) }
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空全部浏览历史？") },
            confirmButton = {
                TextButton(onClick = {
                    BrowseHistoryStore.clear()
                    showClearConfirm = false
                }) { Text("清空", color = HupuRed) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            }
        )
    }
}
