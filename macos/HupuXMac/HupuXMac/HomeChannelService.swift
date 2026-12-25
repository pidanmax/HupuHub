//
//  HomeChannelService.swift
//  HupuXMac
//
//  自 iOS 版移植：首页频道定义、频道顺序/显隐偏好、官方分频道资讯流与步行街抓取。
//  未移植：主队配置、频道赛程卡、联赛数据榜、实时比赛时钟（见 macos/README.md）。
//  自动过滤小游戏 / 活动推广 / 广告角标等非帖子条目。
//

import Foundation
import Observation
import Shared

// MARK: - 首页频道定义

nonisolated enum HomeChannel: String, CaseIterable, Identifiable, Codable, Hashable, Sendable {
    case hot       = "hot"
    case recommend = "recommend"
    case nba       = "nba"
    case fifa      = "fifa"
    case lol       = "lol"
    case cba       = "cba"
    case csl       = "csl"
    case gambia    = "gambia"
    case kog       = "kog"
    case val       = "val"
    case pubg      = "pubg"
    case digital   = "digital"
    case games     = "games"
    // 以下为可选扩展频道（可在顶部 ≡ 频道管理中按需开启）
    case epl       = "epl"
    case chlg      = "chlg"
    case ai        = "ai"

    var id: String { rawValue }

    /// 默认首页展示的频道列表及官方顺序（默认落点为 NBA）。
    static let defaultEnabled: [HomeChannel] = [
        .hot, .recommend, .nba, .fifa, .lol,
        .cba, .csl, .gambia, .kog, .val, .pubg, .digital, .games
    ]

    var title: String {
        switch self {
        case .hot:       "热榜"
        case .recommend: "推荐"
        case .nba:       "NBA"
        case .fifa:      "国际足球"
        case .lol:       "英雄联盟"
        case .cba:       "CBA"
        case .csl:       "中国足球"
        case .gambia:    "步行街"
        case .kog:       "王者荣耀"
        case .val:       "无畏契约"
        case .pubg:      "绝地求生"
        case .digital:   "数码"
        case .games:     "游戏"
        case .epl:       "英超"
        case .chlg:      "欧冠"
        case .ai:        "AI工坊"
        }
    }

    var sidebarIcon: String {
        switch self {
        case .hot:       "flame"
        case .recommend: "sparkles"
        case .nba:       "basketball"
        case .fifa:      "soccerball"
        case .lol:       "gamecontroller"
        case .cba:       "figure.basketball"
        case .csl:       "sportscourt"
        case .gambia:    "bubble.left.and.bubble.right"
        case .kog:       "crown"
        case .val:       "scope"
        case .pubg:      "target"
        case .digital:   "desktopcomputer"
        case .games:     "dpad"
        case .epl:       "soccerball.inverse"
        case .chlg:      "star.circle"
        case .ai:        "cpu"
        }
    }

    /// 对应 `basketballapi/news/v2/newsList` 的 tagCode（nil 表示走专用接口）。
    var newsTagCode: String? {
        switch self {
        case .nba:     "nba"
        case .fifa:    "fifa"
        case .lol:     "lol"
        case .cba:     "cba"
        case .csl:     "csl"
        case .kog:     "kog"
        case .val:     "val"
        case .pubg:    "pubg"
        case .digital: "digital"
        case .games:   "games"
        case .epl:     "epl"
        case .chlg:    "chlg"
        case .hot, .recommend, .gambia, .ai: nil
        }
    }

    /// 是否有该频道专属的顶部比分卡片（绝不跨联赛混放）。
    var hasLeagueMatches: Bool {
        switch self {
        case .nba, .fifa, .lol, .cba, .kog, .epl, .chlg, .val: true
        default: false
        }
    }

    /// 对应的主赛程页 MatchTag（点击「查看近期N场热门比赛」或「赛程」时使用）。
    var primaryMatchTag: MatchTag? {
        switch self {
        case .nba:  .nba
        case .cba:  .cba
        case .fifa: .epl
        case .epl:  .epl
        case .chlg: .ucl
        case .lol:  .lol
        case .kog:  .kog
        case .val:  .val
        case .pubg: .pubg
        default:    nil
        }
    }


    /// 不可关闭的核心频道（保证默认 NBA / 推荐 / 热榜始终可用）。
    var isCore: Bool {
        self == .nba || self == .recommend || self == .hot
    }
}

