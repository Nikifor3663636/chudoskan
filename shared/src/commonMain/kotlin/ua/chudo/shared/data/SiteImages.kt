package ua.chudo.shared.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import ua.chudo.shared.core.ProductSummary

/**
 * Фото товару з 1С через пошук на сайті: спершу за артикулом, далі за штрихкодом і назвою фото;
 * беремо лише точний збіг; немає — схожу назву ([nameImage]). Відповіді (і «фото немає») тримаємо до кінця сесії,
 * одночасно — не більше трьох запитів, щоб список не засипав сайт.
 */
class SiteImages(
    /** Фото з копії сайту на пристрої (код 1С, артикул) — миттєво й без запитів; `null` — шукаємо на сайті. */
    private val local: suspend (code: String, article: String) -> String? = { _, _ -> null },
    private val search: suspend (String) -> List<ProductSummary>,
) {
    private val lock = Mutex()
    private val cache = HashMap<String, String?>()
    private val gate = Semaphore(3)

    /** [barcode] порожній (новинки з сайту) — ключ кешу з артикулу й назви, як у [image]. */
    fun cached(barcode: String, article: String = "", name: String = ""): String? = cache[imageKey(barcode, article, name)]

    /** [article] — як у звіті 1С, можна з назвою фото: «42233, BOC354839.jpg»; [code] — код 1С (BOC…). */
    suspend fun image(barcode: String, article: String, name: String = "", code: String = "", remote: Boolean = true): String? {
        val key = imageKey(barcode, article, name)
        lock.withLock { if (key in cache) return cache[key] }
        val oneC = parseOneCArticle(article)
        // Спершу копія сайту на пристрої: за кодом 1С, назвою фото з 1С, артикулом — без запитів на сайт.
        val copied = try {
            listOf(code, oneC.photo.orEmpty()).filter(String::isNotBlank).distinct().firstNotNullOfOrNull { local(it, "") }
                ?: oneC.article.takeIf(String::isNotEmpty)?.let { local("", it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (copied != null) {
            lock.withLock { cache[key] = copied }
            return copied
        }
        if (!remote) return null // без інтернету на сайт не йдемо й «фото немає» не запам'ятовуємо
        val found = try {
            gate.withPermit {
                // Артикул, штрихкод, назва фото з 1С і коди з назви — точний збіг; далі — схожа назва на сайті.
                (listOf(oneC.article, barcode.trim(), oneC.photo?.uppercase().orEmpty()) + nameCodes(name))
                    .filter(String::isNotEmpty).distinct().firstNotNullOfOrNull { q ->
                        val results = search(q)
                        exactImage(results) ?: photoImage(results, oneC.photo) ?: sameArticleImage(results, name)
                    } ?: nameQueries(name).firstNotNullOfOrNull { q -> nameImage(search(q), name) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null // мережа — спробуємо наступного разу, не запам'ятовуємо
        }
        lock.withLock { cache[key] = found }
        return found
    }
}

/** Артикул зі звіту 1С і назва фото товару без розширення (у нижньому регістрі). */
data class OneCArticle(val article: String, val photo: String?)

// Без «(?i)» у шаблоні: у JavaScript (запасна версія для старих iPhone) такий прапорець — помилка.
private val IMAGE_FILE = Regex(""".+\.(jpe?g|png|webp|gif)""", RegexOption.IGNORE_CASE)

/** «42233, BOC354839.jpg» → артикул «42233», фото «boc354839»; «, BOC329894.jpg» → без артикулу. */
fun parseOneCArticle(raw: String): OneCArticle {
    val parts = raw.split(',', ';').map(String::trim).filter(String::isNotEmpty)
    val photo = parts.firstOrNull(IMAGE_FILE::matches)?.substringBeforeLast('.')?.lowercase()
    return OneCArticle(parts.firstOrNull { !IMAGE_FILE.matches(it) }.orEmpty(), photo)
}

/** Артикул для показу — без назви файлу фото. */
fun cleanArticle(raw: String): String = parseOneCArticle(raw).article

/** Фото за назвою файлу з 1С (`…/boc354839_1.jpg`), лише якщо такий товар серед результатів один. */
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

/** Один артикул у кількох товарів сайту (9903 — і 3D-ручка, і біговел): беремо той, чия назва збігається. */
internal fun sameArticleImage(results: List<ProductSummary>, name: String): String? =
    nameImage(results.filter { it.exactMatch }.takeIf { it.size > 1 }.orEmpty(), name)

/** Коди з назви 1С: «200471 Пазл…» → «200471» (від 5 символів, є цифра) — шукаємо їх як артикул. */
fun nameCodes(name: String): List<String> =
    name.split(' ', '\t', '\n', ' ').map { it.trim('"', '«', '»', '“', '”', '\'', '(', ')', ',', '.', ';', ':') }
        .filter { it.length >= 5 && it.any(Char::isDigit) && it.all { c -> c.isLetterOrDigit() || c == '-' } }
        .distinct().take(2)

/** Слова назви без лапок і коду на початку: «"Multi truck" вантажівка» → [Multi, truck, вантажівка]. */
private fun nameWords(name: String): List<String> =
    name.replace(Regex("[\"«»“”]"), " ").split(' ', '\t', '\n', ' ').map { it.trim(',', ';', ':', '.') }.filter(String::isNotBlank)
        .let { w -> if (w.firstOrNull()?.any(Char::isDigit) == true) w.drop(1) else w }

/** Запити на сайт за назвою: перші три, далі перші два слова (сайт шукає фразу підряд, повна назва з 1С не знаходиться). */
fun nameQueries(name: String): List<String> {
    val words = nameWords(name)
    return listOf(3, 2).filter { words.size >= it }.map { words.take(it).joinToString(" ") }
        .filter { q -> q.count(Char::isLetter) >= 6 }.distinct()
}

/** Слова з літер і цифр (без класів літер у регулярних виразах — однаково в Android і браузері). */
private fun tokens(s: String): List<String> = buildList {
    val w = StringBuilder()
    for (c in s) if (c.isLetterOrDigit()) w.append(c) else if (w.isNotEmpty()) { add(w.toString()); w.clear() }
    if (w.isNotEmpty()) add(w.toString())
}

private val STOP_WORDS = setOf("для", "укр", "рос", "англ", "шт")

/** Значущі слова назви (основа — перші 4 літери, щоб «тонка» = «тонкі»). */
internal fun nameStems(name: String): Set<String> =
    name.lowercase().let(::tokens)
        .filter { w -> w.length >= 3 && w.any(Char::isLetter) && w !in STOP_WORDS }
        .map { it.take(4) }.toSet()

private fun phrase(s: String): String = s.lowercase().let(::tokens).filter(String::isNotEmpty).joinToString(" ")

/**
 * Фото за назвою: товар сайту, у назві якого щонайменше 3/4 значущих слів з 1С (і не менше двох).
 * З рівних — де назва з 1С стоїть підряд, далі — з меншою кількістю зайвих слів, далі — вищий на сайті.
 */
internal fun nameImage(results: List<ProductSummary>, name: String): String? {
    val want = nameStems(name)
    if (want.size < 2) return null
    val exact = phrase(nameWords(name).joinToString(" "))
    class Hit(val image: String, val common: Int, val inOrder: Boolean, val extra: Int)
    return results.mapNotNull { p ->
        val image = p.image?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        val have = nameStems(p.name)
        val common = want.count { it in have }
        Hit(image, common, exact.isNotEmpty() && " ${phrase(p.name)} ".contains(" $exact "), have.size - common)
    }.filter { it.common >= 2 && it.common * 4 >= want.size * 3 }
        .maxWithOrNull(compareBy<Hit> { it.common }.thenBy { it.inOrder }.thenBy { -it.extra })?.image
}

/** Ключ кешу фото: штрихкод; без нього — артикул і назва (щоб товари без штрихкоду не ділили одне фото). */
internal fun imageKey(barcode: String, article: String, name: String): String =
    barcode.trim().ifEmpty { "art:" + article.trim() + "|" + name.trim() }
