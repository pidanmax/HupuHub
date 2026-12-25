//
//  HomeView.swift
//  HupuXMac
//
//  首页：官方频道资讯（热榜/推荐/NBA/国际足球/…/步行街），
//  频道顺序与默认落点对齐 iOS 版（默认 NBA）。
//

import Shared
import Combine
import SwiftUI
import AppKit

@MainActor
final class HomeStore: ObservableObject {
    /// 常驻单例：切走再切回首页不重建、不重新拉数据，
    /// 消除侧边栏切首页的卡顿（旧实现每次切换整页重建+重拉）。
    static let shared = HomeStore()
    enum Tab: String, CaseIterable, Identifiable {
        case recommend = "推荐"
        case hot = "热榜"
        var id: String { rawValue }
    }

    var tab: Tab = .recommend
    @Published var posts: [Post] = []
    @Published var hotItems: [HotItem] = []
    @Published var loading = false
    @Published var errorMessage: String?

    /// 在途请求属于哪个 tab + 代次：推荐加载中切到热榜时，
    /// 旧实现被 `guard !loading` 直接吞掉，热榜永远不拉、卡在空状态；
    /// 现在异 tab 请求可抢占，旧结果按代次作废。
    private var loadingTab: Tab?
    private var loadGeneration = 0

    func load() async {
        if loading, loadingTab == tab { return }
        loadGeneration += 1
        let gen = loadGeneration
        let requestTab = tab
        loading = true
        loadingTab = requestTab
        errorMessage = nil
        defer {
            if gen == loadGeneration {
                loading = false
                loadingTab = nil
            }
        }
        do {
            switch requestTab {
            case .recommend:
                let batch = try await Deps.shared.homeRepository.getMobileRecommend(
                    clientId: Deps.shared.cookieStorage.mobileClientId,
                    cookie: Deps.shared.cookieStorage.effectiveCookie,
                    batches: 3,
                    allowFallback: true
                )
                var seen = Set<String>()
                posts = batch.posts.filter { seen.insert($0.tid).inserted }
            case .hot:
                var seen = Set<Int64>()
                hotItems = try await Deps.shared.homeRepository.getHotItems()
                    .filter { seen.insert($0.tagId).inserted }
            }
        } catch {
            // 已被异 tab 请求抢占时不把旧 tab 的错误挂到当前频道；
            // 成功结果仍按 tab 分别存 posts/hotItems，可作切回缓存。
            if gen == loadGeneration {
                errorMessage = error.localizedDescription
            }
        }
    }
}

/// 信息流图片预取：行进入视口时提前把下方约一屏图片拉进 URLCache，
/// 滚动到时 AsyncImage 直接命中缓存，不再逐行等网络。
/// 克制约束：最多 4 路并发、低优先级、同一 URL 只请求一次；
/// 已在缓存里的不重复拉。无动画、无解码预热，纯字节预取。
@MainActor
private enum FeedImagePrefetcher {
    private static var requested: Set<URL> = []
    private static var pending: [URL] = []
    private static var activeCount = 0
    private static let maxConcurrent = 4

    static func prefetch(urlStrings: [String]) {
        if requested.count > 800 { requested.removeAll() }
        for string in urlStrings {
            guard let url = URL(string: string),
                  url.scheme == "http" || url.scheme == "https",
                  requested.insert(url).inserted else { continue }
            let request = URLRequest(url: url)
            if URLCache.shared.cachedResponse(for: request) != nil {
                continue
            }
            pending.append(url)
        }
        pump()
    }

    private static func pump() {
        while activeCount < maxConcurrent, !pending.isEmpty {
            let url = pending.removeFirst()
            activeCount += 1
            var mutableRequest = URLRequest(url: url)
            mutableRequest.cachePolicy = .returnCacheDataElseLoad
            mutableRequest.timeoutInterval = 20
            let request = mutableRequest
            let task = URLSession.shared.dataTask(with: request) { data, response, _ in
                // CDN 常不带可缓存头，手动存入 URLCache，
                // 否则预取完 AsyncImage 仍会重新下载一遍。
                if let data, !data.isEmpty, let response,
                   (response as? HTTPURLResponse).map({ (200..<300).contains($0.statusCode) }) ?? false {
                    URLCache.shared.storeCachedResponse(
                        CachedURLResponse(response: response, data: data,
                                          storagePolicy: .allowed),
                        for: request)
                }
                Task { @MainActor in
                    activeCount -= 1
                    pump()
                }
            }
            task.priority = 0.25
            task.resume()
        }
    }
}

