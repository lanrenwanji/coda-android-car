package com.coda.music.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.coda.music.ui.theme.Coda

/**
 * 液态玻璃（Liquid Glass）。
 *
 * 三层叠加，尽量贴近 iOS 26 的观感：
 *  1. 底色：竖向渐变，上浅下深的半透明玻璃底；
 *  2. 折光：顶部一条高光 + 底部压暗，模拟光从上方穿过玻璃的折射；
 *  3. 边缘：顶部亮、底部回光的 1px 描边（由 [glassRimBrush] 提供）。
 *
 * 只负责"面"，不裁剪形状：调用方原本已经有 clip，这里直接铺满那块区域，
 * 所以任何圆角、任何形状的容器都能直接用，不会出现圆角对不上、边缘被切的问题。
 */
@Composable
fun Modifier.liquidGlass(
    strength: Float = 1f,
    tint: Color? = null,
): Modifier {
    val palette = Coda.colors
    val dark = palette.isDark
    val k = strength.coerceIn(0f, 1.5f)

    // 透明度是"像不像玻璃"的关键：太不透明就成了白卡，太透就看不清内容。
    // 亮色模式下压到 0.66/0.50，让底下的封面和列表能透出来；深色模式再透一点。
    val topAlpha = (if (dark) 0.58f else 0.66f) * k
    val bottomAlpha = (if (dark) 0.46f else 0.50f) * k
    val sheenTop = (if (dark) 0.16f else 0.42f) * k
    val shadeBottom = (if (dark) 0.30f else 0.10f) * k

    // 底部带一点冷灰，让玻璃在白底上也能看出竖向渐变，而不是一片死白。
    val bottomTone = tint ?: if (dark) Color(0xFF141418) else Color(0xFFE7E9F0)
    val topTone = tint ?: if (dark) Color(0xFF26262B) else Color(0xFFFFFFFF)

    return this
        .drawBehind {
            // 底色
            drawRect(
                brush = Brush.verticalGradient(
                    0f to topTone.copy(alpha = topAlpha),
                    0.55f to topTone.copy(alpha = (topAlpha + bottomAlpha) / 2f),
                    1f to bottomTone.copy(alpha = bottomAlpha),
                ),
            )
            // 顶部高光：前 42% 高度内快速衰减，形成一道柔和的折光
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = sheenTop),
                    0.42f to Color.Transparent,
                ),
            )
            // 底部压暗 + 一点回光，让玻璃有厚度
            drawRect(
                brush = Brush.verticalGradient(
                    0.82f to Color.Transparent,
                    1f to Color.Black.copy(alpha = shadeBottom),
                ),
            )
            // 左上角的一点散射高光
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = (if (dark) 0.06f else 0.18f) * k),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.18f, size.height * 0.05f),
                    radius = size.minDimension * 0.9f,
                ),
            )
        }
}

/** 玻璃边缘描边：顶部最亮、中部回落、底部再带一点反光。 */
@Composable
fun glassRimBrush(strength: Float = 1f): Brush {
    val dark = Coda.colors.isDark
    val k = strength.coerceIn(0f, 1.5f)
    return Brush.verticalGradient(
        0f to Color.White.copy(alpha = (if (dark) 0.34f else 0.92f) * k),
        0.45f to Color.White.copy(alpha = (if (dark) 0.08f else 0.32f) * k),
        1f to Color.White.copy(alpha = (if (dark) 0.20f else 0.62f) * k),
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
            ambientColor = Color.Black.copy(alpha = 0.20f),
            spotColor = Color.Black.copy(alpha = 0.26f),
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
 * 系统组件（ModalBottomSheet / Surface / Card）只能传一个纯色，
 * 这里给它一个"半透明玻璃色"，让它们也能透出背后的内容。
 */
@Composable
fun glassContainerColor(): Color =
    if (Coda.colors.isDark) Color(0xF016161A) else Color(0xF2F9FAFE)
