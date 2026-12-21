package ua.chudo.scanner.ui.admin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ua.chudo.scanner.chudoApp
import ua.chudo.scanner.data.AdminLogEntry
import ua.chudo.scanner.data.Employee
import ua.chudo.scanner.data.NetworkAdmin
import ua.chudo.scanner.data.NetworkAdminRepository
import ua.chudo.scanner.data.NetworkStockInfo
import ua.chudo.scanner.data.NetworkStockRepository
import ua.chudo.scanner.data.ShopDoc
import ua.chudo.scanner.data.ShopEntry
import ua.chudo.scanner.data.StaffAction
import ua.chudo.scanner.data.StaffMember
import ua.chudo.scanner.data.StoreDoc
import ua.chudo.scanner.ui.auth.authMessage
import ua.chudo.scanner.ui.common.MineButton
import ua.chudo.scanner.ui.common.MineCard
import ua.chudo.scanner.ui.common.MineChip
import ua.chudo.scanner.ui.common.MineHeader
import ua.chudo.scanner.ui.common.MineSearchField
import ua.chudo.scanner.ui.common.MineTone
import ua.chudo.scanner.ui.theme.Mine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Усе для екранів адміністрування: один завантажений знімок мережі. */
data class AdminData(
    val entries: List<ShopEntry> = emptyList(),
    val shops: List<ShopDoc> = emptyList(),
    val stores: Map<String, StoreDoc> = emptyMap(),
    val staff: List<StaffMember> = emptyList(),
    val history: List<AdminLogEntry> = emptyList(),
    val stockInfo: NetworkStockInfo? = null,
    /** «Мій магазин»: нові запити на скидання пароля (лише Supabase). */
    val resets: List<ua.chudo.scanner.data.PasswordRequest> = emptyList(),
)

