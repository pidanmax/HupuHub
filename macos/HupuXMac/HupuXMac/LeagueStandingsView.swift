//
//  LeagueStandingsView.swift
//  HupuXMac
//
//  联赛榜单：积分榜/战绩榜/战力榜/世界排名 + 球员单项榜
//  （对应 iOS LeagueViews / LeagueStatsView，数据走 LeagueFeeds，
//  CUBAL/王者荣耀用虎扑赛果现算，与 iOS LeagueTables 同逻辑）。
//

import Shared
import Combine
import SwiftUI

@MainActor
final class LeagueStandingsStore: ObservableObject {
    @Published var league: SportsLeague
    @Published var standings: Standings?
    @Published var playerCategories: [LeaguePlayerCategory] = []
    @Published var loading = false
    @Published var errorMessage: String?

    /// 切联赛/刷新递增作废在途请求；loading 中再请求则 pending 重拉
    private var generation = 0
    private var pendingReload: Bool?

    init(league: SportsLeague = .nba) {
        self.league = league
    }

    func load(refresh: Bool = false) async {
        generation += 1
        guard !loading else {
            pendingReload = (pendingReload ?? false) || refresh
            return
        }
        loading = true
        defer { loading = false }
        var currentRefresh = refresh
        repeat {
            pendingReload = nil
            let gen = generation
            let target = league
            errorMessage = nil
            do {
                let table = try await Self.loadTable(
                    target, refresh: currentRefresh)
                if gen == generation, league == target {
                    standings = table
                }
            } catch {
                if gen == generation, league == target {
                    standings = nil
                    errorMessage = error.localizedDescription
                }
            }
            // 球员榜独立加载，失败不影响积分榜；旧联赛结果不回填
            if gen == generation, league == target {
                let categories = (try? await LeagueFeeds.shared
                    .players(for: target, refresh: currentRefresh)) ?? []
                if gen == generation, league == target {
                    playerCategories = categories
                }
            }
            currentRefresh = pendingReload ?? false
        } while pendingReload != nil
    }

    private static func loadTable(
        _ league: SportsLeague, refresh: Bool
    ) async throws -> Standings {
        switch league {
        case .cuba, .kog:
            let tag: MatchTag = league == .cuba ? .cuba : .kog
            let schedule = try await Deps.shared.matchScraper.fetchSchedule(tag: tag)
            let games = schedule.days.flatMap(\.matches).compactMap { match -> LeagueResults.Game? in
                guard match.isFinished, match.sides.count == 2 else { return nil }
                let a = match.sides[0]
                let b = match.sides[1]
                guard let x = Int(a.score), let y = Int(b.score), x != y,
                      !a.name.isEmpty, !b.name.isEmpty else { return nil }
                return LeagueResults.Game(
                    stage: match.competition,
                    year: String(match.matchDate.prefix(4)),
                    a: .init(name: a.name, logo: a.logo, score: x),
                    b: .init(name: b.name, logo: b.logo, score: y))
            }
            return try league == .cuba
                ? LeagueResults.college(games) : LeagueResults.kpl(games)
        default:
            return try await LeagueFeeds.shared.standings(for: league, refresh: refresh)
        }
    }
}

struct LeagueStandingsView: View {
    @StateObject private var store: LeagueStandingsStore
    @State private var groupIndex = 0
    @State private var tab: Tab = .table

    enum Tab: String, CaseIterable, Identifiable {
        case table = "榜单"
        case players = "球员榜"
        var id: String { rawValue }
    }

    init(league: SportsLeague = .nba) {
        _store = StateObject(wrappedValue: LeagueStandingsStore(league: league))
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                SmallBackButton()
                Picker("联赛", selection: $store.league) {
                    ForEach(SportsLeague.allCases) { league in
                        Text(league.label).tag(league)
                    }
                }
                .pickerStyle(.menu)
                .frame(width: 200)

                Picker("", selection: $tab) {
                    ForEach(Tab.allCases) { item in
                        Text(item.rawValue).tag(item)
                    }
                }
                .pickerStyle(.segmented)
                .labelsHidden()
                .frame(width: 200)

                Spacer()
                if store.loading { ProgressView().controlSize(.small) }
                Button { Task { await store.load(refresh: true) } } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .buttonStyle(.plain)
                .keyboardShortcut("r", modifiers: .command)
                .help("刷新 (⌘R)")
            }
            .padding(.horizontal, 12)
            .topBarRow()
            Divider()

