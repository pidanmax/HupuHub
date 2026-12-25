package com.hupux.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.prefs.Preferences

/**
 * 外观 / 字体 / 显示模式设置，与 Mac 版 SettingsView 的 @AppStorage 键一一对应：
 *   appearance   = 跟随系统 / 浅色 / 深色
 *   amoled_theme = Boolean（纯黑背景）
 *   font_size    = 小 / 标准 / 大 / 特大
 *   display_mode = 自动 / 强制竖屏 / 强制横屏
 *
 * 存储用 java.util.prefs（节点 "hupux"，与 DesktopCookieStorage 同一节点）。
 * 设置页直接读写本对象即可即时生效；若设置页绕过本对象直接写 Preferences，
 * 外壳会周期性调用 [refresh] 把外部写入同步进来，主题/布局同样即时更新。
 */
enum class AppearanceSetting(val rawValue: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色");

    companion object {
        fun fromRaw(raw: String?): AppearanceSetting =
            values().firstOrNull { it.rawValue == raw } ?: SYSTEM
    }
}

enum class FontSizeSetting(val rawValue: String, val scale: Float) {
    SMALL("小", 0.9f),
    STANDARD("标准", 1.0f),
    LARGE("大", 1.15f),
    EXTRA_LARGE("特大", 1.3f);

    companion object {
        fun fromRaw(raw: String?): FontSizeSetting =
            values().firstOrNull { it.rawValue == raw } ?: STANDARD
    }
}

enum class DisplayModeSetting(val rawValue: String) {
    AUTO("自动"),
    PORTRAIT("强制竖屏"),
    LANDSCAPE("强制横屏");

    companion object {
        fun fromRaw(raw: String?): DisplayModeSetting =
            values().firstOrNull { it.rawValue == raw } ?: AUTO
    }
}

object DesktopPrefs {
    const val KEY_APPEARANCE = "appearance"
    const val KEY_AMOLED = "amoled_theme"
    const val KEY_FONT_SIZE = "font_size"
    const val KEY_DISPLAY_MODE = "display_mode"

    private val prefs: Preferences = Preferences.userRoot().node("hupux")

    private var appearanceState by mutableStateOf(
        AppearanceSetting.fromRaw(prefs.get(KEY_APPEARANCE, AppearanceSetting.SYSTEM.rawValue))
    )
    private var amoledState by mutableStateOf(prefs.getBoolean(KEY_AMOLED, false))
    private var fontSizeState by mutableStateOf(
        FontSizeSetting.fromRaw(prefs.get(KEY_FONT_SIZE, FontSizeSetting.STANDARD.rawValue))
    )
    private var displayModeState by mutableStateOf(
        DisplayModeSetting.fromRaw(prefs.get(KEY_DISPLAY_MODE, DisplayModeSetting.AUTO.rawValue))
    )

    var appearance: AppearanceSetting
        get() = appearanceState
        set(value) {
            if (appearanceState != value) {
                appearanceState = value
                prefs.put(KEY_APPEARANCE, value.rawValue)
                prefs.flush()
            }
        }

    var amoled: Boolean
        get() = amoledState
        set(value) {
            if (amoledState != value) {
                amoledState = value
                prefs.putBoolean(KEY_AMOLED, value)
                prefs.flush()
            }
        }

    var fontSize: FontSizeSetting
        get() = fontSizeState
        set(value) {
            if (fontSizeState != value) {
                fontSizeState = value
                prefs.put(KEY_FONT_SIZE, value.rawValue)
                prefs.flush()
            }
        }

    var displayMode: DisplayModeSetting
        get() = displayModeState
        set(value) {
            if (displayModeState != value) {
                displayModeState = value
                prefs.put(KEY_DISPLAY_MODE, value.rawValue)
                prefs.flush()
            }
        }

    /** 通用读写，供设置页其它本地项（隐私等）与 Mac 版同名键共用同一节点。 */
    fun getString(key: String, default: String = ""): String = prefs.get(key, default)

    fun putString(key: String, value: String) {
        prefs.put(key, value)
        prefs.flush()
    }

    fun getBoolean(key: String, default: Boolean = false): Boolean =
        prefs.getBoolean(key, default)

    fun putBoolean(key: String, value: Boolean) {
        prefs.putBoolean(key, value)
        prefs.flush()
    }

    fun remove(key: String) {
        prefs.remove(key)
        prefs.flush()
    }

    /**
     * 从 Preferences 重新读入（设置页若直接写 Preferences 而非本对象时兜底）。
     * 值没变时不写 state，不触发无谓重组。
     */
    fun refresh() {
        runCatching { prefs.sync() }
        val appearance = AppearanceSetting.fromRaw(
            prefs.get(KEY_APPEARANCE, AppearanceSetting.SYSTEM.rawValue)
        )
        if (appearance != appearanceState) appearanceState = appearance
        val amoled = prefs.getBoolean(KEY_AMOLED, false)
        if (amoled != amoledState) amoledState = amoled
        val fontSize = FontSizeSetting.fromRaw(
            prefs.get(KEY_FONT_SIZE, FontSizeSetting.STANDARD.rawValue)
        )
        if (fontSize != fontSizeState) fontSizeState = fontSize
        val displayMode = DisplayModeSetting.fromRaw(
            prefs.get(KEY_DISPLAY_MODE, DisplayModeSetting.AUTO.rawValue)
        )
        if (displayMode != displayModeState) displayModeState = displayMode
    }
}
