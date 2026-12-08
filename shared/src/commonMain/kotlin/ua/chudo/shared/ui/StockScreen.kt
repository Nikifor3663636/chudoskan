package ua.chudo.shared.ui

import ua.chudo.shared.keyboardTarget
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import ua.chudo.shared.res.ic_redesign_search
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.data.NetAvailability
import ua.chudo.shared.data.StockInfo
import ua.chudo.shared.data.StockRows
import ua.chudo.shared.data.StockSearch
import ua.chudo.shared.data.StoreDoc
import ua.chudo.shared.data.StoreLine
import androidx.compose.runtime.collectAsState
import ua.chudo.shared.data.cleanArticle
import ua.chudo.shared.data.groupThousands
import ua.chudo.shared.openUrl
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_chevron_right
import ua.chudo.shared.res.ic_redesign_database
import ua.chudo.shared.res.ic_redesign_file_spreadsheet
import ua.chudo.shared.res.ic_redesign_package
import ua.chudo.shared.res.ic_redesign_x

// «Залишки» — 1:1 з Android 3.3.28 (ui/stock/StockScreen.kt, StockOverview.kt).

/** Результат пошуку на вкладці «Залишки». */
private sealed interface StockFind {
    data object Loading : StockFind
    /** Кілька товарів (той самий артикул у різних кодів 1С); [extra] — з довідника 1С, на складах зараз немає. */
    data class Pick(val items: List<NetAvailability>, val extra: List<ua.chudo.shared.data.NomenclatureRow> = emptyList()) : StockFind
    data class Offline(val lines: List<StoreLine>) : StockFind
    data class NotFound(val query: String) : StockFind
    /** У залишках мережі немає, але товар є в довіднику 1С (на жодному складі зараз немає). */
    data class InNomenclature(val query: String, val items: List<ua.chudo.shared.data.NomenclatureRow>) : StockFind
}

/**
 * «Залишки»: коли оновлено, пошук, «Залишки по магазинах» (свій — завжди; інші — адміну мережі й адміну залишків),
 * «Для адміна залишків». Свій магазин — зі знімка на телефоні (працює й без мережі).
 */
