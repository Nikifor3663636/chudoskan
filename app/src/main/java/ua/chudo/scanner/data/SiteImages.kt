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

    /** [article] — як у звіті 1С, можна з назвою фото: «42233, BOC354839.jpg». */
    suspend fun image(barcode: String, article: String): String? {
        lock.withLock { if (barcode in cache) return cache[barcode] }
        val oneC = parseOneCArticle(article)
        val found = try {
            gate.withPermit {
                listOfNotNull(oneC.article, barcode.trim(), oneC.photo?.uppercase()).filter(String::isNotEmpty).distinct().firstNotNullOfOrNull { q ->
                    val results = search(q)
                    exactImage(results) ?: photoImage(results, oneC.photo)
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

/** Артикул зі звіту 1С і назва фото товару без розширення (у нижньому регістрі). */
data class OneCArticle(val article: String, val photo: String?)

private val IMAGE_FILE = Regex("""(?i).+.(jpe?g|png|webp|gif)""")

/** «42233, BOC354839.jpg» → артикул «42233», фото «boc354839»; «, BOC329894.jpg» → без артикулу. */
fun parseOneCArticle(raw: String): OneCArticle {
    val parts = raw.split(',', ';').map(String::trim).filter(String::isNotEmpty)
    val photo = parts.firstOrNull(IMAGE_FILE::matches)?.substringBeforeLast('.')?.lowercase()
    return OneCArticle(parts.firstOrNull { !IMAGE_FILE.matches(it) }.orEmpty(), photo)
}

/** Артикул для показу й цінників — без назви файлу фото. */
fun cleanArticle(raw: String): String = parseOneCArticle(raw).article

/**
 * Фото за назвою файлу з 1С: на сайті воно лежить як `…/b/o/boc354839_1.jpg`.
 * Беремо, лише якщо такий товар серед результатів один.
 */
internal fun photoImage(results: List<ProductSummary>, photo: String?): String? {
    photo ?: return null
    return results.mapNotNull { it.image?.takeIf(String::isNotBlank) }.filter { url ->
        val file = url.substringAfterLast('/').substringBefore('?').lowercase()
        file.startsWith(photo + "_") || file.startsWith("$photo.")
    }.distinct().singleOrNull()
}

/** Фото єдиного точного збігу; кілька або жодного — `null`. */
internal fun exactImage(results: List<ProductSummary>): String? =
    results.filter { it.exactMatch }.singleOrNull()?.image?.takeIf(String::isNotBlank)
