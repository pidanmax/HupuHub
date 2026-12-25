//
//  SettingsView.swift
//  HupuXMac
//
//  设置：外观（跟随系统/浅色/深色 + 纯黑）、字号、回复签名、
//  Cookie 查看与保存、检查更新、关于（对应 iOS SettingsView 核心项；
//  侧滑返回/下拉刷新等 iOS 手势设置在 Mac 上不适用）。
//

import Shared
import Combine
import SwiftUI

enum AppearanceSetting: String, CaseIterable, Identifiable {
    case system = "跟随系统"
    case light = "浅色"
    case dark = "深色"
    var id: String { rawValue }

    var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}

enum FontSizeSetting: String, CaseIterable, Identifiable {
    case small = "小"
    case standard = "标准"
    case large = "大"
    case extraLarge = "特大"
    var id: String { rawValue }

    var dynamicTypeSize: DynamicTypeSize {
        switch self {
        case .small: return .small
        case .standard: return .medium
        case .large: return .large
        case .extraLarge: return .xLarge
        }
    }
}

/// 显示模式：自动按窗口宽高检测竖屏，或强制竖/横屏。
enum DisplayModeSetting: String, CaseIterable, Identifiable {
    case auto = "自动"
    case portrait = "强制竖屏"
    case landscape = "强制横屏"
    var id: String { rawValue }
}

struct SettingsView: View {
    @ObservedObject private var session = Session.shared
    @AppStorage("appearance") private var appearanceRaw = AppearanceSetting.system.rawValue
    @AppStorage("amoled_theme") private var amoled = false
    @AppStorage("font_size") private var fontSizeRaw = FontSizeSetting.standard.rawValue
    @AppStorage("display_mode") private var displayModeRaw = DisplayModeSetting.auto.rawValue
    // 隐私设置（官方 App 同名项；无公开接口，本地保存生效）
    @AppStorage("privacy_home_visible") private var privacyHomeVisible = "所有人"
    @AppStorage("privacy_posts_visible") private var privacyPostsVisible = "所有人"
    @AppStorage("privacy_follow_visible") private var privacyFollowVisible = "所有人"
    @AppStorage("privacy_pm") private var privacyPM = "所有人"
    @AppStorage("privacy_invisible") private var privacyInvisible = false
    @State private var tagsCleared = false

    @State private var signature = Deps.shared.cookieStorage.replySignature
    @State private var signatureSaved = false
    @State private var cookieText = Deps.shared.cookieStorage.effectiveCookie
    @State private var cookieSaved = false
    @State private var updateMessage: String?
    @State private var checkingUpdate = false
    @State private var windowReset = false
    @State private var cacheSizeText = "计算中…"
    @State private var cacheCleared = false

    private var appVersion: String {
        Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0.0"
    }

    var body: some View {
        NavigationStack {
        VStack(spacing: 0) {
        SectionTopBar(title: "设置")
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                appearanceSection
                displaySection
                windowSection
                cacheSection
                privacySection
                signatureSection
                cookieSection
                aboutSection
            }
            .padding(20)
            .frame(maxWidth: 720, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .onChange(of: signature) { _, _ in signatureSaved = false }
        .onChange(of: cookieText) { _, _ in cookieSaved = false }
        // 别处登录/退出/换账号后，同步 Cookie 文本（自己刚保存的不覆盖）
        .onChange(of: session.uid) { _, _ in syncCookieText() }
        .onChange(of: session.isLoggedIn) { _, _ in syncCookieText() }
        .onAppear {
            syncCookieText()
            refreshCacheSize()
        }
        }
        }
    }

    private func syncCookieText() {
        let current = Deps.shared.cookieStorage.effectiveCookie
        if cookieText.trimmingCharacters(in: .whitespacesAndNewlines)
            != current {
            cookieText = current
        }
    }

    // MARK: 分组

