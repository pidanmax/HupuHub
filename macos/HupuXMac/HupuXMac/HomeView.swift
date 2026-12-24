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
import AppKit

@MainActor
final class HomeStore: ObservableObject {
    /// 常驻单例：切走再切回首页不重建、不重新拉数据，
    /// 消除侧边栏切首页的卡顿（旧实现每次切换整页重建+重拉）。
    static let shared = HomeStore()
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
    @StateObject private var store = HomeStore.shared
    @StateObject private var channelStore = HomeChannelStore.shared
    @State private var showChannelManage = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                HomeChannelBar(selection: $channelStore.channel) { channel in
                    Task { await channelChanged(channel) }
                }
                Divider()
                if let tag = scheduleTag {
                    HomeScheduleStrip(tag: tag)
                        .id(tag.businessId)
                }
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
                Image(systemName: "cpu").scaledFont(26).foregroundStyle(.secondary)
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
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                if channelStore.channel == .recommend {
                    ForEach(Array(store.posts.enumerated()), id: \.element.tid) { index, post in
                        NavigationLink { PostDetailView(tid: post.tid) } label: {
                            PostRowView(post: post, alternate: index % 2 == 1)
                        }
                        .buttonStyle(PressableButtonStyle())
                        .cardAppear(index: index)
                                            }
                } else {
                    ForEach(Array(store.hotItems.enumerated()), id: \.element.tagId) { index, item in
                        HotRowView(item: item, alternate: index % 2 == 1)
                                                }
                }
            
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 12)
                .buttonStyle(.plain)
            }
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
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                ForEach(Array(channelStore.newsItems.enumerated()), id: \.element.id) { index, item in
                    NavigationLink { PostDetailView(tid: item.tid) } label: {
                        HomeNewsRowView(item: item, alternate: index % 2 == 1)
                    }
                    .buttonStyle(PressableButtonStyle())
                    .cardAppear(index: index)
                                    }
                if channelStore.hasMore {
                    LoadMoreSentinel(isLoading: channelStore.loadingMore) {
                        Task { await channelStore.loadMore() }
                    }
                }
            
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 12)
                .buttonStyle(.plain)
            }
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
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                ForEach(Array(channelStore.walkingPosts.enumerated()), id: \.element.tid) { index, post in
                    NavigationLink { PostDetailView(tid: post.tid) } label: {
                        PostRowView(post: post, alternate: index % 2 == 1)
                    }
                    .buttonStyle(PressableButtonStyle())
                    .cardAppear(index: index)
                                    }
                if channelStore.hasMore {
                    LoadMoreSentinel(isLoading: channelStore.loadingMore) {
                        Task { await channelStore.loadMore() }
                    }
                }
            
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 12)
                .buttonStyle(.plain)
            }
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
    var alternate = false

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            VStack(alignment: .leading, spacing: 7) {
                Text(post.title)
                    .scaledFont(15, weight: .semibold)
                    .lineSpacing(2)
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
                .scaledFont(12)
                .foregroundStyle(.secondary)
            }
            Spacer()
            if let first = post.images.first, let url = URL(string: first) {
                AsyncImage(url: url,
                           transaction: Transaction(animation: Motion.appear)) { phase in
                    if let image = phase.image {
                        image.resizable().scaledToFill()
                            .transition(.opacity)
                    } else {
                        Color.secondary.opacity(0.15)
                    }
                }
                .frame(width: 112, height: 74)
                .clipShape(RoundedRectangle(cornerRadius: 10))
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .feedCardStyle(alternate: alternate)
        .contentShape(Rectangle())
    }
}

private struct HotRowView: View {
    let item: HotItem
    var alternate = false

