//
//  HupuXMacApp.swift
//  HupuXMac
//
//  虎扑 X 的 macOS (Apple Silicon) 原生版：SwiftUI 界面 + KMP Shared 数据层
//  (macosArm64)，与 iOS 版共用同一套抓取 / 评分 / 登录逻辑。
//

import AppKit
import SwiftUI

@main
struct HupuXMacApp: App {
    @NSApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate

    var body: some Scene {
        WindowGroup {
            RootView()
                // 窗口大小/位置记忆：见 WindowFrameMemory。
                // defaultSize 只决定首次启动大小，之后以用户上次的 frame 为准。
                .background(WindowFrameMemoryInstaller().frame(width: 0, height: 0))
        }
        .defaultSize(width: WindowFrameMemory.defaultSize.width,
                     height: WindowFrameMemory.defaultSize.height)
        .windowResizability(.contentMinSize)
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
