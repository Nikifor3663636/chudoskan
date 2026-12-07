package ua.chudo.shared.ui

import kotlinx.coroutines.launch

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.data.Cart
import ua.chudo.shared.data.CartLine
import ua.chudo.shared.print.Ean13
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_chevron_right
import ua.chudo.shared.res.ic_redesign_minus
import ua.chudo.shared.res.ic_redesign_package
import ua.chudo.shared.res.ic_redesign_plus
import ua.chudo.shared.res.ic_redesign_scan_barcode
import ua.chudo.shared.res.ic_redesign_shopping_cart
import ua.chudo.shared.res.ic_redesign_triangle_alert
import ua.chudo.shared.res.ic_redesign_x

private val WarnText = Color(0xFFB45309)

/** «арт. 10954 · BOC022446 · 5702016911114» — як на Android. */
fun cartIds(line: CartLine): String = listOfNotNull(
    line.article.ifBlank { null }?.let { "арт. $it" }, line.code1C.ifBlank { null }, line.barcode.takeUnless(Cart::isSiteKey),
).joinToString(" · ")

/**
 * «Кошик покупця» як на Android: скан підряд → список, кількість, ціни магазину (без них — сайту) й сума;
 * «Показати касиру» — штрихкоди по одному на весь екран; «Сума для термінала».
 */
@Composable
fun CartScreen(nav: Navigator) {
    val graph = LocalGraph.current
    val employee = LocalEmployee.current
    val lines by graph.cart.lines.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    var cashier by remember { mutableStateOf(false) }
    var terminal by remember { mutableStateOf<Long?>(null) }
    var sending by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(c.background).safeDrawingPadding()) {
        CartHeader(Cart.units(lines), onBack = { nav.back() }, onClear = if (lines.isNotEmpty()) ({ confirmClear = true }) else null)
        if (lines.isEmpty()) {
            EmptyCart({ nav.go(Screen.ScanCart) }, Modifier.weight(1f))
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                item { HorizontalDivider(color = c.outlineVariant) }
                items(lines, key = { it.barcode }) { line ->
                    CartProductRow(line, onQty = graph.cart::setQty, onRemove = { graph.cart.setQty(it, 0) }, onRetry = graph.cart::retry)
                    HorizontalDivider(color = c.outlineVariant)
                }
                item { CartTotals(lines) }
            }
            Column(Modifier.fillMaxWidth().background(c.surface)) {
                HorizontalDivider(color = c.outlineVariant)
                Column(Modifier.padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CartButton("Сканувати ще", { nav.go(Screen.ScanCart) }, Modifier.weight(1f), icon = Res.drawable.ic_redesign_scan_barcode)
                        CartButton("Показати касиру", {
                            graph.logActivity(employee, ua.chudo.shared.data.ActivityKind.CART, "Кошик показано касиру", "${Cart.units(lines)} шт · ${Cart.money(Cart.total(lines))}")
                            cashier = true
                        }, Modifier.weight(1f), primary = true, enabled = lines.any { !it.loading })
                    }
                    val total = Cart.total(lines)
                    // «Переслати касиру»: кошик з'являється в «Сповіщеннях» у касирів магазину (самому касиру — не треба).
                    val canSend = graph.auth.isSupabase && employee != null && employee.jobTitle != ua.chudo.shared.auth.JobTitle.CASHIER
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CartButton("Сума для термінала", { terminal = total }, Modifier.weight(1f), enabled = total > 0 && lines.none { it.loading })
                        if (canSend) CartButton(if (sending) "Надсилаю…" else "Переслати касиру", {
                            sending = true
                            scope.launch {
                                sent = try {
                                    val n = graph.handoffs.send(lines)
                                    if (n > 0) graph.logActivity(employee, ua.chudo.shared.data.ActivityKind.CART, "Кошик переслано касиру", "${Cart.units(lines)} шт · ${Cart.money(Cart.total(lines))}")
                                    handoffResult(n)
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    "Не вдалося переслати: ${e.message ?: "немає зв'язку"}. Перевірте інтернет."
                                }
                                sending = false
                            }
                        }, Modifier.weight(1f), enabled = !sending && lines.any { !it.loading && !it.failed })
                    }
                }
            }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Очистити кошик?") },
        text = { Text("Усі ${lines.size} товарів буде прибрано.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; graph.cart.clear() }) { Text("Очистити") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Скасувати") } },
    )
    terminal?.let { amount ->
        AlertDialog(
            onDismissRequest = { terminal = null },
            title = { Text("Сума для термінала") },
            text = { Text("${Cart.money(amount)} · очікує оплати\nПроведіть оплату на терміналі магазину.") },
            confirmButton = { TextButton(onClick = { terminal = null }) { Text("Закрити") } },
        )
    }
    sent?.let { text ->
        AlertDialog(
            onDismissRequest = { sent = null },
            title = { Text("Переслати касиру") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { sent = null }) { Text("Добре") } },
        )
    }
    if (cashier && lines.isNotEmpty()) CashierView(lines.filter { !it.loading }, onClose = { cashier = false })
}

