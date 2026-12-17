package com.coda.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme

/** 页面滚动内容需要给悬浮底栏让出的底部留白。 */
val LocalChromeClearance = staticCompositionLocalOf { 0.dp }

/**
 * 底栏选中项的透镜药丸：原版 TabSelectionPill 的浅灰 / 深灰半透明药丸，
 * 外加顶部反光与细亮边。
 */
@Composable
fun Modifier.selectionLens(corner: Dp): Modifier {
    val dark = Coda.colors.isDark
    val shape = RoundedCornerShape(corner)
    val fill = Brush.verticalGradient(
        colors = if (dark) {
            listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.11f))
        } else {
            listOf(Color(0xFF1C1C1E).copy(alpha = 0.11f), Color(0xFF1C1C1E).copy(alpha = 0.08f))
        },
    )
    val rim = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (dark) 0.20f else 0.85f),
            Color.White.copy(alpha = if (dark) 0.03f else 0.18f),
            Color.White.copy(alpha = if (dark) 0.08f else 0.45f),
        ),
        start = Offset.Zero,
        end = Offset.Infinite,
    )
    return this
        .clip(shape)
        .background(fill)
        .border(0.8.dp, rim, shape)
}

/**
 * 悬浮玻璃底栏 / 播放条：统一走 bilalgursen/liquid-glass 同一套折射材质
 * （[liquidGlass]），采样页面壁纸做边缘折射、色散彩边、顶部反光、内阴影与 rim 亮线，
 * 不再用整页截屏拉伸的假模糊。Android 9 / MuMu 上也能稳定渲染。
 */
@Composable
fun ChromeGlassSurface(
    modifier: Modifier = Modifier,
    corner: Dp = Theme.Glass.dock,
    @Suppress("UNUSED_PARAMETER") blur: Dp = 28.dp,
    @Suppress("UNUSED_PARAMETER") refract: Float = 0.04f,
    shadowElevation: Dp = 12.dp,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = Coda.colors
    val dark = palette.isDark
    val shape = RoundedCornerShape(corner)
    Box(
        modifier
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (dark) 0.26f else 0.09f),
                spotColor = Color.Black.copy(alpha = if (dark) 0.34f else 0.12f),
            )
            .clip(shape)
            .liquidGlass(strength = Theme.Glass.STRENGTH_CLEAR, corner = corner),
        contentAlignment = contentAlignment,
    ) {
        content()
    }
}