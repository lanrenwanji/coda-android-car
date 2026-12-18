package com.coda.music.ui.components
import com.coda.music.ui.icons.SfSymbol
import com.coda.music.ui.components.plainCard
import com.coda.music.ui.icons.Sf
import com.coda.music.ui.icons.Icon

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.playback.PlaybackUiState
import com.coda.music.ui.IOSTab
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme

@Composable
fun MiniPlayerBar(
    state: PlaybackUiState,
    onOpen: () -> Unit,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val song = state.song ?: return
    val palette = Coda.colors
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(Theme.Layout.miniPlayerHeight),
        corner = Theme.Layout.miniPlayerHeight / 2,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .clickable(onClick = onOpen)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverImage(
                url = song.coverUrl,
                modifier = Modifier.size(40.dp),
                corner = 10.dp,
                placeholderSeed = song.title,
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    song.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    song.artistText.ifBlank { "未知歌手" },
                    fontSize = 11.sp,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MiniTransportIcon(Sf.backward_fill, "上一首", onClick = onPrevious)
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (state.isPlaying) Sf.pause_fill else Sf.play_fill,
                    contentDescription = if (state.isPlaying) "暂停" else "播放",
                    tint = palette.text,
                    modifier = Modifier.size(26.dp),
                )
            }
            MiniTransportIcon(Sf.forward_fill, "下一首", onClick = onNext)
            Spacer(Modifier.width(4.dp))
        }
        // 播放进度：贴在胶囊最底边的一条发丝线，跟着声音走
        val fraction = if (state.durationMs > 0L) {
            (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
        } else 0f
        Box(Modifier.fillMaxWidth().fillMaxHeight()) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp)) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    palette.accent.copy(alpha = 0.75f),
                                    palette.accent.copy(alpha = 0.35f),
                                ),
                            ),
                        ),
                )
            }
        }
    }
}

@Composable
private fun MiniTransportIcon(icon: SfSymbol, label: String, onClick: () -> Unit) {
    val palette = Coda.colors
    Box(
        Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = palette.text, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun GlassTabBar(
    selection: IOSTab,
    onSelect: (IOSTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = Coda.colors
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(Theme.Layout.tabBarHeight),
        corner = Theme.Layout.tabBarHeight / 2,
    ) {
        // 左右留 12dp：选中胶囊的高亮块必须完全落在玻璃条的圆角内，
        // 否则胶囊左/右端会被整条圆角切掉一角（就是手机版底栏看着"歪"的原因）。
        Row(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IOSTab.entries.forEach { tab ->
                val selected = tab == selection
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                        .height(46.dp)
                        .clip(RoundedCornerShape(23.dp))
                        .then(
                            // 选中态是一枚 tinted 玻璃透镜（参考库 tinted 材质：accent 色铺满、棱边透回页面底色、
                            // 带顶部反光 / 内阴影带 / 折光边）。tinted 玻璃不采样背景，手机和车机通用。
                            if (selected) Modifier.selectionLens(23.dp) else Modifier,
                        )
                        .clickable { onSelect(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    // 选中项是红色图标/文字 + 灰色药丸底；未选中项使用正文高对比墨色，
                    // 保证在彩色封面透上来的液态玻璃上也能一眼看清。
                    val selectedInk = if (selected) palette.accent else palette.text
                    // 图标字形本身带上下留白，直接把内容盒居中会让图标与文字整体偏上，
                    // 这里补 1.5dp 让视觉重心落在胶囊正中。
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.offset(y = 1.5.dp),
                    ) {
                        Icon(
                            symbol = tab.icon(),
                            contentDescription = tab.title,
                            tint = selectedInk,
                            modifier = Modifier.size(23.dp),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            tab.title,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = selectedInk,
                        )
                    }
                }
            }
        }
    }
}

fun IOSTab.icon(): SfSymbol = when (this) {
    IOSTab.HOME -> Sf.house_fill
    IOSTab.EXPLORE -> Sf.compass
    IOSTab.LIBRARY -> Sf.music_note_list
}

/** Height pages must reserve so scrolled content clears the floating chrome. */
fun chromeClearance(hasSong: Boolean): androidx.compose.ui.unit.Dp {
    val tab = Theme.Layout.tabBarHeight + Theme.Layout.bottomMargin + Theme.Layout.extraPadding
    return if (hasSong) tab + Theme.Layout.miniPlayerHeight + Theme.Layout.barSpacing else tab
}

@Composable
fun FloatingChrome(
    tab: IOSTab,
    playback: PlaybackUiState,
    onSelectTab: (IOSTab) -> Unit,
    onOpenPlayer: () -> Unit,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Theme.Layout.horizontalMargin + 4.dp)
            .padding(bottom = Theme.Layout.bottomMargin + 4.dp),
    ) {
        AnimatedVisibility(
            visible = playback.song != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                MiniPlayerBar(
                    state = playback,
                    onOpen = onOpenPlayer,
                    onPrevious = onPrevious,
                    onToggle = onToggle,
                    onNext = onNext,
                )
                Spacer(Modifier.height(Theme.Layout.barSpacing))
            }
        }
        GlassTabBar(selection = tab, onSelect = onSelectTab)
    }
}
