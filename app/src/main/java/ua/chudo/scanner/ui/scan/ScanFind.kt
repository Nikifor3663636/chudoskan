package ua.chudo.scanner.ui.scan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import ua.chudo.scanner.R
import ua.chudo.scanner.data.OfflineStockItem
import ua.chudo.scanner.data.StockCounts
import ua.chudo.scanner.data.stockLabel
import ua.chudo.scanner.ui.common.ProductImage
import ua.chudo.scanner.ui.stock.highlightPrice
import ua.chudo.scanner.ui.theme.Mine

/** Набрали в полі сканера штрихкод (лише цифри, від 8) — відкриваємо як скан, без списку. */
internal fun typedBarcode(q: String): Boolean = q.length >= 8 && q.all { it.isDigit() }

/** «1 товар», «3 товари», «12 товарів». */
internal fun scanGoodsCount(n: Int): String = "$n " + when {
    n % 100 in 11..14 -> "товарів"
    n % 10 == 1 -> "товар"
    n % 10 in 2..4 -> "товари"
    else -> "товарів"
}

/** Скільки знайдених товарів показувати під полем сканера. */
internal const val SCAN_FIND_LIMIT = 100

/** Знайдене під полем сканера; [items] = null — копії залишків на телефоні немає. */
internal data class ScanFind(val query: String, val items: List<OfflineStockItem>?)

private val FieldInk = Color(0xFF14161A)

/** Одне поле внизу сканера: штрихкод, артикул або назва. Набрали щось — рамка помаранчева, є «×». */
@Composable
internal fun ScanSearchField(value: String, onChange: (String) -> Unit, onSubmit: () -> Unit) {
    val accent = Mine.colors.accent
    val shape = RoundedCornerShape(50)
    val hint = "Штрихкод, артикул або назва"
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(shape).background(FieldInk.copy(alpha = 0.85f))
            .border(1.5.dp, if (value.isNotEmpty()) accent else Color.White.copy(alpha = 0.18f), shape)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_redesign_search), null, Modifier.size(20.dp), tint = Color.White.copy(alpha = 0.7f))
        Spacer(Modifier.width(12.dp))
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(fontSize = 17.sp, color = Color.White),
            cursorBrush = SolidColor(accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
            modifier = Modifier.weight(1f).semantics { contentDescription = hint },
            decorationBox = { inner ->
                if (value.isEmpty()) Text(hint, fontSize = 17.sp, color = Color.White.copy(alpha = 0.55f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                inner()
            },
        )
        if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) {
            Icon(painterResource(R.drawable.ic_redesign_x), "Очистити", Modifier.size(20.dp), tint = Color.White)
        }
    }
}

/** Знайдене в залишках магазину — на місці камери: «4 товари», фото, назва, артикул, ціна, залишок. */
@Composable
internal fun ScanFindPanel(find: ScanFind?, query: String, onPick: (String) -> Unit, onSite: (String) -> Unit) {
    val m = Mine.colors
    Surface(Modifier.fillMaxSize(), shape = RoundedCornerShape(24.dp), color = m.card, contentColor = m.text) {
        val current = find?.takeIf { it.query == query }
        val items = current?.items
        when {
            typedBarcode(query) -> FindNote("Штрихкод — натисніть «Пошук» на клавіатурі")
            query.length < 2 -> FindNote("Ще кілька літер…")
            current == null -> Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = m.accent)
                Text("Шукаю…", fontSize = 15.sp, color = m.textSecondary)
            }
            items.isNullOrEmpty() -> Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    if (items == null) "Залишків магазину на телефоні ще немає" else "У залишках магазину «$query» немає",
                    fontSize = 16.sp, fontWeight = FontWeight.Medium,
                )
                Surface(
                    onClick = { onSite(query) }, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(50),
                    color = m.accent, contentColor = m.onAccent,
                ) { Box(contentAlignment = Alignment.Center) { Text("Шукати на сайті", fontSize = 17.sp, fontWeight = FontWeight.Medium) } }
            }
            else -> {
                val shown = items.take(SCAN_FIND_LIMIT)
                LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        Text(
                            scanGoodsCount(items.size) + if (items.size > shown.size) " · показано ${shown.size}" else "",
                            Modifier.fillMaxWidth().background(m.bg).padding(horizontal = 16.dp, vertical = 12.dp),
                            fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary,
                        )
                    }
                    items(shown.size, key = { shown[it].barcode }) { i ->
                        FoundRow(shown[i], divider = i < shown.lastIndex) { onPick(shown[i].barcode) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FindNote(text: String) {
    Text(text, Modifier.padding(20.dp), fontSize = 15.sp, color = Mine.colors.textSecondary)
}

/** Рядок знайденого: фото (з копії сайту чи пошуком), назва, «арт. X · 1 999 грн», кольоровий залишок. */
@Composable
private fun FoundRow(item: OfflineStockItem, divider: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    // Без застосунку (знімки дизайну) — без фото й ціни.
    val app = LocalContext.current.applicationContext as? ua.chudo.scanner.ChudoApp
    val image by produceState<String?>(null, item.barcode) { value = app?.let { a -> optionalFind { a.siteImages.image(item.barcode, item.article, item.name) } } }
    // Ціна магазину, а немає у файлі цін — на сайті («· на сайті»).
    val rowPrice by produceState<ua.chudo.scanner.ui.stock.RowPrice?>(null, item.barcode) {
        value = app?.let { a -> ua.chudo.scanner.ui.stock.rowPrice(a, item.code, item.article, item.barcode) }
    }
    val price = rowPrice?.let { if (it.fromSite) ua.chudo.scanner.ui.common.sitePriceText(it.value) + " на сайті" else highlightPrice(it.value) }
    Row(
        Modifier.fillMaxWidth().background(m.card).clickable(onClick = onClick).heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val shape = RoundedCornerShape(12.dp)
        Box(Modifier.size(56.dp).clip(shape).background(Color.White).border(1.dp, m.line, shape), contentAlignment = Alignment.Center) {
            if (image != null) ProductImage(image, Modifier.fillMaxSize().padding(3.dp))
            else Text("Без фото", fontSize = 11.sp, color = m.textTertiary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.name.ifBlank { item.barcode }, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                ua.chudo.scanner.data.cleanArticle(item.article).ifBlank { null }?.let { "арт. $it" },
                price,
            ).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, fontSize = 13.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            stockLabel(item.quantity, StockCounts.visible) { java.text.NumberFormat.getInstance(java.util.Locale.forLanguageTag("uk")).format(it) },
            fontSize = 16.sp, fontWeight = FontWeight.Bold,
            color = when {
                item.quantity <= 0 -> m.textTertiary
                item.quantity <= 2 -> m.warningText
                else -> m.success
            },
        )
    }
    if (divider) HorizontalDivider(color = m.line)
}

/** Невелика пігулка-перехід над полем: «Кошик · 3», «Цінники · 2». */
@Composable
internal fun CameraChip(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = Modifier.heightIn(min = 44.dp), shape = RoundedCornerShape(50),
        color = FieldInk.copy(alpha = 0.8f), contentColor = Color.White, border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
    ) {
        Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) { Text(text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
    }
}

private suspend fun <T> optionalFind(read: suspend () -> T): T? = try {
    read()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
