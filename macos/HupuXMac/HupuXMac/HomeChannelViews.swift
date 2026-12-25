//
//  HomeChannelViews.swift
//  HupuXMac
//
//  首页频道资讯视图（对应 iOS HomeChannelViews 核心列表）：
//  频道横向切换、官方资讯列表、步行街、分页加载、频道管理。
//  未移植：频道顶部赛程卡、联赛数据榜入口。
//

import Shared
import Combine
import SwiftUI

@MainActor
final class HomeChannelStore: ObservableObject {
    /// 常驻单例：切回首页保留频道与资讯缓存，不重新拉数据
    static let shared = HomeChannelStore()
    @Published var channel: HomeChannel = .nba
    @Published var newsItems: [HomeNewsItem] = []
    @Published var walkingPosts: [Post] = []
    @Published var loading = false
    @Published var loadingMore = false
    @Published var hasMore = false
    @Published var errorMessage: String?

    private var preCount = 0
    private var walkingCursor: String?

    /// 频道缓存连分页状态一起存，切回时 loadMore 才能从正确位置续拉
    private struct ChannelCache {
        var newsItems: [HomeNewsItem] = []
        var walkingPosts: [Post] = []
        var preCount = 0
        var walkingCursor: String?
        var hasMore = false
    }
    private var cache: [HomeChannel: ChannelCache] = [:]
    /// 切频道/刷新递增，作废在途旧频道请求
    private var generation = 0
    /// newsItems / walkingPosts 当前实际属于哪个频道（nil = 无数据）。
    /// 绝不能用 `channel` 推断数据归属：`channel` 是选中态，可能已先被
    /// 改成新频道而列表里还是旧频道数据。旧实现正是这样把旧频道资讯
    /// 按新频道键写入缓存、随即命中缓存返回，切换后永远不发请求，
    /// 列表卡在旧频道（赛程条按频道 id 重建所以看起来正常）。
    private var loadedChannel: HomeChannel?

    var isNewsChannel: Bool { channel.newsTagCode != nil }

    private func snapshotCurrentChannel() {
        guard let owner = loadedChannel,
              !newsItems.isEmpty || !walkingPosts.isEmpty else { return }
        cache[owner] = ChannelCache(
            newsItems: newsItems, walkingPosts: walkingPosts,
            preCount: preCount, walkingCursor: walkingCursor,
            hasMore: hasMore)
    }

    /// 切换频道（资讯/步行街/推荐/热榜统一入口，`channel` 的唯一写入方）。
    /// 同步段内先按数据归属存缓存、再改选中态并换上新频道数据或清空，
    /// 保证任何一帧都不会出现「新频道标题 + 旧频道列表」。
    func select(_ newChannel: HomeChannel) async {
        generation += 1
        snapshotCurrentChannel()
        channel = newChannel
        errorMessage = nil
        loading = false
        loadingMore = false
        // 推荐/热榜走 HomeStore，这里只切选中态；
        // 已加载的资讯保留在 loadedChannel 名下，切回时直接复用。
        guard newChannel.newsTagCode != nil || newChannel == .gambia else {
            return
        }
        if loadedChannel == newChannel,
           !newsItems.isEmpty || !walkingPosts.isEmpty {
            return
        }
        if let cached = cache[newChannel],
           !cached.newsItems.isEmpty || !cached.walkingPosts.isEmpty {
            newsItems = cached.newsItems
            walkingPosts = cached.walkingPosts
            preCount = cached.preCount
            walkingCursor = cached.walkingCursor
            hasMore = cached.hasMore
            loadedChannel = newChannel
            return
        }
        newsItems = []
        walkingPosts = []
        preCount = 0
        walkingCursor = nil
        hasMore = false
        loadedChannel = nil
        await load(reset: true)
    }