/** Що сказати продавцю після «Переслати касиру»: [n] — скільки касирів отримали кошик. */
fun handoffResult(n: Int): String = when {
    n <= 0 -> "У магазині немає касира в застосунку. Покажіть кошик касиру з екрана («Показати касиру»)."
    n == 1 -> "Кошик надіслано касиру. Він побачить його в «Сповіщеннях»."
    else -> "Кошик надіслано касирам магазину ($n). Вони побачать його в «Сповіщеннях»."
}

@Composable
private fun CartHeader(units: Int, onBack: () -> Unit, onClear: (() -> Unit)?) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(Res.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(24.dp), tint = c.onSurfaceVariant)
        }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text("Кошик покупця", fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            if (units > 0) Text("$units шт", fontSize = 12.sp, lineHeight = 14.4.sp, color = c.onSurfaceVariant)
        }
        if (onClear != null) Box(Modifier.height(ChipHeight).clickable(onClick = onClear).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text("Очистити", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = c.onPrimaryContainer)
        }
    }
}

@Composable
private fun EmptyCart(onScan: () -> Unit, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        Box(Modifier.size(96.dp).background(c.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(Res.drawable.ic_redesign_shopping_cart), null, Modifier.size(44.dp), tint = c.onPrimaryContainer)
        }
        Text("Кошик порожній", fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("Скануйте товари підряд — сума порахується сама, ще до каси.", Modifier.widthIn(max = 320.dp), textAlign = TextAlign.Center, fontSize = 18.sp, lineHeight = 25.sp, color = c.onSurfaceVariant)
        Surface(onClick = onScan, modifier = Modifier.padding(top = 8.dp).fillMaxWidth().widthIn(max = 360.dp).height(64.dp), shape = RoundedCornerShape(50), color = c.primary, contentColor = c.onPrimary) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_redesign_scan_barcode), null, Modifier.size(28.dp))
                Text("Сканувати товари", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(48.dp))
    }
}

