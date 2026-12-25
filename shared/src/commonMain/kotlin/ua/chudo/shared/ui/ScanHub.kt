package ua.chudo.shared.ui

import ua.chudo.shared.NativeCover
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import ua.chudo.shared.ScannerCamera
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.chudo.shared.BarcodeScannerView
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.data.Cart
import ua.chudo.shared.scanSignal
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

// ---------- Сигнал скану: той самий «пік», що на Android ----------

const val BEEP_RATE = 44_100
const val BEEP_HZ = 1_800.0
const val BEEP_MS = 130

/** Чистий тон ~1,8 кГц на повну гучність, 130 мс, з плавними краями (без клацання). */
fun scanBeepSamples(rate: Int = BEEP_RATE, hz: Double = BEEP_HZ, ms: Int = BEEP_MS): ShortArray {
    val n = rate * ms / 1000
    val fade = rate * 8 / 1000
    return ShortArray(n) { i ->
        val edge = min(1.0, min(i, n - 1 - i) / fade.toDouble())
        (sin(2 * PI * hz * i / rate) * edge * Short.MAX_VALUE).roundToInt().toShort()
    }
}

/** WAV (PCM 16 біт, моно) — для програвача iOS. */
fun scanBeepWav(samples: ShortArray = scanBeepSamples(), rate: Int = BEEP_RATE): ByteArray {
    val data = samples.size * 2
    val out = ByteArray(44 + data)
    fun str(at: Int, s: String) = s.forEachIndexed { i, c -> out[at + i] = c.code.toByte() }
    fun int(at: Int, v: Int) { for (i in 0..3) out[at + i] = (v shr (8 * i)).toByte() }
    fun short(at: Int, v: Int) { out[at] = v.toByte(); out[at + 1] = (v shr 8).toByte() }
    str(0, "RIFF"); int(4, 36 + data); str(8, "WAVE")
    str(12, "fmt "); int(16, 16); short(20, 1); short(22, 1); int(24, rate); int(28, rate * 2); short(32, 2); short(34, 16)
    str(36, "data"); int(40, data)
    samples.forEachIndexed { i, s -> short(44 + i * 2, s.toInt()) }
    return out
}

// ---------- Сканування підряд ----------

/**
 * Скан підряд (кошик): щойно прийнятий код не приймаємо знову, поки він не зникне з кадру на ~0,8 с —
 * як на Android. У режимі «Товар» після скану камера чекає, доки закриють картку.
 */
class ScanGate(private val gapMs: Long = 800) {
    private var blocked: String? = null
    private var seenAt = 0L

    fun accept(code: String, nowMs: Long): Boolean {
        // Той самий код, що досі в кадрі (бачили менш ніж [gapMs] тому), — не додаємо вдруге.
        if (code == blocked && nowMs - seenAt <= gapMs) { seenAt = nowMs; return false }
        blocked = code
        seenAt = nowMs
        return true
    }

    fun reset() { blocked = null }
}

/**
 * Як відкрили сканер: з головної — «Товар» (картка з «Кошик / Цінник / Картка»),
 * з кошика чи цінників — скан підряд саме туди. Вкладок на сканері немає.
 */
enum class ScanTab(val title: String) { PRODUCT("Товар"), CART("Кошик"), PRICE("Цінник") }

/** Набрали в полі сканера штрихкод (лише цифри, від 8) — відкриваємо як скан, без списку. */
internal fun typedBarcode(q: String): Boolean = q.length >= 8 && q.all { it.isDigit() }

/** Скільки знайдених товарів показувати під полем сканера. */
internal const val SCAN_FIND_LIMIT = 100

/** Знайдене під полем сканера; [items] = null — ще шукаємо. */
private data class ScanFind(val query: String, val total: Int, val items: List<FoundItem>?)

private data class FoundItem(val barcode: String, val name: String, val article: String, val code: String, val qty: Double?)

/** Що сказати після скану в режимі «Цінник» — як на Android. */
fun tagScanStatus(name: String?, barcode: String, already: Boolean, copies: Int = 1): String = when {
    name == null -> "Немає в залишках: $barcode"
    already -> "Ще один цінник: $barcode · $copies шт"
    else -> "До цінників: $name"
}

/**
 * Ціна магазину на сканері в режимах «Кошик» і «Цінник»: «У магазині 189 грн»;
 * якщо сайт продає інакше — з позначкою. `null` — ціни магазину ще (або взагалі) немає.
 */
fun scanStorePrice(store: Double?, site: Double?): String? = store?.let {
    "У магазині ${productPrice(it)}" + if (site != null && kotlin.math.abs(site - it) >= 0.01) " · інша, ніж на сайті" else ""
}

private val CameraInk = Color(0xFF14161A)

/**
 * Сканер як на Android: «Товар» — картка з залишком свого магазину прямо на сканері (і смужка «Останні»),
 * «У кошик» — скан підряд у кошик із −/+ і «Скасувати» над камерою, «Цінник» — пакет для друку.
 * Зверху — зум, ліхтарик (де браузер дозволяє)
 * і налаштування сканера.
 */
