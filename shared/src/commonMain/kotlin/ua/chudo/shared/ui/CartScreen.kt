package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import ua.chudo.shared.data.Cart
import ua.chudo.shared.data.CartLine
import ua.chudo.shared.data.qtyText

/** Кошик покупця: скан товарів підряд, ціна з сайту, залишок у магазині, сума й «Сума для термінала». */
@Composable
fun CartScreen(nav: Navigator) {
    val graph = LocalGraph.current
    val lines by graph.cart.lines.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    var terminal by remember { mutableStateOf<Long?>(null) }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar("Кошик покупця", onBack = { nav.back() }) {
            if (lines.isNotEmpty()) TextButton(onClick = { confirmClear = true }) { Text("Очистити", fontSize = 16.sp) }
        }
        if (lines.isEmpty()) {
            Column(Modifier.fillMaxWidth().weight(1f).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("Кошик порожній", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Скануйте товари покупця підряд — ціна й залишок у магазині підтягнуться самі.",
                    Modifier.padding(top = 8.dp, bottom = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AppButton(onClick = { nav.go(Screen.ScanCart) }, Modifier.fillMaxWidth().height(56.dp)) {
                    Icon(Icons.Rounded.QrCodeScanner, null); Text("  Сканувати товари", fontSize = 18.sp)
                }
            }
            return@Column
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(lines, key = { it.barcode }) { line ->
                CartRow(line, onQty = { graph.cart.setQty(line.barcode, it) }, onRetry = { graph.cart.retry(line.barcode) }) {
                    line.urlKey?.let { nav.go(Screen.Product(it, null)) }
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
        Totals(lines)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppOutlinedButton(onClick = { nav.go(Screen.ScanCart) }, Modifier.weight(1f).height(56.dp)) { Text("Сканувати ще", fontSize = 17.sp) }
            val amount = Cart.terminalAmount(lines)
            AppButton(onClick = { terminal = amount }, Modifier.weight(1f).height(56.dp), enabled = amount != null) { Text("До оплати", fontSize = 17.sp) }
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
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(Cart.money(amount), style = PriceStyle)
                    Text("Проведіть оплату на терміналі магазину. Коди товарів для каси — у рядках кошика.")
                }
            },
            confirmButton = { TextButton(onClick = { terminal = null }) { Text("Закрити") } },
        )
    }
}

@Composable
private fun CartRow(line: CartLine, onQty: (Int) -> Unit, onRetry: () -> Unit, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = line.urlKey != null, onClick = onOpen).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(Color.White), contentAlignment = Alignment.Center) {
            if (line.image != null) AsyncImage(line.image, null, Modifier.size(64.dp), contentScale = ContentScale.Fit)
            else Icon(Icons.Rounded.Inventory2, null, tint = OutOfStockGrey)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (line.loading) {
                Text("Шукаю ${line.barcode}…", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
                return@Column
            }
            Text(line.name, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(Cart.cashierCode(line).ifBlank { null }, line.code1C.ifBlank { null }?.takeIf { it != Cart.cashierCode(line) }).joinToString(" · "),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
            if (Cart.overStock(line)) Text("За 1С у магазині ${qtyText(line.inShop ?: 0.0)} шт", fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
            if (line.failed) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Не вдалося завантажити", Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onRetry) { Text("Повторити") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(onClick = { onQty(line.qty - 1) }, Modifier.size(48.dp)) { Icon(Icons.Rounded.Remove, "Менше") }
                Text("${line.qty}", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(36.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                FilledTonalIconButton(onClick = { onQty(line.qty + 1) }, Modifier.size(48.dp)) { Icon(Icons.Rounded.Add, "Більше") }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    val sum = Cart.lineSum(line)
                    if (sum != null) Column(horizontalAlignment = Alignment.End) {
                        Text(Cart.money(sum), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        line.regularKop?.let { r -> Text(Cart.money(r * line.qty), fontSize = 13.sp, color = OutOfStockGrey, textDecoration = TextDecoration.LineThrough) }
                    } else if (!line.failed) Text("Немає ціни на сайті", fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun Totals(lines: List<CartLine>) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider()
        val savings = Cart.savings(lines)
        if (savings > 0) Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text("Знижка", Modifier.weight(1f), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("−${Cart.money(savings)}", fontSize = 15.sp, color = InStockGreen)
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Разом · ${Cart.units(lines)} шт", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(Cart.money(Cart.total(lines)), style = PriceStyle)
        }
        val unpriced = Cart.unpriced(lines)
        if (unpriced > 0) Text("Без ціни: $unpriced — суму для них перевірте на касі.", fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
    }
}
