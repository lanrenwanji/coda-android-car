package com.coda.music.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Design tokens ported from Sources/Coda/DesignSystem/Theme.swift.
 */
object Theme {
    val accent = Color(0xFFEC4949)
    val accentDeep = Color(0xFFC92929)
    val accentGradient = listOf(Color(0xFFF85B5B), accentDeep)

    object Radius {
        val badge = 4.dp
        val small = 6.dp
        val standard = 8.dp
        val large = 12.dp
        val cover = 22.dp
        val artist = 12.dp
        val panel = 20.dp
    }

    /** 液态玻璃设计系统 · 统一圆角（参考库 pill / card / sheet 三级）。 */
    object Glass {
        /** 胶囊 / 圆形（Shader 自动按短边一半夹成 pill）。 */
        val pill = 999.dp
        /** 输入框、小按钮、图标底。 */
        val control = 16.dp
        /** 列表行、普通卡片。 */
        val row = 14.dp
        val card = 22.dp
        /** 大面板 / 弹层。 */
        val panel = 28.dp
        /** 车机底栏等大胶囊。 */
        val dock = 32.dp
        /** 统一玻璃厚度档位。 */
        const val STRENGTH_CLEAR = 1.0f
        const val STRENGTH_THIN = 0.78f
        const val STRENGTH_THICK = 1.15f
    }

    object Spacing {
        val micro = 2.dp
        val tight = 4.dp
        val small = 8.dp
        val control = 12.dp
        val component = 16.dp
        val group = 24.dp
        val phonePage = 20.dp
        val page = 24.dp
        val section = 20.dp
        val largeSection = 24.dp
        val discoverySection = 32.dp
    }

    object Layout {
        val trackRowHeight = 64.dp
        val trackArtworkSize = 48.dp
        val denseTrackRowHeight = 56.dp
        val denseTrackArtworkSize = 44.dp
        val cardSize = 178.dp
        val coverShelfHeight = 274.dp
        val tabBarHeight = 64.dp
        val tabBarContentHeight = 56.dp
        val tabBarInnerInset = 4.dp
        val miniPlayerHeight = 52.dp
        val miniPlayerArtwork = 40.dp
        val horizontalMargin = 12.dp
        val barSpacing = 10.dp
        val bottomMargin = 6.dp
        val extraPadding = 12.dp
        val controlHeight = 44.dp
        val detailActionHeight = 56.dp
    }
}

data class CodaColors(
    val isDark: Boolean,
    val background: Color,
    val groupedBackground: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val text: Color,
    val secondary: Color,
    val tertiary: Color,
    val separator: Color,
    val accent: Color,
    val accentSoft: Color,
    val glass: Color,
    val glassBorder: Color,
) {
    val pageBackground: Color get() = background
}

val LightColors = CodaColors(
    isDark = false,
    background = Color(0xFFF7F7F8),
    groupedBackground = Color(0xFFF2F2F5),
    surface = Color.White,
    surfaceElevated = Color(0xFFFFFFFF),
    text = Color(0xFF121214),
    secondary = Color(0xFF8A8A8E),
    tertiary = Color(0xFFAEAEB2),
    separator = Color(0x1F000000),
    accent = Theme.accent,
    accentSoft = Color(0xFFFDECEC),
    glass = Color(0xF2FFFFFF),
    glassBorder = Color(0x14000000),
)

val DarkColors = CodaColors(
    isDark = true,
    background = Color(0xFF101012),
    groupedBackground = Color(0xFF0A0A0B),
    surface = Color(0xFF1B1B1E),
    surfaceElevated = Color(0xFF232327),
    text = Color(0xFFF5F5F7),
    secondary = Color(0xFF9B9BA1),
    tertiary = Color(0xFF6E6E73),
    separator = Color(0x33FFFFFF),
    accent = Color(0xFFFF6D61),
    accentSoft = Color(0xFF2A1A1A),
    glass = Color(0xE61C1C20),
    glassBorder = Color(0x1FFFFFFF),
)

val LocalCodaColors = staticCompositionLocalOf { LightColors }

private val CodaTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 19.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp,
    ),
)

@Composable
fun CodaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = Color.White,
            background = colors.background,
            onBackground = colors.text,
            surface = colors.surface,
            onSurface = colors.text,
            surfaceVariant = colors.surfaceElevated,
            onSurfaceVariant = colors.secondary,
            error = Theme.accent,
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = Color.White,
            background = colors.background,
            onBackground = colors.text,
            surface = colors.surface,
            onSurface = colors.text,
            surfaceVariant = colors.surfaceElevated,
            onSurfaceVariant = colors.secondary,
            error = Theme.accent,
        )
    }
    CompositionLocalProvider(LocalCodaColors provides colors) {
        MaterialTheme(colorScheme = scheme, typography = CodaTypography, content = content)
    }
}

object Coda {
    val colors: CodaColors
        @Composable get() = LocalCodaColors.current
}
