//
//  PlayerDetailView.swift
//  HupuXMac
//
//  球员详情（对应 iOS PlayerDetailView 核心部分）：
//  头部资料 + 数据 / 投篮（分区列表）/ 生涯 / 比赛 / 动态 / 资料。
//  数据走 PlayerDetailService（自 iOS 版整份移植）。
//  未移植：投篮热图球场图、单项排名/获奖名单/同属性/选秀/薪资榜弹窗、梗标签。
//

import Combine
import SwiftUI

struct PlayerRoute: Hashable {
    let playerId: String
    let name: String
    let league: String
    let teamName: String

    init(playerId: String, name: String, league: String = "NBA",
         teamName: String = "") {
        self.playerId = playerId
        self.name = name
        self.league = league.isEmpty ? "NBA" : league.uppercased()
        self.teamName = teamName
    }
}

@MainActor
final class PlayerDetailStore: ObservableObject {
    enum Tab: String, CaseIterable, Identifiable {
        case data = "数据"
        case shot = "投篮"
        case career = "生涯"
        case games = "比赛"
        case news = "动态"
        case info = "资料"
        var id: String { rawValue }
    }

    let route: PlayerRoute
    @Published var tab: Tab = .data
    @Published var head: PlayerHeadBundle?
    @Published var loading = true
    @Published var errorMessage: String?

    @Published var seasonStats: PlayerSeasonStatsBundle?
    @Published var dataStage = "REGULAR"
    @Published var hotMap: PlayerShootHotMapBundle?
    @Published var allSeasons: PlayerAllSeasonBundle?
    @Published var careerStats: PlayerCareerStatsBundle?
    @Published var awards: [PlayerAwardItem] = []
    @Published var gameLog: PlayerGameLogBundle?
    @Published var news: [PlayerNewsItem] = []
    @Published var newsPage = 1
    @Published var injuries: [PlayerInjuryItem] = []
    @Published var tabLoading = false

    private var loadedTabs: Set<Tab> = []

    init(route: PlayerRoute) { self.route = route }

    var profile: PlayerProfileData? { head?.player }

