package ua.chudo.scanner.ui.orders

import androidx.compose.foundation.lazy.itemsIndexed
import ua.chudo.scanner.ui.common.*
import kotlinx.coroutines.launch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import ua.chudo.scanner.R
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.chudo.scanner.chudoApp
import ua.chudo.scanner.data.Employee
import ua.chudo.scanner.data.OrderResult
import ua.chudo.scanner.data.OrderStage
import ua.chudo.scanner.data.OrdersMode
import ua.chudo.scanner.data.PickupOrder
import ua.chudo.scanner.data.OrderLine
import ua.chudo.scanner.data.ScanResult
import ua.chudo.scanner.print.PriceFormat
import ua.chudo.scanner.ui.common.TabletPanes
import ua.chudo.scanner.ui.theme.Mine

/** «Замовлення»: интернет-заказы на самовывоз, сборка сканером. */
@Composable
fun OrdersScreen(
    employee: Employee, onBack: () -> Unit, onScan: () -> Unit, scanned: String?, onScannedConsumed: () -> Unit,
    onProduct: (urlKey: String, barcode: String?) -> Unit, onSearch: (String) -> Unit, tablet: Boolean = false,
) {
    val app = LocalContext.current.chudoApp
    val repo = app.orders
    val orders by repo.orders.collectAsStateWithLifecycle()
    val activeNumber by repo.activeNumber.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(OrderStage.NEW) }
    var partial by remember { mutableStateOf<PickupOrder?>(null) }
    var refuse by remember { mutableStateOf<PickupOrder?>(null) }
    val snackbar = remember { SnackbarHostState() }

    var openNumber by rememberSaveable { mutableStateOf<String?>(null) }
    var manual by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Завершили збирання: картка — в «Завершені», підсумок — знизу.
    fun closed(o: PickupOrder?) {
        o ?: return
        openNumber = null
        tab = OrderStage.DONE
        val message = "№ ${o.number}: ${orderResultText(o)}"
        if (!repo.demo) app.prefs.addActivity(employee, ua.chudo.scanner.data.ActivityKind.ORDER, message, goods(o.items))
        scope.launch { snackbar.showSnackbar(message) }
    }
    val finish: (PickupOrder) -> Unit = { o -> if (o.allPicked) closed(repo.finish(o.number)) else partial = o }
    val reopen: (PickupOrder) -> Unit = { o -> repo.reopen(o.number); tab = OrderStage.PICKING }
    fun scanMessage(code: String): String = when (val r = repo.scan(code)) {
        is ScanResult.Added -> "+1 · ${r.name} (${r.order.picked} з ${r.order.items})"
        is ScanResult.Completed -> "Замовлення № ${r.order.number} зібрано".also { message ->
            if (!repo.demo) app.prefs.addActivity(employee, ua.chudo.scanner.data.ActivityKind.ORDER, message, goods(r.order.items))
        }
        ScanResult.NotInOrder -> "Цього товару немає в замовленні"
        ScanResult.AlreadyEnough -> "Цей товар уже зібрано повністю"
        ScanResult.NothingPicking -> "Спочатку обери замовлення в «Нові»"
    }

    // Код со сканера: +1 к строке собираемого заказа.
    LaunchedEffect(scanned) {
        val code = scanned ?: return@LaunchedEffect
        onScannedConsumed()
        snackbar.showSnackbar(scanMessage(code))
    }
    RefreshOrders(repo, employee.shopId)
    val mode by repo.mode.collectAsStateWithLifecycle()
    var historyTab by rememberSaveable { mutableStateOf(false) }
    val history by repo.history.collectAsStateWithLifecycle()
    val historyFailed by repo.historyFailed.collectAsStateWithLifecycle()
    RefreshHistory(repo, employee.shopId, open = historyTab && mode != OrdersMode.DEMO)
    val opened = remember(orders, history, openNumber) { openNumber?.let(repo::opened) }
    val ui = OrdersUi(
        shop = employee.shop, orders = orders, tab = tab, mode = mode, activeNumber = activeNumber,
        historyTab = historyTab && mode != OrdersMode.DEMO, history = history, historyFailed = historyFailed,
    )
    // Натиснули товар у замовленні — шукаємо його на сайті й відкриваємо звичайну картку; не знайшли — пошук.
    var openingLine by remember { mutableStateOf<OrderLine?>(null) }
    LaunchedEffect(openingLine) {
        val line = openingLine ?: return@LaunchedEffect
        val key = findOrderProduct(line) { q, stock -> app.repository.lookup(q, stock) }
        openingLine = null
        if (key != null) onProduct(key, line.barcode.ifBlank { null }) else onSearch(orderLineQuery(line))
    }
    val back = { openNumber = null; openingLine = null }
    val openOrder: (PickupOrder) -> Unit = { order ->
        when (order.stage) {
            OrderStage.NEW, OrderStage.PICKING -> { repo.start(order.number); tab = OrderStage.PICKING }
            OrderStage.DONE -> reopen(order)
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (tablet) TabletOrders(ui, { tab = it }, openOrder, onScan, finish, onRefuse = { refuse = it }, opened = opened, onOpen = { openNumber = it.number }, onLine = { openingLine = it }, openingLine = openingLine, onHistory = { historyTab = it })
        else if (opened != null && !ui.demo) {
            androidx.activity.compose.BackHandler(onBack = back)
            OrderView(opened, employee.shop, onBack = back, onLine = { openingLine = it }, opening = openingLine)
        } else if (opened != null) {
            androidx.activity.compose.BackHandler(onBack = back)
            OrderPickContent(
                opened,
                onBack = back,
                onStart = { repo.start(opened.number); tab = OrderStage.PICKING },
                onScan = { repo.start(opened.number); onScan() },
                onManual = { repo.start(opened.number); manual = true },
                onToggle = { index ->
                    repo.togglePicked(opened.number, index)?.takeIf { it.stage == OrderStage.DONE }?.let { done ->
                        tab = OrderStage.DONE
                        scope.launch { snackbar.showSnackbar("Замовлення № ${done.number} зібрано") }
                    }
                },
                onFinish = { finish(opened) },
                onRefuse = { refuse = opened },
                onReopen = { reopen(opened) },
            )
        } else OrdersContent(ui, onBack, { tab = it }, { openNumber = it.number }, onScan, onHistory = { historyTab = it })
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp, start = 16.dp, end = 16.dp))
    }
    if (manual) ua.chudo.scanner.ui.scan.ManualScanInput(onClose = { manual = false }) { code ->
        manual = false
        scope.launch { snackbar.showSnackbar(scanMessage(code)) }
    }

    partial?.let { o ->
        PartialDialog(o, onDismiss = { partial = null }) { reasons -> partial = null; closed(repo.finish(o.number, reasons)) }
    }
    refuse?.let { o ->
        RefuseDialog(o, onDismiss = { refuse = null }) { reason -> refuse = null; closed(repo.refuse(o.number, reason)) }
    }
}

