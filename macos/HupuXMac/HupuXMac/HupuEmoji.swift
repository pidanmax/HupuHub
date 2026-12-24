//
//  HupuEmoji.swift
//  HupuXMac
//
//  虎扑特色表情：官方回复里表情以 [奸笑] 这类文本标记提交，
//  服务端渲染成表情图。面板点选后把标记插入输入框，可继续输入。
//

import SwiftUI

struct HupuEmoji: Identifiable {
    let name: String
    /// 面板里展示的字形（无可靠官方图 URL 时用字形，避免破图）
    let glyph: String
    /// 已核实的官方表情图（目前仅奸笑有确切 CDN 地址）
    var imageURL: String? = nil
    var id: String { name }
    var marker: String { "[\(name)]" }
}

enum HupuEmojis {
    static let all: [HupuEmoji] = [
        HupuEmoji(name: "滑稽", glyph: "😏"),
        HupuEmoji(name: "奸笑", glyph: "😈",
                  imageURL: "https://w1.hoopchina.com.cn/games/static/bbs-pc-web//_next/static/media/jianxiao.e84d3f1d.png"),
        HupuEmoji(name: "捂脸", glyph: "🤦"),
        HupuEmoji(name: "狗头", glyph: "🐶"),
        HupuEmoji(name: "doge", glyph: "🐕"),
        HupuEmoji(name: "吃瓜", glyph: "🍉"),
        HupuEmoji(name: "点赞", glyph: "👍"),
        HupuEmoji(name: "哭笑", glyph: "😂"),
        HupuEmoji(name: "大哭", glyph: "😭"),
        HupuEmoji(name: "偷笑", glyph: "🤭"),
        HupuEmoji(name: "坏笑", glyph: "😼"),
        HupuEmoji(name: "尴尬", glyph: "😅"),
        HupuEmoji(name: "无语", glyph: "😑"),
        HupuEmoji(name: "惊讶", glyph: "😲"),
        HupuEmoji(name: "愤怒", glyph: "😡"),
        HupuEmoji(name: "鄙视", glyph: "🙄"),
        HupuEmoji(name: "害羞", glyph: "☺️"),
        HupuEmoji(name: "得意", glyph: "😎"),
        HupuEmoji(name: "疑问", glyph: "🤔"),
        HupuEmoji(name: "汗", glyph: "💦"),
        HupuEmoji(name: "晕", glyph: "😵"),
        HupuEmoji(name: "吐", glyph: "🤮"),
        HupuEmoji(name: "爱心", glyph: "❤️"),
        HupuEmoji(name: "火", glyph: "🔥"),
        HupuEmoji(name: "玫瑰", glyph: "🌹"),
        HupuEmoji(name: "啤酒", glyph: "🍺"),
        HupuEmoji(name: "篮球", glyph: "🏀"),
        HupuEmoji(name: "足球", glyph: "⚽"),
        HupuEmoji(name: "666", glyph: "6️⃣"),
        HupuEmoji(name: "跪了", glyph: "🧎"),
        HupuEmoji(name: "抱拳", glyph: "🙏"),
        HupuEmoji(name: "握手", glyph: "🤝"),
        HupuEmoji(name: "鼓掌", glyph: "👏"),
        HupuEmoji(name: "加油", glyph: "💪"),
        HupuEmoji(name: "睡", glyph: "😴"),
        HupuEmoji(name: "钱", glyph: "💰")
    ]
}

/// 回复栏表情按钮：弹出网格面板，点选插入 [表情名] 标记。
struct EmojiPickerButton: View {
    @Binding var text: String
    @State private var showing = false

    var body: some View {
        Button {
            showing.toggle()
        } label: {
            Image(systemName: "face.smiling")
                .scaledFont(17)
                .foregroundStyle(showing ? Color.hupuRed : Color.secondary)
        }
        .buttonStyle(.plain)
        .help("插入虎扑表情")
        .popover(isPresented: $showing, arrowEdge: .bottom) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("虎扑表情").scaledFont(13, weight: .bold)
                    Spacer()
                    Button("完成") { showing = false }
                        .buttonStyle(.link)
                        .scaledFont(12)
                }
                LazyVGrid(
                    columns: Array(repeating: GridItem(.fixed(58), spacing: 6),
                                   count: 6),
                    spacing: 6
                ) {
                    ForEach(HupuEmojis.all) { emoji in
                        Button {
                            text += emoji.marker
                        } label: {
                            VStack(spacing: 2) {
                                emojiImage(emoji)
                                    .frame(width: 30, height: 30)
                                Text(emoji.name)
                                    .scaledFont(10)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                            .frame(width: 58, height: 52)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .help("插入\(emoji.marker)")
                    }
                }
            }
            .padding(14)
        }
    }

    @ViewBuilder
    private func emojiImage(_ emoji: HupuEmoji) -> some View {
        if let urlString = emoji.imageURL, let url = URL(string: urlString) {
            AsyncImage(url: url) { phase in
                if let image = phase.image {
                    image.resizable().scaledToFit()
                } else {
                    Text(emoji.glyph).scaledFont(24)
                }
            }
        } else {
            Text(emoji.glyph).scaledFont(24)
        }
    }
}
