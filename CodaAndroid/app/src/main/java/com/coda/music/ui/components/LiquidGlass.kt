package com.coda.music.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.coda.music.ui.theme.Coda

/**
 * 液态玻璃（Liquid Glass）。
 *
 * 参照 liquidglass.onemorethink.dev 那套 WebGL2 的做法，用 Compose 的绘制能力复刻它的四层结构：
 *  1. 玻璃面：一层极淡的白（拿到背景采样时）或一层雾面白（拿不到时），后面的颜色要能透上来；
 *  2. 折光：左上角一团散射高光 + 顶部一道斜向反光 + 底部压暗回光，玻璃才有厚度；
 *  3. 边缘：一圈环形高光（sweepGradient），左上最亮、右下回光，不是死板的白描边；
 *  4. 折射：弹层那层背景已经被放大 + 模糊铺进来（见 [liquidGlassBackdrop]），边缘像透镜一样推开内容。
 */
@Composable
fun Modifier.liquidGlass(
    strength: Float = 1f,
    tint: Color? = null,
    clear: Boolean = false,
    /** 传了圆角就顺手画一圈折光边，省得每个调用点自己再套一层 border。 */
    rimCorner: Dp? = null,
    rimStrength: Float = 0.75f,
): Modifier {
    val palette = Coda.colors
    val dark = palette.isDark
    val k = strength.coerceIn(0f, 1.5f)

    // clear：背后的画面已经被模糊铺进来了，玻璃面只要极淡一层白；
    // frosted：没有背景可借，必须自己撑出卡片的形，否则白底上什么都看不见。
    val useClear = clear || LocalBackdropLayer.current != null
    val fillAlpha = when {
        useClear && dark -> 0.06f * k
        useClear -> 0.10f * k
        dark -> 0.44f * k
        else -> 0.46f * k
    }
    val fillTone = tint ?: if (dark) Color(0xFF1B1B1F) else Color.White
    val specular = (if (dark) 0.20f else 0.55f) * k
    val shade = (if (dark) 0.28f else 0.06f) * k

    return this
        .drawBehind {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        fillTone.copy(alpha = fillAlpha),
                        fillTone.copy(alpha = fillAlpha * 0.72f),
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
            )
            // 左上角的散射高光：玻璃被照亮的那一坨
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = specular * 0.85f),
                        Color.White.copy(alpha = specular * 0.22f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.16f, size.height * 0.02f),
                    radius = size.maxDimension * 0.72f,
                ),
            )
            // 顶部一道斜向反光
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = specular * 0.75f),
                        Color.White.copy(alpha = specular * 0.16f),
                        Color.Transparent,
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width * 0.75f, size.height * 0.55f),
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
                    0.93f to Color.Transparent,
                    1f to Color.White.copy(alpha = specular * 0.30f),
                ),
            )
        }
        .then(
            if (rimCorner != null) {
                Modifier
                    .shadow(
                        elevation = 10.dp,
                        shape = RoundedCornerShape(rimCorner),
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.10f),
                        spotColor = Color.Black.copy(alpha = 0.14f),
                    )
                    .border(
                    BorderStroke(0.8.dp, glassRimBrush(rimStrength)),
                    RoundedCornerShape(rimCorner),
                )
            } else Modifier,
        )
}

/**
 * 背景采样层：根节点把「弹层下面的整页」录进 [GraphicsLayer]，
 * 弹层再把这层放大 + 模糊画进自己的形状里，就有了真的背景折射。
 *
 * 取不到（普通页面里的卡片）时，玻璃自动走雾面模式。
 */
val LocalBackdropLayer = compositionLocalOf<GraphicsLayer?> { null }

/**
 * 底栏 / 迷你播放条 / 弹层专用的采样层：只录页面内容，不含这些栏本身。
 *
 * 单独开一个 local，是为了不让页面里的普通卡片也跟着变成 clear —— 它们身后没东西可折射，
 * 变成 clear 只会变成一层看不见的白。
 */
