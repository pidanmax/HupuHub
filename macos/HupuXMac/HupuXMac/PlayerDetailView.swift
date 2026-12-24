//
//  PlayerDetailView.swift
//  HupuXMac
//
//  球员详情（对应 iOS PlayerDetailView 核心部分）：
//  头部资料 + 数据 / 投篮（半场热图 + 分区列表）/ 生涯 / 比赛 / 动态 / 资料。
//  数据走 PlayerDetailService（自 iOS 版整份移植）。
//  未移植：单项排名/获奖名单/同属性/选秀/薪资榜弹窗、梗标签。
//

import Combine
import SwiftUI

struct PlayerRoute: Hashable, Identifiable {
    var id: String { league + "/" + playerId }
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
    @Published var loadingMoreNews = false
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
        guard newsPage > 0, !loadingMoreNews else { return }
        loadingMoreNews = true
        defer { loadingMoreNews = false }
        if let page = try? await PlayerDetailService.shared.fetchNews(
            playerId: route.playerId, page: newsPage) {
            news += page.items
            newsPage = page.nextPage
        }
    }
}

struct PlayerDetailView: View {
    @StateObject private var store: PlayerDetailStore
    var showsBackButton = true
    /// 弹窗呈现时传关闭回调，关闭钮并入本页顶栏，避免双层顶栏。
    var onClose: (() -> Void)?

    init(route: PlayerRoute, showsBackButton: Bool = true,
         onClose: (() -> Void)? = nil) {
        _store = StateObject(wrappedValue: PlayerDetailStore(route: route))
        self.showsBackButton = showsBackButton
        self.onClose = onClose
    }

