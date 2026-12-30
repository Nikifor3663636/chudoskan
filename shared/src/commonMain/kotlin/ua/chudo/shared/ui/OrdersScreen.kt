package ua.chudo.shared.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.NativeCover
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.data.OrderLine
import ua.chudo.shared.data.OrderResult
import ua.chudo.shared.data.OrderStage
import ua.chudo.shared.data.OrdersMode
import ua.chudo.shared.data.OrdersRepository
import ua.chudo.shared.data.PickupOrder
import ua.chudo.shared.data.REFUSE_REASONS
import ua.chudo.shared.data.ScanResult
import ua.chudo.shared.print.PriceFormat
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_check
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_chevron_right
import ua.chudo.shared.res.ic_redesign_circle_alert
import ua.chudo.shared.res.ic_redesign_inbox
import ua.chudo.shared.res.ic_redesign_keyboard
import ua.chudo.shared.res.ic_redesign_scan_barcode

private val WarnText = Color(0xFFB45309)

private fun money(v: Double) = "${PriceFormat.tag(v).first} грн"

/** «5 товарів», «1 товар», «2 товари» — як на Android. */
fun goods(n: Int): String {
    val w = when {
        n % 100 in 11..14 -> "товарів"
        n % 10 == 1 -> "товар"
        n % 10 in 2..4 -> "товари"
        else -> "товарів"
    }
    return "$n $w"
}

/** «1 позиції», «5 позицій». */
private fun positions(n: Int) = "$n " + if (n % 10 == 1 && n % 100 != 11) "позиції" else "позицій"

/** Повідомлення після скану при збиранні — як на Android. */
fun orderScanMessage(r: ScanResult): String = when (r) {
    is ScanResult.Added -> "+1 · ${r.name} (${r.order.picked} з ${r.order.items})"
    is ScanResult.Completed -> "Замовлення № ${r.order.number} зібрано"
    ScanResult.NotInOrder -> "Цього товару немає в замовленні"
    ScanResult.AlreadyEnough -> "Цей товар уже зібрано повністю"
    ScanResult.NothingPicking -> "Спочатку обери замовлення в «Нові»"
}

