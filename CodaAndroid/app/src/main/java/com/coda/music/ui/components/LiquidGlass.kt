package com.coda.music.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.FilterQuality
import kotlin.math.roundToInt
import com.coda.music.ui.theme.Coda

/**
 * 液态玻璃（Liquid Glass）v2 —— 真正的「把身后的画面折进来」。
 *
 * 参照 https://github.com/bilalgursen/liquid-glass 与 liquidglass.onemorethink.dev 的核心做法：
 * 玻璃不是「一层半透明白」，而是**采样自己身下那块背景、按玻璃的形状重画一遍**：
 *  1. 主体：把壁纸按自身坐标放大一点画进来，隔着玻璃看后面的颜色；
 *  2. 边缘折光（bend / rim）：靠边的一圈再放大一截，像透镜把背景掰弯（对应参考库的 refraction rim）；
 *  3. 玻璃面：一层很淡的白（或深色）面 + 左上散射高光 + 顶部斜反光 + 底边压暗回光；
 *  4. 边缘：一圈 sweepGradient 环光（左上最亮、右下回光）+ 投影。
 *
 * 壁纸由根节点按窗口画，坐标直接写进 [LiquidWallpaperState]，所以每张卡片都无需额外录层，
 * Android 9（车机，没有 RenderEffect / AGSL）上同样有效。
 */
@Composable
fun Modifier.liquidGlass(
    strength: Float = 1f,
    tint: Color? = null,
    clear: Boolean = false,
    /** 传了圆角就顺手画一圈折光边 + 投影；同时用于边缘折光带的形状。 */
    rimCorner: Dp? = null,
    rimStrength: Float = 0.75f,
    /** true 时强制走旧的叠层高光（用于铺在已模糊 backdrop 之上的底栏 / 弹层），不做壁纸逐像素折射。 */
    overlay: Boolean = false,
    /** 非空时走参考库的 tinted 玻璃：用这枚颜色铺满玻璃面，带顶部反光 / 内阴影 / 折光边（不再折射背景）。 */
    fill: Color? = null,
): Modifier {
    val palette = Coda.colors
    val dark = palette.isDark
    val k = strength.coerceIn(0f, 1.5f)

    // 真液态玻璃：只要背后是壁纸（且没被 tint/overlay 关掉），就走复刻参考库着色器的逐像素折射。
    val wallpaper = LocalLiquidWallpaper.current
    val wallImage = if (wallpaper != null && tint == null && !overlay) {
        remember(wallpaper, wallpaper.size, dark) { wallpaper.imageFor(dark) }
    } else {
        null
    }
    val refractWallpaper = wallImage != null && wallpaper != null

    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val glassCache = remember { GlassBitmapCache() }
    val cornerPx = with(density) { (rimCorner ?: 0.dp).toPx() }
    val densityPx = density.density
    // 旧的叠层路径（tinted 玻璃 / backdrop 模糊之上的底栏与弹层）用
    val sampled = LocalBackdropLayer.current != null || LocalChromeBackdrop.current != null

    val fillTone = tint ?: if (dark) Color(0xFF14141A) else Color.White
    val fillAlpha = when {
        refractWallpaper && dark -> 0.18f * k
        refractWallpaper -> 0.20f * k
        (clear || sampled) && dark -> 0.06f * k
        clear || sampled -> 0.10f * k
        dark -> 0.30f * k
        else -> 0.32f * k
    }
    val specular = (if (dark) 0.16f else 0.32f) * k
    val shade = (if (dark) 0.26f else 0.08f) * k

    return this
        .onGloballyPositioned { origin = it.positionInWindow() }
        .drawBehind {
            if (refractWallpaper) {
                val wp = wallpaper!!
                val wPx = size.width.roundToInt()
                val hPx = size.height.roundToInt()
                val img = glassCache.obtain(
                    wall = wallImage!!,
                    ox = origin.x,
                    oy = origin.y,
                    wPx = wPx,
                    hPx = hPx,
                    radiusPx = if (rimCorner != null) cornerPx else -1f,
                    dark = dark,
                    strength = k,
                    tint = if (dark) 0.55f else 0.54f,
                    dispersion = 0.12f,
                    density = densityPx,
                    wallOx = wp.origin.x,
                    wallOy = wp.origin.y,
                    fillRgb = fill?.let {
                        ((it.red * 255f + 0.5f).toInt() shl 16) or
                            ((it.green * 255f + 0.5f).toInt() shl 8) or
                            (it.blue * 255f + 0.5f).toInt()
                    } ?: -1,
                )
                if (img != null) {
                    drawImage(
                        image = img,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(img.width, img.height),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(wPx, hPx),
                        filterQuality = FilterQuality.Low,
                    )
                    return@drawBehind
                }
            }

            // 玻璃面：淡一层白/黑，压住背景、托起文字
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        fillTone.copy(alpha = fillAlpha),
                        fillTone.copy(alpha = fillAlpha * 0.58f),
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
            )
            // 左上角的散射高光：玻璃被照亮的那一坨
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = specular * 0.80f),
                        Color.White.copy(alpha = specular * 0.20f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.14f, size.height * 0.00f),
                    radius = size.maxDimension * 0.66f,
                ),
            )
            // 顶部一道斜向反光
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = specular * 0.78f),
                        Color.White.copy(alpha = specular * 0.14f),
                        Color.Transparent,
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width * 0.78f, size.height * 0.62f),
                ),
            )
            // 顶边一条锐利的内反光（真玻璃棱边）
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = (if (dark) 0.32f else 0.60f) * k),
                    0.10f to Color.White.copy(alpha = 0.08f * k),
                    0.26f to Color.Transparent,
                ),
            )
            // 底边压暗，做出厚度
            drawRect(
                brush = Brush.verticalGradient(
                    0.78f to Color.Transparent,
                    1f to Color.Black.copy(alpha = shade),
                ),
            )
            // 底边回光
            drawRect(
                brush = Brush.verticalGradient(
                    0.92f to Color.Transparent,
                    1f to Color.White.copy(alpha = specular * 0.38f),
                ),
            )
        }
        .then(
            if (rimCorner != null) {
                Modifier
                    .shadow(
                        elevation = 12.dp,
                        shape = RoundedCornerShape(rimCorner),
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.14f),
                        spotColor = Color.Black.copy(alpha = 0.20f),
                    )
                    .border(
                        BorderStroke(1.dp, glassRimBrush(rimStrength)),
                        RoundedCornerShape(rimCorner),
                    )
            } else Modifier,
        )
}

