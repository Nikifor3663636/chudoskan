package ua.chudo.scanner.print

import kotlinx.coroutines.CancellationException

/**
 * Звідки цінник бере штрихкод, код 1С (BOC…) і артикул — однаково для липких етикеток і цінників A4.
 *
 * Порядок: залишки мережі за штрихкодом → збережені на телефоні залишки свого магазину (працює без інтернету)
 * → залишки мережі за артикулом сайту (товар відкрили з пошуку, без скану).
 * Помилка одного джерела не зупиняє пошук — пробуємо наступне.
 */
object TagSource {
    suspend fun <T> find(
        barcode: String?,
        siteArticle: String?,
        barcodeOf: (T) -> String,
        live: suspend (String) -> T?,
        offline: suspend (String) -> T?,
        byArticle: suspend (String) -> List<T>,
    ): T? {
        val bc = barcode?.filter(Char::isDigit).orEmpty()
        if (bc.isNotEmpty()) {
            attempt { live(bc) }?.let { return it }
            attempt { offline(bc) }?.let { return it }
        }
        val article = siteArticle?.trim().orEmpty()
        if (article.isEmpty()) return null
        val found = attempt { byArticle(article) }.orEmpty()
        // Кілька штрихкодів одного артикула (кольори, розміри): відсканований — першим.
        return found.firstOrNull { bc.isNotEmpty() && barcodeOf(it) == bc } ?: found.firstOrNull()
    }

    private suspend fun <R> attempt(block: suspend () -> R?): R? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
