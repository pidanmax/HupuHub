//
//  MatchDetailView.swift
//  HupuXMac
//
//  比赛详情：记分牌、单节比分、球队统计、球员 BoxScore、战报、
//  整场评分榜；点评分条目进单人页打分/评论（对应 iOS MatchDetailView
//  与 ScoreView 的条目页核心功能）。
//

import Shared
import Combine
import SwiftUI

@MainActor
final class MatchDetailStore: ObservableObject {
    @Published var detail: MatchDetailData?
    @Published var loading = false
    @Published var errorMessage: String?

    let match: MatchItem
    init(match: MatchItem) { self.match = match }

    /// 是否进行中：状态码或状态描述任一命中即视为直播。
    var isLive: Bool {
        guard let detail else {
            return match.isLive
        }
        if ["INPROGRESS", "LIVING", "IN_PROGRESS"].contains(detail.status) {
            return true
        }
        let desc = detail.statusDesc
        return desc.contains("进行") || desc.contains("半场")
            || desc.contains("节") && !desc.contains("结束")
    }

    func load() async {
        guard detail == nil, !loading else { return }
        await fetch(silent: false)
    }

    /// 直播自动刷新：静默重拉，不闪 loading、不清已有数据；
    /// 失败保留旧比分，下个周期再试。
    func refreshLive() async {
        guard detail != nil, !loading, isLive else { return }
        await fetch(silent: true)
    }

    private func fetch(silent: Bool) async {
        if !silent { loading = true }
        errorMessage = nil
        defer { if !silent { loading = false } }
        do {
            detail = try await withThrowingTaskGroup(of: MatchDetailData.self) { group in
                group.addTask {
                    try await Deps.shared.matchScraper.fetchMatchDetail(match: self.match)
                }
                group.addTask {
                    try await Task.sleep(nanoseconds: 20_000_000_000)
                    throw NSError(domain: "MatchDetail", code: -1001,
                                  userInfo: [NSLocalizedDescriptionKey: "加载超时，请重试"])
                }
                let result = try await group.next()!
                group.cancelAll()
                return result
            }
        } catch {
            if !silent { errorMessage = error.localizedDescription }
        }
    }
}

private struct ScoreItemRoute: Identifiable {
    let bizType: String
    let bizNo: String
    var id: String { bizType + "/" + bizNo }
}

struct MatchDetailView: View {
    @StateObject private var store: MatchDetailStore
    @State private var selectedPlayer: PlayerRoute?
    @State private var selectedScoreItem: ScoreItemRoute?
    @State private var tab: MatchTab = .ratings
    @State private var scoreTeamId: String?

    enum MatchTab: String, CaseIterable, Identifiable {
        case report = "战报"
        case ratings = "虎扑评分"
        case stats = "统计"
        case discussion = "讨论"
        var id: String { rawValue }
    }

    init(match: MatchItem) {
        _store = StateObject(wrappedValue: MatchDetailStore(match: match))
    }

