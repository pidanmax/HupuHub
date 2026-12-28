#!/usr/bin/env python3
"""CI 生成 windows 工程后注入标题栏深浅色跟随（hupuhub/native setWindowDark）。
根源同 Mac：windows/ 不入仓、flutter create 原版 Runner 无处理器。"""
import pathlib, sys

p = pathlib.Path("windows/runner/flutter_window.cpp")
s = p.read_text()
if "setWindowDark" in s:
    print("already patched"); sys.exit(0)
assert '#include "flutter_window.h"' in s
s = s.replace('#include "flutter_window.h"',
              '#include "flutter_window.h"\n#include <dwmapi.h>\n'
              '#include <flutter/method_channel.h>\n'
              '#include <flutter/standard_method_codec.h>', 1)
anchor = "RegisterPlugins(flutter_controller_->engine());"
assert anchor in s, "flutter_window.cpp anchor not found"
inject = anchor + '''
  auto native_channel = std::make_unique<flutter::MethodChannel<>>(
      flutter_controller_->engine()->messenger(), "hupuhub/native",
      &flutter::StandardMethodCodec::GetInstance());
  native_channel->SetMethodCallHandler(
      [this](const flutter::MethodCall<>& call,
             std::unique_ptr<flutter::MethodResult<>> result) {
        if (call.method_name() == "setWindowDark") {
          BOOL dark = std::get<bool>(*call.arguments()) ? TRUE : FALSE;
          DwmSetWindowAttribute(GetHandle(), 20, &dark, sizeof(dark));
          result->Success();
        } else {
          result->NotImplemented();
        }
      });
  native_channel_ = std::move(native_channel);'''
s = s.replace(anchor, inject, 1)
p.write_text(s)

h = pathlib.Path("windows/runner/flutter_window.h")
t = h.read_text()
assert '#include <flutter/flutter_view_controller.h>' in t
t = t.replace('#include <flutter/flutter_view_controller.h>',
              '#include <flutter/flutter_view_controller.h>\n'
              '#include <flutter/method_channel.h>', 1)
anchor_h = "std::unique_ptr<flutter::FlutterViewController> flutter_controller_;"
assert anchor_h in t
t = t.replace(anchor_h, anchor_h +
              "\n  std::unique_ptr<flutter::MethodChannel<>> native_channel_;", 1)
h.write_text(t)

c = pathlib.Path("windows/runner/CMakeLists.txt")
u = c.read_text()
if "dwmapi" not in u:
    assert '"flutter_wrapper_app"' in u or "flutter_wrapper_app" in u
    u = u.replace("flutter_wrapper_app", "flutter_wrapper_app dwmapi", 1)
    c.write_text(u)
print("windows titlebar patch ok")
