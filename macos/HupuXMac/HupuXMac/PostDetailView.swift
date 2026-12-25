//
//  PostDetailView.swift
//  HupuXMac
//
//  帖子详情：正文（HTML）+ 评论（正序楼层、分页加载、楼中楼展开）。
//  数据走 Shared 层 fetchPost / fetchReplyList / fetchSubReplies，
//  与 iOS 版未登录只读路径一致；点赞/收藏/回复等登录功能随「我的」页一并移植。
//

import Shared
import Combine
import SwiftUI

@MainActor
final class PostDetailStore: ObservableObject {
    @Published var detail: PostDetail?
    @Published var comments: [Comment] = []
    @Published var loading = false
    @Published var loadingMore = false
    @Published var hasMoreComments = false
    @Published var errorMessage: String?
    @Published var subReplies: [String: [Comment]] = [:]
    @Published var expandedPids: Set<String> = []
    @Published var isCollected = false
    @Published var isRecommended = false
    @Published var likedPids: Set<String> = []
    @Published var replyDraft = ""
    @Published var replyTarget: Comment?
    @Published var sendingReply = false
    @Published var notice: String?
    /// 写操作 in-flight 标记，防连点/回车重复提交
    @Published private(set) var collecting = false
    @Published private(set) var recommending = false
    @Published private(set) var likingPids: Set<String> = []
    /// 评论排序：最新（倒序）/ 最热（点亮数降序）
    @Published var commentSort: CommentSort = .latest

    enum CommentSort: String, CaseIterable {
        case latest = "最新"
        case hot = "最热"
    }

    var displayedComments: [Comment] {
        switch commentSort {
        case .latest: return Array(comments.reversed())
        case .hot: return comments.sorted { $0.lights > $1.lights }
        }
    }

    private var commentPage = 1
    let tid: String

    init(tid: String) { self.tid = tid }

