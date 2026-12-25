//
//  HupuXMacApp.swift
//  HupuXMac
//
//  HupuHub 的 macOS (Apple Silicon) 原生版：SwiftUI 界面 + KMP Shared 数据层
//  (macosArm64)，与 iOS 版共用同一套抓取 / 评分 / 登录逻辑。
//

import AppKit
import SwiftUI

@main
struct HupuXMacApp: App {
    @NSApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate

    var body: some Scene {
        WindowGroup("HupuHub") {
            RootView()
                // 窗口大小/位置记忆：见 WindowFrameMemory。
                // defaultSize 只决定首次启动大小，之后以用户上次的 frame 为准。
                .background(WindowFrameMemoryInstaller().frame(width: 0, height: 0))
        }
        .defaultSize(width: WindowFrameMemory.defaultSize.width,
                     height: WindowFrameMemory.defaultSize.height)
        .windowResizability(.contentMinSize)
        // 紧凑标题栏且不显示标题：顶部只留标准高度，
        // 红绿灯左上角正常显示，不留空工具栏空白条。
        .windowToolbarStyle(.unifiedCompact(showsTitle: false))
        .commands {
            CommandGroup(replacing: .newItem) {}
        }
    }
}

@MainActor
final class AppDelegate: NSObject, NSApplicationDelegate {
    func applicationWillTerminate(_ notification: Notification) {
        // 退出前把最终窗口 frame 落盘，重启恢复到一模一样的位置和大小。
        WindowFrameMemory.shared.saveNow()
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool {
        true
    }
}
