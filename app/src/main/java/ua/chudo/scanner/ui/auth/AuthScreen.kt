package ua.chudo.scanner.ui.auth

import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ua.chudo.scanner.R
import ua.chudo.scanner.chudoApp
import ua.chudo.scanner.ui.common.MinePrimaryButton
import ua.chudo.scanner.ui.theme.Mine
import ua.chudo.scanner.ui.theme.ThemeMode
import ua.chudo.scanner.data.AuthRepository
import ua.chudo.scanner.data.Backend
import ua.chudo.scanner.data.Maintenance
import ua.chudo.scanner.data.MaintenanceCheck
import ua.chudo.scanner.data.PasswordRequests
import ua.chudo.scanner.data.ResetClaim
import ua.chudo.scanner.data.ResetFailed
import ua.chudo.scanner.data.ResetRequestResult
import ua.chudo.scanner.data.problem
import ua.chudo.scanner.data.resetPhone
import ua.chudo.scanner.data.AuthState
import ua.chudo.scanner.data.ChudoRepository
import ua.chudo.scanner.data.Employee
import ua.chudo.scanner.data.NewProfile
import ua.chudo.scanner.ui.common.RegionPickerSheet
import ua.chudo.scanner.ui.common.formatPhone

/** Список магазинов города не зависит от товара: сайт отдаёт все магазины для любого id. */
private const val ANY_PRODUCT_ID = 1L

sealed interface ShopsState {
    data object Loading : ShopsState
    data class Loaded(val shops: List<String>) : ShopsState
    data object Failed : ShopsState
}

class AuthViewModel(
    private val auth: AuthRepository,
    private val repo: ChudoRepository,
) : ViewModel() {
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _shops = MutableStateFlow<ShopsState>(ShopsState.Loading)
    val shops = _shops.asStateFlow()
    private var shopsJob: Job? = null

    fun loadShops(region: String) {
        shopsJob?.cancel()
        _shops.value = ShopsState.Loading
        shopsJob = viewModelScope.launch {
            _shops.value = try {
                ShopsState.Loaded(repo.shops(ANY_PRODUCT_ID, region).map { it.address }.distinct())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ShopsState.Failed
            }
        }
    }

    fun signIn(digits: String, password: String) = submit {
        if (digits.length != 9) return@submit fail("Введи номер повністю: +380 XX XXX XX XX.")
        if (password.isEmpty()) return@submit fail("Введи пароль.")
        auth.signIn(digits, password)
    }

    fun register(digits: String, passwords: Passwords, profile: NewProfile) = submit {
        check(profile.name, profile.shop)?.let { return@submit fail(it) }
        if (profile.requestedJob == null) return@submit fail("Оберіть посаду.")
        if (digits.length != 9) return@submit fail("Введи номер повністю: +380 XX XXX XX XX.")
        passwords.problem()?.let { return@submit fail(it) }
        auth.register(digits, passwords.new, profile)
    }

    fun completeProfile(profile: NewProfile) = submit {
        check(profile.name, profile.shop)?.let { return@submit fail(it) }
        if (profile.requestedJob == null) return@submit fail("Оберіть посаду.")
        auth.completeProfile(profile)
    }

    fun clearError() { _error.value = null }

    private fun check(name: String, shop: String): String? = when {
        name.isBlank() -> "Введи ім'я."
        shop.isBlank() -> "Обери свій магазин."
        else -> null
    }

    private fun fail(msg: String) { _error.value = msg }

    private fun submit(block: suspend () -> Unit) {
        if (_busy.value) return
        clearError()
        viewModelScope.launch {
            _busy.value = true
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.authMessage()
            } finally {
                _busy.value = false
            }
        }
    }
}

/** Новый пароль и повтор. */
data class Passwords(val new: String, val repeat: String) {
    fun problem(): String? = when {
        new.length < MIN_PASSWORD -> "Пароль — щонайменше $MIN_PASSWORD символів."
        new != repeat -> "Паролі не збігаються."
        else -> null
    }
}

const val MIN_PASSWORD = 6