    func load() async {
        guard !loading, detail == nil else { return }
        loading = true
        errorMessage = nil
        defer { loading = false }
        do {
            let post = try await Deps.shared.hupuScraper.fetchPost(tid: tid)
            detail = post
            Session.shared.recordHistory(
                tid: tid, title: post.title,
                topic: post.topicName, author: post.author)
            isRecommended = post.isRecommended
            var seen = Set<String>()
            comments = post.initialReplies.filter { seen.insert($0.pid).inserted }
            hasMoreComments = post.hasMoreComments || Int(post.replies) > comments.count
            commentPage = 1
            prefetchImages(bodyHTML: post.content, comments: comments)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    func loadMoreComments() async {
        guard !loadingMore, hasMoreComments else { return }
        loadingMore = true
        defer { loadingMore = false }
        let next = commentPage + 1
        guard let pair = try? await Deps.shared.hupuScraper
            .fetchReplyList(tid: tid, page: Int32(next)) else { return }
        let page = pair.first as? [Comment] ?? []
        var seen = Set(comments.map(\.pid))
        let more = page.filter { seen.insert($0.pid).inserted }
        // 移动版有时忽略 page 重复返回第一页：没有新楼层就停，避免死循环翻页。
        guard !more.isEmpty else {
            hasMoreComments = false
            return
        }
        comments += more
        prefetchImages(bodyHTML: nil, comments: more)
        hasMoreComments = pair.second?.boolValue ?? false
        commentPage = next
    }

    var isLoggedIn: Bool { Deps.shared.cookieStorage.isLoggedIn }

    func toggleCollect() async {
        guard !collecting, requireLogin(),
              let tidValue = Int64(tid) else { return }
        collecting = true
        defer { collecting = false }
        do {
            if isCollected {
                try await Deps.shared.desktopScraper.uncollectThread(tid: tidValue)
            } else {
                try await Deps.shared.desktopScraper.collectThread(tid: tidValue)
            }
            isCollected.toggle()
            notice = isCollected ? "已收藏" : "已取消收藏"
        } catch {
            notice = "操作失败：\(error.localizedDescription)"
        }
    }

    func toggleRecommend() async {
        guard !recommending else { return }
        recommending = true
        defer { recommending = false }
        guard requireLogin(), let tidValue = Int64(tid),
              let fidValue = Int64(detail?.fid ?? "") else {
            if isLoggedIn { notice = "缺少版块信息，无法推荐" }
            return
        }
        do {
            let status: Int32 = isRecommended ? 0 : 1
            try await Deps.shared.desktopScraper.recommendThread(
                tid: tidValue, fid: fidValue, recommendStatus: status)
            isRecommended.toggle()
            notice = isRecommended ? "已推荐" : "已取消推荐"
        } catch {
            notice = "操作失败：\(error.localizedDescription)"
        }
    }

    func toggleLike(_ comment: Comment) async {
        guard !likingPids.contains(comment.pid),
              requireLogin(), let tidValue = Int64(tid) else { return }
        likingPids.insert(comment.pid)
        defer { likingPids.remove(comment.pid) }
        let pid = Int64(comment.pid) ?? 0
        let puid = Int64(comment.authorPuid) ?? 0
        let fid = Int64(detail?.fid ?? "") ?? 0
        do {
            if likedPids.contains(comment.pid) {
                try await Deps.shared.desktopScraper.cancelLightReply(
                    pid: pid, tid: tidValue, puid: puid, fid: fid)
                likedPids.remove(comment.pid)
            } else {
                try await Deps.shared.desktopScraper.lightReply(
                    pid: pid, tid: tidValue, puid: puid, fid: fid)
                likedPids.insert(comment.pid)
            }
        } catch {
            notice = "点亮失败：\(error.localizedDescription)"
        }
    }

    func submitReply() async {
        // 回车连按/连点按钮时只发一次
        guard !sendingReply else { return }
        let content = replyDraft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !content.isEmpty, requireLogin(), let detail else { return }
        sendingReply = true
        defer { sendingReply = false }
        let signature = Deps.shared.cookieStorage.replySignature
        let full = signature.isEmpty ? content : content + "\n" + signature
        do {
            try await Deps.shared.desktopScraper.createReply(
                tid: tid, fid: detail.fid, topicId: detail.topicId,
                quoteId: replyTarget?.pid ?? "0", content: full)
            replyDraft = ""
            replyTarget = nil
            notice = "回复已发布"
            // 不整页重拉（会丢已加载分页/滚动位置）：只刷新详情元数据，
            // 把首屏里没见过的新楼层并入现有列表；刷新失败保留旧 detail。
            if let refreshed = try? await Deps.shared.hupuScraper
                .fetchPost(tid: tid) {
                self.detail = refreshed
                isRecommended = refreshed.isRecommended
                var seen = Set(comments.map(\.pid))
                comments += refreshed.initialReplies
                    .filter { seen.insert($0.pid).inserted }
            }
        } catch {
            notice = "回复失败，草稿已保留：\(error.localizedDescription)"
        }
    }

    /// 正文图 + 评论图提前进缓存：正文 WebView 与评论 AsyncImage
    /// 渲染时直接命中，不逐张等网络（上限 40 张防刷爆队列）。
    private func prefetchImages(bodyHTML: String?, comments: [Comment]) {
        var urls: [String] = []
        if let bodyHTML { urls += HTMLText.parse(bodyHTML).images }
        for comment in comments {
            urls += HTMLText.parse(comment.content).images
        }
        ImagePrefetcher.prefetch(urlStrings: Array(urls.prefix(40)))
    }

    private func requireLogin() -> Bool {
        if isLoggedIn { return true }
        notice = "请先在「我的」页登录"
        return false
    }

    func toggleSubReplies(for comment: Comment) async {
        if expandedPids.contains(comment.pid) {
            expandedPids.remove(comment.pid)
            return
        }
        expandedPids.insert(comment.pid)
        guard subReplies[comment.pid] == nil else { return }
        if let fetched = try? await Deps.shared.hupuScraper
            .fetchSubReplies(tid: tid, parentPid: comment.pid) {
            subReplies[comment.pid] = fetched
            prefetchImages(bodyHTML: nil, comments: fetched)
        }
    }
}

struct PostDetailView: View {
    @StateObject private var store: PostDetailStore
    @State private var bodyHeight: CGFloat = 120
    @State private var viewerItem: ImageViewerItem?

    init(tid: String) {
        _store = StateObject(wrappedValue: PostDetailStore(tid: tid))
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 16) {
                SmallBackButton()
                Text("帖子详情")
                    .scaledFont(14, weight: .semibold)
                Spacer()
                Button { Task { await store.toggleCollect() } } label: {
                    Image(systemName: store.isCollected ? "star.fill" : "star")
                }
                .buttonStyle(.plain)
                .disabled(store.collecting)
                .help(store.isCollected ? "取消收藏" : "收藏")
                Button { Task { await store.toggleRecommend() } } label: {
                    Image(systemName: store.isRecommended
                          ? "hand.thumbsup.fill" : "hand.thumbsup")
                }
                .buttonStyle(.plain)
                .disabled(store.recommending)
                .help(store.isRecommended ? "取消推荐" : "推荐")
                Button {
                    if let url = URL(string: "https://bbs.hupu.com/\(store.tid).html") {
                        NSWorkspace.shared.open(url)
                    }
                } label: { Image(systemName: "safari") }
                .buttonStyle(.plain).help("在浏览器打开原帖")
            }
            .padding(.horizontal, 12)
            .topBarRow()
            Divider()
        Group {
            if store.loading && store.detail == nil {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if let error = store.errorMessage, store.detail == nil {
                VStack(spacing: 12) {
                    Text(error).foregroundStyle(.secondary)
                    Button("重试") { Task { await store.load() } }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if let detail = store.detail {
                ScrollView {
                    VStack(alignment: .leading, spacing: 18) {
                        header(detail)
                        HTMLBodyView(html: detail.content, height: $bodyHeight) { url in
                            viewerItem = ImageViewerItem(url: url)
                        }
                        .frame(height: bodyHeight)
                        linkPreviewSection(detail)
                        Divider()
                        commentsSection(detail)
                    }
                    .padding(20)
                    .frame(maxWidth: 860, alignment: .leading)
                    .frame(maxWidth: .infinity)
                }
            } else {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        }
        .sheet(item: $viewerItem) { item in
            ImageViewerView(url: item.url)
        }
        .safeAreaInset(edge: .bottom) {
            if store.detail != nil { replyBar }
        }
        .task { await store.load() }
    }

    private func header(_ detail: PostDetail) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(detail.title)
                .scaledFont(21, weight: .bold)
                .textSelection(.enabled)
            HStack(spacing: 10) {
                // 作者 uid 从楼主评论的 authorPuid 取（详情模型未带）
                let authorUid = detail.comments
                    .first(where: { $0.isAuthor })?.authorPuid ?? ""
                UserSpaceLink(uid: authorUid) {
                    HStack(spacing: 10) {
                        if !detail.authorAvatar.isEmpty,
                           let url = URL(string: detail.authorAvatar) {
                            AsyncImage(url: url) { phase in
                                if let image = phase.image {
                                    image.resizable().scaledToFill()
                                } else {
                                    Color.secondary.opacity(0.15)
                                }
                            }
                            .frame(width: 32, height: 32)
                            .clipShape(Circle())
                        }
                        Text(detail.author).scaledFont(14, weight: .semibold)
                    }
                }
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 8) {
                        if !detail.topicName.isEmpty { Text(detail.topicName) }
                        if !detail.time.isEmpty { Text(detail.time) }
                        if !detail.location.isEmpty { Text(detail.location) }
                        Text("浏览 \(detail.views)")
                        Text("回复 \(detail.replies)")
                    }
                    .scaledFont(12)
                    .foregroundStyle(.secondary)
                }
            }
        }
    }

    /// 底部固定回复栏：随时可见，不用滚到评论最底。
    private var replyBar: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let target = store.replyTarget {
                HStack(spacing: 8) {
                    Text("回复 \(target.username)：\(HTMLText.parse(target.content).text)")
                        .scaledFont(12)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                    Button("取消") { store.replyTarget = nil }
                        .buttonStyle(.link)
                        .scaledFont(12)
                }
            }
            if let notice = store.notice {
                Text(notice).scaledFont(12).foregroundStyle(Color.hupuRed)
            }
            HStack(alignment: .center, spacing: 10) {
                EmojiPickerButton(text: $store.replyDraft)
                TextField(store.isLoggedIn ? "写下你的回复…" : "登录后可回复",
                          text: $store.replyDraft, axis: .vertical)
                    .textFieldStyle(.roundedBorder)
                    .lineLimit(1...4)
                    .onSubmit { Task { await store.submitReply() } }
                Button(store.sendingReply ? "发送中…" : "回复") {
                    Task { await store.submitReply() }
                }
                .buttonStyle(.borderedProminent)
                .tint(.hupuRed)
                .disabled(store.sendingReply
                          || store.replyDraft.trimmingCharacters(
                              in: .whitespacesAndNewlines).isEmpty)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(.bar)
        .overlay(alignment: .top) { Divider() }
    }

    @ViewBuilder
    private func linkPreviewSection(_ detail: PostDetail) -> some View {
        let links = HTMLText.extractLinks(detail.content)
        if !links.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                ForEach(links, id: \.self) { link in
                    LinkPreviewCard(urlString: link)
                }
            }
        }
    }

    private func commentsSection(_ detail: PostDetail) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                SectionHeaderView(title: "全部评论", subtitle: "\(detail.replies) 条")
                Spacer()
                Picker("", selection: $store.commentSort) {
                    ForEach(PostDetailStore.CommentSort.allCases, id: \.self) { sort in
                        Text(sort.rawValue).tag(sort)
                    }
                }
                .pickerStyle(.segmented)
                .labelsHidden()
                .frame(width: 140)
            }
            .padding(.bottom, 2)

            ForEach(Array(store.displayedComments.enumerated()), id: \.element.pid) { index, comment in
                CommentRowView(
                    comment: comment,
                    subReplies: store.subReplies[comment.pid] ?? [],
                    expanded: store.expandedPids.contains(comment.pid),
                    liked: store.likedPids.contains(comment.pid),
                    alternate: index % 2 == 1,
                    onToggleSubReplies: {
                        Task { await store.toggleSubReplies(for: comment) }
                    },
                    onLike: { Task { await store.toggleLike(comment) } },
                    onReply: { store.replyTarget = comment },
                    onImageTap: { viewerItem = ImageViewerItem(url: $0) }
                )
            }

            if store.hasMoreComments {
                LoadMoreSentinel(isLoading: store.loadingMore) {
                    Task { await store.loadMoreComments() }
                }
            } else if !store.comments.isEmpty {
                Text("没有更多评论了")
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 14)
            }
        }
    }
}

