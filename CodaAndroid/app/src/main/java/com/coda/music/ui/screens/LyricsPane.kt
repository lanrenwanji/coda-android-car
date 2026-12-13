package com.coda.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import com.coda.music.ui.icons.Icon
import com.coda.music.ui.icons.Sf
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.data.lyrics.LyricLine
import com.coda.music.data.lyrics.LyricsTimeline
import com.coda.music.playback.PlaybackUiState
import com.coda.music.ui.CodaState
import com.coda.music.ui.theme.Theme

/**
 * Word level lyric view. Active line is centred, sung words go solid white and
 * the word currently being sung is tinted with the accent colour, mirroring the
 * karaoke highlight of the SwiftUI player.
 */
@Composable
fun LyricsPane(
    state: CodaState,
    playback: PlaybackUiState,
    modifier: Modifier = Modifier,
    onTap: (() -> Unit)? = null,
) {
    val song = playback.song ?: return
    var timeline by remember(song.uid) { mutableStateOf<LyricsTimeline?>(null) }
    var loading by remember(song.uid) { mutableStateOf(true) }
    var reloads by remember(song.uid) { mutableStateOf(0) }

    LaunchedEffect(song.uid, reloads) {
        loading = true
        timeline = runCatching { state.container.lyrics.lyrics(song, forceRefresh = reloads > 0) }.getOrNull()
        loading = false
    }

    val listState = rememberLazyListState()
    val position = (playback.positionMs + 40L).coerceAtLeast(0L)
    val activeIndex = timeline?.activeIndex(position) ?: -1

    LaunchedEffect(activeIndex, timeline) {
        val tl = timeline ?: return@LaunchedEffect
        if (activeIndex in tl.lines.indices) {
            runCatching { listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0)) }
        }
    }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Sf.quote_bubble, null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(14.dp))
            Spacer(Modifier.size(6.dp))
            Text(
                timeline?.let { if (it.instrumental) "纯音乐" else "歌词" } ?: "歌词",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.weight(1f),
            )
            if (onTap != null) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).clickable(onClick = onTap),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Sf.xmark, "收起歌词", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
                }
            }
        }

        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            when {
                loading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White.copy(alpha = 0.5f), strokeWidth = 2.dp)
                    Spacer(Modifier.height(12.dp))
                    Text("正在获取歌词", fontSize = 13.sp, color = Color.White.copy(alpha = 0.5f))
                }

                timeline == null || timeline!!.isEmpty -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(Sf.quote_bubble, null, tint = Color.White.copy(alpha = 0.25f), modifier = Modifier.size(30.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "这首歌还没有歌词",
                        fontSize = 14.sp,
                        color = Color.White.copy(alpha = 0.62f),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "歌词由插件提供，可在设置里安装歌词插件",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.35f),
                        textAlign = TextAlign.Center,
                    )
                }

                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 90.dp, horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(timeline!!.lines) { index, line ->
                        LyricRow(
                            line = line,
                            active = index == activeIndex,
                            position = position,
                            onSeek = { state.container.player.seekTo(line.startMs) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricRow(line: LyricLine, active: Boolean, position: Long, onSeek: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
            .clickable(onClick = onSeek)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = line.styled(position, active),
            fontSize = if (active) 20.sp else 17.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            lineHeight = if (active) 28.sp else 24.sp,
            textAlign = TextAlign.Center,
            color = if (active) Color.White else Color.White.copy(alpha = 0.38f),
        )
        line.translation?.takeIf { it.isNotBlank() && active }?.let {
            Text(
                it,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.55f),
                textAlign = TextAlign.Center,
            )
        }
        line.romanization?.takeIf { it.isNotBlank() && active }?.let {
            Text(
                it,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.4f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun LyricLine.styled(position: Long, active: Boolean): AnnotatedString {
    if (!active) return AnnotatedString(text)
    if (words.isEmpty()) {
        return buildAnnotatedString {
            val ratio = if (durationMs <= 0) 1f else ((position - startMs).toFloat() / durationMs).coerceIn(0f, 1f)
            withStyle(SpanStyle(color = Color.White)) {
                append(text)
            }
            // A subtle accent underline effect is not possible on plain text; keep alpha ramp.
            if (ratio < 0f) withStyle(SpanStyle(color = Color.White)) { append("") }
        }
    }
    return buildAnnotatedString {
        words.forEach { word ->
            val color = when {
                position >= word.startMs + word.durationMs -> Color.White
                position >= word.startMs -> Theme.accent
                else -> Color.White.copy(alpha = 0.42f)
            }
            withStyle(SpanStyle(color = color)) { append(word.text) }
        }
    }
}
