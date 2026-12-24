//
//  ProfileView.swift
//  HupuXMac
//
//  我的：登录（WebView / 粘贴 Cookie）、个人资料、发帖/回帖/推荐/收藏、
//  消息中心、退出登录（对应 iOS ProfileView / UserListViews / MessageView）。
//

import Shared
import Combine
import SwiftUI

@MainActor
final class ProfileStore: ObservableObject {
    @Published var profile: UserProfile?
    @Published var loading = false
    @Published var errorMessage: String?

    func load() async {
        guard Session.shared.isLoggedIn else {
            profile = nil
            return
        }
        loading = true
        errorMessage = nil
        defer { loading = false }
        do {
            profile = try await Deps.shared.profileRepository.fetchProfile()
        } catch {
            errorMessage = error.localizedDescription
        }
        await Session.shared.refreshUnreadCount()
    }
}

struct ProfileView: View {
    @ObservedObject private var session = Session.shared
    @StateObject private var store = ProfileStore()
    @State private var showLogin = false
    @State private var showCookieLogin = false
    @State private var cookieDraft = ""

    var body: some View {
        NavigationStack {
            Group {
                if session.isLoggedIn {
                    loggedInContent
                } else {
                    loggedOutContent
                }
            }
            .navigationTitle("我的")
            .navigationDestination(for: String.self) { tid in
                PostDetailView(tid: tid)
            }
        }
        .task(id: session.isLoggedIn) { await store.load() }
        .sheet(isPresented: $showLogin) {
            VStack(spacing: 0) {
                HStack {
                    Text("登录虎扑").scaledFont(13, weight: .semibold)
                    Spacer()
                    Button("取消") { showLogin = false }
                }
                .padding(14)
                Divider()
                LoginWebView { cookie in
                    session.setCookie(cookie)
                    showLogin = false
                }
            }
            .frame(width: 560, height: 640)
        }
        .sheet(isPresented: $showCookieLogin) {
            VStack(alignment: .leading, spacing: 14) {
                Text("粘贴 Cookie 登录").scaledFont(13, weight: .semibold)
                Text("从浏览器复制虎扑的 Cookie 字符串粘贴到这里（需包含 u= 字段）。")
                    .scaledFont(12)
                    .foregroundStyle(.secondary)
                TextEditor(text: $cookieDraft)
                    .font(.body.monospaced())
                    .frame(height: 120)
                    .overlay(RoundedRectangle(cornerRadius: 6)
                        .stroke(Color.secondary.opacity(0.3)))
                HStack {
                    Spacer()
                    Button("取消") { showCookieLogin = false }
                    Button("登录") {
                        session.setCookie(
                            cookieDraft.trimmingCharacters(in: .whitespacesAndNewlines))
                        cookieDraft = ""
                        showCookieLogin = false
                    }
                    .keyboardShortcut(.defaultAction)
                    .disabled(!cookieDraft.contains("u="))
                }
            }
            .padding(20)
            .frame(width: 520)
        }
    }