    var body: some View {
        HStack(spacing: 14) {
            Text("\(item.rank)")
                .scaledFont(15, weight: .heavy, monospacedDigit: true)
                .foregroundStyle(item.rank <= 3 ? Color.red : Color.secondary)
                .frame(width: 32)
            VStack(alignment: .leading, spacing: 3) {
                Text(item.tagName)
                    .scaledFont(15, weight: .semibold)
                    .lineSpacing(2)
                    .lineLimit(2)
                if item.heat > 0 {
                    Text("热度 \(item.heat)")
                        .scaledFont(12)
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
                .frame(width: 48, height: 48)
                .clipShape(RoundedRectangle(cornerRadius: 8))
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 11)
        .frame(maxWidth: .infinity, alignment: .leading)
        .feedCardStyle(alternate: alternate)
        .contentShape(Rectangle())
    }
}


/// 首页频道顶部赛程条：今天起未来几天比赛横向滑动，标题点进完整赛程。
struct HomeScheduleStrip: View {
    let tag: MatchTag
    @State private var days: [MatchDay] = []
    // 按住鼠标左键拖动滑动：offset 平移，无滚动条
    @State private var dragOffset: CGFloat = 0
    @State private var dragBase: CGFloat = 0
    @State private var isDragging = false
    /// 本次按压是否已发生拖动（>4pt）：松手后 300ms 内卡片点击一律作废，
    /// 拖动绝不误点进详情；纯单击（无拖动）正常进入。
    @State private var didDrag = false
    @State private var suppressTapUntil = Date.distantPast
    @State private var selectedMatch: MatchItem?
    @State private var containerWidth: CGFloat = 0
    @State private var contentHeight: CGFloat = 104
    /// 赛程缓存：切回首页直接用缓存渲染，后台再刷新，不闪空不卡
    private static var cache: [String: [MatchDay]] = [:]

    private var flatMatches: [(day: MatchDay, match: MatchItem)] {
        days.flatMap { day in day.matches.map { (day, $0) } }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if !days.isEmpty {
                HStack(spacing: 6) {
                    NavigationLink {
                        ScheduleListView(tag: tag)
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "sportscourt")
                                .foregroundStyle(Color.hupuRed)
                            Text("赛程")
                                .scaledFont(13, weight: .bold)
                            Image(systemName: "chevron.right")
                                .scaledFont(10, weight: .bold)
                                .foregroundStyle(.secondary)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .help("查看完整赛程")
                    Spacer()
                    Button { scroll(by: -3) } label: {
                        Image(systemName: "chevron.left.circle.fill")
                            .scaledFont(16)
                            .foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                    .help("向左滑动")
                    Button { scroll(by: 3) } label: {
                        Image(systemName: "chevron.right.circle.fill")
                            .scaledFont(16)
                            .foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                    .help("向右滑动")
                }
                .padding(.horizontal, 16)
                .padding(.top, 10)
                // GeometryReader 限宽：内层 fixedSize 横排只在容器内平移裁剪，
                // 绝不把理想宽度（数千 pt）报给父布局撑爆窗口/侧边栏。
                GeometryReader { geo in
                    HStack(spacing: 10) {
                        ForEach(flatMatches, id: \.match.matchId) { entry in
                            Button {
                                // 拖动过的按压 / 松手后 300ms 内的点击全部作废
                                guard !didDrag, Date() >= suppressTapUntil
                                else { return }
                                selectedMatch = entry.match
                            } label: {
                                matchCard(entry.match, dayLabel: entry.day.label)
                            }
                            .buttonStyle(.plain)
                            .help("查看比赛详情")
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .fixedSize(horizontal: true, vertical: false)
                    .background(GeometryReader { inner in
                        Color.clear
                            .onAppear { contentHeight = inner.size.height }
                            .onChange(of: inner.size.height) { _, h in
                                contentHeight = h
                            }
                    })
                    .offset(x: dragOffset)
                    .frame(width: geo.size.width, height: contentHeight,
                           alignment: .leading)
                    .clipped()
                    .contentShape(Rectangle())
                    .simultaneousGesture(
                        DragGesture(minimumDistance: 4)
                            .onChanged { value in
                                if abs(value.translation.width) > 4
                                    || abs(value.translation.height) > 4 {
                                    didDrag = true
                                }
                                isDragging = true
                                NSCursor.closedHand.set()
                                dragOffset = clamped(dragBase + value.translation.width,
                                                     container: geo.size.width)
                            }
                            .onEnded { value in
                                let fling = value.predictedEndTranslation.width
                                    - value.translation.width
                                let target = clamped(
                                    dragOffset + fling * 0.55,
                                    container: geo.size.width)
                                withAnimation(Motion.fling) {
                                    dragOffset = target
                                }
                                dragBase = target
                                NSCursor.openHand.set()
                                // 松手后 300ms 内禁用卡片点击，防拖动误点
                                suppressTapUntil = Date().addingTimeInterval(0.3)
                                Task {
                                    try? await Task.sleep(nanoseconds: 300_000_000)
                                    isDragging = false
                                    didDrag = false
                                }
                            }
                    )
                    .onHover { hovering in
                        if hovering { NSCursor.openHand.push() }
                        else { NSCursor.pop() }
                    }
                    .onAppear { containerWidth = geo.size.width }
                    .onChange(of: geo.size.width) { _, w in
                        containerWidth = w
                        dragOffset = clamped(dragOffset, container: w)
                        dragBase = dragOffset
                    }
                }
                .frame(height: contentHeight)
                .help("按住鼠标左键拖动查看更多赛程")
                Divider()
            }
        }
        .task(id: tag.businessId) { await load() }
        .navigationDestination(isPresented: Binding(
            get: { selectedMatch != nil },
            set: { if !$0 { selectedMatch = nil } }
        )) {
            if let selectedMatch {
                MatchDetailView(match: selectedMatch)
            }
        }
    }

    /// 卡片宽 220 + 间距 10，左右内边距各 16。
    private var contentWidth: CGFloat {
        let n = CGFloat(flatMatches.count)
        return n > 0 ? n * 220 + (n - 1) * 10 + 32 : 0
    }

    private func clamped(_ value: CGFloat, container: CGFloat) -> CGFloat {
        let minOffset = min(0, container - contentWidth)
        return min(0, max(minOffset, value))
    }

    private func scroll(by cards: Int) {
        withAnimation(Motion.fling) {
            dragOffset = clamped(dragOffset - CGFloat(cards) * 230, container: containerWidth)
        }
        dragBase = dragOffset
    }

    private func matchCard(_ match: MatchItem, dayLabel: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                StatusBadge(text: match.statusDesc.isEmpty ? match.competition : match.statusDesc,
                            color: match.isLive ? .hupuRed : .secondary)
                Text(dayLabel)
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                Spacer(minLength: 0)
            }
            ForEach(Array(match.sides.enumerated()), id: \.offset) { _, side in
                HStack(spacing: 7) {
                    RemoteLogoView(urlString: side.logo, size: 20)
                    Text(side.name)
                        .scaledFont(13, weight: .medium)
                        .lineLimit(1)
                    Spacer(minLength: 8)
                    Text(side.score.isEmpty ? "-" : side.score)
                        .scaledFont(14, weight: .bold, monospacedDigit: true)
                }
            }
        }
        .padding(12)
        .frame(width: 220, alignment: .leading)
        .cardStyle()
        .contentShape(Rectangle())
    }

    private func load() async {
        // 先用缓存立即渲染（切回首页零等待），再后台刷新；
        // 不清空 days，避免赛程条先消失再出现造成布局跳动
        if days.isEmpty, let cached = Self.cache[tag.businessId] {
            days = cached
        }
        // 英雄联盟频道合并 LOL/LPL/LCK 三个分区赛程，避免只看到一部分
        let tags: [MatchTag] = tag.businessId == "lol" ? [.lol, .lpl, .lck] : [tag]
        var byDate: [String: MatchDay] = [:]
        var seen = Set<String>()
        for t in tags {
            guard let schedule = try? await Deps.shared.matchScraper
                .fetchSchedule(tag: t) else { continue }
            for day in schedule.days {
                let fresh = day.matches.filter { seen.insert($0.matchId).inserted }
                guard !fresh.isEmpty else { continue }
                if let existing = byDate[day.date] {
                    byDate[day.date] = MatchDay(
                        date: day.date, label: existing.label,
                        matches: existing.matches + fresh)
                } else {
                    byDate[day.date] = MatchDay(
                        date: day.date, label: day.label, matches: fresh)
                }
            }
        }
        let allDays = byDate.values.sorted { $0.date < $1.date }
        guard !allDays.isEmpty else { return }
        let fmt = DateFormatter()
        fmt.dateFormat = "yyyy-MM-dd"
        let monthAgo = fmt.string(from: Date().addingTimeInterval(-30 * 86400))
        // 近 30 天 + 全部未来赛程；休赛期无未来时显示最近 30 天（官方约 100 场全量）
        let window = allDays.filter { $0.date >= monthAgo }
        let fresh = window.isEmpty ? Array(allDays.suffix(30)) : window
        Self.cache[tag.businessId] = fresh
        if days.isEmpty {
            withAnimation(Motion.appear) { days = fresh }
        } else {
            days = fresh
        }
    }
}

/// 完整赛程页：某分区近几天全部比赛（首页赛程标题点入）。
struct ScheduleListView: View {
    let tag: MatchTag
    @State private var days: [MatchDay] = []
    @State private var loading = true
    @State private var errorMessage: String?

    var body: some View {
        Group {
            if loading && days.isEmpty {
                LoadingErrorView()
            } else if let errorMessage, days.isEmpty {
                LoadingErrorView(error: errorMessage) { Task { await load() } }
            } else if days.isEmpty {
                LoadingErrorView(error: "这个分区暂时没有赛程")
            } else {
                ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 18) {
                        ForEach(days, id: \.date) { day in
                            VStack(alignment: .leading, spacing: 10) {
                                SectionHeaderView(
                                    title: day.label,
                                    subtitle: "\(day.matches.count) 场")
                                ForEach(day.matches, id: \.matchId) { match in
                                    NavigationLink {
                                        MatchDetailView(match: match)
                                    } label: {
                                        ScheduleMatchRow(match: match)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .id(day.date)
                        }
                    }
                    .padding(16)
                    .frame(maxWidth: 860, alignment: .leading)
                    .frame(maxWidth: .infinity)
                }
                .onAppear {
                    let fmt = DateFormatter()
                    fmt.dateFormat = "yyyy-MM-dd"
                    let today = fmt.string(from: Date())
                    let target = days.first(where: { $0.date >= today })?.date
                        ?? days.last?.date
                    if let target { proxy.scrollTo(target, anchor: .top) }
                }
                }
            }
        }
        .navigationTitle("\(tag.label)赛程")
        .task(id: tag.businessId) { await load() }
    }

    private func load() async {
        loading = true
        errorMessage = nil
        defer { loading = false }
        do {
            // 完整赛程：官方返回的全部场次都显示；英雄联盟合并 LOL/LPL/LCK
            let tags: [MatchTag] = tag.businessId == "lol" ? [.lol, .lpl, .lck] : [tag]
            var byDate: [String: MatchDay] = [:]
            var seen = Set<String>()
            for t in tags {
                let schedule = try await Deps.shared.matchScraper.fetchSchedule(tag: t)
                for day in schedule.days {
                    let fresh = day.matches.filter { seen.insert($0.matchId).inserted }
                    guard !fresh.isEmpty else { continue }
                    if let existing = byDate[day.date] {
                        byDate[day.date] = MatchDay(
                            date: day.date, label: existing.label,
                            matches: existing.matches + fresh)
                    } else {
                        byDate[day.date] = MatchDay(
                            date: day.date, label: day.label, matches: fresh)
                    }
                }
            }
            days = byDate.values.sorted { $0.date < $1.date }
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

private struct ScheduleMatchRow: View {
    let match: MatchItem

    var body: some View {
        HStack(spacing: 14) {
            VStack(alignment: .leading, spacing: 5) {
                ForEach(Array(match.sides.enumerated()), id: \.offset) { _, side in
                    HStack(spacing: 8) {
                        RemoteLogoView(urlString: side.logo, size: 22)
                        Text(side.name).scaledFont(13, weight: .medium).lineLimit(1)
                        Spacer(minLength: 8)
                        Text(side.score.isEmpty ? "-" : side.score)
                            .scaledFont(15, weight: .bold, monospacedDigit: true)
                    }
                }
            }
            Divider().frame(height: 44)
            VStack(alignment: .leading, spacing: 4) {
                StatusBadge(text: match.statusDesc.isEmpty ? "未开始" : match.statusDesc,
                            color: match.isLive ? .hupuRed : .secondary)
                if !match.competition.isEmpty {
                    Text(match.competition)
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
            .frame(width: 110, alignment: .leading)
            Image(systemName: "chevron.right")
                .scaledFont(11, weight: .semibold)
                .foregroundStyle(.secondary)
        }
        .padding(12)
        .cardStyle()
        .contentShape(Rectangle())
    }
}
