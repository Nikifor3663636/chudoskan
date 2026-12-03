package ua.chudo.shared.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    AuthPage {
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
                        "Face ID створить ключ входу саме для цього телефону. Адміністратор підтвердить його в «Доступ пристроїв» — " +
                            "після цього вхід лише з цього телефону.",
                    )
                    AuthSteps(
                        listOf(
                            Triple(StepState.ACTIVE, "Ключ входу з Face ID", "Натисніть кнопку нижче"),
                            Triple(StepState.TODO, "Підтвердження адміністратора", null),
                            Triple(StepState.TODO, "Вхід з Face ID", null),
                        ),
                    )
                    AuthPrimaryButton("Прив'язати з Face ID", busy, large = true) { act { keys.enroll(employee.name.ifBlank { employee.phone }) } }
                }
                is DeviceKeyState.Pending -> {
                    AuthStateBlock(
                        Res.drawable.ic_redesign_clock, "Чекає підтвердження",
                        if (s.required) "Ключ цього телефону надіслано адміністратору. Після підтвердження натисніть «Перевірити»."
                        else "Ключ цього телефону надіслано адміністратору. Поки що застосунок працює як раніше.",
                    )
                    AuthSteps(
                        listOf(
                            Triple(StepState.DONE, "Ключ входу з Face ID", null),
                            Triple(StepState.ACTIVE, "Підтвердження адміністратора", "«Доступ пристроїв» в адмінці"),
                            Triple(StepState.TODO, "Вхід з Face ID", null),
                        ),
                    )
                    AuthPrimaryButton("Перевірити", busy, large = true, onClick = check)
                }
                is DeviceKeyState.Prove -> {
                    AuthStateBlock(
                        Res.drawable.ic_redesign_check, "Телефон прив'язано",
                        "Увійдіть з Face ID, щоб підтвердити, що це ваш телефон.",
                    )
                    AuthPrimaryButton("Увійти з Face ID", busy, large = true) { act { keys.prove(employee.uid) } }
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