    private var loggedOutContent: some View {
        VStack(spacing: 16) {
            Image(systemName: "person.crop.circle")
                .scaledFont(56)
                .foregroundStyle(.secondary)
            Text("登录后可查看我的发帖、收藏和消息，也能打分、评论、发帖")
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
            HStack(spacing: 12) {
                Button("网页登录") { showLogin = true }
                    .buttonStyle(.borderedProminent)
                Button("粘贴 Cookie") { showCookieLogin = true }
            }
            NavigationLink {
                PostHistoryView()
            } label: {
                Label("浏览历史", systemImage: "clock.arrow.circlepath")
            }
        }
        .padding(40)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var loggedInContent: some View {
        List {
            Section {
                if let profile = store.profile {
                    HStack(spacing: 14) {
                        AsyncImage(url: URL(string: profile.avatar)) { phase in
                            if let image = phase.image {
                                image.resizable().scaledToFill()
                            } else {
                                Color.secondary.opacity(0.12)
                            }
                        }
                        .frame(width: 60, height: 60)
                        .clipShape(Circle())

                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 8) {
                                Text(profile.nickname)
                                    .scaledFont(15, weight: .bold)
                                if !profile.levelDesc.isEmpty {
                                    Text(profile.levelDesc)
                                        .scaledFont(11)
                                        .padding(.horizontal, 6).padding(.vertical, 2)
                                        .background(Color.orange.opacity(0.18),
                                                    in: Capsule())
                                }
                            }
                            HStack(spacing: 12) {
                                if !profile.location.isEmpty {
                                    Text(profile.location)
                                }
                                if !profile.regTimeStr.isEmpty {
                                    Text(profile.regTimeStr)
                                }
                            }
                            .scaledFont(11)
                            .foregroundStyle(.secondary)
                            HStack(spacing: 16) {
                                statText("发帖", profile.postCount)
                                statText("回帖", profile.replyCount)
                                statText("被推荐", profile.beRecommendCount)
                                statText("被亮", profile.beLightCount)
                                statText("关注", profile.followCount)
                                statText("粉丝", profile.beFollowCount)
                            }
                            .scaledFont(12)
                        }
                    }
                    .padding(.vertical, 6)
                } else if store.loading {
                    HStack { ProgressView(); Text("加载资料…") }
                } else if let error = store.errorMessage {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(error).foregroundStyle(.secondary)
                        Button("重试") { Task { await store.load() } }
                    }
                }
            }

            if let uid = store.profile?.uid ?? session.uid {
                Section {
                    NavigationLink {
                        MessageView()
                    } label: {
                        HStack {
                            Label("消息中心", systemImage: "bell")
                            Spacer()
                            if session.unreadCount > 0 {
                                Text("\(session.unreadCount)")
                                    .scaledFont(11, weight: .bold)
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 7).padding(.vertical, 2)
                                    .background(Color.red, in: Capsule())
                            }
                        }
                    }
                    NavigationLink {
                        UserThreadListView(uid: uid)
                    } label: {
                        Label("我的发帖", systemImage: "doc.text")
                    }
                    NavigationLink {
                        UserReplyListView(uid: uid)
                    } label: {
                        Label("我的回帖", systemImage: "arrowshape.turn.up.left")
                    }
                    NavigationLink {
                        UserRecommendListView(uid: uid)
                    } label: {
                        Label("我的推荐", systemImage: "hand.thumbsup")
                    }
                    NavigationLink {
                        UserFavoriteListView()
                    } label: {
                        Label("我的收藏", systemImage: "star")
                    }
                    NavigationLink {
                        PostHistoryView()
                    } label: {
                        HStack {
                            Label("浏览历史", systemImage: "clock.arrow.circlepath")
                            Spacer()
                            if !session.history.entries.isEmpty {
                                Text("\(session.history.entries.count)")
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }

            Section {
                Button("退出登录", role: .destructive) {
                    session.logout()
                    store.profile = nil
                }
            }
        }
        .listStyle(.inset)
    }

    private func statText(_ label: String, _ value: Int32) -> some View {
        HStack(spacing: 3) {
            Text("\(value)").fontWeight(.semibold).monospacedDigit()
            Text(label).foregroundStyle(.secondary)
        }
    }
}

// MARK: - 我的子列表

private struct ThreadRowView: View {
    let title: String
    let topic: String
    let replies: Int32
    let lights: Int32

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).scaledFont(13, weight: .medium).lineLimit(2)
            HStack(spacing: 10) {
                if !topic.isEmpty { Text(topic) }
                Text("回复 \(replies)")
                if lights > 0 { Text("亮了 \(lights)") }
            }
            .scaledFont(11)
            .foregroundStyle(.secondary)
        }
        .padding(.vertical, 4)
    }
}

struct UserThreadListView: View {
    let uid: String
    @State private var items: [UserThread] = []
    @State private var maxTime: Int64 = 0
    @State private var hasMore = true
    @State private var loading = true
    @State private var loadingMore = false

