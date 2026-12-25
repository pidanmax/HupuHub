//
//  WindowFrameMemory.swift
//  HupuXMac
//
//  窗口大小 / 位置记忆：拖多大、放哪，退出重启后还是那样，不回默认大小。
//
//  实现要点（双保险，避免 SwiftUI 在启动时把窗口重置成 defaultSize）：
//  1. NSWindow.setFrameAutosaveName —— AppKit 原生持久化，系统负责存/恢复。
//  2. 自己在 UserDefaults 里再存一份 frame 字符串：resize / move / close /
//     退出时落盘；窗口挂载时若发现当前 frame 不是上次的，就显式 setFrame 恢复。
//     恢复前校验 frame 是否还落在某块屏幕的可视区域内（外接显示器拔掉后
//     窗口不能跑到屏幕外），不合法才回退到居中的默认大小。
//

import AppKit
import SwiftUI

@MainActor
final class WindowFrameMemory: NSObject, NSWindowDelegate {
    static let shared = WindowFrameMemory()

    /// 首次启动（没有任何记录时）的默认大小。之后一律以用户上次的 frame 为准。
    static let defaultSize = NSSize(width: 1180, height: 780)
    // 最小宽 420：允许把窗口拉成竖屏（宽<760 触发悬浮菜单模式）
    static let minSize = NSSize(width: 420, height: 520)

    private static let autosaveName = "HupuXMacMainWindow"
    private static let defaultsKey = "HupuXMacMainWindowFrame"

    private weak var window: NSWindow?
    private var isRestoring = false

    // 同步拦截 SwiftUI 注入的系统工具栏（导航返回钮）：
    // 事后在 windowDidUpdate 里摘 toolbar 晚一帧，push 瞬间返回钮
    // 会在红绿灯旁闪一下。改为在赋值/变可见/加 item 的当下同步隐藏，
    // 赶在布局与绘制之前，返回钮永远不露脸；也不摘除 toolbar，
    // 避免 SwiftUI 往已摘除的 toolbar 里插 item 时崩溃。
    private var toolbarObservation: NSKeyValueObservation?
    private var toolbarVisibilityObservation: NSKeyValueObservation?
    private weak var observedToolbar: NSToolbar?
    private var toolbarItemObservers: [NSObjectProtocol] = []
    private var isSuppressingToolbar = false

    /// 把记忆逻辑挂到主窗口上。可重复调用（SwiftUI 视图更新时会多次触发）：
    /// 标题栏外观每次都重申（防 SwiftUI 导航时把工具栏加回来），
    /// frame 恢复只在首次挂载时做。
    func attach(to window: NSWindow) {
        let isFirstAttach = self.window !== window
        self.window = window

        window.minSize = Self.minSize
        if isFirstAttach {
            installToolbarInterception(on: window)
        }
        applyTitleBarChrome(to: window)
        guard isFirstAttach else { return }
        window.isRestorable = true
        window.identifier = NSUserInterfaceItemIdentifier(Self.autosaveName)
        // AppKit 原生 frame 持久化：之后每次 resize/move 系统都会自动保存。
        window.setFrameAutosaveName(Self.autosaveName)
        window.delegate = self

        restoreFrame(of: window)
    }

    /// 标准高度标题栏：系统工具栏保持隐藏（不留空白条，
    /// 系统返回钮不露脸，返回走页内小号按钮），
    /// 红绿灯左上角正常显示可点，只隐藏标题文字。
    private func applyTitleBarChrome(to window: NSWindow) {
        window.styleMask.remove(.fullSizeContentView)
        window.titlebarAppearsTransparent = false
        window.toolbarStyle = .unifiedCompact
        suppressToolbar(of: window)
        window.titleVisibility = .hidden
        window.title = ""
        for button in [NSWindow.ButtonType.closeButton,
                       .miniaturizeButton, .zoomButton] {
            window.standardWindowButton(button)?.isHidden = false
        }
    }

    /// 同步隐藏窗口当前的系统工具栏。不可见的 toolbar 不占标题栏高度，
    /// 插进来的系统返回钮也不会被绘制。关闭配置自动保存，
    /// 避免旧的 toolbar 配置恢复时在插入 item 处崩溃。
    private func suppressToolbar(of window: NSWindow) {
        guard let toolbar = window.toolbar else { return }
        suppress(toolbar)
        observeVisibility(of: toolbar)
    }

    private func suppress(_ toolbar: NSToolbar) {
        guard !isSuppressingToolbar else { return }
        isSuppressingToolbar = true
        toolbar.autosavesConfiguration = false
        toolbar.allowsUserCustomization = false
        if toolbar.isVisible {
            toolbar.isVisible = false
        }
        isSuppressingToolbar = false
    }

