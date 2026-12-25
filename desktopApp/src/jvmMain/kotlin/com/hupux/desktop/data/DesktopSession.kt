package com.hupux.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.hupux.data.repository.ProfileRepository
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * 全局登录态 + 浏览历史，对应 Mac 版 Session.swift（Session.shared + PostHistory）。
 *
 * - 登录判定与 Mac 一致：Cookie 里有非空的 `u=` 段才算已登录
 *   （DesktopCookieStorage.isLoggedIn 只判非空，游客 Cookie 也会误判，
 *   侧边栏底部状态以本对象为准）。
 * - 未读数经 ProfileRepository.fetchUnreadMessageCount 拉取，
 *   await 期间换账号/退出时旧结果不写回（与 Mac 同逻辑）。
 * - 历史按账号分开存（游客一份、每个 uid 一份），上限 300 条，
 *   落盘 ~/.hupux/postHistory-<key>.txt（java.util.prefs 单值上限 8KB 装不下）。
 */
object DesktopSession {

    data class HistoryEntry(
        val tid: String,
        val title: String,
        val topic: String,
        val author: String,
        val viewedAtMillis: Long
    )

    private const val HISTORY_LIMIT = 300

    private var cookieStorage: DesktopCookieStorage? = null
    private var profileRepo: ProfileRepository? = null

    var isLoggedIn by mutableStateOf(false)
        private set
    var uid by mutableStateOf<String?>(null)
        private set
    var unreadCount by mutableStateOf(0)
        private set
    var history by mutableStateOf<List<HistoryEntry>>(emptyList())
        private set

    /** 外壳启动时绑定依赖并读入当前登录态/历史。 */
    fun bind(cookieStorage: DesktopCookieStorage, profileRepo: ProfileRepository) {
        this.cookieStorage = cookieStorage
        this.profileRepo = profileRepo
        refreshLoginState()
    }

    /**
     * 重新读取 Cookie 登录态（设置页保存/退出登录后由外壳周期调用）。
     * 返回登录态或 uid 是否发生变化，变化时调用方应刷新未读数。
     */
    fun refreshLoginState(): Boolean {
        val storage = cookieStorage ?: return false
        val loggedIn = hasLoginCookieSegment(storage.cookie)
        val newUid = if (loggedIn) storage.extractUid() else null
        if (loggedIn == isLoggedIn && newUid == uid) return false
        isLoggedIn = loggedIn
        uid = newUid
        unreadCount = 0
        history = loadHistory()
        return true
    }

    /** 拉取未读消息数；未登录时清零。 */
    suspend fun refreshUnreadCount() {
        val repo = profileRepo ?: return
        if (!isLoggedIn) {
            unreadCount = 0
            return
        }
        val requestUid = uid
        val count = runCatching { repo.fetchUnreadMessageCount() }.getOrNull() ?: return
        // await 期间换了账号/退出：旧账号的未读数不能写进来
        if (!isLoggedIn || uid != requestUid) return
        unreadCount = maxOf(0, count)
    }

    /** 打开帖子时记录浏览历史（去重、置顶、持久化），与 Mac PostHistory.record 一致。 */
    fun recordHistory(tid: String, title: String, topic: String, author: String) {
        val cleanTitle = title.trim()
        if ((tid.toLongOrNull() ?: 0L) <= 0L || cleanTitle.isEmpty()) return
        val entry = HistoryEntry(tid, cleanTitle, topic, author, System.currentTimeMillis())
        history = (listOf(entry) + history.filter { it.tid != tid }).take(HISTORY_LIMIT)
        persistHistory()
    }

    fun removeHistory(tid: String) {
        history = history.filter { it.tid != tid }
        persistHistory()
    }

    fun clearHistory() {
        history = emptyList()
        runCatching { historyFile().delete() }
    }

    /**
     * 精确判定 Cookie 里有非空的 `u=` 段（按 `;` 分段、段首匹配），
     * 避免 `foo_u=...` / 值里含 `u=` 被误判为已登录（Mac 同名逻辑）。
     */
    fun hasLoginCookieSegment(cookie: String): Boolean =
        cookie.split(";").any { segment ->
            val trimmed = segment.trim()
            trimmed.startsWith("u=") && trimmed.drop(2).trim().isNotEmpty()
        }

    // ── 历史持久化 ────────────────────────────────────────────────────────

    private fun historyFile(): File {
        val key = uid?.let { "user.$it" } ?: "guest"
        return File(System.getProperty("user.home"), ".hupux/postHistory.v1.$key.txt")
    }

    private fun loadHistory(): List<HistoryEntry> {
        val file = historyFile()
        if (!file.exists()) return emptyList()
        return runCatching {
            file.readLines(Charsets.UTF_8).mapNotNull { line ->
                val parts = line.split("\t")
                if (parts.size < 5) null else HistoryEntry(
                    tid = decode(parts[0]),
                    title = decode(parts[1]),
                    topic = decode(parts[2]),
                    author = decode(parts[3]),
                    viewedAtMillis = parts[4].toLongOrNull() ?: 0L
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun persistHistory() {
        runCatching {
            val file = historyFile()
            file.parentFile?.mkdirs()
            file.writeText(
                history.joinToString("\n") { e ->
                    listOf(e.tid, e.title, e.topic, e.author, e.viewedAtMillis.toString())
                        .joinToString("\t") { encode(it) }
                },
                Charsets.UTF_8
            )
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}
