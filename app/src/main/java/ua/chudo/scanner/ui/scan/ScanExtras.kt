package ua.chudo.scanner.ui.scan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.chudo.scanner.R
import ua.chudo.scanner.data.Cart
import ua.chudo.scanner.data.CartLine
import ua.chudo.scanner.data.RecentScan
import ua.chudo.scanner.data.ScannerOptions

private val Ink = Color(0xFF111111)
private val Muted = Color(0xFF6B7280)
private val Bad = Color(0xFFD93025)

/** «Кошик» на сканері: останній доданий — назва, ціна, −/+ і «Скасувати» (прибрати цей скан). */
@Composable
internal fun LastCartCard(line: CartLine, onQty: (Int) -> Unit, onUndo: () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = Color.White, contentColor = Ink) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (line.loading) "Шукаю товар…" else line.name.ifBlank { line.barcode },
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val price = line.priceKop?.let { Cart.money(it * line.qty) }
                Text(listOfNotNull(price, line.barcode).joinToString(" · "), fontSize = 14.sp, color = Muted, maxLines = 1)
                Text(
                    "Скасувати",
                    Modifier.padding(top = 2.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onUndo).padding(vertical = 6.dp),
                    color = Bad, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                )
            }
            Stepper(line.qty, onQty)
        }
    }
}

/** −  N  + : великі кнопки під палець. */
@Composable
internal fun Stepper(value: Int, onChange: (Int) -> Unit, dark: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StepButton(R.drawable.ic_redesign_minus, "Менше", dark) { onChange(value - 1) }
        Text("$value", Modifier.width(44.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        StepButton(R.drawable.ic_redesign_plus, "Більше", dark) { onChange(value + 1) }
    }
}

@Composable
private fun StepButton(icon: Int, label: String, dark: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = Modifier.size(44.dp).semantics { contentDescription = label },
        shape = CircleShape, color = if (dark) Color.White.copy(alpha = 0.1f) else Color(0xFFF1F3F5),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, Modifier.size(20.dp)) }
    }
}

/** «Останні»: до 10 недавніх сканів під камерою; дотик — знову картка товару. */
@Composable
internal fun RecentStrip(items: List<RecentScan>, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text("Останні", Modifier.padding(start = 4.dp, bottom = 6.dp), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { r ->
                Surface(
                    onClick = { onPick(r.barcode) }, shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF14161A).copy(alpha = 0.8f), contentColor = Color.White,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                ) {
                    // Як картка товару: фото, назва, артикул (чи штрихкод).
                    Row(Modifier.width(232.dp).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Color.White),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (r.image != null) ua.chudo.scanner.ui.common.ProductImage(r.image, Modifier.fillMaxSize().padding(4.dp))
                            else Icon(painterResource(R.drawable.ic_redesign_package), null, Modifier.size(24.dp), tint = Color(0xFF9AA0A6))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(r.name.ifBlank { r.barcode }, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(recentSubtitle(r), fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** Налаштування просто на сканері: те саме, що «Профіль → Сканер». */
@Composable
internal fun ScannerOptionsDialog(options: ScannerOptions, onChange: (ScannerOptions) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Сканер") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OptionSwitch("Звук «пік»", "Сигнал після кожного скану", options.sound) { onChange(options.copy(sound = it)) }
                OptionSwitch("Вібрація", "Відчутний відгук після скану", options.vibrate) { onChange(options.copy(vibrate = it)) }
                OptionSwitch("Сканувати підряд", "Наступний код одразу оновлює картку товару", options.continuous) { onChange(options.copy(continuous = it)) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Готово") } },
    )
}

@Composable
private fun OptionSwitch(title: String, note: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(value, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(note, fontSize = 13.sp, color = Muted)
        }
        Switch(checked = value, onCheckedChange = null)
    }
}

/** Другий рядок у «Останні»: «арт. X», а без артикула — штрихкод. */
internal fun recentSubtitle(r: RecentScan): String = r.article.takeIf { it.isNotBlank() }?.let { "арт. $it" } ?: r.barcode

/** Наскільки потягнути картку сканера вниз, щоб вона зникла. */
internal val SHEET_HIDE_DRAG = 96.dp

/** Відпустили картку: зникає, якщо стягнули нижче порогу або швидко змахнули вниз (px/с). */
internal fun sheetShouldHide(dragPx: Float, velocity: Float, thresholdPx: Float): Boolean =
    dragPx >= thresholdPx || (dragPx > 0f && velocity > 1200f)

/** Картку сховали, а товар ще в кадрі — той самий код не відкриває її знову [holdMs] мс; інший код — одразу. */
internal class HiddenCodeHold(private val holdMs: Long = 3000) {
    private var code: String? = null
    private var at = 0L
    fun hide(code: String, now: Long) { this.code = code; at = now }
    fun blocks(value: String, now: Long): Boolean = value == code && now - at < holdMs
}

/** «3 товари · 7 цінників» — підсумок списку на сканері. */
internal fun tagListTitle(barcodes: List<String>, copies: Map<String, Int>): String =
    scanGoodsCount(barcodes.size) + " · " + ua.chudo.scanner.ui.stock.tagsWord(ua.chudo.scanner.data.labelTotal(barcodes, copies))

/**
 * «У цінники»: усе відскановане прямо на сканері — останній товар угорі, у кожного −/+ (скільки цінників).
 * «−» на одному цінникові прибирає товар; «Очистити» питає ще раз тим самим місцем.
 */
@Composable
internal fun TagScanList(
    items: List<ua.chudo.scanner.data.NetAvailability>, copies: Map<String, Int>, enabled: Boolean = true,
    onCopies: (String, Int) -> Unit = { _, _ -> }, onRemove: (Set<String>) -> Unit = {}, onOpen: () -> Unit = {},
) {
    val codes = items.map { it.barcode }
    var confirm by remember(codes) { mutableStateOf(false) }
    val scroll = rememberLazyListState()
    // Новий чи повторний скан — угорі списку: показуємо його, навіть якщо список прогорнули.
    LaunchedEffect(codes.lastOrNull(), codes.size) { scroll.scrollToItem(0) }
    // Список не закриває камеру: приблизно третина екрана, далі гортається.
    val height = LocalWindowInfo.current.containerSize.height
    val max = with(LocalDensity.current) { (height * 0.3f).toDp() }.coerceAtLeast(150.dp)
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = Color.White, contentColor = Ink) {
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tagListTitle(codes, copies), Modifier.weight(1f), fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
                if (confirm) TextButton(onClick = { confirm = false }) { Text("Ні", color = Ink, fontSize = 15.sp) }
                else TextButton(onClick = onOpen, enabled = enabled) { Text("Список", color = Ink, fontSize = 15.sp) }
                TextButton(onClick = { if (confirm) onRemove(codes.toSet()) else confirm = true }, enabled = enabled) {
                    Text(if (confirm) "Так, очистити" else "Очистити", color = Bad, fontSize = 15.sp)
                }
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = max), state = scroll) {
                items(items.asReversed(), key = { it.barcode }) { av ->
                    HorizontalDivider(color = Color(0xFFF1F3F5))
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(av.item.name.ifBlank { av.barcode }, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                ua.chudo.scanner.data.cleanArticle(av.item.article).ifBlank { null }?.let { "арт. $it" } ?: av.barcode,
                                fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Stepper(copies[av.barcode] ?: 1, { n -> if (enabled) { if (n < 1) onRemove(setOf(av.barcode)) else onCopies(av.barcode, n) } })
                    }
                }
            }
        }
    }
}
