package com.hupux.desktop

import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import com.hupux.data.repository.FollowedZonesRepository
import com.hupux.data.repository.HomeRepository
import com.hupux.data.repository.MessageRepository
import com.hupux.data.repository.ProfileRepository
import com.hupux.data.repository.ZoneRepository
import com.hupux.data.UpdateChecker
import com.hupux.data.scraper.HupuDesktopScraper
import com.hupux.data.scraper.HupuMatchScraper
import com.hupux.data.scraper.HupuScraper
import com.hupux.desktop.data.DesktopCookieStorage
import com.hupux.desktop.data.DesktopImageUploader
import com.hupux.desktop.data.DisplayModeSetting
import com.hupux.desktop.di.desktopModule
import coil3.request.allowRgb565
import coil3.request.crossfade
import org.koin.core.context.startKoin

fun main() {
    // 渲染：Windows 明确走 DirectX 硬件加速，避免 Skia 回退软件渲染整窗逐像素绘制
    if (System.getProperty("os.name").lowercase().contains("windows")) {
        if (System.getProperty("skiko.renderApi") == null)
            System.setProperty("skiko.renderApi", "DIRECTX")
        System.setProperty("sun.java2d.d3d", "true")
    }
    // Coil 图片缓存：内存128MB+磁盘256MB跨重启保留，关 crossfade 减合成开销
    coil3.SingletonImageLoader.setSafe { context ->
        coil3.ImageLoader.Builder(context)
            .memoryCache { coil3.memory.MemoryCache.Builder().maxSizeBytes(128L * 1024 * 1024).build() }
            .diskCache {
                coil3.disk.DiskCache.Builder()
                    .directory(with(okio.Path.Companion) { java.io.File(System.getProperty("user.home"), ".hupux/image_cache").absolutePath.toPath() })
                    .maxSizeBytes(256L * 1024 * 1024).build()
            }
            .crossfade(false)
            .allowRgb565(true)
            .build()
    }
    val koin = startKoin { modules(desktopModule) }.koin

    application {
        // 窗口大小/位置记忆：存 ~/.hupux/window.properties，重启恢复，不回默认大小
        val windowState = androidx.compose.runtime.remember { loadWindowState() }
        androidx.compose.runtime.LaunchedEffect(windowState) {
            var lastSave = 0L
            androidx.compose.runtime.snapshotFlow {
                Triple(windowState.size, windowState.position, windowState.placement)
            }.collect {
                // 防抖：resize 拖动期间最多每 400ms 写一次盘，且走 IO 线程
                val now = System.currentTimeMillis()
                if (now - lastSave >= 400) {
                    lastSave = now
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { saveWindowState(windowState) }
                }
            }
        }
        Window(
            onCloseRequest = { saveWindowState(windowState); exitApplication() },
            title = "HupuHub",
            icon = painterResource("icon.png"),
            state = windowState
        ) {
            // 最小宽 420：允许把窗口拉成竖屏（宽<760 触发悬浮菜单模式），与 Mac 一致
            androidx.compose.runtime.LaunchedEffect(Unit) {
                window.minimumSize = java.awt.Dimension(420, 520)
            }
            App(
                homeRepo       = koin.get<HomeRepository>(),
                zoneRepo       = koin.get<ZoneRepository>(),
                followedRepo   = koin.get<FollowedZonesRepository>(),
                profileRepo    = koin.get<ProfileRepository>(),
                messageRepo    = koin.get<MessageRepository>(),
                scraper        = koin.get<HupuScraper>(),
                desktopScraper = koin.get<HupuDesktopScraper>(),
                imageUploader  = koin.get<DesktopImageUploader>(),
                cookieStorage  = koin.get<DesktopCookieStorage>(),
                updateChecker  = koin.get<UpdateChecker>(),
                matchScraper   = koin.get<HupuMatchScraper>(),
                // 显示模式强制竖/横屏时把窗口本身也调成对应比例（Mac resizeWindow，
                // 左上角不动；新尺寸经上面的 snapshotFlow 自动落盘记忆）
                onDisplayModeChange = { mode ->
                    when (mode) {
                        DisplayModeSetting.PORTRAIT ->
                            windowState.size = DpSize(500.dp, 920.dp)
                        DisplayModeSetting.LANDSCAPE ->
                            windowState.size = DpSize(1180.dp, 780.dp)
                        DisplayModeSetting.AUTO -> Unit
                    }
                }
            )
        }
    }
}

private val windowPropsFile: java.io.File
    get() = java.io.File(System.getProperty("user.home"), ".hupux/window.properties")

private fun loadWindowState(): WindowState {
    val props = java.util.Properties()
    runCatching {
        if (windowPropsFile.exists()) windowPropsFile.inputStream().use { props.load(it) }
    }
    val width = props.getProperty("width")?.toFloatOrNull()?.coerceIn(420f, 5120f) ?: 1180f
    val height = props.getProperty("height")?.toFloatOrNull()?.coerceIn(520f, 3200f) ?: 780f
    val x = props.getProperty("x")?.toFloatOrNull()
    val y = props.getProperty("y")?.toFloatOrNull()
    val position = if (x != null && y != null)
        androidx.compose.ui.window.WindowPosition(x.dp, y.dp)
    else androidx.compose.ui.window.WindowPosition.PlatformDefault
    return WindowState(size = DpSize(width.dp, height.dp), position = position)
}

private fun saveWindowState(state: WindowState) {
    runCatching {
        if (state.placement != androidx.compose.ui.window.WindowPlacement.Floating) return
        val props = java.util.Properties()
        props.setProperty("width", state.size.width.value.toString())
        props.setProperty("height", state.size.height.value.toString())
        val pos = state.position
        if (pos is androidx.compose.ui.window.WindowPosition.Absolute) {
            props.setProperty("x", pos.x.value.toString())
            props.setProperty("y", pos.y.value.toString())
        }
        windowPropsFile.parentFile?.mkdirs()
        windowPropsFile.outputStream().use { props.store(it, "HupuX window") }
    }
}