/// 正文链接预览卡片：外链标题异步抓取（失败只显域名），点击浏览器打开。
private struct LinkPreviewCard: View {
    let urlString: String
    @State private var title: String?

    var body: some View {
        Button {
            if let url = URL(string: urlString) { NSWorkspace.shared.open(url) }
        } label: {
            HStack(spacing: 10) {
                Image(systemName: "link")
                    .foregroundStyle(Color.hupuRed)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title ?? host)
                        .scaledFont(13, weight: .medium)
                        .lineLimit(1)
                    Text(urlString)
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Spacer()
                Image(systemName: "arrow.up.right")
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .feedCardStyle()
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .help("在浏览器打开链接")
        .task { title = await LinkTitleCache.shared.title(for: urlString) }
    }

    private var host: String {
        URL(string: urlString)?.host ?? urlString
    }
}

@MainActor
private final class LinkTitleCache {
    static let shared = LinkTitleCache()
    private var cache: [String: String] = [:]

    func title(for urlString: String) async -> String? {
        if let cached = cache[urlString] { return cached }
        guard let url = URL(string: urlString) else { return nil }
        var request = URLRequest(url: url)
        request.timeoutInterval = 6
        request.setValue("Mozilla/5.0", forHTTPHeaderField: "User-Agent")
        guard let (data, _) = try? await URLSession.shared.data(for: request),
              let html = String(data: data.prefix(65536), encoding: .utf8),
              let regex = try? NSRegularExpression(
                  pattern: "<title[^>]*>([^<]+)</title>",
                  options: .caseInsensitive),
              let match = regex.firstMatch(
                  in: html, range: NSRange(html.startIndex..., in: html)),
              let range = Range(match.range(at: 1), in: html)
        else { return nil }
        let title = String(html[range])
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard !title.isEmpty else { return nil }
        cache[urlString] = title
        return title
    }
}

private struct CommentRowView: View {
    let comment: Comment
    var subReplies: [Comment] = []
    var expanded = false
    var liked = false
    var alternate = false
    var onToggleSubReplies: (() -> Void)? = nil
    var onLike: (() -> Void)? = nil
    var onReply: (() -> Void)? = nil
    var onImageTap: ((URL) -> Void)? = nil
    var isSubReply = false

