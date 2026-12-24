package ua.chudo.scanner.ui.stock

import ua.chudo.scanner.ui.common.*
import androidx.compose.foundation.lazy.itemsIndexed
import ua.chudo.scanner.R
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Surface
import androidx.compose.ui.unit.sp
import ua.chudo.scanner.ui.common.MineButton
import ua.chudo.scanner.ui.common.MineHeader
import ua.chudo.scanner.ui.common.MineSearchField
import ua.chudo.scanner.ui.common.MineTone
import ua.chudo.scanner.ui.common.PriceFont
import ua.chudo.scanner.ui.common.StatusDot
import ua.chudo.scanner.ui.theme.Mine
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ua.chudo.scanner.ui.common.MinePrimaryButton
import kotlinx.coroutines.withContext
import ua.chudo.scanner.chudoApp
import ua.chudo.scanner.data.AppPrefs
import ua.chudo.scanner.data.ChudoRepository
import ua.chudo.scanner.data.Employee
import ua.chudo.scanner.data.ImportResult
import ua.chudo.scanner.data.LookupResult
import ua.chudo.scanner.print.PriceTag
import ua.chudo.scanner.print.TagData
import ua.chudo.scanner.data.NetAvailability
import ua.chudo.scanner.data.NetworkAvailability
import ua.chudo.scanner.data.NetworkStockLookup
import ua.chudo.scanner.data.StoreDoc
import ua.chudo.scanner.data.StoreItem
import ua.chudo.scanner.data.ParsedStock
import ua.chudo.scanner.data.ShopStockInfo
import ua.chudo.scanner.data.ShopStockRepository
import ua.chudo.scanner.data.StockFileException
import ua.chudo.scanner.data.StockFileParser
import ua.chudo.scanner.data.StockItem
import ua.chudo.scanner.ui.auth.authMessage
import ua.chudo.scanner.ui.common.Avatar
import ua.chudo.scanner.ui.common.ErrorState
import ua.chudo.scanner.ui.common.MineCard
import ua.chudo.scanner.ui.common.MessageState
import ua.chudo.scanner.ui.common.ProductCard
import ua.chudo.scanner.ui.common.ProductImage
import ua.chudo.scanner.ui.common.UiError
import ua.chudo.scanner.ui.common.toUiError
import ua.chudo.scanner.ui.theme.InStockGreen
import ua.chudo.scanner.ui.theme.OutOfStockGrey
import uniffi.chudo_core.ProductDetails
import uniffi.chudo_core.ProductSummary
import java.text.DateFormat
import java.text.DecimalFormat

sealed interface StockState {
    data object Idle : StockState
    data class Loading(val step: String) : StockState
    data class Pick(val query: String, val items: List<ProductSummary>) : StockState
    data class NotFound(val query: String) : StockState
    /** Отсканированного штрихкода нет в выгрузке 1С. */
    data class NotInExport(val code: String) : StockState
    data class Failed(val error: UiError) : StockState
    data class Ready(
        /** `null` — на сайте товара нет, но он есть в выгрузке магазина. */
        val product: ProductDetails?,
        /** Наличие на сайте именно в магазине сотрудника; `null` — магазин не нашли в списке сайта. */
        val siteAvailable: Boolean?,
        /** Строка из выгрузки 1С; `null` — товара в выгрузке нет. */
        val item: StockItem?,
        /** Не удалось прочитать остатки (нет сети, нет доступа). */
        val stockError: String?,
        /** Залишки мережі з stock/{штрихкод}; `null` — даних немає, показуємо як раніше. */
        val net: NetAvailability? = null,
    ) : StockState

    /** Кілька товарів мережі з тим самим кодом 1С або артикулом. */
    data class NetPick(val query: String, val items: List<NetAvailability>) : StockState
    /** У залишках немає, але товар є в довіднику номенклатури 1С (зараз на жодному складі). */
    data class InNomenclature(val query: String, val items: List<ua.chudo.scanner.data.SbNomenclatureRow>) : StockState
}

sealed interface ImportState {
    data object Idle : ImportState
    data object Reading : ImportState
    data class Preview(val parsed: ParsedStock) : ImportState
    data class Uploading(val done: Int, val total: Int) : ImportState
    data class Done(val result: ImportResult) : ImportState
    data class Failed(val message: String) : ImportState
}

