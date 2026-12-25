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
import Combine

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

/// 卡片配色：深色模式下 secondary 灰底几乎融进窗口背景，
/// 卡片边界看不见——深色改用白底低透明 + 更亮描边拉开对比，
/// 浅色保持原样。AMOLED 纯黑底下同样成立。
private struct CardStyleModifier: ViewModifier {
    @Environment(\.colorScheme) private var scheme
    var cornerRadius: CGFloat = 12
    var alternate = false

    func body(content: Content) -> some View {
        let dark = scheme == .dark
        let fill: Color = dark
            ? Color.white.opacity(alternate ? 0.10 : 0.065)
            : Color.secondary.opacity(alternate ? 0.10 : 0.045)
        let stroke: Color = dark
            ? Color.white.opacity(0.16)
            : Color.secondary.opacity(0.20)
        content
            .background(fill, in: RoundedRectangle(cornerRadius: cornerRadius))
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius)
                    .stroke(stroke, lineWidth: 1)
            )
    }
}

extension View {
    /// 统一卡片外观：浅灰底 + 细描边 + 圆角（深色自动提对比）。
    func cardStyle(cornerRadius: CGFloat = 12) -> some View {
        modifier(CardStyleModifier(cornerRadius: cornerRadius))
    }

    /// 资讯/帖子行卡片：明显分隔——浅底 + 描边 + 圆角，alternate 时底色略深。
    func feedCardStyle(alternate: Bool = false) -> some View {
        modifier(CardStyleModifier(alternate: alternate))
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
/// 同时是左边缘右滑返回的注册点：一切被 push 的详情页都带
/// 本按钮（直接用或经 DetailTopBar），板块根页没有，故根页
/// 右滑无动作、不会误退。见 EdgeSwipeBackCoordinator。
struct SmallBackButton: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.sectionIsActive) private var sectionIsActive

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
        .help("返回（Esc 或从左边缘右滑）")
        // 探针只占返回钮的 frame 提供窗口内坐标与生命周期，
        // hitTest 恒 nil，不拦截任何点击。
        .background(EdgeSwipeBackProbe(isActive: sectionIsActive) {
            dismiss()
        })
        .systemBackButtonHidden()
    }
}

// MARK: - 左边缘右滑返回

/// 当前板块是否正显示。六板块常驻 ZStack 只换显隐（RootView），
/// 隐藏板块的详情页仍活着，其返回钮必须靠此标记排除，
/// 否则右滑可能退掉看不见的那个栈。RootView 逐板块注入；
/// sheet 继承呈现页的值（恒为当前板块），默认值 true 兜底。
private struct SectionIsActiveKey: EnvironmentKey {
    static let defaultValue = true
}

extension EnvironmentValues {
    var sectionIsActive: Bool {
        get { self[SectionIsActiveKey.self] }
        set { self[SectionIsActiveKey.self] = newValue }
    }
}

/// 左边缘右滑返回协调器。
///
/// 为什么不用 SwiftUI DragGesture：各板块 NavigationStack 没有
/// path 绑定，RootView 无法程序化 pop；只有被 push 页内的
/// Environment dismiss 能退一页（与返回钮完全一致）。而顶栏
/// 组件的 frame 只覆盖顶部一条，挂手势只能在顶栏高度内触发。
/// 故由 SmallBackButton 把自己的 dismiss 注册到这里，协调器
/// 用一个本地事件监听统一识别手势，再调最上层注册者的
/// dismiss。注册顺序即 push 顺序，取序号最大者为栈顶；
/// 隐藏板块靠 sectionIsActive 排除，sheet 靠事件窗口匹配
/// 排除主窗口的注册者（sheet 内 push 的页则在 sheet 窗口内
/// 正常右滑返回，sheet 根页无返回钮、右滑不关 sheet）。
///
/// 保守原则：监听永不吞事件（原样返回），列表滚动、赛程条
/// 等横向拖动、文本选择照常；只有起始点落在详情列左边缘
/// 约 48pt 窄条内、方向以向右为主、位移过阈值才触发。
/// 赛程条等 DraggableHBar 都在板块根页（无注册者），不受影响；
/// 详情页内的横向 ScrollView 仅最左 48pt 起手会被右滑接管，
/// 与 iOS 边缘返回一致，其余区域照常横滚。
@MainActor
final class EdgeSwipeBackCoordinator: ObservableObject {
    static let shared = EdgeSwipeBackCoordinator()

    /// 右滑提示进度：nil 隐藏，0~1 随手势推进。
    /// 提示必须走 SwiftUI overlay 渲染（RootView 观察本值）：
    /// 此前把 NSView 胶囊 addSubview 到 window.contentView
    /// （NSHostingView），它不在 SwiftUI 渲染管线内，
    /// 三次实证手势触发返回却始终画不出胶囊。
    @Published private(set) var hintProgress: CGFloat?

