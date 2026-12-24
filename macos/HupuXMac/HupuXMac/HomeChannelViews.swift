//
//  HomeChannelViews.swift
//  HupuXMac
//
//  首页频道资讯视图（对应 iOS HomeChannelViews 核心列表）：
//  频道横向切换、官方资讯列表、步行街、分页加载、频道管理。
//  未移植：频道顶部赛程卡、联赛数据榜入口。
//

import Shared
import Combine
import SwiftUI

@MainActor
final class HomeChannelStore: ObservableObject {
    /// 常驻单例：切回首页保留频道与资讯缓存，不重新拉数据
    static let shared = HomeChannelStore()
    @Published var channel: HomeChannel = .nba
    @Published var newsItems: [HomeNewsItem] = []
    @Published var walkingPosts: [Post] = []
    @Published var loading = false
    @Published var loadingMore = false
    @Published var hasMore = false
    @Published var errorMessage: String?

    private var preCount = 0
    private var walkingCursor: String?
    private var cache: [HomeChannel: [HomeNewsItem]] = [:]

    var isNewsChannel: Bool { channel.newsTagCode != nil }

    func select(_ newChannel: HomeChannel) async {
        channel = newChannel
        errorMessage = nil
        if let cached = cache[newChannel], !cached.isEmpty {
            newsItems = cached
            return
        }
        await load(reset: true)
    }

    func load(reset: Bool) async {
        if reset {
            preCount = 0
            walkingCursor = nil
            if isNewsChannel { newsItems = cache[channel] ?? [] }
        }
        loading = newsItems.isEmpty && walkingPosts.isEmpty
        errorMessage = nil
        defer { loading = false }
        do {
            if let tag = channel.newsTagCode {
                let page = try await HomeFeedService.shared.fetchNewsChannel(
                    tagCode: tag, preCount: reset ? 0 : preCount)
                if reset {
                    newsItems = page.items
                } else {
                    var seen = Set(newsItems.map(\.tid))
                    newsItems += page.items.filter { seen.insert($0.tid).inserted }
                }
                preCount += page.rawCount
                hasMore = page.hasMore
                cache[channel] = newsItems
            } else if channel == .gambia {
                let page = try await HomeFeedService.shared.fetchWalkingStreet(
                    cursor: reset ? nil : walkingCursor)
                if reset {
                    walkingPosts = page.posts
                } else {
                    var seen = Set(walkingPosts.map(\.tid))
                    walkingPosts += page.posts.filter { seen.insert($0.tid).inserted }
                }
                walkingCursor = page.nextCursor
                hasMore = page.hasMore
            }
        } catch {
            if newsItems.isEmpty && walkingPosts.isEmpty {
                errorMessage = error.localizedDescription
            }
            hasMore = false
        }
    }

    func loadMore() async {
        guard hasMore, !loadingMore else { return }
        loadingMore = true
        await load(reset: false)
        loadingMore = false
    }
}

