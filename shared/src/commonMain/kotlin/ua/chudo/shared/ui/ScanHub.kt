package ua.chudo.shared.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Settings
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

/** Режими сканера — перемикаються на місці, без нового екрана (як на Android). */
enum class ScanTab(val title: String) { PRODUCT("Товар"), CART("Кошик"), PRICE("Цінник"), RECOUNT("Перерахунок") }

/**
 * Що каже 1С про відсканований у «Перерахунку» товар: спершу знімок свого магазину на пристрої (миттєво, і без мережі),
 * далі база. Немає мережі — лишаємо «Перевіряємо…», перевіримо в «Підсумку».
 */
internal suspend fun resolveRecount(graph: AppGraph, employee: Employee, barcode: String) {
    graph.offlineStock.snapshot.value?.takeIf { it.shopId == employee.shopId }?.byBarcode(barcode)?.let {
        graph.recount.resolve(barcode, found = true, name = it.name, article = it.article, expected = it.qty)
        return
    }
    if (!graph.stock.available) return
    val net = try {
        graph.stock.byBarcode(employee.shopId, barcode)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Throwable) {
        return
    }
    if (net == null) graph.recount.resolve(barcode, found = false)
    else graph.recount.resolve(barcode, found = true, name = net.item.name, article = net.item.article, expected = net.own ?: 0.0)
}

