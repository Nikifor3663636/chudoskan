package app.ruststeps.ui.kit

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ruststeps.res.Res
import app.ruststeps.res.mono_bold
import app.ruststeps.res.mono_regular
import app.ruststeps.res.roboto_bold
import app.ruststeps.res.roboto_italic
import app.ruststeps.res.roboto_medium
import app.ruststeps.res.roboto_regular
import org.jetbrains.compose.resources.Font

/** Цвета кода. */
@Immutable
class Syntax(
    val plain: Color, val keyword: Color, val type: Color, val function: Color, val string: Color,
    val number: Color, val comment: Color, val macro: Color, val lifetime: Color,
)

/** Цвет состояния: [solid] — значки и полосы, [ink] — текст, [tint] — бледная подложка под текстом, [button] — заливка под белым текстом. */
@Immutable
class Tone(val solid: Color, val ink: Color, val tint: Color, val button: Color = ink)

/** Цвета. Образец — Hyperskill: белые карточки с тонкой рамкой на почти белом фоне, синий для действий, зелёный для пройденного. */
@Immutable
class Palette(
    val dark: Boolean,
    val background: Color,
    val card: Color,
    /** Листы, меню и вопросы поверх экрана. */
    val raised: Color,
    val label: Color,
    val secondary: Color,
    val tertiary: Color,
    /** Невыбранные кружки, выключенные переключатели. */
    val faint: Color,
    val border: Color,
    /** Рамка у полей и кнопок: заметнее, чем у карточек. */
    val outline: Color,
    /** Спокойная подложка. */
    val fill: Color,
    val gray: Tone,
    val blue: Tone,
    val green: Tone,
    val orange: Tone,
    val violet: Tone,
    val red: Tone,
    /** Виды занятий на диаграмме: проверены на различимость, в том числе при дальтонизме. */
    val read: Color,
    val practice: Color,
    val ide: Color,
    val code: Color,
    val gutter: Color,
    /** Код внутри строки. */
    val inline: Color,
    val syntax: Syntax,
)

fun lightPalette() = Palette(
    dark = false,
    background = Color(0xFFF7F9FA), card = Color.White, raised = Color.White,
    label = Color(0xFF121619), secondary = Color(0xFF4D5358), tertiary = Color(0xFF697077), faint = Color(0xFFC1C7CD),
    border = Color(0xFFE6E8EB), outline = Color(0xFFC9CED4), fill = Color(0xFFF2F4F8),
    gray = Tone(Color(0xFF697077), Color(0xFF4D5358), Color(0xFFEDF0F3)),
    blue = Tone(Color(0xFF566BE4), Color(0xFF455BD9), Color(0xFFF1F3FF), Color(0xFF566BE4)),
    green = Tone(Color(0xFF1FBC86), Color(0xFF0B7F57), Color(0xFFE4F7F0), Color(0xFF0C855B)),
    orange = Tone(Color(0xFFF97A12), Color(0xFFB04E00), Color(0xFFFEEFE3)),
    violet = Tone(Color(0xFF8C5AFF), Color(0xFF7443E8), Color(0xFFF1EBFF)),
    red = Tone(Color(0xFFEF341E), Color(0xFFC9230B), Color(0xFFFFEBE6)),
    read = Color(0xFF5D72E9), practice = Color(0xFFE8690B), ide = Color(0xFF12A071),
    code = Color(0xFFFAFAFA), gutter = Color(0xFFF6F6F6), inline = Color(0xFF3F1888),
    syntax = Syntax(
        plain = Color(0xFF535366), keyword = Color(0xFF0174A6), type = Color(0xFF3A7A4D), function = Color(0xFF3565D8), string = Color(0xFF9A6900),
        number = Color(0xFFB4470D), comment = Color(0xFF737880), macro = Color(0xFF7443E8), lifetime = Color(0xFFA626A4),
    ),
)