    private var appearanceSection: some View {
        section("外观") {
            settingRow(icon: "circle.lefthalf.filled", color: .hupuRed,
                       title: "主题", subtitle: "跟随系统或固定浅色 / 深色") {
                segmented(selection: $appearanceRaw,
                          options: AppearanceSetting.allCases.map(\.rawValue))
            }
            rowDivider
            settingRow(icon: "moon.fill", color: .indigo,
                       title: "纯黑背景", subtitle: "深色下 AMOLED 省电") {
                Toggle("", isOn: $amoled)
                    .labelsHidden()
                    .toggleStyle(.switch)
                    .tint(.hupuRed)
            }
            rowDivider
            settingRow(icon: "textformat.size", color: .orange,
                       title: "显示字号", subtitle: "全局资讯与正文字号") {
                segmented(selection: $fontSizeRaw,
                          options: FontSizeSetting.allCases.map(\.rawValue))
            }
            // 实时预览：改档位后预览与各页面正文立即按系数缩放
            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 6) {
                    StatusBadge(text: "预览 · \(fontSizeRaw)", color: .hupuRed)
                    Spacer()
                }
                Text("Shams：迪温琴佐将在圣诞大战复出")
                    .scaledFont(15, weight: .semibold)
                    .lineLimit(1)
                Text("HupuHub 资讯标题与正文示例，调整字号后全页立即生效。123")
                    .scaledFont(13)
                    .foregroundStyle(.secondary)
                    .lineLimit(2)
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.secondary.opacity(0.05),
                        in: RoundedRectangle(cornerRadius: 10))
            .padding(.horizontal, 14)
            .padding(.bottom, 12)
        }
    }

    private var displaySection: some View {
        section("显示模式") {
            settingRow(icon: "rectangle.portrait.on.rectangle.portrait",
                       color: .blue,
                       title: "竖屏模式",
                       subtitle: "自动按窗口宽高检测；强制竖屏始终悬浮菜单，强制横屏始终显示侧边栏") {
                segmented(selection: $displayModeRaw,
                          options: DisplayModeSetting.allCases.map(\.rawValue))
            }
        }
    }

    private var windowSection: some View {
        section("窗口") {
            settingRow(icon: "macwindow", color: .teal,
                       title: "窗口大小记忆",
                       subtitle: "已开启：重启后恢复上次的大小和位置") {
                Button(windowReset ? "已重置 ✓" : "重置为默认大小") {
                    UserDefaults.standard.removeObject(
                        forKey: "HupuXMacMainWindowFrame")
                    UserDefaults.standard.removeObject(
                        forKey: "NSWindow Frame HupuXMacMainWindow")
                    // 直接把当前窗口摆回默认大小并居中，立即生效
                    // （setFrame 会触发记忆逻辑存下新 frame）
                    if let window = NSApp.keyWindow ?? NSApp.mainWindow
                        ?? NSApp.windows.first(where: { $0.isVisible }) {
                        var frame = window.frame
                        frame.size = WindowFrameMemory.defaultSize
                        if let screen = window.screen ?? NSScreen.main {
                            let visible = screen.visibleFrame
                            frame.origin = NSPoint(
                                x: visible.midX - frame.width / 2,
                                y: visible.midY - frame.height / 2)
                        }
                        window.setFrame(frame, display: true, animate: true)
                    }
                    windowReset = true
                }
                .buttonStyle(.bordered)
                .controlSize(.small)
            }
        }
    }

    /// 存储：图片缓存大小与一键清理（上限内存 64MB/磁盘 256MB）。
    private var cacheSection: some View {
        section("存储") {
            settingRow(icon: "photo.stack", color: .green,
                       title: "图片缓存",
                       subtitle: "当前占用 \(cacheSizeText) · 上限 256 MB，超限自动清理旧图") {
                Button(cacheCleared ? "已清理 ✓" : "一键清理") {
                    ImageCacheManager.clear {
                        cacheCleared = true
                        refreshCacheSize()
                    }
                }
                .buttonStyle(.bordered)
                .controlSize(.small)
            }
        }
    }

    private func refreshCacheSize() {
        cacheSizeText = ImageCacheManager.diskUsageText
    }

    /// 隐私设置：与官方 App「设置-隐私设置/通用设置」同名项。
    /// 虎扑未公开隐私设置接口，以下为本地保存（本机生效），
    /// 账号级同步请在官方 App 内设置。
    private var privacySection: some View {
        section("隐私") {
            settingRow(icon: "person.crop.circle", color: .purple,
                       title: "个人主页可见范围", subtitle: "本地保存") {
                segmented(selection: $privacyHomeVisible,
                          options: ["所有人", "仅关注", "仅自己"])
            }
            rowDivider
            settingRow(icon: "doc.text", color: .blue,
                       title: "我的帖子/回复可见", subtitle: "本地保存") {
                segmented(selection: $privacyPostsVisible,
                          options: ["所有人", "仅关注", "仅自己"])
            }
            rowDivider
            settingRow(icon: "person.2", color: .teal,
                       title: "关注/粉丝列表可见", subtitle: "本地保存") {
                segmented(selection: $privacyFollowVisible,
                          options: ["所有人", "仅关注", "仅自己"])
            }
            rowDivider
            settingRow(icon: "envelope", color: .orange,
                       title: "私信接收权限", subtitle: "本地保存") {
                segmented(selection: $privacyPM,
                          options: ["所有人", "仅关注", "不接收"])
            }
            rowDivider
            settingRow(icon: "eye.slash", color: .indigo,
                       title: "隐身模式", subtitle: "本地保存") {
                Toggle("", isOn: $privacyInvisible)
                    .labelsHidden().toggleStyle(.switch).tint(.hupuRed)
            }
            rowDivider
            settingRow(icon: "tag.slash", color: .gray,
                       title: "清除个性标签记录",
                       subtitle: "清除本机浏览历史与偏好记录") {
                Button(tagsCleared ? "已清除 ✓" : "清除") {
                    Session.shared.clearHistory()
                    tagsCleared = true
                }
                .buttonStyle(.bordered).controlSize(.small)
            }
            Text("说明：虎扑未公开隐私设置接口，以上选项保存在本机；账号级隐私（主页/私信/屏蔽等）同步请在官方 App「我的-设置-隐私设置」中设置。")
                .scaledFont(11)
                .foregroundStyle(.secondary)
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
        }
    }

    private var signatureSection: some View {
        section("回复签名") {
            VStack(alignment: .leading, spacing: 10) {
                TextEditor(text: $signature)
                    .scaledFont(13)
                    .frame(height: 64)
                    .padding(6)
                    .background(Color.secondary.opacity(0.05),
                                in: RoundedRectangle(cornerRadius: 10))
                    .overlay(RoundedRectangle(cornerRadius: 10)
                        .stroke(Color.secondary.opacity(0.15), lineWidth: 1))
                HStack {
                    Label("回复帖子时自动追加到末尾", systemImage: "signature")
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                    Spacer()
                    Button(signatureSaved ? "已保存 ✓" : "保存签名") {
                        Deps.shared.cookieStorage.replySignature = signature
                        signatureSaved = true
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.hupuRed)
                    .controlSize(.small)
                }
            }
            .padding(14)
        }
    }

    private var cookieSection: some View {
        section("登录 Cookie") {
            VStack(alignment: .leading, spacing: 10) {
                TextEditor(text: $cookieText)
                    .font(.body.monospaced())
                    .frame(height: 80)
                    .padding(6)
                    .background(Color.secondary.opacity(0.05),
                                in: RoundedRectangle(cornerRadius: 10))
                    .overlay(RoundedRectangle(cornerRadius: 10)
                        .stroke(Color.secondary.opacity(0.15), lineWidth: 1))
                HStack(spacing: 10) {
                    StatusBadge(text: session.isLoggedIn ? "已登录" : "未登录",
                                color: session.isLoggedIn ? .green : .secondary)
                    Spacer()
                    if session.isLoggedIn {
                        Button("退出登录", role: .destructive) {
                            session.logout()
                            cookieText = ""
                        }
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                    }
                    Button(cookieSaved ? "已保存 ✓" : "保存 Cookie") {
                        session.setCookie(
                            cookieText.trimmingCharacters(in: .whitespacesAndNewlines))
                        cookieSaved = true
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.hupuRed)
                    .controlSize(.small)
                }
            }
            .padding(14)
        }
    }

    private var aboutSection: some View {
        section("关于") {
            settingRow(icon: "sportscourt.fill", color: .hupuRed,
                       title: "HupuHub · macOS 原生版",
                       subtitle: "个人学习用途，数据来源于虎扑公开页面，请勿用于商业目的") {
                StatusBadge(text: "版本 \(appVersion)", color: .secondary)
            }
            rowDivider
            HStack(spacing: 10) {
                Button(checkingUpdate ? "检查中…" : "检查更新") {
                    Task { await checkUpdate() }
                }
                .buttonStyle(.borderedProminent)
                .tint(.hupuRed)
                .controlSize(.small)
                .disabled(checkingUpdate)
                if let updateMessage {
                    Text(updateMessage)
                        .scaledFont(12)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Spacer()
                Button("GitHub 仓库") {
                    if let url = URL(string: "https://github.com/pidanmax/HupuHub") {
                        NSWorkspace.shared.open(url)
                    }
                }
                .buttonStyle(.bordered)
                .controlSize(.small)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
        }
    }

    // MARK: 组件

    private func section<Content: View>(
        _ title: String,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionHeaderView(title: title)
            VStack(spacing: 0) { content() }
                .frame(maxWidth: .infinity, alignment: .leading)
                .cardStyle(cornerRadius: 14)
        }
    }

    private var rowDivider: some View {
        Divider().padding(.leading, 54)
    }

    private func settingRow<Trailing: View>(
        icon: String, color: Color, title: String, subtitle: String,
        @ViewBuilder trailing: () -> Trailing
    ) -> some View {
        HStack(alignment: .center, spacing: 12) {
            Image(systemName: icon)
                .scaledFont(13, weight: .semibold)
                .foregroundStyle(.white)
                .frame(width: 28, height: 28)
                .background(color, in: RoundedRectangle(cornerRadius: 7))
            VStack(alignment: .leading, spacing: 2) {
                Text(title).scaledFont(13, weight: .medium)
                if !subtitle.isEmpty {
                    Text(subtitle)
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            .frame(minWidth: 110, alignment: .leading)
            Spacer(minLength: 8)
            trailing()
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 11)
    }

    /// 统一分段选择器：选中虎扑红底白字，未选中浅灰底。
    private func segmented(selection: Binding<String>,
                           options: [String]) -> some View {
        HStack(spacing: 3) {
            ForEach(options, id: \.self) { option in
                let selected = selection.wrappedValue == option
                Button {
                    selection.wrappedValue = option
                } label: {
                    Text(option)
                        .scaledFont(12, weight: selected ? .semibold : .regular)
                        .foregroundStyle(selected ? .white : .primary)
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .frame(maxWidth: .infinity)
                        .background(selected ? Color.hupuRed : Color.clear,
                                    in: Capsule())
                        .contentShape(Capsule())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(3)
        .background(Color.secondary.opacity(0.10), in: Capsule())
        .frame(minWidth: 210, maxWidth: 320)
    }

    private func checkUpdate() async {
        checkingUpdate = true
        defer { checkingUpdate = false }
        let result = try? await Deps.shared.updateChecker.check(
            currentVersion: appVersion)
        guard let result else {
            updateMessage = "检查失败"
            return
        }
        if let error = result.error {
            updateMessage = "检查失败：\(error)"
        } else if result.hasUpdate {
            updateMessage = "有新版本 \(result.latest)"
            if let url = URL(string: result.releaseUrl) {
                NSWorkspace.shared.open(url)
            }
        } else {
            updateMessage = "已是最新版本"
        }
    }
}
