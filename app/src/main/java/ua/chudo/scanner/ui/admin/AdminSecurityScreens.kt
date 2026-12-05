package ua.chudo.scanner.ui.admin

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ua.chudo.scanner.data.AdminSecurity
import ua.chudo.scanner.data.DeviceAccessRow
import ua.chudo.scanner.data.DeviceFilter
import ua.chudo.scanner.data.FeedGroup
import ua.chudo.scanner.data.FeedRow
import ua.chudo.scanner.data.LiveFilter
import ua.chudo.scanner.data.LiveRow
import ua.chudo.scanner.data.SecurityLine
import ua.chudo.scanner.data.SecurityPolicy
import ua.chudo.scanner.data.SecurityText
import ua.chudo.scanner.data.parseTime
import ua.chudo.scanner.ui.auth.authMessage
import ua.chudo.scanner.ui.common.MineButton
import ua.chudo.scanner.ui.common.MineCard
import ua.chudo.scanner.ui.common.MineChip
import ua.chudo.scanner.ui.common.MineHeader
import ua.chudo.scanner.ui.common.MineSearchField
import ua.chudo.scanner.ui.common.MineTone
import ua.chudo.scanner.ui.common.StatusDot
import ua.chudo.scanner.ui.theme.Mine
import java.text.SimpleDateFormat
import java.util.Locale

private val AT = SimpleDateFormat("dd.MM HH:mm", Locale.forLanguageTag("uk"))
private fun at(s: String?) = parseTime(s)?.let { AT.format(it) } ?: "—"

@Composable
private fun SecList(title: String, onBack: () -> Unit, onRefresh: (() -> Unit)? = null, content: LazyListScope.() -> Unit) {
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
private fun SecNote(text: String, warning: Boolean = false) {
    val m = Mine.colors
    Text(text, Modifier.padding(horizontal = 4.dp), fontSize = 15.sp, lineHeight = 21.sp, color = if (warning) m.warningText else m.textSecondary)
}

@Composable
private fun SecLoading() {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Mine.colors.accent) }
}

/** Підтвердження дії: [question] — що станеться; null у [ask] — вікна немає. */
@Composable
private fun Confirm(question: String?, yes: String, onYes: () -> Unit, onNo: () -> Unit) {
    if (question == null) return
    AlertDialog(
        onDismissRequest = onNo,
        text = { Text(question, fontSize = 16.sp, lineHeight = 22.sp) },
        confirmButton = { TextButton(onClick = onYes) { Text(yes) } },
        dismissButton = { TextButton(onClick = onNo) { Text("Скасувати") } },
    )
}

// ---------- Стрічка дій ----------

