package ua.chudo.scanner.ui.scan

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ua.chudo.scanner.ui.theme.Mine
import ua.chudo.scanner.R
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.chudo.scanner.chudoApp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import ua.chudo.scanner.ui.common.MessageState
import java.util.concurrent.Executors

import androidx.camera.core.FocusMeteringAction
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription

/** Кнопка внизу сканера праворуч від «Ввести код»: «Пошук», «Кошик · N», «Цінники · N», «Список · N». */
class ScanAction(val title: String, @DrawableRes val icon: Int?, val light: Boolean = false, val onClick: () -> Unit)

/**
 * [continuous] — сканувати підряд (кошик): камера не закривається, кожен код віддаємо в [onBarcode];
 * [status] — що вже додано («LEGO · 2 шт»). Той самий код, поки він у кадрі, — один раз.
 * [extra] — над кнопками: картка останнього в кошику чи «Останні».
 * [field] — поле внизу («Штрихкод, артикул або назва»); [panel] — знайдене за ним, замість камери.
 */
@Composable
fun ScannerScreen(
    onBarcode: (String) -> Unit,
    onClose: () -> Unit,
    continuous: Boolean = false,
    status: String? = null,
    result: (@Composable () -> Unit)? = null,
    onManual: (() -> Unit)? = null,
    acceptingScans: Boolean = true,
    topPill: String? = null,
    extra: (@Composable () -> Unit)? = null,
    action: ScanAction? = null,
    onSettings: (() -> Unit)? = null,
    field: (@Composable () -> Unit)? = null,
    panel: (@Composable () -> Unit)? = null,
) {
    val ctx = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var askedOnce by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        askedOnce = true
    }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            CameraSystemBars()
            CameraScreen(onBarcode, onClose, continuous, status, result, onManual, acceptingScans, topPill, extra, action, onSettings, field, panel)
        } else if (askedOnce) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
                MessageState(
                    icon = Icons.Rounded.CameraAlt,
                    title = "Потрібен доступ до камери",
                    text = "Камера потрібна, щоб прочитати штрихкод. Знімки нікуди не надсилаються.",
                    primary = "Дозволити" to { launcher.launch(Manifest.permission.CAMERA) },
                    secondary = "Відкрити налаштування" to {
                        ctx.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun CameraSystemBars() {
    val window = LocalActivity.current?.window
    val view = LocalView.current
    val lightBars by rememberUpdatedState(!Mine.colors.dark)
    DisposableEffect(window, view) {
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            controller?.isAppearanceLightStatusBars = lightBars
            controller?.isAppearanceLightNavigationBars = lightBars
        }
    }
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraScreen(
    onBarcode: (String) -> Unit,
    onClose: () -> Unit,
    continuous: Boolean,
    status: String?,
    result: (@Composable () -> Unit)?,
    onManual: (() -> Unit)?,
    acceptingScans: Boolean,
    topPill: String?,
    extra: (@Composable () -> Unit)?,
    action: ScanAction?,
    onSettings: (() -> Unit)?,
    field: (@Composable () -> Unit)?,
    panel: (@Composable () -> Unit)?,
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val feedback by ctx.chudoApp.prefs.scanner.collectAsStateWithLifecycle()
    // Звук «пік» на повну гучність і відчутна вібрація (раніше — тихий тон на 45 % і легкий «тап»).
    val signal = remember { ScanFeedback(ctx) }
    DisposableEffect(signal) { onDispose { signal.release() } }
    val canScan by rememberUpdatedState(acceptingScans)
    // Режим «підряд» змінюється з перемикачем режимів — без перезапуску камери.
    val scanInRow by rememberUpdatedState(continuous)
    val onSuccessfulScan by rememberUpdatedState<(String) -> Unit> {
        if (feedback.vibrate) signal.vibrate()
        if (feedback.sound) signal.beep()
        onBarcode(it)
    }
    val previewView = remember { PreviewView(ctx).apply {
        scaleType = PreviewView.ScaleType.FILL_CENTER
        if (onManual != null) implementationMode = PreviewView.ImplementationMode.COMPATIBLE
    } }

    var camera by remember { mutableStateOf<Camera?>(null) }
    var torch by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val hasResult = result != null
    LaunchedEffect(hasResult) {
        if (!hasResult) done = false
    }
    // Зум: кнопка 1× → 2× → 3× і щипок двома пальцями; найбільший — що дозволяє камера.
    var zoom by remember { mutableStateOf(1f) }
    var maxZoom by remember { mutableStateOf(1f) }
    DisposableEffect(camera) {
        val state = camera?.cameraInfo?.zoomState
        val observer = androidx.lifecycle.Observer<androidx.camera.core.ZoomState> { maxZoom = it.maxZoomRatio; zoom = it.zoomRatio }
        state?.observe(lifecycleOwner, observer)
        onDispose { state?.removeObserver(observer) }
    }

    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8,
                    Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_CODE_128,
                )
                .build()
        )
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    var bound by remember { mutableStateOf<List<androidx.camera.core.UseCase>>(emptyList()) }

    LaunchedEffect(Unit) {
        val provider = ProcessCameraProvider.awaitInstance(ctx)
        val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
        // Один и тот же код в двух кадрах подряд — защита от случайного misread.
        var last: String? = null
        // Подряд (кошик): только что добавленный код не считаем снова, пока он не пропадёт из кадра на ~0,8 с.
        var blocked: String? = null
        var blockedSeenAt = 0L
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { a ->
                a.setAnalyzer(executor) { proxy ->
                    val media = proxy.image
                    if (media == null || done || !canScan) {
                        proxy.close(); return@setAnalyzer
                    }
                    val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                    scanner.process(image)
                        .addOnSuccessListener { codes ->
                            if (!canScan) return@addOnSuccessListener
                            val value = codes.firstNotNullOfOrNull { it.rawValue?.trim()?.takeIf(String::isNotEmpty) }
                            if (scanInRow) {
                                val now = System.currentTimeMillis()
                                if (blocked != null && value == blocked) blockedSeenAt = now
                                else if (blocked != null && now - blockedSeenAt > REPEAT_GAP_MS) blocked = null
                                if (value != null && value == last && value != blocked) {
                                    blocked = value
                                    blockedSeenAt = now
                                    onSuccessfulScan(value)
                                }
                            } else if (value != null && value == last && !done) {
                                done = true
                                onSuccessfulScan(value)
                            }
                            last = value
                        }
                        .addOnCompleteListener { proxy.close() }
                }
            }
        provider.unbindAll()
        bound = listOf(preview, analysis)
        camera = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
    }

    DisposableEffect(Unit) {
        onDispose {
            // Лише свої: unbindAll() тут вимикав камеру екрана, який уже відкрився (глюк при перемиканні режимів).
            runCatching { ProcessCameraProvider.getInstance(ctx).get().unbind(*bound.toTypedArray()) }
            scanner.close()
            executor.shutdown()
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0D0F12))) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        // Дотик — фокус у цю точку; щипок — зум. Кнопки над камерою перехоплюють свої дотики самі.
        Box(
            Modifier.fillMaxSize()
                .pointerInput(camera) {
                    detectTapGestures { p ->
                        val point = previewView.meteringPointFactory.createPoint(p.x, p.y)
                        camera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                    }
                }
                .pointerInput(camera) {
                    detectTransformGestures { _, _, change, _ ->
                        val next = (zoom * change).coerceIn(1f, maxZoom)
                        camera?.cameraControl?.setZoomRatio(next)
                    }
                },
        )
        ScannerChrome(
            hit = hasResult,
            onClose = onClose,
            torch = torch,
            onTorch = if (camera?.cameraInfo?.hasFlashUnit() == true) ({
                torch = !torch
                camera?.cameraControl?.enableTorch(torch)
            }) else null,
            zoom = zoom,
            onZoom = if (maxZoom >= 2f) ({ camera?.cameraControl?.setZoomRatio(nextZoom(zoom, maxZoom)) }) else null,
            onSettings = onSettings,
            status = status,
            result = result,
            onManual = onManual,
            topPill = topPill,
            extra = extra,
            action = action,
            field = field,
            panel = panel,
        )
    }
}

