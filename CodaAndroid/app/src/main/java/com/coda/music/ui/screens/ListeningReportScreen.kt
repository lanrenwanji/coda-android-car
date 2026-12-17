package com.coda.music.ui.screens
import com.coda.music.ui.components.LocalChromeClearance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.ui.CodaState
import com.coda.music.ui.components.CoverImage
import com.coda.music.ui.components.formatCount
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme

@Composable
fun ListeningReportScreen(state: CodaState, onBack: () -> Unit) {
    val palette = Coda.colors
    val stats by state.container.library.stats.collectAsState()
    val history by state.container.library.history.collectAsState()

    val totalSeconds = stats.values.sumOf { it.seconds }
    val totalPlays = stats.values.sumOf { it.playCount }
    val topSongs = stats.values.sortedByDescending { it.playCount }.take(12)
    val topArtists = stats.values
        .flatMap { stat -> stat.song.artists.map { it.name to stat.playCount } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, values) -> values.sum() }
        .entries
        .sortedByDescending { it.value }
        .take(6)
    val bySource = stats.values
        .groupBy { it.song.sourceId }
        .mapValues { (_, values) -> values.sumOf { it.playCount } }
        .entries
        .sortedByDescending { it.value }

    LazyColumn(
        Modifier.fillMaxSize().background(Color.Transparent),
        contentPadding = PaddingValues(bottom = 40.dp + LocalChromeClearance.current),
    ) {
        item { DetailTopBar("听歌报告", onBack = onBack) }
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(Theme.Radius.panel))
                    .background(
                        Brush.linearGradient(
                            listOf(palette.accent, palette.accent.copy(alpha = 0.7f)),
                        ),
                    )
                    .padding(20.dp),
            ) {
                Text("累计收听", fontSize = 12.sp, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f))
                Spacer(Modifier.height(4.dp))
                Text(
                    formatMinutes(totalSeconds),
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = androidx.compose.ui.graphics.Color.White,
                )
                Spacer(Modifier.height(10.dp))
                Row {
                    StatPill("${formatCount(totalPlays.toLong())} 次播放")
                    Spacer(Modifier.width(8.dp))
                    StatPill("${history.size} 首最近")
                }
            }
        }

        if (stats.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 60.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("还没有数据", fontSize = 15.sp, color = palette.text)
                    Spacer(Modifier.height(4.dp))
                    Text("多听几首歌，这里会长出你的口味。", fontSize = 12.sp, color = palette.tertiary)
                }
            }
        }

        if (topArtists.isNotEmpty()) {
            item { SectionLabel("最常听") }
            item {
                LazyRowOfArtists(topArtists)
            }
        }

        if (bySource.isNotEmpty()) {
            item { SectionLabel("来源分布") }
            itemsIndexed(bySource) { _, entry ->
                val max = bySource.first().value.coerceAtLeast(1)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        entry.key,
                        fontSize = 12.sp,
                        color = palette.secondary,
                        modifier = Modifier.width(78.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.separator),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth((entry.value.toFloat() / max).coerceIn(0.04f, 1f))
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.accent),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("${entry.value}", fontSize = 11.sp, color = palette.tertiary)
                }
            }
        }

        if (topSongs.isNotEmpty()) {
            item { SectionLabel("听得最多") }
            itemsIndexed(topSongs) { index, stat ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${index + 1}",
                        fontSize = 13.sp,
                        fontWeight = if (index < 3) FontWeight.Bold else FontWeight.Normal,
                        color = if (index < 3) palette.accent else palette.tertiary,
                        modifier = Modifier.width(24.dp),
                    )
                    CoverImage(
                        url = stat.song.coverUrl,
                        modifier = Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)),
                        corner = 8.dp,
                        placeholderSeed = stat.song.title,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stat.song.title,
                            fontSize = 14.sp,
                            color = palette.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            stat.song.artistText,
                            fontSize = 11.sp,
                            color = palette.tertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text("${stat.playCount} 次", fontSize = 11.sp, color = palette.secondary)
                }
            }
        }
    }
}

@Composable
private fun StatPill(text: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.18f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(text, fontSize = 11.sp, color = androidx.compose.ui.graphics.Color.White)
    }
}

@Composable
private fun LazyRowOfArtists(artists: List<Map.Entry<String, Int>>) {
    val palette = Coda.colors
    androidx.compose.foundation.lazy.LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(artists.size) { index ->
            val entry = artists[index]
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(76.dp)) {
                CoverImage(
                    url = null,
                    modifier = Modifier.size(64.dp).clip(androidx.compose.foundation.shape.CircleShape),
                    corner = 32.dp,
                    placeholderSeed = entry.key,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    entry.key,
                    fontSize = 12.sp,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("${entry.value} 次", fontSize = 10.sp, color = palette.tertiary)
            }
        }
    }
}

private fun formatMinutes(seconds: Long): String {
    val minutes = seconds / 60
    return when {
        minutes >= 60 -> "${minutes / 60} 小时 ${minutes % 60} 分"
        minutes > 0 -> "$minutes 分钟"
        else -> "$seconds 秒"
    }
}