val LocalChromeBackdrop = compositionLocalOf<GraphicsLayer?> { null }

/** 环形边缘高光：左上最亮、右下回光，代替死板的一圈白边。 */
@Composable
fun glassRimBrush(strength: Float = 1f): Brush {
    val dark = Coda.colors.isDark
    val k = strength.coerceIn(0f, 1.5f)
    val peak = (if (dark) 0.42f else 0.95f) * k
    val mid = (if (dark) 0.10f else 0.34f) * k
    return Brush.sweepGradient(
        0.00f to Color.White.copy(alpha = peak),
        0.25f to Color.White.copy(alpha = mid),
        0.50f to Color.White.copy(alpha = peak * 0.45f),
        0.72f to Color.White.copy(alpha = mid * 0.9f),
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
            .liquidGlass()
            .then(if (rim) Modifier.border(BorderStroke(0.9.dp, glassRimBrush()), shape) else Modifier),
    ) { content() }
}

/** 圆角很小 / 圆形按钮用的微型玻璃面，避免描边在大圆角上出现脏边。 */
@Composable
fun Modifier.miniGlass(): Modifier = this
    .liquidGlass(strength = 0.9f)

/**
 * 页面底：一层很淡的彩色渐变。
 *
 * 参考站上的玻璃之所以看得出来，是因为它背后永远有一张有颜色的壁纸 ——
 * 纯白底上，玻璃就是白底，什么都看不出来。所以整页先铺三团很淡的色，
 * 卡片的折光、底栏的折射才有东西可折。
 */
@Composable
fun Modifier.pageBackdrop(): Modifier {
    val dark = Coda.colors.isDark
    return this.drawBehind {
        drawRect(if (dark) Color(0xFF0F0F12) else Color(0xFFF7F7F8))
        if (dark) {
            drawRect(
                Brush.radialGradient(
                    listOf(Color(0x5524304E), Color.Transparent),
                    center = Offset(size.width * 0.10f, size.height * 0.00f),
                    radius = size.maxDimension * 0.9f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    listOf(Color(0x443A1E2E), Color.Transparent),
                    center = Offset(size.width * 0.95f, size.height * 0.30f),
                    radius = size.maxDimension * 0.75f,
                ),
            )
        } else {
            drawRect(
                Brush.radialGradient(
                    listOf(Color(0x66AFC8FF), Color.Transparent),
                    center = Offset(size.width * 0.10f, size.height * 0.00f),
                    radius = size.maxDimension * 0.9f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    listOf(Color(0x55FFC6D8), Color.Transparent),
                    center = Offset(size.width * 0.96f, size.height * 0.26f),
                    radius = size.maxDimension * 0.72f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    listOf(Color(0x44C6BDFF), Color.Transparent),
                    center = Offset(size.width * 0.55f, size.height * 1.02f),
                    radius = size.maxDimension * 0.85f,
                ),
            )
        }
    }
}

/**
 * 盖在内容「之上」的一层玻璃光泽。
 *
 * [liquidGlass] 是画在内容底下的底色，封面、封面卡这类内容会把它整个盖住；
 * 想要「一道光扫过这张卡」，得在内容画完之后再补：
 *  顶部一道斜向反光 → 底边压暗 → 底边回光。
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
 * 按压会「鼓起来」的玻璃：参照站里每个 controls 都在指针下微微胀大（spring ζ 0.42）。
 * 弹簧常数取硬一点，手感才跟得上手指，不至于拖沓。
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
 * 系统组件（ModalBottomSheet / Surface / Card）只能传一个纯色，
 * 这里给它一个「半透明玻璃色」，让它们也能透出背后的内容。
 */
@Composable
fun glassContainerColor(): Color =
    if (Coda.colors.isDark) Color(0xF016161A) else Color(0xF2F9FAFE)

/** 把整页录进一个 [GraphicsLayer]，供上层弹层做背景折射。 */
fun Modifier.captureBackdrop(layer: GraphicsLayer): Modifier = this.drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}
