//
//  ScoreView.swift
//  HupuXMac
//
//  评分：赛事分区赛程（对应 iOS ScoreView 赛程部分）。
//  赛程横跨整季，进入自动定位到今天附近；点比赛进详情看评分榜。
//

import Shared
import Combine
import SwiftUI

@MainActor
final class ScoreStore: ObservableObject {
    @Published var tag: MatchTag = .nba
    @Published var schedule: MatchSchedule?
    @Published var loading = false
    @Published var errorMessage: String?

    private var cache: [String: MatchSchedule] = [:]

    /// 当前分区是否有进行中的比赛。
    var hasLiveMatch: Bool {
        schedule?.days.contains {
            $0.matches.contains { $0.isLive }
        } ?? false
    }

    func load(refresh: Bool = false, silent: Bool = false) async {
        let key = tag.businessId
        if !refresh, let cached = cache[key] {
            schedule = cached
            return
        }
        if !silent { loading = true }
        errorMessage = nil
        defer { if !silent { loading = false } }
        do {
            let fetched = try await Deps.shared.matchScraper.fetchSchedule(tag: tag)
            cache[key] = fetched
            // 切换分区期间返回的旧结果不要覆盖新分区
            if tag.businessId == key {
                schedule = fetched
            }
        } catch {
            if schedule == nil { errorMessage = error.localizedDescription }
        }
    }
}

