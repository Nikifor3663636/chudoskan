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
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.data.NetAvailability
import ua.chudo.shared.data.StockInfo
import ua.chudo.shared.data.StockRows
import ua.chudo.shared.data.StockSearch
import ua.chudo.shared.data.StoreDoc
import ua.chudo.shared.data.StoreLine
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

/** Друга лінія плашки: «21 944 товарів · 46 магазинів · завантажив(ла) …». */
fun stockBannerDetails(info: StockInfo?, stores: Int): String = listOfNotNull(
    info?.items?.takeIf { it > 0 }?.let { "${groupThousands(it)} товарів" },
    (info?.stores?.takeIf { it > 0 } ?: stores.takeIf { it > 0 })?.let { "$it магазинів" },
    info?.updatedBy?.takeIf { it.isNotBlank() }?.let { "завантажив(ла) $it" },
).joinToString(" · ")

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

    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        keyboard?.hide()
        if (!online || !graph.stock.available) {
            find = StockFind.Offline(StockRows.filter(snapshot?.let { StockRows.own(it.rows) }.orEmpty(), q))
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

    LazyColumn(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)) {
                Text("Залишки", fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.39).sp, color = m.text)
                if (employee.shop.isNotBlank()) Text(employee.shop, Modifier.padding(top = 2.dp), fontSize = 14.sp, color = m.textSecondary)
            }
        }
        item {
            if (!online) {
                Text(offlineNote(snapshot), Modifier.padding(horizontal = 16.dp), fontSize = 14.sp, color = m.warningText)
            } else StockBanner(info, stores.size, Modifier.padding(horizontal = 16.dp))
        }
        item {
            Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                MineSearchField(query, { query = it; if (it.isEmpty()) find = null }, "Артикул, штрихкод або назва", ::search)
            }
        }
        when (val f = find) {
            null -> {
                item { StockSection("Залишки по магазинах") }
                if (order.isEmpty() && code == null) item {
                    StockListMessage(
                        if (stores.isNotEmpty() && !employee.seesAllStores) "Ваш магазин ще не прив'язано до складу 1С. Зверніться до адміна мережі."
                        else if (online && graph.stock.available && stores.isEmpty() && info == null) "" else "Залишки мережі ще не завантажували.",
                        loading = online && graph.stock.available && stores.isEmpty() && info == null,
                    )
                } else {
                    if (order.size > 1) item { StoreChips(order, ownCode, code) { picked = it } }
                    item {
                        val name = order.firstOrNull { it.first == code }?.second?.name?.ifBlank { null }
                        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                            Text(name ?: code?.let { "ЧО $it" } ?: employee.shop, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = m.text, maxLines = 2)                        }
                        HorizontalDivider(color = m.line)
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
                            items(lines, key = { "store-$code-${it.barcode}" }) { line -> StoreItemRow(line, online) { open(line.barcode, codes) } }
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
                            Text("Є в 1С, але зараз немає на жодному складі мережі", Modifier.padding(horizontal = 4.dp), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = m.textSecondary)
                            f.items.forEach { r -> NomenclatureCard(r) { nav.go(Screen.Results(ua.chudo.shared.data.NomenclatureSearch.siteQuery(r))) } }
                        }
                        is StockFind.Pick -> {
                            Text("Обери товар", Modifier.padding(horizontal = 4.dp), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = m.textSecondary)
                            f.items.forEach { av ->
                                Surface(Modifier.fillMaxWidth().clickable { open(av.barcode, f.items.map { it.barcode }) }, shape = Mine.cardShape, color = m.card, contentColor = m.text, border = BorderStroke(1.dp, m.line)) {
                                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(av.item.name.ifBlank { av.barcode }, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                                            Text(netIds(av.item.code, cleanArticle(av.item.article), av.barcode), fontSize = 14.sp, color = m.textSecondary)
                                        }
                                        StorePriceTag(av.item.code, Modifier.padding(start = 12.dp))
                                    }
                                }
                            }
                            if (f.extra.isNotEmpty()) {
                                Text("Є в 1С, але зараз немає на жодному складі мережі", Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = m.textSecondary)
                                f.extra.forEach { r -> NomenclatureCard(r) { nav.go(Screen.Results(ua.chudo.shared.data.NomenclatureSearch.siteQuery(r))) } }
                            }
                        }
                        is StockFind.Offline -> if (f.lines.isEmpty()) {
                            MessageState(Icons.Rounded.SearchOff, "Не знайшли «${query.trim()}»", "У залишках магазину на телефоні такого товару немає.")
                        } else Column {
                            f.lines.take(StockRows.PAGE).forEach { line -> StoreItemRow(line, online = false) { open(line.barcode, f.lines.map { it.barcode }) } }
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

/** `.banner.neutral`: коли оновлено, скільки товарів, хто завантажив. */
@Composable
private fun StockBanner(info: StockInfo?, stores: Int, modifier: Modifier = Modifier) {
    val graph = LocalGraph.current
    val m = Mine.colors
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.fillMaxWidth().background(m.surface, shape).border(1.dp, m.line, shape).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(Res.drawable.ic_redesign_database), null, Modifier.padding(top = 1.dp).size(18.dp), tint = m.textSecondary)
        val details = stockBannerDetails(info, stores)
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = m.text, fontWeight = FontWeight.SemiBold)) { append(graph.stock.updatedTitle(info?.updatedAt)) }
                if (details.isNotEmpty()) append("\n$details")
            },
            fontSize = 14.sp, lineHeight = 19.6.sp, color = m.textSecondary,
        )
    }
}

