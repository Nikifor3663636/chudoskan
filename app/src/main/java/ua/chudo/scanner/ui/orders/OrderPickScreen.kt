package ua.chudo.scanner.ui.orders

import androidx.compose.foundation.layout.Spacer
import ua.chudo.scanner.ui.common.*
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.chudo.scanner.R
import ua.chudo.scanner.data.OrderLine
import ua.chudo.scanner.data.OrderResult
import ua.chudo.scanner.data.OrderStage
import ua.chudo.scanner.data.PickupOrder
import ua.chudo.scanner.print.PriceFormat
import ua.chudo.scanner.ui.theme.Mine
import kotlin.math.roundToInt

/** Збирання замовлення: позиції, прогрес і дія внизу залежно від етапу. */
@Composable
fun OrderPickContent(
    order: PickupOrder,
    onBack: () -> Unit,
    onStart: () -> Unit,
    onScan: () -> Unit,
    onManual: () -> Unit,
    onToggle: (Int) -> Unit,
    onFinish: () -> Unit,
    onRefuse: () -> Unit,
    onReopen: () -> Unit,
    viewOnly: Boolean = false,
) {
    val m = Mine.colors
    Column(Modifier.fillMaxSize().background(m.bg).statusBarsPadding()) {
        // Як у прототипі: стан оплати — праворуч угорі, під номером — покупець і сума.
        ProtoTopBar(onBack = onBack) {
            if (order.paid != null) {
            val (bg, fg) = if (order.paid) m.successTint to m.success else m.warningTint to m.warningText
            Text(
                if (order.paid) "Оплачено" else "Оплата при отриманні",
                Modifier.background(bg, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1,
            )
            }
        }
        LargeTitle("№ ${order.number}", orderSubtitle(order))
        Spacer(Modifier.height(12.dp))
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            item {
                if (viewOnly) {
                    if (order.comment.isNotBlank()) Text(order.comment, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth().background(m.infoTint, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp), fontSize = 15.sp, lineHeight = 20.sp, color = m.info)
                } else if (order.stage == OrderStage.NEW) {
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
                } else {
                    val share = if (order.items == 0) 0f else order.picked.toFloat() / order.items
                    // Прогрес — у білій картці, як у прототипі.
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp).fillMaxWidth().background(m.card, RoundedCornerShape(18.dp)).padding(16.dp)) {
                        if (order.stage == OrderStage.DONE) Text(orderResultText(order), Modifier.padding(bottom = 6.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (order.result == OrderResult.FULL) m.success else m.warningText)
                        Row(Modifier.padding(bottom = 10.dp)) {
                            Text("Зібрано ${order.picked} з ${order.items}", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = m.text)
                            Text("${(share * 100).roundToInt()}%", fontSize = 16.sp, color = m.textTertiary)
                        }
                        Box(Modifier.fillMaxWidth().height(8.dp).background(m.fill, RoundedCornerShape(4.dp))) {
                            Box(Modifier.fillMaxWidth(share).height(8.dp).background(m.accent, RoundedCornerShape(4.dp)))
                        }
                        UnpickedList(order, Modifier.padding(top = 12.dp))
                    }
                }
            }
            itemsIndexed(order.lines) { index, line ->
                GroupItem(index, order.lines.size) { PickRow(line, enabled = order.stage == OrderStage.PICKING, viewOnly) { onToggle(index) } }
            }
            if (order.stage == OrderStage.PICKING) item {
                Text(
                    PICK_HINT, Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 14.dp),
                    fontSize = 15.sp, lineHeight = 20.sp, color = m.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
        if (!viewOnly) Column(Modifier.fillMaxWidth().background(m.card).navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(m.outline))
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (order.stage) {
                    OrderStage.NEW -> PickButton("Почати збирати", null, Modifier.weight(1f), onClick = onStart)
                    OrderStage.PICKING -> {
                        Surface(
                            onClick = onManual, modifier = Modifier.size(54.dp),
                            shape = RoundedCornerShape(50), color = m.fill, contentColor = m.text,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(painterResource(R.drawable.ic_redesign_keyboard), "Ввести код", Modifier.size(20.dp))
                            }
                        }
                        PickButton("Сканувати товар", R.drawable.ic_redesign_scan_barcode, Modifier.weight(1f), onClick = onScan)
                    }
                    OrderStage.DONE -> PickButton("Повернути до збирання", null, Modifier.weight(1f), onClick = onReopen)
                }
            }
            if (order.stage == OrderStage.PICKING) FinishButtons(order, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), onFinish, onRefuse)
        }
    }
}

@Composable
private fun PickButton(text: String, @DrawableRes icon: Int?, modifier: Modifier, onClick: () -> Unit) {
    val m = Mine.colors
    ProtoButton(text, onClick, modifier, icon = icon)
}

@Composable
private fun PickRow(line: OrderLine, enabled: Boolean, viewOnly: Boolean, onToggle: () -> Unit) {
    val m = Mine.colors
    val done = line.done
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!viewOnly) Box(
            Modifier.size(28.dp).background(if (done) m.accent else Color.Transparent, CircleShape)
                .border(2.dp, if (done) m.accent else m.outline, CircleShape)
                .toggleable(done, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() }),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(painterResource(R.drawable.ic_redesign_check), "Зібрано", Modifier.size(16.dp), tint = m.onAccent)
        }
        OrderLinePhoto(line)
        Column(Modifier.weight(1f)) {
            Text(line.name, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                buildAnnotatedString {
                    append(orderLineCode(line))
                    line.inStock?.let { stock ->
                        append(if (viewOnly) "\nу магазині " else " · у магазині ")
                        val text = orderStockText(stock, line.qty)
                        if (stock < line.qty) withStyle(SpanStyle(color = m.warningText, fontWeight = FontWeight.SemiBold)) { append(text) }
                        else append(text)
                    }
                },
                fontSize = 13.sp, color = m.textTertiary, maxLines = if (viewOnly) 3 else 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(if (viewOnly) "${line.qty} шт" else "${minOf(line.picked, line.qty)}/${line.qty}", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = m.text)
    }
}

/** Підказка під списком збирання, як у прототипі. */
internal const val PICK_HINT = "Скан додає одну штуку до потрібного рядка. Зайвий товар не рахується."
