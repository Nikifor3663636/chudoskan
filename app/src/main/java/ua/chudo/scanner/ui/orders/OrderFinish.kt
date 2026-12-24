package ua.chudo.scanner.ui.orders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.chudo.scanner.data.OrderResult
import ua.chudo.scanner.data.OrderStage
import ua.chudo.scanner.data.PickupOrder
import ua.chudo.scanner.data.REFUSE_REASONS
import ua.chudo.scanner.ui.theme.Mine

/** «Зібрано частково»: показуємо, чого бракує, щоб не завершити випадково. */
@Composable
internal fun PartialDialog(order: PickupOrder, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Зібрано не все?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Не вистачає:")
                order.unpicked.take(5).forEach { Text("• ${it.name} — ${it.left} шт") }
                if (order.unpicked.size > 5) Text("і ще ${order.unpicked.size - 5}")
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Завершити частково") } },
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
    if (o.stage == OrderStage.DONE) o.unpicked.map { "${it.name} — не вистачає ${it.left} з ${it.qty} шт" } else emptyList()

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
