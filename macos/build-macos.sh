#!/bin/bash
# 在 Apple Silicon Mac 上一键构建 HupuXMac（需 Xcode + JDK 17）
set -e
cd "$(dirname "$0")/HupuXMac"
xcodebuild -project HupuXMac.xcodeproj -scheme HupuXMac \
  -configuration Release -sdk macosx -arch arm64 \
  -derivedDataPath build \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY=""
APP="build/Build/Products/Release/HupuXMac.app"
echo "构建完成: $(pwd)/$APP"
open "$APP"
