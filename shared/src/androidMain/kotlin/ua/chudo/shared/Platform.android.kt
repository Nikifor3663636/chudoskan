package ua.chudo.shared

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp

/** Android-контекст для общего кода; задаётся из Application. */
@SuppressLint("StaticFieldLeak")
object SharedAndroid {
    lateinit var context: Context
}

actual class KeyValueStore actual constructor() {
    private val sp = SharedAndroid.context.getSharedPreferences("chudo_shared", Context.MODE_PRIVATE)
    actual fun get(key: String): String? = sp.getString(key, null)
    actual fun put(key: String, value: String?) {
        sp.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
    }
}

actual fun createHttpClient(): HttpClient = HttpClient(OkHttp)

actual fun openUrl(url: String) {
    SharedAndroid.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

actual fun shareText(text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    SharedAndroid.context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

actual val platformName: String = "Android"

actual val appleDevice: Boolean = false

actual val deviceDescription: String get() = "Android · " + android.os.Build.MODEL

/** В Android-приложении свой сканер (CameraX + ML Kit); общий экран сюда пока не подключён. */
@Composable
actual fun BarcodeScannerView(modifier: Modifier, onCode: (String) -> Unit, onUnavailable: (String) -> Unit) {
    LaunchedEffect(Unit) { onUnavailable("Сканер у цій збірці недоступний") }
    Box(modifier, contentAlignment = Alignment.Center) { Text("Сканер недоступний") }
}

actual fun formatDateTime(epochMs: Long): String =
    java.text.SimpleDateFormat("dd.MM 'о' HH:mm", java.util.Locale.ROOT).format(java.util.Date(epochMs))
actual fun localOffsetMinutes(): Int = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000

actual fun todayYmd(): Int = java.time.LocalDate.now().let { it.year * 10000 + it.monthValue * 100 + it.dayOfMonth }

/** Модуль shared на Android лише для тестів — застосунок Android має власний сигнал. */
actual fun scanSignal(sound: Boolean, vibrate: Boolean) = Unit

actual fun setMaxBrightness(on: Boolean) = Unit

actual fun reloadApp() = Unit

@Composable
actual fun SystemBack(depth: Int, canGoBack: () -> Boolean, onBack: () -> Unit) = Unit

actual val edgeSwipeBack: Boolean = false

actual fun Modifier.keyboardTarget(): Modifier = this

actual fun Modifier.copyOnTap(text: String): Modifier = this

actual fun Modifier.printOnTap(armed: Boolean): Modifier = this

actual fun gestureBack(onBack: () -> Unit) = onBack()

actual val nativeTextInputs: Boolean = false

actual fun Modifier.nativeTextInput(
    value: String,
    kind: NativeInputKind,
    enabled: Boolean,
    imeAction: androidx.compose.ui.text.input.ImeAction,
    textColor: androidx.compose.ui.graphics.Color,
    caretColor: androidx.compose.ui.graphics.Color,
    onValue: (String) -> Unit,
    onFocus: (Boolean) -> Unit,
    onIme: () -> Unit,
    fontSize: Float,
    monospace: Boolean,
): Modifier = this

actual fun passkeyHost(): String? = null

actual suspend fun passkeyCreate(rpId: String, userId: String, name: String, challenge: String): ua.chudo.shared.data.PasskeyCreated =
    throw UnsupportedOperationException("passkey")

actual suspend fun passkeyGet(rpId: String, credentialId: String, challenge: String): ua.chudo.shared.data.PasskeyAsserted =
    throw UnsupportedOperationException("passkey")

actual val installHintAvailable: Boolean = false

actual fun showInstallHint() {}
