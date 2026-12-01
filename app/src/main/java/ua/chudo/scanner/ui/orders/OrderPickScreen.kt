package ua.chudo.scanner.ui.orders

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.chudo.scanner.R
import ua.chudo.scanner.data.OrderLine
import ua.chudo.scanner.data.OrderStage
import ua.chudo.scanner.data.PickupOrder
import ua.chudo.scanner.data.pickOrder
import ua.chudo.scanner.print.PriceFormat
import ua.chudo.scanner.ui.common.ProductImage
import ua.chudo.scanner.ui.theme.Mine
import kotlin.math.roundToInt

/**
 * Збирання замовлення: шапка з клієнтом і оплатою, прогрес, спершу позиції «Зібрати», нижче — «Зібрано».
 * Кожна позиція — фото, назва, лічильник «− 1/2 +» (великі кнопки під палець); унизу — дія етапу.
 */
@Composable
fun OrderPickContent(
    order: PickupOrder,
    onBack: () -> Unit,
    onStart: () -> Unit,
    onScan: () -> Unit,
    onManual: () -> Unit,
    onAdjust: (index: Int, delta: Int) -> Unit,
    onIssue: () -> Unit,
    /** Фото позиції з сайту (за штрихкодом / назвою); у знімках екранів — без фото. */
    imageOf: @Composable (OrderLine) -> String? = { null },
) {
    val m = Mine.colors
    val (todo, done) = pickOrder(order.lines)
    val picking = order.stage == OrderStage.PICKING
    Column(Modifier.fillMaxSize().background(m.bg).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 4.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(24.dp), tint = m.textSecondary)
            }
            Column(Modifier.weight(1f).padding(start = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(order.customer, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = m.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("№${order.number} · ${PriceFormat.tag(order.total).first} грн", fontSize = 14.sp, color = m.textTertiary, maxLines = 1)
            }
            PaymentChip(order.paid)
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            item {
                if (order.stage == OrderStage.NEW) {
                    Row(
                        Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp).fillMaxWidth()
                            .background(m.infoTint, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_redesign_circle_alert), null, Modifier.padding(top = 1.dp).size(18.dp), tint = m.info)
                        Text(
                            "Натисніть «Почати збирати», щоб колеги бачили, що замовлення у роботі.",
                            fontSize = 14.sp, lineHeight = 19.6.sp, color = m.info,
                        )
                    }
                } else Progress(order.picked, order.items)
            }
            if (todo.isNotEmpty()) {
                item { Section("Зібрати", todo.size) }
                items(todo, key = { "todo-${it.index}" }) { (index, line) ->
                    PickRow(line, imageOf(line), enabled = picking, onMinus = { onAdjust(index, -1) }, onPlus = { onAdjust(index, +1) })
                }
            }
            if (done.isNotEmpty()) {
                item { Section("Зібрано", done.size) }
                items(done, key = { "done-${it.index}" }) { (index, line) ->
                    PickRow(line, imageOf(line), enabled = picking, onMinus = { onAdjust(index, -1) }, onPlus = { onAdjust(index, +1) })
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(m.card).navigationBarsPadding()) {
            HorizontalDivider(color = m.line)
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (order.stage) {
                    OrderStage.NEW -> PickButton("Почати збирати", null, Modifier.weight(1f), onClick = onStart)
                    OrderStage.PICKING -> {
                        Surface(
                            onClick = onManual, modifier = Modifier.size(width = 56.dp, height = 56.dp),
                            shape = RoundedCornerShape(50), color = m.card, contentColor = m.text, border = BorderStroke(1.dp, m.outline),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(painterResource(R.drawable.ic_redesign_keyboard), "Ввести код", Modifier.size(22.dp))
                            }
                        }
                        PickButton("Сканувати товар", R.drawable.ic_redesign_scan_barcode, Modifier.weight(1f), onClick = onScan)
                    }
                    OrderStage.READY -> PickButton("Видати клієнту", R.drawable.ic_redesign_check, Modifier.weight(1f), onClick = onIssue)
                }
            }
        }
    }
}

/** «Оплачено» — зелена, «Оплата при отриманні» — бурштинова: видно з першого погляду. */
@Composable
private fun PaymentChip(paid: Boolean) {
    val m = Mine.colors
    val (bg, fg) = if (paid) m.successTint to m.success else m.warningTint to m.warningText
    Box(Modifier.background(bg, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(if (paid) "Оплачено" else "Оплата при отриманні", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
    }
}

/** Прогрес: «Зібрано 3 з 5» і товста смуга (зелена, коли все). */
@Composable
private fun Progress(picked: Int, items: Int) {
    val m = Mine.colors
    val share = if (items == 0) 0f else picked.toFloat() / items
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)) {
        Row(Modifier.padding(bottom = 8.dp)) {
            Text("Зібрано $picked з $items", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = m.text)
            Text("${(share * 100).roundToInt()}%", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (share >= 1f) m.success else m.textTertiary)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).background(m.line, RoundedCornerShape(4.dp))) {
            Box(Modifier.fillMaxWidth(share).height(8.dp).background(if (share >= 1f) m.success else m.accent, RoundedCornerShape(4.dp)))
        }
    }
}

