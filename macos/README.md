# HupuHub · macOS 原生版（Swift / Apple Silicon）

第三方虎扑客户端，软件名为 **HupuHub**。用 SwiftUI 编写的 Mac ARM 版，
复刻 iOS/Android 的全部功能，
数据层复用 KMP `shared` 模块（新增 `macosArm64` 目标，与 iOS 共用
`appleMain`：同一套抓取、评分、登录 Cookie、发帖逻辑）。

> 现有的 Compose Desktop 版（`desktopApp`）不受影响，继续出
> macOS/Windows/Linux 包。本目录是并行的原生 Swift 版。

## 窗口大小记忆

`WindowFrameMemory.swift`：窗口拖多大、放哪，重启后恢复原样，
不会回默认大小（1180×780 只用于首次启动）。

- `NSWindow.setFrameAutosaveName` 原生持久化；
- 另在 UserDefaults 存一份 frame，resize/move/close/退出时落盘，
  启动挂载时显式恢复，抵消 SwiftUI `defaultSize` 的重置；
- 恢复前校验屏幕可视区域，外接显示器拔掉后窗口不会跑到屏幕外。

## 构建

需要 Mac（Apple Silicon）+ Xcode + JDK 17：

```sh
cd macos/HupuXMac
xcodebuild -project HupuXMac.xcodeproj -scheme HupuXMac \
  -configuration Release -sdk macosx -arch arm64 \
  CODE_SIGNING_ALLOWED=NO build
```

或在 Xcode 里打开 `HupuXMac.xcodeproj` 直接运行。
工程的 ShellScript 阶段会自动跑
`./gradlew :shared:embedAndSignAppleFrameworkForXcode`
生成 `Shared.framework`（macosArm64）。

CI：`.github/workflows/macos-swift.yml`，手动触发或推送
`macos-swift` 分支时在 macos-15 (arm64) runner 上构建并上传
未签名 `HupuXMac.app`（显示名 HupuHub）。未签名 App 首次打开需右键 → 打开。

## 移植进度

已完成：工程骨架、侧边栏导航、窗口记忆、首页（推荐/热榜）、发现页（专区分类/搜索/筛选）、专区帖子列表（排序/分页/关注）、帖子详情（正文 HTML/评论分页/楼中楼）、评分页（16 个赛事分区赛程/自动定位今天）、比赛详情（记分牌/单节比分/球队统计/BoxScore/战报/评分榜）、球员条目页（五星打分/评论）、搜索（热搜/历史/帖子/专区/用户）、登录（WebView/粘贴 Cookie）、我的（资料/发帖/回帖/推荐/收藏/消息中心）、设置（外观/字号/签名/Cookie/检查更新）、发帖（文字/图片/视频）、帖子互动（回复/收藏/推荐/点亮）。
其余页面按下面对照表逐个从 iOS 版移植，移植完一个更新一行。

