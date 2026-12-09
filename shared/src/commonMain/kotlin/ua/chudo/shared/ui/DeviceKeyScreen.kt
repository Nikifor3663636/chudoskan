package ua.chudo.shared.ui

import ua.chudo.shared.biometricName
import ua.chudo.shared.biometricWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.data.DeviceKeyState
import ua.chudo.shared.data.blocksApp
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_check
import ua.chudo.shared.res.ic_redesign_clock
import ua.chudo.shared.res.ic_redesign_lock
import ua.chudo.shared.res.ic_redesign_x

/**
 * Веб-застосунок: після входу перевіряємо прив'язку iPhone у фоні (Face ID не запитуємо).
 * Сервер вимагає прив'язку, а сеансу пристрою немає — замість застосунку екран прив'язки; інакше — [content].
 */
@Composable
fun DeviceKeyGate(employee: Employee, content: @Composable () -> Unit) {
    val graph = LocalGraph.current
    val keys = graph.deviceKey
    if (!keys.supported || !graph.auth.isSupabase) { content(); return }
    val state by keys.state.collectAsStateWithLifecycle()
    LaunchedEffect(employee.uid) { keys.check(employee.uid) }
    if (state.blocksApp()) DeviceKeyScreen(employee, onBack = null) else content()
}

/** «Прив'язка телефону (Face ID)»: [onBack] null — екран закриває застосунок (прив'язка обов'язкова), тоді «Вийти». */
@Composable
fun DeviceKeyScreen(employee: Employee, onBack: (() -> Unit)?) {
    val graph = LocalGraph.current
    val keys = graph.deviceKey
    val state by keys.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(employee.uid) { keys.check(employee.uid) }
    fun act(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch { try { block() } finally { busy = false } }
    }
    val check = { act { keys.check(employee.uid, force = true) } }
    // Вхід з Face ID — як вхід у застосунку на телефоні: логотип, заголовок, хто входить, велика кнопка.
    if (state is DeviceKeyState.Prove) {
        AuthPage {
            FaceIdLogin(employee, busy, onLogin = { act { keys.prove(employee.uid) } }, onOther = onBack ?: { keys.reset(); graph.auth.signOut() }, other = if (onBack != null) "Назад" else "Увійти іншим акаунтом")
        }
        return
    }
    AuthPage {
        AuthLogo(132.dp, Modifier.padding(top = 4.dp))
        // Вміст — по центру екрана; кнопки — великі, на всю ширину.
        Spacer(Modifier.weight(1f))
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            when (val s = state) {
                DeviceKeyState.Unknown, DeviceKeyState.Checking -> AuthStateBlock(
                    Res.drawable.ic_redesign_clock, "Перевіряю прив'язку…",
                    "Сервер пристроїв може прокидатися до хвилини.",
                )
                is DeviceKeyState.Unsupported -> AuthStateBlock(Res.drawable.ic_redesign_lock, "Прив'язка недоступна", s.reason)
                is DeviceKeyState.Enroll -> {
                    AuthStateBlock(
                        Res.drawable.ic_redesign_lock, "Прив'язати телефон",
                        "${biometricName.replaceFirstChar { it.uppercase() }} створить ключ входу саме для цього телефону. Адміністратор підтвердить його в «Доступ пристроїв» — " +
                            "після цього вхід лише з цього телефону.",
                    )
                    AuthSteps(
                        listOf(
                            Triple(StepState.ACTIVE, "Ключ входу $biometricWith", "Натисніть кнопку нижче"),
                            Triple(StepState.TODO, "Підтвердження адміністратора", null),
                            Triple(StepState.TODO, "Вхід $biometricWith", null),
                        ),
                    )
                    AuthPrimaryButton("Прив'язати $biometricWith", busy, large = true) { act { keys.enroll(employee.name.ifBlank { employee.phone }) } }
                }
                is DeviceKeyState.Pending -> {
                    AuthStateBlock(
                        Res.drawable.ic_redesign_clock, "Чекає підтвердження",
                        if (s.required) "Ключ цього телефону надіслано адміністратору. Після підтвердження натисніть «Перевірити»."
                        else "Ключ цього телефону надіслано адміністратору. Поки що застосунок працює як раніше.",
                    )
                    AuthSteps(
                        listOf(
                            Triple(StepState.DONE, "Ключ входу $biometricWith", null),
                            Triple(StepState.ACTIVE, "Підтвердження адміністратора", "«Доступ пристроїв» в адмінці"),
                            Triple(StepState.TODO, "Вхід $biometricWith", null),
                        ),
                    )
                    AuthPrimaryButton("Перевірити", busy, large = true, onClick = check)
                }
                is DeviceKeyState.Prove -> {
                    AuthStateBlock(
                        Res.drawable.ic_redesign_check, "Телефон прив'язано",
                        "Увійдіть $biometricWith, щоб підтвердити, що це ваш телефон.",
                    )
                    AuthPrimaryButton("Увійти $biometricWith", busy, large = true) { act { keys.prove(employee.uid) } }
                }
                DeviceKeyState.Approved -> AuthStateBlock(
                    Res.drawable.ic_redesign_check, "Телефон прив'язано",
                    "Вхід з цього телефону підтверджено.",
                )
                DeviceKeyState.Blocked -> AuthStateBlock(
                    Res.drawable.ic_redesign_x, "Ключ заблоковано",
                    "Адміністратор заблокував вхід з цього телефону. Зверніться до адміністратора мережі.",
                )
                is DeviceKeyState.Failed -> {
                    AuthStateBlock(Res.drawable.ic_redesign_x, "Не вдалося", s.message)
                    AuthPrimaryButton("Спробувати ще раз", busy, large = true, onClick = check)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (onBack != null) AuthGhostButton("Назад", Modifier.padding(top = 18.dp), onClick = onBack)
        else AuthGhostButton("Вийти", Modifier.padding(top = 18.dp)) { keys.reset(); graph.auth.signOut() }
    }
}

/** «Хто входить»: ім'я, телефон, магазин — щоб співробітник бачив, що це його акаунт. */
internal fun faceIdWho(e: Employee): List<String> = listOfNotNull(
    e.name.ifBlank { null },
    e.phone.ifBlank { null }?.let { formatPhone(it) },
    e.shop.ifBlank { null },
)

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.FaceIdLogin(
    employee: Employee, busy: Boolean, onLogin: () -> Unit, onOther: () -> Unit, other: String,
) {
    val m = Mine.colors
    Spacer(Modifier.height(16.dp))
    Spacer(Modifier.weight(0.5f))
    AuthLogo(LOGIN_LOGO_WIDTH, Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally))
    Spacer(Modifier.height(28.dp))
    Column(Modifier.fillMaxWidth()) {
        androidx.compose.material3.Text("Вхід для співробітників", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.39).sp, color = m.text)
        androidx.compose.material3.Text("Телефон прив'язано до вашого акаунта. Підтвердіть вхід $biometricWith.", Modifier.fillMaxWidth().padding(top = 6.dp), textAlign = TextAlign.Center, fontSize = 15.sp, lineHeight = 22.sp, color = m.textSecondary)
        val who = faceIdWho(employee)
        if (who.isNotEmpty()) Column(
            Modifier.padding(top = 24.dp).fillMaxWidth().background(m.surface, RoundedCornerShape(16.dp)).border(1.dp, m.line, RoundedCornerShape(16.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            androidx.compose.material3.Text(who.first(), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = m.text)
            who.drop(1).forEach { androidx.compose.material3.Text(it, fontSize = 15.sp, lineHeight = 20.sp, color = m.textSecondary) }
        }
        AuthPrimaryButton("Увійти $biometricWith", busy, Modifier.padding(top = 24.dp), large = true, onClick = onLogin)
    }
    Spacer(Modifier.height(24.dp))
    Spacer(Modifier.weight(1f))
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        androidx.compose.material3.HorizontalDivider(color = m.line)
        androidx.compose.material3.Text("Не ваш акаунт?", Modifier.fillMaxWidth().padding(top = 8.dp), fontSize = 15.sp, color = m.textSecondary, textAlign = TextAlign.Center)
        AuthSecondarySmall(other, fill = true, onClick = onOther)
    }
}
