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

/** Браузер не змінює яскравість екрана. */
actual fun setMaxBrightness(on: Boolean) = Unit

actual fun reloadApp() = window.location.reload()
