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

    func load() async {
        guard detail == nil, !loading else { return }
        loading = true
        errorMessage = nil
        defer { loading = false }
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
            errorMessage = error.localizedDescription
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

    init(match: MatchItem) {
        _store = StateObject(wrappedValue: MatchDetailStore(match: match))
    }

    var body: some View {
        Group {
            if store.loading && store.detail == nil {
                LoadingErrorView()
            } else if let error = store.errorMessage, store.detail == nil {
                LoadingErrorView(error: error) { Task { await store.load() } }
            } else if let detail = store.detail {
                ScrollView {
                    VStack(alignment: .leading, spacing: 22) {
                        scoreboard(detail)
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
                        if let report = detail.battleReport,
                           !report.summary.isEmpty || !report.events.isEmpty {
                            battleReportSection(report)
                        }
                        if let board = detail.scoreBoard, !board.items.isEmpty {
                            scoreBoardSection(board)
                        }
                    }
                    .padding(20)
                    .frame(maxWidth: 920, alignment: .leading)
                    .frame(maxWidth: .infinity)
                }
            } else {
                LoadingErrorView()
            }
        }
        .navigationTitle(store.detail?.competition ?? "比赛详情")
        .sheet(item: $selectedPlayer) { route in
            NavigationStack {
                PlayerDetailView(route: route)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("关闭") { selectedPlayer = nil }
                                .keyboardShortcut(.cancelAction)
                        }
                    }
            }
            .frame(minWidth: 760, minHeight: 560)
        }
        .sheet(item: $selectedScoreItem) { route in
            NavigationStack {
                ScoreItemView(bizType: route.bizType, bizNo: route.bizNo)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("关闭") { selectedScoreItem = nil }
                                .keyboardShortcut(.cancelAction)
                        }
                    }
            }
            .frame(minWidth: 680, minHeight: 560)
        }
        .task { await store.load() }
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
            HStack(alignment: .center, spacing: 24) {
                teamColumn(name: detail.awayName, logo: detail.awayLogo)
                Text("\(detail.awayScore) - \(detail.homeScore)")
                    .scaledFont(40, weight: .heavy, monospacedDigit: true)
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
        .frame(width: 140)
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
        VStack(alignment: .leading, spacing: 10) {
            SectionHeaderView(title: "单节比分")
            tableCard {
                HStack(spacing: 0) {
                    Text("球队").frame(maxWidth: .infinity, alignment: .leading)
                    ForEach(Array(quarter.labels.enumerated()), id: \.offset) { _, label in
                        Text(label).frame(width: 46, alignment: .trailing)
                    }
                    Text("总分").frame(width: 56, alignment: .trailing)
                }
                .scaledFont(11, weight: .semibold)
                .foregroundStyle(.secondary)
                .padding(.horizontal, 14).padding(.vertical, 8)
                .background(Color.secondary.opacity(0.10))

                quarterRow(name: detail.awayName, scores: quarter.awayScores,
                           count: quarter.labels.count, zebra: false,
                           winner: (Int(detail.awayScore) ?? 0) > (Int(detail.homeScore) ?? 0))
                Divider().padding(.leading, 14)
                quarterRow(name: detail.homeName, scores: quarter.homeScores,
                           count: quarter.labels.count, zebra: true,
                           winner: (Int(detail.homeScore) ?? 0) > (Int(detail.awayScore) ?? 0))
            }
        }
    }

    private func quarterRow(name: String, scores: [String], count: Int,
                            zebra: Bool, winner: Bool) -> some View {
        let total = scores.reduce(0) { $0 + (Int($1) ?? 0) }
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
            Text("\(total)")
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
                .padding(.horizontal, 14).padding(.vertical, 8)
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
                .padding(.horizontal, 14).padding(.vertical, 8)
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
                Text(report.summary).textSelection(.enabled)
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

    private func scoreBoardSection(_ board: MatchScoreBoard) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                SectionHeaderView(title: "球员评分")
                if !board.raterText.isEmpty {
                    Text(board.raterText)
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                }
            }
            .padding(.bottom, 8)

            ForEach(board.items.sorted { $0.score > $1.score },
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
        HStack(spacing: 12) {
            AsyncImage(url: URL(string: item.avatar)) { phase in
                if let image = phase.image {
                    image.resizable().scaledToFill()
                } else {
                    Color.secondary.opacity(0.12)
                }
            }
            .frame(width: 44, height: 44)
            .clipShape(Circle())

            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    Text(item.name).scaledFont(13, weight: .medium).lineLimit(1)
                    if !item.label.isEmpty {
                        Text(item.label)
                            .scaledFont(10)
                            .padding(.horizontal, 5).padding(.vertical, 1)
                            .background(Color.orange.opacity(0.18), in: Capsule())
                    }
                }
                if !item.stats.isEmpty {
                    Text(item.stats)
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Text("\(item.scoreCount) 人评分 · \(item.commentCount) 条评论")
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
                if !item.hotComment.isEmpty {
                    Text(item.hotComment)
                        .scaledFont(12)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                }
            }
            Spacer()
            Text(String(format: "%.1f", item.score))
                .scaledFont(17, weight: .bold, monospacedDigit: true)
                .foregroundStyle(item.score >= 9 ? Color.red : Color.primary)
        }
        .padding(12)
        .cardStyle()
        .contentShape(Rectangle())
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

    private var cursor: Int64 = 0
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
        loadingMore = true
        defer { loadingMore = false }
        var hottest: [ScoreComment] = []
        if reset {
            hottest = (try? await scraper.fetchHottestComments(
                bizType: bizType, bizNo: bizNo)) ?? []
        }
        guard let page = try? await scraper.fetchComments(
            bizType: bizType, bizNo: bizNo,
            cursor: reset ? 0 : cursor, earliest: false) else { return }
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
    func submitScore(stars: Int) async {
        guard requireLogin() else { return }
        let err = try? await scraper.saveScore(
            bizType: bizType, bizNo: bizNo, score: Int32(stars * 2))
        await finishWrite(err ?? nil, ok: "已打 \(stars * 2) 分")
    }

    func cancelScore() async {
        guard requireLogin() else { return }
        let err = try? await scraper.deleteScore(bizType: bizType, bizNo: bizNo)
        await finishWrite(err ?? nil, ok: "已取消评分")
    }

    func publish() async {
        let content = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !content.isEmpty, requireLogin() else { return }
        let err = try? await scraper.publishComment(
            bizType: bizType, bizNo: bizNo, content: content,
            parentCommentId: "", subjectId: "")
        if (err ?? nil) == nil { draft = "" }
        await finishWrite(err ?? nil, ok: "已发布")
    }

    private func finishWrite(_ err: String?, ok: String) async {
        notice = err ?? ok
        guard err == nil else { return }
        if let refreshed = try? await scraper.fetchItemDetail(
            bizType: bizType, bizNo: bizNo) {
            detail = refreshed
        }
        await loadComments(reset: true)
    }

    private func requireLogin() -> Bool {
        if isLoggedIn { return true }
        notice = "请先在「我的」页登录"
        return false
    }
}