/** 壁纸在窗口里的位置和大小：根节点填，玻璃卡片读。 */
class LiquidWallpaperState {
    var origin by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(Size.Zero)

    @Volatile
    private var cached: WallpaperImage? = null

    /** 按当前窗口像素尺寸生成（或复用）壁纸位图；壁纸只画一次，页面底与玻璃采样共用同一份像素。 */
    fun imageFor(dark: Boolean): WallpaperImage? {
        val sw = size.width.toInt()
        val sh = size.height.toInt()
        if (sw < 2 || sh < 2) return null
        val cur = cached
        if (cur != null && cur.width == sw && cur.height == sh && cur.dark == dark) return cur
        val built = LiquidWallpaperRenderer.build(sw, sh, dark)
        cached = built
        return built
    }
}

/** 根节点提供的壁纸采样信息；播放页、弹层等自己画背景的地方提供 null 关掉。 */
val LocalLiquidWallpaper = compositionLocalOf<LiquidWallpaperState?> { null }

/**
 * 整页壁纸：iOS 26 那种彩色流体底 + 几颗边缘清楚的光斑。
 *
 * 玻璃要「看得出是玻璃」，背后必须永远有颜色可折，而且得有**边界**：
 * 纯渐变被放大 20% 也看不出变化，光斑的亮暗交界被折进玻璃边缘，镜片感才立得住。
 */