fun Throwable.authMessage(): String = run {
    when (val e = this@authMessage) {
        is ua.chudo.scanner.data.AccountException -> when {
            e.code == "NETWORK" -> "Немає інтернету."
            e.code.startsWith("INVALID_LOGIN_CREDENTIALS") -> "Невірний номер або пароль."
            e.code.startsWith("EMAIL_EXISTS") -> "Цей номер уже зареєстровано. Увійди з паролем або попроси адміністратора скинути пароль."
            e.code.startsWith("WEAK_PASSWORD") -> "Пароль закороткий — щонайменше 6 символів."
            e.code.startsWith("TOO_MANY_ATTEMPTS") -> "Забагато спроб. Зачекай кілька хвилин."
            e.code.startsWith("USER_DISABLED") -> "Акаунт вимкнено. Звернись до адміністратора."
            e.code.startsWith("INVALID_REFRESH") || e.code == "NOT_SIGNED_IN" -> "Увійди знову."
            else -> "Помилка входу: ${e.code}"
        }
        is FirebaseNetworkException -> "Немає інтернету."
        is FirebaseTooManyRequestsException -> "Забагато спроб. Зачекай кілька хвилин."
        is FirebaseAuthRecentLoginRequiredException -> "Вийди й увійди знову, потім зміни пароль."
        is FirebaseAuthWeakPasswordException -> "Пароль закороткий — щонайменше 6 символів."
        is FirebaseAuthUserCollisionException -> "Цей номер уже зареєстровано. Увійди з паролем або попроси адміністратора скинути пароль."
        is FirebaseAuthInvalidUserException -> "Акаунта з таким номером немає або його вимкнено."
        is FirebaseAuthInvalidCredentialsException -> "Невірний номер або пароль."
        is FirebaseFirestoreException -> if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            "Немає доступу. Перевір правила Firestore (firestore.rules)."
        } else {
            "Помилка бази: ${e.message}"
        }
        // Supabase: 42501 — RLS / права; 401 — токен без role або чужого проєкту.
        is io.github.jan.supabase.postgrest.exception.PostgrestRestException ->
            if (e.code == "42501" || e.statusCode == 401 || e.statusCode == 403) "Немає доступу (перевір права в Supabase)." else "Помилка бази: ${e.message}"
        is io.github.jan.supabase.exceptions.HttpRequestException -> "Немає інтернету."
        else -> e.message ?: e.javaClass.simpleName
    }
}

/**
 * Пускает в приложение только подтверждённого сотрудника.
 * [content] получает анкету, чтобы экраны знали магазин сотрудника.
 */
@Composable
fun AuthGate(content: @Composable (Employee) -> Unit) {
    val app = LocalContext.current.chudoApp
    val state by app.auth.state.collectAsStateWithLifecycle()
    val pause = rememberMaintenance((state as? AuthState.Ready)?.employee?.uid)
    if (pause?.blocks == true) {
        AuthPage {
            Spacer(Modifier.weight(1f))
            AuthStateBlock(R.drawable.ic_redesign_clock, "Технічна перерва", pause.text)
            Spacer(Modifier.weight(1f))
        }
        return
    }
    when (val s = state) {
        is AuthState.Ready -> {
            // Остальные экраны (поиск, наличие) открываются сразу в городе сотрудника.
            NoticePermission(s.employee.uid)
            LaunchedEffect(s.employee.uid) {
                if (s.employee.region.isNotEmpty() && app.prefs.region.value.code != s.employee.region) {
                    app.prefs.setRegion(s.employee.region)
                }
            }
            if (s.employee.mustChangePassword) TemporaryPasswordPage(s.employee) else content(s.employee)
        }
        else -> AuthScreen(s)
    }
}

/**
 * «Повідомлення співробітникам»: дозвіл на сповіщення (Android 13+) — один раз після входу;
 * при кожному відкритті — одразу перевіряємо нові повідомлення.
 */
@Composable
private fun NoticePermission(uid: String) {
    val context = LocalContext.current
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { ua.chudo.scanner.data.Notices.checkNow(context) }
    LaunchedEffect(uid) {
        val granted = android.os.Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.POST_NOTIFICATIONS,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) ua.chudo.scanner.data.Notices.checkNow(context) else ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
}

/**
 * «Технічна перерва»: питаємо сервер при запуску, після входу і раз на хвилину (під час перерви — кожні 30 с).
 * Немає мережі чи відповіді — лишаємо останній відомий стан.
 */
