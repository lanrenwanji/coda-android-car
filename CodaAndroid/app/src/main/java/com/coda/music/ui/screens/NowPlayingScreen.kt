package com.coda.music.ui.screens
import androidx.compose.ui.unit.dp
import com.coda.music.ui.icons.SfSymbol
import com.coda.music.ui.icons.Sf
import com.coda.music.ui.icons.Icon

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.coda.music.data.model.PlayMode
import com.coda.music.data.model.Quality
import com.coda.music.playback.PlaybackUiState
import com.coda.music.ui.CodaState
import com.coda.music.ui.components.CoverImage
import com.coda.music.ui.components.liquidGlass
import com.coda.music.ui.components.glassContainer
import com.coda.music.ui.components.plainCard
import com.coda.music.ui.components.formatDuration
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme

@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
fun NowPlayingScreen(
    state: CodaState,
    onDismiss: () -> Unit,
    onOpenComments: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val playback by state.container.player.state.collectAsState()
    val song = playback.song ?: return
    val library = state.container.library
    val liked = library.isLiked(song)
    val configuration = LocalConfiguration.current

    var showLyrics by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    Box(Modifier.fillMaxSize()) {
        FlowingBackdrop(coverUrl = song.coverUrl)

        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        // 自适应版式：宽屏/横屏左右分栏（左封面与控制、右歌词），竖屏上下叠放；
        // 高度很紧时自动收起音量与底部次要动作，保证任何分辨率都不溢出。
        val compactHeight = maxHeight < 480.dp
        val tight = maxHeight < 430.dp
        val twoPane = (maxWidth >= 720.dp && maxWidth >= maxHeight * 1.15f) ||
            (maxWidth >= 1000.dp && maxHeight >= 520.dp)
        val horizontalPad = when {
            twoPane && maxWidth >= 1400.dp -> 64.dp
            twoPane -> 32.dp
            maxWidth >= 600.dp -> 32.dp
            else -> 18.dp
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = horizontalPad),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(if (compactHeight) 2.dp else 6.dp))
            // 顶部抓手：iPhone 播放页没有标题栏，只有一条可下拉关闭的小胶囊。
            var dragAccum by remember { mutableFloatStateOf(0f) }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(if (compactHeight) 18.dp else 24.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragAccum > 70f) onDismiss()
                                dragAccum = 0f
                            },
                            onDragCancel = { dragAccum = 0f },
                        ) { _, delta ->
                            dragAccum += delta
                        }
                    }
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .width(36.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.34f)),
                )
            }

            if (twoPane) {
                // 大横屏/车机：左栏 = 封面 + 曲目 + 进度 + 走带 + 音量；右栏 = 歌词。
                Row(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        Modifier.weight(0.46f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BoxWithConstraints(
                            Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            val side = minOf(maxWidth, maxHeight).coerceAtLeast(56.dp)
                            Artwork(
                                coverUrl = song.coverUrl,
                                modifier = Modifier.size(side),
                                onClick = { showLyrics = !showLyrics },
                            )
                        }
                        Spacer(Modifier.height(if (compactHeight) 4.dp else 12.dp))
                        TrackLine(state, playback, liked, compact = compactHeight)
                        Spacer(Modifier.height(if (compactHeight) 0.dp else 8.dp))
                        PlayerProgress(state = state, playback = playback)
                        Spacer(Modifier.height(if (compactHeight) 0.dp else 4.dp))
                        TransportRow(state, playback, compact = compactHeight)
                        if (!tight) {
                            Spacer(Modifier.height(2.dp))
                            VolumeRow(state)
                            Spacer(Modifier.height(6.dp))
                            BottomActions(
                                state = state,
                                playback = playback,
                                showLyrics = showLyrics,
                                onToggleLyrics = { showLyrics = !showLyrics },
                                onOpenComments = onOpenComments,
                                onOpenQueue = onOpenQueue,
                                hideActions = true,
                            )
                        }
                    }
                    Spacer(Modifier.width(if (compactHeight) 20.dp else 40.dp))
                    Column(Modifier.weight(0.54f).fillMaxHeight()) {
                        LyricsPane(
                            state = state,
                            playback = playback,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            onTap = onOpenComments,
                        )
                        if (!tight) Spacer(Modifier.height(10.dp))
                    }
                }
                if (!tight) Spacer(Modifier.height(8.dp))
            } else if (showLyrics) {
                CompactTrackHeader(state, playback, liked)
                Spacer(Modifier.height(if (compactHeight) 6.dp else 10.dp))
                LyricsPane(
                    state = state,
                    playback = playback,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    onTap = { showLyrics = false },
                )
                Spacer(Modifier.height(if (compactHeight) 4.dp else 10.dp))
                PlayerProgress(state = state, playback = playback)
                Spacer(Modifier.height(if (compactHeight) 2.dp else 8.dp))
                TransportRow(state, playback, compact = compactHeight)
                if (!tight) {
                    Spacer(Modifier.height(4.dp))
                    VolumeRow(state)
                    Spacer(Modifier.height(10.dp))
                    BottomActions(
                        state = state,
                        playback = playback,
                        showLyrics = showLyrics,
                        onToggleLyrics = { showLyrics = !showLyrics },
                        onOpenComments = onOpenComments,
                        onOpenQueue = onOpenQueue,
                    )
                    Spacer(Modifier.height(14.dp))
                }
            } else {
                BoxWithConstraints(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    val side = minOf(maxWidth, maxHeight).coerceAtLeast(56.dp)
                    Artwork(
                        coverUrl = song.coverUrl,
                        modifier = Modifier.size(side),
                        onClick = { showLyrics = true },
                    )
                }
                Spacer(Modifier.height(if (compactHeight) 8.dp else 16.dp))
                TrackLine(state, playback, liked, compact = compactHeight)
                Spacer(Modifier.height(if (compactHeight) 2.dp else 8.dp))
                PlayerProgress(state = state, playback = playback)
                Spacer(Modifier.height(if (compactHeight) 2.dp else 10.dp))
                TransportRow(state, playback, compact = compactHeight)
                if (!tight) {
                    Spacer(Modifier.height(4.dp))
                    VolumeRow(state)
                    Spacer(Modifier.height(14.dp))
                    BottomActions(
                        state = state,
                        playback = playback,
                        showLyrics = showLyrics,
                        onToggleLyrics = { showLyrics = !showLyrics },
                        onOpenComments = onOpenComments,
                        onOpenQueue = onOpenQueue,
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
        }
    }
}

