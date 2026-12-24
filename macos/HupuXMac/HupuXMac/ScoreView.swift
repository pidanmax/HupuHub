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

    func load(refresh: Bool = false) async {
        let key = tag.businessId
        if !refresh, let cached = cache[key] {
            schedule = cached
            return
        }
        loading = true
        errorMessage = nil
        defer { loading = false }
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
    @StateObject private var store = ScoreStore()

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                tagBar
                Divider()
                content
            }
            .navigationTitle("评分")
            .toolbar {
                ToolbarItem {
                    Button {
                        Task { await store.load(refresh: true) }
                    } label: {
                        Image(systemName: "arrow.clockwise")
                    }
                    .keyboardShortcut("r", modifiers: .command)
                    .help("刷新 (⌘R)")
                }
            }
        }
        .task { await store.load() }
        .onChange(of: store.tag) { _, _ in
            store.schedule = nil
            Task { await store.load() }
        }
    }

    private var tagBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(MatchTag.entries, id: \.businessId) { tag in
                    let selected = tag.businessId == store.tag.businessId
                    Button(tag.label) { store.tag = tag }
                        .buttonStyle(.plain)
                        .font(.body.weight(selected ? .bold : .regular))
                        .foregroundStyle(selected ? Color.white : Color.primary)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 6)
                        .background(selected ? Color.red : Color.secondary.opacity(0.1),
                                    in: Capsule())
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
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
                    List {
                        ForEach(schedule.days, id: \.date) { day in
                            Section {
                                ForEach(day.matches, id: \.matchId) { match in
                                    NavigationLink {
                                        MatchDetailView(match: match)
                                    } label: {
                                        MatchRowView(match: match)
                                    }
                                    .id(match.matchId)
                                }
                            } header: {
                                Text(day.label)
                                    .font(.headline)
                                    .foregroundStyle(day.isToday ? Color.red : Color.primary)
                            }
                            .id("day-\(day.date)")
                        }
                    }
                    .listStyle(.inset)
                    .onAppear {
                        // 赛程横跨整季：进来先定位到今天（没有今天就定位锚点比赛）
                        if let today = schedule.days.first(where: { $0.isToday }) {
                            proxy.scrollTo("day-\(today.date)", anchor: .top)
                        } else if !schedule.anchorMatchId.isEmpty,
                                  schedule.anchorMatchId != "0" {
                            proxy.scrollTo(schedule.anchorMatchId, anchor: .center)
                        }
                    }
                }
            }
        }
    }
}

private struct MatchRowView: View {
    let match: MatchItem

    var body: some View {
        HStack(spacing: 16) {
            VStack(alignment: .leading, spacing: 6) {
                ForEach(Array(match.sides.enumerated()), id: \.offset) { _, side in
                    HStack(spacing: 8) {
                        AsyncImage(url: URL(string: side.logo)) { phase in
                            if let image = phase.image {
                                image.resizable().scaledToFit()
                            } else {
                                Color.secondary.opacity(0.12)
                            }
                        }
                        .frame(width: 24, height: 24)
                        Text(side.name)
                            .font(.body.weight(isWinner(side) ? .bold : .regular))
                            .lineLimit(1)
                        if !side.seriesScore.isEmpty {
                            Text(side.seriesScore)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer(minLength: 12)
                        Text(side.score)
                            .font(.body.weight(.bold).monospacedDigit())
                    }
                }
            }
            .frame(maxWidth: 340)

            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 8) {
                    Text(match.statusDesc.isEmpty ? match.status : match.statusDesc)
                        .font(.caption.weight(match.isLive ? .bold : .regular))
                        .foregroundStyle(match.isLive ? Color.red : Color.secondary)
                    if !match.competition.isEmpty {
                        Text(match.competition)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    if match.startTimeMillis > 0 {
                        Text(Self.timeText(match.startTimeMillis))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
                if !match.topScoreName.isEmpty {
                    Text("\(match.topScoreName) \(match.topScoreNum) 分"
                         + (match.topScoreComment.isEmpty ? "" : " · \(match.topScoreComment)"))
                        .font(.callout)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                if !match.scoreCountText.isEmpty {
                    Text(match.scoreCountText)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            Spacer()
        }
        .padding(.vertical, 6)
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