struct HomeView: View {
    @StateObject private var store = HomeStore.shared
    @StateObject private var channelStore = HomeChannelStore.shared
    @State private var showChannelManage = false
    /// 双击当前频道递增：三类列表（推荐/热榜、资讯、步行街）
    /// 收到变化后滚回顶部锚点
    @State private var scrollTopToken = 0
    private let topAnchorID = "homeListTop"

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                HStack(spacing: 2) {
                    HomeChannelBar(
                        selection: channelStore.channel,
                        onSelect: { channel in
                            Task { await channelChanged(channel) }
                        },
                        onDoubleTapCurrent: { _ in
                            doubleTapCurrentChannel()
                        })
                    Button { showChannelManage = true } label: {
                        Image(systemName: "slider.horizontal.3")
                            .frame(width: 28, height: 28)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain).help("频道管理")
                    Button { Task { await refresh() } } label: {
                        Image(systemName: "arrow.clockwise")
                            .frame(width: 28, height: 28)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .keyboardShortcut("r", modifiers: .command)
                    .help("刷新 (⌘R)")
                    .padding(.trailing, 12)
                }
                .topBarRow()
                Divider()
                if let tag = scheduleTag {
                    HomeScheduleStrip(tag: tag)
                        .id(tag.businessId)
                }
                content
            }
            .sheet(isPresented: $showChannelManage) {
                HomeChannelManageView()
                    .systemBackButtonHidden()
            }
            .onChange(of: showChannelManage) { _, shown in
                // 频道管理里即使开启了 AI工坊，关闭后也重新隐藏
                if !shown { hideAIChannel() }
            }
            .task {
                hideAIChannel()
                await channelChanged(channelStore.channel)
            }
            .navigationDestination(for: String.self) { tid in
                PostDetailView(tid: tid)
            }
        }
    }

    @ViewBuilder
    private var content: some View {
        switch channelStore.channel {
        case .hot, .recommend:
            recommendHotContent
        case .gambia:
            walkingContent
        case .ai:
            // AI工坊频道已隐藏（见 hideAIChannel），此处仅兜底重定向
            ProgressView()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .task {
                    hideAIChannel()
                    await channelChanged(channelStore.channel)
                }
        default:
            newsContent
        }
    }

    @ViewBuilder
    private var recommendHotContent: some View {
        if store.loading && store.posts.isEmpty && store.hotItems.isEmpty {
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if let error = store.errorMessage,
                  store.posts.isEmpty && store.hotItems.isEmpty {
            errorView(error) { Task { await store.load() } }
        } else if (channelStore.channel == .recommend && store.posts.isEmpty)
                    || (channelStore.channel == .hot && store.hotItems.isEmpty) {
            Text("暂无内容").foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                Color.clear.frame(height: 1).id(topAnchorID)
                if channelStore.channel == .recommend {
                    ForEach(Array(store.posts.enumerated()), id: \.element.tid) { index, post in
                        NavigationLink { PostDetailView(tid: post.tid) } label: {
                            PostRowView(post: post, alternate: index % 2 == 1)
                        }
                        .buttonStyle(.plain)
                        .onAppear {
                            prefetchAhead(store.posts, from: index) {
                                $0.images.first
                            }
                        }
                    }
                } else {
                    ForEach(Array(store.hotItems.enumerated()), id: \.element.tagId) { index, item in
                        NavigationLink {
                            HotTopicView(tagId: item.tagId, name: item.tagName)
                        } label: {
                            HotRowView(item: item, alternate: index % 2 == 1)
                        }
                        .buttonStyle(.plain)
                        .help("查看话题帖子")
                        .onAppear {
                            prefetchAhead(store.hotItems, from: index) {
                                $0.icon.isEmpty ? nil : $0.icon
                            }
                        }
                    }
                }
            
                }
                .padding(.horizontal, 14)
                .padding(.top, 1)
                .padding(.bottom, 12)
                .buttonStyle(.plain)
            }
            .refreshable { await refresh() }
            .scrollToTopOnTokenChange(scrollTopToken,
                                      anchorID: topAnchorID)
        }
    }

    private var scheduleTag: MatchTag? {
        switch channelStore.channel {
        case .nba: return .nba
        case .cba: return .cba
        case .lol: return .lol
        case .kog: return .kog
        case .val: return .val
        case .pubg: return .pubg
        case .epl, .fifa: return .epl
        case .chlg: return .ucl
        default: return nil
        }
    }

    @ViewBuilder
    private var newsContent: some View {
        if channelStore.loading && channelStore.newsItems.isEmpty {
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if let error = channelStore.errorMessage,
                  channelStore.newsItems.isEmpty {
            errorView(error) { Task { await channelStore.load(reset: true) } }
        } else if channelStore.newsItems.isEmpty {
            Text("暂无资讯").foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                Color.clear.frame(height: 1).id(topAnchorID)
                ForEach(Array(channelStore.newsItems.enumerated()), id: \.element.id) { index, item in
                    NavigationLink { PostDetailView(tid: item.tid) } label: {
                        HomeNewsRowView(item: item, alternate: index % 2 == 1)
                    }
                    .buttonStyle(.plain)
                    .onAppear {
                        prefetchAhead(channelStore.newsItems, from: index) {
                            $0.img.isEmpty ? nil : $0.img
                        }
                        // 距底部 8 行就预取下一页（哨兵在列表末尾、
                        // 仅提前 200pt，快速滚动时会撞上转圈等网络）；
                        // loadMore 自带 hasMore/防重入 guard，哨兵保留兜底。
                        if index >= channelStore.newsItems.count - 8 {
                            Task { await channelStore.loadMore() }
                        }
                    }
                }
                if channelStore.hasMore {
                    LoadMoreSentinel(isLoading: channelStore.loadingMore) {
                        Task { await channelStore.loadMore() }
                    }
                }
            
                }
                .padding(.horizontal, 14)
                .padding(.top, 1)
                .padding(.bottom, 12)
                .buttonStyle(.plain)
            }
            .refreshable { await refresh() }
            .scrollToTopOnTokenChange(scrollTopToken,
                                      anchorID: topAnchorID)
        }
    }

    @ViewBuilder
    private var walkingContent: some View {
        if channelStore.loading && channelStore.walkingPosts.isEmpty {
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if let error = channelStore.errorMessage,
                  channelStore.walkingPosts.isEmpty {
            errorView(error) { Task { await channelStore.load(reset: true) } }
        } else if channelStore.walkingPosts.isEmpty {
            Text("暂无帖子").foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                Color.clear.frame(height: 1).id(topAnchorID)
                ForEach(Array(channelStore.walkingPosts.enumerated()), id: \.element.tid) { index, post in
                    NavigationLink { PostDetailView(tid: post.tid) } label: {
                        PostRowView(post: post, alternate: index % 2 == 1)
                    }
                    .buttonStyle(.plain)
                    .onAppear {
                        prefetchAhead(channelStore.walkingPosts, from: index) {
                            $0.images.first
                        }
                        // 同资讯列表：距底部 8 行提前预取下一页
                        if index >= channelStore.walkingPosts.count - 8 {
                            Task { await channelStore.loadMore() }
                        }
                    }
                }
                if channelStore.hasMore {
                    LoadMoreSentinel(isLoading: channelStore.loadingMore) {
                        Task { await channelStore.loadMore() }
                    }
                }
            
                }
                .padding(.horizontal, 14)
                .padding(.top, 1)
                .padding(.bottom, 12)
                .buttonStyle(.plain)
            }
            .refreshable { await refresh() }
            .scrollToTopOnTokenChange(scrollTopToken,
                                      anchorID: topAnchorID)
        }
    }

    private func errorView(_ error: String, retry: @escaping () -> Void) -> some View {
        VStack(spacing: 12) {
            Text(error).foregroundStyle(.secondary)
            Button("重试", action: retry)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    /// AI工坊频道未移植，直接隐藏：从频道栏移除，
    /// 若当前正停在该频道则切回 NBA，避免落到占位页。
    private func hideAIChannel() {
        HomeChannelPreferences.shared.setEnabled(.ai, enabled: false)
        if channelStore.channel == .ai {
            channelStore.channel = .nba
        }
    }

    private func channelChanged(_ channel: HomeChannel) async {
        if channel == .ai {
            hideAIChannel()
            await channelChanged(channelStore.channel)
            return
        }
        // 先经 select 同步切选中态并换好新频道列表/清空旧列表，
        // 再拉推荐/热榜；顺序反了会出现新频道下挂旧列表的帧。
        await channelStore.select(channel)
        switch channel {
        case .recommend:
            store.tab = .recommend
            if store.posts.isEmpty { await store.load() }
        case .hot:
            store.tab = .hot
            if store.hotItems.isEmpty { await store.load() }
        default:
            break
        }
    }

    /// 双击当前频道：先回顶部，再刷新（与刷新钮/⌘R 同一路径）。
    private func doubleTapCurrentChannel() {
        scrollTopToken += 1
        Task { await refresh() }
    }

    /// 预取当前行下方 12 行的图片（约一屏多），滚动到时已在缓存。
    private func prefetchAhead<T>(_ items: [T], from index: Int,
                                  url: (T) -> String?) {
        let start = index + 1
        guard start < items.count else { return }
        let end = min(items.count, start + 12)
        FeedImagePrefetcher.prefetch(
            urlStrings: items[start..<end].compactMap(url))
    }

    private func refresh() async {
        switch channelStore.channel {
        case .recommend:
            store.tab = .recommend
            await store.load()
        case .hot:
            store.tab = .hot
            await store.load()
        default:
            await channelStore.load(reset: true)
        }
    }
}

struct PostRowView: View {
    let post: Post
    var alternate = false
    @Environment(\.fontScale) private var fontScale

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            VStack(alignment: .leading, spacing: 7) {
                // 标题恒占两行高、元信息恒一行高：行高与标题长短、
                // 有无配图无关，LazyVStack 估高准确，快速滚动不跳动。
                Text(post.title)
                    .scaledFont(15, weight: .semibold)
                    .lineSpacing(2)
                    .lineLimit(2)
                    .frame(maxWidth: .infinity,
                           minHeight: 40 * fontScale,
                           alignment: .topLeading)
                HStack(spacing: 12) {
                    if !post.username.isEmpty {
                        Text(post.username)
                    }
                    if !post.time.isEmpty {
                        Text(post.time)
                    }
                    Text("回复 \(post.replies)")
                    if post.lights > 0 {
                        Text("亮了 \(post.lights)")
                    }
                }
                .scaledFont(12)
                .foregroundStyle(.secondary)
                .lineLimit(1)
                .frame(maxWidth: .infinity,
                       minHeight: 16 * fontScale,
                       alignment: .leading)
            }
            Spacer()
            if let first = post.images.first, let url = URL(string: first) {
                AsyncImage(url: url) { phase in
                    if let image = phase.image {
                        image.resizable().scaledToFill()
                    } else {
                        Color.secondary.opacity(0.15)
                    }
                }
                .frame(width: 112, height: 74)
                .clipShape(RoundedRectangle(cornerRadius: 10))
            }
        }
        // 无配图时也占配图高（74），所有行等高
        .frame(maxWidth: .infinity, minHeight: 74, alignment: .leading)
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .feedCardStyle(alternate: alternate)
        .contentShape(Rectangle())
    }
}

