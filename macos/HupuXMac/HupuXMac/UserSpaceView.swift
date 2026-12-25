//
//  UserSpaceView.swift
//  HupuXMac
//
//  虎扑网友个人中心：点头像/昵称进入。顶部用户信息卡（头像、
//  昵称、等级、属地、注册时间）、数据行（关注/粉丝/发帖/回帖/
//  被推荐/被点亮）、帖子/回复标签页（官方 App 排版）。
//

import Shared
import Combine
import SwiftUI

/// 头像/昵称点进个人中心；uid 为空时原样展示不可点。
struct UserSpaceLink<Label: View>: View {
    let uid: String
    @ViewBuilder var label: () -> Label

    var body: some View {
        if uid.isEmpty {
            label()
        } else {
            NavigationLink {
                UserSpaceView(uid: uid)
            } label: {
                label().contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .help("查看个人中心")
        }
    }
}

struct UserSpaceView: View {
    let uid: String
    @State private var profile: UserProfile?
    @State private var loading = true
    @State private var tab = 0   // 0=帖子 1=回复

    var body: some View {
        VStack(spacing: 0) {
            // 顶栏全宽：返回钮恒在 x=12，不随内容限宽居中漂移
            DetailTopBar(title: "个人中心")
            VStack(spacing: 0) {
                headerCard
                    .padding(.horizontal, 16)
                    .padding(.top, 12)
                tabBar
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
                Divider()
                // 两列表都保留，切换不丢已加载内容
                ZStack {
                    UserThreadListView(uid: uid, embedded: true)
                        .opacity(tab == 0 ? 1 : 0)
                        .allowsHitTesting(tab == 0)
                        .disabled(tab != 0)
                    UserReplyListView(uid: uid, embedded: true)
                        .opacity(tab == 1 ? 1 : 0)
                        .allowsHitTesting(tab == 1)
                        .disabled(tab != 1)
                }
            }
            .frame(maxWidth: 860)
            .frame(maxWidth: .infinity)
        }
        .task { await loadProfile() }
    }

    private func loadProfile() async {
        if let fetched = try? await Deps.shared.desktopScraper
            .fetchUserProfile(uid: uid), !fetched.nickname.isEmpty {
            profile = fetched
        }
        loading = false
    }

    // MARK: 顶部用户信息卡

    private var headerCard: some View {
        VStack(spacing: 14) {
            HStack(spacing: 14) {
                AsyncImage(url: URL(string: profile?.avatar ?? "")) { phase in
                    if let image = phase.image {
                        image.resizable().scaledToFill()
                    } else {
                        Color.secondary.opacity(0.12)
                    }
                }
                .frame(width: 68, height: 68)
                .clipShape(Circle())
                .overlay(Circle().stroke(Color.hupuRed.opacity(0.45),
                                         lineWidth: 2))

                VStack(alignment: .leading, spacing: 5) {
                    HStack(spacing: 8) {
                        Text(profile?.nickname ?? (loading ? "加载中…" : "虎扑网友"))
                            .scaledFont(19, weight: .bold)
                            .lineLimit(1)
                        if let level = profile?.levelDesc, !level.isEmpty {
                            StatusBadge(text: level, color: .orange)
                        }
                    }
                    Text("ID \(uid)")
                        .scaledFont(12)
                        .foregroundStyle(.secondary)
                    HStack(spacing: 10) {
                        if let location = profile?.location, !location.isEmpty {
                            Label(location, systemImage: "mappin.and.ellipse")
                        }
                        if let reg = profile?.regTimeStr, !reg.isEmpty {
                            Label(reg, systemImage: "calendar")
                        }
                        if let reputation = profile?.reputation, reputation > 0 {
                            Label("声望 \(reputation)", systemImage: "rosette")
                        }
                    }
                    .scaledFont(11)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                }
                Spacer()
            }

            if let profile {
                HStack(spacing: 0) {
                    stat("关注", profile.followCount)
                    stat("粉丝", profile.beFollowCount)
                    stat("发帖", profile.postCount)
                    stat("回帖", profile.replyCount)
                    stat("被推荐", profile.beRecommendCount)
                    stat("被点亮", profile.beLightCount)
                }
            } else if loading {
                ProgressView().controlSize(.small)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle(cornerRadius: 16)
    }

    private func stat(_ label: String, _ value: Int32) -> some View {
        VStack(spacing: 3) {
            Text("\(value)")
                .scaledFont(16, weight: .bold, monospacedDigit: true)
            Text(label)
                .scaledFont(11)
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
    }

    // MARK: 标签页

    private var tabBar: some View {
        HStack(spacing: 8) {
            tabPill("帖子", index: 0)
            tabPill("回复", index: 1)
            Spacer()
        }
    }

    private func tabPill(_ title: String, index: Int) -> some View {
        let selected = tab == index
        return Button {
            tab = index
        } label: {
            Text(title)
                .scaledFont(13, weight: selected ? .bold : .medium)
                .foregroundStyle(selected ? .white : .primary)
                .padding(.horizontal, 22)
                .padding(.vertical, 7)
                .background(selected ? Color.hupuRed
                                     : Color.secondary.opacity(0.08),
                            in: Capsule())
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}
