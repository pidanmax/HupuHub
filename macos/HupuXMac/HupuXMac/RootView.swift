//
//  RootView.swift
//  HupuXMac
//
//  macOS 侧边栏导航，对应 iOS 版底部 Tab：首页 / 发现 / 评分 / 搜索 / 我的。
//  各页面的完整移植进度见 macos/README.md 的对照表。
//

import SwiftUI

enum MacSection: String, CaseIterable, Identifiable {
    case home = "首页"
    case discover = "发现"
    case score = "评分"
    case search = "搜索"
    case profile = "我的"
    case settings = "设置"

    var id: String { rawValue }

    var systemImage: String {
        switch self {
        case .home: return "house"
        case .discover: return "square.grid.2x2"
        case .score: return "star"
        case .search: return "magnifyingglass"
        case .profile: return "person"
        case .settings: return "gearshape"
        }
    }
}

struct RootView: View {
    @State private var selection: MacSection? = .home
    @AppStorage("appearance") private var appearanceRaw = AppearanceSetting.system.rawValue
    @AppStorage("amoled_theme") private var amoled = false
    @AppStorage("font_size") private var fontSizeRaw = FontSizeSetting.standard.rawValue

    var body: some View {
        NavigationSplitView {
            List(MacSection.allCases, selection: $selection) { section in
                Label(section.rawValue, systemImage: section.systemImage)
                    .scaledFont(13)
                    .tag(section)
            }
            .navigationSplitViewColumnWidth(min: 180, ideal: 210, max: 260)
        } detail: {
            switch selection ?? .home {
            case .home:
                HomeView()
            case .discover:
                DiscoverView()
            case .score:
                ScoreView()
            case .search:
                SearchView()
            case .profile:
                ProfileView()
            case .settings:
                SettingsView()
            }
        }
        .frame(minWidth: WindowFrameMemory.minSize.width,
               minHeight: WindowFrameMemory.minSize.height)
        .preferredColorScheme(amoled ? .dark
                              : AppearanceSetting(rawValue: appearanceRaw)?.colorScheme)
        .dynamicTypeSize(FontSizeSetting(rawValue: fontSizeRaw)?.dynamicTypeSize
                         ?? .medium)
        // 真正生效的字号缩放：各页面 scaledFont 读取此系数
        .environment(\.fontScale,
                     FontSizeSetting(rawValue: fontSizeRaw)?.scale ?? 1)
    }
}

/// 尚未移植完成的页面占位。移植完成后逐个替换为真实页面，
/// 对照表在 macos/README.md，替换时同步更新。
struct PortingPlaceholderView: View {
    let section: MacSection
    let detail: String

    var body: some View {
        VStack(spacing: 14) {
            Image(systemName: section.systemImage)
                .scaledFont(44)
                .foregroundStyle(.secondary)
            Text("\(section.rawValue) · 移植中")
                .scaledFont(17, weight: .semibold)
            Text(detail)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
        }
        .padding(40)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .navigationTitle(section.rawValue)
    }
}