@Composable
private fun CartProductRow(line: CartLine, onQty: (String, Int) -> Unit, onRemove: (String) -> Unit, onRetry: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().background(c.surface).padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Surface(Modifier.size(48.dp), shape = RoundedCornerShape(12.dp), color = c.surfaceVariant, border = BorderStroke(1.dp, c.outlineVariant)) {
            if (!line.image.isNullOrBlank()) AsyncImage(line.image, null, Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(Color.White).padding(4.dp), contentScale = ContentScale.Fit)
            else Box(contentAlignment = Alignment.Center) { Icon(painterResource(Res.drawable.ic_redesign_package), null, Modifier.size(22.dp), tint = c.onSurfaceVariant) }
        }
        Box(Modifier.weight(1f)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (line.loading) {
                    Row(Modifier.padding(end = 28.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Шукаю ${line.barcode}…", fontSize = 15.sp, color = c.onSurfaceVariant, maxLines = 2)
                    }
                } else {
                    Text(line.name, Modifier.padding(end = 28.dp), fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOf(cartIds(line), line.priceKop?.let { "${Cart.money(it)} / шт" }.orEmpty()).filter(String::isNotBlank).joinToString(" · "), fontSize = 13.sp, lineHeight = 19.5.sp, color = c.onSurfaceVariant)
                    if (Cart.overStock(line)) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(Res.drawable.ic_redesign_triangle_alert), null, Modifier.size(16.dp), tint = WarnText)
                        Text(if (ua.chudo.shared.data.StockCounts.visible) "У магазині ${qtyText(line.inShop ?: 0.0)} шт" else "У магазині менше, ніж у кошику", fontSize = 12.sp, color = WarnText)
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CartQuantity(line.qty) { onQty(line.barcode, it) }
                        val sum = Cart.lineSum(line)
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            if (sum != null) {
                                Text(Cart.money(sum), style = PriceStyle.copy(fontSize = 16.sp), textAlign = TextAlign.End)
                                line.regularKop?.takeIf { it > (line.priceKop ?: Long.MAX_VALUE) }?.let {
                                    Text(Cart.money(it * line.qty), fontSize = 13.sp, color = c.onSurfaceVariant, textDecoration = TextDecoration.LineThrough)
                                }
                            } else if (!line.failed) Text("Немає ціни", fontSize = 13.sp, color = WarnText, textAlign = TextAlign.End)
                        }
                    }
                    if (line.failed) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Не вдалося завантажити товар", Modifier.weight(1f), fontSize = 13.sp, color = WarnText)
                        TextButton(onClick = { onRetry(line.barcode) }) { Text("Повторити") }
                    }
                }
            }
            IconButton(onClick = { onRemove(line.barcode) }, modifier = Modifier.align(Alignment.TopEnd).size(44.dp)) {
                Icon(painterResource(Res.drawable.ic_redesign_x), "Прибрати", Modifier.size(18.dp), tint = c.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CartQuantity(quantity: Int, onChange: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.height(ChipHeight).border(1.dp, c.outline, RoundedCornerShape(50)), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(quantity - 1) }, enabled = quantity > 1, modifier = Modifier.size(44.dp)) {
            Icon(painterResource(Res.drawable.ic_redesign_minus), "Менше", Modifier.size(20.dp))
        }
        Text(quantity.toString(), Modifier.widthIn(min = 36.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        IconButton(onClick = { onChange(quantity + 1) }, enabled = quantity < Cart.MAX_QTY, modifier = Modifier.size(44.dp)) {
            Icon(painterResource(Res.drawable.ic_redesign_plus), "Більше", Modifier.size(20.dp))
        }
    }
}

@Composable
private fun CartTotals(lines: List<CartLine>) {
    val c = MaterialTheme.colorScheme
    val total = Cart.total(lines)
    val savings = Cart.savings(lines)
    val unpriced = Cart.unpriced(lines)
    val loading = lines.count { it.loading }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Без знижок", fontSize = 15.sp, color = c.onSurfaceVariant); Text(Cart.money(total + savings), fontSize = 15.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Знижка", fontSize = 15.sp, color = c.onSurfaceVariant); Text("−${Cart.money(savings)}", fontSize = 15.sp, color = c.error)
        }
        HorizontalDivider(Modifier.padding(top = 4.dp), color = c.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Text("Разом", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(Cart.money(total), style = PriceStyle.copy(fontSize = 26.sp))
        }
        Text("Ціни магазину, а без них — з сайту. Остаточна сума — на касі.", fontSize = 13.sp, color = c.onSurfaceVariant)
        when {
            loading > 0 -> Text("Шукаю ціну ще для $loading товар(ів)…", fontSize = 13.sp, color = c.onSurfaceVariant)
            unpriced > 0 -> Text("У сумі не враховано товари без ціни: $unpriced", fontSize = 13.sp, color = WarnText)
        }
    }
}

@Composable
private fun CartButton(label: String, onClick: () -> Unit, modifier: Modifier, icon: DrawableResource? = null, primary: Boolean = false, enabled: Boolean = true) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = ButtonHeight), shape = RoundedCornerShape(50),
        color = if (primary && enabled) c.primary else c.surface,
        contentColor = if (!enabled) c.onSurfaceVariant else if (primary) c.onPrimary else c.onSurface,
        border = if (primary && enabled) null else BorderStroke(1.dp, c.outline),
    ) {
        Row(Modifier.heightIn(min = ButtonHeight).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(painterResource(icon), null, Modifier.size(20.dp))
            Text(label, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        }
    }
}

