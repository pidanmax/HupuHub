# HupuHub Flutter 版（Windows / Android）

一比一复刻 Mac 版六大板块：首页频道资讯赛程、发现专区、评分比赛、搜索、我的、设置。
无广告（过滤广告角标与活动卡），红底白球场图标，简约精致。

功能：窗口/设置本地记忆、双击标签刷新、下拉刷新、右滑返回提示、专区官方头部、
个人中心卡片分割、图片缓存上限 256MB 与清理、Ctrl/Cmd+1-6 快捷键、直播比分
30 秒刷新、图片预加载、搜索防抖、未读红点、深色对比、链接预览、评论排序、
收藏分组、骨架屏、平滑滚动、电竞全量赛程评分、球员赛季切换、隐私设置、
签名默认空、版本号后延。

构建：GitHub Actions workflow 见 `flutter/ci/flutter.yml`（网页新建到
`.github/workflows/flutter.yml`），先出安卓 APK，再 Windows。
本地：`flutter create --platforms=android,windows . && flutter build apk --release`