| iOS 源文件 | 行数 | 类型 | macOS 状态 |
| --- | ---: | --- | --- |
| `AttachmentBar.swift` | 92 | SwiftUI 为主 | 已移植（并入 NewPostView） |
| `Deps.swift` | 13 | SwiftUI 为主 | 已移植 |
| `HTMLBodyView.swift` | 171 | 需 AppKit 适配 | 已移植（NSViewRepresentable） |
| `HomeChannelService.swift` | 1206 | SwiftUI 为主 | 待移植 |
| `HomeChannelViews.swift` | 840 | SwiftUI 为主 | 待移植 |
| `HomeView.swift` | 1256 | SwiftUI 为主 | 已移植（推荐/热榜） |
| `HupuUploader.swift` | 457 | 需 AppKit 适配 | 已移植（NSImage 适配） |
| `HupuXApp.swift` | 18 | SwiftUI 为主 | 待移植 |
| `ImageViewer.swift` | 269 | 需 AppKit 适配 | 待移植 |
| `LeagueData.swift` | 430 | SwiftUI 为主 | 待移植 |
| `LeagueFeeds.swift` | 272 | SwiftUI 为主 | 待移植 |
| `LeagueFixturesView.swift` | 171 | SwiftUI 为主 | 待移植 |
| `LeagueResults.swift` | 87 | SwiftUI 为主 | 待移植 |
| `LeagueStatsView.swift` | 382 | SwiftUI 为主 | 待移植 |
| `LeagueViews.swift` | 318 | SwiftUI 为主 | 待移植 |
| `LoginWebView.swift` | 78 | 需 AppKit 适配 | 已移植（NSViewRepresentable） |
| `MatchDetailView.swift` | 1823 | 需 AppKit 适配 | 已移植（核心：记分牌/统计/BoxScore/战报/评分榜） |
| `MessageView.swift` | 152 | SwiftUI 为主 | 已移植（并入 ProfileView.swift） |
| `Navigation/AdaptiveTab.swift` | 696 | 需 AppKit 适配 | 待移植 |
| `Navigation/AppRouter.swift` | 168 | SwiftUI 为主 | 待移植 |
| `Navigation/EdgeBack.swift` | 1400 | 需 AppKit 适配 | 待移植 |
| `Navigation/InnerScreenRotation.swift` | 374 | 需 AppKit 适配 | 待移植 |
| `Navigation/LayoutHandoff.swift` | 48 | SwiftUI 为主 | 待移植 |
| `Navigation/PullRefresh.swift` | 372 | 需 AppKit 适配 | 待移植 |
| `Navigation/SplitCardGrid.swift` | 583 | 需 AppKit 适配 | 待移植 |
| `Navigation/TabScrollPosition.swift` | 35 | SwiftUI 为主 | 待移植 |
| `Navigation/TabSwitchTransition.swift` | 244 | 需 AppKit 适配 | 待移植 |
| `Navigation/UnifiedBackSheet.swift` | 167 | 需 AppKit 适配 | 待移植 |
| `NewPostView.swift` | 224 | SwiftUI 为主 | 已移植（文字/图片/视频） |
| `PlayerDetailService.swift` | 1355 | SwiftUI 为主 | 待移植 |
| `PlayerDetailView.swift` | 2762 | SwiftUI 为主 | 待移植 |
| `PlayerShotSheet.swift` | 541 | SwiftUI 为主 | 待移植 |
| `PostDetailView.swift` | 1012 | SwiftUI 为主 | 已移植（只读：正文/评论/楼中楼） |
| `PostHistory.swift` | 75 | SwiftUI 为主 | 待移植 |
| `PostHistoryView.swift` | 112 | SwiftUI 为主 | 待移植 |
| `PostRow.swift` | 194 | SwiftUI 为主 | 待移植 |
| `ProfileView.swift` | 302 | SwiftUI 为主 | 已移植 |
| `ReplyQuoteView.swift` | 45 | SwiftUI 为主 | 待移植 |
| `RootView.swift` | 107 | SwiftUI 为主 | 已移植（侧边栏版） |
| `Routes.swift` | 269 | SwiftUI 为主 | 待移植 |
| `ScoreTabSettings.swift` | 456 | SwiftUI 为主 | 待移植 |
| `ScoreView.swift` | 1034 | SwiftUI 为主 | 已移植（赛程+条目打分评论） |
| `SearchView.swift` | 451 | SwiftUI 为主 | 已移植（热搜/历史/三种范围） |
| `Session.swift` | 53 | SwiftUI 为主 | 已移植（无阅读历史） |
| `SettingsView.swift` | 771 | SwiftUI 为主 | 已移植（核心项） |
| `SportsLeague.swift` | 170 | SwiftUI 为主 | 待移植 |
| `TeamZoneService.swift` | 737 | SwiftUI 为主 | 待移植 |
| `TeamZoneViews.swift` | 1399 | SwiftUI 为主 | 待移植 |
| `Theme.swift` | 265 | SwiftUI 为主 | 部分移植（外观/字号设置） |
| `TopicDetailView.swift` | 79 | SwiftUI 为主 | 待移植 |
| `UserListViews.swift` | 324 | SwiftUI 为主 | 已移植（并入 ProfileView.swift） |
| `ZoneDetailView.swift` | 763 | 需 AppKit 适配 | 已移植（核心：排序/分页/关注） |
| `ZoneListView.swift` | 291 | SwiftUI 为主 | 已移植（DiscoverView） |
| `ZoneMemo.swift` | 87 | SwiftUI 为主 | 待移植 |
| `ZonePreferences.swift` | 707 | SwiftUI 为主 | 待移植 |
说明：「需 AppKit 适配」的文件含 UIKit 专属实现（侧滑返回、下拉刷新、
震动、UIViewRepresentable 等），Mac 版用 AppKit/SwiftUI 等价交互替代，
功能对齐但手势不照搬；「SwiftUI 为主」的文件仍可能含
`navigationBarTitleDisplayMode` 等 iOS 专属修饰符，移植时逐处处理。

> CI 备注：2026-12-24 首轮 macOS Swift 构建（run 51600909999）因 hosted runner 未接取、GitHub 内部错误被取消，未进入构建步骤；重新推送触发新一轮。

> CI 备注：2026-12-24 第 9 轮（run 51607912188）同样因 macOS arm64 runner 容量不足、排队 17m34s 未接取被取消，无编译错误；再次推送触发新一轮。若仍未接取，建议把 workflow 的 runs-on 改为 macos-15-intel 交叉编译 arm64。

> CI 备注：2026-12-24 第 11 轮（run 51612037719，Intel runner 交叉编译）同样因 hosted runner 未接取 job、排队 15m2s 被取消（Internal server error），无编译错误、无 artifact；再次推送触发新一轮。

## 命名说明

软件显示名已改为 **HupuHub**（`CFBundleDisplayName` / `CFBundleName`、
侧边栏、关于页与窗口标题）。为保住已有登录状态、窗口大小记忆与构建
稳定，Bundle ID（`com.hupux.HupuXMac`）、工程/target/scheme 名与产物
文件名 `HupuXMac.app` 保留内部旧名，不影响用户看到的名称。