@Composable
private fun rememberMaintenance(uid: String?): Maintenance? {
    var pause by remember { mutableStateOf<Maintenance?>(null) }
    LaunchedEffect(uid) {
        while (true) {
            try {
                MaintenanceCheck.load()?.let { pause = it }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            kotlinx.coroutines.delay(if (pause?.blocks == true) 30_000L else 60_000L)
        }
    }
    return pause
}

/** Після скидання адміном: новий пароль двічі, далі — у застосунок. Вийти можна, обійти — ні. */
@Composable
private fun TemporaryPasswordPage(employee: Employee) {
    val app = LocalContext.current.chudoApp
    val scope = rememberCoroutineScope()
    var new by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    androidx.activity.compose.BackHandler {}
    TemporaryPasswordForm(
        employee.name, new, repeat, busy, error,
        onNew = { new = it; error = null }, onRepeat = { repeat = it; error = null },
        onSave = {
            error = Passwords(new, repeat).problem()
            if (error == null && !busy) scope.launch {
                busy = true
                try {
                    app.auth.replaceTemporaryPassword(new)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = if (e is com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException) {
                        "Вийдіть і увійдіть знову з тимчасовим паролем, потім задайте новий."
                    } else e.authMessage()
                } finally {
                    busy = false
                }
            }
        },
        onSignOut = { app.auth.signOut() },
    )
}

@Composable
fun TemporaryPasswordForm(
    name: String,
    new: String,
    repeat: String,
    busy: Boolean,
    error: String?,
    onNew: (String) -> Unit,
    onRepeat: (String) -> Unit,
    onSave: () -> Unit,
    onSignOut: () -> Unit,
    subtitle: String? = null,
    leaveLabel: String = "Вийти",
) {
    val m = Mine.colors
    AuthPage {
        Column(Modifier.fillMaxWidth()) {
            AuthLogo(132.dp, Modifier.padding(top = 12.dp, bottom = 28.dp))
            Text("Придумайте новий пароль", fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, color = m.text)
            Text(
                subtitle ?: (ua.chudo.scanner.ui.home.vocativeName(name).let { if (it.isBlank()) "Ви" else "$it, ви" } +
                    " увійшли з тимчасовим паролем від адміна. Задайте свій — його знатимете лише ви."),
                Modifier.padding(top = 6.dp), fontSize = 15.sp, lineHeight = 22.sp, color = m.textSecondary,
            )
            Column(Modifier.padding(top = 26.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AuthField("Новий пароль", hint = "Щонайменше $MIN_PASSWORD символів") { MinePasswordField(new, !busy, onChange = onNew) }
                AuthField("Повторіть пароль", error = error) { MinePasswordField(repeat, !busy, isError = error != null, onChange = onRepeat) }
            }
            AuthPrimaryButton("Зберегти й увійти", busy, Modifier.padding(top = 24.dp), onSave)
            AuthGhostButton(leaveLabel, Modifier.padding(top = 6.dp), onClick = onSignOut)
        }
    }
}

/** Смена пароля (профиль): текущий + новый дважды. */
@Composable
fun PasswordDialog(onDismiss: () -> Unit, onDone: () -> Unit) {
    val app = LocalContext.current.chudoApp
    val scope = rememberCoroutineScope()
    var current by rememberSaveable { mutableStateOf("") }
    var new by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Змінити пароль") },
        text = {
            Column {
                PasswordField(current, "Поточний пароль") { current = it }
                Spacer(Modifier.height(10.dp))
                PasswordField(new, "Новий пароль") { new = it }
                Spacer(Modifier.height(10.dp))
                PasswordField(repeat, "Повтори пароль") { repeat = it }
                error?.let { Text(it, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                Text(
                    "Забув поточний пароль — попроси адміністратора скинути його.",
                    Modifier.padding(top = 10.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                error = if (current.isEmpty()) "Введи поточний пароль." else Passwords(new, repeat).problem()
                if (error != null) return@TextButton
                busy = true
                scope.launch {
                    try {
                        app.auth.changePassword(current, new)
                        onDone()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = if (e is FirebaseAuthInvalidCredentialsException ||
                            (e is ua.chudo.scanner.data.AccountException && e.code.startsWith("INVALID_LOGIN_CREDENTIALS"))) {
                            "Поточний пароль невірний."
                        } else e.authMessage()
                    } finally {
                        busy = false
                    }
                }
            }) { if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Зберегти") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Скасувати") } },
    )
}

@Composable
private fun AuthScreen(state: AuthState) {
    val app = LocalContext.current.chudoApp
    val vm: AuthViewModel = viewModel(factory = viewModelFactory { initializer { AuthViewModel(app.auth, app.repository) } })
    when (state) {
        AuthState.Loading, is AuthState.Ready -> AuthSplash(app.updater.currentVersion)
        AuthState.SignedOut -> SignedOutFlow(vm)
        is AuthState.NoProfile -> ProfileFlow(vm, needsAccount = false, sub = formatPhone(state.phone), onBack = app.auth::signOut)
        is AuthState.Pending -> PendingPage(state.employee.shop, app.auth::signOut)
        AuthState.NotConfigured -> NoticePage(
            R.drawable.ic_redesign_circle_alert, "Вхід не підключено",
            "У цій збірці немає налаштувань входу. Додайте файл конфігурації в папку app/ і зберіть застосунок заново.",
            null,
        )
        AuthState.DevicePending -> NoticePage(
            R.drawable.ic_redesign_clock, "Пристрій очікує підтвердження",
            "Адмін мережі має підтвердити цей пристрій. Стан оновлюється автоматично.", app.auth::signOut,
        )
        AuthState.DeviceBlocked -> NoticePage(
            R.drawable.ic_redesign_triangle_alert, "Пристрій заблоковано", "Зверніться до адміна мережі.", app.auth::signOut,
        )
        AuthState.DeviceTaken -> NoticePage(
            R.drawable.ic_redesign_triangle_alert, "Цей телефон уже прив’язаний",
            "На одному телефоні працює лише один співробітник. Увійдіть зі свого телефону або попросіть адміна мережі перенести цей телефон на вас.",
            app.auth::signOut,
        )
        AuthState.DeviceUpdate -> NoticePage(
            R.drawable.ic_redesign_circle_alert, "Оновіть застосунок",
            "Ця версія ЧудоСкан не підтримує нові правила безпеки. Оновіть застосунок до останньої версії й увійдіть знову.",
            app.auth::signOut,
        )
        is AuthState.Failed -> NoticePage(
            R.drawable.ic_redesign_triangle_alert, "Не вдалося завантажити профіль", state.message, app.auth::signOut,
        )
    }
}

@Composable
private fun NoticePage(@androidx.annotation.DrawableRes icon: Int, title: String, text: String, onSignOut: (() -> Unit)?) {
    AuthPage {
        Spacer(Modifier.height(12.dp))
        AuthStateBlock(icon, title, text)
        Spacer(Modifier.weight(1f))
        onSignOut?.let { AuthGhostButton("Вийти", onClick = it) }
    }
}

/** «Анкету надіслано»: кроки й автоматичний вхід після підтвердження. */
@Composable
internal fun PendingPage(shop: String, onSignOut: () -> Unit) {
    AuthPage {
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            AuthStateBlock(
                R.drawable.ic_redesign_clock, "Анкету надіслано",
                "Адмін вашого магазину підтвердить її в застосунку. Ви увійдете автоматично — нічого не треба оновлювати.",
            )
            AuthSteps(
                listOf(
                    Triple(StepState.DONE, "Анкету отримано", shop.ifBlank { null }),
                    Triple(StepState.ACTIVE, "Чекаємо на адміна застосунку", "Зазвичай до 1 години в робочий час"),
                    Triple(StepState.TODO, "Вхід у застосунок", null),
                ),
            )
        }
        Spacer(Modifier.weight(1f))
        AuthGhostButton("Вийти", Modifier.padding(top = 18.dp), onClick = onSignOut)
    }
}

private enum class SignedOutPage { LOGIN, FORGOT, REGISTER, NEW_PASSWORD }

@Composable
private fun SignedOutFlow(vm: AuthViewModel) {
    val prefs = LocalContext.current.chudoApp.prefs
    var page by rememberSaveable { mutableStateOf(SignedOutPage.LOGIN) }
    // Телефон з минулого входу — не треба вводити щоразу; той самий — у «Забули пароль?».
    var digits by rememberSaveable { mutableStateOf(prefs.lastPhone) }
    val open = { p: SignedOutPage -> vm.clearError(); page = p }
    if (page != SignedOutPage.LOGIN) androidx.activity.compose.BackHandler { open(SignedOutPage.LOGIN) }
    // Запит «Забув пароль» з цього телефону: щойно адмін натисне «Скинути пароль» — екран нового пароля.
    val context = LocalContext.current
    val claim = remember { ResetClaim(context) }
    LaunchedEffect(page) {
        if (page == SignedOutPage.NEW_PASSWORD || page == SignedOutPage.REGISTER) return@LaunchedEffect
        while (claim.claim != null) {
            val state = try { PasswordRequests.state(claim) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            if (state == "allowed") { open(SignedOutPage.NEW_PASSWORD); return@LaunchedEffect }
            kotlinx.coroutines.delay(5_000)
        }
    }
    when (page) {
        SignedOutPage.LOGIN -> {
            var password by rememberSaveable { mutableStateOf("") }
            val busy by vm.busy.collectAsStateWithLifecycle()
            val error by vm.error.collectAsStateWithLifecycle()
            AuthPage {
                LoginMineForm(
                    digits, password, error, busy,
                    onDigits = { digits = it }, onPassword = { password = it },
                    onSubmit = { prefs.lastPhone = digits; vm.signIn(digits, password) },
                    onForgot = { open(SignedOutPage.FORGOT) }, onRegister = { open(SignedOutPage.REGISTER) },
                )
            }
        }
        SignedOutPage.FORGOT -> ForgotPage(vm, digits) { open(SignedOutPage.LOGIN) }
        SignedOutPage.REGISTER -> ProfileFlow(vm, needsAccount = true, sub = "Крок 1 з 2", onBack = { open(SignedOutPage.LOGIN) })
        SignedOutPage.NEW_PASSWORD -> NewPasswordPage(vm, claim) { open(SignedOutPage.LOGIN) }
    }
}

/** Адмін дозволив скидання: новий пароль двічі — і одразу вхід. Тимчасового пароля немає. */
@Composable
private fun NewPasswordPage(vm: AuthViewModel, claim: ResetClaim, onBack: () -> Unit) {
    val prefs = LocalContext.current.chudoApp.prefs
    val scope = rememberCoroutineScope()
    var new by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val signingIn by vm.busy.collectAsStateWithLifecycle()
    val signInError by vm.error.collectAsStateWithLifecycle()
    val phone = remember { claim.phone.orEmpty() }
    TemporaryPasswordForm(
        "", new, repeat, busy || signingIn, error ?: signInError,
        onNew = { new = it; error = null }, onRepeat = { repeat = it; error = null },
        onSave = {
            error = Passwords(new, repeat).problem()
            if (error == null && !busy) scope.launch {
                busy = true
                try {
                    val digits = PasswordRequests.setOwn(claim, new)
                    prefs.lastPhone = digits
                    vm.signIn(digits, new)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ResetFailed) {
                    error = e.message
                } catch (e: Exception) {
                    error = e.authMessage()
                } finally {
                    busy = false
                }
            }
        },
        onSignOut = { claim.clear(); onBack() },
        subtitle = "Адмін скинув пароль для $phone. Придумайте новий — і застосунок одразу увійде.",
        leaveLabel = "Скасувати",
    )
}

/** Відновлення пароля: запит адміну магазину (Supabase) або пояснення (резервне сховище Firestore). */
@Composable
private fun ForgotPage(vm: AuthViewModel, phone: String, onBack: () -> Unit) {
    if (!Backend.isSupabase) return ForgotInfoPage(onBack)
    val app = LocalContext.current.chudoApp
    val currentRegion by app.prefs.region.collectAsStateWithLifecycle()
    // Телефон — з поля входу, магазин — останній вибраний: найчастіше лишається лише натиснути «Надіслати».
    var digits by rememberSaveable { mutableStateOf(phone) }
    var region by rememberSaveable { mutableStateOf(currentRegion.code) }
    var shop by rememberSaveable { mutableStateOf(app.prefs.lastShop(currentRegion.code).orEmpty()) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var sent by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(region) { vm.loadShops(region) }
    if (picking) {
        androidx.activity.compose.BackHandler { picking = false }
        ShopPickerPage(
            vm, region, shop,
            onRegion = { region = it; shop = "" },
            onPick = { shop = it; picking = false; error = null; app.prefs.rememberShop(region, it) },
            onManual = null,
            onBack = { picking = false },
        )
        return
    }
    ForgotForm(
        ForgotUi(digits, shop, busy, error, sent),
        onDigits = { digits = it; error = null },
        onPickShop = { picking = true },
        onBack = onBack,
        onSend = {
            val problem = when {
                resetPhone(digits) == null -> ResetRequestResult.BAD_PHONE.problem()
                shop.isBlank() -> "Обери свій магазин."
                else -> null
            }
            if (problem != null) {
                error = problem
            } else if (!busy) scope.launch {
                busy = true
                error = try {
                    PasswordRequests.send(digits, AuthRepository.shopId(region, shop), ResetClaim(app)).problem().also { if (it == null) sent = true }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.authMessage()
                } finally {
                    busy = false
                }
            }
        },
    )
}

data class ForgotUi(val digits: String, val shop: String, val busy: Boolean, val error: String?, val sent: Boolean)

/** `forgot` з еталона: «Нове», телефон, магазин, «Надіслати запит»; після — «Запит надіслано». */
@Composable
fun ForgotForm(ui: ForgotUi, onDigits: (String) -> Unit, onPickShop: () -> Unit, onSend: () -> Unit, onBack: () -> Unit) {
    val m = Mine.colors
    AuthNavPage("Відновлення пароля", onBack) {
        if (ui.sent) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AuthStateBlock(
                    R.drawable.ic_redesign_circle_check, "Запит надіслано",
                    "Щойно адмін натисне «Скинути пароль», тут відкриється «Придумайте новий пароль». Можна закрити застосунок — екран з’явиться при наступному відкритті.",
                )
                AuthPrimaryButton("Повернутися до входу", busy = false, onClick = onBack)
            }
            return@AuthNavPage
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                "Пароль скидає адмін застосунку — SMS не потрібні. Надішліть запит, і адмін його побачить.",
                fontSize = 15.sp, lineHeight = 22.sp, color = m.text,
            )
            AuthField("Телефон") { MinePhoneField(ui.digits, !ui.busy, imeAction = ImeAction.Done, onIme = onSend, onChange = onDigits) }
            AuthField("Магазин", error = ui.error) { ShopField(ui.shop, !ui.busy, isError = ui.error != null, onClick = onPickShop) }
            AuthPrimaryButton("Надіслати запит", ui.busy, onClick = onSend)
            Text(
                "Новий пароль ви придумаєте самі на цьому телефоні — передавати нічого не треба.",
                fontSize = 13.sp, lineHeight = 18.sp, color = m.textTertiary,
            )
        }
    }
}

/** Без Supabase запитів немає — лише пояснення, як і раніше. */
@Composable
private fun ForgotInfoPage(onBack: () -> Unit) {
    val m = Mine.colors
    AuthNavPage("Відновлення пароля", onBack) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                "Пароль скидає адмін застосунку — SMS не потрібні. Зверніться до адміна, і він задасть тимчасовий пароль.",
                fontSize = 15.sp, lineHeight = 22.sp, color = m.text,
            )
            AuthPrimaryButton("Зрозуміло", busy = false, onClick = onBack)
            Text(
                "Після скидання адмін передасть тимчасовий пароль особисто. При вході застосунок попросить змінити його.",
                fontSize = 13.sp, lineHeight = 18.sp, color = m.textTertiary,
            )
        }
    }
}