    /// 三路同步拦截，全部赶在绘制前：
    /// 1. KVO 盯 window.toolbar：SwiftUI 一装上工具栏就隐藏；
    /// 2. KVO 盯 toolbar.isVisible：SwiftUI 一把它设为可见就改回隐藏；
    /// 3. willAddItem/didAddItem 通知：返回钮加入当下再隐藏一次。
    /// 通知不指定 object，弹窗窗口的工具栏同样拦截。
    private func installToolbarInterception(on window: NSWindow) {
        toolbarObservation = window.observe(\.toolbar, options: [.new]) { [weak self] window, _ in
            MainActor.assumeIsolated {
                self?.suppressToolbar(of: window)
            }
        }
        for name in [NSToolbar.willAddItemNotification,
                     NSToolbar.didAddItemNotification] {
            let observer = NotificationCenter.default.addObserver(
                forName: name, object: nil, queue: nil
            ) { [weak self] notification in
                guard let toolbar = notification.object as? NSToolbar else { return }
                MainActor.assumeIsolated {
                    self?.suppress(toolbar)
                    self?.observeVisibility(of: toolbar)
                }
            }
            toolbarItemObservers.append(observer)
        }
    }

    private func observeVisibility(of toolbar: NSToolbar) {
        guard observedToolbar !== toolbar else { return }
        observedToolbar = toolbar
        toolbarVisibilityObservation = toolbar.observe(\.isVisible, options: [.new]) { [weak self] toolbar, _ in
            MainActor.assumeIsolated {
                self?.suppress(toolbar)
            }
        }
    }

    /// 退出前再落一次盘，防止最后一次调整没被系统记下。
    func saveNow() {
        guard let window else { return }
        save(frame: window.frame)
    }

    // MARK: - 恢复 / 保存

    private func restoreFrame(of window: NSWindow) {
        if let saved = Self.savedFrame(), Self.isUsable(saved) {
            // SwiftUI 可能已经按 defaultSize 把窗口摆好了；只要和上次不一致就纠正。
            if window.frame != saved {
                isRestoring = true
                window.setFrame(saved, display: true)
                isRestoring = false
            }
            return
        }
        // 没有记录（首次启动）或记录已失效（显示器变了）：居中默认大小，
        // 并立刻存下来，下次启动就走上面的恢复路径。
        var frame = window.frame
        frame.size = Self.defaultSize
        if let screen = window.screen ?? NSScreen.main {
            let visible = screen.visibleFrame
            frame.origin = NSPoint(
                x: visible.midX - frame.width / 2,
                y: visible.midY - frame.height / 2
            )
        }
        isRestoring = true
        window.setFrame(frame, display: true)
        isRestoring = false
        save(frame: frame)
    }

    private func save(frame: NSRect) {
        guard !isRestoring, frame.width >= Self.minSize.width,
              frame.height >= Self.minSize.height else { return }
        UserDefaults.standard.set(NSStringFromRect(frame), forKey: Self.defaultsKey)
    }

    private static func savedFrame() -> NSRect? {
        guard let string = UserDefaults.standard.string(forKey: defaultsKey) else { return nil }
        let rect = NSRectFromString(string)
        return rect == .zero ? nil : rect
    }

    /// frame 必须和某块屏幕的可视区域有足够重叠，否则视为失效。
    private static func isUsable(_ frame: NSRect) -> Bool {
        guard frame.width >= minSize.width, frame.height >= minSize.height else { return false }
        return NSScreen.screens.contains { screen in
            let overlap = screen.visibleFrame.intersection(frame)
            return overlap.width >= 200 && overlap.height >= 120
        }
    }

    // MARK: - NSWindowDelegate

    /// 兜底：同步拦截若有漏网，工具栏一旦可见就立刻隐藏，
    /// 避免顶部空白条复发。正常路径下不会走到这里。
    func windowDidUpdate(_ notification: Notification) {
        guard let window = notification.object as? NSWindow,
              window.toolbar?.isVisible == true else { return }
        applyTitleBarChrome(to: window)
    }

    func windowDidResize(_ notification: Notification) {
        guard let window = notification.object as? NSWindow else { return }
        save(frame: window.frame)
    }

    func windowDidMove(_ notification: Notification) {
        guard let window = notification.object as? NSWindow else { return }
        save(frame: window.frame)
    }

    func windowWillClose(_ notification: Notification) {
        guard let window = notification.object as? NSWindow else { return }
        save(frame: window.frame)
    }
}

/// 在 SwiftUI 视图层级里拿到宿主 NSWindow，并挂上 WindowFrameMemory。
struct WindowFrameMemoryInstaller: NSViewRepresentable {
    func makeNSView(context: Context) -> NSView {
        let view = NSView(frame: .zero)
        DispatchQueue.main.async {
            if let window = view.window {
                WindowFrameMemory.shared.attach(to: window)
            }
        }
        return view
    }

    func updateNSView(_ nsView: NSView, context: Context) {
        DispatchQueue.main.async {
            if let window = nsView.window {
                WindowFrameMemory.shared.attach(to: window)
            }
        }
    }
}