@Composable
fun ScanHubScreen(employee: Employee, nav: Navigator, initial: ScanTab = ScanTab.PRODUCT) {
    val graph = LocalGraph.current
    // Режим — перемикачем угорі сканера, як у прототипі: «Товар / У цінники / У кошик».
    var tab by remember { mutableStateOf(initial) }
    var code by remember { mutableStateOf<String?>(null) }
    var summary by remember { mutableStateOf<ScanSummary?>(null) }
    var cartStatus by remember { mutableStateOf<String?>(null) }
    var lastCart by remember { mutableStateOf<String?>(null) }
    var settings by remember { mutableStateOf(false) }
    // Відкрите вікно «Друк цінника» з картки товару.
    var printing by remember { mutableStateOf(false) }
    // Поле внизу: штрихкод, артикул або назва; знайдене — замість камери.
    var query by remember { mutableStateOf("") }
    val online = rememberOnline()
    val snapshot by graph.offlineStock.snapshot.collectAsState()
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var error by remember { mutableStateOf<String?>(null) }
    val lines by graph.cart.lines.collectAsState()
    val options by graph.prefs.scanner.collectAsState()
    val tags by graph.tags.items.collectAsState()
    val tagCopies by graph.tags.copies.collectAsState()
    val recent by graph.recentScans.items.collectAsState()
    val caps by ScannerCamera.caps.collectAsState()
    var zoom by remember { mutableStateOf(1f) }
    var torch by remember { mutableStateOf(false) }
    // Камера сама наблизила дрібний код чи ввімкнула ліхтарик у темряві — кнопки показують те саме.
    val auto by ScannerCamera.auto.collectAsState()
    androidx.compose.runtime.LaunchedEffect(auto) { auto?.let { zoom = it.zoom; torch = it.torch } }
    var tagStatus by remember { mutableStateOf<String?>(null) }
    // Друк усього списку цінників прямо зі сканера.
    val labels = rememberLabelPrinter()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val gate = remember { ScanGate() }
    val hold = remember { HiddenCodeHold() }
    val clock = remember { TimeSource.Monotonic.markNow() }
    val currentCode by rememberUpdatedState(code)
    val currentQuery by rememberUpdatedState(query)

    fun accept(raw: String, fromCamera: Boolean = true) {
        val value = raw.trim().ifEmpty { return }
        // Набирають у полі — камера не перебиває список знайденого; відкрите вікно друку — не сканує.
        if (fromCamera && (currentQuery.isNotBlank() || labels.ready != null)) return
        when (tab) {
            // «Сканувати підряд» (як на Android): наступний код одразу оновлює картку; вимкнено — чекаємо «Сканувати далі».
            // Вибір у полі чи в «Останніх» — завжди відкриває картку.
            ScanTab.PRODUCT -> if (!fromCamera || (!hold.blocks(value, clock.elapsedNow().inWholeMilliseconds) && (currentCode == null || (options.continuous && value != currentCode)))) {
                scanSignal(options.sound, options.vibrate)
                code = value
                graph.recentScans.push(value)
                graph.logActivity(employee, ua.chudo.shared.data.ActivityKind.SCAN, "Штрихкод відскановано", value)
            }
            ScanTab.CART -> if (gate.accept(value, clock.elapsedNow().inWholeMilliseconds)) {
                scanSignal(options.sound, options.vibrate)
                graph.cart.add(value)
                lastCart = value
                cartStatus = "Додано: $value"
            }
            ScanTab.PRICE -> if (gate.accept(value, clock.elapsedNow().inWholeMilliseconds)) {
                scanSignal(options.sound, options.vibrate)
                graph.trail.add("scan", "code" to value, "mode" to "Цінник")
                if (graph.tags.contains(value)) {
                    // Повторний скан — ще один цінник цього товару.
                    graph.tags.addCopy(value)
                    tagStatus = tagScanStatus(value, value, already = true, copies = graph.tags.count(value))
                    return
                }
                tagStatus = "Шукаю $value…"
                scope.launch {
                    // Дані 1С: збережені на телефоні залишки, далі мережа.
                    val off = graph.offlineStock.snapshot.value?.byBarcode(value)
                    val c = off?.let { TagCandidate(it.barcode, it.name, it.code, it.article) }
                        ?: employee.let { e -> optional { graph.stock.byBarcode(e.shopId, value) } }
                            ?.let { TagCandidate(it.barcode, it.item.name, it.item.code, it.item.article) }
                    // Поки шукали, той самий код відсканували ще раз — це ще один цінник.
                    if (c != null && !graph.tags.add(c)) graph.tags.addCopy(c.barcode)
                    tagStatus = tagScanStatus(c?.name?.ifBlank { value }, value, already = false)
                }
            }
        }
    }

    LaunchedEffect(code) {
        val c = code ?: return@LaunchedEffect
        summary = null
        summary = loadScanSummary(graph, employee, c) { summary = it } ?: run { nav.replace(Screen.Results(c)); return@LaunchedEffect }
        // «Останні»: назва товару для смужки під камерою.
        summary?.let { graph.recentScans.push(c, it.title, it.article.orEmpty(), it.image) }
    }
    // «Додано: назва» — щойно кошик дізнався назву товару.
    LaunchedEffect(lines) {
        val last = cartStatus?.removePrefix("Додано: ") ?: return@LaunchedEffect
        lines.firstOrNull { it.barcode == last }?.takeIf { it.name.isNotBlank() }?.let {
            cartStatus = "Додано: ${it.name}" + if (it.qty > 1) " · ${it.qty} шт" else ""
        }
    }
    // Пошук у полі: залишки свого магазину на телефоні — одразу; знімка немає — база. Пауза 200 мс між літерами.
    val find by androidx.compose.runtime.produceState<ScanFind?>(null, query, snapshot, online) {
        val q = query.trim()
        if (q.length < 2 || typedBarcode(q)) { value = null; return@produceState }
        kotlinx.coroutines.delay(200)
        val snap = snapshot
        value = if (snap != null) {
            val all = ua.chudo.shared.data.StockRows.filter(snap.ownLines, q)
            ScanFind(q, all.size, all.take(SCAN_FIND_LIMIT).map { FoundItem(it.barcode, it.name, it.article, it.code, it.qty) })
        } else if (online && graph.stock.available) {
            value = ScanFind(q, 0, null)
            val all = optional { graph.stock.search(employee.shopId, q) }.orEmpty()
            ScanFind(q, all.size, all.take(SCAN_FIND_LIMIT).map { FoundItem(it.barcode, it.item.name, it.item.article, it.item.code, it.own) })
        } else ScanFind(q, 0, emptyList())
        // Ціни магазину для всього списку — одним запитом.
        val codes = value?.items?.map { it.code }.orEmpty()
        if (codes.isNotEmpty() && online && graph.stock.available) optional { graph.stock.loadPrices(codes) }
    }
    fun pick(barcode: String) { query = ""; keyboard?.hide(); accept(barcode, fromCamera = false) }
    /** «Пошук» на клавіатурі: штрихкод — як скан; один товар — його картка; нічого — пошук на сайті. */
    fun submit() {
        val q = query.trim().ifEmpty { return }
        val f = find?.takeIf { it.query == q }?.items
        when {
            typedBarcode(q) -> pick(q)
            f != null && f.size == 1 -> pick(f.first().barcode)
            f != null && f.isEmpty() -> { keyboard?.hide(); nav.go(Screen.Results(q)) }
            else -> keyboard?.hide()
        }
    }
    val searching = query.isNotBlank()

    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0D0F12))) {
        // Картка товару — не вище 60% екрана (далі прокрутка): на невисоких екранах інакше вікно камери стискалось у смужку.
        val sheetMax = maxHeight * 0.6f
        // Список цінників — до третини екрана, далі гортається: камера лишається видимою.
        val listMax = maxHeight * 0.3f
        // Браузер: відео камери — у вікні між панеллю й кнопками (нижче); телефон — на весь екран.
        val web = cameraInWindow(ua.chudo.shared.platformName)
        if (!web) BarcodeScannerView(Modifier.fillMaxSize(), onCode = ::accept, onUnavailable = { error = it })
        // Рамка — лише над живою камерою (iOS); у вебі вікно камери саме є рамкою.
        if (!web) ScanFrame(Modifier.align(Alignment.Center), hit = code != null)
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                CameraRound("Закрити", onClick = { nav.back() }) { Icon(Icons.Rounded.Close, null, tint = it) }
                // Заголовок за режимом, як у прототипі; не вміщається — переноситься, кнопки не зсуває.
                Text(
                    scanTitle(tab), Modifier.weight(1f), color = Color.White, fontSize = 18.sp, lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (caps.maxZoom >= 2f) CameraRound("Зум ${zoomLabel(zoom)}", active = zoom > 1f, onClick = {
                    zoom = ScannerCamera.nextZoom(zoom, caps.maxZoom)
                    ScannerCamera.setZoom(zoom)
                }) { Text(zoomLabel(zoom), color = it, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                if (caps.torch) CameraRound("Ліхтарик", active = torch, onClick = {
                    torch = !torch
                    ScannerCamera.setTorch(torch)
                }) { Icon(Icons.Rounded.FlashlightOn, null, tint = it) }
                CameraRound("Налаштування сканера", onClick = { settings = true }) { Icon(Icons.Rounded.Settings, null, tint = it) }
            }
            if (!searching) ScanModeChips(tab) {
                tab = it
                code = null; summary = null; tagStatus = null; cartStatus = null
            }
            if (tab == ScanTab.CART) CameraPill("У кошику ${Cart.units(lines)} шт", Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
            val c = code
            if (searching && c == null) {
                // Набирають назву — знайдене замість камери.
                ScanFindPanel(find, query.trim(), online, onPick = ::pick, onSite = { keyboard?.hide(); nav.go(Screen.Results(it)) },
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp))
            } else if (web) Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp)) {
                // У браузері відео камери — окремий шар поверх застосунку: під налаштуваннями
                // його не сховати, тож під налаштуваннями й вікном друку цінника камеру вимикаємо
                // (інакше картинка камери закриває екран).
                if (!settings && !printing && labels.ready == null) BarcodeScannerView(Modifier.fillMaxSize(), onCode = ::accept, onUnavailable = { error = it })
            } else Spacer(Modifier.weight(1f))
            if (tab == ScanTab.PRODUCT && c != null) {
                val inCart = lines.firstOrNull { it.barcode == c }?.qty ?: 0
                val tag = tagFor(graph, c, summary)
                ScanSheet(
                    c, summary, nav, Modifier.heightIn(max = sheetMax),
                    inCart = inCart, tagged = tags.any { it.barcode == c }, canTag = tag != null, tagCount = tagCopies[c] ?: 1,
                    tagsTotal = tags.size, onOpenTags = { nav.go(Screen.Labels) },
                    continuous = options.continuous,
                    onPrinting = { printing = it },
                    onNext = { code = null; summary = null },
                    onCart = { graph.cart.add(c) },
                    // Уже в цінниках — ще один цінник цього товару.
                    onTag = { if (graph.tags.contains(c)) graph.tags.addCopy(c) else tag?.let(graph.tags::add) },
                    onHide = {
                        hold.hide(c, clock.elapsedNow().inWholeMilliseconds)
                        code = null; summary = null
                    },
                )
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Кошик: останній доданий товар із −/+ і «Скасувати» — без переходу в кошик.
                    val cartLine = lastCart?.let { b -> lines.firstOrNull { it.barcode == b } }
                    if (!searching && tab == ScanTab.CART && cartLine != null) {
                        LastCartCard(
                            cartLine,
                            onQty = { graph.cart.setQty(cartLine.barcode, it) },
                            onUndo = {
                                graph.cart.setQty(cartLine.barcode, cartLine.qty - 1)
                                if (cartLine.qty <= 1) lastCart = null
                                cartStatus = null
                                gate.reset()
                            },
                            modifier = Modifier.padding(bottom = 12.dp),
                        )
                    }
                    // Цінники: усе відскановане з кількістю й ціною магазину — видно й правиться прямо тут.
                    if (!searching) {
                        if (tab == ScanTab.PRICE && tags.isNotEmpty()) TagScanList(
                            tags, tagCopies, enabled = labels.progress == null, maxList = listMax,
                            onCopies = graph.tags::setCopies, onRemove = { graph.tags.remove(it); tagStatus = null },
                            onOpen = { nav.replace(Screen.Labels) }, modifier = Modifier.padding(bottom = 12.dp),
                        )
                        if (tab == ScanTab.PRODUCT && recent.isNotEmpty() && error == null) {
                            RecentStrip(recent, onPick = { accept(it, fromCamera = false) }, modifier = Modifier.padding(bottom = 12.dp))
                        }
                        // Додали з картки в кошик чи цінники — звідси туди й перейти.
                        if (tab == ScanTab.PRODUCT && (lines.isNotEmpty() || tags.isNotEmpty())) Row(
                            Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (lines.isNotEmpty()) CameraChip("Кошик · ${Cart.units(lines)}") { nav.go(Screen.Cart) }
                            if (tags.isNotEmpty()) CameraChip("Цінники · ${tags.size}") { nav.go(Screen.Labels) }
                        }
                        val hint = error ?: when (tab) {
                            ScanTab.CART -> if (cartLine == null) cartStatus ?: "Скануйте товари підряд" else null
                            ScanTab.PRICE -> labels.progress ?: tagStatus ?: labels.note ?: if (tags.isEmpty()) "Скануйте товари підряд — список з'явиться тут" else null
                            ScanTab.PRODUCT -> "Наведіть на штрихкод — скан спрацює сам"
                        }
                        if (hint != null) Text(hint, Modifier.padding(bottom = 12.dp), color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center, maxLines = 2)
                        when (tab) {
                            ScanTab.CART -> CameraAction("Кошик · ${Cart.units(lines)}", Modifier.fillMaxWidth().padding(bottom = 10.dp), light = true) { nav.replace(Screen.Cart) }
                            ScanTab.PRICE -> if (tags.isEmpty()) CameraAction("Список цінників", Modifier.fillMaxWidth().padding(bottom = 10.dp), light = true) { nav.replace(Screen.Labels) }
                            else CameraAction("Друкувати · ${tagsWord(labelTotal(tags.map { it.barcode }, tagCopies))}", Modifier.fillMaxWidth().padding(bottom = 10.dp), light = true) {
                                tagStatus = null
                                labels.prepare(tags)
                            }
                            ScanTab.PRODUCT -> Unit
                        }
                    }
                    ScanSearchField(query, { query = it }, ::submit)
                }
            }
        }
    }
    LabelPrinterSheet(labels)
    if (settings) ScannerOptionsSheet(
        options,
        vibrationAvailable = !ua.chudo.shared.platformName.startsWith("Web"),
        onChange = { graph.prefs.setScanner(it) },
        onClose = { settings = false },
    )
}

