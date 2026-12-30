package ua.chudo.scanner.ui.stock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.chudo.scanner.data.PriceRange
import ua.chudo.scanner.ui.common.ProtoButton
import ua.chudo.scanner.ui.theme.Mine

/** Шторка «Ціна», як фільтр на сайті: поля «від» і «до» та повзунок. [all] — найменша й найбільша ціна.
 * Порядок за ціною — тут же; повторне натискання його знімає (`null` — порядок не за ціною). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PriceSheet(all: IntRange, price: PriceRange, sort: ua.chudo.scanner.data.HighlightSort, onApply: (PriceRange, ua.chudo.scanner.data.HighlightSort?) -> Unit, onDismiss: () -> Unit) {
    val m = Mine.colors
    var from by remember { mutableStateOf((price.from ?: all.first).toString()) }
    var to by remember { mutableStateOf((price.to ?: all.last).toString()) }
    var order by remember { mutableStateOf(sort.takeIf { it.byPrice }) }
    val a = (from.toIntOrNull() ?: all.first).coerceIn(all)
    val b = (to.toIntOrNull() ?: all.last).coerceIn(all)
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = m.sheet, contentColor = m.text,
    ) {
        Column(Modifier.fillMaxWidth().imePadding().padding(start = 20.dp, end = 20.dp, bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Ціна, ₴", Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                TextButton({ onApply(PriceRange(), null) }) { Text("Скинути", color = m.link) }
            }
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ua.chudo.scanner.data.HighlightSort.entries.filter { it.byPrice }.forEach { s -> ua.chudo.scanner.ui.common.ProtoChip(s.title, s == order, { order = s.takeIf { it != order } }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PriceField("Від", from, Modifier.weight(1f)) { from = it }
                PriceField("До", to, Modifier.weight(1f)) { to = it }
            }
            RangeSlider(
                value = minOf(a, b).toFloat()..maxOf(a, b).toFloat(),
                onValueChange = { from = it.start.toInt().toString(); to = it.endInclusive.toInt().toString() },
                valueRange = all.first.toFloat()..all.last.toFloat(),
            )
            ProtoButton("Показати", { onApply(PriceRange.of(from, to, all), order) })
        }
    }
}

@Composable
private fun PriceField(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) = OutlinedTextField(
    value, { text -> onChange(text.filter { it in '0'..'9' }.take(6)) }, modifier, label = { Text(label) }, singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
)
