//
//  DiscoverView.swift
//  HupuXMac
//
//  发现：顶部「我的关注」+ 全部专区分类网格（一行多个），可按分类筛选、
//  按名称搜索；点专区进帖子列表，点帖子进详情。
//

import Shared
import Combine
import SwiftUI

struct ZoneRoute: Hashable {
    let topicId: Int32
    let name: String
    let logo: String
}

@MainActor
final class DiscoverStore: ObservableObject {
    @Published var categories: [ZoneCategory] = []
    @Published var followed: [FollowedZoneEntity] = []
    @Published var loading = false
    @Published var errorMessage: String?

    /// force=true 时无视已有缓存强制刷新（刷新按钮/重试）。
    func load(force: Bool = false) async {
        guard (force || categories.isEmpty), !loading else { return }
        loading = true
        errorMessage = nil
        defer { loading = false }
        do {
            categories = try await Deps.shared.zoneRepository.getZoneList()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    /// 我的关注（本地关注记录，与专区页「关注」按钮同一份数据）。
    func loadFollowed() async {
        if let zones = try? await Deps.shared.followedZonesRepository.getAllOnce() {
            followed = zones
        }
    }
}

struct DiscoverView: View {
    /// 是否为当前选中板块：常驻保活切回不触发 onAppear，
    /// 靠此变化刷新关注列表。
    var isActive = true
    @StateObject private var store = DiscoverStore()
    @State private var selectedCategoryId: Int32? = nil
    @State private var query = ""

    private var followedMatches: [FollowedZoneEntity] {
        query.isEmpty
            ? store.followed
            : store.followed.filter { $0.topicName.contains(query) }
    }

    private var visibleCategories: [ZoneCategory] {
        store.categories.filter { category in
            (selectedCategoryId == nil || category.categoryId == selectedCategoryId)
                && (query.isEmpty
                    || category.zones.contains { $0.topicName.contains(query) })
        }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                HStack(spacing: 10) {
                    HStack(spacing: 6) {
                        Image(systemName: "magnifyingglass")
                            .foregroundStyle(.secondary)
                        TextField("搜索专区", text: $query)
                            .textFieldStyle(.plain)
                    }
                    .padding(.horizontal, 10).padding(.vertical, 6)
                    .background(Color.secondary.opacity(0.1),
                                in: RoundedRectangle(cornerRadius: 8))
                    .frame(maxWidth: 260)
                    Spacer()
                    NavigationLink { LeagueStandingsView() } label: {
                        Label("联赛榜单", systemImage: "list.number")
                    }
                    .help("积分榜 / 战绩榜 / 球员榜")
                    Picker("分类", selection: $selectedCategoryId) {
                        Text("全部").tag(Int32?.none)
                        ForEach(store.categories, id: \.categoryId) { category in
                            Text(category.name).tag(Int32?.some(category.categoryId))
                        }
                    }
                    .pickerStyle(.menu).frame(width: 130)
                    Button {
                        Task {
                            await store.load(force: true)
                            await store.loadFollowed()
                        }
                    } label: {
                        Image(systemName: "arrow.clockwise")
                            .frame(width: 28, height: 28)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain).help("刷新")
                }
                .padding(.horizontal, 16)
                .topBarRow()
                Divider()
            Group {
                if store.loading && store.categories.isEmpty {
                    ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if let error = store.errorMessage, store.categories.isEmpty {
                    VStack(spacing: 12) {
                        Text(error).foregroundStyle(.secondary)
                        Button("重试") { Task { await store.load(force: true) } }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if visibleCategories.isEmpty && followedMatches.isEmpty
                            && (selectedCategoryId != nil || !query.isEmpty
                                || store.categories.isEmpty) {
                    VStack(spacing: 12) {
                        Text(!query.isEmpty
                             ? "没有找到「\(query)」相关专区"
                             : (selectedCategoryId != nil
                                ? "这个分类暂时没有专区" : "暂无专区"))
                            .foregroundStyle(.secondary)
                        if !query.isEmpty {
                            Button("清除搜索") { query = "" }
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 22) {
                            if selectedCategoryId == nil {
                                followedSection
                            }
                            ForEach(visibleCategories, id: \.categoryId) { category in
                                categorySection(category)
                            }
                        }
                        .padding(20)
                    }
                    .refreshable {
                        await store.load(force: true)
                        await store.loadFollowed()
                    }
                }
            }
            }
            .navigationDestination(for: ZoneRoute.self) { route in
                ZoneDetailView(route: route)
            }
            .navigationDestination(for: String.self) { tid in
                PostDetailView(tid: tid)
            }
        }
        .task {
            await store.load()
            await store.loadFollowed()
        }
        .onAppear { Task { await store.loadFollowed() } }
        .onChange(of: isActive) { _, active in
            // 切回发现页刷新关注列表（专区页新关注/取消后立刻可见）
            if active { Task { await store.loadFollowed() } }
        }
    }

    private var gridColumns: [GridItem] {
        [GridItem(.adaptive(minimum: 190, maximum: 240), spacing: 10)]
    }

    /// 顶部「我的关注」：一行多个网格，空时给提示。
    @ViewBuilder
    private var followedSection: some View {
        let zones = followedMatches
        if query.isEmpty || !zones.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                SectionHeaderView(title: "我的关注",
                                  subtitle: zones.isEmpty ? "" : "\(zones.count) 个专区")
                if zones.isEmpty {
                    HStack(spacing: 8) {
                        Image(systemName: "star")
                            .foregroundStyle(Color.orange)
                        Text("暂无关注专区，进入任意专区点「关注」后会显示在这里")
                            .scaledFont(12)
                            .foregroundStyle(.secondary)
                        Spacer(minLength: 0)
                    }
                    .padding(12)
                    .cardStyle()
                } else {
                    LazyVGrid(columns: gridColumns, alignment: .leading, spacing: 10) {
                        ForEach(zones, id: \.topicId) { zone in
                            NavigationLink { ZoneDetailView(route: ZoneRoute(
                                topicId: zone.topicId,
                                name: zone.topicName,
                                logo: zone.topicLogo
                            )) } label: {
                                ZoneCardView(name: zone.topicName,
                                             logo: zone.topicLogo,
                                             subtitle: "已关注",
                                             subtitleColor: .hupuRed)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
        }
    }

    private func categorySection(_ category: ZoneCategory) -> some View {
        let zones = query.isEmpty
            ? category.zones
            : category.zones.filter { $0.topicName.contains(query) }
        return VStack(alignment: .leading, spacing: 12) {
            SectionHeaderView(title: category.name,
                              subtitle: "\(zones.count) 个专区")
            // 一行多个：自适应网格，紧凑卡片
            LazyVGrid(columns: gridColumns, alignment: .leading, spacing: 10) {
                ForEach(zones, id: \.topicId) { zone in
                    NavigationLink { ZoneDetailView(route: ZoneRoute(
                        topicId: zone.topicId,
                        name: zone.topicName,
                        logo: zone.topicLogo
                    )) } label: {
                        ZoneCardView(name: zone.topicName,
                                     logo: zone.topicLogo,
                                     subtitle: zone.count,
                                     subtitleColor: .secondary)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}

private struct ZoneCardView: View {
    let name: String
    let logo: String
    let subtitle: String
    var subtitleColor: Color = .secondary

    var body: some View {
        HStack(spacing: 10) {
            AsyncImage(url: URL(string: logo)) { phase in
                if let image = phase.image {
                    image.resizable().scaledToFill()
                } else {
                    Color.secondary.opacity(0.15)
                }
            }
            .frame(width: 38, height: 38)
            .clipShape(RoundedRectangle(cornerRadius: 9))

            VStack(alignment: .leading, spacing: 2) {
                Text(name)
                    .scaledFont(13, weight: .medium)
                    .lineLimit(1)
                if !subtitle.isEmpty {
                    Text(subtitle)
                        .scaledFont(11)
                        .foregroundStyle(subtitleColor)
                        .lineLimit(1)
                }
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 12)
        .frame(height: 62)
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle()
        .contentShape(Rectangle())
    }
}