class NetworkAdminViewModel(
    private val employee: Employee,
    private val repo: NetworkAdminRepository,
    private val stock: NetworkStockRepository,
    private val regionName: (String) -> String,
    /** Лише свій магазин («Мій магазин» адміна магазину). */
    private val ownShopOnly: Boolean,
) : ViewModel() {
    private val _data = MutableStateFlow<AdminData?>(null)
    val data = _data.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private var passwordStatus = ua.chudo.scanner.data.PasswordStatus.NEW

    init {
        load()
        // Нова анкета чи зміна прав — перечитати (Supabase Realtime; з Firestore потік порожній).
        viewModelScope.launch { runCatching { repo.staffChanges().collect { load() } } }
    }

    fun showPasswords(status: ua.chudo.scanner.data.PasswordStatus) {
        passwordStatus = status
        load()
    }

    fun load() = viewModelScope.launch {
        _error.value = null
        try {
            _data.value = coroutineScope {
                if (ownShopOnly) {
                    val staff = async { repo.staff(employee.homeShopId) }
                    val resets = async {
                        if (ua.chudo.scanner.data.Backend.isSupabase) {
                            runCatching { ua.chudo.scanner.data.PasswordRequests.forShop(employee.homeShopId, passwordStatus) }.getOrDefault(emptyList())
                        } else emptyList()
                    }
                    val log = async { runCatching { repo.shopHistory(employee.homeShopId) }.getOrDefault(emptyList()) }
                    AdminData(staff = staff.await(), resets = resets.await(), history = log.await())
                } else {
                    val shops = async { repo.shops() }
                    val stores = async { runCatching { stock.stores() }.getOrDefault(emptyMap()) }
                    val staff = async { repo.staff() }
                    val agents = async { runCatching { repo.agents() }.getOrDefault(emptyList()) }
                    val history = async { runCatching { repo.history() }.getOrDefault(emptyList()) }
                    val info = async { runCatching { stock.info() }.getOrNull() }
                    // Запити «Забули пароль?» з усіх магазинів: їх обробляє лише адмін мережі (з 04.12).
                    val resets = async {
                        if (!ua.chudo.scanner.data.Backend.isSupabase) emptyList()
                        else shops.await().map { s -> async { runCatching { ua.chudo.scanner.data.PasswordRequests.pending(s.id) }.getOrDefault(emptyList()) } }
                            .flatMap { it.await() }.sortedByDescending { it.createdAt }
                    }
                    val entries = NetworkAdmin.directory(shops.await(), stores.await(), staff.await(), agents.await(), regionName)
                    val codeOf = entries.filter { it.shopId != null }.associate { it.shopId!! to it.code }
                    AdminData(entries, shops.await(), stores.await(), staff.await().map { it.copy(code = codeOf[it.shopId]) }, history.await(), info.await(), resets = resets.await())
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _error.value = e.authMessage()
        }
    }

    fun apply(m: StaffMember, action: StaffAction, target: ShopDoc? = null, onDone: (String) -> Unit) = act(onDone, "Готово: ${action.title.lowercase()}") {
        repo.apply(employee.uid, m, action, target)
    }

    /** Склад 1С ↔ магазин: stores/{код}.shopId і shops/{shopId}.code1C. */
    fun link(code: String, shopId: String, onDone: (String) -> Unit) = act(onDone, "ЧО $code прив'язано") {
        stock.link(code, shopId)
        repo.log(employee.uid, "linkStore", code, shopId)
    }

    /** Тимчасовий пароль віддаємо лише в [onPassword] — у стані екрана він не зберігається. */
    fun resetPassword(request: ua.chudo.scanner.data.PasswordRequest, onPassword: (String) -> Unit, onDone: (String) -> Unit) =
        viewModelScope.launch {
            if (_busy.value) return@launch
            _busy.value = true
            try {
                onPassword(ua.chudo.scanner.data.PasswordRequests.reset(request.id))
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ua.chudo.scanner.data.ResetFailed) {
                onDone(e.message.orEmpty())
            } catch (e: Exception) {
                onDone(e.authMessage())
            } finally {
                _busy.value = false
            }
        }

    /** Запит із секретом: дозволяємо, пароль співробітник придумає сам. */
    fun allowPassword(request: ua.chudo.scanner.data.PasswordRequest, onDone: (String) -> Unit) =
        viewModelScope.launch {
            if (_busy.value) return@launch
            _busy.value = true
            try {
                ua.chudo.scanner.data.PasswordRequests.allow(request.id)
                onDone("Готово: ${request.name ?: request.phone} придумає новий пароль у застосунку.")
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ua.chudo.scanner.data.ResetFailed) {
                onDone(e.message.orEmpty())
            } catch (e: Exception) {
                onDone(e.authMessage())
            } finally {
                _busy.value = false
            }
        }

    fun dismissReset(request: ua.chudo.scanner.data.PasswordRequest, onDone: (String) -> Unit) = act(onDone, "Запит відхилено") {
        ua.chudo.scanner.data.PasswordRequests.reject(request.id, employee.uid)
    }

    fun setJob(m: StaffMember, job: ua.chudo.scanner.data.JobTitle?, onDone: (String) -> Unit) =
        act(onDone, "Посада: ${job?.title ?: "не вказано"}") { repo.setJobTitle(employee.uid, m, job) }

    /** ПІБ співробітника (лише адмін мережі; сервер пише стару й нову назву в журнал дій). */
    fun rename(m: StaffMember, name: String, onDone: (String) -> Unit) =
        act(onDone, "ПІБ змінено: $name") { ua.chudo.scanner.data.SupabaseUsers.setStaffName(m.uid, name) }

    /** Останні входи співробітника: з телефону, iPhone / вебу, у вебадмінку — час, IP, пристрій. */
    suspend fun logins(m: StaffMember): List<ua.chudo.scanner.data.LoginEvent> = ua.chudo.scanner.data.SupabaseUsers.logins(m.uid)

    fun logActAs(shopId: String, code: String?) = viewModelScope.launch {
        runCatching { repo.log(employee.uid, "actAs", code ?: shopId, shopId) }
    }

    private fun act(onDone: (String) -> Unit, ok: String, block: suspend () -> Unit) = viewModelScope.launch {
        if (_busy.value) return@launch
        _busy.value = true
        try {
            block()
            onDone(ok)
            load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onDone(e.authMessage())
        } finally {
            _busy.value = false
        }
    }
}

@Composable
private fun adminVm(employee: Employee, ownShopOnly: Boolean = false): NetworkAdminViewModel {
    val app = LocalContext.current.chudoApp
    return viewModel(
        key = "admin-${employee.uid}-$ownShopOnly",
        factory = viewModelFactory {
            initializer {
                NetworkAdminViewModel(employee, NetworkAdminRepository(com.google.firebase.firestore.FirebaseFirestore.getInstance()), app.networkStock,
                    { code -> app.prefs.allRegions.firstOrNull { it.code == code }?.name ?: code }, ownShopOnly)
            }
        },
    )
}

private val DATE = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.forLanguageTag("uk"))
private fun date(d: Date?) = d?.let { DATE.format(it) } ?: "—"

// ---------- Меню ----------

/** «Профіль → Адміністрування мережі» (лише superAdmin). */
@Composable
fun NetworkAdminScreen(
    employee: Employee, onBack: () -> Unit,
    onShops: () -> Unit, onStaff: () -> Unit, onHistory: () -> Unit,
    onSettings: (() -> Unit)? = null,
) {
    val vm = adminVm(employee)
    val data by vm.data.collectAsStateWithLifecycle()
    val m = Mine.colors
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { MineHeader("Адміністрування мережі", onBack) }
        item {
            AdminRow("Магазини", data?.let { d -> "${d.entries.count { it.shopId != null }} магазинів · складів 1С: ${d.stores.size}" } ?: "Завантажую…", onShops)
        }
        item {
            val pending = data?.staff?.count { it.pending } ?: 0
            AdminRow("Співробітники", data?.let { "${it.staff.count { s -> s.approved }} підтверджених" + if (pending > 0) " · очікують: $pending" else "" } ?: "Завантажую…", onStaff, accent = pending > 0)
        }
        item { AdminRow("Історія завантажень", "Залишки мережі й дії адмінів", onHistory) }
        onSettings?.let { item { AdminRow("Налаштування мережі", "Що бачать співробітники: кількість, ціна магазину", it) } }
    }
}