@Composable
fun StockScreen(employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    val m = Mine.colors
    val snapshot by graph.offlineStock.snapshot.collectAsStateWithLifecycle()
    val online = rememberOnline()
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var find by androidx.compose.runtime.remember { mutableStateOf<StockFind?>(null) }
    LaunchedEffect(employee.shopId) { graph.offlineStock.load(employee.shopId) }

    val info by produceState<StockInfo?>(null, online) {
        if (online && graph.stock.available) value = optional { graph.stock.info() }
    }
    val ownCode by produceState<String?>(snapshot?.storeCode, employee.shopId, online) {
        if (online && graph.stock.available) optional { graph.stock.storeCode(employee.shopId) }?.let { value = it }
    }
    val stores by produceState<Map<String, StoreDoc>>(emptyMap(), online) {
        if (online && graph.stock.available) value = optional { graph.stock.stores() }.orEmpty()
    }
    val order = StockSearch.visibleStores(stores, ownCode, employee.seesAllStores)
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val code = picked?.takeIf { p -> order.any { it.first == p } } ?: ownCode
    val own = code == null || code == ownCode
    // Свій магазин — одразу зі знімка на телефоні (застосунок сам оновлює його, коли в базі новий звіт 1С): без запитів і очікування.
    // Інший магазин (або знімка ще немає) — з бази сторінками.
    val fromSnapshot = own && code != null && snapshot?.storeCode == code
    var loaded by androidx.compose.runtime.remember(code) { mutableStateOf(0) }
    val fresh by produceState<StoreList>(code?.let { graph.stock.cachedStoreLines(it) }?.let { StoreList.Ready(it) } ?: StoreList.Loading, code, online, fromSnapshot) {
        if (fromSnapshot) return@produceState
        code?.let { graph.stock.cachedStoreLines(it) }?.let { value = StoreList.Ready(it); return@produceState }
        value = StoreList.Loading
        loaded = 0
        if (code == null || !online || !graph.stock.available) return@produceState
        value = try {
            StoreList.Ready(graph.stock.allStoreLines(code) { loaded = it })
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Усі сторінки не вдалося — хоча б 1000 найбільших залишків іншою функцією; і це ні — показуємо причину.
            optional { graph.stock.storeItems(code, 1000) }?.map { StoreLine.of(it) }?.let { StoreList.Ready(StockRows.sorted(it)) }
                ?: StoreList.Failed(e.message?.take(160).orEmpty())
        }
    }
    val ownSnapshot = if (own) snapshot?.ownLines else null
    val lines: List<StoreLine>? = if (fromSnapshot) ownSnapshot else (fresh as? StoreList.Ready)?.lines ?: ownSnapshot
    val lineCodes = androidx.compose.runtime.remember(lines) { lines?.map { it.barcode }.orEmpty() }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Ціни магазину для видимої частини списку — пачкою (рядки лише читають готові), далі — по ходу прокрутки.
    LaunchedEffect(lines, online) {
        val l = lines ?: return@LaunchedEffect
        if (!online || !graph.stock.available) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { listState.firstVisibleItemIndex / PRICE_WINDOW }.collect { page ->
            optional { graph.stock.loadPrices(priceWindow(l, page).map { it.code }) }
        }
    }

    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        keyboard?.hide()
        if (!online || !graph.stock.available) {
            find = StockFind.Offline(StockRows.filter(snapshot?.ownLines.orEmpty(), q))
            return
        }
        find = StockFind.Loading
        scope.launch {
            val found = optional { graph.stock.search(employee.shopId, q) }.orEmpty()
            // Той самий артикул буває в кількох товарів (різні коди BOC): показуємо всі, а не один із них.
            val extra = if (found.isEmpty()) emptyList()
            else ua.chudo.shared.data.StockSearch.missingFromStock(found, optional { graph.stock.nomenclature(q) }.orEmpty())
            find = when {
                found.size == 1 && extra.isEmpty() -> { nav.go(Screen.ScanResult(found.first().barcode)); null }
                found.isNotEmpty() -> StockFind.Pick(found, extra)
                // У залишках немає — довідник номенклатури 1С (код, штрихкод, артикул), далі сайт.
                else -> optional { graph.stock.nomenclature(q) }.orEmpty().takeIf { it.isNotEmpty() }
                    ?.let { StockFind.InNomenclature(q, it) } ?: run { nav.go(Screen.Results(q)); null }
            }
        }
    }
    /** [list] — штрихкоди того списку, звідки відкрили: на картці свайп до сусіднього. */
    fun open(barcode: String, list: List<String> = emptyList()) {
        StockBrowse.codes = list
        nav.go(if (online) Screen.ScanResult(barcode) else Screen.StockItem(barcode))
    }
    // Код зі сканера («Скан» на цій вкладці) — одразу шукаємо, як на Android.
    LaunchedEffect(nav.stockCode) {
        nav.stockCode?.let { code -> nav.stockCode = null; query = code; search() }
    }

    // Пошук: ціни всіх знайдених одним запитом.
    LaunchedEffect(find, online) {
        val codes = when (val f = find) {
            is StockFind.Pick -> f.items.map { it.item.code }
            is StockFind.Offline -> f.lines.take(StockRows.PAGE).map { it.code }
            else -> return@LaunchedEffect
        }
        if (online && graph.stock.available) optional { graph.stock.loadPrices(codes) }
    }

    // Вкладки як у прототипі: «Магазин · Акції · Новинки · Закінчуються»; позначені товари — у пакет цінників.
    val tabs = stockTabs(ua.chudo.shared.data.StockCounts.visible)
    var tab by rememberSaveable { mutableStateOf(StockTab.STORE) }
    if (tab !in tabs) tab = StockTab.STORE
    val tagItems by graph.tags.items.collectAsState()
    val tagged = tagItems.map { it.barcode }.toSet()
    var checking by androidx.compose.runtime.remember { mutableStateOf(setOf<String>()) }
    val highlights by produceState<List<ua.chudo.shared.auth.ProductHighlight>?>(null, tab, online) {
        val kind = tab.highlight ?: return@produceState
        value = optional { graph.auth.highlightPage(kind, "", 0) } ?: emptyList()
    }
    fun toggleLine(line: StoreLine) {
        if (graph.tags.contains(line.barcode)) graph.tags.remove(setOf(line.barcode))
        else graph.tags.add(TagCandidate(line.barcode, line.name, line.code, line.article))
    }
    /** Новинка / акція: дані 1С (код для ціни магазину) — зі залишків за штрихкодом. */
    fun toggleHighlight(h: ua.chudo.shared.auth.ProductHighlight) {
        val bc = h.barcode
        if (bc.isBlank() || bc in checking) return
        if (graph.tags.contains(bc)) { graph.tags.remove(setOf(bc)); return }
        checking = checking + bc
        scope.launch {
            val av = if (online && graph.stock.available) optional { graph.stock.byBarcode(employee.shopId, bc) } else null
            graph.tags.add(av?.let { TagCandidate(it.barcode, it.item.name, it.item.code, it.item.article) } ?: TagCandidate(bc, h.name, "", h.article))
            checking = checking - bc
        }
    }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding(), state = listState, contentPadding = PaddingValues(bottom = if (tagged.isNotEmpty()) 110.dp else 32.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)) {
                Text("Залишки", fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp, color = m.text)
                if (!online && employee.shop.isNotBlank()) Text(employee.shop, Modifier.padding(top = 2.dp), fontSize = 15.sp, color = m.textSecondary)
            }
        }
        item {
            if (!online) {
                Text(offlineNote(snapshot), Modifier.padding(horizontal = 16.dp), fontSize = 14.sp, color = m.warningText)
            } else StockBanner(info, employee.shop, Modifier.padding(horizontal = 16.dp))
        }
        item {
            Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                MineSearchField(query, { query = it; if (it.isEmpty()) find = null }, "Артикул, штрихкод або назва", ::search)
            }
        }
        when (val f = find) {
            null -> {
                item {
                    StockTabsBar(tab, tabs, { t ->
                        tab = t
                        // «Закінчуються» — товари свого магазину.
                        if (t == StockTab.LOW) picked = null
                    }, Modifier.padding(top = 14.dp))
                }
                if (tab.highlight != null) {
                    val list = highlights
                    item { StockPickHeader(!list.isNullOrEmpty() && list.all { it.barcode in tagged }, !list.isNullOrEmpty()) {
                        val l = list.orEmpty().filter { it.barcode.isNotBlank() }
                        if (l.all { it.barcode in tagged }) graph.tags.remove(l.map { it.barcode }.toSet()) else l.filter { it.barcode !in tagged }.forEach(::toggleHighlight)
                    } }
                    when {
                        list == null -> item { StockListMessage("", loading = true) }
                        list.isEmpty() -> item { StockListMessage(if (tab == StockTab.PROMO) "Акційні товари ще не опубліковано." else "Активних новинок поки немає.") }
                        else -> itemsIndexed(list, key = { i, it -> "hl-${tab.name}-$i-${it.barcode}" }) { i, h ->
                            GroupItem(i, list.size) {
                                StockProductRow(h.barcode, h.name, h.article, "", null, online, divider = false,
                                    check = { StockCheck(h.barcode in tagged, h.barcode in checking) { toggleHighlight(h) } }) {
                                    if (h.barcode.isNotBlank()) open(h.barcode, list.map { it.barcode })
                                }
                            }
                        }
                    }
                    return@LazyColumn
                }
                if (tab == StockTab.LOW) {
                    val low = if (own) lines?.let(::lowStock) else null
                    item { StockPickHeader(!low.isNullOrEmpty() && low.all { it.barcode in tagged }, !low.isNullOrEmpty()) {
                        val l = low.orEmpty()
                        if (l.all { it.barcode in tagged }) graph.tags.remove(l.map { it.barcode }.toSet()) else l.filter { it.barcode !in tagged }.forEach(::toggleLine)
                    } }
                    when {
                        low == null -> item { StockListMessage(storeLoadingText(loaded), loading = online) }
                        low.isEmpty() -> item { StockListMessage("Товарів, що закінчуються, немає.") }
                        else -> itemsIndexed(low, key = { _, it -> "low-${it.barcode}" }) { i, line ->
                            GroupItem(i, low.size) {
                                StockProductRow(line.barcode, line.name, line.article, line.code, line.qty, online, divider = false,
                                    check = { StockCheck(line.barcode in tagged, false) { toggleLine(line) } }) { open(line.barcode, low.map { it.barcode }) }
                            }
                        }
                    }
                    return@LazyColumn
                }
                item { StockSection("Залишки по магазинах") }
                if (order.isEmpty() && code == null) item {
                    StockListMessage(
                        if (stores.isNotEmpty() && !employee.seesAllStores) "Ваш магазин ще не прив'язано до складу. Зверніться до адміна мережі."
                        else if (online && graph.stock.available && stores.isEmpty() && info == null) "" else "Залишки мережі ще не завантажували.",
                        loading = online && graph.stock.available && stores.isEmpty() && info == null,
                    )
                } else {
                    if (order.size > 1) item { StoreChips(order, ownCode, code) { picked = it } }
                    item {
                        val name = order.firstOrNull { it.first == code }?.second?.name?.ifBlank { null }
                        Column(Modifier.fillMaxWidth().padding(start = 32.dp, end = 16.dp, bottom = 6.dp)) {
                            Text(name ?: code?.let { "ЧО $it" } ?: employee.shop, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = m.text, maxLines = 2)
                        }
                    }
                    when {
                        lines == null -> item {
                            when {
                                own && !online -> StockListMessage(offlineNote(null))
                                !online -> StockListMessage("Без інтернету видно лише свій магазин.")
                                fresh is StoreList.Failed -> StockListMessage(storeFailedText((fresh as StoreList.Failed).reason))
                                else -> StockListMessage(storeLoadingText(loaded), loading = true)
                            }
                        }
                        lines.isEmpty() -> item { StockListMessage("У цьому магазині товарів із залишком немає.") }
                        else -> {
                            if (!fromSnapshot && fresh == StoreList.Loading && online) item { StockListMessage(storeLoadingText(loaded), loading = true) }
                            val codes = lineCodes
                            itemsIndexed(lines, key = { _, it -> "store-$code-${it.barcode}" }) { i, line ->
                                GroupItem(i, lines.size) {
                                    StockProductRow(line.barcode, line.name, line.article, line.code, line.qty, online, divider = false,
                                        check = { StockCheck(line.barcode in tagged, false) { toggleLine(line) } }) { open(line.barcode, codes) }
                                }
                            }
                        }
                    }
                }
            }
            else -> item {
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (f !is StockFind.Loading) StockBackRow { find = null; query = "" }
                    when (f) {
                        StockFind.Loading -> Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = m.accent)
                            Spacer(Modifier.height(16.dp))
                            Text("Перевіряємо залишки…", fontSize = 15.sp, color = m.textSecondary)
                        }
                        is StockFind.NotFound -> MessageState(Icons.Rounded.SearchOff, "Не знайшли «${f.query}»", "Ні на сайті, ні у вивантаженні твого магазину.")
                        is StockFind.InNomenclature -> {
                            Text("Зараз немає на жодному складі мережі", Modifier.padding(horizontal = 4.dp), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = m.textSecondary)
                            f.items.forEach { r -> NomenclatureCard(r) { nav.go(Screen.Results(ua.chudo.shared.data.NomenclatureSearch.siteQuery(r))) } }
                        }
                        is StockFind.Pick -> {
                            Text("Обери товар", Modifier.padding(horizontal = 4.dp), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = m.textSecondary)
                            StockCardList(f.items) { av, last ->
                                StockProductRow(
                                    av.barcode, av.item.name, av.item.article, av.item.code, av.own, online, divider = !last,
                                    ids = netIds(av.item.code, cleanArticle(av.item.article), av.barcode),
                                ) { open(av.barcode, f.items.map { it.barcode }) }
                            }
                            if (f.extra.isNotEmpty()) {
                                Text("Зараз немає на жодному складі мережі", Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = m.textSecondary)
                                f.extra.forEach { r -> NomenclatureCard(r) { nav.go(Screen.Results(ua.chudo.shared.data.NomenclatureSearch.siteQuery(r))) } }
                            }
                        }
                        is StockFind.Offline -> if (f.lines.isEmpty()) {
                            MessageState(Icons.Rounded.SearchOff, "Не знайшли «${query.trim()}»", "У залишках магазину на телефоні такого товару немає.")
                        } else StockCardList(f.lines.take(StockRows.PAGE)) { line, last ->
                            StockProductRow(line.barcode, line.name, line.article, line.code, line.qty, online, divider = !last) {
                                open(line.barcode, f.lines.map { it.barcode })
                            }
                        }
                    }
                }
            }
        }
        if (employee.stockAdmin || employee.superAdmin) {
            item { StockSection("Для адміна залишків") }
            item {
                StockLinkRow(Res.drawable.ic_redesign_file_spreadsheet, "Завантажити звіт 1С", "«Ведомость по партиям», .xlsx") { openUrl(ADMIN_URL) }
            }
        }
    }
    if (tagged.isNotEmpty() && find == null) StockPrintBar(tagged.size, { nav.go(Screen.Labels) }, Modifier.align(Alignment.BottomCenter))
    }
}