    var body: some View {
        List {
            ForEach(items, id: \.tid) { item in
                NavigationLink { PostDetailView(tid: String(item.tid)) } label: {
                    ThreadRowView(title: item.title, topic: item.topicName,
                                  replies: item.replies, lights: item.lights)
                }
            }
            if hasMore && !items.isEmpty {
                Button(loadingMore ? "加载中…" : "加载更多") {
                    Task { await loadMore() }
                }
                .disabled(loadingMore)
                .frame(maxWidth: .infinity)
            }
        }
        .listStyle(.inset)
        .overlay {
            if loading && items.isEmpty { ProgressView() }
            else if items.isEmpty { Text("暂无发帖").foregroundStyle(.secondary) }
        }
        .navigationTitle("我的发帖")
        .task { if items.isEmpty { await load(reset: true) } }
    }

    private func load(reset: Bool) async {
        if reset { loading = true }
        defer { loading = false }
        guard let page = try? await Deps.shared.desktopScraper
            .fetchThreadList(uid: uid, maxTime: reset ? 0 : maxTime) else { return }
        items = reset ? page.threads : items + page.threads
        maxTime = page.nextMaxTime
        hasMore = page.hasMore
    }

    private func loadMore() async {
        guard !loadingMore, hasMore else { return }
        loadingMore = true
        await load(reset: false)
        loadingMore = false
    }
}

struct UserReplyListView: View {
    let uid: String
    @State private var items: [UserReply] = []
    @State private var maxTime: Int64 = 0
    @State private var hasMore = true
    @State private var loading = true
    @State private var loadingMore = false

    var body: some View {
        List {
            ForEach(items, id: \.pid) { item in
                NavigationLink { PostDetailView(tid: String(item.tid)) } label: {
                    VStack(alignment: .leading, spacing: 5) {
                        if !item.threadTitle.isEmpty {
                            Text(item.threadTitle)
                                .scaledFont(11)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                        if let quote = item.quoteContent, !quote.isEmpty {
                            Text(HTMLText.parse(quote).text)
                                .scaledFont(12)
                                .foregroundStyle(.secondary)
                                .lineLimit(2)
                                .padding(8)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(Color.secondary.opacity(0.08))
                                .clipShape(RoundedRectangle(cornerRadius: 6))
                        }
                        Text(HTMLText.parse(item.content).text)
                            .lineLimit(3)
                        if item.lightCount > 0 {
                            Label("\(item.lightCount)", systemImage: "hand.thumbsup")
                                .scaledFont(11)
                                .foregroundStyle(.secondary)
                        }
                    }
                    .padding(.vertical, 4)
                }
            }
            if hasMore && !items.isEmpty {
                Button(loadingMore ? "加载中…" : "加载更多") {
                    Task { await loadMore() }
                }
                .disabled(loadingMore)
                .frame(maxWidth: .infinity)
            }
        }
        .listStyle(.inset)
        .overlay {
            if loading && items.isEmpty { ProgressView() }
            else if items.isEmpty { Text("暂无回帖").foregroundStyle(.secondary) }
        }
        .navigationTitle("我的回帖")
        .task { if items.isEmpty { await load(reset: true) } }
    }

    private func load(reset: Bool) async {
        if reset { loading = true }
        defer { loading = false }
        guard let page = try? await Deps.shared.desktopScraper
            .fetchReplyList(uid: uid, maxTime: reset ? 0 : maxTime) else { return }
        items = reset ? page.replies : items + page.replies
        maxTime = page.maxTime
        hasMore = page.hasMore
    }

    private func loadMore() async {
        guard !loadingMore, hasMore else { return }
        loadingMore = true
        await load(reset: false)
        loadingMore = false
    }
}

struct UserRecommendListView: View {
    let uid: String
    @State private var items: [UserRecommendPost] = []
    @State private var page: Int32 = 1
    @State private var hasMore = true
    @State private var loading = true
    @State private var loadingMore = false

