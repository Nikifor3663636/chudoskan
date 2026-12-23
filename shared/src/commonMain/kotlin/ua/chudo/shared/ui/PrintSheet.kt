package ua.chudo.shared.ui

import ua.chudo.shared.NativeCover
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.print.LabelItem
import ua.chudo.shared.print.PriceFormat
import ua.chudo.shared.print.PriceTag
import ua.chudo.shared.print.Printers
import ua.chudo.shared.print.ShopPrinter
import ua.chudo.shared.print.Template
import ua.chudo.shared.print.loadTagFonts
import ua.chudo.shared.print.openSystemPrint
import ua.chudo.shared.printOnTap
import ua.chudo.shared.print.prepareSystemPrint
import ua.chudo.shared.print.printTags
import ua.chudo.shared.print.renderTags
import ua.chudo.shared.print.sheetPreview
import ua.chudo.shared.print.tagPreview
import ua.chudo.shared.print.toItem
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_check
import ua.chudo.shared.res.ic_redesign_eye
import ua.chudo.shared.res.ic_redesign_laptop
import ua.chudo.shared.res.ic_redesign_minus
import ua.chudo.shared.res.ic_redesign_plus
import ua.chudo.shared.res.ic_redesign_printer

// Вікно друку — 1:1 з Android 3.3.28 (ui/print/PrintSheet.kt). Друк: Brother магазину по Wi-Fi (iPhone),
// AirPrint через вікно друку (Safari), етикетки 40×24 — ПК магазину з Godex.

/** Вибраний на цьому iPhone Brother (екран «Принтери»). */
const val PREFERRED_PRINTER = "printer.a4"
private const val PREFERRED_LABEL_PRINTER = "printer.label"
/** Браузер: людина сама обрала системне вікно друку (AirPrint) замість ПК магазину. */
private const val AIRPRINT = "airprint"

/** Аркуші A4 на Brother; етикетки 40×24 друкує ПК магазину на Godex. */
val PhoneTemplates = listOf(Template.TAG_68x38, Template.BIG_140x100)

/** Розміри на вибір: крупногабарит 148×105 прибрано (лишився 140×100, як у 1С). */
val ShownTemplates = listOf(Template.LABEL_40x24, Template.TAG_68x38, Template.BIG_140x100)

/** Жовтий папір акційного цінника, як на Android. */
private val PromoPaper = Color(0xFFEEF26B)

