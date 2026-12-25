//
//  Session.swift
//  HupuXMac
//
//  全局登录态 + 浏览历史（对应 iOS Session / PostHistory）。
//  Cookie 存在 Shared 层的 IosCookieStorage（NSUserDefaults），
//  登录后打分、评论、我的页等自动可用。
//

import Combine
import Shared
import SwiftUI
import WebKit

@MainActor
final class Session: ObservableObject {
    static let shared = Session()

    @Published var isLoggedIn: Bool
    /// 当前账号 uid（@Published：换账号时即使 isLoggedIn 不变也能触发刷新）
    @Published private(set) var uid: String?
    @Published private(set) var unreadCount = 0 {
        didSet { updateDockBadge() }
    }
    /// 未读数定时刷新（登录后每 60 秒），红点不用进「我的」才更新
    private var unreadTimer: Task<Void, Never>?
    @Published private(set) var history: PostHistory

    private init() {
        isLoggedIn = Deps.shared.cookieStorage.isLoggedIn
        uid = Deps.shared.cookieStorage.extractUid()
        history = Self.currentHistory()
        if isLoggedIn { startUnreadPolling() }
    }

    /// Dock 图标红点数字与未读数同步，0 时清除。
    private func updateDockBadge() {
        NSApp.dockTile.badgeLabel = unreadCount > 0 ? "\(unreadCount)" : nil
    }

    private func startUnreadPolling() {
        unreadTimer?.cancel()
        unreadTimer = Task { [weak self] in
            while !Task.isCancelled {
                await self?.refreshUnreadCount()
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
    }

    private static func currentHistory() -> PostHistory {
        let storage = Deps.shared.cookieStorage
        let uid = storage.extractUid()
        // 登录凭据不完整时不把账号数据混入游客记录（与 iOS 一致）。
        return PostHistory(
            accountID: uid,
            defaults: storage.isLoggedIn && uid == nil ? nil : .standard)
    }

    /// 打开帖子时记录浏览历史（去重、置顶、持久化）。
    func recordHistory(tid: String, title: String, topic: String, author: String) {
        history.record(tid: tid, title: title, topic: topic, author: author)
        objectWillChange.send()
    }

    func removeHistory(_ entry: PostHistory.Entry) {
        history.remove(entry)
        objectWillChange.send()
    }

    func clearHistory() {
        history.clear()
        objectWillChange.send()
    }

    /// 精确判定 Cookie 里有非空的 `u=` 段（按 `;` 分段、段首匹配），
    /// 避免 `foo_u=...` / 值里含 `u=` 被误判为已登录。
    static func hasLoginCookieSegment(_ cookie: String) -> Bool {
        cookie.split(separator: ";").contains { segment in
            let trimmed = segment.trimmingCharacters(in: .whitespaces)
            return trimmed.hasPrefix("u=")
                && !trimmed.dropFirst(2)
                    .trimmingCharacters(in: .whitespaces).isEmpty
        }
    }

    func setCookie(_ cookie: String) {
        Deps.shared.cookieStorage.cookie = cookie
        history = Self.currentHistory()
        uid = Deps.shared.cookieStorage.extractUid()
        isLoggedIn = Deps.shared.cookieStorage.isLoggedIn
        unreadCount = 0
        if isLoggedIn {
            startUnreadPolling()
        } else {
            unreadTimer?.cancel()
            unreadTimer = nil
        }
    }

    func logout() {
        setCookie("")
    }

    func refreshUnreadCount() async {
        guard isLoggedIn else {
            unreadCount = 0
            return
        }
        let requestUid = uid
        if let count = try? await Deps.shared.profileRepository
            .fetchUnreadMessageCount() {
            // await 期间换了账号/退出：旧账号的未读数不能写进来
            guard isLoggedIn, uid == requestUid else { return }
            unreadCount = max(0, count.intValue)
        }
    }
}

/// 登录 WebView：打开虎扑 passport 登录页，跳转离开后从 cookie store
/// 抓取含 u= 的 cookie（对应 iOS LoginWebView，NSViewRepresentable 版）。
struct LoginWebView: NSViewRepresentable {
    var onCookie: (String) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeNSView(context: Context) -> WKWebView {
        let webView = WKWebView(frame: .zero)
        webView.navigationDelegate = context.coordinator
        if let url = URL(string: "https://passport.hupu.com/pc/login?project=www&from=pc") {
            webView.load(URLRequest(url: url))
        }
        return webView
    }

    func updateNSView(_ webView: WKWebView, context: Context) {
        context.coordinator.parent = self
    }

    @MainActor
    final class Coordinator: NSObject, WKNavigationDelegate {
        var parent: LoginWebView
        private var finished = false

        init(_ parent: LoginWebView) { self.parent = parent }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            guard !finished else { return }
            let url = webView.url?.absoluteString ?? ""
            if url.contains("passport.hupu.com") { return }

            webView.configuration.websiteDataStore.httpCookieStore
                .getAllCookies { [weak self] cookies in
                    guard let self else { return }
                    let cookieString = cookies
                        .filter { $0.domain.contains("hupu.com") }
                        .map { "\($0.name)=\($0.value)" }
                        .joined(separator: "; ")
                    if Session.hasLoginCookieSegment(cookieString) {
                        self.finished = true
                        let onCookie = self.parent.onCookie
                        DispatchQueue.main.async { onCookie(cookieString) }
                    }
                }
        }
    }
}

/// 只保存本机看过的帖子摘要。每个账号和游客分别使用自己的记录。
/// 对应 iOS PostHistory，Mac 版不带阅读位置恢复。
@MainActor
final class PostHistory: ObservableObject {
    struct Entry: Codable, Identifiable, Equatable {
        let id: String          // tid
        let title: String
        let topic: String
        let author: String
        let viewedAt: Date
    }

    static let limit = 300
    @Published private(set) var entries: [Entry]
    private let key: String
    private let defaults: UserDefaults?

    init(accountID: String?, defaults: UserDefaults? = .standard) {
        self.defaults = defaults
        key = "postHistory.v1." + (accountID.map { "user." + $0 } ?? "guest")
        if let data = defaults?.data(forKey: key),
           let saved = try? JSONDecoder().decode([Entry].self, from: data) {
            entries = saved
        } else {
            entries = []
        }
    }

    func record(tid: String, title: String, topic: String, author: String,
                now: Date = .now) {
        let title = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard (Int64(tid) ?? 0) > 0, !title.isEmpty else { return }
        entries.removeAll { $0.id == tid }
        entries.insert(
            Entry(id: tid, title: title, topic: topic,
                  author: author, viewedAt: now),
            at: 0)
        if entries.count > Self.limit {
            entries.removeLast(entries.count - Self.limit)
        }
        persist()
    }

    func remove(_ entry: Entry) {
        entries.removeAll { $0.id == entry.id }
        persist()
    }

    func clear() {
        entries.removeAll()
        defaults?.removeObject(forKey: key)
    }

    private func persist() {
        guard let defaults,
              let data = try? JSONEncoder().encode(entries) else { return }
        defaults.set(data, forKey: key)
    }
}