/** «Стрічка дій»: що роблять співробітники зараз — скани, пошук, кошик, друк, входи; оновлюється кожні 5 с. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminFeedScreen(onBack: () -> Unit) {
    val m = Mine.colors
    var rows by remember { mutableStateOf<List<FeedRow>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var group by rememberSaveable { mutableStateOf(FeedGroup.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var paused by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(paused) {
        while (isActive) {
            try {
                rows = SecurityText.merge(rows, AdminSecurity.feed(SecurityText.since(rows)))
                error = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.authMessage()
            }
            loaded = true
            if (paused) break
            delay(5_000)
        }
    }
    SecList("Стрічка дій", onBack) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(if (paused) m.textSecondary else if (error != null) m.danger else m.success)
                Spacer(Modifier.width(8.dp))
                Text(if (paused) "Пауза" else if (error != null) "Немає зв’язку — показано останнє" else "Наживо, кожні 5 с", Modifier.weight(1f), fontSize = 14.sp, color = m.textSecondary)
                MineButton(if (paused) "Продовжити" else "Пауза", { paused = !paused })
            }
        }
        item { MineSearchField(query, { query = it }, "Ім’я, магазин, товар", {}) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FeedGroup.entries.forEach { g -> MineChip(g.title, group == g, { group = g }) }
            }
        }
        error?.takeIf { rows.isEmpty() }?.let { item { SecNote(it, warning = true) } }
        if (!loaded) item { SecLoading() }
        val shown = SecurityText.filter(rows, group, query)
        if (loaded && shown.isEmpty()) item { SecNote("Поки що нічого.") }
        items(shown, key = { it.key }) { r ->
            MineCard(padding = 14.dp) {
                Row {
                    Text(r.name?.ifBlank { null } ?: "—", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(SecurityText.feedTime(parseTime(r.at)), fontSize = 13.sp, color = m.textSecondary)
                }
                Text(SecurityText.feedText(r), Modifier.padding(top = 2.dp), fontSize = 15.sp, lineHeight = 20.sp)
                val meta = listOfNotNull(r.shopId?.takeIf { it.isNotBlank() }?.let { "ЧО $it" }, r.device?.ifBlank { null }, r.ip?.ifBlank { null })
                if (meta.isNotEmpty()) Text(meta.joinToString(" · "), fontSize = 13.sp, color = m.textSecondary)
            }
        }
    }
}

// ---------- Онлайн і прив’язка ----------

/** «Онлайн і прив’язка»: хто зараз працює, з якого телефону; прив’язка для мережі й для окремих людей. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminOnlineScreen(onBack: () -> Unit, onDevices: () -> Unit) {
    val m = Mine.colors
    var rows by remember { mutableStateOf<List<LiveRow>?>(null) }
    var policy by remember { mutableStateOf<SecurityPolicy?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf(LiveFilter.ONLINE) }
    var query by rememberSaveable { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    var person by remember { mutableStateOf<LiveRow?>(null) }
    var ask by remember { mutableStateOf<Pair<String, suspend () -> Unit>?>(null) }
    var exemptFor by remember { mutableStateOf<LiveRow?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(reload) {
        while (isActive) {
            try {
                rows = AdminSecurity.live()
                policy = runCatching { AdminSecurity.policy() }.getOrNull()
                error = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.authMessage()
            }
            delay(15_000)
        }
    }
    fun askThen(question: String, block: suspend () -> Unit) { ask = question to block }
    fun perform(done: String, block: suspend () -> Unit) = scope.launch {
        if (busy) return@launch
        busy = true
        try {
            block()
            message = done
            reload++
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = e.authMessage()
        } finally {
            busy = false
        }
    }
    val now = System.currentTimeMillis()
    val all = rows
    SecList("Онлайн і прив’язка", onBack, onRefresh = { reload++ }) {
        message?.let { item { SecNote(it) } }
        error?.let { item { SecNote(it, warning = true) } }
        policy?.let { p ->
            item {
                val approved = all.orEmpty().filter { it.approved && !it.blocked }
                val unbound = approved.count { !it.bound && !it.exempt }
                val pending = all.orEmpty().count { it.pending }
                MineCard(padding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Прив’язка до телефону", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Text(
                                if (p.enforceAll) "Увімкнено для всієї мережі: без підтвердженого телефону доступу немає."
                                else "Вільний режим: новий телефон з’являється в «Доступ пристроїв» і чекає підтвердження.",
                                Modifier.padding(top = 2.dp), fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary,
                            )
                        }
                        Switch(checked = p.enforceAll, enabled = !busy, onCheckedChange = { on ->
                            askThen(if (on) "Увімкнути прив’язку до телефону для всієї мережі?\n\n• Співробітник працює лише з підтвердженого телефону.\n• Зараз без телефону: $unbound — вони втратять доступ, доки не підтвердите їхній телефон."
                            else "Вимкнути обов’язкову прив’язку? Співробітники знову зможуть входити з будь-якого телефону.") {
                                AdminSecurity.setDevicePolicy(on)
                            }
                        })
                    }
                    Text(
                        "${approved.count { it.bound }} / ${approved.size} з прив’язаним телефоном · без телефону: $unbound · винятків: ${p.exemptCount}",
                        Modifier.padding(top = 10.dp), fontSize = 14.sp, color = if (unbound > 0 && p.enforceAll) m.warningText else m.text,
                    )
                    if (pending > 0) MineButton("Нових телефонів чекають: $pending", onDevices, Modifier.padding(top = 10.dp).fillMaxWidth(), tone = MineTone.ACCENT)
                    p.oneAccountPerDevice?.let { one ->
                        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Один телефон — один обліковий запис", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    (if (one) "З телефону іншого співробітника увійти не можна." else "Вимкнено: лише видно спільні телефони.") +
                                        if (p.sharedDevices > 0) " Спільних телефонів: ${p.sharedDevices}." else "",
                                    fontSize = 13.sp, lineHeight = 18.sp, color = m.textSecondary,
                                )
                            }
                            Switch(checked = one, enabled = !busy, onCheckedChange = { on ->
                                askThen(if (on) "Увімкнути «Один телефон — один обліковий запис»? З телефону, прив’язаного до іншого співробітника, увійти не можна. Спільних телефонів зараз: ${p.sharedDevices}."
                                else "Вимкнути правило? На одному телефоні знову зможуть працювати кілька облікових записів.") { AdminSecurity.setOneAccount(on) }
                            })
                        }
                    }
                }
            }
        }
        item { MineSearchField(query, { query = it }, "Ім’я, магазин, телефон, IP", {}) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiveFilter.entries.forEach { f ->
                    val n = all?.count { SecurityText.matches(it, f, "", now) }
                    MineChip(f.title + (n?.let { " · $it" } ?: ""), filter == f, { filter = f })
                }
            }
        }
        if (all == null && error == null) item { SecLoading() }
        val shown = all.orEmpty().filter { SecurityText.matches(it, filter, query, now) }
        if (all != null && shown.isEmpty()) item { SecNote(if (filter == LiveFilter.ONLINE) "Зараз ніхто не працює." else "За цим відбором нікого немає.") }
        items(shown, key = { it.uid }) { r ->
            val seen = parseTime(r.lastSeenAt)
            val on = SecurityText.online(seen, now)
            val (binding, bad) = SecurityText.binding(r, policy?.enforceAll == true)
            MineCard(Modifier.clickable { person = r }, padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(if (on) m.success else m.line)
                    Spacer(Modifier.width(10.dp))
                    Text(r.name?.ifBlank { null } ?: "Без імені", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (on) "В мережі" else SecurityText.lastSeen(seen, now), fontSize = 13.sp, color = if (on) m.success else m.textSecondary)
                }
                Text(
                    listOfNotNull(ua.chudo.scanner.data.AdminText.shopShort(r.shop).ifBlank { null }, if (r.blocked) "заблоковано" else if (!r.approved) "не підтверджено" else null).joinToString(" · "),
                    Modifier.padding(top = 2.dp), fontSize = 14.sp, color = m.textSecondary,
                )
                Text(listOfNotNull(r.device?.ifBlank { null } ?: "Телефону немає", r.lastIp?.ifBlank { null }).joinToString(" · "), fontSize = 14.sp, color = m.textSecondary)
                r.sharedWith?.takeIf { it.isNotBlank() }?.let { Text("Також на цьому телефоні: $it", fontSize = 13.sp, color = m.warningText) }
                parseTime(r.webSeenAt)?.let { Text("Вебадмінка: ${SecurityText.lastSeen(it, now)}", fontSize = 13.sp, color = m.textSecondary) }
                Text(binding, Modifier.padding(top = 4.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (bad) m.warningText else m.text)
            }
        }
    }
    person?.let { r ->
        AlertDialog(
            onDismissRequest = { person = null },
            title = { Text(r.name?.ifBlank { null } ?: "Без імені") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(listOfNotNull(r.device?.ifBlank { null }, r.lastIp?.ifBlank { null }).joinToString(" · ").ifBlank { "Телефону немає" }, fontSize = 14.sp, color = m.textSecondary)
                    if (r.pending) MineButton("Підтвердити новий телефон…", { person = null; onDevices() }, Modifier.fillMaxWidth(), tone = MineTone.ACCENT)
                    MineButton(if (r.required) "Зняти «лише з цього телефону»" else "Лише з прив’язаного телефону", {
                        person = null
                        askThen(if (!r.required) "Лише з прив’язаного телефону для ${r.name}?" + (if (r.bound) "\nПрацюватиме тільки з «${r.device ?: "поточного телефону"}»." else "\nТелефон ще не прив’язано — доступу не буде, доки не підтвердите його в «Доступ пристроїв».")
                        else "Зняти обов’язкову прив’язку з ${r.name}?") { AdminSecurity.setRequired(r.uid, !r.required) }
                    }, Modifier.fillMaxWidth())
                    MineButton(if (r.exempt) "Прибрати виняток для браузера" else "Виняток для браузера…", {
                        person = null
                        if (r.exempt) askThen("Прибрати виняток для ${r.name}? Якщо прив’язка обов’язкова, з браузера доступу не буде.") { AdminSecurity.setExempt(r.uid, false) }
                        else exemptFor = r
                    }, Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = { person = null }) { Text("Закрити") } },
        )
    }
    exemptFor?.let { r ->
        var reason by remember(r.uid) { mutableStateOf("Працює з вебадмінки на ПК") }
        AlertDialog(
            onDismissRequest = { exemptFor = null },
            title = { Text("Виняток для ${r.name}") },
            text = {
                Column {
                    Text("Навіщо працювати з браузера без прив’язаного телефону (буде в журналі).", fontSize = 14.sp, color = m.textSecondary)
                    OutlinedTextField(reason, { reason = it.take(200) }, Modifier.padding(top = 8.dp).fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    exemptFor = null
                    if (reason.isNotBlank()) perform("Виняток додано") { AdminSecurity.setExempt(r.uid, true, reason.trim()) }
                }) { Text("Додати") }
            },
            dismissButton = { TextButton(onClick = { exemptFor = null }) { Text("Скасувати") } },
        )
    }
    Confirm(ask?.first, "Так", onYes = {
        val action = ask?.second
        ask = null
        if (action != null) perform("Готово") { action() }
    }, onNo = { ask = null })
}

// ---------- Доступ пристроїв ----------

/** «Доступ пристроїв»: нові телефони чекають підтвердження; підтвердити, перенести з іншого співробітника, заблокувати. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminDevicesScreen(onBack: () -> Unit) {
    val m = Mine.colors
    var status by rememberSaveable { mutableStateOf(DeviceFilter.PENDING) }
    var query by rememberSaveable { mutableStateOf("") }
    var list by remember { mutableStateOf<List<DeviceAccessRow>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Pair<DeviceAccessRow, String>?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(status, query, reload) {
        delay(if (query.isEmpty()) 0 else 350)
        error = null
        try {
            list = AdminSecurity.deviceAccess(status, query)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.authMessage()
        }
    }
    SecList("Доступ пристроїв", onBack, onRefresh = { reload++ }) {
        item { MineSearchField(query, { query = it }, "Ім’я співробітника", {}) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DeviceFilter.entries.forEach { f -> MineChip(f.title, status == f, { status = f }) }
            }
        }
        message?.let { item { SecNote(it) } }
        error?.let { item { SecNote(it, warning = true) } }
        val l = list
        if (l == null && error == null) item { SecLoading() }
        if (l != null && l.isEmpty()) item { SecNote(if (status == DeviceFilter.PENDING) "Нових запитів немає." else "Записів немає.") }
        items(l.orEmpty(), key = { it.id }) { r ->
            MineCard(padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.name?.ifBlank { null } ?: "Без імені", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(SecurityText.deviceStatus(r.status), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (r.status == "pending") m.accent else if (r.status == "blocked") m.danger else m.textSecondary)
                }
                Text(listOfNotNull(SecurityText.DEVICE_KINDS[r.purpose], r.device?.ifBlank { null }).joinToString(" · "), Modifier.padding(top = 2.dp), fontSize = 14.sp)
                Text("Подано ${at(r.requestedAt)}" + (r.requestIp?.let { " · IP $it" } ?: ""), fontSize = 13.sp, color = m.textSecondary)
                if (r.seenAt != null) Text("Останній вхід ${at(r.seenAt)}" + (r.lastIp?.let { " · IP $it" } ?: ""), fontSize = 13.sp, color = m.textSecondary)
                if (r.enforced) Text("Лише з прив’язаного телефону", fontSize = 13.sp, color = m.textSecondary)
                r.deviceOwner?.takeIf { it.isNotBlank() }?.let { Text("Телефон уже прив’язаний до: $it", Modifier.padding(top = 4.dp), fontSize = 14.sp, color = m.warningText) }
                val actions = buildList {
                    if (r.status == "pending") add(if (r.deviceOwner.isNullOrBlank()) "approve" else "move")
                    if (r.status == "pending" || r.status == "approved") add("block")
                }
                if (actions.isNotEmpty()) Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEach { a ->
                        MineButton(
                            when (a) { "approve" -> "Підтвердити"; "move" -> "Перенести сюди"; else -> "Заблокувати" },
                            { ask = r to a }, Modifier.weight(1f), tone = if (a == "block") MineTone.OUTLINE else MineTone.ACCENT, enabled = !busy,
                        )
                    }
                }
            }
        }
    }
    val pending = ask
    Confirm(pending?.let { (r, a) ->
        when (a) {
            "approve" -> "Підтвердити цей пристрій для ${r.name}? Попередній пристрій цього типу втратить доступ."
            "move" -> "Цей телефон зараз прив’язаний до «${r.deviceOwner}». Перенести його на «${r.name}»? «${r.deviceOwner}» втратить доступ з цього телефону."
            else -> "Заблокувати цей пристрій ${r.name}? Його активні сеанси завершаться."
        }
    }, "Так", onYes = {
        val (r, a) = pending ?: return@Confirm
        ask = null
        scope.launch {
            busy = true
            try {
                message = if (AdminSecurity.decide(r.id, a)) "Готово" else "Запит змінився або у вас немає доступу. Оновіть список."
                reload++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.authMessage()
            } finally {
                busy = false
            }
        }
    }, onNo = { ask = null })
}

// ---------- Події безпеки ----------

/** «Події безпеки»: входи, реєстрації, зміни доступу — записує сама база. */
@Composable
fun AdminSecurityEventsScreen(onBack: () -> Unit) {
    val m = Mine.colors
    val list = remember { mutableStateListOf<SecurityLine>() }
    var loading by remember { mutableStateOf(true) }
    var more by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    suspend fun load(reset: Boolean) {
        loading = true
        error = null
        try {
            val page = AdminSecurity.events(beforeId = if (reset) null else list.lastOrNull()?.id)
            if (reset) list.clear()
            list.addAll(page)
            more = page.size == 30
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.authMessage()
        } finally {
            loading = false
        }
    }
    LaunchedEffect(reload) { load(reset = true) }
    SecList("Події безпеки", onBack, onRefresh = { reload++ }) {
        error?.let { item { SecNote(it, warning = true) } }
        if (!loading && list.isEmpty() && error == null) item { SecNote("Подій ще немає.") }
        items(list, key = { it.id }) { e ->
            MineCard(padding = 14.dp) {
                Row {
                    Text(SecurityText.securityTitle(e.action) + (e.whom?.let { " — $it" } ?: ""), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    Text(e.at?.let { AT.format(it) } ?: "—", fontSize = 13.sp, color = m.textSecondary)
                }
                Text(listOfNotNull(e.who, e.shop, e.outcome.ifBlank { null }).joinToString(" · "), Modifier.padding(top = 2.dp), fontSize = 14.sp, color = m.textSecondary)
                val meta = listOfNotNull(e.device?.ifBlank { null }, e.ip?.ifBlank { null }?.let { "IP $it" })
                if (meta.isNotEmpty()) Text(meta.joinToString(" · "), fontSize = 13.sp, color = m.textSecondary)
            }
        }
        if (loading) item { SecLoading() }
        else if (more) item { MineButton("Показати ще", { scope.launch { load(false) } }, Modifier.fillMaxWidth()) }
    }
}