fun formatTitle(t: Template): String = when (t) {
    // Без розмірів у назві (рішення власника 04.12).
    Template.LABEL_40x24 -> "Етикетка"
    Template.TAG_68x38 -> "Цінник"
    Template.BIG, Template.BIG_140x100 -> "Крупногабарит"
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

/** Розмір цінника за принтером магазину: принтер етикеток — етикетка 40×24 (як у 1С), інакше цінник 68×38 на A4. */
fun autoFormat(hasLabelPrinter: Boolean): Template = if (hasLabelPrinter) Template.LABEL_40x24 else Template.TAG_68x38

/** «Альбомна: 20 на аркуш». */
fun orientationNote(t: Template, landscape: Boolean): String =
    t.layout(landscape)?.let { "${if (landscape) "Альбомна" else "Книжна"}: ${it.perPage} на аркуш" }.orEmpty()

/** «20 на аркуші A4, альбомна · 1 аркуш». */
fun sheetNote(capacity: Int, landscape: Boolean, pages: Int): String {
    val word = when {
        pages % 100 in 11..14 -> "аркушів"
        pages % 10 == 1 -> "аркуш"
        pages % 10 in 2..4 -> "аркуші"
        else -> "аркушів"
    }
    return "$capacity на аркуші A4, ${if (landscape) "альбомна" else "книжна"} · $pages $word"
}

/** Підпис перемикача «Акційний цінник». */
fun promoNote(oldPrice: String): String =
    if (oldPrice.isBlank()) "Стара ціна буде закреслена · жовтий папір" else "Стара ціна $oldPrice грн закреслена · жовтий папір"

/** Рядок принтера: назва (`null` — «Автоматично») і стан. */
private data class PrinterLine(val model: String?, val status: String, val online: Boolean?)

/**
 * Вікно друку як на Android: формат, превʼю цінника, аркуш A4, акційний, кількість, принтер, «Друкувати N цінників».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrintSheet(
    tags: List<PriceTag>,
    onDismiss: () -> Unit,
    /** Скільки цінників кожного товару (штрихкод → кількість; немає — 1); «Кількість» у вікні множить її. */
    copies: Map<String, Int> = emptyMap(),
    onDone: (String) -> Unit = {},
) {
    val expanded = ua.chudo.shared.print.withCopies(tags, copies)
    val graph = LocalGraph.current
    val employee = LocalEmployee.current
    val scope = rememberCoroutineScope()
    val m = Mine.colors
    var promo by remember { mutableStateOf(true) }
    var qty by remember { mutableIntStateOf(1) }
    var all by remember { mutableStateOf<List<ShopPrinter>?>(null) }
    // Типово — за принтером магазину (Godex через ПК — етикетка 40×24, як у 1С; інакше — цінник 68×38); у ряду можна вибрати інший.
    var picked by remember { mutableStateOf<Template?>(null) }
    val format = picked ?: autoFormat(all?.let(Printers::forLabels) != null)
    var landscape by remember(format) { mutableStateOf(format.defaultLandscape) }
    var printersFailed by remember { mutableStateOf(false) }
    var preferred by remember { mutableStateOf(graph.kv.get(PREFERRED_PRINTER)) }
    var preferredLabel by remember { mutableStateOf(graph.kv.get(PREFERRED_LABEL_PRINTER)) }
    var choosing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val items = expanded.map { it.toItem() }
    val first = items.first()
    val canPromo = items.any { it.canPromo }
    val single = tags.size == 1
    val labels = format == Template.LABEL_40x24

    // Браузер (Safari на iPhone): друк через AirPrint — спершу готуємо аркуші, далі «Відкрити друк» з натискання.
    val web = ua.chudo.shared.print.printsViaSystemDialog
    var ready by remember(format, landscape, promo, qty) { mutableStateOf(false) }
    LaunchedEffect(employee?.shopId) {
        val shop = employee?.shopId ?: return@LaunchedEffect
        try {
            all = Printers.load(graph.auth, shop)
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            printersFailed = true; all = emptyList()
        }
    }
    val labelChoices = all?.filter { it.viaAgent && it.kind == ua.chudo.shared.print.LabelKind.STICKY }
    val paperChoices = all?.filter { it.phonePrintable && (!web || it.viaAgent) }
    val hasLabelChoice = preferredLabel != null && preferredLabel != "auto"
    val hasPaperChoice = preferred != null && preferred != "auto"
    val labelPrinter = if (hasLabelChoice) labelChoices?.firstOrNull { it.id == preferredLabel } else all?.let(Printers::forLabels)
    // Браузер: «Автоматично» — одразу на ПК магазину («ЧудоСкан Друк»); AirPrint — лише якщо обрали його
    // або в ПК немає черги A4.
    val chosenAirPrint = web && preferred == AIRPRINT
    val printer = when {
        chosenAirPrint -> null
        hasPaperChoice -> paperChoices?.firstOrNull { it.id == preferred }
        web -> all?.let(Printers::forBrowserPaper)
        else -> all?.let { Printers.forPhone(it) }
    }
    val airPrint = web && (chosenAirPrint || !hasPaperChoice && all != null && printer == null)
    // Чому ПК не дає принтер — замість «недоступний».
    val noAgentKind = when {
        all == null -> null
        labels && labelPrinter == null -> ua.chudo.shared.print.LabelKind.STICKY
        !labels && web && !hasPaperChoice && printer == null -> ua.chudo.shared.print.LabelKind.PLAIN
        else -> null
    }
    var agentNote by remember(noAgentKind) { mutableStateOf<String?>(null) }
    LaunchedEffect(noAgentKind, employee?.shopId) {
        val shop = employee?.shopId ?: return@LaunchedEffect
        val kind = noAgentKind ?: return@LaunchedEffect
        agentNote = Printers.whyNoAgent(graph.auth, shop, kind) { ua.chudo.shared.formatDateTime(it) }
    }
    val line = when {
        labels -> when {
            all == null -> PrinterLine(null, "Шукаю принтер…", null)
            labelPrinter == null -> PrinterLine(null, agentNote ?: "Принтер етикеток через ПК недоступний", false)
            else -> PrinterLine(labelPrinter.title, "через ПК магазину", true)
        }
        airPrint -> PrinterLine("AirPrint", if (chosenAirPrint || agentNote == null) "у вікні друку оберіть принтер" else "ПК недоступний: $agentNote", null)
        all == null -> PrinterLine(null, "Шукаю принтер…", null)
        printersFailed -> PrinterLine(null, "Не вдалося завантажити принтери", false)
        printer == null -> PrinterLine(null, "Виберіть принтер", false)
        else -> PrinterLine(printer.title, if (printer.viaAgent) "через ПК магазину" else printer.ip, true)
    }

    fun logPrinted() {
        graph.logActivity(employee, ua.chudo.shared.data.ActivityKind.PRINT, "Надруковано", if (single) tags[0].name else "${tags.size} товарів")
        onDone("Надруковано")
    }
    fun print() {
        if (busy) return
        val withPromo = promo && canPromo && !labels
        when {
            labels -> {
                val lp = labelPrinter ?: run { error = agentNote ?: "Виберіть підключений принтер етикеток."; return }
                val shop = employee?.shopId ?: return
                busy = true; error = null
                scope.launch {
                    try {
                        ua.chudo.shared.print.printLabelsViaAgent(graph.auth, shop, lp, expanded, qty)
                        logPrinted(); onDismiss()
                    } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        error = e.message ?: "Не вдалося надрукувати"
                    } finally { busy = false }
                }
            }
            airPrint -> {
                if (ready) {
                    // Вікно друку — саме з дотику, інакше Safari його не покаже: на iPhone його вже відкрив printOnTap.
                    if (!ua.chudo.shared.nativeTextInputs) openSystemPrint()
                    logPrinted()
                    return
                }
                busy = true; error = null
                scope.launch {
                    try {
                        prepareSystemPrint(renderTags(expanded, format, withPromo, landscape, qty))
                        ready = true
                    } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        error = e.message ?: "Не вдалося підготувати цінники"
                    } finally { busy = false }
                }
            }
            else -> {
                val p = printer ?: run { error = "Принтер недоступний"; return }
                busy = true; error = null
                scope.launch {
                    try {
                        if (p.viaAgent) {
                            val shop = employee?.shopId ?: return@launch
                            ua.chudo.shared.print.printA4ViaAgent(graph.auth, shop, p, renderTags(expanded, format, withPromo, landscape, qty))
                        } else printTags(p, expanded, format, withPromo, landscape, qty)
                        logPrinted(); onDismiss()
                    } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        error = e.message ?: "Не вдалося надрукувати"
                    } finally { busy = false }
                }
            }
        }
    }

    NativeCover { ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = m.sheet, contentColor = m.text, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)) {
                Text("Друк цінника", fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, color = m.text)
                Text(
                    if (single) listOfNotNull(tags[0].name.ifBlank { null }, first.price?.let { "${PriceFormat.tag(it).first} грн" }).joinToString(", ")
                    else "Товарів: ${tags.size} · цінників: ${expanded.size}" + if (qty > 1) " × $qty" else "",
                    Modifier.padding(top = 2.dp), fontSize = 14.sp, lineHeight = 21.sp, color = m.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            // Розміри — сегменти з розміром, як у прототипі; типово — за принтером магазину ([autoFormat]).
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 12.dp)
                    .clip(RoundedCornerShape(16.dp)).background(Mine.colors.field).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ShownTemplates.forEach { t -> PrintSegment(segmentTitle(t), formatSize(t), format == t, enabled = !busy, Modifier.weight(1f)) { picked = t; error = null } }
            }
            Column(Modifier.padding(horizontal = 16.dp)) {
                PrintPreview(items, format, qty, promo && canPromo && !labels, landscape)
                if (!labels) Column(Modifier.padding(top = 8.dp)) { OrientationPicker(format, landscape) { if (!busy) landscape = it } }
                val oldPrice = when {
                    single && first.canPromo -> PriceFormat.tag(first.oldPrice!!).first
                    !single && canPromo -> ""
                    else -> null
                }
                if (oldPrice != null && !labels) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Акційний цінник", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = m.text)
                            Text(promoNote(oldPrice), fontSize = 13.sp, lineHeight = 19.5.sp, color = m.textTertiary)
                        }
                        ProtoSwitch(promo, { promo = it }, enabled = !busy)
                    }
                    HorizontalDivider(color = m.line)
                }
                Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Кількість", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = m.text)
                    PrintCopies(qty, enabled = !busy) { qty = it }
                }
                HorizontalDivider(color = m.line)
                PrinterStatusLine(line, enabled = !busy) { choosing = true }
                error?.let { Text(it, Modifier.padding(bottom = 8.dp), fontSize = 14.sp, lineHeight = 21.sp, color = m.warningText) }
            }
            HorizontalDivider(color = m.line)
            Surface(
                onClick = ::print, enabled = !busy,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 28.dp).heightIn(min = 54.dp)
                    .printOnTap(airPrint && ready && !labels && !busy),
                shape = RoundedCornerShape(50), color = if (busy) m.fill else m.accent, contentColor = if (busy) m.textSecondary else m.onAccent,
            ) {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = m.accent)
                    else Icon(painterResource(Res.drawable.ic_redesign_printer), null, Modifier.size(20.dp))
                    Text(
                        when {
                            busy -> "Друкуємо…"
                            airPrint && ready && !labels -> "Відкрити друк (AirPrint)"
                            error != null -> "Спробувати ще"
                            labels -> labelButtonText(qty * expanded.size)
                            else -> printButtonText(qty * expanded.size)
                        },
                        fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    } }
    if (choosing) PrinterPicker(
        if (labels) labelChoices else paperChoices,
        if (labels) preferredLabel else preferred,
        labels, airPrintOption = web && !labels, onDismiss = { choosing = false },
    ) { id ->
        if (labels) {
            preferredLabel = id
            graph.kv.put(PREFERRED_LABEL_PRINTER, id)
        } else {
            preferred = id
            graph.kv.put(PREFERRED_PRINTER, id)
        }
        error = null
        choosing = false
    }
}

