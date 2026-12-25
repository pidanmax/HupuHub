# HupuHub Windows 版

Compose Multiplatform Desktop + 复用 KMP Shared 数据层，与 Mac 版功能对齐：
六大板块（首页频道+赛程条 / 发现 / 评分 / 搜索 / 我的 / 设置）、帖子详情评论回复、
比赛详情（战报 / 虎扑评分 / 统计）与球员五星打分评论、Cookie 登录、
窗口大小/位置记忆（重启不回默认大小）、简约侧边栏、官方虎扑风格、无广告。

代码在仓库根目录的 `desktopApp/` 模块（与 Mac/Linux 共用同一套 Compose Desktop 代码，
在 Windows 上打包即为 Windows 版），数据层为 `shared/`。

## 环境要求

- Windows 10/11（x64）
- JDK 17（推荐 Temurin 17，https://adoptium.net）
  - 安装后确认 `java -version` 显示 17
- 打包 MSI/EXE 需要 WiX Toolset 3.x（Compose Desktop 打包器依赖）：
  https://wixtoolset.org/releases/ ，安装后把其 `bin` 加入 PATH
- 网络能访问 Maven Central / Google Maven（首次构建下载依赖）

## 本地运行（调试）

在仓库根目录执行：

```bat
gradlew.bat :desktopApp:run
```

## 打包安装包

```bat
:: MSI 安装包（推荐）
gradlew.bat :desktopApp:packageMsi

:: EXE 安装包
gradlew.bat :desktopApp:packageExe

:: 免安装绿色版（解压即用）
gradlew.bat :desktopApp:createDistributable
```

产物位置：

- MSI/EXE：`desktopApp\build\compose\binaries\main\msi\`（或 `exe\`）
- 绿色版：`desktopApp\build\compose\binaries\main\app\HupuX\HupuX.exe`

安装包未签名，Windows SmartScreen 可能提示「未知发布者」，
点「更多信息 → 仍要运行」即可（个人使用）。

## GitHub Actions 云构建（可选）

`windows/ci/windows.yml` 是现成的 workflow（windows-latest runner 自动打包 MSI+EXE
并上传 artifact）。启用方法：把它复制到仓库 `.github/workflows/windows.yml`
（需在 GitHub 网页端操作或给 GitHub App 开 workflows 权限），
然后在 Actions 页手动触发 `Windows Build`，或推送到 `macos-swift` 分支自动触发。

注意：GitHub hosted runner 需要账户付款方式/spending limit 正常才能接取 job，
否则会一直排队后被取消（Mac 版 CI 曾因此未接取）。

## 登录说明

设置页粘贴 Cookie 登录：浏览器登录虎扑后，开发者工具 → Network，
复制任意 hupu.com 请求的 Cookie 请求头粘贴到设置页。

## 数据存放

- 数据库、窗口记忆：`%USERPROFILE%\.hupux\`