    var body: some View {
        let parsed = HTMLText.parse(comment.content)
        HStack(alignment: .top, spacing: 10) {
            UserSpaceLink(uid: comment.authorPuid) {
                AsyncImage(url: URL(string: comment.avatar)) { phase in
                    if let image = phase.image {
                        image.resizable().scaledToFill()
                    } else {
                        Color.secondary.opacity(0.15)
                    }
                }
                .frame(width: 36, height: 36)
                .clipShape(Circle())
            }

            VStack(alignment: .leading, spacing: 7) {
                HStack(spacing: 6) {
                    UserSpaceLink(uid: comment.authorPuid) {
                        Text(comment.username).scaledFont(14, weight: .semibold)
                    }
                    if comment.isAuthor {
                        Text("楼主")
                            .scaledFont(10, weight: .bold)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 4).padding(.vertical, 1)
                            .background(Color.red)
                            .clipShape(RoundedRectangle(cornerRadius: 3))
                    }
                    Spacer()
                    if let onLike {
                        Button(action: onLike) {
                            Label("\(comment.lights + (liked ? 1 : 0))",
                                  systemImage: liked
                                      ? "hand.thumbsup.fill" : "hand.thumbsup")
                                .scaledFont(12)
                                .foregroundStyle(liked ? Color.red : Color.secondary)
                        }
                        .buttonStyle(.plain)
                        .help("点亮")
                    } else if comment.lights > 0 {
                        Label("\(comment.lights)", systemImage: "hand.thumbsup")
                            .scaledFont(12)
                            .foregroundStyle(.secondary)
                    }
                }

                if let quote = comment.quoteContent, !quote.isEmpty {
                    VStack(alignment: .leading, spacing: 2) {
                        if let name = comment.quoteUsername, !name.isEmpty {
                            Text(name).scaledFont(12, weight: .semibold)
                        }
                        Text(HTMLText.parse(quote).text)
                            .scaledFont(13)
                            .foregroundStyle(.secondary)
                            .lineLimit(3)
                    }
                    .padding(8)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.secondary.opacity(0.08))
                    .clipShape(RoundedRectangle(cornerRadius: 6))
                }

                if !parsed.text.isEmpty {
                    Text(parsed.text)
                        .scaledFont(15)
                        .lineSpacing(3)
                        .textSelection(.enabled)
                }

                ForEach(Array(parsed.images.enumerated()), id: \.offset) { _, urlString in
                    if let url = URL(string: urlString) {
                        AsyncImage(url: url) { phase in
                            if let image = phase.image {
                                image.resizable().scaledToFit()
                            } else {
                                Color.secondary.opacity(0.1)
                                    .frame(width: 200, height: 120)
                            }
                        }
                        .frame(maxWidth: 360, maxHeight: 320, alignment: .leading)
                        .clipShape(RoundedRectangle(cornerRadius: 6))
                        .onTapGesture {
                            if let onImageTap {
                                onImageTap(url)
                            } else {
                                NSWorkspace.shared.open(url)
                            }
                        }
                        .help("点击查看大图")
                    }
                }

                HStack(spacing: 10) {
                    if !comment.time.isEmpty { Text(comment.time) }
                    if !comment.location.isEmpty { Text(comment.location) }
                    if !isSubReply, let onReply {
                        Button("回复", action: onReply)
                            .buttonStyle(.link)
                    }
                    if !isSubReply, comment.replyCount > 0, let onToggleSubReplies {
                        Button(expanded ? "收起回复" : "\(comment.replyCount) 条回复") {
                            onToggleSubReplies()
                        }
                        .buttonStyle(.link)
                    }
                }
                .scaledFont(12)
                .foregroundStyle(.secondary)

                if expanded {
                    VStack(alignment: .leading, spacing: 8) {
                        if subReplies.isEmpty {
                            Text("加载中…")
                                .scaledFont(11)
                                .foregroundStyle(.secondary)
                                .padding(.vertical, 6)
                        }
                        ForEach(Array(subReplies.enumerated()), id: \.element.pid) { index, sub in
                            CommentRowView(comment: sub,
                                           alternate: index % 2 == 1,
                                           onImageTap: onImageTap,
                                           isSubReply: true)
                        }
                    }
                    .padding(.leading, 12)
                    .overlay(alignment: .leading) {
                        Rectangle()
                            .fill(Color.secondary.opacity(0.25))
                            .frame(width: 2)
                    }
                }
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .feedCardStyle(alternate: alternate)
    }
}
