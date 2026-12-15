package ua.chudo.shared.ui

import ua.chudo.shared.NativeCover
import ua.chudo.shared.keyboardTarget
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.auth.authMessage
import ua.chudo.shared.print.LabelItem
import ua.chudo.shared.print.LabelKind
import ua.chudo.shared.print.PcCard
import ua.chudo.shared.print.PcPairing
import ua.chudo.shared.print.PclRaster
import ua.chudo.shared.print.PrintJob
import ua.chudo.shared.print.PrintPage
import ua.chudo.shared.print.Printers
import ua.chudo.shared.print.ShopPrinter
import ua.chudo.shared.print.Template
import ua.chudo.shared.print.loadTagFonts
import ua.chudo.shared.print.printerIdFor
import ua.chudo.shared.print.sendToPrinter
import ua.chudo.shared.print.sheetPages
import ua.chudo.shared.print.validIp
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_chevron_right
import ua.chudo.shared.res.ic_redesign_laptop
import ua.chudo.shared.res.ic_redesign_plus
import ua.chudo.shared.res.ic_redesign_printer
import ua.chudo.shared.res.ic_redesign_refresh_cw
import ua.chudo.shared.res.ic_redesign_settings
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

// «Принтери» — 1:1 з Android 3.3.28 (ui/print/PrintersScreen.kt). Реєстр магазину, ПК з Godex, «Додати за IP», «Допомога».
// Пошук по Wi-Fi і перевірка «онлайн» Brother з браузера неможливі — це робить Android-телефон.

