package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import ua.chudo.shared.data.PromoCampaign
import ua.chudo.shared.formatDateTime
import ua.chudo.shared.todayYmd

/**
 * Які акції показати співробітнику: лише ті, що діють у його магазині ([storeCode]),
 * за пошуком у назві, ТМ чи постачальнику; спершу ті, що діють сьогодні.
 */
internal fun visiblePromos(all: List<PromoCampaign>, storeCode: String?, query: String, today: Int): List<PromoCampaign> {
    val term = query.trim()
    return all.filter { it.appliesTo(storeCode) }
        .filter { c -> term.isEmpty() || listOf(c.title, c.brand, c.supplier).any { it.contains(term, ignoreCase = true) } }
        .sortedBy { if (it.isActive(today)) 0 else 1 }
}

/** «Акції»: текстові кампанії з таблиці мережі, лише ті, що діють у своєму магазині. */
@Composable
internal fun PromoList(header: @Composable () -> Unit) {
    val graph = LocalGraph.current
    val employee = LocalEmployee.current
    var campaigns by remember { mutableStateOf<List<PromoCampaign>?>(null) }
    var savedAt by remember { mutableStateOf<Long?>(null) }
    var storeCode by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var opened by remember { mutableStateOf<PromoCampaign?>(null) }
    LaunchedEffect(attempt) {
        failure = false
        try {
            storeCode = employee?.let { graph.offlineStock.ownStoreCode(it.shopId) }
            val loaded = graph.promoSheet.read()
            campaigns = loaded.value
            savedAt = loaded.savedAt
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failure = true
        }
    }
    val today = todayYmd()
    val visible = visiblePromos(campaigns.orEmpty(), storeCode, query, today)
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { header() }
        item { OfflineBanner() }
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Назва акції, ТМ або постачальник") })
        }
        savedAt?.let { at ->
            item { Text("Без мережі: таблиця акцій від ${formatDateTime(at)}.", style = MaterialTheme.typography.bodySmall) }
        }
        when {
            failure && campaigns == null -> item {
                Text("Не вдалося завантажити акції.")
                TextButton({ attempt++ }) { Text("Повторити") }
            }
            campaigns == null -> item { CircularProgressIndicator() }
            visible.isEmpty() -> item { Text(if (query.isBlank()) "Акцій для вашого магазину поки немає." else "Акцій не знайдено.") }
            else -> items(visible) { c -> PromoCard(c, today) { opened = c } }
        }
    }
    opened?.let { c ->
        AlertDialog(
            onDismissRequest = { opened = null },
            title = { Text(c.title) },
            text = {
                Text(
                    (listOfNotNull(
                        who(c).ifBlank { null },
                        dates(c).ifBlank { null }?.let { "Період: $it" },
                        c.status.ifBlank { null }?.let { "Статус: $it" },
                        if (c.limitedToStores) "Діє лише в окремих магазинах, зокрема у вашому." else null,
                    ) + c.details.map { (k, v) -> "$k: $v" }).joinToString("\n\n"),
                )
            },
            confirmButton = { TextButton({ opened = null }) { Text("Закрити") } },
        )
    }
}

private fun who(c: PromoCampaign) = listOf(c.brand, c.supplier).filter(String::isNotBlank).distinct().joinToString(" · ")
private fun dates(c: PromoCampaign) = listOf(c.startsOn, c.endsOn).filter(String::isNotBlank).joinToString(" – ")

@Composable
private fun PromoCard(c: PromoCampaign, today: Int, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(c.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            who(c).takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            c.details.firstOrNull { it.first == "Умови" }?.let { (k, v) ->
                Text("$k: $v", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(dates(c), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (c.limitedToStores) Badge("Ваш магазин", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                if (c.status.isNotBlank()) {
                    val active = c.isActive(today)
                    Badge(c.status, if (active) InStockGreen.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant,
                        if (active) InStockGreen else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Badge(text: String, background: Color, color: Color) {
    Box(Modifier.background(background, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}
