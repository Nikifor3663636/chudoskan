package ua.chudo.shared

import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.launch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.http.takeFrom
import kotlinx.browser.localStorage
import kotlinx.browser.window

private val temporaryStorage = mutableMapOf<String, String?>()

actual class KeyValueStore actual constructor() {
    actual fun get(key: String): String? =
        if (temporaryStorage.containsKey(key)) temporaryStorage[key]
        else runCatching { localStorage.getItem(key) }.getOrNull()
    actual fun put(key: String, value: String?) {
        val saved = runCatching {
            if (value == null) localStorage.removeItem(key) else localStorage.setItem(key, value)
        }
        if (saved.isSuccess) temporaryStorage.remove(key) else temporaryStorage[key] = value
    }
}

/** Сайт сети и UPCitemdb не отдают CORS — в браузере эти запросы идут через посредника (proxy/). */
private val PROXIED = setOf("chudo-ostriv.com.ua", "api.upcitemdb.com")

/** База Supabase: лише туди йде заголовок сеансу пристрою. */
private const val SUPABASE_HOST = "wbboztsxzuxfocdqjyzk.supabase.co"

@JsName("cw_proxyBase")
private external fun proxyBase(): String

actual fun createHttpClient(): HttpClient = HttpClient(Js).also { client ->
    client.plugin(HttpSend).intercept { request ->
        val host = request.url.host
        val proxy = proxyBase()
        if (host in PROXIED && proxy.isNotEmpty()) {
            val target = request.url.buildString().substringAfter("://")
            // takeFrom дописує параметри до наявних — без очищення запит ішов як ?upc=1&upc=1, ?query=…&query=….
            request.url.parameters.clear()
            request.url.takeFrom("$proxy/$target")
        }
        // Сеанс пристрою (Face ID) — лише до нашої бази, як X-Device-Session на Android.
        val session = ua.chudo.shared.data.DeviceSession.id
        if (session != null && host == SUPABASE_HOST) request.headers["X-Device-Session"] = session
        try {
            execute(request)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            throw e
        } catch (e: Throwable) {
            // fetch без мережі кидає JS Error («Fail to fetch»), а не Exception — інакше його ніхто не зловить.
            throw ua.chudo.shared.data.NetworkException(e.message ?: "Немає мережі", e)
        }
    }
}

actual fun openUrl(url: String) {
    window.open(url, "_blank", "noopener")
}

/** Меню «Поділитися» браузера; де його немає — посилання в буфер обміну. */
@JsName("cw_browserShare")
private external fun browserShare(text: String)

actual fun shareText(text: String) = browserShare(text)

actual val platformName: String = "Web"

@JsName("cw_userAgent")
private external fun userAgent(): String

@JsName("cw_screenWidth")
private external fun screenWidth(): Int

@JsName("cw_screenHeight")
private external fun screenHeight(): Int

@JsName("cw_pixelRatio")
private external fun pixelRatio(): Double

/** Модель iPhone Safari не називає — передаємо розмір екрана, з нього оцінюємо модель. */
actual val deviceDescription: String
    get() = ua.chudo.shared.data.browserLabel(userAgent(), ua.chudo.shared.data.Screen(screenWidth(), screenHeight(), pixelRatio()))

/** В браузере iPhone нет живого распознавания штрихкодов — фото камерой + ZXing (scanner.js на странице). */
@JsName("cw_scanPhoto")
private external fun scanPhoto(onCode: (String) -> Unit, onError: (String) -> Unit)

