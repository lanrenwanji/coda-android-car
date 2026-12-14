package com.coda.music.ui.icons

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coda.music.R

/**
 * 图标全部来自 Coda 原版使用的 SF Symbols 几何（CupertinoIcons 字体里的同名符号，
 * 字形与 Apple SF Symbols 一致），不再使用 Material Icons。
 */
val CodaIconFont = FontFamily(Font(R.font.coda_icons))

@JvmInline
value class SfSymbol(val glyph: String)

object Sf {
    val compass_fill = SfSymbol("\uF8CB")
    val clock_fill = SfSymbol("\uF403")
    val cloud_fill = SfSymbol("\uF5FB")
    val speaker_slash = SfSymbol("\uF7EE")
    val speaker_1 = SfSymbol("\uF7EA")
    val speaker_2 = SfSymbol("\uF7EB")
    val speaker_3 = SfSymbol("\uF7ED")
    val speaker_2_fill = SfSymbol("\uF7EC")
    val archivebox = SfSymbol("\uF4E1")
    val arrow_clockwise = SfSymbol("\uF49A")
    val arrow_down = SfSymbol("\uF35D")
    val arrow_down_circle = SfSymbol("\uF4EB")
    val arrow_left_to_line = SfSymbol("\uF507")
    val arrow_right_to_line = SfSymbol("\uF514")
    val arrow_up = SfSymbol("\uF366")
    val arrow_up_arrow_down = SfSymbol("\uF51F")
    val arrow_up_right = SfSymbol("\uF534")
    val arrowshape_turn_up_right = SfSymbol("\uF556")
    val backward_end_fill = SfSymbol("\uF57B")
    val backward_fill = SfSymbol("\uF57C")
    val bubble_left = SfSymbol("\uF5A3")
    val checkmark = SfSymbol("\uF3FD")
    val checkmark_circle_fill = SfSymbol("\uF3FF")
    val chevron_down = SfSymbol("\uF5D5")
    val chevron_left = SfSymbol("\uF3D2")
    val chevron_right = SfSymbol("\uF3D3")
    val clock = SfSymbol("\uF4BE")
    val cloud = SfSymbol("\uF5F4")
    val cloud_download = SfSymbol("\uF8C4")
    val compass = SfSymbol("\uF8CA")
    val cube = SfSymbol("\uF61A")
    val doc_text = SfSymbol("\uF638")
    val ellipsis = SfSymbol("\uF46A")
    val exclamationmark_circle_fill = SfSymbol("\uF659")
    val exclamationmark_shield = SfSymbol("\uF65C")
    val exclamationmark_triangle_fill = SfSymbol("\uF661")
    val folder = SfSymbol("\uF434")
    val folder_open = SfSymbol("\uF38A")
    val forward_end_fill = SfSymbol("\uF682")
    val forward_fill = SfSymbol("\uF683")
    val gear = SfSymbol("\uF43C")
    val hand_thumbsdown_fill = SfSymbol("\uF6B6")
    val hand_thumbsup_fill = SfSymbol("\uF6B8")
    val headphones = SfSymbol("\uF6BB")
    val heart = SfSymbol("\uF442")
    val heart_fill = SfSymbol("\uF443")
    val hifispeaker = SfSymbol("\uF6C5")
    val house = SfSymbol("\uF447")
    val house_fill = SfSymbol("\uF6CA")
    val info_circle = SfSymbol("\uF44C")
    val link = SfSymbol("\uF6E5")
    val list_bullet = SfSymbol("\uF6E8")
    val lock_fill = SfSymbol("\uF4C9")
    val minus = SfSymbol("\uF70F")
    val music_note = SfSymbol("\uF46B")
    val music_note_list = SfSymbol("\uF726")
    val paperplane_fill = SfSymbol("\uF734")
    val pause_fill = SfSymbol("\uF478")
    val person_crop_circle = SfSymbol("\uF419")
    val person_fill = SfSymbol("\uF47E")
    val phone = SfSymbol("\uF4B8")
    val photo = SfSymbol("\uF767")
    val play_fill = SfSymbol("\uF488")
    val playpause_fill = SfSymbol("\uF774")
    val plus = SfSymbol("\uF489")
    val quote_bubble = SfSymbol("\uF795")
    val quote_bubble_fill = SfSymbol("\uF796")
    val repeat = SfSymbol("\uF7BF")
    val repeat_1 = SfSymbol("\uF7C0")
    val search = SfSymbol("\uF4A5")
    val shuffle = SfSymbol("\uF4A9")
    val slider_horizontal_3 = SfSymbol("\uF7DC")
    val sparkles = SfSymbol("\uF7E8")
    val speaker_1_fill = SfSymbol("\uF3B7")
    val speaker_3_fill = SfSymbol("\uF3BA")
    val speedometer = SfSymbol("\uF7F5")
    val square_and_arrow_down = SfSymbol("\uF4FB")
    val square_fill = SfSymbol("\uF7FF")
    val square_grid_2x2 = SfSymbol("\uF804")
    val square_stack = SfSymbol("\uF815")
    val star = SfSymbol("\uF81F")
    val star_fill = SfSymbol("\uF822")
    val stop_fill = SfSymbol("\uF82B")
    val text_badge_plus = SfSymbol("\uF850")
    val textformat_size = SfSymbol("\uF861")
    val trash = SfSymbol("\uF4C4")
    val waveform = SfSymbol("\uF894")
    val wifi_exclamationmark = SfSymbol("\uF89C")
    val xmark = SfSymbol("\uF404")
    val xmark_circle_fill = SfSymbol("\uF36E")
}

/**
 * 与 Compose 的 Icon(imageVector, ...) 同形参，方便整站替换；
 * 字号由外部 Modifier 尺寸决定（默认 24dp），颜色统一着色。
 */
@Composable
fun Icon(
    symbol: SfSymbol,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val density = LocalDensity.current
    // propagateMinConstraints：调用方给了 `.size(...)` 时把固定尺寸传下去，
    // 否则 Box 默认只把 max 约束传下去（min=0），取 min 会永远回落到 24dp 并被父 Box 裁掉一角。
    Box(modifier = modifier, contentAlignment = Alignment.Center, propagateMinConstraints = true) {
        BoxWithConstraints {
            val fixed = maxOf(constraints.minWidth, constraints.minHeight)
            val px = if (fixed > 0) fixed else with(density) { 24.dp.roundToPx() }
            val fontSize = with(density) { px.toSp() }
            Text(
                text = symbol.glyph,
                color = tint,
                maxLines = 1,
                style = TextStyle(
                    fontFamily = CodaIconFont,
                    fontSize = fontSize,
                    // 行高给到 1.15 倍：SF 字形本身比字号高，行高卡死在 fontSize 时
                    // 字形会向上溢出、视觉上偏高一截（底栏图标看着"没居中"就是这个原因）。
                    lineHeight = fontSize * 1.15f,
                    letterSpacing = 0.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
            )
        }
    }
}