            switch tab {
            case .table: tableContent
            case .players: playersContent
            }
        }
        .task { if store.standings == nil { await store.load() } }
        .onChange(of: store.league) { _, _ in
            groupIndex = 0
            store.standings = nil
            store.playerCategories = []
            Task { await store.load() }
        }
    }

    // MARK: - 积分榜

    @ViewBuilder
    private var tableContent: some View {
        if store.loading && store.standings == nil {
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if let error = store.errorMessage, store.standings == nil {
            VStack(spacing: 12) {
                Text(error).foregroundStyle(.secondary)
                Button("重试") { Task { await store.load(refresh: true) } }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if let standings = store.standings,
                  standings.groups.indices.contains(groupIndex) {
            let group = standings.groups[groupIndex]
            VStack(spacing: 0) {
                HStack(spacing: 12) {
                    if standings.groups.count > 1 {
                        Picker("", selection: $groupIndex) {
                            ForEach(Array(standings.groups.enumerated()), id: \.offset) { index, item in
                                Text(item.title).tag(index)
                            }
                        }
                        .pickerStyle(.segmented)
                        .labelsHidden()
                    } else if !group.title.isEmpty {
                        Text(group.title).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Text(standings.source)
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 8)

                List {
                    Section {
                        ForEach(Array(group.rows.enumerated()), id: \.offset) { _, row in
                            standingRow(row, columns: group.columns)
                        }
                    } header: {
                        standingHeader(columns: group.columns)
                    }
                }
                .listStyle(.inset)
                .refreshable { await store.load(refresh: true) }
            }
        } else {
            Text("暂无榜单数据")
                .foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private func standingHeader(columns: [String]) -> some View {
        HStack(spacing: 10) {
            Text("#").frame(width: 36, alignment: .leading)
            Text(store.league == .tennis ? "球员" : "球队")
                .frame(width: 210, alignment: .leading)
            ForEach(Array(columns.enumerated()), id: \.offset) { _, column in
                Text(column)
                    .frame(width: 72, alignment: .trailing)
            }
            Spacer(minLength: 0)
        }
        .scaledFont(11, weight: .semibold)
    }

    @ViewBuilder
    private func standingRow(_ row: StandingRow, columns: [String]) -> some View {
        let line = HStack(spacing: 10) {
            Text(row.rank)
                .scaledFont(13, weight: .bold)
                .monospacedDigit()
                .foregroundStyle((Int(row.rank) ?? 99) <= 3 ? Color.red : Color.secondary)
                .frame(width: 36, alignment: .leading)
            HStack(spacing: 8) {
                AsyncImage(url: URL(string: row.logo)) { phase in
                    if let image = phase.image {
                        image.resizable().scaledToFit()
                    } else {
                        Color.secondary.opacity(0.12)
                    }
                }
                .frame(width: 26, height: 26)
                Text(row.name).fontWeight(.medium).lineLimit(1)
            }
            .frame(width: 210, alignment: .leading)
            ForEach(Array(columns.enumerated()), id: \.offset) { index, column in
                let highlight = ["积分", "总分", "战力分", "胜率"].contains(column)
                Text(index < row.values.count ? row.values[index] : "-")
                    .fontWeight(highlight ? .bold : .regular)
                    .foregroundStyle(highlight ? Color.red : Color.primary)
                    .monospacedDigit()
                    .frame(width: 72, alignment: .trailing)
            }
            Spacer(minLength: 0)
        }
        .padding(.vertical, 3)

        if let teamId = row.teamID,
           let topicId = TeamZoneService.topicId(forTeamId: teamId) {
            NavigationLink {
                TeamZoneView(topicId: topicId, teamName: row.name)
            } label: {
                line
            }
        } else {
            line
        }
    }

    // MARK: - 球员单项榜

    @ViewBuilder
    private var playersContent: some View {
        if store.loading && store.playerCategories.isEmpty {
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if store.playerCategories.isEmpty {
            Text(store.league.hasPlayerStats ? "暂无球员榜数据" : "该赛事暂无球员单项榜")
                .foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            ScrollView {
                LazyVGrid(
                    columns: [GridItem(.adaptive(minimum: 300), spacing: 14)],
                    alignment: .leading, spacing: 14
                ) {
                    ForEach(store.playerCategories) { category in
                        PlayerCategoryCard(category: category)
                    }
                }
                .padding(16)
            }
            .refreshable { await store.load(refresh: true) }
        }
    }
}

private struct PlayerCategoryCard: View {
    let category: LeaguePlayerCategory
    @State private var players: [LeaguePlayerLeader] = []
    @State private var loadingFull = false

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(category.name).scaledFont(13, weight: .semibold)
                Spacer()
                if !category.query.isEmpty && players.count <= category.players.count {
                    Button(loadingFull ? "加载中…" : "前 10") {
                        Task { await loadFull() }
                    }
                    .buttonStyle(.link)
                    .disabled(loadingFull)
                }
            }
            ForEach(players.isEmpty ? category.players : players) { player in
                HStack(spacing: 8) {
                    Text("\(player.rank)")
                        .scaledFont(12, weight: .bold)
                        .monospacedDigit()
                        .foregroundStyle(player.rank <= 3 ? Color.red : Color.secondary)
                        .frame(width: 28, alignment: .leading)
                    AsyncImage(url: URL(string: player.photo)) { phase in
                        if let image = phase.image {
                            image.resizable().scaledToFill()
                        } else {
                            Color.secondary.opacity(0.12)
                        }
                    }
                    .frame(width: 30, height: 30)
                    .clipShape(Circle())
                    VStack(alignment: .leading, spacing: 1) {
                        Text(player.playerName).fontWeight(.medium).lineLimit(1)
                        let detail = [player.teamName, player.detailLine]
                            .filter { !$0.isEmpty }.joined(separator: " · ")
                        if !detail.isEmpty {
                            Text(detail)
                                .scaledFont(11)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    }
                    Spacer()
                    Text(player.value)
                        .fontWeight(.bold)
                        .monospacedDigit()
                }
                .scaledFont(12)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.secondary.opacity(0.06))
        .clipShape(RoundedRectangle(cornerRadius: 10))
    }

    private func loadFull() async {
        guard !category.query.isEmpty, !loadingFull else { return }
        loadingFull = true
        defer { loadingFull = false }
        if let full = try? await LeagueFeeds.shared.ranking(
            category.query, refresh: false), !full.isEmpty {
            players = full
        }
    }
}
