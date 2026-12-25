package ua.chudo.scanner.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import ua.chudo.scanner.data.StockCounts
import ua.chudo.scanner.data.shopMarkText
import ua.chudo.scanner.chudoApp
import ua.chudo.scanner.ui.theme.Mine

/**
 * Наявність у своєму магазині для рядків списку: ключ — `stockArticleKey`. Один пакет на весь список, а не запит на товар.
 * Немає зв'язку чи магазин без складу — порожньо: краще без позначки, ніж хибне «немає».
 */
@Composable
internal fun rememberShopStock(shopId: String, articles: List<String?>): Map<String, Double> {
    val lookup = LocalContext.current.chudoApp.networkLookup
    val asked = articles.mapNotNull { it?.trim()?.ifEmpty { null } }.distinct()
    var own by remember(shopId) { mutableStateOf(emptyMap<String, Double>()) }
    LaunchedEffect(shopId, asked) {
        if (shopId.isEmpty() || asked.isEmpty()) return@LaunchedEffect
        try {
            own = lookup.ownByArticles(shopId, asked)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Лишаємо, що вже знаємо.
        }
    }
    return own
}

/** «● Є в магазині» зеленим, «● Немає в магазині» сірим; [qty] = null — не знаємо, позначки немає. */
@Composable
internal fun ShopMark(qty: Double?, modifier: Modifier = Modifier) {
    qty ?: return
    val m = Mine.colors
    val color = if (qty > 0) m.success else m.textTertiary
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(color, CircleShape))
        Text(
            shopMarkText(qty, StockCounts.visible) { java.text.NumberFormat.getInstance().format(it) },
            fontSize = 13.sp, lineHeight = 17.sp, fontWeight = if (qty > 0) FontWeight.SemiBold else FontWeight.Normal, color = color, maxLines = 1,
        )
    }
}