private struct HotRowView: View {
    let item: HotItem
    var alternate = false
    @Environment(\.fontScale) private var fontScale

    var body: some View {
        HStack(spacing: 14) {
            Text("\(item.rank)")
                .scaledFont(15, weight: .heavy, monospacedDigit: true)
                .foregroundStyle(item.rank <= 3 ? Color.red : Color.secondary)
                .frame(width: 32)
            VStack(alignment: .leading, spacing: 3) {
                // 标题恒两行、热度恒一行占位，行高稳定
                Text(item.tagName)
                    .scaledFont(15, weight: .semibold)
                    .lineSpacing(2)
                    .lineLimit(2)
                    .frame(maxWidth: .infinity,
                           minHeight: 40 * fontScale,
                           alignment: .topLeading)
                Group {
                    if item.heat > 0 {
                        Text("热度 \(item.heat)")
                            .scaledFont(12)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    } else {
                        Color.clear
                    }
                }
                .frame(maxWidth: .infinity,
                       minHeight: 16 * fontScale,
                       alignment: .leading)
            }
            Spacer()
            if !item.icon.isEmpty, let url = URL(string: item.icon) {
                AsyncImage(url: url) { phase in
                    if let image = phase.image {
                        image.resizable().scaledToFill()
                    } else {
                        Color.secondary.opacity(0.15)
                    }
                }
                .frame(width: 48, height: 48)
                .clipShape(RoundedRectangle(cornerRadius: 8))
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 11)
        .frame(maxWidth: .infinity, alignment: .leading)
        .feedCardStyle(alternate: alternate)
        .contentShape(Rectangle())
    }
}


/// 热榜话题页：点热榜行进入，话题下帖子列表 + 分页
/// （对应 iOS TopicDetailView，复用 getTopicThreads）。
struct HotTopicView: View {
    let tagId: Int64
    let name: String
    @State private var posts: [Post] = []
    @State private var nextPage: Int32?
    @State private var loading = true
    @State private var loadingMore = false
    @State private var errorMessage: String?