private fun zoomLabel(z: Float): String = "${(z * 10).toInt() / 10.0}".removeSuffix(".0") + "×"

/** Кругла кнопка над камерою; [active] — увімкнено (білий фон). */
@Composable
private fun CameraRound(label: String, active: Boolean = false, onClick: () -> Unit, content: @Composable (Color) -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(48.dp).semantics { contentDescription = label; selected = active },
        shape = CircleShape,
        color = if (active) Color.White else Color.White.copy(alpha = 0.14f),
    ) {
        Box(contentAlignment = Alignment.Center) { content(if (active) Color(0xFF111111) else Color.White) }
    }
}

@Composable
private fun CameraPill(text: String, modifier: Modifier) {
    Text(
        text, modifier.background(CameraInk.copy(alpha = 0.72f), RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
        color = Color.White, fontSize = 15.sp,
    )
}

/** Невелика пігулка-перехід над полем: «Кошик · 3», «Цінники · 2». */
@Composable
private fun CameraChip(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = Modifier.heightIn(min = 40.dp), shape = RoundedCornerShape(50),
        color = CameraInk.copy(alpha = 0.8f), contentColor = Color.White, border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
    ) {
        Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) { Text(text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
    }
}

/** Одне поле внизу сканера: штрихкод, артикул або назва. Набрали щось — рамка помаранчева, є «×». */
@Composable
private fun ScanSearchField(value: String, onChange: (String) -> Unit, onSubmit: () -> Unit) {
    val accent = Mine.colors.accent
    val shape = RoundedCornerShape(50)
    val hint = "Штрихкод, артикул або назва"
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(shape).background(CameraInk.copy(alpha = 0.85f))
            .border(1.5.dp, if (value.isNotEmpty()) accent else Color.White.copy(alpha = 0.18f), shape)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = Color.White.copy(alpha = 0.7f))
        Spacer(Modifier.width(12.dp))
        androidx.compose.foundation.text.BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = fieldTextStyle(17.sp, typedColor(Color.White)),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(accent),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onSubmit() }),
            modifier = Modifier.weight(1f).typing(value, onChange, ImeAction.Search, onSubmit, Color.White, accent, fontSize = 17f)
                .semantics { contentDescription = hint },
            decorationBox = { inner ->
                if (value.isEmpty()) Text(hint, fontSize = 17.sp, color = Color.White.copy(alpha = 0.55f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                inner()
            },
        )
        if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Rounded.Close, "Очистити", tint = Color.White) }
    }
}

