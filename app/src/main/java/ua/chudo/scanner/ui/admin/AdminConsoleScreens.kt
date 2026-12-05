package ua.chudo.scanner.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ua.chudo.scanner.data.AdminComputer
import ua.chudo.scanner.data.AdminConsole
import ua.chudo.scanner.data.AdminLogLine
import ua.chudo.scanner.data.AdminOverview
import ua.chudo.scanner.data.AdminPasswordRequest
import ua.chudo.scanner.data.AdminPrinter
import ua.chudo.scanner.data.AdminProduct
import ua.chudo.scanner.data.AdminText
import ua.chudo.scanner.data.Employee
import ua.chudo.scanner.data.PasswordRequests
import ua.chudo.scanner.data.PasswordStatus
import ua.chudo.scanner.data.PrinterLinkKind
import ua.chudo.scanner.data.ResetFailed
import ua.chudo.scanner.data.SupabaseUsers
import ua.chudo.scanner.ui.auth.authMessage
import ua.chudo.scanner.ui.common.MineButton
import ua.chudo.scanner.ui.common.MineCard
import ua.chudo.scanner.ui.common.MineChip
import ua.chudo.scanner.ui.common.MineHeader
import ua.chudo.scanner.ui.common.MineSearchField
import ua.chudo.scanner.ui.common.MineTone
import ua.chudo.scanner.ui.common.StatusDot
import ua.chudo.scanner.ui.theme.Mine
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Куди веде пункт адмінки (маршрути — у MainActivity). */
enum class AdminDest { PRODUCTS, STOCK, SHOPS, STAFF, STAFF_PENDING, PASSWORDS, PRINTERS, COMPUTERS, FEED, ONLINE, DEVICES, SECURITY, AUDIT, HISTORY, SETTINGS }

private val WHEN = SimpleDateFormat("dd.MM HH:mm", Locale.forLanguageTag("uk"))
private fun whenText(d: Date?) = d?.let { WHEN.format(it) } ?: "—"
private val NUM = NumberFormat.getIntegerInstance(Locale.forLanguageTag("uk"))
private fun num(v: Long?) = v?.let { NUM.format(it) } ?: "—"

/** Список екрана адмінки: заголовок, повідомлення, вміст і відступ знизу. */
@Composable
private fun AdminList(title: String, onBack: () -> Unit, onRefresh: (() -> Unit)? = null, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            MineHeader(title, onBack) {
                onRefresh?.let { IconButton(onClick = it) { Icon(Icons.Rounded.Refresh, "Оновити", tint = Mine.colors.text) } }
            }
        }
        content()
        item { Spacer(Modifier.padding(16.dp)) }
    }
}

@Composable
private fun AdminNote(text: String, warning: Boolean = false) {
    val m = Mine.colors
    Text(text, Modifier.padding(horizontal = 4.dp), fontSize = 15.sp, lineHeight = 21.sp, color = if (warning) m.warningText else m.textSecondary)
}

@Composable
private fun AdminLoading() {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Mine.colors.accent) }
}

// ---------- Головна адмінки: огляд + меню ----------

/**
 * «Адміністрування»: зверху — огляд мережі (як «Огляд» у вебадмінці: що чекає дії, плитки, останні дії),
 * нижче — усі розділи групами, як бічне меню вебадмінки. Усе — великими пальцевими кнопками.
 */