fun darkPalette() = Palette(
    dark = true,
    background = Color(0xFF121212), card = Color(0xFF1E1E1E), raised = Color(0xFF1F2427),
    label = Color(0xFFF2F4F8), secondary = Color(0xFFC1C7CD), tertiary = Color(0xFF9096A0), faint = Color(0xFF4D5358),
    border = Color(0xFF323436), outline = Color(0xFF4D5358), fill = Color(0xFF282B2E),
    gray = Tone(Color(0xFF9096A0), Color(0xFFC1C7CD), Color(0xFF2A2D30)),
    blue = Tone(Color(0xFF8392F0), Color(0xFFA4AEF2), Color(0xFF2A2E45), Color(0xFF566BE4)),
    green = Tone(Color(0xFF3FBF8F), Color(0xFF8ED7B7), Color(0xFF1F362D), Color(0xFF0C855B)),
    orange = Tone(Color(0xFFF98B32), Color(0xFFFFAA65), Color(0xFF3D2A1C), Color(0xFFB04E00)),
    violet = Tone(Color(0xFFA780FF), Color(0xFFBFA3FF), Color(0xFF322A47), Color(0xFF7443E8)),
    red = Tone(Color(0xFFE46A65), Color(0xFFF28B82), Color(0xFF402424), Color(0xFFC9230B)),
    read = Color(0xFF6F82EC), practice = Color(0xFFE8772A), ide = Color(0xFF24B384),
    code = Color(0xFF181A1B), gutter = Color(0xFF232526), inline = Color(0xFFFFAA65),
    syntax = Syntax(
        plain = Color(0xFFCCCCCC), keyword = Color(0xFFCC99CC), type = Color(0xFF7FB1E6), function = Color(0xFF66CCCC), string = Color(0xFF99CC99),
        number = Color(0xFFF99157), comment = Color(0xFF999999), macro = Color(0xFFE6C07B), lifetime = Color(0xFFF2777A),
    ),
)

/** Размеры текста. На ПК обычный текст на ступень мельче: мышь точнее пальца. */
@Immutable
class Type(val sans: FontFamily, val mono: FontFamily, desktop: Boolean) {
    private fun style(size: Float, line: Float, weight: FontWeight = FontWeight.Normal) = TextStyle(
        fontFamily = sans, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )

    /** Заголовок экрана и страницы. */
    val title = if (desktop) style(26f, 34f, FontWeight.Medium) else style(24f, 31f, FontWeight.Medium)
    val heading = style(20f, 27f, FontWeight.Medium)
    /** Заголовок карточки. */
    val section = style(18f, 24f, FontWeight.Medium)
    /** Текст книги. */
    val body = style(16f, 25.5f)
    val text = if (desktop) style(15f, 21f) else style(16f, 22f)
    val strong = text.copy(fontWeight = FontWeight.Medium)
    val small = style(14f, 20f)
    val smallStrong = small.copy(fontWeight = FontWeight.Medium)
    val caption = style(12f, 16f)
    val captionStrong = caption.copy(fontWeight = FontWeight.Medium)
    /** Без лигатур: новичку важно видеть, что набрано `->`, а не стрелка. */
    val code = TextStyle(fontFamily = mono, fontSize = (if (desktop) 13.5f else 14f).sp, lineHeight = (if (desktop) 20.5f else 21f).sp, fontFeatureSettings = "calt 0")
}

/** Отступы и размеры, которые отличаются на телефоне и ПК. */
@Immutable
class Metrics(val desktop: Boolean) {
    val row: Dp = if (desktop) 44.dp else 52.dp
    val button: Dp = if (desktop) 40.dp else 48.dp
    val small: Dp = if (desktop) 32.dp else 36.dp
    /** Кнопка из одного значка вместе с местом для пальца. */
    val touch: Dp = if (desktop) 36.dp else 44.dp
    val icon: Dp = if (desktop) 20.dp else 24.dp
    val margin: Dp = if (desktop) 24.dp else 20.dp
    val pad: Dp = if (desktop) 20.dp else 16.dp
}

/** Верхняя полоса: шапка ПК и панель экрана на телефоне. */
val BAR = 56.dp

val Corner = RoundedCornerShape(8.dp)
val SmallCorner = RoundedCornerShape(4.dp)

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
        Font(Res.font.roboto_regular, FontWeight.Normal), Font(Res.font.roboto_italic, FontWeight.Normal, FontStyle.Italic),
        Font(Res.font.roboto_medium, FontWeight.Medium), Font(Res.font.roboto_bold, FontWeight.Bold),
    )
    val mono = FontFamily(Font(Res.font.mono_regular, FontWeight.Normal), Font(Res.font.mono_bold, FontWeight.Bold))
    val colors = remember(dark) { if (dark) darkPalette() else lightPalette() }
    val type = remember(sans, mono, desktop) { Type(sans, mono, desktop) }
    CompositionLocalProvider(
        LocalPalette provides colors,
        LocalType provides type,
        LocalMetrics provides remember(desktop) { Metrics(desktop) },
        LocalTextSelectionColors provides remember(colors) { TextSelectionColors(colors.blue.solid, colors.blue.solid.copy(alpha = 0.28f)) },
        content = content,
    )
}
