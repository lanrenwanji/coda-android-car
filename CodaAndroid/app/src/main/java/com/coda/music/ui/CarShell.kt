package com.coda.music.ui
import com.coda.music.ui.icons.SfSymbol
import com.coda.music.ui.icons.Sf
import com.coda.music.ui.icons.Icon

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.data.model.Playlist
import com.coda.music.playback.PlaybackUiState
import com.coda.music.ui.components.CoverImage
import com.coda.music.ui.components.PlatformMark
import com.coda.music.ui.components.formatDuration
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.components.liquidGlass
import com.coda.music.ui.components.ChromeGlassSurface
import com.coda.music.ui.components.plainCard
import com.coda.music.ui.components.glassContainer
import com.coda.music.ui.theme.Theme

/**
 * 车机外壳。版式按 macOS 版源码还原：
 * - `SidebarView.swift`：宽 332、身份行 56（图标 40 +「Coda」14 semibold + chevron +「N 个平台」）、
 *   分组间距 24、分组标题 20 bold、行高 44 / 图标 22 / 文字 16、选中 10% 圆角 10；
 * - `PlayerBar.swift`：高 64、圆角 26、左右边距 16、底边距 10，左侧曲目块 180 宽（封面 40），
 *   中间进度条，右侧一整排 44 的图标键。
 */

private val SidebarWidth = 332.dp
private val RowHeight = 42.dp
private val BarHeight = 64.dp

