package ua.chudo.scanner.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import uniffi.chudo_core.ProductDetails
import uniffi.chudo_core.ProductSummary
import java.io.IOException
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

// Екран — одразу з того, що вже є на телефоні; сайт тим часом відповідає й оновлює показане (так само — у веб-версії).

/** Збережену картку чи список показуємо одразу, якщо їм не більше доби (меню — тижня: воно майже не змінюється). */
const val INSTANT_MS = 24 * 60 * 60 * 1000L
const val INSTANT_MENU_MS = 7 * INSTANT_MS

/**
 * Запити всередині — лише зі збережених відповідей, не старших за [maxAgeMs], без мережі ([SiteClient]):
 * та сама функція репозиторію дає і миттєвий список, і свіжий.
 */
class SavedOnly(val maxAgeMs: Long) : AbstractCoroutineContextElement(SavedOnly) {
    companion object Key : CoroutineContext.Key<SavedOnly>
}

/** Збереженої відповіді немає або вона застара. */
class NotSavedException : IOException("Збереженої відповіді немає")

/**
 * Відповіді сайту за останні хвилини: повторно відкрита картка, список чи пошук — без нового завантаження.
 * Тримаємо не довше [lifeMs] і не більше [maxChars] символів разом — найдавніші витісняємо.
 */
class RecentAnswers(private val lifeMs: Long = 3 * 60_000L, private val maxChars: Int = 4_000_000) {
    private class Answer(val body: String, val at: Long)

    private val answers = LinkedHashMap<String, Answer>()
    private var chars = 0

    @Synchronized
    fun get(key: String, now: Long): String? = answers[key]?.takeIf { now - it.at in 0..lifeMs }?.body

    @Synchronized
    fun put(key: String, body: String, now: Long) {
        drop(key)
        // Відповідь із помилкою GraphQL не тримаємо: «Повторити» має справді спитати сайт ще раз.
        if (body.length > maxChars || "\"errors\":[" in body) return
        answers[key] = Answer(body, now)
        chars += body.length
        while (chars > maxChars) drop(answers.keys.first())
    }

    private fun drop(key: String) {
        answers.remove(key)?.let { chars -= it.body.length }
    }
}

/** Товари зі списків, які показували цього запуску: назва, фото, ціна й наявність для картки — ще до відповіді сайту. */
class SeenProducts(private val limit: Int = 600) {
    private val items = LinkedHashMap<String, ProductSummary>()

    @Synchronized
    operator fun get(urlKey: String): ProductSummary? = items[urlKey]

    @Synchronized
    fun add(list: List<ProductSummary>) {
        for (p in list) {
            items.remove(p.urlKey)
            items[p.urlKey] = p
        }
        while (items.size > limit) items.remove(items.keys.first())
    }
}

/** Картка до відповіді сайту: збережена раніше ([saved]), а ціна й наявність — зі щойно показаного списку ([listed]). */
internal fun instantCard(saved: ProductDetails?, listed: ProductSummary?): ProductDetails? = when {
    listed == null -> saved
    saved != null -> saved.copy(stock = listed.stock, price = listed.price, labels = listed.labels)
    else -> ProductDetails(
        id = listed.id, article = listed.article, name = listed.name, urlKey = listed.urlKey, urlSuffix = listed.urlSuffix,
        stock = listed.stock, onlyXLeft = null, price = listed.price, images = listOfNotNull(listed.image),
        description = "", categories = emptyList(), labels = listed.labels,
    )
}

/**
 * [load] — свіже з сайту; поки він відповідає, [show] показує [saved] — те, що вже є на телефоні.
 * Сайт відповів першим — збереженого вже не показуємо; не відповів — спершу покажемо збережене, тоді помилка.
 */
suspend fun <T> instantThenFresh(saved: suspend () -> T?, show: (T) -> Unit, load: suspend () -> T): T = coroutineScope {
    val instant = launch {
        val value = try {
            saved()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (value != null) show(value)
    }
    try {
        load().also { instant.cancel() }
    } catch (e: Exception) {
        if (e !is CancellationException) instant.join()
        throw e
    }
}
