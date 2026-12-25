//
//  TeamZoneView.swift
//  HupuXMac
//
//  球队专区（NBA 30 队 / CBA 20 队）：头部战绩、资讯、赛程、球员、
//  球队数据、薪资、队史（对应 iOS TeamZoneViews，Mac 版用分段标签 +
//  表格排版；数据走 TeamZoneService，与 iOS 同源）。
//

import Shared
import Combine
import SwiftUI

@MainActor
final class TeamZoneStore: ObservableObject {
    @Published var data: TeamEntryData?
    @Published var loading = false
    @Published var errorMessage: String?

    let topicId: Int32
    let teamName: String

    init(topicId: Int32, teamName: String) {
        self.topicId = topicId
        self.teamName = teamName
    }

    func load(refresh: Bool = false) async {
        guard !loading else { return }
        loading = true
        errorMessage = nil
        defer { loading = false }
        do {
            data = try await TeamZoneService.shared.fetch(
                topicId: topicId, forceRefresh: refresh)
            if data == nil { errorMessage = "该专区暂无球队数据" }
        } catch {
            if data == nil { errorMessage = error.localizedDescription }
        }
    }
}

struct TeamZoneView: View {
    @StateObject private var store: TeamZoneStore
    @State private var tab: Tab = .news
    /// 球员详情弹窗（带关闭按钮）
    @State private var selectedPlayer: PlayerRoute?
    /// 无现成详情页的数据（教练/荣誉/纪录/指标等）弹窗展示详情，不留死文本
    @State private var detailSheet: TeamDetailSheet?

    enum Tab: String, CaseIterable, Identifiable {
        case news = "资讯"
        case schedule = "赛程"
        case players = "球员"
        case stats = "数据"
        case salary = "薪资"
        case history = "队史"
        var id: String { rawValue }
    }

    init(topicId: Int32, teamName: String) {
        _store = StateObject(wrappedValue: TeamZoneStore(
            topicId: topicId, teamName: teamName))
    }