fun DrawScope.drawLiquidWallpaper(canvasSize: Size, dark: Boolean) {
    val w = canvasSize.width
    val h = canvasSize.height
    if (w <= 0f || h <= 0f) return
    val d = maxOf(w, h)

    fun disc(cx: Float, cy: Float, radius: Float, color: Color, alpha: Float) {
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to color.copy(alpha = alpha),
                    0.60f to color.copy(alpha = alpha * 0.94f),
                    0.76f to color.copy(alpha = alpha * 0.62f),
                    0.88f to color.copy(alpha = alpha * 0.22f),
                    1.00f to Color.Transparent,
                ),
                center = Offset(w * cx, h * cy),
                radius = radius,
            ),
            topLeft = Offset.Zero,
            size = canvasSize,
        )
    }

    if (dark) {
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF080D1C), Color(0xFF17143C), Color(0xFF0A1222)),
                start = Offset.Zero,
                end = Offset(w, h),
            ),
            size = canvasSize,
        )
        disc(0.08f, 0.10f, d * 0.44f, Color(0xFF2F62FF), 0.88f)
        disc(0.30f, 0.80f, d * 0.30f, Color(0xFF00B8E6), 0.66f)
        disc(0.52f, 0.16f, d * 0.28f, Color(0xFF7C3AED), 0.70f)
        disc(0.72f, 0.64f, d * 0.36f, Color(0xFFFF2E7E), 0.74f)
        disc(0.93f, 0.18f, d * 0.30f, Color(0xFF00D2A0), 0.58f)
        disc(0.86f, 0.96f, d * 0.34f, Color(0xFFFF7A2E), 0.70f)
        disc(0.42f, 1.02f, d * 0.34f, Color(0xFF4F46E5), 0.70f)
        val m = minOf(w, h)
        fun bubble(cx: Float, cy: Float, r: Float, color: Color, alpha: Float) {
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to color.copy(alpha = alpha),
                        0.58f to color.copy(alpha = alpha * 0.88f),
                        0.82f to color.copy(alpha = alpha * 0.42f),
                        1.00f to Color.Transparent,
                    ),
                    center = Offset(w * cx, h * cy),
                    radius = m * r,
                ),
                size = canvasSize,
            )
        }
        bubble(0.18f, 0.30f, 0.090f, Color(0xFF93C5FD), 0.34f)
        bubble(0.38f, 0.62f, 0.110f, Color(0xFF67E8F9), 0.32f)
        bubble(0.62f, 0.30f, 0.085f, Color(0xFFFDE68A), 0.30f)
        bubble(0.83f, 0.55f, 0.100f, Color(0xFFF9A8D4), 0.32f)
        bubble(0.55f, 0.85f, 0.090f, Color(0xFFC4B5FD), 0.30f)
        bubble(0.28f, 0.95f, 0.075f, Color(0xFF6EE7B7), 0.28f)
        bubble(0.72f, 0.12f, 0.070f, Color.White, 0.24f)
        bubble(0.95f, 0.78f, 0.090f, Color(0xFFFDBA74), 0.30f)
    } else {
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFE9EEFF), Color(0xFFFBE8F6), Color(0xFFE6F2FF), Color(0xFFFFF1E2)),
                start = Offset.Zero,
                end = Offset(w, h),
            ),
            size = canvasSize,
        )
        disc(0.10f, 0.14f, d * 0.44f, Color(0xFF3D7BFF), 0.80f)
        disc(0.30f, 0.80f, d * 0.30f, Color(0xFF22C8E8), 0.62f)
        disc(0.52f, 0.16f, d * 0.28f, Color(0xFF8B5CF6), 0.58f)
        disc(0.72f, 0.62f, d * 0.36f, Color(0xFFFF5CA8), 0.72f)
        disc(0.93f, 0.20f, d * 0.30f, Color(0xFFFF9838), 0.74f)
        disc(0.86f, 0.95f, d * 0.34f, Color(0xFFFFC24D), 0.68f)
        disc(0.42f, 1.02f, d * 0.34f, Color(0xFF35D6A4), 0.56f)
        disc(0.04f, 0.92f, d * 0.30f, Color(0xFF7C4DFF), 0.66f)
        // 左上角一片柔光：给玻璃高光一块亮底，玻璃才有对比
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color.White.copy(alpha = 0.30f), Color.Transparent),
                start = Offset.Zero,
                end = Offset(w * 0.55f, h * 0.75f),
            ),
            size = canvasSize,
        )
        // 中尺度的小光斑：卡片边缘的折光带把这些圆斑「掰弯」才看得出来是透镜
        val m = minOf(w, h)
        fun bubble(cx: Float, cy: Float, r: Float, color: Color, alpha: Float) {
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to color.copy(alpha = alpha),
                        0.58f to color.copy(alpha = alpha * 0.88f),
                        0.82f to color.copy(alpha = alpha * 0.42f),
                        1.00f to Color.Transparent,
                    ),
                    center = Offset(w * cx, h * cy),
                    radius = m * r,
                ),
                size = canvasSize,
            )
        }
        bubble(0.18f, 0.30f, 0.090f, Color.White, 0.55f)
        bubble(0.38f, 0.62f, 0.110f, Color(0xFF7FE3FF), 0.52f)
        bubble(0.62f, 0.30f, 0.085f, Color(0xFFFFD86B), 0.52f)
        bubble(0.83f, 0.55f, 0.100f, Color(0xFFFF8FC2), 0.52f)
        bubble(0.55f, 0.85f, 0.090f, Color(0xFFC4A6FF), 0.48f)
        bubble(0.28f, 0.95f, 0.075f, Color(0xFF6EE7B7), 0.48f)
        bubble(0.72f, 0.12f, 0.070f, Color.White, 0.42f)
        bubble(0.95f, 0.78f, 0.090f, Color(0xFFFFB36B), 0.48f)
        bubble(0.05f, 0.62f, 0.080f, Color(0xFF9DB8FF), 0.48f)
        bubble(0.45f, 0.45f, 0.060f, Color.White, 0.40f)
    }
}