    func load(reset: Bool) async {
        if reset { generation += 1 }
        let gen = generation
        let requestChannel = channel
        if reset {
            preCount = 0
            walkingCursor = nil
            if loadedChannel != requestChannel {
                // 当前列表属于别的频道（或为空）：只能换上本频道缓存，
                // 绝不把旧频道列表留在新频道下展示/误判 loading 已结束。
                // 同频道刷新则保留现有列表（含已加载更多的部分）边拉边看。
                newsItems = cache[requestChannel]?.newsItems ?? []
                walkingPosts = cache[requestChannel]?.walkingPosts ?? []
                loadedChannel = newsItems.isEmpty && walkingPosts.isEmpty
                    ? nil : requestChannel
            }
            // 清掉另一类列表的残留，避免 loading/空状态判断被旧数据干扰
            if requestChannel.newsTagCode != nil {
                walkingPosts = []
            } else if requestChannel == .gambia {
                newsItems = []
            }
        }
        let requestPreCount = reset ? 0 : preCount
        let requestCursor = reset ? nil : walkingCursor
        loading = newsItems.isEmpty && walkingPosts.isEmpty
        errorMessage = nil
        defer { if gen == generation { loading = false } }
        do {
            if let tag = requestChannel.newsTagCode {
                let page = try await HomeFeedService.shared.fetchNewsChannel(
                    tagCode: tag, preCount: requestPreCount)
                guard gen == generation, channel == requestChannel else { return }
                if reset {
                    newsItems = page.items
                } else {
                    var seen = Set(newsItems.map(\.tid))
                    newsItems += page.items.filter { seen.insert($0.tid).inserted }
                }
                preCount = requestPreCount + page.rawCount
                hasMore = page.hasMore
                loadedChannel = requestChannel
                snapshotCurrentChannel()
            } else if requestChannel == .gambia {
                let page = try await HomeFeedService.shared.fetchWalkingStreet(
                    cursor: requestCursor)
                guard gen == generation, channel == requestChannel else { return }
                if reset {
                    walkingPosts = page.posts
                } else {
                    var seen = Set(walkingPosts.map(\.tid))
                    walkingPosts += page.posts.filter { seen.insert($0.tid).inserted }
                }
                walkingCursor = page.nextCursor
                hasMore = page.hasMore
                loadedChannel = requestChannel
                snapshotCurrentChannel()
            }
        } catch {
            guard gen == generation, channel == requestChannel else { return }
            if newsItems.isEmpty && walkingPosts.isEmpty {
                errorMessage = error.localizedDescription
            }
            hasMore = false
        }
    }

    func loadMore() async {
        guard hasMore, !loading, !loadingMore else { return }
        loadingMore = true
        let gen = generation
        await load(reset: false)
        // 期间切过频道则 loadingMore 已由 select 复位/归新频道所有，
        // 旧请求的收尾不能清掉新频道的加载中状态
        if gen == generation { loadingMore = false }
    }
}

struct HomeChannelBar: View {
    /// 只读选中态：由 HomeChannelStore.select 统一写入。
    /// 这里绝不能先改 selection 再回调 onSelect——那会让 store 在
    /// 快照旧列表时误以为数据已属于新频道（本次卡旧频道的根源）。
    let selection: HomeChannel
    var onSelect: (HomeChannel) -> Void
    /// 双击当前频道：刷新并回顶部（单击当前频道仍走 onSelect 原行为）
    var onDoubleTapCurrent: (HomeChannel) -> Void = { _ in }
    @State private var doubleTap = CurrentTabDoubleTap()

