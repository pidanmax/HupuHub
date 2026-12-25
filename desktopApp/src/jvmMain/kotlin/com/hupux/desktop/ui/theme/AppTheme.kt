package com.hupux.desktop.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.hupux.desktop.data.AppearanceSetting
import com.hupux.desktop.data.DesktopPrefs

/**
 * 虎扑红官方风格主题，与 Mac 版 RootView 的外观逻辑对齐：
 * - appearance（跟随系统/浅色/深色）决定深浅，amoled_theme 开启时强制纯黑深色；
 * - font_size 档位系数（小 0.9 / 标准 1 / 大 1.15 / 特大 1.3）乘到 fontScale，
 *   等价于 Mac 的 scaledFont 全局缩放。
 * 设置读写走 [DesktopPrefs]（与设置页同一 prefs），改档位立即生效。
 */
val HupuRed     = Color(0xFFEA0E20)
val HupuRedDark = Color(0xFFBB000F)

private val LightScheme = lightColorScheme(
    primary          = HupuRed,
    onPrimary        = Color.White,
    background       = Color(0xFFF2F2F7),
    surface          = Color(0xFFFFFFFF),
    onBackground     = Color(0xFF1C1C1E),
    onSurface        = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFF6E6E73),
    outline          = Color(0xFFAEAEB2),
    outlineVariant   = Color(0xFFE5E5EA),
    surfaceVariant   = Color(0xFFF2F2F7),
)

private val DarkScheme = darkColorScheme(
    primary          = HupuRed,
    onPrimary        = Color.White,
    background       = Color(0xFF1C1C1E),
    surface          = Color(0xFF2C2C2E),
    onBackground     = Color(0xFFF2F2F7),
    onSurface        = Color(0xFFF2F2F7),
    onSurfaceVariant = Color(0xFF98989F),
    outline          = Color(0xFF636366),
    outlineVariant   = Color(0xFF38383A),
    surfaceVariant   = Color(0xFF2C2C2E),
)

/** AMOLED 纯黑：背景与卡片纯黑，描边/次级面保留深灰以便分辨层级。 */
private val AmoledScheme = darkColorScheme(
    primary          = HupuRed,
    onPrimary        = Color.White,
    background       = Color(0xFF000000),
    surface          = Color(0xFF000000),
    onBackground     = Color(0xFFF2F2F7),
    onSurface        = Color(0xFFF2F2F7),
    onSurfaceVariant = Color(0xFF98989F),
    outline          = Color(0xFF48484A),
    outlineVariant   = Color(0xFF2C2C2E),
    surfaceVariant   = Color(0xFF1C1C1E),
)

val AppBg         @Composable get() = MaterialTheme.colorScheme.background
val CardBg        @Composable get() = MaterialTheme.colorScheme.surface
val TextPrimary   @Composable get() = MaterialTheme.colorScheme.onBackground
val TextSecondary @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val TextTertiary  @Composable get() = MaterialTheme.colorScheme.outline
val BgGray        @Composable get() = MaterialTheme.colorScheme.surfaceVariant
val DividerColor  @Composable get() = MaterialTheme.colorScheme.outlineVariant

@Composable
fun HupuXTheme(content: @Composable () -> Unit) {
    val appearance = DesktopPrefs.appearance
    val amoled = DesktopPrefs.amoled
    val fontScaleSetting = DesktopPrefs.fontSize.scale
    val systemDark = isSystemInDarkTheme()
    val dark = amoled || when (appearance) {
        AppearanceSetting.SYSTEM -> systemDark
        AppearanceSetting.LIGHT -> false
        AppearanceSetting.DARK -> true
    }
    val scheme = when {
        amoled -> AmoledScheme
        dark -> DarkScheme
        else -> LightScheme
    }
    val baseDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density   = baseDensity.density,
            fontScale = baseDensity.fontScale * fontScaleSetting
        )
    ) {
        MaterialTheme(
            colorScheme = scheme,
            content     = content
        )
    }
}
