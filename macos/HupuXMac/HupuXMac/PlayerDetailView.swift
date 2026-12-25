//
//  PlayerDetailView.swift
//  HupuXMac
//
//  球员详情（官方 App 标准，NBA / CBA 等有球员数据的联赛通用）：
//  头部资料 + 数据 / 投篮（半场热图 + 分区列表）/ 生涯 / 比赛 / 动态 / 资料。
//  赛季可切换历史赛季（数据/投篮/逐场随赛季刷新）；逐场比赛行可点击
//  进比赛详情；生涯历年行可点击切到该赛季数据。
//  数据走 PlayerDetailService（自 iOS 版整份移植）。
//

import Combine
import Shared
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

/// 逐场行解析出的比赛路由（MatchItem 本身不是 Identifiable）。
struct PlayerMatchRoute: Identifiable, Hashable {
    let match: MatchItem
    var id: String { match.matchId }
    static func == (lhs: PlayerMatchRoute, rhs: PlayerMatchRoute) -> Bool {
        lhs.id == rhs.id
    }
    func hash(into hasher: inout Hasher) { hasher.combine(id) }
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

    /// 联赛与可选赛季（player/leagueSeason）；selectedSeason 为空表示当前赛季。
    @Published var leagueSeasons: [PlayerLeagueSeasons] = []
    @Published var selectedSeason = ""
    @Published var seasonSwitching = false
    @Published var seasonError: String?

    @Published var seasonStats: PlayerSeasonStatsBundle?
    @Published var dataStage = "REGULAR"
    @Published var hotMap: PlayerShootHotMapBundle?
    @Published var shotStage = ""
    @Published var allSeasons: PlayerAllSeasonBundle?
    @Published var careerStats: PlayerCareerStatsBundle?
    @Published var awards: [PlayerAwardItem] = []
    @Published var gameLog: PlayerGameLogBundle?
    @Published var gamesStage = "REGULAR"
    @Published var news: [PlayerNewsItem] = []
    @Published var newsPage = 1
    @Published var loadingMoreNews = false
    @Published var injuries: [PlayerInjuryItem] = []
    @Published var tabLoading = false

    private var loadedTabs: Set<Tab> = []

    init(route: PlayerRoute) { self.route = route }

    var profile: PlayerProfileData? { head?.player }

    /// 当前联赛的可选赛季（新→旧）。接口可能同时返回多个联赛（如 CBA 球员
    /// 带 NBA 历史），只取与本页联赛一致的那组；没有则退回第一组。
    var availableSeasons: [String] {
        if let found = leagueSeasons.first(where: {
            $0.league.uppercased() == route.league
        }), !found.seasons.isEmpty {
            return found.seasons
        }
        return leagueSeasons.first?.seasons ?? []
    }

    var displaySeason: String {
        if !selectedSeason.isEmpty { return selectedSeason }
        return seasonStats?.season ?? gameLog?.season
            ?? hotMap?.season ?? availableSeasons.first ?? ""
    }

    private var seasonParam: String? {
        selectedSeason.isEmpty ? nil : selectedSeason
    }

