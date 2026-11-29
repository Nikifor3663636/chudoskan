package ua.chudo.scanner.ui.profile

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ua.chudo.scanner.R
import ua.chudo.scanner.chudoApp
import ua.chudo.scanner.ui.common.initials
import ua.chudo.scanner.data.Employee
import ua.chudo.scanner.ui.auth.PasswordDialog
import ua.chudo.scanner.ui.auth.authMessage
import ua.chudo.scanner.ui.common.formatPhone
import ua.chudo.scanner.ui.common.maskPhone
import ua.chudo.scanner.ui.theme.Mine
import ua.chudo.scanner.ui.theme.ThemeMode
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

@Composable
fun ProfileScreen(
    employee: Employee, onBack: () -> Unit, onPrinters: (() -> Unit)?,
    /** «Адміністрування мережі» — лише superAdmin. */
    onNetworkAdmin: (() -> Unit)? = null,
    /** «Мій магазин» — адмін магазину (співробітники свого магазину). */
    onMyShop: (() -> Unit)? = null,
    onScannerSettings: () -> Unit = {},
    onOperations: () -> Unit = {},
    /** «Колектив магазину»: хто керуючий, старші продавці, продавці. */
    onTeam: () -> Unit = {},
) {
    val app = LocalContext.current.chudoApp
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var editName by rememberSaveable { mutableStateOf(false) }
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    var changePassword by rememberSaveable { mutableStateOf(false) }
    val region = app.prefs.allRegions.firstOrNull { it.code == employee.region }
    // Посада (ставить адмін магазину) і права: «Старший продавець · Адмін магазину».
    val role = when {
        employee.superAdmin -> "Адмін мережі"
        employee.stockAdmin && employee.jobTitle == null && !employee.admin -> "Адмін залишків"
        else -> ua.chudo.scanner.data.Team.subtitle(employee.jobTitle, employee.admin)
    }
    BackHandler(onBack = onBack)

    var checking by remember { mutableStateOf(false) }

    val theme by app.prefs.themeMode.collectAsStateWithLifecycle()
    // «Офлайн-режим»: без копії залишків вмикати нема сенсу — спершу завантажуємо її (потрібен інтернет).
    val offlineMode by app.prefs.offlineMode.collectAsStateWithLifecycle()
    var snapshot by remember(employee.uid, employee.shopId) { mutableStateOf<ua.chudo.scanner.data.OfflineStockSnapshot?>(null) }
    var offlineBusy by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(employee.uid, employee.shopId) { snapshot = runCatching { app.offlineStock.load(employee) }.getOrNull() }
    fun changeOfflineMode(on: Boolean) {
        if (!on) { app.prefs.setOfflineMode(false); message = "Офлайн-режим вимкнено."; return }
        if (snapshot != null) { app.prefs.setOfflineMode(true); message = null; return }
        scope.launch {
            offlineBusy = true
            message = null
            try {
                snapshot = app.offlineStock.download(employee, app.networkLookup)
                app.prefs.setOfflineMode(true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "Не вдалося зберегти копію залишків: " + (e.message ?: "немає інтернету") +
                    ". Офлайн-режим не ввімкнено — підключіться до інтернету й спробуйте ще раз."
            } finally {
                offlineBusy = false
            }
        }
    }
    ProfileContent(
        ProfileUi(
            name = employee.name, phone = maskPhone(formatPhone(employee.phone)), city = region?.name ?: employee.region,
            shop = employee.actingCode?.let { "ЧО $it" } ?: employee.shop, role = role,
            theme = theme, admin = onPrinters != null, message = message,
            networkAdmin = onNetworkAdmin != null, myShop = onMyShop != null,
            version = app.updater.currentVersion, checking = checking,
            offlineMode = offlineMode, offlineBusy = offlineBusy,
            offlineNote = offlineModeNote(offlineMode, snapshot?.updatedAt, snapshot?.rows?.size),
        ),
        onOfflineMode = ::changeOfflineMode,
        onScannerSettings = onScannerSettings, onOperations = onOperations, onTeam = onTeam,
        onEditName = { editName = true }, onTheme = app.prefs::setThemeMode,
        onPrinters = { onPrinters?.invoke() },
        onNetworkAdmin = { onNetworkAdmin?.invoke() }, onMyShop = { onMyShop?.invoke() }, onPassword = { changePassword = true }, onLogout = { confirmLogout = true },
        onCheckUpdate = {
            if (!checking) scope.launch {
                checking = true
                message = null
                val checked = try {
                    app.updater.check(force = true)
                } finally {
                    checking = false
                }
                message = when (val s = app.updater.state.value) {
                    is ua.chudo.scanner.data.UpdateState.Available -> {
                        launch { app.updater.download() }
                        "Є версія ${s.info.version} — завантажую. Далі натисніть «Встановити» на головному екрані."
                    }
                    is ua.chudo.scanner.data.UpdateState.Ready -> "Версія ${s.info.version} уже завантажена — «Встановити» на головному екрані."
                    is ua.chudo.scanner.data.UpdateState.Downloading -> "Оновлення завантажується."
                    is ua.chudo.scanner.data.UpdateState.NeedPermission -> "Дозвольте встановлення застосунків у налаштуваннях Android."
                    is ua.chudo.scanner.data.UpdateState.Failed -> s.message
                    ua.chudo.scanner.data.UpdateState.None -> if (checked) "У вас остання версія."
                        else "Не вдалося перевірити оновлення. Спробуйте ще раз."
                }
            }
        },
    )

    if (changePassword) {
        PasswordDialog(
            onDismiss = { changePassword = false },
            onDone = { changePassword = false; message = "Пароль змінено." },
        )
    }

    if (editName) {
        var name by rememberSaveable { mutableStateOf(employee.name) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { editName = false },
            title = { Text("Ім'я та прізвище") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isBlank()) return@TextButton
                    scope.launch {
                        try {
                            app.auth.updateName(name); editName = false
                        } catch (e: Exception) {
                            error = e.authMessage()
                        }
                    }
                }) { Text("Зберегти") }
            },
            dismissButton = { TextButton(onClick = { editName = false }) { Text("Скасувати") } },
        )
    }
    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Вийти з акаунта?") },
            text = { Text(formatPhone(employee.phone)) },
            confirmButton = { TextButton(onClick = { confirmLogout = false; app.auth.signOut() }) { Text("Вийти") } },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Скасувати") } },
        )
    }
}

