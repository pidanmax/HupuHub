//
//  SearchView.swift
//  HupuXMac
//
//  搜索：热搜、搜索历史，帖子（综合/最新/最热）/ 专区 / 用户三种范围，
//  分页加载（对应 iOS SearchView 核心功能）。
//

import Shared
import Combine
import SwiftUI

@MainActor
final class SearchStore: ObservableObject {
    enum Scope: String, CaseIterable, Identifiable {
        case posts = "帖子"
        case zones = "专区"
        case users = "用户"
        var id: String { rawValue }
    }

    enum Sort: String, CaseIterable, Identifiable {
        case general = "综合"
        case latest = "最新"
        case hot = "最热"
        var id: String { rawValue }
        var searchSort: SearchSort {
            switch self {
            case .general: return .general
            case .latest: return .latest
            case .hot: return .hot
            }
        }
    }

    @Published var query = ""
    @Published var scope: Scope = .posts
    @Published var sort: Sort = .general
    @Published var hotSearches: [String] = []
    @Published var history: [String] = []
    @Published var postHits: [PostSearchHit] = []
    @Published var zones: [Zone] = []
    @Published var users: [UserProfile] = []
    @Published var loading = false
    @Published var hasMore = false
    @Published var errorMessage: String?
    @Published var searchedQuery = ""

    private var page: Int32 = 1
    /// 输入防抖任务：停输 400ms 才发请求，连续打字不刷接口
    private var debounceTask: Task<Void, Never>?
    /// 每次新搜索/清除递增，旧请求回来时 generation 不符直接丢弃
    private var generation = 0
    private static let historyKey = "search.history"

    init() {
        history = UserDefaults.standard.stringArray(forKey: Self.historyKey) ?? []
    }

    func loadHotSearches() async {
        guard hotSearches.isEmpty else { return }
        hotSearches = (try? await Deps.shared.hupuScraper.fetchHotSearches()) ?? []
    }

    /// 输入即搜（防抖）：停输 400ms 后自动搜索；
    /// 与已搜词相同、或清空输入时不发请求。
    func scheduleDebouncedSearch() {
        debounceTask?.cancel()
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !term.isEmpty, term != searchedQuery else { return }
        debounceTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 400_000_000)
            guard !Task.isCancelled, let self else { return }
            await self.search(term)
        }
    }

    func search(_ term: String) async {
        debounceTask?.cancel()
        let trimmed = term.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        generation += 1
        let gen = generation
        query = trimmed
        searchedQuery = trimmed
        saveHistory(trimmed)
        page = 1
        postHits = []
        zones = []
        users = []
        hasMore = false
        await loadPage(generation: gen)
    }

    /// 清除按钮：清结果并作废在途请求，避免旧结果回填。
    func clearSearch() {
        debounceTask?.cancel()
        generation += 1
        query = ""
        searchedQuery = ""
        postHits = []
        zones = []
        users = []
        hasMore = false
        errorMessage = nil
        loading = false
        page = 1
    }

    func loadMore() async {
        guard hasMore, !loading else { return }
        await loadPage(generation: generation)
    }

    private func loadPage(generation gen: Int) async {
        // 捕获本次请求的参数，await 期间 scope/sort/query 变化不污染结果
        let requestScope = scope
        let requestSort = sort
        let requestQuery = searchedQuery
        let requestPage = page
        loading = true
        errorMessage = nil
        defer { if gen == generation { loading = false } }
        do {
            switch requestScope {
            case .posts:
                let result = try await Deps.shared.hupuScraper.searchPosts(
                    query: requestQuery, page: requestPage,
                    sort: requestSort.searchSort)
                guard gen == generation else { return }
                var seen = Set(postHits.map(\.post.tid))
                postHits += result.hits.filter { seen.insert($0.post.tid).inserted }
                hasMore = result.hasMore
            case .zones:
                let categories = try await Deps.shared.zoneRepository.getZoneList()
                guard gen == generation else { return }
                var seen = Set<Int32>()
                zones = categories.flatMap(\.zones)
                    .filter { $0.topicName.localizedStandardContains(requestQuery) }
                    .filter { seen.insert($0.topicId).inserted }
                hasMore = false
            case .users:
                let result = try await Deps.shared.hupuScraper.searchUsers(
                    query: requestQuery, page: requestPage)
                guard gen == generation else { return }
                var matches = result.users
                // 输入的是 ID 时，补上精确匹配的用户
                if requestPage == 1,
                   let exact = try? await Deps.shared.desktopScraper
                       .fetchUserProfile(uid: requestQuery),
                   !exact.nickname.isEmpty,
                   !matches.contains(where: { $0.uid == exact.uid }) {
                    matches.insert(exact, at: 0)
                }
                guard gen == generation else { return }
                var seen = Set(users.map(\.uid))
                users += matches.filter { seen.insert($0.uid).inserted }
                hasMore = result.hasMore
            }
            if gen == generation { page = requestPage + 1 }
        } catch {
            guard gen == generation else { return }
            if postHits.isEmpty && zones.isEmpty && users.isEmpty {
                errorMessage = error.localizedDescription
            }
            hasMore = false
        }
    }

    private func saveHistory(_ term: String) {
        history.removeAll { $0 == term }
        history.insert(term, at: 0)
        history = Array(history.prefix(12))
        UserDefaults.standard.set(history, forKey: Self.historyKey)
    }

    func clearHistory() {
        history = []
        UserDefaults.standard.removeObject(forKey: Self.historyKey)
    }
}