@Composable
actual fun BarcodeScannerView(modifier: Modifier, onCode: (String) -> Unit, onUnavailable: (String) -> Unit) {
    // Живий скан камерою, як на Android; якщо браузер не дав камеру — запасний варіант «Сфотографувати штрихкод».
    var liveFailed by remember { mutableStateOf<String?>(null) }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val currentOnCode by androidx.compose.runtime.rememberUpdatedState(onCode)
    if (liveFailed == null) {
        androidx.compose.runtime.DisposableEffect(Unit) {
            ScannerCamera.zoomDriver = { liveZoom(it) }
            ScannerCamera.torchDriver = { liveTorch(it) }
            liveStart(
                { code -> currentOnCode(code) },
                { error -> liveFailed = error.ifBlank { "Камера недоступна" } },
                { json -> ScannerCamera.caps.value = parseCameraCaps(json) },
                { json -> ScannerCamera.auto.value = parseCameraAuto(json) },
            )
            onDispose {
                liveStop()
                ScannerCamera.caps.value = CameraCaps()
                ScannerCamera.auto.value = null
                ScannerCamera.zoomDriver = {}
                ScannerCamera.torchDriver = {}
            }
        }
        // Відео — окремий шар над застосунком: під відкритим вікном (NativeCover) ховаємо, інакше закриває вікно.
        val covered = NativeCovers.covers(LocalNativeLayer.current)
        val coveredNow by androidx.compose.runtime.rememberUpdatedState(covered)
        val place = remember { floatArrayOf(0f, 0f, 0f, 0f) }
        androidx.compose.runtime.SideEffect {
            if (covered) livePlace(0f, 0f, 0f, 0f) else livePlace(place[0], place[1], place[2], place[3])
        }
        androidx.compose.foundation.layout.Box(
            modifier.onGloballyPositioned { c ->
                val r = c.boundsInWindow()
                place[0] = r.left / density; place[1] = r.top / density; place[2] = r.width / density; place[3] = r.height / density
                if (!coveredNow) livePlace(place[0], place[1], place[2], place[3])
            },
        )
        return
    }
    var busy by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf("Камера недоступна (${liveFailed}). Сфотографуйте штрихкод зблизька.") }
    Column(modifier.padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        if (busy) {
            CircularProgressIndicator(color = Color.White)
        } else {
            Button(onClick = {
                busy = true
                scanPhoto(
                    onCode = { busy = false; onCode(it) },
                    onError = { busy = false; hint = if (it.isEmpty()) "Штрихкод не розпізнано — спробуйте ще раз, ближче й рівніше" else it },
                )
            }) {
                Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(28.dp))
                Text("  Сфотографувати штрихкод")
            }
        }
        Text(hint, color = Color.White, modifier = Modifier.padding(top = 16.dp))
    }
}

@JsName("cw_liveStart")
private external fun liveStart(onCode: (String) -> Unit, onError: (String) -> Unit, onCaps: (String) -> Unit, onAuto: (String) -> Unit)

@JsName("cw_liveZoom")
private external fun liveZoom(z: Float)

@JsName("cw_liveTorch")
private external fun liveTorch(on: Boolean)

