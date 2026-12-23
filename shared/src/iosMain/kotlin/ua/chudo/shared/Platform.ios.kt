package ua.chudo.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import androidx.compose.ui.window.ComposeUIViewController
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeCode128Code
import platform.AVFoundation.AVMetadataObjectTypeEAN13Code
import platform.AVFoundation.AVMetadataObjectTypeEAN8Code
import platform.AVFoundation.AVMetadataObjectTypeUPCECode
import platform.AVFoundation.AVMetadataObjectTypeITF14Code
import platform.AVFoundation.AVMetadataObjectTypeCode39Code
import platform.AVFoundation.AVMetadataObjectTypeCode93Code
import platform.AVFoundation.AVCaptureFocusModeContinuousAutoFocus
import platform.AVFoundation.AVCaptureAutoFocusRangeRestrictionNear
import platform.AVFoundation.autoFocusRangeRestriction
import platform.AVFoundation.autoFocusRangeRestrictionSupported
import platform.AVFoundation.focusMode
import platform.AVFoundation.isFocusModeSupported
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.Foundation.NSDate
import platform.Foundation.create
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.NSTimeZone
import platform.Foundation.localTimeZone
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.QuartzCore.CATransaction
import platform.QuartzCore.kCATransactionDisableActions
import platform.UIKit.UIApplication
import platform.UIKit.UIColor
import platform.UIKit.UIDevice
import platform.UIKit.UIView
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
import platform.AVFoundation.AVCaptureSessionPresetHigh
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import ua.chudo.shared.ui.App

/** Точка входа для Swift: `MainViewControllerKt.MainViewController()`. */
fun MainViewController(): UIViewController = ComposeUIViewController { App() }

actual class KeyValueStore actual constructor() {
    private val d = NSUserDefaults.standardUserDefaults
    actual fun get(key: String): String? = d.stringForKey(key)
    actual fun put(key: String, value: String?) {
        if (value == null) d.removeObjectForKey(key) else d.setObject(value, key)
    }
}

actual fun createHttpClient(): HttpClient = HttpClient(Darwin)

actual fun openUrl(url: String) {
    NSURL.URLWithString(url)?.let { UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any?>(), null) }
}

actual fun shareText(text: String) {
    val sheet = platform.UIKit.UIActivityViewController(listOf(text), null)
    UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(sheet, true, null)
}

actual val appleDevice: Boolean = true

actual val platformName: String = "iOS " + UIDevice.currentDevice.systemVersion

actual val deviceDescription: String get() = UIDevice.currentDevice.model + " · iOS " + UIDevice.currentDevice.systemVersion + " · застосунок"

/** Вид с превью камеры; слой растягиваем при каждом изменении размера. */
@OptIn(ExperimentalForeignApi::class)
private class PreviewView(val session: AVCaptureSession) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    val preview = AVCaptureVideoPreviewLayer(session = session).apply { videoGravity = AVLayerVideoGravityResizeAspectFill }

    init {
        backgroundColor = UIColor.blackColor
        layer.addSublayer(preview)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setValue(true, kCATransactionDisableActions)
        preview.setFrame(bounds)
        CATransaction.commit()
    }
}

private class CodeDelegate(private val onCode: (String) -> Unit) : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
    private var last: String? = null
    override fun captureOutput(output: AVCaptureOutput, didOutputMetadataObjects: List<*>, fromConnection: AVCaptureConnection) {
        val code = didOutputMetadataObjects.filterIsInstance<AVMetadataMachineReadableCodeObject>()
            .firstNotNullOfOrNull { it.stringValue?.trim()?.takeIf(String::isNotEmpty) } ?: return
        // Тот же код в двух кадрах подряд — защита от случайного misread (как на Android).
        if (code == last) onCode(code)
        last = code
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun BarcodeScannerView(modifier: Modifier, onCode: (String) -> Unit, onUnavailable: (String) -> Unit) {
    val session = remember { AVCaptureSession() }
    val delegate = remember { CodeDelegate { code -> onCode(code) } }
    DisposableEffect(Unit) {
        fun start() {
            val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
            val input = device?.let { AVCaptureDeviceInput.deviceInputWithDevice(it, null) as? AVCaptureDeviceInput }
            if (input == null || !session.canAddInput(input)) { onUnavailable("Камера недоступна"); return }
            session.sessionPreset = AVCaptureSessionPresetHigh
            session.addInput(input)
            // Штрихкод зазвичай близько: безперервний автофокус з обмеженням «зблизька» фокусується швидше.
            device?.takeIf { it.lockForConfiguration(null) }?.let { d ->
                if (d.isFocusModeSupported(AVCaptureFocusModeContinuousAutoFocus)) d.focusMode = AVCaptureFocusModeContinuousAutoFocus
                if (d.autoFocusRangeRestrictionSupported) d.autoFocusRangeRestriction = AVCaptureAutoFocusRangeRestrictionNear
                d.unlockForConfiguration()
            }
            val output = AVCaptureMetadataOutput()
            if (!session.canAddOutput(output)) { onUnavailable("Камера недоступна"); return }
            session.addOutput(output)
            output.setMetadataObjectsDelegate(delegate, dispatch_get_main_queue())
            output.metadataObjectTypes = listOf(
                AVMetadataObjectTypeEAN13Code, AVMetadataObjectTypeEAN8Code, AVMetadataObjectTypeUPCECode, AVMetadataObjectTypeCode128Code,
                AVMetadataObjectTypeITF14Code, AVMetadataObjectTypeCode39Code, AVMetadataObjectTypeCode93Code,
            )
            dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) { session.startRunning() }
        }
        when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
            AVAuthorizationStatusAuthorized -> start()
            AVAuthorizationStatusNotDetermined -> AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
                dispatch_async(dispatch_get_main_queue()) { if (granted) start() else onUnavailable("Дозволь доступ до камери в Налаштуваннях") }
            }
            else -> onUnavailable("Дозволь доступ до камери: Налаштування → ЧудоСкан → Камера")
        }
        onDispose { if (session.running) session.stopRunning() }
    }
    UIKitView(factory = { PreviewView(session) }, modifier = modifier)
}

