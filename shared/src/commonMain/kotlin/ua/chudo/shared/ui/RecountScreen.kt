package ua.chudo.shared.ui

import androidx.compose.foundation.background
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.data.Recount
import ua.chudo.shared.data.RecountLine
import ua.chudo.shared.data.RecountStatus
import ua.chudo.shared.data.StockCounts
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_scan_barcode
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Порядок розділів «Підсумку»: спершу те, з чим треба щось робити. */
internal val RecountSections = listOf(
    "Розбіжності" to setOf(RecountStatus.SHORTAGE, RecountStatus.SURPLUS),
    "Немає в 1С" to setOf(RecountStatus.UNKNOWN),
    "Не перевірено" to setOf(RecountStatus.PENDING),
    "Збігається" to setOf(RecountStatus.MATCH),
)

/**
 * «Підсумок перерахунку»: що збіглося з 1С, де недостача чи надлишок, чого немає в 1С.
 * «Поділитися» — текстом адміну магазину; «Очистити» — почати нову полицю.
 */
@OptIn(ExperimentalTime::class)
@Composable
fun RecountScreen(employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    val c = MaterialTheme.colorScheme
    val lines by graph.recount.lines.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    // Не перевірені (сканували без мережі) — перевіряємо зараз.
    LaunchedEffect(Unit) {
        graph.recount.lines.value.filter { Recount.status(it) == RecountStatus.PENDING }.forEach { resolveRecount(graph, employee, it.barcode) }
    }
    val s = Recount.summary(lines)
    Column(Modifier.fillMaxSize().background(c.background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(Res.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(24.dp), tint = c.onSurfaceVariant)
            }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text("Перерахунок", fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                if (lines.isNotEmpty()) Text("${lines.size} товарів · ${Recount.units(lines)} шт", fontSize = 12.sp, lineHeight = 14.4.sp, color = c.onSurfaceVariant)
            }
            if (lines.isNotEmpty()) Box(Modifier.height(ChipHeight).clickable { confirmClear = true }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Text("Очистити", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = c.onPrimaryContainer)
            }
        }
        if (lines.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
                Text("Ще нічого не порахували", fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text("Скануйте товари полиці підряд — кожен скан +1. Застосунок порівняє з залишком 1С вашого магазину.", textAlign = TextAlign.Center, fontSize = 17.sp, lineHeight = 24.sp, color = c.onSurfaceVariant)
            }
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryTile("Збігається", s.match, Modifier.weight(1f))
                        SummaryTile("Розбіжності", s.mismatched, Modifier.weight(1f))
                        SummaryTile("Немає в 1С", s.unknown, Modifier.weight(1f))
                    }
                }
                for ((title, states) in RecountSections) {
                    val part = lines.filter { Recount.status(it) in states }
                    if (part.isEmpty()) continue
                    item(key = "h-$title") {
                        Text("$title · ${part.size}", Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.onSurfaceVariant)
                        HorizontalDivider(color = c.outlineVariant)
                    }
                    items(part, key = { "r-${it.barcode}" }) { line ->
                        RecountRow(line, onQty = { graph.recount.setQty(line.barcode, it) })
                        HorizontalDivider(color = c.outlineVariant)
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(c.surface)) {
            HorizontalDivider(color = c.outlineVariant)
            Row(Modifier.padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CartButton("Сканувати далі", { nav.replace(Screen.ScanRecount) }, Modifier.weight(1f), icon = Res.drawable.ic_redesign_scan_barcode)
                CartButton("Поділитися", {
                    val at = ua.chudo.shared.formatDateTime(Clock.System.now().toEpochMilliseconds())
                    ua.chudo.shared.shareText(Recount.report(lines, employee.shop.ifBlank { employee.shopId }, at, StockCounts.visible, ::qtyText))
                    graph.trail.add("recount", "items" to "${lines.size}", "mismatched" to "${s.mismatched}")
                }, Modifier.weight(1f), primary = true, enabled = lines.isNotEmpty())
            }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Почати новий перерахунок?") },
        text = { Text("Усі ${lines.size} порахованих товарів буде прибрано.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; graph.recount.clear() }) { Text("Очистити") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Скасувати") } },
    )
}

@Composable
private fun SummaryTile(title: String, value: Int, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    Column(modifier.background(c.surface, RoundedCornerShape(16.dp)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$value", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(title, fontSize = 13.sp, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Рядок підсумку: назва, «порахували N · у 1С M», стан і −/+ (виправити, якщо скан пропустили чи подвоїли). */
@Composable
private fun RecountRow(line: RecountLine, onQty: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().background(c.surface).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(line.name.ifBlank { line.barcode }, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(line.article.ifBlank { null }?.let { "арт. $it" }, line.barcode).joinToString(" · "),
                fontSize = 13.sp, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(Recount.detail(line, StockCounts.visible, ::qtyText), fontSize = 14.sp, maxLines = 1)
            RecountStatusPill(Recount.status(line))
        }
        Stepper(line.counted, onChange = onQty)
    }
}