data class ProfileUi(
    val name: String,
    val phone: String,
    val city: String,
    val shop: String,
    val theme: ThemeMode,
    val admin: Boolean,
    val message: String? = null,
    val networkAdmin: Boolean = false,
    val myShop: Boolean = false,
    val version: String = "",
    val checking: Boolean = false,
    val role: String = "",
    /** «Офлайн-режим»: увімкнено; підпис (стан копії залишків); йде завантаження копії. */
    val offlineMode: Boolean = false,
    val offlineNote: String = "",
    val offlineBusy: Boolean = false,
)

/** Підпис рядка «Офлайн-режим»: що зараз діє і на яку дату збережені залишки. */
internal fun offlineModeNote(on: Boolean, updatedAt: Long?, rows: Int?): String {
    val date = updatedAt?.let { java.text.SimpleDateFormat("dd.MM 'о' HH:mm", java.util.Locale.ROOT).format(java.util.Date(it)) }
    return when {
        on && date != null -> "Увімкнено · без інтернету, залишки на $date"
        on -> "Увімкнено · копії залишків немає"
        date != null -> "Пошук і скан без інтернету · копія: ${rows ?: 0} товарів на $date"
        else -> "Пошук і скан без інтернету · копію залишків завантажимо при ввімкненні"
    }
}