/** Назва сегмента, як у прототипі: «Етикетка · Цінник · Великий». */
fun segmentTitle(t: Template): String = if (t == Template.BIG || t == Template.BIG_140x100) "Великий" else formatTitle(t)

/** Розмір під назвою сегмента, як у прототипі. */
fun formatSize(t: Template): String = when (t) {
    Template.LABEL_40x24 -> "40×24"
    Template.TAG_68x38 -> "68×38"
    Template.BIG, Template.BIG_140x100 -> "140×100"
}

@Composable
private fun PrintSegment(label: String, size: String, selected: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val m = Mine.colors
    Column(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(if (selected) m.card else Color.Transparent)
            .toggleable(selected, enabled = enabled, role = Role.Tab, onValueChange = { onClick() })
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(label, fontSize = 16.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = m.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(size, fontSize = 13.sp, color = m.textSecondary, maxLines = 1)
    }
}

@Composable
private fun PrintChip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier.height(ChipHeight).clip(shape).background(if (selected) m.accentTone else m.card).border(1.dp, if (selected) m.accentTone else m.outline, shape)
            .toggleable(selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() }).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 15.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) m.link else m.text)
    }
}

@Composable
private fun PrintCopies(quantity: Int, enabled: Boolean, onQty: (Int) -> Unit) {
    val m = Mine.colors
    val shape = RoundedCornerShape(22.dp)
    Row(Modifier.height(ChipHeight).clip(shape).background(m.fill), verticalAlignment = Alignment.CenterVertically) {
        PrintCopyButton(Res.drawable.ic_redesign_minus, "Менше", enabled && quantity > 1) { onQty(quantity - 1) }
        Text(quantity.toString(), Modifier.widthIn(min = 36.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = m.text, textAlign = TextAlign.Center)
        PrintCopyButton(Res.drawable.ic_redesign_plus, "Більше", enabled && quantity < 99) { onQty(quantity + 1) }
    }
}

@Composable
private fun PrintCopyButton(icon: DrawableResource, label: String, enabled: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    IconButton(onClick, Modifier.size(44.dp), enabled = enabled) {
        Icon(painterResource(icon), label, Modifier.size(20.dp), tint = if (enabled) m.text else m.textTertiary)
    }
}

/** Цінник на смугастому тлі, «N на аркуші A4 · аркуші» і «Переглянути аркуш». */
@Composable
private fun PrintPreview(items: List<LabelItem>, format: Template, quantity: Int, promo: Boolean, landscape: Boolean) {
    val m = Mine.colors
    val capacity = format.layout(landscape)?.perPage
    val filled = capacity?.let { minOf(items.size * quantity, it) }
    val pages = capacity?.let { (items.size * quantity + it - 1) / it }
    var showSheet by remember { mutableStateOf(false) }
    val first = items.firstOrNull() ?: return
    val label by produceState<ImageBitmap?>(null, first, format, promo) {
        value = optional { tagPreview(first, format, promo, loadTagFonts())?.let(::monoBitmap) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(shape = RoundedCornerShape(12.dp), color = m.surface, border = BorderStroke(1.dp, m.line)) {
            val stripes = m.card
            Box(
                Modifier.fillMaxWidth().heightIn(min = 150.dp).drawBehind {
                    val step = 16.dp.toPx()
                    var x = -size.height
                    while (x < size.width) {
                        drawLine(stripes, Offset(x, size.height), Offset(x + size.height, 0f), 8.dp.toPx())
                        x += step
                    }
                }.padding(18.dp),
                contentAlignment = Alignment.Center,
            ) {
                label?.let { bitmap ->
                    Image(
                        bitmap, "Попередній перегляд цінника",
                        Modifier.fillMaxWidth().heightIn(max = 260.dp).background(if (promo) PromoPaper else Color.White),
                    )
                } ?: CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = m.accent)
            }
        }
        if (capacity != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(sheetNote(capacity, landscape, pages ?: 1), Modifier.weight(1f), fontSize = 13.sp, color = m.textSecondary)
            TextButton(onClick = { showSheet = true }) {
                Icon(painterResource(Res.drawable.ic_redesign_eye), null, Modifier.size(16.dp), tint = m.link)
                Spacer(Modifier.width(6.dp))
                Text("Переглянути аркуш", color = m.link)
            }
        }
    }
    if (showSheet && capacity != null && filled != null) {
        val sheet by produceState<ImageBitmap?>(null, items, format, quantity, promo, landscape) {
            value = optional {
                val cells = List(filled) { index -> items[index / quantity] }
                sheetPreview(cells, format, promo, landscape, loadTagFonts())?.let(::monoBitmap)
            }
        }
        NativeCover { AlertDialog(
            onDismissRequest = { showSheet = false },
            title = { Text("Аркуш A4") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${if (landscape) "Альбомна" else "Книжкова"} · $capacity місць · $filled заповнено", color = m.textSecondary)
                    sheet?.let { Image(it, "Розкладка цінників на першому аркуші", Modifier.fillMaxWidth().background(Color.White)) }
                        ?: CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = m.accent)
                    Text("Порожні місця не друкуються.", fontSize = 13.sp, color = m.textSecondary)
                }
            },
            confirmButton = { TextButton(onClick = { showSheet = false }) { Text("Закрити") } },
        ) }
    }
}

