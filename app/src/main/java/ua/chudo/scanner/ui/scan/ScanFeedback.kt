package ua.chudo.scanner.ui.scan

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

const val BEEP_RATE = 44_100
const val BEEP_HZ = 1_800.0
const val BEEP_MS = 130

/**
 * «Пік», як у сканера на касі: чистий тон ~1,8 кГц на повну гучність, 130 мс.
 * Краї плавні (по 8 мс), щоб не було клацання в динаміку.
 */
fun scanBeepSamples(rate: Int = BEEP_RATE, hz: Double = BEEP_HZ, ms: Int = BEEP_MS): ShortArray {
    val n = rate * ms / 1000
    val fade = rate * 8 / 1000
    return ShortArray(n) { i ->
        val edge = min(1.0, min(i, n - 1 - i) / fade.toDouble())
        (sin(2 * PI * hz * i / rate) * edge * Short.MAX_VALUE).roundToInt().toShort()
    }
}

/** Відчутна вібрація: 90 мс на максимальній силі (а не легкий «тап» клавіатури). */
const val VIBRATE_MS = 90L
const val VIBRATE_AMPLITUDE = 255

/** Звук і вібрація успішного скану. Гучність звуку — гучність сповіщень телефону. */
class ScanFeedback(context: Context) {
    private val samples = scanBeepSamples()
    private val track: AudioTrack? = runCatching {
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(BEEP_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
            .also { it.write(samples, 0, samples.size) }
    }.getOrNull()

    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)

    fun beep() {
        val t = track ?: return
        runCatching {
            if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.stop()
            t.reloadStaticData()
            t.play()
        }
    }

    fun vibrate() {
        val v = vibrator?.takeIf { it.hasVibrator() } ?: return
        val amplitude = if (v.hasAmplitudeControl()) VIBRATE_AMPLITUDE else VibrationEffect.DEFAULT_AMPLITUDE
        runCatching { v.vibrate(VibrationEffect.createOneShot(VIBRATE_MS, amplitude)) }
    }

    fun release() {
        runCatching { track?.release() }
    }
}
