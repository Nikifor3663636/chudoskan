package ua.chudo.scanner.ui.scan

import android.content.Intent
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.chudo.scanner.R
import ua.chudo.scanner.chudoApp
import ua.chudo.scanner.data.Employee
import ua.chudo.scanner.data.Recount
import ua.chudo.scanner.data.RecountLine
import ua.chudo.scanner.data.StockCounts
import ua.chudo.scanner.ui.theme.Mine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Перерахунок: що нараховано сканом і чи збігається з 1С. Розбіжності — нагорі й червоним;
 * кількість 1С видно лише тим, кому її можна показувати (галочка адміна). «Надіслати» — текстом
 * у месенджер чи пошту.
 */
@Composable
fun RecountScreen(employee: Employee, onBack: () -> Unit, onScan: () -> Unit) {
    val ctx = LocalContext.current
    val repo = ctx.chudoApp.recount
    val lines by repo.lines.collectAsStateWithLifecycle()
    var onlyMismatch by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val counts = StockCounts.visible
    val m = Mine.colors
    val shown = lines
        .filter { !onlyMismatch || Recount.mismatch(it) }
        .sortedWith(compareByDescending<RecountLine> { counts && Recount.mismatch(it) })
    Column(Modifier.fillMaxSize().background(m.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(24.dp), tint = m.textSecondary)
            }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text("Перерахунок", fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = m.text)
                if (lines.isNotEmpty()) Text(
                    "${Recount.goods(lines.size)} · ${Recount.units(lines)} шт" + if (counts) " · розбіжностей ${lines.count(Recount::mismatch)}" else "",
                    fontSize = 12.sp, lineHeight = 14.4.sp, color = m.textTertiary,
                )
            }
            if (lines.isNotEmpty()) Box(
                Modifier.height(ua.chudo.scanner.ui.theme.ChipHeight).clickable { confirmClear = true }.padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Очистити", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = m.link) }
        }
        if (lines.isEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                Text("Ще нічого не пораховано", fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = m.text)
                Text(
                    "Відскануйте кожен товар на полиці — кількість порахується сама" + if (counts) " і порівняється із залишком 1С." else ".",
                    textAlign = TextAlign.Center, fontSize = 17.sp, color = m.textSecondary,
                )
                RecountButton("Сканувати", primary = true, modifier = Modifier.fillMaxWidth(), onClick = onScan)
            }
            return@Column
        }
        if (counts) Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            FilterChip(selected = onlyMismatch, onClick = { onlyMismatch = !onlyMismatch }, label = { Text("Лише розбіжності") })
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(shown, key = { it.barcode }) { l ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (l.loading) "Шукаю товар…" else l.name.ifBlank { "Немає в 1С" },
                            fontSize = 16.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        val note = Recount.note(l, counts)
                        Text(
                            if (note == l.barcode) note else "$note · ${l.barcode}", fontSize = 14.sp, maxLines = 2,
                            color = if (counts && l.inShop != null) recountTone(l, counts) else m.textTertiary,
                        )
                    }
                    Stepper(l.counted, { repo.setCount(l.barcode, it) }, dark = m.dark)
                }
                HorizontalDivider(color = m.line)
            }
        }
        Row(Modifier.fillMaxWidth().background(m.surface).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RecountButton("Сканувати ще", modifier = Modifier.weight(1f), onClick = onScan)
            RecountButton("Надіслати", primary = true, modifier = Modifier.weight(1f)) {
                val date = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.forLanguageTag("uk")).format(Date())
                val text = Recount.shareText(lines, employee.shop, date, counts)
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Надіслати перерахунок"))
            }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Очистити перерахунок?") },
        text = { Text("${Recount.goods(lines.size)} — усе буде прибрано.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; repo.clear() }) { Text("Очистити") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Скасувати") } },
    )
}

@Composable
private fun RecountButton(label: String, primary: Boolean = false, modifier: Modifier, onClick: () -> Unit) {
    val m = Mine.colors
    Surface(
        onClick = onClick, modifier = modifier.height(56.dp), shape = RoundedCornerShape(50),
        color = if (primary) m.accent else m.card, contentColor = if (primary) m.onAccent else m.text,
        border = if (primary) null else BorderStroke(1.dp, m.outline),
    ) {
        Box(contentAlignment = Alignment.Center) { Text(label, fontSize = 17.sp, fontWeight = FontWeight.Medium) }
    }
}
