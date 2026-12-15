package com.coda.music.ui.components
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.coda.music.data.model.Song
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    corner: Dp = Theme.Radius.panel,
    color: Color? = null,
    border: Boolean = true,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(corner)
    val palette = Coda.colors
    val backdrop = LocalChromeBackdrop.current
    Box(
        modifier = modifier
            .shadow(
                elevation = 20.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.20f),
                spotColor = Color.Black.copy(alpha = 0.26f),
            )
            .clip(shape)
            // 有采样层时，把身后滚动的封面放大 + 模糊贴进来：这才是「玻璃下面有东西在动」。
            .then(
                if (backdrop != null) {
                    Modifier.liquidGlassBackdrop(
                        backdrop = backdrop,
                        refract = 0.055f,
                        blur = 22.dp,
                        // 白罩只能薄薄一层：糊满 0.74 就是一块白板，后面的封面再花也看不出来
                        tintAlpha = if (palette.isDark) 0.36f else 0.30f,
                    )
                } else Modifier,
            )
            .liquidGlass(strength = 1.1f, tint = color, clear = backdrop != null, overlay = backdrop != null)
            .then(
                if (border) {
                    Modifier.border(BorderStroke(0.9.dp, glassRimBrush()), shape)
                } else Modifier
            ),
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
    // 没有单独指定底色的圆钮，默认就是一块 clear 玻璃：淡淡一层 + 环形折光，
    // 压在封面或毛玻璃上都像一片真的玻璃，而不是一个看不见的空按钮。
    val clear = background == Color.Transparent
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .then(if (clear) Modifier.liquidGlass(strength = 0.85f, clear = true) else Modifier.background(background))
            .then(
                if (clear) Modifier.border(BorderStroke(0.7.dp, glassRimBrush(0.7f)), CircleShape)
                else Modifier,
            )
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
            .clip(RoundedCornerShape(50))
            .then(
                if (selected) Modifier.background(palette.accent)
                else Modifier.liquidGlass(strength = 0.92f)
            )
            .then(
                if (selected) Modifier
                else Modifier.border(BorderStroke(0.8.dp, glassRimBrush()), RoundedCornerShape(50))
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
            color = if (selected) Color.White else palette.text,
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
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Theme.accentGradient.let { Brush.linearGradient(it) })
            // 主按钮是 tinted 玻璃：颜色自己带，但顶上仍有一道反光、边上一圈折光
            .liquidGlass(strength = 0.5f, tint = Color.White)
            .border(BorderStroke(0.8.dp, glassRimBrush(0.85f)), shape)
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
    val rowShape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 正在放的那一行是整块玻璃，其余行保持通透，列表才不会变成一堵白墙
            .then(
                if (isCurrent) {
                    Modifier
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .clip(rowShape)
                        .liquidGlass(strength = 0.85f)
                        .border(BorderStroke(0.7.dp, glassRimBrush(0.7f)), rowShape)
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
    corner: Dp = Theme.Radius.standard,
) {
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
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(corner))
                    // 封面本身就是一张玻璃卡：面上有一道光扫过，边上有一圈折光
                    .glassGloss(),
                corner = corner,
                placeholderSeed = title,
            )
            Box(
                Modifier
                    .matchParentSize()
                    .border(BorderStroke(0.8.dp, glassRimBrush(0.55f)), RoundedCornerShape(corner)),
            )
            if (badge != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(badge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = Coda.colors.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 21.sp,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 13.sp,
                color = Coda.colors.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 探索页/搜索页的粉色建议词胶囊，对应上游 ExploreView 的 suggestion chip。 */
@Composable
fun SuggestionChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = Coda.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                if (palette.isDark) Color(0xFF3A2325).copy(alpha = 0.85f)
                else Color(0xFFFCE7E7).copy(alpha = 0.9f),
            )
            .liquidGlass(strength = 0.55f, tint = palette.accent)
            .border(BorderStroke(0.7.dp, glassRimBrush(0.6f)), shape)
            .glassPressable(onClick = onClick, pressedScale = 0.95f)
            .padding(horizontal = 16.dp, vertical = 10.dp),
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
