//
//  Deps.swift
//  HupuXMac
//
//  KMP 共享层的依赖入口，与 iOS 版完全一致。整个 App 只创建一次。
//

import Shared

enum Deps {
    static let shared = IosDependencies()
}
