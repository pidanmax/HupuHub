<div align="center">

<img src="https://raw.githubusercontent.com/pidanmax/HupuHub/macos-swift/desktopApp/src/jvmMain/resources/icon.png" width="128" alt="HupuHub 图标">

# HupuHub

**简约、精致、无广告的虎扑第三方客户端**

macOS Apple Silicon 原生版 · Windows 版 · Android 版

![macOS](https://img.shields.io/badge/macOS-Apple%20Silicon-black)
![Windows](https://img.shields.io/badge/Windows-10%2F11-blue)
![Android](https://img.shields.io/badge/Android-arm64-green)
![Version](https://img.shields.io/badge/version-1.0.24-red)

</div>

---

HupuHub 是虎扑的第三方客户端，覆盖 Mac、Windows、安卓三平台。界面按官方 App 的排版语言重新设计：虎扑红、卡片化、紧凑的信息密度；但去掉了一切广告、营销弹窗与推送骚扰，只保留看球、逛步行街、打分本身。官方能点进去的数据，这里也都能点进去。

## 三个平台

| 平台 | 技术 | 定位 |
|---|---|---|
| **macOS（Apple Silicon）** | SwiftUI 原生 + Kotlin Multiplatform 数据层 | 原生流畅，窗口大小/位置记忆，竖屏液态玻璃胶囊导航 |
| **Windows** | Flutter（与安卓同一套代码） | 宽屏侧边栏布局，六大板块一比一 |
| **Android** | Flutter | 悬浮磨砂/液态玻璃底栏，左右滑跟手切频道，安装包仅约 17MB |

## 特色

- **六大板块**：首页 / 发现 / 评分 / 搜索 / 我的 / 设置，板块常驻保活，切换零重建、零卡顿
- **无广告**：资讯流广告角标自动过滤，没有开屏、没有信息流广告、没有营销推送
- **赛程智能显示**：首页赛程条当天有比赛显示当天、没有显示下一个比赛日，带日期与开赛时间；评分页优先当天、没有显示上一个比赛日；直播比分 30 秒自动刷新，比赛详情带文字直播
- **赛程与评分补全**：NBA / CBA / 足球 / 电竞（LOL、LPL、LCK、KPL、VALORANT、CS2、PUBG）全量赛程；比赛战报 / 虎扑评分 / 统计 / 讨论四标签，比分牌固定只滑内容，球员五星打分、评分评论、点亮
- **球员页按官方标准**：数据 / 投篮 / 生涯 / 比赛 / 动态 / 资料六分区，逐场可点进详情，赛季可切换，投篮热图 14 分区
- **社区完整**：发现页我的关注 + 全部专区，专区最新回复 / 最新发布 / 24 小时榜 / 精华四分类；发帖（文字 / 图片 / 视频）、带图回复、楼中楼、虎扑经典表情、收藏分组、浏览历史、网友个人中心
- **安卓手感**：悬浮玻璃底栏长按拖动滑到哪切到哪、上滑隐藏停下显现；帖子玻璃回复栏带点赞 / 收藏 / 分享；左右滑频道顶栏同步跟随、整条下划线丝滑滑动；固定签名，覆盖升级不丢登录
- **Mac 桌面体验**：窗口大小记忆重启不恢复默认，⌘1-6 切板块、右滑返回带提示、双击标签刷新、竖屏模式液态玻璃胶囊栏
- **隐私设置**：主页 / 帖子回复 / 关注粉丝可见性、私信权限、隐身模式等（本地保存），无个性化推荐与个性化广告开关
- **字体与主题**：多档字号全页面生效，深色模式可读性优化

## 截图

### macOS 版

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
    <td align="center" colspan="2"><img src="https://raw.githubusercontent.com/pidanmax/HupuHub/macos-swift/docs/screenshots/settings.png" width="640" alt="设置"><br><b>设置</b><br>外观、玻璃底栏、窗口记忆与隐私</td>
  </tr>
</table>

### Android 版

悬浮磨砂/液态玻璃底栏、左右滑跟手切频道、赛程当天/下个比赛日智能显示，深色模式同步优化。

<table>
  <tr>
    <td align="center"><img src="https://raw.githubusercontent.com/pidanmax/HupuHub/macos-swift/docs/screenshots/android-home.jpg" width="260" alt="安卓首页"><br><b>首页</b><br>赛程条与频道资讯</td>
    <td align="center"><img src="https://raw.githubusercontent.com/pidanmax/HupuHub/macos-swift/docs/screenshots/android-discover.jpg" width="260" alt="安卓发现"><br><b>发现</b><br>我的关注与全部专区</td>
    <td align="center"><img src="https://raw.githubusercontent.com/pidanmax/HupuHub/macos-swift/docs/screenshots/android-score.jpg" width="260" alt="安卓评分"><br><b>评分</b><br>全量赛程与虎扑评分</td>
  </tr>
  <tr>
    <td align="center"><img src="https://raw.githubusercontent.com/pidanmax/HupuHub/macos-swift/docs/screenshots/android-match.jpg" width="260" alt="安卓比赛详情"><br><b>比赛详情</b><br>比分牌与球员评分</td>
    <td align="center"><img src="https://raw.githubusercontent.com/pidanmax/HupuHub/macos-swift/docs/screenshots/android-player.jpg" width="260" alt="安卓球员页"><br><b>球员页</b><br>高清照片与六分区数据</td>
    <td align="center"><img src="https://raw.githubusercontent.com/pidanmax/HupuHub/macos-swift/docs/screenshots/android-home-dark.jpg" width="260" alt="安卓深色模式"><br><b>深色模式</b><br>玻璃底栏与可读性优化</td>
  </tr>
</table>

## 下载安装

前往 [Releases](https://github.com/pidanmax/HupuHub/releases) 下载最新版（当前 v1.0.24）：

- **Android**：下载 `.apk` 直接安装（arm64，约 17MB）。固定签名，后续版本直接覆盖升级，登录与收藏不丢
- **Windows**：下载 Windows 压缩包，解压后运行 `HupuHub.exe`
- **macOS（Apple Silicon）**：下载 `.dmg`，拖入「应用程序」即可。未签名，首次打开如被拦截：右键 App → 打开，或在「系统设置 → 隐私与安全性」中允许

登录方式：网页登录自动抓取 Cookie，或粘贴 Cookie 登录；登录信息本地持久保存，升级不丢失。

## 自行构建

### Android / Windows（Flutter）

```bash
git clone -b macos-swift https://github.com/pidanmax/HupuHub.git
cd HupuHub/flutter_app
flutter build apk --release --target-platform android-arm64
flutter build windows --release
```

或直接使用 GitHub Actions 的 Flutter Build 产物（公开仓库免费云构建，双平台同时出包）。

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

## 免责声明

- 本项目为个人学习用途的第三方客户端，与虎扑官方无关，非官方出品
- 数据来源于虎扑公开页面，请勿用于商业目的
- 使用本软件产生的账号风险（限流、风控等）由使用者自行承担
- 如虎扑官方认为本项目侵犯其权益，请联系删除