/** {"maxZoom":3,"torch":true} з браузера → [CameraCaps]; щось не так — без зуму й ліхтарика. */
internal fun parseCameraCaps(json: String): CameraCaps = runCatching {
    val o = kotlinx.serialization.json.Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject
    fun v(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content
    CameraCaps(maxZoom = (v("maxZoom")?.toFloatOrNull() ?: 1f).coerceIn(1f, 10f), torch = v("torch") == "true")
}.getOrDefault(CameraCaps())

/** {"zoom":2,"torch":true} — автоматика браузера сама наблизила чи ввімкнула ліхтарик. */
internal fun parseCameraAuto(json: String): CameraAuto? = runCatching {
    val o = kotlinx.serialization.json.Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject
    fun v(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content
    CameraAuto(zoom = v("zoom")?.toFloatOrNull() ?: 1f, torch = v("torch") == "true")
}.getOrNull()

@JsName("cw_livePlace")
private external fun livePlace(x: Float, y: Float, w: Float, h: Float)

@JsName("cw_liveStop")
private external fun liveStop()

@JsName("cw_jsFormatDateTime")
private external fun jsFormatDateTime(ms: Double): String

actual fun formatDateTime(epochMs: Long): String = jsFormatDateTime(epochMs.toDouble())
@JsName("cw_jsOffsetMinutes")
private external fun jsOffsetMinutes(): Int

actual fun localOffsetMinutes(): Int = jsOffsetMinutes()

@JsName("cw_jsTodayYmd")
private external fun jsTodayYmd(): Int

actual fun todayYmd(): Int = jsTodayYmd()

@JsName("cw_jsScanSignal")
private external fun jsScanSignal(sound: Boolean, vibrate: Boolean)

/** Веб: «пік» 1,8 кГц через Web Audio; вібрація — де браузер її підтримує (Android Chrome). */
actual fun scanSignal(sound: Boolean, vibrate: Boolean) = jsScanSignal(sound, vibrate)

@JsName("cw_jsKeepAwake")
private external fun jsKeepAwake(on: Boolean)

/** Яскравість браузер не змінює, але екран не згасне, поки касир дивиться (Screen Wake Lock, Safari 16.4+). */
actual fun setMaxBrightness(on: Boolean) = jsKeepAwake(on)

/** Файли застосунку service worker віддає з кешу — для «Перевірити оновлення» спершу забуваємо їх. */
@JsName("cw_jsReloadFresh")
private external fun jsReloadFresh()

actual fun reloadApp() = jsReloadFresh()

@JsName("cw_jsOnPopState")
private external fun jsOnPopState(onPop: () -> Unit)

@JsName("cw_jsPushGuard")
private external fun jsPushGuard()

@JsName("cw_jsHistoryBack")
private external fun jsHistoryBack()

@JsName("cw_jsNow")
private external fun jsNow(): Double

@JsName("cw_jsLater")
private external fun jsLater(ms: Int, fn: () -> Unit)

/** Запис в історії браузера, який «з'їдає» «Назад», поки в застосунку є куди повертатися. */
private var guardArmed = false
private var popHandler: (() -> Unit)? = null
private var popInstalled = false
/** Коли браузер востаннє повертав назад (кнопкою чи своїм жестом) — щоб наш жест не повернув удруге. */
private var lastPopAt = 0.0

@Composable
actual fun SystemBack(depth: Int, canGoBack: () -> Boolean, onBack: () -> Unit) {
    val back by androidx.compose.runtime.rememberUpdatedState(onBack)
    val can by androidx.compose.runtime.rememberUpdatedState(canGoBack)
    androidx.compose.runtime.DisposableEffect(Unit) {
        if (!popInstalled) {
            popInstalled = true
            jsOnPopState { lastPopAt = jsNow(); popHandler?.invoke() }
        }
        val mine: () -> Unit = {
            guardArmed = false
            if (can()) {
                back()
                if (can()) { jsPushGuard(); guardArmed = true }
            }
        }
        popHandler = mine
        // Новий екран міг уже поставити свій обробник — не стираємо його.
        onDispose { if (popHandler === mine) popHandler = null }
    }
    androidx.compose.runtime.LaunchedEffect(depth) {
        if (depth > 1 && !guardArmed) { jsPushGuard(); guardArmed = true }
    }
}

@JsName("cw_jsStandalone")
private external fun jsStandalone(): Boolean

@JsName("cw_jsIos")
private external fun jsIos(): Boolean

private val standalone: Boolean = runCatching { jsStandalone() }.getOrDefault(false)
private val ios: Boolean = runCatching { jsIos() }.getOrDefault(false)

/** iPhone: на екрані «Додому» й у браузерах Telegram / Viber свого жесту немає; Android має системний. */
actual val edgeSwipeBack: Boolean = standalone || ios

/** iPhone / iPad у Safari — Face ID; Android у Chrome — відбиток пальця. */
actual val appleDevice: Boolean get() = ios

actual fun gestureBack(onBack: () -> Unit) {
    val go = { if (guardArmed) jsHistoryBack() else onBack() }
    if (standalone) return go()
    // Safari й Chrome мають свій жест від краю: якщо він уже повернув назад — удруге не повертаємо.
    // Його «Назад» приходить, коли закінчується анімація (до ~0,5 с після того, як палець відпустили).
    val since = jsNow() - 1000.0
    jsLater(600) { if (lastPopAt < since) go() }
}

@JsName("cw_jsKeyboardTargetSet")
private external fun jsKeyboardTargetSet(id: Int, x: Float, y: Float, w: Float, h: Float)

@JsName("cw_jsKeyboardTargetRemove")
private external fun jsKeyboardTargetRemove(id: Int)

private var nextKeyboardTarget = 0

/** Місце поля на екрані (CSS-пікселі відносно #app) — для keyboard.js, що відкриває клавіатуру iPhone з першого дотику. */
actual fun Modifier.keyboardTarget(): Modifier = composed {
    val id = remember { nextKeyboardTarget++ }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    androidx.compose.runtime.DisposableEffect(id) { onDispose { jsKeyboardTargetRemove(id) } }
    onGloballyPositioned { c ->
        val r = c.boundsInWindow()
        if (r.width > 0f && r.height > 0f) jsKeyboardTargetSet(id, r.left / density, r.top / density, r.width / density, r.height / density)
        else jsKeyboardTargetRemove(id)
    }
}

@JsName("cw_jsCopySet")
private external fun jsCopySet(id: Int, text: String, x: Float, y: Float, w: Float, h: Float)

@JsName("cw_jsCopyRemove")
private external fun jsCopyRemove(id: Int)

private var nextCopyTarget = 0

/** Місце кнопки «копіювати» й текст — keyboard.js копіює в буфер прямо під час дотику (iPhone інакше не дає). */
actual fun Modifier.copyOnTap(text: String): Modifier = composed {
    val id = remember { nextCopyTarget++ }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val current by androidx.compose.runtime.rememberUpdatedState(text)
    androidx.compose.runtime.DisposableEffect(id) { onDispose { jsCopyRemove(id) } }
    onGloballyPositioned { c ->
        val r = c.boundsInWindow()
        if (r.width > 0f && r.height > 0f) jsCopySet(id, current, r.left / density, r.top / density, r.width / density, r.height / density)
        else jsCopyRemove(id)
    }
}

@JsName("cw_jsPrintSet")
private external fun jsPrintSet(id: Int, x: Float, y: Float, w: Float, h: Float)

@JsName("cw_jsPrintRemove")
private external fun jsPrintRemove(id: Int)

/** Кнопка «Відкрити друк»: keyboard.js викликає window.print() прямо під час дотику (iPhone інакше не показує вікно). */
actual fun Modifier.printOnTap(armed: Boolean): Modifier = composed {
    val id = remember { nextCopyTarget++ }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val on by androidx.compose.runtime.rememberUpdatedState(armed)
    androidx.compose.runtime.DisposableEffect(id) { onDispose { jsPrintRemove(id) } }
    androidx.compose.runtime.SideEffect { if (!armed) jsPrintRemove(id) }
    onGloballyPositioned { c ->
        val r = c.boundsInWindow()
        if (on && r.width > 0f && r.height > 0f) jsPrintSet(id, r.left / density, r.top / density, r.width / density, r.height / density)
        else jsPrintRemove(id)
    }
}

// ---------- Справжні HTML-поля на iPhone (keyboard.js → chudoKeyboard.native*) ----------

@JsName("cw_jsNativeCreate")
private external fun jsNativeCreate(id: Int, onValue: (String) -> Unit, onFocus: (Boolean) -> Unit, onEnter: () -> Unit)

@JsName("cw_jsNativeSet")
private external fun jsNativeSet(id: Int, value: String, kind: Int, enabled: Boolean, hint: String, color: String, caret: String)

@JsName("cw_jsNativePlace")
private external fun jsNativePlace(id: Int, x: Float, y: Float, w: Float, h: Float)

@JsName("cw_jsNativeFont")
private external fun jsNativeFont(id: Int, px: Float, mono: Boolean)

@JsName("cw_jsNativeFocus")
private external fun jsNativeFocus(id: Int)

@JsName("cw_jsNativeRemove")
private external fun jsNativeRemove(id: Int)

@JsName("cw_jsNativeReady")
private external fun jsNativeReady(): Boolean

actual val nativeTextInputs: Boolean = ios && runCatching { jsNativeReady() }.getOrDefault(false)

private var nextNativeInput = 0

private fun androidx.compose.ui.graphics.Color.css(): String =
    "rgba(${(red * 255).toInt()},${(green * 255).toInt()},${(blue * 255).toInt()},$alpha)"

actual fun Modifier.nativeTextInput(
    value: String,
    kind: NativeInputKind,
    enabled: Boolean,
    imeAction: androidx.compose.ui.text.input.ImeAction,
    textColor: Color,
    caretColor: Color,
    onValue: (String) -> Unit,
    onFocus: (Boolean) -> Unit,
    onIme: () -> Unit,
    fontSize: Float,
    monospace: Boolean,
): Modifier = if (!nativeTextInputs) this else composed {
    val id = remember { nextNativeInput++ }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val valueCb by androidx.compose.runtime.rememberUpdatedState(onValue)
    val focusCb by androidx.compose.runtime.rememberUpdatedState(onFocus)
    val imeCb by androidx.compose.runtime.rememberUpdatedState(onIme)
    androidx.compose.runtime.DisposableEffect(id) {
        jsNativeCreate(id, { valueCb(it) }, { focusCb(it) }, { imeCb() })
        onDispose { jsNativeRemove(id) }
    }
    val hint = when (imeAction) {
        androidx.compose.ui.text.input.ImeAction.Next -> "next"
        androidx.compose.ui.text.input.ImeAction.Done -> "done"
        androidx.compose.ui.text.input.ImeAction.Go -> "go"
        androidx.compose.ui.text.input.ImeAction.Search -> "search"
        androidx.compose.ui.text.input.ImeAction.Send -> "send"
        else -> ""
    }
    // Під відкритим вікном (NativeCover) справжнє поле ховаємо: воно лежить над усім застосунком і інакше
    // перехоплює дотики до вікна. Сховане поле втрачає фокус — клавіатура закривається.
    val covered = NativeCovers.covers(LocalNativeLayer.current)
    val coveredNow by androidx.compose.runtime.rememberUpdatedState(covered)
    val place = remember { floatArrayOf(0f, 0f, 0f, 0f) }
    androidx.compose.runtime.SideEffect {
        jsNativeSet(id, value, kind.ordinal, enabled, hint, textColor.css(), caretColor.css())
        jsNativeFont(id, fontSize, monospace)
        if (covered) jsNativePlace(id, 0f, 0f, 0f, 0f) else jsNativePlace(id, place[0], place[1], place[2], place[3])
    }
    this
        .onGloballyPositioned { c ->
            val r = c.boundsInWindow()
            place[0] = r.left / density; place[1] = r.top / density; place[2] = r.width / density; place[3] = r.height / density
            if (!coveredNow) jsNativePlace(id, place[0], place[1], place[2], place[3])
        }
        // FocusRequester.requestFocus() («Далі» з поля телефону) — у справжнє поле; фокус Compose одразу відпускаємо,
        // щоб наступний запит знову спрацював.
        .onFocusChanged { s ->
            if (s.isFocused) {
                jsNativeFocus(id)
                scope.launch { focusManager.clearFocus() }
            }
        }
        .focusable()
        // Саме поле Compose фокуса не бере: інакше воно відкриє свій прихований textarea.
        .focusProperties { canFocus = false }
}

// ---------- Ключ входу (passkey): Face ID / Touch ID у Safari ----------

/** Домен сторінки, якщо браузер уміє ключі входу; інакше null. */
@JsName("cw_passkeyPageHost")
private external fun passkeyPageHost(): String

actual fun passkeyHost(): String? = passkeyPageHost().ifEmpty { null }

/** Скасування Face ID (NotAllowedError / AbortError) — «cancel», решта — текст помилки. */
@JsName("cw_jsPasskeyCreate")
private external fun jsPasskeyCreate(
    rpId: String, userId: String, name: String, challenge: String,
    onDone: (String, String) -> Unit, onError: (String) -> Unit,
)

@JsName("cw_jsPasskeyGet")
private external fun jsPasskeyGet(
    rpId: String, credentialId: String, challenge: String,
    onDone: (String, String, String) -> Unit, onError: (String) -> Unit,
)

private fun passkeyError(message: String): Exception =
    if (message == "cancel") ua.chudo.shared.data.PasskeyCancelled() else IllegalStateException("Face ID: $message")

actual suspend fun passkeyCreate(rpId: String, userId: String, name: String, challenge: String): ua.chudo.shared.data.PasskeyCreated =
    kotlinx.coroutines.suspendCancellableCoroutine { c ->
        jsPasskeyCreate(rpId, userId, name, challenge,
            { client, attestation -> if (c.isActive) c.resumeWith(Result.success(ua.chudo.shared.data.PasskeyCreated(client, attestation))) },
            { e -> if (c.isActive) c.resumeWith(Result.failure(passkeyError(e))) })
    }

actual suspend fun passkeyGet(rpId: String, credentialId: String, challenge: String): ua.chudo.shared.data.PasskeyAsserted =
    kotlinx.coroutines.suspendCancellableCoroutine { c ->
        jsPasskeyGet(rpId, credentialId, challenge,
            { client, auth, sig -> if (c.isActive) c.resumeWith(Result.success(ua.chudo.shared.data.PasskeyAsserted(client, auth, sig))) },
            { e -> if (c.isActive) c.resumeWith(Result.failure(passkeyError(e))) })
    }

@JsName("cw_jsInstallHint")
private external fun jsInstallHint()

/** Підказка «як відкрити в Safari» — лише iPhone / iPad у браузері; на Android вона ні до чого. */
actual val installHintAvailable: Boolean get() = ios && !standalone

actual fun showInstallHint() {
    runCatching { jsInstallHint() }
}
