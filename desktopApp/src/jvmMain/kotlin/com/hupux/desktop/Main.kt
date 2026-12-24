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
import com.hupux.desktop.di.desktopModule
import org.koin.core.context.startKoin

fun main() {
    val koin = startKoin { modules(desktopModule) }.koin

    application {
        // 窗口大小/位置记忆：存 ~/.hupux/window.properties，重启恢复，不回默认大小
        val windowState = androidx.compose.runtime.remember { loadWindowState() }
        androidx.compose.runtime.LaunchedEffect(windowState) {
            androidx.compose.runtime.snapshotFlow {
                Triple(windowState.size, windowState.position, windowState.placement)
            }.collect { saveWindowState(windowState) }
        }
        Window(
            onCloseRequest = { saveWindowState(windowState); exitApplication() },
            title = "虎扑 X",
            icon = painterResource("icon.png"),
            state = windowState
        ) {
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
                matchScraper   = koin.get<HupuMatchScraper>()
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
    val width = props.getProperty("width")?.toFloatOrNull()?.coerceIn(480f, 5120f) ?: 1180f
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
