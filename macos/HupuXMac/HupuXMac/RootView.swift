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
    /// 竖屏（宽<高 或 宽<760）时收起侧边栏，改悬浮菜单。
    @State private var isPortrait = false
    @State private var showFloatingMenu = false
    @State private var columnVisibility: NavigationSplitViewVisibility = .all
    @AppStorage("appearance") private var appearanceRaw = AppearanceSetting.system.rawValue
    @AppStorage("amoled_theme") private var amoled = false
    @AppStorage("font_size") private var fontSizeRaw = FontSizeSetting.standard.rawValue

    var body: some View {
        GeometryReader { geo in
            let portrait = geo.size.width < geo.size.height
                || geo.size.width < 760
            splitView
                .onAppear { applyLayout(portrait: portrait) }
                .onChange(of: portrait) { _, newValue in
                    applyLayout(portrait: newValue)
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

    /// 同一个 NavigationSplitView 只切换栏可见性，竖/横屏切换
    /// 不重建详情页，各板块导航栈与滚动状态保持不变。
    private var splitView: some View {
        NavigationSplitView(columnVisibility: $columnVisibility) {
            List(MacSection.allCases, selection: $selection) { section in
                Label(section.rawValue, systemImage: section.systemImage)
                    .scaledFont(14)
                    .tag(section)
            }
            .navigationSplitViewColumnWidth(min: 180, ideal: 210, max: 260)
        } detail: {
            detailView
                .overlay(alignment: .topLeading) {
                    if isPortrait { floatingMenu }
                }
        }
    }

    @ViewBuilder
    private var detailView: some View {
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

    private func applyLayout(portrait: Bool) {
        guard portrait != isPortrait
                || (portrait && columnVisibility != .detailOnly)
                || (!portrait && columnVisibility != .all) else { return }
        isPortrait = portrait
        withAnimation(.easeInOut(duration: 0.22)) {
            columnVisibility = portrait ? .detailOnly : .all
            if !portrait { showFloatingMenu = false }
        }
    }

    /// 竖屏悬浮菜单：左上角悬浮按钮，点开板块面板，选中即切换并收起。
    private var floatingMenu: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button {
                withAnimation(.easeInOut(duration: 0.18)) {
                    showFloatingMenu.toggle()
                }
            } label: {
                HStack(spacing: 7) {
                    Image(systemName: showFloatingMenu ? "xmark" : "line.3.horizontal")
                        .scaledFont(14, weight: .bold)
                    Text((selection ?? .home).rawValue)
                        .scaledFont(14, weight: .semibold)
                }
                .foregroundStyle(.white)
                .padding(.horizontal, 14)
                .padding(.vertical, 9)
                .background(Color.hupuRed, in: Capsule())
                .shadow(color: .black.opacity(0.22), radius: 8, y: 3)
                .contentShape(Capsule())
            }
            .buttonStyle(.plain)
            .help("切换板块")

            if showFloatingMenu {
                VStack(alignment: .leading, spacing: 2) {
                    ForEach(MacSection.allCases) { section in
                        Button {
                            selection = section
                            withAnimation(.easeInOut(duration: 0.18)) {
                                showFloatingMenu = false
                            }
                        } label: {
                            HStack(spacing: 10) {
                                Image(systemName: section.systemImage)
                                    .frame(width: 20)
                                Text(section.rawValue)
                                    .scaledFont(15,
                                                weight: selection == section
                                                    ? .bold : .regular)
                                Spacer(minLength: 12)
                                if selection == section {
                                    Image(systemName: "checkmark")
                                        .scaledFont(12, weight: .bold)
                                }
                            }
                            .foregroundStyle(selection == section
                                             ? Color.hupuRed : Color.primary)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 10)
                            .frame(width: 190, alignment: .leading)
                            .background(selection == section
                                        ? Color.hupuRed.opacity(0.10)
                                        : Color.clear,
                                        in: RoundedRectangle(cornerRadius: 10))
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(6)
                .background(.regularMaterial,
                            in: RoundedRectangle(cornerRadius: 16))
                .overlay(
                    RoundedRectangle(cornerRadius: 16)
                        .stroke(Color.secondary.opacity(0.18), lineWidth: 1)
                )
                .shadow(color: .black.opacity(0.20), radius: 14, y: 5)
                .transition(.opacity.combined(with: .move(edge: .top)))
            }
        }
        .padding(.leading, 14)
        .padding(.top, 52)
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