    var body: some View {
        VStack(spacing: 0) {
        DetailTopBar(title: store.detail?.competition ?? "比赛详情")
        Group {
            if store.loading && store.detail == nil {
                LoadingErrorView()
            } else if let error = store.errorMessage, store.detail == nil {
                LoadingErrorView(error: error) { Task { await store.load() } }
            } else if let detail = store.detail {
                ScrollView {
                    VStack(alignment: .leading, spacing: 18) {
                        scoreboard(detail)
                        tabBar(detail)
                        tabContent(detail)
                            .id(effectiveTab(detail))
                    }
                    .padding(20)
                    .frame(maxWidth: 920, alignment: .leading)
                    .frame(maxWidth: .infinity)
                }
            } else {
                LoadingErrorView()
            }
        }
        }
        .sheet(item: $selectedPlayer) { route in
            NavigationStack {
                PlayerDetailView(route: route, showsBackButton: false) {
                    selectedPlayer = nil
                }
            }
            .frame(minWidth: 760, minHeight: 560)
        }
        .sheet(item: $selectedScoreItem) { route in
            NavigationStack {
                VStack(spacing: 0) {
                    HStack {
                        Button("关闭") { selectedScoreItem = nil }
                            .keyboardShortcut(.cancelAction)
                        Spacer()
                    }
                    .padding(.horizontal, 14).topBarRow()
                    Divider()
                    ScoreItemView(bizType: route.bizType, bizNo: route.bizNo)
                }
            }
            .frame(minWidth: 680, minHeight: 560)
        }
        .task { await store.load() }
        // 进行中比赛每 30 秒静默刷新比分/统计；结束自动停。
        .task(id: store.isLive) {
            guard store.isLive else { return }
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 30_000_000_000)
                if Task.isCancelled { break }
                await store.refreshLive()
                if !store.isLive { break }
            }
        }
    }


    // MARK: 官方分类标签（战报 / 虎扑评分 / 统计 / 讨论）

    private func availableTabs(_ detail: MatchDetailData) -> [MatchTab] {
        var tabs: [MatchTab] = []
        if detail.hasBattleReport { tabs.append(.report) }
        if let board = detail.scoreBoard, !board.items.isEmpty {
            tabs.append(.ratings)
        }
        if detail.quarterScore != nil || !detail.teamStats.isEmpty
            || detail.hasBoxScore {
            tabs.append(.stats)
        }
        tabs.append(.discussion)
        return tabs
    }

    private func effectiveTab(_ detail: MatchDetailData) -> MatchTab {
        let tabs = availableTabs(detail)
        return tabs.contains(tab) ? tab : (tabs.first ?? .discussion)
    }

    private func tabBar(_ detail: MatchDetailData) -> some View {
        HStack(spacing: 28) {
            ForEach(availableTabs(detail)) { item in
                let selected = effectiveTab(detail) == item
                Button {
                    tab = item
                } label: {
                    VStack(spacing: 6) {
                        Text(item.rawValue)
                            .scaledFont(15, weight: selected ? .bold : .regular)
                            .foregroundStyle(selected ? Color.primary
                                                      : Color.secondary)
                        ZStack {
                            Capsule().fill(Color.clear).frame(height: 3)
                            if selected {
                                Capsule().fill(Color.hupuRed)
                                    .frame(height: 3)
                            }
                        }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
            Spacer()
        }
        .overlay(alignment: .bottom) { Divider() }
    }

    @ViewBuilder
    private func tabContent(_ detail: MatchDetailData) -> some View {
        switch effectiveTab(detail) {
        case .report:
            if let report = detail.battleReport {
                battleReportSection(report)
            } else {
                emptyTab("暂无战报")
            }
        case .ratings:
            if let board = detail.scoreBoard, !board.items.isEmpty {
                scoreBoardSection(detail, board: board)
            } else {
                emptyTab("暂无评分")
            }
        case .stats:
            VStack(alignment: .leading, spacing: 22) {
                if let quarter = detail.quarterScore {
                    quarterTable(detail, quarter: quarter)
                }
                if !detail.teamStats.isEmpty {
                    teamStatsSection(detail)
                }
                if detail.hasBoxScore {
                    boxScoreSection(title: detail.awayName,
                                    players: detail.awayBoxScore,
                                    league: playerLeague(detail))
                    boxScoreSection(title: detail.homeName,
                                    players: detail.homeBoxScore,
                                    league: playerLeague(detail))
                }
                if detail.quarterScore == nil && detail.teamStats.isEmpty
                    && !detail.hasBoxScore {
                    emptyTab("暂无技术统计")
                }
            }
        case .discussion:
            MatchDiscussionView(awayName: detail.awayName,
                                homeName: detail.homeName)
        }
    }

    private func emptyTab(_ text: String) -> some View {
        Text(text)
            .scaledFont(13)
            .foregroundStyle(.secondary)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 40)
    }

    // MARK: 记分牌

    private func scoreboard(_ detail: MatchDetailData) -> some View {
        VStack(spacing: 10) {
            HStack(spacing: 8) {
                Text(detail.competition).scaledFont(13, weight: .semibold)
                if !detail.stageDesc.isEmpty {
                    Text(detail.stageDesc).foregroundStyle(.secondary)
                }
                StatusBadge(
                    text: detail.statusDesc.isEmpty ? detail.status : detail.statusDesc,
                    color: detail.statusDesc.contains("进行") ? .hupuRed : .secondary)
            }
            HStack(alignment: .center, spacing: 16) {
                teamColumn(name: detail.awayName, logo: detail.awayLogo)
                Text("\(detail.awayScore) - \(detail.homeScore)")
                    .scaledFont(36, weight: .heavy, monospacedDigit: true)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
                    .layoutPriority(1)
                teamColumn(name: detail.homeName, logo: detail.homeLogo)
            }
            HStack(spacing: 14) {
                if !detail.matchTime.isEmpty { Text(detail.matchTime) }
                if !detail.venue.isEmpty { Text(detail.venue) }
                if !detail.raterText.isEmpty { Text(detail.raterText) }
            }
            .scaledFont(11)
            .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 18)
        .padding(.horizontal, 16)
        .cardStyle(cornerRadius: 16)
    }

    private func teamColumn(name: String, logo: String) -> some View {
        VStack(spacing: 6) {
            AsyncImage(url: URL(string: logo)) { phase in
                if let image = phase.image {
                    image.resizable().scaledToFit()
                } else {
                    Color.secondary.opacity(0.12)
                }
            }
            .frame(width: 56, height: 56)
            Text(name).scaledFont(13, weight: .semibold).lineLimit(1)
        }
        .frame(width: 120)
    }

    // MARK: 单节比分 / 球队统计 / BoxScore

    /// 表格容器：卡片圆角描边 + 裁剪（表头灰底、斑马纹在行上做）。
    private func tableCard<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        VStack(spacing: 0) { content() }
            .background(Color.secondary.opacity(0.04),
                        in: RoundedRectangle(cornerRadius: 12))
            .overlay(RoundedRectangle(cornerRadius: 12)
                .stroke(Color.secondary.opacity(0.14), lineWidth: 1))
            .clipShape(RoundedRectangle(cornerRadius: 12))
    }

    private func quarterTable(_ detail: MatchDetailData,
                              quarter: MatchQuarterScore) -> some View {
        // 数据源 labels 可能已含「总分」列（末列即总分），剥离后单列展示，
        // 不能再自动求和加一列，否则出现双总分且一列翻倍。
        let hasTotal = quarter.labels.last == "总分"
        let labels = hasTotal ? Array(quarter.labels.dropLast())
                              : quarter.labels
        let awayScores = hasTotal ? Array(quarter.awayScores.dropLast())
                                  : quarter.awayScores
        let homeScores = hasTotal ? Array(quarter.homeScores.dropLast())
                                  : quarter.homeScores
        let awayTotal = hasTotal ? quarter.awayScores.last : nil
        let homeTotal = hasTotal ? quarter.homeScores.last : nil
        return VStack(alignment: .leading, spacing: 10) {
            SectionHeaderView(title: "单节比分")
            tableCard {
                HStack(spacing: 0) {
                    Text("球队").frame(maxWidth: .infinity, alignment: .leading)
                    ForEach(Array(labels.enumerated()), id: \.offset) { _, label in
                        Text(label).frame(width: 46, alignment: .trailing)
                    }
                    Text("总分").frame(width: 56, alignment: .trailing)
                }
                .scaledFont(11, weight: .semibold)
                .foregroundStyle(.secondary)
                .padding(.horizontal, 14).topBarRow()
                .background(Color.secondary.opacity(0.10))

                quarterRow(name: detail.awayName, scores: awayScores,
                           count: labels.count, zebra: false, totalText: awayTotal,
                           winner: (Int(detail.awayScore) ?? 0) > (Int(detail.homeScore) ?? 0))
                Divider().padding(.leading, 14)
                quarterRow(name: detail.homeName, scores: homeScores,
                           count: labels.count, zebra: true, totalText: homeTotal,
                           winner: (Int(detail.homeScore) ?? 0) > (Int(detail.awayScore) ?? 0))
            }
        }
    }

    private func quarterRow(name: String, scores: [String], count: Int,
                            zebra: Bool, totalText: String? = nil,
                            winner: Bool) -> some View {
        let total = totalText
            ?? "\(scores.reduce(0) { $0 + (Int($1) ?? 0) })"
        return HStack(spacing: 0) {
            Text(name)
                .scaledFont(13, weight: winner ? .bold : .medium)
                .lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)
            ForEach(0..<count, id: \.self) { i in
                Text(i < scores.count ? scores[i] : "-")
                    .scaledFont(13, monospacedDigit: true)
                    .foregroundStyle(.secondary)
                    .frame(width: 46, alignment: .trailing)
            }
            Text(total)
                .scaledFont(15, weight: .bold, monospacedDigit: true)
                .foregroundStyle(winner ? Color.hupuRed : Color.primary)
                .frame(width: 56, alignment: .trailing)
        }
        .padding(.horizontal, 14).padding(.vertical, 10)
        .background(zebra ? Color.secondary.opacity(0.05) : Color.clear)
    }

    private func teamStatsSection(_ detail: MatchDetailData) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionHeaderView(title: "球队统计")
            tableCard {
                HStack(spacing: 12) {
                    Text(detail.awayName)
                        .frame(width: 110, alignment: .trailing)
                    Text("统计项").frame(maxWidth: 320)
                    Text(detail.homeName)
                        .frame(width: 110, alignment: .leading)
                }
                .scaledFont(11, weight: .semibold)
                .foregroundStyle(.secondary)
                .lineLimit(1)
                .frame(maxWidth: .infinity)
                .padding(.horizontal, 14).topBarRow()
                .background(Color.secondary.opacity(0.10))

                ForEach(Array(detail.teamStats.enumerated()), id: \.offset) { index, stat in
                    statRow(stat, zebra: index % 2 == 1)
                    if index < detail.teamStats.count - 1 {
                        Divider().padding(.leading, 14)
                    }
                }
            }
        }
    }

    /// 一行统计：客队数值 | 标签+对比条 | 主队数值，领先方红字加粗。
    private func statRow(_ stat: MatchTeamStat, zebra: Bool) -> some View {
        let away = Self.numericValue(stat.away)
        let home = Self.numericValue(stat.home)
        let total = max(away + home, 0.0001)
        let awayShare = away / total
        return HStack(spacing: 12) {
            Text(stat.away)
                .scaledFont(13, weight: away > home ? .bold : .regular,
                            monospacedDigit: true)
                .foregroundStyle(away > home ? Color.hupuRed : Color.primary)
                .frame(width: 110, alignment: .trailing)
                .lineLimit(1)
            VStack(spacing: 4) {
                Text(stat.name)
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                GeometryReader { geo in
                    HStack(spacing: 2) {
                        Capsule()
                            .fill(Color.hupuRed)
                            .frame(width: max(geo.size.width * awayShare - 1, 0))
                        Capsule()
                            .fill(Color.secondary.opacity(0.35))
                    }
                }
                .frame(height: 5)
            }
            .frame(maxWidth: 320)
            Text(stat.home)
                .scaledFont(13, weight: home > away ? .bold : .regular,
                            monospacedDigit: true)
                .foregroundStyle(home > away ? Color.hupuRed : Color.primary)
                .frame(width: 110, alignment: .leading)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .background(zebra ? Color.secondary.opacity(0.05) : Color.clear)
    }

    /// "44.7%(34-76)" 这类取开头数字；无数字返回 0。
    private static func numericValue(_ text: String) -> Double {
        var digits = ""
        for ch in text {
            if ch.isNumber || ch == "." {
                digits.append(ch)
            } else if !digits.isEmpty {
                break
            }
        }
        return Double(digits) ?? 0
    }

    private func playerLeague(_ detail: MatchDetailData) -> String {
        detail.competition.uppercased().contains("CBA") ? "CBA" : "NBA"
    }

    private func boxScoreSection(title: String,
                                 players: [BasketballPlayerBoxScore],
                                 league: String) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionHeaderView(title: "\(title) · 球员数据")
            tableCard {
                HStack(spacing: 0) {
                    Text("球员").frame(maxWidth: .infinity, alignment: .leading)
                    boxHeaderCell("时间", width: 56)
                    boxHeaderCell("得分", width: 48)
                    boxHeaderCell("篮板", width: 44)
                    boxHeaderCell("助攻", width: 44)
                    boxHeaderCell("抢断", width: 44)
                    boxHeaderCell("盖帽", width: 44)
                    boxHeaderCell("失误", width: 44)
                    boxHeaderCell("犯规", width: 44)
                }
                .scaledFont(11, weight: .semibold)
                .foregroundStyle(.secondary)
                .padding(.horizontal, 14).topBarRow()
                .background(Color.secondary.opacity(0.10))

                ForEach(Array(players.enumerated()), id: \.offset) { index, player in
                    boxScoreRow(player, teamName: title, league: league,
                                zebra: index % 2 == 1)
                    if index < players.count - 1 {
                        Divider().padding(.leading, 14)
                    }
                }
            }
        }
    }

    private func boxHeaderCell(_ text: String, width: CGFloat) -> some View {
        Text(text).frame(width: width, alignment: .trailing)
    }

    private func boxCell(_ text: String, width: CGFloat,
                         bold: Bool = false, dimmed: Bool = false) -> some View {
        Text(text)
            .scaledFont(13, weight: bold ? .bold : .regular, monospacedDigit: true)
            .foregroundStyle(dimmed ? Color.secondary : Color.primary)
            .frame(width: width, alignment: .trailing)
    }

    private func boxScoreRow(_ player: BasketballPlayerBoxScore,
                             teamName: String, league: String,
                             zebra: Bool) -> some View {
        HStack(spacing: 0) {
            HStack(spacing: 6) {
                if player.playerId.isEmpty {
                    Text(player.name).lineLimit(1)
                } else {
                    Button {
                        selectedPlayer = PlayerRoute(
                            playerId: player.playerId,
                            name: player.name,
                            league: league,
                            teamName: teamName)
                    } label: {
                        Text(player.name).lineLimit(1)
                    }
                    .buttonStyle(.plain)
                    .help("查看球员详情")
                }
                if player.starter {
                    Text("首发")
                        .scaledFont(10, weight: .semibold)
                        .foregroundStyle(Color.orange)
                        .padding(.horizontal, 5).padding(.vertical, 1)
                        .background(Color.orange.opacity(0.15), in: Capsule())
                }
                Spacer(minLength: 0)
            }
            .scaledFont(13, weight: player.starter ? .semibold : .regular)
            .foregroundStyle(player.dnp ? Color.secondary : Color.primary)
            .frame(maxWidth: .infinity, alignment: .leading)

            boxCell(player.dnp ? "未上场" : player.mins, width: 56,
                    dimmed: player.dnp)
            boxCell("\(player.pts)", width: 48, bold: !player.dnp,
                    dimmed: player.dnp)
            boxCell("\(player.reb)", width: 44, dimmed: player.dnp)
            boxCell("\(player.ast)", width: 44, dimmed: player.dnp)
            boxCell("\(player.stl)", width: 44, dimmed: player.dnp)
            boxCell("\(player.blk)", width: 44, dimmed: player.dnp)
            boxCell("\(player.to)", width: 44, dimmed: player.dnp)
            boxCell("\(player.pf)", width: 44, dimmed: player.dnp)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 7)
        .background(zebra ? Color.secondary.opacity(0.05) : Color.clear)
    }

    // MARK: 战报 / 评分榜

    private func battleReportSection(_ report: MatchBattleReport) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionHeaderView(title: "战报")
            if !report.summary.isEmpty {
                Text(report.summary).scaledFont(14).lineSpacing(4)
                    .textSelection(.enabled)
            }
            if !report.lineupText.isEmpty {
                Text(report.lineupText)
                    .scaledFont(13)
                    .foregroundStyle(.secondary)
                    .textSelection(.enabled)
            }
            ForEach(Array(report.events.enumerated()), id: \.offset) { _, event in
                Text(eventText(event))
                    .scaledFont(12)
                    .foregroundStyle(.secondary)
            }
        }
    }

    private func eventText(_ event: MatchBattleEvent) -> String {
        let parts = [event.time, event.title].filter { !$0.isEmpty }
        return (event.isKey ? "★ " : "") + parts.joined(separator: " · ")
    }

    private func scoreBoardSection(_ detail: MatchDetailData,
                                   board: MatchScoreBoard) -> some View {
        // 按队分组：优先评分榜 groups，否则用主客队 id 对 items.teamId
        var teams: [(id: String, name: String, logo: String)] =
            board.groups.map { ($0.teamId, $0.name, $0.logo) }
                .filter { !$0.id.isEmpty }
        if teams.count < 2 {
            teams = [(detail.awayTeamId, detail.awayName, detail.awayLogo),
                     (detail.homeTeamId, detail.homeName, detail.homeLogo)]
                .filter { team in
                    board.items.contains { $0.teamId == team.id }
                }
        }
        let selectedId = scoreTeamId.flatMap { id in
            teams.contains { $0.id == id } ? id : nil
        } ?? teams.first?.id
        var items = board.items
        if teams.count >= 2, let selectedId {
            let filtered = items.filter { $0.teamId == selectedId }
            if !filtered.isEmpty { items = filtered }
        }
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                SectionHeaderView(title: "球员评分")
                if !board.raterText.isEmpty {
                    Text(board.raterText)
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                }
            }
            if teams.count >= 2 {
                HStack(spacing: 0) {
                    ForEach(teams, id: \.id) { team in
                        let selected = team.id == selectedId
                        Button {
                            scoreTeamId = team.id
                        } label: {
                            HStack(spacing: 7) {
                                RemoteLogoView(urlString: team.logo, size: 22)
                                Text(team.name)
                                    .scaledFont(14, weight: selected
                                                ? .bold : .regular)
                                    .lineLimit(1)
                            }
                            .foregroundStyle(selected ? Color.primary
                                                      : Color.secondary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 8)
                            .background(selected
                                        ? Color(nsColor: .controlBackgroundColor)
                                        : Color.clear,
                                        in: RoundedRectangle(cornerRadius: 8))
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(4)
                .background(Color.secondary.opacity(0.10),
                            in: RoundedRectangle(cornerRadius: 10))
            }
            ForEach(items.sorted { $0.score > $1.score },
                    id: \.bizNo) { item in
                if item.bizType.isEmpty || item.bizNo.isEmpty {
                    ScoredItemRowView(item: item)
                } else {
                    Button {
                        selectedScoreItem = ScoreItemRoute(
                            bizType: item.bizType, bizNo: item.bizNo)
                    } label: {
                        ScoredItemRowView(item: item)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}

private struct ScoredItemRowView: View {
    let item: ScoredItem

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 12) {
                AsyncImage(url: URL(string: item.avatar)) { phase in
                    if let image = phase.image {
                        image.resizable().scaledToFill()
                    } else {
                        Color.secondary.opacity(0.12)
                    }
                }
                .frame(width: 56, height: 56)
                .clipShape(RoundedRectangle(cornerRadius: 8))

                VStack(alignment: .leading, spacing: 4) {
                    Text(item.name).scaledFont(16, weight: .bold)
                        .lineLimit(1)
                    if !item.stats.isEmpty {
                        Text(item.stats)
                            .scaledFont(12)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                    if !item.label.isEmpty {
                        HStack(spacing: 6) {
                            ForEach(item.label.split(separator: " ")
                                        .map(String.init), id: \.self) { tag in
                                Text(tag)
                                    .scaledFont(11, weight: .medium)
                                    .foregroundStyle(Color.orange)
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 2)
                                    .background(Color.orange.opacity(0.14),
                                                in: RoundedRectangle(
                                                    cornerRadius: 4))
                            }
                        }
                    }
                }
                Spacer(minLength: 8)
                VStack(alignment: .trailing, spacing: 2) {
                    HStack(spacing: 2) {
                        ForEach(1...5, id: \.self) { star in
                            Image(systemName: Double(star * 2)
                                  <= item.score + 0.5
                                  ? "star.fill" : "star")
                                .scaledFont(13)
                                .foregroundStyle(Color.secondary.opacity(0.55))
                        }
                    }
                    Text(String(format: "%.1f", item.score))
                        .scaledFont(26, weight: .heavy,
                                    monospacedDigit: true)
                        .foregroundStyle(Color(red: 0.13, green: 0.55,
                                               blue: 0.95))
                    Text("\(item.scoreCount) JRs评分")
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                }
            }
            if !item.hotComment.isEmpty {
                HStack(spacing: 8) {
                    Text(item.hotComment)
                        .scaledFont(13)
                        .foregroundStyle(Color(red: 0.62, green: 0.36,
                                               blue: 0.22))
                        .lineLimit(2)
                    Spacer(minLength: 0)
                    Image(systemName: "arrow.up.right.square")
                        .scaledFont(12)
                        .foregroundStyle(.secondary)
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 7)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color.orange.opacity(0.08),
                            in: RoundedRectangle(cornerRadius: 6))
            }
        }
        .padding(14)
        .cardStyle()
        .contentShape(Rectangle())
    }
}


/// 讨论标签：无比赛专属讨论数据时，展示两队相关资讯/帖子。
private struct MatchDiscussionView: View {
    let awayName: String
    let homeName: String
    @State private var hits: [PostSearchHit] = []
    @State private var loading = true

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionHeaderView(title: "相关讨论",
                              subtitle: "\(awayName) vs \(homeName)")
            if loading {
                ProgressView()
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 30)
            } else if hits.isEmpty {
                Text("暂无相关讨论帖子")
                    .scaledFont(13)
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 30)
            } else {
                ForEach(hits, id: \.post.tid) { hit in
                    NavigationLink {
                        PostDetailView(tid: hit.post.tid)
                    } label: {
                        VStack(alignment: .leading, spacing: 5) {
                            Text(hit.post.title)
                                .scaledFont(15, weight: .semibold)
                                .multilineTextAlignment(.leading)
                                .lineLimit(2)
                            HStack(spacing: 12) {
                                if !hit.post.username.isEmpty {
                                    Text(hit.post.username)
                                }
                                Text("回复 \(hit.post.replies)")
                                Text("亮了 \(hit.post.lights)")
                                if !hit.post.time.isEmpty {
                                    Text(hit.post.time)
                                }
                            }
                            .scaledFont(11)
                            .foregroundStyle(.secondary)
                        }
                        .padding(14)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .cardStyle()
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .task { await load() }
    }

    private func load() async {
        defer { loading = false }
        let query = "\(awayName) \(homeName)"
        if let result = try? await Deps.shared.hupuScraper.searchPosts(
            query: query, page: 1, sort: .hot) {
            hits = result.hits
        }
    }
}

// MARK: - 单个评分条目：打分 / 评论

@MainActor
final class ScoreItemStore: ObservableObject {
    @Published var detail: ScoreItemDetail?
    @Published var comments: [ScoreComment] = []
    @Published var loading = false
    @Published var loadingMore = false
    @Published var hasMore = false
    @Published var errorMessage: String?
    @Published var notice: String?
    @Published var draft = ""
    /// 打分/取消/发表 in-flight，防连点与回车重复提交
    @Published private(set) var scoring = false
    @Published private(set) var publishing = false

    private var cursor: Int64 = 0
    private var commentsGeneration = 0
    let bizType: String
    let bizNo: String

    init(bizType: String, bizNo: String) {
        self.bizType = bizType
        self.bizNo = bizNo
    }

    private var scraper: HupuMatchScraper { Deps.shared.matchScraper }
    var isLoggedIn: Bool { Deps.shared.cookieStorage.isLoggedIn }

    func load() async {
        guard detail == nil, !loading else { return }
        loading = true
        errorMessage = nil
        defer { loading = false }
        do {
            detail = try await scraper.fetchItemDetail(bizType: bizType, bizNo: bizNo)
            await loadComments(reset: true)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    func loadComments(reset: Bool) async {
        guard reset || (hasMore && !loadingMore) else { return }
        if reset { commentsGeneration += 1 }
        let generation = commentsGeneration
        let requestCursor: Int64 = reset ? 0 : cursor
        loadingMore = true
        defer { if generation == commentsGeneration { loadingMore = false } }
        var hottest: [ScoreComment] = []
        if reset {
            hottest = (try? await scraper.fetchHottestComments(
                bizType: bizType, bizNo: bizNo)) ?? []
            guard generation == commentsGeneration else { return }
        }
        guard let page = try? await scraper.fetchComments(
            bizType: bizType, bizNo: bizNo,
            cursor: requestCursor, earliest: false),
              generation == commentsGeneration else { return }
        if reset {
            let top = Set(hottest.map(\.commentId))
            comments = hottest + page.comments.filter { !top.contains($0.commentId) }
        } else {
            let existing = Set(comments.map(\.commentId))
            comments += page.comments.filter { !existing.contains($0.commentId) }
        }
        cursor = page.cursor
        hasMore = page.hasMore
    }

    /// 五星制，接口要 10 分制，所以乘 2。
    /// 注意 saveScore 等返回 String? 错误信息且会 throw：
    /// 不能用 try?，否则抛错会被压成 nil 误报成功。
    func submitScore(stars: Int) async {
        guard !scoring, requireLogin() else { return }
        if let detail, !detail.canScore {
            notice = "该对象暂不可评分"
            return
        }
        scoring = true
        defer { scoring = false }
        do {
            let err = try await scraper.saveScore(
                bizType: bizType, bizNo: bizNo, score: Int32(stars * 2))
            await finishWrite(err, ok: "已打 \(stars * 2) 分")
        } catch {
            notice = "打分失败：\(error.localizedDescription)"
        }
    }

    func cancelScore() async {
        guard !scoring, requireLogin() else { return }
        if let detail, !detail.canScore {
            notice = "该对象暂不可评分"
            return
        }
        scoring = true
        defer { scoring = false }
        do {
            let err = try await scraper.deleteScore(
                bizType: bizType, bizNo: bizNo)
            await finishWrite(err, ok: "已取消评分")
        } catch {
            notice = "取消评分失败：\(error.localizedDescription)"
        }
    }

    func publish() async {
        guard !publishing else { return }
        let content = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !content.isEmpty, requireLogin() else { return }
        if let detail, !detail.canComment {
            notice = "该对象暂不可评论"
            return
        }
        publishing = true
        defer { publishing = false }
        do {
            let err = try await scraper.publishComment(
                bizType: bizType, bizNo: bizNo, content: content,
                parentCommentId: "", subjectId: "")
            if err == nil { draft = "" }   // 失败保留草稿
            await finishWrite(err, ok: "已发布")
        } catch {
            notice = "发布失败，草稿已保留：\(error.localizedDescription)"
        }
    }

    private func finishWrite(_ err: String?, ok: String) async {
        notice = err ?? ok
        guard err == nil else { return }
        // 只刷新详情（我的评分/均分），不重置评论分页；
        // 刷新失败保留旧 detail。
        if let refreshed = try? await scraper.fetchItemDetail(
            bizType: bizType, bizNo: bizNo) {
            detail = refreshed
        }
    }

    private func requireLogin() -> Bool {
        if isLoggedIn { return true }
        notice = "请先在「我的」页登录"
        return false
    }
}

struct ScoreItemView: View {
    @StateObject private var store: ScoreItemStore
    /// 五星控件悬停预览（0 = 无悬停）
    @State private var hoverStars = 0

    init(bizType: String, bizNo: String) {
        _store = StateObject(wrappedValue: ScoreItemStore(bizType: bizType, bizNo: bizNo))
    }

    var body: some View {
        Group {
            if store.loading && store.detail == nil {
                LoadingErrorView()
            } else if let error = store.errorMessage, store.detail == nil {
                LoadingErrorView(error: error) { Task { await store.load() } }
            } else if let detail = store.detail {
                ScrollView {
                    VStack(alignment: .leading, spacing: 16) {
                        header(detail)
                        ratingSection(detail)
                        distributionSection
                        commentsSection
                    }
                    .padding(20)
                    .frame(maxWidth: 820, alignment: .leading)
                    .frame(maxWidth: .infinity)
                }
            } else {
                LoadingErrorView()
            }
        }
        .safeAreaInset(edge: .bottom) {
            if store.detail != nil { commentBar }
        }
        .task { await store.load() }
    }

    // MARK: 头部：头像 + 队标角标 / 姓名 / 平均分大字

    private func header(_ detail: ScoreItemDetail) -> some View {
        HStack(spacing: 18) {
            ZStack(alignment: .bottomTrailing) {
                AsyncImage(url: URL(string: detail.avatar)) { phase in
                    if let image = phase.image {
                        image.resizable().scaledToFill()
                    } else {
                        Color.secondary.opacity(0.12)
                    }
                }
                .frame(width: 88, height: 88)
                .clipShape(Circle())
                .overlay(Circle().stroke(Color.hupuRed.opacity(0.55), lineWidth: 2))

                if !detail.teamLogo.isEmpty {
                    RemoteLogoView(urlString: detail.teamLogo, size: 32,
                                   cornerRadius: 16)
                        .background(Circle().fill(Color(nsColor: .windowBackgroundColor)))
                        .overlay(Circle().stroke(Color.secondary.opacity(0.25),
                                                 lineWidth: 1))
                        .offset(x: 4, y: 4)
                }
            }

            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 8) {
                    Text(detail.name).scaledFont(22, weight: .bold)
                    if !detail.label.isEmpty {
                        Text(detail.label)
                            .scaledFont(11, weight: .semibold)
                            .foregroundStyle(Color.orange)
                            .padding(.horizontal, 7).padding(.vertical, 2)
                            .background(Color.orange.opacity(0.16), in: Capsule())
                    }
                }
                if !detail.stats.isEmpty {
                    Text(detail.stats)
                        .scaledFont(13)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                }
                HStack(spacing: 14) {
                    Label("\(detail.scoreCount) 人评分", systemImage: "star.fill")
                    Label("\(detail.commentCount) 条评论",
                          systemImage: "text.bubble.fill")
                }
                .scaledFont(12)
                .foregroundStyle(.secondary)
            }
            Spacer(minLength: 12)

            VStack(spacing: 3) {
                Text(String(format: "%.1f", detail.scoreAvg))
                    .scaledFont(44, weight: .heavy, monospacedDigit: true)
                    .foregroundStyle(detail.scoreAvg >= 9
                                     ? Color.hupuRed : Color.primary)
                HStack(spacing: 2) {
                    ForEach(1...5, id: \.self) { star in
                        Image(systemName: Double(star * 2) <= detail.scoreAvg + 0.5
                              ? "star.fill" : "star")
                            .scaledFont(12)
                            .foregroundStyle(Color.orange)
                    }
                }
                Text("平均分")
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 12)
            .background(Color.hupuRed.opacity(0.07),
                        in: RoundedRectangle(cornerRadius: 14))
        }
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle(cornerRadius: 16)
    }

    // MARK: 五星打分

    private func ratingSection(_ detail: ScoreItemDetail) -> some View {
        let shownStars = hoverStars > 0 ? hoverStars : Int(detail.myScore) / 2
        return VStack(alignment: .leading, spacing: 12) {
            SectionHeaderView(
                title: detail.myScore > 0
                    ? "我的评分 \(detail.myScore) 分" : "给 TA 打分",
                subtitle: !detail.canScore ? "该对象暂不可评分"
                    : (store.isLoggedIn ? "" : "登录后可打分和评论"))
            HStack(spacing: 14) {
                HStack(spacing: 6) {
                    ForEach(1...5, id: \.self) { star in
                        Button {
                            Task { await store.submitScore(stars: star) }
                        } label: {
                            Image(systemName: star <= shownStars
                                  ? "star.fill" : "star")
                                .scaledFont(30)
                                .foregroundStyle(star <= shownStars
                                                 ? Color.orange
                                                 : Color.secondary.opacity(0.45))
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .disabled(!detail.canScore || store.scoring)
                        .onHover { hovering in
                            hoverStars = hovering ? star : 0
                        }
                        .help("\(star * 2) 分")
                    }
                }
                Text(shownStars > 0 ? "\(shownStars * 2) 分" : "点星星打分")
                    .scaledFont(15, weight: .bold, monospacedDigit: true)
                    .foregroundStyle(shownStars > 0
                                     ? Color.orange : Color.secondary)
                Spacer()
                if detail.myScore > 0 {
                    Button("取消评分") { Task { await store.cancelScore() } }
                        .buttonStyle(.bordered)
                        .disabled(!detail.canScore || store.scoring)
                }
            }
            if let notice = store.notice {
                Text(notice)
                    .scaledFont(12)
                    .foregroundStyle(Color.hupuRed)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle(cornerRadius: 16)
    }

    // MARK: 评分分布（按已加载评论的打分统计，10 分制分档）

    @ViewBuilder
    private var distributionSection: some View {
        let scored = store.comments.map { Int($0.score) }.filter { $0 > 0 }
        if scored.count >= 5 {
            let buckets: [(String, Int)] = [
                ("9-10 分", scored.filter { $0 >= 9 }.count),
                ("7-8 分", scored.filter { (7...8).contains($0) }.count),
                ("5-6 分", scored.filter { (5...6).contains($0) }.count),
                ("3-4 分", scored.filter { (3...4).contains($0) }.count),
                ("1-2 分", scored.filter { $0 <= 2 }.count)
            ]
            let maxCount = max(buckets.map(\.1).max() ?? 1, 1)
            VStack(alignment: .leading, spacing: 10) {
                SectionHeaderView(title: "评分分布",
                                  subtitle: "按已加载评论统计")
                ForEach(Array(buckets.enumerated()), id: \.offset) { _, bucket in
                    HStack(spacing: 10) {
                        Text(bucket.0)
                            .scaledFont(12, weight: .medium, monospacedDigit: true)
                            .frame(width: 56, alignment: .trailing)
                        GeometryReader { geo in
                            ZStack(alignment: .leading) {
                                Capsule()
                                    .fill(Color.secondary.opacity(0.12))
                                Capsule()
                                    .fill(Color.hupuRed.opacity(0.85))
                                    .frame(width: geo.size.width
                                           * CGFloat(bucket.1)
                                           / CGFloat(maxCount))
                            }
                        }
                        .frame(height: 12)
                        Text("\(bucket.1)")
                            .scaledFont(12, monospacedDigit: true)
                            .foregroundStyle(.secondary)
                            .frame(width: 40, alignment: .leading)
                    }
                }
            }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .cardStyle(cornerRadius: 16)
        }
    }

    // MARK: 评论（热门在前，卡片化）

    private var commentsSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionHeaderView(title: "评论",
                              subtitle: store.comments.isEmpty
                                  ? "" : "热门评论在前")
            if store.comments.isEmpty && !store.loadingMore {
                Text("暂无评论，来抢沙发")
                    .scaledFont(13)
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 18)
            }
            ForEach(Array(store.comments.enumerated()),
                    id: \.element.commentId) { index, comment in
                commentCard(comment, alternate: index % 2 == 1,
                            isHot: index < 3 && comment.lightCount > 0)
            }
            if store.hasMore {
                LoadMoreSentinel(isLoading: store.loadingMore) {
                    Task { await store.loadComments(reset: false) }
                }
            }
        }
    }

    private func commentCard(_ comment: ScoreComment, alternate: Bool,
                             isHot: Bool) -> some View {
        HStack(alignment: .top, spacing: 12) {
            UserSpaceLink(uid: comment.userId) {
                AsyncImage(url: URL(string: comment.userHead)) { phase in
                    if let image = phase.image {
                        image.resizable().scaledToFill()
                    } else {
                        Color.secondary.opacity(0.12)
                    }
                }
                .frame(width: 38, height: 38)
                .clipShape(Circle())
            }

            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 8) {
                    UserSpaceLink(uid: comment.userId) {
                        Text(comment.userName).scaledFont(14, weight: .semibold)
                    }
                    if comment.score > 0 {
                        HStack(spacing: 2) {
                            Image(systemName: "star.fill").scaledFont(10)
                            Text("\(comment.score) 分")
                                .scaledFont(11, weight: .bold)
                        }
                        .foregroundStyle(Color.orange)
                        .padding(.horizontal, 6).padding(.vertical, 2)
                        .background(Color.orange.opacity(0.14), in: Capsule())
                    }
                    if isHot {
                        Text("热门")
                            .scaledFont(10, weight: .bold)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 6).padding(.vertical, 2)
                            .background(Color.hupuRed, in: Capsule())
                    }
                    Spacer()
                    if comment.lightCount > 0 {
                        Label("\(comment.lightCount)",
                              systemImage: "hand.thumbsup.fill")
                            .scaledFont(12)
                            .foregroundStyle(Color.hupuRed.opacity(0.85))
                    }
                }
                Text(comment.content)
                    .scaledFont(15)
                    .lineSpacing(3)
                    .textSelection(.enabled)
                HStack(spacing: 10) {
                    if !comment.date.isEmpty { Text(comment.date) }
                    if !comment.ipLocation.isEmpty { Text(comment.ipLocation) }
                }
                .scaledFont(12)
                .foregroundStyle(.secondary)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .feedCardStyle(alternate: alternate)
    }

    // MARK: 底部发表评论栏

    private var commentPlaceholder: String {
        if store.detail?.canComment == false { return "该对象暂不可评论" }
        return store.isLoggedIn ? "写下你的评价…" : "登录后可评论"
    }

    private var commentBar: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let notice = store.notice {
                Text(notice)
                    .scaledFont(12)
                    .foregroundStyle(Color.hupuRed)
            }
            HStack(alignment: .center, spacing: 10) {
                EmojiPickerButton(text: $store.draft)
                TextField(commentPlaceholder,
                          text: $store.draft, axis: .vertical)
                    .textFieldStyle(.roundedBorder)
                    .lineLimit(1...4)
                    .disabled(store.detail?.canComment == false
                              || store.publishing)
                    .onSubmit { Task { await store.publish() } }
                Button(store.publishing ? "发布中…" : "发布") {
                    Task { await store.publish() }
                }
                .buttonStyle(.borderedProminent)
                .tint(.hupuRed)
                .disabled(store.publishing
                          || store.detail?.canComment == false
                          || store.draft.trimmingCharacters(
                              in: .whitespacesAndNewlines).isEmpty)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(.bar)
        .overlay(alignment: .top) { Divider() }
    }
}
