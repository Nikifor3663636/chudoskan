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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import ua.chudo.shared.data.LookupResult
import ua.chudo.shared.data.cleanArticle
import ua.chudo.shared.print.PriceTag
import ua.chudo.shared.print.TagData

/** Товар у пакеті цінників (скан у режимі «Цінник» або із залишків): дані 1С. */
data class TagCandidate(val barcode: String, val name: String, val code: String, val article: String)

/** Товар списку цінників, як він лежить на пристрої. */
@Serializable
private data class SavedTag(val barcode: String, val name: String = "", val code: String = "", val article: String = "", val copies: Int = 1)

/**
 * Пакет «Друк цінників» — як на Android. Повторний скан не прибирає товар, а додає ще один цінник ([addCopy]);
 * кількість кожного товару — [copies]. Зберігається на пристрої окремо для співробітника й магазину ([attach]).
 */
class TagQueue(private val read: (String) -> String? = { null }, private val write: (String, String) -> Unit = { _, _ -> }) {
    private val json = Json { ignoreUnknownKeys = true }
    private var owner: String? = null
    private val _items = MutableStateFlow<List<TagCandidate>>(emptyList())
    val items: StateFlow<List<TagCandidate>> = _items.asStateFlow()
    private val _copies = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** Скільки цінників кожного товару (штрихкод → кількість; немає — 1). */
    val copies: StateFlow<Map<String, Int>> = _copies.asStateFlow()

    /** Чий список: [owner] — співробітник і магазин. Інший — його власний збережений список. */
    fun attach(owner: String) {
        if (owner == this.owner) return
        this.owner = owner
        val saved = runCatching { json.decodeFromString(ListSerializer(SavedTag.serializer()), read(KEY + owner) ?: "[]") }.getOrDefault(emptyList())
        _items.value = saved.map { TagCandidate(it.barcode, it.name, it.code, it.article) }
        _copies.value = saved.filter { it.copies > 1 }.associate { it.barcode to it.copies.coerceIn(1, 99) }
    }

    fun add(c: TagCandidate): Boolean {
        if (contains(c.barcode)) return false
        _items.value = _items.value + c
        save()
        return true
    }

    fun contains(barcode: String) = _items.value.any { it.barcode == barcode }

    fun count(barcode: String): Int = _copies.value[barcode] ?: 1

    /** Ще один цінник товару зі списку; товар стає останнім — у сканері він угорі, видно нову кількість. */
    fun addCopy(barcode: String) {
        val item = _items.value.firstOrNull { it.barcode == barcode } ?: return
        _items.value = _items.value.filter { it.barcode != barcode } + item
        setCopies(barcode, count(barcode) + 1)
    }

    /** Кількість цінників товару: 1…99. */
    fun setCopies(barcode: String, n: Int) {
        if (!contains(barcode)) return
        _copies.value = _copies.value + (barcode to n.coerceIn(1, 99))
        save()
    }

    fun remove(codes: Set<String>) {
        _items.value = _items.value.filterNot { it.barcode in codes }
        _copies.value = _copies.value - codes
        save()
    }

    private fun save() {
        val key = owner ?: return
        write(KEY + key, json.encodeToString(ListSerializer(SavedTag.serializer()), _items.value.map { SavedTag(it.barcode, it.name, it.code, it.article, count(it.barcode)) }))
    }

    private companion object { const val KEY = "label_queue|" }
}

/** Скільки всього цінників надрукується: товари з їхніми кількостями. */
fun labelTotal(barcodes: List<String>, copies: Map<String, Int>): Int = barcodes.sumOf { copies[it] ?: 1 }

/** «3 товари · 7 цінників» — підсумок списку на сканері. */
fun tagListTitle(barcodes: List<String>, copies: Map<String, Int>): String =
    "${barcodes.size} ${goodsWord(barcodes.size)} · ${tagsWord(labelTotal(barcodes, copies))}"

/** Підготовка цінників до друку — спільна для сканера й «Друку цінників». */
class LabelPrinter internal constructor(private val graph: AppGraph, private val scope: CoroutineScope) {
    /** «Ціни: 2 з 5…», поки готуємо. */
    var progress by mutableStateOf<String?>(null)
        private set
    var note by mutableStateOf<String?>(null)
        private set
    /** Готові цінники — відкрите вікно друку. */
    var ready by mutableStateOf<List<PriceTag>?>(null)
        private set

    fun close() { ready = null }

    fun printed(message: String) {
        graph.tags.remove(ready.orEmpty().map { it.barcode }.toSet())
        note = message
    }

    /** Ціни магазину й назви → вікно друку. Без ціни цінник не друкується: кажемо, скільки пропущено. */
    fun prepare(list: List<TagCandidate>) {
        if (list.isEmpty() || progress != null) return
        progress = "Ціни: 0 з ${list.size}…"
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
}

@Composable
fun rememberLabelPrinter(): LabelPrinter {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    return remember(graph) { LabelPrinter(graph, scope) }
}

/** Вікно друку підготовлених цінників; надруковані зникають зі списку. */
@Composable
fun LabelPrinterSheet(printer: LabelPrinter) {
    val copies by LocalGraph.current.tags.copies.collectAsState()
    printer.ready?.let { tags -> PrintSheet(tags, onDismiss = printer::close, copies = copies, onDone = printer::printed) }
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
    val checked = candidates.map { it.barcode }.filterNot { it in excluded }.toSet()

    val printer = rememberLabelPrinter()
    val progress = printer.progress
    val note = printer.note

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar("Друк цінників", onBack = { nav.back() })
        Text("Вибрані й відскановані товари", Modifier.padding(horizontal = 16.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (candidates.isEmpty()) item {
                Text("Скануйте товари в режимі «Цінник» або знайдіть у залишках.", Modifier.padding(16.dp), fontSize = 16.sp)
            } else item {
                // «Вибрати всі / Зняти всі» — як на Android.
                val all = checked.size == candidates.size
                Row(Modifier.fillMaxWidth().padding(end = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                androidx.compose.material3.TextButton(
                    onClick = { excluded = if (all) candidates.map { it.barcode }.toSet() else emptySet() },
                    enabled = progress == null, modifier = Modifier.padding(start = 4.dp),
                ) { Text(if (all) "Зняти всі" else "Вибрати всі", fontSize = 15.sp, fontWeight = FontWeight.Medium) }
                if (checked.isNotEmpty()) androidx.compose.material3.TextButton(onClick = { graph.tags.remove(checked) }, enabled = progress == null) {
                    Text("Прибрати вибрані", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = ua.chudo.shared.ui.Mine.colors.onDanger)
                }
                }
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
            onClick = { printer.prepare(candidates.filter { it.barcode in checked }) }, modifier = Modifier.fillMaxWidth().padding(16.dp),
            enabled = checked.isNotEmpty() && progress == null,
        ) { Text(batchPrintText(checked.size), fontSize = 16.sp) }
    }
    LabelPrinterSheet(printer)
}
