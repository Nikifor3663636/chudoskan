package ua.chudo.shared.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ua.chudo.shared.print.PriceFormat
import ua.chudo.shared.print.PriceTag
import ua.chudo.shared.print.Printers
import ua.chudo.shared.print.ShopPrinter
import ua.chudo.shared.print.Template
import ua.chudo.shared.print.printTags
import ua.chudo.shared.print.renderTags
import ua.chudo.shared.print.prepareSystemPrint
import ua.chudo.shared.print.openSystemPrint
import ua.chudo.shared.print.toItem

/** Вибраний на цьому iPhone Brother (екран «Принтери»). */
const val PREFERRED_PRINTER = "printer.a4"

/** З iPhone — лише аркуші A4 на Brother (етикетки 40×24 друкує ПК магазину на Godex). */
val PhoneTemplates = listOf(Template.TAG_68x38, Template.BIG, Template.BIG_140x100)

fun formatTitle(t: Template): String = when (t) {
    Template.LABEL_40x24 -> "Етикетка 40×24"
    Template.TAG_68x38 -> "Цінник 68×38"
    Template.BIG -> "Крупногабарит 148×105"
    Template.BIG_140x100 -> "Крупногабарит 140×100"
}

/** «Друкувати 2 цінники» — як на Android. */
fun printButtonText(n: Int): String {
    val w = when {
        n % 100 in 11..14 -> "цінників"
        n % 10 == 1 -> "цінник"
        n % 10 in 2..4 -> "цінники"
        else -> "цінників"
    }
    return "Друкувати $n $w"
}

/** «Альбомна: 20 на аркуш». */
fun orientationNote(t: Template, landscape: Boolean): String =
    t.layout(landscape)?.let { "${if (landscape) "Альбомна" else "Книжна"}: ${it.perPage} на аркуш" }.orEmpty()