    var body: some View {
        VStack(spacing: 0) {
            DetailTopBar(title: name)
            Group {
                if loading && posts.isEmpty {
                    LoadingErrorView()
                } else if let errorMessage, posts.isEmpty {
                    LoadingErrorView(error: errorMessage) {
                        Task { await loadInitial() }
                    }
                } else if posts.isEmpty {
                    LoadingErrorView(error: "这个话题暂时没有帖子")
                } else {
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 10) {
                            ForEach(Array(posts.enumerated()),
                                    id: \.element.tid) { index, post in
                                NavigationLink {
                                    PostDetailView(tid: post.tid)
                                } label: {
                                    PostRowView(post: post,
                                                alternate: index % 2 == 1)
                                }
                                .buttonStyle(.plain)
                                .onAppear {
                                    let start = index + 1
                                    if start < posts.count {
                                        FeedImagePrefetcher.prefetch(
                                            urlStrings: posts[start..<min(posts.count, start + 12)]
                                                .compactMap { $0.images.first })
                                    }
                                    // 距底部 8 行提前预取下一页，哨兵保留兜底
                                    if index >= posts.count - 8 {
                                        Task { await loadMore() }
                                    }
                                }
                            }
                            if nextPage != nil {
                                LoadMoreSentinel(isLoading: loadingMore) {
                                    Task { await loadMore() }
                                }
                            }
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 12)
                    }
                    .refreshable { await loadInitial() }
                }
            }
        }
        .task { if posts.isEmpty { await loadInitial() } }
    }

    private func loadInitial() async {
        if posts.isEmpty { loading = true }
        errorMessage = nil
        defer { loading = false }
        do {
            let page = try await Deps.shared.homeRepository
                .getTopicThreads(tagId: tagId, page: 1)
            var seen = Set<String>()
            posts = page.posts.filter { seen.insert($0.tid).inserted }
            nextPage = page.nextPage?.int32Value
        } catch {
            if posts.isEmpty { errorMessage = error.localizedDescription }
        }
    }

    private func loadMore() async {
        guard !loadingMore, let page = nextPage else { return }
        loadingMore = true
        defer { loadingMore = false }
        do {
            let result = try await Deps.shared.homeRepository
                .getTopicThreads(tagId: tagId, page: page)
            var seen = Set(posts.map(\.tid))
            posts += result.posts.filter { seen.insert($0.tid).inserted }
            nextPage = result.nextPage?.int32Value
        } catch {
            // 加载更多失败不清空已有列表，继续下滑可重试
        }
    }
}

