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

    /// 把记忆逻辑挂到主窗口上。可重复调用（SwiftUI 视图更新时会多次触发）。
    func attach(to window: NSWindow) {
        guard self.window !== window else { return }
        self.window = window

        window.minSize = Self.minSize
        // 内容延伸进标题栏：返回键/顶栏与红绿灯同一行，
        // 不再单独占一层。标题不显示，标题栏透明，
        // unified 工具栏样式让红绿灯在 52 高标题栏内垂直居中，
        // 与页内顶栏（TopBar.height = 52）同排对齐。
        window.styleMask.insert(.fullSizeContentView)
        window.titlebarAppearsTransparent = true
        window.toolbarStyle = .unified
        window.titleVisibility = .hidden
        window.title = ""
        window.isRestorable = true
        window.identifier = NSUserInterfaceItemIdentifier(Self.autosaveName)
        // AppKit 原生 frame 持久化：之后每次 resize/move 系统都会自动保存。
        window.setFrameAutosaveName(Self.autosaveName)
        window.delegate = self

        restoreFrame(of: window)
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

/// 标题栏拖动区：内容延伸进标题栏后系统标题栏拖动失效，
/// 顶栏/侧边栏头部的空白处铺这一层，按住可拖动窗口；
/// 按钮等交互控件在它上层，照常点击。
struct WindowDragArea: NSViewRepresentable {
    final class DragView: NSView {
        override func mouseDown(with event: NSEvent) {
            window?.performDrag(with: event)
        }
    }

    func makeNSView(context: Context) -> NSView { DragView() }
    func updateNSView(_ nsView: NSView, context: Context) {}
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
