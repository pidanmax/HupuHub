//
//  ZoneDetailView.swift
//  HupuXMac
//
//  专区界面（官方 App 风格）：专区头部卡（图标/名称/简介/关注·帖子数/
//  关注按钮）+ 最新回复 / 最新发布 / 精华标签（选中虎扑红粗体 + 红下划条）
//  + 帖子卡片（标题/作者/时间/回复/亮了·推荐/图片缩略/置顶·精华徽标）。
//  「精华」与安卓版一致：在最新回复列表上筛推荐数 ≥ 20，不另发请求
//  （从最新发布切过来时才按最新回复重拉）。
//

import Shared
import Combine
import SwiftUI

@MainActor
final class ZoneDetailStore: ObservableObject {
    enum Sort: String, CaseIterable, Identifiable {
        case reply = "最新回复"
        case post = "最新发布"
        case essence = "精华"
        var id: String { rawValue }
        /// 精华是最新回复列表的本地筛选，请求仍走最新回复顺序
        var zoneSort: ZoneSort { self == .post ? .post : .reply }
    }

    /// 精华门槛：推荐数 ≥ 20（与安卓 ZoneDetailViewModel 一致）
    static let essenceMinRecommend: Int32 = 20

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
    /// 当前 posts 是否为最新回复顺序的数据（精华筛选的前提，
    /// 最新发布的数据没有推荐数，不能直接筛）
    private(set) var loadedIsReply = false
    let route: ZoneRoute

    init(route: ZoneRoute) { self.route = route }

    var hasMore: Bool { cursor != nil }

    /// 当前标签实际展示的帖子（精华 = 推荐数达标的子集）
    var displayedPosts: [Post] {
        sort == .essence
            ? posts.filter { $0.recommendNum >= Self.essenceMinRecommend }
            : posts
    }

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
                    if requestSort != .post {
                        detail = page.zoneDetail
                    }
                    var seen = Set<String>()
                    posts = page.posts.filter { seen.insert($0.tid).inserted }
                    cursor = page.nextCursor
                    loadedIsReply = requestSort != .post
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
    @State private var doubleTap = CurrentTabDoubleTap()
    /// 双击当前标签 / 点刷新时递增，列表滚回顶部
    @State private var scrollTopToken = 0

    init(route: ZoneRoute) {
        _store = StateObject(wrappedValue: ZoneDetailStore(route: route))
    }

    private var zoneName: String {
        if let name = store.detail?.name, !name.isEmpty { return name }
        return store.route.name
    }

