package ua.chudo.shared.ui

import ua.chudo.shared.NativeCover
import ua.chudo.shared.keyboardTarget
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.auth.AuthRepository
import ua.chudo.shared.auth.AuthState
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.auth.NewProfile
import ua.chudo.shared.auth.ResetRequestResult
import ua.chudo.shared.auth.authMessage
import ua.chudo.shared.auth.problem
import ua.chudo.shared.auth.resetPhone
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_check
import ua.chudo.shared.res.ic_redesign_chevron_down
import ua.chudo.shared.res.ic_redesign_chevron_right
import ua.chudo.shared.res.ic_redesign_circle_alert
import ua.chudo.shared.res.ic_redesign_circle_check
import ua.chudo.shared.res.ic_redesign_clock
import ua.chudo.shared.res.ic_redesign_search
import ua.chudo.shared.res.ic_redesign_store
import ua.chudo.shared.res.ic_redesign_triangle_alert

// Вхід, анкета, відновлення пароля й очікування — 1:1 з Android 3.3.28 (ui/auth/AuthScreen.kt).

const val MIN_PASSWORD = 6

fun passwordProblem(new: String, repeat: String): String? = when {
    new.length < MIN_PASSWORD -> "Пароль — щонайменше $MIN_PASSWORD символів."
    new != repeat -> "Паролі не збігаються."
    else -> null
}

/** Помилка форми входу до запиту: неповний номер або порожній пароль. */
fun loginProblem(digits: String, password: String): String? = when {
    digits.length != 9 -> "Введи номер повністю: +380 XX XXX XX XX."
    password.isEmpty() -> "Введи пароль."
    else -> null
}

/** Помилка анкети до запиту; [needsAccount] — нова реєстрація з телефоном і паролем. */
fun profileProblem(name: String, shop: String, needsAccount: Boolean, digits: String, password: String): String? = when {
    name.isBlank() -> "Введи ім'я."
    shop.isBlank() -> "Обери свій магазин."
    needsAccount && digits.length != 9 -> "Введи номер повністю: +380 XX XXX XX XX."
    needsAccount -> passwordProblem(password, password)
    else -> null
}

/** «Ваш магазин»: пошук за адресою, ТЦ або номером ЧО; назва міста теж підходить. */
fun filterShops(shops: List<String>, query: String, regionName: String): List<String> {
    val q = query.trim()
    if (q.isEmpty() || regionName.contains(q, ignoreCase = true)) return shops
    return shops.filter { it.contains(q, ignoreCase = true) }
}

/** Підзаголовок екрана нового пароля: «Олено, ви увійшли…» або «Ви увійшли…». */
fun temporaryPasswordText(name: String): String =
    vocativeName(name).let { if (it.isBlank()) "Ви" else "$it, ви" } +
        " увійшли з тимчасовим паролем від адміна. Задайте свій — його знатимете лише ви."

/** Магазини міста: завантаження, список або помилка. */
private sealed interface ShopsState {
    data object Loading : ShopsState
    data class Loaded(val shops: List<String>) : ShopsState
    data object Failed : ShopsState
}

/** Дія з індикатором і текстом помилки. */
private class Submitter(private val scope: kotlinx.coroutines.CoroutineScope) {
    var busy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    fun run(block: suspend () -> Unit) {
        if (busy) return
        error = null
        busy = true
        scope.launch {
            try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.authMessage() } finally { busy = false }
        }
    }
}

@Composable
private fun rememberSubmitter(): Submitter {
    val scope = rememberCoroutineScope()
    return remember { Submitter(scope) }
}