@Composable
private fun Section(title: String, count: Int) {
    val m = Mine.colors
    Column {
        Text("$title · $count", Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary)
        HorizontalDivider(color = m.line)
    }
}

@Composable
private fun PickButton(text: String, @DrawableRes icon: Int?, modifier: Modifier, onClick: () -> Unit) {
    val m = Mine.colors
    Surface(onClick = onClick, modifier = modifier.height(56.dp), shape = RoundedCornerShape(50), color = m.accent, contentColor = m.onAccent) {
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            icon?.let {
                Icon(painterResource(it), null, Modifier.size(20.dp))
                Box(Modifier.width(8.dp))
            }
            Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Позиція: фото, назва, штрихкод і наявність; праворуч лічильник «− 1/2 +», зібрана — зелена галочка. */
@Composable
private fun PickRow(line: OrderLine, image: String?, enabled: Boolean, onMinus: () -> Unit, onPlus: () -> Unit) {
    val m = Mine.colors
    val done = line.done
    val picked = minOf(line.picked, line.qty)
    val background = if (done) m.success.copy(alpha = 0.06f).compositeOver(m.card) else m.card
    Row(
        Modifier.fillMaxWidth().background(background).heightIn(min = 88.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(64.dp).background(Color.White, RoundedCornerShape(12.dp)).border(1.dp, m.line, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (image != null) ProductImage(image, Modifier.size(60.dp))
            else Icon(painterResource(R.drawable.ic_redesign_package), null, Modifier.size(24.dp), tint = m.textTertiary)
            if (done) Box(
                Modifier.align(Alignment.TopEnd).padding(2.dp).size(22.dp).background(m.success, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.ic_redesign_check), "Зібрано", Modifier.size(14.dp), tint = Color.White) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(line.name, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(line.barcode, fontSize = 13.sp, color = m.textTertiary, maxLines = 1)
            line.inStock?.let { stock -> StockNote(stock, line.qty) }
        }
        Counter(picked, line.qty, enabled, onMinus, onPlus)
    }
    HorizontalDivider(color = m.line)
}

/** Наявність у магазині: «немає» — червоним, «менше, ніж треба» — бурштиновим; кількість — лише якщо дозволено. */
@Composable
private fun StockNote(stock: Int, need: Int) {
    val m = Mine.colors
    val counts = ua.chudo.scanner.data.StockCounts.visible
    val (text, color) = when {
        stock <= 0 -> "Немає в магазині" to m.danger
        stock < need -> (if (counts) "У магазині лише $stock шт" else "У магазині менше, ніж треба") to m.warningText
        else -> (if (counts) "У магазині $stock шт" else "Є в магазині") to m.textTertiary
    }
    Text(text, fontSize = 13.sp, fontWeight = if (stock < need) FontWeight.SemiBold else FontWeight.Normal, color = color, maxLines = 1)
}

/** «− 1/2 +»: кнопки 44 dp; поза збиранням — лише число. */
@Composable
private fun Counter(picked: Int, qty: Int, enabled: Boolean, onMinus: () -> Unit, onPlus: () -> Unit) {
    val m = Mine.colors
    val done = picked >= qty
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (enabled) StepButton("−", "Зняти одну", picked > 0, onMinus)
        Text(
            "$picked/$qty", Modifier.semantics { contentDescription = "Зібрано $picked з $qty" }.padding(horizontal = 4.dp),
            fontSize = 18.sp, fontWeight = FontWeight.Bold, color = if (done) m.success else m.text,
        )
        if (enabled) StepButton("+", "Додати одну", !done, onPlus)
    }
}

@Composable
private fun StepButton(sign: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    Surface(
        onClick = onClick, enabled = enabled, modifier = Modifier.size(44.dp).semantics { contentDescription = label },
        shape = CircleShape, color = if (enabled) m.surface else m.card, contentColor = if (enabled) m.text else m.textTertiary,
        border = BorderStroke(1.dp, m.line),
    ) {
        Box(contentAlignment = Alignment.Center) { Text(sign, fontSize = 22.sp, fontWeight = FontWeight.Medium) }
    }
}
