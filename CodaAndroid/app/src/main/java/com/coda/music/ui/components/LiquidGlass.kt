package com.coda.music.ui.components
import androidx.compose.ui.unit.dp

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.coda.music.ui.theme.Coda
import com.coda.music.ui.theme.Theme
import kotlin.math.roundToInt

/**
 * 液态玻璃（Liquid Glass）—— 全局唯一材质。
 *
 * 所有玻璃元素都走 [bilalgursen/liquid-glass](https://github.com/bilalgursen/liquid-glass)
 * 的同一套片元着色器（见 [GlassRefraction.kt]）：
 *  - clear 玻璃（[fill] == null）：采样身下同一份壁纸位图，SDF 高度场驱动边缘折射、色散彩边、
 *    顶部反光、内阴影带、贴边 rim 亮线与底边 caustic；
 *  - tinted 玻璃（[fill] != null）：用指定颜色铺满玻璃面，棱边 20% 透回页面底色，
 *    仍带同一套反光 / 内阴影 / rim / caustic。
 *
 * 不再保留「半透明白板 + 渐变高光 + 白描边」的旧叠层路径：圆角、阴影、描边全部由这一个材质统一。
 */
@Composable
fun Modifier.liquidGlass(
    strength: Float = Theme.Glass.STRENGTH_CLEAR,
    corner: Dp = Theme.Glass.card,
    fill: Color? = null,
    wallOverride: WallpaperImage? = null,
    tintAlpha: Float? = null,
    dispersion: Float = 0.12f,
    refractionMul: Float = 1f,
): Modifier {
    val palette = Coda.colors
    val dark = palette.isDark
    val k = strength.coerceIn(0.2f, 2.2f)

    val wallpaper = LocalLiquidWallpaper.current
    val wallImage = wallOverride ?: if (wallpaper != null) {
        remember(wallpaper, wallpaper.size, dark) { wallpaper.imageFor(dark) }
    } else null
    // 没有壁纸的页面（正在播放等）也能用 tinted 材质：着色器不采样背景，这里只需要一张占位图。
    val fallbackWall = remember(dark) { LiquidWallpaperRenderer.build(4, 4, dark) }
    val wall = wallImage ?: fallbackWall
    val solidFill = fill ?: if (wallImage == null) {
        if (dark) Color(0xFF1D1D24) else Color(0xFFF3F4FA)
    } else null

    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val glassCache = remember { GlassBitmapCache() }
    val cornerPx = with(density) { corner.toPx() }
    val densityPx = density.density
    val wallOx = wallpaper?.origin?.x ?: 0f
    val wallOy = wallpaper?.origin?.y ?: 0f

    return this
        .onGloballyPositioned { origin = it.positionInWindow() }
        .drawBehind {
            val wPx = size.width.roundToInt()
            val hPx = size.height.roundToInt()
            if (wPx < 2 || hPx < 2) return@drawBehind
            val img = glassCache.obtain(
                wall = wall,
                ox = origin.x,
                oy = origin.y,
                wPx = wPx,
                hPx = hPx,
                radiusPx = cornerPx,
                dark = dark,
                strength = k,
                tint = tintAlpha ?: if (dark) 0.55f else 0.54f,
                dispersion = dispersion,
                refractionMul = refractionMul,
                density = densityPx,
                wallOx = wallOx,
                wallOy = wallOy,
                fillRgb = solidFill?.let {
                    ((it.red * 255f + 0.5f).toInt() shl 16) or
                        ((it.green * 255f + 0.5f).toInt() shl 8) or
                        (it.blue * 255f + 0.5f).toInt()
                } ?: -1,
            ) ?: return@drawBehind
            drawImage(
                image = img,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(img.width, img.height),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(wPx, hPx),
                filterQuality = FilterQuality.Low,
            )
        }
}

/**
 * 干净的平面卡片（Apple / iOS 风格）：纯色表面 + 圆角，不用玻璃。
 * 内容区（列表行、卡片、设置项、弹层）统一走这个，只有悬浮的底栏/侧栏/播放条才用液态玻璃。
 */
@Composable
fun Modifier.plainCard(
    corner: Dp = Theme.Radius.panel,
    fill: Color? = null,
    elevated: Boolean = false,
): Modifier {
    val palette = Coda.colors
    val shape = RoundedCornerShape(corner)
    val base = if (elevated) {
        shadow(
            elevation = 8.dp,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.07f),
            spotColor = Color.Black.copy(alpha = 0.10f),
        )
    } else Modifier
    return this
        .then(base)
        .clip(shape)
        .background(fill ?: palette.surface)
}

/**
 * 兼容旧调用：现在等同于 [plainCard]，不再给内容元素套玻璃。
 */
@Composable
fun Modifier.glassContainer(
    corner: Dp = Theme.Glass.card,
    fill: Color? = null,
    strength: Float = Theme.Glass.STRENGTH_CLEAR,
    elevation: Dp = 12.dp,
): Modifier = plainCard(corner = corner, fill = fill, elevated = elevation >= 10.dp)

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

/** 根节点提供的壁纸采样信息；正在播放页等自带背景的页面可以换一份自己的状态。 */
val LocalLiquidWallpaper = compositionLocalOf<LiquidWallpaperState?> { null }

/**
 * 页面底：铺满缓存的壁纸位图（与玻璃采样同一份像素）。
 * 位图还没生成的第一帧用同色系底色兜底，避免闪出另一种配色。
 */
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
            val base = if (dark) {
                listOf(Color(0xFF0B0B0D), Color(0xFF121216), Color(0xFF0B0B0D))
            } else {
                listOf(Color(0xFFFCFCFD), Color(0xFFF7F7FA), Color(0xFFF4F4F8))
            }
            drawRect(
                brush = Brush.linearGradient(
                    colors = base,
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
                size = size,
            )
        }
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
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(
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
/** 系统 AlertDialog 只能传一个纯色，给一个接近玻璃底色的半透明容器色。 */
@Composable
fun glassContainerColor(): Color =
    if (Coda.colors.isDark) Color(0xEE17171D) else Color(0xEEF5F7FF)