/** «Принтери»: реєстр магазину, комп'ютери з Godex, підключення ПК, «Додати за IP», «Допомога». */
@OptIn(ExperimentalTime::class)
@Composable
fun PrintersScreen(employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    val m = Mine.colors
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var revision by remember { mutableIntStateOf(0) }
    var printers by remember { mutableStateOf<List<ShopPrinter>?>(null) }
    var pcs by remember { mutableStateOf<List<PcCard>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var testing by remember { mutableStateOf<String?>(null) }
    var manual by remember { mutableStateOf(false) }
    var pairing by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    LaunchedEffect(employee.shopId, revision) {
        loading = true
        printers = optional { Printers.load(graph.auth, employee.shopId) } ?: printers ?: emptyList()
        pcs = optional {
            PcPairing.cards(
                graph.auth.supabaseGet("devices?select=uid,name&shop_id=eq.${employee.shopId}"),
                graph.auth.supabaseGet("agents?shop_id=eq.${employee.shopId}"),
                Clock.System.now().toEpochMilliseconds(), ::stockEpoch,
            )
        } ?: pcs
        loading = false
    }
    val all = printers.orEmpty()
    val network = all.filter { it.transport == "tcp" }
    val viaPc = all.filter { it.viaAgent }
    // Тест на Brother — лише там, де телефон сам з'єднується з принтером (не в браузері).
    val canTest = !ua.chudo.shared.print.printsViaSystemDialog
    fun test(p: ShopPrinter) {
        testing = p.id
        scope.launch {
            val msg = try {
                val test = LabelItem(barcode = "5702016911114", article = "TEST", code = "", name = "Тест друку · ${p.title}", price = 199.0)
                if (p.viaAgent && p.kind == ua.chudo.shared.print.LabelKind.STICKY) {
                    ua.chudo.shared.print.printLabelsViaAgent(graph.auth, employee.shopId, p, listOf(ua.chudo.shared.print.PriceTag(name = test.name, price = "199", oldPrice = "", article = test.article, barcode = test.barcode)), 1)
                } else {
                    val pages = sheetPages(listOf(test), Template.TAG_68x38, promo = false, landscape = true, fonts = loadTagFonts())
                    if (p.viaAgent) ua.chudo.shared.print.printA4ViaAgent(graph.auth, employee.shopId, p, pages)
                    else sendToPrinter(p.ip, p.port, PclRaster().render(PrintJob(pages.map { PrintPage(it) })))
                }
                "Тестовий цінник надіслано на ${p.title}"
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                e.message ?: "Не вдалося надрукувати"
            } finally { testing = null }
            snackbar.showSnackbar(msg)
        }
    }

    Box(Modifier.fillMaxSize().background(m.bg)) {
        LazyColumn(Modifier.fillMaxSize().safeDrawingPadding()) {
            item {
                ProtoTopBar(onBack = { nav.back() }) {
                    RoundButton(Res.drawable.ic_redesign_refresh_cw, "Знайти знову", { if (!loading) revision++ })
                }
                LargeTitle("Принтери", modifier = Modifier.padding(bottom = 4.dp))
                if (loading) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth(), color = m.accent, trackColor = m.line)
            }
            item(key = "h-net") { PrintersSection(PRINTERS_NET) }
            item(key = "net") {
                if (network.isEmpty()) { if (!loading) EmptyRow("У мережі принтерів не знайдено.") }
                else GroupCard(Modifier.padding(horizontal = 16.dp)) {
                    network.forEachIndexed { i, p ->
                        if (i > 0) GroupDivider()
                        PrinterRow(Res.drawable.ic_redesign_printer, p.title, sub = { RowSub(p.ip) }) {
                            if (canTest && p.phonePrintable) SmallButton("Тест", { test(p) }, enabled = testing == null, busy = testing == p.id, tonal = true)
                        }
                    }
                }
            }

            // Godex друкує лише через ПК з програмою «ЧудоСкан Друк»: підключаємо за 6-значним кодом із її вікна.
            item(key = "h-pc") { PrintersSection(PRINTERS_PC) }
            if (pcs.isNotEmpty() || viaPc.isNotEmpty()) item(key = "pcs") {
                GroupCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    pcs.forEachIndexed { i, pc -> if (i > 0) GroupDivider(); PcRow(pc) }
                    viaPc.forEachIndexed { i, p ->
                        if (i > 0 || pcs.isNotEmpty()) GroupDivider()
                        PrinterRow(Res.drawable.ic_redesign_laptop, p.title, sub = { RowSub("${p.kind.title} · ${p.computerName}") }) {
                            SmallButton("Тест", { test(p) }, enabled = testing == null, busy = testing == p.id, tonal = true)
                        }
                    }
                }
            }
            item(key = "pair") { PairCodeRow(connected = pcs.isNotEmpty()) { pairing = true } }
            item(key = "other") {
                PrintersSection("Інше")
                GroupCard(Modifier.padding(horizontal = 16.dp)) {
                    LinkRow(Res.drawable.ic_redesign_plus, "Додати за IP", "Мережевий принтер, порт 9100") { manual = true }
                    GroupDivider()
                    LinkRow(Res.drawable.ic_redesign_settings, "Допомога", "Як підключити принтер") { help = true }
                }
            }
            item {
                Text(
                    "Принтери знаходяться автоматично й спільні для всіх телефонів магазину.",
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), fontSize = 15.sp, color = m.textTertiary,
                )
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
    if (manual) ManualDialog(onDismiss = { manual = false }) { ip, kind ->
        scope.launch {
            val model = if (kind == LabelKind.STICKY) "Принтер етикеток $ip" else "Принтер A4 $ip"
            val msg = try {
                graph.auth.supabaseUpsert("printers", "shop_id,id", buildJsonObject {
                    put("shop_id", employee.shopId); put("id", printerIdFor(model)); put("model", model); put("kind", kind.wire)
                    put("ip", ip); put("port", 9100); put("transport", "tcp")
                })
                manual = false; revision++
                "Принтер $ip додано"
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                e.message ?: "Не вдалося додати"
            }
            snackbar.showSnackbar(msg)
        }
    }
    if (pairing) PairDialog(onDismiss = { pairing = false }) { code, setError ->
        scope.launch {
            try {
                PcPairing.formatError(code)?.let { setError(it); return@launch }
                val digits = PcPairing.normalize(code)
                val row = Json.parseToJsonElement(graph.auth.supabaseRpc("device_pairing_get", buildJsonObject { put("p_code", digits) })).jsonArray.firstOrNull()?.jsonObject
                PcPairing.pairingError(row != null, stockEpoch(row?.get("expires_at")?.jsonPrimitive?.contentOrNull), Clock.System.now().toEpochMilliseconds())?.let { setError(it); return@launch }
                graph.auth.supabaseRpc("device_pair", buildJsonObject { put("p_code", digits); put("p_shop", employee.shopId) })
                val name = row?.get("pc_name")?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: "Комп'ютер"
                pairing = false; revision++
                snackbar.showSnackbar("Комп'ютер $name підключено")
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                val text = e.message.orEmpty()
                setError(
                    when {
                        "not allowed" in text || "42501" in text -> "Немає прав підключати комп'ютер до цього магазину (потрібен підтверджений співробітник цього магазину)."
                        "expired" in text -> "Код минув — у вікні програми вже новий код."
                        else -> e.authMessage()
                    },
                )
            }
        }
    }
    if (help) PrinterGuide { help = false }
}

@Composable
private fun PrintersSection(text: String) {
    val m = Mine.colors
    GroupLabel(text, Modifier.padding(start = 16.dp))
}

@Composable
private fun EmptyRow(text: String) {
    val m = Mine.colors
    GroupCard(Modifier.padding(horizontal = 16.dp)) {
        Text(text, Modifier.padding(horizontal = 14.dp, vertical = 14.dp), fontSize = 15.sp, color = m.textSecondary)
    }
}

/** Рядок списку: іконка, назва, підпис, дія справа. */
@Composable
private fun PrinterRow(icon: DrawableResource, title: String, onClick: (() -> Unit)? = null, sub: @Composable () -> Unit, trailing: @Composable () -> Unit = {}) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 58.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            sub()
        }
        trailing()
    }
}

