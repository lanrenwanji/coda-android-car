package com.coda.music.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme
import kotlin.math.roundToInt

/** 供底栏 / 播放条玻璃采样页面真实内容用的记录层。 */
class ChromeBackdrop {
    /** 抓图期间置 true，玻璃面板跳过绘制，抓到不含底栏的干净页面。 */
    @Volatile
    var suppress: Boolean = false
    /** 页面重绘后置 true，抓图协程会防抖更新模糊底图。 */
    @Volatile
    var dirty: Boolean = true
    @Volatile
    var dark: Boolean = false
    /** 全窗口尺寸的真实背景模糊图（含底栏身后的封面/文字色彩），供液态玻璃着色器折射。 */
    var image by mutableStateOf<WallpaperImage?>(null)
}

val LocalChromeBackdrop = staticCompositionLocalOf<ChromeBackdrop?> { null }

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
 * 悬浮玻璃底栏 / 播放条：iOS 26 风格液态玻璃。
 * 背景采样整窗真实内容（封面、文字色彩），先做高斯模糊再交给 [liquidGlass] 着色器做边缘折射、
 * 色散彩边、镜面高光、内阴影与 rim 亮线；中心保留较高透明度，让身后内容透出来。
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
    val backdrop = LocalChromeBackdrop.current
    val wall = backdrop?.image
    Box(
        modifier
            // 抓图时整块玻璃（含子内容与阴影）不参与软件绘制，避免把自己拍进背景。
            .drawWithContent {
                if (backdrop?.suppress != true) drawContent()
            }
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (dark) 0.26f else 0.09f),
                spotColor = Color.Black.copy(alpha = if (dark) 0.34f else 0.12f),
            )
            .clip(shape)
            .liquidGlass(
                strength = 1.9f,
                corner = corner,
                wallOverride = wall,
                tintAlpha = if (dark) 0.26f else 0.20f,
                dispersion = 0.30f,
                refractionMul = 2.4f,
            ),
        contentAlignment = contentAlignment,
    ) {
        // iOS 26 镜面高光：上半区柔和受光 + 顶部亮边。
        Box(
            Modifier
                .matchParentSize()
                .drawBehind {
                    // 顶部柔和受光
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (dark) 0.16f else 0.34f),
                                Color.White.copy(alpha = if (dark) 0.02f else 0.05f),
                                Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height * 0.70f,
                        ),
                    )
                    // 斜向镜面高光带，模拟液态玻璃表面的流动反光
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (dark) 0.10f else 0.24f),
                                Color.White.copy(alpha = if (dark) 0.02f else 0.06f),
                                Color.Transparent,
                                Color.White.copy(alpha = if (dark) 0.05f else 0.14f),
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(size.width, size.height * 1.1f),
                        ),
                    )
                    // 顶部贴边亮线：iOS 液态玻璃最明显的棱边高光
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (dark) 0.35f else 0.95f),
                                Color.White.copy(alpha = if (dark) 0.10f else 0.40f),
                                Color.White.copy(alpha = if (dark) 0.45f else 1.0f),
                            ),
                        ),
                        topLeft = Offset(1.5f, 1.5f),
                        size = androidx.compose.ui.geometry.Size(size.width - 3f, size.height - 3f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner.toPx() - 1f, corner.toPx() - 1f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.4.dp.toPx()),
                    )
                },
        )
        content()
    }
}

private fun blurPass(src: IntArray, w: Int, h: Int, radius: Int, horizontal: Boolean): IntArray {
    val out = IntArray(src.size)
    val len = if (horizontal) w else h
    val lines = if (horizontal) h else w
    val r = radius.coerceAtLeast(1)
    for (line in 0 until lines) {
        var sr = 0
        var sg = 0
        var sb = 0
        for (i in -r..r) {
            val idx = if (horizontal) line * w + i.coerceIn(0, len - 1) else i.coerceIn(0, len - 1) * w + line
            val c = src[idx]
            sr += (c shr 16) and 0xFF
            sg += (c shr 8) and 0xFF
            sb += c and 0xFF
        }
        val n = 2 * r + 1
        for (i in 0 until len) {
            val dst = if (horizontal) line * w + i else i * w + line
            out[dst] = (0xFF shl 24) or ((sr / n) shl 16) or ((sg / n) shl 8) or (sb / n)
            val outIdx = if (horizontal) line * w + (i - r).coerceIn(0, len - 1) else (i - r).coerceIn(0, len - 1) * w + line
            val inIdx = if (horizontal) line * w + (i + r + 1).coerceIn(0, len - 1) else (i + r + 1).coerceIn(0, len - 1) * w + line
            val co = src[outIdx]
            val ci = src[inIdx]
            sr += ((ci shr 16) and 0xFF) - ((co shr 16) and 0xFF)
            sg += ((ci shr 8) and 0xFF) - ((co shr 8) and 0xFF)
            sb += (ci and 0xFF) - (co and 0xFF)
        }
    }
    return out
}

/** 把当前页面软件渲染成 320px 宽小图 → 双向高斯模糊 → 略提饱和度 → 放大回窗口尺寸作为玻璃背景采样源。 */
fun captureBlurredBackdrop(view: View, dark: Boolean): WallpaperImage? {
    val rw = view.width
    val rh = view.height
    if (rw < 32 || rh < 32) return null
    val sw = 384
    val sh = (sw.toFloat() * rh / rw).roundToInt().coerceAtLeast(2)
    val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
    try {
        val c = Canvas(small)
        c.scale(sw.toFloat() / rw, sh.toFloat() / rh)
        view.draw(c)
        val src = IntArray(sw * sh)
        small.getPixels(src, 0, sw, 0, 0, sw, sh)
        // 液态玻璃要透出清晰内容供棱边折射：轻度模糊（约全屏 6px），保留封面轮廓和文字色块。
        var cur = src
        repeat(2) {
            cur = blurPass(cur, sw, sh, 1, horizontal = true)
            cur = blurPass(cur, sw, sh, 1, horizontal = false)
        }
        // 轻微提高饱和度，让透出来的颜色像 iOS 液态玻璃一样鲜活而不发灰。
        for (i in cur.indices) {
            val c0 = cur[i]
            val r0 = (c0 shr 16) and 0xFF
            val g0 = (c0 shr 8) and 0xFF
            val b0 = c0 and 0xFF
            val lum = (r0 * 0.299f + g0 * 0.587f + b0 * 0.114f)
            val sat = 1.06f
            val r1 = (lum + (r0 - lum) * sat).roundToInt().coerceIn(0, 255)
            val g1 = (lum + (g0 - lum) * sat).roundToInt().coerceIn(0, 255)
            val b1 = (lum + (b0 - lum) * sat).roundToInt().coerceIn(0, 255)
            cur[i] = (0xFF shl 24) or (r1 shl 16) or (g1 shl 8) or b1
        }
        val blurredSmall = Bitmap.createBitmap(cur, sw, sh, Bitmap.Config.ARGB_8888)
        val full = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
        try {
            val fc = Canvas(full)
            val p = Paint(Paint.FILTER_BITMAP_FLAG)
            fc.drawBitmap(blurredSmall, null, Rect(0, 0, rw, rh), p)
            val fullPix = IntArray(rw * rh)
            full.getPixels(fullPix, 0, rw, 0, 0, rw, rh)
            return WallpaperImage(full.asImageBitmap(), fullPix, rw, rh, dark)
        } finally {
            blurredSmall.recycle()
        }
    } catch (_: Throwable) {
        return null
    } finally {
        small.recycle()
    }
}