#!/usr/bin/env python3
"""CI 生成 macos 工程后注入标题栏深浅色跟随（hupuhub/native setWindowDark）。
根源：macos/ 不入仓、每次 flutter create 生成原版 Runner，无人处理
Dart 侧 syncWindowDark 发出的 setWindowDark，标题栏恒为系统浅色。"""
import pathlib, sys

p = pathlib.Path("macos/Runner/MainFlutterWindow.swift")
s = p.read_text()
if "setWindowDark" in s:
    print("already patched"); sys.exit(0)
anchor = "RegisterGeneratedPlugins(registry: flutterViewController)"
assert anchor in s, "MainFlutterWindow.swift anchor not found"
inject = anchor + '''
    let nativeChannel = FlutterMethodChannel(
        name: "hupuhub/native",
        binaryMessenger: flutterViewController.engine.binaryMessenger)
    nativeChannel.setMethodCallHandler { [weak self] call, result in
        if call.method == "setWindowDark" {
            let dark = (call.arguments as? Bool) ?? false
            self?.appearance = NSAppearance(named: dark ? .darkAqua : .aqua)
            result(nil)
        } else {
            result(FlutterMethodNotImplemented)
        }
    }'''
s = s.replace(anchor, inject, 1)
p.write_text(s)
print("macos titlebar patch ok")