/** Товар із довідника 1С (на складах немає): назва, артикул, «Шукати на сайті». */
@Composable
private fun NomenclatureCard(r: ua.chudo.shared.data.NomenclatureRow, onClick: () -> Unit) {
    val m = Mine.colors
    Surface(Modifier.fillMaxWidth().clickable(onClick = onClick), shape = Mine.cardShape, color = m.card, contentColor = m.text, border = BorderStroke(1.dp, m.line)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                Text(ua.chudo.shared.data.NomenclatureSearch.ids(r), fontSize = 14.sp, color = m.textSecondary)
                Text("Шукати на сайті", Modifier.padding(top = 6.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = m.accent)
            }
            StorePriceTag(r.code, Modifier.padding(start = 12.dp))
        }
    }
}

/** Список товарів магазину з бази. */
private sealed interface StoreList {
    data object Loading : StoreList
    data class Failed(val reason: String) : StoreList
    data class Ready(val lines: List<StoreLine>) : StoreList
}

/** Помилка списку магазину з причиною (код відповіді бази), щоб було видно, що саме не так. */
fun storeFailedText(reason: String): String =
    "Не вдалося завантажити товари магазину. Перевірте інтернет і відкрийте вкладку ще раз." +
        reason.trim().ifEmpty { null }?.let { "\nПричина: $it" }.orEmpty()