/** Знайдене за назвою чи артикулом — на місці камери: «4 товари», фото, назва, артикул, ціна, залишок. */
@Composable
private fun ScanFindPanel(find: ScanFind?, query: String, online: Boolean, onPick: (String) -> Unit, onSite: (String) -> Unit, modifier: Modifier) {
    val m = Mine.colors
    Surface(modifier, shape = RoundedCornerShape(24.dp), color = m.card, contentColor = m.text) {
        val items = find?.takeIf { it.query == query }?.items
        when {
            typedBarcode(query) -> FindNote("Штрихкод — натисніть «Пошук» на клавіатурі")
            query.length < 2 -> FindNote("Ще кілька літер…")
            items == null -> Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = m.accent)
                Text("Шукаю…", fontSize = 15.sp, color = m.textSecondary)
            }
            items.isEmpty() -> Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("У залишках магазину «$query» немає", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                SheetButton("Шукати на сайті", Modifier.fillMaxWidth(), primary = true) { onSite(query) }
            }
            else -> androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize()) {
                item {
                    val total = find.total
                    Text(
                        goodsCount(total) + if (total > items.size) " · показано ${items.size}" else "",
                        Modifier.fillMaxWidth().background(m.bg).padding(horizontal = 16.dp, vertical = 12.dp),
                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary,
                    )
                }
                items(items.size, key = { items[it].barcode }) { i ->
                    val f = items[i]
                    StockProductRow(f.barcode, f.name, f.article, f.code, f.qty, online, divider = i < items.lastIndex) { onPick(f.barcode) }
                }
            }
        }
    }
}