    var body: some View {
        VStack(spacing: 0) {
        DetailTopBar(title: store.profile?.name ?? store.route.name,
                     showsBackButton: showsBackButton) {
            if let onClose {
                Button("关闭", action: onClose)
                    .keyboardShortcut(.cancelAction)
            }
        }
        Group {
            if store.loading && store.head == nil {
                LoadingErrorView()
            } else if let error = store.errorMessage, store.head == nil {
                LoadingErrorView(error: error) { Task { await store.loadHead() } }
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
        }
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

    private func legendDot(_ color: Color, _ label: String) -> some View {
        HStack(spacing: 4) {
            Circle().fill(color).frame(width: 9, height: 9)
            Text(label)
        }
    }

    @ViewBuilder
    private var shotTab: some View {
        if let hotMap = store.hotMap, !hotMap.zones.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                Text("\(hotMap.season) · \(PlayerNameFormat.stageLabel(hotMap.stage)) 投篮分布")
                    .scaledFont(13, weight: .semibold)
                PlayerHotMapCanvas(zones: hotMap.zones)
                    .frame(maxWidth: 560)
                HStack(spacing: 14) {
                    legendDot(Color(red: 1.0, green: 0.47, blue: 0.18), "高于平均")
                    legendDot(Color(red: 1.0, green: 0.84, blue: 0.0), "平均")
                    legendDot(Color(red: 0.27, green: 0.71, blue: 0.96), "低于平均")
                    Text("颜色越深命中率越高")
                        .foregroundStyle(.secondary)
                }
                .scaledFont(11)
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
                    LoadMoreSentinel(isLoading: store.loadingMoreNews) {
                        Task { await store.loadMoreNews() }
                    }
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

/// 官方 14 分区半场投篮热图（自 iOS 版移植，750×616 坐标系）
private struct PlayerHotMapCanvas: View {
    let zones: [PlayerHotMapZone]

    private func zone(at index: Int) -> PlayerHotMapZone? {
        zones.first(where: { $0.areaIndex == index }) ?? (zones.indices.contains(index) ? zones[index] : nil)
    }

    private func fillColor(for z: PlayerHotMapZone?) -> Color {
        guard let z else {
            return Color(red: 0.90, green: 0.91, blue: 0.92)
        }
        // 命中率越高颜色越深（0.45...1.0 不透明度）
        let pct = Double(z.fgp.replacingOccurrences(of: "%", with: "")) ?? 0
        let depth = 0.45 + min(55, max(0, pct)) / 55 * 0.55
        switch z.level {
        case 1:  // 高于平均：橙红
            return Color(red: 1.0, green: 0.47, blue: 0.18).opacity(depth)
        case 3:  // 低于平均：蓝
            return Color(red: 0.27, green: 0.71, blue: 0.96).opacity(depth)
        default: // 平均：黄
            return Color(red: 1.0, green: 0.84, blue: 0.0).opacity(depth)
        }
    }

    var body: some View {
        Canvas { ctx, size in
            let sx = size.width / 750.0
            let sy = size.height / 616.0
            func pt(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: x * sx, y: y * sy) }

            // 底层填充：14 个区域按虎扑官方路径顺序绘制（后画外圈覆盖或按官方叠层顺序）
            // 9 / 10 / 11 / 12 / 13 外线三分 5 区
            let p9 = Path { p in
                p.move(to: pt(0, 0)); p.addLine(to: pt(65, 0)); p.addLine(to: pt(65, 113)); p.addLine(to: pt(0, 113)); p.closeSubpath()
            }
            let p10 = Path { p in
                p.move(to: pt(210, 616)); p.addLine(to: pt(0, 616)); p.addLine(to: pt(0, 113)); p.addLine(to: pt(65, 113))
                p.addQuadCurve(to: pt(275, 400), control: pt(80, 320))
                p.closeSubpath()
            }
            let p11 = Path { p in
                p.move(to: pt(474, 400)); p.addLine(to: pt(540, 616)); p.addLine(to: pt(210, 616)); p.addLine(to: pt(275, 400))
                p.addQuadCurve(to: pt(475, 400), control: pt(375, 430))
                p.closeSubpath()
            }
            let p12 = Path { p in
                p.move(to: pt(750, 113)); p.addLine(to: pt(750, 616)); p.addLine(to: pt(540, 616)); p.addLine(to: pt(474, 400))
                p.addQuadCurve(to: pt(685, 113), control: pt(665, 325))
                p.closeSubpath()
            }
            let p13 = Path { p in
                p.move(to: pt(750, 0)); p.addLine(to: pt(750, 113)); p.addLine(to: pt(685, 113)); p.addLine(to: pt(685, 0)); p.closeSubpath()
            }

            // 4 / 5 / 6 / 7 / 8 中距离 5 区
            let p4 = Path { p in
                p.move(to: pt(690, 0))
                p.addQuadCurve(to: pt(650, 251), control: pt(697, 200))
                p.addLine(to: pt(575, 208))
                p.addQuadCurve(to: pt(594, 0), control: pt(630, 110))
                p.closeSubpath()
            }
            let p5 = Path { p in
                p.move(to: pt(645, 250))
                p.addQuadCurve(to: pt(490, 400), control: pt(660, 290))
                p.addLine(to: pt(465, 300))
                p.addQuadCurve(to: pt(575, 205), control: pt(540, 265))
                p.closeSubpath()
            }
            let p6 = Path { p in
                p.move(to: pt(500, 390))
                p.addQuadCurve(to: pt(245, 390), control: pt(360, 430))
                p.addLine(to: pt(285, 300))
                p.addQuadCurve(to: pt(460, 300), control: pt(375, 335))
                p.closeSubpath()
            }
            let p7 = Path { p in
                p.move(to: pt(250, 390))
                p.addQuadCurve(to: pt(100, 255), control: pt(160, 360))
                p.addLine(to: pt(175, 205))
                p.addQuadCurve(to: pt(285, 300), control: pt(215, 272))
                p.closeSubpath()
            }
            let p8 = Path { p in
                p.move(to: pt(100, 255))
                p.addQuadCurve(to: pt(65, 0), control: pt(50, 145))
                p.addLine(to: pt(155, 0))
                p.addQuadCurve(to: pt(175, 205), control: pt(120, 110))
                p.closeSubpath()
            }

            // 1 / 2 / 3 近框三区
            let p1 = Path { p in
                p.move(to: pt(265, 295))
                p.addQuadCurve(to: pt(155, 0), control: pt(90, 175))
                p.addLine(to: pt(276, 0))
                p.addQuadCurve(to: pt(315, 195), control: pt(203, 117))
                p.closeSubpath()
            }
            let p2 = Path { p in
                p.move(to: pt(485, 295))
                p.addQuadCurve(to: pt(264, 295), control: pt(377, 340))
                p.addLine(to: pt(315, 195))
                p.addQuadCurve(to: pt(435, 195), control: pt(367, 220))
                p.closeSubpath()
            }
            let p3 = Path { p in
                p.move(to: pt(594, 0))
                p.addQuadCurve(to: pt(485, 295), control: pt(660, 180))
                p.addLine(to: pt(435, 195))
                p.addQuadCurve(to: pt(472, 0), control: pt(545, 115))
                p.closeSubpath()
            }

            // 0 合理冲撞区 / 篮下圆弧
            let p0 = Path(ellipseIn: CGRect(x: (375 - 129) * sx, y: (80 - 129) * sy, width: 258 * sx, height: 258 * sy))

            let orderedPaths: [(Int, Path)] = [
                (9, p9), (10, p10), (11, p11), (12, p12), (13, p13),
                (4, p4), (5, p5), (6, p6), (7, p7), (8, p8),
                (1, p1), (2, p2), (3, p3), (0, p0)
            ]

            for (idx, path) in orderedPaths {
                ctx.fill(path, with: .color(fillColor(for: zone(at: idx))))
                ctx.stroke(path, with: .color(.white.opacity(0.92)), lineWidth: 1.5)
            }

            // 叠加标准篮球场白线（三秒区、罚球圈、篮板与篮筐）
            let lineColor = Color.white.opacity(0.88)
            let paintRect = CGRect(x: 255 * sx, y: 0, width: 240 * sx, height: 285 * sy)
            ctx.stroke(Path(paintRect), with: .color(lineColor), lineWidth: 1.6)

            let ftCircle = Path(ellipseIn: CGRect(x: (375 - 90) * sx, y: (285 - 90) * sy, width: 180 * sx, height: 180 * sy))
            ctx.stroke(ftCircle, with: .color(lineColor.opacity(0.75)), lineWidth: 1.4)

            // 篮板 + 篮筐
            var backboard = Path()
            backboard.move(to: pt(330, 52))
            backboard.addLine(to: pt(420, 52))
            ctx.stroke(backboard, with: .color(.white), lineWidth: 2.2)

            let rim = Path(ellipseIn: CGRect(x: (375 - 14) * sx, y: (70 - 14) * sy, width: 28 * sx, height: 28 * sy))
            ctx.stroke(rim, with: .color(.white), lineWidth: 2.0)

            // 14 个区域文字标注（命中率 + 命中/出手），按官方坐标校准
            let labelSpecs: [(Int, CGFloat, CGFloat, CGFloat)] = [
                (0,  375, 152, 11.5),
                (1,  204,  92, 11.0),
                (2,  375, 248, 11.0),
                (3,  548,  92, 11.0),
                (4,  646,  92, 10.5),
                (5,  556, 296, 11.0),
                (6,  375, 352, 11.0),
                (7,  196, 296, 11.0),
                (8,  104,  92, 10.5),
                (9,   33,  56,  8.5),
                (10, 128, 495, 11.5),
                (11, 375, 550, 11.5),
                (12, 624, 495, 11.5),
                (13, 717,  56,  8.5)
            ]

            let ink = Color(red: 0.10, green: 0.11, blue: 0.14)
            for (idx, lx, ly, fontSize) in labelSpecs {
                guard let z = zone(at: idx) else { continue }
                let scale = max(0.78, min(1.12, size.width / 345.0))
                let pctText = Text(z.fgp)
                    .font(.system(size: fontSize * scale, weight: .bold).monospacedDigit())
                    .foregroundStyle(ink)
                let cntText = Text("\(z.fgm)/\(z.fgs)")
                    .font(.system(size: (fontSize - 1.5) * scale, weight: .medium).monospacedDigit())
                    .foregroundStyle(ink.opacity(0.82))
                ctx.draw(pctText, at: CGPoint(x: lx * sx, y: (ly - 9) * sy), anchor: .center)
                ctx.draw(cntText, at: CGPoint(x: lx * sx, y: (ly + 14) * sy), anchor: .center)
            }
        }
        .aspectRatio(750.0 / 616.0, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(Color.secondary.opacity(0.25), lineWidth: 1)
        )
    }
}
