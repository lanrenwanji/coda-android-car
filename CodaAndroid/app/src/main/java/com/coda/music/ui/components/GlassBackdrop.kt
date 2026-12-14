package com.coda.music.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.coda.music.ui.theme.Coda

/**
 * 真的背景折射。
 *
 * 参照 liquidglass.onemorethink.dev 的 WebGL2 做法：玻璃不是「半透明白」，而是把身后的画面
 * 稍微放大（refract）再模糊（blur）后铺进来 —— 边缘看起来就像一块有厚度的玻璃把背景推开了。
 *
 * [backdrop] 由根节点用 [captureBackdrop] 录好；这里只负责取样、放大、模糊、落到自己的坐标系。
 */
@Composable
fun Modifier.liquidGlassBackdrop(
    backdrop: GraphicsLayer?,
    refract: Float = 0.035f,
    blur: Dp = 16.dp,
    tint: Color = Color.White,
    tintAlpha: Float = 0f,
): Modifier {
    val density = LocalDensity.current
    val palette = Coda.colors
    val sample = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }

    return this
        .onGloballyPositioned { origin = it.positionInWindow() }
        .drawWithContent {
            val source = backdrop
            // RenderEffect 要 Android 12+；车机多为 Android 9，模糊会被忽略，
            // 这时候退成不透明面板，宁可没那么梦幻，也不能让二维码压在文字上看不清。
            if (source != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val radius = with(density) { blur.toPx() }.coerceAtLeast(0.1f)
                sample.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                val cx = size.width / 2f
                val cy = size.height / 2f
                sample.record {
                    withTransform({
                        // 先挪到这块玻璃在屏幕上的位置，再围绕自身中心放大，边缘就「推」出去一点
                        translate(-origin.x, -origin.y)
                        scale(1f + refract, 1f + refract, Offset(origin.x + cx, origin.y + cy))
                    }) {
                        drawLayer(source)
                    }
                }
                drawLayer(sample)
                if (tintAlpha > 0f) {
                    drawRect(tint.copy(alpha = tintAlpha))
                }
            } else {
                drawRect(if (palette.isDark) Color(0xFF1B1B1E) else Color(0xFFFFFFFF))
            }
            drawContent()
        }
}
