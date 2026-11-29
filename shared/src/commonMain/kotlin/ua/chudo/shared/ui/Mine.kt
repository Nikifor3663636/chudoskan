package ua.chudo.shared.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Кольори застосунку — ті самі токени, що й `Mine` на Android (палітра chudoskan-redesign.html). */
@Immutable
data class MineColors(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val card: Color,
    val line: Color,
    val outline: Color,
    val text: Color,
    val textSecondary: Color,
    val accent: Color,
    val onAccent: Color,
    val accentTone: Color,
    val danger: Color,
    val onDanger: Color,
    val success: Color,
    val warning: Color,
    val warningText: Color,
    val field: Color,
    val sheet: Color,
    val link: Color,
    val logout: Color,
    val brandLine: Color,
    val textTertiary: Color,
    val successTint: Color,
    val warningTint: Color,
    val info: Color,
    val infoTint: Color,
    val hover: Color,
    val press: Color,
    val scrim: Color,
)

val MineDark = MineColors(
    dark = true,
    bg = Color(0xFF0F1114), surface = Color(0xFF1C2025), card = Color(0xFF171A1E), line = Color(0xFF2A2F36),
    outline = Color(0xFF3A4049), text = Color(0xFFECEEF1), textSecondary = Color(0xFFA3AAB5),
    accent = Color(0xFFFF7A0A), onAccent = Color(0xFF1C0D00), accentTone = Color(0xFF2A1A0C),
    danger = Color(0xFF2E1715), onDanger = Color(0xFFFF7A70), success = Color(0xFF4CC27E),
    warning = Color(0xFFF2B33D), warningText = Color(0xFFF2B33D), field = Color(0xFF1C2025),
    sheet = Color(0xFF22262C), link = Color(0xFFFF9A47), logout = Color(0xFFFF7A70),
    brandLine = Color(0xFF5A3413), textTertiary = Color(0xFF8A919C),
    successTint = Color(0xFF13291D), warningTint = Color(0xFF2B2210),
    info = Color(0xFF7BA7F5), infoTint = Color(0xFF152238),
    hover = Color.White.copy(alpha = 0.05f), press = Color.White.copy(alpha = 0.09f),
    scrim = Color.Black.copy(alpha = 0.60f),
)

val MineLight = MineColors(
    dark = false,
    bg = Color(0xFFF3F4F6), surface = Color(0xFFF7F8F9), card = Color(0xFFFFFFFF), line = Color(0xFFE1E3E8),
    outline = Color(0xFFC9CDD4), text = Color(0xFF15171C), textSecondary = Color(0xFF545B67),
    accent = Color(0xFFFF7500), onAccent = Color(0xFF1C0D00), accentTone = Color(0xFFFFF0E3),
    danger = Color(0xFFFCEAE8), onDanger = Color(0xFFB42620), success = Color(0xFF1E7F47),
    warning = Color(0xFFF2B33D), warningText = Color(0xFF8F5600), field = Color(0xFFF7F8F9),
    sheet = Color(0xFFFFFFFF), link = Color(0xFFA84A00), logout = Color(0xFFB42620),
    brandLine = Color(0xFFFFD2AD), textTertiary = Color(0xFF666C77),
    successTint = Color(0xFFE6F4EC), warningTint = Color(0xFFFFF4DC),
    info = Color(0xFF1F5BC2), infoTint = Color(0xFFE7EFFC),
    hover = Color(0xFF15171C).copy(alpha = 0.05f), press = Color(0xFF15171C).copy(alpha = 0.09f),
    scrim = Color(0xFF0C0E12).copy(alpha = 0.48f),
)

val LocalMine = staticCompositionLocalOf { MineLight }

/** Токени поточної теми: `Mine.colors.accent`, як на Android. */
object Mine {
    val fieldShape = RoundedCornerShape(8.dp)
    val cardShape = RoundedCornerShape(12.dp)
    val pillShape = RoundedCornerShape(50)
    val colors: MineColors @Composable get() = LocalMine.current
}
