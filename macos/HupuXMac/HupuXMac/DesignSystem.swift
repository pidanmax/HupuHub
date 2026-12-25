//
//  DesignSystem.swift
//  HupuXMac
//
//  全局视觉规范：字号缩放（设置页「显示字号」真正生效）、
//  卡片背景/描边、状态徽标。macOS 的 dynamicTypeSize 对固定
//  字号几乎无效，所以正文/标题统一走 scaledFont 乘系数。
//

import SwiftUI
import AppKit

// MARK: - 字号缩放

private struct FontScaleKey: EnvironmentKey {
    static let defaultValue: CGFloat = 1
}

extension EnvironmentValues {
    var fontScale: CGFloat {
        get { self[FontScaleKey.self] }
        set { self[FontScaleKey.self] = newValue }
    }
}

extension FontSizeSetting {
    /// 设置页字号档位对应的缩放系数（标准 = 1）。
    var scale: CGFloat {
        switch self {
        case .small: return 0.9
        case .standard: return 1
        case .large: return 1.15
        case .extraLarge: return 1.3
        }
    }
}

/// 按基准字号 × 全局系数设置字体，设置页改档位后立即生效。
private struct ScaledFontModifier: ViewModifier {
    @Environment(\.fontScale) private var scale
    let baseSize: CGFloat
    var weight: Font.Weight = .regular
    var monospacedDigit = false

    func body(content: Content) -> some View {
        let font = Font.system(size: baseSize * scale, weight: weight)
        content.font(monospacedDigit ? font.monospacedDigit() : font)
    }
}

extension View {
    func scaledFont(_ baseSize: CGFloat,
                    weight: Font.Weight = .regular,
                    monospacedDigit: Bool = false) -> some View {
        modifier(ScaledFontModifier(baseSize: baseSize,
                                    weight: weight,
                                    monospacedDigit: monospacedDigit))
    }
}

// MARK: - 卡片与徽标

extension View {
    /// 统一卡片外观：浅灰底 + 细描边 + 圆角。
    func cardStyle(cornerRadius: CGFloat = 12) -> some View {
        self
            .background(Color.secondary.opacity(0.06),
                        in: RoundedRectangle(cornerRadius: cornerRadius))
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius)
                    .stroke(Color.secondary.opacity(0.12), lineWidth: 1)
            )
    }
}

extension View {
    /// 资讯/帖子行卡片：明显分隔——浅底 + 描边 + 圆角，alternate 时底色略深。
    func feedCardStyle(alternate: Bool = false) -> some View {
        self
            .background(alternate
                        ? Color.secondary.opacity(0.10)
                        : Color.secondary.opacity(0.045),
                        in: RoundedRectangle(cornerRadius: 12))
            .overlay(
                RoundedRectangle(cornerRadius: 12)
                    .stroke(Color.secondary.opacity(0.20), lineWidth: 1)
            )
    }

    /// 资讯/帖子列表行：隐藏系统细分隔线，靠卡片本身分隔，行间留白。
    func feedListRow() -> some View {
        self
            .listRowSeparator(.hidden)
            .listRowInsets(EdgeInsets(top: 5, leading: 14,
                                      bottom: 5, trailing: 14))
            .listRowBackground(Color.clear)
    }
}

/// 小号状态徽标（进行中红、已结束灰、未开始蓝）。
struct StatusBadge: View {
    let text: String
    var color: Color = .secondary

    var body: some View {
        Text(text)
            .scaledFont(11, weight: .semibold)
            .foregroundStyle(color)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(color.opacity(0.12), in: Capsule())
            .lineLimit(1)
    }
}

/// 队标/头像小图，加载失败显示占位底色。
struct RemoteLogoView: View {
    let urlString: String
    var size: CGFloat = 26
    var cornerRadius: CGFloat = 6

    var body: some View {
        AsyncImage(url: URL(string: urlString)) { phase in
            if let image = phase.image {
                image.resizable().scaledToFit()
            } else {
                Color.secondary.opacity(0.12)
            }
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: cornerRadius))
    }
}

// MARK: - 官方风格组件

extension Color {
    /// 虎扑红
    static let hupuRed = Color(red: 0.918, green: 0.055, blue: 0.125)
}

/// 区块标题：左侧红竖条 + 粗体标题（官方 App 风格）。
struct SectionHeaderView: View {
    let title: String
    var subtitle: String = ""

    var body: some View {
        HStack(spacing: 8) {
            RoundedRectangle(cornerRadius: 2)
                .fill(Color.hupuRed)
                .frame(width: 4, height: 16)
            Text(title).scaledFont(15, weight: .bold)
            if !subtitle.isEmpty {
                Text(subtitle)
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
            }
            Spacer()
        }
    }
}

/// 详情页统一兜底：加载中 / 出错重试，绝不纯空白。
struct LoadingErrorView: View {
    var error: String? = nil
    var retry: (() -> Void)? = nil