/// 首页频道顶部赛程条：今天起未来几天比赛横向滑动，标题点进完整赛程。
struct HomeScheduleStrip: View {
    let tag: MatchTag
    @State private var days: [MatchDay] = []
    // 按住鼠标左键拖动滑动：offset 平移，无滚动条
    @State private var dragOffset: CGFloat = 0
    @State private var dragBase: CGFloat = 0
    @State private var isDragging = false
    /// 本次按压是否已发生拖动（>4pt）：松手后 300ms 内卡片点击一律作废，
    /// 拖动绝不误点进详情；纯单击（无拖动）正常进入。
    @State private var didDrag = false
    @State private var suppressTapUntil = Date.distantPast
    @State private var selectedMatch: MatchItem?
    @State private var containerWidth: CGFloat = 0
    @State private var contentHeight: CGFloat = 116
    @State private var loaded = false
    @State private var isHovering = false
    /// 赛程缓存：切回首页直接用缓存渲染，后台再刷新，不闪空不卡
    private static var cache: [String: [MatchDay]] = [:]

    private var flatMatches: [(day: MatchDay, match: MatchItem)] {
        days.flatMap { day in day.matches.map { (day, $0) } }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            // 加载中先占位（骨架卡），数据到达时下方列表不下跳；
            // 加载完确无赛程才整条隐藏
            if !days.isEmpty || !loaded {
                HStack(spacing: 6) {
                    NavigationLink {
                        ScheduleListView(tag: tag)
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "sportscourt")
                                .foregroundStyle(Color.hupuRed)
                            Text("赛程")
                                .scaledFont(13, weight: .bold)
                            Image(systemName: "chevron.right")
                                .scaledFont(10, weight: .bold)
                                .foregroundStyle(.secondary)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .help("查看完整赛程")
                    Spacer()
                    Button { scroll(by: -3) } label: {
                        Image(systemName: "chevron.left.circle.fill")
                            .scaledFont(16)
                            .foregroundStyle(.secondary)
                            .frame(width: 28, height: 28)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .disabled(days.isEmpty)
                    .help("向左滑动")
                    Button { scroll(by: 3) } label: {
                        Image(systemName: "chevron.right.circle.fill")
                            .scaledFont(16)
                            .foregroundStyle(.secondary)
                            .frame(width: 28, height: 28)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .disabled(days.isEmpty)
                    .help("向右滑动")
                }
                .padding(.horizontal, 16)
                .padding(.top, 10)
                // GeometryReader 限宽：内层 fixedSize 横排只在容器内平移裁剪，
                // 绝不把理想宽度（数千 pt）报给父布局撑爆窗口/侧边栏。
                GeometryReader { geo in
                    HStack(spacing: 10) {
                        if flatMatches.isEmpty {
                            // 占位骨架：与真实卡片同宽同高
                            ForEach(0..<3, id: \.self) { _ in
                                RoundedRectangle(cornerRadius: 12)
                                    .fill(Color.secondary.opacity(0.08))
                                    .frame(width: 220,
                                           height: contentHeight - 20)
                            }
                        }
                        ForEach(flatMatches, id: \.match.matchId) { entry in
                            Button {
                                // 拖动过的按压 / 松手后 300ms 内的点击全部作废
                                guard !didDrag, Date() >= suppressTapUntil
                                else { return }
                                selectedMatch = entry.match
                            } label: {
                                matchCard(entry.match, dayLabel: entry.day.label)
                            }
                            .buttonStyle(.plain)
                            .help("查看比赛详情")
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .fixedSize(horizontal: true, vertical: false)
                    .background(GeometryReader { inner in
                        Color.clear
                            .onAppear { contentHeight = inner.size.height }
                            .onChange(of: inner.size.height) { _, h in
                                contentHeight = h
                            }
                    })
                    .offset(x: dragOffset)
                    .frame(width: geo.size.width, height: contentHeight,
                           alignment: .leading)
                    .clipped()
                    .contentShape(Rectangle())
                    .simultaneousGesture(
                        DragGesture(minimumDistance: 4)
                            .onChanged { value in
                                if abs(value.translation.width) > 4
                                    || abs(value.translation.height) > 4 {
                                    didDrag = true
                                }
                                isDragging = true
                                NSCursor.closedHand.set()
                                dragOffset = clamped(dragBase + value.translation.width,
                                                     container: geo.size.width)
                            }
                            .onEnded { _ in
                                // 普通拖动跟手，松手即停
                                dragBase = dragOffset
                                NSCursor.openHand.set()
                                // 松手后 300ms 内禁用卡片点击，防拖动误点
                                suppressTapUntil = Date().addingTimeInterval(0.3)
                                Task {
                                    try? await Task.sleep(nanoseconds: 300_000_000)
                                    isDragging = false
                                    didDrag = false
                                }
                            }
                    )
                    .onHover { hovering in
                        isHovering = hovering
                        if hovering { NSCursor.openHand.push() }
                        else { NSCursor.pop() }
                    }
                    .onDisappear {
                        if isHovering {
                            NSCursor.pop()
                            isHovering = false
                        }
                        NSCursor.arrow.set()
                    }
                    .onAppear { containerWidth = geo.size.width }
                    .onChange(of: geo.size.width) { _, w in
                        containerWidth = w
                        dragOffset = clamped(dragOffset, container: w)
                        dragBase = dragOffset
                    }
                }
                .frame(height: contentHeight)
                .help("按住鼠标左键拖动查看更多赛程")
                Divider()
            }
        }
        .task(id: tag.businessId) { await load() }
        .navigationDestination(isPresented: Binding(
            get: { selectedMatch != nil },
            set: { if !$0 { selectedMatch = nil } }
        )) {
            if let selectedMatch {
                MatchDetailView(match: selectedMatch)
            }
        }
    }

    /// 卡片宽 220 + 间距 10，左右内边距各 16。
    private var contentWidth: CGFloat {
        let n = CGFloat(flatMatches.count)
        return n > 0 ? n * 220 + (n - 1) * 10 + 32 : 0
    }

    private func clamped(_ value: CGFloat, container: CGFloat) -> CGFloat {
        let minOffset = min(0, container - contentWidth)
        return min(0, max(minOffset, value))
    }

    private func scroll(by cards: Int) {
        withAnimation(.easeOut(duration: 0.18)) {
            dragOffset = clamped(dragOffset - CGFloat(cards) * 230, container: containerWidth)
        }
        dragBase = dragOffset
    }

    private func matchCard(_ match: MatchItem, dayLabel: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                StatusBadge(text: match.statusDesc.isEmpty ? match.competition : match.statusDesc,
                            color: match.isLive ? .hupuRed : .secondary)
                Text(dayLabel)
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                Spacer(minLength: 0)
            }
            ForEach(Array(match.sides.enumerated()), id: \.offset) { _, side in
                HStack(spacing: 7) {
                    RemoteLogoView(urlString: side.logo, size: 20)
                    Text(side.name)
                        .scaledFont(13, weight: .medium)
                        .lineLimit(1)
                    Spacer(minLength: 8)
                    Text(side.score.isEmpty ? "-" : side.score)
                        .scaledFont(14, weight: .bold, monospacedDigit: true)
                }
            }
        }
        .padding(12)
        .frame(width: 220, alignment: .leading)
        .cardStyle()
        .contentShape(Rectangle())
    }

    private func load() async {
        // 先用缓存立即渲染（切回首页零等待），再后台刷新；
        // 不清空 days，避免赛程条先消失再出现造成布局跳动
        if days.isEmpty, let cached = Self.cache[tag.businessId] {
            days = cached
        }
        // 英雄联盟频道合并 LOL/LPL/LCK 三个分区赛程，避免只看到一部分
        let tags: [MatchTag] = tag.businessId == "lol" ? [.lol, .lpl, .lck] : [tag]
        var byDate: [String: MatchDay] = [:]
        var seen = Set<String>()
        for t in tags {
            guard let schedule = try? await Deps.shared.matchScraper
                .fetchSchedule(tag: t) else { continue }
            for day in schedule.days {
                let fresh = day.matches.filter { seen.insert($0.matchId).inserted }
                guard !fresh.isEmpty else { continue }
                if let existing = byDate[day.date] {
                    byDate[day.date] = MatchDay(
                        date: day.date, label: existing.label,
                        matches: existing.matches + fresh)
                } else {
                    byDate[day.date] = MatchDay(
                        date: day.date, label: day.label, matches: fresh)
                }
            }
        }
        let allDays = byDate.values.sorted { $0.date < $1.date }
        loaded = true
        guard !allDays.isEmpty else { return }
        let fmt = DateFormatter()
        fmt.dateFormat = "yyyy-MM-dd"
        let monthAgo = fmt.string(from: Date().addingTimeInterval(-30 * 86400))
        // 近 30 天 + 全部未来赛程；休赛期无未来时显示最近 30 天（官方约 100 场全量）
        let window = allDays.filter { $0.date >= monthAgo }
        let fresh = window.isEmpty ? Array(allDays.suffix(30)) : window
        Self.cache[tag.businessId] = fresh
        days = fresh
    }
}

/// 完整赛程页：某分区近几天全部比赛（首页赛程标题点入）。
struct ScheduleListView: View {
    let tag: MatchTag
    @State private var days: [MatchDay] = []
    @State private var loading = true
    @State private var errorMessage: String?
    @State private var didInitialScroll = false

