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

/**
 * Живой сканер штрихкодов камерой (EAN-13/EAN-8/UPC/Code128).
 * [onCode] вызывается один раз на найденный код. [onUnavailable] — нет камеры или доступа.
 */
@Composable
expect fun BarcodeScannerView(modifier: Modifier, onCode: (String) -> Unit, onUnavailable: (String) -> Unit)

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

/** Жест «Назад» від лівого краю екрана — для застосунку на екрані «Додому» iPhone, де свого жесту немає. */
expect val edgeSwipeBack: Boolean

/**
 * Поле вводу, для якого на iPhone у браузері клавіатура має відкриватися з першого дотику.
 * Compose Web 1.9 передає фокус своєму полю лише в наступному кадрі, а iOS (особливо застосунок
 * на екрані «Додому») відкриває клавіатуру тільки під час самого дотику — див. wasmJsMain/resources/keyboard.js.
 * На Android і в iOS-застосунку нічого не змінює.
 */
expect fun Modifier.keyboardTarget(): Modifier
