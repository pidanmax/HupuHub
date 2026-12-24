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

@MainActor
final class HomeStore: ObservableObject {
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

    func load() async {
        guard !loading else { return }
        loading = true
        errorMessage = nil
        defer { loading = false }
        do {
            switch tab {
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
            errorMessage = error.localizedDescription
        }
    }
}

struct HomeView: View {
    @StateObject private var store = HomeStore()
    @StateObject private var channelStore = HomeChannelStore()
    @State private var showChannelManage = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                HomeChannelBar(selection: $channelStore.channel) { channel in
                    Task { await channelChanged(channel) }
                }
                Divider()
                content
            }
            .navigationTitle("首页")
            .toolbar {
                ToolbarItem {
                    Button {
                        showChannelManage = true
                    } label: {
                        Image(systemName: "slider.horizontal.3")
                    }
                    .help("频道管理")
                }
                ToolbarItem {
                    Button {
                        Task { await refresh() }
                    } label: {
                        Image(systemName: "arrow.clockwise")
                    }
                    .keyboardShortcut("r", modifiers: .command)
                    .help("刷新 (⌘R)")
                }
            }
            .sheet(isPresented: $showChannelManage) {
                HomeChannelManageView()
            }
            .task { await channelChanged(channelStore.channel) }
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
            VStack(spacing: 10) {
                Image(systemName: "cpu").font(.largeTitle).foregroundStyle(.secondary)
                Text("AI工坊频道暂未移植").foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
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
        } else {
            List {
                if channelStore.channel == .recommend {
                    ForEach(store.posts, id: \.tid) { post in
                        NavigationLink { PostDetailView(tid: post.tid) } label: {
                            PostRowView(post: post)
                        }
                    }
                } else {
                    ForEach(store.hotItems, id: \.tagId) { item in
                        HotRowView(item: item)
                    }
                }
            }
            .listStyle(.inset)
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
            List {
                if let tag = scheduleTag {
                    HomeScheduleStrip(tag: tag)
                        .listRowInsets(EdgeInsets())
                }
                ForEach(channelStore.newsItems) { item in
                    NavigationLink { PostDetailView(tid: item.tid) } label: {
                        HomeNewsRowView(item: item)
                    }
                }
                if channelStore.hasMore {
                    Button(channelStore.loadingMore ? "加载中…" : "加载更多") {
                        Task { await channelStore.loadMore() }
                    }
                    .disabled(channelStore.loadingMore)
                    .frame(maxWidth: .infinity)
                }
            }
            .listStyle(.inset)
        }
    }

    @ViewBuilder
    private var walkingContent: some View {
        if channelStore.loading && channelStore.walkingPosts.isEmpty {
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if let error = channelStore.errorMessage,
                  channelStore.walkingPosts.isEmpty {
            errorView(error) { Task { await channelStore.load(reset: true) } }
        } else {
            List {
                ForEach(channelStore.walkingPosts, id: \.tid) { post in
                    NavigationLink { PostDetailView(tid: post.tid) } label: {
                        PostRowView(post: post)
                    }
                }
                if channelStore.hasMore {
                    Button(channelStore.loadingMore ? "加载中…" : "加载更多") {
                        Task { await channelStore.loadMore() }
                    }
                    .disabled(channelStore.loadingMore)
                    .frame(maxWidth: .infinity)
                }
            }
            .listStyle(.inset)
        }
    }

    private func errorView(_ error: String, retry: @escaping () -> Void) -> some View {
        VStack(spacing: 12) {
            Text(error).foregroundStyle(.secondary)
            Button("重试", action: retry)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func channelChanged(_ channel: HomeChannel) async {
        switch channel {
        case .recommend:
            store.tab = .recommend
            if store.posts.isEmpty { await store.load() }
        case .hot:
            store.tab = .hot
            if store.hotItems.isEmpty { await store.load() }
        default:
            await channelStore.select(channel)
        }
    }

    private func refresh() async {
        switch channelStore.channel {
        case .hot, .recommend:
            await store.load()
        default:
            await channelStore.load(reset: true)
        }
    }
}

struct PostRowView: View {
    let post: Post

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            VStack(alignment: .leading, spacing: 5) {
                Text(post.title)
                    .font(.body.weight(.medium))
                    .lineLimit(2)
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
                .font(.caption)
                .foregroundStyle(.secondary)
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
                .frame(width: 96, height: 64)
                .clipShape(RoundedRectangle(cornerRadius: 8))
            }
        }
        .padding(.vertical, 6)
    }
}

private struct HotRowView: View {
    let item: HotItem

    var body: some View {
        HStack(spacing: 14) {
            Text("\(item.rank)")
                .font(.title3.weight(.heavy).monospacedDigit())
                .foregroundStyle(item.rank <= 3 ? Color.red : Color.secondary)
                .frame(width: 32)
            VStack(alignment: .leading, spacing: 3) {
                Text(item.tagName)
                    .font(.body.weight(.medium))
                    .lineLimit(2)
                if item.heat > 0 {
                    Text("热度 \(item.heat)")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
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
                .frame(width: 44, height: 44)
                .clipShape(RoundedRectangle(cornerRadius: 8))
            }
        }
        .padding(.vertical, 6)
    }
}


/// 首页频道顶部赛程条：近几天比赛横向滚动，点进比赛详情。
struct HomeScheduleStrip: View {
    let tag: MatchTag
    @State private var matches: [MatchItem] = []

    var body: some View {
        Group {
            if !matches.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        ForEach(matches, id: \.matchId) { match in
                            NavigationLink {
                                MatchDetailView(match: match)
                            } label: {
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(match.statusDesc.isEmpty ? match.competition : match.statusDesc)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                    ForEach(Array(match.sides.enumerated()), id: \.offset) { _, side in
                                        HStack(spacing: 6) {
                                            AsyncImage(url: URL(string: side.logo)) { phase in
                                                if let image = phase.image {
                                                    image.resizable().scaledToFit()
                                                } else {
                                                    Color.secondary.opacity(0.12)
                                                }
                                            }
                                            .frame(width: 18, height: 18)
                                            Text(side.name).lineLimit(1)
                                            Spacer()
                                            Text(side.score).fontWeight(.semibold)
                                        }
                                        .font(.callout)
                                    }
                                }
                                .padding(10)
                                .frame(width: 210, alignment: .leading)
                                .background(Color.secondary.opacity(0.08),
                                            in: RoundedRectangle(cornerRadius: 10))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                }
            }
        }
        .task(id: tag.businessId) { await load() }
    }

    private func load() async {
        guard let schedule = try? await Deps.shared.matchScraper.fetchSchedule(tag: tag)
        else { return }
        let fmt = DateFormatter()
        fmt.dateFormat = "yyyy-MM-dd"
        let today = fmt.string(from: Date())
        let tomorrow = fmt.string(from: Date().addingTimeInterval(86400))
        // 今天优先，没有就明天，再没有就最近一天
        let day = schedule.days.first { $0.date == today }
            ?? schedule.days.first { $0.date == tomorrow }
            ?? schedule.days.first { $0.date > today }
            ?? schedule.days.last
        matches = day?.matches ?? []
    }
}