/** «Завантажуємо товари магазину… 3 000». */
fun storeLoadingText(loaded: Int): String =
    "Завантажуємо товари магазину…" + if (loaded > 0) " ${groupThousands(loaded)}" else ""

/** «Код BOC022446 · Арт. 39217 · 4823077601234». */
private fun netIds(code: String, article: String, barcode: String) =
    article.ifBlank { null }?.let { "Арт. $it" } ?: ""

/** Стан складу як у прототипі: зелена крапка, свій магазин жирним, «Оновлено 01.12» — без часу й кількостей (рішення власника 04.12). */
@Composable
private fun StockBanner(info: StockInfo?, shop: String, modifier: Modifier = Modifier) {
    val graph = LocalGraph.current
    val m = Mine.colors
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(m.card).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(if (info?.updatedAt != null) m.success else m.outline, CircleShape))
        Column(Modifier.weight(1f)) {
            if (shop.isNotBlank()) Text(shop, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, color = m.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(graph.stock.updatedTitle(info?.updatedAt), fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary)
        }
    }
}

/** Поле пошуку-пігулка 52 dp на білому, як рядок пошуку на головній. */
@Composable
internal fun MineSearchField(value: String, onChange: (String) -> Unit, placeholder: String, onSubmit: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().height(52.dp).clip(Mine.pillShape).background(m.card).border(1.dp, m.line, Mine.pillShape).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(Res.drawable.ic_redesign_search), null, Modifier.size(20.dp), tint = m.textSecondary)
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(fontSize = 17.sp, color = typedColor(m.text)),
            cursorBrush = SolidColor(m.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
            modifier = Modifier.weight(1f).typing(value, onChange, ImeAction.Search, onSubmit, m.text, m.accent, fontSize = 17f),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(placeholder, fontSize = 17.sp, color = m.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                inner()
            },
        )
        if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) {
            Icon(painterResource(Res.drawable.ic_redesign_x), "Очистити", Modifier.size(18.dp), tint = m.textTertiary)
        }
    }
}