/**
 * Вікно друку як на Android: формат, книжна/альбомна, акційний, кількість, принтер, «Друкувати N цінників».
 * Друкує на Brother магазину по Wi-Fi.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrintSheet(tags: List<PriceTag>, onDismiss: () -> Unit, onDone: (String) -> Unit = {}) {
    val graph = LocalGraph.current
    val employee = LocalEmployee.current
    val scope = rememberCoroutineScope()
    var format by remember { mutableStateOf(Template.TAG_68x38) }
    var landscape by remember(format) { mutableStateOf(format.defaultLandscape) }
    var promo by remember { mutableStateOf(true) }
    var qty by remember { mutableIntStateOf(1) }
    var printer by remember { mutableStateOf<ShopPrinter?>(null) }
    var printerState by remember { mutableStateOf("Шукаємо принтер…") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val items = tags.map { it.toItem() }
    val canPromo = items.any { it.canPromo }
    val single = tags.size == 1

    // Браузер (Safari на iPhone): друк через AirPrint — спершу готуємо аркуші, далі «Відкрити друк» з натискання.
    val web = ua.chudo.shared.print.printsViaSystemDialog
    var ready by remember(format, landscape, promo, qty) { mutableStateOf(false) }
    // Godex магазину через ПК («ЧудоСкан Друк») — етикетки 40×24, як на Android.
    var labelPrinter by remember { mutableStateOf<ShopPrinter?>(null) }
    val labels = format == Template.LABEL_40x24
    LaunchedEffect(employee?.shopId) {
        val shop = employee?.shopId ?: return@LaunchedEffect
        try {
            val all = Printers.parse(graph.auth.restGet(Printers.path(shop)))
            labelPrinter = Printers.forLabels(all)
            if (web) { printerState = "Друк через AirPrint: у вікні друку оберіть Brother магазину"; return@LaunchedEffect }
            printer = Printers.forPhone(all, graph.kv.get(PREFERRED_PRINTER))
            printerState = printer?.let { "${it.title} · ${it.ip}" } ?: "Brother у мережі магазину не знайдено — попросіть адміна додати принтер"
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            printerState = "Не вдалося отримати принтери магазину"
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Друк цінника", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (single) listOfNotNull(tags[0].name.ifBlank { null }, items[0].price?.let { "${PriceFormat.tag(it).first} ₴" }).joinToString(", ")
                else "Товарів: ${tags.size} · кількість — для кожного",
                fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOfNotNull(Template.LABEL_40x24.takeIf { labelPrinter != null }) + PhoneTemplates).forEach { t -> AppFilterChip(format == t, { if (!busy) { format = t; error = null } }, { Text(formatTitle(t)) }) }
            }
            if (!labels) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AppFilterChip(!landscape, { landscape = false }, { Text("Книжна") })
                AppFilterChip(landscape, { landscape = true }, { Text("Альбомна") })
                Text(orientationNote(format, landscape), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (canPromo && !labels) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Акційний цінник", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text("Стара ціна закреслена · жовтий папір", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(promo, { promo = it }, enabled = !busy)
            }
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Кількість", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                FilledTonalIconButton({ if (qty > 1) qty-- }, Modifier.size(48.dp), enabled = !busy && qty > 1) { Icon(Icons.Rounded.Remove, "Менше") }
                Text("$qty", Modifier.width(48.dp), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                FilledTonalIconButton({ if (qty < 99) qty++ }, Modifier.size(48.dp), enabled = !busy && qty < 99) { Icon(Icons.Rounded.Add, "Більше") }
            }
            HorizontalDivider()
            Text(if (labels) labelPrinter?.let { "Godex через ПК магазину · ${it.title}" } ?: "" else printerState, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            error?.let { Text(it, fontSize = 15.sp, color = MaterialTheme.colorScheme.error) }
            if (labels) AppButton(
                onClick = {
                    val lp = labelPrinter ?: return@AppButton
                    val shop = employee?.shopId ?: return@AppButton
                    busy = true; error = null
                    scope.launch {
                        try {
                            ua.chudo.shared.print.printLabelsViaAgent(graph.auth, shop, lp, tags, qty)
                            graph.logActivity(employee, ua.chudo.shared.data.ActivityKind.PRINT, "Надруковано", if (single) tags[0].name else "${tags.size} товарів")
                            onDone("Надруковано")
                            onDismiss()
                        } catch (e: CancellationException) { throw e } catch (e: Exception) {
                            error = e.message ?: "Не вдалося надрукувати"
                        } finally { busy = false }
                    }
                },
                modifier = Modifier.fillMaxWidth(), enabled = !busy,
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text(if (error != null) "Спробувати ще" else labelButtonText(qty * tags.size), fontSize = 16.sp)
            } else if (web) AppButton(
                onClick = {
                    if (ready) {
                        // Вікно друку відкриваємо саме з натискання — інакше Safari його не покаже.
                        openSystemPrint()
                        graph.logActivity(employee, ua.chudo.shared.data.ActivityKind.PRINT, "Надруковано", if (single) tags[0].name else "${tags.size} товарів")
                        onDone("Надруковано")
                        return@AppButton
                    }
                    busy = true; error = null
                    scope.launch {
                        try {
                            prepareSystemPrint(renderTags(tags, format, promo && canPromo, landscape, qty))
                            ready = true
                        } catch (e: CancellationException) { throw e } catch (e: Exception) {
                            error = e.message ?: "Не вдалося підготувати цінники"
                        } finally { busy = false }
                    }
                },
                modifier = Modifier.fillMaxWidth(), enabled = !busy,
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text(if (ready) "Відкрити друк (AirPrint)" else if (error != null) "Спробувати ще" else printButtonText(qty * tags.size), fontSize = 16.sp)
            } else AppButton(
                onClick = {
                    val p = printer ?: return@AppButton
                    busy = true; error = null
                    scope.launch {
                        try {
                            printTags(p, tags, format, promo && canPromo, landscape, qty)
                            graph.logActivity(employee, ua.chudo.shared.data.ActivityKind.PRINT, "Надруковано", if (single) tags[0].name else "${tags.size} товарів")
                            onDone("Надруковано")
                            onDismiss()
                        } catch (e: CancellationException) { throw e } catch (e: Exception) {
                            error = e.message ?: "Не вдалося надрукувати"
                        } finally { busy = false }
                    }
                },
                modifier = Modifier.fillMaxWidth(), enabled = !busy && printer != null,
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text(if (error != null) "Спробувати ще" else printButtonText(qty * tags.size), fontSize = 16.sp)
            }
        }
    }
}

/** «Друкувати 5 етикеток» — як на Android. */
fun labelButtonText(n: Int): String {
    val w = when {
        n % 100 in 11..14 -> "етикеток"
        n % 10 == 1 -> "етикетку"
        n % 10 in 2..4 -> "етикетки"
        else -> "етикеток"
    }
    return "Друкувати $n $w"
}