    var body: some View {
        VStack(spacing: 0) {
        DetailTopBar(title: "\(tag.label)赛程")
        Group {
            if loading && days.isEmpty {
                LoadingErrorView()
            } else if let errorMessage, days.isEmpty {
                LoadingErrorView(error: errorMessage) { Task { await load() } }
            } else if days.isEmpty {
                LoadingErrorView(error: "这个分区暂时没有赛程")
            } else {
                ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 18) {
                        ForEach(days, id: \.date) { day in
                            VStack(alignment: .leading, spacing: 10) {
                                SectionHeaderView(
                                    title: day.label,
                                    subtitle: "\(day.matches.count) 场")
                                ForEach(day.matches, id: \.matchId) { match in
                                    NavigationLink {
                                        MatchDetailView(match: match)
                                    } label: {
                                        ScheduleMatchRow(match: match)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .id(day.date)
                        }
                    }
                    .padding(16)
                    .frame(maxWidth: 860, alignment: .leading)
                    .frame(maxWidth: .infinity)
                }
                .refreshable { await load() }
                .onAppear {
                    // 只首次定位到今天，从比赛详情返回不重置滚动位置
                    guard !didInitialScroll else { return }
                    didInitialScroll = true
                    let fmt = DateFormatter()
                    fmt.dateFormat = "yyyy-MM-dd"
                    let today = fmt.string(from: Date())
                    let target = days.first(where: { $0.date >= today })?.date
                        ?? days.last?.date
                    if let target { proxy.scrollTo(target, anchor: .top) }
                }
                }
            }
        }
        }
        .task(id: tag.businessId) { await load() }
    }

