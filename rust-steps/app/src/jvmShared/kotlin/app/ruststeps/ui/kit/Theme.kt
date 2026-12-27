package app.ruststeps.ui.kit

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ruststeps.res.Res
import app.ruststeps.res.inter_bold
import app.ruststeps.res.inter_display
import app.ruststeps.res.inter_medium
import app.ruststeps.res.inter_regular
import app.ruststeps.res.inter_semibold
import app.ruststeps.res.mono_bold
import app.ruststeps.res.mono_regular
import org.jetbrains.compose.resources.Font

/** Цвета кода: светлая и тёмная темы Xcode. */
@Immutable
class Syntax(
    val plain: Color, val keyword: Color, val type: Color, val function: Color, val string: Color,
    val number: Color, val comment: Color, val macro: Color, val lifetime: Color,
)

@Immutable
class Palette(
    val dark: Boolean,
    val background: Color,
    val card: Color,
    /** Листы и меню поверх экрана. */
    val sheet: Color,
    val sidebar: Color,
    /** Подложка кнопок и панелей, под которыми размыт текст. */
    val glass: Color,
    val glassEdge: Color,
    val label: Color,
    val secondary: Color,
    val tertiary: Color,
    val separator: Color,
    val fill: Color,
    val accent: Color,
    val tint: Color,
    val green: Color,
    val red: Color,
    val orange: Color,
    val yellow: Color,
    val blue: Color,
    /** Виды занятий на диаграмме: проверены на различимость, в том числе при дальтонизме. */
    val read: Color,
    val practice: Color,
    val ide: Color,
    val code: Color,
    val syntax: Syntax,
)

private val LightSyntax = Syntax(
    plain = Color(0xFF262626), keyword = Color(0xFFAD3DA4), type = Color(0xFF0B4F79), function = Color(0xFF326D74),
    string = Color(0xFFC41A16), number = Color(0xFF272AD8), comment = Color(0xFF5D6C79), macro = Color(0xFF78492A),
    lifetime = Color(0xFF804FB8),
)
private val DarkSyntax = Syntax(
    plain = Color(0xFFDFDFE0), keyword = Color(0xFFFF7AB2), type = Color(0xFF6BDFFF), function = Color(0xFF78C2B3),
    string = Color(0xFFFF8170), number = Color(0xFFD9C97C), comment = Color(0xFF8A99A6), macro = Color(0xFFFFA14F),
    lifetime = Color(0xFFDABAFF),
)

fun lightPalette() = Palette(
    dark = false,
    background = Color(0xFFF2F2F7), card = Color.White, sheet = Color(0xFFF2F2F7), sidebar = Color(0xCCFFFFFF),
    glass = Color(0xB8FFFFFF), glassEdge = Color(0xE6FFFFFF),
    label = Color.Black, secondary = Color(0xA83C3C43), tertiary = Color(0x4D3C3C43),
    separator = Color(0x293C3C43), fill = Color(0x1F767680),
    accent = Color(0xFFD9531E), tint = Color(0x1FD9531E),
    green = Color(0xFF248A3D), red = Color(0xFFD70015), orange = Color(0xFFC93400), yellow = Color(0xFFFF9F0A), blue = Color(0xFF0A6CFF),
    read = Color(0xFFD9531E), practice = Color(0xFF0A6CFF), ide = Color(0xFF0E9F8E),
    code = Color(0xFFF6F6F9), syntax = LightSyntax,
)

/** На телефоне фон чёрный, как в iOS; на ПК — тёмно-серый, как в macOS. */
fun darkPalette(desktop: Boolean) = Palette(
    dark = true,
    background = if (desktop) Color(0xFF121214) else Color.Black,
    card = Color(0xFF1C1C1E), sheet = Color(0xFF1C1C1E), sidebar = Color(0xCC232326),
    glass = Color(0xB32A2A2E), glassEdge = Color(0x24FFFFFF),
    label = Color.White, secondary = Color(0xA8EBEBF5), tertiary = Color(0x4DEBEBF5),
    separator = Color(0x99545458), fill = Color(0x3D767680),
    accent = Color(0xFFFF7D4D), tint = Color(0x33FF7D4D),
    green = Color(0xFF30D158), red = Color(0xFFFF6961), orange = Color(0xFFFF9F0A), yellow = Color(0xFFFFD60A), blue = Color(0xFF4D8DF5),
    read = Color(0xFFE8703C), practice = Color(0xFF4D8DF5), ide = Color(0xFF2BA898),
    code = Color(0xFF161618), syntax = DarkSyntax,
)