@Composable
private fun FindNote(text: String) {
    Text(text, Modifier.padding(20.dp), fontSize = 15.sp, color = Mine.colors.textSecondary)
}

/** Товар для цінника з картки скану: дані 1С (залишки в мережі чи на телефоні). Без 1С цінник не зробити. */
private fun tagFor(graph: AppGraph, code: String, s: ScanSummary?): TagCandidate? =
    s?.net?.item?.let { TagCandidate(code, it.name, it.code, it.article) }
        ?: graph.offlineStock.snapshot.value?.byBarcode(code)?.let { TagCandidate(it.barcode, it.name, it.code, it.article) }

/** Останній доданий у кошик: назва, ціна, −/+ і «Скасувати» (прибрати цей скан). */
@Composable
private fun LastCartCard(line: ua.chudo.shared.data.CartLine, onQty: (Int) -> Unit, onUndo: () -> Unit, modifier: Modifier) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = Color.White, contentColor = Color(0xFF111111)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(if (line.loading) "Шукаю товар…" else line.name.ifBlank { line.barcode }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val price = line.priceKop?.let { Cart.money(it * line.qty) }
                Text(listOfNotNull(price, line.barcode).joinToString(" · "), fontSize = 14.sp, color = Color(0xFF6B7280), maxLines = 1)
                ScanStorePriceText(line.code1C, line.priceKop?.let { it / 100.0 })
                Text("Скасувати", Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onUndo).padding(vertical = 4.dp),
                    color = Color(0xFFD93025), fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            Stepper(line.qty, onChange = onQty)
        }
    }
}

