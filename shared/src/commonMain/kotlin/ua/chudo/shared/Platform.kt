package ua.chudo.shared

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.ktor.client.HttpClient

/** Небольшое хранилище ключ-значение: SharedPreferences на Android, NSUserDefaults на iOS. */
expect class KeyValueStore() {
    fun get(key: String): String?
    fun put(key: String, value: String?)
}

/** HTTP-клиент с движком платформы (OkHttp / Darwin). */
expect fun createHttpClient(): HttpClient

/** Открыть ссылку в браузере. */
expect fun openUrl(url: String)

/** «Поділитися посиланням»: системне меню «Поділитися» (у Safari — меню iPhone). */
expect fun shareText(text: String)

/** «Перевірити оновлення»: у браузері — перезавантажити сторінку з останньою версією; у застосунку — нічого. */
expect fun reloadApp()

/** Название платформы для User-Agent и экрана «Про застосунок». */
expect val platformName: String

/** Пристрій Apple (iPhone, iPad): ключ входу підтверджує Face ID; на Android — відбиток пальця. */
expect val appleDevice: Boolean

/** «Face ID» на iPhone, «відбиток пальця» на Android — як назвати підтвердження ключа входу. */
val biometricName: String get() = if (appleDevice) "Face ID" else "відбиток пальця"

/** Після дієслова: «Увійти з Face ID» / «Увійти відбитком пальця». */
val biometricWith: String get() = if (appleDevice) "з Face ID" else "відбитком пальця"

/** Пристрій для журналу входів, який бачить адмін мережі: «iPhone · iOS 18.1 · Safari 18». */
expect val deviceDescription: String

/**
 * Живой сканер штрихкодов камерой (EAN-13/EAN-8/UPC/Code128).
 * [onCode] вызывается один раз на найденный код. [onUnavailable] — нет камеры или доступа.
 */
@Composable
expect fun BarcodeScannerView(modifier: Modifier, onCode: (String) -> Unit, onUnavailable: (String) -> Unit)

/** Що вміє камера сканера: найбільший зум (1 — без зуму) і ліхтарик. */
data class CameraCaps(val maxZoom: Float = 1f, val torch: Boolean = false)

/** Що автоматика камери ввімкнула сама (автозум, ліхтарик у темряві) — щоб кнопки показали те саме. */
data class CameraAuto(val zoom: Float, val torch: Boolean)

/**
 * Зум і ліхтарик камери сканера. Заповнює платформа, де це можливо (браузер — якщо Safari/Chrome
 * дає ці налаштування камери); де ні — [caps] лишається без зуму й ліхтарика, кнопок немає.
 */
object ScannerCamera {
    val caps = kotlinx.coroutines.flow.MutableStateFlow(CameraCaps())
    val auto = kotlinx.coroutines.flow.MutableStateFlow<CameraAuto?>(null)
    internal var zoomDriver: (Float) -> Unit = {}
    internal var torchDriver: (Boolean) -> Unit = {}

    fun setZoom(ratio: Float) = zoomDriver(ratio.coerceIn(1f, caps.value.maxZoom))
    fun setTorch(on: Boolean) = torchDriver(on)

    /** Наступний зум для кнопки: 1× → 2× (→ 3×, якщо камера вміє) → 1×. */
    fun nextZoom(current: Float, max: Float = caps.value.maxZoom): Float = when {
        current < 1.5f && max >= 2f -> 2f
        current < 2.5f && max >= 3f -> 3f
        else -> 1f
    }
}

/** «28.11 о 14:30» за місцевим часом пристрою. */
expect fun formatDateTime(epochMs: Long): String
/** Зсув місцевого часу від UTC у хвилинах (Київ: +120 / +180). */
expect fun localOffsetMinutes(): Int

/** Сьогодні за місцевим часом пристрою: 20261129. */
expect fun todayYmd(): Int

/**
 * Сигнал успішного скану, як на Android: гучний «пік» (~1,8 кГц) і сильна вібрація.
 * iOS — AVAudioPlayer + тактильний відгук, веб — Web Audio + navigator.vibrate.
 */
expect fun scanSignal(sound: Boolean, vibrate: Boolean)

/** «Показати касиру»: яскравість екрана на максимум, після — як було (як на Android). */
expect fun setMaxBrightness(on: Boolean)

/**
 * Системне «Назад»: у браузері — кнопка/жест «Назад» Safari і Chrome повертає на попередній екран,
 * а не закриває застосунок. [canGoBack] — чи є куди повертатися, [onBack] — повернутися.
 */
@Composable
expect fun SystemBack(depth: Int, canGoBack: () -> Boolean, onBack: () -> Unit)

/**
 * Жест «Назад» від лівого краю екрана — веб на iPhone: застосунок на екрані «Додому» й браузери
 * всередині Telegram / Viber, де свого жесту немає (у Safari й Chrome теж, без подвійного «Назад»).
 */
expect val edgeSwipeBack: Boolean

/**
 * Жест «Назад» спрацював: у браузері — через історію (як кнопка «Назад»), щоб кроки не збилися,
 * і лише якщо браузер щойно сам не повернув назад своїм жестом; деінде — одразу [onBack].
 */
expect fun gestureBack(onBack: () -> Unit)