/** Размеры текста iOS. На ПК всё на ступень мельче: экран дальше от глаз не стал, но мышь точнее пальца. */
@Immutable
class Type(val sans: FontFamily, val display: FontFamily, val mono: FontFamily, private val k: Float) {
    private fun style(size: Float, line: Float, weight: FontWeight, tracking: Float = -0.012f, family: FontFamily = sans) = TextStyle(
        fontFamily = family, fontWeight = weight, fontSize = (size * k).sp, lineHeight = (line * k).sp,
        letterSpacing = (size * k * tracking).sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )

    val large = style(34f, 41f, FontWeight.Bold, -0.02f, display)
    val title1 = style(28f, 34f, FontWeight.Bold, -0.02f, display)
    val title2 = style(22f, 28f, FontWeight.Bold, -0.018f, display)
    val title3 = style(20f, 25f, FontWeight.SemiBold, -0.015f)
    val headline = style(17f, 22f, FontWeight.SemiBold)
    val body = style(17f, 23f, FontWeight.Normal)
    val callout = style(16f, 21f, FontWeight.Normal)
    val subhead = style(15f, 20f, FontWeight.Normal)
    val footnote = style(13f, 18f, FontWeight.Normal, -0.005f)
    val caption = style(12f, 16f, FontWeight.Normal, 0f)
    val tab = style(10.5f, 13f, FontWeight.SemiBold, 0f)
    /** Без лигатур: новичку важно видеть, что набрано `->`, а не стрелка. */
    val code = TextStyle(fontFamily = mono, fontSize = (14 * k).sp, lineHeight = (21 * k).sp, fontFeatureSettings = "calt 0")
}

/** Отступы и размеры, которые отличаются на телефоне и ПК. */
@Immutable
class Metrics(val desktop: Boolean) {
    val row: Dp = if (desktop) 42.dp else 52.dp
    val button: Dp = if (desktop) 38.dp else 50.dp
    val bar: Dp = if (desktop) 52.dp else 54.dp
    val round: Dp = if (desktop) 34.dp else 44.dp
    val icon: Dp = if (desktop) 18.dp else 22.dp
    val corner: Dp = if (desktop) 16.dp else 24.dp
    val margin: Dp = if (desktop) 24.dp else 16.dp
}

private val LocalPalette = staticCompositionLocalOf<Palette> { error("Look не задан") }
private val LocalType = staticCompositionLocalOf<Type> { error("Look не задан") }
private val LocalMetrics = staticCompositionLocalOf<Metrics> { error("Look не задан") }

object Look {
    val colors: Palette @Composable @ReadOnlyComposable get() = LocalPalette.current
    val type: Type @Composable @ReadOnlyComposable get() = LocalType.current
    val size: Metrics @Composable @ReadOnlyComposable get() = LocalMetrics.current
}

@Composable
fun Look(desktop: Boolean, dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val sans = FontFamily(
        Font(Res.font.inter_regular, FontWeight.Normal), Font(Res.font.inter_medium, FontWeight.Medium),
        Font(Res.font.inter_semibold, FontWeight.SemiBold), Font(Res.font.inter_bold, FontWeight.Bold),
    )
    val display = FontFamily(Font(Res.font.inter_display, FontWeight.Bold))
    val mono = FontFamily(Font(Res.font.mono_regular, FontWeight.Normal), Font(Res.font.mono_bold, FontWeight.Bold))
    val colors = remember(dark, desktop) { if (dark) darkPalette(desktop) else lightPalette() }
    val type = remember(sans, display, mono, desktop) { Type(sans, display, mono, if (desktop) 0.9f else 1f) }
    CompositionLocalProvider(
        LocalPalette provides colors,
        LocalType provides type,
        LocalMetrics provides remember(desktop) { Metrics(desktop) },
        LocalTextSelectionColors provides remember(colors) { TextSelectionColors(colors.accent, colors.accent.copy(alpha = 0.28f)) },
        content = content,
    )
}