    private func load() async {
        loading = true
        errorMessage = nil
        defer { loading = false }
        do {
            // 完整赛程：官方返回的全部场次都显示；英雄联盟合并 LOL/LPL/LCK
            let tags: [MatchTag] = tag.businessId == "lol" ? [.lol, .lpl, .lck] : [tag]
            var byDate: [String: MatchDay] = [:]
            var seen = Set<String>()
            for t in tags {
                let schedule = try await Deps.shared.matchScraper.fetchSchedule(tag: t)
                for day in schedule.days {
                    let fresh = day.matches.filter { seen.insert($0.matchId).inserted }
                    guard !fresh.isEmpty else { continue }
                    if let existing = byDate[day.date] {
                        byDate[day.date] = MatchDay(
                            date: day.date, label: existing.label,
                            matches: existing.matches + fresh)
                    } else {
                        byDate[day.date] = MatchDay(
                            date: day.date, label: day.label, matches: fresh)
                    }
                }
            }
            days = byDate.values.sorted { $0.date < $1.date }
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

private struct ScheduleMatchRow: View {
    let match: MatchItem

    var body: some View {
        HStack(spacing: 14) {
            VStack(alignment: .leading, spacing: 5) {
                ForEach(Array(match.sides.enumerated()), id: \.offset) { _, side in
                    HStack(spacing: 8) {
                        RemoteLogoView(urlString: side.logo, size: 22)
                        Text(side.name).scaledFont(13, weight: .medium).lineLimit(1)
                        Spacer(minLength: 8)
                        Text(side.score.isEmpty ? "-" : side.score)
                            .scaledFont(15, weight: .bold, monospacedDigit: true)
                    }
                }
            }
            Divider().frame(height: 44)
            VStack(alignment: .leading, spacing: 4) {
                StatusBadge(text: match.statusDesc.isEmpty ? "未开始" : match.statusDesc,
                            color: match.isLive ? .hupuRed : .secondary)
                if !match.competition.isEmpty {
                    Text(match.competition)
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
            .frame(width: 110, alignment: .leading)
            Image(systemName: "chevron.right")
                .scaledFont(11, weight: .semibold)
                .foregroundStyle(.secondary)
        }
        .padding(12)
        .cardStyle()
        .contentShape(Rectangle())
    }
}