    var body: some View {
        VStack(spacing: 0) {
        DetailTopBar(title: store.data?.header.fullName ?? "球队专区")
        Group {
            if store.loading && store.data == nil {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if let error = store.errorMessage, store.data == nil {
                VStack(spacing: 12) {
                    Text(error).foregroundStyle(.secondary)
                    Button("重试") { Task { await store.load(refresh: true) } }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if let data = store.data {
                VStack(spacing: 0) {
                    header(data)
                    HStack {
                        Spacer()
                        Button { Task { await store.load(refresh: true) } } label: {
                            Image(systemName: "arrow.clockwise")
                        }
                        .buttonStyle(.plain)
                        .keyboardShortcut("r", modifiers: .command)
                        .help("刷新 (⌘R)")
                    }
                    .padding(.horizontal, 16).padding(.vertical, 6)
                    Divider()
                    Picker("", selection: $tab) {
                        ForEach(Tab.allCases) { item in
                            Text(item.rawValue).tag(item)
                        }
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                    .frame(maxWidth: 520)
                    .padding(.vertical, 10)
                    Divider()
                    tabContent(data)
                }
            } else {
                LoadingErrorView()
            }
        }
        }
        .task { if store.data == nil { await store.load() } }
        .sheet(item: $selectedPlayer) { route in
            NavigationStack {
                PlayerDetailView(route: route, showsBackButton: false) {
                    selectedPlayer = nil
                }
            }
            .frame(minWidth: 760, minHeight: 560)
        }
        .sheet(item: $detailSheet) { sheet in
            TeamDetailSheetView(sheet: sheet) { detailSheet = nil }
        }
    }

    /// 有真实 playerId（纯数字）进球员详情；否则弹窗展示已有数据。
    private func openPlayer(id: String, name: String, data: TeamEntryData,
                            fallbackLines: [(String, String)]) {
        let trimmed = id.trimmingCharacters(in: .whitespaces)
        if !trimmed.isEmpty, trimmed.allSatisfy({ $0.isNumber }) {
            selectedPlayer = PlayerRoute(playerId: trimmed, name: name,
                                         league: data.league,
                                         teamName: data.header.fullName)
        } else {
            detailSheet = TeamDetailSheet(title: name,
                                          subtitle: data.header.fullName,
                                          lines: fallbackLines)
        }
    }

    private func openDetail(title: String, subtitle: String = "",
                            lines: [(String, String)]) {
        detailSheet = TeamDetailSheet(title: title, subtitle: subtitle,
                                      lines: lines.filter { !$0.1.isEmpty })
    }

    // MARK: - 头部

    private func header(_ data: TeamEntryData) -> some View {
        let info = data.header
        return HStack(spacing: 16) {
            AsyncImage(url: URL(string: info.logoLink)) { phase in
                if let image = phase.image {
                    image.resizable().scaledToFit()
                } else {
                    Color.secondary.opacity(0.12)
                }
            }
            .frame(width: 72, height: 72)

            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 10) {
                    Text(info.fullName).scaledFont(17, weight: .bold)
                    if !info.enName.isEmpty {
                        Text(info.enName).foregroundStyle(.secondary)
                    }
                }
                HStack(spacing: 14) {
                    if info.hasStandingRecord {
                        Button { tab = .stats } label: {
                            Text(info.rankDisplayText)
                                .fontWeight(.semibold)
                                .foregroundStyle(Color.hupuRed)
                        }
                        .buttonStyle(.plain)
                        .help("查看球队数据")
                        if let wins = info.wins, let losses = info.losses {
                            Text("\(wins) 胜 \(losses) 负")
                        }
                        if let homeWins = info.homeWins, let homeLosses = info.homeLosses {
                            Text("主场 \(homeWins)-\(homeLosses)")
                        }
                        if let awayWins = info.awayWins, let awayLosses = info.awayLosses {
                            Text("客场 \(awayWins)-\(awayLosses)")
                        }
                    }
                    if !info.arena.isEmpty { Text(info.arena) }
                    if info.followedUserNum > 0 {
                        Text("关注 \(info.followedUserNum)")
                    }
                }
                .scaledFont(12)
                .foregroundStyle(.secondary)
                if let anchor = data.anchorMatch {
                    NavigationLink {
                        MatchDetailView(match: anchor.toMatchItem())
                    } label: {
                        HStack(spacing: 4) {
                            matchLine(anchor)
                            Image(systemName: "chevron.right")
                                .scaledFont(10, weight: .bold)
                                .foregroundStyle(.secondary)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .scaledFont(12)
                    .help("查看比赛详情")
                }
            }
            Spacer()
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 14)
    }

    private func matchLine(_ match: TeamScheduleMatch) -> some View {
        HStack(spacing: 8) {
            Text(match.headerTimeText).foregroundStyle(.secondary)
            Text("\(match.awayTeamName) @ \(match.homeTeamName)")
            if !match.isUpcoming {
                Text("\(match.awayScore) : \(match.homeScore)")
                    .fontWeight(.bold)
                    .monospacedDigit()
            }
            Text(match.isLive ? match.liveStatusText : match.matchStatusChinese)
                .foregroundStyle(match.isLive ? Color.red : Color.secondary)
        }
    }

    // MARK: - 标签内容

    @ViewBuilder
    private func tabContent(_ data: TeamEntryData) -> some View {
        switch tab {
        case .news: newsTab(data)
        case .schedule: scheduleTab(data)
        case .players: playersTab(data)
        case .stats: statsTab(data)
        case .salary: salaryTab(data)
        case .history: historyTab(data)
        }
    }

    private func emptyState(_ text: String) -> some View {
        Text(text)
            .foregroundStyle(.secondary)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func newsTab(_ data: TeamEntryData) -> some View {
        Group {
            if data.news.isEmpty {
                emptyState("暂无资讯")
            } else {
                List {
                    ForEach(Array(data.news.enumerated()), id: \.element.id) { index, item in
                    NavigationLink { PostDetailView(tid: item.tid) } label: {
                        HStack(spacing: 12) {
                            AsyncImage(url: URL(string: item.img)) { phase in
                                if let image = phase.image {
                                    image.resizable().scaledToFill()
                                } else {
                                    Color.secondary.opacity(0.12)
                                }
                            }
                            .frame(width: 96, height: 64)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                            VStack(alignment: .leading, spacing: 7) {
                                Text(item.title)
                                    .scaledFont(15, weight: .semibold)
                                    .lineSpacing(2)
                                    .lineLimit(2)
                                HStack(spacing: 12) {
                                    if !item.publishTime.isEmpty {
                                        Text(item.publishTime)
                                    }
                                    Text("回复 \(item.replies)")
                                    if item.lights > 0 { Text("亮了 \(item.lights)") }
                                }
                                .scaledFont(12)
                                .foregroundStyle(.secondary)
                            }
                            Spacer(minLength: 0)
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .feedCardStyle(alternate: index % 2 == 1)
                        .contentShape(Rectangle())
                    }
                    .feedListRow()
                    }
                }
                .listStyle(.inset)
                .refreshable { await store.load(refresh: true) }
            }
        }
    }

    private func scheduleTab(_ data: TeamEntryData) -> some View {
        let grouped = Dictionary(grouping: data.matches, by: \.monthKey)
        let months = grouped.keys.sorted()
        return Group {
            if data.matches.isEmpty {
                emptyState("暂无赛程")
            } else {
                List {
                    ForEach(months, id: \.self) { month in
                        Section(month) {
                            ForEach(grouped[month] ?? []) { match in
                                NavigationLink {
                                    MatchDetailView(match: match.toMatchItem())
                                } label: {
                                    scheduleRow(match, teamId: data.teamId)
                                }
                            }
                        }
                    }
                }
                .listStyle(.inset)
                .refreshable { await store.load(refresh: true) }
            }
        }
    }

    private func scheduleRow(_ match: TeamScheduleMatch, teamId: String) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(match.shortDateText).scaledFont(12, weight: .medium)
                Text(match.timeOnlyText)
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
            }
            .frame(width: 76, alignment: .leading)

            teamCell(name: match.awayTeamName, logo: match.awayTeamLogo,
                     highlight: match.awayTeamId == teamId)
            Text(match.isUpcoming ? "vs" : "\(match.awayScore) : \(match.homeScore)")
                .scaledFont(13, weight: .bold)
                .monospacedDigit()
                .frame(width: 76)
            teamCell(name: match.homeTeamName, logo: match.homeTeamLogo,
                     highlight: match.homeTeamId == teamId)

            Spacer()
            VStack(alignment: .trailing, spacing: 2) {
                Text(match.isLive ? match.liveStatusText : match.matchStatusChinese)
                    .scaledFont(12)
                    .foregroundStyle(match.isLive ? Color.red : Color.secondary)
                if !match.competitionStageDesc.isEmpty {
                    Text(match.competitionStageDesc)
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                }
            }
        }
        .padding(.vertical, 3)
    }

    private func teamCell(name: String, logo: String, highlight: Bool) -> some View {
        HStack(spacing: 6) {
            AsyncImage(url: URL(string: logo)) { phase in
                if let image = phase.image {
                    image.resizable().scaledToFit()
                } else {
                    Color.secondary.opacity(0.12)
                }
            }
            .frame(width: 26, height: 26)
            Text(name)
                .fontWeight(highlight ? .bold : .regular)
                .lineLimit(1)
        }
        .frame(width: 150, alignment: .leading)
    }

    private func playersTab(_ data: TeamEntryData) -> some View {
        let players = data.players.sorted { $0.ptsDouble > $1.ptsDouble }
        return Group {
            if players.isEmpty && data.managers.isEmpty {
                emptyState("暂无球员数据")
            } else {
                ScrollView {
                    VStack(alignment: .leading, spacing: 18) {
                        if !data.managers.isEmpty {
                            VStack(alignment: .leading, spacing: 8) {
                                Text("教练组").scaledFont(13, weight: .semibold)
                                HStack(spacing: 18) {
                                    ForEach(data.managers) { manager in
                                        Button {
                                            openDetail(
                                                title: manager.name,
                                                subtitle: data.header.fullName,
                                                lines: [
                                                    ("职务", manager.categoryName),
                                                    ("英文名", manager.engName),
                                                    ("球队", data.header.fullName)
                                                ])
                                        } label: {
                                        VStack(spacing: 4) {
                                            AsyncImage(url: URL(string: manager.photo)) { phase in
                                                if let image = phase.image {
                                                    image.resizable().scaledToFill()
                                                } else {
                                                    Color.secondary.opacity(0.12)
                                                }
                                            }
                                            .frame(width: 52, height: 52)
                                            .clipShape(Circle())
                                            Text(manager.name).scaledFont(12, weight: .medium)
                                            Text(manager.categoryName)
                                                .scaledFont(11)
                                                .foregroundStyle(.secondary)
                                        }
                                        .contentShape(Rectangle())
                                        }
                                        .buttonStyle(.plain)
                                        .help("查看教练详情")
                                    }
                                }
                            }
                        }
                        VStack(alignment: .leading, spacing: 8) {
                            Text("球员场均数据").scaledFont(13, weight: .semibold)
                            Grid(alignment: .leading, horizontalSpacing: 14, verticalSpacing: 7) {
                                GridRow {
                                    headerCell("球员"); headerCell("号码"); headerCell("位置")
                                    headerCell("首发"); headerCell("时间"); headerCell("得分")
                                    headerCell("篮板"); headerCell("助攻"); headerCell("投篮%")
                                    headerCell("三分%"); headerCell("罚球%"); headerCell("抢断")
                                    headerCell("盖帽"); headerCell("失误")
                                }
                                ForEach(players) { player in
                                    GridRow {
                                        HStack(spacing: 6) {
                                            Button {
                                                openPlayer(
                                                    id: player.id, name: player.name,
                                                    data: data,
                                                    fallbackLines: [
                                                        ("号码", player.number),
                                                        ("位置", player.position),
                                                        ("场均得分", player.pts),
                                                        ("场均篮板", player.reb),
                                                        ("场均助攻", player.ast),
                                                        ("球队", data.header.fullName)
                                                    ])
                                            } label: {
                                                HStack(spacing: 6) {
                                                    AsyncImage(url: URL(string: player.avatar)) { phase in
                                                        if let image = phase.image {
                                                            image.resizable().scaledToFill()
                                                        } else {
                                                            Color.secondary.opacity(0.12)
                                                        }
                                                    }
                                                    .frame(width: 26, height: 26)
                                                    .clipShape(Circle())
                                                    Text(player.name)
                                                        .fontWeight(.medium)
                                                        .foregroundStyle(Color.hupuRed)
                                                        .lineLimit(1)
                                                }
                                                .contentShape(Rectangle())
                                            }
                                            .buttonStyle(.plain)
                                            .help("查看球员详情")
                                            if player.isInjured {
                                                Text("伤")
                                                    .scaledFont(10)
                                                    .foregroundStyle(.white)
                                                    .padding(.horizontal, 4).padding(.vertical, 1)
                                                    .background(Color.red, in: Capsule())
                                            }
                                        }
                                        .frame(width: 150, alignment: .leading)
                                        valueCell(player.number); valueCell(player.position)
                                        valueCell(player.gamesPlayedStart); valueCell(player.minutes)
                                        valueCell(player.pts, bold: true); valueCell(player.reb)
                                        valueCell(player.ast); valueCell(player.fgp)
                                        valueCell(player.tpp); valueCell(player.ftp)
                                        valueCell(player.stl); valueCell(player.blk)
                                        valueCell(player.turnover)
                                    }
                                }
                            }
                            .scaledFont(12)
                        }
                    }
                    .padding(20)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .refreshable { await store.load(refresh: true) }
            }
        }
    }

    private func headerCell(_ text: String) -> some View {
        Text(text).scaledFont(11, weight: .semibold).foregroundStyle(.secondary)
    }

    private func valueCell(_ text: String, bold: Bool = false) -> some View {
        Text(text.isEmpty ? "-" : text)
            .fontWeight(bold ? .bold : .regular)
            .monospacedDigit()
    }

    private func statsTab(_ data: TeamEntryData) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                if !data.currentSeason.isEmpty {
                    Text("\(data.currentSeason) 赛季").scaledFont(13, weight: .semibold)
                }
                metricSection(title: "常规赛球队数据", metrics: data.regularStats)
                metricSection(title: "季后赛球队数据", metrics: data.playoffStats)
                matrixSection(title: "队史场均（常规赛）", rows: data.historyAvgRegular)
                matrixSection(title: "队史场均（季后赛）", rows: data.historyAvgPlayoff)
                matrixSection(title: "队史总计（常规赛）", rows: data.historySumRegular)
                matrixSection(title: "队史总计（季后赛）", rows: data.historySumPlayoff)
                if data.regularStats.isEmpty && data.playoffStats.isEmpty {
                    Text("暂无球队数据").foregroundStyle(.secondary)
                }
            }
            .padding(20)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .refreshable { await store.load(refresh: true) }
    }

    @ViewBuilder
    private func metricSection(title: String, metrics: [TeamStatMetric]) -> some View {
        if !metrics.isEmpty {
            let categories = Dictionary(grouping: metrics, by: \.category)
            VStack(alignment: .leading, spacing: 12) {
                Text(title).scaledFont(13, weight: .semibold)
                ForEach(categories.keys.sorted(), id: \.self) { category in
                    VStack(alignment: .leading, spacing: 6) {
                        Text(category).scaledFont(12, weight: .semibold)
                        LazyVGrid(
                            columns: [GridItem(.adaptive(minimum: 170), spacing: 10)],
                            alignment: .leading, spacing: 10
                        ) {
                            ForEach(categories[category] ?? []) { metric in
                                Button {
                                    openDetail(
                                        title: metric.cnName,
                                        subtitle: category,
                                        lines: [
                                            ("球队数值", metric.quota),
                                            ("联盟排名", metric.rank > 0 ? "第 \(metric.rank)" : ""),
                                            ("联盟平均", metric.leagueAvgValue),
                                            ("联盟最高", metric.leagueMaxValue)
                                        ])
                                } label: {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(metric.cnName)
                                        .scaledFont(11)
                                        .foregroundStyle(.secondary)
                                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                                        Text(metric.quota)
                                            .scaledFont(15, weight: .bold)
                                            .monospacedDigit()
                                        if metric.rank > 0 {
                                            Text("联盟第 \(metric.rank)")
                                                .scaledFont(11)
                                                .foregroundStyle(metric.rank <= 5 ? Color.red : Color.secondary)
                                        }
                                    }
                                    if !metric.leagueAvgValue.isEmpty {
                                        Text("联盟平均 \(metric.leagueAvgValue)")
                                            .scaledFont(10)
                                            .foregroundStyle(.secondary)
                                    }
                                }
                                .padding(10)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(Color.secondary.opacity(0.06))
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                                .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                .help("查看指标详情")
                            }
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func matrixSection(title: String, rows: [[String]]) -> some View {
        if rows.count > 1 {
            VStack(alignment: .leading, spacing: 8) {
                Text(title).scaledFont(13, weight: .semibold)
                ScrollView(.horizontal) {
                    Grid(alignment: .leading, horizontalSpacing: 14, verticalSpacing: 6) {
                        ForEach(Array(rows.enumerated()), id: \.offset) { index, row in
                            GridRow {
                                ForEach(Array(row.enumerated()), id: \.offset) { column, cell in
                                    if index == 0 {
                                        Text(cell)
                                            .font(.caption.weight(.semibold))
                                            .foregroundStyle(Color.secondary)
                                            .lineLimit(1)
                                    } else {
                                        Button {
                                            let heads = rows.first ?? []
                                            openDetail(
                                                title: row.first ?? title,
                                                subtitle: title,
                                                lines: row.enumerated().map { i, value in
                                                    (i < heads.count ? heads[i] : "数据", value)
                                                })
                                        } label: {
                                            Text(cell)
                                                .font(.callout)
                                                .foregroundStyle(column == 0
                                                                 ? Color.hupuRed
                                                                 : Color.primary)
                                                .monospacedDigit()
                                                .lineLimit(1)
                                                .contentShape(Rectangle())
                                        }
                                        .buttonStyle(.plain)
                                        .help("查看该赛季详情")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private func salaryTab(_ data: TeamEntryData) -> some View {
        Group {
            if !data.salary.hasContent {
                emptyState("暂无薪资数据")
            } else {
                ScrollView {
                    VStack(alignment: .leading, spacing: 18) {
                        if !data.salary.plates.isEmpty {
                            LazyVGrid(
                                columns: [GridItem(.adaptive(minimum: 220), spacing: 10)],
                                alignment: .leading, spacing: 10
                            ) {
                                ForEach(data.salary.plates) { plate in
                                    Button {
                                        openDetail(
                                            title: plate.title,
                                            subtitle: data.header.fullName,
                                            lines: [("数值", plate.value),
                                                    ("联盟排名", plate.allianceRankingNum.map { "第 \($0)" } ?? "")]
                                                + plate.details.map { ($0.name, $0.value) })
                                    } label: {
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(plate.title)
                                            .scaledFont(11)
                                            .foregroundStyle(.secondary)
                                        HStack(alignment: .firstTextBaseline, spacing: 6) {
                                            Text(plate.value).scaledFont(15, weight: .bold)
                                            if let rank = plate.allianceRankingNum, rank > 0 {
                                                Text("联盟第 \(rank)")
                                                    .scaledFont(11)
                                                    .foregroundStyle(.secondary)
                                            }
                                        }
                                        ForEach(Array(plate.details.enumerated()), id: \.offset) { _, detail in
                                            HStack {
                                                Text(detail.name).foregroundStyle(.secondary)
                                                Spacer()
                                                Text(detail.value).monospacedDigit()
                                            }
                                            .scaledFont(11)
                                        }
                                    }
                                    .padding(12)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .background(Color.secondary.opacity(0.06))
                                    .clipShape(RoundedRectangle(cornerRadius: 8))
                                    .contentShape(Rectangle())
                                    }
                                    .buttonStyle(.plain)
                                    .help("查看薪资详情")
                                }
                            }
                        }
                        if !data.salary.items.isEmpty {
                            VStack(alignment: .leading, spacing: 8) {
                                Text("球员薪资").scaledFont(13, weight: .semibold)
                                ScrollView(.horizontal) {
                                    Grid(alignment: .leading, horizontalSpacing: 14, verticalSpacing: 7) {
                                        GridRow {
                                            headerCell("球员"); headerCell("年龄")
                                            ForEach(Array(data.salary.seasonHeads.enumerated()), id: \.offset) { _, head in
                                                headerCell(head)
                                            }
                                        }
                                        ForEach(data.salary.items) { player in
                                            GridRow {
                                                Button {
                                                    let heads = data.salary.seasonHeads
                                                    openPlayer(
                                                        id: player.id,
                                                        name: player.playerName,
                                                        data: data,
                                                        fallbackLines:
                                                            [("年龄", player.age)]
                                                            + player.seasonSalaries.enumerated().map { i, cell in
                                                                (i < heads.count ? heads[i] : "赛季",
                                                                 cell.salaryOption.isEmpty
                                                                    ? cell.seasonSalary
                                                                    : "\(cell.seasonSalary)（\(cell.salaryOption)）")
                                                            })
                                                } label: {
                                                    HStack(spacing: 6) {
                                                        AsyncImage(url: URL(string: player.avatarUrl)) { phase in
                                                            if let image = phase.image {
                                                                image.resizable().scaledToFill()
                                                            } else {
                                                                Color.secondary.opacity(0.12)
                                                            }
                                                        }
                                                        .frame(width: 26, height: 26)
                                                        .clipShape(Circle())
                                                        Text(player.playerName)
                                                            .fontWeight(.medium)
                                                            .foregroundStyle(Color.hupuRed)
                                                            .lineLimit(1)
                                                    }
                                                    .contentShape(Rectangle())
                                                }
                                                .buttonStyle(.plain)
                                                .help("查看球员详情")
                                                .frame(width: 150, alignment: .leading)
                                                valueCell(player.age)
                                                ForEach(Array(player.seasonSalaries.enumerated()), id: \.offset) { _, cell in
                                                    VStack(alignment: .leading, spacing: 1) {
                                                        Text(cell.seasonSalary).monospacedDigit()
                                                        if !cell.salaryOption.isEmpty {
                                                            Text(cell.salaryOption)
                                                                .scaledFont(10)
                                                                .foregroundStyle(.secondary)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    .scaledFont(12)
                                }
                            }
                        }
                        if !data.salary.lastModifyDate.isEmpty {
                            Text("更新于 \(data.salary.lastModifyDate)")
                                .scaledFont(11)
                                .foregroundStyle(.secondary)
                        }
                    }
                    .padding(20)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .refreshable { await store.load(refresh: true) }
            }
        }
    }

    private func historyTab(_ data: TeamEntryData) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                recordSection(title: "队史纪录（常规赛）", records: data.recordsRegular, data: data)
                recordSection(title: "队史纪录（季后赛）", records: data.recordsPlayoff, data: data)
                if !data.honors.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("球队荣誉").scaledFont(13, weight: .semibold)
                        ForEach(data.honors) { honor in
                            Button {
                                openDetail(
                                    title: honor.title,
                                    subtitle: data.header.fullName,
                                    lines: honor.seasons.enumerated().map {
                                        ("第 \($0.offset + 1) 次", $0.element)
                                    })
                            } label: {
                            HStack(alignment: .top, spacing: 10) {
                                Text(honor.title)
                                    .fontWeight(.medium)
                                    .frame(width: 160, alignment: .leading)
                                Text(honor.seasons.joined(separator: "、"))
                                    .foregroundStyle(.secondary)
                                Spacer(minLength: 0)
                                Image(systemName: "chevron.right")
                                    .scaledFont(11, weight: .semibold)
                                    .foregroundStyle(.secondary)
                            }
                            .scaledFont(12)
                            .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .help("查看荣誉详情")
                        }
                    }
                }
                if !data.retiredPlayers.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("退役球衣").scaledFont(13, weight: .semibold)
                        Grid(alignment: .leading, horizontalSpacing: 16, verticalSpacing: 7) {
                            GridRow {
                                headerCell("号码"); headerCell("球员"); headerCell("位置")
                                headerCell("效力时间"); headerCell("退役时间")
                            }
                            ForEach(data.retiredPlayers) { player in
                                GridRow {
                                    valueCell(player.shirtNumber, bold: true)
                                    Button {
                                        openPlayer(
                                            id: player.id, name: player.playerName,
                                            data: data,
                                            fallbackLines: [
                                                ("号码", player.shirtNumber),
                                                ("位置", player.position),
                                                ("效力时间", player.careerTime),
                                                ("退役时间", player.retiredTime),
                                                ("球队", data.header.fullName)
                                            ])
                                    } label: {
                                        Text(player.playerName)
                                            .fontWeight(.medium)
                                            .foregroundStyle(Color.hupuRed)
                                            .contentShape(Rectangle())
                                    }
                                    .buttonStyle(.plain)
                                    .help("查看球员详情")
                                    valueCell(player.position)
                                    valueCell(player.careerTime)
                                    valueCell(player.retiredTime)
                                }
                            }
                        }
                        .scaledFont(12)
                    }
                }
                if data.recordsRegular.isEmpty && data.honors.isEmpty
                    && data.retiredPlayers.isEmpty {
                    Text("暂无队史资料").foregroundStyle(.secondary)
                }
            }
            .padding(20)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .refreshable { await store.load(refresh: true) }
    }

    @ViewBuilder
    private func recordSection(title: String, records: [TeamRecordItem],
                               data: TeamEntryData) -> some View {
        if !records.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                Text(title).scaledFont(13, weight: .semibold)
                LazyVGrid(
                    columns: [GridItem(.adaptive(minimum: 240), spacing: 10)],
                    alignment: .leading, spacing: 10
                ) {
                    ForEach(records) { record in
                        Button {
                            let rosterId = data.players
                                .first { $0.name == record.playerName }?.id ?? ""
                            openPlayer(
                                id: rosterId, name: record.playerName,
                                data: data,
                                fallbackLines: [
                                    ("纪录", record.chineseName),
                                    ("数值", record.value),
                                    ("球队", data.header.fullName)
                                ])
                        } label: {
                        HStack(spacing: 10) {
                            AsyncImage(url: URL(string: record.photo)) { phase in
                                if let image = phase.image {
                                    image.resizable().scaledToFill()
                                } else {
                                    Color.secondary.opacity(0.12)
                                }
                            }
                            .frame(width: 42, height: 42)
                            .clipShape(Circle())
                            VStack(alignment: .leading, spacing: 2) {
                                Text(record.chineseName)
                                    .scaledFont(11)
                                    .foregroundStyle(.secondary)
                                HStack(spacing: 6) {
                                    Text(record.playerName).fontWeight(.medium)
                                    Text(record.value)
                                        .fontWeight(.bold)
                                        .foregroundStyle(Color.red)
                                        .monospacedDigit()
                                }
                                .scaledFont(12)
                            }
                            Spacer(minLength: 0)
                        }
                        .padding(10)
                        .background(Color.secondary.opacity(0.06))
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                        .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .help("查看球员详情")
                    }
                }
            }
        }
    }
}

/// 球队页无现成详情页数据的通用详情弹窗载荷。
struct TeamDetailSheet: Identifiable {
    let title: String
    var subtitle: String = ""
    let lines: [(String, String)]
    var id: String {
        title + "|" + subtitle + "|" + lines.map { $0.0 + "=" + $0.1 }
            .joined(separator: ";")
    }
}

struct TeamDetailSheetView: View {
    let sheet: TeamDetailSheet
    var onClose: () -> Void

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                HStack(spacing: 10) {
                    Text(sheet.title)
                        .scaledFont(14, weight: .semibold)
                        .lineLimit(1)
                    Spacer()
                    Button("关闭", action: onClose)
                        .keyboardShortcut(.cancelAction)
                }
                .padding(.horizontal, 14)
                .topBarRow()
                Divider()
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if !sheet.subtitle.isEmpty {
                        Text(sheet.subtitle)
                            .scaledFont(13)
                            .foregroundStyle(.secondary)
                            .padding(.bottom, 12)
                    }
                    ForEach(Array(sheet.lines.enumerated()), id: \.offset) { index, line in
                        HStack(alignment: .top, spacing: 16) {
                            Text(line.0)
                                .scaledFont(13)
                                .foregroundStyle(.secondary)
                                .frame(width: 110, alignment: .leading)
                            Text(line.1)
                                .scaledFont(14, weight: .medium)
                                .textSelection(.enabled)
                            Spacer(minLength: 0)
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 11)
                        .feedCardStyle(alternate: index % 2 == 1)
                        .padding(.bottom, 8)
                    }
                    if sheet.lines.isEmpty {
                        Text("暂无更多详情")
                            .foregroundStyle(.secondary)
                    }
                }
                .padding(20)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            }
        }
        .frame(minWidth: 480, minHeight: 420)
    }
}