/** «Замовлення» як на Android: самовивіз, «Нові / Збираю / Завершені», збирання сканером, підсумок «зібрано / частково / відмова». */
@Composable
fun OrdersScreen(employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    val repo = graph.orders
    RefreshOrders(repo, employee.shopId)
    val mode by repo.mode.collectAsState()
    // Справжні замовлення поки лише для перегляду: статуси в 1С не повертаємо.
    val viewOnly = mode != OrdersMode.DEMO
    val orders by repo.orders.collectAsState()
    val history by repo.history.collectAsState()
    val historyFailed by repo.historyFailed.collectAsState()
    RefreshHistory(repo, employee.shopId, open = viewOnly && nav.ordersHistory)
    var tab by remember { mutableStateOf(OrderStage.NEW) }
    var openNumber by nav::openedOrder
    var partial by remember { mutableStateOf<PickupOrder?>(null) }
    var refuse by remember { mutableStateOf<PickupOrder?>(null) }
    var manual by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Завершили збирання: картка — в «Завершені», підсумок — знизу.
    fun closed(o: PickupOrder?) {
        o ?: return
        openNumber = null
        tab = OrderStage.DONE
        scope.launch { snackbar.showSnackbar("№ ${o.number}: ${orderResultText(o)}") }
    }

    // Код зі сканера: +1 до рядка замовлення, яке збирають.
    LaunchedEffect(nav.orderCode) {
        val code = nav.orderCode ?: return@LaunchedEffect
        nav.orderCode = null
        val r = repo.scan(code)
        if (r is ScanResult.Completed) tab = OrderStage.DONE
        snackbar.showSnackbar(orderScanMessage(r))
    }

    val opened = remember(orders, history, openNumber) { openNumber?.let(repo::opened) }
    // Натиснули товар у замовленні — шукаємо його на сайті й відкриваємо звичайну картку; не знайшли — пошук.
    var openingLine by remember { mutableStateOf<OrderLine?>(null) }
    LaunchedEffect(openingLine) {
        val line = openingLine ?: return@LaunchedEffect
        val key = findOrderProduct(line) { q, articles, names -> graph.repo.lookup(q, articles = articles, names = names) }
        openingLine = null
        nav.go(if (key != null) Screen.Product(key, null, line.barcode.ifBlank { null }) else Screen.Results(orderLineQuery(line)))
    }
    val back = { openNumber = null; openingLine = null }
    // «Назад» браузера й жест від краю — зі збирання замовлення до списку, як стрілка в шапці.
    androidx.compose.runtime.DisposableEffect(nav) {
        val level = Navigator.InnerBack(active = { nav.current == Screen.Orders && openNumber != null }, onBack = back)
        nav.inner.add(level)
        onDispose { nav.inner.remove(level) }
    }
    Box(Modifier.fillMaxSize()) {
        if (opened != null && viewOnly) OrderView(opened, employee.shop, onBack = back, onLine = { openingLine = it }, opening = openingLine)
        else if (opened != null) OrderPick(
            opened,
            onBack = back,
            onStart = { repo.start(opened.number); tab = OrderStage.PICKING },
            onScan = { repo.start(opened.number); nav.go(Screen.ScanOrder) },
            onManual = { repo.start(opened.number); manual = true },
            onToggle = { index ->
                repo.togglePicked(opened.number, index)?.takeIf { it.stage == OrderStage.DONE }?.let { done ->
                    tab = OrderStage.DONE
                    scope.launch { snackbar.showSnackbar("Замовлення № ${done.number} зібрано") }
                }
            },
            onFinish = { if (opened.allPicked) closed(repo.finish(opened.number)) else partial = opened },
            onRefuse = { refuse = opened },
            onReopen = { repo.reopen(opened.number); tab = OrderStage.PICKING },
        ) else OrdersList(
            employee.shop, orders, tab, mode, historyTab = viewOnly && nav.ordersHistory, history = history, historyFailed = historyFailed, onHistory = { nav.ordersHistory = it },
            onBack = { nav.back() }, onTab = { tab = it }, onOrder = { openNumber = it.number })
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp, start = 16.dp, end = 16.dp))
    }
    if (manual) ManualCode(onDismiss = { manual = false }) { code ->
        manual = false
        scope.launch { snackbar.showSnackbar(orderScanMessage(repo.scan(code))) }
    }
    partial?.let { o ->
        PartialDialog(o, onDismiss = { partial = null }) { reasons -> partial = null; closed(repo.finish(o.number, reasons)) }
    }
    refuse?.let { o ->
        RefuseDialog(o, onDismiss = { refuse = null }) { reason -> refuse = null; closed(repo.refuse(o.number, reason)) }
    }
}