    private struct Entry {
        weak var probe: NSView?
        var isActive: Bool
        /// 注册序号：同窗口同板块内最大者即导航栈顶。
        var sequence: Int
        var dismiss: () -> Void
    }

    private var entries: [ObjectIdentifier: Entry] = [:]
    private var nextSequence = 0
    private var monitor: Any?
    /// 触发后冷却：同一次滑动的余势/惯性不连退两页。
    private var lastTriggerAt = Date.distantPast

    // 触控板双指滚动累计（一次手势 phase 内）
    private var scrollTracking = false
    private var scrollAccumX: CGFloat = 0
    private var scrollAccumY: CGFloat = 0
    private var lastScrollAt = Date.distantPast

    // 鼠标左键拖拽
    private var dragStart: NSPoint?
    private weak var dragWindow: NSWindow?
    private var dragTriggered = false


    private init() {}

    func register(probe: NSView, isActive: Bool,
                  dismiss: @escaping () -> Void) {
        let key = ObjectIdentifier(probe)
        if var entry = entries[key] {
            entry.isActive = isActive
            entry.dismiss = dismiss
            entries[key] = entry
        } else {
            nextSequence += 1
            entries[key] = Entry(probe: probe, isActive: isActive,
                                 sequence: nextSequence, dismiss: dismiss)
        }
        installMonitorIfNeeded()
    }

    func unregister(probe: NSView) {
        entries[ObjectIdentifier(probe)] = nil
    }

    // MARK: 事件监听

    private func installMonitorIfNeeded() {
        guard monitor == nil else { return }
        monitor = NSEvent.addLocalMonitorForEvents(
            matching: [.scrollWheel, .leftMouseDown,
                       .leftMouseDragged, .leftMouseUp, .keyDown]
        ) { [weak self] event in
            // 本地监听恒在主线程派发；Esc 返回被消费时吞掉事件，
            // 免得系统再响一声或关掉 sheet。
            let consumed = MainActor.assumeIsolated {
                self?.handle(event) ?? false
            }
            return consumed ? nil : event
        }
    }

    /// 返回 true 表示事件已消费（仅 Esc 返回）。
    @discardableResult
    private func handle(_ event: NSEvent) -> Bool {
        switch event.type {
        case .scrollWheel:
            handleScroll(event)
        case .leftMouseDown:
            dragStart = nil
            dragWindow = nil
            dragTriggered = false
            guard isInContentArea(event), let window = event.window,
                  let entry = topEntry(for: window),
                  isInEdgeStrip(event.locationInWindow, entry: entry)
            else { return false }
            dragStart = event.locationInWindow
            dragWindow = window
            // 起手即显示提示：快速滑动时进度可能一帧跳过阈值，
            // 只在 dx>8 后显示会整段手势都看不到胶囊（实证）。
            updateHint(window: window, entry: entry, progress: 0)
        case .leftMouseDragged:
            guard let start = dragStart, !dragTriggered,
                  event.window === dragWindow else { return false }
            let dx = event.locationInWindow.x - start.x
            let dy = event.locationInWindow.y - start.y
            if dx >= 80, abs(dy) <= max(48, dx * 0.6) {
                dragTriggered = true
                hideHint()
                trigger(for: dragWindow)
            } else if dx < -24 || (abs(dy) > 72 && abs(dy) > abs(dx) * 2) {
                // 明显左拖/纵向拖（滚动、选文本）：放弃本次
                dragStart = nil
                hideHint()
            } else if let window = dragWindow,
                      let entry = topEntry(for: window) {
                updateHint(window: window, entry: entry,
                           progress: min(1, max(0, dx / 80)))
            }
        case .leftMouseUp:
            dragStart = nil
            dragWindow = nil
            dragTriggered = false
            hideHint()
        case .keyDown:
            // Esc 返回上一页（与返回钮/右滑同一 dismiss）。
            // 正在输入文本时 Esc 先让给输入框（取消编辑/关候选），
            // 不退页；根页无注册者，Esc 无动作不误退。
            guard event.keyCode == 53,
                  event.modifierFlags.intersection(
                      [.command, .option, .control]).isEmpty,
                  let window = event.window, window.isKeyWindow,
                  !(window.firstResponder is NSTextView)
            else { return false }
            return trigger(for: window)
        default:
            break
        }
        return false
    }