@Composable
fun AdminHomeScreen(employee: Employee, onBack: () -> Unit, onGo: (AdminDest) -> Unit) {
    val m = Mine.colors
    var data by remember { mutableStateOf<AdminOverview?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) {
        error = null
        try {
            data = AdminConsole.overview()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.authMessage()
        }
    }
    val d = data
    AdminList("Адміністрування", onBack, onRefresh = { reload++ }) {
        item {
            Text(
                "Вітаю${employee.name.substringBefore(' ').takeIf { it.isNotBlank() }?.let { ", $it" } ?: ""}! Ось що зараз у мережі.",
                Modifier.padding(horizontal = 4.dp), fontSize = 16.sp, color = m.textSecondary,
            )
        }
        error?.let { item { AdminNote(it, warning = true) } }
        if (d == null && error == null) item { AdminLoading() }
        if (d != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Tile(num(d.pending ?: 0), "Анкети чекають", "Підтвердити або відхилити", (d.pending ?: 0) > 0, Modifier.weight(1f)) { onGo(AdminDest.STAFF_PENDING) }
                        Tile(num(d.passwords ?: 0), "Запити пароля", "Скинути тимчасовим", (d.passwords ?: 0) > 0, Modifier.weight(1f)) { onGo(AdminDest.PASSWORDS) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Tile(num(d.approved), "Співробітники", d.blocked?.takeIf { it > 0 }?.let { "${num(it)} заблоковано" } ?: "Активні", false, Modifier.weight(1f)) { onGo(AdminDest.STAFF) }
                        Tile(num(d.printers), "Принтери", if (d.brokenPrinters.isEmpty()) "Усі на зв’язку" else "${d.brokenPrinters.size} без зв’язку", d.brokenPrinters.isNotEmpty(), Modifier.weight(1f)) { onGo(AdminDest.PRINTERS) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val stale = AdminText.stockStale(d.stock?.updatedAt)
                        Tile(num(d.stock?.items?.toLong()), "Товари в залишках", d.stock?.let { "Оновлено ${whenText(it.updatedAt)}" } ?: "Ще не завантажували", stale != null, Modifier.weight(1f)) { onGo(AdminDest.STOCK) }
                        Tile(num(d.shops), "Магазини", d.computers?.let { "Комп’ютерів з Godex: ${num(it)}" } ?: "", false, Modifier.weight(1f)) { onGo(AdminDest.SHOPS) }
                    }
                }
            }
            item { Attention(d, onGo) }
            if (d.recent.isNotEmpty()) item {
                MineCard(padding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Останні дії", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("Увесь журнал", Modifier.clickable { onGo(AdminDest.AUDIT) }.heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 14.dp), fontSize = 15.sp, color = m.link, fontWeight = FontWeight.Medium)
                    }
                    d.recent.forEachIndexed { i, line ->
                        if (i > 0) HorizontalDivider(color = m.line)
                        LogLine(line)
                    }
                }
            }
        }
        menu(onGo)
    }
}

