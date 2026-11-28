package ua.chudo.scanner.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import uniffi.chudo_core.ProductSummary

/**
 * Фото товару з 1С через пошук на сайті: спершу за артикулом, далі за штрихкодом;
 * беремо лише точний збіг. Відповіді (і «фото немає») тримаємо до кінця сесії,
 * одночасно — не більше трьох запитів, щоб список не засипав сайт.
 */
class SiteImages(private val search: suspend (String) -> List<ProductSummary>) {
    private val lock = Mutex()
    private val cache = HashMap<String, String?>()
    private val gate = Semaphore(3)

    /** Уже відоме фото (для першого кадру без мерехтіння). */
    fun cached(barcode: String): String? = cache[barcode]

    suspend fun image(barcode: String, article: String): String? {
        lock.withLock { if (barcode in cache) return cache[barcode] }
        val found = try {
            gate.withPermit {
                listOf(article.trim(), barcode.trim()).filter(String::isNotEmpty).distinct().firstNotNullOfOrNull { q ->
                    exactImage(search(q))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null // мережа — спробуємо наступного разу, не запам'ятовуємо
        }
        lock.withLock { cache[barcode] = found }
        return found
    }
}

/** Фото єдиного точного збігу; кілька або жодного — `null`. */
internal fun exactImage(results: List<ProductSummary>): String? =
    results.filter { it.exactMatch }.singleOrNull()?.image?.takeIf(String::isNotBlank)