    /// 触控板双指右滑：光标须在左边缘窄条内起手。
    /// 只认精确滚动（触控板/Magic Mouse），普通滚轮横滚不参与，
    /// 鼠标用户走左键拖拽。惯性阶段（手指已离板）不累计，
    /// 免得退一页后动量把上一页也退掉。
    private func handleScroll(_ event: NSEvent) {
        guard event.momentumPhase.isEmpty else {
            scrollTracking = false
            hideHint()
            return
        }
        guard event.hasPreciseScrollingDeltas else { return }

        if event.phase.contains(.began) {
            beginScrollTracking(event)
        } else if event.phase.contains(.changed) {
            guard scrollTracking else { return }
            accumulateScroll(event)
        } else if event.phase.contains(.ended)
                    || event.phase.contains(.cancelled) {
            scrollTracking = false
            hideHint()
            return
        } else {
            // 无 phase 的精确滚动：以 0.6s 时间窗切分手势
            if !scrollTracking
                || Date().timeIntervalSince(lastScrollAt) > 0.6 {
                beginScrollTracking(event)
            } else {
                accumulateScroll(event)
            }
        }
        lastScrollAt = Date()

        guard scrollTracking else { return }
        if scrollAccumX >= 56,
           scrollAccumX > abs(scrollAccumY) * 1.5 {
            scrollTracking = false
            hideHint()
            trigger(for: event.window)
        } else if abs(scrollAccumY) > 40,
                  abs(scrollAccumY) > abs(scrollAccumX) * 2 {
            // 纵向滚动起手：放弃本次，免得中途横移误触发
            scrollTracking = false
            hideHint()
        } else if let window = event.window,
                  let entry = topEntry(for: window) {
            updateHint(window: window, entry: entry,
                       progress: min(1, max(0, scrollAccumX / 56)))
        }
    }

    private func beginScrollTracking(_ event: NSEvent) {
        scrollTracking = false
        scrollAccumX = 0
        scrollAccumY = 0
        guard isInContentArea(event), let window = event.window,
              let entry = topEntry(for: window),
              isInEdgeStrip(event.locationInWindow, entry: entry)
        else { return }
        scrollTracking = true
        accumulateScroll(event)
        updateHint(window: window, entry: entry, progress: 0)
    }

    private func accumulateScroll(_ event: NSEvent) {
        // 归一化为「手指右移为正」：自然滚动开时右移 deltaX 为正，
        // 关时为负，isDirectionInvertedFromDevice 正好区分。
        let sign: CGFloat = event.isDirectionInvertedFromDevice ? 1 : -1
        scrollAccumX += event.scrollingDeltaX * sign
        scrollAccumY += event.scrollingDeltaY * sign
    }

    // MARK: 触发与判定

    @discardableResult
    private func trigger(for window: NSWindow?) -> Bool {
        guard let window,
              Date().timeIntervalSince(lastTriggerAt) > 0.5,
              let entry = topEntry(for: window) else { return false }
        lastTriggerAt = Date()
        entry.dismiss()
        return true
    }

    /// 该窗口内当前可退的最上层注册者：板块正显示、探针仍在
    /// 该窗口且未被隐藏（导航栈下层页若被系统隐藏亦排除）。
    private func topEntry(for window: NSWindow) -> Entry? {
        entries = entries.filter { $0.value.probe != nil }
        return entries.values
            .filter { entry in
                entry.isActive
                    && entry.probe?.window === window
                    && !(entry.probe?.isHiddenOrHasHiddenAncestor ?? true)
            }
            .max { $0.sequence < $1.sequence }
    }

    /// 起始点是否在详情列左边缘窄条内。返回钮距详情列左缘
    /// 约 12pt（各页顶栏水平内边距），故以其窗口坐标 minX
    /// 为锚：[minX-16, minX+32] 即左缘起约 48pt，且不含
    /// 侧边栏区域；竖屏无侧边栏时即窗口左缘 0~48pt。
    /// 锚点每次现算，窗口缩放/横竖屏切换后自动跟随。
    private func isInEdgeStrip(_ location: NSPoint, entry: Entry) -> Bool {
        guard let probe = entry.probe else { return false }
        let buttonMinX = probe.convert(probe.bounds, to: nil).minX
        return location.x >= buttonMinX - 16
            && location.x <= buttonMinX + 32
    }

    /// 发布提示进度给 SwiftUI overlay（RootView 左边缘胶囊）。
    private func updateHint(window: NSWindow, entry: Entry,
                            progress: CGFloat) {
        hintProgress = min(1, max(0, progress))
    }

    private func hideHint(animated: Bool = true) {
        hintProgress = nil
    }

    /// 只认内容区内的手势：标题栏（红绿灯/拖窗区）不参与，
    /// 且窗口须为 key window，背景窗口上的滚动不退页。
    private func isInContentArea(_ event: NSEvent) -> Bool {
        guard let window = event.window, window.isKeyWindow,
              let content = window.contentView else { return false }
        return event.locationInWindow.y <= content.frame.maxY
    }
}