/** Анкета співробітника (реєстрація) або дозаповнення профілю; вибір магазину — окремим екраном. */
@Composable
private fun ProfileFlow(vm: AuthViewModel, needsAccount: Boolean, sub: String?, onBack: () -> Unit) {
    val app = LocalContext.current.chudoApp
    val m = Mine.colors
    val currentRegion by app.prefs.region.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var requestedJob by rememberSaveable { mutableStateOf<ua.chudo.scanner.data.JobTitle?>(null) }
    var pickingJob by rememberSaveable { mutableStateOf(false) }
    var digits by rememberSaveable { mutableStateOf("") }
    var region by rememberSaveable { mutableStateOf(currentRegion.code) }
    var shop by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var manualShop by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val phoneFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }

    LaunchedEffect(region) { vm.loadShops(region) }

    var tried by rememberSaveable { mutableStateOf(false) }

    if (picking) {
        androidx.activity.compose.BackHandler { picking = false }
        ShopPickerPage(
            vm, region, shop,
            onRegion = { region = it; shop = "" },
            onPick = { shop = it; manualShop = false; picking = false; app.prefs.rememberShop(region, it) },
            onManual = { manualShop = true; shop = ""; picking = false },
            onBack = { picking = false },
        )
        return
    }
    // Помилки — під кожним полем, лише після першої спроби надіслати (як у прототипі).
    val errors = profileFieldErrors(name, digits, password, shop, requestedJob, needsAccount).takeIf { tried }.orEmpty()
    AuthStepPage(
        step = sub, onBack = onBack,
        bottom = {
            AuthPrimaryButton(if (needsAccount) "Надіслати анкету" else "Зберегти", busy) {
                tried = true
                if (profileFieldErrors(name, digits, password, shop, requestedJob, needsAccount).isNotEmpty()) return@AuthPrimaryButton
                if (needsAccount) app.prefs.lastPhone = digits
                val profile = NewProfile(name, region, shop, requestedJob)
                if (needsAccount) vm.register(digits, Passwords(password, password), profile)
                else vm.completeProfile(profile)
            }
        },
    ) {
        AuthTitle(if (needsAccount) "Реєстрація" else "Анкета", "Анкету підтвердить адмін вашого магазину.")
        // Клавіатура веде полями: ім'я → телефон → пароль; «Готово» на паролі — одразу вибір магазину.
        AuthField("Ім’я та прізвище", error = errors[ProfileField.NAME]) {
            AuthTextInput(
                name, { name = it }, enabled = !busy, placeholder = "Андрій Коваль", isError = ProfileField.NAME in errors,
                imeAction = if (needsAccount) ImeAction.Next else ImeAction.Done,
                onIme = { if (needsAccount) phoneFocus.requestFocus() else if (shop.isBlank() && !manualShop) picking = true },
                capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words,
            )
        }
        if (needsAccount) {
            AuthField("Телефон — це ваш логін", error = errors[ProfileField.PHONE]) {
                MinePhoneField(
                    digits, !busy, isError = ProfileField.PHONE in errors, imeAction = ImeAction.Next,
                    onIme = { passwordFocus.requestFocus() }, modifier = Modifier.focusRequester(phoneFocus),
                ) { digits = it }
            }
            AuthField("Пароль", error = errors[ProfileField.PASSWORD]) {
                MinePasswordField(
                    password, !busy, modifier = Modifier.focusRequester(passwordFocus), isError = ProfileField.PASSWORD in errors,
                    imeAction = ImeAction.Done, onIme = { if (shop.isBlank() && !manualShop) picking = true },
                ) { password = it }
            }
        }
        AuthField("Магазин", error = errors[ProfileField.SHOP]) {
            if (manualShop) {
                AuthTextInput(
                    shop, { shop = it }, enabled = !busy, placeholder = "Адреса магазину",
                    leading = R.drawable.ic_redesign_store, isError = ProfileField.SHOP in errors,
                )
            } else AuthPickBox(shop.ifBlank { null }, "Виберіть магазин", !busy, isError = ProfileField.SHOP in errors) { picking = true }
        }
        AuthField("Посада", error = errors[ProfileField.JOB]) {
            AuthPickBox(requestedJob?.title, "Виберіть посаду", !busy, isError = ProfileField.JOB in errors) { pickingJob = true }
        }
        error?.let { Text(it, fontSize = 14.sp, lineHeight = 19.sp, color = m.onDanger) }
    }
    if (pickingJob) {
        JobSheet(requestedJob, onPick = { requestedJob = it; pickingJob = false; vm.clearError() }, onDismiss = { pickingJob = false })
    }
}

