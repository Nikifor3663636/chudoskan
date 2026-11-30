package ua.chudo.shared.ui

import ua.chudo.shared.keyboardTarget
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.data.OrderLine
import ua.chudo.shared.data.OrderStage
import ua.chudo.shared.data.PickupOrder
import ua.chudo.shared.data.ScanResult
import ua.chudo.shared.print.PriceFormat
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_check
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_chevron_right
import ua.chudo.shared.res.ic_redesign_circle_alert
import ua.chudo.shared.res.ic_redesign_inbox
import ua.chudo.shared.res.ic_redesign_keyboard
import ua.chudo.shared.res.ic_redesign_package
import ua.chudo.shared.res.ic_redesign_scan_barcode
import kotlin.math.roundToInt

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

/** «Замовлення» як на Android: самовивіз, «Нові / Збираю / Готові», збирання сканером, «Видати клієнту». */
@Composable
fun OrdersScreen(employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    val repo = graph.orders
    LaunchedEffect(employee.shopId) { repo.load(employee.shopId) }
    val orders by repo.orders.collectAsState()
    var tab by remember { mutableStateOf(OrderStage.NEW) }
    var openNumber by remember { mutableStateOf<String?>(null) }
    var issue by remember { mutableStateOf<PickupOrder?>(null) }
    var manual by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Код зі сканера: +1 до рядка замовлення, яке збирають.
    LaunchedEffect(nav.orderCode) {
        val code = nav.orderCode ?: return@LaunchedEffect
        nav.orderCode = null
        val r = repo.scan(code)
        if (r is ScanResult.Completed) tab = OrderStage.READY
        snackbar.showSnackbar(orderScanMessage(r))
    }

    val opened = orders.firstOrNull { it.number == openNumber }
    // «Назад» браузера й жест від краю — зі збирання замовлення до списку, як стрілка в шапці.
    androidx.compose.runtime.DisposableEffect(nav) {
        val level = Navigator.InnerBack(active = { openNumber != null }, onBack = { openNumber = null })
        nav.inner.add(level)
        onDispose { nav.inner.remove(level) }
    }
    Box(Modifier.fillMaxSize()) {
        if (opened != null) OrderPick(
            opened,
            onBack = { openNumber = null },
            onStart = { repo.start(opened.number); tab = OrderStage.PICKING },
            onScan = { repo.start(opened.number); nav.go(Screen.ScanOrder) },
            onManual = { repo.start(opened.number); manual = true },
            onToggle = { index ->
                repo.togglePicked(opened.number, index)?.takeIf { it.stage == OrderStage.READY }?.let { done ->
                    tab = OrderStage.READY
                    scope.launch { snackbar.showSnackbar("Замовлення № ${done.number} зібрано") }
                }
            },
            onIssue = { issue = opened },
        ) else OrdersList(employee.shop, orders, tab, repo.demo, onBack = { nav.back() }, onTab = { tab = it }, onOrder = { openNumber = it.number })
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp, start = 16.dp, end = 16.dp))
    }
    if (manual) ManualCode(onDismiss = { manual = false }) { code ->
        manual = false
        scope.launch { snackbar.showSnackbar(orderScanMessage(repo.scan(code))) }
    }
    issue?.let { o ->
        AlertDialog(
            onDismissRequest = { issue = null },
            title = { Text("Видати № ${o.number}?") },
            text = { Text("${o.customer} · ${money(o.total)}" + if (o.paid) "" else "\nОплата при отриманні: візьми ${money(o.total)}.") },
            confirmButton = {
                TextButton(onClick = { repo.issue(o.number, paymentReceived = !o.paid); issue = null; openNumber = null }) {
                    Text(if (o.paid) "Видано" else "Оплату отримано · видати")
                }
            },
            dismissButton = { TextButton(onClick = { issue = null }) { Text("Скасувати") } },
        )
    }
}