/**
 * «У цінники»: усе відскановане прямо на сканері — останній товар угорі, у кожного −/+ (скільки цінників).
 * «−» на одному цінникові прибирає товар; «Очистити» питає ще раз тим самим місцем.
 */
@Composable
private fun TagScanList(
    items: List<TagCandidate>, copies: Map<String, Int>, enabled: Boolean, maxList: androidx.compose.ui.unit.Dp,
    onCopies: (String, Int) -> Unit, onRemove: (Set<String>) -> Unit, onOpen: () -> Unit, modifier: Modifier,
) {
    val codes = items.map { it.barcode }
    var confirm by remember(codes) { mutableStateOf(false) }
    val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
    // Новий чи повторний скан — угорі списку: показуємо його, навіть якщо список прогорнули.
    LaunchedEffect(codes.lastOrNull(), codes.size) { scroll.scrollToItem(0) }
    val ink = Color(0xFF111111)
    val bad = Color(0xFFD93025)
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = Color.White, contentColor = ink) {
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tagListTitle(codes, copies), Modifier.weight(1f), fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
                if (confirm) androidx.compose.material3.TextButton(onClick = { confirm = false }) { Text("Ні", color = ink, fontSize = 15.sp) }
                else androidx.compose.material3.TextButton(onClick = onOpen, enabled = enabled) { Text("Список", color = ink, fontSize = 15.sp) }
                androidx.compose.material3.TextButton(onClick = { if (confirm) onRemove(codes.toSet()) else confirm = true }, enabled = enabled) {
                    Text(if (confirm) "Так, очистити" else "Очистити", color = bad, fontSize = 15.sp)
                }
            }
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = maxList), state = scroll) {
                items(items.size, key = { items[items.lastIndex - it].barcode }) { i ->
                    val tag = items[items.lastIndex - i]
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFF1F3F5)))
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(tag.name.ifBlank { tag.barcode }, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                ua.chudo.shared.data.cleanArticle(tag.article).ifBlank { null }?.let { "арт. $it" } ?: tag.barcode,
                                fontSize = 13.sp, color = Color(0xFF6B7280), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            ScanStorePriceText(tag.code, null)
                        }
                        Stepper(copies[tag.barcode] ?: 1, onChange = { n -> if (enabled) { if (n < 1) onRemove(setOf(tag.barcode)) else onCopies(tag.barcode, n) } })
                    }
                }
            }
        }
    }
}