    var body: some View {
        VStack(spacing: 0) {
            DetailTopBar(title: zoneName)
            header
            tabBar

            if let notice = store.notice {
                Text(notice)
                    .scaledFont(12)
                    .foregroundStyle(Color.hupuRed)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 20)
                    .padding(.top, 8)
            }

            content
        }
        .sheet(isPresented: $showNewPost) {
            NewPostView(topicId: store.route.topicId,
                        zoneName: zoneName) {
                Task { await store.loadFirst() }
            }
        }
        .task { await store.loadFirst() }
    }

    // MARK: - 专区头部

    /// 官方风格头部卡：浅红渐变底 + 图标/名称/简介/关注·帖子数 + 关注胶囊钮。
    /// detail 未回来时用路由带的名称/图标占位，避免头部跳动、关注钮缺席。
    private var header: some View {
        let detail = store.detail
        let logo = (detail?.logo.isEmpty == false) ? detail!.logo : store.route.logo
        return HStack(alignment: .center, spacing: 16) {
            zoneIcon(logo)
            VStack(alignment: .leading, spacing: 5) {
                Text(zoneName)
                    .scaledFont(19, weight: .bold)
                    .lineLimit(1)
                if let desc = detail?.desc, !desc.isEmpty {
                    Text(desc)
                        .scaledFont(12.5)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                }
                if let detail,
                   !detail.followedUserNum.isEmpty || !detail.allThreadNum.isEmpty {
                    HStack(spacing: 18) {
                        if !detail.followedUserNum.isEmpty {
                            stat(value: detail.followedUserNum, label: "关注")
                        }
                        if !detail.allThreadNum.isEmpty {
                            stat(value: detail.allThreadNum, label: "帖子")
                        }
                    }
                    .padding(.top, 2)
                }
            }
            Spacer(minLength: 12)
            followButton
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 16)
        .background(
            LinearGradient(
                colors: [Color.hupuRed.opacity(0.07),
                         Color.secondary.opacity(0.03)],
                startPoint: .topLeading, endPoint: .bottomTrailing),
            in: RoundedRectangle(cornerRadius: 16))
        .overlay(
            RoundedRectangle(cornerRadius: 16)
                .stroke(Color.hupuRed.opacity(0.10), lineWidth: 1))
        .padding(.horizontal, 14)
        .padding(.top, 12)
    }

    private func zoneIcon(_ logo: String) -> some View {
        AsyncImage(url: URL(string: logo)) { phase in
            if let image = phase.image {
                image.resizable().scaledToFill()
            } else {
                ZStack {
                    Color.hupuRed.opacity(0.08)
                    Text(String(zoneName.prefix(1)))
                        .scaledFont(24, weight: .bold)
                        .foregroundStyle(Color.hupuRed.opacity(0.65))
                }
            }
        }
        .frame(width: 64, height: 64)
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .overlay(
            RoundedRectangle(cornerRadius: 16)
                .stroke(Color.hupuRed.opacity(0.15), lineWidth: 1))
    }

    private func stat(value: String, label: String) -> some View {
        HStack(spacing: 4) {
            Text(value).scaledFont(13, weight: .bold)
            Text(label).scaledFont(11).foregroundStyle(.secondary)
        }
        .lineLimit(1)
    }

    private var followButton: some View {
        Button { Task { await store.toggleFollow() } } label: {
            HStack(spacing: 4) {
                Image(systemName: store.isFollowed ? "checkmark" : "plus")
                    .scaledFont(11, weight: .bold)
                Text(store.isFollowed ? "已关注" : "关注")
                    .scaledFont(13, weight: .semibold)
            }
            .foregroundStyle(store.isFollowed ? Color.hupuRed : Color.white)
            .padding(.horizontal, 16)
            .padding(.vertical, 7)
            .background(store.isFollowed
                        ? Color.hupuRed.opacity(0.10) : Color.hupuRed,
                        in: Capsule())
            .overlay(
                Capsule().stroke(
                    store.isFollowed ? Color.hupuRed.opacity(0.35) : Color.clear,
                    lineWidth: 1))
        }
        .buttonStyle(.plain)
        .disabled(store.togglingFollow)
        .opacity(store.togglingFollow ? 0.55 : 1)
        .help(store.isFollowed ? "取消关注这个专区" : "关注这个专区")
    }

    // MARK: - 标签行（最新回复 / 最新发布 / 精华 + 右侧操作）

    private var tabBar: some View {
        VStack(spacing: 0) {
            HStack(alignment: .center, spacing: 22) {
                ForEach(ZoneDetailStore.Sort.allCases) { tab in
                    tabButton(tab)
                }
                Spacer()
                if TeamZoneService.target(for: store.route.topicId) != nil {
                    NavigationLink {
                        TeamZoneView(topicId: store.route.topicId,
                                     teamName: zoneName)
                    } label: {
                        Text("球队").scaledFont(13).foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                    .help("球队赛程 / 球员 / 数据 / 薪资")
                }
                if let league = SportsLeague.forZone(
                    store.route.topicId, name: zoneName) {
                    NavigationLink {
                        LeagueStandingsView(league: league)
                    } label: {
                        Text(league.tableTitle)
                            .scaledFont(13).foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                    .help("\(league.label)\(league.tableTitle)与球员榜")
                }
                Button { showNewPost = true } label: {
                    Label("发帖", systemImage: "square.and.pencil")
                        .scaledFont(13, weight: .semibold)
                        .foregroundStyle(Color.hupuRed)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(Color.hupuRed.opacity(0.08), in: Capsule())
                        .overlay(Capsule().stroke(
                            Color.hupuRed.opacity(0.30), lineWidth: 1))
                }
                .buttonStyle(.plain)
                .disabled(!session.isLoggedIn)
                .opacity(session.isLoggedIn ? 1 : 0.45)
                .help(session.isLoggedIn ? "在这个专区发帖" : "登录后可发帖")
                Button { refreshToTop() } label: {
                    Image(systemName: "arrow.clockwise")
                        .scaledFont(13, weight: .semibold)
                        .foregroundStyle(.secondary)
                }
                .buttonStyle(.plain)
                .keyboardShortcut("r", modifiers: .command)
                .help("刷新 (⌘R)")
            }
            .padding(.horizontal, 20)
            Divider()
        }
        .padding(.top, 4)
    }

    /// 官方标签样式：选中虎扑红粗体 + 红色下划条，未选中灰字。
    private func tabButton(_ tab: ZoneDetailStore.Sort) -> some View {
        let selected = store.sort == tab
        return Button { tapTab(tab) } label: {
            VStack(spacing: 6) {
                Text(tab.rawValue)
                    .scaledFont(15, weight: selected ? .bold : .regular)
                    .foregroundStyle(selected ? Color.hupuRed : Color.secondary)
                    .fixedSize()
                Capsule()
                    .fill(selected ? Color.hupuRed : Color.clear)
                    .frame(width: 22, height: 3)
            }
            .padding(.top, 10)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .help(selected ? "双击刷新并回到顶部" : tab.rawValue)
    }

    private func tapTab(_ tab: ZoneDetailStore.Sort) {
        guard tab != store.sort else {
            if doubleTap.register(id: tab.rawValue, isCurrent: true) {
                refreshToTop()
            }
            return
        }
        _ = doubleTap.register(id: tab.rawValue, isCurrent: false)
        if tab != .post, store.loadedIsReply, !store.posts.isEmpty {
            // 最新回复 ↔ 精华共用同一份数据，本地切换不重拉
            store.sort = tab
            if tab == .essence {
                Task { await autoLoadEssence() }
            }
        } else {
            store.sort = tab
            store.posts = []
            Task {
                await store.loadFirst()
                if tab == .essence { await autoLoadEssence() }
            }
        }
    }

    /// 精华筛完为空时自动往后翻（最多 3 页），避免空列表无从下手。
    private func autoLoadEssence() async {
        var attempts = 0
        while store.sort == .essence, store.displayedPosts.isEmpty,
              store.hasMore, attempts < 3 {
            attempts += 1
            await store.loadMore()
        }
    }

    private func refreshToTop() {
        scrollTopToken += 1
        Task { await store.loadFirst() }
    }

    // MARK: - 帖子列表

    @ViewBuilder
    private var content: some View {
        if store.loading && store.posts.isEmpty {
            Spacer()
            VStack(spacing: 10) {
                ProgressView().tint(.hupuRed)
                Text("加载中…").scaledFont(12).foregroundStyle(.secondary)
            }
            Spacer()
        } else if let error = store.errorMessage, store.posts.isEmpty {
            Spacer()
            VStack(spacing: 12) {
                Image(systemName: "exclamationmark.triangle")
                    .scaledFont(26)
                    .foregroundStyle(.secondary)
                Text(error).scaledFont(13).foregroundStyle(.secondary)
                Button("重试") { Task { await store.loadFirst() } }
                    .buttonStyle(.borderedProminent)
                    .tint(.hupuRed)
            }
            Spacer()
        } else if store.displayedPosts.isEmpty {
            Spacer()
            VStack(spacing: 10) {
                if store.sort == .essence, store.loadingMore {
                    ProgressView().tint(.hupuRed)
                    Text("正在为你筛选精华…")
                        .scaledFont(12).foregroundStyle(.secondary)
                } else {
                    Text(store.sort == .essence
                         ? "暂无精华帖（推荐 ≥ \(ZoneDetailStore.essenceMinRecommend)）"
                         : "这个专区暂时没有帖子")
                        .scaledFont(13)
                        .foregroundStyle(.secondary)
                    if store.sort == .essence, store.hasMore {
                        Button("加载更多继续筛选") {
                            Task { await store.loadMore() }
                        }
                        .buttonStyle(.bordered)
                        .tint(.hupuRed)
                    }
                }
            }
            Spacer()
        } else {
            ScrollView {
                ScrollViewReader { proxy in
                    LazyVStack(alignment: .leading, spacing: 10) {
                        Color.clear.frame(height: 1).id("zone-top")
                        ForEach(Array(store.displayedPosts.enumerated()),
                                id: \.element.tid) { index, post in
                            NavigationLink {
                                PostDetailView(tid: post.tid)
                            } label: {
                                ZonePostCardView(post: post,
                                                 alternate: index % 2 == 1)
                            }
                            .buttonStyle(.plain)
                        }
                        if store.hasMore {
                            LoadMoreSentinel(isLoading: store.loadingMore) {
                                Task { await store.loadMore() }
                            }
                        }
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)
                    .onChange(of: scrollTopToken) { _, _ in
                        withAnimation {
                            proxy.scrollTo("zone-top", anchor: .top)
                        }
                    }
                }
            }
            .refreshable { await store.loadFirst() }
        }
    }
}

// MARK: - 帖子卡片

/// 专区帖子卡（官方样式）：徽标行（置顶/精华/视频/投票）+ 标题 +
/// 作者头像字/昵称/时间 + 回复/亮了·推荐，右侧图片缩略。
/// 注：专区接口暂不返回图片与置顶标记，缩略图/置顶徽标在数据
/// 具备时自动出现；精华按推荐数 ≥ 20 判定（与安卓一致）。
private struct ZonePostCardView: View {
    let post: Post
    var alternate = false

    private var isPinned: Bool {
        post.label.contains("置顶") || post.type.contains("置顶")
    }
    private var isEssence: Bool {
        post.recommendNum >= ZoneDetailStore.essenceMinRecommend
            || post.label.contains("精华")
    }
    private var extraLabel: String? {
        let label = post.label.trimmingCharacters(in: .whitespaces)
        guard !label.isEmpty, !label.contains("置顶"),
              !label.contains("精华") else { return nil }
        return label
    }

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            VStack(alignment: .leading, spacing: 8) {
                if isPinned || isEssence || post.isVideo || post.isVote
                    || extraLabel != nil {
                    HStack(spacing: 6) {
                        if isPinned { badge("置顶", solid: true) }
                        if isEssence { badge("精华", solid: false) }
                        if post.isVideo { chip("视频") }
                        if post.isVote { chip("投票") }
                        if let extraLabel {
                            Text(extraLabel)
                                .scaledFont(11, weight: .medium)
                                .foregroundStyle(Color.hupuRed)
                                .lineLimit(1)
                        }
                    }
                }
                Text(post.title)
                    .scaledFont(15, weight: .semibold)
                    .lineSpacing(2)
                    .lineLimit(2)
                metaRow
            }
            Spacer(minLength: 0)
            thumbnail
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .feedCardStyle(alternate: alternate)
        .contentShape(Rectangle())
    }

    private var metaRow: some View {
        HStack(spacing: 8) {
            if !post.username.isEmpty {
                Text(String(post.username.prefix(1)))
                    .scaledFont(10, weight: .bold)
                    .foregroundStyle(Color.hupuRed.opacity(0.8))
                    .frame(width: 20, height: 20)
                    .background(Color.hupuRed.opacity(0.10), in: Circle())
                Text(post.username)
                    .lineLimit(1)
            }
            if !post.time.isEmpty {
                Text(post.time).lineLimit(1)
            }
            Spacer(minLength: 8)
            HStack(spacing: 12) {
                HStack(spacing: 3) {
                    Image(systemName: "bubble.left")
                    Text("\(post.replies)")
                }
                if post.lights > 0 {
                    HStack(spacing: 3) {
                        Image(systemName: "flame.fill")
                            .foregroundStyle(Color.hupuRed.opacity(0.75))
                        Text("亮了 \(post.lights)")
                    }
                } else if post.recommendNum > 0 {
                    HStack(spacing: 3) {
                        Image(systemName: "flame.fill")
                            .foregroundStyle(Color.hupuRed.opacity(0.75))
                        Text("推荐 \(post.recommendNum)")
                    }
                }
            }
            .lineLimit(1)
            .fixedSize()
        }
        .scaledFont(12)
        .foregroundStyle(.secondary)
    }

    @ViewBuilder
    private var thumbnail: some View {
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
            .overlay(alignment: .center) {
                if post.isVideo {
                    Image(systemName: "play.circle.fill")
                        .scaledFont(26)
                        .foregroundStyle(.white.opacity(0.92))
                        .shadow(radius: 3)
                }
            }
            .overlay(alignment: .bottomTrailing) {
                if post.images.count > 1 {
                    Text("\(post.images.count)图")
                        .scaledFont(10, weight: .medium)
                        .foregroundStyle(.white)
                        .padding(.horizontal, 5)
                        .padding(.vertical, 2)
                        .background(Color.black.opacity(0.45), in: Capsule())
                        .padding(5)
                }
            }
        }
    }

    private func badge(_ text: String, solid: Bool) -> some View {
        Text(text)
            .scaledFont(10.5, weight: .bold)
            .foregroundStyle(solid ? Color.white : Color.hupuRed)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(solid ? Color.hupuRed
                              : Color.hupuRed.opacity(0.08),
                        in: Capsule())
            .overlay(Capsule().stroke(
                solid ? Color.clear : Color.hupuRed.opacity(0.35),
                lineWidth: 1))
    }

    private func chip(_ text: String) -> some View {
        Text(text)
            .scaledFont(10.5, weight: .medium)
            .foregroundStyle(.secondary)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(Color.secondary.opacity(0.10),
                        in: RoundedRectangle(cornerRadius: 4))
    }
}