/**
 * Поле вводу, для якого на iPhone у браузері клавіатура має відкриватися з першого дотику.
 * Compose Web 1.9 передає фокус своєму полю лише в наступному кадрі, а iOS (особливо застосунок
 * на екрані «Додому») відкриває клавіатуру тільки під час самого дотику — див. wasmJsMain/resources/keyboard.js.
 * На Android і в iOS-застосунку нічого не змінює.
 */
expect fun Modifier.keyboardTarget(): Modifier

/**
 * Дотик сюди копіює [text] у буфер обміну. iPhone у браузері дає записати в буфер лише під час самого дотику,
 * а натискання Compose обробляє пізніше, — тож у вебі копіює keyboard.js прямо в touchend. Android / iOS — нічого.
 */
expect fun Modifier.copyOnTap(text: String): Modifier

/**
 * Поки [armed], дотик сюди відкриває вікно друку (AirPrint). Як і з копіюванням, iPhone показує його лише
 * під час самого дотику — у вебі вікно відкриває keyboard.js у touchend. Android / iOS — нічого.
 */
expect fun Modifier.printOnTap(armed: Boolean): Modifier

/** Яке справжнє HTML-поле ставити поверх поля Compose ([nativeTextInput]). */
enum class NativeInputKind { TEXT, PHONE, PASSWORD, PASSWORD_VISIBLE, DECIMAL }

/**
 * iPhone / iPad у будь-якому браузері: поля входу й анкети — справжні HTML-поля поверх полів Compose.
 * Дотик потрапляє в справжнє поле, і iOS відкриває клавіатуру сама, без обхідних шляхів.
 */
expect val nativeTextInputs: Boolean

/**
 * Справжнє HTML-поле на місці цього елемента (лише коли [nativeTextInputs]; інакше нічого не змінює).
 * [value] — що показати в полі; [onValue] — що ввели; [onFocus] — поле у фокусі чи ні;
 * [onIme] — Enter («Далі» / «Готово»). Запит фокуса Compose (FocusRequester) переходить у справжнє поле.
 */
expect fun Modifier.nativeTextInput(
    value: String,
    kind: NativeInputKind,
    enabled: Boolean,
    imeAction: androidx.compose.ui.text.input.ImeAction,
    textColor: androidx.compose.ui.graphics.Color,
    caretColor: androidx.compose.ui.graphics.Color,
    onValue: (String) -> Unit,
    onFocus: (Boolean) -> Unit,
    onIme: () -> Unit,
    /** Розмір тексту в справжньому полі (sp ≈ px); [monospace] — поле коду. */
    fontSize: Float = 16f,
    monospace: Boolean = false,
): Modifier

/**
 * Відкриті вікна поверх екрана (діалоги, нижні аркуші) — рівні [NativeCover]. У браузері справжні HTML-поля
 * ([nativeTextInput]) і відео камери лежать над усім застосунком: під відкритим вікном вони ховаються,
 * інакше перехоплюють дотики до вікна (відкривається клавіатура поля під ним) чи закривають його.
 */
object NativeCovers {
    /** Рівні відкритих вікон; поле рівня L сховане, коли відкрите вікно рівня > L. */
    val open = androidx.compose.runtime.mutableStateListOf<Int>()

    /** Чи накрите вікном те, що лежить на рівні [layer]. */
    fun covers(layer: Int): Boolean = open.any { it > layer }
}

/** Рівень вікна, в якому лежить поле: 0 — сам екран. */
val LocalNativeLayer = androidx.compose.runtime.staticCompositionLocalOf { 0 }

/** Обгортка вікна (діалог, аркуш): поки воно відкрите, справжні поля й камера під ним сховані, а в ньому — працюють. */
@androidx.compose.runtime.Composable
fun NativeCover(content: @androidx.compose.runtime.Composable () -> Unit) {
    val level = LocalNativeLayer.current + 1
    androidx.compose.runtime.DisposableEffect(level) {
        NativeCovers.open.add(level)
        onDispose { NativeCovers.open.remove(level) }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalNativeLayer provides level, content = content)
}

/**
 * Ключі входу (passkey, Face ID) — лише веб-застосунок: домен сторінки; null — платформа без них
 * (Android і iOS-застосунок прив'язуються інакше).
 */
expect fun passkeyHost(): String?

/** `navigator.credentials.create` (Face ID): усе — base64url. Скасування — [ua.chudo.shared.data.PasskeyCancelled]. */
expect suspend fun passkeyCreate(rpId: String, userId: String, name: String, challenge: String): ua.chudo.shared.data.PasskeyCreated

/** `navigator.credentials.get` (Face ID) для ключа [credentialId]. */
expect suspend fun passkeyGet(rpId: String, credentialId: String, challenge: String): ua.chudo.shared.data.PasskeyAsserted

/**
 * Сторінка відкрита в браузері (не з іконки на екрані «Додому»): на вході й в анкеті — банер
 * «iPhone: відкрили з месенджера?». У застосунках Android та iOS — false.
 */
expect val installHintAvailable: Boolean

/** Підказка «Відкрити в Safari» → «На екран „Додому“» (install-hint.js); поза браузером нічого не робить. */
expect fun showInstallHint()