/** Наступний зум для кнопки: 1× → 2× (→ 3×, якщо камера вміє) → 1×. */
internal fun nextZoom(current: Float, max: Float): Float = when {
    current < 1.5f && max >= 2f -> 2f
    current < 2.5f && max >= 3f -> 3f
    else -> 1f
}

internal fun zoomLabel(z: Float): String = "%.1f".format(java.util.Locale.US, z).removeSuffix(".0") + "×"

@Composable
internal fun ScannerChrome(
    hit: Boolean,
    onClose: () -> Unit,
    torch: Boolean = false,
    onTorch: (() -> Unit)? = null,
    zoom: Float = 1f,
    onZoom: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    status: String? = null,
    result: (@Composable () -> Unit)? = null,
    onManual: (() -> Unit)? = null,
    topPill: String? = null,
    extra: (@Composable () -> Unit)? = null,
    action: ScanAction? = null,
    field: (@Composable () -> Unit)? = null,
    panel: (@Composable () -> Unit)? = null,
) {
    // Внизу — над клавіатурою, коли набирають у полі.
    val bottomInsets = WindowInsets.navigationBars.union(WindowInsets.ime)
    Box(Modifier.fillMaxSize()) {
        ScanOverlay(Modifier.fillMaxSize(), hit)
        // Набирають назву — знайдене замість камери; поле — те саме, внизу (не губить фокус і клавіатуру).
        if (panel != null && result == null) Column(
            Modifier.fillMaxSize().background(Color(0xFF0D0F12)).statusBarsPadding()
                .windowInsetsPadding(bottomInsets),
        ) {
            Spacer(Modifier.height(60.dp))
            Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp)) { panel() }
            // Місце під полем: 56 dp + відступ знизу 30 dp.
            Spacer(Modifier.height(86.dp))
        }
        if (!hit && extra == null && field == null) {
            Layout(content = {
                Text(
                    "Наведіть на штрихкод — скан спрацює сам",
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    color = Color.White.copy(alpha = 0.86f), fontSize = 14.sp, textAlign = TextAlign.Center,
                )
            }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
                val hint = measurables.single().measure(constraints.copy(minHeight = 0))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    hint.placeRelative(0, (constraints.maxHeight * 0.42f).toInt() + 96.dp.roundToPx())
                }
            }
        }

        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CameraButton(R.drawable.ic_redesign_x, "Закрити", onClose)
                Spacer(Modifier.weight(1f))
                if (onZoom != null) CameraTextButton(zoomLabel(zoom), "Зум ${zoomLabel(zoom)}", onZoom, active = zoom > 1.05f)
                if (onTorch != null) CameraButton(R.drawable.ic_redesign_flashlight, "Ліхтарик", onTorch, torch)
                if (onSettings != null) CameraButton(R.drawable.ic_redesign_settings, "Налаштування сканера", onSettings)
            }
            if (topPill != null && panel == null) {
                val shape = RoundedCornerShape(16.dp)
                Text(
                    topPill,
                    Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).background(CameraInk.copy(alpha = 0.72f), shape)
                        .border(1.dp, Color.White.copy(alpha = 0.14f), shape).padding(horizontal = 12.dp, vertical = 6.dp),
                    color = Color.White, fontSize = 13.sp,
                )
            }
        }

        if (result != null) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) { result() }
        } else if (onManual != null || action != null || extra != null || field != null) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(bottomInsets)
                    .padding(start = 16.dp, end = 16.dp, bottom = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Поки показано знайдене — над полем нічого, лише воно саме.
                if (panel == null) {
                    if (extra != null) Box(Modifier.fillMaxWidth().padding(bottom = 12.dp)) { extra() }
                    if (status != null) Text(
                        status, Modifier.padding(bottom = 10.dp),
                        color = Color.White, fontSize = if (field != null) 16.sp else 14.sp, maxLines = 2, textAlign = TextAlign.Center,
                    )
                    if (onManual != null || action != null) Row(Modifier.padding(bottom = if (field != null) 10.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (onManual != null) CameraAction("Ввести код", R.drawable.ic_redesign_keyboard, Modifier.weight(1f), onClick = onManual)
                        if (action != null) CameraAction(action.title, action.icon, Modifier.weight(1f), action.onClick, light = action.light)
                    }
                }
                if (field != null) Box(Modifier.fillMaxWidth()) { field() }
            }
        }
    }
}