    func loadHead() async {
        guard head == nil else { return }
        loading = true
        defer { loading = false }
        do {
            head = try await PlayerDetailService.shared.fetchHead(
                playerId: route.playerId, league: route.league)
            await loadTab(.data)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    func loadTab(_ tab: Tab) async {
        guard !loadedTabs.contains(tab) else { return }
        loadedTabs.insert(tab)
        tabLoading = true
        defer { tabLoading = false }
        let service = PlayerDetailService.shared
        switch tab {
        case .data:
            seasonStats = try? await service.fetchSeasonStats(
                playerId: route.playerId, league: route.league)
            if let anchor = seasonStats?.anchorStage, !anchor.isEmpty {
                dataStage = anchor
            }
        case .shot:
            hotMap = try? await service.fetchShootHotMap(
                playerId: route.playerId, league: route.league,
                season: nil, stage: nil)
        case .career:
            allSeasons = try? await service.fetchAllSeasonStats(
                playerId: route.playerId, league: route.league)
            careerStats = try? await service.fetchCareerStats(
                playerId: route.playerId, league: route.league)
            awards = await service.fetchAwards(
                playerId: route.playerId, league: route.league)
        case .games:
            gameLog = try? await service.fetchGameLog(
                playerId: route.playerId, league: route.league)
        case .news:
            if let page = try? await service.fetchNews(
                playerId: route.playerId, page: 1) {
                news = page.items
                newsPage = page.nextPage
            }
        case .info:
            injuries = await service.fetchInjuries(
                playerId: route.playerId, league: route.league)
        }
    }

    func loadMoreNews() async {
        guard newsPage > 0 else { return }
        if let page = try? await PlayerDetailService.shared.fetchNews(
            playerId: route.playerId, page: newsPage) {
            news += page.items
            newsPage = page.nextPage
        }
    }
}

struct PlayerDetailView: View {
    @StateObject private var store: PlayerDetailStore

    init(route: PlayerRoute) {
        _store = StateObject(wrappedValue: PlayerDetailStore(route: route))
    }

    var body: some View {
        Group {
            if store.loading && store.head == nil {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if let error = store.errorMessage, store.head == nil {
                VStack(spacing: 12) {
                    Text(error).foregroundStyle(.secondary)
                    Button("重试") { Task { await store.loadHead() } }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ScrollView {
                    VStack(alignment: .leading, spacing: 20) {
                        if let profile = store.profile {
                            header(profile)
                        }
                        Picker("", selection: $store.tab) {
                            ForEach(PlayerDetailStore.Tab.allCases) { tab in
                                Text(tab.rawValue).tag(tab)
                            }
                        }
                        .pickerStyle(.segmented)
                        .labelsHidden()
                        .frame(maxWidth: 560)

                        if store.tabLoading {
                            ProgressView().frame(maxWidth: .infinity)
                        }
                        tabContent
                    }
                    .padding(20)
                    .frame(maxWidth: 920, alignment: .leading)
                    .frame(maxWidth: .infinity)
                }
            }
        }
        .navigationTitle(store.profile?.name ?? store.route.name)
        .task { await store.loadHead() }
        .onChange(of: store.tab) { _, tab in
            Task { await store.loadTab(tab) }
        }
    }

    // MARK: 头部

    private func header(_ profile: PlayerProfileData) -> some View {
        HStack(alignment: .top, spacing: 18) {
            AsyncImage(url: URL(string: profile.displayAvatar)) { phase in
                if let image = phase.image {
                    image.resizable().scaledToFill()
                } else {
                    Color.secondary.opacity(0.12)
                }
            }
            .frame(width: 104, height: 128)
            .clipShape(RoundedRectangle(cornerRadius: 10))

            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 10) {
                    Text(profile.name).scaledFont(22, weight: .bold)
                    if !profile.number.isEmpty {
                        Text("#\(profile.number)")
                            .scaledFont(15, weight: .semibold)
                            .foregroundStyle(Color.red)
                    }
                }
                if !profile.engName.isEmpty {
                    Text(profile.engName).foregroundStyle(.secondary)
                }
                HStack(spacing: 14) {
                    if !profile.teamName.isEmpty { Text(profile.teamName) }
                    if !profile.position.isEmpty { Text(profile.position) }
                    if !profile.age.isEmpty { Text("\(profile.age)岁") }
                }
                .scaledFont(12)
                HStack(spacing: 14) {
                    if !profile.formattedHeight.isEmpty {
                        Text("身高 \(profile.formattedHeight)")
                    }
                    if !profile.formattedWeight.isEmpty {
                        Text("体重 \(profile.formattedWeight)")
                    }
                    if !profile.formattedWingspan.isEmpty {
                        Text("臂展 \(profile.formattedWingspan)")
                    }
                    if !profile.formattedSalary.isEmpty {
                        Text("年薪 \(profile.formattedSalary)")
                    }
                }
                .scaledFont(12)
                .foregroundStyle(.secondary)
                if let head = store.head, !head.tagName.isEmpty {
                    Text("\(head.tagName) · \(head.tagThreadCount) 帖")
                        .scaledFont(11)
                        .padding(.horizontal, 8).padding(.vertical, 3)
                        .background(Color.secondary.opacity(0.1), in: Capsule())
                }
            }
            Spacer()
        }
    }

    // MARK: Tabs

    @ViewBuilder
    private var tabContent: some View {
        switch store.tab {
        case .data: dataTab
        case .shot: shotTab
        case .career: careerTab
        case .games: gamesTab
        case .news: newsTab
        case .info: infoTab
        }
    }

    @ViewBuilder
    private var dataTab: some View {
        if let stats = store.seasonStats {
            VStack(alignment: .leading, spacing: 18) {
                HStack(spacing: 12) {
                    Text("\(stats.season) 赛季").scaledFont(13, weight: .semibold)
                    if stats.availableStages.count > 1 {
                        Picker("", selection: $store.dataStage) {
                            ForEach(stats.availableStages, id: \.self) { stage in
                                Text(PlayerNameFormat.stageLabel(stage)).tag(stage)
                            }
                        }
                        .pickerStyle(.segmented)
                        .labelsHidden()
                        .frame(width: 320)
                    }
                }
                ForEach(stats.dimensions) { dimension in
                    if let metrics = dimension.stageMetrics[store.dataStage],
                       !metrics.isEmpty {
                        VStack(alignment: .leading, spacing: 10) {
                            Text(dimension.cnName).scaledFont(13, weight: .semibold)
                            LazyVGrid(
                                columns: [GridItem(.adaptive(minimum: 120),
                                                   spacing: 12)],
                                alignment: .leading, spacing: 12) {
                                ForEach(metrics) { metric in
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(metric.cnName)
                                            .scaledFont(11)
                                            .foregroundStyle(.secondary)
                                        HStack(alignment: .firstTextBaseline,
                                               spacing: 6) {
                                            Text(metric.quota)
                                                .scaledFont(15, weight: .bold, monospacedDigit: true)
                                            if let rank = metric.rank {
                                                Text("联盟第\(rank)")
                                                    .scaledFont(10)
                                                    .foregroundStyle(Color.red)
                                            }
                                        }
                                    }
                                    .padding(10)
                                    .frame(maxWidth: .infinity,
                                           alignment: .leading)
                                    .background(Color.secondary.opacity(0.06),
                                                in: RoundedRectangle(
                                                    cornerRadius: 8))
                                }
                            }
                        }
                    }
                }
            }
        } else if !store.tabLoading {
            Text("暂无赛季数据").foregroundStyle(.secondary)
        }
    }

    @ViewBuilder
    private var shotTab: some View {
        if let hotMap = store.hotMap, !hotMap.zones.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                Text("\(hotMap.season) · \(PlayerNameFormat.stageLabel(hotMap.stage)) 投篮分布")
                    .scaledFont(13, weight: .semibold)
                Grid(alignment: .leading, horizontalSpacing: 20, verticalSpacing: 6) {
                    GridRow {
                        Text("区域").frame(width: 80, alignment: .leading)
                        Text("命中/出手")
                        Text("命中率")
                        Text("水平")
                    }
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
                    ForEach(hotMap.zones) { zone in
                        GridRow {
                            Text("区域 \(zone.areaIndex + 1)")
                                .frame(width: 80, alignment: .leading)
                            Text("\(zone.fgm)/\(zone.fgs)")
                            Text(zone.fgp)
                            Text(zone.level == 1 ? "高于平均"
                                 : zone.level == 3 ? "低于平均" : "平均")
                                .foregroundStyle(zone.level == 1 ? Color.orange
                                                 : zone.level == 3
                                                 ? Color.blue : Color.secondary)
                        }
                        .scaledFont(12, monospacedDigit: true)
                    }
                }
                if !hotMap.lastUpdate.isEmpty {
                    Text("更新于 \(hotMap.lastUpdate)")
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                }
            }
        } else if !store.tabLoading {
            Text("暂无投篮数据").foregroundStyle(.secondary)
        }
    }

    @ViewBuilder
    private var careerTab: some View {
        VStack(alignment: .leading, spacing: 20) {
            if !store.awards.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    Text("荣誉").scaledFont(13, weight: .semibold)
                    ForEach(store.awards) { award in
                        HStack(spacing: 10) {
                            Text(award.awardName).scaledFont(13, weight: .medium)
                            if award.awardCount > 1 {
                                Text("×\(award.awardCount)")
                                    .foregroundStyle(Color.red)
                            }
                            Text(award.seasons.joined(separator: "、"))
                                .scaledFont(12)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    }
                }
            }
            if let career = store.careerStats {
                ForEach(career.dimensions) { dimension in
                    if let metrics = dimension.stageMetrics[career.anchorStage],
                       !metrics.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("生涯 · \(dimension.cnName)").scaledFont(13, weight: .semibold)
                            LazyVGrid(
                                columns: [GridItem(.adaptive(minimum: 120),
                                                   spacing: 12)],
                                alignment: .leading, spacing: 12) {
                                ForEach(metrics) { metric in
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(metric.cnName)
                                            .scaledFont(11)
                                            .foregroundStyle(.secondary)
                                        Text(metric.quota)
                                            .scaledFont(15, weight: .bold, monospacedDigit: true)
                                    }
                                    .padding(10)
                                    .frame(maxWidth: .infinity,
                                           alignment: .leading)
                                    .background(Color.secondary.opacity(0.06),
                                                in: RoundedRectangle(
                                                    cornerRadius: 8))
                                }
                            }
                        }
                    }
                }
            }
            if let all = store.allSeasons {
                ForEach(all.orderedStages, id: \.self) { stage in
                    if let table = all.stages[stage]?["AVG"] {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("历年赛季 · \(PlayerNameFormat.stageLabel(stage))（场均）")
                                .scaledFont(13, weight: .semibold)
                            statsTable(table)
                        }
                    }
                }
            }
            if store.awards.isEmpty && store.careerStats == nil
                && store.allSeasons == nil && !store.tabLoading {
                Text("暂无生涯数据").foregroundStyle(.secondary)
            }
        }
    }

    @ViewBuilder
    private var gamesTab: some View {
        if let log = store.gameLog {
            VStack(alignment: .leading, spacing: 16) {
                Text("\(log.season) 赛季逐场").scaledFont(13, weight: .semibold)
                ForEach(log.orderedStages, id: \.self) { stage in
                    if let table = log.tablesByStage[stage] {
                        VStack(alignment: .leading, spacing: 8) {
                            Text(PlayerNameFormat.stageLabel(stage))
                                .scaledFont(12, weight: .semibold)
                            statsTable(table)
                        }
                    }
                }
            }
        } else if !store.tabLoading {
            Text("暂无比赛记录").foregroundStyle(.secondary)
        }
    }

    private func statsTable(_ table: PlayerStatsTable) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            Grid(alignment: .leading, horizontalSpacing: 16, verticalSpacing: 5) {
                GridRow {
                    ForEach(Array(table.headers.enumerated()),
                            id: \.offset) { _, header in
                        Text(header)
                            .scaledFont(11)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                ForEach(Array(table.rows.enumerated()),
                        id: \.offset) { _, row in
                    GridRow {
                        ForEach(Array(row.enumerated()),
                                id: \.offset) { _, cell in
                            Text(cell)
                                .scaledFont(12, monospacedDigit: true)
                                .lineLimit(1)
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var newsTab: some View {
        if store.news.isEmpty {
            if !store.tabLoading {
                Text("暂无动态").foregroundStyle(.secondary)
            }
        } else {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(store.news) { item in
                    HStack(spacing: 12) {
                        if !item.img.isEmpty {
                            AsyncImage(url: URL(string: item.img)) { phase in
                                if let image = phase.image {
                                    image.resizable().scaledToFill()
                                } else {
                                    Color.secondary.opacity(0.12)
                                }
                            }
                            .frame(width: 88, height: 60)
                            .clipShape(RoundedRectangle(cornerRadius: 6))
                        }
                        VStack(alignment: .leading, spacing: 4) {
                            Text(item.title).lineLimit(2)
                            HStack(spacing: 10) {
                                if !item.publishTime.isEmpty {
                                    Text(item.publishTime)
                                }
                                Text("回复 \(item.replies)")
                                if item.lights > 0 { Text("亮了 \(item.lights)") }
                            }
                            .scaledFont(11)
                            .foregroundStyle(.secondary)
                        }
                        Spacer()
                    }
                    .padding(.vertical, 8)
                    Divider()
                }
                if store.newsPage > 0 {
                    Button("加载更多") {
                        Task { await store.loadMoreNews() }
                    }
                    .padding(.top, 10)
                }
            }
        }
    }

    @ViewBuilder
    private var infoTab: some View {
        VStack(alignment: .leading, spacing: 20) {
            if let profile = store.profile {
                VStack(alignment: .leading, spacing: 8) {
                    Text("个人资料").scaledFont(13, weight: .semibold)
                    infoRow("出生日期", profile.birthDate)
                    infoRow("国籍/地区", profile.country)
                    infoRow("籍贯", profile.nativePlace)
                    infoRow("大学", profile.collegeSchool)
                    infoRow("高中", profile.highSchool)
                    infoRow("选秀", profile.draftDisplayText)
                    infoRow("身高", profile.formattedHeight)
                    infoRow("体重", profile.formattedWeight)
                    infoRow("臂展", profile.formattedWingspan)
                    infoRow("站立摸高", profile.formattedStandingReach)
                    infoRow("年薪", profile.formattedSalary)
                    ForEach(profile.contractLines, id: \.self) { line in
                        infoRow("合同", line)
                    }
                    if !profile.bioInfo.isEmpty {
                        Text(profile.bioInfo)
                            .scaledFont(12)
                            .foregroundStyle(.secondary)
                            .textSelection(.enabled)
                            .padding(.top, 6)
                    }
                }
                if !profile.teamInfoList.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("效力球队").scaledFont(13, weight: .semibold)
                        ForEach(profile.teamInfoList) { history in
                            HStack(spacing: 10) {
                                Text(history.teamFullName.isEmpty
                                     ? history.teamName : history.teamFullName)
                                Text(history.leagueType)
                                    .foregroundStyle(.secondary)
                            }
                            .scaledFont(12)
                        }
                    }
                }
            }
            if !store.injuries.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    Text("伤病记录").scaledFont(13, weight: .semibold)
                    ForEach(store.injuries) { injury in
                        HStack(alignment: .top, spacing: 12) {
                            Text(injury.date)
                                .scaledFont(12, monospacedDigit: true)
                                .frame(width: 100, alignment: .leading)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(injury.detail).scaledFont(12)
                                if !injury.status.isEmpty {
                                    Text(injury.status)
                                        .scaledFont(11)
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func infoRow(_ label: String, _ value: String) -> some View {
        if !value.isEmpty {
            HStack(alignment: .top, spacing: 12) {
                Text(label)
                    .foregroundStyle(.secondary)
                    .frame(width: 80, alignment: .leading)
                Text(value).textSelection(.enabled)
            }
            .scaledFont(12)
        }
    }
}