@Composable
private fun OrdersList(
    shop: String, orders: List<PickupOrder>, tab: OrderStage, demo: Boolean, onBack: () -> Unit,
    onTab: (OrderStage) -> Unit, onOrder: (PickupOrder) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val list = orders.filter { it.stage == tab }
    LazyColumn(Modifier.fillMaxSize().background(c.background).safeDrawingPadding()) {
        item {
            // Стрілка «Назад» на головну — як у відкритого замовлення (панелі вкладок тут немає).
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(Res.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(24.dp), tint = c.onSurfaceVariant)
                }
            }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 12.dp)) {
                Text("Замовлення", fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.39).sp)
                Text("Самовивіз · ${shop.substringBefore(" · ").ifBlank { "Мій магазин" }}, сьогодні", Modifier.padding(top = 2.dp), fontSize = 14.sp, color = c.onSurfaceVariant)
            }
            Box(Modifier.padding(horizontal = 16.dp)) { Segments(orders, tab, onTab) }
        }
        if (list.isNotEmpty()) {
            item { Spacer(Modifier.height(12.dp)); HorizontalDivider(color = c.outlineVariant) }
            items(list, key = { it.number }) { o ->
                OrderRow(o) { onOrder(o) }
                HorizontalDivider(color = c.outlineVariant)
            }
        } else item {
            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 56.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(c.surfaceVariant).border(1.dp, c.outlineVariant, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(Res.drawable.ic_redesign_inbox), null, Modifier.size(20.dp), tint = c.onSurfaceVariant)
                }
                Text(
                    when (tab) {
                        OrderStage.NEW -> "Нових замовлень немає"
                        OrderStage.PICKING -> "Нічого не збираєте"
                        OrderStage.READY -> "Готових до видачі немає"
                    },
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                )
                Text("Нові замовлення з сайту з’являються тут автоматично, зі звуком.", Modifier.widthIn(max = 260.dp), fontSize = 14.sp, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        if (demo) item {
            Text("Демо-дані: обмін замовленнями з 1С ще налаштовується.", Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp), fontSize = 13.sp, color = c.onSurfaceVariant)
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** Перемикач «Нові 3 · Збираю 1 · Готові 2». */
@Composable
private fun Segments(orders: List<PickupOrder>, tab: OrderStage, onTab: (OrderStage) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(c.surfaceVariant, RoundedCornerShape(50))
            .border(1.dp, c.outlineVariant, RoundedCornerShape(50)).selectableGroup().padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        OrderStage.entries.forEach { s ->
            val selected = s == tab
            Surface(
                Modifier.weight(1f).height(ChipHeight).selectable(selected, role = Role.Tab, onClick = { onTab(s) }),
                shape = RoundedCornerShape(50), border = if (selected) BorderStroke(1.dp, c.outlineVariant) else null,
                color = if (selected) c.surface else Color.Transparent,
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text(s.title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = if (selected) c.onSurface else c.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text("${orders.count { it.stage == s }}", fontSize = 14.sp, color = c.onSurfaceVariant)
                }
            }
        }
    }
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
        Modifier.height(22.dp).background(bg, RoundedCornerShape(8.dp))
            .then(if (tone == PillTone.NEUTRAL) Modifier.border(1.dp, c.outlineVariant, RoundedCornerShape(8.dp)) else Modifier)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 12.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium, color = fg, maxLines = 1) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderRow(o: PickupOrder, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().background(c.surface).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("№${o.number}", Modifier.weight(1f), fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium)
                Text(money(o.total), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.15).sp)
            }
            Text("${o.customer} · оформлено о ${o.createdAt} · ${goods(o.items)}", fontSize = 13.sp, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            FlowRow(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (o.paid) OrderPill("Оплачено", PillTone.OK) else OrderPill("Оплата при отриманні")
                if (o.missing > 0) OrderPill("${positions(o.missing)} не вистачає", PillTone.WARN)
                if (o.stage == OrderStage.PICKING) OrderPill("${o.picked} з ${o.items} зібрано")
            }
        }
        Icon(painterResource(Res.drawable.ic_redesign_chevron_right), null, Modifier.size(18.dp), tint = c.onSurfaceVariant)
    }
}