@Composable
private fun OrdersList(
    shop: String, orders: List<PickupOrder>, tab: OrderStage, mode: OrdersMode,
    historyTab: Boolean, history: List<PickupOrder>?, historyFailed: Boolean, onHistory: (Boolean) -> Unit, onBack: () -> Unit,
    onTab: (OrderStage) -> Unit, onOrder: (PickupOrder) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val demo = mode == OrdersMode.DEMO
    val list = if (demo) orders.filter { it.stage == tab } else if (historyTab) history.orEmpty() else orders
    val empty = if (historyTab) emptyHistoryText(history != null, historyFailed) else emptyOrdersText(mode)
    LazyColumn(Modifier.fillMaxSize().background(c.background).safeDrawingPadding()) {
        item {
            // Кругла «Назад» на головну — як у відкритого замовлення (панелі вкладок тут немає).
            ProtoTopBar(onBack = onBack)
            LargeTitle("Замовлення", (if (demo) "Самовивіз" else if (historyTab) "Історія за 14 днів, разом зі скасованими" else "Що зібрати") + " · ${shop.substringBefore(" · ").ifBlank { "Мій магазин" }}" + if (demo) ", сьогодні" else "", Modifier.padding(bottom = 12.dp))
            Box(Modifier.padding(horizontal = 16.dp)) {
                if (demo) Segments(orders, tab, onTab)
                else Segmented(listOf("Що зібрати ${orders.size}", "Відвантажені"), if (historyTab) 1 else 0, { onHistory(it == 1) })
            }
        }
        if (list.isNotEmpty()) {
            item { Spacer(Modifier.height(12.dp)) }
            itemsIndexed(list, key = { _, it -> it.number }) { _, o -> OrderCard(o, viewOnly = !demo, past = !demo && historyTab) { onOrder(o) } }
        } else item {
            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 56.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(c.surfaceVariant).border(1.dp, c.outlineVariant, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(Res.drawable.ic_redesign_inbox), null, Modifier.size(20.dp), tint = c.onSurfaceVariant)
                }
                Text(
                    if (!demo) empty.first else when (tab) {
                        OrderStage.NEW -> "Нових замовлень немає"
                        OrderStage.PICKING -> "Нічого не збираєте"
                        OrderStage.DONE -> "Завершених ще немає"
                    },
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                )
                Text(empty.second, Modifier.widthIn(max = 260.dp), fontSize = 14.sp, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        if (demo) item {
            Text("Демо-дані: обмін замовленнями ще налаштовується.", Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp), fontSize = 13.sp, color = c.onSurfaceVariant)
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** Перемикач «Нові 3 · Збираю 1 · Готові 2». */
@Composable
private fun Segments(orders: List<PickupOrder>, tab: OrderStage, onTab: (OrderStage) -> Unit) {
    val stages = OrderStage.entries
    Segmented(stages.map { s -> "${s.title} ${orders.count { it.stage == s }}" }, stages.indexOf(tab), { onTab(stages[it]) })
}

private enum class PillTone { NEUTRAL, OK, WARN }

@Composable
private fun OrderPill(text: String, tone: PillTone = PillTone.NEUTRAL) {
    val c = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) {
        PillTone.NEUTRAL -> c.surfaceVariant to c.onSurfaceVariant
        PillTone.OK -> InStockGreen.copy(alpha = 0.12f) to InStockGreen
        PillTone.WARN -> WarnText.copy(alpha = 0.12f) to WarnText
    }
    Box(
        Modifier.heightIn(min = 28.dp).background(bg, RoundedCornerShape(10.dp))
            .then(if (tone == PillTone.NEUTRAL) Modifier.border(1.dp, c.outlineVariant, RoundedCornerShape(10.dp)) else Modifier)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1) }
}

/** Поки екран відкрито — питаємо сервер раз на [everyMs]: замовлення з 1С з'являються й зникають самі. */
@Composable
internal fun RefreshOrders(repo: OrdersRepository, shopId: String, everyMs: Long = 30_000) {
    LaunchedEffect(shopId) {
        repo.load(shopId)
        while (true) { repo.refresh(); delay(everyMs) }
    }
}

/** Поки відкрито «Історія» — оновлюємо її так само. */
@Composable
internal fun RefreshHistory(repo: OrdersRepository, shopId: String, open: Boolean, everyMs: Long = 30_000) {
    LaunchedEffect(shopId, open) {
        while (open) { repo.refreshHistory(); delay(everyMs) }
    }
}

/** «оформлено о 18:05», «оформлено 23.12 о 18:05». */
fun orderedAt(createdAt: String): String = if ('.' in createdAt) "оформлено $createdAt" else "оформлено о $createdAt"

/** Рядок картки в історії: «закрито сьогодні о 11:25»; 1С так і не закрила — «зникло без закриття». */
fun closedText(o: PickupOrder): String = when {
    o.closedAt.isEmpty() -> "зникло зі списку без закриття"
    '.' in o.closedAt -> "закрито ${o.closedAt}"
    else -> "закрито сьогодні о ${o.closedAt}"
}

/** Порожня історія: заголовок і пояснення. */
fun emptyHistoryText(loaded: Boolean, failed: Boolean): Pair<String, String> = when {
    loaded -> "Відвантажених ще немає" to "Тут з’являться замовлення, які вже закрито."
    failed -> "Не вдалося завантажити історію" to "Спробуємо ще раз самі."
    else -> "Завантажуємо історію…" to ""
}

/** Порожній список справжніх замовлень: заголовок і пояснення. */
fun emptyOrdersText(mode: OrdersMode): Pair<String, String> = when (mode) {
    OrdersMode.LOADING -> "Завантажуємо замовлення…" to ""
    OrdersMode.FAILED -> "Не вдалося завантажити замовлення" to "Перевірте інтернет — спробуємо ще раз самі."
    else -> "Замовлень немає" to "Нові замовлення з сайту з’являються тут автоматично."
}

/** Підпис рядка: «арт. 42233 · 5702018067512»; немає ні того, ні того — порожньо. */
fun orderLineCode(line: OrderLine): String =
    listOf(line.article.takeIf { it.isNotBlank() }?.let { "арт. $it" }.orEmpty(), line.barcode).filter(String::isNotBlank).joinToString(" · ")

/** Під номером: «Марія Д. · 3 460 ₴»; без покупця й суми — коли оформлено. */
private fun orderSubtitle(o: PickupOrder): String =
    listOf(o.customer, if (o.total > 0) "${PriceFormat.tag(o.total).first} ₴" else "").filter(String::isNotBlank).joinToString(" · ").ifEmpty { orderedAt(o.createdAt) }

/** Кнопка на картці замовлення за етапом, як у прототипі. */
fun orderAction(stage: OrderStage): String = when (stage) {
    OrderStage.NEW -> "Почати збирання"
    OrderStage.PICKING -> "Продовжити збирання"
    OrderStage.DONE -> "Переглянути"
}

/** Замовлення — окрема картка, як у прототипі: номер і оплата, «оформлено о … · N товарів · ім’я», фото й сума, велика кнопка. */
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
            Box(Modifier.weight(1f)) { OrderPhotos(o.lines) }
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

/** Перші [max] позицій замовлення для фото в рядку і скільки ще лишилось («+N»). */
fun orderPhotoStrip(lines: List<OrderLine>, max: Int = 4): Pair<List<OrderLine>, Int> {
    val shown = if (lines.size > max) lines.take(max - 1) else lines
    return shown to (lines.size - shown.size)
}

/** Фото товарів замовлення в рядку, як у прототипі; більше чотирьох — «+N». */
@Composable
private fun OrderPhotos(lines: List<OrderLine>) {
    val (shown, more) = orderPhotoStrip(lines)
    if (shown.isEmpty()) return
    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        shown.forEach { ProductPhoto(null, 44.dp, barcode = it.barcode, article = it.article, name = it.name, code = it.code, radius = 12.dp) }
        if (more > 0) Box(Modifier.size(44.dp).background(Mine.colors.fill, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Text("+$more", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Mine.colors.textSecondary)
        }
    }
}

/** Збирання замовлення: позиції, прогрес і дія внизу залежно від етапу — як на Android. */
@Composable
private fun OrderPick(
    order: PickupOrder, onBack: () -> Unit, onStart: () -> Unit, onScan: () -> Unit, onManual: () -> Unit,
    onToggle: (Int) -> Unit, onFinish: () -> Unit, onRefuse: () -> Unit, onReopen: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(c.background).safeDrawingPadding()) {
        // Як у прототипі: стан оплати — праворуч угорі, під номером — покупець і сума.
        ProtoTopBar(onBack = onBack) {
            val m = Mine.colors
            if (order.paid != null) {
            val (bg, fg) = if (order.paid) m.successTint to m.success else m.warningTint to m.warningText
            Text(if (order.paid) "Оплачено" else "Оплата при отриманні", Modifier.background(bg, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
            }
        }
        LargeTitle("№ ${order.number}", orderSubtitle(order), Modifier.padding(bottom = 12.dp))
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            item {
                if (order.stage == OrderStage.NEW) {
                    Row(
                        Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp).fillMaxWidth()
                            .background(c.tertiaryContainer, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(painterResource(Res.drawable.ic_redesign_circle_alert), null, Modifier.padding(top = 1.dp).size(18.dp), tint = c.tertiary)
                        Text("Натисніть «Почати збирати», щоб колеги бачили, що замовлення у роботі.", fontSize = 14.sp, lineHeight = 19.6.sp, color = c.tertiary)
                    }
                } else {
                    val share = if (order.items == 0) 0f else order.picked.toFloat() / order.items
                    // Прогрес — у білій картці, як у прототипі.
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp).fillMaxWidth().background(Mine.colors.card, RoundedCornerShape(18.dp)).padding(16.dp)) {
                        if (order.stage == OrderStage.DONE) Text(orderResultText(order), Modifier.padding(bottom = 6.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (order.result == OrderResult.FULL) Mine.colors.success else Mine.colors.warningText)
                        Row(Modifier.padding(bottom = 10.dp)) {
                            Text("Зібрано ${order.picked} з ${order.items}", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Text("${(share * 100).roundToInt()}%", fontSize = 16.sp, color = c.onSurfaceVariant)
                        }
                        Box(Modifier.fillMaxWidth().height(8.dp).background(Mine.colors.fill, RoundedCornerShape(4.dp))) {
                            Box(Modifier.fillMaxWidth(share).height(8.dp).background(Mine.colors.accent, RoundedCornerShape(4.dp)))
                        }
                        UnpickedList(order, Modifier.padding(top = 12.dp))
                    }
                }
            }
            itemsIndexed(order.lines) { index, line -> GroupItem(index, order.lines.size) { PickRow(line, enabled = order.stage == OrderStage.PICKING) { onToggle(index) } } }
            if (order.stage == OrderStage.PICKING) item {
                Text(PICK_HINT, Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 16.dp), fontSize = 15.sp, lineHeight = 20.sp, color = c.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        Column(Modifier.fillMaxWidth().background(c.surface)) {
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(Mine.colors.outline))
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (order.stage) {
                    OrderStage.NEW -> PickButton("Почати збирати", null, Modifier.weight(1f), onStart)
                    OrderStage.PICKING -> {
                        Surface(onClick = onManual, modifier = Modifier.size(width = 56.dp, height = 56.dp), shape = RoundedCornerShape(50), color = c.surface, border = BorderStroke(1.dp, c.outline)) {
                            Box(contentAlignment = Alignment.Center) { Icon(painterResource(Res.drawable.ic_redesign_keyboard), "Ввести код", Modifier.size(20.dp)) }
                        }
                        PickButton("Сканувати товар", Res.drawable.ic_redesign_scan_barcode, Modifier.weight(1f), onScan)
                    }
                    OrderStage.DONE -> PickButton("Повернути до збирання", null, Modifier.weight(1f), onReopen)
                }
            }
            if (order.stage == OrderStage.PICKING) FinishButtons(order, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), onFinish, onRefuse)
        }
    }
}