    func loadHead() async {
        guard head == nil else { return }
        loading = true
        defer { loading = false }
        do {
            head = try await PlayerDetailService.shared.fetchHead(
                playerId: route.playerId, league: route.league)
            leagueSeasons = await PlayerDetailService.shared
                .fetchLeagueSeasons(playerId: route.playerId,
                                    league: route.league)
            if selectedSeason.isEmpty {
                selectedSeason = availableSeasons.first ?? ""
            }
            await loadTab(.data)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    /// 切换赛季：数据 / 投篮 / 逐场三处随赛季刷新（接口均支持 season 参数，
    /// NBA/CBA 实测有效）；生涯/动态/资料与赛季无关，不重拉。
    func selectSeason(_ season: String) {
        guard season != selectedSeason, !seasonSwitching else { return }
        selectedSeason = season
        Task { await reloadSeasonTabs() }
    }

    func retrySeason() {
        guard !seasonSwitching else { return }
        Task { await reloadSeasonTabs() }
    }

    private func reloadSeasonTabs() async {
        seasonSwitching = true
        seasonError = nil
        defer { seasonSwitching = false }
        let service = PlayerDetailService.shared
        let stats = try? await service.fetchSeasonStats(
            playerId: route.playerId, league: route.league,
            season: seasonParam)
        let map = try? await service.fetchShootHotMap(
            playerId: route.playerId, league: route.league,
            season: seasonParam, stage: nil)
        let log = try? await service.fetchGameLog(
            playerId: route.playerId, league: route.league,
            season: seasonParam)
        if stats == nil && map == nil && log == nil {
            seasonError = "该赛季数据加载失败，请重试"
            return
        }
        seasonStats = stats
        hotMap = map
        gameLog = log
        loadedTabs.formUnion([.data, .shot, .games])
        if let stats, !stats.availableStages.contains(dataStage) {
            dataStage = stats.anchorStage
        }
        if let map { shotStage = map.stage }
        if let log, !log.orderedStages.contains(gamesStage) {
            gamesStage = log.anchorStage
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
                playerId: route.playerId, league: route.league,
                season: seasonParam)
            if let anchor = seasonStats?.anchorStage, !anchor.isEmpty {
                dataStage = anchor
            }
        case .shot:
            hotMap = try? await service.fetchShootHotMap(
                playerId: route.playerId, league: route.league,
                season: seasonParam, stage: nil)
            if let stage = hotMap?.stage { shotStage = stage }
        case .career:
            allSeasons = try? await service.fetchAllSeasonStats(
                playerId: route.playerId, league: route.league)
            careerStats = try? await service.fetchCareerStats(
                playerId: route.playerId, league: route.league)
            awards = await service.fetchAwards(
                playerId: route.playerId, league: route.league)
        case .games:
            gameLog = try? await service.fetchGameLog(
                playerId: route.playerId, league: route.league,
                season: seasonParam)
            if let anchor = gameLog?.anchorStage { gamesStage = anchor }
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

    func loadShotStage(_ stage: String) async {
        shotStage = stage
        tabLoading = true
        defer { tabLoading = false }
        if let map = try? await PlayerDetailService.shared.fetchShootHotMap(
            playerId: route.playerId, league: route.league,
            season: seasonParam, stage: stage) {
            hotMap = map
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

    // MARK: 逐场行 → 比赛详情解析
    //
    // 逐场接口（playerAllMatchStats）只给日期/球队/对手，不带 matchId。
    // 解析顺序：① 联赛赛程（match-api，覆盖近两周，含评分节点）按
    // 日期±1 天 + 双方队名匹配；② 球队页全赛季赛程（m.hupu.com team
    // entry，覆盖本赛季+上赛季）同法匹配。更早赛季接口无 matchId 来源，
    // 解析不到时由界面提示，不假装能进。

    func resolveMatch(date: String, team: String,
                      opponent: String) async -> MatchItem? {
        let dates = Self.dateVariants(date)
        guard !dates.isEmpty, !team.isEmpty, !opponent.isEmpty else {
            return nil
        }
        if let tag = Self.matchTag(forLeague: route.league),
           let schedule = try? await Deps.shared.matchScraper
               .fetchSchedule(tag: tag) {
            for day in schedule.days where dates.contains(day.date) {
                for match in day.matches
                where Self.namesMatch(match.sides.map(\.name),
                                      team: team, opponent: opponent) {
                    return match
                }
            }
        }
        if let teamId = profile?.teamId, !teamId.isEmpty,
           let entry = await TeamZoneService.shared.fetchEntry(
               league: route.league.lowercased(), teamId: teamId) {
            for match in entry.matches
            where dates.contains(String(match.matchTime.prefix(10)))
                && Self.namesMatch([match.homeTeamName, match.awayTeamName],
                                   team: team, opponent: opponent) {
                return match.toMatchItem()
            }
        }
        return nil
    }

    private static func matchTag(forLeague league: String) -> MatchTag? {
        switch league.uppercased() {
        case "NBA": return .nba
        case "CBA": return .cba
        case "WNBA": return .wnba
        case "CUBA", "CUBAL": return .cuba
        default: return nil
        }
    }

    private static func namesMatch(_ names: [String], team: String,
                                   opponent: String) -> Bool {
        func hit(_ a: String, _ b: String) -> Bool {
            !a.isEmpty && !b.isEmpty && (a == b || a.contains(b) || b.contains(a))
        }
        guard names.count >= 2 else { return false }
        return (hit(names[0], team) && hit(names[1], opponent))
            || (hit(names[0], opponent) && hit(names[1], team))
    }

    /// 日期本身及前后一天（时区差导致逐场日期与赛程日期差一天）。
    private static func dateVariants(_ date: String) -> [String] {
        let fmt = DateFormatter()
        fmt.dateFormat = "yyyy-MM-dd"
        fmt.timeZone = TimeZone(identifier: "Asia/Shanghai")
        guard let base = fmt.date(from: date) else { return [] }
        return [-86400.0, 0, 86400.0].map {
            fmt.string(from: base.addingTimeInterval($0))
        }
    }
}

struct PlayerDetailView: View {
    @StateObject private var store: PlayerDetailStore
    var showsBackButton = true
    /// 弹窗呈现时传关闭回调，关闭钮并入本页顶栏，避免双层顶栏。
    var onClose: (() -> Void)?

    @State private var matchRoute: PlayerMatchRoute?
    @State private var resolvingKey: String?
    @State private var resolveError: String?
    @State private var hoveredRow: String?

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
                    VStack(alignment: .leading, spacing: 18) {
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

                        if store.tabLoading || store.seasonSwitching {
                            HStack(spacing: 8) {
                                ProgressView().controlSize(.small)
                                Text(store.seasonSwitching
                                     ? "切换赛季中…" : "加载中…")
                                    .scaledFont(12)
                                    .foregroundStyle(.secondary)
                            }
                            .frame(maxWidth: .infinity)
                        }
                        if let seasonError = store.seasonError {
                            HStack(spacing: 10) {
                                Text(seasonError)
                                    .scaledFont(12)
                                    .foregroundStyle(Color.hupuRed)
                                Button("重试") { store.retrySeason() }
                                .buttonStyle(.bordered)
                                .controlSize(.small)
                            }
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
        .navigationDestination(item: $matchRoute) { route in
            MatchDetailView(match: route.match)
        }
        .alert("无法打开比赛详情", isPresented: Binding(
            get: { resolveError != nil },
            set: { if !$0 { resolveError = nil } }
        )) {
            Button("好", role: .cancel) { resolveError = nil }
        } message: {
            Text(resolveError ?? "")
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
                            .foregroundStyle(Color.hupuRed)
                    }
                    Text(store.route.league)
                        .scaledFont(11, weight: .semibold)
                        .foregroundStyle(Color.hupuRed)
                        .padding(.horizontal, 7).padding(.vertical, 2)
                        .background(Color.hupuRed.opacity(0.1), in: Capsule())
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
        .padding(16)
        .cardStyle()
    }

    // MARK: 赛季选择器（官方红框位置：可点选历史赛季）

    @ViewBuilder
    private var seasonPicker: some View {
        if store.availableSeasons.count > 1 {
            Menu {
                ForEach(store.availableSeasons, id: \.self) { season in
                    Button {
                        store.selectSeason(season)
                    } label: {
                        if season == store.displaySeason {
                            Label("\(season) 赛季", systemImage: "checkmark")
                        } else {
                            Text("\(season) 赛季")
                        }
                    }
                }
            } label: {
                HStack(spacing: 5) {
                    Text("\(store.displaySeason) 赛季")
                        .scaledFont(13, weight: .semibold)
                    Image(systemName: "chevron.down")
                        .scaledFont(10, weight: .semibold)
                }
                .foregroundStyle(Color.hupuRed)
                .padding(.horizontal, 11).padding(.vertical, 6)
                .background(Color.hupuRed.opacity(0.08), in: Capsule())
                .overlay(Capsule().stroke(Color.hupuRed.opacity(0.35),
                                          lineWidth: 1))
            }
            .menuStyle(.borderlessButton)
            .fixedSize()
            .disabled(store.seasonSwitching)
            .help("选择赛季")
        } else if !store.displaySeason.isEmpty {
            Text("\(store.displaySeason) 赛季")
                .scaledFont(13, weight: .semibold)
        }
    }

    private func stagePicker(stages: [String],
                             selection: Binding<String>) -> some View {
        Picker("", selection: selection) {
            ForEach(stages, id: \.self) { stage in
                Text(PlayerNameFormat.stageLabel(stage)).tag(stage)
            }
        }
        .pickerStyle(.segmented)
        .labelsHidden()
        .frame(width: CGFloat(max(2, stages.count)) * 92)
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
        VStack(alignment: .leading, spacing: 18) {
            HStack(spacing: 14) {
                seasonPicker
                if let stats = store.seasonStats,
                   stats.availableStages.count > 1 {
                    stagePicker(stages: stats.availableStages,
                                selection: $store.dataStage)
                }
                Spacer()
            }
            if let stats = store.seasonStats, !stats.dimensions.isEmpty {
                ForEach(stats.dimensions) { dimension in
                    if let metrics = dimension.stageMetrics[store.dataStage],
                       !metrics.isEmpty {
                        VStack(alignment: .leading, spacing: 10) {
                            SectionHeaderView(title: dimension.cnName)
                            metricGrid(metrics)
                        }
                    }
                }
            } else if !store.tabLoading && !store.seasonSwitching {
                emptyCard("该赛季暂无数据")
            }
        }
    }

    private func metricGrid(_ metrics: [PlayerStatMetric]) -> some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 132), spacing: 12)],
                  alignment: .leading, spacing: 12) {
            ForEach(metrics) { metric in
                VStack(alignment: .leading, spacing: 3) {
                    Text(metric.cnName)
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Text(metric.quota)
                            .scaledFont(17, weight: .bold,
                                        monospacedDigit: true)
                        if let rank = metric.rank {
                            Text("联盟第\(rank)")
                                .scaledFont(10)
                                .foregroundStyle(Color.hupuRed)
                        }
                    }
                }
                .padding(11)
                .frame(maxWidth: .infinity, alignment: .leading)
                .cardStyle(cornerRadius: 10)
            }
        }
    }