/** «У магазині 189 грн» за кодом 1С — у картках «Кошика» й «Цінника» на сканері. */
@Composable
private fun ScanStorePriceText(code1C: String?, site: Double?) {
    scanStorePrice(rememberStorePrice(code1C), site)?.let {
        Text(it, Modifier.padding(top = 2.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** −  N  + : великі кнопки під палець. */
@Composable
internal fun Stepper(value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StepButton("−", "Менше") { onChange(value - 1) }
        Text("$value", Modifier.width(44.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        StepButton("+", "Більше") { onChange(value + 1) }
    }
}

@Composable
private fun StepButton(sign: String, label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = Modifier.size(44.dp).semantics { contentDescription = label },
        shape = CircleShape, color = Color(0xFFF1F3F5), contentColor = Color(0xFF111111),
    ) {
        Box(contentAlignment = Alignment.Center) { Text(sign, fontSize = 22.sp, fontWeight = FontWeight.Medium) }
    }
}

/** «Останні»: до 10 недавніх сканів, дотик — знову відкрити картку. */
@Composable
private fun RecentStrip(items: List<ua.chudo.shared.data.RecentScan>, onPick: (String) -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxWidth()) {
        Text("Останні", Modifier.padding(start = 4.dp, bottom = 6.dp), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { r ->
                Surface(
                    onClick = { onPick(r.barcode) }, shape = RoundedCornerShape(14.dp),
                    color = CameraInk.copy(alpha = 0.8f), contentColor = Color.White,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                ) {
                    // Як картка товару: фото, назва, артикул (чи штрихкод).
                    Row(Modifier.width(232.dp).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ScanThumb(r.image, 56.dp, barcode = r.barcode, article = r.article, name = r.name)
                        Column(Modifier.weight(1f)) {
                            Text(r.name.ifBlank { r.barcode }, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(recentSubtitle(r), fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** Налаштування просто на сканері: звук, вібрація, підряд — те саме, що в «Профіль → Сканер». */
@Composable
private fun ScannerOptionsSheet(
    options: ua.chudo.shared.data.ScannerOptions,
    vibrationAvailable: Boolean,
    onChange: (ua.chudo.shared.data.ScannerOptions) -> Unit,
    onClose: () -> Unit,
) {
    NativeCover { AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Сканер") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OptionSwitch("Звук «пік»", "Сигнал після кожного скану", options.sound) { onChange(options.copy(sound = it)) }
                if (vibrationAvailable) OptionSwitch("Вібрація", "Відчутний відгук після скану", options.vibrate) { onChange(options.copy(vibrate = it)) }
                OptionSwitch("Сканувати підряд", "Наступний код одразу оновлює картку товару", options.continuous) { onChange(options.copy(continuous = it)) }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text("Готово") } },
    ) }
}

@Composable
private fun OptionSwitch(title: String, note: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(value, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(note, fontSize = 13.sp, color = Color(0xFF6B7280))
        }
        androidx.compose.material3.Switch(checked = value, onCheckedChange = null)
    }
}

@Composable
private fun ScanFrame(modifier: Modifier, hit: Boolean) {
    // Як у прототипі: лише чотири помаранчеві кути (зелені — щойно зчитано).
    val corner = if (hit) Color(0xFF34C759) else Mine.colors.accent
    Box(
        modifier.size(width = 290.dp, height = 170.dp).drawBehind {
            val w = 4.dp.toPx(); val len = 38.dp.toPx(); val r = 14.dp.toPx()
            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            val h = w / 2
            listOf(0f to 0f, size.width to 0f, 0f to size.height, size.width to size.height).forEach { (x, y) ->
                val sx = if (x == 0f) 1f else -1f; val sy = if (y == 0f) 1f else -1f
                val ox = x + sx * h; val oy = y + sy * h
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(ox, oy + sy * len)
                    lineTo(ox, oy + sy * r)
                    quadraticTo(ox, oy, ox + sx * r, oy)
                    lineTo(ox + sx * len, oy)
                }
                drawPath(p, corner, style = stroke)
            }
        },
    )
}

@Composable
private fun CameraAction(title: String, modifier: Modifier, light: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = modifier.height(56.dp), shape = RoundedCornerShape(50),
        color = if (light) Color.White else CameraInk.copy(alpha = 0.72f),
        contentColor = if (light) Color(0xFF111111) else Color.White,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
    ) {
        Box(contentAlignment = Alignment.Center) { Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium) }
    }
}

/**
 * Картка товару на сканері: фото, назва, ціна сайту й магазину, залишок свого магазину;
 * «Кошик» (+1, лишаємось на сканері), «Цінник» (у пакет цінників), «Картка», «Сканувати далі».
 * Дотик до товару — повна картка; потягнути вниз (чи дотик до ручки) — картка зникає, видно камеру.
 */
@Composable
private fun ScanSheet(
    code: String, s: ScanSummary?, nav: Navigator, modifier: Modifier = Modifier,
    inCart: Int, tagged: Boolean, canTag: Boolean, tagCount: Int = 1,
    /** Скільки товарів у списку цінників («Цінники · N»). */
    tagsTotal: Int = 0, onOpenTags: () -> Unit = {},
    /** «Сканувати підряд»: наступний код сам оновлює картку — кнопка «Сканувати далі» не потрібна. */
    continuous: Boolean = false,
    /** Вікно друку цінника відкрилось (true) чи закрилось (false) — у браузері на цей час ховаємо камеру. */
    onPrinting: (Boolean) -> Unit = {},
    onNext: () -> Unit, onCart: () -> Unit, onTag: () -> Unit, onHide: () -> Unit,
) {
    // Жест «вниз»: картка їде за пальцем; відпустили нижче порогу чи швидко змахнули — прибираємо, інакше повертаємо.
    var drag by remember(code) { mutableStateOf(0f) }
    val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { SHEET_HIDE_DRAG.toPx() }
    val dragState = androidx.compose.foundation.gestures.rememberDraggableState { d -> drag = (drag + d).coerceAtLeast(0f) }
    val swipe = Modifier.draggable(
        dragState, androidx.compose.foundation.gestures.Orientation.Vertical,
        onDragStopped = { v -> if (sheetShouldHide(drag, v, threshold)) onHide() else drag = 0f },
    )
    Surface(
        modifier.fillMaxWidth().offset { androidx.compose.ui.unit.IntOffset(0, drag.roundToInt()) },
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), color = Mine.colors.card, contentColor = Mine.colors.text,
    ) {
        Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            // Ручка: потягнути вниз або торкнутися — сховати картку.
            Box(
                Modifier.fillMaxWidth().height(44.dp).then(swipe).clickable(onClickLabel = "Сховати картку", onClick = onHide),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(width = 44.dp, height = 5.dp).background(Color(0xFFC4C7CC), RoundedCornerShape(50))) }
            if (s == null) {
                Text("Шукаємо товар…", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp))
                return@Column
            }
            val key = s.urlKey
            val storePrice = rememberStorePrice(s.net?.item?.code)
            // Товар: фото, назва, коди; дотик — повна картка (сайту, а без сайту — довідка 1С). Тягнеться вниз теж.
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).then(swipe)
                    .clickable(onClickLabel = "Відкрити картку") { nav.go(if (key != null) Screen.Product(key, null, code) else Screen.ScanResult(code)) },
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                ScanThumb(s.image, 72.dp, barcode = code, article = s.article.orEmpty(), name = s.title, code = s.net?.item?.code.orEmpty())
                Column(Modifier.weight(1f)) {
                    Text(s.title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(s.article?.let { "арт. $it" }, code).joinToString(" · "), fontSize = 13.sp, color = Mine.colors.textSecondary, maxLines = 1)
                }
            }
            // Картку показали одразу з даних на телефоні — тонка смужка, поки догружаємо сайт.
            if (s.loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp))
            // Ціна магазину ліворуч і залишок праворуч — великими, як у прототипі.
            ScanPriceStock(storePrice, s.net?.own, Modifier.padding(top = 14.dp))
            // Три кнопки, як у прототипі: «Цінник · У кошик · Детальніше»; не вміщаються — «Детальніше» нижче.
            var printing by remember(code) { mutableStateOf(false) }
            if (!s.loading || key != null) {
                val open = { nav.go(if (key != null) Screen.Product(key, null, code) else Screen.ScanResult(code)) }
                ScanCardButtons(
                    tag = if (storePrice != null) ({ printing = true }) else null,
                    cartLabel = if (inCart > 0) "У кошику · $inCart" else "У кошик", inCart = inCart > 0, onCart = onCart,
                    detailsLabel = "Детальніше", onDetails = open, modifier = Modifier.padding(top = 16.dp),
                )
            }
            if (printing) {
                val tag = ua.chudo.shared.print.TagData.merge(
                    ua.chudo.shared.print.TagData.Site(s.title, s.article, s.price?.finalPrice, s.price?.regularPrice),
                    s.net?.let { ua.chudo.shared.print.TagData.OneC(it.barcode, it.item.name, it.item.code, it.item.article) },
                    code, storePrice,
                )
                PrintSheet(listOf(tag), onDismiss = { printing = false }, onDone = { printing = false })
                // Закрили вікно чи саму картку (новий код, «сховати») — камера знову видна.
                val reportPrinting by androidx.compose.runtime.rememberUpdatedState(onPrinting)
                androidx.compose.runtime.DisposableEffect(Unit) {
                    reportPrinting(true)
                    onDispose { reportPrinting(false) }
                }
            }
            if (!continuous) {
                Spacer(Modifier.height(10.dp))
                SheetButton("Сканувати далі", Modifier.fillMaxWidth(), onClick = onNext)
            }
            s.stamp?.let { Text(it, Modifier.fillMaxWidth().padding(top = 10.dp), fontSize = 15.sp, textAlign = TextAlign.Center) }
        }
    }
}

