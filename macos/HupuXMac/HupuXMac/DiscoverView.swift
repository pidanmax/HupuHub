//
//  DiscoverView.swift
//  HupuXMac
//
//  发现：全部专区分类网格（对应 iOS ZoneListView），可按分类筛选、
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
    @Published var loading = false
    @Published var errorMessage: String?

    func load() async {
        guard categories.isEmpty, !loading else { return }
        loading = true
        errorMessage = nil
        defer { loading = false }
        do {
            categories = try await Deps.shared.zoneRepository.getZoneList()
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

struct DiscoverView: View {
    @StateObject private var store = DiscoverStore()
    @State private var selectedCategoryId: Int32? = nil
    @State private var query = ""

    private var visibleCategories: [ZoneCategory] {
        store.categories.filter { category in
            (selectedCategoryId == nil || category.categoryId == selectedCategoryId)
                && (query.isEmpty
                    || category.zones.contains { $0.topicName.contains(query) })
        }
    }

    var body: some View {
        NavigationStack {
            Group {
                if store.loading && store.categories.isEmpty {
                    ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if let error = store.errorMessage, store.categories.isEmpty {
                    VStack(spacing: 12) {
                        Text(error).foregroundStyle(.secondary)
                        Button("重试") { Task { await store.load() } }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 24) {
                            ForEach(visibleCategories, id: \.categoryId) { category in
                                categorySection(category)
                            }
                        }
                        .padding(20)
                    }
                }
            }
            .navigationTitle("发现专区")
            .searchable(text: $query, prompt: "搜索专区")
            .toolbar {
                ToolbarItem {
                    NavigationLink {
                        LeagueStandingsView()
                    } label: {
                        Label("联赛榜单", systemImage: "list.number")
                    }
                    .help("积分榜 / 战绩榜 / 球员榜")
                }
                ToolbarItem {
                    Picker("分类", selection: $selectedCategoryId) {
                        Text("全部").tag(Int32?.none)
                        ForEach(store.categories, id: \.categoryId) { category in
                            Text(category.name).tag(Int32?.some(category.categoryId))
                        }
                    }
                    .pickerStyle(.menu)
                }
            }
            .navigationDestination(for: ZoneRoute.self) { route in
                ZoneDetailView(route: route)
            }
            .navigationDestination(for: String.self) { tid in
                PostDetailView(tid: tid)
            }
        }
        .task { await store.load() }
    }

    private func categorySection(_ category: ZoneCategory) -> some View {
        let zones = query.isEmpty
            ? category.zones
            : category.zones.filter { $0.topicName.contains(query) }
        return VStack(alignment: .leading, spacing: 12) {
            Text(category.name)
                .scaledFont(13, weight: .semibold)
            // 单列布局（不做双列/多列网格）
            LazyVStack(alignment: .leading, spacing: 8) {
                ForEach(zones, id: \.topicId) { zone in
                    NavigationLink { ZoneDetailView(route: ZoneRoute(
                        topicId: zone.topicId,
                        name: zone.topicName,
                        logo: zone.topicLogo
                    )) } label: {
                        ZoneCardView(zone: zone)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}

private struct ZoneCardView: View {
    let zone: Zone

    var body: some View {
        HStack(spacing: 10) {
            AsyncImage(url: URL(string: zone.topicLogo)) { phase in
                if let image = phase.image {
                    image.resizable().scaledToFill()
                } else {
                    Color.secondary.opacity(0.15)
                }
            }
            .frame(width: 40, height: 40)
            .clipShape(RoundedRectangle(cornerRadius: 8))

            VStack(alignment: .leading, spacing: 2) {
                Text(zone.topicName)
                    .scaledFont(13, weight: .medium)
                    .lineLimit(1)
                if !zone.count.isEmpty {
                    Text(zone.count)
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
            Spacer(minLength: 0)
            Image(systemName: "chevron.right")
                .scaledFont(11, weight: .semibold)
                .foregroundStyle(.tertiary)
        }
        .padding(12)
        .cardStyle()
        .contentShape(Rectangle())
    }
}