    var body: some View {
        DraggableHBar { suppressTap in
            HStack(spacing: 6) {
                ForEach(HomeChannelPreferences.shared.visibleChannels) { channel in
                    Button {
                        guard !suppressTap else { return }
                        if doubleTap.register(
                            id: channel.rawValue,
                            isCurrent: selection == channel) {
                            onDoubleTapCurrent(channel)
                            return
                        }
                        onSelect(channel)
                    } label: {
                        Text(channel.title)
                            .scaledFont(14, weight: selection == channel ? .bold : .regular)
                            .foregroundStyle(selection == channel
                                             ? Color.white : Color.primary)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background {
                                if selection == channel {
                                    Capsule().fill(Color.hupuRed)
                                } else {
                                    Capsule().fill(Color.secondary.opacity(0.10))
                                }
                            }
                    }
                    .buttonStyle(.plain)
                    .help(selection == channel
                          ? "双击刷新并回到顶部" : channel.title)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 6)
        }
    }
}

struct HomeNewsRowView: View {
    let item: HomeNewsItem
    var alternate = false
    @Environment(\.fontScale) private var fontScale

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            VStack(alignment: .leading, spacing: 7) {
                // 徽标行恒占位（无徽标也留高）、标题恒两行、
                // 元信息恒一行：行高与内容无关，滚动估高准确不跳动。
                HStack(spacing: 6) {
                    if item.isPinned {
                        Text("置顶")
                            .scaledFont(11, weight: .bold)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 5).padding(.vertical, 1)
                            .background(Color.red, in: Capsule())
                    }
                    ForEach(item.badges, id: \.name) { badge in
                        Text(badge.name)
                            .scaledFont(11)
                            .foregroundStyle(Color(hexString: badge.colorHex))
                            .lineLimit(1)
                    }
                }
                .frame(maxWidth: .infinity,
                       minHeight: 17 * fontScale,
                       alignment: .leading)
                Text(item.title)
                    .scaledFont(15, weight: .semibold)
                    .lineSpacing(2)
                    .lineLimit(2)
                    .frame(maxWidth: .infinity,
                           minHeight: 40 * fontScale,
                           alignment: .topLeading)
                HStack(spacing: 12) {
                    if !item.publishTime.isEmpty { Text(item.publishTime) }
                    Text("回复 \(item.replies)")
                    if item.lights > 0 { Text("亮了 \(item.lights)") }
                    if item.isVideo {
                        Label("视频", systemImage: "play.rectangle")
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
            if !item.img.isEmpty, let url = URL(string: item.img) {
                AsyncImage(url: url) { phase in
                    if let image = phase.image {
                        image.resizable().scaledToFill()
                    } else {
                        Color.secondary.opacity(0.15)
                    }
                }
                .frame(width: 124, height: 82)
                .clipShape(RoundedRectangle(cornerRadius: 10))
            }
        }
        // 无配图时也占配图高（82），所有行等高
        .frame(maxWidth: .infinity, minHeight: 82, alignment: .leading)
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .feedCardStyle(alternate: alternate)
        .contentShape(Rectangle())
    }
}

extension Color {
    init(hexString: String) {
        var hex = hexString.trimmingCharacters(in: .whitespaces)
        if hex.hasPrefix("#") { hex.removeFirst() }
        var value: UInt64 = 0
        Scanner(string: hex).scanHexInt64(&value)
        let r = Double((value >> 16) & 0xFF) / 255
        let g = Double((value >> 8) & 0xFF) / 255
        let b = Double(value & 0xFF) / 255
        self.init(red: r, green: g, blue: b)
    }
}

/// 频道管理：显隐与排序（对应 iOS 顶部 ≡ 频道管理）。
struct HomeChannelManageView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var refreshToken = 0

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("频道管理").scaledFont(13, weight: .semibold)
                Spacer()
                Button("恢复默认") {
                    HomeChannelPreferences.shared.resetToDefault()
                    refreshToken += 1
                }
                Button("完成") { dismiss() }
                    .buttonStyle(.borderedProminent)
            }
            .padding(14)
            Divider()
            List {
                ForEach(HomeChannelPreferences.shared.allOrdered) { channel in
                    HStack(spacing: 10) {
                        Image(systemName: channel.sidebarIcon)
                            .frame(width: 22)
                            .foregroundStyle(.secondary)
                        Text(channel.title)
                        if channel.isCore {
                            Text("核心").scaledFont(11).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Button {
                            HomeChannelPreferences.shared.moveUp(channel)
                            refreshToken += 1
                        } label: { Image(systemName: "chevron.up") }
                        .disabled(!HomeChannelPreferences.shared.canMoveUp(channel))
                        Button {
                            HomeChannelPreferences.shared.moveDown(channel)
                            refreshToken += 1
                        } label: { Image(systemName: "chevron.down") }
                        .disabled(!HomeChannelPreferences.shared.canMoveDown(channel))
                        Toggle("", isOn: Binding(
                            get: { HomeChannelPreferences.shared.isEnabled(channel) },
                            set: {
                                HomeChannelPreferences.shared.setEnabled(
                                    channel, enabled: $0)
                                refreshToken += 1
                            }))
                        .labelsHidden()
                        .disabled(channel.isCore)
                    }
                    .buttonStyle(.plain)
                }
            }
            .listStyle(.inset)
            .id(refreshToken)
        }
        .frame(width: 460, height: 520)
    }
}
