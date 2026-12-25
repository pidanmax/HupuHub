package com.hupux.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hupux.desktop.ui.theme.HupuRed

/**
 * 全局视觉规范，对应 Mac 版 DesignSystem.swift：
 * 统一顶栏高度、区块标题、状态徽标、卡片、加载/出错兜底、骨架行。
 * 字号缩放不在这里做——由主题层按 DesktopPrefs.fontSize 调整 fontScale，
 * 所有 sp 自动按系数缩放（等价于 Mac 的 scaledFont）。
 */

/** 全软件顶栏统一高度：板块根页标题行与详情页返回行同高，进出页面不跳。 */
val TopBarHeight: Dp = 44.dp

/** 统一卡片外观：浅底 + 细描边 + 圆角（Mac cardStyle）。 */
@Composable
fun Modifier.cardStyle(cornerRadius: Dp = 12.dp): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    return this
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), shape)
        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), shape)
}

/** 资讯/帖子行卡片：明显分隔，alternate 时底色略深（Mac feedCardStyle）。 */
@Composable
fun Modifier.feedCardStyle(alternate: Boolean = false): Modifier {
    val shape = RoundedCornerShape(12.dp)
    val base = MaterialTheme.colorScheme.onSurface
    return this
        .background(base.copy(alpha = if (alternate) 0.10f else 0.045f), shape)
        .border(1.dp, base.copy(alpha = 0.20f), shape)
}

/** 区块标题：左侧红竖条 + 粗体标题（官方 App 风格，Mac SectionHeaderView）。 */
@Composable
fun SectionHeader(title: String, subtitle: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(4.dp).height(16.dp)
                .clip(RoundedCornerShape(2.dp)).background(HupuRed)
        )
        Spacer(Modifier.width(8.dp))
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface)
        if (subtitle.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(subtitle, fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.weight(1f))
    }
}

/** 小号状态徽标（进行中红、已结束灰、未开始蓝），Mac StatusBadge。 */
@Composable
fun StatusBadge(text: String, color: Color = Color.Unspecified) {
    val badgeColor = if (color == Color.Unspecified)
        MaterialTheme.colorScheme.onSurfaceVariant else color
    Text(
        text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = badgeColor,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(badgeColor.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/** 小号返回按钮：‹ +「返回」，替代系统大返回钮（Mac SmallBackButton）。 */
@Composable
fun SmallBackButton(onBack: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(6.dp))
            .clickable { onBack() }
            .height(28.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("‹", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = HupuRed)
        Spacer(Modifier.width(2.dp))
        Text("返回", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = HupuRed)
    }
}

/**
 * 详情页统一顶栏：小返回钮 + 标题 + 右侧操作，固定 [TopBarHeight] 高 + 分隔线
 * （Mac DetailTopBar）。onBack 为 null 时不显示返回钮。
 */
@Composable
fun DetailTopBar(
    title: String = "",
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().height(TopBarHeight)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) SmallBackButton(onBack)
            if (title.isNotEmpty()) {
                if (onBack != null) Spacer(Modifier.width(6.dp))
                Text(
                    title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.weight(1f))
            trailing()
        }
        HorizontalDivider(thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** 板块根页统一顶栏：标题行固定 [TopBarHeight] 高，与详情页顶栏同高（Mac SectionTopBar）。 */
@Composable
fun SectionTopBar(title: String) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().height(TopBarHeight)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            Spacer(Modifier.weight(1f))
        }
        HorizontalDivider(thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** 详情页统一兜底：加载中 / 出错重试，绝不纯空白（Mac LoadingErrorView）。 */
@Composable
fun LoadingErrorView(error: String? = null, retry: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (error != null) {
                Text("⚠", fontSize = 26.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Text(error, fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center)
                if (retry != null) {
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = retry,
                        colors = ButtonDefaults.buttonColors(containerColor = HupuRed)
                    ) { Text("重试") }
                }
            } else {
                CircularProgressIndicator(color = HupuRed)
                Spacer(Modifier.height(12.dp))
                Text("加载中…", fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                SkeletonRows(Modifier.widthIn(max = 560.dp))
            }
        }
    }
}

/** 加载骨架：三行静态灰条占位，无闪烁动画（Mac SkeletonRows）。 */
@Composable
fun SkeletonRows(modifier: Modifier = Modifier) {
    val base = MaterialTheme.colorScheme.onSurface
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(3) {
            Row(
                Modifier.fillMaxWidth().cardStyle().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.fillMaxWidth().height(14.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(base.copy(alpha = 0.16f)))
                    Box(Modifier.width(180.dp).height(11.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(base.copy(alpha = 0.11f)))
                }
                Spacer(Modifier.width(12.dp))
                Box(Modifier.width(112.dp).height(62.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(base.copy(alpha = 0.13f)))
            }
        }
    }
}
