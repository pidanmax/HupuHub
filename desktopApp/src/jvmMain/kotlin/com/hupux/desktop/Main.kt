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
import coil3.request.crossfade
import org.koin.core.context.startKoin

fun main() {
    // 渲染：Windows 明确走 DirectX 硬件加速，避免 Skia 回退软件渲染整窗逐像素绘制
    if (System.getProperty("os.name").lowercase().contains("windows")) {
        if (System.getProperty("skiko.renderApi") == null)
            System.setProperty("skiko.renderApi", "DIRECTX")
        System.setProperty("sun.java2d.d3d", "true")
    }
    // Coil 图片缓存：内存128MB+磁盘256MB跨重启保留，关 crossfade 减合成开销；
    // respectCacheHeaders(false)：头像/缩略图 URL 不变即内容不变，切回板块时
    // 直接命中内存/磁盘缓存，不发条件请求再验证、不重新解码等待网络
    coil3.SingletonImageLoader.setSafe { context ->
        coil3.ImageLoader.Builder(context)
            .memoryCache { coil3.memory.MemoryCache.Builder().maxSizeBytes(128L * 1024 * 1024).build() }
            .diskCache {
                coil3.disk.DiskCache.Builder()
                    .directory(with(okio.Path.Companion) { java.io.File(System.getProperty("user.home"), ".hupux/image_cache").absolutePath.toPath() })
                    .maxSizeBytes(256L * 1024 * 1024).build()
            }
            .crossfade(false)
            .respectCacheHeaders(false)
            .build()
    }
    val koin = startKoin { modules(desktopModule) }.koin
    // 依赖在组合外取好：此前在 Window 内容 lambda 里每次重组都 koin.get
    // 做 DI 查找，且新实例/新 lambda 会使 App 参数看起来变化
    val homeRepo = koin.get<HomeRepository>()
    val zoneRepo = koin.get<ZoneRepository>()
    val followedRepo = koin.get<FollowedZonesRepository>()
    val profileRepo = koin.get<ProfileRepository>()
    val messageRepo = koin.get<MessageRepository>()
    val scraper = koin.get<HupuScraper>()
    val desktopScraper = koin.get<HupuDesktopScraper>()
    val imageUploader = koin.get<DesktopImageUploader>()
    val cookieStorage = koin.get<DesktopCookieStorage>()
    val updateChecker = koin.get<UpdateChecker>()
    val matchScraper = koin.get<HupuMatchScraper>()
    // 窗口大小/位置记忆：存 ~/.hupux/window.properties，重启恢复，不回默认大小
    val windowState = loadWindowState()

    application {
        androidx.compose.runtime.LaunchedEffect(windowState) {
            // 已落盘/已恢复的值，相同值不回写
            var lastSaved = Triple(windowState.size, windowState.position, windowState.placement)
            androidx.compose.runtime.snapshotFlow {
                Triple(windowState.size, windowState.position, windowState.placement)
            }.collect { value ->
                if (value == lastSaved) return@collect
                // 尾随防抖：拖动 resize/移动期间不写盘，停下 400ms 后
                // 在 IO 线程写一次（此前节流会丢弃窗口期内的最后一次
                // 变化，且跨线程读 WindowState 保存）
                kotlinx.coroutines.delay(400)
                lastSaved = value
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    saveWindowState(value.first, value.second, value.third)
                }
            }
        }
        // 显示模式回调身份稳定，避免 Window 重组时 App 参数 lambda 换新
        val onDisplayModeChange = androidx.compose.runtime.remember(windowState) {
            { mode: DisplayModeSetting ->
                when (mode) {
                    DisplayModeSetting.PORTRAIT ->
                        windowState.size = DpSize(500.dp, 920.dp)
                    DisplayModeSetting.LANDSCAPE ->
                        windowState.size = DpSize(1180.dp, 780.dp)
                    DisplayModeSetting.AUTO -> Unit
                }
            }
        }
        Window(
            onCloseRequest = {
                saveWindowState(windowState.size, windowState.position, windowState.placement)
                exitApplication()
            },
            title = "HupuHub",
            icon = painterResource("icon.png"),
            state = windowState
        ) {
            // 最小宽 420：允许把窗口拉成竖屏（宽<760 触发悬浮菜单模式），与 Mac 一致
            androidx.compose.runtime.LaunchedEffect(Unit) {
                window.minimumSize = java.awt.Dimension(420, 520)
            }
            App(
                homeRepo       = homeRepo,
                zoneRepo       = zoneRepo,
                followedRepo   = followedRepo,
                profileRepo    = profileRepo,
                messageRepo    = messageRepo,
                scraper        = scraper,
                desktopScraper = desktopScraper,
                imageUploader  = imageUploader,
                cookieStorage  = cookieStorage,
                updateChecker  = updateChecker,
                matchScraper   = matchScraper,
                // 显示模式强制竖/横屏时把窗口本身也调成对应比例（Mac resizeWindow，
                // 左上角不动；新尺寸经上面的 snapshotFlow 自动落盘记忆）
                onDisplayModeChange = onDisplayModeChange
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

/** 纯值参数：调用方在 UI 线程捕获快照，本函数可在 IO 线程安全执行。 */
private fun saveWindowState(
    size: DpSize,
    position: androidx.compose.ui.window.WindowPosition,
    placement: androidx.compose.ui.window.WindowPlacement
) {
    runCatching {
        if (placement != androidx.compose.ui.window.WindowPlacement.Floating) return
        val props = java.util.Properties()
        props.setProperty("width", size.width.value.toString())
        props.setProperty("height", size.height.value.toString())
        if (position is androidx.compose.ui.window.WindowPosition.Absolute) {
            props.setProperty("x", position.x.value.toString())
            props.setProperty("y", position.y.value.toString())
        }
        windowPropsFile.parentFile?.mkdirs()
        windowPropsFile.outputStream().use { props.store(it, "HupuX window") }
    }
}