    var body: some View {
        List {
            ForEach(items, id: \.tid) { item in
                NavigationLink { PostDetailView(tid: String(item.tid)) } label: {
                    ThreadRowView(title: item.title, topic: item.topicName,
                                  replies: item.replies, lights: item.lights)
                }
            }
            if hasMore && !items.isEmpty {
                Button(loadingMore ? "加载中…" : "加载更多") {
                    Task { await loadMore() }
                }
                .disabled(loadingMore)
                .frame(maxWidth: .infinity)
            }
        }
        .listStyle(.inset)
        .overlay {
            if loading && items.isEmpty { ProgressView() }
            else if items.isEmpty { Text("暂无推荐").foregroundStyle(.secondary) }
        }
        .navigationTitle("我的推荐")
        .task { if items.isEmpty { await loadMore(first: true) } }
    }

    private func loadMore(first: Bool = false) async {
        guard !loadingMore, hasMore else { return }
        loadingMore = true
        defer { loadingMore = false; loading = false }
        guard let list = try? await Deps.shared.desktopScraper
            .fetchRecommendList(uid: uid, page: page) else { return }
        items += list
        hasMore = !list.isEmpty
        page += 1
    }
}

struct UserFavoriteListView: View {
    @State private var items: [UserThread] = []
    @State private var maxTime: Int64 = 0
    @State private var hasMore = true
    @State private var loading = true
    @State private var loadingMore = false

    var body: some View {
        List {
            ForEach(items, id: \.tid) { item in
                NavigationLink { PostDetailView(tid: String(item.tid)) } label: {
                    ThreadRowView(title: item.title, topic: item.topicName,
                                  replies: item.replies, lights: item.lights)
                }
            }
            if hasMore && !items.isEmpty {
                Button(loadingMore ? "加载中…" : "加载更多") {
                    Task { await loadMore() }
                }
                .disabled(loadingMore)
                .frame(maxWidth: .infinity)
            }
        }
        .listStyle(.inset)
        .overlay {
            if loading && items.isEmpty { ProgressView() }
            else if items.isEmpty { Text("暂无收藏").foregroundStyle(.secondary) }
        }
        .navigationTitle("我的收藏")
        .task { if items.isEmpty { await load(reset: true) } }
    }

    private func load(reset: Bool) async {
        if reset { loading = true }
        defer { loading = false }
        guard let page = try? await Deps.shared.profileRepository
            .fetchFavoriteList(maxTime: reset ? 0 : maxTime) else { return }
        items = reset ? page.threads : items + page.threads
        maxTime = page.nextMaxTime
        hasMore = page.hasMore
    }

    private func loadMore() async {
        guard !loadingMore, hasMore else { return }
        loadingMore = true
        await load(reset: false)
        loadingMore = false
    }
}

// MARK: - 消息中心

struct MessageView: View {
    private let tabs: [(key: Int32, label: String)] = [(2, "回复"), (1, "@我"), (3, "点亮")]

    @State private var selected: Int32 = 2
    @State private var items: [MessageItem] = []
    @State private var pageStr: String?
    @State private var hasMore = false
    @State private var loading = true
    @State private var loadingMore = false