    var body: some View {
        VStack(spacing: 12) {
            if let error {
                Image(systemName: "exclamationmark.triangle")
                    .scaledFont(26)
                    .foregroundStyle(.secondary)
                Text(error)
                    .scaledFont(13)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                if let retry {
                    Button("重试", action: retry)
                        .buttonStyle(.borderedProminent)
                        .tint(.hupuRed)
                }
            } else {
                ProgressView()
                Text("加载中…")
                    .scaledFont(12)
                    .foregroundStyle(.secondary)
                SkeletonRows()
                    .frame(maxWidth: 560)
            }
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .systemBackButtonHidden()
    }
}

/// 滑到底自动加载更多：哨兵行进入视口（含下方 200pt 预加载区）就触发，
/// 无需点击。用实际位置判断而非 onAppear，因为普通 VStack 里的
/// onAppear 在页面打开时就会触发（哪怕还在屏幕外）。
/// 加载中不重复触发（各 store 的 loadMore 也有防重入 guard）；
/// 加载后新内容把哨兵顶下去，位置变化会再次判断，仍在视口内则继续加载；
/// 加载失败哨兵不动、不自动重试，继续下滑即可重新触发。
struct LoadMoreSentinel: View {
    let isLoading: Bool
    let action: () -> Void

    var body: some View {
        HStack(spacing: 8) {
            ProgressView()
                .controlSize(.small)
            Text("加载中…")
                .scaledFont(12)
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
        .background(GeometryReader { geo in
            Color.clear
                .onAppear { check(geo.frame(in: .global).minY) }
                .onChange(of: geo.frame(in: .global).minY) { _, y in
                    check(y)
                }
        })
    }

    private func check(_ minY: CGFloat) {
        guard !isLoading else { return }
        let viewport = NSApp.keyWindow?.contentView?.bounds.height
            ?? NSScreen.main?.frame.height
            ?? 900
        if minY < viewport + 200 {
            action()
        }
    }
}

/// 双击「当前已选中」标签检测：两次点击都落在已选中标签上、
/// 且间隔不超过系统双击间隔才算双击。点未选中标签（切换）
/// 不计为第一击，快速连点切换不会误触发刷新；拖动防误点
/// 仍由 DraggableHBar 的 suppressTap 在按钮 action 里拦截，
/// 被抑制的点击根本进不到这里。
struct CurrentTabDoubleTap {
    private var lastId: String?
    private var lastTime = Date.distantPast

    mutating func register(id: String, isCurrent: Bool) -> Bool {
        guard isCurrent else {
            lastId = nil
            return false
        }
        let now = Date()
        if lastId == id,
           now.timeIntervalSince(lastTime) <= NSEvent.doubleClickInterval {
            lastId = nil
            return true
        }
        lastId = id
        lastTime = now
        return false
    }
}

/// 双击当前标签后回顶部：token 变化时滚到列表内 id=anchorID
/// 的顶部锚点。动画克制，0.2s easeOut。
private struct ScrollToTopModifier: ViewModifier {
    let token: Int
    let anchorID: String

    func body(content: Content) -> some View {
        ScrollViewReader { proxy in
            content.onChange(of: token) { _, _ in
                withAnimation(.easeOut(duration: 0.2)) {
                    proxy.scrollTo(anchorID, anchor: .top)
                }
            }
        }
    }
}

extension View {
    func scrollToTopOnTokenChange(_ token: Int,
                                  anchorID: String) -> some View {
        modifier(ScrollToTopModifier(token: token, anchorID: anchorID))
    }
}

/// 横向拖动条（复制首页赛程条模式）：无滚动条、按住左键拖动、
/// 拖动防误点。content 闭包参数为当前是否应抑制点击，
/// 内部按钮 action 里 guard !suppress 即可。
/// GeometryReader 限宽，内容理想宽度不会撑爆父布局。
struct DraggableHBar<Content: View>: View {
    @ViewBuilder var content: (Bool) -> Content

    @State private var dragOffset: CGFloat = 0
    @State private var dragBase: CGFloat = 0
    @State private var isDragging = false
    @State private var suppressTap = false
    @State private var contentWidth: CGFloat = 0
    @State private var contentHeight: CGFloat = 44
    @State private var isHovering = false

    var body: some View {
        GeometryReader { geo in
            HStack(spacing: 0) { content(isDragging || suppressTap) }
                .fixedSize(horizontal: true, vertical: false)
                .background(GeometryReader { inner in
                    Color.clear
                        .onAppear {
                            contentWidth = inner.size.width
                            contentHeight = inner.size.height
                        }
                        .onChange(of: inner.size.width) { _, w in
                            contentWidth = w
                            dragOffset = clamped(dragOffset,
                                                 container: geo.size.width)
                            dragBase = dragOffset
                        }
                        .onChange(of: inner.size.height) { _, h in
                            contentHeight = h
                        }
                })
                .offset(x: dragOffset)
                .frame(width: geo.size.width, height: contentHeight,
                       alignment: .leading)
                .clipped()
                .contentShape(Rectangle())
                .simultaneousGesture(
                    DragGesture(minimumDistance: 4)
                        .onChanged { value in
                            isDragging = true
                            suppressTap = true
                            NSCursor.closedHand.set()
                            dragOffset = clamped(
                                dragBase + value.translation.width,
                                container: geo.size.width)
                        }
                        .onEnded { _ in
                            // 普通拖动跟手，松手即停，无惯性动画
                            dragBase = dragOffset
                            NSCursor.openHand.set()
                            Task {
                                try? await Task.sleep(
                                    nanoseconds: 300_000_000)
                                isDragging = false
                                suppressTap = false
                            }
                        }
                )
                .onHover { hovering in
                    isHovering = hovering
                    if hovering { NSCursor.openHand.push() }
                    else { NSCursor.pop() }
                }
        }
        .frame(height: contentHeight)
        .onDisappear {
            // 悬停/拖动中被切走时复位光标，避免手型光标残留到其他页面
            if isHovering {
                NSCursor.pop()
                isHovering = false
            }
            NSCursor.arrow.set()
        }
    }