/** Шторка «Посада»: назви посад із застосунку, позначка вибраної. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun JobSheet(selected: ua.chudo.scanner.data.JobTitle?, onPick: (ua.chudo.scanner.data.JobTitle) -> Unit, onDismiss: () -> Unit) {
    val m = Mine.colors
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = m.sheet, contentColor = m.text) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 30.dp)) {
            Text("Посада", Modifier.padding(start = 4.dp, bottom = 10.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            val shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
            Column(Modifier.fillMaxWidth().clip(shape).background(m.bg, shape)) {
                ua.chudo.scanner.data.JobTitle.entries.forEachIndexed { i, job ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = m.line)
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(selected == job, role = androidx.compose.ui.semantics.Role.RadioButton) { onPick(job) }
                            .heightIn(min = 54.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(job.title, Modifier.weight(1f), fontSize = 17.sp, color = m.text)
                        if (selected == job) Icon(painterResource(R.drawable.ic_redesign_check), "Вибрано", Modifier.size(20.dp), tint = m.accent)
                    }
                }
            }
            Text(
                "Права остаточно призначає адмін.", Modifier.padding(start = 4.dp, top = 10.dp),
                fontSize = 13.sp, color = m.textTertiary,
            )
        }
    }
}

/** Поле анкети, під яким показуємо помилку. */
enum class ProfileField { NAME, PHONE, PASSWORD, SHOP, JOB }

