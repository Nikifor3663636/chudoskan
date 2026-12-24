package ua.chudo.shared.ui

import ua.chudo.shared.NativeCover
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.data.PromoCampaign
import ua.chudo.shared.formatDateTime
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_badge_percent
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

/** «Акції»: текстові кампанії з таблиці мережі, лише ті, що діють у своєму магазині (вигляд — як на Android). */
@Composable
internal fun PromoList(nav: Navigator) {
    val graph = LocalGraph.current
    val employee = LocalEmployee.current
    val m = Mine.colors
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
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp)) {
                MineSearchField(query, { query = it }, "Назва акції, ТМ або постачальник", onSubmit = {})
            }
        }
        item { OfflineBanner(Modifier.padding(horizontal = 16.dp)) }
        savedAt?.let { at ->
            item { Text("Без мережі: таблиця акцій від ${formatDateTime(at)}.", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), fontSize = 13.sp, color = m.textTertiary) }
        }
        when {
            failure && campaigns == null -> item {
                HighlightState("Не вдалося завантажити акції.") { TextButton({ attempt++ }) { Text("Оновити") } }
            }
            campaigns == null -> item { HighlightLoading() }
            visible.isEmpty() -> item { HighlightState(if (query.isBlank()) "Активних акцій поки немає." else "Акцій не знайдено.") }
            else -> items(visible) { c -> PromoCard(c, today, Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { opened = c } }
        }
    }
    opened?.let { c ->
        val goods = remember(c, campaigns) { ua.chudo.shared.data.PromoGoods.of(c, campaigns.orEmpty()) }
        NativeCover { AlertDialog(
            onDismissRequest = { opened = null },
            title = { Text(c.title) },
            text = {
                val labels = listOf("ТМ" to c.brand, "Постачальник" to c.supplier, "Початок" to c.startsOn, "Кінець" to c.endsOn, "Статус" to c.status)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items((labels + c.details).filter { it.second.isNotBlank() }) { (label, value) -> Text("$label · $value") }
                    if (c.limitedToStores) item { Text("Діє лише в окремих магазинах, зокрема у вашому.") }
                }
            },
            confirmButton = {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    goods?.let { g ->
                        Text(
                            if (g.saleOnly) "Добираємо за ТМ і знижкою на сайті" else "Усі товари цих ТМ на сайті",
                            Modifier.padding(bottom = 8.dp), fontSize = 13.sp, color = Mine.colors.textSecondary,
                        )
                        ProtoButton("Товари акції", { opened = null; nav.go(Screen.CatalogProducts(c.title, g.path)) })
                    }
                    TextButton({ opened = null }) { Text("Закрити") }
                }
            },
        ) }
    }
}

/** Акція — текстова картка: значок, назва, ТМ / постачальник, перші умови, дати й статус (як PromoCampaignRow на Android). */
@Composable
private fun PromoCard(c: PromoCampaign, today: Int, modifier: Modifier, onClick: () -> Unit) {
    val m = Mine.colors
    val dates = listOf(c.startsOn, c.endsOn).filter(String::isNotBlank).joinToString(" – ")
    val who = listOf(c.brand, c.supplier).filter(String::isNotBlank).distinct().joinToString(" · ")
    Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = m.card, contentColor = m.text) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.size(40.dp).background(m.danger, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                    Icon(painterResource(Res.drawable.ic_redesign_badge_percent), null, Modifier.size(22.dp), tint = m.onDanger)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(c.title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (who.isNotBlank()) Text(who, fontSize = 14.sp, color = m.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            c.details.filter { it.second.isNotBlank() }.take(2).forEach { (label, value) ->
                Text("$label: $value", fontSize = 14.sp, lineHeight = 20.sp, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (dates.isNotBlank()) Text(dates, Modifier.weight(1f), fontSize = 13.sp, color = m.textTertiary) else Box(Modifier.weight(1f))
                if (c.limitedToStores) HighlightBadge("Ваш магазин", m.accentTone, m.link)
                if (c.status.isNotBlank()) {
                    val active = c.isActive(today)
                    HighlightBadge(c.status, if (active) m.successTint else m.surface, if (active) m.success else m.textSecondary)
                }
            }
        }
    }
}
