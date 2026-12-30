package ua.chudo.scanner.ui.orders

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import ua.chudo.scanner.R
import ua.chudo.scanner.data.LookupResult
import ua.chudo.scanner.data.NetAvailability
import ua.chudo.scanner.data.NetItem
import ua.chudo.scanner.data.OrderLine
import ua.chudo.scanner.data.PickupOrder
import ua.chudo.scanner.print.PriceFormat
import ua.chudo.scanner.ui.common.GroupItem
import ua.chudo.scanner.ui.common.GroupLabel
import ua.chudo.scanner.ui.common.LargeTitle
import ua.chudo.scanner.ui.common.ProtoTopBar
import ua.chudo.scanner.ui.theme.Mine

/**
 * Повна картка справжнього замовлення (лише перегляд): магазин, час, оплата, сума й усі товари.
 * Стан замовлення й залишки тут не показуємо. Натискання на товар — [onLine]; [opening] — той, що саме відкриваємо.
 */
@Composable
internal fun OrderView(order: PickupOrder, shop: String, onBack: (() -> Unit)?, onLine: (OrderLine) -> Unit, opening: OrderLine? = null) {
    val m = Mine.colors
    val facts = orderFacts(order, shop)
    Column(Modifier.fillMaxSize().background(m.bg).statusBarsPadding()) {
        ProtoTopBar(onBack = onBack) {
            orderPayment(order.paid)?.let { text ->
                val (bg, fg) = if (order.paid == true) m.successTint to m.success else m.warningTint to m.warningText
                Text(
                    text, Modifier.background(bg, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1,
                )
            }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            item { LargeTitle("№ ${order.number}", orderedAt(order.createdAt), Modifier.padding(bottom = 12.dp)) }
            itemsIndexed(facts) { i, fact -> GroupItem(i, facts.size) { FactRow(fact) } }
            if (order.comment.isNotBlank()) item {
                Text(
                    order.comment,
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth().background(m.infoTint, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                    fontSize = 15.sp, lineHeight = 20.sp, color = m.info,
                )
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GroupLabel("Товари", Modifier.weight(1f))
                    Text(orderCount(order), Modifier.padding(end = 32.dp, top = 12.dp), fontSize = 13.sp, color = m.textTertiary)
                }
            }
            itemsIndexed(order.lines) { i, line ->
                GroupItem(i, order.lines.size) { ProductRow(line, opening = line == opening, enabled = opening == null) { onLine(line) } }
            }
            item { Spacer(Modifier.navigationBarsPadding().height(24.dp)) }
        }
    }
}

/** Рядок відомостей: назва, значення і дрібний підпис під ним (адреса магазину). */
internal data class OrderFact(val label: String, val value: String, val note: String = "")

@Composable
private fun FactRow(fact: OrderFact) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(fact.label, fontSize = 15.sp, color = m.textSecondary)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(fact.value, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = m.text, textAlign = TextAlign.End)
            if (fact.note.isNotBlank()) Text(fact.note, fontSize = 13.sp, lineHeight = 17.sp, color = m.textTertiary, textAlign = TextAlign.End)
        }
    }
}

@Composable
private fun ProductRow(line: OrderLine, opening: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClickLabel = "Відкрити картку товару", onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        OrderLinePhoto(line)
        Column(Modifier.weight(1f)) {
            Text(line.name, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
            orderLineCode(line).takeIf { it.isNotEmpty() }?.let { Text(it, fontSize = 13.sp, color = m.textTertiary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        Text("${line.qty} шт", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = m.text, maxLines = 1)
        if (opening) CircularProgressIndicator(Modifier.size(18.dp), color = m.accent, strokeWidth = 2.dp)
        else Icon(painterResource(R.drawable.ic_redesign_chevron_right), null, Modifier.size(18.dp), tint = m.textTertiary)
    }
}

/** «Оплачено» / «Оплата при отриманні»; 1С не повідомила — `null`. */
internal fun orderPayment(paid: Boolean?): String? = when (paid) {
    true -> "Оплачено"
    false -> "Оплата при отриманні"
    null -> null
}

/** Відомості картки; чого 1С не надіслала — рядка немає. Без назви складу — [shop] з анкети співробітника. */
internal fun orderFacts(order: PickupOrder, shop: String): List<OrderFact> = listOfNotNull(
    order.store.ifBlank { order.address.ifBlank { shop } }.takeIf { it.isNotBlank() }
        ?.let { OrderFact("Магазин", it, order.address.takeIf { a -> a != it }.orEmpty()) },
    OrderFact("Час", if ('.' in order.createdAt) order.createdAt else "сьогодні о ${order.createdAt}"),
    orderPayment(order.paid)?.let { OrderFact("Оплата", it) },
    if (order.total > 0) OrderFact("Сума", "${PriceFormat.tag(order.total).first} ₴") else null,
)

/** «3 поз. · 4 шт». */
internal fun orderCount(order: PickupOrder): String = "${order.lines.size} поз. · ${order.items} шт"

/** Чим шукати товар, якщо картку одразу не знайшли. */
internal fun orderLineQuery(line: OrderLine): String = line.article.ifBlank { line.barcode.ifBlank { line.name } }.trim()

/** Картка товару на сайті: за штрихкодом (з артикулом і назвою з 1С), далі за артикулом. Не знайшли, кілька збігів чи немає мережі — `null`. */
internal suspend fun findOrderProduct(line: OrderLine, lookup: suspend (String, NetAvailability?) -> LookupResult): String? = withTimeoutOrNull(20_000L) {
    val known = NetAvailability(line.barcode, NetItem(line.name, line.code, line.article, emptyMap()), null, null, emptyList(), null, null)
    for (code in listOf(line.barcode, line.article).filter(String::isNotBlank).distinct()) {
        val found = try {
            lookup(code, known.takeIf { code == line.barcode })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (found is LookupResult.Single) return@withTimeoutOrNull found.urlKey
    }
    null
}