@Composable
private fun PickButton(text: String, icon: DrawableResource?, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    ProtoButton(text, onClick, modifier, icon = icon)
}

@Composable
private fun PickRow(line: OrderLine, enabled: Boolean, onToggle: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val done = line.done
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(28.dp).background(if (done) Mine.colors.accent else Color.Transparent, CircleShape)
                .border(2.dp, if (done) Mine.colors.accent else c.outline, CircleShape)
                .toggleable(done, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() }),
            contentAlignment = Alignment.Center,
        ) { if (done) Icon(painterResource(Res.drawable.ic_redesign_check), "Зібрано", Modifier.size(16.dp), tint = Mine.colors.onAccent) }
        ProductPhoto(null, 48.dp, barcode = line.barcode, article = line.article, name = line.name, code = line.code, radius = 12.dp)
        Column(Modifier.weight(1f)) {
            Text(line.name, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                buildAnnotatedString {
                    append(orderLineCode(line))
                    line.inStock?.let { stock ->
                        append(" · у магазині ")
                        val text = "$stock шт"
                        if (stock < line.qty) withStyle(SpanStyle(color = WarnText, fontWeight = FontWeight.SemiBold)) { append(text) } else append(text)
                    }
                },
                fontSize = 13.sp, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text("${minOf(line.picked, line.qty)}/${line.qty}", fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

/** «Зібрано частково»: чого бракує і чому — причина потрібна для кожного товару. */
@Composable
internal fun PartialDialog(order: PickupOrder, onDismiss: () -> Unit, onConfirm: (Map<Int, String>) -> Unit) {
    val picked = remember { mutableStateMapOf<Int, String>() }
    val other = remember { mutableStateMapOf<Int, String>() }
    val missing = order.lines.withIndex().filterNot { it.value.done }
    val reasons = missing.associate { (i, _) -> i to (if (picked[i] == OTHER_REASON) other[i].orEmpty().trim() else picked[i].orEmpty()) }
    NativeCover { AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Чому зібрано не все?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                missing.forEach { (i, line) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${line.name} — не вистачає ${line.left} шт", color = Mine.colors.text, fontWeight = FontWeight.Medium)
                        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (REFUSE_REASONS + OTHER_REASON).forEach { r -> AppFilterChip(picked[i] == r, { picked[i] = r }, { Text(r) }) }
                        }
                        if (picked[i] == OTHER_REASON) AuthTextInput(other[i].orEmpty(), { other[i] = it.take(200) }, placeholder = "Причина")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(reasons) }, enabled = reasons.values.all { it.isNotEmpty() }) { Text("Завершити частково") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Збирати далі") } },
    ) }
}

/** Відмова — лише з причиною: готова або своя. */
@Composable
internal fun RefuseDialog(order: PickupOrder, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var picked by remember { mutableStateOf<String?>(null) }
    var other by remember { mutableStateOf("") }
    val reason = if (picked == OTHER_REASON) other.trim() else picked.orEmpty()
    NativeCover { AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Відмова від № ${order.number}") },
        text = {
            Column {
                (REFUSE_REASONS + OTHER_REASON).forEach { r ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(picked == r, role = Role.RadioButton) { picked = r },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RadioButton(selected = picked == r, onClick = null)
                        Text(r)
                    }
                }
                if (picked == OTHER_REASON) AuthTextInput(other, { other = it.take(200) }, placeholder = "Причина")
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(reason) }, enabled = reason.isNotEmpty()) { Text("Відмовити") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Скасувати") } },
    ) }
}