// MARK: - 首页频道顺序与显隐偏好
@MainActor
@Observable
final class HomeChannelPreferences {
    static let shared = HomeChannelPreferences()

    private static let orderKey = "home.channels.order.v1"
    private static let enabledKey = "home.channels.enabled.v1"
    private let defaults = UserDefaults.standard

    private(set) var allOrdered: [HomeChannel]
    private(set) var enabledSet: Set<HomeChannel>

    var visibleChannels: [HomeChannel] {
        let list = allOrdered.filter { enabledSet.contains($0) }
        return list.isEmpty ? HomeChannel.defaultEnabled : list
    }

    var isCustomized: Bool {
        allOrdered != HomeChannel.allCases || enabledSet != Set(HomeChannel.defaultEnabled)
    }

    private init() {
        let savedOrder = (defaults.stringArray(forKey: Self.orderKey) ?? []).compactMap(HomeChannel.init(rawValue:))
        var merged = savedOrder.unique(by: \.self)
        for ch in HomeChannel.allCases where !merged.contains(ch) {
            merged.append(ch)
        }
        self.allOrdered = merged

        if let rawEnabled = defaults.stringArray(forKey: Self.enabledKey) {
            var set = Set(rawEnabled.compactMap(HomeChannel.init(rawValue:)))
            set.insert(.nba)
            self.enabledSet = set
        } else {
            self.enabledSet = Set(HomeChannel.defaultEnabled)
        }
    }

    func isEnabled(_ ch: HomeChannel) -> Bool {
        enabledSet.contains(ch)
    }

    func setEnabled(_ ch: HomeChannel, enabled: Bool) {
        if !enabled && ch.isCore { return }
        if enabled {
            enabledSet.insert(ch)
        } else {
            enabledSet.remove(ch)
        }
        persist()
    }

    func canMoveUp(_ ch: HomeChannel) -> Bool {
        guard let idx = allOrdered.firstIndex(of: ch) else { return false }
        return idx > 0
    }

    func canMoveDown(_ ch: HomeChannel) -> Bool {
        guard let idx = allOrdered.firstIndex(of: ch) else { return false }
        return idx < allOrdered.count - 1
    }

    func moveUp(_ ch: HomeChannel) {
        guard let idx = allOrdered.firstIndex(of: ch), idx > 0 else { return }
        allOrdered.swapAt(idx, idx - 1)
        persist()
    }

    func moveDown(_ ch: HomeChannel) {
        guard let idx = allOrdered.firstIndex(of: ch), idx < allOrdered.count - 1 else { return }
        allOrdered.swapAt(idx, idx + 1)
        persist()
    }

    func resetToDefault() {
        allOrdered = HomeChannel.allCases
        enabledSet = Set(HomeChannel.defaultEnabled)
        defaults.removeObject(forKey: Self.orderKey)
        defaults.removeObject(forKey: Self.enabledKey)
    }

    private func persist() {
        defaults.set(allOrdered.map(\.rawValue), forKey: Self.orderKey)
        defaults.set(Array(enabledSet).map(\.rawValue), forKey: Self.enabledKey)
    }
}

// MARK: - 主队配置（NBA 30 队 / CBA 20 队）
// MARK: - 首页资讯 / 比赛数据模型

nonisolated struct HomeNewsBadge: Hashable, Sendable {
    let name: String
    let colorHex: String
}

nonisolated struct HomeNewsItem: Identifiable, Hashable, Sendable {
    let nid: String
    let tid: String
    let title: String
    let img: String
    let replies: Int
    let lights: Int
    let isPinned: Bool
    let badges: [HomeNewsBadge]
    let isVideo: Bool
    let publishTime: String
    let addTime: Int64

    var id: String { tid.isEmpty ? nid : tid }
}


// MARK: - 虎扑官方移动端首页资讯 & 频道赛程抓取服务

