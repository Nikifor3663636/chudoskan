package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ua.chudo.shared.core.ProductDetails
import ua.chudo.shared.data.Loaded
import ua.chudo.shared.data.OfflineItem
import ua.chudo.shared.data.OfflineSnapshot
import ua.chudo.shared.data.deviceOnline
import ua.chudo.shared.formatDateTime

/** Чи є мережа: перевіряємо раз на 3 с (у браузері — navigator.onLine). */
@Composable
internal fun rememberOnline(): Boolean {
    val online by produceState(deviceOnline()) {
        while (true) {
            value = deviceOnline()
            delay(3_000)
        }
    }
    return online
}

/** Кількість без зайвих нулів: 3 → «3», 2.5 → «2,5». */
internal fun qtyText(q: Double): String =
    if (q == q.toLong().toDouble()) q.toLong().toString() else q.toString().replace('.', ',')

/** Плашка «Без мережі»: що саме зараз видно на пристрої. */
@Composable
internal fun OfflineBanner(modifier: Modifier = Modifier) {
    val graph = LocalGraph.current
    val online = rememberOnline()
    val authOffline by graph.auth.offline.collectAsStateWithLifecycle()
    val snapshot by graph.offlineStock.snapshot.collectAsStateWithLifecycle()
    if (online && !authOffline) return
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CloudOff, null, Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(offlineNote(snapshot), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

internal fun offlineNote(snapshot: OfflineSnapshot?): String =
    if (snapshot == null) "Без мережі. Залишки магазину ще не збережено на телефоні — відкрийте застосунок з інтернетом."
    else "Без мережі · залишки магазину на ${formatDateTime(snapshot.updatedAt)}, товарів: ${snapshot.rows.size}"

/** Рядок товару із залишків свого магазину. */
@Composable
internal fun OfflineItemRow(item: OfflineItem, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Inventory2, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.name.ifBlank { item.barcode }, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(ids(item), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Text(ua.chudo.shared.data.stockLabel(item.qty, ua.chudo.shared.data.StockCounts.visible, ::qtyText), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

private fun ids(item: OfflineItem) =
    ua.chudo.shared.data.cleanArticle(item.article).ifBlank { null }?.let { "Арт. $it" }.orEmpty()

/** Результати пошуку без мережі — із залишків свого магазину. */
@Composable
internal fun OfflineResults(query: String, matches: List<OfflineItem>, snapshot: OfflineSnapshot?, nav: Navigator, onRetry: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { OfflineBanner() }
        if (snapshot == null) item {
            Text("Без мережі шукати можна лише в залишках магазину, а їх ще не збережено.", Modifier.padding(vertical = 8.dp))
        } else if (matches.isEmpty()) item {
            Text("У залишках магазину «$query» не знайдено.", Modifier.padding(vertical = 8.dp))
        } else {
            item { Text("У залишках магазину: ${matches.size}", style = MaterialTheme.typography.titleMedium) }
            items(matches.take(200), key = { it.barcode }) { item -> OfflineItemRow(item) { nav.go(Screen.StockItem(item.barcode)) } }
        }
        item { TextButton(onClick = onRetry) { Text("Спробувати з мережею") } }
    }
}

/** Товар із залишків свого магазину: працює без мережі; збережена картка з сайту — якщо вже відкривали. */
@Composable
internal fun StockItemScreen(barcode: String, nav: Navigator) {
    val graph = LocalGraph.current
    val snapshot by graph.offlineStock.snapshot.collectAsStateWithLifecycle()
    val item = snapshot?.byBarcode(barcode)
    val online = rememberOnline()
    val saved by produceState<Loaded<ProductDetails>?>(null, barcode, item) {
        value = item?.let { runCatching { graph.repo.savedProductFor(it.barcode, it.article) }.getOrNull() }
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var preparing by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var printTag by remember { mutableStateOf<ua.chudo.shared.print.PriceTag?>(null) }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(item?.name?.ifBlank { null } ?: barcode, onBack = { nav.back() })
        if (item == null) {
            Text("Товару зі штрихкодом $barcode немає в залишках магазину.", Modifier.padding(20.dp))
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { OfflineBanner() }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.name.ifBlank { barcode }, style = MaterialTheme.typography.titleLarge)
                    if (ua.chudo.shared.data.cleanArticle(item.article).isNotBlank()) Text("Артикул: ${ua.chudo.shared.data.cleanArticle(item.article)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { OwnShopCard(item, snapshot) }
            // «Друкувати цінник» — одразу вікно друку, як на Android: ціна й назва з сайту, коди з 1С.
            item {
                AppButton(
                    onClick = {
                        preparing = true; note = null
                        scope.launch {
                            val site = siteKeyFor(item.barcode, item.article) { q -> optional { (graph.repo.lookup(q) as? ua.chudo.shared.data.LookupResult.Single)?.urlKey } }
                                ?.let { key -> optional { graph.repo.details(key) } }
                            val tag = ua.chudo.shared.print.TagData.merge(
                                site?.let { ua.chudo.shared.print.TagData.Site(it.name, it.article, it.price?.finalPrice, it.price?.regularPrice) },
                                ua.chudo.shared.print.TagData.OneC(item.barcode, item.name, item.code, item.article), item.barcode,
                            )
                            preparing = false
                            if (tag.price.isBlank()) note = "Немає ціни на сайті — цінник не друкується" else printTag = tag
                        }
                    },
                    modifier = Modifier.fillMaxWidth(), enabled = !preparing && online,
                ) { Text(if (preparing) "Ціна з сайту…" else "Друкувати цінник", fontSize = 17.sp) }
                note?.let { Text(it, Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.error) }
            }
            saved?.let { loaded ->
                val p = loaded.value
                if (p.images.isNotEmpty()) item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(p.images) { img ->
                            AsyncImage(img, p.name, Modifier.height(180.dp).aspectRatio(1f).clip(MaterialTheme.shapes.large).background(Color.White), contentScale = ContentScale.Fit)
                        }
                    }
                }
                item {
                    Text(
                        "Картка з сайту" + (loaded.savedAt?.let { " (збережено ${formatDateTime(it)})" } ?: ""),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(p.name, style = MaterialTheme.typography.bodyMedium)
                    p.price?.let { Text("Ціна на сайті тоді: ${qtyText(it.finalPrice)} грн", color = MaterialTheme.colorScheme.primary) }
                }
                item { TextButton(onClick = { nav.go(Screen.Product(p.urlKey, null)) }) { Text("Відкрити картку з сайту") } }
            }
            // Мережа є — шукаємо товар на сайті за артикулом або штрихкодом.
            if (saved == null && online) item {
                TextButton(onClick = { nav.go(Screen.Results(item.article.ifBlank { item.barcode })) }) {
                    Text("Товар на сайті" + (ua.chudo.shared.data.cleanArticle(item.article).ifBlank { null }?.let { " · арт. $it" } ?: ""))
                }
            }
        }
    }
    printTag?.let { t -> PrintSheet(listOf(t), onDismiss = { printTag = null }) }
}

@Composable
private fun OwnShopCard(item: OfflineItem, snapshot: OfflineSnapshot?) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("У вашому магазині", style = MaterialTheme.typography.titleMedium)
            Text(if (ua.chudo.shared.data.StockCounts.visible) "${qtyText(item.qty)} шт" else ua.chudo.shared.data.stockBig(item.qty, false, ::qtyText), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            snapshot?.let { Text("Залишки 1С на ${formatDateTime(it.updatedAt)}", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** Картка товару з сайту: «У вашому магазині: N шт» за артикулом — із залишків на пристрої. */
@Composable
internal fun OwnShopLine(article: String?) {
    val graph = LocalGraph.current
    val snapshot by graph.offlineStock.snapshot.collectAsStateWithLifecycle()
    val row = snapshot?.byArticle(article) ?: return
    Text(
        "У вашому магазині: ${ua.chudo.shared.data.stockLabel(row.qty, ua.chudo.shared.data.StockCounts.visible, ::qtyText)} · залишки на ${formatDateTime(snapshot!!.updatedAt)}",
        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
    )
}

/** Профіль: стан залишків на телефоні й ручне оновлення. */
@Composable
internal fun OfflineStockSection(shopId: String) {
    val graph = LocalGraph.current
    val snapshot by graph.offlineStock.snapshot.collectAsStateWithLifecycle()
    val online = rememberOnline()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(shopId) { graph.offlineStock.load(shopId) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Робота без інтернету", style = MaterialTheme.typography.titleMedium)
        Text(
            snapshot?.let { "На телефоні залишки магазину на ${formatDateTime(it.updatedAt)}: ${it.rows.size} товарів (збережено ${formatDateTime(it.savedAt)})." }
                ?: "Залишки магазину ще не збережено на телефоні.",
            style = MaterialTheme.typography.bodyMedium,
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (busy) CircularProgressIndicator(Modifier.size(24.dp))
        else TextButton(enabled = online, onClick = {
            busy = true; error = null
            scope.launch {
                try {
                    graph.offlineStock.download(shopId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = e.message?.takeIf { e is IllegalStateException } ?: e.uiMessage()
                } finally {
                    busy = false
                }
            }
        }) { Text(if (online) "Оновити залишки на телефоні" else "Оновлення — коли з'явиться мережа") }
        SiteCopySection(online)
    }
}

/** Повна копія сайту на пристрої: скільки товарів, коли оновлено, «Оновити зараз». */
@OptIn(kotlin.time.ExperimentalTime::class)
@Composable
private fun SiteCopySection(online: Boolean) {
    val copy = LocalGraph.current.siteCopy ?: return
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<Triple<Int, Int, Long>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { status = runCatching { copy.status() }.getOrNull() }
    Text("Копія сайту", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
    Text(
        status?.takeIf { it.first > 0 }?.let { (n, d, at) -> "$n товарів, з них $d з описом · оновлено ${formatDateTime(at)}. Без інтернету пошук, каталог і картки — по всіх товарах; фото — лише ті, що вже відкривали." }
            ?: "Ще не завантажено: перший раз — кілька десятків МБ, краще по Wi-Fi. Далі оновлюється сама.",
        style = MaterialTheme.typography.bodyMedium,
    )
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    if (busy) CircularProgressIndicator(Modifier.size(24.dp))
    else TextButton(enabled = online, onClick = {
        busy = true; error = null
        scope.launch {
            try {
                copy.sync(kotlin.time.Clock.System.now().toEpochMilliseconds())
                status = copy.status()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.uiMessage()
            } finally {
                busy = false
            }
        }
    }) { Text(if (online) "Оновити копію сайту" else "Оновлення — коли з'явиться мережа") }
}

/** Товар сайту: спершу за штрихкодом, потім за артикулом 1С — як на Android. */
internal suspend fun siteKeyFor(barcode: String, article: String, find: suspend (String) -> String?): String? =
    barcode.trim().takeIf { it.isNotEmpty() }?.let { find(it) }
        ?: article.trim().takeIf { it.isNotEmpty() }?.let { find(it) }