class StockViewModel(
    private val employee: Employee,
    private val repo: ChudoRepository,
    private val stock: ShopStockRepository,
    private val prefs: AppPrefs,
    private val net: NetworkStockLookup? = null,
    /** «Залишки по магазинах» і розподіл товару по мережі — для всіх співробітників (stock читає кожен підтверджений). */
    val networkView: Boolean = false,
) : ViewModel() {
    // ---------- Адмін: залишки по магазинах мережі ----------

    private val _stores = MutableStateFlow<Map<String, StoreDoc>>(emptyMap())
    val stores = _stores.asStateFlow()
    private val _ownCode = MutableStateFlow<String?>(null)
    val ownCode = _ownCode.asStateFlow()
    private val _storeCode = MutableStateFlow<String?>(null)
    val storeCode = _storeCode.asStateFlow()
    private val _storeItems = MutableStateFlow<List<StoreItem>?>(null)
    val storeItems = _storeItems.asStateFlow()
    private val _storeLoading = MutableStateFlow(false)
    val storeLoading = _storeLoading.asStateFlow()
    /** Скільки товарів магазину вже завантажено (для «Завантажуємо товари магазину… N»). */
    private val _storeLoaded = MutableStateFlow(0)
    val storeLoaded = _storeLoaded.asStateFlow()
    /** Список магазину не завантажився (немає мережі). */
    private val _storeFailed = MutableStateFlow(false)
    val storeFailed = _storeFailed.asStateFlow()
    private var storeJob: Job? = null

    private fun loadStores() {
        val n = net ?: return
        viewModelScope.launch {
            runCatching { n.storesWithOwn(employee.shopId) }.getOrNull()?.let { (all, own) ->
                _stores.value = all
                _ownCode.value = own
                if (_storeCode.value == null && own != null) pickStore(own)
            }
        }
    }

    /** «Що в магазині ЧО NN». */
    fun pickStore(code: String) {
        val n = net ?: return
        // Чужий магазин — лише адміну мережі / залишків.
        if (!employee.seesAllStores && code != _ownCode.value) return
        _storeCode.value = code
        _storeItems.value = null
        _storeLoading.value = true
        _storeLoaded.value = 0
        _storeFailed.value = false
        storeJob?.cancel()
        storeJob = viewModelScope.launch {
            try {
                _storeItems.value = n.allStoreItems(code) { _storeLoaded.value = it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _storeFailed.value = true
            }
            _storeLoading.value = false
        }
    }

    /** «Спробувати ще» після помилки завантаження списку магазину. */
    fun retryStore() { _storeCode.value?.let(::pickStore) }

    /** Товар зі списку магазину → картка з розподілом по мережі (одне читання stock/{штрихкод}). */
    fun openStoreItem(it: StoreItem) = launchState(rememberReturn = true) {
        last = null
        _state.value = StockState.Loading("Відкриваю товар…")
        netTry { n -> n.byBarcode(employee.shopId, it.barcode) }?.let { av -> StockState.Ready(null, null, null, null, av) }
            ?: StockState.NotInExport(it.barcode)
    }

    private val _state = MutableStateFlow<StockState>(StockState.Idle)
    val state = _state.asStateFlow()

    // ---------- Пакетний друк: вибрані товари ----------

    private val _selected = MutableStateFlow<List<NetAvailability>>(emptyList())
    val selected = _selected.asStateFlow()
    private val _changedLoading = MutableStateFlow(false)
    val changedLoading = _changedLoading.asStateFlow()
    private val _batchNote = MutableStateFlow<String?>(null)
    val batchNote = _batchNote.asStateFlow()

    /** Скільки цінників друкувати для кожного товару пакета (штрихкод → кількість; немає — 1). */
    private val _copies = MutableStateFlow<Map<String, Int>>(emptyMap())
    val copies = _copies.asStateFlow()

    /** Зі сканера «Цінник»: додати до пакета цінників; повторний скан — ще один цінник цього товару. */
    fun addSelected(av: NetAvailability) {
        if (_selected.value.none { it.barcode == av.barcode }) _selected.value = _selected.value + av
        else addCopy(av.barcode)
    }

    /** Ще один цінник товару, який уже в пакеті. */
    fun addCopy(barcode: String) {
        if (_selected.value.none { it.barcode == barcode }) return
        setCopies(barcode, (_copies.value[barcode] ?: 1) + 1)
    }

    /** Кількість цінників товару в пакеті: 1…99. */
    fun setCopies(barcode: String, n: Int) {
        _copies.value = _copies.value + (barcode to n.coerceIn(1, 99))
    }

    fun toggleSelected(av: NetAvailability) {
        _selected.value = if (_selected.value.any { it.barcode == av.barcode }) _selected.value.filter { it.barcode != av.barcode }
        else _selected.value + av
        if (_selected.value.none { it.barcode == av.barcode }) _copies.value = _copies.value - av.barcode
    }

    /** Штрихкоди, які зараз додаються до пакета (читаємо товар зі залишків). */
    private val _checking = MutableStateFlow<Set<String>>(emptySet())
    val checking = _checking.asStateFlow()

    /** Позначка в списку вкладки «Залишків»: зняти, а немає — прочитати товар і додати до пакета цінників. */
    fun toggleBarcode(barcode: String) {
        if (barcode.isBlank() || barcode in _checking.value) return
        if (_selected.value.any { it.barcode == barcode }) {
            _selected.value = _selected.value.filter { it.barcode != barcode }
            _copies.value = _copies.value - barcode
            return
        }
        val n = net ?: return
        _checking.value = _checking.value + barcode
        viewModelScope.launch {
            try {
                val av = n.byBarcode(employee.shopId, barcode)
                if (av != null && _selected.value.none { it.barcode == barcode }) _selected.value = _selected.value + av
                else if (av == null) _batchNote.value = "Товару немає у залишках — цінник не надрукувати."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _batchNote.value = e.authMessage()
            } finally {
                _checking.value = _checking.value - barcode
            }
        }
    }

    /** «Вибрати всі» на вкладці; усі вже вибрані — зняти всі. */
    fun toggleAll(barcodes: List<String>) {
        val codes = barcodes.filter(String::isNotBlank).distinct()
        val have = _selected.value.map { it.barcode }.toSet()
        if (codes.isNotEmpty() && codes.all { it in have }) {
            _selected.value = _selected.value.filter { it.barcode !in codes }
            _copies.value = _copies.value - codes.toSet()
        } else codes.filter { it !in have }.forEach(::toggleBarcode)
    }

    /** «Змінені з минулого завантаження» — додати до вибраних ті, що є у своєму магазині. */
    fun addChanged() {
        val n = net ?: return
        if (_changedLoading.value) return
        _changedLoading.value = true
        _batchNote.value = null
        viewModelScope.launch {
            try {
                val found = n.changedSinceLastImport(employee.shopId)
                val have = _selected.value.map { it.barcode }.toSet()
                _selected.value = _selected.value + found.filter { it.barcode !in have }
                _batchNote.value = if (found.isEmpty()) "Змінених товарів у твоєму магазині немає." else "Додано змінених: ${found.size}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _batchNote.value = e.authMessage()
            } finally {
                _changedLoading.value = false
            }
        }
    }

    /** Цінники до друку (вікно друку відкрите), поки не надруковано або не закрито. */
    private val _printTags = MutableStateFlow<List<PriceTag>?>(null)
    val printTags = _printTags.asStateFlow()
    private val _labelsProgress = MutableStateFlow<String?>(null)
    val labelsProgress = _labelsProgress.asStateFlow()

    /**
     * «Цінники»: ціни й назви з сайту (по 4 одночасно), штрихкод, код і артикул — з 1С → вікно друку.
     * Без ціни магазину цінник не друкується — такі товари пропускаємо й кажемо скільки.
     */
    fun prepareLabels(barcodes: Set<String>) {
        val list = _selected.value.filter { it.barcode in barcodes }
        if (list.isEmpty() || _labelsProgress.value != null) return
        viewModelScope.launch {
            var done = 0
            _labelsProgress.value = "Ціни: 0 з ${list.size}…"
            val tags = coroutineScope {
                list.chunked(4).flatMap { chunk ->
                    chunk.map { av ->
                        async {
                            val site = try { siteData(av) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                            TagData.merge(site, TagData.OneC(av.barcode, av.item.name, av.item.code, ua.chudo.scanner.data.cleanArticle(av.item.article)), av.barcode, storePrice(av)).also {
                                done++
                                _labelsProgress.value = "Ціни: $done з ${list.size}…"
                            }
                        }
                    }.awaitAll()
                }
            }
            _labelsProgress.value = null
            val ok = tags.filter { it.price.isNotBlank() }
            val missing = tags.size - ok.size
            _batchNote.value = if (missing > 0) "Без ціни магазину: $missing — їх пропущено (без ціни цінник не друкується)." else null
            if (ok.isNotEmpty()) _printTags.value = ok
        }
    }

    /**
     * Ціна й назва з сайту для пакета: спершу артикул 1С, потім штрихкод — як у кошику.
     * Пошук одразу за штрихкодом може піти в UPCitemdb, якщо сайт код не знає.
     */
    private suspend fun siteData(av: NetAvailability): TagData.Site? {
        val article = ua.chudo.scanner.data.cleanArticle(av.item.article)
        val key = siteKeyForTag(av.barcode, article) { q ->
            try { ((repo.lookup(q, av) {}) as? LookupResult.Single)?.urlKey } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        } ?: return null
        val p = repo.details(key)
        return TagData.Site(p.name, p.article, p.price?.finalPrice, p.price?.regularPrice)
    }

    /** Ціна магазину (роздрібна 1С) за кодом BOC — для цінника; немає — `null`, тоді ціна з сайту. */
    private suspend fun storePrice(av: NetAvailability): Double? = av.item.code.trim().ifEmpty { null }?.let { c ->
        try { net?.storePrice(c) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    /** Товар на сайті: за штрихкодом, а якщо не знайшли — за артикулом 1С. `null` — немає або кілька збігів. */
    suspend fun siteKey(av: NetAvailability): String? = siteKeyFor(av.barcode, ua.chudo.scanner.data.cleanArticle(av.item.article)) { q ->
        try { ((repo.lookup(q) {}) as? LookupResult.Single)?.urlKey } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    private val _printNote = MutableStateFlow<String?>(null)
    /** Чому цінник з картки залишків не відкрився (немає ціни магазину). */
    val printNote = _printNote.asStateFlow()

    /** «Друкувати цінник» з картки залишків — одразу вікно друку, як зі сканера (без пакета цінників). */
    fun printNow(av: NetAvailability, siteUrlKey: String?) {
        if (_labelsProgress.value != null) return
        _printNote.value = null
        viewModelScope.launch {
            _labelsProgress.value = "Шукаю ціну…"
            val site = try {
                (siteUrlKey ?: siteKey(av))?.let { key ->
                    repo.details(key).let { p -> TagData.Site(p.name, p.article, p.price?.finalPrice, p.price?.regularPrice) }
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            val tag = TagData.merge(site, TagData.OneC(av.barcode, av.item.name, av.item.code, av.item.article), av.barcode, storePrice(av))
            _labelsProgress.value = null
            if (tag.price.isBlank()) _printNote.value = "Немає ціни магазину — цінник не друкується"
            else _printTags.value = listOf(tag)
        }
    }

    fun closePrint() { _printTags.value = null }

    fun printed(message: String) {
        val printedCodes = _printTags.value.orEmpty().map { it.barcode }.toSet()
        _printTags.value = null
        _selected.value = _selected.value.filterNot { it.barcode in printedCodes }
        _copies.value = _copies.value - printedCodes
        _batchNote.value = message
    }
    private val _import = MutableStateFlow<ImportState>(ImportState.Idle)
    val import = _import.asStateFlow()
    private val _info = MutableStateFlow<ShopStockInfo?>(null)
    val info = _info.asStateFlow()

    private var job: Job? = null
    private var last: Pair<String, String?>? = null // urlKey, barcode
    /** Звідки відкрили товар — «Назад» повертає туди (список магазину, вибір товару). */
    private val returnTo = StockBackStack()

    /** «Назад» з товару чи результату пошуку; `false` — вже на списку, далі виходимо з вкладки. */
    fun back(): Boolean {
        if (_state.value is StockState.Idle) return false
        job?.cancel(); last = null
        _state.value = returnTo.pop()
        return true
    }

    init {
        refreshInfo()
        if (networkView) loadStores()
    }

    private fun refreshInfo() {
        // Залишки мережі (завантажує адмін одним файлом на всю мережу) — бачать усі; старі залишки магазину — запасний варіант.
        viewModelScope.launch {
            _info.value = runCatching { net?.info() }.getOrNull()?.let { ShopStockInfo(it.updatedAt, it.updatedBy, it.items) }
                ?: runCatching { stock.info(employee.shopId) }.getOrNull()
        }
    }

    fun search(raw: String) {
        val q = raw.trim().ifEmpty { return }
        launchState(clearReturn = true) {
            _state.value = StockState.Loading("Шукаємо…")
            // Код 1С (BOC022446) — одразу в залишках мережі: на сайті його немає.
            if (NetworkAvailability.isCode(q)) netResult(q, netTry { it.byCode(employee.shopId, q) }.orEmpty())?.let { return@launchState it }
            when (val r = repo.lookup(q) { _state.value = StockState.Loading(it) }) {
                is LookupResult.Single -> load(r.urlKey, r.barcode)
                is LookupResult.Many -> { last = null; StockState.Pick(q, r.items) }
                is LookupResult.NotFound -> {
                    last = null
                    // На сайті немає — шукаємо в залишках мережі (штрихкод або артикул), потім у вивантаженні магазину.
                    val found = netTry { n ->
                        val bc = r.barcode ?: q.takeIf { it.all(Char::isDigit) }
                        bc?.let { n.byBarcode(employee.shopId, it) }?.let(::listOf) ?: n.byArticle(employee.shopId, q)
                    }.orEmpty()
                    netResult(q, found) ?: run {
                        val item = runCatching { stock.find(employee.shopId, q, listOfNotNull(r.barcode)) }.getOrNull()
                        if (item != null) return@run StockState.Ready(null, null, item, null)
                        // Ніде немає — довідник номенклатури 1С (товар без залишку на всіх складах).
                        val known = netTry { it.nomenclature(r.barcode ?: q) }.orEmpty()
                        if (known.isNotEmpty()) StockState.InNomenclature(q, known) else StockState.NotFound(q)
                    }
                }
            }
        }
    }

    private fun netResult(q: String, found: List<NetAvailability>): StockState? = when (found.size) {
        0 -> null
        1 -> StockState.Ready(null, null, null, null, found.single())
        else -> StockState.NetPick(q, found)
    }

    fun openNet(av: NetAvailability) { returnTo.push(_state.value); job?.cancel(); last = null; _state.value = StockState.Ready(null, null, null, null, av) }

    /** Помилка читання залишків мережі не заважає показати старі дані. */
    private suspend fun <T> netTry(block: suspend (NetworkStockLookup) -> T?): T? {
        val n = net ?: return null
        return try { block(n) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    /** Скан: ОДНЕ читання stock/{штрихкод}; немає там — як раніше, stock/bc_{код} свого магазину. */
    /** [keepBack] — гортання сусідніх товарів: «Назад» і далі веде до списку. */
    fun scanned(code: String, keepBack: Boolean = false) = launchState(clearReturn = !keepBack) {
        last = null
        _state.value = StockState.Loading("Перевіряємо залишки…")
        netTry { it.byBarcode(employee.shopId, code) }?.let { return@launchState StockState.Ready(null, null, null, null, it) }
        try {
            stock.byBarcode(employee.shopId, code)?.let { StockState.Ready(null, null, it, null) }
                ?: StockState.NotInExport(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            StockState.Ready(null, null, null, e.authMessage())
        }
    }

    fun open(key: String, barcode: String? = null) = launchState(rememberReturn = true) { load(key, barcode) }

    fun clear() {
        returnTo.clear(); job?.cancel(); last = null; _state.value = StockState.Idle
    }

    private suspend fun load(key: String, barcode: String?): StockState {
        last = key to barcode
        _state.value = StockState.Loading("Перевіряємо твій магазин…")
        val p = repo.details(key)
        val site = runCatching { repo.shops(p.id, employee.region) }.getOrNull()
        val mine = site?.firstOrNull { same(it.address, employee.shop) }?.available
        val n = netTry { l -> barcode?.let { l.byBarcode(employee.shopId, it) } ?: p.article?.let { l.byArticle(employee.shopId, it).firstOrNull() } }
        if (n != null) return StockState.Ready(p, mine, null, null, n)
        var err: String? = null
        val item = try {
            stock.find(employee.shopId, p.article, listOfNotNull(barcode))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            err = e.authMessage(); null
        }
        return StockState.Ready(p, mine, item, err)
    }

    private fun same(a: String, b: String) = norm(a) == norm(b)
    private fun norm(s: String) = s.trim().split(Regex("\\s+")).joinToString(" ").lowercase()

    // ---------- Загрузка выгрузки 1С ----------

    fun readFile(ctx: Context, uri: Uri) {
        _import.value = ImportState.Reading
        viewModelScope.launch {
            _import.value = try {
                val parsed = withContext(Dispatchers.IO) {
                    val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw StockFileException("Не удалось открыть файл.")
                    StockFileParser.parse(bytes)
                }
                ImportState.Preview(parsed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: StockFileException) {
                ImportState.Failed(e.message.orEmpty())
            } catch (e: Exception) {
                ImportState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun upload(parsed: ParsedStock) {
        _import.value = ImportState.Uploading(0, parsed.rows.size)
        viewModelScope.launch {
            _import.value = try {
                val r = stock.import(employee, parsed.rows) { done, total -> _import.value = ImportState.Uploading(done, total) }
                refreshInfo()
                last?.let { (k, bc) -> open(k, bc) }
                ImportState.Done(r)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImportState.Failed(e.authMessage())
            }
        }
    }

    fun dismissImport() { _import.value = ImportState.Idle }

    private fun launchState(rememberReturn: Boolean = false, clearReturn: Boolean = false, block: suspend () -> StockState) {
        if (clearReturn) returnTo.clear()
        if (rememberReturn) returnTo.push(_state.value)
        job?.cancel()
        job = viewModelScope.launch {
            _state.value = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                StockState.Failed(e.toUiError())
            }
        }
    }
}

private val QTY_FORMAT = DecimalFormat("#,##0.###")
private fun Double.qty(): String = QTY_FORMAT.format(this)

@Composable
fun rememberStockViewModel(employee: Employee, owner: ViewModelStoreOwner): StockViewModel {
    val app = LocalContext.current.chudoApp
    return viewModel(
        viewModelStoreOwner = owner,
        key = "stock-${employee.uid}-${employee.shopId}",
        factory = viewModelFactory {
            initializer {
                StockViewModel(employee, app.repository, app.shopStock, app.prefs, app.networkLookup, networkView = true)
            }
        },
    )
}

@Composable
fun StockScreen(
    employee: Employee,
    onBack: () -> Unit,
    vm: StockViewModel,
    /** Код со сканера (scan?mode=stock); после обработки вызываем [onScannedConsumed]. */
    scanned: String?,
    onScannedConsumed: () -> Unit,
    /** Адмін залишків / мережі: «Завантажити файл 1С» на всю мережу (розподіл по магазинах). */
    onNetworkUpload: (() -> Unit)? = null,
    /** Товар на сайті (картка товару) — за штрихкодом або артикулом. */
    onOpenProduct: ((urlKey: String, barcode: String) -> Unit)? = null,
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val info by vm.info.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val stores by vm.stores.collectAsStateWithLifecycle()
    val ownCode by vm.ownCode.collectAsStateWithLifecycle()
    val storeCode by vm.storeCode.collectAsStateWithLifecycle()
    val storeItems by vm.storeItems.collectAsStateWithLifecycle()
    val storeLoading by vm.storeLoading.collectAsStateWithLifecycle()
    val storeLoaded by vm.storeLoaded.collectAsStateWithLifecycle()
    val storeFailed by vm.storeFailed.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    val ctx = LocalContext.current
    var catalog by remember(employee.shopId) { mutableStateOf(emptyList<ua.chudo.scanner.data.SbStockRow>()) }
    var catalogCursor by remember(employee.shopId) { mutableStateOf(0) }
    var catalogMore by remember(employee.shopId) { mutableStateOf(true) }
    var catalogLoading by remember(employee.shopId) { mutableStateOf(true) }
    var catalogError by remember(employee.shopId) { mutableStateOf(false) }
    var catalogRevision by remember(employee.shopId) { mutableStateOf(0) }
    LaunchedEffect(employee.shopId, catalogRevision) {
        if (ua.chudo.scanner.data.Backend.isSupabase) {
            catalogError = false
            catalogLoading = true
            try {
                val page = ua.chudo.scanner.data.SupabaseStock.catalogPage(catalogCursor, 30)
                catalogCursor += page.size
                catalog = (catalog + page).distinctBy { it.barcode }
                catalogMore = page.size == 30
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                catalogError = true
            } finally {
                catalogLoading = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.readFile(ctx, it) }
    }
    LaunchedEffect(scanned) {
        scanned?.let { query = it; vm.scanned(it); onScannedConsumed() }
    }

    val m = Mine.colors
    val app = ctx.chudoApp
    // «Назад» з товару — до списку, на те саме місце прокрутки.
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var savedScroll by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val goBack: () -> Unit = { vm.back(); if (vm.state.value is StockState.Idle) query = "" }
    androidx.activity.compose.BackHandler(enabled = s !is StockState.Idle, onBack = goBack)
    LaunchedEffect(s is StockState.Idle) {
        if (s is StockState.Idle) savedScroll?.let { (index, offset) -> listState.scrollToItem(index, offset); savedScroll = null }
        else if (savedScroll != null) listState.scrollToItem(0)
    }
    val supabase = ua.chudo.scanner.data.Backend.isSupabase
    val allStores by androidx.compose.runtime.produceState<Map<String, ua.chudo.scanner.data.StoreDoc>>(emptyMap()) {
        value = try { app.networkLookup.stores() } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyMap() }
    }

    // Без вкладок (прибрано на прохання власника): лише залишки магазину; позначені товари — пакет цінників.
    val tab = StockTab.STORE
    val checking by vm.checking.collectAsStateWithLifecycle()
    val labelsBusy by vm.labelsProgress.collectAsStateWithLifecycle()
    val batchNote by vm.batchNote.collectAsStateWithLifecycle()
    val pickedCodes = selected.map { it.barcode }.toSet()
    var highlights by remember(tab) { mutableStateOf<List<ua.chudo.scanner.data.ProductHighlight>?>(null) }
    var highlightsError by remember(tab) { mutableStateOf(false) }
    LaunchedEffect(tab) {
        val kind = when (tab) {
            StockTab.PROMO -> ua.chudo.scanner.data.HighlightKind.PROMO
            StockTab.NEW -> ua.chudo.scanner.data.HighlightKind.NEW
            else -> return@LaunchedEffect
        }
        highlights = try {
            ua.chudo.scanner.data.ProductHighlights.page(kind, "", 0)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            highlightsError = true; null
        }
    }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        Modifier.fillMaxSize().background(m.bg).statusBarsPadding(),
        state = listState,
        contentPadding = PaddingValues(bottom = if (selected.isNotEmpty()) 110.dp else 32.dp),
    ) {
        item { StockTitle(employee.shop) }
        item { StockBanner(info, allStores.size, Modifier.padding(horizontal = 16.dp)) }
        item {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                MineSearchField(
                    query, { query = it; if (it.isEmpty()) vm.clear() }, "Артикул, штрихкод або назва",
                    { keyboard?.hide(); vm.search(query) },
                )
            }
        }
        when (val st = s) {
            StockState.Idle -> {
                // Вкладки «Магазин · Акції · Новинки» прибрано на прохання власника: одразу залишки магазину.
                batchNote?.takeIf { selected.isNotEmpty() || labelsBusy != null }?.let { note -> item { Text(note, Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp), fontSize = 15.sp, color = m.warningText) } }
                if (tab == StockTab.PROMO || tab == StockTab.NEW) {
                    val list = highlights
                    item { StockPickHeader(list.orEmpty().all { it.barcode in pickedCodes } && !list.isNullOrEmpty(), !list.isNullOrEmpty()) { vm.toggleAll(list.orEmpty().map { it.barcode }) } }
                    when {
                        highlightsError -> item { StockListMessage(if (tab == StockTab.PROMO) "Не вдалося завантажити акційні товари." else "Не вдалося завантажити новинки.") }
                        list == null -> item { StockListMessage("", loading = true) }
                        list.isEmpty() -> item { StockListMessage(if (tab == StockTab.PROMO) "Акційні товари ще не опубліковано." else "Активних новинок поки немає.") }
                        else -> itemsIndexed(list, key = { i, it -> "hl-${tab.name}-$i-${it.barcode}" }) { i, row ->
                            val images = app.siteImages
                            val image by androidx.compose.runtime.produceState(images.cached(row.barcode, row.article, row.name), row.barcode, row.article) {
                                value = images.image(row.barcode, row.article, row.name)
                            }
                            HighlightProductRow(
                                row, if (tab == StockTab.PROMO) ua.chudo.scanner.data.HighlightKind.PROMO else ua.chudo.scanner.data.HighlightKind.NEW,
                                image, i, list.size,
                                check = { StockCheck(row.barcode in pickedCodes, row.barcode in checking) { vm.toggleBarcode(row.barcode) } },
                            ) { if (row.barcode.isNotBlank()) { query = row.barcode; vm.scanned(row.barcode) } }
                        }
                    }
                    return@LazyColumn
                }
                if (tab == StockTab.LOW) {
                    val own = storeItems?.takeIf { storeCode == ownCode }?.let(::lowStock)
                    item { StockPickHeader(!own.isNullOrEmpty() && own.all { it.barcode in pickedCodes }, !own.isNullOrEmpty()) { vm.toggleAll(own.orEmpty().map { it.barcode }) } }
                    when {
                        ownCode == null -> item { StockListMessage("Ваш магазин ще не прив'язано до складу. Зверніться до адміна мережі.") }
                        storeFailed -> item { StockListMessage("Не вдалося завантажити товари магазину. Перевірте інтернет.") }
                        own == null -> item { StockListMessage(storeLoadingText(storeLoaded), loading = true) }
                        own.isEmpty() -> item { StockListMessage("Товарів, що закінчуються, немає.") }
                        else -> itemsIndexed(own, key = { _, it -> "low-" + it.barcode }) { i, row ->
                            val image by androidx.compose.runtime.produceState(app.siteImages.cached(row.barcode), row.barcode) {
                                value = app.siteImages.image(row.barcode, row.item.article, row.item.name)
                            }
                            val price by androidx.compose.runtime.produceState<RowPrice?>(null, row.barcode) {
                                value = rowPrice(app, row.item.code, row.item.article)
                            }
                            StoreItemRow(row, image, price, i, own.size,
                                check = { StockCheck(row.barcode in pickedCodes, row.barcode in checking) { vm.toggleBarcode(row.barcode) } }) {
                                savedScroll = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                                vm.openStoreItem(row)
                            }
                        }
                    }
                    return@LazyColumn
                }
                // Залишки по магазинах: свій першим, далі місто, далі решта мережі.
                item { StockSection("Залишки по магазинах") }
                val order = visibleStores(storeOrder(stores, ownCode), ownCode, employee.seesAllStores)
                if (order.isEmpty()) item {
                    StockListMessage(
                        when {
                            stores.isNotEmpty() && !employee.seesAllStores -> "Ваш магазин ще не прив'язано до складу. Зверніться до адміна мережі."
                            supabase -> "Залишки мережі ще не завантажували."
                            else -> ""
                        },
                        loading = supabase && allStores.isEmpty() && info == null,
                    )
                } else {
                    if (order.size > 1) item { StoreChips(order, ownCode, storeCode, vm::pickStore, Modifier.padding(top = 12.dp, bottom = 12.dp)) }
                    val chosen = order.firstOrNull { it.first == storeCode }
                    // Свій магазин уже підписано вгорі екрана — над списком назву пишемо лише для інших магазинів.
                    chosen?.takeIf { it.first != ownCode || employee.shop.isBlank() }?.let { (code, store) ->
                        item {
                            Text(store.name.ifBlank { "ЧО $code" }, Modifier.fillMaxWidth().padding(start = 32.dp, end = 16.dp, bottom = 8.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = m.text, maxLines = 2)
                        }
                    }
                    val list = storeItems
                    when {
                        storeCode == null -> Unit
                        storeFailed -> item {
                            StockListMessage("Не вдалося завантажити товари магазину. Перевірте інтернет.")
                            MineButton("Спробувати ще", vm::retryStore, Modifier.fillMaxWidth().padding(16.dp))
                        }
                        storeLoading || list == null -> item { StockListMessage(storeLoadingText(storeLoaded), loading = true) }
                        list.isEmpty() -> item { StockListMessage("У цьому магазині товарів із залишком немає.") }
                        else -> itemsIndexed(list, key = { _, it -> "store-" + storeCode + "-" + it.barcode }) { i, row ->
                            // Фото — з сайту за артикулом / штрихкодом, лише для видимих рядків.
                            val image by androidx.compose.runtime.produceState(app.siteImages.cached(row.barcode), row.barcode) {
                                value = app.siteImages.image(row.barcode, row.item.article, row.item.name)
                            }
                            // Ціна магазину, а немає у файлі цін — на сайті.
                            val price by androidx.compose.runtime.produceState<RowPrice?>(null, row.barcode) {
                                value = rowPrice(app, row.item.code, row.item.article)
                            }
                            StoreItemRow(row, image, price, i, list.size,
                                check = { StockCheck(row.barcode in pickedCodes, row.barcode in checking) { vm.toggleBarcode(row.barcode) } }) {
                                savedScroll = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                                vm.openStoreItem(row)
                            }
                        }
                    }
                }
            }
            else -> item {
                Column(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (st !is StockState.Loading) StockBackRow(goBack)
                    StockResult(
                        st, employee, vm, info != null, catalog, selected, stores, ownCode,
                        onQuery = { query = it }, onOpenProduct = onOpenProduct, retry = { vm.search(query) },
                    )
                }
            }
        }
        if (employee.stockAdmin || onNetworkUpload != null) {
            item { StockSection("Для адміна залишків") }
            if (onNetworkUpload != null) item {
                StockLinkRow(R.drawable.ic_redesign_file_spreadsheet, "Завантажити звіт 1С", "«Ведомость по партиям», .xlsx", onNetworkUpload)
            } else item {
                StockLinkRow(R.drawable.ic_redesign_file_spreadsheet, "Завантажити звіт 1С", "Залишки свого магазину, .xlsx або .csv") { picker.launch(FILE_TYPES) }
            }
        }
    }
    if (selected.isNotEmpty() && s is StockState.Idle) {
        StockPrintBar(selected.size, labelsBusy, { vm.prepareLabels(pickedCodes) }, Modifier.align(Alignment.BottomCenter))
    }
    }

    ImportDialog(vm, employee)

    // «Друкувати цінник» з картки товару — звичайне вікно друку.
    val printTags by vm.printTags.collectAsStateWithLifecycle()
    printTags?.let { tags ->
        ua.chudo.scanner.ui.print.PrintSheet(tags, onDismiss = vm::closePrint, onDone = { message ->
            vm.printed(message)
            android.widget.Toast.makeText(ctx, message, android.widget.Toast.LENGTH_SHORT).show()
        })
    }
}

/** Результат пошуку на вкладці «Залишки»: завантаження, помилка, вибір, товар зі залишками. */
@Composable
private fun StockResult(
    st: StockState,
    employee: Employee,
    vm: StockViewModel,
    uploaded: Boolean,
    catalog: List<ua.chudo.scanner.data.SbStockRow>,
    selected: List<NetAvailability>,
    stores: Map<String, ua.chudo.scanner.data.StoreDoc>,
    ownCode: String?,
    onQuery: (String) -> Unit,
    onOpenProduct: ((urlKey: String, barcode: String) -> Unit)?,
    retry: () -> Unit,
) {
    when (st) {
        StockState.Idle -> Unit
        is StockState.Loading -> Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Mine.colors.accent)
            Spacer(Modifier.height(16.dp))
            Text(st.step, fontSize = 15.sp, color = Mine.colors.textSecondary, textAlign = TextAlign.Center)
        }
        is StockState.Failed -> ErrorState(st.error, null, retry)
        is StockState.NotFound -> MessageState(
            Icons.Rounded.SearchOff, "Не знайшли «${st.query}»", "Ні на сайті, ні у вивантаженні твого магазину.",
        )
        is StockState.NotInExport -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            MessageState(Icons.Rounded.SearchOff, "Немає в залишках", "Штрихкод ${st.code}")
            MineButton("Шукати на сайті", { vm.search(st.code) })
        }
        is StockState.Pick -> {
            Text("Обери товар", Modifier.padding(horizontal = 4.dp), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Mine.colors.textSecondary)
            st.items.forEach { ProductCard(it, onClick = { vm.open(it.urlKey) }) }
        }
        is StockState.InNomenclature -> {
            Text("Зараз немає на жодному складі мережі", Modifier.padding(horizontal = 4.dp), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Mine.colors.textSecondary)
            st.items.forEach { r ->
                MineCard(Modifier.clickable { onQuery(r.siteQuery); vm.search(r.siteQuery) }, padding = 16.dp) {
                    Text(r.title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                    Text(r.ids, fontSize = 14.sp, color = Mine.colors.textSecondary)
                    Text("Шукати на сайті", Modifier.padding(top = 6.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Mine.colors.accent)
                }
            }
        }
        is StockState.NetPick -> {
            Text("Обери товар", Modifier.padding(horizontal = 4.dp), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Mine.colors.textSecondary)
            st.items.forEach { av ->
                MineCard(Modifier.clickable { vm.openNet(av) }, padding = 16.dp) {
                    Text(av.item.name.ifBlank { av.barcode }, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                    ua.chudo.scanner.ui.product.StockBadges(av.item.code, av.item.article, av.barcode, null)
                    Text(netIds(av.item.code, ua.chudo.scanner.data.cleanArticle(av.item.article), av.barcode), fontSize = 14.sp, color = Mine.colors.textSecondary)
                }
            }
        }
        is StockState.Ready -> {
            val net = st.net
            val index = catalog.indexOfFirst { it.barcode == net?.barcode }
            val swipe = if (index >= 0) Modifier.pointerInput(index, catalog) {
                var distance = 0f
                detectHorizontalDragGestures(
                    onDragStart = { distance = 0f },
                    onDragEnd = {
                        val neighbor = when {
                            distance < -64.dp.toPx() -> catalog.getOrNull(index + 1)
                            distance > 64.dp.toPx() -> catalog.getOrNull(index - 1)
                            else -> null
                        }
                        neighbor?.let { onQuery(it.barcode); vm.scanned(it.barcode, keepBack = true) }
                    },
                ) { change, amount -> change.consume(); distance += amount }
            } else Modifier
            Column(Modifier.fillMaxWidth().then(swipe)) { ProductHeader(st.product, st.item, net) }
            if (net != null) {
                NetworkStockCard(net, showNetwork = employee.seesNetworkStock)
                if (vm.networkView && employee.seesNetworkStock) NetworkDistributionCard(NetworkAvailability.byCity(net.item, stores, ownCode ?: net.ownCode), ownCode ?: net.ownCode)
                st.siteAvailable?.let { have -> SiteLine(have) }
                val preparing by vm.labelsProgress.collectAsStateWithLifecycle()
                val note by vm.printNote.collectAsStateWithLifecycle()
                MineButton(
                    preparing ?: "Друкувати цінник", { vm.printNow(net, st.product?.urlKey) }, Modifier.fillMaxWidth(),
                    tone = MineTone.ACCENT, busy = preparing != null,
                )
                note?.let { Text(it, Modifier.padding(horizontal = 4.dp), fontSize = 15.sp, color = Mine.colors.warningText) }
                onOpenProduct?.let { open -> SiteProductLink(net, st.product?.urlKey, vm, open) }
            } else {
                MyShopCard(employee, st, uploaded)
            }
        }
    }
}

private val FILE_TYPES = arrayOf(
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-excel",
    "text/csv",
    "text/comma-separated-values",
    "text/plain",
    "application/octet-stream",
)

/** «Код BOC022446 · Арт. 39217 · 4823077601234». */
private fun netIds(code: String, article: String, barcode: String) =
    article.ifBlank { null }?.let { "Арт. $it" } ?: ""

@Composable
private fun ProductHeader(p: ProductDetails?, item: StockItem?, net: NetAvailability? = null) {
    val m = Mine.colors
    val app = LocalContext.current.chudoApp
    // Фото: з картки сайту, а для товару з 1С — пошуком на сайті за артикулом / штрихкодом (кеш спільний зі списком).
    val own = p?.images?.firstOrNull()
    val barcode = net?.barcode ?: item?.barcode
    val article = net?.item?.article?.ifBlank { null } ?: item?.article ?: p?.article ?: ""
    val image by androidx.compose.runtime.produceState(stockHeaderImage(own, barcode?.let(app.siteImages::cached)), own, barcode) {
        if (own == null && barcode != null) value = stockHeaderImage(null, app.siteImages.image(barcode, article, net?.item?.name ?: item?.name ?: p?.name.orEmpty()))
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ProductImage(
            image,
            Modifier.fillMaxWidth().height(260.dp).border(1.dp, m.line, RoundedCornerShape(16.dp)),
        )
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(p?.name ?: net?.item?.name?.ifBlank { null } ?: item?.name ?: "—", fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, color = m.text, maxLines = 3)
            if (net != null) Text(netIds(net.item.code, ua.chudo.scanner.data.cleanArticle(net.item.article).ifBlank { p?.article.orEmpty() }, net.barcode), fontSize = 16.sp, color = m.textSecondary)
            else (p?.article ?: item?.article)?.let { Text("Арт. $it", fontSize = 16.sp, color = m.textSecondary) }
        }
    }
}

/** Фото шапки товару: своє з картки сайту важливіше за знайдене пошуком. */
internal fun stockHeaderImage(own: String?, found: String?): String? =
    own?.takeIf(String::isNotBlank) ?: found?.takeIf(String::isNotBlank)

@Composable
private fun SiteLine(have: Boolean) {
    val m = Mine.colors
    Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        StatusDot(if (have) m.success else m.outline)
        Spacer(Modifier.width(8.dp))
        Text(if (have) "Є на сайті" else "Немає на сайті", fontSize = 15.sp, color = m.textSecondary)
    }
}

/** Кількість у своєму магазині — великим шрифтом цін (як на цінниках). */
@Composable
private fun MyShopCard(e: Employee, st: StockState.Ready, uploaded: Boolean) {
    val m = Mine.colors
    Surface(shape = Mine.cardShape, color = m.card, contentColor = m.text, border = BorderStroke(1.dp, m.line)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text("У твоєму магазині", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = m.textSecondary)
            val item = st.item
            when {
                item != null -> Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        ua.chudo.scanner.data.stockBig(item.qty, ua.chudo.scanner.data.StockCounts.visible) { it.qty() }, fontFamily = PriceFont, fontWeight = FontWeight.ExtraBold, fontSize = 48.sp, lineHeight = 52.sp,
                        color = if (item.qty > 0) m.success else m.logout,
                    )
                    if (ua.chudo.scanner.data.StockCounts.visible) Text(" шт", Modifier.padding(bottom = 8.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                st.stockError != null -> Text(st.stockError, Modifier.padding(top = 6.dp), fontSize = 15.sp, color = m.warningText)
                !uploaded -> Text("Залишки ще не завантажені адміністратором.", Modifier.padding(top = 6.dp), fontSize = 16.sp)
                else -> Text(
                    "Цього товару немає у вивантаженні (0 шт або інший артикул).",
                    Modifier.padding(top = 6.dp), fontSize = 16.sp, color = m.textSecondary,
                )
            }
            st.siteAvailable?.let { have ->
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(if (have) m.success else m.outline)
                    Spacer(Modifier.width(8.dp))
                    Text(if (have) "Є на сайті" else "Немає на сайті", fontSize = 15.sp, color = m.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun ImportDialog(vm: StockViewModel, e: Employee) {
    val st by vm.import.collectAsStateWithLifecycle()
    when (val s = st) {
        ImportState.Idle -> {}
        ImportState.Reading -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Читаємо файл…") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = {},
        )
        is ImportState.Preview -> AlertDialog(
            onDismissRequest = vm::dismissImport,
            title = { Text("Завантажити залишки?") },
            text = {
                val c = s.parsed.columns
                Column {
                    Text("Позицій: ${s.parsed.rows.size}", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    c.article?.let { Text("Артикул: «$it»") }
                    c.barcode?.let { Text("Штрихкод: «$it»") }
                    c.name?.let { Text("Назва: «$it»") }
                    Text("Кількість: «${c.qty}»")
                    Spacer(Modifier.height(8.dp))
                    s.parsed.rows.take(3).forEach { r ->
                        Text(
                            "${r.article ?: r.barcode} — ${r.qty.qty()}" + (r.name?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall, maxLines = 1,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Залишки магазину «${e.shop}» буде замінено цим файлом.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { vm.upload(s.parsed) }) { Text("Завантажити") } },
            dismissButton = { TextButton(onClick = vm::dismissImport) { Text("Скасувати") } },
        )
        is ImportState.Uploading -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Завантажуємо…") },
            text = {
                Column {
                    if (s.total > 0) LinearProgressIndicator({ s.done.toFloat() / s.total }, Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("Порівнюємо з попереднім вивантаженням і пишемо зміни.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {},
        )
        is ImportState.Done -> AlertDialog(
            onDismissRequest = vm::dismissImport,
            title = { Text("Готово") },
            text = {
                Text(
                    "Позицій у магазині: ${s.result.total}. Змінено: ${s.result.changed}, прибрано: ${s.result.removed}.",
                )
            },
            confirmButton = { TextButton(onClick = vm::dismissImport) { Text("OK") } },
        )
        is ImportState.Failed -> AlertDialog(
            onDismissRequest = vm::dismissImport,
            title = { Text("Не вдалося завантажити") },
            text = { Text(s.message) },
            confirmButton = { TextButton(onClick = vm::dismissImport) { Text("OK") } },
        )
    }
}

/**
 * Пакетний друк: «Змінені з минулого завантаження» і вибрані товари → «Цінники»
 * (один документ на кілька аркушів у «Друк цінників»).
 */

/** Товар сайту для картки залишків: спершу за штрихкодом, потім за артикулом 1С. */
internal suspend fun siteKeyFor(barcode: String, article: String, find: suspend (String) -> String?): String? =
    barcode.trim().takeIf { it.isNotEmpty() }?.let { find(it) }
        ?: article.trim().takeIf { it.isNotEmpty() }?.let { find(it) }

/**
 * Пакет цінників: спершу артикул 1С, потім штрихкод.
 * Сайт штрихкоди не індексує — пошук одразу за штрихкодом може піти в UPCitemdb.
 */
internal suspend fun siteKeyForTag(barcode: String, article: String, find: suspend (String) -> String?): String? {
    val art = article.trim()
    val bc = barcode.trim()
    if (art.isNotEmpty()) find(art)?.let { return it }
    if (bc.isNotEmpty() && !bc.equals(art, ignoreCase = true)) return find(bc)
    return null
}

/** «Товар на сайті · арт. 5785 ›»: картка товару, знайденого за штрихкодом або артикулом. */
@Composable
private fun SiteProductLink(net: NetAvailability, knownKey: String?, vm: StockViewModel, open: (String, String) -> Unit) {
    val m = Mine.colors
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var state by remember(net.barcode) { mutableStateOf<String?>(null) }
    val article = ua.chudo.scanner.data.cleanArticle(net.item.article)
    Row(
        Modifier.fillMaxWidth().heightIn(min = ua.chudo.scanner.ui.theme.ButtonHeight)
            .clickable(enabled = state != "…", role = androidx.compose.ui.semantics.Role.Button) {
                scope.launch {
                    state = "…"
                    val key = knownKey ?: vm.siteKey(net)
                    state = if (key == null) "На сайті не знайшли" else null
                    key?.let { open(it, net.barcode) }
                }
            }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Товар на сайті", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = m.link)
            Text(
                when (state) {
                    "…" -> "Шукаємо…"
                    null -> article.ifBlank { null }?.let { "арт. $it" }.orEmpty()
                    else -> state.orEmpty()
                },
                fontSize = 14.sp, color = if (state != null && state != "…") m.warningText else m.textSecondary,
            )
        }
        Text("›", fontSize = 24.sp, color = m.link)
    }
}