@Composable
private fun Artwork(coverUrl: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .aspectRatio(1f)
            .shadow(18.dp, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        CoverImage(
            url = coverUrl,
            modifier = Modifier.fillMaxSize(),
            corner = 10.dp,
        )
    }
}

/** 歌词模式下的紧凑曲目头：56pt 封面 + 标题/艺人 + 右侧操作。 */
@Composable
private fun CompactTrackHeader(state: CodaState, playback: PlaybackUiState, liked: Boolean) {
    val song = playback.song ?: return
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(
            url = song.coverUrl,
            modifier = Modifier.size(56.dp).shadow(10.dp, RoundedCornerShape(8.dp)),
            corner = 8.dp,
            placeholderSeed = song.title,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.artistText.ifBlank { "未知歌手" },
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconAction(Sf.text_badge_plus, "加入歌单") { state.playlistPickerFor = song }
        IconAction(
            if (liked) Sf.heart_fill else Sf.heart,
            "收藏",
            tint = if (liked) Theme.accent else Color.White,
        ) {
            state.container.library.toggleLike(song)
        }
        IconAction(Sf.ellipsis, "更多") { state.songMenu = song }
    }
}

@Composable
private fun TrackLine(state: CodaState, playback: PlaybackUiState, liked: Boolean, compact: Boolean = false) {
    val song = playback.song ?: return
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                fontSize = if (compact) 18.sp else 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.artistText.ifBlank { "未知歌手" },
                fontSize = if (compact) 12.sp else 15.sp,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconAction(Sf.text_badge_plus, "加入歌单") { state.playlistPickerFor = song }
        IconAction(
            if (liked) Sf.heart_fill else Sf.heart,
            "收藏",
            tint = if (liked) Theme.accent else Color.White,
        ) {
            state.container.library.toggleLike(song)
        }
        IconAction(Sf.ellipsis, "更多") { state.songMenu = song }
    }
}

