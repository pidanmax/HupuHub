//
//  HomeView.swift
//  HupuXMac
//
//  首页：推荐流 + 热榜，数据走 Shared 层（与 iOS 版同一接口）。
//

import Shared
import SwiftUI

@MainActor
final class HomeStore: ObservableObject {
    enum Tab: String, CaseIterable, Identifiable {
        case recommend = "推荐"
        case hot = "热榜"
        var id: String { rawValue }
    }

    @Published var tab: Tab = .recommend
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

    var body: some View {
        NavigationStack {
        VStack(spacing: 0) {
            Picker("", selection: $store.tab) {
                ForEach(HomeStore.Tab.allCases) { tab in
                    Text(tab.rawValue).tag(tab)
                }
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            .frame(maxWidth: 280)
            .padding(.vertical, 10)

            if store.loading && store.posts.isEmpty && store.hotItems.isEmpty {
                Spacer()
                ProgressView()
                Spacer()
            } else if let error = store.errorMessage,
                      store.posts.isEmpty && store.hotItems.isEmpty {
                Spacer()
                VStack(spacing: 12) {
                    Text(error).foregroundStyle(.secondary)
                    Button("重试") { Task { await store.load() } }
                }
                Spacer()
            } else {
                List {
                    switch store.tab {
                    case .recommend:
                        ForEach(store.posts, id: \.tid) { post in
                            NavigationLink(value: post.tid) {
                                PostRowView(post: post)
                            }
                        }
                    case .hot:
                        ForEach(store.hotItems, id: \.tagId) { item in
                            HotRowView(item: item)
                        }
                    }
                }
                .listStyle(.inset)
            }
        }
        .navigationTitle("首页")
        .toolbar {
            ToolbarItem {
                Button {
                    Task { await store.load() }
                } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .keyboardShortcut("r", modifiers: .command)
                .help("刷新 (⌘R)")
            }
        }
        .task { await store.load() }
        .onChange(of: store.tab) { _, _ in
            Task { await store.load() }
        }
        .navigationDestination(for: String.self) { tid in
            PostDetailView(tid: tid)
        }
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