@Composable
fun CarSidebar(state: CodaState, width: androidx.compose.ui.unit.Dp = SidebarWidth) {
    val palette = Coda.colors
    val sources by state.container.plugins.sources.collectAsState()
    val platforms = remember(sources) { sources.filter { it.isPlatform } }
    val platform = platforms.firstOrNull { it.id == state.platformId } ?: platforms.firstOrNull()
    val accounts by state.container.library.accounts.collectAsState()
    val account = accounts[platform?.id.orEmpty()]
    val localPlaylists by state.container.library.playlists.collectAsState()
    var showSwitcher by remember { mutableStateOf(false) }
    var platformPlaylists by remember(platform?.id) { mutableStateOf(emptyList<Playlist>()) }

    LaunchedEffect(platform?.id, account?.userId) {
        val source = platform ?: return@LaunchedEffect
        platformPlaylists = runCatching { source.userPlaylists() }.getOrDefault(emptyList())
    }

    Box(Modifier.width(width).fillMaxHeight().background(palette.groupedBackground)) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(bottom = 74.dp),
    ) {
        // ---- 身份行：平台头像 40 + 平台名 + 在线圆点 + chevron，副标题=账号 · 会员；右侧齿轮
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 14.dp, top = 4.dp)
                .height(50.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showSwitcher = true },
            ) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    PlatformMark(
                        name = platform?.name ?: "C",
                        size = 38,
                        sourceId = platform?.id,
                        fallbackTint = palette.accent,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                platform?.name ?: "未启用平台",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.text,
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(6.dp))
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF3BC04B)),
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Sf.chevron_right,
                                null,
                                tint = palette.tertiary,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                        Text(
                            account?.let { "${it.nickname} · ${it.membership}" }
                                ?: "未登录 · 点击切换平台",
                            fontSize = 11.sp,
                            color = palette.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable { state.push(Screen.Settings) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Sf.gear, "设置", tint = palette.accent, modifier = Modifier.size(16.dp))
            }
        }

        // ---- 分组导航（分组间距 24，可滚动）
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 原版侧栏第一组「音乐」：推荐 / 探索 / 账户，选中行灰色圆角底 + 红色图标。
            SidebarSection(title = "音乐") {
                SidebarRow(
                    if (state.stack.isEmpty() && state.tab == IOSTab.HOME) Sf.house_fill else Sf.house,
                    "推荐",
                    selected = state.stack.isEmpty() && state.tab == IOSTab.HOME,
                    accentIcon = true,
                ) {
                    state.tab = IOSTab.HOME
                    state.popToRoot()
                }
                SidebarRow(
                    Sf.compass,
                    "探索",
                    selected = state.stack.isEmpty() && state.tab == IOSTab.EXPLORE,
                    accentIcon = true,
                ) {
                    state.tab = IOSTab.EXPLORE
                    state.popToRoot()
                }
                SidebarRow(
                    Sf.person_crop_circle,
                    "账户",
                    selected = state.stack.lastOrNull() == Screen.Settings,
                    accentIcon = true,
                ) { state.push(Screen.Settings) }
            }
            SidebarSection(title = "我的") {
                SidebarRow(Sf.heart_fill, "我喜欢的音乐", accentIcon = true) { state.push(Screen.LikedSongs) }
                SidebarRow(Sf.arrow_down_circle, "已下载", accentIcon = true) { state.push(Screen.Downloads) }
                SidebarRow(Sf.clock_fill, "最近播放", accentIcon = true) { state.push(Screen.RecentPlays) }
                SidebarRow(Sf.star_fill, "我的收藏", accentIcon = true) {
                    state.tab = IOSTab.LIBRARY
                    state.popToRoot()
                }
                SidebarRow(Sf.cloud_fill, "音乐云盘", accentIcon = true) { state.push(Screen.LocalSongs) }
            }

            // 创建的歌单（本机歌单，标题右侧 +）
            SidebarSection {
                SectionHeaderRow(
                    title = "创建的歌单",
                    titleSize = 17,
                    onAdd = {
                        state.showToast("在「音乐库」里新建歌单")
                        state.tab = IOSTab.LIBRARY
                        state.popToRoot()
                    },
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (localPlaylists.isEmpty()) {
                        HintRow("还没有本机歌单") {
                            state.tab = IOSTab.LIBRARY
                            state.popToRoot()
                        }
                    }
                    localPlaylists.forEach { playlist ->
                        PlaylistRow(playlist.name, playlist.coverUrl) {
                            state.push(Screen.LocalPlaylistDetail(playlist.id))
                        }
                    }
                }
            }

            // 收藏的歌单（平台账号里的歌单）
            SidebarSection {
                SectionHeaderRow(title = "收藏的歌单", titleSize = 17)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (platformPlaylists.isEmpty()) {
                        HintRow(
                            if (platform == null) "先启用一个平台" else "登录后同步平台歌单",
                        ) { state.openLogin() }
                    }
                    platformPlaylists.take(40).forEach { playlist ->
                        PlaylistRow(playlist.title, playlist.coverUrl) {
                            state.push(Screen.PlaylistDetail(playlist))
                        }
                    }
                }
            }
        }
    }

    // ---- 平台切换浮层：不用系统 DropdownMenu（它的弹窗在车机横向坐标上点不中），
    // 直接在侧栏里画一层，点哪儿就是哪儿。
    if (showSwitcher) {
        Box(
            Modifier
                .fillMaxSize()
                .clickable { showSwitcher = false },
        )
        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(start = 10.dp, top = 58.dp)
                .width(268.dp)
                .shadow(14.dp, RoundedCornerShape(12.dp), clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.10f),
                    spotColor = Color.Black.copy(alpha = 0.14f))
                .plainCard(corner = 12.dp, fill = palette.surface),
        ) {
            platforms.forEach { source ->
                SwitcherRow(
                    label = source.name,
                    sourceId = source.id,
                    selected = source.id == platform?.id,
                ) {
                    state.platformId = source.id
                    showSwitcher = false
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.separator))
            // 上游这行是「登录账号」入口，用 person.badge.plus 的语义；这里用人像符号，
            // 不能跟着 PlatformMark 走（否则会画成「登」字，看着像坏图标）。
            SwitcherRow(label = "登录 / 管理账号", symbol = Sf.person_fill) {
                showSwitcher = false
                state.openLogin()
            }
        }
    }
    }
}

