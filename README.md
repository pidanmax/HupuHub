<div align="center">

<img src="https://raw.githubusercontent.com/pidanmax/HupuHub/macos-swift/desktopApp/src/jvmMain/resources/icon.png" width="128" alt="HupuHub 图标">

# HupuHub

**简约、精致、无广告的虎扑第三方桌面客户端**

macOS Apple Silicon 原生版 · Windows 版

![macOS](https://img.shields.io/badge/macOS-Apple%20Silicon-black)
![Windows](https://img.shields.io/badge/Windows-10%2F11-blue)
![SwiftUI](https://img.shields.io/badge/SwiftUI-原生-orange)
![Version](https://img.shields.io/badge/version-1.0.0-red)

</div>

---

HupuHub 是虎扑的第三方桌面客户端。界面按官方 App 的排版语言重新设计：虎扑红、卡片化、紧凑的信息密度；但去掉了一切广告、营销弹窗与推送骚扰，只保留看球、逛步行街、打分本身。

## 特色

- **Mac ARM 原生**：SwiftUI 编写，Apple Silicon 原生运行，启动快、滚动顺；数据层复用 Kotlin Multiplatform Shared，与移动版同源
- **Windows 版**：Compose Multiplatform，与 Mac 版一比一复刻界面与功能，MSI / EXE 安装包
- **六大板块**：首页 / 发现 / 评分 / 搜索 / 我的 / 设置，侧边栏常驻保活，切换零重建、零卡顿
- **无广告**：资讯流广告角标自动过滤，没有开屏、没有信息流广告、没有营销推送
- **窗口大小记忆**：拖多大就记多大，重启不恢复默认尺寸
- **赛程与评分补全**：NBA / CBA / 足球 / 电竞（LOL、LPL、LCK、KPL、VALORANT、CS2、PUBG）全量赛程，打开自动定位今天；比赛战报 / 虎扑评分 / 统计 / 讨论四标签，球员五星打分、评分评论、点亮
- **球员页按官方标准**：逐场比赛可点进详情，赛季可切换查看历年数据，投篮热图 14 分区、生涯、动态、资料齐全
- **竖屏模式**：窗口拉窄自动切换竖屏布局 + 底部液态玻璃胶囊导航，也可强制竖屏 / 横屏
- **隐私设置**：主页 / 帖子回复 / 关注粉丝可见性、私信权限、隐身模式等一应俱全（本地保存）
- **完整互动**：发帖（文字 / 图片 / 视频）、带图回复、虎扑经典表情包、收藏 / 推荐 / 点亮、浏览历史、网友个人中心、大图查看保存
- **字体与主题**：四档字号全页面生效，深色 / AMOLED 主题

## 截图

<table>
  <tr>
    <td align="center"><img src="https://raw.githubusercontent.com/pidanmax/HupuHub/macos-swift/docs/screenshots/home.png" width="480" alt="首页"><br><b>首页</b><br>频道资讯与赛程条</td>
    <td align="center"><img src="https://raw.githubusercontent.com/pidanmax/HupuHub/macos-swift/docs/screenshots/discover.png" width="480" alt="发现"><br><b>发现</b><br>我的关注与全部专区</td>
  </tr>
  <tr>
    <td align="center"><img src="https://raw.githubusercontent.com/pidanmax/HupuHub/macos-swift/docs/screenshots/score.png" width="480" alt="评分"><br><b>评分</b><br>全量赛程与虎扑评分</td>
    <td align="center"><img src="https://raw.githubusercontent.com/pidanmax/HupuHub/macos-swift/docs/screenshots/match.png" width="480" alt="比赛详情"><br><b>比赛详情</b><br>战报 / 评分 / 统计 / 讨论</td>
  </tr>
  <tr>
    <td align="center" colspan="2"><img src="https://raw.githubusercontent.com/pidanmax/HupuHub/macos-swift/docs/screenshots/settings.png" width="640" alt="设置"><br><b>设置</b><br>外观、竖屏模式、窗口记忆与隐私</td>
  </tr>
</table>

## 下载安装

前往 [Releases](https://github.com/pidanmax/HupuHub/releases) 下载最新版：

- **macOS（Apple Silicon）**：下载 `.dmg`，拖入「应用程序」即可。未签名，首次打开如被拦截：右键 App → 打开，或在「系统设置 → 隐私与安全性」中允许
- **Windows**：下载 `.exe` 或 `.msi` 安装包，双击安装

登录方式：Mac 版支持网页登录自动抓取 Cookie；双平台均支持粘贴 Cookie 登录。

## 自行构建

### macOS（Apple Silicon）

需要 Xcode 与 JDK 17：

```bash
git clone -b macos-swift https://github.com/pidanmax/HupuHub.git
cd HupuHub
bash macos/build-macos.sh
```

构建产物：`macos/HupuXMac/build/Build/Products/Release/HupuXMac.app`，版本号每次构建自动递增。

打包 dmg：

```bash
hdiutil create -volname HupuHub -srcfolder macos/HupuXMac/build/Build/Products/Release/HupuXMac.app -ov -format UDZO HupuHub.dmg
```

### Windows

需要 JDK 17：

```bat
gradlew.bat :desktopApp:packageMsi :desktopApp:packageExe
```

或直接使用 GitHub Actions 的 Windows Build 产物（公开仓库免费云构建）。

## 免责声明

- 本项目为个人学习用途的第三方客户端，与虎扑官方无关
- 数据来源于虎扑公开页面，请勿用于商业目的
- 使用本软件产生的账号风险（限流、风控等）由使用者自行承担
- 如虎扑官方认为本项目侵犯其权益，请联系删除