    private func emptyCard(_ text: String) -> some View {
        Text(text)
            .scaledFont(13)
            .foregroundStyle(.secondary)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 28)
            .cardStyle()
    }

    private func legendDot(_ color: Color, _ label: String) -> some View {
        HStack(spacing: 4) {
            Circle().fill(color).frame(width: 9, height: 9)
            Text(label)
        }
    }

    @ViewBuilder
    private var shotTab: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 14) {
                seasonPicker
                if let hotMap = store.hotMap,
                   hotMap.availableStages.count > 1 {
                    stagePicker(stages: hotMap.availableStages,
                                selection: Binding(
                                    get: { store.shotStage },
                                    set: { stage in
                                        Task { await store.loadShotStage(stage) }
                                    }))
                }
                Spacer()
            }
            if let hotMap = store.hotMap, !hotMap.zones.isEmpty {
                SectionHeaderView(
                    title: "投篮分布",
                    subtitle: PlayerNameFormat.stageLabel(hotMap.stage))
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
                zoneTable(hotMap.zones)
                if !hotMap.lastUpdate.isEmpty {
                    Text("更新于 \(hotMap.lastUpdate)")
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                }
            } else if !store.tabLoading && !store.seasonSwitching {
                emptyCard("该赛季暂无投篮数据")
            }
        }
    }

    private func zoneTable(_ zones: [PlayerHotMapZone]) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                Text("区域").frame(width: 110, alignment: .leading)
                Text("命中/出手").frame(width: 110, alignment: .trailing)
                Text("命中率").frame(width: 90, alignment: .trailing)
                Text("水平").frame(width: 110, alignment: .trailing)
                Spacer(minLength: 0)
            }
            .scaledFont(11, weight: .semibold)
            .foregroundStyle(.secondary)
            .padding(.horizontal, 12).padding(.vertical, 8)
            .background(Color.secondary.opacity(0.10))
            ForEach(Array(zones.enumerated()), id: \.element.id) { index, zone in
                HStack(spacing: 0) {
                    Text("区域 \(zone.areaIndex + 1)")
                        .frame(width: 110, alignment: .leading)
                    Text("\(zone.fgm)/\(zone.fgs)")
                        .frame(width: 110, alignment: .trailing)
                    Text(zone.fgp)
                        .scaledFont(12, weight: .bold, monospacedDigit: true)
                        .frame(width: 90, alignment: .trailing)
                    Text(zone.level == 1 ? "高于平均"
                         : zone.level == 3 ? "低于平均" : "平均")
                        .foregroundStyle(zone.level == 1 ? Color.orange
                                         : zone.level == 3
                                         ? Color.blue : Color.secondary)
                        .frame(width: 110, alignment: .trailing)
                    Spacer(minLength: 0)
                }
                .scaledFont(12, monospacedDigit: true)
                .padding(.horizontal, 12).padding(.vertical, 7)
                .background(index % 2 == 1
                            ? Color.secondary.opacity(0.05) : Color.clear)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 10))
        .overlay(RoundedRectangle(cornerRadius: 10)
            .stroke(Color.secondary.opacity(0.15), lineWidth: 1))
    }

    @ViewBuilder
    private var careerTab: some View {
        VStack(alignment: .leading, spacing: 20) {
            if !store.awards.isEmpty {
                VStack(alignment: .leading, spacing: 10) {
                    SectionHeaderView(title: "荣誉")
                    LazyVGrid(
                        columns: [GridItem(.adaptive(minimum: 220), spacing: 12)],
                        alignment: .leading, spacing: 12) {
                        ForEach(store.awards) { award in
                            VStack(alignment: .leading, spacing: 4) {
                                HStack(spacing: 8) {
                                    Image(systemName: "trophy.fill")
                                        .scaledFont(12)
                                        .foregroundStyle(Color.orange)
                                    Text(award.awardDesc)
                                        .scaledFont(13, weight: .semibold)
                                        .lineLimit(1)
                                    if award.awardCount > 1 {
                                        Text("×\(award.awardCount)")
                                            .scaledFont(12, weight: .bold)
                                            .foregroundStyle(Color.hupuRed)
                                    }
                                }
                                if !award.seasons.isEmpty {
                                    Text(award.seasons.joined(separator: "、"))
                                        .scaledFont(11)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(2)
                                }
                            }
                            .padding(11)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .cardStyle(cornerRadius: 10)
                        }
                    }
                }
            }
            if let career = store.careerStats {
                ForEach(career.dimensions) { dimension in
                    if let metrics = dimension.stageMetrics[career.anchorStage],
                       !metrics.isEmpty {
                        VStack(alignment: .leading, spacing: 10) {
                            SectionHeaderView(title: "生涯 · \(dimension.cnName)")
                            metricGrid(metrics)
                        }
                    }
                }
            }
            if let all = store.allSeasons {
                ForEach(all.orderedStages, id: \.self) { stage in
                    if let table = all.stages[stage]?["AVG"] {
                        VStack(alignment: .leading, spacing: 10) {
                            SectionHeaderView(
                                title: "历年赛季 · \(PlayerNameFormat.stageLabel(stage))",
                                subtitle: "场均 · 点赛季查看该季数据")
                            statsTable(table, keyPrefix: "career-\(stage)") { row in
                                openSeasonRow(row)
                            }
                        }
                    }
                }
            }
            if store.awards.isEmpty && store.careerStats == nil
                && store.allSeasons == nil && !store.tabLoading {
                emptyCard("暂无生涯数据")
            }
        }
    }

    /// 生涯历年行首列形如「26-27」→ 切到 2026-2027 赛季数据页。
    private func openSeasonRow(_ row: [String]) {
        guard let first = row.first else { return }
        let parts = first.split(separator: "-")
        guard parts.count == 2, parts[0].count == 2,
              let start = Int(parts[0]), let end = Int(parts[1]) else { return }
        let season = "\(2000 + start)-\(2000 + end)"
        guard store.availableSeasons.contains(season) else { return }
        store.tab = .data
        store.selectSeason(season)
    }

    @ViewBuilder
    private var gamesTab: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 14) {
                seasonPicker
                if let log = store.gameLog, log.orderedStages.count > 1 {
                    stagePicker(stages: log.orderedStages,
                                selection: $store.gamesStage)
                }
                Spacer()
                Text("点任意一场查看比赛详情")
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
            }
            if let log = store.gameLog,
               let table = log.tablesByStage[store.gamesStage]
                   ?? log.tablesByStage[log.anchorStage] {
                statsTable(table, keyPrefix: "games") { row in
                    openGame(row: row, headers: table.headers)
                }
            } else if !store.tabLoading && !store.seasonSwitching {
                emptyCard("该赛季暂无比赛记录")
            }
        }
    }

    private func openGame(row: [String], headers: [String]) {
        func cell(_ header: String) -> String {
            guard let idx = headers.firstIndex(of: header),
                  row.indices.contains(idx) else { return "" }
            return row[idx]
        }
        let date = cell("日期")
        let team = cell("球队")
        let opponent = cell("对手")
        guard date.count == 10, !team.isEmpty, team != "-",
              !opponent.isEmpty, opponent != "-" else { return }
        let key = "\(date)|\(team)|\(opponent)"
        guard resolvingKey == nil else { return }
        resolvingKey = key
        Task {
            let match = await store.resolveMatch(date: date, team: team,
                                                 opponent: opponent)
            resolvingKey = nil
            if let match {
                matchRoute = PlayerMatchRoute(match: match)
            } else {
                resolveError = "\(date) \(team) 对 \(opponent) 的比赛详情"
                    + "暂时无法定位（逐场接口不带比赛 ID，"
                    + "更早赛季的比赛暂不支持直达）。"
            }
        }
    }

    // MARK: 官方表格（灰表头 + 斑马纹 + 得分加粗 + 横向滚动不截断）

    private func columnWidth(_ header: String) -> CGFloat {
        switch header {
        case "日期": return 96
        case "赛季": return 64
        case "球队", "对手": return 72
        case "主客", "胜负", "首发", "年龄": return 44
        case "上场时间", "时间": return 68
        case "首发/出场": return 76
        case "投篮", "三分", "罚球": return 76
        case "投篮%", "三分%", "罚球%": return 68
        case "得分": return 52
        default: return 56
        }
    }

    private func statsTable(_ table: PlayerStatsTable, keyPrefix: String,
                            rowAction: (([String]) -> Void)? = nil) -> some View {
        let widths = table.headers.map { columnWidth($0) }
        let totalWidth = widths.reduce(0, +) + 24
        return ScrollView(.horizontal, showsIndicators: true) {
            VStack(spacing: 0) {
                HStack(spacing: 0) {
                    ForEach(Array(table.headers.enumerated()),
                            id: \.offset) { index, header in
                        Text(header)
                            .scaledFont(11, weight: .semibold)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                            .frame(width: widths[index],
                                   alignment: index < 3 ? .leading : .trailing)
                    }
                }
                .padding(.horizontal, 12).padding(.vertical, 8)
                .background(Color.secondary.opacity(0.10))

                ForEach(Array(table.rows.enumerated()),
                        id: \.offset) { rowIndex, row in
                    tableRow(row, headers: table.headers, widths: widths,
                             zebra: rowIndex % 2 == 1,
                             key: "\(keyPrefix)-\(rowIndex)",
                             rowAction: rowAction)
                }
            }
            .frame(width: totalWidth, alignment: .leading)
        }
        .clipShape(RoundedRectangle(cornerRadius: 10))
        .overlay(RoundedRectangle(cornerRadius: 10)
            .stroke(Color.secondary.opacity(0.15), lineWidth: 1))
    }

    @ViewBuilder
    private func tableRow(_ row: [String], headers: [String],
                          widths: [CGFloat], zebra: Bool, key: String,
                          rowAction: (([String]) -> Void)?) -> some View {
        let tappable = rowAction != nil && !(row.first ?? "-").hasPrefix("-")
            && row.first != "生涯"
        let content = HStack(spacing: 0) {
            ForEach(Array(row.enumerated()), id: \.offset) { index, cell in
                let header = headers.indices.contains(index)
                    ? headers[index] : ""
                Text(cell)
                    .scaledFont(12,
                                weight: header == "得分" || header == "日期"
                                    || header == "赛季" ? .bold : .regular,
                                monospacedDigit: true)
                    .foregroundStyle(cellColor(header: header, cell: cell))
                    .lineLimit(1)
                    .frame(width: widths.indices.contains(index)
                           ? widths[index] : 56,
                           alignment: index < 3 ? .leading : .trailing)
            }
            if resolvingKey != nil && key.hasPrefix("games")
                && resolvingKey == rowKey(row, headers: headers) {
                ProgressView().controlSize(.small)
                    .frame(width: 24)
            }
        }
        .padding(.horizontal, 12).padding(.vertical, 7)
        .background(hoveredRow == key && tappable
                    ? Color.hupuRed.opacity(0.07)
                    : zebra ? Color.secondary.opacity(0.05) : Color.clear)
        .contentShape(Rectangle())

        if tappable, let rowAction {
            Button {
                rowAction(row)
            } label: {
                content
            }
            .buttonStyle(.plain)
            .onHover { hovering in
                hoveredRow = hovering ? key : nil
                if hovering { NSCursor.pointingHand.push() }
                else { NSCursor.pop() }
            }
            .help(key.hasPrefix("games")
                  ? "查看比赛详情" : "查看该赛季数据")
        } else {
            content
        }
    }

    private func rowKey(_ row: [String], headers: [String]) -> String {
        func cell(_ header: String) -> String {
            guard let idx = headers.firstIndex(of: header),
                  row.indices.contains(idx) else { return "" }
            return row[idx]
        }
        return "\(cell("日期"))|\(cell("球队"))|\(cell("对手"))"
    }

    private func cellColor(header: String, cell: String) -> Color {
        switch header {
        case "得分": return .hupuRed
        case "胜负": return cell == "胜" ? .hupuRed : .secondary
        case "日期", "赛季", "对手": return .primary
        default: return .primary
        }
    }

    @ViewBuilder
    private var newsTab: some View {
        if store.news.isEmpty {
            if !store.tabLoading {
                emptyCard("暂无动态")
            }
        } else {
            VStack(alignment: .leading, spacing: 10) {
                ForEach(store.news) { item in
                    NavigationLink {
                        PostDetailView(tid: item.tid)
                    } label: {
                        HStack(spacing: 12) {
                            if !item.img.isEmpty {
                                AsyncImage(url: URL(string: item.img)) { phase in
                                    if let image = phase.image {
                                        image.resizable().scaledToFill()
                                    } else {
                                        Color.secondary.opacity(0.12)
                                    }
                                }
                                .frame(width: 96, height: 64)
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                            }
                            VStack(alignment: .leading, spacing: 5) {
                                Text(item.title)
                                    .scaledFont(13, weight: .medium)
                                    .lineLimit(2)
                                    .multilineTextAlignment(.leading)
                                HStack(spacing: 10) {
                                    if !item.publishTime.isEmpty {
                                        Text(item.publishTime)
                                    }
                                    Text("回复 \(item.replies)")
                                    if item.lights > 0 {
                                        Text("亮了 \(item.lights)")
                                            .foregroundStyle(Color.hupuRed)
                                    }
                                }
                                .scaledFont(11)
                                .foregroundStyle(.secondary)
                            }
                            Spacer()
                            Image(systemName: "chevron.right")
                                .scaledFont(11, weight: .semibold)
                                .foregroundStyle(.tertiary)
                        }
                        .padding(12)
                        .feedCardStyle()
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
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
                VStack(alignment: .leading, spacing: 10) {
                    SectionHeaderView(title: "个人资料")
                    VStack(spacing: 0) {
                        infoRow("出生日期", profile.birthDate, zebra: false)
                        infoRow("国籍/地区", profile.country, zebra: true)
                        infoRow("籍贯", profile.nativePlace, zebra: false)
                        infoRow("大学", profile.collegeSchool, zebra: true)
                        infoRow("高中", profile.highSchool, zebra: false)
                        infoRow("选秀", profile.draftDisplayText, zebra: true)
                        infoRow("身高", profile.formattedHeight, zebra: false)
                        infoRow("体重", profile.formattedWeight, zebra: true)
                        infoRow("臂展", profile.formattedWingspan, zebra: false)
                        infoRow("站立摸高", profile.formattedStandingReach,
                                zebra: true)
                        infoRow("年薪", profile.formattedSalary, zebra: false)
                        ForEach(Array(profile.contractLines.enumerated()),
                                id: \.offset) { index, line in
                            infoRow("合同", line, zebra: index % 2 == 1)
                        }
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                    .overlay(RoundedRectangle(cornerRadius: 10)
                        .stroke(Color.secondary.opacity(0.15), lineWidth: 1))
                    if !profile.bioInfo.isEmpty {
                        Text(profile.bioInfo)
                            .scaledFont(12)
                            .foregroundStyle(.secondary)
                            .textSelection(.enabled)
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .cardStyle(cornerRadius: 10)
                    }
                }
                if !profile.teamInfoList.isEmpty {
                    VStack(alignment: .leading, spacing: 10) {
                        SectionHeaderView(title: "效力球队")
                        VStack(spacing: 0) {
                            ForEach(Array(profile.teamInfoList.enumerated()),
                                    id: \.element.id) { index, history in
                                HStack(spacing: 10) {
                                    if !history.logoLink.isEmpty {
                                        RemoteLogoView(
                                            urlString: history.logoLink,
                                            size: 24)
                                    }
                                    Text(history.teamFullName.isEmpty
                                         ? history.teamName
                                         : history.teamFullName)
                                        .scaledFont(13, weight: .medium)
                                    Spacer()
                                    Text(history.leagueType)
                                        .scaledFont(11)
                                        .foregroundStyle(.secondary)
                                }
                                .padding(.horizontal, 12).padding(.vertical, 8)
                                .background(index % 2 == 1
                                            ? Color.secondary.opacity(0.05)
                                            : Color.clear)
                            }
                        }
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                        .overlay(RoundedRectangle(cornerRadius: 10)
                            .stroke(Color.secondary.opacity(0.15),
                                    lineWidth: 1))
                    }
                }
            }
            if !store.injuries.isEmpty {
                VStack(alignment: .leading, spacing: 10) {
                    SectionHeaderView(title: "伤病记录")
                    VStack(spacing: 0) {
                        ForEach(Array(store.injuries.enumerated()),
                                id: \.element.id) { index, injury in
                            HStack(alignment: .top, spacing: 12) {
                                Text(injury.date)
                                    .scaledFont(12, monospacedDigit: true)
                                    .foregroundStyle(.secondary)
                                    .frame(width: 100, alignment: .leading)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(injury.detail).scaledFont(12)
                                    if !injury.status.isEmpty {
                                        Text(injury.status)
                                            .scaledFont(11)
                                            .foregroundStyle(Color.hupuRed)
                                    }
                                }
                                Spacer()
                            }
                            .padding(.horizontal, 12).padding(.vertical, 8)
                            .background(index % 2 == 1
                                        ? Color.secondary.opacity(0.05)
                                        : Color.clear)
                        }
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                    .overlay(RoundedRectangle(cornerRadius: 10)
                        .stroke(Color.secondary.opacity(0.15), lineWidth: 1))
                }
            }
        }
    }

    @ViewBuilder
    private func infoRow(_ label: String, _ value: String,
                         zebra: Bool) -> some View {
        if !value.isEmpty {
            HStack(alignment: .top, spacing: 12) {
                Text(label)
                    .foregroundStyle(.secondary)
                    .frame(width: 84, alignment: .leading)
                Text(value)
                    .scaledFont(12, weight: .medium)
                    .textSelection(.enabled)
                Spacer()
            }
            .scaledFont(12)
            .padding(.horizontal, 12).padding(.vertical, 8)
            .background(zebra ? Color.secondary.opacity(0.05) : Color.clear)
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
