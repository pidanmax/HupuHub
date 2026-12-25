#!/bin/bash
# 在 Apple Silicon Mac 上一键构建 HupuHub（需 Xcode + JDK 17）
set -e
cd "$(dirname "$0")/HupuXMac"
# HupuHub 定稿图标以 base64 文本存仓库（macos/icon-b64/part*.b64），构建时解码
SRC="../../ios/HupuX/HupuX/Assets.xcassets"
DST="HupuXMac/Assets.xcassets"
cat ../icon-b64/part*.b64 | base64 -D -o "$DST/AppIcon.appiconset/AppIcon.png" 2>/dev/null || cat ../icon-b64/part*.b64 | base64 -d > "$DST/AppIcon.appiconset/AppIcon.png"
# AppIcon 各尺寸必须与 Contents.json 声明一致，否则 actool 生成空白图标
for spec in 16:1 16:2 32:1 32:2 128:1 128:2 256:1 256:2 512:1 512:2; do
  sz=${spec%%:*}; sc=${spec##*:}; px=$((sz*sc))
  sips -z $px $px "$DST/AppIcon.appiconset/AppIcon.png" \
    --out "$DST/AppIcon.appiconset/icon_${sz}x${sz}@${sc}x.png" >/dev/null 2>&1 || true
done
cp -n "$SRC/HupuWordmark.imageset/HupuWordmark.png" "$DST/HupuWordmark.imageset/" 2>/dev/null || true
cp -n "$SRC/Payme.imageset/payme.jpg" "$DST/Payme.imageset/" 2>/dev/null || true
# 版本号每构建一次 patch 自动后延（计数以仓库 macos/version.txt 为准）
VER_FILE="../version.txt"
CUR=$(cat "$VER_FILE" 2>/dev/null || echo "1.0.0")
IFS=. read -r MA MI PA <<< "$CUR"
VERSION="$MA.$MI.$((PA+1))"
echo "$VERSION" > "$VER_FILE"
sed -i '' "s/MARKETING_VERSION = [^;]*;/MARKETING_VERSION = $VERSION;/" HupuXMac.xcodeproj/project.pbxproj
echo "构建版本: $VERSION"
xcodebuild -project HupuXMac.xcodeproj -scheme HupuXMac \
  -configuration Release -sdk macosx -arch arm64 \
  -derivedDataPath build \
  MARKETING_VERSION="$VERSION" \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY=""
APP="build/Build/Products/Release/HupuXMac.app"
echo "HupuHub 构建完成: $(pwd)/$APP"
open "$APP"