struct SearchView: View {
    @StateObject private var store = SearchStore()
    @FocusState private var searchFocused: Bool

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                searchBar
                tabBar
                Divider()
                content
            }
            .navigationDestination(for: String.self) { tid in
                PostDetailView(tid: tid)
            }
            .navigationDestination(for: ZoneRoute.self) { route in
                ZoneDetailView(route: route)
            }
        }
        .task { await store.loadHotSearches() }
        .onChange(of: store.query) { _, _ in
            store.scheduleDebouncedSearch()
        }
        .onChange(of: store.scope) { _, _ in
            if !store.searchedQuery.isEmpty {
                Task { await store.search(store.searchedQuery) }
            }
        }
        .onChange(of: store.sort) { _, _ in
            if store.scope == .posts, !store.searchedQuery.isEmpty {
                Task { await store.search(store.searchedQuery) }
            }
        }
    }

    // MARK: 搜索框与标签栏

    private var searchBar: some View {
        HStack(spacing: 10) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .scaledFont(14, weight: .semibold)
                    .foregroundStyle(searchFocused ? Color.hupuRed : .secondary)
                TextField("搜索帖子、专区、用户", text: $store.query)
                    .textFieldStyle(.plain)
                    .scaledFont(14)
                    .focused($searchFocused)
                    .onSubmit {
                        Task { await store.search(store.query) }
                    }
                if !store.query.isEmpty {
                    Button {
                        store.clearSearch()
                        searchFocused = true
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .scaledFont(14)
                            .foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                    .help("清除")
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(Color.secondary.opacity(0.08), in: Capsule())
            .overlay(Capsule().stroke(
                searchFocused ? Color.hupuRed.opacity(0.6)
                              : Color.secondary.opacity(0.15),
                lineWidth: 1))

            Button("搜索") {
                Task { await store.search(store.query) }
            }
            .buttonStyle(.borderedProminent)
            .tint(.hupuRed)
            .controlSize(.large)
            .disabled(store.query.trimmingCharacters(
                in: .whitespacesAndNewlines).isEmpty)
        }
        .padding(.horizontal, 16)
        .topBarRow()
        .frame(maxWidth: 860)
        .frame(maxWidth: .infinity)
    }

    private var tabBar: some View {
        DraggableHBar { suppress in
            HStack(spacing: 8) {
                ForEach(SearchStore.Scope.allCases) { scope in
                    tabChip(scope.rawValue,
                            selected: store.scope == scope) {
                        guard !suppress else { return }
                        store.scope = scope
                    }
                }
                if store.scope == .posts {
                    Divider().frame(height: 18).padding(.horizontal, 2)
                    ForEach(SearchStore.Sort.allCases) { sort in
                        tabChip(sort.rawValue,
                                selected: store.sort == sort,
                                small: true) {
                            guard !suppress else { return }
                            store.sort = sort
                        }
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 4)
        }
        .padding(.bottom, 8)
    }

    private func tabChip(_ title: String, selected: Bool,
                         small: Bool = false,
                         action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .scaledFont(small ? 12 : 13,
                            weight: selected ? .bold : .medium)
                .foregroundStyle(selected ? .white : .primary)
                .lineLimit(1)
                .padding(.horizontal, small ? 12 : 16)
                .padding(.vertical, small ? 5 : 7)
                .background(selected ? Color.hupuRed
                                     : Color.secondary.opacity(0.08),
                            in: Capsule())
                .overlay(Capsule().stroke(
                    selected ? Color.clear
                             : Color.secondary.opacity(0.15),
                    lineWidth: 1))
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    // MARK: 内容

    @ViewBuilder
    private var content: some View {
        if store.searchedQuery.isEmpty {
            ScrollView {
                VStack(alignment: .leading, spacing: 26) {
                    if !store.history.isEmpty {
                        VStack(alignment: .leading, spacing: 12) {
                            HStack {
                                SectionHeaderView(title: "搜索历史")
                                Button("清空") { store.clearHistory() }
                                    .buttonStyle(.plain)
                                    .scaledFont(12)
                                    .foregroundStyle(.secondary)
                            }
                            chipGrid(store.history, icon: "clock")
                        }
                    }
                    if !store.hotSearches.isEmpty {
                        VStack(alignment: .leading, spacing: 12) {
                            SectionHeaderView(title: "热门搜索",
                                              subtitle: "大家都在搜")
                            hotGrid
                        }
                    }
                    if store.history.isEmpty && store.hotSearches.isEmpty {
                        emptyState(icon: "magnifyingglass",
                                   title: "搜索虎扑",
                                   hint: "帖子、专区、用户，输入关键词开始搜索")
                    }
                }
                .padding(20)
                .frame(maxWidth: 860, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
        } else if store.loading && store.postHits.isEmpty
                    && store.zones.isEmpty && store.users.isEmpty {
            LoadingErrorView()
        } else if let error = store.errorMessage {
            LoadingErrorView(error: error) {
                Task { await store.search(store.searchedQuery) }
            }
        } else if currentIsEmpty {
            emptyState(icon: "tray",
                       title: "未找到「\(store.searchedQuery)」相关\(store.scope.rawValue)",
                       hint: "换个关键词，或切换上方分类试试")
        } else {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                    switch store.scope {
                    case .posts:
                        ForEach(Array(store.postHits.enumerated()),
                                id: \.element.post.tid) { index, hit in
                            NavigationLink {
                                PostDetailView(tid: hit.post.tid)
                            } label: {
                                VStack(alignment: .leading, spacing: 6) {
                                    PostRowView(post: hit.post,
                                                alternate: index % 2 == 1)
                                    if !hit.excerpt.isEmpty {
                                        Text(HTMLText.parse(hit.excerpt).text)
                                            .scaledFont(12)
                                            .foregroundStyle(.secondary)
                                            .lineLimit(2)
                                            .padding(.horizontal, 14)
                                    }
                                }
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    case .zones:
                        ForEach(store.zones, id: \.topicId) { zone in
                            NavigationLink {
                                ZoneDetailView(route: ZoneRoute(
                                    topicId: zone.topicId,
                                    name: zone.topicName,
                                    logo: zone.topicLogo))
                            } label: {
                                HStack(spacing: 12) {
                                    AsyncImage(url: URL(string: zone.topicLogo)) { phase in
                                        if let image = phase.image {
                                            image.resizable().scaledToFill()
                                        } else {
                                            Color.secondary.opacity(0.12)
                                        }
                                    }
                                    .frame(width: 44, height: 44)
                                    .clipShape(RoundedRectangle(cornerRadius: 10))
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(zone.topicName)
                                            .scaledFont(14, weight: .semibold)
                                            .lineLimit(1)
                                        if !zone.count.isEmpty {
                                            Text("\(zone.count) 人关注")
                                                .scaledFont(11)
                                                .foregroundStyle(.secondary)
                                        }
                                    }
                                    Spacer()
                                    Image(systemName: "chevron.right")
                                        .scaledFont(11, weight: .semibold)
                                        .foregroundStyle(.secondary)
                                }
                                .padding(.horizontal, 14)
                                .padding(.vertical, 10)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .cardStyle()
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    case .users:
                        ForEach(store.users, id: \.uid) { user in
                            NavigationLink {
                                UserSpaceView(uid: user.uid)
                            } label: {
                            HStack(spacing: 12) {
                                AsyncImage(url: URL(string: user.avatar)) { phase in
                                    if let image = phase.image {
                                        image.resizable().scaledToFill()
                                    } else {
                                        Color.secondary.opacity(0.12)
                                    }
                                }
                                .frame(width: 44, height: 44)
                                .clipShape(Circle())
                                .overlay(Circle().stroke(
                                    Color.hupuRed.opacity(0.35), lineWidth: 1))
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(user.nickname)
                                        .scaledFont(14, weight: .semibold)
                                        .lineLimit(1)
                                    Text("ID \(user.uid)")
                                        .scaledFont(11)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                if !user.levelDesc.isEmpty {
                                    StatusBadge(text: user.levelDesc,
                                                color: .orange)
                                }
                            }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 10)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .cardStyle()
                            .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    if store.hasMore {
                        LoadMoreSentinel(isLoading: store.loading) {
                            Task { await store.loadMore() }
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
                .frame(maxWidth: 860, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
        }
    }

    private var currentIsEmpty: Bool {
        switch store.scope {
        case .posts: return store.postHits.isEmpty
        case .zones: return store.zones.isEmpty
        case .users: return store.users.isEmpty
        }
    }

    private func emptyState(icon: String, title: String,
                            hint: String) -> some View {
        VStack(spacing: 10) {
            Image(systemName: icon)
                .scaledFont(34)
                .foregroundStyle(Color.hupuRed.opacity(0.55))
                .frame(width: 72, height: 72)
                .background(Color.hupuRed.opacity(0.08), in: Circle())
            Text(title).scaledFont(14, weight: .semibold)
            Text(hint)
                .scaledFont(12)
                .foregroundStyle(.secondary)
        }
        .padding(.vertical, 36)
        .frame(maxWidth: .infinity)
    }

    private func chipGrid(_ terms: [String], icon: String) -> some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 10)],
                  alignment: .leading, spacing: 10) {
            ForEach(terms, id: \.self) { term in
                Button {
                    Task { await store.search(term) }
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: icon)
                            .scaledFont(11)
                            .foregroundStyle(.secondary)
                        Text(term).lineLimit(1)
                        Spacer(minLength: 0)
                    }
                    .scaledFont(13)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(Color.secondary.opacity(0.07),
                                in: Capsule())
                    .overlay(Capsule().stroke(
                        Color.secondary.opacity(0.14), lineWidth: 1))
                    .contentShape(Capsule())
                }
                .buttonStyle(.plain)
            }
        }
    }

    private var hotGrid: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 220), spacing: 10)],
                  alignment: .leading, spacing: 10) {
            ForEach(Array(store.hotSearches.enumerated()),
                    id: \.offset) { index, term in
                Button {
                    Task { await store.search(term) }
                } label: {
                    HStack(spacing: 10) {
                        Text("\(index + 1)")
                            .scaledFont(14, weight: .heavy,
                                        monospacedDigit: true)
                            .foregroundStyle(index < 3 ? Color.hupuRed
                                                        : .secondary)
                            .frame(width: 22)
                        Text(term)
                            .scaledFont(13, weight: index < 3 ? .semibold
                                                               : .regular)
                            .lineLimit(1)
                        Spacer(minLength: 0)
                        if index < 3 {
                            Image(systemName: "flame.fill")
                                .scaledFont(11)
                                .foregroundStyle(.orange)
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 9)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .cardStyle(cornerRadius: 10)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
    }
}
