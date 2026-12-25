package com.hupux.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hupux.data.UpdateChecker
import com.hupux.desktop.data.AppearanceSetting
import com.hupux.desktop.data.DesktopCookieStorage
import com.hupux.desktop.data.DesktopPrefs
import com.hupux.desktop.data.DesktopSession
import com.hupux.desktop.data.DisplayModeSetting
import com.hupux.desktop.data.FontSizeSetting
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.io.File
import java.net.URI

private const val GITHUB_URL = "https://github.com/pidanmax/hupuX/"
private const val APP_VERSION = "1.0.0"
// DesktopCookieStorage 的内置默认签名；任务要求默认空，首次进设置页时归一化为空
private const val LEGACY_DEFAULT_SIGNATURE = "------\n发自我的超级无敌hupuX客户端"

/**
 * 设置（对应 Mac SettingsView）：顶行 44 高，外观（深浅/AMOLED）、
 * 字体大小、显示模式、窗口、隐私（本地保存，含无个性化推荐/广告/
 * 基本功能模式）、回复签名（默认空）、登录 Cookie、关于。
 * 外观/字号/显示模式写入 DesktopPrefs，App/主题层读取后即时全局生效。
 */
@Composable
fun SettingsScreen(cookieStorage: DesktopCookieStorage, updateChecker: UpdateChecker) {
    var appearance by remember { mutableStateOf(DesktopPrefs.appearance.rawValue) }
    var amoled by remember { mutableStateOf(DesktopPrefs.amoled) }
    var fontSize by remember { mutableStateOf(DesktopPrefs.fontSize.rawValue) }
    var displayMode by remember { mutableStateOf(DesktopPrefs.displayMode.rawValue) }

    var privacyHome by remember {
        mutableStateOf(DesktopUiPrefs.getString("privacy_home_visible", "所有人"))
    }
    var privacyPosts by remember {
        mutableStateOf(DesktopUiPrefs.getString("privacy_posts_visible", "所有人"))
    }
    var privacyFollow by remember {
        mutableStateOf(DesktopUiPrefs.getString("privacy_follow_visible", "所有人"))
    }
    var privacyPm by remember {
        mutableStateOf(DesktopUiPrefs.getString("privacy_pm", "所有人"))
    }
    var privacyInvisible by remember {
        mutableStateOf(DesktopUiPrefs.getBoolean("privacy_invisible", false))
    }
    var personalizedRecommend by remember {
        mutableStateOf(DesktopUiPrefs.getBoolean("privacy_personalized_recommend", false))
    }
    var personalizedAds by remember {
        mutableStateOf(DesktopUiPrefs.getBoolean("privacy_personalized_ads", false))
    }
    var basicMode by remember {
        mutableStateOf(DesktopUiPrefs.getBoolean("privacy_basic_mode", false))
    }
    var tagsCleared by remember { mutableStateOf(false) }
    var windowReset by remember { mutableStateOf(false) }

    var signature by remember {
        mutableStateOf(
            if (cookieStorage.replySignature == LEGACY_DEFAULT_SIGNATURE) ""
            else cookieStorage.replySignature
        )
    }
    var signatureSaved by remember { mutableStateOf(false) }
    var cookieText by remember { mutableStateOf(cookieStorage.effectiveCookie) }
    var cookieSaved by remember { mutableStateOf(false) }
    var loggedIn by remember { mutableStateOf(cookieStorage.isLoggedIn) }

    val scope = rememberCoroutineScope()
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf<String?>(null) }
    var updateUrl by remember { mutableStateOf<String?>(null) }

    // 别处登录/退出/换账号后同步 Cookie 文本（与 Mac onChange(uid) 一致）
    LaunchedEffect(DesktopSession.uid, DesktopSession.isLoggedIn) {
        // 默认签名为空：旧内置默认签名在首次进入设置时清掉并持久化
        if (cookieStorage.replySignature == LEGACY_DEFAULT_SIGNATURE) {
            cookieStorage.replySignature = ""
        }
        val current = cookieStorage.effectiveCookie
        if (cookieText.trim() != current) cookieText = current
        loggedIn = DesktopSession.hasLoginCookieSegment(current)
    }

    Column(Modifier.fillMaxSize()) {
        SectionTopBar44("设置")
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                // ── 外观 ──
                SettingsSection("外观") {
                    SettingsRow("◐", HupuRed, "主题", "跟随系统或固定浅色 / 深色") {
                        SegmentedOfficial(
                            options = listOf("跟随系统", "浅色", "深色"),
                            selected = appearance
                        ) {
                            appearance = it
                            DesktopPrefs.appearance = AppearanceSetting.fromRaw(it)
                        }
                    }
                    SettingsDivider()
                    SettingsRow("☾", Color(0xFF5856D6), "纯黑背景", "深色下 AMOLED 省电") {
                        Switch(
                            checked = amoled,
                            onCheckedChange = {
                                amoled = it
                                DesktopPrefs.amoled = it
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                                checkedTrackColor = HupuRed)
                        )
                    }
                    SettingsDivider()
                    SettingsRow("A", Color(0xFFFF9500), "显示字号", "全局资讯与正文字号") {
                        SegmentedOfficial(
                            options = listOf("小", "标准", "大", "特大"),
                            selected = fontSize
                        ) {
                            fontSize = it
                            DesktopPrefs.fontSize = FontSizeSetting.fromRaw(it)
                        }
                    }
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
                            .padding(bottom = 12.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                            .padding(12.dp)
                    ) {
                        StatusBadgeOfficial("预览 · $fontSize", HupuRed)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            "Shams：迪温琴佐将在圣诞大战复出",
                            fontSize = previewTitleSize(fontSize).sp,
                            fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1
                        )
                        Text(
                            "HupuHub 资讯标题与正文示例，调整字号后全页立即生效。123",
                            fontSize = previewBodySize(fontSize).sp, color = TextSecondary,
                            maxLines = 2
                        )
                    }
                }

                // ── 显示模式 ──
                SettingsSection("显示模式") {
                    SettingsRow(
                        "▭", Color(0xFF007AFF), "竖屏模式",
                        "自动按窗口宽高检测；强制竖屏始终悬浮菜单，强制横屏始终显示侧边栏"
                    ) {
                        SegmentedOfficial(
                            options = listOf("自动", "强制竖屏", "强制横屏"),
                            selected = displayMode
                        ) {
                            displayMode = it
                            DesktopPrefs.displayMode = DisplayModeSetting.fromRaw(it)
                        }
                    }
                }

                // ── 窗口 ──
                SettingsSection("窗口") {
                    SettingsRow(
                        "▦", Color(0xFF00C7BE), "窗口大小记忆",
                        "已开启：重启后恢复上次的大小和位置"
                    ) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    File(System.getProperty("user.home"),
                                        ".hupux/window.properties").delete()
                                }
                                windowReset = true
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) { Text(if (windowReset) "已重置 ✓" else "重置为默认大小", fontSize = 12.sp) }
                    }
                }

                // ── 隐私（本地保存）──
                SettingsSection("隐私") {
                    SettingsRow("☺", Color(0xFFAF52DE), "个人主页可见范围", "本地保存") {
                        SegmentedOfficial(listOf("所有人", "仅关注", "仅自己"), privacyHome) {
                            privacyHome = it
                            DesktopUiPrefs.putString("privacy_home_visible", it)
                        }
                    }
                    SettingsDivider()
                    SettingsRow("▤", Color(0xFF007AFF), "我的帖子/回复可见", "本地保存") {
                        SegmentedOfficial(listOf("所有人", "仅关注", "仅自己"), privacyPosts) {
                            privacyPosts = it
                            DesktopUiPrefs.putString("privacy_posts_visible", it)
                        }
                    }
                    SettingsDivider()
                    SettingsRow("👥", Color(0xFF00C7BE), "关注/粉丝列表可见", "本地保存") {
                        SegmentedOfficial(listOf("所有人", "仅关注", "仅自己"), privacyFollow) {
                            privacyFollow = it
                            DesktopUiPrefs.putString("privacy_follow_visible", it)
                        }
                    }
                    SettingsDivider()
                    SettingsRow("✉", Color(0xFFFF9500), "私信接收权限", "本地保存") {
                        SegmentedOfficial(listOf("所有人", "仅关注", "不接收"), privacyPm) {
                            privacyPm = it
                            DesktopUiPrefs.putString("privacy_pm", it)
                        }
                    }
                    SettingsDivider()
                    SettingsRow("◉", Color(0xFF5856D6), "隐身模式", "本地保存") {
                        Switch(
                            checked = privacyInvisible,
                            onCheckedChange = {
                                privacyInvisible = it
                                DesktopUiPrefs.putBoolean("privacy_invisible", it)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                                checkedTrackColor = HupuRed)
                        )
                    }
                    SettingsDivider()
                    SettingsRow("🏷", Color.Gray, "清除个性标签记录", "清除本机浏览历史与偏好记录") {
                        OutlinedButton(
                            onClick = {
                                BrowseHistoryStore.clear()
                                SearchHistoryStore.clear()
                                tagsCleared = true
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) { Text(if (tagsCleared) "已清除 ✓" else "清除", fontSize = 12.sp) }
                    }
                    Text(
                        "说明：虎扑未公开隐私设置接口，以上选项保存在本机；账号级隐私" +
                            "（主页/私信/屏蔽等）同步请在官方 App「我的-设置-隐私设置」中设置。",
                        fontSize = 11.sp, color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }

                // ── 回复签名（默认空，可自定义）──
                SettingsSection("回复签名") {
                    Column(Modifier.padding(14.dp)) {
                        OutlinedTextField(
                            value = signature,
                            onValueChange = { signature = it; signatureSaved = false },
                            modifier = Modifier.fillMaxWidth().height(72.dp),
                            placeholder = { Text("留空则不追加签名", color = TextSecondary) },
                            maxLines = 4,
                            shape = RoundedCornerShape(10.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "✎ 回复帖子时自动追加到末尾",
                                fontSize = 11.sp, color = TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    cookieStorage.replySignature = signature
                                    signatureSaved = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = HupuRed),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) { Text(if (signatureSaved) "已保存 ✓" else "保存签名", fontSize = 12.sp) }
                        }
                    }
                }

                // ── 登录 Cookie ──
                SettingsSection("登录 Cookie") {
                    Column(Modifier.padding(14.dp)) {
                        OutlinedTextField(
                            value = cookieText,
                            onValueChange = { cookieText = it; cookieSaved = false },
                            modifier = Modifier.fillMaxWidth().height(88.dp),
                            placeholder = { Text("粘贴 Cookie（需包含 u= 字段）…", color = TextSecondary) },
                            maxLines = 6,
                            shape = RoundedCornerShape(10.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StatusBadgeOfficial(
                                if (loggedIn) "已登录" else "未登录",
                                if (loggedIn) Color(0xFF34C759) else TextSecondary
                            )
                            Spacer(Modifier.weight(1f))
                            if (loggedIn) {
                                OutlinedButton(
                                    onClick = {
                                        cookieStorage.cookie = ""
                                        cookieText = ""
                                        loggedIn = false
                                        cookieSaved = false
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) { Text("退出登录", fontSize = 12.sp, color = HupuRed) }
                            }
                            Button(
                                onClick = {
                                    cookieStorage.cookie = cookieText.trim()
                                    loggedIn = DesktopSession.hasLoginCookieSegment(cookieStorage.effectiveCookie)
                                    cookieSaved = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = HupuRed),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) { Text(if (cookieSaved) "已保存 ✓" else "保存 Cookie", fontSize = 12.sp) }
                        }
                    }
                }

                // ── 关于 ──
                SettingsSection("关于") {
                    SettingsRow(
                        "🏀", HupuRed, "HupuHub",
                        "个人学习用途，数据来源于虎扑公开页面，请勿用于商业目的"
                    ) {
                        StatusBadgeOfficial("版本 $APP_VERSION", TextSecondary)
                    }
                    SettingsDivider()
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            enabled = !checkingUpdate,
                            onClick = {
                                checkingUpdate = true
                                updateMessage = null
                                updateUrl = null
                                scope.launch {
                                    val result = runCatching {
                                        updateChecker.check(APP_VERSION)
                                    }.getOrNull()
                                    when {
                                        result == null -> updateMessage = "检查失败"
                                        result.error != null ->
                                            updateMessage = "检查失败：${result.error}"
                                        result.hasUpdate -> {
                                            updateMessage = "有新版本 ${result.latest}"
                                            updateUrl = result.releaseUrl
                                        }
                                        else -> updateMessage = "已是最新版本"
                                    }
                                    checkingUpdate = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = HupuRed),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) { Text(if (checkingUpdate) "检查中…" else "检查更新", fontSize = 12.sp) }
                        updateMessage?.let { msg ->
                            Text(msg, fontSize = 12.sp, color = TextSecondary, maxLines = 1)
                            updateUrl?.let { url ->
                                TextButton(onClick = {
                                    runCatching { Desktop.getDesktop().browse(URI(url)) }
                                }) { Text("去下载", fontSize = 12.sp, color = HupuRed) }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        OutlinedButton(
                            onClick = {
                                runCatching { Desktop.getDesktop().browse(URI(GITHUB_URL)) }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) { Text("GitHub 仓库", fontSize = 12.sp) }
                    }
                    Text(
                        GITHUB_URL, fontSize = 11.sp, color = HupuRed,
                        modifier = Modifier.padding(horizontal = 14.dp)
                            .padding(bottom = 12.dp)
                            .clickable {
                                runCatching { Desktop.getDesktop().browse(URI(GITHUB_URL)) }
                            }
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

private fun previewTitleSize(fontSize: String): Float = when (fontSize) {
    "小" -> 13.5f; "大" -> 17.25f; "特大" -> 19.5f; else -> 15f
}

private fun previewBodySize(fontSize: String): Float = when (fontSize) {
    "小" -> 11.7f; "大" -> 14.95f; "特大" -> 16.9f; else -> 13f
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeaderOfficial(title)
        Column(
            Modifier.fillMaxWidth().officialCard(cornerRadius = 14.dp),
            content = content
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(Modifier.padding(start = 54.dp), thickness = 0.5.dp)
}

@Composable
private fun SettingsRow(
    icon: String,
    color: Color,
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)).background(color),
            contentAlignment = Alignment.Center
        ) { Text(icon, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.widthIn(min = 110.dp).weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
            if (subtitle.isNotEmpty()) {
                Text(subtitle, fontSize = 11.sp, color = TextSecondary)
            }
        }
        Spacer(Modifier.width(8.dp))
        trailing()
    }
}

/** 统一分段选择器：选中虎扑红底白字，未选中浅灰底。 */
@Composable
private fun SegmentedOfficial(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(
        Modifier.widthIn(min = 210.dp, max = 320.dp)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { option ->
            val isSelected = selected == option
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(50))
                    .background(if (isSelected) HupuRed else Color.Transparent)
                    .clickable { onSelect(option) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    option, fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) Color.White else TextPrimary, maxLines = 1
                )
            }
        }
    }
}