private const val OTHER_REASON = "Інше"

/** «Зібрано не все» і «Відмова» під головною кнопкою збирання. */
@Composable
internal fun FinishButtons(order: PickupOrder, modifier: Modifier = Modifier, onFinish: () -> Unit, onRefuse: () -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onFinish, Modifier.weight(1f).heightIn(min = 48.dp), enabled = order.picked > 0) {
            Text(if (order.allPicked) "Завершити" else "Зібрано не все", maxLines = 1)
        }
        TextButton(onClick = onRefuse, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Відмова", maxLines = 1) }
    }
}

/** Чого не зібрали: «LEGO Duplo — 1 з 2 шт». Для повністю зібраних — порожньо. */
fun unpickedTexts(o: PickupOrder): List<String> =
    if (o.stage == OrderStage.DONE) o.unpicked.map { "${it.name} — не вистачає ${it.left} з ${it.qty} шт" + if (it.reason.isEmpty()) "" else " · ${it.reason}" } else emptyList()

/** Завершено не повністю — одразу видно, що саме не зібрано. */
@Composable
internal fun UnpickedList(order: PickupOrder, modifier: Modifier = Modifier) {
    val texts = unpickedTexts(order).ifEmpty { return }
    val m = Mine.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Не зібрано:", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = m.warningText)
        texts.forEach { Text("• $it", fontSize = 14.sp, lineHeight = 19.sp, color = m.text) }
    }
}

/** Підсумок завершеного замовлення: «Відмова · Немає в наявності», «Зібрано частково · 1 з 2». */
fun orderResultText(o: PickupOrder): String = when (o.result) {
    OrderResult.REFUSED -> listOf(OrderResult.REFUSED.title, o.reason).filter(String::isNotBlank).joinToString(" · ")
    OrderResult.PARTIAL -> "${OrderResult.PARTIAL.title} · ${o.picked} з ${o.items}"
    else -> OrderResult.FULL.title
}

@Composable
private fun ManualCode(onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var value by remember { mutableStateOf("") }
    NativeCover { AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ввести код") },
        text = { AuthTextInput(value, { value = it.filter(Char::isLetterOrDigit) }, placeholder = "Штрихкод") },
        confirmButton = { TextButton(onClick = { onSubmit(value) }, enabled = value.isNotBlank()) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Скасувати") } },
    ) }
}

/** Підказка під списком збирання, як у прототипі. */
const val PICK_HINT = "Скан додає одну штуку до потрібного рядка. Зайвий товар не рахується."
