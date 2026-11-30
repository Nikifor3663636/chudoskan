package ua.chudo.shared

import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned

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
            liveStart({ code -> currentOnCode(code) }, { error -> liveFailed = error.ifBlank { "Камера недоступна" } })
            onDispose { liveStop() }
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

@JsFun("(onCode, onError) => globalThis.chudoScan.live.start(onCode, onError)")
private external fun liveStart(onCode: (String) -> Unit, onError: (String) -> Unit)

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

/** Запис в історії браузера, який «з'їдає» «Назад», поки в застосунку є куди повертатися. */
private var guardArmed = false
private var popHandler: (() -> Unit)? = null
private var popInstalled = false

@Composable
actual fun SystemBack(depth: Int, canGoBack: () -> Boolean, onBack: () -> Unit) {
    val back by androidx.compose.runtime.rememberUpdatedState(onBack)
    val can by androidx.compose.runtime.rememberUpdatedState(canGoBack)
    androidx.compose.runtime.DisposableEffect(Unit) {
        if (!popInstalled) {
            popInstalled = true
            jsOnPopState { popHandler?.invoke() }
        }
        popHandler = {
            guardArmed = false
            if (can()) {
                back()
                if (can()) { jsPushGuard(); guardArmed = true }
            }
        }
        onDispose { popHandler = null }
    }
    androidx.compose.runtime.LaunchedEffect(depth) {
        if (depth > 1 && !guardArmed) { jsPushGuard(); guardArmed = true }
    }
}

@JsFun("() => navigator.standalone === true || (!!window.matchMedia && window.matchMedia('(display-mode: standalone)').matches)")
private external fun jsStandalone(): Boolean

actual val edgeSwipeBack: Boolean = runCatching { jsStandalone() }.getOrDefault(false)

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