data class OrdersUi(
    val shop: String,
    val orders: List<PickupOrder>,
    val tab: OrderStage,
    val mode: OrdersMode,
    val activeNumber: String? = orders.singleOrNull { it.stage == OrderStage.PICKING }?.number,
    /** «Історія» — лише для справжніх замовлень; `null` — ще не завантажено. */
    val historyTab: Boolean = false, val history: List<PickupOrder>? = null, val historyFailed: Boolean = false,
) {
    /** Справжні замовлення поки лише для перегляду: статуси в 1С не повертаємо. */
    val demo: Boolean get() = mode == OrdersMode.DEMO

    /** Що показати: у демо — вибрана вкладка, справжні — усі. */
    val shown: List<PickupOrder> get() = if (demo) orders.filter { it.stage == tab } else if (historyTab) history.orEmpty() else orders

    /** Що написати, коли справжніх замовлень немає. */
    val empty: Pair<String, String> get() = if (historyTab) emptyHistoryText(history != null, historyFailed) else emptyOrdersText(mode)
}

private fun money(v: Double) = "${PriceFormat.tag(v).first} ₴"

/** «5 товарів», «1 товар», «2 товари». */
fun goods(n: Int): String {
    val w = when {
        n % 100 in 11..14 -> "товарів"
        n % 10 == 1 -> "товар"
        n % 10 in 2..4 -> "товари"
        else -> "товарів"
    }
    return "$n $w"
}