// ---------- Налаштування мережі ----------

/** Галочки мережі — ті самі, що у вебадмінці («Налаштування мережі» → «Залишки»). Кожна зміна — у журнал дій. */
@Composable
fun NetworkSettingsScreen(onBack: () -> Unit) {
    val m = Mine.colors
    val scope = rememberCoroutineScope()
    val state = remember { mutableStateMapOf<ua.chudo.scanner.data.NetworkSetting, Boolean?>() }
    var loaded by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf<Pair<ua.chudo.scanner.data.NetworkSetting, Boolean>?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        ua.chudo.scanner.data.NetworkSetting.entries.forEach { s ->
            state[s] = try { ua.chudo.scanner.data.SupabaseUsers.networkSetting(s) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        }
        loaded = true
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { MineHeader("Налаштування мережі", onBack) }
        message?.let { item { Text(it, fontSize = 15.sp, color = m.textSecondary) } }
        if (!loaded) item { CircularProgressIndicator(color = m.accent) }
        else items(ua.chudo.scanner.data.NetworkSetting.entries.toList(), key = { it.name }) { s ->
            val on = state[s]
            MineCard(padding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(s.title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(on?.let(s::text) ?: "Не вдалося завантажити. Перевірте інтернет і спробуйте ще раз.",
                            Modifier.padding(top = 4.dp), fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary)
                    }
                    androidx.compose.material3.Switch(checked = on == true, onCheckedChange = { ask = s to it }, enabled = on != null && !busy)
                }
            }
        }
        item { Text("Кожна зміна записується в журнал дій.", Modifier.padding(horizontal = 4.dp), fontSize = 14.sp, color = m.textSecondary) }
    }
    ask?.let { (s, on) ->
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text(if (on) "Увімкнути?" else "Вимкнути?") },
            text = { Text("«${s.title}»\n\n${s.text(on)}") },
            confirmButton = {
                TextButton(onClick = {
                    ask = null
                    busy = true
                    scope.launch {
                        try {
                            ua.chudo.scanner.data.SupabaseUsers.setNetworkSetting(s, on)
                            state[s] = on
                            message = (if (on) "Увімкнено: " else "Вимкнено: ") + s.title.lowercase()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            message = e.authMessage()
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(if (on) "Увімкнути" else "Вимкнути") }
            },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Скасувати") } },
        )
    }
}

