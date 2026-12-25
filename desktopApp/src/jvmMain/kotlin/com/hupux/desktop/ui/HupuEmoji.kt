package com.hupux.desktop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.hupux.desktop.ui.theme.CardBg
import com.hupux.desktop.ui.theme.HupuRed
import com.hupux.desktop.ui.theme.TextPrimary
import com.hupux.desktop.ui.theme.TextSecondary

/**
 * 虎扑特色表情：官方回复里表情以 [奸笑] 这类文本标记提交，
 * 服务端渲染成表情图。面板点选后把标记插入输入框，可继续输入。
 * 与 Mac 版 HupuEmoji.swift 一比一对应（36 个）。
 */
data class HupuEmoji(
    val name: String,
    /** 面板里展示的字形（无可靠官方图 URL 时用字形，避免破图） */
    val glyph: String,
    /** 已核实的官方表情图（目前仅奸笑有确切 CDN 地址） */
    val imageUrl: String? = null
) {
    val marker: String get() = "[$name]"
}

object HupuEmojis {
    val all: List<HupuEmoji> = listOf(
        HupuEmoji("滑稽", "😏"),
        HupuEmoji(
            "奸笑", "😈",
            "https://w1.hoopchina.com.cn/games/static/bbs-pc-web//_next/static/media/jianxiao.e84d3f1d.png"
        ),
        HupuEmoji("捂脸", "🤦"),
        HupuEmoji("狗头", "🐶"),
        HupuEmoji("doge", "🐕"),
        HupuEmoji("吃瓜", "🍉"),
        HupuEmoji("点赞", "👍"),
        HupuEmoji("哭笑", "😂"),
        HupuEmoji("大哭", "😭"),
        HupuEmoji("偷笑", "🤭"),
        HupuEmoji("坏笑", "😼"),
        HupuEmoji("尴尬", "😅"),
        HupuEmoji("无语", "😑"),
        HupuEmoji("惊讶", "😲"),
        HupuEmoji("愤怒", "😡"),
        HupuEmoji("鄙视", "🙄"),
        HupuEmoji("害羞", "☺️"),
        HupuEmoji("得意", "😎"),
        HupuEmoji("疑问", "🤔"),
        HupuEmoji("汗", "💦"),
        HupuEmoji("晕", "😵"),
        HupuEmoji("吐", "🤮"),
        HupuEmoji("爱心", "❤️"),
        HupuEmoji("火", "🔥"),
        HupuEmoji("玫瑰", "🌹"),
        HupuEmoji("啤酒", "🍺"),
        HupuEmoji("篮球", "🏀"),
        HupuEmoji("足球", "⚽"),
        HupuEmoji("666", "6️⃣"),
        HupuEmoji("跪了", "🧎"),
        HupuEmoji("抱拳", "🙏"),
        HupuEmoji("握手", "🤝"),
        HupuEmoji("鼓掌", "👏"),
        HupuEmoji("加油", "💪"),
        HupuEmoji("睡", "😴"),
        HupuEmoji("钱", "💰")
    )

    private val byName: Map<String, HupuEmoji> = all.associateBy { it.name }

    fun byName(name: String): HupuEmoji? = byName[name]
}

/** 表情面板：6 列网格，点选回调插入 [表情名] 标记（不自动关闭，可连选）。 */
@Composable
fun HupuEmojiPanel(
    onPick: (HupuEmoji) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.widthIn(max = 396.dp).fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = CardBg,
        shadowElevation = 8.dp
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "虎扑表情",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onClose) {
                    Text("完成", fontSize = 12.sp, color = HupuRed)
                }
            }
            Spacer(Modifier.height(6.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().height(312.dp)
            ) {
                items(HupuEmojis.all) { emoji ->
                    Column(
                        modifier = Modifier
                            .size(width = 58.dp, height = 52.dp)
                            .clickable { onPick(emoji) }
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            Modifier.size(30.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (emoji.imageUrl != null) {
                                AsyncImage(
                                    model = emoji.imageUrl,
                                    contentDescription = emoji.name,
                                    modifier = Modifier.size(30.dp)
                                )
                            } else {
                                Text(emoji.glyph, fontSize = 24.sp)
                            }
                        }
                        Text(
                            emoji.name,
                            fontSize = 10.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
