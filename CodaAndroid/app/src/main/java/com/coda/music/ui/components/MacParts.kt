package com.coda.music.ui.components
import com.coda.music.ui.icons.SfSymbol
import com.coda.music.ui.components.glassContainer
import com.coda.music.ui.icons.Sf
import com.coda.music.ui.components.glassContainer
import com.coda.music.ui.icons.Icon
import com.coda.music.ui.components.glassContainer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.data.model.Song
import com.coda.music.ui.components.glassContainer
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.components.glassContainer
import com.coda.music.ui.theme.Theme
import com.coda.music.ui.components.glassContainer

/**
 * macOS 版 Coda 的主内容区部件，尺寸取自上游源码：
 * - `DesignSystem/Cards.swift`：CoverCard 178、标题在封面下方、播放量徽标在右上；
 * - `Features/Home/FeaturedCard.swift`：250×334 的编辑卡，文字压在封面下半部；
 * - `DesignSystem/Theme.swift`：SectionTitle 22 bold、cardTitle 15 semibold、secondary 12；
 * - `Features/Shared/TrackTable.swift`：行高 56（dense）/ 64、封面 44 / 48。
 */

private val CardSize = 178.dp
private val CardGap = 16.dp
private val FeaturedWidth = 250.dp
private val FeaturedHeight = 334.dp

/** 分区标题：可选平台标记 + 22sp 粗体 + 灰色 chevron。 */
@Composable
fun MacSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    platformMark: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val palette = Coda.colors
    Row(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (platformMark != null) {
            PlatformMark(platformMark, 18)
        }
        Text(
            title,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            color = palette.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onClick != null) {
            Icon(
                Sf.chevron_right,
                null,
                tint = palette.tertiary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

// PlatformMark 已迁到 PlatformIcon.kt：优先使用官方平台图标，识别不到才退回首字圆标。

/**
 * 文字压在封面上的方卡（mac 推荐页的「每日推荐 / 私人漫游」一类雷达卡）：
 * 178×178、圆角 22，下缘黑色渐隐，标题 17 semibold、副标题 11 白 0.85，左下内边距 12。
 */
@Composable
fun MacOverlayCard(
    title: String,
    subtitle: String?,
    coverUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = CardSize,
    fallback: Color? = null,
    mark: String? = null,
) {
    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(22.dp))
            .background(fallback ?: Coda.colors.accentSoft)
            .clickable(onClick = onClick),
    ) {
        CoverImage(
            url = coverUrl,
            modifier = Modifier.fillMaxSize(),
            corner = 22.dp,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            placeholderSeed = title,
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.42f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.62f),
                    ),
                ),
        )
        // mac 雷达卡左上角有一枚白色音符小标
        Icon(
            Sf.music_note,
            null,
            tint = Color.White.copy(alpha = 0.92f),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(9.dp)
                .size(13.dp),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        ) {
            Text(
                title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                lineHeight = 18.sp,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    subtitle,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 卡片网格（mac 的 `CardGrid`）：178 卡、列间距 16、行间距 16，按可用宽度自适应列数。 */
@Composable
fun MacCardGrid(
    count: Int,
    modifier: Modifier = Modifier,
    cardHeight: androidx.compose.ui.unit.Dp = CardSize,
    content: @Composable (Int) -> Unit,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = (((maxWidth + CardGap) / (CardSize + CardGap)).toInt()).coerceAtLeast(2)
        val rows = (count + columns - 1) / columns
        Column(
            Modifier.height(cardHeight * rows + CardGap * (rows - 1).coerceAtLeast(0)),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            repeat(rows) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(CardGap)) {
                    repeat(columns) { column ->
                        val index = row * columns + column
                        if (index < count) {
                            Box(Modifier.width(CardSize)) { content(index) }
                        } else {
                            Spacer(Modifier.width(CardSize))
                        }
                    }
                }
            }
        }
    }
}

/**
 * 封面卡（`Cards.swift` 的 CoverCard / PlaylistCoverCard）：
 * 正方形封面（178，圆角 22）、右上播放量胶囊、封面下方标题（15 semibold，两行）与副标题（12）。
 */