@Composable
fun OrdersContent(ui: OrdersUi, onBack: () -> Unit = {}, onTab: (OrderStage) -> Unit = {}, onOrder: (PickupOrder) -> Unit = {}, onScan: () -> Unit = {}, onHistory: (Boolean) -> Unit = {}) {
    val m = Mine.colors
    val list = ui.shown
    LazyColumn(Modifier.fillMaxSize().background(m.bg).statusBarsPadding()) {
        item {
            ProtoTopBar(onBack = onBack)
            LargeTitle("Замовлення", (if (ui.demo) "Самовивіз" else if (ui.historyTab) "Історія за 14 днів, разом зі скасованими" else "Що зібрати") + " · ${ui.shop.substringBefore(" · ").ifBlank { "Мій магазин" }}" + if (ui.demo) ", сьогодні" else "")
            Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { if (ui.demo) Segments(ui, onTab) else HistorySwitch(ui, onHistory) }
        }
        if (list.isNotEmpty()) {
            item { Spacer(Modifier.height(16.dp)) }
            items(list, key = { it.number }) { o -> OrderCard(o, viewOnly = !ui.demo, past = ui.historyTab, onClick = { onOrder(o) }) }
        } else item {
            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 56.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(m.surface).border(1.dp, m.line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_redesign_inbox), null, Modifier.size(20.dp), tint = m.textSecondary)
                }
                Text(
                    if (!ui.demo) ui.empty.first else when (ui.tab) {
                        OrderStage.NEW -> "Нових замовлень немає"
                        OrderStage.PICKING -> "Нічого не збираєте"
                        OrderStage.DONE -> "Завершених ще немає"
                    },
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = m.text,
                )
                Text(
                    ui.empty.second,
                    Modifier.widthIn(max = 260.dp), fontSize = 14.sp, color = m.textSecondary, textAlign = TextAlign.Center,
                )
            }
        }
        if (ui.demo) item {
            Text(
                "Демо-дані: обмін замовленнями ще налаштовується.",
                Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp), fontSize = 13.sp, color = m.textTertiary,
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
internal fun TabletOrders(
    ui: OrdersUi, onTab: (OrderStage) -> Unit, onOrder: (PickupOrder) -> Unit, onScan: () -> Unit,
    onFinish: (PickupOrder) -> Unit = {}, onRefuse: (PickupOrder) -> Unit = {},
    /** Справжні замовлення: яке відкрито (може бути вже закрите в 1С) і натискання на товар. */
    opened: PickupOrder? = null, onOpen: (PickupOrder) -> Unit = {}, onLine: (OrderLine) -> Unit = {}, openingLine: OrderLine? = null, onHistory: (Boolean) -> Unit = {},
) {
    val m = Mine.colors
    val rows = ui.shown
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = rows.firstOrNull { it.number == selection } ?: opened?.takeIf { it.number == selection } ?: rows.firstOrNull()
    TabletPanes(list = {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
            item {
                Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 10.dp)) {
                    Text("Замовлення", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(listOf("Самовивіз", ui.shop).filter(String::isNotBlank).joinToString(" · "), fontSize = 13.sp, color = m.textTertiary)
                    if (ui.demo) Text("Демо-дані", fontSize = 13.sp, color = m.link)
                    if (ui.demo) Segments(ui, onTab) else HistorySwitch(ui, onHistory, Modifier.padding(top = 10.dp))
                }
                HorizontalDivider(color = m.line)
            }
            items(rows, key = { it.number }) { order ->
                val active = selected?.number == order.number
                Row(
                    Modifier.fillMaxWidth().background(if (active) m.surface else m.card)
                        .clickable { selection = order.number; onOpen(order) }
                        .then(if (active) Modifier.drawBehind {
                            drawRect(m.accent, size = Size(3.dp.toPx(), size.height))
                        } else Modifier)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("№${order.number}", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(listOf(order.customer, order.createdAt).filter(String::isNotBlank).joinToString(" · "), fontSize = 13.sp, color = m.textTertiary)
                        Text(
                            listOf(if (ui.historyTab) closedText(order) else if (!ui.demo) goods(order.items) else if (order.stage == OrderStage.DONE) orderResultText(order) else order.stage.title, "Оплачено".takeIf { order.paid == true }).filterNotNull().joinToString(" · "),
                            fontSize = 12.sp, color = if (order.result == OrderResult.FULL) m.success else if (order.stage == OrderStage.DONE) m.warningText else m.link,
                        )
                    }
                    if (order.total > 0) Text(money(order.total), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                HorizontalDivider(color = m.line)
            }
        }
    }, detail = {
        if (selected == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (ui.demo) "У цьому розділі немає замовлень" else ui.empty.first, color = m.textSecondary)
            }
        } else if (!ui.demo) OrderView(selected, ui.shop, onBack = null, onLine = onLine, opening = openingLine)
        else LazyColumn(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 24.dp)) {
            item {
                Column(Modifier.padding(top = 24.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("№${selected.number}", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Text(listOf(selected.customer, orderedAt(selected.createdAt), if (selected.total > 0) money(selected.total) else "", selected.comment).filter(String::isNotBlank).joinToString(" · "), fontSize = 14.sp, color = m.textSecondary)
                    val active = selected.stage == OrderStage.PICKING && selected.number == ui.activeNumber
                    val label = when {
                        active -> "Сканувати наступний товар"
                        selected.stage == OrderStage.DONE -> "Повернути до збирання"
                        else -> "Почати збирати"
                    }
                    Surface(
                        onClick = { if (active) onScan() else onOrder(selected) },
                        shape = RoundedCornerShape(50), color = m.accent, contentColor = m.onAccent,
                    ) {
                        Box(Modifier.heightIn(min = 44.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                            Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (selected.stage == OrderStage.PICKING) FinishButtons(selected, onFinish = { onFinish(selected) }, onRefuse = { onRefuse(selected) })
                }
                UnpickedList(selected, Modifier.padding(bottom = 12.dp))
                TabletOrderTableRow("Товар", "Потрібно", "У магазині", "Зібрано", heading = true)
            }
            items(selected.lines) { line ->
                TabletOrderTableRow(line.name, line.qty.toString(), line.inStock?.toString() ?: "—", line.picked.toString(),
                    low = line.inStock?.let { it < line.qty } == true)
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    })
}

@Composable
private fun TabletOrderTableRow(name: String, qty: String, stock: String, picked: String, heading: Boolean = false, low: Boolean = false) {
    val m = Mine.colors
    val color = if (heading) m.textSecondary else m.text
    Row(
        Modifier.fillMaxWidth().background(if (heading) m.surface else m.card).heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, Modifier.weight(2f), fontSize = 14.sp, color = color)
        Text(qty, Modifier.weight(0.8f), fontSize = 13.sp, color = color)
        Text(stock, Modifier.weight(0.9f), fontSize = 13.sp, color = if (low) m.warningText else color)
        Text(picked, Modifier.weight(0.65f), fontSize = 13.sp, color = color)
    }
    HorizontalDivider(color = m.line)
}

/** Справжні замовлення: «Що зібрати 12 · Відвантажені». */
@Composable
private fun HistorySwitch(ui: OrdersUi, onHistory: (Boolean) -> Unit, modifier: Modifier = Modifier) =
    Segmented(listOf("Що зібрати ${ui.orders.size}", "Відвантажені"), if (ui.historyTab) 1 else 0, { onHistory(it == 1) }, modifier)

/** Переключатель «Нові 3 · Збираю 1 · Готові 2». */
@Composable
private fun Segments(ui: OrdersUi, onTab: (OrderStage) -> Unit) {
    val m = Mine.colors
    Segmented(
        OrderStage.entries.map { s -> "${s.title} ${ui.orders.count { it.stage == s }}" },
        OrderStage.entries.indexOf(ui.tab), { onTab(OrderStage.entries[it]) }, Modifier.fillMaxWidth(),
    )
}

private enum class PillTone { NEUTRAL, OK, WARN }

@Composable
private fun OrderPill(text: String, tone: PillTone = PillTone.NEUTRAL) {
    val m = Mine.colors
    val (bg, fg) = when (tone) {
        PillTone.NEUTRAL -> m.surface to m.textSecondary
        PillTone.OK -> m.successTint to m.success
        PillTone.WARN -> m.warningTint to m.warningText
    }
    Box(
        Modifier.heightIn(min = 28.dp).background(bg, RoundedCornerShape(10.dp))
            .then(if (tone == PillTone.NEUTRAL) Modifier.border(1.dp, m.line, RoundedCornerShape(8.dp)) else Modifier)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
    }
}

/** «1 позиції», «5 позицій». */
private fun positions(n: Int) = "$n " + if (n % 10 == 1 && n % 100 != 11) "позиції" else "позицій"

/** Кнопка на картці замовлення за етапом, як у прототипі. */
internal fun orderAction(stage: OrderStage): String = when (stage) {
    OrderStage.NEW -> "Почати збирання"
    OrderStage.PICKING -> "Продовжити збирання"
    OrderStage.DONE -> "Переглянути"
}

/** Фото товарів на картці: до [max] штук і «+N» за рештою. */
internal fun orderPhotoStrip(lines: List<OrderLine>, max: Int = 4): Pair<List<OrderLine>, Int> =
    if (lines.size <= max) lines to 0 else lines.take(max - 1) to lines.size - (max - 1)

/**
 * Замовлення — окрема картка, як у прототипі: «№ 10482» і стан оплати, «оформлено о 18:40 · 4 товари · Ірина»,
 * фото товарів і сума, велика кнопка «Почати збирання».
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderCard(o: PickupOrder, viewOnly: Boolean, past: Boolean = false, onClick: () -> Unit) {
    val m = Mine.colors
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(m.card)
            .clickable(onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("№ ${o.number}", Modifier.weight(1f), fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold, color = m.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (o.paid == true) OrderPill("Оплачено", PillTone.OK) else if (o.paid == false) OrderPill("Оплата при отриманні", PillTone.WARN)
        }
        Text(listOf(orderedAt(o.createdAt), goods(o.items), o.customer).filter(String::isNotBlank).joinToString(" · "), fontSize = 15.sp, lineHeight = 20.sp, color = m.textSecondary)
        if (past) Text(closedText(o), fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = m.text)
        Row(verticalAlignment = Alignment.CenterVertically) {
            val (shown, more) = orderPhotoStrip(o.lines)
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                shown.forEach { line -> OrderLinePhoto(line) }
                if (more > 0) Box(Modifier.size(44.dp).background(m.field, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Text("+$more", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = m.textSecondary)
                }
            }
            if (o.total > 0) Text(money(o.total), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = m.text, maxLines = 1)
        }
        if (o.missing > 0 || o.stage != OrderStage.NEW) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (o.stage == OrderStage.DONE) OrderPill(orderResultText(o), if (o.result == OrderResult.FULL) PillTone.OK else PillTone.WARN)
            else if (o.missing > 0) OrderPill("${positions(o.missing)} не вистачає", PillTone.WARN)
            if (o.stage == OrderStage.PICKING) OrderPill("${o.picked} з ${o.items} зібрано")
        }
        UnpickedList(o)
        ProtoButton(if (past) "Переглянути" else if (viewOnly) "Що зібрати" else orderAction(o.stage), onClick, Modifier.fillMaxWidth())
    }
}

/** Фото товару замовлення 44 dp: із сайту за штрихкодом / назвою; немає — значок коробки. */
@Composable
internal fun OrderLinePhoto(line: OrderLine) {
    val m = Mine.colors
    // У знімках дизайну застосунку немає — тоді просто значок.
    val images = (LocalContext.current.applicationContext as? ua.chudo.scanner.ChudoApp)?.siteImages
    val image by androidx.compose.runtime.produceState(images?.cached(line.barcode, line.article, line.name), line) {
        images?.let { value = it.image(line.barcode, line.article, line.name) }
    }
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.size(44.dp).clip(shape).background(Color.White).border(1.dp, m.line, shape), contentAlignment = Alignment.Center) {
        image?.let { ua.chudo.scanner.ui.common.ProductImage(it, Modifier.fillMaxSize()) }
            ?: Icon(painterResource(R.drawable.ic_redesign_package), null, Modifier.size(20.dp), tint = m.textTertiary)
    }
}

