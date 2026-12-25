//
//  ZoneDetailView.swift
//  HupuXMac
//
//  专区帖子列表：最新回复 / 最新发布两种排序、分页加载、关注专区
//  （对应 iOS ZoneDetailView 的核心功能；球队专区赛程/榜单随评分页移植）。
//

import Shared
import Combine
import SwiftUI

@MainActor
final class ZoneDetailStore: ObservableObject {
    enum Sort: String, CaseIterable, Identifiable {
        case reply = "最新回复"
        case post = "最新发布"
        var id: String { rawValue }
        var zoneSort: ZoneSort { self == .reply ? .reply : .post }
    }

    @Published var sort: Sort = .reply
    @Published var detail: ZoneDetail?
    @Published var posts: [Post] = []
    @Published var loading = false
    @Published var loadingMore = false
    @Published var errorMessage: String?
    @Published var isFollowed = false
    @Published var notice: String?
    @Published private(set) var togglingFollow = false

    private var cursor: String?
    /// 切排序/刷新递增，作废在途旧排序请求；loading 中再请求则 pending 重拉
    private var generation = 0
    private var pendingReload = false
    let route: ZoneRoute

    init(route: ZoneRoute) { self.route = route }

    var hasMore: Bool { cursor != nil }

    func loadFirst() async {
        generation += 1
        cursor = nil
        guard !loading else {
            // 在途的是旧排序：作废它，完成后按新排序重拉
            pendingReload = true
            return
        }
        loading = true
        defer { loading = false }
        repeat {
            pendingReload = false
            let gen = generation
            let requestSort = sort
            errorMessage = nil
            do {
                let page = try await Deps.shared.zoneRepository.getZonePosts(
                    topicId: route.topicId, cursor: nil,
                    sort: requestSort.zoneSort)
                if gen == generation {
                    if requestSort == .reply {
                        detail = page.zoneDetail
                    }
                    var seen = Set<String>()
                    posts = page.posts.filter { seen.insert($0.tid).inserted }
                    cursor = page.nextCursor
                }
            } catch {
                if gen == generation, posts.isEmpty {
                    errorMessage = error.localizedDescription
                }
            }
            if gen == generation {
                await loadFollowState()
            }
        } while pendingReload
    }

    func loadMore() async {
        guard !loading, !loadingMore, let current = cursor else { return }
        let gen = generation
        let requestSort = sort
        loadingMore = true
        defer { loadingMore = false }
        guard let page = try? await Deps.shared.zoneRepository.getZonePosts(
            topicId: route.topicId, cursor: current,
            sort: requestSort.zoneSort),
              gen == generation else { return }
        var seen = Set(posts.map(\.tid))
        posts += page.posts.filter { seen.insert($0.tid).inserted }
        cursor = page.nextCursor
    }

    func loadFollowState() async {
        // 查询失败保留旧状态，不误报未关注
        if let value = try? await Deps.shared.followedZonesRepository
            .isFollowed(topicId: route.topicId) {
            isFollowed = value.boolValue
        }
    }

    func toggleFollow() async {
        guard !togglingFollow else { return }
        togglingFollow = true
        defer { togglingFollow = false }
        let zone = Zone(
            topicId: route.topicId,
            topicName: detail?.name ?? route.name,
            topicLogo: detail?.logo ?? route.logo,
            count: "",
            cateId: 0
        )
        do {
            try await Deps.shared.followedZonesRepository.toggle(zone: zone)
            notice = nil
            await loadFollowState()
        } catch {
            notice = "关注操作失败：\(error.localizedDescription)"
        }
    }
}

struct ZoneDetailView: View {
    @StateObject private var store: ZoneDetailStore
    @ObservedObject private var session = Session.shared
    @State private var showNewPost = false

    init(route: ZoneRoute) {
        _store = StateObject(wrappedValue: ZoneDetailStore(route: route))
    }

