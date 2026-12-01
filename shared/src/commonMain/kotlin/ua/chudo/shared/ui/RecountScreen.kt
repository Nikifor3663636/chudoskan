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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.chudo.shared.data.Recount
import ua.chudo.shared.data.RecountLine
import ua.chudo.shared.data.StockCounts

/**
 * Перерахунок: що нараховано сканом і чи збігається з 1С. Розбіжності — нагорі й червоним;
 * кількість 1С видно лише тим, кому її можна показувати (галочка адміна). «Надіслати» — текстом
 * у месенджер чи пошту.
 */
@OptIn(kotlin.time.ExperimentalTime::class)
@Composable
fun RecountScreen(nav: Navigator) {
    val graph = LocalGraph.current
    val employee = LocalEmployee.current
    val lines by graph.recount.lines.collectAsState()
    var onlyMismatch by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val counts = StockCounts.visible
    val c = MaterialTheme.colorScheme
    val shown = lines
        .filter { !onlyMismatch || Recount.mismatch(it) }
        .sortedWith(compareByDescending<RecountLine> { counts && Recount.mismatch(it) })
    Column(Modifier.fillMaxSize().background(c.background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", tint = c.onSurfaceVariant)
            }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text("Перерахунок", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                if (lines.isNotEmpty()) Text(
                    "${Recount.goods(lines.size)} · ${Recount.units(lines)} шт" +
                        if (counts) " · розбіжностей ${lines.count(Recount::mismatch)}" else "",
                    fontSize = 12.sp, color = c.onSurfaceVariant,
                )
            }
            if (lines.isNotEmpty()) Box(Modifier.height(40.dp).clickable { confirmClear = true }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Text("Очистити", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = c.onPrimaryContainer)
            }
        }
        if (lines.isEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                Text("Ще нічого не пораховано", fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(
                    "Відскануйте кожен товар на полиці — кількість порахується сама" +
                        if (counts) " і порівняється із залишком 1С." else ".",
                    textAlign = TextAlign.Center, fontSize = 17.sp, color = c.onSurfaceVariant,
                )
                RecountButton("Сканувати", primary = true, modifier = Modifier.fillMaxWidth()) { nav.replace(Screen.ScanRecount) }
            }
            return@Column
        }
        if (counts) Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            FilterChip(selected = onlyMismatch, onClick = { onlyMismatch = !onlyMismatch }, label = { Text("Лише розбіжності") })
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(shown, key = { it.barcode }) { l ->
                RecountRow(l, counts, onCount = { graph.recount.setCount(l.barcode, it) })
                HorizontalDivider(color = c.outlineVariant)
            }
        }
        Row(Modifier.fillMaxWidth().background(c.surface).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RecountButton("Сканувати ще", modifier = Modifier.weight(1f)) { nav.replace(Screen.ScanRecount) }
            RecountButton("Надіслати", primary = true, modifier = Modifier.weight(1f)) {
                ua.chudo.shared.shareText(
                    Recount.shareText(lines, employee?.shop.orEmpty(), ua.chudo.shared.formatDateTime(kotlin.time.Clock.System.now().toEpochMilliseconds()), counts),
                )
            }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Очистити перерахунок?") },
        text = { Text("${Recount.goods(lines.size)} — усе буде прибрано.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; graph.recount.clear() }) { Text("Очистити") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Скасувати") } },
    )
}

@Composable
private fun RecountRow(l: RecountLine, counts: Boolean, onCount: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(if (l.loading) "Шукаю товар…" else l.name.ifBlank { "Немає в 1С" }, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (counts) recountNote(l).let { if (it == l.barcode) it else "$it · ${l.barcode}" } else l.barcode,
                fontSize = 14.sp, maxLines = 2,
                color = when {
                    counts && Recount.mismatch(l) -> Color(0xFFD93025)
                    counts && l.inShop != null -> Color(0xFF1E8E3E)
                    else -> c.onSurfaceVariant
                })
        }
        Stepper(l.counted, onChange = onCount)
    }
}

@Composable
private fun RecountButton(label: String, primary: Boolean = false, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, modifier = modifier.height(56.dp), shape = RoundedCornerShape(50),
        color = if (primary) c.primary else c.surface, contentColor = if (primary) c.onPrimary else c.onSurface,
        border = if (primary) null else androidx.compose.foundation.BorderStroke(1.dp, c.outline),
    ) {
        Box(contentAlignment = Alignment.Center) { Text(label, fontSize = 17.sp, fontWeight = FontWeight.Medium) }
    }
}
