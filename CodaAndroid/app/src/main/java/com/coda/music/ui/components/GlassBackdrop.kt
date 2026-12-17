package com.coda.music.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme

/** 供悬浮底栏采样页面内容用的记录层。 */
class ChromeBackdrop(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(IntSize.Zero)
    var dirty: Boolean = true
    /** 小尺寸模糊底图：由页面内容层降采样得到，底栏放大铺回来当真实背景模糊。 */
    var blurred by mutableStateOf<ImageBitmap?>(null)
}

/** 底栏 / 迷你播放条 / 侧栏玻璃读这一层：里面是页面内容（不含悬浮栏本身）。 */
val LocalChromeBackdrop = staticCompositionLocalOf<ChromeBackdrop?> { null }

/** 页面滚动内容需要给悬浮底栏让出的底部留白。 */
val LocalChromeClearance = staticCompositionLocalOf { 0.dp }

/**
 * 底栏选中项的透镜药丸：淡红/暗红渐变 + 顶部反光与细亮边，
 * 对齐原版底栏截图里选中项那层略带厚度的 tinted 玻璃。
 */
@Composable
fun Modifier.selectionLens(corner: Dp): Modifier {
    val dark = Coda.colors.isDark
    val shape = RoundedCornerShape(corner)
    // 原版 TabSelectionPill：浅灰/深灰半透明药丸（黑 10% / 白 14%），不是红色。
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

/** 把页面内容录进 [ChromeBackdrop.layer]，同时照常画到屏幕上。 */
fun Modifier.captureBackdrop(backdrop: ChromeBackdrop): Modifier = this
    .onGloballyPositioned {
        backdrop.origin = it.positionInWindow()
        backdrop.size = it.size
    }
    .drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        backdrop.dirty = true
        drawLayer(backdrop.layer)
    }

/**
 * 原版悬浮玻璃（对齐上游 Coda 的 FloatingGlassSurface / LegacyGlassBackground）：
 * - 用独立的 graphicsLayer + RenderEffect 把身后的真实内容真正高斯模糊后铺进来；
 * - 蒙一层薄白 / 深色 tint，顶部加一道向下消散的反光渐变；
 * - 边缘用 1dp 的左上亮、右下回的定向高光描边，外加柔和底投影。
 * Android 12 以下不支持 RenderEffect，退回干净的纯色磨砂面板。
 */
@Composable
fun ChromeGlassSurface(
    modifier: Modifier = Modifier,
    corner: Dp = Theme.Glass.dock,
    blur: Dp = 28.dp,
    refract: Float = 0.04f,
    shadowElevation: Dp = 12.dp,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = Coda.colors
    val dark = palette.isDark
    val density = LocalDensity.current
    val backdrop = LocalChromeBackdrop.current
    val shape = RoundedCornerShape(corner)
    var origin by remember { mutableStateOf(Offset.Zero) }
    val tint = if (dark) Color(0xFF15151A) else Color(0xFFF7F7FA)
    val tintAlpha = if (dark) 0.52f else 0.50f
    val blurred = backdrop?.blurred
    val canSample = backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val cornerPx = with(density) { corner.toPx() }

    Box(
        modifier
            .onGloballyPositioned { origin = it.positionInWindow() }
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (dark) 0.26f else 0.09f),
                spotColor = Color.Black.copy(alpha = if (dark) 0.34f else 0.12f),
            )
            .clip(shape),
        contentAlignment = contentAlignment,
    ) {
        if (blurred != null && backdrop != null) {
            // 把降采样后的页面内容底图放大铺回来：真实背景颜色透过玻璃柔和散开
            Box(
                Modifier
                    .matchParentSize()
                    .drawBehind {
                        val dx = (backdrop.origin.x - origin.x).toInt()
                        val dst = backdrop.size
                        if (dst.width > 0 && dst.height > 0 && size.height > 0f) {
                            // 采样底图是一条横向彩色带：横向对齐真实列位置，竖向铺满整条玻璃胶囊。
                            drawImage(
                                image = blurred,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(blurred.width, blurred.height),
                                dstOffset = IntOffset(dx, 0),
                                dstSize = IntSize(dst.width, size.height.toInt().coerceAtLeast(1)),
                                filterQuality = FilterQuality.Medium,
                            )
                        }
                    },
            )
            Box(Modifier.matchParentSize().background(tint.copy(alpha = tintAlpha)))
        } else if (canSample && backdrop != null) {
            // 首帧模糊底图还没就绪时，先直接铺未模糊的采样层
            Box(
                Modifier
                    .matchParentSize()
                    .drawBehind {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val s = 1f + refract
                        val dx = origin.x - backdrop.origin.x
                        val dy = origin.y - backdrop.origin.y
                        withTransform({
                            translate(cx, cy)
                            scale(s, s, Offset.Zero)
                            translate(-cx, -cy)
                            translate(dx, dy)
                        }) {
                            drawLayer(backdrop.layer)
                        }
                    },
            )
            Box(Modifier.matchParentSize().background(tint.copy(alpha = tintAlpha)))
        } else {
            Box(
                Modifier
                    .matchParentSize()
                    .background(if (dark) Color(0xFF1B1B1F) else Color(0xFFF4F4F7)),
            )
        }

        // 顶部反光：像一块真玻璃的受光面
        Box(
            Modifier
                .matchParentSize()
                .drawBehind {
                    val r = cornerPx.coerceAtMost(size.minDimension / 2f)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (dark) 0.10f else 0.34f),
                                Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height * 0.62f,
                        ),
                        cornerRadius = CornerRadius(r, r),
                    )
                },
        )

        content()

        // 定向高光描边：左上最亮，中间收暗，右下回光
        Box(
            Modifier
                .matchParentSize()
                .drawBehind {
                    val r = cornerPx.coerceAtMost(size.minDimension / 2f)
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (dark) 0.34f else 0.95f),
                                Color.White.copy(alpha = if (dark) 0.08f else 0.32f),
                                Color.White.copy(alpha = if (dark) 0.16f else 0.62f),
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height),
                        ),
                        topLeft = Offset(0.5f, 0.5f),
                        size = Size(size.width - 1f, size.height - 1f),
                        cornerRadius = CornerRadius(r, r),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                },
        )
    }
}