/** Що сказати після скану в режимі «Цінник» — як на Android. */
fun tagScanStatus(name: String?, barcode: String, already: Boolean): String = when {
    name == null -> "Немає в 1С: $barcode"
    already -> "Уже в цінниках: $barcode"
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
    var tab by remember { mutableStateOf(initial) }
    var code by remember { mutableStateOf<String?>(null) }
    var summary by remember { mutableStateOf<ScanSummary?>(null) }
    var cartStatus by remember { mutableStateOf<String?>(null) }
    var lastCart by remember { mutableStateOf<String?>(null) }
    var manual by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val lines by graph.cart.lines.collectAsState()
    val options by graph.prefs.scanner.collectAsState()
    val tags by graph.tags.items.collectAsState()
    val recent by graph.recentScans.items.collectAsState()
    val caps by ScannerCamera.caps.collectAsState()
    var zoom by remember { mutableStateOf(1f) }
    var torch by remember { mutableStateOf(false) }
    var tagStatus by remember { mutableStateOf<String?>(null) }
    var lastTag by remember { mutableStateOf<TagCandidate?>(null) }
    val recount by graph.recount.lines.collectAsState()
    var lastRecount by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val gate = remember { ScanGate() }
    val clock = remember { TimeSource.Monotonic.markNow() }
    val currentTab by rememberUpdatedState(tab)
    val currentCode by rememberUpdatedState(code)

    fun accept(raw: String) {
        val value = raw.trim().ifEmpty { return }
        when (currentTab) {
            // «Сканувати підряд» (як на Android): наступний код одразу оновлює картку; вимкнено — чекаємо «Сканувати далі».
            ScanTab.PRODUCT -> if (currentCode == null || (options.continuous && value != currentCode)) {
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
                    lastTag = graph.tags.items.value.firstOrNull { it.barcode == value }
                    tagStatus = tagScanStatus(value, value, already = true)
                    return
                }
                tagStatus = "Шукаю $value…"
                scope.launch {
                    // Дані 1С: збережені на телефоні залишки, далі мережа.
                    val off = graph.offlineStock.snapshot.value?.byBarcode(value)
                    val c = off?.let { TagCandidate(it.barcode, it.name, it.code, it.article) }
                        ?: employee.let { e -> optional { graph.stock.byBarcode(e.shopId, value) } }
                            ?.let { TagCandidate(it.barcode, it.item.name, it.item.code, it.item.article) }
                    c?.let(graph.tags::add)
                    lastTag = c
                    tagStatus = tagScanStatus(c?.name?.ifBlank { value }, value, already = false)
                }
            }
            // Перерахунок: кожен скан — +1; той самий код, поки в кадрі, — один раз (як у кошику).
            ScanTab.RECOUNT -> if (gate.accept(value, clock.elapsedNow().inWholeMilliseconds)) {
                scanSignal(options.sound, options.vibrate)
                graph.trail.add("scan", "code" to value, "mode" to "Перерахунок")
                val known = graph.recount.lines.value.firstOrNull { it.barcode == value }
                graph.recount.add(value)
                lastRecount = value
                if (known == null || known.expected == null && known.inStock == null) scope.launch { resolveRecount(graph, employee, value) }
            }
        }
    }

    LaunchedEffect(code) {
        val c = code ?: return@LaunchedEffect
        summary = null
        summary = loadScanSummary(graph, employee, c) ?: run { nav.replace(Screen.Results(c)); return@LaunchedEffect }
        // «Останні»: назва товару для смужки під камерою.
        summary?.title?.let { graph.recentScans.push(c, it) }
    }
    // «Додано: назва» — щойно кошик дізнався назву товару.
    LaunchedEffect(lines) {
        val last = cartStatus?.removePrefix("Додано: ") ?: return@LaunchedEffect
        lines.firstOrNull { it.barcode == last }?.takeIf { it.name.isNotBlank() }?.let {
            cartStatus = "Додано: ${it.name}" + if (it.qty > 1) " · ${it.qty} шт" else ""
        }
    }
    // Новий режим — зум і ліхтарик лишаються, а скан починається з чистого аркуша.
    fun switchTo(t: ScanTab) { tab = t; code = null; summary = null; gate.reset() }

    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0D0F12))) {
        // Картка товару — не вище 60% екрана (далі прокрутка): на невисоких екранах інакше вікно камери стискалось у смужку.
        val sheetMax = maxHeight * 0.6f
        // Браузер: відео камери — у вікні між панеллю й кнопками (нижче); телефон — на весь екран.
        val web = ua.chudo.shared.platformName.startsWith("Web")
        if (!web) BarcodeScannerView(Modifier.fillMaxSize(), onCode = ::accept, onUnavailable = { error = it })
        // Рамка — лише над живою камерою (iOS); у вебі вікно камери саме є рамкою.
        if (!web) ScanFrame(Modifier.align(Alignment.Center), hit = code != null)
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                CameraRound("Закрити", onClick = { nav.back() }) { Icon(Icons.Rounded.Close, null, tint = it) }
                Spacer(Modifier.weight(1f))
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
            ScanModes(tab, ::switchTo, Modifier.padding(horizontal = 12.dp))
            if (tab == ScanTab.RECOUNT && recount.isNotEmpty()) CameraPill(
                "Порахували ${ua.chudo.shared.data.Recount.units(recount)} шт · ${recount.size} товарів",
                Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp),
            )
            if (tab == ScanTab.CART) CameraPill("У кошику ${Cart.units(lines)} шт", Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
            if (web) Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp)) {
                // У браузері відео камери — окремий шар поверх застосунку: під «Ввести код» і налаштуваннями
                // його не сховати, тож камеру на цей час вимикаємо (інакше картинка камери закриває екран).
                if (!manual && !settings) BarcodeScannerView(Modifier.fillMaxSize(), onCode = ::accept, onUnavailable = { error = it })
            } else Spacer(Modifier.weight(1f))
            val c = code
            if (tab == ScanTab.PRODUCT && c != null) {
                ScanSheet(c, summary, employee, nav, Modifier.heightIn(max = sheetMax), onNext = { code = null; summary = null }, onCart = {
                    graph.cart.add(c)
                    nav.replace(Screen.Cart)
                })
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Кошик: останній доданий товар із −/+ і «Скасувати» — без переходу в кошик.
                    val cartLine = lastCart?.let { b -> lines.firstOrNull { it.barcode == b } }
                    if (tab == ScanTab.CART && cartLine != null) {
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
                    // Цінник: останній відсканований товар із ціною магазину — видно, що піде на цінник.
                    val tag = lastTag
                    if (tab == ScanTab.PRICE && tag != null) LastTagCard(tag, Modifier.padding(bottom = 12.dp))
                    if (tab == ScanTab.PRODUCT && recent.isNotEmpty() && error == null) {
                        RecentStrip(recent, onPick = { accept(it) }, modifier = Modifier.padding(bottom = 12.dp))
                    }
                    // Перерахунок: останній відсканований — скільки нарахували, стан і −/+ без переходу.
                    val recountLine = lastRecount?.let { b -> recount.firstOrNull { it.barcode == b } }
                    if (tab == ScanTab.RECOUNT && recountLine != null) {
                        LastRecountCard(
                            recountLine,
                            onQty = { graph.recount.setQty(recountLine.barcode, it) },
                            onUndo = {
                                graph.recount.setQty(recountLine.barcode, recountLine.counted - 1)
                                if (recountLine.counted <= 1) lastRecount = null
                                gate.reset()
                            },
                            modifier = Modifier.padding(bottom = 12.dp),
                        )
                    }
                    val hint = error ?: when (tab) {
                        ScanTab.CART -> if (cartLine == null) cartStatus ?: "Скануйте товари підряд" else null
                        ScanTab.PRICE -> tagStatus ?: "Скануйте товари підряд — потім «Цінники»"
                        ScanTab.PRODUCT -> "Наведіть на штрихкод — скан спрацює сам"
                        ScanTab.RECOUNT -> if (recountLine == null) "Скануйте полицю підряд — кожен скан +1" else null
                    }
                    if (hint != null) Text(hint, Modifier.padding(bottom = 12.dp), color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center, maxLines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CameraAction("Ввести код", Modifier.weight(1f)) { manual = true }
                        when (tab) {
                            ScanTab.CART -> CameraAction("Кошик · ${Cart.units(lines)}", Modifier.weight(1f), light = true) { nav.replace(Screen.Cart) }
                            ScanTab.PRICE -> CameraAction("Цінники · ${tags.size}", Modifier.weight(1f), light = true) { nav.replace(Screen.Labels) }
                            ScanTab.PRODUCT -> CameraAction("Пошук", Modifier.weight(1f)) { nav.replace(Screen.Results("")) }
                            ScanTab.RECOUNT -> CameraAction("Підсумок · ${recount.size}", Modifier.weight(1f), light = true) { nav.replace(Screen.Recount) }
                        }
                    }
                }
            }
        }
    }
    if (manual) ManualScanInput(onClose = { manual = false }) { manual = false; accept(it) }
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
        color = if (active) Color.White else CameraInk.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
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

