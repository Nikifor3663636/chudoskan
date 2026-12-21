package ua.chudo.shared.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ua.chudo.shared.data.LookupResult
import ua.chudo.shared.data.cleanArticle
import ua.chudo.shared.print.PriceTag
import ua.chudo.shared.print.TagData

/** Товар у пакеті цінників (скан у режимі «Цінник» або із залишків): дані 1С. */
data class TagCandidate(val barcode: String, val name: String, val code: String, val article: String)

/**
 * Пакет «Друк цінників» — як вибрані товари на Android. Повторний скан не прибирає товар,
 * а додає ще один цінник ([addCopy]); кількість кожного товару — [copies].
 */
class TagQueue {
    private val _items = MutableStateFlow<List<TagCandidate>>(emptyList())
    val items: StateFlow<List<TagCandidate>> = _items.asStateFlow()
    private val _copies = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** Скільки цінників кожного товару (штрихкод → кількість; немає — 1). */
    val copies: StateFlow<Map<String, Int>> = _copies.asStateFlow()

    fun add(c: TagCandidate): Boolean {
        if (_items.value.any { it.barcode == c.barcode }) return false
        _items.value = _items.value + c
        return true
    }

    fun contains(barcode: String) = _items.value.any { it.barcode == barcode }

    fun count(barcode: String): Int = _copies.value[barcode] ?: 1

    /** Ще один цінник товару, який уже в пакеті. */
    fun addCopy(barcode: String) {
        if (contains(barcode)) setCopies(barcode, count(barcode) + 1)
    }

    /** Кількість цінників товару: 1…99. */
    fun setCopies(barcode: String, n: Int) {
        _copies.value = _copies.value + (barcode to n.coerceIn(1, 99))
    }

    fun remove(codes: Set<String>) {
        _items.value = _items.value.filterNot { it.barcode in codes }
        _copies.value = _copies.value - codes
    }
}

/** «Друкувати · 3 товари» — як на Android. */
fun batchPrintText(count: Int): String {
    if (count <= 0) return "Друкувати цінники"
    val word = when {
        count % 100 in 11..14 -> "товарів"
        count % 10 == 1 -> "товар"
        count % 10 in 2..4 -> "товари"
        else -> "товарів"
    }
    return "Друкувати · $count $word"
}

/**
 * «Друк цінників» як на Android: вибрані й відскановані товари, «Знайти товар», «Друкувати · N товарів»
 * → повне вікно друку. Без ціни магазину цінник не друкується — пишемо скільки пропущено.
 */
@Composable
fun LabelBatchScreen(nav: Navigator) {
    val graph = LocalGraph.current
    val candidates by graph.tags.items.collectAsState()
    val copies by graph.tags.copies.collectAsState()
    var excluded by remember { mutableStateOf(setOf<String>()) }
    var progress by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var ready by remember { mutableStateOf<List<PriceTag>?>(null) }
    val scope = rememberCoroutineScope()
    val checked = candidates.map { it.barcode }.filterNot { it in excluded }.toSet()

    fun prepare() {
        val list = candidates.filter { it.barcode in checked }
        if (list.isEmpty()) return
        scope.launch {
            var done = 0
            progress = "Ціни: 0 з ${list.size}…"
            // Ціни магазину (роздрібна 1С) — пачкою, одним-двома запитами на весь список.
            optional { graph.stock.loadPrices(list.map { it.code }) }
            val tags = coroutineScope {
                list.chunked(4).flatMap { chunk ->
                    chunk.map { c ->
                        async {
                            val article = cleanArticle(c.article)
                            val site = siteKeyForTag(c.barcode, article) { q ->
                                optional {
                                    // Артикул і назва з 1С — як у кошику: UPCitemdb лише якщо 1С не допомогла.
                                    (graph.repo.lookup(
                                        q,
                                        articles = listOfNotNull(article.takeIf { it.isNotEmpty() }),
                                        names = listOfNotNull(c.name.takeIf { it.isNotBlank() }),
                                    ) as? LookupResult.Single)?.urlKey
                                }
                            }?.let { key -> optional { graph.repo.details(key) } }
                            TagData.merge(
                                site?.let { TagData.Site(it.name, it.article, it.price?.finalPrice, it.price?.regularPrice) },
                                TagData.OneC(c.barcode, c.name, c.code, c.article), c.barcode,
                                storePrice = c.code.trim().ifEmpty { null }?.let { code -> optional { graph.stock.storePrice(code) } },
                            ).also { done++; progress = "Ціни: $done з ${list.size}…" }
                        }
                    }.awaitAll()
                }
            }
            progress = null
            val ok = tags.filter { it.price.isNotBlank() }
            val missing = tags.size - ok.size
            note = if (missing > 0) "Без ціни магазину: $missing — їх пропущено (без ціни цінник не друкується)." else null
            if (ok.isNotEmpty()) ready = ok
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar("Друк цінників", onBack = { nav.back() })
        Text("Вибрані й відскановані товари", Modifier.padding(horizontal = 16.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (candidates.isEmpty()) item {
                Text("Скануйте товари в режимі «Цінник» або знайдіть у залишках.", Modifier.padding(16.dp), fontSize = 16.sp)
            } else item {
                // «Вибрати всі / Зняти всі» — як на Android.
                val all = checked.size == candidates.size
                androidx.compose.material3.TextButton(
                    onClick = { excluded = if (all) candidates.map { it.barcode }.toSet() else emptySet() },
                    enabled = progress == null, modifier = Modifier.padding(start = 4.dp),
                ) { Text(if (all) "Зняти всі" else "Вибрати всі", fontSize = 15.sp, fontWeight = FontWeight.Medium) }
                HorizontalDivider()
            }
            items(candidates, key = { it.barcode }) { c ->
                val on = c.barcode in checked
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = progress == null) {
                        excluded = if (on) excluded + c.barcode else excluded - c.barcode
                    }.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(on, null)
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Text(c.name.ifBlank { c.barcode }, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOf(cleanArticle(c.article), c.barcode).filter(String::isNotBlank).joinToString(" · "), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // «- 2 +»: скільки цінників цього товару.
                    if (on) {
                        val n = copies[c.barcode] ?: 1
                        androidx.compose.material3.TextButton(onClick = { graph.tags.setCopies(c.barcode, n - 1) }, enabled = progress == null && n > 1) { Text("-", fontSize = 20.sp) }
                        Text("$n шт", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        androidx.compose.material3.TextButton(onClick = { graph.tags.setCopies(c.barcode, n + 1) }, enabled = progress == null && n < 99) { Text("+", fontSize = 20.sp) }
                    }
                }
                HorizontalDivider()
            }
            item {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppOutlinedButton(onClick = { nav.tab(MainTab.STOCK) }, modifier = Modifier.fillMaxWidth(), enabled = progress == null) { Text("Знайти товар") }
                    (progress ?: note)?.let { Text(it, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        AppButton(
            onClick = ::prepare, modifier = Modifier.fillMaxWidth().padding(16.dp),
            enabled = checked.isNotEmpty() && progress == null,
        ) { Text(batchPrintText(checked.size), fontSize = 16.sp) }
    }
    ready?.let { tags ->
        PrintSheet(tags, onDismiss = { ready = null }, copies = copies, onDone = { graph.tags.remove(tags.map { it.barcode }.toSet()) })
    }
}