/** Помилки анкети для кожного поля окремо; порожньо — усе заповнено. */
fun profileFieldErrors(
    name: String,
    digits: String,
    password: String,
    shop: String,
    job: ua.chudo.scanner.data.JobTitle?,
    needsAccount: Boolean,
): Map<ProfileField, String> = buildMap {
    if (name.isBlank()) put(ProfileField.NAME, "Вкажіть ім’я та прізвище")
    if (needsAccount && digits.length != 9) put(ProfileField.PHONE, "9 цифр після +380")
    if (needsAccount && password.length < MIN_PASSWORD) put(ProfileField.PASSWORD, "Мінімум $MIN_PASSWORD символів")
    if (shop.isBlank()) put(ProfileField.SHOP, "Виберіть магазин")
    if (job == null) put(ProfileField.JOB, "Виберіть посаду")
}

/** Поле «Магазин» — однакове в анкеті й у «Забули пароль?»: значок магазину, назва, стрілка до списку. */
@Composable
private fun ShopField(shop: String, enabled: Boolean, isError: Boolean = false, onClick: () -> Unit) {
    val m = Mine.colors
    AuthInputBox(focused = false, isError = isError, modifier = Modifier.clickable(enabled = enabled, onClickLabel = "Обрати магазин", onClick = onClick)) {
        Icon(painterResource(R.drawable.ic_redesign_store), null, Modifier.size(18.dp), tint = m.textTertiary)
        Text(
            shop.ifBlank { "Оберіть магазин" }, Modifier.weight(1f), fontSize = 16.sp,
            color = if (shop.isBlank()) m.textTertiary else m.text, maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        Icon(painterResource(R.drawable.ic_redesign_chevron_right), null, Modifier.size(18.dp), tint = m.textTertiary)
    }
}

/** «Ваш магазин»: пошук, магазини міста, позначка вибраного. */
@Composable
private fun ShopPickerPage(
    vm: AuthViewModel,
    region: String,
    selected: String,
    onRegion: (String) -> Unit,
    onPick: (String) -> Unit,
    onManual: (() -> Unit)?,
    onBack: () -> Unit,
) {
    val app = LocalContext.current.chudoApp
    val m = Mine.colors
    val shops by vm.shops.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var showRegions by rememberSaveable { mutableStateOf(false) }
    val regionName = app.prefs.allRegions.firstOrNull { it.code == region }?.name ?: region
    AuthNavPage(
        "Ваш магазин", onBack,
        header = {
            Column(Modifier.background(m.card).padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 12.dp)) {
                AuthTextInput(query, { query = it }, placeholder = "Місто, ТЦ або номер ЧО", leading = R.drawable.ic_redesign_search)
            }
            HorizontalDivider(color = m.line)
        },
    ) {
        Column(Modifier.fillMaxWidth().background(m.bg)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, top = 20.dp, end = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(regionName, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary)
                Text("Змінити місто", Modifier.clickable { showRegions = true }, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = m.link)
            }
            HorizontalDivider(color = m.line)
            when (val s = shops) {
                ShopsState.Loading -> Box(Modifier.fillMaxWidth().background(m.card).padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = m.accent)
                }
                ShopsState.Failed -> if (onManual != null) {
                    PickerRow("Не вдалося завантажити магазини — впишіть адресу вручну", selected = false, onClick = onManual)
                } else PickerRow("Не вдалося завантажити магазини — повторити", selected = false) { vm.loadShops(region) }
                is ShopsState.Loaded -> {
                    val q = query.trim()
                    s.shops.filter { q.isEmpty() || it.contains(q, ignoreCase = true) || regionName.contains(q, ignoreCase = true) }
                        .forEach { address -> PickerRow(address, selected = address == selected) { onPick(address) } }
                }
            }
            onManual?.let { PickerRow("Мого магазину немає в списку", selected = false, onClick = it) }
        }
    }
    if (showRegions) {
        RegionPickerSheet(
            regions = app.prefs.allRegions,
            selected = region,
            onPick = { onRegion(it.code); showRegions = false },
            onDismiss = { showRegions = false },
        )
    }
}