struct ScoreView: View {
    @Environment(\.sectionIsActive) private var sectionIsActive
    @StateObject private var store = ScoreStore()
    /// 已定位过的分区：每分区只首次 scrollTo 到今天锚点
    @State private var scrolledTagId: String?
    @State private var doubleTap = CurrentTabDoubleTap()
    /// 双击当前分区递增：滚回今天锚点（本页的顶部定位点）
    @State private var scrollTopToken = 0

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                HStack(spacing: 2) {
                    tagBar
                    Button { Task { await store.load(refresh: true) } } label: {
                        Image(systemName: "arrow.clockwise")
                            .frame(width: 28, height: 28)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .keyboardShortcut("r", modifiers: .command)
                    .help("刷新 (⌘R)")
                    .padding(.trailing, 12)
                }
                .topBarRow()
                Divider()
                content
            }
        }
        .task { await store.load() }
        // 有进行中比赛时每 30 秒静默刷新比分（仅本板块显示时，
        // 隐藏板块不耗流量）；无直播自动停。
        .task(id: store.hasLiveMatch) {
            guard store.hasLiveMatch else { return }
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 30_000_000_000)
                if Task.isCancelled { break }
                if sectionIsActive {
                    await store.load(refresh: true, silent: true)
                }
                if !store.hasLiveMatch { break }
            }
        }
        .onChange(of: store.tag) { _, _ in
            store.schedule = nil
            Task { await store.load() }
        }
    }

    /// 官方接口每分区返回约 100 场完整赛程，全部显示（可上下滑看历史与未来），
    /// 打开时定位到今天/官方锚点/最近一天，不再只截近 14 天（电竞看起来像不全）。
    private func anchorDate(_ schedule: MatchSchedule) -> String? {
        let fmt = DateFormatter()
        fmt.dateFormat = "yyyy-MM-dd"
        let today = fmt.string(from: Date())
        if let day = schedule.days.first(where: { $0.date == today }) { return day.date }
        if let day = schedule.days.first(where: {
            $0.matches.contains { $0.matchId == schedule.anchorMatchId }
        }) { return day.date }
        return schedule.days.last(where: { $0.date < today })?.date
            ?? schedule.days.first?.date
    }

    private var tagBar: some View {
        DraggableHBar { suppressTap in
            HStack(spacing: 8) {
                ForEach(MatchTag.entries, id: \.businessId) { tag in
                    let selected = tag.businessId == store.tag.businessId
                    Button {
                        guard !suppressTap else { return }
                        if doubleTap.register(id: tag.businessId,
                                              isCurrent: selected) {
                            // 双击当前分区：回今天锚点 + 刷新
                            scrollTopToken += 1
                            Task { await store.load(refresh: true) }
                            return
                        }
                        store.tag = tag
                    } label: {
                        Text(tag.label)
                            .scaledFont(13, weight: selected ? .bold : .medium)
                            .foregroundStyle(selected ? Color.white : Color.primary)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 7)
                            .background {
                                if selected {
                                    Capsule().fill(Color.hupuRed)
                                } else {
                                    Capsule()
                                        .fill(Color.secondary.opacity(0.1))
                                }
                            }
                            .overlay(
                                Capsule().stroke(
                                    selected ? Color.clear : Color.secondary.opacity(0.15),
                                    lineWidth: 1)
                            )
                    }
                    .buttonStyle(.plain)
                    .help(selected ? "双击刷新并回到今天" : tag.label)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 6)
        }
    }

    @ViewBuilder
    private var content: some View {
        if store.loading && store.schedule == nil {
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if let error = store.errorMessage, store.schedule == nil {
            VStack(spacing: 12) {
                Text(error).foregroundStyle(.secondary)
                Button("重试") { Task { await store.load(refresh: true) } }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if let schedule = store.schedule {
            if schedule.days.isEmpty {
                Text("这个分区暂时没有赛程")
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 18) {
                        ForEach(schedule.days, id: \.date) { day in
                            VStack(alignment: .leading, spacing: 10) {
                                HStack(spacing: 8) {
                                    Text(day.label)
                                        .scaledFont(15, weight: .bold)
                                        .foregroundStyle(day.isToday ? Color.hupuRed : Color.primary)
                                    if day.isToday {
                                        StatusBadge(text: "今天", color: .hupuRed)
                                    }
                                    Text("\(day.matches.count) 场")
                                        .scaledFont(11)
                                        .foregroundStyle(.secondary)
                                    Spacer()
                                }
                                ForEach(day.matches, id: \.matchId) { match in
                                    NavigationLink {
                                        MatchDetailView(match: match)
                                    } label: {
                                        MatchRowView(match: match)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .id(day.date)
                        }
                    }
                    .padding(16)
                    .frame(maxWidth: 980, alignment: .leading)
                    .frame(maxWidth: .infinity)
                }
                .refreshable { await store.load(refresh: true) }
                .onChange(of: scrollTopToken) { _, _ in
                    if let date = anchorDate(schedule) {
                        withAnimation(.easeOut(duration: 0.2)) {
                            proxy.scrollTo(date, anchor: .top)
                        }
                    }
                }
                .onAppear {
                    // 每分区只首次定位到今天锚点：从比赛详情返回、
                    // 切回评分板块、刷新都不重置滚动位置
                    guard scrolledTagId != store.tag.businessId else { return }
                    scrolledTagId = store.tag.businessId
                    if let date = anchorDate(schedule) {
                        proxy.scrollTo(date, anchor: .top)
                    }
                }
                }
            }
        } else {
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }
}

private struct MatchRowView: View {
    let match: MatchItem

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                StatusBadge(text: match.statusDesc.isEmpty ? match.status : match.statusDesc,
                            color: match.isLive ? .hupuRed
                                : (match.isFinished ? .secondary : .blue))
                if !match.competition.isEmpty {
                    Text(match.competition)
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Spacer()
                if match.startTimeMillis > 0 {
                    Text(Self.timeText(match.startTimeMillis))
                        .scaledFont(11)
                        .foregroundStyle(.secondary)
                }
                Image(systemName: "chevron.right")
                    .scaledFont(11, weight: .semibold)
                    .foregroundStyle(.tertiary)
            }

            ForEach(Array(match.sides.enumerated()), id: \.offset) { _, side in
                HStack(spacing: 10) {
                    RemoteLogoView(urlString: side.logo, size: 28)
                    Text(side.name)
                        .scaledFont(14, weight: isWinner(side) ? .bold : .medium)
                        .lineLimit(1)
                    if !side.seriesScore.isEmpty {
                        Text(side.seriesScore)
                            .scaledFont(11)
                            .foregroundStyle(.secondary)
                    }
                    Spacer(minLength: 16)
                    Text(side.score.isEmpty ? "-" : side.score)
                        .scaledFont(19, weight: .bold, monospacedDigit: true)
                        .foregroundStyle(match.isLive ? Color.hupuRed
                            : (isWinner(side) ? Color.primary : Color.secondary))
                        .frame(width: 64, alignment: .trailing)
                }
            }

            if !match.topScoreName.isEmpty || !match.scoreCountText.isEmpty {
                HStack(spacing: 6) {
                    Image(systemName: "star.fill")
                        .scaledFont(11)
                        .foregroundStyle(Color.orange)
                    if !match.topScoreName.isEmpty {
                        Text("\(match.topScoreName) \(match.topScoreNum) 分"
                             + (match.topScoreComment.isEmpty ? "" : " · \(match.topScoreComment)"))
                            .scaledFont(12)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                    Spacer(minLength: 8)
                    if !match.scoreCountText.isEmpty {
                        Text(match.scoreCountText)
                            .scaledFont(11)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                .padding(.horizontal, 10).padding(.vertical, 7)
                .background(Color.orange.opacity(0.08),
                            in: RoundedRectangle(cornerRadius: 8))
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle(cornerRadius: 14)
        .contentShape(Rectangle())
    }

    private func isWinner(_ side: MatchSide) -> Bool {
        match.isFinished && !match.winnerMemberId.isEmpty
            && side.memberId == match.winnerMemberId
    }

    private static func timeText(_ millis: Int64) -> String {
        let date = Date(timeIntervalSince1970: TimeInterval(millis) / 1000)
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "zh_CN")
        formatter.dateFormat = "MM-dd HH:mm"
        return formatter.string(from: date)
    }
}