@Composable
private fun SwitcherRow(
    label: String,
    selected: Boolean = false,
    symbol: SfSymbol? = null,
    sourceId: String? = null,
    onClick: () -> Unit,
) {
    val palette = Coda.colors
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (symbol != null) {
            Icon(symbol, null, tint = palette.secondary, modifier = Modifier.size(20.dp))
        } else {
            PlatformMark(label, 22, sourceId = sourceId)
        }
        Spacer(Modifier.width(10.dp))
        Text(
            label,
            fontSize = 13.sp,
            color = if (selected) palette.accent else palette.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 底部悬浮播放条（`PlayerBar.swift` 的 DockedPlayerBar）：
 * 左曲目块 180 / 中间进度 / 右侧星标-上一首-播放-下一首-音量-评论-歌词-队列-更多。
 */
@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
fun CarPlayerBar(
    state: CodaState,
    playback: PlaybackUiState,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    splitActions: Boolean = false,
) {
    val palette = Coda.colors
    val song = playback.song
    val liked = song != null && state.container.library.isLiked(song)
    val duration = if (playback.durationMs > 0) playback.durationMs else (song?.durationMs ?: 0L)
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = dragging
        ?: if (duration > 0) (playback.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f

    val carPill = compact
    val barRadius = if (carPill) 32.dp else 26.dp
    val barShape = RoundedCornerShape(barRadius)
    ChromeGlassSurface(
        modifier = modifier.height(if (carPill) 64.dp else BarHeight),
        corner = barRadius,
        shadowElevation = 12.dp,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = if (compact) 12.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        Row(
            Modifier
                .then(if (compact) Modifier.weight(1f) else Modifier.width(180.dp))
                .clip(RoundedCornerShape(8.dp))
                .clickable { if (song != null) state.nowPlayingOpen = true }
                .padding(horizontal = 2.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverImage(
                url = song?.coverUrl,
                modifier = Modifier.size(if (compact) 38.dp else 40.dp),
                corner = 7.dp,
                placeholderSeed = song?.title ?: "Coda",
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    song?.title ?: "未在播放",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    song?.let {
                        buildString {
                            append(it.artistText.ifBlank { "Coda" })
                            if (it.albumName.isNotBlank()) append(" — ").append(it.albumName)
                        }
                    } ?: "Coda",
                    fontSize = 12.sp,
                    color = palette.text.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (!compact) {
        Spacer(Modifier.width(16.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .pointerInput(duration) {
                        detectTapGestures { offset ->
                            if (duration > 0L) {
                                val f = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                state.container.player.seekTo((f * duration).toLong())
                                dragging = null
                            }
                        }
                    }
                    .pointerInput(duration) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                dragging = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            },
                            onDragEnd = {
                                if (duration > 0L) {
                                    dragging?.let { state.container.player.seekTo((it * duration).toLong()) }
                                }
                                dragging = null
                            },
                            onDragCancel = { dragging = null },
                        ) { change, dragAmount ->
                            change.consume()
                            dragging = ((dragging ?: fraction) + dragAmount / size.width.toFloat()).coerceIn(0f, 1f)
                        }
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(if (dragging != null) 4.dp else 2.5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.text.copy(alpha = 0.14f)),
                )
                Box(
                    Modifier
                        .fillMaxWidth(fraction.coerceIn(0f, 1f))
                        .height(if (dragging != null) 4.dp else 2.5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (dragging != null) palette.text else palette.text.copy(alpha = 0.75f)),
                )
            }
            Row(Modifier.fillMaxWidth()) {
                Text(formatDuration((fraction * duration).toLong()), fontSize = 10.sp, color = palette.tertiary)
                Spacer(Modifier.weight(1f))
                Text(
                    "-" + formatDuration((duration - (fraction * duration).toLong()).coerceAtLeast(0L)),
                    fontSize = 10.sp,
                    color = palette.tertiary,
                )
            }
        }
        }
        }

        Spacer(Modifier.width(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!splitActions) {
        BarIcon(
            if (liked) Sf.star_fill else Sf.star,
            "收藏",
            tint = if (liked) palette.accent else palette.text,
            size = 22.dp,
        ) { song?.let { state.container.library.toggleLike(it) } }
        }
        BarIcon(Sf.backward_fill, "上一首", size = 24.dp) { state.container.player.previous() }
        if (playback.isBuffering) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = palette.text,
                    strokeWidth = 2.dp,
                )
            }
        } else {
            BarIcon(
                if (playback.isPlaying) Sf.pause_fill else Sf.play_fill,
                if (playback.isPlaying) "暂停" else "播放",
                size = 26.dp,
            ) { state.container.player.togglePlayPause() }
        }
        BarIcon(Sf.forward_fill, "下一首", size = 24.dp) { state.container.player.next() }
        if (!compact) {
        BarIcon(volumeSymbol(state.container.player.player.volume), "音量", size = 19.dp) {
            state.container.player.setVolume(
                if (state.container.player.player.volume > 0.01f) 0f else 1f,
            )
        }
        BarIcon(Sf.hifispeaker, "输出设备", size = 19.dp) {
            state.showToast("当前输出：车机系统音频")
        }
        BarIcon(Sf.quote_bubble, "歌词", size = 19.dp) {
            state.showLyrics = !state.showLyrics
            if (song != null) state.nowPlayingOpen = true
        }
        }
        if (!splitActions) {
        BarIcon(Sf.list_bullet, "播放列表", size = 19.dp) { state.showQueue = true }
        BarIcon(Sf.ellipsis, "更多", size = 22.dp) { song?.let { state.songMenu = it } }
        }
        }
        }
        if (compact) {
            // 贴底发丝进度线：紧凑播放条也能一眼看到播到哪儿了
            val f = fraction.coerceIn(0f, 1f)
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp)) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxWidth(f)
                        .fillMaxHeight()
                        .background(
                            Brush.horizontalGradient(
                                listOf(palette.accent.copy(alpha = 0.9f), palette.accent.copy(alpha = 0.45f)),
                            ),
                        ),
                )
            }
        }
    }
}