    var body: some View {
        VStack(spacing: 0) {
            DetailTopBar(title: store.detail?.name ?? store.route.name)
            if let detail = store.detail {
                header(detail)
                Divider()
            }

            HStack(spacing: 14) {
                Spacer()
                if TeamZoneService.target(for: store.route.topicId) != nil {
                    NavigationLink {
                        TeamZoneView(topicId: store.route.topicId,
                                     teamName: store.detail?.name ?? store.route.name)
                    } label: { Label("球队", systemImage: "sportscourt") }
                    .help("球队赛程 / 球员 / 数据 / 薪资")
                }
                if let league = SportsLeague.forZone(
                    store.route.topicId, name: store.detail?.name ?? store.route.name) {
                    NavigationLink {
                        LeagueStandingsView(league: league)
                    } label: { Label(league.tableTitle, systemImage: "list.number") }
                    .help("\(league.label)\(league.tableTitle)与球员榜")
                }
                Button { showNewPost = true } label: {
                    Label("发帖", systemImage: "square.and.pencil")
                }
                .buttonStyle(.plain)
                .disabled(!session.isLoggedIn)
                .help(session.isLoggedIn ? "在这个专区发帖" : "登录后可发帖")
                Button(store.isFollowed ? "已关注" : "关注") {
                    Task { await store.toggleFollow() }
                }
                .buttonStyle(.plain)
                .disabled(store.togglingFollow)
                Button { Task { await store.loadFirst() } } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .buttonStyle(.plain)
                .keyboardShortcut("r", modifiers: .command)
                .help("刷新 (⌘R)")
            }
            .padding(.horizontal, 16).padding(.top, 10)

            Picker("", selection: $store.sort) {
                ForEach(ZoneDetailStore.Sort.allCases) { sort in
                    Text(sort.rawValue).tag(sort)
                }
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            .frame(maxWidth: 280)
            .padding(.vertical, 10)

            if let notice = store.notice {
                Text(notice)
                    .scaledFont(12)
                    .foregroundStyle(Color.hupuRed)
                    .padding(.bottom, 8)
            }

            if store.loading && store.posts.isEmpty {
                Spacer()
                ProgressView()
                Spacer()
            } else if let error = store.errorMessage, store.posts.isEmpty {
                Spacer()
                VStack(spacing: 12) {
                    Text(error).foregroundStyle(.secondary)
                    Button("重试") { Task { await store.loadFirst() } }
                }
                Spacer()
            } else if store.posts.isEmpty {
                Spacer()
                Text("这个专区暂时没有帖子")
                    .foregroundStyle(.secondary)
                Spacer()
            } else {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 10) {
                    ForEach(Array(store.posts.enumerated()), id: \.element.tid) { index, post in
                        NavigationLink { PostDetailView(tid: post.tid) } label: {
                            PostRowView(post: post, alternate: index % 2 == 1)
                        }
                                            }
                    if store.hasMore {
                        LoadMoreSentinel(isLoading: store.loadingMore) {
                            Task { await store.loadMore() }
                        }
                    }
                
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)
                    .buttonStyle(.plain)
                }
                .refreshable { await store.loadFirst() }
            }
        }
        .sheet(isPresented: $showNewPost) {
            NewPostView(topicId: store.route.topicId,
                        zoneName: store.detail?.name ?? store.route.name) {
                Task { await store.loadFirst() }
            }
        }
        .task { await store.loadFirst() }
        .onChange(of: store.sort) { _, _ in
            store.posts = []
            Task { await store.loadFirst() }
        }
    }

    private func header(_ detail: ZoneDetail) -> some View {
        HStack(spacing: 14) {
            AsyncImage(url: URL(string: detail.logo)) { phase in
                if let image = phase.image {
                    image.resizable().scaledToFill()
                } else {
                    Color.secondary.opacity(0.15)
                }
            }
            .frame(width: 56, height: 56)
            .clipShape(RoundedRectangle(cornerRadius: 12))

            VStack(alignment: .leading, spacing: 4) {
                Text(detail.name).scaledFont(17, weight: .bold)
                if !detail.desc.isEmpty {
                    Text(detail.desc)
                        .scaledFont(12)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                }
                HStack(spacing: 12) {
                    if !detail.followedUserNum.isEmpty {
                        Text("关注 \(detail.followedUserNum)")
                    }
                    if !detail.allThreadNum.isEmpty {
                        Text("帖子 \(detail.allThreadNum)")
                    }
                }
                .scaledFont(11)
                .foregroundStyle(.secondary)
            }
            Spacer()
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 14)
    }
}
