package ua.chudo.scanner.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import uniffi.chudo_core.BlockKind
import uniffi.chudo_core.Lang
import uniffi.chudo_core.detectBlock
import uniffi.chudo_core.graphqlUrl
import uniffi.chudo_core.storeHeader
import java.io.IOException

class HttpException(val code: Int) : IOException("HTTP $code")
class BlockedException(val kind: BlockKind) : IOException("Сайт заблокировал запрос: $kind")

/**
 * HTTP к сайту. Сначала обычный OkHttp (быстро). Если Cloudflare вернул
 * проверку браузера — повторяем тот же запрос из невидимого WebView,
 * который проходит проверку как обычный Chrome.
 */
class SiteClient(
    private val ok: OkHttpClient,
    private val web: WebViewFetcher,
    /** Відповіді сайту на пристрої: без інтернету — остання збережена. `null` — без збереження. */
    val cache: ResponseCache? = null,
    /** Повна копія каталогу сайту: без інтернету відповідає на пошук, каталог і картки по всіх товарах. */
    val catalog: SiteCatalog? = null,
) {
    @Volatile private var preferWebView = false

    private val recent = RecentAnswers()

    /** [refresh] — потягнули вниз, щоб оновити: повз пам'ять останніх хвилин. */
    suspend fun graphql(body: String, lang: Lang, refresh: Boolean = false): String {
        saved { it.key("g", lang.name, body) }?.let { return it }
        val recentKey = "${lang.name} $body"
        if (!refresh) recent.get(recentKey, System.currentTimeMillis())?.let { return it }
        val headers = mapOf(
            "Content-Type" to "application/json",
            "Accept" to "application/json",
            "Store" to storeHeader(lang),
        )
        // Без мережі — одразу копія сайту (вона свіжіша за збережені відповіді); не вміє — як було.
        if (catalog != null && !catalog.online()) catalog.answer(body)?.let { return it }
        return try {
            cached(cache?.key("g", lang.name, body)) {
                site("POST", graphqlUrl(), headers, body).also { recent.put(recentKey, it, System.currentTimeMillis()) }
            }
        } catch (e: IOException) {
            // Мережа «є», але запит не дійшов (слабкий сигнал, сайт не відповів) — теж копія.
            if (e is HttpException || e is BlockedException) throw e
            catalog?.answer(body) ?: throw e
        }
    }

    /** Усередині [SavedOnly] — лише збережена відповідь: немає її — [NotSavedException], у мережу не йдемо. */
    private suspend fun saved(key: (ResponseCache) -> String): String? {
        val only = currentCoroutineContext()[SavedOnly] ?: return null
        return cache?.let { it.fresh(key(it), only.maxAgeMs) } ?: throw NotSavedException()
    }

    private suspend fun cached(key: String?, fetch: suspend () -> String): String =
        if (cache == null || key == null) fetch() else cache.remember(key, fetch)

    /** HTML сторінки сайту (головна — заради меню каталогу). */
    suspend fun getHtml(url: String): String =
        saved { it.key("h", url) } ?: cached(cache?.key("h", url)) { site("GET", url, mapOf("Accept" to "text/html"), null) }

    suspend fun getJson(url: String): String =
        saved { it.key("j", url) } ?: cached(cache?.key("j", url)) { site("GET", url, mapOf("Accept" to "application/json", "X-Requested-With" to "XMLHttpRequest"), null) }

    /** Сторонние API (UPCitemdb) — без WebView-обхода. */
    suspend fun getExternal(url: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).header("Accept", "application/json").header("User-Agent", UA).build()
        ok.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (r.code == 429) throw BlockedException(BlockKind.RATE_LIMITED)
            if (!r.isSuccessful && r.code != 404) throw HttpException(r.code)
            text
        }
    }

    private suspend fun site(method: String, url: String, headers: Map<String, String>, body: String?): String {
        if (preferWebView) return viaWebView(method, url, headers, body)

        val (code, text) = withContext(Dispatchers.IO) {
            val rb = body?.toRequestBody(JSON)
            val req = Request.Builder().url(url).method(method, rb).apply {
                headers.forEach { (k, v) -> header(k, v) }
                header("User-Agent", UA)
                header("Accept-Language", "uk-UA,uk;q=0.9,ru;q=0.8")
            }.build()
            ok.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
        }

        return when (detectBlock(code.toUShort(), text)) {
            BlockKind.CLOUDFLARE_CHALLENGE, BlockKind.FORBIDDEN -> {
                preferWebView = true // дальше в этой сессии сразу через WebView
                viaWebView(method, url, headers, body)
            }
            BlockKind.RATE_LIMITED -> throw BlockedException(BlockKind.RATE_LIMITED)
            null -> if (code in 200..299) text else throw HttpException(code)
        }
    }

    private suspend fun viaWebView(method: String, url: String, headers: Map<String, String>, body: String?): String {
        val (code, text) = web.fetch(method, url, headers, body)
        detectBlock(code.toUShort(), text)?.let { throw BlockedException(it) }
        if (code !in 200..299) throw HttpException(code)
        return text
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
        const val UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/141.0.0.0 Mobile Safari/537.36"
    }
}