@Composable
private fun Tile(value: String, label: String, note: String, attention: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val m = Mine.colors
    Surface(
        onClick = onClick, modifier = modifier.heightIn(min = 112.dp), shape = Mine.cardShape,
        color = if (attention) m.accentTone else m.card, contentColor = m.text,
        border = if (attention) BorderStroke(1.dp, m.accent) else null,
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(value, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = if (attention) m.accent else m.text, maxLines = 1)
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
            if (note.isNotBlank()) Text(note, Modifier.padding(top = 2.dp), fontSize = 13.sp, lineHeight = 17.sp, color = m.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Attention(d: AdminOverview, onGo: (AdminDest) -> Unit) {
    val m = Mine.colors
    val lines = buildList {
        d.pending?.takeIf { it > 0 }?.let { add("${num(it)} — анкети чекають підтвердження" to AdminDest.STAFF_PENDING) }
        d.passwords?.takeIf { it > 0 }?.let { add("${num(it)} — запити на скидання пароля" to AdminDest.PASSWORDS) }
        if (d.brokenPrinters.isNotEmpty()) add(
            "${d.brokenPrinters.size} — принтери без зв’язку: " + d.brokenPrinters.take(3).joinToString(", ") { "${it.name} (${it.shop})" } +
                (if (d.brokenPrinters.size > 3) "…" else "") to AdminDest.PRINTERS,
        )
        AdminText.stockStale(d.stock?.updatedAt)?.let { add("Залишки не оновлювались $it дн — завантажте свіжий звіт 1С" to AdminDest.STOCK) }
    }
    MineCard(padding = 16.dp) {
        Text("Потребує уваги", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        if (lines.isEmpty()) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusDot(m.success)
            Spacer(Modifier.width(10.dp))
            Text("Усе гаразд — нових анкет, запитів і збоїв немає.", fontSize = 15.sp, color = m.textSecondary)
        }
        lines.forEach { (text, dest) ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onGo(dest) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(m.accent)
                Spacer(Modifier.width(10.dp))
                Text(text, Modifier.weight(1f), fontSize = 15.sp, lineHeight = 20.sp)
                Icon(Icons.Rounded.ChevronRight, null, tint = m.textSecondary)
            }
        }
    }
}

@Composable
internal fun LogLine(line: AdminLogLine) {
    val m = Mine.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row {
            Text(AdminText.auditTitle(line.action) + (line.whom?.let { " — $it" } ?: ""), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
            Text(whenText(line.at), fontSize = 13.sp, color = m.textSecondary)
        }
        Text(
            listOfNotNull(line.who, line.shop, line.details.ifBlank { null }).joinToString(" · "),
            Modifier.padding(top = 2.dp), fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary,
        )
    }
}

private data class MenuItem(val title: String, val note: String, val dest: AdminDest)

private val MENU = listOf(
    "Робота" to listOf(
        MenuItem("Товари", "Пошук по всій мережі, кількість по магазинах", AdminDest.PRODUCTS),
        MenuItem("Залишки мережі", "Завантажити звіт 1С", AdminDest.STOCK),
    ),
    "Мережа" to listOf(
        MenuItem("Магазини", "Склади 1С, «Працювати тут»", AdminDest.SHOPS),
        MenuItem("Співробітники", "Анкети, ролі, посади, блокування", AdminDest.STAFF),
        MenuItem("Запити пароля", "Скинути або відхилити", AdminDest.PASSWORDS),
        MenuItem("Принтери", "Стан зв’язку всіх принтерів", AdminDest.PRINTERS),
        MenuItem("Комп’ютери", "ПК з «ЧудоСкан Друк» для Godex", AdminDest.COMPUTERS),
    ),
    "Безпека" to listOf(
        MenuItem("Стрічка дій", "Що роблять співробітники зараз", AdminDest.FEED),
        MenuItem("Онлайн і прив’язка", "Хто працює, з якого телефону", AdminDest.ONLINE),
        MenuItem("Доступ пристроїв", "Підтвердити новий телефон", AdminDest.DEVICES),
        MenuItem("Події безпеки", "Входи, реєстрації, зміни доступу", AdminDest.SECURITY),
        MenuItem("Журнал дій", "Хто й що змінив", AdminDest.AUDIT),
    ),
    "Дані" to listOf(
        MenuItem("Історія завантажень", "Коли й хто оновлював залишки", AdminDest.HISTORY),
    ),
    "Налаштування" to listOf(
        MenuItem("Налаштування мережі", "Що бачать співробітники", AdminDest.SETTINGS),
    ),
)

private fun androidx.compose.foundation.lazy.LazyListScope.menu(onGo: (AdminDest) -> Unit) {
    MENU.forEach { (group, list) ->
        item(key = "g-$group") {
            Text(group, Modifier.padding(start = 4.dp, top = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Mine.colors.textSecondary)
        }
        item(key = "m-$group") {
            val m = Mine.colors
            MineCard(padding = 0.dp) {
                list.forEachIndexed { i, entry ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = m.line)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { onGo(entry.dest) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Text(entry.note, fontSize = 14.sp, color = m.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = m.textSecondary)
                    }
                }
            }
        }
    }
}

// ---------- Товари ----------

/** «Товари»: пошук по залишках мережі; натиск — кількість по кожному магазину. */
@Composable
fun AdminProductsScreen(onBack: () -> Unit) {
    val m = Mine.colors
    var query by rememberSaveable { mutableStateOf("") }
    val list = remember { mutableStateListOf<AdminProduct>() }
    var stores by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var more by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { stores = AdminConsole.storeTitles() }
    suspend fun load(reset: Boolean) {
        loading = true
        error = null
        try {
            val page = AdminConsole.products(query, if (reset) 0 else list.size)
            if (reset) list.clear()
            list.addAll(page)
            more = page.size == AdminConsole.PAGE
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.authMessage()
        } finally {
            loading = false
        }
    }
    LaunchedEffect(query) {
        delay(if (query.isEmpty()) 0 else 350)
        load(reset = true)
    }
    AdminList("Товари", onBack) {
        item { MineSearchField(query, { query = it }, "Назва, артикул, штрихкод, код 1С", { scope.launch { load(true) } }) }
        error?.let { item { AdminNote(it, warning = true) } }
        if (!loading && list.isEmpty() && error == null) item { AdminNote("Нічого не знайдено.") }
        items(list, key = { it.barcode }) { p ->
            MineCard(Modifier.clickable { open = if (open == p.barcode) null else p.barcode }, padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name.ifBlank { p.barcode }, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(AdminText.qty(p.total), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (p.total > 0) m.text else m.textSecondary)
                        Text("у мережі", fontSize = 12.sp, color = m.textSecondary)
                    }
                }
                Text(
                    listOfNotNull(p.article.ifBlank { null }?.let { "Арт. $it" }, p.barcode, p.code.ifBlank { null }?.let { "Код $it" }).joinToString(" · "),
                    Modifier.padding(top = 4.dp), fontSize = 14.sp, color = m.textSecondary,
                )
                if (open == p.barcode) {
                    val rows = p.q.filterValues { it > 0 }.toList().sortedByDescending { it.second }
                    HorizontalDivider(Modifier.padding(vertical = 10.dp), color = m.line)
                    if (rows.isEmpty()) Text("Немає в жодному магазині.", fontSize = 14.sp, color = m.textSecondary)
                    rows.forEach { (code, q) ->
                        Row(Modifier.padding(vertical = 3.dp)) {
                            Text(stores[code] ?: "ЧО $code", Modifier.weight(1f), fontSize = 15.sp)
                            Text("${AdminText.qty(q)} шт", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        if (loading) item { AdminLoading() }
        else if (more) item { MineButton("Показати ще", { scope.launch { load(false) } }, Modifier.fillMaxWidth()) }
    }
}

// ---------- Запити пароля ----------

/** «Запити пароля» з усіх магазинів: скинути тимчасовим паролем або відхилити; історія — «Скинуто» / «Відхилено». */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminPasswordsScreen(employee: Employee, onBack: () -> Unit) {
    val m = Mine.colors
    var status by rememberSaveable { mutableStateOf(PasswordStatus.NEW) }
    var list by remember { mutableStateOf<List<AdminPasswordRequest>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var reject by remember { mutableStateOf<AdminPasswordRequest?>(null) }
    var reset by remember { mutableStateOf<AdminPasswordRequest?>(null) }
    // Лише в пам’яті: після «Готово» пароль більше ніде не видно.
    var temp by remember { mutableStateOf<Pair<AdminPasswordRequest, String>?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(status, reload) {
        list = null
        error = null
        try {
            list = AdminConsole.passwordRequests(status)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.authMessage()
        }
    }
    fun act(block: suspend () -> Unit) = scope.launch {
        if (busy) return@launch
        busy = true
        try {
            block()
            reload++
        } catch (e: CancellationException) {
            throw e
        } catch (e: ResetFailed) {
            message = e.message
        } catch (e: Exception) {
            message = e.authMessage()
        } finally {
            busy = false
        }
    }
    AdminList("Запити пароля", onBack, onRefresh = { reload++ }) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PasswordStatus.entries.forEach { s -> MineChip(s.title, status == s, { status = s }) }
            }
        }
        message?.let { item { AdminNote(it) } }
        error?.let { item { AdminNote(it, warning = true) } }
        val l = list
        if (l == null && error == null) item { AdminLoading() }
        if (l != null && l.isEmpty()) item { AdminNote(if (status == PasswordStatus.NEW) "Нових запитів немає." else "Записів немає.") }
        items(l.orEmpty(), key = { it.id }) { r ->
            MineCard(padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.who ?: "Немає в цьому магазині", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (r.uid == null) m.warningText else m.text)
                    Text(whenText(r.createdAt), fontSize = 13.sp, color = m.textSecondary)
                }
                Text("${r.phone} · ${r.shop}", Modifier.padding(top = 2.dp), fontSize = 15.sp, color = m.textSecondary)
                if (r.status == PasswordStatus.NEW) {
                    if (r.uid == null) Text("Співробітника з цим номером у цьому магазині немає — скинути не вийде. Відхиліть запит.", Modifier.padding(top = 6.dp), fontSize = 14.sp, lineHeight = 19.sp, color = m.warningText)
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (r.uid != null) MineButton("Скинути пароль", { reset = r }, Modifier.weight(1f), tone = MineTone.ACCENT, enabled = !busy)
                        MineButton("Відхилити", { reject = r }, Modifier.weight(1f), enabled = !busy)
                    }
                }
            }
        }
    }
    reset?.let { r ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { reset = null },
            title = { Text("Скинути пароль?") },
            text = { Text("${r.who} (${r.phone}). Буде створено тимчасовий пароль — передайте його особисто. Під час входу застосунок попросить придумати новий.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    reset = null
                    act { temp = r to PasswordRequests.reset(r.id) }
                }) { Text("Скинути") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { reset = null }) { Text("Скасувати") } },
        )
    }
    reject?.let { r ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { reject = null },
            title = { Text("Відхилити запит?") },
            text = { Text("Запит з номера ${r.phone}. Співробітник зможе надіслати новий.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    reject = null
                    act {
                        PasswordRequests.reject(r.id, employee.uid)
                        runCatching { SupabaseUsers.log("passwordReject", r.uid ?: r.phone, r.shopId, r.phone) }
                        message = "Запит відхилено"
                    }
                }) { Text("Відхилити") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { reject = null }) { Text("Скасувати") } },
        )
    }
    temp?.let { (r, pass) -> TempPasswordDialog(r.request(), pass) { temp = null } }
}

