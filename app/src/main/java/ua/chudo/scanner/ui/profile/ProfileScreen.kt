package ua.chudo.scanner.ui.profile

import ua.chudo.scanner.ui.common.*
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
import androidx.compose.ui.graphics.graphicsLayer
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
    onChanges: () -> Unit = {},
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
    ProfileContent(
        ProfileUi(
            name = employee.name, phone = maskPhone(formatPhone(employee.phone)), city = region?.name ?: employee.region,
            shop = employee.actingCode?.let { "ЧО $it" } ?: employee.shop, role = role,
            theme = theme, admin = onPrinters != null, message = message,
            networkAdmin = onNetworkAdmin != null, myShop = onMyShop != null,
            version = app.updater.currentVersion, checking = checking,
        ),
        onScannerSettings = onScannerSettings, onOperations = onOperations, onTeam = onTeam,
        onChanges = onChanges,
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
)

/** Тема одним дотиком: зараз темна — стане світла, і навпаки (з «як у системі» — протилежна до того, що видно). */
fun nextTheme(darkNow: Boolean): ThemeMode = if (darkNow) ThemeMode.LIGHT else ThemeMode.DARK

/** Кругла кнопка теми праворуч від заголовка: місяць — увімкнути темну, сонце — світлу; значок повертається при зміні. */
@Composable
private fun ThemeToggle(dark: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    val turn by androidx.compose.animation.core.animateFloatAsState(if (dark) 180f else 0f, androidx.compose.animation.core.tween(350), label = "theme")
    Surface(onClick = onClick, modifier = Modifier.size(48.dp), shape = CircleShape, color = m.card) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painterResource(if (dark) R.drawable.ic_redesign_sun else R.drawable.ic_redesign_moon),
                if (dark) "Світла тема" else "Темна тема",
                Modifier.size(24.dp).graphicsLayer { rotationZ = turn }, tint = m.text,
            )
        }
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
    onChanges: () -> Unit = {},
) {
    val m = Mine.colors
    // Як у прототипі: великий заголовок, картка «хто я», згруповані рядки з кольоровими плитками-іконками.
    Column(
        Modifier.fillMaxSize().background(m.bg).statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { LargeTitle("Профіль", inset = 0.dp) }
            ThemeToggle(m.dark) { onTheme(nextTheme(m.dark)) }
        }
        Spacer(Modifier.height(8.dp))
        GroupCard {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onEditName).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(56.dp).background(m.accent, CircleShape), contentAlignment = Alignment.Center) {
                    Text(initials(ui.name), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = m.onAccent)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(ui.name, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, color = m.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    listOf(ui.role, ui.phone).filter(String::isNotBlank).joinToString(" · ").takeIf(String::isNotEmpty)?.let {
                        Text(it, fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    ui.shop.ifBlank { ui.city }.takeIf(String::isNotBlank)?.let {
                        Text(it, fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                RowChevron()
            }
        }

        ProfileSection("Робота")
        GroupCard {
            GroupRow("Історія операцій", "Друк, замовлення, скани", R.drawable.ic_redesign_history, onClick = onOperations)
            GroupDivider(start = 64.dp)
            GroupRow("Принтери", "Підключити й налаштувати", R.drawable.ic_redesign_printer, onClick = onPrinters)
            GroupDivider(start = 64.dp)
            GroupRow("Колектив магазину", "Хто працює в магазині й на якій посаді", R.drawable.ic_redesign_users, onClick = onTeam)
        }
        if (ui.networkAdmin || ui.myShop) {
            ProfileSection("Мій магазин")
            GroupCard {
                val green = m.successTint to m.success
                if (ui.networkAdmin) GroupRow("Адміністрування мережі", "Магазини, співробітники", R.drawable.ic_redesign_users, iconBg = green.first, iconTint = green.second, onClick = onNetworkAdmin)
                if (ui.networkAdmin && ui.myShop) GroupDivider(start = 64.dp)
                if (ui.myShop) GroupRow("Запити на пароль", "Скинути пароль співробітнику магазину", R.drawable.ic_redesign_lock, iconBg = green.first, iconTint = green.second, onClick = onMyShop)
            }
        }

        ProfileSection("Застосунок")
        GroupCard {
            GroupRow("Що нового", "Зміни в застосунку", R.drawable.ic_redesign_sparkles, onClick = onChanges)
            GroupDivider(start = 64.dp)
            GroupRow("Сканер і офлайн", "Звук, вібрація, залишки без інтернету", R.drawable.ic_redesign_settings, iconBg = m.infoTint, iconTint = m.info, onClick = onScannerSettings)
            GroupDivider(start = 64.dp)
            GroupRow("Змінити пароль", null, R.drawable.ic_redesign_lock, iconBg = m.infoTint, iconTint = m.info, onClick = onPassword)
            GroupDivider(start = 64.dp)
            GroupRow(
                "Перевірити оновлення",
                if (ui.checking) "Перевіряємо…" else ui.version.takeIf(String::isNotEmpty)?.let { "Версія $it" },
                R.drawable.ic_redesign_download, iconBg = m.infoTint, iconTint = m.info, trailing = {}, onClick = onCheckUpdate,
            )
        }

        ui.message?.let { Text(it, Modifier.padding(top = 12.dp), fontSize = 16.sp, color = m.textSecondary) }
        // «Вийти» — окремо й унизу, щоб не натиснути випадково.
        ProtoButton("Вийти", onLogout, Modifier.padding(top = 20.dp).fillMaxWidth(), icon = R.drawable.ic_redesign_log_out, bg = m.card, color = m.logout)
        Text(
            listOfNotNull(ui.version.takeIf(String::isNotEmpty)?.let { "ЧудоСкан $it" }, "магазин і місто змінює адміністратор").joinToString(" · "),
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp),
            fontSize = 13.sp, color = m.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
internal fun ProfileSection(label: String) = GroupLabel(label)
