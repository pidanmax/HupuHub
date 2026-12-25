package com.hupux.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.hupux.data.model.UserProfile
import com.hupux.data.model.Zone
import com.hupux.data.repository.ProfileRepository
import com.hupux.desktop.data.DesktopCookieStorage
import com.hupux.desktop.data.DesktopSession
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

/**
 * 我的（对应 Mac ProfileView）：顶行 44 高，个人中心头部卡、数据行、
 * 消息/发帖/回帖/推荐/收藏/浏览历史菜单、关注专区、退出登录。
 * onPostClick 为可选参数，浏览历史点帖子时用（App 层接线）。
 */
@Composable
fun ProfileScreen(
    repo: ProfileRepository,
    cookieStorage: DesktopCookieStorage,
    onSettingsClick: () -> Unit,
    onThreadsClick: (uid: String) -> Unit,
    onRepliesClick: (uid: String) -> Unit,
    onRecommendClick: (uid: String) -> Unit,
    onMessagesClick: () -> Unit,
    onFavoritesClick: () -> Unit,
    onZoneClick: (topicId: Int, name: String) -> Unit,
    onPostClick: (String) -> Unit = {}
) {
    var profile by remember { mutableStateOf<UserProfile?>(null) }
    var zones by remember { mutableStateOf<List<Zone>>(emptyList()) }
    var favoriteCountStr by remember { mutableStateOf("") }
    var unreadMessageCount by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var showHistory by remember { mutableStateOf(false) }
    var showCookieLogin by remember { mutableStateOf(false) }
    var cookieDraft by remember { mutableStateOf("") }
    val isLoggedIn = hasLoginCookieSegment(cookieStorage.cookie) && reloadKey >= 0
    val historyCount = DesktopSession.history.size

    // uid 变化（换账号/登录/退出）也重新拉资料，与 Mac task(id: uid) 一致
    LaunchedEffect(reloadKey, cookieStorage.extractUid(), isLoggedIn) {
        if (!hasLoginCookieSegment(cookieStorage.cookie)) {
            profile = null; zones = emptyList()
            favoriteCountStr = ""; unreadMessageCount = 0
            return@LaunchedEffect
        }
        val requestUid = cookieStorage.extractUid()
        if (profile?.uid != requestUid) profile = null
        loading = true; error = null
        try {
            withContext(Dispatchers.IO) {
                val p = async { repo.fetchProfile() }
                val z = async { runCatching { repo.fetchFollowedZones() }.getOrDefault(emptyList()) }
                val fav = async { runCatching { repo.fetchFavoriteList() }.getOrNull() }
                val unread = async { runCatching { repo.fetchUnreadMessageCount() }.getOrDefault(0) }
                val fetched = p.await()
                if (cookieStorage.extractUid() == requestUid) {
                    profile = fetched
                    zones = z.await()
                    val favPage = fav.await()
                    favoriteCountStr = when {
                        favPage == null -> ""
                        favPage.hasMore -> "${favPage.threads.size}+"
                        else -> favPage.threads.size.toString()
                    }
                    unreadMessageCount = maxOf(0, unread.await())
                }
            }
        } catch (e: Exception) {
            if (cookieStorage.extractUid() == requestUid) error = e.message ?: "加载失败"
        }
        loading = false
    }

    if (showHistory) {
        HistoryScreen(onPostClick = onPostClick, onBack = { showHistory = false })
        return
    }

    if (showCookieLogin) {
        AlertDialog(
            onDismissRequest = { showCookieLogin = false },
            title = { Text("粘贴 Cookie 登录", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(
                        "从浏览器复制虎扑的 Cookie 字符串粘贴到这里（需包含 u= 字段）。",
                        fontSize = 12.sp, color = TextSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = cookieDraft,
                        onValueChange = { cookieDraft = it },
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        maxLines = 6
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = hasLoginCookieSegment(cookieDraft),
                    colors = ButtonDefaults.buttonColors(containerColor = HupuRed),
                    onClick = {
                        cookieStorage.cookie = cookieDraft.trim()
                        cookieDraft = ""
                        showCookieLogin = false
                        reloadKey++
                    }
                ) { Text("登录") }
            },
            dismissButton = {
                TextButton(onClick = { showCookieLogin = false }) { Text("取消") }
            }
        )
    }

    Column(Modifier.fillMaxSize()) {
        SectionTopBar44("我的")
        when {
            !isLoggedIn -> Column(
                Modifier.fillMaxSize().padding(40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    Modifier.size(88.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center
                ) { Text("☺", fontSize = 44.sp, color = TextSecondary) }
                Spacer(Modifier.height(16.dp))
                Text(
                    "登录后可查看我的发帖、收藏和消息，也能打分、评论、发帖",
                    fontSize = 13.sp, color = TextSecondary,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { showCookieLogin = true },
                        colors = ButtonDefaults.buttonColors(containerColor = HupuRed)
                    ) { Text("粘贴 Cookie") }
                    OutlinedButton(onClick = onSettingsClick) { Text("前往设置") }
                }
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = { showHistory = true }) {
                    Text("◷ 浏览历史", color = TextPrimary, fontSize = 13.sp)
                }
            }
            loading && profile == null -> LoadingStateOfficial()
            error != null && profile == null ->
                ErrorStateOfficial(error ?: "加载失败") { reloadKey++ }
            profile != null -> {
                val p = profile!!
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Column(
                        Modifier.widthIn(max = 760.dp).fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // 个人中心头部卡
                        Column(
                            Modifier.fillMaxWidth().officialCard(cornerRadius = 16.dp)
                                .padding(16.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.clip(CircleShape)
                                        .border(2.dp, HupuRed.copy(alpha = 0.35f), CircleShape)
                                ) {
                                    RemoteImageOfficial(p.avatar, 64.dp, circle = true)
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            p.nickname, fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold, color = TextPrimary,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis
                                        )
                                        if (p.levelDesc.isNotEmpty()) {
                                            Text(
                                                p.levelDesc, fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White,
                                                modifier = Modifier.clip(RoundedCornerShape(50))
                                                    .background(Color(0xFFFF9500))
                                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        if (p.location.isNotEmpty()) {
                                            Text("◎ ${p.location}", fontSize = 11.sp, color = TextSecondary)
                                        }
                                        if (p.regTimeStr.isNotEmpty()) {
                                            Text(p.regTimeStr, fontSize = 11.sp, color = TextSecondary)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            HorizontalDivider(thickness = 0.5.dp)
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.fillMaxWidth()) {
                                ProfileStat("发帖", p.postCount, Modifier.weight(1f)) {
                                    onThreadsClick(p.uid)
                                }
                                ProfileStat("回帖", p.replyCount, Modifier.weight(1f)) {
                                    onRepliesClick(p.uid)
                                }
                                ProfileStat("被推荐", p.beRecommendCount, Modifier.weight(1f)) {
                                    onRecommendClick(p.uid)
                                }
                                ProfileStat("被亮", p.beLightCount, Modifier.weight(1f)) {}
                                ProfileStat("关注", p.followCount, Modifier.weight(1f)) {}
                                ProfileStat("粉丝", p.beFollowCount, Modifier.weight(1f)) {}
                            }
                        }

                        // 菜单卡：消息 / 发帖 / 回帖 / 推荐 / 收藏 / 浏览历史
                        Column(
                            Modifier.fillMaxWidth().officialCard(cornerRadius = 16.dp)
                                .padding(vertical = 4.dp)
                        ) {
                            ProfileMenuRow("消息中心", "🔔", HupuRed, badge = unreadMessageCount) {
                                onMessagesClick()
                            }
                            ProfileMenuDivider()
                            ProfileMenuRow("我的发帖", "▤", Color(0xFF007AFF)) { onThreadsClick(p.uid) }
                            ProfileMenuDivider()
                            ProfileMenuRow("我的回帖", "↩", Color(0xFF34C759)) { onRepliesClick(p.uid) }
                            ProfileMenuDivider()
                            ProfileMenuRow("我的推荐", "👍", Color(0xFFFF9500)) { onRecommendClick(p.uid) }
                            ProfileMenuDivider()
                            ProfileMenuRow(
                                "我的收藏", "★", Color(0xFFFFCC00),
                                trailing = favoriteCountStr
                            ) { onFavoritesClick() }
                            ProfileMenuDivider()
                            ProfileMenuRow(
                                "浏览历史", "◷", Color(0xFFAF52DE),
                                trailing = if (historyCount > 0) historyCount.toString() else ""
                            ) { showHistory = true }
                        }

                        // 关注专区
                        Column(
                            Modifier.fillMaxWidth().officialCard(cornerRadius = 16.dp)
                                .padding(16.dp)
                        ) {
                            SectionHeaderOfficial(
                                "关注专区",
                                if (zones.isEmpty()) "" else "${zones.size} 个专区"
                            )
                            Spacer(Modifier.height(12.dp))
                            if (zones.isEmpty()) {
                                Text(
                                    "暂无关注专区，进入任意专区点「关注」后会显示在这里",
                                    fontSize = 12.sp, color = TextSecondary
                                )
                            } else {
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = 84.dp),
                                    modifier = Modifier.fillMaxWidth()
                                        .height(((zones.size + 5) / 6 * 92).coerceAtLeast(92).dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    userScrollEnabled = false
                                ) {
                                    items(zones, key = { it.topicId }) { zone ->
                                        Column(
                                            Modifier.clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    onZoneClick(zone.topicId, zone.topicName)
                                                }
                                                .padding(6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            RemoteImageOfficial(zone.topicLogo, 52.dp, 12.dp)
                                            Spacer(Modifier.height(5.dp))
                                            Text(
                                                zone.topicName, fontSize = 11.sp,
                                                color = TextPrimary, maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 退出登录
                        Box(
                            Modifier.fillMaxWidth().officialCard(cornerRadius = 16.dp)
                                .clickable {
                                    cookieStorage.cookie = ""
                                    profile = null
                                    zones = emptyList()
                                    reloadKey++
                                }
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "退出登录", fontSize = 13.sp,
                                fontWeight = FontWeight.Medium, color = HupuRed
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
            else -> LoadingStateOfficial()
        }
    }
}

private fun hasLoginCookieSegment(cookie: String): Boolean =
    cookie.split(";").any { segment ->
        val trimmed = segment.trim()
        trimmed.startsWith("u=") && trimmed.drop(2).trim().isNotEmpty()
    }

@Composable
private fun ProfileStat(label: String, value: Int, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("$value", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 11.sp, color = TextSecondary)
    }
}

@Composable
private fun ProfileMenuRow(
    title: String,
    icon: String,
    color: Color,
    badge: Int = 0,
    trailing: String = "",
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)).background(color),
            contentAlignment = Alignment.Center
        ) { Text(icon, fontSize = 13.sp, color = Color.White) }
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 13.sp, color = TextPrimary, modifier = Modifier.weight(1f))
        if (badge > 0) {
            Text(
                if (badge > 99) "99+" else badge.toString(),
                fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(HupuRed)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        if (trailing.isNotEmpty()) {
            Text(trailing, fontSize = 12.sp, color = TextSecondary)
            Spacer(Modifier.width(8.dp))
        }
        Text("›", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
    }
}

@Composable
private fun ProfileMenuDivider() {
    HorizontalDivider(Modifier.padding(start = 52.dp), thickness = 0.5.dp)
}