/** Режими на всю ширину: однакові кнопки «Товар / Кошик / Цінник» — під палець і на вузькому екрані. */
@Composable
private fun ScanModes(tab: ScanTab, onPick: (ScanTab) -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CameraInk.copy(alpha = 0.6f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp)).selectableGroup().padding(3.dp),
    ) {
        ScanTab.entries.forEach { t ->
            val active = t == tab
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (active) Color.White else Color.Transparent)
                    .selectable(active, role = Role.Tab) { onPick(t) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    t.title, color = if (active) Color(0xFF111111) else Color.White.copy(alpha = 0.8f),
                    fontSize = if (ScanTab.entries.size > 3) 13.sp else 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false,
                )
            }
        }
    }
}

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

/** Останній скан у «Перерахунку»: назва, «порахували N · у 1С M», стан кольором, −/+ і «Скасувати». */
@Composable
private fun LastRecountCard(line: ua.chudo.shared.data.RecountLine, onQty: (Int) -> Unit, onUndo: () -> Unit, modifier: Modifier) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = Color.White, contentColor = Color(0xFF111111)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(line.name.ifBlank { line.barcode }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    ua.chudo.shared.data.Recount.detail(line, ua.chudo.shared.data.StockCounts.visible, ::qtyText),
                    fontSize = 14.sp, color = Color(0xFF6B7280), maxLines = 1,
                )
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    RecountStatusPill(ua.chudo.shared.data.Recount.status(line))
                    Text("Скасувати", Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onUndo).padding(vertical = 4.dp),
                        color = Color(0xFFD93025), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
            Stepper(line.counted, onChange = onQty)
        }
    }
}

