package ua.chudo.scanner.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Відповіді сайту й списків «Новинки»/«Акції» на пристрої: усе, що відкривали з інтернетом,
 * відкривається й без нього (каталог, картки, пошук, новинки). Найстаріші записи прибираємо понад [maxEntries].
 */
class ResponseCache(
    private val dir: File,
    private val maxEntries: Int = 800,
    /** Чи є мережа: немає — одразу збережене, без очікування тайм-ауту. */
    private val online: () -> Boolean = { true },
) {
    /** Ключ запису: вид ([kind] — «g» GraphQL, «h» сторінка, «j» JSON, «hl» новинки) + хеш запиту. */
    fun key(kind: String, vararg parts: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(parts.joinToString("\u0000").encodeToByteArray())
        return kind + "-" + digest.joinToString("") { "%02x".format(it) }.take(40)
    }

    private fun file(key: String) = File(dir, "$key.txt")

    suspend fun get(key: String): String? = withContext(Dispatchers.IO) {
        val f = file(key)
        if (!f.isFile) return@withContext null
        runCatching { f.readText() }.getOrNull()
    }

    /** Збережене не давніше ніж [maxAgeMs] тому (час файлу — коли збережено) — його можна показати ще до відповіді сайту. */
    suspend fun fresh(key: String, maxAgeMs: Long, now: Long = System.currentTimeMillis()): String? = withContext(Dispatchers.IO) {
        val f = file(key)
        if (!f.isFile || now - f.lastModified() !in 0..maxAgeMs) null else runCatching { f.readText() }.getOrNull()
    }

    suspend fun put(key: String, value: String) = withContext(Dispatchers.IO) {
        runCatching {
            dir.mkdirs()
            val tmp = File(dir, "$key.tmp")
            tmp.writeText(value)
            if (!tmp.renameTo(file(key))) { file(key).delete(); tmp.renameTo(file(key)) }
            trim()
        }
        Unit
    }

    /** Усі збережені відповіді виду [kind] — для пошуку без інтернету. */
    suspend fun all(kind: String): List<String> = withContext(Dispatchers.IO) {
        dir.listFiles { f -> f.name.startsWith("$kind-") && f.name.endsWith(".txt") }.orEmpty()
            .mapNotNull { runCatching { it.readText() }.getOrNull() }
    }

    private fun trim() {
        val files = dir.listFiles { f -> f.name.endsWith(".txt") }.orEmpty()
        if (files.size <= maxEntries) return
        files.sortedBy { it.lastModified() }.take(files.size - maxEntries).forEach { it.delete() }
    }

    /**
     * Спершу мережа: вдалося — зберігаємо відповідь; не вдалося (немає інтернету, сайт не відповів) —
     * остання збережена. Збереженої немає — та сама помилка. Без мережі збережене — одразу.
     */
    suspend fun remember(key: String, fetch: suspend () -> String): String {
        if (!online()) get(key)?.let { return it }
        return fetchOrSaved(key, fetch)
    }

    private suspend fun fetchOrSaved(key: String, fetch: suspend () -> String): String = try {
        fetch().also { put(key, it) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        get(key) ?: throw e
    }
}

/**
 * Товари, що вже траплялися в збережених списках (пошук, категорії, меню): усі слова запиту — в назві
 * або артикулі, точний артикул — першим. Один товар — один раз.
 */
internal fun <T> savedMatches(lists: List<List<T>>, query: String, id: (T) -> String, name: (T) -> String, article: (T) -> String?): List<T> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return emptyList()
    val words = q.split(Regex("\\s+"))
    fun key(s: String) = s.filter(Char::isLetterOrDigit).lowercase()
    val qKey = key(q)
    val seen = HashSet<String>()
    val exact = mutableListOf<T>()
    val named = mutableListOf<T>()
    for (list in lists) for (item in list) {
        if (!seen.add(id(item))) continue
        val art = article(item).orEmpty()
        when {
            qKey.isNotEmpty() && key(art) == qKey -> exact += item
            words.all { w -> name(item).lowercase().contains(w) || art.lowercase().contains(w) } -> named += item
        }
    }
    return exact + named
}
