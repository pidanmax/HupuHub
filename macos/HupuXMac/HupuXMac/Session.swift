//
//  Session.swift
//  HupuXMac
//
//  全局登录态（对应 iOS Session，Mac 版暂不带阅读历史）。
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
    @Published private(set) var unreadCount = 0

    private init() {
        isLoggedIn = Deps.shared.cookieStorage.isLoggedIn
    }

    var uid: String? { Deps.shared.cookieStorage.extractUid() }

    func setCookie(_ cookie: String) {
        Deps.shared.cookieStorage.cookie = cookie
        isLoggedIn = Deps.shared.cookieStorage.isLoggedIn
        unreadCount = 0
        Task { await refreshUnreadCount() }
    }

    func logout() {
        setCookie("")
    }

    func refreshUnreadCount() async {
        guard isLoggedIn else { return }
        if let count = try? await Deps.shared.profileRepository
            .fetchUnreadMessageCount() {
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
                    if cookieString.contains("u=") {
                        self.finished = true
                        let onCookie = self.parent.onCookie
                        DispatchQueue.main.async { onCookie(cookieString) }
                    }
                }
        }
    }
}