/** Фото товару на білому квадраті (видно повністю); адреси немає — шукаємо в копії сайту. */
@Composable
private fun ScanThumb(
    url: String?, size: androidx.compose.ui.unit.Dp,
    barcode: String = "", article: String = "", name: String = "", code: String = "",
) = ProductPhoto(url, size, barcode = barcode, article = article, name = name, code = code, radius = 12.dp)

@Composable
private fun SheetButton(
    label: String, modifier: Modifier, primary: Boolean = false, marked: Boolean = false, enabled: Boolean = true,
    /** Галочка перед назвою (значком: у шрифті застосунку немає символу «✓» — у браузері був квадратик). */
    check: Boolean = false,
    onClick: () -> Unit,
) {
    // Як у прототипі: помаранчева головна, решта — сірі капсули без рамки (позначена — тональна).
    val m = Mine.colors
    Surface(
        onClick = onClick, enabled = enabled, modifier = modifier.height(52.dp), shape = RoundedCornerShape(50),
        color = when { primary -> m.accent; marked -> m.accentTone; else -> m.fill },
        contentColor = when {
            primary -> m.onAccent
            !enabled -> m.textTertiary
            marked -> m.link
            else -> m.text
        },
    ) {
        Row(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (check) Icon(Icons.Rounded.Check, null, Modifier.padding(end = 4.dp).size(20.dp))
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}


/**
 * Камера — у вікні між кнопками, а не на весь екран: у браузері відео — окремий шар поверх застосунку,
 * і на весь екран воно закриває всі кнопки сканера. На телефоні (iOS) камера — під інтерфейсом, на весь екран.
 */
internal fun cameraInWindow(platform: String): Boolean = platform.startsWith("Web")

/** Наскільки потягнути картку вниз, щоб вона зникла. */
internal val SHEET_HIDE_DRAG = 96.dp

/** Відпустили картку: зникає, якщо стягнули нижче порогу або швидко змахнули вниз (px/с). */
internal fun sheetShouldHide(dragPx: Float, velocity: Float, thresholdPx: Float): Boolean =
    dragPx >= thresholdPx || (dragPx > 0f && velocity > 1200f)

/**
 * Картку сховали, а товар ще в кадрі — той самий код не відкриває її знову [holdMs] мс.
 * Інший код, «Останні» чи «Ввести код» — одразу.
 */
class HiddenCodeHold(private val holdMs: Long = 3000) {
    private var code: String? = null
    private var at = 0L
    fun hide(code: String, now: Long) { this.code = code; at = now }
    fun blocks(value: String, now: Long): Boolean = value == code && now - at < holdMs
}

/** Другий рядок у «Останні»: «арт. X», а без артикула — штрихкод. */
internal fun recentSubtitle(r: ua.chudo.shared.data.RecentScan): String = r.article.takeIf { it.isNotBlank() }?.let { "арт. $it" } ?: r.barcode
