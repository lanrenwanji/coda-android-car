package com.coda.music.ui.components
import androidx.compose.ui.unit.dp
import com.coda.music.ui.icons.SfSymbol
import com.coda.music.ui.icons.Sf
import com.coda.music.ui.icons.Icon

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.coda.music.data.model.Song
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme
import com.coda.music.ui.components.liquidGlass

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    corner: Dp = Theme.Glass.card,
    fill: Color? = null,
    elevation: Dp = 12.dp,
    content: @Composable () -> Unit,
) {
    val palette = Coda.colors
    val shape = RoundedCornerShape(corner)
    val frosted = fill ?: if (palette.isDark) Color(0xFF1A1A1E) else Color(0xFFF7F7FA)
    Box(
        modifier = modifier
            .shadow(
                elevation = 5.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.10f),
                spotColor = Color.Black.copy(alpha = 0.12f),
            )
            .clip(shape)
            .liquidGlass(strength = 0.25f, corner = corner, fill = frosted),
    ) {
        content()
    }
}

@Composable
fun CoverImage(
    url: String?,
    modifier: Modifier = Modifier,
    corner: Dp = Theme.Radius.cover,
    placeholderSeed: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val palette = Coda.colors
    val shape = RoundedCornerShape(corner)
    val colors = placeholderGradient(placeholderSeed ?: url.orEmpty())
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.linearGradient(colors)),
    ) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    symbol = Sf.music_note_list,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, palette.text.copy(alpha = 0.04f)),
                    ),
                ),
        )
    }
}

private fun placeholderGradient(seed: String): List<Color> {
    val palette = listOf(
        Color(0xFF6C5CE7), Color(0xFF3F8CFF), Color(0xFF00B8A9), Color(0xFFFF8A65),
        Color(0xFFE96DAB), Color(0xFF8E7CC3), Color(0xFF4B7BEC), Color(0xFFD980FA),
    )
    val index = (seed.hashCode() and 0x7fffffff) % palette.size
    val start = palette[index]
    val end = palette[(index + 3) % palette.size]
    return listOf(start.copy(alpha = 0.9f), end.copy(alpha = 0.7f))
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = Coda.colors.text,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = Coda.colors.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun RoundIconButton(
    icon: SfSymbol,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    tint: Color = Coda.colors.text,
    background: Color = Color.Transparent,
    iconSize: Dp = 20.dp,
) {
    val palette = Coda.colors
    val isClear = background == Color.Transparent
    Box(
        modifier = modifier
            .size(size)
            .shadow(
                elevation = 3.dp,
                shape = CircleShape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.06f),
                spotColor = Color.Black.copy(alpha = 0.08f),
            )
            .clip(CircleShape)
            .background(if (isClear) palette.surface else background)
            .glassPressable(onClick = onClick, pressedScale = 0.92f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun Chip(
    text: String,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val palette = Coda.colors
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(Theme.Radius.standard))
            .background(
                if (selected) palette.accentSoft
                else palette.text.copy(alpha = 0.06f),
            )
            .glassPressable(
                onClick = { onClick?.invoke() },
                enabled = onClick != null,
                pressedScale = 0.94f,
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) palette.accent else palette.text,
            maxLines = 1,
        )
    }
}

@Composable
fun EmptyState(
    icon: SfSymbol,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            icon,
            null,
            tint = Coda.colors.tertiary,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Coda.colors.text)
        Spacer(Modifier.height(8.dp))
        Text(
            message,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = Coda.colors.secondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Theme.Glass.pill)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Coda.colors.accent)
            .glassPressable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 11.dp),
    ) {
        Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SongRow(
    song: Song,
    modifier: Modifier = Modifier,
    index: Int? = null,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    showCover: Boolean = true,
    onPlay: () -> Unit,
    onMore: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = Coda.colors
    val rowShape = RoundedCornerShape(Theme.Radius.standard)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isCurrent) {
                    Modifier
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .clip(rowShape)
                        .background(palette.accent.copy(alpha = 0.08f))
                } else Modifier,
            )
            .clickable(onClick = onPlay)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index != null && !showCover) {
            Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = if (isCurrent) "♪" else index.toString(),
                    fontSize = 14.sp,
                    color = if (isCurrent) palette.accent else palette.tertiary,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
        if (showCover) {
            CoverImage(
                url = song.coverUrl,
                modifier = Modifier.size(48.dp),
                corner = Theme.Radius.artist,
                placeholderSeed = song.title,
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                color = if (isCurrent) palette.accent else palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (song.fee == 1) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(palette.accent.copy(alpha = 0.14f))
                            .padding(horizontal = 3.dp, vertical = 1.dp),
                    ) {
                        Text("VIP", fontSize = 8.sp, color = palette.accent, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = song.artistText.ifBlank { "未知歌手" } +
                        if (song.albumName.isNotBlank()) " · ${song.albumName}" else "",
                    fontSize = 14.sp,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            trailing()
        } else if (onMore != null) {
            RoundIconButton(
                icon = Sf.ellipsis,
                contentDescription = "更多",
                onClick = onMore,
                tint = palette.tertiary,
                iconSize = 20.dp,
            )
        }
    }
}

@Composable
fun CoverCard(
    title: String,
    subtitle: String?,
    coverUrl: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    badge: String? = null,
    corner: Dp = Theme.Glass.card,
) {
    val palette = Coda.colors
    Column(
        modifier = modifier
            .width(Theme.Layout.cardSize)
            .clickable(onClick = onClick),
    ) {
        Box {
            CoverImage(
                url = coverUrl,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                corner = corner,
                placeholderSeed = title,
            )
            Box(
                Modifier
                    .matchParentSize()
                    .border(0.5.dp, palette.text.copy(alpha = 0.08f), RoundedCornerShape(corner)),
            )
            if (badge != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(Theme.Glass.pill))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(badge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Column {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 20.sp,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 探索页/搜索页的粉色建议词胶囊，对应上游 ExploreView 的 suggestion chip。 */
@Composable
fun SuggestionChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = Coda.colors
    val shape = RoundedCornerShape(Theme.Glass.control)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(Theme.Glass.control))
            .background(palette.accentSoft)
            .glassPressable(onClick = onClick, pressedScale = 0.95f)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            fontSize = 16.sp,
            color = palette.accent,
            maxLines = 1,
        )
    }
}

@Composable
fun HorizontalDivider(modifier: Modifier = Modifier, inset: Dp = 12.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = inset)
            .height(0.6.dp)
            .background(Coda.colors.separator),
    )
}

fun formatDuration(ms: Long): String {
    if (ms < 0) return "--:--"
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}

fun formatCount(count: Long): String = when {
    count >= 100_000_000 -> "%.1f亿".format(count / 100_000_000.0)
    count >= 10_000 -> "%.1f万".format(count / 10_000.0)
    else -> count.toString()
}