// ---------- Принтери ----------

@Composable
private fun linkColor(kind: PrinterLinkKind): Color {
    val m = Mine.colors
    return when (kind) {
        PrinterLinkKind.ONLINE -> m.success
        PrinterLinkKind.ERROR -> m.warning
        PrinterLinkKind.OFFLINE -> m.danger
        PrinterLinkKind.NETWORK -> m.textSecondary
    }
}

/** «Принтери» всієї мережі: стан зв’язку, фільтр «Без зв’язку», пошук за магазином чи моделлю. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminPrintersScreen(onBack: () -> Unit) {
    val m = Mine.colors
    var list by remember { mutableStateOf<List<AdminPrinter>?>(null) }
    var remove by remember { mutableStateOf<AdminPrinter?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var brokenOnly by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) {
        error = null
        try {
            list = AdminConsole.printers()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.authMessage()
        }
    }
    AdminList("Принтери", onBack, onRefresh = { reload++ }) {
        item { MineSearchField(query, { query = it }, "Магазин, назва або модель", {}) }
        message?.let { item { AdminNote(it) } }
        val all = list
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MineChip("Усі" + (all?.size?.let { " · $it" } ?: ""), !brokenOnly, { brokenOnly = false })
                MineChip("Без зв’язку" + (all?.count { it.state.broken }?.takeIf { it > 0 }?.let { " · $it" } ?: ""), brokenOnly, { brokenOnly = true })
            }
        }
        error?.let { item { AdminNote(it, warning = true) } }
        if (all == null && error == null) item { AdminLoading() }
        val q = query.trim().lowercase()
        val shown = all.orEmpty().filter { (!brokenOnly || it.state.broken) && (q.isEmpty() || "${it.shop} ${it.name} ${it.model}".lowercase().contains(q)) }
        if (all != null && shown.isEmpty()) item { AdminNote("Нічого не знайдено.") }
        items(shown, key = { it.id }) { p ->
            MineCard(padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (p.a4) "A4" else "40×24", fontSize = 13.sp, color = m.textSecondary)
                }
                Text(
                    listOfNotNull(p.shop, p.model.takeIf { it.isNotBlank() && it != p.name },
                        when (p.transport) { "tcp" -> "Мережа"; "agent" -> "Через комп’ютер"; "usb" -> "USB"; else -> p.transport.ifBlank { null } }).joinToString(" · "),
                    Modifier.padding(top = 2.dp), fontSize = 14.sp, color = m.textSecondary,
                )
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(linkColor(p.state.kind))
                    Spacer(Modifier.width(8.dp))
                    Text(p.state.text + (p.state.queue?.takeIf { it > 0 }?.let { " · у черзі $it" } ?: ""), Modifier.weight(1f), fontSize = 14.sp)
                    Text("Видалити", Modifier.clickable { remove = p }.heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 14.dp), fontSize = 14.sp, color = m.danger)
                }
            }
        }
    }
    remove?.let { p ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { remove = null },
            text = { Text("Видалити «${p.name}» (${p.shop}) зі списку принтерів магазину? Якщо принтер у мережі, телефон знайде його знову.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    remove = null
                    scope.launch {
                        message = try {
                            ua.chudo.scanner.data.AdminSecurity.deletePrinter(p)
                            reload++
                            "Принтер видалено"
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            e.authMessage()
                        }
                    }
                }) { Text("Видалити") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { remove = null }) { Text("Скасувати") } },
        )
    }
}

// ---------- Комп’ютери ----------

@Composable
fun AdminComputersScreen(onBack: () -> Unit) {
    val m = Mine.colors
    var list by remember { mutableStateOf<List<AdminComputer>?>(null) }
    var unpair by remember { mutableStateOf<AdminComputer?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) {
        error = null
        try {
            list = AdminConsole.computers()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.authMessage()
        }
    }
    AdminList("Комп’ютери", onBack, onRefresh = { reload++ }) {
        item { AdminNote("Комп’ютери з програмою «ЧудоСкан Друк» — через них друкують Godex.") }
        item { MineSearchField(query, { query = it }, "Магазин або назва комп’ютера", {}) }
        error?.let { item { AdminNote(it, warning = true) } }
        val all = list
        if (all == null && error == null) item { AdminLoading() }
        val q = query.trim().lowercase()
        val shown = all.orEmpty().filter { q.isEmpty() || "${it.shop} ${it.name}".lowercase().contains(q) }
        if (all != null && shown.isEmpty()) item { AdminNote("Нічого не знайдено.") }
        message?.let { item { AdminNote(it) } }
        items(shown, key = { it.uid }) { c ->
            MineCard(padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("${c.shop} · підключено ${whenText(c.pairedAt)}", Modifier.padding(top = 2.dp), fontSize = 14.sp, color = m.textSecondary)
                    }
                    Text("Відключити", Modifier.clickable { unpair = c }.heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 14.dp), fontSize = 14.sp, color = m.danger)
                }
            }
        }
    }
    unpair?.let { c ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { unpair = null },
            text = { Text("Відключити комп’ютер «${c.name}» (${c.shop})? Програма «ЧудоСкан Друк» на ньому перестане друкувати, доки його не підключать знову кодом.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    unpair = null
                    scope.launch {
                        message = try {
                            ua.chudo.scanner.data.AdminSecurity.unpairComputer(c)
                            reload++
                            "Комп’ютер відключено"
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            e.authMessage()
                        }
                    }
                }) { Text("Відключити") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { unpair = null }) { Text("Скасувати") } },
        )
    }
}

// ---------- Журнал дій ----------

/** «Журнал дій»: усе, що змінювали в адмінці й застосунку, з іменами; «Показати ще» — старіші. */
@Composable
fun AdminAuditScreen(onBack: () -> Unit) {
    val list = remember { mutableStateListOf<AdminLogLine>() }
    var loading by remember { mutableStateOf(true) }
    var more by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    suspend fun load(reset: Boolean) {
        loading = true
        error = null
        try {
            val page = AdminConsole.log(beforeId = if (reset) null else list.lastOrNull()?.id)
            if (reset) list.clear()
            list.addAll(page)
            more = page.size == AdminConsole.PAGE
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.authMessage()
        } finally {
            loading = false
        }
    }
    LaunchedEffect(reload) { load(reset = true) }
    AdminList("Журнал дій", onBack, onRefresh = { reload++ }) {
        error?.let { item { AdminNote(it, warning = true) } }
        if (!loading && list.isEmpty() && error == null) item { AdminNote("Записів ще немає.") }
        items(list, key = { it.id }) { line -> MineCard(padding = 14.dp) { LogLine(line) } }
        if (loading) item { AdminLoading() }
        else if (more) item { MineButton("Показати ще", { scope.launch { load(false) } }, Modifier.fillMaxWidth()) }
    }
}