@Composable
private fun RowSub(text: String, color: Color = Mine.colors.textSecondary, dot: Color? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        dot?.let { Box(Modifier.size(10.dp).background(it, CircleShape)) }
        Text(text, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = color)
    }
}

/** Мала кнопка «Тест». */
@Composable
private fun SmallButton(text: String, onClick: () -> Unit, enabled: Boolean = true, busy: Boolean = false, tonal: Boolean = false) {
    val m = Mine.colors
    Surface(
        onClick = onClick, enabled = enabled && !busy, modifier = Modifier.height(44.dp),
        shape = RoundedCornerShape(50), color = if (tonal) m.accentTone else m.fill, contentColor = if (tonal) m.link else m.text,
    ) {
        Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = m.accent)
            else Text(text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun LinkRow(icon: DrawableResource, title: String, sub: String, onClick: () -> Unit) {
    PrinterRow(icon, title, onClick, sub = { RowSub(sub) }) {
        RowChevron()
    }
}

/** ПК з «ЧудоСкан Друк»: на зв'язку, Godex і стан, черга, остання помилка. */
@Composable
private fun PcRow(pc: PcCard) {
    val m = Mine.colors
    val ok = pc.online && pc.printerOk && pc.printer != null
    PrinterRow(Res.drawable.ic_redesign_laptop, pc.printer?.let { "Етикетки · $it" } ?: "ПК «${pc.pcName}»", sub = {
        RowSub("ПК «${pc.pcName}» ${if (pc.online) "онлайн" else "немає зв'язку"} · у черзі ${pc.queue}", dot = if (ok) m.success else m.warning)
        if (pc.printer == null) RowSub("Принтерів не знайдено", color = m.warningText)
        else if (!pc.printerOk) RowSub(pc.printerText ?: "Принтер не готовий", color = m.warningText)
        if (pc.lastError.isNotBlank()) RowSub("Остання помилка: ${pc.lastError}", color = m.warningText)
    })
}

/** Як у прототипі: велика тональна кнопка «+ Підключити комп’ютер» під списком ПК. */
@Composable
private fun PairCodeRow(connected: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    Surface(
        onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).heightIn(min = 56.dp),
        shape = RoundedCornerShape(50), color = m.accentTone, contentColor = m.link,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(Res.drawable.ic_redesign_plus), null, Modifier.size(22.dp))
            Text(pairTitle(connected), fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Заголовки розділів, як у прототипі. */
const val PRINTERS_NET = "Принтери в мережі"
const val PRINTERS_PC = "Комп’ютери з «ЧудоСкан Друк»"

/** Кнопка під списком ПК. */
fun pairTitle(connected: Boolean) = if (connected) "Підключити ще один комп’ютер" else "Підключити комп’ютер"

@Composable
private fun ManualDialog(onDismiss: () -> Unit, onAdd: (String, LabelKind) -> Unit) {
    var ip by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(LabelKind.PLAIN) }
    NativeCover { AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Додати вручну") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(ip, { ip = it.filter { c -> c.isDigit() || c == '.' } }, Modifier.keyboardTarget(), singleLine = true, label = { Text("IP принтера") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppFilterChip(kind == LabelKind.STICKY, { kind = LabelKind.STICKY }, { Text("Етикетки 40×24") })
                    AppFilterChip(kind == LabelKind.PLAIN, { kind = LabelKind.PLAIN }, { Text("A4") })
                }
                Text("Порт 9100. Модель і MAC визначимо самі; підмережа принтера додасться до пошуку.", fontSize = 13.sp, color = Mine.colors.textSecondary)
            }
        },
        confirmButton = { TextButton(enabled = validIp(ip), onClick = { onAdd(ip.trim(), kind) }) { Text("Додати") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Скасувати") } },
    ) }
}

/** «Підключити комп'ютер»: 6 цифр з вікна програми «ЧудоСкан Друк». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PairDialog(onDismiss: () -> Unit, onPair: (String, (String) -> Unit) -> Unit) {
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    NativeCover { ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Mine.colors.card, contentColor = Mine.colors.text) {
        PairPad(code, busy, error) { k ->
            code = pairKey(code, k); error = null
            if (k != '⌫' && code.length == 6) { busy = true; onPair(code) { error = it; busy = false; code = "" } }
        }
    } }
}

/** «Не друкує? Що перевірити» — як на Android. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PrinterGuide(onClose: () -> Unit) {
    val m = Mine.colors
    NativeCover { ModalBottomSheet(onDismissRequest = onClose, containerColor = m.sheet, contentColor = m.text) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Не друкує? Що перевірити", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                "Співробітники нічого не налаштовують: застосунок сам бере принтер із реєстру магазину, а якщо той мовчить — шукає його в мережі.",
                fontSize = 14.sp, lineHeight = 20.sp, color = m.textSecondary,
            )
            GuideStep(1, "Принтер увімкнений і без помилок", "Немає червоного індикатора, є папір / етикетки, кришка закрита.")
            GuideStep(
                2, "Принтер у мережі магазину",
                "Надрукуй звіт конфігурації: у Brother — Меню → Друк звітів → Конфігурація мережі, у Godex — затисни FEED під час увімкнення. " +
                    "IP не має бути 0.0.0.0. Найкраще закріпити постійну IP-адресу в роутері.",
            )
            GuideStep(3, "Телефон у Wi-Fi магазину", "Без Wi-Fi пошук у мережі не працює; Godex друкує через комп'ютер магазину з програмою «ЧудоСкан Друк».")
            GuideStep(4, "«Знайти принтери»", "Шукає по підмережах магазину. Знайдений принтер сам потрапляє в реєстр — інші телефони одразу бачать новий IP.")
            GuideStep(5, "Не знайшовся або «Невідомий пристрій»", "«Інші способи → Додати вручну»: IP зі звіту конфігурації і тип (етикетки 40×24 або A4). Для невідомого пристрою достатньо обрати тип.")
            GuideStep(6, "Godex на комп'ютері (USB)", "Встанови на ПК програму «ЧудоСкан Друк» і підключи її кодом: «Профіль → Принтери → Підключити комп'ютер». Тоді Godex видно в розділі «Через комп'ютер».")
            GuideStep(7, "Godex друкує блідо або повільно", "«Змінити» → щільність і швидкість. «Як у самотесті» — застосунок не змінює налаштувань принтера.")
        }
    } }
}

@Composable
private fun GuideStep(n: Int, title: String, text: String) {
    val m = Mine.colors
    Row {
        Text("$n", Modifier.width(22.dp), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = m.accent)
        Spacer(Modifier.width(4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(text, fontSize = 14.sp, lineHeight = 20.sp, color = m.textSecondary)
        }
    }
}

/** Клавіша на панелі коду: цифра додається (до 6), «⌫» стирає останню. */
 fun pairKey(code: String, key: Char): String = when {
    key == '⌫' -> code.dropLast(1)
    key.isDigit() && code.length < 6 -> code + key
    else -> code
}

/** Як у прототипі: шість клітинок коду і велика цифрова панель; шоста цифра — одразу «Підключити». */
@Composable
private fun PairPad(code: String, busy: Boolean, error: String?, onKey: (Char) -> Unit) {
    val m = Mine.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Підключити комп’ютер", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = m.text)
        Text("Введіть шестизначний код із вікна «ЧудоСкан Друк». Один код підключає всі черги цього ПК.", fontSize = 15.sp, lineHeight = 20.sp, color = m.textSecondary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(6) { i ->
                val active = i == code.length && !busy
                Box(
                    Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(12.dp)).background(m.field)
                        .border(2.dp, if (active) m.accent else Color.Transparent, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) { code.getOrNull(i)?.let { Text(it.toString(), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = m.text) } }
            }
        }
        when {
            busy -> Text("Підключаю…", fontSize = 15.sp, color = m.textSecondary)
            error != null -> Text(error, fontSize = 15.sp, color = m.warningText)
        }
        listOf("123", "456", "789", " 0⌫").forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { k ->
                    if (k == ' ') Box(Modifier.weight(1f))
                    else Box(
                        Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(50)).background(m.field)
                            .clickable(enabled = !busy, onClickLabel = if (k == '⌫') "Стерти" else k.toString()) { onKey(k) },
                        contentAlignment = Alignment.Center,
                    ) { Text(k.toString(), fontSize = 22.sp, fontWeight = FontWeight.Medium, color = m.text) }
                }
            }
        }
    }
}
