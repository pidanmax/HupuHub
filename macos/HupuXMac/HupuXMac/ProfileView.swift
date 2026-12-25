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
        let requestUid = Session.shared.uid
        // 换账号后先清旧资料，避免短暂显示上一个账号
        if profile?.uid != requestUid { profile = nil }
        loading = true
        errorMessage = nil
        defer { loading = false }
        do {
            let fetched = try await Deps.shared.profileRepository.fetchProfile()
            guard Session.shared.uid == requestUid else { return }
            profile = fetched
        } catch {
            guard Session.shared.uid == requestUid else { return }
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
            VStack(spacing: 0) {
                SectionTopBar(title: "我的")
                Group {
                    if session.isLoggedIn {
                        loggedInContent
                    } else {
                        loggedOutContent
                    }
                }
            }
            .navigationDestination(for: String.self) { tid in
                PostDetailView(tid: tid)
            }
        }
        // id 用 uid：A→B 换账号（isLoggedIn 不变）也会重新拉资料
        .task(id: session.uid) { await store.load() }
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
                    .disabled(!Session.hasLoginCookieSegment(cookieDraft))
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
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                profileCard
                if let uid = store.profile?.uid ?? session.uid {
                    menuCard(uid: uid)
                        .id(uid)   // 换账号重建子列表入口，不带旧 uid
                }
                Button(role: .destructive) {
                    session.logout()
                    store.profile = nil
                } label: {
                    Text("退出登录")
                        .scaledFont(13, weight: .medium)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 11)
                        .cardStyle()
                }
                .buttonStyle(.plain)
            }
            .padding(16)
            .frame(maxWidth: 760, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .refreshable { await store.load() }
    }

    @ViewBuilder
    private var profileCard: some View {
        if let profile = store.profile {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 14) {
                    AsyncImage(url: URL(string: profile.avatar)) { phase in
                        if let image = phase.image {
                            image.resizable().scaledToFill()
                        } else {
                            Color.secondary.opacity(0.12)
                        }
                    }
                    .frame(width: 64, height: 64)
                    .clipShape(Circle())
                    .overlay(Circle().stroke(Color.hupuRed.opacity(0.35), lineWidth: 2))

                    VStack(alignment: .leading, spacing: 4) {
                        HStack(spacing: 8) {
                            Text(profile.nickname)
                                .scaledFont(17, weight: .bold)
                            if !profile.levelDesc.isEmpty {
                                Text(profile.levelDesc)
                                    .scaledFont(11, weight: .semibold)
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 7).padding(.vertical, 2)
                                    .background(Color.orange, in: Capsule())
                            }
                        }
                        HStack(spacing: 12) {
                            if !profile.location.isEmpty {
                                Label(profile.location, systemImage: "mappin")
                            }
                            if !profile.regTimeStr.isEmpty {
                                Text(profile.regTimeStr)
                            }
                        }
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                    }
                    Spacer()
                }
                Divider()
                HStack(spacing: 0) {
                    statColumn("发帖", profile.postCount)
                    statColumn("回帖", profile.replyCount)
                    statColumn("被推荐", profile.beRecommendCount)
                    statColumn("被亮", profile.beLightCount)
                    statColumn("关注", profile.followCount)
                    statColumn("粉丝", profile.beFollowCount)
                }
            }
            .padding(16)
            .cardStyle(cornerRadius: 16)
        } else if store.loading {
            HStack { ProgressView(); Text("加载资料…") }
                .frame(maxWidth: .infinity)
                .padding(24)
                .cardStyle(cornerRadius: 16)
        } else if let error = store.errorMessage {
            VStack(alignment: .leading, spacing: 8) {
                Text(error).foregroundStyle(.secondary)
                Button("重试") { Task { await store.load() } }
            }
            .padding(16)
            .cardStyle(cornerRadius: 16)
        }
    }

    private func statColumn(_ label: String, _ value: Int32) -> some View {
        VStack(spacing: 3) {
            Text("\(value)")
                .scaledFont(15, weight: .bold, monospacedDigit: true)
            Text(label)
                .scaledFont(11)
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
    }

    private func menuCard(uid: String) -> some View {
        VStack(spacing: 0) {
            menuRow(title: "消息中心", icon: "bell.fill", color: .hupuRed,
                    badge: session.unreadCount) { MessageView() }
            Divider().padding(.leading, 52)
            menuRow(title: "我的发帖", icon: "doc.text.fill", color: .blue) {
                UserThreadListView(uid: uid)
            }
            Divider().padding(.leading, 52)
            menuRow(title: "我的回帖", icon: "arrowshape.turn.up.left.fill",
                    color: .green) { UserReplyListView(uid: uid) }
            Divider().padding(.leading, 52)
            menuRow(title: "我的推荐", icon: "hand.thumbsup.fill",
                    color: .orange) { UserRecommendListView(uid: uid) }
            Divider().padding(.leading, 52)
            menuRow(title: "我的收藏", icon: "star.fill", color: .yellow) {
                UserFavoriteListView()
            }
            Divider().padding(.leading, 52)
            menuRow(title: "浏览历史", icon: "clock.arrow.circlepath",
                    color: .purple,
                    trailing: session.history.entries.isEmpty
                        ? "" : "\(session.history.entries.count)") {
                PostHistoryView()
            }
        }
        .padding(.vertical, 4)
        .cardStyle(cornerRadius: 16)
    }

    private func menuRow<Destination: View>(
        title: String, icon: String, color: Color,
        badge: Int = 0, trailing: String = "",
        @ViewBuilder destination: @escaping () -> Destination
    ) -> some View {
        NavigationLink {
            destination()
        } label: {
            HStack(spacing: 12) {
                Image(systemName: icon)
                    .scaledFont(13)
                    .foregroundStyle(.white)
                    .frame(width: 28, height: 28)
                    .background(color, in: RoundedRectangle(cornerRadius: 7))
                Text(title).scaledFont(13)
                Spacer()
                if badge > 0 {
                    Text("\(badge)")
                        .scaledFont(11, weight: .bold)
                        .foregroundStyle(.white)
                        .padding(.horizontal, 7).padding(.vertical, 2)
                        .background(Color.hupuRed, in: Capsule())
                }
                if !trailing.isEmpty {
                    Text(trailing)
                        .scaledFont(12)
                        .foregroundStyle(.secondary)
                }
                Image(systemName: "chevron.right")
                    .scaledFont(11, weight: .semibold)
                    .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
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
    var alternate = false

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
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .feedCardStyle(alternate: alternate)
        .contentShape(Rectangle())
    }
}

struct UserThreadListView: View {
    let uid: String
    var embedded = false
    @State private var items: [UserThread] = []
    @State private var maxTime: Int64 = 0
    @State private var hasMore = true
    @State private var loading = true
    @State private var loadingMore = false

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 10) {
            ForEach(Array(items.enumerated()), id: \.element.tid) { index, item in
                NavigationLink { PostDetailView(tid: String(item.tid)) } label: {
                    ThreadRowView(title: item.title, topic: item.topicName,
                                  replies: item.replies, lights: item.lights,
                                  alternate: index % 2 == 1)
                }
            }
            if hasMore && !items.isEmpty {
                LoadMoreSentinel(isLoading: loadingMore) {
                    Task { await loadMore() }
                }
            }
        
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .buttonStyle(.plain)
        }
        .refreshable { await load(reset: true) }
        .overlay {
            if loading && items.isEmpty { ProgressView() }
            else if items.isEmpty { Text("暂无发帖").foregroundStyle(.secondary) }
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            if !embedded { DetailTopBar(title: "我的发帖") }
        }
        .task { if items.isEmpty { await load(reset: true) } }
    }

    private func load(reset: Bool) async {
        if reset { loading = true }
        defer { loading = false }
        guard let page = try? await Deps.shared.desktopScraper
            .fetchThreadList(uid: uid, maxTime: reset ? 0 : maxTime) else { return }
        var seen: Set<Int64> = Set(reset ? [] : items.map(\.tid))
        let fresh = page.threads.filter { seen.insert($0.tid).inserted }
        items = reset ? fresh : items + fresh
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
    var embedded = false
    @State private var items: [UserReply] = []
    @State private var maxTime: Int64 = 0
    @State private var hasMore = true
    @State private var loading = true
    @State private var loadingMore = false

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 10) {
            ForEach(Array(items.enumerated()), id: \.element.pid) { index, item in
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
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .feedCardStyle(alternate: index % 2 == 1)
                    .contentShape(Rectangle())
                }
            }
            if hasMore && !items.isEmpty {
                LoadMoreSentinel(isLoading: loadingMore) {
                    Task { await loadMore() }
                }
            }
        
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .buttonStyle(.plain)
        }
        .refreshable { await load(reset: true) }
        .overlay {
            if loading && items.isEmpty { ProgressView() }
            else if items.isEmpty { Text("暂无回帖").foregroundStyle(.secondary) }
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            if !embedded { DetailTopBar(title: "我的回帖") }
        }
        .task { if items.isEmpty { await load(reset: true) } }
    }

    private func load(reset: Bool) async {
        if reset { loading = true }
        defer { loading = false }
        guard let page = try? await Deps.shared.desktopScraper
            .fetchReplyList(uid: uid, maxTime: reset ? 0 : maxTime) else { return }
        var seen: Set<Int64> = Set(reset ? [] : items.map(\.pid))
        let fresh = page.replies.filter { seen.insert($0.pid).inserted }
        items = reset ? fresh : items + fresh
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
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 10) {
            ForEach(Array(items.enumerated()), id: \.element.tid) { index, item in
                NavigationLink { PostDetailView(tid: String(item.tid)) } label: {
                    ThreadRowView(title: item.title, topic: item.topicName,
                                  replies: item.replies, lights: item.lights,
                                  alternate: index % 2 == 1)
                }
            }
            if hasMore && !items.isEmpty {
                LoadMoreSentinel(isLoading: loadingMore) {
                    Task { await loadMore() }
                }
            }
        
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .buttonStyle(.plain)
        }
        .refreshable { await refresh() }
        .overlay {
            if loading && items.isEmpty { ProgressView() }
            else if items.isEmpty { Text("暂无推荐").foregroundStyle(.secondary) }
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            DetailTopBar(title: "我的推荐")
        }
        .task { if items.isEmpty { await loadMore(first: true) } }
    }

    /// 下拉刷新：重拉第一页替换旧列表（失败保留旧列表），
    /// 分页从第二页续拉。
    private func refresh() async {
        guard !loadingMore else { return }
        loadingMore = true
        defer { loadingMore = false; loading = false }
        guard let list = try? await Deps.shared.desktopScraper
            .fetchRecommendList(uid: uid, page: 1) else { return }
        var seen = Set<Int64>()
        items = list.filter { seen.insert($0.tid).inserted }
        hasMore = !list.isEmpty
        page = 2
    }

    private func loadMore(first: Bool = false) async {
        guard !loadingMore, hasMore else { return }
        loadingMore = true
        defer { loadingMore = false; loading = false }
        guard let list = try? await Deps.shared.desktopScraper
            .fetchRecommendList(uid: uid, page: page) else { return }
        var seen = Set(items.map(\.tid))
        items += list.filter { seen.insert($0.tid).inserted }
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
    // 收藏夹分组（本地保存：分组名列表 + tid→分组）
    @AppStorage("favorite_groups") private var groupsRaw = ""
    @AppStorage("favorite_group_map") private var groupMapRaw = ""
    @State private var selectedGroup = "全部"
    @State private var newGroupName = ""
    @State private var showingAddGroup = false

    private var groups: [String] {
        groupsRaw.split(separator: "\n").map(String.init).filter { !$0.isEmpty }
    }
    private var groupMap: [String: String] {
        var map: [String: String] = [:]
        for line in groupMapRaw.split(separator: "\n") {
            let parts = line.split(separator: "=", maxSplits: 1)
            if parts.count == 2 { map[String(parts[0])] = String(parts[1]) }
        }
        return map
    }
    private var filteredItems: [UserThread] {
        switch selectedGroup {
        case "全部": return items
        case "未分组": return items.filter { groupMap[String($0.tid)] == nil }
        default: return items.filter { groupMap[String($0.tid)] == selectedGroup }
        }
    }
    private func assign(_ item: UserThread, to group: String?) {
        var map = groupMap
        if let group { map[String(item.tid)] = group }
        else { map.removeValue(forKey: String(item.tid)) }
        groupMapRaw = map.map { "\($0.key)=\($0.value)" }.joined(separator: "\n")
    }
    private func addGroup() {
        let name = newGroupName.trimmingCharacters(in: .whitespaces)
        guard !name.isEmpty, !groups.contains(name),
              name != "全部", name != "未分组" else { return }
        groupsRaw = (groups + [name]).joined(separator: "\n")
        newGroupName = ""
        selectedGroup = name
    }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 10) {
            groupBar
            ForEach(Array(filteredItems.enumerated()), id: \.element.tid) { index, item in
                NavigationLink { PostDetailView(tid: String(item.tid)) } label: {
                    ThreadRowView(title: item.title, topic: item.topicName,
                                  replies: item.replies, lights: item.lights,
                                  alternate: index % 2 == 1)
                }
                .contextMenu {
                    Menu("移到分组") {
                        Button("未分组") { assign(item, to: nil) }
                        ForEach(groups, id: \.self) { group in
                            Button(group) { assign(item, to: group) }
                        }
                    }
                }
            }
            if filteredItems.isEmpty && !items.isEmpty {
                Text("该分组暂无收藏，右键帖子可移到分组")
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 20)
            }
            if hasMore && !items.isEmpty {
                LoadMoreSentinel(isLoading: loadingMore) {
                    Task { await loadMore() }
                }
            }
        
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .buttonStyle(.plain)
        }
        .refreshable { await load(reset: true) }
        .overlay {
            if loading && items.isEmpty { ProgressView() }
            else if items.isEmpty { Text("暂无收藏").foregroundStyle(.secondary) }
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            DetailTopBar(title: "我的收藏")
        }
        .task { if items.isEmpty { await load(reset: true) } }
    }

    private var groupBar: some View {
        HStack(spacing: 8) {
            ForEach(["全部", "未分组"] + groups, id: \.self) { group in
                Button(group) { selectedGroup = group }
                    .buttonStyle(.plain)
                    .scaledFont(12, weight: selectedGroup == group ? .semibold : .regular)
                    .foregroundStyle(selectedGroup == group ? Color.white : Color.primary)
                    .padding(.horizontal, 10).padding(.vertical, 5)
                    .background(selectedGroup == group
                                ? Color.hupuRed : Color.secondary.opacity(0.12))
                    .clipShape(Capsule())
            }
            Button { showingAddGroup = true } label: {
                Image(systemName: "plus")
            }
            .buttonStyle(.plain)
            .help("新建分组")
            Spacer()
        }
        .alert("新建收藏分组", isPresented: $showingAddGroup) {
            TextField("分组名", text: $newGroupName)
            Button("取消", role: .cancel) { newGroupName = "" }
            Button("创建") { addGroup() }
        }
    }

    private func load(reset: Bool) async {
        if reset { loading = true }
        defer { loading = false }
        guard let page = try? await Deps.shared.profileRepository
            .fetchFavoriteList(maxTime: reset ? 0 : maxTime) else { return }
        var seen: Set<Int64> = Set(reset ? [] : items.map(\.tid))
        let fresh = page.threads.filter { seen.insert($0.tid).inserted }
        items = reset ? fresh : items + fresh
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
    @State private var generation = 0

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
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 10) {
                    ForEach(Array(items.enumerated()), id: \.offset) { index, item in
                        if item.tid > 0 {
                            NavigationLink { PostDetailView(tid: String(item.tid)) } label: {
                                messageRow(item, alternate: index % 2 == 1)
                            }
                        } else {
                            messageRow(item, alternate: index % 2 == 1)
                        }
                    }
                    if hasMore {
                        LoadMoreSentinel(isLoading: loadingMore) {
                            Task { await loadMore() }
                        }
                    }
                
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)
                    .buttonStyle(.plain)
                }
                .refreshable { await reload(preserveItems: true) }
            }
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            DetailTopBar(title: "消息中心")
        }
        .task { if items.isEmpty { await reload() } }
        .onChange(of: selected) { _, _ in
            Task { await reload() }
        }
    }

    private func messageRow(_ item: MessageItem,
                            alternate: Bool = false) -> some View {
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
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .feedCardStyle(alternate: alternate)
        .contentShape(Rectangle())
    }

    private static func messageKey(_ item: MessageItem) -> String {
        "\(item.msgType)/\(item.tid)/\(item.pid)/\(item.updateTime)"
    }

    private func reload(preserveItems: Bool = false) async {
        generation += 1
        let gen = generation
        let tab = selected
        loading = true
        if !preserveItems {
            items = []
            hasMore = false
            pageStr = nil
        }
        defer { if gen == generation { loading = false } }
        guard let page = try? await Deps.shared.messageRepository
            .fetchMessages(tabKey: tab, pageStr: nil),
              gen == generation else { return }
        var seen = Set<String>()
        items = page.items.filter {
            seen.insert(Self.messageKey($0)).inserted
        }
        hasMore = page.hasNextPage
        pageStr = page.nextPageStr
        await Session.shared.refreshUnreadCount()
    }

    private func loadMore() async {
        guard !loading, !loadingMore, hasMore,
              let current = pageStr else { return }
        let gen = generation
        let tab = selected
        loadingMore = true
        defer { loadingMore = false }
        guard let page = try? await Deps.shared.messageRepository
            .fetchMessages(tabKey: tab, pageStr: current),
              gen == generation else { return }
        var seen = Set(items.map(Self.messageKey))
        items += page.items.filter {
            seen.insert(Self.messageKey($0)).inserted
        }
        hasMore = page.hasNextPage
        pageStr = page.nextPageStr
    }
}


// MARK: - 浏览历史

struct PostHistoryView: View {
    @ObservedObject private var session = Session.shared
    @State private var showClearConfirm = false

    var body: some View {
        VStack(spacing: 0) {
            DetailTopBar(title: "浏览历史") {
                if !session.history.entries.isEmpty {
                    Button("清空", role: .destructive) {
                        showClearConfirm = true
                    }
                    .buttonStyle(.plain)
                }
            }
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
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 10) {
                    ForEach(Array(session.history.entries.enumerated()),
                            id: \.element.id) { index, entry in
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
                            .padding(.horizontal, 14)
                            .padding(.vertical, 12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .feedCardStyle(alternate: index % 2 == 1)
                            .contentShape(Rectangle())
                        }
                        .contextMenu {
                            Button("删除这条记录", role: .destructive) {
                                session.removeHistory(entry)
                            }
                        }
                    }
                
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)
                    .buttonStyle(.plain)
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