    private func clamped(_ value: CGFloat, container: CGFloat) -> CGFloat {
        let minOffset = min(0, container - contentWidth)
        return min(0, max(minOffset, value))
    }
}


/// 加载骨架：三行静态灰条占位，无闪烁动画。
struct SkeletonRows: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            ForEach(0..<3, id: \.self) { row in
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 8) {
                        RoundedRectangle(cornerRadius: 5)
                            .fill(Color.secondary.opacity(0.16))
                            .frame(height: 14)
                        RoundedRectangle(cornerRadius: 5)
                            .fill(Color.secondary.opacity(0.11))
                            .frame(width: 180, height: 11)
                    }
                    Spacer()
                    RoundedRectangle(cornerRadius: 10)
                        .fill(Color.secondary.opacity(0.13))
                        .frame(width: 112, height: 62)
                }
                .padding(14)
                .cardStyle()
            }
        }
    }
}

// MARK: - 统一顶栏（高度固定，进出页面不跳）

extension View {
    /// 源头禁用系统返回钮。
    ///
    /// 根因：NavigationStack push 详情页时，SwiftUI 会自动往窗口
    /// 工具栏里生成系统返回钮。我们只有页内小返回钮、从未在源头
    /// 禁用它，之前靠隐藏/摘除工具栏压制：push 瞬间工具栏先绘制
    /// 一帧才被藏掉，红绿灯旁就闪一下，还引发 NSToolbar 插入崩溃
    /// 与顶部空白条。正确做法是在被 push 的视图上声明不要系统
    /// 返回钮，SwiftUI 根本不生成它，无需任何窗口层拦截。
    /// 本修饰由 DetailTopBar / SmallBackButton / topBarRow 统一
    /// 携带，一切被 push 的详情页都带顶栏，故一处生效全覆盖。
    /// （navigationBarBackButtonHidden macOS 10.15+ 可用，
    /// 部署目标 macOS 14；不要用 .toolbar(.hidden, for:
    /// .windowToolbar)，它只藏内容、空工具栏高度还在。）
    func systemBackButtonHidden() -> some View {
        navigationBarBackButtonHidden(true)
    }
}

/// 全软件顶栏统一高度：列表页频道/标签行与详情页返回行同高。
enum TopBar {
    static let height: CGFloat = 44
}

extension View {
    /// 顶行固定为统一顶栏高度。
    func topBarRow() -> some View {
        frame(height: TopBar.height)
            .systemBackButtonHidden()
    }
}

/// 小号返回按钮：chevron +「返回」，替代系统巨大圆形返回钮。
struct SmallBackButton: View {
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        Button { dismiss() } label: {
            HStack(spacing: 2) {
                Image(systemName: "chevron.left")
                    .scaledFont(12, weight: .semibold)
                Text("返回")
                    .scaledFont(13, weight: .medium)
            }
            .foregroundStyle(Color.hupuRed)
            .frame(height: 28)
            .padding(.horizontal, 8)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .help("返回")
        .systemBackButtonHidden()
    }
}

/// 详情页统一顶栏：小返回钮 + 标题 + 右侧操作，固定 44 高 + 分隔线。
struct DetailTopBar<Trailing: View>: View {
    var title: String = ""
    var showsBackButton = true
    @ViewBuilder var trailing: () -> Trailing

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                if showsBackButton { SmallBackButton() }
                if !title.isEmpty {
                    Text(title)
                        .scaledFont(14, weight: .semibold)
                        .lineLimit(1)
                }
                Spacer()
                trailing()
            }
            .padding(.horizontal, 12)
            .frame(height: TopBar.height)
            Divider()
        }
        .background(Color(nsColor: .windowBackgroundColor))
        .systemBackButtonHidden()
    }
}

extension DetailTopBar where Trailing == EmptyView {
    init(title: String = "", showsBackButton: Bool = true) {
        self.init(title: title, showsBackButton: showsBackButton) {
            EmptyView()
        }
    }
}

/// 板块根页统一顶栏：标题行固定 44 高，与详情页顶栏同高。
struct SectionTopBar: View {
    let title: String

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text(title)
                    .scaledFont(15, weight: .bold)
                Spacer()
            }
            .padding(.horizontal, 16)
            .frame(height: TopBar.height)
            Divider()
        }
        .background(Color(nsColor: .windowBackgroundColor))
        .systemBackButtonHidden()
    }
}
