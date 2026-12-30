package app.ruststeps

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import app.ruststeps.core.SyncClient
import app.ruststeps.core.TimeTracker
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import java.lang.ref.WeakReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/** Данные живут столько же, сколько процесс: поворот экрана и тёмная тема их не перезагружают. */
class RustSteps : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val app = MutableStateFlow<App?>(null)

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            val name = Settings.Global.getString(contentResolver, "device_name") ?: Build.MODEL
            val settings = App.settings(filesDir, name)
            val store = App.store(filesDir, settings)
            val phone = AndroidPhone(this@RustSteps, SyncClient(store, settings, scope))
            app.value = App(App.toc(), App.practice(), store, settings, TimeTracker(store), phone, scope).also(App::start)
        }
    }
}

class AndroidPhone(private val context: Application, sync: SyncClient) : Phone(sync) {
    override val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    /** Открытый экран: для сканера и вибрации. */
    var screen = WeakReference<Activity>(null)

    /** Сканер Google Play: сам показывает камеру, поэтому разрешение на неё не нужно. */
    override suspend fun scan(): String? = suspendCancellableCoroutine { wait ->
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()
        GmsBarcodeScanning.getClient(screen.get() ?: context, options).startScan()
            .addOnSuccessListener { wait.resume(it.rawValue) }
            .addOnCanceledListener { wait.resume(null) }
            // Первый раз сканер сначала скачивается, и сразу открыться ему нечем.
            .addOnFailureListener { e -> wait.resumeWithException(if (e is MlKitException && e.errorCode == MlKitException.CODE_SCANNER_UNAVAILABLE) ScannerLoading() else e) }
    }

    override fun openUrl(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    override fun signal() {
        val view = screen.get()?.window?.decorView ?: return
        view.post { view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS) }
    }

    @Composable
    override fun OnBack(enabled: Boolean, run: () -> Unit) = BackHandler(enabled, run)

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    override fun CodeInput(field: @Composable () -> Unit) = InterceptPlatformTextInput(PlainKeyboard, field)
}

/**
 * Клавиатура без автозамены и подсказок. Одного `autoCorrectEnabled = false` мало: в многострочном поле слова всё равно
 * исправляются, и `mut` превращается в `must`. Вид поля «почтовый адрес» — для клавиатур, которые не слушают
 * NO_SUGGESTIONS; раскладку при этом можно менять.
 */
@OptIn(ExperimentalComposeUiApi::class)
private val PlainKeyboard = PlatformTextInputInterceptor { request, next ->
    next.startInputMethod(
        PlatformTextInputMethodRequest { info ->
            request.createInputConnection(info).also {
                info.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            }
        },
    )
}
