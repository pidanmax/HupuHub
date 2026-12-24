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

// MARK: - 动效规范

/// 全软件统一动效：克制的短时长 easeOut / 轻弹簧。
/// 尊重系统「减少动态效果」：开启时页面切换退化为纯淡入、位移取消。
enum Motion {
    /// 板块/页面切换
    static let page = Animation.easeOut(duration: 0.22)
    /// 胶囊/标签选中、指示条滑动
    static let select = Animation.spring(response: 0.32, dampingFraction: 0.86)
    /// 按钮按压、星级等小反馈
    static let quick = Animation.easeOut(duration: 0.14)
    /// 卡片出现
    static let appear = Animation.easeOut(duration: 0.28)
    /// 横向拖动松手惯性
    static let fling = Animation.spring(response: 0.42, dampingFraction: 0.88)

    static func page(reduceMotion: Bool) -> Animation {
        reduceMotion ? .easeOut(duration: 0.12) : page
    }
}

/// 按钮按压反馈：轻微缩放 + 透明度，不改变布局与文字颜色。
struct PressableButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.975 : 1)
            .opacity(configuration.isPressed ? 0.82 : 1)
            .animation(Motion.quick, value: configuration.isPressed)
    }
}

/// 卡片出现：淡入 + 轻微上移；只对前若干张做交错延迟，
/// 滚动中后续卡片零延迟，避免列表滚动发飘。
private struct CardAppearModifier: ViewModifier {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let index: Int
    @State private var shown = false

    func body(content: Content) -> some View {
        content
            .opacity(shown ? 1 : 0)
            .offset(y: shown || reduceMotion ? 0 : 8)
            .onAppear {
                guard !shown else { return }
                let delay = reduceMotion ? 0
                    : Double(min(index, 8)) * 0.03
                withAnimation(Motion.appear.delay(delay)) { shown = true }
            }
    }
}

extension View {
    func cardAppear(index: Int = 0) -> some View {
        modifier(CardAppearModifier(index: index))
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
        AsyncImage(url: URL(string: urlString),
                   transaction: Transaction(animation: Motion.appear)) { phase in
            if let image = phase.image {
                image.resizable().scaledToFit()
                    .transition(.opacity)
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
                        .onEnded { value in
                            // 惯性：按预测终点继续滑一小段再停
                            let fling = value.predictedEndTranslation.width
                                - value.translation.width
                            let target = clamped(
                                dragOffset + fling * 0.55,
                                container: geo.size.width)
                            withAnimation(Motion.fling) {
                                dragOffset = target
                            }
                            dragBase = target
                            NSCursor.openHand.set()
                            // 松手后 300ms 内点击作废，防拖动误点
                            Task {
                                try? await Task.sleep(
                                    nanoseconds: 300_000_000)
                                isDragging = false
                                suppressTap = false
                            }
                        }
                )
                .onHover { hovering in
                    if hovering { NSCursor.openHand.push() }
                    else { NSCursor.pop() }
                }
        }
        .frame(height: contentHeight)
    }

    private func clamped(_ value: CGFloat, container: CGFloat) -> CGFloat {
        let minOffset = min(0, container - contentWidth)
        return min(0, max(minOffset, value))
    }
}


/// 加载骨架：三行灰条呼吸闪烁，比纯转圈更有「内容马上来」的感觉。
struct SkeletonRows: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var dim = false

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
                .opacity(dim ? 0.45 : 1)
            }
        }
        .onAppear {
            guard !reduceMotion else { return }
            withAnimation(.easeInOut(duration: 0.85)
                .repeatForever(autoreverses: true)) { dim = true }
        }
    }
}