    var body: some View {
        VStack(spacing: 0) {
            Picker("", selection: $selected) {
                ForEach(tabs, id: \.key) { tab in
                    Text(tab.label).tag(tab.key)
                }
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            .frame(maxWidth: 320)
            .padding(.vertical, 10)

            if loading && items.isEmpty {
                Spacer()
                ProgressView()
                Spacer()
            } else if items.isEmpty {
                Spacer()
                Text("暂无消息").foregroundStyle(.secondary)
                Spacer()
            } else {
                List {
                    ForEach(Array(items.enumerated()), id: \.offset) { _, item in
                        if item.tid > 0 {
                            NavigationLink { PostDetailView(tid: String(item.tid)) } label: {
                                messageRow(item)
                            }
                        } else {
                            messageRow(item)
                        }
                    }
                    if hasMore {
                        Button(loadingMore ? "加载中…" : "加载更多") {
                            Task { await loadMore() }
                        }
                        .disabled(loadingMore)
                        .frame(maxWidth: .infinity)
                    }
                }
                .listStyle(.inset)
            }
        }
        .navigationTitle("消息中心")
        .task { if items.isEmpty { await reload() } }
        .onChange(of: selected) { _, _ in
            Task { await reload() }
        }
    }

    private func messageRow(_ item: MessageItem) -> some View {
        HStack(alignment: .top, spacing: 10) {
            AsyncImage(url: URL(string: item.headerUrl)) { phase in
                if let image = phase.image {
                    image.resizable().scaledToFill()
                } else {
                    Color.secondary.opacity(0.12)
                }
            }
            .frame(width: 36, height: 36)
            .clipShape(Circle())

            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 8) {
                    Text(item.username).scaledFont(13, weight: .semibold)
                    if !item.publishTime.isEmpty {
                        Text(item.publishTime)
                            .scaledFont(11)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    if item.lightNum > 0 {
                        Label("\(item.lightNum)", systemImage: "hand.thumbsup")
                            .scaledFont(11)
                            .foregroundStyle(.secondary)
                    }
                }
                if let quote = item.quoteContent, !quote.isEmpty {
                    Text(HTMLText.parse(quote).text)
                        .scaledFont(12)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                }
                if !item.postContent.isEmpty {
                    Text(HTMLText.parse(item.postContent).text)
                        .lineLimit(3)
                }
                if !item.threadTitle.isEmpty {
                    Text(item.threadTitle)
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
        }
        .padding(.vertical, 4)
    }

    private func reload() async {
        loading = true
        items = []
        defer { loading = false }
        guard let page = try? await Deps.shared.messageRepository
            .fetchMessages(tabKey: selected, pageStr: nil) else { return }
        items = page.items
        hasMore = page.hasNextPage
        pageStr = page.nextPageStr
        await Session.shared.refreshUnreadCount()
    }

    private func loadMore() async {
        guard !loadingMore, hasMore, let current = pageStr else { return }
        loadingMore = true
        defer { loadingMore = false }
        guard let page = try? await Deps.shared.messageRepository
            .fetchMessages(tabKey: selected, pageStr: current) else { return }
        items += page.items
        hasMore = page.hasNextPage
        pageStr = page.nextPageStr
    }
}


// MARK: - 浏览历史

struct PostHistoryView: View {
    @ObservedObject private var session = Session.shared
    @State private var showClearConfirm = false

    var body: some View {
        Group {
            if session.history.entries.isEmpty {
                VStack(spacing: 10) {
                    Image(systemName: "clock.arrow.circlepath")
                        .scaledFont(26)
                        .foregroundStyle(.secondary)
                    Text("暂无浏览历史").foregroundStyle(.secondary)
                    Text("看过的帖子会保存在本机，最多保留最近 \(PostHistory.limit) 条。")
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                List {
                    ForEach(session.history.entries) { entry in
                        NavigationLink { PostDetailView(tid: entry.id) } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(entry.title)
                                    .scaledFont(13, weight: .medium)
                                    .lineLimit(2)
                                HStack(spacing: 8) {
                                    if !entry.topic.isEmpty { Text(entry.topic) }
                                    if !entry.author.isEmpty { Text(entry.author) }
                                    Text(entry.viewedAt.formatted(
                                        .relative(presentation: .named)))
                                }
                                .scaledFont(11)
                                .foregroundStyle(.secondary)
                            }
                            .padding(.vertical, 4)
                        }
                        .contextMenu {
                            Button("删除这条记录", role: .destructive) {
                                session.removeHistory(entry)
                            }
                        }
                    }
                    .onDelete { offsets in
                        for index in offsets {
                            session.removeHistory(session.history.entries[index])
                        }
                    }
                }
                .listStyle(.inset)
            }
        }
        .navigationTitle("浏览历史")
        .toolbar {
            if !session.history.entries.isEmpty {
                ToolbarItem {
                    Button("清空", role: .destructive) {
                        showClearConfirm = true
                    }
                }
            }
        }
        .confirmationDialog("清空全部浏览历史？",
                            isPresented: $showClearConfirm,
                            titleVisibility: .visible) {
            Button("清空", role: .destructive) { session.clearHistory() }
            Button("取消", role: .cancel) {}
        }
    }
}