@Composable
private fun PlayerProgress(state: CodaState, playback: PlaybackUiState) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val position = if (dragging) dragValue else playback.positionMs.toFloat()
    val duration = playback.durationMs.coerceAtLeast(1L).toFloat()
    GlassBar(
        fraction = (position / duration).coerceIn(0f, 1f),
        onPreview = {
            dragging = true
            dragValue = it * duration
        },
        onCommit = {
            dragging = false
            dragValue = it * duration
            state.container.player.seekTo((it * duration).toLong())
        },
        onCancel = { dragging = false },
    )
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            formatDuration(position.toLong()),
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.72f),
        )
        Spacer(Modifier.weight(1f))
        QualityPill(playback.quality) { picked ->
            state.container.player.changeQuality(picked)
            state.showToast("已切换到${Quality.titleOf(picked)}，正在重新解析")
        }
        Spacer(Modifier.weight(1f))
        Text(
            "-${formatDuration((duration - position).toLong().coerceAtLeast(0))}",
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.72f),
        )
    }
}

/**
 * 自绘玻璃条：一根玻璃管 + 一颗玻璃珠，拖动时整条像液体在管里走。
 * 进度条和音量条共用，只换管径和珠子大小。
 */
@Composable
private fun GlassBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    tubeHeight: Dp = 8.dp,
    beadSize: Dp = 18.dp,
    onPreview: (Float) -> Unit,
    onCommit: (Float) -> Unit,
    onCancel: () -> Unit,
) {
    var widthPx by remember { mutableIntStateOf(1) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val beadPx = with(LocalDensity.current) { beadSize.toPx() }
    val shown = (if (dragging) dragFraction else fraction).coerceIn(0f, 1f)

    Box(
        modifier
            .fillMaxWidth()
            .height(beadSize + 12.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(widthPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    dragging = true
                    dragFraction = (down.position.x / widthPx).coerceIn(0f, 1f)
                    onPreview(dragFraction)
                    var released = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.pressed) {
                            dragFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                            onPreview(dragFraction)
                        } else {
                            released = true
                        }
                        change.consume()
                        if (released) break
                    }
                    dragging = false
                    if (released) onCommit(dragFraction) else onCancel()
                }
            },
    ) {
        // 玻璃管
        Box(
            Modifier
                .fillMaxWidth()
                .height(tubeHeight)
                .align(Alignment.Center)
                .plainCard(
                    corner = tubeHeight / 2,
                    fill = Color.White.copy(alpha = 0.20f),
                ),
        ) {
            // 管里已经走过的液体
            Box(
                Modifier
                    .fillMaxWidth(shown)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.White.copy(alpha = 0.68f), Color.White),
                        ),
                    ),
            )
            // 液面上沿的高光，做成「液面」而不是色块
            Box(
                Modifier
                    .fillMaxWidth(shown)
                    .height(1.6.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.6f)),
            )
            // 管壁：上沿一道反光、下沿压暗，薄薄一根管子也有厚度
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .align(Alignment.TopCenter)
                    .background(Color.White.copy(alpha = 0.42f)),
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.20f)),
            )        }
        // 玻璃珠把手
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((shown * widthPx - beadPx / 2f).roundToInt(), 0) }
                .size(beadSize)
                .shadow(3.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}
@Composable
private fun IconAction(
    icon: SfSymbol,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun QualityPill(quality: String, onPick: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .plainCard(
                    corner = Theme.Glass.pill,
                    fill = Color.White.copy(alpha = 0.16f),
                )
                .clickable { expanded = true }
                .padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                Quality.titleOf(quality),
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.9f),
            )
            Spacer(Modifier.width(3.dp))
            Icon(
                Sf.chevron_down,
                "切换音质",
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(13.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = Color(0xFF232326),
        ) {
            Quality.entries.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Text(
                            item.title,
                            fontSize = 13.sp,
                            color = if (item.id == quality) Theme.accent else Color.White.copy(alpha = 0.9f),
                        )
                    },
                    trailingIcon = {
                        if (item.id == quality) {
                            Icon(Sf.checkmark, null, tint = Theme.accent, modifier = Modifier.size(15.dp))
                        }
                    },
                    onClick = {
                        expanded = false
                        onPick(item.id)
                    },
                )
            }
        }
    }
}