/**
 * 背景采样层：根节点把「弹层下面的整页」录进 [GraphicsLayer]，
 * 弹层再把这层放大 + 模糊画进自己的形状里，就有了真的背景折射。
 */
val LocalBackdropLayer = compositionLocalOf<GraphicsLayer?> { null }

/**
 * 底栏 / 迷你播放条 / 弹层专用的采样层：只录页面内容，不含这些栏本身。
 */
val LocalChromeBackdrop = compositionLocalOf<GraphicsLayer?> { null }

/** 环形边缘高光：左上最亮、右下回光，代替死板的一圈白边。 */
@Composable
fun glassRimBrush(strength: Float = 1f): Brush {
    val dark = Coda.colors.isDark
    val k = strength.coerceIn(0f, 1.5f)
    val peak = (if (dark) 0.55f else 1.0f) * k
    val mid = (if (dark) 0.14f else 0.30f) * k
    return Brush.sweepGradient(
        0.00f to Color.White.copy(alpha = peak),
        0.20f to Color.White.copy(alpha = mid),
        0.50f to Color.White.copy(alpha = peak * 0.55f),
        0.74f to Color.White.copy(alpha = mid * 0.8f),
        1.00f to Color.White.copy(alpha = peak),
    )
}

/** 带液态玻璃的容器：裁剪 + 玻璃面 + 描边 + 投影，一步到位。 */
@Composable
fun LiquidGlassBox(
    modifier: Modifier = Modifier,
    corner: Dp = 16.dp,
    elevate: Boolean = false,
    rim: Boolean = true,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(corner)
    val base = if (elevate) {
        Modifier.shadow(
            elevation = 18.dp,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.18f),
            spotColor = Color.Black.copy(alpha = 0.24f),
        )
    } else Modifier

    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .then(base)
            .clip(shape)
            .liquidGlass(rimCorner = corner)
            .then(if (rim) Modifier.border(BorderStroke(0.9.dp, glassRimBrush()), shape) else Modifier),
    ) { content() }
}

/** 圆角很小 / 圆形按钮用的微型玻璃面，避免描边在大圆角上出现脏边。 */
@Composable
fun Modifier.miniGlass(): Modifier = this
    .liquidGlass(strength = 0.9f)

/** 页面底：整张彩色流体壁纸（用缓存的壁纸位图，和玻璃采样同一份像素）。 */
@Composable
fun Modifier.pageBackdrop(): Modifier {
    val dark = Coda.colors.isDark
    val wp = LocalLiquidWallpaper.current
    val img = if (wp != null) remember(wp, wp.size, dark) { wp.imageFor(dark) } else null
    return this.drawBehind {
        if (img != null) {
            drawImage(
                image = img.image,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(img.width, img.height),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                filterQuality = FilterQuality.Low,
            )
        } else {
            drawLiquidWallpaper(size, dark)
        }
    }
}

/**
 * 盖在内容「之上」的一层玻璃光泽。
 */
@Composable
fun Modifier.glassGloss(strength: Float = 1f): Modifier {
    val k = strength.coerceIn(0f, 1.5f)
    return this.drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.22f * k),
                    Color.White.copy(alpha = 0.05f * k),
                    Color.Transparent,
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width * 0.9f, size.height * 0.9f),
            ),
        )
        drawRect(
            brush = Brush.verticalGradient(
                0.80f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.14f * k),
            ),
        )
        drawRect(
            brush = Brush.verticalGradient(
                0.94f to Color.Transparent,
                1f to Color.White.copy(alpha = 0.10f * k),
            ),
        )
    }
}

/**
 * 按压会「鼓起来」的玻璃：spring ζ 0.55 / stiffness 900。
 */
@Composable
fun Modifier.glassPressable(
    onClick: () -> Unit,
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = 0.55f,
            stiffness = 900f,
        ),
        label = "glassPress",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

/**
 * 系统组件（AlertDialog 等）只能传一个纯色，这里给一个偏玻璃色的半透明底。
 */
@Composable
fun glassContainerColor(): Color =
    if (Coda.colors.isDark) Color(0xEE17171D) else Color(0xEEF5F7FF)

/** 把整页录进一个 [GraphicsLayer]，供上层弹层做背景折射。 */
fun Modifier.captureBackdrop(layer: GraphicsLayer): Modifier = this.drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}