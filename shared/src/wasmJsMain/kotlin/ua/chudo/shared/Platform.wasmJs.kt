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

actual class KeyValueStore actual constructor() {
    actual fun get(key: String): String? = runCatching { localStorage.getItem(key) }.getOrNull()
    actual fun put(key: String, value: String?) {
        runCatching { if (value == null) localStorage.removeItem(key) else localStorage.setItem(key, value) }
    }
}

/** Сайт сети и UPCitemdb не отдают CORS — в браузере эти запросы идут через посредника (proxy/). */
private val PROXIED = setOf("chudo-ostriv.com.ua", "api.upcitemdb.com")

/** База Supabase: лише туди йде заголовок сеансу пристрою. */
private const val SUPABASE_HOST = "wbboztsxzuxfocdqjyzk.supabase.co"

@JsFun("() => globalThis.CHUDO_PROXY || ''")
private external fun proxyBase(): String

actual fun createHttpClient(): HttpClient = HttpClient(Js).also { client ->
    client.plugin(HttpSend).intercept { request ->
        val host = request.url.host
        val proxy = proxyBase()
        if (host in PROXIED && proxy.isNotEmpty()) {
            val target = request.url.buildString().substringAfter("://")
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
@JsFun("(text) => { if (navigator.share) navigator.share({ text: text }).catch(() => {}); else if (navigator.clipboard) navigator.clipboard.writeText(text); }")
private external fun browserShare(text: String)

actual fun shareText(text: String) = browserShare(text)

actual val platformName: String = "Web"

@JsFun("() => String(globalThis.navigator && navigator.userAgent || '')")
private external fun userAgent(): String

@JsFun("() => (globalThis.screen && screen.width) | 0")
private external fun screenWidth(): Int

@JsFun("() => (globalThis.screen && screen.height) | 0")
private external fun screenHeight(): Int

@JsFun("() => Number(globalThis.devicePixelRatio || 1)")
private external fun pixelRatio(): Double

/** Модель iPhone Safari не називає — передаємо розмір екрана, з нього оцінюємо модель. */
actual val deviceDescription: String
    get() = ua.chudo.shared.data.browserLabel(userAgent(), ua.chudo.shared.data.Screen(screenWidth(), screenHeight(), pixelRatio()))

/** В браузере iPhone нет живого распознавания штрихкодов — фото камерой + ZXing (scanner.js на странице). */
@JsFun(
    """(onCode, onError) => globalThis.chudoScan.photo()
        .then((code) => code ? onCode(code) : onError(''))
        .catch((e) => onError(String(e && e.message || e)))""",
)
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
            )
            onDispose {
                liveStop()
                ScannerCamera.caps.value = CameraCaps()
                ScannerCamera.zoomDriver = {}
                ScannerCamera.torchDriver = {}
            }
        }
        androidx.compose.foundation.layout.Box(
            modifier.onGloballyPositioned { c ->
                val r = c.boundsInWindow()
                livePlace(r.left / density, r.top / density, r.width / density, r.height / density)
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

@JsFun("(onCode, onError, onCaps) => globalThis.chudoScan.live.start(onCode, onError, onCaps)")
private external fun liveStart(onCode: (String) -> Unit, onError: (String) -> Unit, onCaps: (String) -> Unit)

@JsFun("(z) => globalThis.chudoScan.live.setZoom(z)")
private external fun liveZoom(z: Float)

@JsFun("(on) => globalThis.chudoScan.live.setTorch(on)")
private external fun liveTorch(on: Boolean)

/** {"maxZoom":3,"torch":true} з браузера → [CameraCaps]; щось не так — без зуму й ліхтарика. */
internal fun parseCameraCaps(json: String): CameraCaps = runCatching {
    val o = kotlinx.serialization.json.Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject
    fun v(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content
    CameraCaps(maxZoom = (v("maxZoom")?.toFloatOrNull() ?: 1f).coerceIn(1f, 10f), torch = v("torch") == "true")
}.getOrDefault(CameraCaps())

@JsFun("(x, y, w, h) => globalThis.chudoScan.live.place(x, y, w, h)")
private external fun livePlace(x: Float, y: Float, w: Float, h: Float)

@JsFun("() => globalThis.chudoScan.live.stop()")
private external fun liveStop()

@JsFun(
    """(ms) => { const d = new Date(ms); const p = (n) => String(n).padStart(2, '0');
        return p(d.getDate()) + '.' + p(d.getMonth() + 1) + ' о ' + p(d.getHours()) + ':' + p(d.getMinutes()); }""",
)
private external fun jsFormatDateTime(ms: Double): String

actual fun formatDateTime(epochMs: Long): String = jsFormatDateTime(epochMs.toDouble())
@JsFun("() => -new Date().getTimezoneOffset()")
private external fun jsOffsetMinutes(): Int

actual fun localOffsetMinutes(): Int = jsOffsetMinutes()

@JsFun("() => { const d = new Date(); return d.getFullYear() * 10000 + (d.getMonth() + 1) * 100 + d.getDate(); }")
private external fun jsTodayYmd(): Int

actual fun todayYmd(): Int = jsTodayYmd()

@JsFun(
    """(sound, vibrate) => {
        if (vibrate && navigator.vibrate) { try { navigator.vibrate(90); } catch (e) {} }
        if (!sound) return;
        try {
            const Ctx = window.AudioContext || window.webkitAudioContext;
            if (!Ctx) return;
            window.__chudoAudio = window.__chudoAudio || new Ctx();
            const ctx = window.__chudoAudio;
            if (ctx.state === 'suspended') ctx.resume();
            const osc = ctx.createOscillator();
            const gain = ctx.createGain();
            osc.type = 'sine';
            osc.frequency.value = 1800;
            const t = ctx.currentTime;
            gain.gain.setValueAtTime(0, t);
            gain.gain.linearRampToValueAtTime(1, t + 0.008);
            gain.gain.setValueAtTime(1, t + 0.122);
            gain.gain.linearRampToValueAtTime(0, t + 0.13);
            osc.connect(gain).connect(ctx.destination);
            osc.start(t);
            osc.stop(t + 0.14);
        } catch (e) {}
    }""",
)
private external fun jsScanSignal(sound: Boolean, vibrate: Boolean)

/** Веб: «пік» 1,8 кГц через Web Audio; вібрація — де браузер її підтримує (Android Chrome). */
actual fun scanSignal(sound: Boolean, vibrate: Boolean) = jsScanSignal(sound, vibrate)

@JsFun(
    """(on) => {
        try {
            if (!on) { if (window.__chudoWake) window.__chudoWake.release(); window.__chudoWake = null; return; }
            if (!navigator.wakeLock) return;
            navigator.wakeLock.request('screen').then((l) => { window.__chudoWake = l; }).catch(() => {});
        } catch (e) {}
    }""",
)
private external fun jsKeepAwake(on: Boolean)

/** Яскравість браузер не змінює, але екран не згасне, поки касир дивиться (Screen Wake Lock, Safari 16.4+). */
actual fun setMaxBrightness(on: Boolean) = jsKeepAwake(on)

/** Файли застосунку service worker віддає з кешу — для «Перевірити оновлення» спершу забуваємо їх. */
@JsFun(
    """() => {
        const go = () => location.reload();
        if (!globalThis.caches) return go();
        caches.keys()
            .then((keys) => Promise.all(keys.filter((k) => k.startsWith('chudoskan-shell')).map((k) => caches.delete(k))))
            .then(go, go);
    }""",
)
private external fun jsReloadFresh()

actual fun reloadApp() = jsReloadFresh()

@JsFun("(onPop) => window.addEventListener('popstate', () => onPop())")
private external fun jsOnPopState(onPop: () -> Unit)

@JsFun("() => history.pushState({ chudo: 1 }, '')")
private external fun jsPushGuard()

@JsFun("() => history.back()")
private external fun jsHistoryBack()

@JsFun("() => Date.now()")
private external fun jsNow(): Double

@JsFun("(ms, fn) => setTimeout(() => fn(), ms)")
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

@JsFun("() => navigator.standalone === true || (!!window.matchMedia && window.matchMedia('(display-mode: standalone)').matches)")
private external fun jsStandalone(): Boolean

@JsFun("() => !!(globalThis.chudoKeyboard && globalThis.chudoKeyboard.ios)")
private external fun jsIos(): Boolean

private val standalone: Boolean = runCatching { jsStandalone() }.getOrDefault(false)
private val ios: Boolean = runCatching { jsIos() }.getOrDefault(false)

/** iPhone: на екрані «Додому» й у браузерах Telegram / Viber свого жесту немає; Android має системний. */
actual val edgeSwipeBack: Boolean = standalone || ios

actual fun gestureBack(onBack: () -> Unit) {
    val go = { if (guardArmed) jsHistoryBack() else onBack() }
    if (standalone) return go()
    // Safari й Chrome мають свій жест від краю: якщо він уже повернув назад — удруге не повертаємо.
    // Його «Назад» приходить, коли закінчується анімація (до ~0,5 с після того, як палець відпустили).
    val since = jsNow() - 1000.0
    jsLater(600) { if (lastPopAt < since) go() }
}

@JsFun("(id, x, y, w, h) => { const k = globalThis.chudoKeyboard; if (k) k.targets.set(id, [x, y, w, h]); }")
private external fun jsKeyboardTargetSet(id: Int, x: Float, y: Float, w: Float, h: Float)

@JsFun("(id) => { const k = globalThis.chudoKeyboard; if (k) k.targets.delete(id); }")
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

// ---------- Справжні HTML-поля на iPhone (keyboard.js → chudoKeyboard.native*) ----------

@JsFun("(id, onValue, onFocus, onEnter) => globalThis.chudoKeyboard.nativeCreate(id, onValue, onFocus, onEnter)")
private external fun jsNativeCreate(id: Int, onValue: (String) -> Unit, onFocus: (Boolean) -> Unit, onEnter: () -> Unit)

@JsFun("(id, value, kind, enabled, hint, color, caret) => globalThis.chudoKeyboard.nativeSet(id, value, kind, enabled, hint, color, caret)")
private external fun jsNativeSet(id: Int, value: String, kind: Int, enabled: Boolean, hint: String, color: String, caret: String)

@JsFun("(id, x, y, w, h) => globalThis.chudoKeyboard.nativePlace(id, x, y, w, h)")
private external fun jsNativePlace(id: Int, x: Float, y: Float, w: Float, h: Float)

@JsFun("(id, px, mono) => globalThis.chudoKeyboard.nativeFont(id, px, mono)")
private external fun jsNativeFont(id: Int, px: Float, mono: Boolean)

@JsFun("(id) => globalThis.chudoKeyboard.nativeFocus(id)")
private external fun jsNativeFocus(id: Int)

@JsFun("(id) => globalThis.chudoKeyboard.nativeRemove(id)")
private external fun jsNativeRemove(id: Int)

@JsFun("() => !!(globalThis.chudoKeyboard && globalThis.chudoKeyboard.nativeCreate)")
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
    androidx.compose.runtime.SideEffect {
        jsNativeSet(id, value, kind.ordinal, enabled, hint, textColor.css(), caretColor.css())
        jsNativeFont(id, fontSize, monospace)
    }
    this
        .onGloballyPositioned { c ->
            val r = c.boundsInWindow()
            jsNativePlace(id, r.left / density, r.top / density, r.width / density, r.height / density)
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
@JsFun("() => (globalThis.PublicKeyCredential && globalThis.navigator && navigator.credentials && globalThis.location) ? String(location.hostname || '') : ''")
private external fun passkeyPageHost(): String

actual fun passkeyHost(): String? = passkeyPageHost().ifEmpty { null }

/** Скасування Face ID (NotAllowedError / AbortError) — «cancel», решта — текст помилки. */
@JsFun(
    """(rpId, userId, name, challenge, onDone, onError) => {
        const b = (s) => { s = s.replace(/-/g, '+').replace(/_/g, '/'); while (s.length % 4) s += '='; return Uint8Array.from(atob(s), (c) => c.charCodeAt(0)); };
        const u = (buf) => { let s = ''; for (const x of new Uint8Array(buf)) s += String.fromCharCode(x); return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, ''); };
        navigator.credentials.create({ publicKey: {
            rp: { id: rpId, name: 'ЧудоСкан' },
            user: { id: b(userId), name: name, displayName: name },
            challenge: b(challenge),
            pubKeyCredParams: [{ type: 'public-key', alg: -7 }],
            authenticatorSelection: { authenticatorAttachment: 'platform', residentKey: 'preferred', userVerification: 'required' },
            attestation: 'none',
            timeout: 120000,
        } }).then((c) => onDone(u(c.response.clientDataJSON), u(c.response.attestationObject)))
          .catch((e) => onError(e && (e.name === 'NotAllowedError' || e.name === 'AbortError') ? 'cancel' : String(e && e.message || e)));
    }""",
)
private external fun jsPasskeyCreate(
    rpId: String, userId: String, name: String, challenge: String,
    onDone: (String, String) -> Unit, onError: (String) -> Unit,
)

@JsFun(
    """(rpId, credentialId, challenge, onDone, onError) => {
        const b = (s) => { s = s.replace(/-/g, '+').replace(/_/g, '/'); while (s.length % 4) s += '='; return Uint8Array.from(atob(s), (c) => c.charCodeAt(0)); };
        const u = (buf) => { let s = ''; for (const x of new Uint8Array(buf)) s += String.fromCharCode(x); return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, ''); };
        navigator.credentials.get({ publicKey: {
            rpId: rpId,
            challenge: b(challenge),
            allowCredentials: [{ type: 'public-key', id: b(credentialId) }],
            userVerification: 'required',
            timeout: 120000,
        } }).then((c) => onDone(u(c.response.clientDataJSON), u(c.response.authenticatorData), u(c.response.signature)))
          .catch((e) => onError(e && (e.name === 'NotAllowedError' || e.name === 'AbortError') ? 'cancel' : String(e && e.message || e)));
    }""",
)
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
