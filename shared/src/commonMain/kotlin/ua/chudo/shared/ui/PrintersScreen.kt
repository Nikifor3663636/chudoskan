package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.print.LabelKind
import ua.chudo.shared.print.LabelItem
import ua.chudo.shared.print.PclRaster
import ua.chudo.shared.print.PrintJob
import ua.chudo.shared.print.PrintPage
import ua.chudo.shared.print.Printers
import ua.chudo.shared.print.ShopPrinter
import ua.chudo.shared.print.Template
import ua.chudo.shared.print.loadTagFonts
import ua.chudo.shared.print.sendToPrinter
import ua.chudo.shared.print.sheetPages
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_printer

/**
 * «Принтери» на iPhone: принтери магазину з реєстру (як на Android), вибір Brother для цього телефона
 * й тестовий цінник. Додають і налаштовують принтери з Android або вебадмінки.
 */
@Composable
fun PrintersScreen(employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var printers by remember { mutableStateOf<List<ShopPrinter>?>(null) }
    var preferred by remember { mutableStateOf(graph.kv.get(PREFERRED_PRINTER)) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(employee.shopId) {
        printers = optional { Printers.parse(graph.auth.restGet(Printers.path(employee.shopId))) } ?: emptyList()
    }
    val active = printers?.let { Printers.forPhone(it, preferred) }
    Column(Modifier.fillMaxSize().background(c.background).safeDrawingPadding()) {
        TopBar("Принтери", onBack = { nav.back() })
        // Браузер (Safari на iPhone): друк лише через AirPrint — Brother обирають у вікні друку.
        if (ua.chudo.shared.print.printsViaSystemDialog) {
            Text("У браузері цінники друкуються через AirPrint: натисніть «Друкувати», далі «Відкрити друк» і оберіть Brother магазину. Телефон має бути в Wi-Fi магазину.", Modifier.padding(16.dp), fontSize = 16.sp)
            return@Column
        }
        val list = printers
        when {
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> Text("У магазині ще немає принтерів. Додайте їх з Android-телефона або у вебадмінці.", Modifier.padding(16.dp), fontSize = 16.sp)
            else -> LazyColumn(Modifier.weight(1f)) {
                item { Text("З iPhone друкуються аркуші A4 на Brother у Wi-Fi магазину. Етикетки 40×24 друкує ПК магазину.", Modifier.padding(16.dp), fontSize = 15.sp, color = c.onSurfaceVariant) }
                items(list, key = { it.id }) { p ->
                    val usable = p.phonePrintable
                    Row(
                        Modifier.fillMaxWidth().background(c.surface).heightIn(min = 72.dp)
                            .selectable(p.id == active?.id, enabled = usable, role = Role.RadioButton) {
                                preferred = p.id; graph.kv.put(PREFERRED_PRINTER, p.id)
                            }.padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(44.dp).background(c.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(painterResource(Res.drawable.ic_redesign_printer), null, Modifier.size(24.dp), tint = c.onPrimaryContainer)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(p.title, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                            Text(
                                listOfNotNull(if (p.kind == LabelKind.PLAIN) "Аркуші A4" else "Етикетки 40×24", p.ip.ifBlank { null }, "друкує ПК магазину".takeIf { !usable }).joinToString(" · "),
                                fontSize = 15.sp, color = c.onSurfaceVariant,
                            )
                        }
                        if (usable) RadioButton(p.id == active?.id, null)
                    }
                    HorizontalDivider(color = c.outlineVariant)
                }
            }
        }
        message?.let { Text(it, Modifier.padding(horizontal = 16.dp), fontSize = 15.sp) }
        if (active != null) AppButton(
            onClick = {
                busy = true; message = null
                scope.launch {
                    try {
                        val test = LabelItem(barcode = "5702016911114", article = "TEST", code = "", name = "Тест друку · ${active.title}", price = 199.0)
                        val pages = sheetPages(listOf(test), Template.TAG_68x38, promo = false, landscape = true, fonts = loadTagFonts())
                        sendToPrinter(active.ip, active.port, PclRaster().render(PrintJob(pages.map { PrintPage(it) })))
                        message = "Тестовий цінник надіслано на ${active.title}"
                    } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        message = e.message ?: "Не вдалося надрукувати"
                    } finally { busy = false }
                }
            },
            modifier = Modifier.fillMaxWidth().padding(16.dp), enabled = !busy,
        ) { Text(if (busy) "Друкуємо…" else "Надрукувати тестовий цінник", fontSize = 16.sp) }
    }
}
