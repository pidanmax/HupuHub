#!/bin/bash
# 在 Apple Silicon Mac 上一键构建 HupuXMac（需 Xcode + JDK 17）
set -e
cd "$(dirname "$0")/HupuXMac"
# 图标等图片二进制不在远程分支里，从 iOS 版资源复制（原版图标）
SRC="../../ios/HupuX/HupuX/Assets.xcassets"
DST="HupuXMac/Assets.xcassets"
cp -n "$SRC/AppIcon.appiconset/AppIcon.png" "$DST/AppIcon.appiconset/" 2>/dev/null || true
cp -n "$SRC/HupuWordmark.imageset/HupuWordmark.png" "$DST/HupuWordmark.imageset/" 2>/dev/null || true
cp -n "$SRC/Payme.imageset/payme.jpg" "$DST/Payme.imageset/" 2>/dev/null || true
xcodebuild -project HupuXMac.xcodeproj -scheme HupuXMac \
  -configuration Release -sdk macosx -arch arm64 \
  -derivedDataPath build \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY=""
APP="build/Build/Products/Release/HupuXMac.app"
echo "构建完成: $(pwd)/$APP"
open "$APP"