/** Магазини міста [region]; [reload] — повторити після помилки. */
@Composable
private fun rememberShops(region: String): Pair<ShopsState, () -> Unit> {
    val graph = LocalGraph.current
    var state by remember { mutableStateOf<ShopsState>(ShopsState.Loading) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(region, attempt) {
        state = ShopsState.Loading
        state = try {
            ShopsState.Loaded(graph.repo.shops(1, region).map { it.address }.distinct())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ShopsState.Failed
        }
    }
    return state to { attempt++ }
}

/** Вхід, реєстрація, очікування підтвердження — як в Android-версії. */
@Composable
fun AuthScreen(state: AuthState) {
    val graph = LocalGraph.current
    when (state) {
        AuthState.Loading, is AuthState.Ready -> AuthSplash()
        AuthState.SignedOut -> SignedOutFlow()
        is AuthState.NoProfile -> ProfileFlow(needsAccount = false, sub = formatPhone(state.phone), onBack = graph.auth::signOut)
        is AuthState.Pending -> PendingPage(state.employee.shop, graph.auth::signOut)
        AuthState.NotConfigured -> NoticePage(
            Res.drawable.ic_redesign_circle_alert, "Вхід не підключено",
            "У цій збірці немає налаштувань входу. Додайте файл конфігурації й зберіть застосунок заново.", null,
        )
        is AuthState.Failed -> NoticePage(
            Res.drawable.ic_redesign_triangle_alert, "Не вдалося завантажити профіль", state.message, graph.auth::signOut,
        )
    }
}

/** «Технічна перерва»: адмін мережі вимкнув застосунок на час робіт. */
@Composable
fun MaintenancePage(text: String) {
    AuthPage {
        Spacer(Modifier.weight(1f))
        AuthStateBlock(Res.drawable.ic_redesign_clock, "Технічна перерва", text)
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun NoticePage(icon: org.jetbrains.compose.resources.DrawableResource, title: String, text: String, onSignOut: (() -> Unit)?) {
    AuthPage {
        Spacer(Modifier.height(12.dp))
        AuthStateBlock(icon, title, text)
        Spacer(Modifier.weight(1f))
        onSignOut?.let { AuthGhostButton("Вийти", onClick = it) }
    }
}

/** «Анкету надіслано»: кроки й автоматичний вхід після підтвердження. */
@Composable
private fun PendingPage(shop: String, onSignOut: () -> Unit) {
    AuthPage {
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            AuthStateBlock(
                Res.drawable.ic_redesign_clock, "Анкету надіслано",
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
private fun SignedOutFlow() {
    val graph = LocalGraph.current
    var page by rememberSaveable { mutableStateOf(SignedOutPage.LOGIN) }
    // Запит «Забув пароль» з цього телефону: щойно адмін натисне «Скинути пароль» — екран нового пароля.
    LaunchedEffect(page) {
        if (page == SignedOutPage.NEW_PASSWORD || page == SignedOutPage.REGISTER) return@LaunchedEffect
        while (graph.auth.pendingResetPhone != null) {
            val state = runCatching { graph.auth.pendingResetState() }.getOrNull()
            if (state == "allowed") { page = SignedOutPage.NEW_PASSWORD; return@LaunchedEffect }
            delay(5_000)
        }
    }
    when (page) {
        SignedOutPage.LOGIN -> {
            val sub = rememberSubmitter()
            var digits by rememberSaveable { mutableStateOf("") }
            var password by rememberSaveable { mutableStateOf("") }
            AuthPage {
                LoginMineForm(
                    digits, password, sub.error, sub.busy,
                    onDigits = { digits = it }, onPassword = { password = it },
                    onSubmit = {
                        val problem = loginProblem(digits, password)
                        if (problem != null) sub.error = problem else sub.run { graph.auth.signIn(digits, password) }
                    },
                    onForgot = { page = SignedOutPage.FORGOT }, onRegister = { page = SignedOutPage.REGISTER },
                )
            }
        }
        SignedOutPage.FORGOT -> ForgotPage { page = SignedOutPage.LOGIN }
        SignedOutPage.REGISTER -> ProfileFlow(needsAccount = true, sub = "Крок 1 з 2", onBack = { page = SignedOutPage.LOGIN })
        SignedOutPage.NEW_PASSWORD -> NewPasswordPage { page = SignedOutPage.LOGIN }
    }
}

/** Адмін дозволив скидання: новий пароль двічі — і одразу вхід. Тимчасового пароля немає. */
@Composable
private fun NewPasswordPage(onBack: () -> Unit) {
    val graph = LocalGraph.current
    val m = Mine.colors
    val sub = rememberSubmitter()
    var new by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf("") }
    val phone = remember { graph.auth.pendingResetPhone.orEmpty() }
    AuthPage {
        Column(Modifier.fillMaxWidth()) {
            AuthLogo(132.dp, Modifier.padding(top = 12.dp, bottom = 28.dp))
            Text("Придумайте новий пароль", fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, color = m.text)
            Text(
                "Адмін скинув пароль для $phone. Придумайте новий — і застосунок одразу увійде.",
                Modifier.padding(top = 6.dp), fontSize = 15.sp, lineHeight = 22.sp, color = m.textSecondary,
            )
            Column(Modifier.padding(top = 26.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AuthField("Новий пароль", hint = "Щонайменше $MIN_PASSWORD символів") {
                    MinePasswordField(new, !sub.busy) { new = it; sub.error = null }
                }
                AuthField("Повторіть пароль", error = sub.error) {
                    MinePasswordField(repeat, !sub.busy, isError = sub.error != null) { repeat = it; sub.error = null }
                }
            }
            AuthPrimaryButton("Зберегти й увійти", sub.busy, Modifier.padding(top = 24.dp)) {
                val problem = passwordProblem(new, repeat)
                if (problem != null) sub.error = problem else sub.run { graph.auth.setOwnPassword(new) }
            }
            AuthGhostButton("Скасувати", Modifier.padding(top = 6.dp)) { graph.auth.forgetPasswordReset(); onBack() }
        }
    }
}

/** Відновлення пароля: запит адміну магазину (Supabase) або пояснення (резервне сховище Firestore). */
@Composable
private fun ForgotPage(onBack: () -> Unit) {
    val graph = LocalGraph.current
    if (!graph.auth.isSupabase) return ForgotInfoPage(onBack)
    val sub = rememberSubmitter()
    var digits by rememberSaveable { mutableStateOf("") }
    var region by rememberSaveable { mutableStateOf(graph.prefs.region.value.code) }
    var shop by rememberSaveable { mutableStateOf("") }
    var picking by rememberSaveable { mutableStateOf(false) }
    var sent by rememberSaveable { mutableStateOf(false) }
    val (shops, reload) = rememberShops(region)

    if (picking) {
        ShopPickerPage(
            shops, reload, region, shop,
            onRegion = { region = it; shop = "" },
            onPick = { shop = it; picking = false; sub.error = null },
            onManual = null,
            onBack = { picking = false },
        )
        return
    }
    val m = Mine.colors
    AuthNavPage("Відновлення пароля", onBack) {
        if (sent) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AuthStateBlock(
                    Res.drawable.ic_redesign_circle_check, "Запит надіслано",
                    "Щойно адмін натисне «Скинути пароль», тут відкриється «Придумайте новий пароль». Можна закрити застосунок — екран з’явиться при наступному відкритті.",
                )
                AuthPrimaryButton("Повернутися до входу", busy = false, onClick = onBack)
            }
            return@AuthNavPage
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(
                Modifier.height(22.dp).background(m.infoTint, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Нове", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = m.info) }
            Text(
                "Пароль скидає адмін застосунку — SMS не потрібні. Надішліть запит, і адмін його побачить.",
                fontSize = 15.sp, lineHeight = 22.sp, color = m.text,
            )
            AuthField("Телефон") { MinePhoneField(digits, !sub.busy) { digits = it; sub.error = null } }
            AuthField("Магазин", error = sub.error) {
                AuthInputBox(
                    focused = false, isError = sub.error != null,
                    modifier = Modifier.clickable(enabled = !sub.busy) { picking = true },
                ) {
                    Text(
                        shop.ifBlank { "Оберіть магазин" }, Modifier.weight(1f), fontSize = 16.sp,
                        color = if (shop.isBlank()) m.textTertiary else m.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Icon(painterResource(Res.drawable.ic_redesign_chevron_down), null, Modifier.size(18.dp), tint = m.textTertiary)
                }
            }
            AuthPrimaryButton("Надіслати запит", sub.busy) {
                when {
                    resetPhone(digits) == null -> sub.error = ResetRequestResult.BAD_PHONE.problem()
                    shop.isBlank() -> sub.error = "Обери свій магазин."
                    else -> sub.run {
                        val answer = ResetRequestResult.parse(
                            graph.auth.requestPasswordReset(resetPhone(digits)!!, AuthRepository.shopId(region, shop)),
                        )
                        val problem = answer.problem()
                        if (problem == null) sent = true else sub.error = problem
                    }
                }
            }
            Text(
                "Новий пароль ви придумаєте самі на цьому телефоні — передавати нічого не треба.",
                fontSize = 13.sp, lineHeight = 18.sp, color = m.textTertiary,
            )
        }
    }
}

/** Без Supabase запитів немає — лише пояснення. */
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
private fun ProfileFlow(needsAccount: Boolean, sub: String?, onBack: () -> Unit) {
    val graph = LocalGraph.current
    val m = Mine.colors
    val submit = rememberSubmitter()
    var name by rememberSaveable { mutableStateOf("") }
    var digits by rememberSaveable { mutableStateOf("") }
    var region by rememberSaveable { mutableStateOf(graph.prefs.region.value.code) }
    var shop by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var manualShop by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var requestedJob by rememberSaveable { mutableStateOf<ua.chudo.shared.auth.JobTitle?>(null) }
    var pickingJob by rememberSaveable { mutableStateOf(false) }
    val (shops, reload) = rememberShops(region)

    var tried by rememberSaveable { mutableStateOf(false) }

    if (picking) {
        ShopPickerPage(
            shops, reload, region, shop,
            onRegion = { region = it; shop = "" },
            onPick = { shop = it; manualShop = false; picking = false },
            onManual = { manualShop = true; shop = ""; picking = false },
            onBack = { picking = false },
        )
        return
    }
    val busy = submit.busy
    // Помилки — під кожним полем, лише після першої спроби надіслати (як у прототипі).
    val errors = profileFieldErrors(name, digits, password, shop, requestedJob, needsAccount).takeIf { tried }.orEmpty()
    AuthStepPage(
        step = sub, onBack = onBack,
        bottom = {
            AuthPrimaryButton(if (needsAccount) "Надіслати анкету" else "Зберегти", busy) {
                tried = true
                val problem = profileProblem(name, shop, needsAccount, digits, password)
                    ?: if (requestedJob == null) "Оберіть посаду." else null
                if (problem != null) submit.error = null
                else submit.run {
                    val p = NewProfile(name, region, shop, requestedJob)
                    if (needsAccount) graph.auth.register(digits, password, p) else graph.auth.completeProfile(p)
                }
            }
        },
    ) {
        if (needsAccount) InstallHintBanner()
        AuthTitle(if (needsAccount) "Реєстрація" else "Анкета", "Анкету підтвердить адмін вашого магазину.")
        AuthField("Ім’я та прізвище", error = errors[ProfileField.NAME]) {
            AuthTextInput(name, { name = it }, enabled = !busy, placeholder = "Андрій Коваль", isError = ProfileField.NAME in errors)
        }
        if (needsAccount) {
            AuthField("Телефон — це ваш логін", error = errors[ProfileField.PHONE]) {
                MinePhoneField(digits, !busy, isError = ProfileField.PHONE in errors) { digits = it }
            }
            AuthField("Пароль", error = errors[ProfileField.PASSWORD]) {
                MinePasswordField(password, !busy, isError = ProfileField.PASSWORD in errors) { password = it }
            }
        }
        AuthField("Магазин", error = errors[ProfileField.SHOP]) {
            if (manualShop) {
                AuthTextInput(
                    shop, { shop = it }, enabled = !busy, placeholder = "Адреса магазину",
                    leading = Res.drawable.ic_redesign_store, isError = ProfileField.SHOP in errors,
                )
            } else {
                AuthPickBox(shop.ifBlank { null }, "Виберіть магазин", !busy, isError = ProfileField.SHOP in errors) { picking = true }
            }
        }
        AuthField("Посада", error = errors[ProfileField.JOB]) {
            AuthPickBox(requestedJob?.title, "Виберіть посаду", !busy, isError = ProfileField.JOB in errors) { pickingJob = true }
        }
        submit.error?.let { Text(it, fontSize = 14.sp, lineHeight = 19.sp, color = m.onDanger) }
    }
    if (pickingJob) {
        JobSheet(requestedJob, onPick = { requestedJob = it; pickingJob = false; submit.error = null }, onDismiss = { pickingJob = false })
    }
}

/** Шторка «Посада»: назви посад із застосунку, позначка вибраної. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun JobSheet(selected: ua.chudo.shared.auth.JobTitle?, onPick: (ua.chudo.shared.auth.JobTitle) -> Unit, onDismiss: () -> Unit) {
    val m = Mine.colors
    NativeCover { androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = m.sheet, contentColor = m.text) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 30.dp)) {
            Text("Посада", Modifier.padding(start = 4.dp, bottom = 10.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            val shape = RoundedCornerShape(16.dp)
            Column(Modifier.fillMaxWidth().clip(shape).background(m.bg, shape)) {
                ua.chudo.shared.auth.JobTitle.entries.forEachIndexed { i, job ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = m.line)
                    Row(
                        Modifier.fillMaxWidth().selectable(selected == job, role = Role.RadioButton) { onPick(job) }
                            .heightIn(min = 54.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(job.title, Modifier.weight(1f), fontSize = 17.sp, color = m.text)
                        if (selected == job) Icon(painterResource(Res.drawable.ic_redesign_check), "Вибрано", Modifier.size(20.dp), tint = m.accent)
                    }
                }
            }
            Text(
                "Права остаточно призначає адмін.", Modifier.padding(start = 4.dp, top = 10.dp),
                fontSize = 13.sp, color = m.textTertiary,
            )
        }
    } }
}

/** Поле анкети, під яким показуємо помилку. */
enum class ProfileField { NAME, PHONE, PASSWORD, SHOP, JOB }

/** Помилки анкети для кожного поля окремо; порожньо — усе заповнено. */
fun profileFieldErrors(
    name: String,
    digits: String,
    password: String,
    shop: String,
    job: ua.chudo.shared.auth.JobTitle?,
    needsAccount: Boolean,
): Map<ProfileField, String> = buildMap {
    if (name.isBlank()) put(ProfileField.NAME, "Вкажіть ім’я та прізвище")
    if (needsAccount && digits.length != 9) put(ProfileField.PHONE, "9 цифр після +380")
    if (needsAccount && password.length < MIN_PASSWORD) put(ProfileField.PASSWORD, "Мінімум $MIN_PASSWORD символів")
    if (shop.isBlank()) put(ProfileField.SHOP, "Виберіть магазин")
    if (job == null) put(ProfileField.JOB, "Виберіть посаду")
}

/** «Ваш магазин»: пошук, магазини міста, позначка вибраного. */
@Composable
private fun ShopPickerPage(
    shops: ShopsState,
    reload: () -> Unit,
    region: String,
    selected: String,
    onRegion: (String) -> Unit,
    onPick: (String) -> Unit,
    onManual: (() -> Unit)?,
    onBack: () -> Unit,
) {
    val graph = LocalGraph.current
    val m = Mine.colors
    var query by rememberSaveable { mutableStateOf("") }
    var showRegions by rememberSaveable { mutableStateOf(false) }
    val regionName = graph.prefs.allRegions.firstOrNull { it.code == region }?.name ?: region
    AuthNavPage(
        "Ваш магазин", onBack,
        header = {
            Column(Modifier.background(m.card).padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 12.dp)) {
                AuthTextInput(query, { query = it }, placeholder = "Місто, ТЦ або номер ЧО", leading = Res.drawable.ic_redesign_search)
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
            when (shops) {
                ShopsState.Loading -> Box(Modifier.fillMaxWidth().background(m.card).padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = m.accent)
                }
                ShopsState.Failed -> if (onManual != null) {
                    PickerRow("Не вдалося завантажити магазини — впишіть адресу вручну", selected = false, onClick = onManual)
                } else PickerRow("Не вдалося завантажити магазини — повторити", selected = false, onClick = reload)
                is ShopsState.Loaded -> filterShops(shops.shops, query, regionName)
                    .forEach { address -> PickerRow(address, selected = address == selected) { onPick(address) } }
            }
            onManual?.let { PickerRow("Мого магазину немає в списку", selected = false, onClick = it) }
        }
    }
    if (showRegions) RegionPicker(region, onPick = { onRegion(it); showRegions = false }, onDismiss = { showRegions = false })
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
        if (selected) Icon(painterResource(Res.drawable.ic_redesign_check), "Вибрано", Modifier.size(20.dp), tint = m.text)
        else Icon(painterResource(Res.drawable.ic_redesign_chevron_right), null, Modifier.size(18.dp), tint = m.textTertiary)
    }
    HorizontalDivider(color = m.line)
}

/** Після скидання адміном: новий пароль двічі, далі — у застосунок. Вийти можна, обійти — ні. */
@Composable
fun TemporaryPasswordScreen(employee: Employee) {
    val graph = LocalGraph.current
    val m = Mine.colors
    val sub = rememberSubmitter()
    var new by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf("") }
    AuthPage {
        Column(Modifier.fillMaxWidth()) {
            AuthLogo(132.dp, Modifier.padding(top = 12.dp, bottom = 28.dp))
            Text("Придумайте новий пароль", fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, color = m.text)
            Text(temporaryPasswordText(employee.name), Modifier.padding(top = 6.dp), fontSize = 15.sp, lineHeight = 22.sp, color = m.textSecondary)
            Column(Modifier.padding(top = 26.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AuthField("Новий пароль", hint = "Щонайменше $MIN_PASSWORD символів") {
                    MinePasswordField(new, !sub.busy) { new = it; sub.error = null }
                }
                AuthField("Повторіть пароль", error = sub.error) {
                    MinePasswordField(repeat, !sub.busy, isError = sub.error != null) { repeat = it; sub.error = null }
                }
            }
            AuthPrimaryButton("Зберегти й увійти", sub.busy, Modifier.padding(top = 24.dp)) {
                val problem = passwordProblem(new, repeat)
                if (problem != null) sub.error = problem else sub.run { graph.auth.replaceTemporaryPassword(new) }
            }
            AuthGhostButton("Вийти", Modifier.padding(top = 6.dp), onClick = graph.auth::signOut)
        }
    }
}

internal object PhoneMask : VisualTransformation {
    /** Пробіл перед цифрою з цим індексом: 67 123 45 67. */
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

/** Поле пароля M3 (діалог «Змінити пароль» у профілі). */
@Composable
fun PasswordField(value: String, label: String, onChange: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth().keyboardTarget(), singleLine = true, label = { Text(label) }, shape = Mine.fieldShape,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = { IconButton(onClick = { visible = !visible }) { Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null) } },
    )
}

/** +380671234567 → +380 67 123 45 67 */
fun formatPhone(p: String): String =
    if (p.length == 13 && p.startsWith("+380")) "+380 ${p.substring(4, 6)} ${p.substring(6, 9)} ${p.substring(9, 11)} ${p.substring(11)}" else p

