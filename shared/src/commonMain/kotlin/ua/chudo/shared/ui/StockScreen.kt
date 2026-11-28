package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.data.StockRows
import ua.chudo.shared.data.StockSearch
import ua.chudo.shared.data.StoreDoc
import ua.chudo.shared.data.StoreLine
import ua.chudo.shared.data.cleanArticle
import ua.chudo.shared.data.stockLevel

/**
 * «Залишки»: свій магазин — зі знімка на телефоні (працює й без мережі), з пошуком і фото з сайту.
 * Інші магазини бачать лише адмін мережі й адмін залишків (вибір чипами).
 */
@Composable
fun StockScreen(employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    val snapshot by graph.offlineStock.snapshot.collectAsStateWithLifecycle()
    val online = rememberOnline()
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(employee.shopId) { graph.offlineStock.load(employee.shopId) }

    val ownCode by produceState<String?>(snapshot?.storeCode, employee.shopId, online) {
        if (online && graph.stock.available) optional { graph.stock.storeCode(employee.shopId) }?.let { value = it }
    }
    val stores by produceState<Map<String, StoreDoc>>(emptyMap(), online) {
        if (online && graph.stock.available) value = optional { graph.stock.stores() }.orEmpty()
    }
    val choices = StockSearch.visibleStores(stores, ownCode, employee.seesAllStores)
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val code = picked?.takeIf { p -> choices.any { it.first == p } } ?: ownCode
    val own = code == null || code == ownCode

    // Чужий магазин — запитом до бази (лише онлайн); свій — зі знімка.
    val other by produceState<List<StoreLine>?>(null, code, own, online) {
        value = null
        if (!own && code != null && online) value = optional { graph.stock.storeItems(code, 200) }?.map { StoreLine.of(it) }.orEmpty()
    }
    val lines: List<StoreLine>? = if (own) snapshot?.let { s -> StockRows.own(s.rows) } else other
    val shown = lines?.let { StockRows.filter(it, query) }

    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item { TopBar("Залишки", onBack = { nav.back() }) }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val name = choices.firstOrNull { it.first == code }?.second?.name?.ifBlank { null }
                Text(if (own) employee.shop.ifBlank { name ?: "Ваш магазин" } else name ?: "ЧО $code", style = MaterialTheme.typography.titleLarge)
                val note = when {
                    !online -> offlineNote(snapshot)
                    own && snapshot != null -> "Залишки з 1С на ${ua.chudo.shared.formatDateTime(snapshot!!.updatedAt)}"
                    else -> null
                }
                note?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        if (choices.size > 1) item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                choices.forEach { (c, doc) ->
                    FilterChip(
                        selected = c == code, onClick = { picked = c },
                        label = { Text(if (c == ownCode) "Мій · ЧО $c" else "ЧО $c" + doc.city.trim().ifEmpty { null }?.let { " · $it" }.orEmpty(), fontSize = 15.sp) },
                        modifier = Modifier.height(40.dp),
                    )
                }
            }
        }
        item {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), singleLine = true,
                placeholder = { Text("Артикул, штрихкод або назва") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Очистити") } },
                shape = RoundedCornerShape(28.dp),
            )
        }
        when {
            code == null && online && stores.isNotEmpty() -> item {
                Message("Ваш магазин ще не прив'язано до складу 1С. Зверніться до адміна мережі.")
            }
            shown == null -> item {
                if (own && !online) Message(offlineNote(null))
                else LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
            }
            shown.isEmpty() -> item { Message(if (query.isBlank()) "У магазині товарів із залишком немає." else "«${query.trim()}» у залишках магазину не знайдено.") }
            else -> {
                item {
                    Text(
                        "Товарів: ${shown.size}" + if (shown.size > StockRows.PAGE) " — показано перші ${StockRows.PAGE}" else "",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(shown.take(StockRows.PAGE), key = { it.barcode }) { line ->
                    StockLineRow(line, online) {
                        nav.go(if (online) Screen.ScanResult(line.barcode) else Screen.StockItem(line.barcode))
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) {
    Text(text, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Рядок товару: фото з сайту (лише онлайн), назва, артикул і кількість кольоровою «пігулкою». */
@Composable
private fun StockLineRow(line: StoreLine, online: Boolean, onClick: () -> Unit) {
    val graph = LocalGraph.current
    val image by produceState(graph.images.cached(line.barcode), line.barcode, online) {
        if (online) value = graph.images.image(line.barcode, line.article)
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Color.White), contentAlignment = Alignment.Center) {
            if (image != null) AsyncImage(image, null, Modifier.size(56.dp), contentScale = ContentScale.Fit)
            else Icon(Icons.Rounded.Inventory2, null, tint = OutOfStockGrey)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(line.name.ifBlank { line.barcode }, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(cleanArticle(line.article).ifBlank { null }?.let { "Арт. $it" }, line.code.ifBlank { null }).joinToString(" · ").ifEmpty { line.barcode },
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        val (tone, ink) = stockTone(stockLevel(line.qty))
        Box(Modifier.height(32.dp).background(tone, RoundedCornerShape(50)).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text("${ua.chudo.shared.data.qtyText(line.qty)} шт", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ink)
        }
    }
}