/** Магазини мережі великими пігулками: свій — «Мій · ЧО 22». Гортаються вбік. */
@Composable
private fun StoreChips(stores: List<Pair<String, StoreDoc>>, own: String?, selected: String?, onPick: (String) -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        stores.forEach { (code, store) ->
            val active = code == selected
            Surface(
                Modifier.height(48.dp).selectable(active, role = Role.Tab, onClick = { onPick(code) }),
                shape = RoundedCornerShape(24.dp), color = if (active) m.accentTone else m.card,
                border = if (active) null else BorderStroke(1.dp, m.outline),
            ) {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.Center) {
                    Text((if (code == own) "Мій · " else "") + "ЧО $code", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (active) m.link else m.text, maxLines = 1)
                    if (store.city.isNotBlank()) Text(store.city, fontSize = 12.sp, color = m.textTertiary, maxLines = 1)
                }
            }
        }
    }
}

/** Скільки рядків «Залишків» на одну пачку цін (прокрутка на [PRICE_WINDOW] рядків — наступна пачка). */
internal const val PRICE_WINDOW = 40

/** Рядки, для яких потрібні ціни, коли перший видимий — у пачці [page]: з запасом назад і вперед. */
internal fun <T> priceWindow(lines: List<T>, page: Int): List<T> {
    // Індекс видимого рядка рахує й заголовки над списком — наприкінці не виходимо за останні рядки.
    val from = (page * PRICE_WINDOW - PRICE_WINDOW / 2).coerceIn(0, (lines.size - PRICE_WINDOW).coerceAtLeast(0))
    return lines.subList(from, (from + PRICE_WINDOW * 2).coerceAtMost(lines.size))
}