@Composable
private fun TransportRow(state: CodaState, playback: PlaybackUiState, compact: Boolean = false) {
    val controller = state.container.player
    val sideSize = if (compact) 34.dp else 40.dp
    val skipSize = if (compact) 44.dp else 52.dp
    val playSize = if (compact) 52.dp else 60.dp
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val modeIcon = when (playback.mode) {
            PlayMode.SHUFFLE -> Sf.shuffle
            PlayMode.REPEAT_ONE -> Sf.repeat_1
            PlayMode.SEQUENCE -> Sf.repeat
        }
        Box(
            Modifier
                .size(sideSize)
                .plainCard(corner = 10.dp, fill = Color.White.copy(alpha = 0.14f))
                .clickable { controller.cycleMode() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                modeIcon,
                "播放模式",
                tint = if (playback.mode == PlayMode.SEQUENCE) Color.White.copy(alpha = 0.85f) else Theme.accent,
                modifier = Modifier.size(if (compact) 17.dp else 20.dp),
            )
        }
        Box(
            Modifier.size(skipSize).clip(CircleShape).clickable { controller.previous() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Sf.backward_fill, "上一首", tint = Color.White, modifier = Modifier.size(if (compact) 26.dp else 30.dp))
        }
        Box(
            Modifier
                .size(playSize)
                .clip(CircleShape)
                .clickable { controller.togglePlayPause() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (playback.isPlaying) Sf.pause_fill else Sf.play_fill,
                if (playback.isPlaying) "暂停" else "播放",
                tint = Color.White,
                modifier = Modifier.size(if (compact) 32.dp else 36.dp),
            )
        }
        Box(
            Modifier.size(skipSize).clip(CircleShape).clickable { controller.next() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Sf.forward_fill, "下一首", tint = Color.White, modifier = Modifier.size(if (compact) 26.dp else 30.dp))
        }
        IconAction(Sf.list_bullet, "播放队列") { state.showQueue = true }
    }
}

@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
private fun VolumeRow(state: CodaState) {
    var volume by remember { mutableFloatStateOf(state.container.player.player.volume) }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Sf.speaker_1_fill, null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
        GlassBar(
            fraction = volume,
            tubeHeight = 6.dp,
            beadSize = 13.dp,
            onPreview = {
                volume = it
                state.container.player.setVolume(it)
            },
            onCommit = {
                volume = it
                state.container.player.setVolume(it)
            },
            onCancel = {},
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Icon(Sf.speaker_3_fill, null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun BottomActions(
    state: CodaState,
    playback: PlaybackUiState,
    showLyrics: Boolean,
    onToggleLyrics: () -> Unit,
    onOpenComments: () -> Unit,
    onOpenQueue: () -> Unit,
    hideActions: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 上游 PlaybackDeviceButton：没被路由走时是 laptopcomputer，走外放时是 hifispeaker。
            Icon(Sf.hifispeaker, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("本机扬声器", fontSize = 15.sp, color = Color.White.copy(alpha = 0.9f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(Sf.bubble_left, "评论", tint = Color.White.copy(alpha = 0.85f)) { onOpenComments() }
            IconAction(
                Sf.list_bullet,
                "队列",
                tint = Color.White.copy(alpha = 0.85f),
            ) { onOpenQueue() }
            if (!hideActions) {
                IconAction(
                    Sf.quote_bubble,
                    "歌词",
                    tint = if (showLyrics) Theme.accent else Color.White.copy(alpha = 0.85f),
                ) { onToggleLyrics() }
            }
        }
    }
}

@Composable
private fun FlowingBackdrop(coverUrl: String?) {
    val transition = rememberInfiniteTransition(label = "backdrop")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(28_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "phase",
    )
    Box(Modifier.fillMaxSize().background(Color(0xFF0B0E18))) {
        if (!coverUrl.isNullOrBlank()) {
            CoverImage(
                url = coverUrl,
                modifier = Modifier.fillMaxSize().blur(60.dp),
                corner = 0.dp,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.08f),
                            Color(0xFF101014).copy(alpha = 0.18f + phase * 0.06f),
                            Color.Black.copy(alpha = 0.12f),
                        ),
                        start = androidx.compose.ui.geometry.Offset(0f, 0f),
                        end = androidx.compose.ui.geometry.Offset(1400f * phase, 2400f),
                    ),
                ),
        )
    }
}