actor HomeFeedService {
    static let shared = HomeFeedService()

    private static let mobileAppUA =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148 kanqiu/8.2.99"
    private static let mobileWebUA =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"

    /// 拉取虎扑官方移动端分频道算法推荐流（basketballapi/news/v2/newsList）。
    /// 自动剔除小游戏、H5 活动页等非帖子推广卡片。
    func fetchNewsChannel(
        tagCode: String,
        preCount: Int = 0,
        pageSize: Int = 20
    ) async throws -> (items: [HomeNewsItem], rawCount: Int, hasMore: Bool) {
        let encoded = tagCode.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? tagCode
        guard let url = URL(
            string: "https://games.mobileapi.hupu.com/1/8.2.99/basketballapi/news/v2/newsList?tagCode=\(encoded)&preCount=\(preCount)&pageSize=\(pageSize)"
        ) else {
            return ([], 0, false)
        }
        var request = URLRequest(url: url)
        // 切频道/刷新必须真发请求：同 tagCode+preCount 的 URL 若走
        // URLSession HTTP 缓存会拿到旧响应，看起来像列表没更新
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.timeoutInterval = 18
        request.setValue(Self.mobileAppUA, forHTTPHeaderField: "User-Agent")
        request.setValue("zh-CN,zh;q=0.9", forHTTPHeaderField: "Accept-Language")
        let cookie = await MainActor.run { Deps.shared.cookieStorage.effectiveCookie }
        if !cookie.isEmpty {
            request.setValue(cookie, forHTTPHeaderField: "Cookie")
        }

        let (data, _) = try await URLSession.shared.data(for: request)
        guard let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let result = root["result"] as? [String: Any],
              let arr = result["data"] as? [[String: Any]] else {
            return ([], 0, false)
        }

        var items: [HomeNewsItem] = []
        var seenTids = Set<String>()
        for obj in arr {
            guard let item = Self.parseNewsItem(obj) else { continue }
            if seenTids.insert(item.tid).inserted {
                items.append(item)
            }
        }
        return (items, arr.count, arr.count >= max(6, pageSize / 2))
    }

    private static func parseNewsItem(_ obj: [String: Any]) -> HomeNewsItem? {
        let linkType = (obj["linkType"] as? String)?.uppercased() ?? ""
        let link = (obj["link"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        // 过滤小游戏、互动卡片、活动落地页等非社区帖子内容
        if linkType == "CUSTOM" || linkType == "GAME" || linkType == "AD" { return nil }
        if link.contains("activity-static.hupu.com") || link.contains("minigame") { return nil }

        let rawTid = Self.stringValue(obj["tid"]) ?? Self.extractTid(from: link)
        guard let tid = rawTid, !tid.isEmpty, tid.allSatisfy(\.isNumber) else { return nil }

        guard let title = (obj["title"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines),
              !title.isEmpty else { return nil }

        let nid = Self.stringValue(obj["nid"]) ?? tid
        let img = Self.normalizeURL(obj["img"] as? String ?? "")
        let replies = Self.intValue(obj["replies"]) ?? 0
        let lights = Self.intValue(obj["lights"]) ?? 0
        let rawType = (obj["type"] as? String)?.uppercased() ?? ""
        let isVideo = rawType == "VIDEO" || Self.intValue(obj["img_show_play"]) == 1
        let topFlag = (obj["top"] as? Bool) ?? (Self.stringValue(obj["is_top"]) == "1")
        let publishTime = (obj["publishTime"] as? String) ?? ""
        let addTime = Self.int64Value(obj["addTime"]) ?? 0

        var isPinned = topFlag
        var badges: [HomeNewsBadge] = []
        if let rawBadges = obj["badge"] as? [[String: Any]] {
            for b in rawBadges {
                let name = (b["name"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                if name.isEmpty { continue }
                if name == "置顶" || name == "顶" {
                    isPinned = true
                    continue
                }
                // 过滤广告角标
                if name == "广告" || name == "推广" { return nil }
                let hex = (b["v2DayColor"] as? String) ?? (b["color"] as? String) ?? "2A9DF4"
                badges.append(HomeNewsBadge(name: name, colorHex: hex))
            }
        }

        return HomeNewsItem(
            nid: nid,
            tid: tid,
            title: title,
            img: img,
            replies: replies,
            lights: lights,
            isPinned: isPinned,
            badges: badges,
            isVideo: isVideo,
            publishTime: publishTime,
            addTime: addTime
        )
    }

    /// 步行街官方移动端流（m.hupu.com/api/v2/bbs/walkingStreet/threads）。
    func fetchWalkingStreet(cursor: String?) async throws -> (posts: [Post], nextCursor: String?, hasMore: Bool) {
        var urlStr = "https://m.hupu.com/api/v2/bbs/walkingStreet/threads"
        if let cursor, !cursor.isEmpty {
            let encoded = cursor.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? cursor
            urlStr += "?cursor=\(encoded)"
        }
        guard let url = URL(string: urlStr) else { return ([], nil, false) }
        var request = URLRequest(url: url)
        // 切频道/刷新必须真发请求：同 tagCode+preCount 的 URL 若走
        // URLSession HTTP 缓存会拿到旧响应，看起来像列表没更新
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.timeoutInterval = 18
        request.setValue(Self.mobileWebUA, forHTTPHeaderField: "User-Agent")
        request.setValue("zh-CN,zh;q=0.9", forHTTPHeaderField: "Accept-Language")

        let (data, _) = try await URLSession.shared.data(for: request)
        guard let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let d = root["data"] as? [String: Any],
              let list = d["threadList"] as? [[String: Any]] else {
            return ([], nil, false)
        }

        var posts: [Post] = []
        var seen = Set<String>()
        var lastCursor: String?
        for item in list {
            guard let tid = Self.stringValue(item["tid"]), !tid.isEmpty, seen.insert(tid).inserted else { continue }
            let title = (item["title"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            guard !title.isEmpty else { continue }
            var pics: [String] = []
            if let rawPics = item["picList"] as? [[String: Any]] {
                for p in rawPics {
                    let u = Self.normalizeURL((p["url"] as? String) ?? "")
                    if !u.isEmpty { pics.append(u) }
                }
            }
            let replies = Self.intValue(item["replies"]) ?? 0
            let rec = Self.intValue(item["recommendCount"]) ?? 0
            let username = (item["userName"] as? String) ?? ""
            let time = (item["time"] as? String) ?? ""
            let isVideo = (item["videoThread"] as? Bool) ?? false
            let topicId = Int32(Self.intValue(item["topicId"]) ?? 1)
            let label = (item["topicName"] as? String) ?? "步行街"
            posts.append(
                Post(
                    tid: tid,
                    title: title,
                    url: "https://m.hupu.com/bbs/\(tid).html",
                    label: label,
                    lights: Int32(rec),
                    replies: Int32(replies),
                    type: "",
                    images: pics,
                    isNews: false,
                    username: username,
                    recommendNum: Int32(rec),
                    time: time,
                    isVideo: isVideo,
                    isVote: false,
                    hotReplyAuthor: "",
                    hotReplyContent: "",
                    hotReplyLights: 0,
                    videoDuration: "",
                    topicId: topicId,
                    visits: 0
                )
            )
            if let stamp = Self.stringValue(item["lastPostTime"]) ?? Self.stringValue(item["createTime"]) {
                lastCursor = stamp
            }
        }
        let nextPage = (d["nextPage"] as? Bool) ?? false
        let stampCursor = Self.stringValue(d["stamp"]).flatMap { $0 == "0" ? nil : $0 }
        let nextCursor = stampCursor ?? lastCursor ?? (posts.isEmpty ? nil : String(Int(Date().timeIntervalSince1970) - posts.count * 120))
        return (posts, nextCursor, nextPage && !posts.isEmpty)
    }

    // MARK: - 分频道隔离赛程（绝不混放其他赛事）

    // MARK: - Helpers

    private static func extractTid(from link: String) -> String? {
        guard let range = link.range(of: #"(?:topic|bbs)/(\d+)"#, options: .regularExpression) else { return nil }
        let matched = link[range]
        return matched.split(separator: "/").last.map(String.init)
    }

    fileprivate static func normalizeURL(_ raw: String) -> String {
        let s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.hasPrefix("https://") { return s }
        if s.hasPrefix("http://") { return "https://" + s.dropFirst(7) }
        if s.hasPrefix("//") { return "https:" + s }
        return ""
    }

    fileprivate static func stringValue(_ any: Any?) -> String? {
        if let s = any as? String { return s }
        if let n = any as? NSNumber { return n.stringValue }
        return nil
    }

    fileprivate static func intValue(_ any: Any?) -> Int? {
        if let n = any as? NSNumber { return n.intValue }
        if let s = any as? String { return Int(s) }
        return nil
    }

    fileprivate static func int64Value(_ any: Any?) -> Int64? {
        if let n = any as? NSNumber { return n.int64Value }
        if let s = any as? String { return Int64(s) }
        return nil
    }
}

// MARK: - 联赛数据榜（球队战绩排行 + 球员数据榜）

extension Array {
    func unique<Key: Hashable>(by key: (Element) -> Key) -> [Element] {
        var seen = Set<Key>()
        return filter { seen.insert(key($0)).inserted }
    }
}