actual fun formatDateTime(epochMs: Long): String = platform.Foundation.NSDateFormatter().run {
    dateFormat = "dd.MM 'о' HH:mm"
    stringFromDate(NSDate.dateWithTimeIntervalSince1970(epochMs / 1000.0))
}
actual fun localOffsetMinutes(): Int = (NSTimeZone.localTimeZone.secondsFromGMTForDate(NSDate()) / 60).toInt()

actual fun todayYmd(): Int = platform.Foundation.NSDateFormatter().run {
    dateFormat = "yyyyMMdd"
    stringFromDate(platform.Foundation.NSDate()).toInt()
}

/** Звук «пік» — той самий тон, що на Android (WAV у пам'яті), програється навіть коли телефон не в беззвучному. */
@OptIn(ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
private val beepPlayer: platform.AVFAudio.AVAudioPlayer? by lazy {
    val wav = ua.chudo.shared.ui.scanBeepWav()
    val data = wav.usePinned { pinned ->
        platform.Foundation.NSData.create(bytes = pinned.addressOf(0), length = wav.size.toULong())
    }
    platform.AVFAudio.AVAudioPlayer(data = data, error = null).apply { volume = 1.0f; prepareToPlay() }
}

@OptIn(ExperimentalForeignApi::class)
actual fun scanSignal(sound: Boolean, vibrate: Boolean) {
    if (sound) beepPlayer?.let { it.currentTime = 0.0; it.play() }
    if (vibrate) {
        // Сильна вібрація: системна (як дзвінок, коротко) + тактильний удар.
        platform.AudioToolbox.AudioServicesPlaySystemSound(platform.AudioToolbox.kSystemSoundID_Vibrate)
        platform.UIKit.UIImpactFeedbackGenerator(style = platform.UIKit.UIImpactFeedbackStyle.UIImpactFeedbackStyleHeavy).impactOccurred()
    }
}

private var brightnessBefore: Double? = null

actual fun setMaxBrightness(on: Boolean) {
    val screen = platform.UIKit.UIScreen.mainScreen
    if (on) {
        if (brightnessBefore == null) brightnessBefore = screen.brightness
        screen.brightness = 1.0
        platform.UIKit.UIApplication.sharedApplication.idleTimerDisabled = true
    } else {
        brightnessBefore?.let { screen.brightness = it }
        brightnessBefore = null
        platform.UIKit.UIApplication.sharedApplication.idleTimerDisabled = false
    }
}

actual fun reloadApp() = Unit

@androidx.compose.runtime.Composable
actual fun SystemBack(depth: Int, canGoBack: () -> Boolean, onBack: () -> Unit) = Unit

actual val edgeSwipeBack: Boolean = false

actual fun androidx.compose.ui.Modifier.keyboardTarget(): androidx.compose.ui.Modifier = this

actual fun androidx.compose.ui.Modifier.copyOnTap(text: String): androidx.compose.ui.Modifier = this

actual fun androidx.compose.ui.Modifier.printOnTap(armed: Boolean): androidx.compose.ui.Modifier = this

actual fun gestureBack(onBack: () -> Unit) = onBack()

actual val nativeTextInputs: Boolean = false

actual fun androidx.compose.ui.Modifier.nativeTextInput(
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
): androidx.compose.ui.Modifier = this

actual fun passkeyHost(): String? = null

actual suspend fun passkeyCreate(rpId: String, userId: String, name: String, challenge: String): ua.chudo.shared.data.PasskeyCreated =
    throw UnsupportedOperationException("passkey")

actual suspend fun passkeyGet(rpId: String, credentialId: String, challenge: String): ua.chudo.shared.data.PasskeyAsserted =
    throw UnsupportedOperationException("passkey")

actual val installHintAvailable: Boolean = false

actual fun showInstallHint() {}
