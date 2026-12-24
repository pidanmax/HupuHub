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
    private static let historyKey = "search.history"

    init() {
        history = UserDefaults.standard.stringArray(forKey: Self.historyKey) ?? []
    }

    func loadHotSearches() async {
        guard hotSearches.isEmpty else { return }
        hotSearches = (try? await Deps.shared.hupuScraper.fetchHotSearches()) ?? []
    }

    func search(_ term: String) async {
        let trimmed = term.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        query = trimmed
        searchedQuery = trimmed
        saveHistory(trimmed)
        page = 1
        postHits = []
        zones = []
        users = []
        hasMore = false
        await loadPage()
    }

    func loadMore() async {
        guard hasMore, !loading else { return }
        await loadPage()
    }

    private func loadPage() async {
        loading = true
        errorMessage = nil
        defer { loading = false }
        do {
            switch scope {
            case .posts:
                let result = try await Deps.shared.hupuScraper.searchPosts(
                    query: searchedQuery, page: page, sort: sort.searchSort)
                var seen = Set(postHits.map(\.post.tid))
                postHits += result.hits.filter { seen.insert($0.post.tid).inserted }
                hasMore = result.hasMore
            case .zones:
                let categories = try await Deps.shared.zoneRepository.getZoneList()
                var seen = Set<Int32>()
                zones = categories.flatMap(\.zones)
                    .filter { $0.topicName.localizedStandardContains(searchedQuery) }
                    .filter { seen.insert($0.topicId).inserted }
                hasMore = false
            case .users:
                let result = try await Deps.shared.hupuScraper.searchUsers(
                    query: searchedQuery, page: page)
                var matches = result.users
                // 输入的是 ID 时，补上精确匹配的用户
                if page == 1,
                   let exact = try? await Deps.shared.desktopScraper
                       .fetchUserProfile(uid: searchedQuery),
                   !exact.nickname.isEmpty,
                   !matches.contains(where: { $0.uid == exact.uid }) {
                    matches.insert(exact, at: 0)
                }
                var seen = Set(users.map(\.uid))
                users += matches.filter { seen.insert($0.uid).inserted }
                hasMore = result.hasMore
            }
            page += 1
        } catch {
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

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                HStack(spacing: 12) {
                    Picker("", selection: $store.scope) {
                        ForEach(SearchStore.Scope.allCases) { scope in
                            Text(scope.rawValue).tag(scope)
                        }
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                    .frame(width: 220)

                    if store.scope == .posts {
                        Picker("", selection: $store.sort) {
                            ForEach(SearchStore.Sort.allCases) { sort in
                                Text(sort.rawValue).tag(sort)
                            }
                        }
                        .pickerStyle(.segmented)
                        .labelsHidden()
                        .frame(width: 220)
                    }
                    Spacer()
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)

                Divider()
                content
            }
            .navigationTitle("搜索")
            .searchable(text: $store.query, prompt: "搜索帖子、专区、用户")
            .onSubmit(of: .search) {
                Task { await store.search(store.query) }
            }
            .navigationDestination(for: String.self) { tid in
                PostDetailView(tid: tid)
            }
            .navigationDestination(for: ZoneRoute.self) { route in
                ZoneDetailView(route: route)
            }
        }
        .task { await store.loadHotSearches() }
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

    @ViewBuilder
    private var content: some View {
        if store.searchedQuery.isEmpty {
            ScrollView {
                VStack(alignment: .leading, spacing: 24) {
                    if !store.history.isEmpty {
                        VStack(alignment: .leading, spacing: 10) {
                            HStack {
                                Text("搜索历史").scaledFont(13, weight: .semibold)
                                Spacer()
                                Button("清空") { store.clearHistory() }
                                    .buttonStyle(.link)
                            }
                            chipGrid(store.history)
                        }
                    }
                    if !store.hotSearches.isEmpty {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("热门搜索").scaledFont(13, weight: .semibold)
                            chipGrid(store.hotSearches)
                        }
                    }
                }
                .padding(20)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
        } else if store.loading && store.postHits.isEmpty
                    && store.zones.isEmpty && store.users.isEmpty {
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if let error = store.errorMessage {
            VStack(spacing: 12) {
                Text(error).foregroundStyle(.secondary)
                Button("重试") { Task { await store.search(store.searchedQuery) } }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            List {
                switch store.scope {
                case .posts:
                    ForEach(store.postHits, id: \.post.tid) { hit in
                        NavigationLink { PostDetailView(tid: hit.post.tid) } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                PostRowView(post: hit.post)
                                if !hit.excerpt.isEmpty {
                                    Text(HTMLText.parse(hit.excerpt).text)
                                        .scaledFont(12)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(2)
                                }
                            }
                        }
                    }
                case .zones:
                    ForEach(store.zones, id: \.topicId) { zone in
                        NavigationLink { ZoneDetailView(route: ZoneRoute(
                            topicId: zone.topicId,
                            name: zone.topicName,
                            logo: zone.topicLogo)) } label: {
                            HStack(spacing: 10) {
                                AsyncImage(url: URL(string: zone.topicLogo)) { phase in
                                    if let image = phase.image {
                                        image.resizable().scaledToFill()
                                    } else {
                                        Color.secondary.opacity(0.12)
                                    }
                                }
                                .frame(width: 36, height: 36)
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                                Text(zone.topicName)
                                Spacer()
                                if !zone.count.isEmpty {
                                    Text(zone.count)
                                        .scaledFont(11)
                                        .foregroundStyle(.secondary)
                                }
                            }
                            .padding(.vertical, 4)
                        }
                    }
                case .users:
                    ForEach(store.users, id: \.uid) { user in
                        HStack(spacing: 10) {
                            AsyncImage(url: URL(string: user.avatar)) { phase in
                                if let image = phase.image {
                                    image.resizable().scaledToFill()
                                } else {
                                    Color.secondary.opacity(0.12)
                                }
                            }
                            .frame(width: 40, height: 40)
                            .clipShape(Circle())
                            VStack(alignment: .leading, spacing: 2) {
                                Text(user.nickname).scaledFont(13, weight: .medium)
                                Text("ID \(user.uid)")
                                    .scaledFont(11)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            if !user.levelDesc.isEmpty {
                                Text(user.levelDesc)
                                    .scaledFont(11)
                                    .foregroundStyle(.secondary)
                            }
                        }
                        .padding(.vertical, 4)
                    }
                }
                if store.hasMore {
                    Button(store.loading ? "加载中…" : "加载更多") {
                        Task { await store.loadMore() }
                    }
                    .disabled(store.loading)
                    .frame(maxWidth: .infinity)
                }
            }
            .listStyle(.inset)
        }
    }

    private func chipGrid(_ terms: [String]) -> some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 140), spacing: 10)],
                  alignment: .leading, spacing: 10) {
            ForEach(terms, id: \.self) { term in
                Button(term) {
                    Task { await store.search(term) }
                }
                .buttonStyle(.plain)
                .lineLimit(1)
                .padding(.horizontal, 12)
                .padding(.vertical, 7)
                .background(Color.secondary.opacity(0.08), in: Capsule())
            }
        }
    }
}