/** Для каси: штрихкоди по одному на весь екран, яскравість — на максимум (як на Android). */
@Composable
private fun CashierView(lines: List<CartLine>, onClose: () -> Unit) {
    var i by remember { mutableIntStateOf(0) }
    if (lines.isEmpty()) { onClose(); return }
    val idx = i.coerceIn(0, lines.lastIndex)
    val l = lines[idx]
    DisposableEffect(Unit) {
        ua.chudo.shared.setMaxBrightness(true)
        onDispose { ua.chudo.shared.setMaxBrightness(false) }
    }
    val ink = Color(0xFF111111)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) { Icon(painterResource(Res.drawable.ic_redesign_x), "Закрити", Modifier.size(24.dp), tint = ink) }
                Text("Для каси · ${idx + 1} з ${lines.size}", Modifier.padding(start = 8.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = ink)
            }
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) {
                Text(l.name, Modifier.widthIn(max = 260.dp), fontSize = 17.sp, lineHeight = 22.1.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, color = ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Column(Modifier.widthIn(max = 352.dp).fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BigBarcode(Cart.cashierCode(l), Modifier.fillMaxWidth().height(130.dp))
                    Text(Cart.cashierCode(l), Modifier.padding(top = 4.dp), fontSize = 30.sp, fontWeight = FontWeight.Medium, color = ink, textAlign = TextAlign.Center, letterSpacing = 3.sp, maxLines = 1)
                // Внутрішній код товару з сайту: каса його ще не знає — пробивають за артикулом.
                if (Cart.needsArticle(l)) Text("Арт. ${l.article} — каса ще не знає цього коду: пробийте за артикулом", Modifier.padding(top = 8.dp), fontSize = 15.sp, lineHeight = 20.sp, color = Color(0xFF8F5600), textAlign = TextAlign.Center)
                }
                Text("× ${l.qty} шт", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = ink)
                Text("Яскравість екрана піднято до максимуму", fontSize = 13.sp, color = Color(0xFF555555), textAlign = TextAlign.Center)
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 34.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CashierButton("Назад", Modifier.weight(1f), if (idx > 0) ({ i = idx - 1 }) else null, Res.drawable.ic_redesign_chevron_left)
                CashierButton("Далі", Modifier.weight(1f), if (idx < lines.lastIndex) ({ i = idx + 1 }) else null, Res.drawable.ic_redesign_chevron_right, next = true)
            }
        }
    }
}

@Composable
private fun CashierButton(label: String, modifier: Modifier, action: (() -> Unit)?, icon: DrawableResource, next: Boolean = false) {
    val enabled = action != null
    Surface(
        onClick = { action?.invoke() }, enabled = enabled, modifier = modifier.height(56.dp), shape = RoundedCornerShape(50),
        color = if (next && enabled) Color(0xFF111111) else Color(0xFFEEF0F3),
        contentColor = if (!enabled) Color(0xFF666C77) else if (next) Color.White else Color(0xFF111111),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            if (!next) Icon(painterResource(icon), null, Modifier.size(20.dp))
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (next) Icon(painterResource(icon), null, Modifier.size(20.dp))
        }
    }
}

/** EAN-13 (та сама розкладка, що на цінниках); інший формат коду — лише цифри під ним. */
@Composable
private fun BigBarcode(raw: String, modifier: Modifier) {
    val code = Ean13.normalize(raw)
    if (code == null) {
        Box(modifier, contentAlignment = Alignment.Center) { Text("Код не EAN-13 — касир вводить цифри вручну", fontSize = 16.sp, color = Color(0xFF666666), textAlign = TextAlign.Center) }
        return
    }
    val bars = Ean13.bars(code, 1)
    val total = Ean13.lengthDots(1).toFloat()
    Canvas(modifier) {
        val k = size.width / total
        for (r in bars) drawRect(Color.Black, Offset(r.first * k, 0f), Size((r.last + 1 - r.first) * k, size.height))
    }
}
