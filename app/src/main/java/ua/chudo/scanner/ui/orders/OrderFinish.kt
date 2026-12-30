package ua.chudo.scanner.ui.orders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ua.chudo.scanner.data.OrderLine
import ua.chudo.scanner.data.OrderResult
import ua.chudo.scanner.data.OrderStage
import ua.chudo.scanner.data.OrdersMode
import ua.chudo.scanner.data.OrdersRepository
import ua.chudo.scanner.data.PickupOrder
import ua.chudo.scanner.data.REFUSE_REASONS
import ua.chudo.scanner.ui.theme.Mine

/** «Зібрано частково»: чого бракує і чому — причина потрібна для кожного товару. */
@Composable
internal fun PartialDialog(order: PickupOrder, onDismiss: () -> Unit, onConfirm: (Map<Int, String>) -> Unit) {
    val picked = remember { mutableStateMapOf<Int, String>() }
    val other = remember { mutableStateMapOf<Int, String>() }
    val missing = order.lines.withIndex().filterNot { it.value.done }
    val reasons = missing.associate { (i, _) -> i to (if (picked[i] == OTHER_REASON) other[i].orEmpty().trim() else picked[i].orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Чому зібрано не все?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                missing.forEach { (i, line) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${line.name} — не вистачає ${line.left} шт", color = Mine.colors.text, fontWeight = FontWeight.Medium)
                        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (REFUSE_REASONS + OTHER_REASON).forEach { r -> FilterChip(picked[i] == r, { picked[i] = r }, { Text(r) }) }
                        }
                        if (picked[i] == OTHER_REASON) OutlinedTextField(other[i].orEmpty(), { other[i] = it.take(200) }, Modifier.fillMaxWidth(), placeholder = { Text("Причина") })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(reasons) }, enabled = reasons.values.all { it.isNotEmpty() }) { Text("Завершити частково") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Збирати далі") } },
    )
}

/** Відмова — лише з причиною: готова або своя. */
@Composable
internal fun RefuseDialog(order: PickupOrder, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var picked by remember { mutableStateOf<String?>(null) }
    var other by remember { mutableStateOf("") }
    val reason = if (picked == OTHER_REASON) other.trim() else picked.orEmpty()
    AlertDialog(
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
                if (picked == OTHER_REASON) OutlinedTextField(other, { other = it.take(200) }, Modifier.fillMaxWidth(), placeholder = { Text("Причина") })
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(reason) }, enabled = reason.isNotEmpty()) { Text("Відмовити") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Скасувати") } },
    )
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
    loaded -> "Закритих замовлень немає" to "Тут з’являться замовлення, які вже закрито."
    failed -> "Не вдалося завантажити закриті замовлення" to "Спробуємо ще раз самі."
    else -> "Завантажуємо закриті замовлення…" to ""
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
internal fun orderSubtitle(o: PickupOrder): String =
    listOf(o.customer, if (o.total > 0) "${ua.chudo.scanner.print.PriceFormat.tag(o.total).first} ₴" else "").filter(String::isNotBlank).joinToString(" · ").ifEmpty { orderedAt(o.createdAt) }