/// 返回钮背后的探针视图：提供窗口坐标与注册生命周期，
/// 本身透明且不拦截点击。
private final class EdgeSwipeBackProbeView: NSView {
    override func hitTest(_ point: NSPoint) -> NSView? { nil }
}

private struct EdgeSwipeBackProbe: NSViewRepresentable {
    let isActive: Bool
    let dismiss: () -> Void

    func makeNSView(context: Context) -> EdgeSwipeBackProbeView {
        let view = EdgeSwipeBackProbeView()
        EdgeSwipeBackCoordinator.shared.register(
            probe: view, isActive: isActive, dismiss: dismiss)
        return view
    }

    func updateNSView(_ nsView: EdgeSwipeBackProbeView, context: Context) {
        // 板块显隐切换、dismiss 变化都经此刷新注册信息，
        // 序号不变，栈顶判定不受影响。
        EdgeSwipeBackCoordinator.shared.register(
            probe: nsView, isActive: isActive, dismiss: dismiss)
    }

    static func dismantleNSView(_ nsView: EdgeSwipeBackProbeView,
                                coordinator: ()) {
        EdgeSwipeBackCoordinator.shared.unregister(probe: nsView)
    }

    /// 探针必须铺满返回钮 frame，边缘窄条以其 minX 为锚；
    /// 默认尺寸若为零并居中，锚点会右移半个按钮宽。
    func sizeThatFits(_ proposal: ProposedViewSize,
                      nsView: EdgeSwipeBackProbeView,
                      context: Context) -> CGSize {
        proposal.replacingUnspecifiedDimensions()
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

// MARK: - 图片预取

/// 图片预取：提前把图片字节拉进 URLCache，滚动/打开到时
/// AsyncImage 与正文 WebView 直接命中缓存，不再逐张等网络。
/// 克制约束：最多 4 路并发、低优先级、同一 URL 只请求一次；
/// 已在缓存里的不重复拉。无动画、无解码预热，纯字节预取。
@MainActor
enum ImagePrefetcher {
    private static var requested: Set<URL> = []
    private static var pending: [URL] = []
    private static var activeCount = 0
    private static let maxConcurrent = 4

    static func prefetch(urlStrings: [String]) {
        if requested.count > 800 { requested.removeAll() }
        for string in urlStrings {
            guard let url = URL(string: string),
                  url.scheme == "http" || url.scheme == "https",
                  requested.insert(url).inserted else { continue }
            let request = URLRequest(url: url)
            if URLCache.shared.cachedResponse(for: request) != nil {
                continue
            }
            pending.append(url)
        }
        pump()
    }

    private static func pump() {
        while activeCount < maxConcurrent, !pending.isEmpty {
            let url = pending.removeFirst()
            activeCount += 1
            var mutableRequest = URLRequest(url: url)
            mutableRequest.cachePolicy = .returnCacheDataElseLoad
            mutableRequest.timeoutInterval = 20
            let request = mutableRequest
            let task = URLSession.shared.dataTask(with: request) { data, response, _ in
                // CDN 常不带可缓存头，手动存入 URLCache，
                // 否则预取完 AsyncImage 仍会重新下载一遍。
                if let data, !data.isEmpty, let response,
                   (response as? HTTPURLResponse).map({ (200..<300).contains($0.statusCode) }) ?? false {
                    URLCache.shared.storeCachedResponse(
                        CachedURLResponse(response: response, data: data,
                                          storagePolicy: .allowed),
                        for: request)
                }
                Task { @MainActor in
                    activeCount -= 1
                    pump()
                }
            }
            task.priority = 0.25
            task.resume()
        }
    }
}

// MARK: - 首屏骨架屏

/// 首屏加载骨架：灰条占位卡片，替代转圈，布局与信息流卡片一致，
/// 数据到达后无跳动。静态占位不做呼吸动画（克制普通动画）。
struct SkeletonListView: View {
    var rows = 6
    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 10) {
                ForEach(0..<rows, id: \.self) { index in
                    VStack(alignment: .leading, spacing: 8) {
                        bar(width: index % 3 == 0 ? 320 : 420, height: 15)
                        bar(width: index % 2 == 0 ? 240 : 300, height: 13)
                        HStack(spacing: 10) {
                            bar(width: 56, height: 11)
                            bar(width: 72, height: 11)
                            bar(width: 48, height: 11)
                        }
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .feedCardStyle(alternate: index % 2 == 1)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
        }
        .scrollDisabled(true)
        .accessibilityLabel("加载中")
    }
    private func bar(width: CGFloat, height: CGFloat) -> some View {
        RoundedRectangle(cornerRadius: 4)
            .fill(Color.secondary.opacity(0.18))
            .frame(width: width, height: height)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}