private val CameraInk = Color(0xFF14161A)


@Composable
private fun CameraButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit, active: Boolean? = null) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(44.dp).then(if (active == null) Modifier else Modifier.semantics { selected = active }),
        shape = CircleShape,
        color = if (active == true) Color.White else CameraInk.copy(alpha = 0.6f),
        contentColor = if (active == true) Color(0xFF111111) else Color.White,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), label, Modifier.size(20.dp)) }
    }
}

@Composable
private fun CameraTextButton(text: String, label: String, onClick: () -> Unit, active: Boolean) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(44.dp).semantics { contentDescription = label; selected = active },
        shape = CircleShape,
        color = if (active) Color.White else CameraInk.copy(alpha = 0.6f),
        contentColor = if (active) Color(0xFF111111) else Color.White,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
    ) {
        Box(contentAlignment = Alignment.Center) { Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun CameraAction(
    title: String,
    @DrawableRes icon: Int?,
    modifier: Modifier,
    onClick: () -> Unit,
    light: Boolean = false,
) {
    Surface(
        onClick = onClick, modifier = modifier.height(ua.chudo.scanner.ui.theme.ButtonHeight), shape = RoundedCornerShape(50),
        color = if (light) Color.White else CameraInk.copy(alpha = 0.72f),
        contentColor = if (light) Color(0xFF111111) else Color.White,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(painterResource(icon), null, Modifier.size(20.dp))
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** Подряд: столько код должен пропасть из кадра, чтобы засчитать его снова (второй такой же товар). */
private const val REPEAT_GAP_MS = 800L

/** Затемнение, уголки и бегущая линия. */
@Composable
private fun ScanOverlay(modifier: Modifier, hit: Boolean) {
    val accent = Color(0xFFFF7500)
    val t = rememberInfiniteTransition(label = "laser")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = androidx.compose.animation.core.FastOutSlowInEasing), RepeatMode.Reverse), label = "p")

    Canvas(modifier) {
        val w = minOf(280.dp.toPx(), size.width - 32.dp.toPx()).coerceAtLeast(0f)
        val h = w * (150f / 280f)
        val left = (size.width - w) / 2
        val top = size.height * 0.42f - h / 2
        val rect = Rect(Offset(left, top), Size(w, h))
        val r = 10.dp.toPx()
        val hole = Path().apply { addRoundRect(RoundRect(rect, CornerRadius(r))) }

        clipPath(hole, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.42f)) }

        val len = 26.dp.toPx()
        val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        val corners = Path().apply {
            moveTo(rect.left, rect.top + len); lineTo(rect.left, rect.top + r)
            quadraticTo(rect.left, rect.top, rect.left + r, rect.top); lineTo(rect.left + len, rect.top)
            moveTo(rect.right - len, rect.top); lineTo(rect.right - r, rect.top)
            quadraticTo(rect.right, rect.top, rect.right, rect.top + r); lineTo(rect.right, rect.top + len)
            moveTo(rect.right, rect.bottom - len); lineTo(rect.right, rect.bottom - r)
            quadraticTo(rect.right, rect.bottom, rect.right - r, rect.bottom); lineTo(rect.right - len, rect.bottom)
            moveTo(rect.left + len, rect.bottom); lineTo(rect.left + r, rect.bottom)
            quadraticTo(rect.left, rect.bottom, rect.left, rect.bottom - r); lineTo(rect.left, rect.bottom - len)
        }
        drawPath(corners, if (hit) Color(0xFF5AD08D) else Color.White, style = stroke)

        if (!hit) {
            val y = rect.center.y + (2f * p - 1f) * minOf(52.dp.toPx(), h / 3)
            val x = rect.left + 14.dp.toPx()
            val lineWidth = (rect.width - 28.dp.toPx()).coerceAtLeast(0f)
            val glow = 6.dp.toPx()
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.25f), Color.Transparent), y - glow, y + glow),
                topLeft = Offset(x, y - glow), size = Size(lineWidth, 2 * glow),
            )
            drawLine(accent.copy(alpha = 0.9f), Offset(x, y), Offset(x + lineWidth, y), 2.dp.toPx())
        }
    }
}
