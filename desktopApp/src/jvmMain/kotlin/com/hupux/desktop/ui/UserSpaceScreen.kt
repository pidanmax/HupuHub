package com.hupux.desktop.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hupux.data.model.UserProfile
import com.hupux.data.scraper.HupuDesktopScraper
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 虎扑网友个人中心（对应 Mac UserSpaceView）：点头像/昵称进入。
 * 顶行 44 高最左小返回钮；用户信息卡（头像、昵称、等级、属地、
 * 注册时间、声望）、数据行、帖子/回复标签页。
 */
@Composable
fun UserSpaceScreen(
    uid: String,
    scraper: HupuDesktopScraper,
    onPostClick: (String) -> Unit,
    onBack: () -> Unit = {}
) {
    var profile by remember(uid) { mutableStateOf<UserProfile?>(null) }
    var loading by remember(uid) { mutableStateOf(true) }
    var tab by remember(uid) { mutableStateOf(0) } // 0=帖子 1=回复

    LaunchedEffect(uid) {
        loading = true
        val fetched = runCatching {
            withContext(Dispatchers.IO) { scraper.fetchUserProfile(uid) }
        }.getOrNull()
        if (fetched != null && fetched.nickname.isNotEmpty()) profile = fetched
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        TopBar44(title = "个人中心", onBack = onBack)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 860.dp).fillMaxSize()) {
                // 顶部用户信息卡
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        .padding(top = 12.dp)
                        .officialCard(cornerRadius = 16.dp)
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.clip(CircleShape)
                                .border(2.dp, HupuRed.copy(alpha = 0.45f), CircleShape)
                        ) {
                            RemoteImageOfficial(profile?.avatar ?: "", 68.dp, circle = true)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    profile?.nickname ?: if (loading) "加载中…" else "虎扑网友",
                                    fontSize = 19.sp, fontWeight = FontWeight.Bold,
                                    color = TextPrimary, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val level = profile?.levelDesc ?: ""
                                if (level.isNotEmpty()) {
                                    StatusBadgeOfficial(level, Color(0xFFFF9500))
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            Text("ID $uid", fontSize = 12.sp, color = TextSecondary)
                            val location = profile?.location ?: ""
                            val reg = profile?.regTimeStr ?: ""
                            val reputation = profile?.reputation ?: 0
                            if (location.isNotEmpty() || reg.isNotEmpty() || reputation > 0) {
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (location.isNotEmpty()) {
                                        Text("◎ $location", fontSize = 11.sp, color = TextSecondary, maxLines = 1)
                                    }
                                    if (reg.isNotEmpty()) {
                                        Text("▦ $reg", fontSize = 11.sp, color = TextSecondary, maxLines = 1)
                                    }
                                    if (reputation > 0) {
                                        Text("声望 $reputation", fontSize = 11.sp, color = TextSecondary, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                    val p = profile
                    if (p != null) {
                        Spacer(Modifier.height(14.dp))
                        Row(Modifier.fillMaxWidth()) {
                            UserSpaceStat("关注", p.followCount, Modifier.weight(1f))
                            UserSpaceStat("粉丝", p.beFollowCount, Modifier.weight(1f))
                            UserSpaceStat("发帖", p.postCount, Modifier.weight(1f))
                            UserSpaceStat("回帖", p.replyCount, Modifier.weight(1f))
                            UserSpaceStat("被推荐", p.beRecommendCount, Modifier.weight(1f))
                            UserSpaceStat("被点亮", p.beLightCount, Modifier.weight(1f))
                        }
                    } else if (loading) {
                        Spacer(Modifier.height(14.dp))
                        CircularProgressIndicator(
                            Modifier.size(18.dp), color = HupuRed, strokeWidth = 2.dp
                        )
                    }
                }

                // 标签页：帖子 / 回复
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PillChip("帖子", selected = tab == 0) { tab = 0 }
                    PillChip("回复", selected = tab == 1) { tab = 1 }
                }
                HorizontalDivider(thickness = 0.5.dp)

                // 两列表都保留，切换不丢已加载内容；激活列表置于上层接收事件
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (tab == 0) {
                        key("reply") {
                            Box(Modifier.fillMaxSize().alpha(0f).drawWithContent { }.clearAndSetSemantics { }) {
                                UserReplyListScreen(uid, scraper, onPostClick, showHeader = false)
                            }
                        }
                        key("thread") {
                            UserThreadListScreen(uid, scraper, onPostClick, showHeader = false)
                        }
                    } else {
                        key("thread") {
                            Box(Modifier.fillMaxSize().alpha(0f).drawWithContent { }.clearAndSetSemantics { }) {
                                UserThreadListScreen(uid, scraper, onPostClick, showHeader = false)
                            }
                        }
                        key("reply") {
                            UserReplyListScreen(uid, scraper, onPostClick, showHeader = false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UserSpaceStat(label: String, value: Int, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$value", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 11.sp, color = TextSecondary)
    }
}