/**
 * 车机底栏右侧的「实用功能」玻璃胶囊（对齐参考截图的三段式底栏）：
 * 收藏 / 歌词 / 播放列表 / 更多，与中间播放胶囊同高同圆角。
 */
@Composable
fun CarUtilityBar(
    state: CodaState,
    playback: PlaybackUiState,
    modifier: Modifier = Modifier,
    dense: Boolean = false,
) {
    val palette = Coda.colors
    val song = playback.song
    val liked = song != null && state.container.library.isLiked(song)
    ChromeGlassSurface(
        modifier = modifier.height(64.dp),
        corner = Theme.Glass.dock,
        shadowElevation = 12.dp,
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = if (dense) 8.dp else 22.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BarIcon(
                if (liked) Sf.star_fill else Sf.star,
                "收藏",
                tint = if (liked) palette.accent else palette.text,
                size = 26.dp,
            ) { song?.let { state.container.library.toggleLike(it) } }
            BarIcon(Sf.quote_bubble, "歌词", size = 24.dp) {
                state.showLyrics = !state.showLyrics
                if (song != null) state.nowPlayingOpen = true
            }
            BarIcon(Sf.list_bullet, "播放列表", size = 24.dp) { state.showQueue = true }
            BarIcon(Sf.ellipsis, "更多", size = 26.dp) { song?.let { state.songMenu = it } }
        }
    }
}

/** 音量图标按音量档位换，与上游 `PlayerVolumeIcon` 一致（speaker.slash / wave.1 / wave.2 / wave.3）。 */
private fun volumeSymbol(volume: Float): SfSymbol = when {
    volume <= 0.01f -> Sf.speaker_slash
    volume < 0.4f -> Sf.speaker_1_fill
    volume < 0.75f -> Sf.speaker_2_fill
    else -> Sf.speaker_3_fill
}

@Composable
private fun BarIcon(
    icon: SfSymbol,
    label: String,
    tint: Color = Coda.colors.text,
    size: androidx.compose.ui.unit.Dp = 19.dp,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(size))
    }
}

/** mac 的 SidebarSection：标题 20 bold、行间距 2。 */
@Composable
private fun SidebarSection(
    title: String? = null,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Coda.colors.text,
                modifier = Modifier.padding(start = 12.dp, bottom = 4.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
    }
}

@Composable
private fun SidebarRow(
    icon: SfSymbol,
    title: String,
    selected: Boolean = false,
    accentIcon: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = Coda.colors
    Row(
        Modifier
            .fillMaxWidth()
            .height(RowHeight)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) palette.text.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            icon,
            null,
            tint = if (accentIcon) palette.accent else palette.text.copy(alpha = 0.9f),
            modifier = Modifier.size(20.dp),
        )
        Text(
            title,
            fontSize = 16.sp,
            color = palette.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 空列表占位行：44 高、12 内边距、次级文字。 */
@Composable
private fun HintRow(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(RowHeight)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, fontSize = 13.sp, color = Coda.colors.tertiary, maxLines = 1)
    }
}

/** 分组标题行：标题 20 bold（可带右侧「+」按钮，44 命中区）。 */
@Composable
private fun SectionHeaderRow(
    title: String,
    titleSize: Int,
    onAdd: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(30.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            fontSize = titleSize.sp,
            fontWeight = FontWeight.Bold,
            color = Coda.colors.text,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (onAdd != null) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onAdd),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Sf.plus,
                    "新建歌单",
                    tint = Coda.colors.text.copy(alpha = 0.75f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun PlaylistRow(title: String, coverUrl: String?, onClick: () -> Unit) {    Row(
        Modifier
            .fillMaxWidth()
            .height(RowHeight)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverImage(
            url = coverUrl,
            modifier = Modifier.size(24.dp),
            corner = 6.dp,
            placeholderSeed = title,
        )
        Text(
            title,
            fontSize = 14.sp,
            color = Coda.colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** App 图标：深色渐变圆角方块 + 音符（mac 用应用自身图标，Android 用同构替代）。 */
@Composable
private fun AppMark(modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(9.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF4A4A52), Color(0xFF17171A))))
            .border(0.5.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(9.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Sf.music_note,
            null,
            tint = Color.White.copy(alpha = 0.92f),
            modifier = Modifier.size(19.dp),
        )
    }
}