@Composable
private fun AdminRow(title: String, note: String, onClick: () -> Unit, accent: Boolean = false) {
    val m = Mine.colors
    MineCard(Modifier.clickable(onClick = onClick), padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(note, Modifier.padding(top = 4.dp), fontSize = 14.sp, lineHeight = 19.sp, color = if (accent) m.link else m.textSecondary)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = m.textSecondary)
        }
    }
}

// ---------- Магазини ----------

@Composable
fun ShopsAdminScreen(employee: Employee, onBack: () -> Unit, onActAs: (ShopEntry) -> Unit, onStaffOf: (String) -> Unit) {
    val vm = adminVm(employee)
    val data by vm.data.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var linking by remember { mutableStateOf<ShopEntry?>(null) }
    var actAs by remember { mutableStateOf<ShopEntry?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val m = Mine.colors

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { MineHeader("Магазини", onBack) }
        item { MineSearchField(query, { query = it }, "Місто або номер (ЧО 62)", {}) }
        message?.let { item { Text(it, fontSize = 15.sp, color = m.success) } }
        error?.let { item { Text(it, fontSize = 15.sp, color = m.warningText) } }
        val d = data
        if (d == null) item { CircularProgressIndicator(color = m.accent) }
        else items(NetworkAdmin.search(d.entries, query), key = { it.shopId ?: "store-${it.code}" }) { e ->
            MineCard(padding = 16.dp) {
                Text("${e.title} · ${e.city}", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                if (e.address.isNotBlank()) Text(e.address, fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary)
                if (e.shopId != null) {
                    Text(
                        "Співробітників: ${e.staff}" + (if (e.pending > 0) " · очікують: ${e.pending}" else "") +
                            " · ПК з Godex на зв'язку: ${e.pcsOnline}",
                        Modifier.padding(top = 6.dp), fontSize = 14.sp, lineHeight = 19.sp,
                    )
                    Text("Залишки оновлено: ${date(e.stockUpdatedAt)}", fontSize = 14.sp, color = m.textSecondary)
                } else {
                    Text("Склад 1С ще не прив'язано до магазину застосунку.", Modifier.padding(top = 6.dp), fontSize = 14.sp, color = m.warningText)
                }
                if (e.shopId != null) {
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MineButton("Працювати тут", { actAs = e }, Modifier.weight(1f), tone = MineTone.ACCENT)
                        MineButton("Співробітники", { onStaffOf(e.shopId) }, Modifier.weight(1f))
                    }
                    MineButton(if (e.code == null) "Прив'язати склад 1С" else "Змінити склад 1С", { linking = e }, Modifier.padding(top = 8.dp).fillMaxWidth(), enabled = !busy)
                }
            }
        }
        item { Spacer(Modifier.padding(12.dp)) }
    }

    actAs?.let { e ->
        AlertDialog(
            onDismissRequest = { actAs = null },
            title = { Text("Працювати як у ${e.title}?") },
            text = { Text("«Принтери», «Залишки», «Замовлення» і друк перемкнуться на цей магазин до кнопки «Повернутися». Твоя анкета не зміниться.") },
            confirmButton = { TextButton(onClick = { vm.logActAs(e.shopId!!, e.code); actAs = null; onActAs(e) }) { Text("Перемкнути") } },
            dismissButton = { TextButton(onClick = { actAs = null }) { Text("Скасувати") } },
        )
    }
    linking?.let { e ->
        val stores = data?.stores.orEmpty().toSortedMap(compareBy({ it.toIntOrNull() ?: Int.MAX_VALUE }, { it }))
        AlertDialog(
            onDismissRequest = { linking = null },
            title = { Text("Склад 1С для «${e.address}»") },
            text = {
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(stores.entries.toList(), key = { it.key }) { (code, st) ->
                        Column(Modifier.fillMaxWidth().clickable(enabled = !busy) {
                            vm.link(code, e.shopId!!) { message = it }
                            linking = null
                        }.padding(vertical = 10.dp)) {
                            Text("ЧО $code · ${st.city}", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(st.name, fontSize = 13.sp, color = m.textSecondary)
                        }
                        HorizontalDivider(color = m.line)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { linking = null }) { Text("Закрити") } },
        )
    }
}

// ---------- Співробітники ----------

/**
 * «Співробітники»: superAdmin — усі магазини, фільтри «Очікують», магазин, місто;
 * адмін магазину («Мій магазин», [ownShopOnly]) — лише свій магазин.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StaffAdminScreen(employee: Employee, onBack: () -> Unit, shopFilter: String? = null, ownShopOnly: Boolean = false, pendingFirst: Boolean = false, passwordsOnly: Boolean = false) {
    val vm = adminVm(employee, ownShopOnly)
    val data by vm.data.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var pendingOnly by rememberSaveable { mutableStateOf(pendingFirst) }
    var blockedOnly by rememberSaveable { mutableStateOf(false) }
    var city by rememberSaveable { mutableStateOf<String?>(null) }
    var shop by rememberSaveable { mutableStateOf(shopFilter) }
    var query by rememberSaveable { mutableStateOf("") }
    var chosen by remember { mutableStateOf<StaffMember?>(null) }
    var confirm by remember { mutableStateOf<Triple<StaffMember, StaffAction, ShopDoc?>?>(null) }
    var transfer by remember { mutableStateOf<StaffMember?>(null) }
    var jobFor by remember { mutableStateOf<StaffMember?>(null) }
    var renameFor by remember { mutableStateOf<StaffMember?>(null) }
    var loginsFor by remember { mutableStateOf<StaffMember?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var passwordStatus by rememberSaveable { mutableStateOf(ua.chudo.scanner.data.PasswordStatus.NEW) }
    var confirmReset by remember { mutableStateOf<ua.chudo.scanner.data.PasswordRequest?>(null) }
    // Лише в пам’яті: після закриття вікна пароль більше ніде не видно.
    var tempPassword by remember { mutableStateOf<Pair<ua.chudo.scanner.data.PasswordRequest, String>?>(null) }
    tempPassword?.let { (r, pass) -> TempPasswordDialog(r, pass) { tempPassword = null } }
    LaunchedEffect(passwordStatus, passwordsOnly) {
        if (passwordsOnly) vm.showPasswords(passwordStatus)
    }
    val m = Mine.colors
    val d = data
    val cityOfShop = d?.entries.orEmpty().filter { it.shopId != null }.associate { it.shopId!! to it.city }
    fun cityOf(s: StaffMember) = cityOfShop[s.shopId] ?: s.region

    if (ownShopOnly) MyShopContent(
        employee.shop, d?.staff, error, message, busy,
        resets = d?.resets.orEmpty(),
        log = d?.history.orEmpty(),
        passwordsOnly = passwordsOnly,
        passwordStatus = passwordStatus,
        onPasswordStatus = { passwordStatus = it },
        onReset = { confirmReset = it },
        onDismissReset = { r -> vm.dismissReset(r) { message = it } },
        canReject = { s -> StaffAction.REJECT in NetworkAdmin.actions(s, employee.uid, false) },
        onBack = onBack,
        onApprove = { s -> vm.apply(s, StaffAction.APPROVE, null) { message = it } },
        onReject = { s -> confirm = Triple(s, StaffAction.REJECT, null) },
        onOpen = { chosen = it },
    ) else LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { MineHeader(if (ownShopOnly) "Мій магазин" else "Співробітники", onBack) }
        if (ownShopOnly) item { Text(employee.shop, Modifier.padding(horizontal = 4.dp), fontSize = 15.sp, color = m.textSecondary) }
        item { MineSearchField(query, { query = it }, "Ім'я, телефон або магазин", {}) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MineChip("Очікують" + (d?.staff?.count { it.pending }?.takeIf { it > 0 }?.let { " · $it" } ?: ""), pendingOnly, { pendingOnly = !pendingOnly; if (pendingOnly) blockedOnly = false })
                MineChip("Заблоковані" + (d?.staff?.count { it.blocked }?.takeIf { it > 0 }?.let { " · $it" } ?: ""), blockedOnly, { blockedOnly = !blockedOnly; if (blockedOnly) pendingOnly = false })
                if (!ownShopOnly) {
                    shop?.let { id -> MineChip("Магазин: ${d?.entries?.firstOrNull { it.shopId == id }?.title ?: "обраний"} ✕", true, { shop = null }) }
                    d?.entries?.map { it.city }?.filter { it.isNotBlank() }?.distinct()?.sorted()?.forEach { c ->
                        MineChip(c, city == c, { city = if (city == c) null else c })
                    }
                }
            }
        }
        message?.let { item { Text(it, fontSize = 15.sp, color = m.success) } }
        error?.let { item { Text(it, fontSize = 15.sp, color = m.warningText) } }
        if (d == null) item { CircularProgressIndicator(color = m.accent) }
        else {
            if (d.resets.isNotEmpty()) {
                item { Text("Запити на пароль · ${d.resets.size}", Modifier.padding(horizontal = 4.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = m.text) }
                items(d.resets, key = { "r-" + it.id }) { r ->
                    ResetRow(r, busy, onReset = { confirmReset = it }, onDismiss = { vm.dismissReset(it) { msg -> message = msg } })
                }
            }
            val list = NetworkAdmin.filterStaff(d.staff, pendingOnly, shop, city, ::cityOf, query, blockedOnly)
            if (list.isEmpty()) item { Text("Нікого не знайдено.", fontSize = 15.sp, color = m.textSecondary) }
            items(list, key = { it.uid }) { s ->
                MineCard(Modifier.clickable { chosen = s }, padding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.name.ifBlank { s.phone }, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            when { s.blocked -> "Заблоковано"; s.superAdmin -> "Адмін мережі"; s.pending -> "Очікує"; !s.approved -> "Вимкнено"; s.admin -> "Адмін"; else -> "" },
                            fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (s.pending) m.accent else m.textSecondary,
                        )
                    }
                    Text(listOfNotNull(s.code?.let { "ЧО $it" }, cityOf(s).ifBlank { null }, s.shop.ifBlank { null }).joinToString(" · "), fontSize = 14.sp, color = m.textSecondary)
                    Text(s.phone, fontSize = 14.sp, color = m.textSecondary)
                    if (s.job == null) s.requestedJob?.let { Text("Посада в анкеті: ${it.title}", fontSize = 14.sp, color = m.textSecondary) }
                }
            }
        }
        item { Spacer(Modifier.padding(12.dp)) }
    }

    chosen?.let { s ->
        val actions = NetworkAdmin.actions(s, employee.uid, employee.superAdmin && !ownShopOnly)
        AlertDialog(
            onDismissRequest = { chosen = null },
            title = { Text(s.name.ifBlank { s.phone }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s.shop.ifBlank { "Без магазину" }, fontSize = 14.sp, color = m.textSecondary)
                    s.requestedJob?.let { Text("Посада в анкеті: ${it.title}", fontSize = 14.sp, color = m.textSecondary) }
                    val canJob = ua.chudo.scanner.data.Team.canSetJob(s)
                    if (canJob) MineButton("Посада: ${s.job?.title ?: "не вказано"}", {
                        chosen = null
                        jobFor = s
                    }, Modifier.fillMaxWidth(), tone = MineTone.OUTLINE, enabled = !busy)
                    // Адмін мережі: ПІБ і входи — як у вебадмінці.
                    val network = employee.superAdmin && !ownShopOnly && ua.chudo.scanner.data.Backend.isSupabase
                    if (network) {
                        MineButton("Змінити ПІБ", { chosen = null; renameFor = s }, Modifier.fillMaxWidth(), tone = MineTone.OUTLINE, enabled = !busy)
                        MineButton("Входи й пристрій", { chosen = null; loginsFor = s }, Modifier.fillMaxWidth(), tone = MineTone.OUTLINE)
                    }
                    if (actions.isEmpty() && !canJob && !network) Text("Змінити цю анкету з телефону не можна.", fontSize = 14.sp)
                    actions.forEach { a ->
                        MineButton(a.title, {
                            chosen = null
                            if (a == StaffAction.TRANSFER) transfer = s else confirm = Triple(s, a, null)
                        }, Modifier.fillMaxWidth(), tone = if (a == StaffAction.BLOCK || a == StaffAction.REJECT) MineTone.DANGER else MineTone.OUTLINE, enabled = !busy)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { chosen = null }) { Text("Закрити") } },
        )
    }
    transfer?.let { s ->
        AlertDialog(
            onDismissRequest = { transfer = null },
            title = { Text("У який магазин?") },
            text = {
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(d?.shops.orEmpty().filter { it.id != s.shopId }.sortedWith(compareBy({ it.region }, { it.address })), key = { it.id }) { target ->
                        val e = d?.entries?.firstOrNull { it.shopId == target.id }
                        Column(Modifier.fillMaxWidth().clickable { transfer = null; confirm = Triple(s, StaffAction.TRANSFER, target) }.padding(vertical = 10.dp)) {
                            Text(listOfNotNull(e?.code?.let { "ЧО $it" }, e?.city).joinToString(" · ").ifBlank { target.region }, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(target.address, fontSize = 13.sp, color = m.textSecondary)
                        }
                        HorizontalDivider(color = m.line)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { transfer = null }) { Text("Скасувати") } },
        )
    }
    jobFor?.let { s ->
        AlertDialog(
            onDismissRequest = { jobFor = null },
            title = { Text("Посада · ${s.name.ifBlank { s.phone }}") },
            text = {
                Column(Modifier.selectableGroup()) {
                    (ua.chudo.scanner.data.JobTitle.entries.map { it as ua.chudo.scanner.data.JobTitle? } + null).forEach { job ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(s.job == job, enabled = !busy, role = Role.RadioButton) { jobFor = null; vm.setJob(s, job) { message = it } },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = s.job == job, onClick = null)
                            Text(job?.title ?: "Не вказано", Modifier.padding(start = 12.dp), fontSize = 16.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { jobFor = null }) { Text("Скасувати") } },
        )
    }
    renameFor?.let { s ->
        var name by remember(s.uid) { mutableStateOf(s.name) }
        val problem = ua.chudo.scanner.data.StaffLogins.nameError(name)
        val clean = ua.chudo.scanner.data.StaffLogins.cleanName(name)
        AlertDialog(
            onDismissRequest = { renameFor = null },
            title = { Text("ПІБ співробітника") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedTextField(
                        name, { name = it.take(200) }, Modifier.fillMaxWidth(),
                        label = { Text("Прізвище, ім’я, по батькові") }, singleLine = true,
                    )
                    Text(problem ?: "Співробітник побачить нове ПІБ у застосунку; зміна — у журнал дій.", fontSize = 14.sp,
                        color = if (problem != null && name.isNotEmpty()) m.warningText else m.textSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = { renameFor = null; vm.rename(s, clean) { message = it } },
                    enabled = problem == null && clean != s.name && !busy) { Text("Зберегти") }
            },
            dismissButton = { TextButton(onClick = { renameFor = null }) { Text("Скасувати") } },
        )
    }
    loginsFor?.let { s ->
        var rows by remember(s.uid) { mutableStateOf<List<ua.chudo.scanner.data.LoginEvent>?>(null) }
        var failed by remember(s.uid) { mutableStateOf<String?>(null) }
        LaunchedEffect(s.uid) {
            try { rows = vm.logins(s) } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = e.authMessage() }
        }
        AlertDialog(
            onDismissRequest = { loginsFor = null },
            title = { Text("Входи · ${s.name.ifBlank { s.phone }}") },
            text = {
                val list = rows
                val error = failed
                when {
                    error != null -> Text(error, fontSize = 15.sp, color = m.warningText)
                    list == null -> CircularProgressIndicator(color = m.accent)
                    list.isEmpty() -> Text("Входів ще не записано.", fontSize = 15.sp, color = m.textSecondary)
                    else -> LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(list) { e ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                Text(ua.chudo.scanner.data.StaffLogins.title(e.action), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text(ua.chudo.scanner.data.StaffLogins.line(e, DATE::format), fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary)
                            }
                            HorizontalDivider(color = m.line)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { loginsFor = null }) { Text("Закрити") } },
        )
    }
    confirmReset?.let { r ->
        AlertDialog(
            onDismissRequest = { confirmReset = null },
            title = { Text("Скинути пароль?") },
            text = { Text(ua.chudo.scanner.data.passwordResetConfirm(r.selfService, r.name ?: r.phone, r.phone)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = null
                    if (ua.chudo.scanner.data.passwordResetUsesAllow(r.selfService)) vm.allowPassword(r) { message = it }
                    else vm.resetPassword(r, onPassword = { tempPassword = r to it }) { message = it }
                }) { Text("Скинути") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = null }) { Text("Скасувати") } },
        )
    }
    confirm?.let { (s, a, target) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(a.title + "?") },
            text = { Text(NetworkAdmin.confirmText(a, s, target)) },
            confirmButton = { TextButton(onClick = { confirm = null; vm.apply(s, a, target) { message = it } }) { Text(a.title) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Скасувати") } },
        )
    }
}

// ---------- Історія ----------

/** Історія завантажень залишків мережі (meta/stock і adminLog) та останні дії адмінів. */
@Composable
fun AdminHistoryScreen(employee: Employee, onBack: () -> Unit) {
    val vm = adminVm(employee)
    val data by vm.data.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val m = Mine.colors
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { MineHeader("Історія завантажень", onBack) }
        error?.let { item { Text(it, fontSize = 15.sp, color = m.warningText) } }
        val d = data
        if (d == null) item { CircularProgressIndicator(color = m.accent) }
        else {
            val names = d.staff.associate { it.uid to it.name.ifBlank { it.phone } }
            item {
                MineCard(padding = 16.dp) {
                    Text("Останнє завантаження", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = m.textSecondary)
                    Text(
                        d.stockInfo?.let { "${date(it.updatedAt)} · ${it.updatedBy.orEmpty()} · ${it.items} товарів · ${it.stores} магазинів" }
                            ?: "Залишки мережі ще не завантажували.",
                        Modifier.padding(top = 4.dp), fontSize = 15.sp, lineHeight = 21.sp,
                    )
                }
            }
            val imports = d.history.filter { it.action == NetworkStockRepository.ACTION }
            item { Text("Завантаження залишків", Modifier.padding(start = 4.dp, top = 8.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            if (imports.isEmpty()) item { Text("Записів ще немає.", fontSize = 15.sp, color = m.textSecondary) }
            items(imports, key = { "i-" + it.id }) { h -> LogRow(h, names) }
            val actions = d.history.filter { it.action != NetworkStockRepository.ACTION }.take(30)
            item { Text("Дії адмінів", Modifier.padding(start = 4.dp, top = 8.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            if (actions.isEmpty()) item { Text("Записів ще немає.", fontSize = 15.sp, color = m.textSecondary) }
            items(actions, key = { "a-" + it.id }) { h -> LogRow(h, names) }
        }
        item { Spacer(Modifier.padding(12.dp)) }
    }
}

private val ACTION_TITLES = StaffAction.entries.associate { it.log to it.title } + mapOf(
    NetworkStockRepository.ACTION to "Завантаження залишків мережі",
    "actAs" to "Працювати як у магазині",
    "linkStore" to "Склад 1С ↔ магазин",
    "jobTitle" to "Посада",
)

@Composable
private fun LogRow(h: AdminLogEntry, names: Map<String, String>) {
    val m = Mine.colors
    MineCard(padding = 14.dp) {
        Row {
            Text(ACTION_TITLES[h.action] ?: h.action, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text(date(h.at), fontSize = 13.sp, color = m.textSecondary)
        }
        Text(
            listOfNotNull(names[h.by] ?: h.by, h.target.takeIf { it.isNotBlank() }?.let { names[it] ?: it }, h.details.ifBlank { null }).joinToString(" · "),
            Modifier.padding(top = 2.dp), fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary,
        )
    }
}
