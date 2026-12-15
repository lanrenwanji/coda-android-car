package com.coda.music.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.coda.music.ui.theme.Coda

/**
 * 自绘的液态玻璃弹层。
 *
 * Material3 的 [androidx.compose.material3.ModalBottomSheet] 只给一个纯色容器，
 * 挂不上自定义绘制，所以它永远是「半透明白板」，没有折射、没有边缘折光。
 * 这里换成自己画的窗口：整页压暗 → 玻璃升起，玻璃里铺的是身后被放大并模糊过的画面。
 *
 * 宽屏（平板 / 车机）改成居中的圆角卡片，和 iPad 上 sheet 的形态一致。
 */
@Composable
fun GlassSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val backdrop = LocalChromeBackdrop.current
    val palette = Coda.colors

    var risen by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { risen = true }
    val p by animateFloatAsState(
        targetValue = if (closing) 0f else if (risen) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
        label = "glassSheet",
    )
    // 先演完落下的动画再真的关，不然点空白处是整个面板硬生生消失
    LaunchedEffect(closing) {
        if (closing) {
            kotlinx.coroutines.delay(200)
            onDismiss()
        }
    }
    val close: () -> Unit = { if (!closing) closing = true }

    // 根节点为了躲开状态栏 / 导航栏已经整体收进来了，面板要给这一圈留白补上同样的量，
    // 否则压暗只会盖住中间那块，底栏和状态栏还是亮的。
    val density = LocalDensity.current
    val bars = WindowInsets.systemBars
    val padTop = with(density) { bars.getTop(this).toFloat() }
    val padBottom = with(density) { bars.getBottom(this).toFloat() }

    // 不开 Dialog：独立窗口里画不出主页那层录好的背景（采样层会变成空画布），
    // 玻璃就成了普通半透明白板。放在同一棵树上、排在内容之后，既压在底栏上面，
    // 又能真的把身后的画面放大 + 模糊贴进来。
    androidx.activity.compose.BackHandler(enabled = true) { close() }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { close() } }
            .drawBehind {
                drawRect(
                    color = Color.Black.copy(alpha = 0.26f * p),
                    topLeft = Offset(0f, -padTop),
                    size = Size(size.width, size.height + padTop + padBottom),
                )
            },
    ) {
            val wide = maxWidth >= 600.dp
            val shape = if (wide) {
                RoundedCornerShape(28.dp)
            } else {
                RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
            }

            // 压暗由外层 drawBehind 负责，这里只留一块吃掉点击的透明层
            Box(Modifier.fillMaxSize())

            Column(
                modifier = modifier
                    .align(Alignment.BottomCenter)
                    .then(if (wide) Modifier.width(560.dp) else Modifier.fillMaxWidth())
                    .padding(bottom = if (wide) 36.dp else 0.dp)
                    .offset(y = ((1f - p) * 140).dp)
                    .shadow(
                        elevation = 26.dp,
                        shape = shape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.22f),
                        spotColor = Color.Black.copy(alpha = 0.30f),
                    )
                    .clip(shape)
                    // 身后没有可采样的画面（车机 Android 9 没有 RenderEffect）时退成不透明面板
                    .then(
                        if (backdrop != null) {
                            Modifier.liquidGlassBackdrop(
                                backdrop = backdrop,
                                refract = 0.065f,
                                blur = 26.dp,
                                tintAlpha = if (palette.isDark) 0.28f else 0.14f,
                            )
                        } else Modifier,
                    )
                    // 玻璃面白度压薄：手机上是「身后的页面被放大模糊后的真折射」，
                    // 车机没有采样层时由 liquidGlass 自己把壁纸折进来，都不能再盖一层 0.82 的厚白板。
                    .background(
                        if (backdrop == null) Color.Transparent
                        else if (palette.isDark) Color(0xFF1E1E22).copy(alpha = 0.42f)
                        else Color.White.copy(alpha = 0.30f),
                    )
                    .liquidGlass(strength = 1.15f, clear = true, overlay = backdrop != null)
                    .border(1.dp, glassRimBrush(), shape)
                    .navigationBarsPadding()
                    // 吃掉落在玻璃上的点击，别让它们穿到背后的遮罩把弹层关掉
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                SheetGrabber()
                content()
            }
        }
}

@Composable
private fun SheetGrabber() {
    val palette = Coda.colors
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 18.dp)
            .padding(top = 7.dp, bottom = 6.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            Modifier
                .width(36.dp)
                .heightIn(min = 5.dp)
                .clip(RoundedCornerShape(50))
                .background(palette.tertiary.copy(alpha = 0.28f)),
        )
    }
}