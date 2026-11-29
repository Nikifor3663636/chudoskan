package ua.chudo.shared.print

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/** Дані цінника — як на Android. Ціни — рядком як на ціннику («129,90»), щоб їх можна було правити вручну. */
data class PriceTag(
    val name: String,
    val price: String,
    val oldPrice: String,
    val article: String,
    val barcode: String,
    val brand: String = "",
    /** Код 1С (BOC307585). */
    val code: String = "",
)

/** Вид принтера: етикетки 40×24 (Godex) або аркуш A4 (Brother). [wire] — поле `kind` у реєстрі. */
enum class LabelKind(val wire: String, val title: String) {
    STICKY("label_40x24", "Липкі етикетки"),
    PLAIN("a4", "Звичайні цінники A4"),
    ;

    companion object {
        fun ofWire(s: String?): LabelKind? = entries.firstOrNull { it.wire == s }
    }
}

open class PrintException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** 129.0 → «129», 129.9 → «129,90» — як на Android. */
fun formatPrice(v: Double): String {
    if (v == floor(v)) return v.toLong().toString()
    val k = abs((v * 100).roundToLong())
    val sign = if (v < 0) "-" else ""
    return "$sign${k / 100},${(k % 100).toString().padStart(2, '0')}"
}

/** Одна сторінка завдання: готова 1-бітна картинка й кількість копій. */
data class PrintPage(val image: MonoImage, val copies: Int = 1)

/** Завдання на друк: картинки вже намальовані, мова лише пакує їх у команди. */
data class PrintJob(val pages: List<PrintPage>)
