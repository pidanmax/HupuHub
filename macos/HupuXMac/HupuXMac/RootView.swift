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

    var tintColor: Color {
        switch self {
        case .home: return .hupuRed
        case .discover: return .blue
        case .score: return .orange
        case .search: return .teal
        case .profile: return .purple
        case .settings: return .gray
        }
    }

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
    @ObservedObject private var session = Session.shared
    @ObservedObject private var edgeSwipe = EdgeSwipeBackCoordinator.shared
    @State private var selection: MacSection? = .home
    /// 已访问过的板块常驻保活：首页/发现/评分是重页面，
    /// 每次切换销毁重建+图片重解码就是卡顿真凶。
    @State private var visited: Set<MacSection> = [.home]
    /// 竖屏（宽<高 或 宽<760）时收起侧边栏，改悬浮菜单。
    @State private var isPortrait = false
    @AppStorage("appearance") private var appearanceRaw = AppearanceSetting.system.rawValue
    @AppStorage("amoled_theme") private var amoled = false
    @AppStorage("font_size") private var fontSizeRaw = FontSizeSetting.standard.rawValue
    @AppStorage("display_mode") private var displayModeRaw = DisplayModeSetting.auto.rawValue
    /// 自动模式下按窗口尺寸检测到的竖屏状态
    @State private var autoPortrait = false

    var body: some View {
        GeometryReader { geo in
            let detected = geo.size.width < geo.size.height
                || geo.size.width < 760
            splitView
                // 源头禁用系统返回钮：各详情页顶栏组件统一携带
                // systemBackButtonHidden()，此处根层再声明一次
                .systemBackButtonHidden()
                .onAppear {
                    autoPortrait = detected
                    applyLayout(portrait: effectivePortrait(detected))
                }
                .onChange(of: detected) { _, newValue in
                    autoPortrait = newValue
                    applyLayout(portrait: effectivePortrait(newValue))
                }
                .onChange(of: displayModeRaw) { _, newValue in
                    applyLayout(portrait: effectivePortrait(autoPortrait))
                    resizeWindow(for: DisplayModeSetting(rawValue: newValue) ?? .auto)
                }
        }
        // ⌘1-6 切换六大板块（隐藏按钮承载快捷键，不占布局）
        .background {
            ForEach(Array(MacSection.allCases.enumerated()), id: \.offset) { index, section in
                Button("") { select(section) }
                    .keyboardShortcut(KeyEquivalent(Character("\(index + 1)")),
                                      modifiers: .command)
                    .opacity(0)
                    .frame(width: 0, height: 0)
                    .accessibilityHidden(true)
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
        // 自定义分栏而非 NavigationSplitView：后者会接管详情列导航栈，
        // 点进帖子后侧边栏切换板块内容不跟着换。
        HStack(spacing: 0) {
            if !isPortrait {
                sidebar
                    .frame(width: 180)
                    .background(Color.secondary.opacity(0.06))
                Divider()
            }
            // 板块切换瞬间干净替换：无过渡、无动画，
            // 标题栏不显示标题，左上角位置纹丝不动。
            detailView
                // 不生成系统返回钮，标题栏高度恒定；
                // 返回走页内小号按钮。
                .systemBackButtonHidden()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                // 竖屏悬浮菜单用 safeAreaInset 预留底部空间，
                // 详情页回复栏等底部栏被顶到菜单上方，不被遮挡。
                .safeAreaInset(edge: .bottom) {
                    if isPortrait { floatingMenu }
                }
                .background(Color(nsColor: .windowBackgroundColor))
                // 右滑返回提示：SwiftUI overlay 渲染，随手势进度
                // 右移/淡入；纯提示不拦截事件。
                .overlay(alignment: .leading) {
                    if let progress = edgeSwipe.hintProgress {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 20, weight: .bold))
                            .foregroundStyle(.white)
                            .frame(width: 44, height: 72)
                            .background(Color.hupuRed,
                                        in: RoundedRectangle(cornerRadius: 22))
                            .shadow(color: .black.opacity(0.35),
                                    radius: 8, y: 2)
                            .opacity(0.9 + progress * 0.1)
                            .offset(x: 10 + progress * 18)
                            .allowsHitTesting(false)
                    }
                }
        }
    }

    /// 侧边栏：顶部 App 标识、彩色图标板块行、底部登录状态/版本号。
    private var sidebar: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 8) {
                // 字标为白色，深浅模式都垫虎扑红圆角底才看得见
                Image("HupuWordmark")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 28, height: 28)
                    .padding(4)
                    .background(Color.hupuRed,
                                in: RoundedRectangle(cornerRadius: 9))
                VStack(alignment: .leading, spacing: 1) {
                    Text("HupuHub")
                        .scaledFont(15, weight: .heavy)
                        .lineLimit(1)
                    Text("macOS 原生版")
                        .scaledFont(10)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                .fixedSize(horizontal: true, vertical: false)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 12)
            // 头部与详情页顶栏同高，分隔线与顶行分隔线对齐
            .frame(height: TopBar.height)

            Divider()

            VStack(spacing: 4) {
                ForEach(MacSection.allCases) { section in
                    sidebarRow(section)
                }
            }
            .padding(.horizontal, 10)
            .padding(.top, 12)

            Spacer()

            Divider().padding(.horizontal, 14)
            sidebarFooter
                .padding(.horizontal, 14)
                .padding(.vertical, 12)
        }
        .frame(maxHeight: .infinity, alignment: .top)
    }

    private func sidebarRow(_ section: MacSection) -> some View {
        let selected = selection == section
        return Button {
            select(section)
        } label: {
            HStack(spacing: 11) {
                Image(systemName: section.systemImage)
                    .scaledFont(15, weight: selected ? .semibold : .regular)
                    .foregroundStyle(selected ? Color.hupuRed : .secondary)
                    .frame(width: 24, height: 24)
                Text(section.rawValue)
                    .scaledFont(14, weight: selected ? .bold : .medium)
                    .foregroundStyle(selected ? Color.primary : .secondary)
                Spacer()
                if section == .profile, session.unreadCount > 0 {
                    Text(session.unreadCount > 99 ? "99+" : "\(session.unreadCount)")
                        .scaledFont(11, weight: .bold)
                        .foregroundStyle(.white)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 2)
                        .background(Color.hupuRed, in: Capsule())
                }
                if selected {
                    RoundedRectangle(cornerRadius: 2)
                        .fill(Color.hupuRed)
                        .frame(width: 4, height: 18)
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .background {
                if selected {
                    RoundedRectangle(cornerRadius: 10)
                        .fill(Color.primary.opacity(0.06))
                }
            }
            .contentShape(RoundedRectangle(cornerRadius: 10))
        }
        .buttonStyle(.plain)
        .help(section.rawValue)
    }

    private var sidebarFooter: some View {
        HStack(spacing: 10) {
            Image(systemName: session.isLoggedIn
                  ? "person.crop.circle.fill" : "person.crop.circle")
                .scaledFont(26)
                .foregroundStyle(session.isLoggedIn
                                 ? Color.hupuRed : .secondary)
                .layoutPriority(1)
            VStack(alignment: .leading, spacing: 1) {
                Text(session.isLoggedIn ? "已登录" : "未登录")
                    .scaledFont(12, weight: .semibold)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
                Text(session.isLoggedIn
                     ? (session.unreadCount > 0
                        ? "\(session.unreadCount) 条未读消息" : "HupuHub")
                     : "点「我的」登录账号")
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
            }
            Spacer(minLength: 2)
            Text("v\(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0.0")")
                .scaledFont(10)
                .foregroundStyle(.secondary)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
                .fixedSize(horizontal: true, vertical: false)
                .layoutPriority(1)
        }
    }

    /// 六板块常驻 ZStack，只换显隐不重建：
    /// 切换零重拉数据、零图片重解码，滚动与导航状态保留。
    private var detailView: some View {
        ZStack {
            ForEach(MacSection.allCases) { section in
                if visited.contains(section) {
                    sectionView(section)
                        // 左边缘右滑返回只认正显示板块的详情页，
                        // 隐藏板块常驻的导航栈不被误退（见
                        // DesignSystem 的 EdgeSwipeBackCoordinator）
                        .environment(\.sectionIsActive,
                                     selection == section)
                        .opacity(selection == section ? 1 : 0)
                        .allowsHitTesting(selection == section)
                        .accessibilityHidden(selection != section)
                        // 隐藏板块整体禁用：⌘R 等快捷键与文本框焦点
                        // 不会被看不见的页面抢占（首页/评分都有 ⌘R）
                        .disabled(selection != section)
                }
            }
        }
    }

    /// 先把板块加入常驻集合再切换选中，避免首帧选中了
    /// 尚未插入 ZStack 的板块出现一帧空白。
    private func select(_ section: MacSection) {
        visited.insert(section)
        selection = section
    }

    @ViewBuilder
    private func sectionView(_ section: MacSection) -> some View {
        switch section {
        case .home: HomeView()
        case .discover: DiscoverView(isActive: selection == .discover)
        case .score: ScoreView()
        case .search: SearchView()
        case .profile: ProfileView()
        case .settings: SettingsView()
        }
    }

    /// 设置「显示模式」：强制竖/横屏覆盖自动检测。
    private func effectivePortrait(_ detected: Bool) -> Bool {
        switch DisplayModeSetting(rawValue: displayModeRaw) ?? .auto {
        case .auto: return detected
        case .portrait: return true
        case .landscape: return false
        }
    }

    /// 强制竖/横屏时把窗口本身也调成对应比例（保持左上角不动）。
    private func resizeWindow(for mode: DisplayModeSetting) {
        let target: NSSize?
        switch mode {
        case .portrait: target = NSSize(width: 500, height: 920)
        case .landscape: target = NSSize(width: 1180, height: 780)
        case .auto: target = nil
        }
        guard let target,
              let window = NSApp.keyWindow ?? NSApp.windows.first(where: { $0.isVisible })
        else { return }
        var frame = window.frame
        let top = frame.maxY
        frame.size = target
        frame.origin.y = top - target.height
        if let visible = window.screen?.visibleFrame {
            frame.size.width = min(frame.size.width, visible.width)
            frame.size.height = min(frame.size.height, visible.height)
            frame.origin.x = min(max(frame.origin.x, visible.minX),
                                 visible.maxX - frame.size.width)
            frame.origin.y = min(max(frame.origin.y, visible.minY),
                                 visible.maxY - frame.size.height)
        }
        window.setFrame(frame, display: true, animate: false)
    }

    private func applyLayout(portrait: Bool) {
        guard portrait != isPortrait else { return }
        isPortrait = portrait
    }

    /// 竖屏悬浮菜单栏：底部液态玻璃胶囊条，六大板块一键切换。
    private var floatingMenu: some View {
        HStack(spacing: 2) {
            ForEach(MacSection.allCases) { section in
                Button {
                    select(section)
                } label: {
                    VStack(spacing: 2) {
                        Image(systemName: section.systemImage)
                            .scaledFont(16,
                                        weight: selection == section
                                            ? .bold : .regular)
                        Text(section.rawValue)
                            .scaledFont(10,
                                        weight: selection == section
                                            ? .bold : .regular)
                    }
                    .overlay(alignment: .topTrailing) {
                        if section == .profile, session.unreadCount > 0 {
                            Text(session.unreadCount > 99
                                 ? "99+" : "\(session.unreadCount)")
                                .scaledFont(9, weight: .bold)
                                .foregroundStyle(.white)
                                .padding(.horizontal, 5)
                                .padding(.vertical, 1)
                                .background(Color.hupuRed, in: Capsule())
                                .offset(x: 8, y: -4)
                        }
                    }
                    .foregroundStyle(selection == section
                                     ? Color.hupuRed : Color.primary)
                    .frame(width: 56)
                    .padding(.vertical, 7)
                    .background {
                        if selection == section {
                            Capsule()
                                .fill(Color.hupuRed.opacity(0.14))
                        }
                    }
                    .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                .help(section.rawValue)
            }
        }
        .padding(5)
        .modifier(LiquidGlassCapsule())
        .padding(.bottom, 14)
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
    }
}

/// 液态玻璃胶囊：macOS 26 用系统 glassEffect，旧系统回退
/// 半透明毛玻璃 + 高光描边 + 柔和阴影。
struct LiquidGlassCapsule: ViewModifier {
    func body(content: Content) -> some View {
        if #available(macOS 26.0, *) {
            content
                .glassEffect(.regular, in: Capsule())
                .shadow(color: .black.opacity(0.15), radius: 6, y: 2)
        } else {
            content
                .background(.ultraThinMaterial, in: Capsule())
                .overlay(
                    Capsule().stroke(
                        LinearGradient(
                            colors: [.white.opacity(0.65),
                                     .white.opacity(0.12),
                                     .white.opacity(0.35)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing),
                        lineWidth: 1)
                )
                .shadow(color: .black.opacity(0.15), radius: 6, y: 2)
        }
    }
}