@Composable
private fun PickerRow(title: String, selected: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().background(m.card).selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, color = m.text)
        if (selected) Icon(painterResource(R.drawable.ic_redesign_check), "Вибрано", Modifier.size(20.dp), tint = m.text)
        else Icon(painterResource(R.drawable.ic_redesign_chevron_right), null, Modifier.size(18.dp), tint = m.textTertiary)
    }
    HorizontalDivider(color = m.line)
}

internal object PhoneMask : VisualTransformation {
    /** Пробел перед цифрой с этим индексом: 67 123 45 67. */
    private val gaps = intArrayOf(2, 5, 7)

    override fun filter(text: AnnotatedString): TransformedText {
        val s = text.text
        val out = buildString { s.forEachIndexed { i, c -> if (i in gaps) append(' '); append(c) } }
        return TransformedText(AnnotatedString(out), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = offset + gaps.count { it < offset }
            override fun transformedToOriginal(offset: Int) =
                (offset - gaps.withIndex().count { (j, g) -> g < s.length && g + j < offset }).coerceIn(0, s.length)
        })
    }
}

@Composable
private fun PasswordField(value: String, label: String, onChange: (String) -> Unit) {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value, onValueChange = onChange, modifier = Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(label) }, shape = Mine.fieldShape,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
            }
        },
    )
}