struct ScoreItemView: View {
    @StateObject private var store: ScoreItemStore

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
                    VStack(alignment: .leading, spacing: 18) {
                        header(detail)
                        ratingSection(detail)
                        Divider()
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
        .navigationTitle(store.detail?.name ?? "球员评分")
        .task { await store.load() }
    }

    private func header(_ detail: ScoreItemDetail) -> some View {
        HStack(spacing: 16) {
            AsyncImage(url: URL(string: detail.avatar)) { phase in
                if let image = phase.image {
                    image.resizable().scaledToFill()
                } else {
                    Color.secondary.opacity(0.12)
                }
            }
            .frame(width: 72, height: 72)
            .clipShape(Circle())

            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 8) {
                    Text(detail.name).scaledFont(17, weight: .bold)
                    if !detail.label.isEmpty {
                        Text(detail.label)
                            .scaledFont(11)
                            .padding(.horizontal, 6).padding(.vertical, 2)
                            .background(Color.orange.opacity(0.18), in: Capsule())
                    }
                }
                if !detail.stats.isEmpty {
                    Text(detail.stats).foregroundStyle(.secondary)
                }
                Text("\(detail.scoreCount) 人评分 · \(detail.commentCount) 条评论")
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
            }
            Spacer()
            VStack(spacing: 2) {
                Text(String(format: "%.1f", detail.scoreAvg))
                    .scaledFont(36, weight: .heavy, monospacedDigit: true)
                    .foregroundStyle(detail.scoreAvg >= 9 ? Color.red : Color.primary)
                Text("平均分").scaledFont(11).foregroundStyle(.secondary)
            }
        }
    }

    private func ratingSection(_ detail: ScoreItemDetail) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 12) {
                Text(detail.myScore > 0 ? "我的评分 \(detail.myScore) 分" : "给 TA 打分")
                    .scaledFont(13, weight: .semibold)
                HStack(spacing: 4) {
                    ForEach(1...5, id: \.self) { star in
                        Button {
                            Task { await store.submitScore(stars: star) }
                        } label: {
                            Image(systemName: star * 2 <= Int(detail.myScore)
                                  ? "star.fill" : "star")
                                .scaledFont(15)
                                .foregroundStyle(Color.orange)
                        }
                        .buttonStyle(.plain)
                        .help("\(star * 2) 分")
                    }
                }
                if detail.myScore > 0 {
                    Button("取消评分") { Task { await store.cancelScore() } }
                }
            }
            if !store.isLoggedIn {
                Text("登录后可打分和评论")
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
            }
            if let notice = store.notice {
                Text(notice).scaledFont(12).foregroundStyle(Color.red)
            }
            HStack(spacing: 10) {
                TextField("写下你的评价…", text: $store.draft)
                    .textFieldStyle(.roundedBorder)
                    .onSubmit { Task { await store.publish() } }
                Button("发布") { Task { await store.publish() } }
                    .disabled(store.draft.trimmingCharacters(
                        in: .whitespacesAndNewlines).isEmpty)
            }
        }
    }

    private var commentsSection: some View {
        VStack(alignment: .leading, spacing: 0) {
            SectionHeaderView(title: "评论").padding(.bottom, 4)
            ForEach(store.comments, id: \.commentId) { comment in
                HStack(alignment: .top, spacing: 10) {
                    AsyncImage(url: URL(string: comment.userHead)) { phase in
                        if let image = phase.image {
                            image.resizable().scaledToFill()
                        } else {
                            Color.secondary.opacity(0.12)
                        }
                    }
                    .frame(width: 32, height: 32)
                    .clipShape(Circle())

                    VStack(alignment: .leading, spacing: 4) {
                        HStack(spacing: 8) {
                            Text(comment.userName).scaledFont(13, weight: .semibold)
                            if comment.score > 0 {
                                Text("\(comment.score) 分")
                                    .scaledFont(11, weight: .bold)
                                    .foregroundStyle(Color.orange)
                            }
                            Spacer()
                            if comment.lightCount > 0 {
                                Label("\(comment.lightCount)",
                                      systemImage: "hand.thumbsup")
                                    .scaledFont(11)
                                    .foregroundStyle(.secondary)
                            }
                        }
                        Text(comment.content).textSelection(.enabled)
                        HStack(spacing: 8) {
                            if !comment.date.isEmpty { Text(comment.date) }
                            if !comment.ipLocation.isEmpty { Text(comment.ipLocation) }
                        }
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                    }
                }
                .padding(.vertical, 8)
                Divider()
            }
            if store.hasMore {
                Button(store.loadingMore ? "加载中…" : "加载更多评论") {
                    Task { await store.loadComments(reset: false) }
                }
                .disabled(store.loadingMore)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
            }
        }
    }
}