/** «Книжна / Альбомна» для A4-шаблону. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrientationPicker(t: Template, landscape: Boolean, onChange: (Boolean) -> Unit) {
    val m = Mine.colors
    Column {
        Text("Аркуш A4", Modifier.padding(bottom = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = m.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PrintChip("Книжна", !landscape, enabled = true) { onChange(false) }
            PrintChip("Альбомна", landscape, enabled = true) { onChange(true) }
        }
        Text(orientationNote(t, landscape), Modifier.padding(top = 6.dp), fontSize = 13.sp, color = m.textSecondary)
    }
}

/** Рядок принтера зі станом і «Змінити». */
@Composable
private fun PrinterStatusLine(p: PrinterLine, enabled: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(Res.drawable.ic_redesign_printer), null, Modifier.size(20.dp), tint = m.textSecondary)
        Column(Modifier.weight(1f)) {
            Text(p.model ?: "Автоматично", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = m.text)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(when (p.online) { true -> m.success; false -> m.warning; null -> m.outline }, CircleShape))
                Text(p.status, fontSize = 13.sp, color = m.textTertiary)
            }
        }
        if (enabled) Text("Змінити", fontSize = 14.sp, color = m.textTertiary)
    }
}

/** «Принтер · А4»: «Автоматично» або Brother магазину; вибір запам’ятається на цьому телефоні. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PrinterPicker(printers: List<ShopPrinter>?, preferred: String?, labels: Boolean, airPrintOption: Boolean, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val m = Mine.colors
    NativeCover { ModalBottomSheet(onDismissRequest = onDismiss, containerColor = m.sheet, contentColor = m.text, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        LazyColumn(Modifier.fillMaxWidth()) {
            item {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                    Text(if (labels) "Принтер · 40×24 мм" else "Принтер · A4", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text("Вибір запам’ятається на цьому телефоні.", fontSize = 14.sp, color = m.textSecondary)
                }
                HorizontalDivider(color = m.line)
                // Браузер: «Автоматично» — ПК магазину (без ПК — AirPrint); AirPrint можна обрати й окремо.
                PrinterChoice("Автоматично", if (airPrintOption) "одразу на ПК магазину" else null, Res.drawable.ic_redesign_printer, preferred == null || preferred == "auto") { onSelect("auto") }
                if (airPrintOption) PrinterChoice("AirPrint", "вікно друку iPhone", Res.drawable.ic_redesign_printer, preferred == AIRPRINT) { onSelect(AIRPRINT) }
            }
            if (printers == null) item {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = m.accent, strokeWidth = 2.dp)
                }
            }
            items(printers.orEmpty(), key = { it.id }) { p ->
                PrinterChoice(p.title, if (p.viaAgent) p.computerName else p.ip, if (p.viaAgent) Res.drawable.ic_redesign_laptop else Res.drawable.ic_redesign_printer, preferred == p.id) { onSelect(p.id) }
            }
            if (printers?.isEmpty() == true) item { Text("Принтерів цього формату не знайдено", Modifier.padding(16.dp), color = m.textSecondary) }
            item {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 10.dp, end = 8.dp, bottom = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onDismiss) { Text("Назад", color = m.textSecondary) }
                }
            }
        }
    } }
}

@Composable
private fun PrinterChoice(title: String, detail: String?, icon: DrawableResource, selected: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().background(m.card).clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = m.textSecondary)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = m.text)
            detail?.let { Text(it, fontSize = 13.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (selected) Icon(painterResource(Res.drawable.ic_redesign_check), "Вибрано", Modifier.size(20.dp), tint = m.text)
    }
    HorizontalDivider(color = m.line)
}
