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

struct SettingsView: View {
    @ObservedObject private var session = Session.shared
    @AppStorage("appearance") private var appearanceRaw = AppearanceSetting.system.rawValue
    @AppStorage("amoled_theme") private var amoled = false
    @AppStorage("font_size") private var fontSizeRaw = FontSizeSetting.standard.rawValue

    @State private var signature = Deps.shared.cookieStorage.replySignature
    @State private var signatureSaved = false
    @State private var cookieText = Deps.shared.cookieStorage.effectiveCookie
    @State private var cookieSaved = false
    @State private var updateMessage: String?
    @State private var checkingUpdate = false
    @State private var windowReset = false

    private var appVersion: String {
        Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.8.19"
    }

    var body: some View {
        Form {
            Section("外观") {
                Picker("主题", selection: $appearanceRaw) {
                    ForEach(AppearanceSetting.allCases) { item in
                        Text(item.rawValue).tag(item.rawValue)
                    }
                }
                .pickerStyle(.segmented)
                Toggle("纯黑背景（深色下 AMOLED 省电）", isOn: $amoled)
                Picker("显示字号", selection: $fontSizeRaw) {
                    ForEach(FontSizeSetting.allCases) { item in
                        Text(item.rawValue).tag(item.rawValue)
                    }
                }
                .pickerStyle(.segmented)
                // 实时预览：改档位后此行与各页面正文立即按系数缩放
                Text("字号预览：虎扑 X 资讯标题与正文示例 123")
                    .scaledFont(13, weight: .medium)
                    .foregroundStyle(.secondary)
            }

            Section("窗口") {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("窗口大小记忆")
                        Text("已开启：重启后恢复上次的大小和位置")
                            .scaledFont(11)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button(windowReset ? "已重置 ✓" : "重置为默认大小") {
                        UserDefaults.standard.removeObject(
                            forKey: "HupuXMacMainWindowFrame")
                        UserDefaults.standard.removeObject(
                            forKey: "NSWindow Frame HupuXMacMainWindow")
                        windowReset = true
                    }
                }
            }

            Section("回复签名") {
                TextEditor(text: $signature)
                    .scaledFont(13)
                    .frame(height: 64)
                HStack {
                    Text("回复帖子时自动追加到末尾")
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                    Spacer()
                    Button(signatureSaved ? "已保存 ✓" : "保存签名") {
                        Deps.shared.cookieStorage.replySignature = signature
                        signatureSaved = true
                    }
                }
            }

            Section("登录 Cookie") {
                TextEditor(text: $cookieText)
                    .font(.body.monospaced())
                    .frame(height: 80)
                HStack {
                    Text(session.isLoggedIn ? "当前已登录" : "当前未登录")
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                    Spacer()
                    if session.isLoggedIn {
                        Button("退出登录", role: .destructive) {
                            session.logout()
                            cookieText = ""
                        }
                    }
                    Button(cookieSaved ? "已保存 ✓" : "保存 Cookie") {
                        session.setCookie(
                            cookieText.trimmingCharacters(in: .whitespacesAndNewlines))
                        cookieSaved = true
                    }
                }
            }

            Section("关于") {
                HStack {
                    Text("虎扑 X · macOS 原生版")
                    Spacer()
                    Text("版本 \(appVersion)")
                        .foregroundStyle(.secondary)
                }
                HStack {
                    Button(checkingUpdate ? "检查中…" : "检查更新") {
                        Task { await checkUpdate() }
                    }
                    .disabled(checkingUpdate)
                    if let updateMessage {
                        Text(updateMessage)
                            .scaledFont(12)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button("GitHub 仓库") {
                        if let url = URL(string: "https://github.com/Mavskero/hupuX") {
                            NSWorkspace.shared.open(url)
                        }
                    }
                }
                Text("个人学习用途，数据来源于虎扑公开页面，请勿用于商业目的。")
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
            }
        }
        .formStyle(.grouped)
        .navigationTitle("设置")
        .onChange(of: signature) { _, _ in signatureSaved = false }
        .onChange(of: cookieText) { _, _ in cookieSaved = false }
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