/** Профиль (ThemeMine): кто я, тема, магазин и действия одним списком. */
@Composable
fun ProfileContent(
    ui: ProfileUi,
    onEditName: () -> Unit = {},
    onTheme: (ThemeMode) -> Unit = {},
    onPrinters: () -> Unit = {},
    onNetworkAdmin: () -> Unit = {},
    onMyShop: () -> Unit = {},
    onPassword: () -> Unit = {},
    onLogout: () -> Unit = {},
    onCheckUpdate: () -> Unit = {},
    onScannerSettings: () -> Unit = {},
    onOperations: () -> Unit = {},
    onTeam: () -> Unit = {},
    onOfflineMode: (Boolean) -> Unit = {},
) {
    val m = Mine.colors
    Column(
        Modifier.fillMaxSize().background(m.bg).statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Профіль", Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.headlineMedium, color = m.text,
        )
        // Хто я: велика картка, натискання — змінити ім’я.
        Surface(
            onClick = onEditName, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
            color = m.card, contentColor = m.text,
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(60.dp).background(m.accentTone, CircleShape), contentAlignment = Alignment.Center) {
                    Text(initials(ui.name), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = m.link)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(ui.name, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // Посада й права — одним рядком кольором посилання (компактно, як у «Колективі»).
                    if (ui.role.isNotBlank()) Text(ui.role, fontSize = 16.sp, lineHeight = 21.sp, color = m.link, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    ui.shop.ifBlank { ui.city }.takeIf(String::isNotBlank)?.let {
                        Text(it, fontSize = 16.sp, lineHeight = 21.sp, color = m.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (ui.phone.isNotBlank()) Text(ui.phone, fontSize = 16.sp, color = m.textTertiary)
                }
                Icon(painterResource(R.drawable.ic_redesign_chevron_right), "Змінити ім’я", Modifier.size(24.dp), tint = m.textTertiary)
            }
        }

        ProfileSection("Робота")
        ProfileGroup {
            val rows = buildList<@Composable () -> Unit> {
                add { ProfileRow(R.drawable.ic_redesign_printer, "Принтери", "Підключити й налаштувати", onClick = onPrinters) }
                if (ui.networkAdmin) add { ProfileRow(R.drawable.ic_redesign_users, "Адміністрування мережі", "Магазини, співробітники", onClick = onNetworkAdmin) }
                if (ui.myShop) add { ProfileRow(R.drawable.ic_redesign_users, "Мій магазин", "Співробітники, запити", onClick = onMyShop) }
                add { ProfileRow(R.drawable.ic_redesign_users, "Колектив магазину", "Хто є хто в магазині", onClick = onTeam) }
                add { ProfileRow(R.drawable.ic_redesign_history, "Історія операцій", "Друк, замовлення, скани", onClick = onOperations) }
            }
            rows.forEachIndexed { i, row ->
                if (i > 0) ProfileDivider()
                row()
            }
        }

        ProfileSection("Застосунок")
        ProfileGroup {
            OfflineModeRow(ui.offlineMode, ui.offlineNote, ui.offlineBusy, onOfflineMode)
            ProfileDivider()
            ProfileRow(R.drawable.ic_redesign_settings, "Налаштування сканера", "Звук, вібрація, безперервний скан", onClick = onScannerSettings)
            ProfileDivider()
            ProfileRow(R.drawable.ic_redesign_lock, "Змінити пароль", onClick = onPassword)
            ProfileDivider()
            ProfileRow(
                R.drawable.ic_redesign_download, "Перевірити оновлення",
                if (ui.checking) "Перевіряємо…" else ui.version.takeIf(String::isNotEmpty)?.let { "Версія $it" },
                chevron = false, onClick = onCheckUpdate,
            )
        }

        ProfileSection("Тема")
        // Сегментована кнопка M3: 52 dp, пігулка, вибраний сегмент — тональний з галочкою.
        Row(
            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(50)).border(1.dp, m.outline, RoundedCornerShape(50))
                .selectableGroup(),
        ) {
            listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK).forEachIndexed { i, mode ->
                val active = mode == ui.theme
                if (i > 0) Box(Modifier.fillMaxHeight().width(1.dp).background(m.outline))
                Row(
                    Modifier.weight(1f).fillMaxHeight().background(if (active) m.accentTone else Color.Transparent)
                        .selectable(active, role = Role.Tab, onClick = { onTheme(mode) }),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (active) Icon(Icons.Rounded.Check, null, Modifier.padding(end = 6.dp).size(22.dp), tint = m.link)
                    Text(mode.title, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = if (active) m.link else m.textSecondary, maxLines = 1)
                }
            }
        }

        ui.message?.let { Text(it, fontSize = 16.sp, color = m.textSecondary) }
        // «Вийти» — окремо й унизу, щоб не натиснути випадково.
        OutlinedButton(
            onClick = onLogout, modifier = Modifier.padding(top = 4.dp).fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(50), border = BorderStroke(1.dp, m.outline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = m.logout),
        ) {
            Icon(painterResource(R.drawable.ic_redesign_log_out), null, Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text("Вийти", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(
            "Магазин і місто змінює адміністратор.", Modifier.padding(bottom = 16.dp),
            fontSize = 15.sp, color = m.textTertiary,
        )
    }
}

@Composable
internal fun ProfileSection(label: String) {
    Text(
        label, Modifier.padding(start = 4.dp, top = 8.dp),
        fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Mine.colors.textSecondary,
    )
}

/** Група рядків — картка 16 dp. */
@Composable
private fun ProfileGroup(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Mine.colors.card, contentColor = Mine.colors.text) {
        Column { content() }
    }
}

@Composable
private fun ProfileDivider() = HorizontalDivider(Modifier.padding(start = 76.dp), color = Mine.colors.line)

/** «Офлайн-режим» — великий рядок з перемикачем: увесь рядок натискається. */
@Composable
private fun OfflineModeRow(on: Boolean, note: String, busy: Boolean, onChange: (Boolean) -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth()
            .toggleable(on, enabled = !busy, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).background(if (on) m.warningTint else m.accentTone, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_redesign_download), null, Modifier.size(24.dp), tint = if (on) m.warningText else m.link)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Офлайн-режим", fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium, color = m.text)
            Text(if (busy) "Завантажуємо копію залишків…" else note, fontSize = 15.sp, lineHeight = 20.sp, color = m.textTertiary, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        androidx.compose.material3.Switch(
            checked = on, onCheckedChange = null, enabled = !busy,
            colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = m.accent, checkedThumbColor = m.onAccent),
        )
    }
}

/** Рядок профілю (крупний, під палець): від 72 dp, іконка в колі 44 dp, назва 18 sp, підпис 15 sp. */
@Composable
private fun ProfileRow(
    @DrawableRes icon: Int,
    label: String,
    value: String? = null,
    chevron: Boolean = true,
    onClick: () -> Unit,
) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).background(m.accentTone, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(24.dp), tint = m.link)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium, color = m.text)
            value?.let { Text(it, fontSize = 15.sp, lineHeight = 20.sp, color = m.textTertiary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        if (chevron) Icon(
            painterResource(R.drawable.ic_redesign_chevron_right), null, Modifier.size(24.dp), tint = m.textTertiary,
        )
    }
}