/** Знайдені товари однією заокругленою карткою з рядками (як список товарів у пошуку сайту). */
@Composable
private fun <T> StockCardList(items: List<T>, row: @Composable (T, Boolean) -> Unit) {
    val m = Mine.colors
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = m.card, contentColor = m.text) {
        Column { items.forEachIndexed { i, item -> row(item, i == items.lastIndex) } }
    }
}

/**
 * Товар у «Залишках» і в пошуку по залишках — як картка товару в пошуку сайту: фото, назва, артикул
 * (або коди), праворуч ціна магазину й кольорова пігулка залишку свого магазину.
 */
@Composable
internal fun StockProductRow(
    barcode: String, name: String, article: String, code: String, qty: Double?, online: Boolean,
    divider: Boolean = true, ids: String? = null,
    /** Позначка для пакета цінників (вкладки «Залишків»); `null` — без неї. */
    check: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val graph = LocalGraph.current
    val m = Mine.colors
    val image by produceState(graph.images.cached(barcode), barcode, online) {
        // Копія сайту на пристрої дає фото й без інтернету; пошук на сайті — лише онлайн.
        graph.images.image(barcode, article, name, code, remote = online)?.let { value = it }
    }
    // Ціну рядок лише читає: список підвантажує ціни пачками (loadPrices), а не запит на кожен рядок.
    val prices by graph.stock.prices.collectAsStateWithLifecycle()
    val priceKey = ua.chudo.shared.data.StorePrices.key(code)
    val price = prices[priceKey]
    // У файлі цін магазину товару немає (чи ціни магазину не дізнатись) — ціна на сайті.
    // Пачка цін не прийшла за кілька секунд (немає мережі, помилка бази) — не лишаємо рядок без ціни.
    val waited by produceState(false, priceKey) { kotlinx.coroutines.delay(STORE_PRICE_WAIT_MS); value = true }
    val noStorePrice = needsSitePrice(price, priceKey in prices, online, graph.stock.available, waited)
    val sitePrice by produceState<Double?>(null, code, article, barcode, noStorePrice) {
        value = if (noStorePrice) sitePriceFor(graph, code, article, online, barcode) else null
    }
    Row(
        Modifier.fillMaxWidth().background(m.card).clickable(onClick = onClick).heightIn(min = 68.dp).padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        check?.invoke()
        val shape = RoundedCornerShape(10.dp)
        Box(Modifier.size(52.dp).clip(shape).background(Color.White).border(1.dp, m.line, shape), contentAlignment = Alignment.Center) {
            if (image != null) AsyncImage(image, null, Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit)
            else Icon(painterResource(Res.drawable.ic_redesign_package), null, Modifier.size(24.dp), tint = m.textTertiary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(name.ifBlank { barcode }, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = ids ?: cleanArticle(article).ifBlank { null }?.let { "арт. $it" }
            if (sub != null) Text(sub, fontSize = 13.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            price?.let { Text(productPrice(it), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = m.text, maxLines = 1) }
                ?: sitePrice?.let {
                    Text(productPrice(it), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = m.text, maxLines = 1)
                    Text("на сайті", fontSize = 11.sp, color = m.textTertiary, maxLines = 1)
                }
            qty?.let { ShopQtyPill(it) }
        }
    }
    if (divider) GroupDivider()
}

/** Пошуки цін на сайті з усіх рядків «Залишків» разом — не більше трьох одночасно, щоб не засипати сайт. */
private val sitePriceGate = kotlinx.coroutines.sync.Semaphore(3)

/**
 * Ціна на сайті для товару без ціни магазину: спершу копія сайту на пристрої (код 1С, назва фото з 1С, артикул);
 * не знайшли й є мережа — пошук на сайті за артикулом, далі за штрихкодом (лише точний збіг). `null` — на сайті товару немає.
 */
internal suspend fun sitePriceFor(graph: AppGraph, code: String, article: String, online: Boolean, barcode: String = ""): Double? {
    val one = ua.chudo.shared.data.parseOneCArticle(article)
    val copied = graph.siteCopy?.let { copy ->
        optional {
            listOf(code, one.photo.orEmpty()).filter(String::isNotBlank).distinct().firstNotNullOfOrNull { copy.price(it, "") }
                ?: one.article.takeIf(String::isNotEmpty)?.let { copy.price("", it) }
        }
    }
    if (copied != null || !online) return copied
    return sitePriceGate.withPermit {
        one.article.takeIf(String::isNotEmpty)?.let { a ->
            articleSitePrice(optional { graph.repo.search(a, 10) }.orEmpty(), a)
        } ?: barcode.trim().takeIf(String::isNotEmpty)?.let { b ->
            exactSitePrice(optional { graph.repo.search(b, 10) }.orEmpty())
        }
    }
}

/** Ціна товару сайту з тим самим артикулом. */
internal fun articleSitePrice(results: List<ua.chudo.shared.core.ProductSummary>, article: String): Double? {
    val key = ua.chudo.shared.data.OfflineGraphql.key(article)
    return results.firstOrNull { ua.chudo.shared.data.OfflineGraphql.key(it.article.orEmpty()) == key }?.price?.finalPrice?.takeIf { it > 0 }
}

/** Ціна єдиного точного збігу пошуку (штрихкод); кілька чи жодного — `null`. */
internal fun exactSitePrice(results: List<ua.chudo.shared.core.ProductSummary>): Double? =
    results.filter { it.exactMatch }.singleOrNull()?.price?.finalPrice?.takeIf { it > 0 }

/** Чекати ціну магазину не довше [STORE_PRICE_WAIT_MS]: пачка не прийшла (мережа, помилка) — показуємо ціну сайту. */
internal const val STORE_PRICE_WAIT_MS = 2_500L

/** Чи показувати ціну сайту: ціни магазину немає, її не дізнатись або чекали задовго. */
internal fun needsSitePrice(storePrice: Double?, known: Boolean, online: Boolean, storeAvailable: Boolean, waited: Boolean): Boolean =
    storePrice == null && (known || !online || !storeAvailable || waited)

@Composable
private fun StockListMessage(text: String, loading: Boolean = false) {
    val m = Mine.colors
    GroupItem(0, 1) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = m.accent)
            if (text.isNotEmpty()) Text(text, fontSize = 14.sp, color = m.textSecondary)
        }
    }
}

/** Підпис розділу капсом, як у прототипі. */
@Composable
private fun StockSection(text: String) = GroupLabel(text, Modifier.padding(start = 16.dp))

@Composable
private fun StockLinkRow(icon: DrawableResource, title: String, sub: String, onClick: () -> Unit) {
    GroupItem(0, 1) { GroupRow(title, sub, icon, iconBg = Mine.colors.successTint, iconTint = Mine.colors.success, onClick = onClick) }
}

/** «‹ Назад» над результатом пошуку. */
@Composable
private fun StockBackRow(onBack: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClickLabel = "Назад до списку", onClick = onBack),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(m.card, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(Res.drawable.ic_redesign_chevron_left), null, Modifier.size(22.dp), tint = m.text)
        }
        Text("До списку", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = m.text)
    }
}