@Composable
fun MacCoverCard(
    title: String,
    subtitle: String?,
    coverUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    playCount: Long = 0L,
    size: androidx.compose.ui.unit.Dp = CardSize,
) {
    val palette = Coda.colors
    Column(
        modifier
            .width(size + 16.dp)
            .glassContainer(
                corner = Theme.Glass.card,
                strength = Theme.Glass.STRENGTH_THIN,
                elevation = 8.dp,
            )
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        Box(
            Modifier
                .size(size)
                .clip(RoundedCornerShape(22.dp)),
        ) {
            CoverImage(
                url = coverUrl,
                modifier = Modifier.fillMaxSize(),
                corner = 22.dp,
                placeholderSeed = title,
            )
            if (playCount > 0) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.34f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        formatCount(playCount),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                fontSize = 12.sp,
                color = palette.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 编辑精选卡（`FeaturedCard.swift`）：250×334，封面下半透明成文字区。 */
@Composable
fun MacFeaturedCard(
    coverUrl: String?,
    caption: String,
    headline: String,
    detail: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    mark: String? = null,
    fallbackColor: Color = Coda.colors.accentSoft,
) {
    Box(
        modifier
            .width(FeaturedWidth)
            .height(FeaturedHeight)
            .clip(RoundedCornerShape(22.dp))
            .background(fallbackColor)
            .clickable(onClick = onClick),
    ) {
        CoverImage(
            url = coverUrl,
            modifier = Modifier.fillMaxSize(),
            corner = 0.dp,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            placeholderSeed = headline,
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.55f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.78f),
                    ),
                ),
        )
        if (mark != null) {
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 17.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlatformMark(mark, 20)
                Spacer(Modifier.width(6.dp))
                Text(
                    mark,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            Text(caption, fontSize = 13.sp, color = Color.White.copy(alpha = 0.9f), maxLines = 1)
            Text(
                headline,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                detail,
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.95f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 横向封面架（`Cards.swift` 的 Shelf / HomeCoverShelf）：左右各 24 内边距，间距 16。 */
@Composable
fun MacCoverShelf(
    count: Int,
    modifier: Modifier = Modifier,
    content: @Composable (Int) -> Unit,
) {
    LazyRow(
        modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(CardGap),
    ) {
        items(count) { index -> content(index) }
    }
}

/** 歌曲行（`TrackTable.swift` 的 dense 行）：44 封面、13 标题、12 副标题、右对齐时长。 */
@Composable
fun MacSongRow(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    trailing: String? = null,
) {
    val palette = Coda.colors
    Row(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(
            url = song.coverUrl,
            modifier = Modifier.size(36.dp),
            corner = 6.dp,
            placeholderSeed = song.title,
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (isCurrent) palette.accent else palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.artistText.ifBlank { "未知歌手" } +
                    if (song.albumName.isNotBlank()) " - ${song.albumName}" else "",
                fontSize = 11.sp,
                color = palette.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            trailing ?: formatDuration(song.durationMs),
            fontSize = 11.sp,
            color = palette.tertiary,
        )
    }
}

/** 歌曲面板：mac 的 MusicTrackPanel 横向排列，每列 3 行（horizontalRowLimit: 3）。 */
@Composable
fun MacSongPanel(
    songs: List<Song>,
    modifier: Modifier = Modifier,
    pageSize: Int = 9,
    pages: Int = 20,
    currentUid: String? = null,
    isPlaying: Boolean = false,
    onPlay: (Song) -> Unit,
) {
    val columns = (songs.size + 2) / 3
    LazyRow(
        modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        items(columns.coerceIn(0, pages * pageSize / 3)) { column ->
            Column(Modifier.width(374.dp)) {
                songs.drop(column * 3).take(3).forEach { song ->
                    MacSongRow(
                        song = song,
                        onClick = { onPlay(song) },
                        isCurrent = currentUid == song.uid,
                        isPlaying = currentUid == song.uid && isPlaying,
                    )
                }
            }
        }
    }
}

/** 竖向 3 列歌曲网格（用于「为你推荐」这类没有分页的场景）。 */
@Composable
fun MacSongGrid(
    songs: List<Song>,
    columns: Int,
    modifier: Modifier = Modifier,
    currentUid: String? = null,
    isPlaying: Boolean = false,
    onPlay: (Song) -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        songs.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { song ->
                    Box(Modifier.weight(1f)) {
                        MacSongRow(
                            song = song,
                            onClick = { onPlay(song) },
                            isCurrent = currentUid == song.uid,
                            isPlaying = currentUid == song.uid && isPlaying,
                        )
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** 黑色胶囊主按钮（mac 详情页的「播放」）。 */
@Composable
fun MacPrimaryPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: SfSymbol? = null,
) {
    val palette = Coda.colors
    Row(
        modifier
            .height(56.dp)
            .glassContainer(
                corner = Theme.Glass.pill,
                fill = palette.accent,
                strength = Theme.Glass.STRENGTH_THIN,
                elevation = 10.dp,
            )
            .glassPressable(onClick = onClick)
            .padding(horizontal = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

/** 圆形次级按钮（收藏 / 更多），mac 是 46 的白色圆。 */
@Composable
fun MacCircleAction(
    icon: SfSymbol,
    description: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 56.dp,
    tint: Color = Coda.colors.text,
    background: Color = Coda.colors.surface,
    iconSize: androidx.compose.ui.unit.Dp = 19.dp,
) {
    Box(
        modifier
            .size(size)
            .glassContainer(
                corner = Theme.Glass.pill,
                fill = if (background == Coda.colors.surface || background.alpha >= 0.99f) null else background,
                strength = Theme.Glass.STRENGTH_THIN,
                elevation = 6.dp,
            )
            .glassPressable(onClick = onClick, pressedScale = 0.93f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** 播放量文案：1.2万 / 3.4亿，与 mac 的 PlayCountBadge 一致。 */
fun formatPlayCount(count: Long): String = formatCount(count)