/** Поле пошуку-пігулка 56 dp, як `MineSearchField` на Android. */
@Composable
internal fun MineSearchField(value: String, onChange: (String) -> Unit, placeholder: String, onSubmit: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(Mine.pillShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = m.textSecondary)
        Spacer(Modifier.width(12.dp))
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
                Modifier.height(52.dp).selectable(active, role = Role.Tab, onClick = { onPick(code) }),
                shape = RoundedCornerShape(16.dp), color = if (active) m.accentTone else m.card,
                border = BorderStroke(1.dp, if (active) m.accentTone else m.line),
            ) {
                Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.Center) {
                    Text((if (code == own) "Мій · " else "") + "ЧО $code", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (active) m.link else m.text, maxLines = 1)
                    if (store.city.isNotBlank()) Text(store.city, fontSize = 12.sp, color = m.textTertiary, maxLines = 1)
                }
            }
        }
    }
}

/** Товар у вибраному магазині: фото з сайту, назва, артикул і кількість великим праворуч. */
@Composable
private fun StoreItemRow(line: StoreLine, online: Boolean, onClick: () -> Unit) {
    val graph = LocalGraph.current
    val m = Mine.colors
    val image by produceState(graph.images.cached(line.barcode), line.barcode, online) {
        // Копія сайту на пристрої дає фото й без інтернету; пошук на сайті — лише онлайн.
        graph.images.image(line.barcode, line.article, line.name, line.code, remote = online)?.let { value = it }
    }
    Row(
        Modifier.fillMaxWidth().background(m.card).clickable(onClick = onClick).heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val shape = RoundedCornerShape(12.dp)
        Box(Modifier.size(56.dp).clip(shape).background(m.surface).border(1.dp, m.line, shape), contentAlignment = Alignment.Center) {
            if (image != null) AsyncImage(image, null, Modifier.fillMaxSize().background(Color.White), contentScale = ContentScale.Fit)
            else Icon(painterResource(Res.drawable.ic_redesign_package), null, Modifier.size(22.dp), tint = m.textTertiary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(line.name.ifBlank { line.barcode }, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                cleanArticle(line.article).ifBlank { null }?.let { "арт. $it" }.orEmpty(),
                fontSize = 13.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(ua.chudo.shared.data.stockLabel(line.qty, ua.chudo.shared.data.StockCounts.visible, ::qtyText), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = m.text)
    }
    HorizontalDivider(color = m.line)
}

@Composable
private fun StockListMessage(text: String, loading: Boolean = false) {
    val m = Mine.colors
    Column(Modifier.fillMaxWidth().background(m.card)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = m.accent)
            if (text.isNotEmpty()) Text(text, fontSize = 14.sp, color = m.textSecondary)
        }
        HorizontalDivider(color = m.line)
    }
}

/** Заголовок розділу з лінією під ним. */
@Composable
private fun StockSection(text: String) {
    val m = Mine.colors
    Column {
        Text(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary)
        HorizontalDivider(color = m.line)
    }
}

@Composable
private fun StockLinkRow(icon: DrawableResource, title: String, sub: String, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().background(m.card).clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = m.textSecondary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = m.text)
            Text(sub, fontSize = 13.sp, color = m.textTertiary)
        }
        Icon(painterResource(Res.drawable.ic_redesign_chevron_right), null, Modifier.size(18.dp), tint = m.textTertiary)
    }
    HorizontalDivider(color = m.line)
}

/** «‹ Назад» над результатом пошуку. */
@Composable
private fun StockBackRow(onBack: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClickLabel = "Назад до списку", onClick = onBack),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(Res.drawable.ic_redesign_chevron_left), null, Modifier.size(26.dp), tint = m.link)
        Text("Назад", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = m.link)
    }
}