struct HomeChannelBar: View {
    @Binding var selection: HomeChannel
    var onSelect: (HomeChannel) -> Void
    @Namespace private var capsuleNS
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        DraggableHBar { suppressTap in
            HStack(spacing: 6) {
                ForEach(HomeChannelPreferences.shared.visibleChannels) { channel in
                    Button {
                        guard !suppressTap else { return }
                        withAnimation(reduceMotion ? nil : Motion.select) {
                            selection = channel
                        }
                        onSelect(channel)
                    } label: {
                        Text(channel.title)
                            .scaledFont(14, weight: selection == channel ? .bold : .regular)
                            .foregroundStyle(selection == channel
                                             ? Color.white : Color.primary)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background {
                                if selection == channel {
                                    Capsule().fill(Color.hupuRed)
                                        .matchedGeometryEffect(
                                            id: "channelCapsule", in: capsuleNS)
                                } else {
                                    Capsule().fill(Color.secondary.opacity(0.10))
                                }
                            }
                    }
                    .buttonStyle(PressableButtonStyle())
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
        }
    }
}

struct HomeNewsRowView: View {
    let item: HomeNewsItem
    var alternate = false

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            VStack(alignment: .leading, spacing: 7) {
                HStack(spacing: 6) {
                    if item.isPinned {
                        Text("置顶")
                            .scaledFont(11, weight: .bold)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 5).padding(.vertical, 1)
                            .background(Color.red, in: Capsule())
                    }
                    ForEach(item.badges, id: \.name) { badge in
                        Text(badge.name)
                            .scaledFont(11)
                            .foregroundStyle(Color(hexString: badge.colorHex))
                    }
                }
                Text(item.title)
                    .scaledFont(15, weight: .semibold)
                    .lineSpacing(2)
                    .lineLimit(2)
                HStack(spacing: 12) {
                    if !item.publishTime.isEmpty { Text(item.publishTime) }
                    Text("回复 \(item.replies)")
                    if item.lights > 0 { Text("亮了 \(item.lights)") }
                    if item.isVideo {
                        Label("视频", systemImage: "play.rectangle")
                    }
                }
                .scaledFont(12)
                .foregroundStyle(.secondary)
            }
            Spacer()
            if !item.img.isEmpty, let url = URL(string: item.img) {
                AsyncImage(url: url) { phase in
                    if let image = phase.image {
                        image.resizable().scaledToFill()
                    } else {
                        Color.secondary.opacity(0.15)
                    }
                }
                .frame(width: 124, height: 82)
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

extension Color {
    init(hexString: String) {
        var hex = hexString.trimmingCharacters(in: .whitespaces)
        if hex.hasPrefix("#") { hex.removeFirst() }
        var value: UInt64 = 0
        Scanner(string: hex).scanHexInt64(&value)
        let r = Double((value >> 16) & 0xFF) / 255
        let g = Double((value >> 8) & 0xFF) / 255
        let b = Double(value & 0xFF) / 255
        self.init(red: r, green: g, blue: b)
    }
}

/// 频道管理：显隐与排序（对应 iOS 顶部 ≡ 频道管理）。
struct HomeChannelManageView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var refreshToken = 0

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("频道管理").scaledFont(13, weight: .semibold)
                Spacer()
                Button("恢复默认") {
                    HomeChannelPreferences.shared.resetToDefault()
                    refreshToken += 1
                }
                Button("完成") { dismiss() }
                    .buttonStyle(.borderedProminent)
            }
            .padding(14)
            Divider()
            List {
                ForEach(HomeChannelPreferences.shared.allOrdered) { channel in
                    HStack(spacing: 10) {
                        Image(systemName: channel.sidebarIcon)
                            .frame(width: 22)
                            .foregroundStyle(.secondary)
                        Text(channel.title)
                        if channel.isCore {
                            Text("核心").scaledFont(11).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Button {
                            HomeChannelPreferences.shared.moveUp(channel)
                            refreshToken += 1
                        } label: { Image(systemName: "chevron.up") }
                        .disabled(!HomeChannelPreferences.shared.canMoveUp(channel))
                        Button {
                            HomeChannelPreferences.shared.moveDown(channel)
                            refreshToken += 1
                        } label: { Image(systemName: "chevron.down") }
                        .disabled(!HomeChannelPreferences.shared.canMoveDown(channel))
                        Toggle("", isOn: Binding(
                            get: { HomeChannelPreferences.shared.isEnabled(channel) },
                            set: {
                                HomeChannelPreferences.shared.setEnabled(
                                    channel, enabled: $0)
                                refreshToken += 1
                            }))
                        .labelsHidden()
                        .disabled(channel.isCore)
                    }
                    .buttonStyle(.plain)
                }
            }
            .listStyle(.inset)
            .id(refreshToken)
        }
        .frame(width: 460, height: 520)
    }
}