/** Збирання замовлення: позиції, прогрес і дія внизу залежно від етапу — як на Android. */
@Composable
private fun OrderPick(
    order: PickupOrder, onBack: () -> Unit, onStart: () -> Unit, onScan: () -> Unit, onManual: () -> Unit,
    onToggle: (Int) -> Unit, onIssue: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(c.background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(Res.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(24.dp), tint = c.onSurfaceVariant)
            }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text("№${order.number}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(
                    "${order.customer} · ${PriceFormat.tag(order.total).first} грн · ${if (order.paid) "оплачено" else "оплата при отриманні"}",
                    fontSize = 12.sp, lineHeight = 14.sp, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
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
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)) {
                        Row(Modifier.padding(bottom = 6.dp)) {
                            Text("${order.picked} з ${order.items} зібрано", Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("${(share * 100).roundToInt()}%", fontSize = 14.sp, color = c.onSurfaceVariant)
                        }
                        Box(Modifier.fillMaxWidth().height(4.dp).background(c.outlineVariant, RoundedCornerShape(2.dp))) {
                            Box(Modifier.fillMaxWidth(share).height(4.dp).background(InStockGreen, RoundedCornerShape(2.dp)))
                        }
                    }
                }
                HorizontalDivider(color = c.outlineVariant)
            }
            itemsIndexed(order.lines) { index, line -> PickRow(line, enabled = order.stage == OrderStage.PICKING) { onToggle(index) } }
        }
        Column(Modifier.fillMaxWidth().background(c.surface)) {
            HorizontalDivider(color = c.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (order.stage) {
                    OrderStage.NEW -> PickButton("Почати збирати", null, Modifier.weight(1f), onStart)
                    OrderStage.PICKING -> {
                        Surface(onClick = onManual, modifier = Modifier.size(width = 56.dp, height = 56.dp), shape = RoundedCornerShape(50), color = c.surface, border = BorderStroke(1.dp, c.outline)) {
                            Box(contentAlignment = Alignment.Center) { Icon(painterResource(Res.drawable.ic_redesign_keyboard), "Ввести код", Modifier.size(20.dp)) }
                        }
                        PickButton("Сканувати товар", Res.drawable.ic_redesign_scan_barcode, Modifier.weight(1f), onScan)
                    }
                    OrderStage.READY -> PickButton("Видати клієнту", null, Modifier.weight(1f), onIssue)
                }
            }
        }
    }
}

@Composable
private fun PickButton(text: String, icon: DrawableResource?, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(onClick = onClick, modifier = modifier.height(ButtonHeight), shape = RoundedCornerShape(50), color = c.primary, contentColor = c.onPrimary) {
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            icon?.let { Icon(painterResource(it), null, Modifier.size(20.dp)); Box(Modifier.width(8.dp)) }
            Text(text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun PickRow(line: OrderLine, enabled: Boolean, onToggle: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val done = line.done
    Row(
        Modifier.fillMaxWidth().background(if (done) InStockGreen.copy(alpha = 0.06f).compositeOver(c.surface) else c.surface).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(28.dp).background(if (done) InStockGreen else Color.Transparent, CircleShape)
                .border(1.5.dp, if (done) InStockGreen else c.outline, CircleShape)
                .toggleable(done, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() }),
            contentAlignment = Alignment.Center,
        ) { if (done) Icon(painterResource(Res.drawable.ic_redesign_check), "Зібрано", Modifier.size(16.dp), tint = Color.White) }
        Box(Modifier.size(48.dp).background(c.surfaceVariant, RoundedCornerShape(12.dp)).border(1.dp, c.outlineVariant, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(painterResource(Res.drawable.ic_redesign_package), null, Modifier.size(22.dp), tint = c.onSurfaceVariant)
        }
        Column(Modifier.weight(1f)) {
            Text(line.name, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                buildAnnotatedString {
                    append(line.barcode)
                    line.inStock?.let { stock ->
                        append(" · у магазині ")
                        if (stock < line.qty) withStyle(SpanStyle(color = WarnText, fontWeight = FontWeight.SemiBold)) { append("$stock шт") } else append("$stock шт")
                    }
                },
                fontSize = 13.sp, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text("${minOf(line.picked, line.qty)}/${line.qty}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
    HorizontalDivider(color = c.outlineVariant)
}

@Composable
private fun ManualCode(onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ввести код") },
        text = { androidx.compose.material3.OutlinedTextField(value, { value = it.filter(Char::isLetterOrDigit) }, Modifier.keyboardTarget(), singleLine = true, label = { Text("Штрихкод") }) },
        confirmButton = { TextButton(onClick = { onSubmit(value) }, enabled = value.isNotBlank()) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Скасувати") } },
    )
}
