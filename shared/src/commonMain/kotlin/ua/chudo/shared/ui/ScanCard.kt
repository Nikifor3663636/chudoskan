package ua.chudo.shared.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.data.StockLevel
import ua.chudo.shared.data.qtyText
import ua.chudo.shared.data.stockLevel
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_tag

/** Заголовок сканера за режимом, як у прототипі. */
fun scanTitle(tab: ScanTab): String = when (tab) {
    ScanTab.PRODUCT -> "Наведіть на штрихкод"
    ScanTab.PRICE -> "Скан → у цінники"
    ScanTab.CART -> "Скан → у кошик"
}

/** Порядок і назви режимів на перемикачі, як у прототипі. */
val SCAN_MODES: List<Pair<ScanTab, String>> = listOf(ScanTab.PRODUCT to "Товар", ScanTab.PRICE to "У цінники", ScanTab.CART to "У кошик")

/** Три кнопки в ряд — коли на кожну лишається щонайменше ~108 dp на звичайному шрифті (більше — пропорційно шрифту). */
fun scanButtonsInOneRow(widthDp: Float, fontScale: Float): Boolean = (widthDp - 16f) / 3f >= 108f * fontScale

/** Перемикач режимів сканера: помаранчева пігулка — поточний. Не вміщається (вузький екран, великий шрифт) — гортається. */
@Composable
internal fun ScanModeChips(tab: ScanTab, onPick: (ScanTab) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        SCAN_MODES.forEach { (mode, label) ->
            val on = mode == tab
            Surface(
                onClick = { if (!on) onPick(mode) },
                modifier = Modifier.heightIn(min = 44.dp).semantics { selected = on },
                shape = RoundedCornerShape(50),
                color = if (on) Color(0xFFFF7500) else Color.White.copy(alpha = 0.16f),
                contentColor = if (on) Color(0xFF1C0D00) else Color.White,
            ) {
                Box(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Text(label, fontSize = 16.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/**
 * Ціна магазину ліворуч і залишок у своєму магазині праворуч — великими, як у прототипі.
 * Немає в магазині — ціни не пишемо (рішення власника 07.12); лише ціна магазину, без сайту.
 */
@Composable
internal fun ScanPriceStock(storePrice: Double?, own: Double?, modifier: Modifier = Modifier) {
    val m = Mine.colors
    val counts = ua.chudo.shared.data.StockCounts.visible
    val price = storePrice?.takeIf { own == null || own > 0 }
    val level = own?.let { stockLevel(it).let { l -> if (!counts && l == StockLevel.LOW) StockLevel.OK else l } }
    val fg = when (level) {
        StockLevel.OK -> m.success
        StockLevel.LOW -> m.warningText
        StockLevel.NONE, null -> m.textTertiary
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            if (price != null) {
                Text(productPrice(price), style = PriceStyle.copy(fontSize = 34.sp, lineHeight = 38.sp), color = m.text, maxLines = 1)
                Text("Ціна магазину", fontSize = 14.sp, color = m.textTertiary)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (own != null) Row(verticalAlignment = Alignment.Bottom) {
                Text(ua.chudo.shared.data.stockBig(own, counts, ::qtyText), fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold, color = fg)
                if (counts) Text(" шт", Modifier.padding(bottom = 4.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = fg)
            } else Text("—", fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold, color = m.textTertiary)
            Text(if (own == null) "залишок невідомий" else "у вашому магазині", fontSize = 14.sp, color = m.textTertiary)
        }
    }
}

/** Кнопки картки скану: у ряд три; не вміщаються (вузький екран чи великий системний шрифт) — дві й одна під ними. */
@Composable
internal fun ScanCardButtons(
    tag: (() -> Unit)?, cartLabel: String, inCart: Boolean, onCart: () -> Unit,
    detailsLabel: String, onDetails: () -> Unit, modifier: Modifier = Modifier,
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val oneRow = scanButtonsInOneRow(maxWidth.value, fontScale)
        val tagBtn: @Composable (Modifier) -> Unit = { mod -> if (tag != null) CardButton("Цінник", mod, primary = true, icon = true, onClick = tag) }
        val cartBtn: @Composable (Modifier) -> Unit = { mod -> CardButton(cartLabel, mod, marked = inCart, onClick = onCart) }
        val moreBtn: @Composable (Modifier) -> Unit = { mod -> CardButton(detailsLabel, mod, primary = tag == null, onClick = onDetails) }
        if (oneRow) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tag != null) tagBtn(Modifier.weight(1f))
            cartBtn(Modifier.weight(1f))
            moreBtn(Modifier.weight(1f))
        } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tag != null) tagBtn(Modifier.weight(1f))
                cartBtn(Modifier.weight(1f))
            }
            moreBtn(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun CardButton(label: String, modifier: Modifier, primary: Boolean = false, marked: Boolean = false, icon: Boolean = false, onClick: () -> Unit) {
    val m = Mine.colors
    Surface(
        onClick = onClick, modifier = modifier.heightIn(min = 54.dp), shape = RoundedCornerShape(50),
        color = when { primary -> m.accent; marked -> m.accentTone; else -> m.fill },
        contentColor = when { primary -> m.onAccent; marked -> m.link; else -> m.text },
    ) {
        Row(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            if (icon) Icon(painterResource(Res.drawable.ic_redesign_tag), null, Modifier.size(22.dp))
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}