/** Стан рядка перерахунку пігулкою: зелена — збігається, червона — недостача, бурштинова — надлишок, сіра — решта. */
@Composable
internal fun RecountStatusPill(status: ua.chudo.shared.data.RecountStatus) {
    val (bg, ink) = when (status) {
        ua.chudo.shared.data.RecountStatus.MATCH -> Color(0xFFE6F4EA) to Color(0xFF1E7B34)
        ua.chudo.shared.data.RecountStatus.SHORTAGE -> Color(0xFFFCE8E6) to Color(0xFFC5221F)
        ua.chudo.shared.data.RecountStatus.SURPLUS -> Color(0xFFFEF3E0) to Color(0xFFB06000)
        else -> Color(0xFFF1F3F5) to Color(0xFF5F6368)
    }
    Box(Modifier.height(24.dp).background(bg, RoundedCornerShape(50)).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Text(status.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
    }
}

/** Останній скан у режимі «Цінник»: назва, штрихкод і ціна магазину. */
@Composable
private fun LastTagCard(tag: TagCandidate, modifier: Modifier) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = Color.White, contentColor = Color(0xFF111111)) {
        Column(Modifier.padding(12.dp)) {
            Text(tag.name.ifBlank { tag.barcode }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(tag.article.ifBlank { null }?.let { "арт. $it" }, tag.barcode).joinToString(" · "), fontSize = 14.sp, color = Color(0xFF6B7280), maxLines = 1)
            ScanStorePriceText(tag.code, null)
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
                    Column(Modifier.width(150.dp).padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(r.name.ifBlank { r.barcode }, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (r.name.isNotBlank()) Text(r.barcode, fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1)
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
    AlertDialog(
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
    )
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
    Box(
        modifier.size(width = 300.dp, height = 160.dp)
            .border(3.dp, if (hit) Color(0xFF34C759) else Color.White, RoundedCornerShape(16.dp)),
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

/** Картка товару на сканері: назва, залишок свого магазину, ціна; «Кошик», «Картка», «Сканувати далі». */
@Composable
private fun ScanSheet(
    code: String, s: ScanSummary?, employee: Employee, nav: Navigator, modifier: Modifier = Modifier,
    onNext: () -> Unit, onCart: () -> Unit,
) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 24.dp)) {
            if (s == null) {
                Text("Шукаємо товар…", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp))
                return@Column
            }
            Text(s.title, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(s.article?.let { "арт. $it" }, code).joinToString(" · "), fontSize = 15.sp, maxLines = 1)
            // Ціни разом: сайту й актуальний цінник магазину (1С, сьогоднішній файл цін) — одразу після скану.
            if (s.price != null) Box(Modifier.padding(top = 12.dp)) { PriceLine(s.price, big = true) }
            StorePriceFor(s.net?.item?.code, s.price?.finalPrice)
            s.net?.own?.let { OwnStockCard(it, Modifier.padding(top = 14.dp)) }
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val key = s.urlKey
                if (key == null) {
                    SheetButton("Шукати", Modifier.weight(1f), primary = true) { nav.go(Screen.Results(s.article ?: code)) }
                } else {
                    SheetButton("Кошик", Modifier.weight(1f), onClick = onCart)
                    SheetButton("Картка", Modifier.weight(1f), primary = true) { nav.go(Screen.Product(key, null, code)) }
                }
            }
            Spacer(Modifier.height(10.dp))
            SheetButton("Сканувати далі", Modifier.fillMaxWidth(), onClick = onNext)
            s.stamp?.let { Text(it, Modifier.fillMaxWidth().padding(top = 10.dp), fontSize = 15.sp, textAlign = TextAlign.Center) }
        }
    }
}

@Composable
private fun SheetButton(label: String, modifier: Modifier, primary: Boolean = false, onClick: () -> Unit) {
    val c = androidx.compose.material3.MaterialTheme.colorScheme
    Surface(
        onClick = onClick, modifier = modifier.height(56.dp), shape = RoundedCornerShape(50),
        color = if (primary) c.primary else c.surface, contentColor = if (primary) c.onPrimary else c.onSurface,
        border = if (primary) null else BorderStroke(1.dp, c.outline),
    ) {
        Box(contentAlignment = Alignment.Center) { Text(label, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
    }
}

