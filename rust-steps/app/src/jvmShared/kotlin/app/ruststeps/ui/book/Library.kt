package app.ruststeps.ui.book

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import app.ruststeps.core.AppJson
import app.ruststeps.core.Block
import app.ruststeps.core.Lang
import app.ruststeps.core.Page
import app.ruststeps.core.Toc
import app.ruststeps.res.Res
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import org.jetbrains.compose.resources.decodeToImageBitmap

/** Страницы и рисунки книги: лежат внутри приложения, интернет не нужен. */
object Library {
    private val pages = ConcurrentHashMap<String, List<Block>>()
    private val images = ConcurrentHashMap<String, ImageBitmap>()

    /** Язык, на котором страница есть: 17-я глава пока не переведена. */
    fun langOf(page: Page, wanted: Lang) = if (page.has(wanted)) wanted else Lang.EN

    fun loaded(page: Page, lang: Lang): List<Block>? = pages["${lang.code}/${page.id}"]

    suspend fun blocks(page: Page, lang: Lang): List<Block> {
        val key = "${lang.code}/${page.id}"
        return pages[key] ?: withContext(Dispatchers.Default) {
            AppJson.decodeFromString(ListSerializer(Block.serializer()), Res.readBytes("files/book/$key.json").decodeToString())
        }.also { pages[key] = it }
    }

    @Composable
    fun image(src: String): ImageBitmap? {
        val image by produceState(images[src], src) {
            if (value == null) value = withContext(Dispatchers.Default) { Res.readBytes("files/img/$src.png").decodeToImageBitmap() }.also { images[src] = it }
        }
        return image
    }

    class Found(val page: Page, val block: Int?, val text: String, val at: IntRange)

    @Volatile private var last: Pair<String, List<Found>>? = null

    /** Итог прошлого такого же поиска: после возврата со страницы список показывается сразу и на том же месте. */
    fun found(query: String, wanted: Lang) = last?.takeIf { it.first == "$wanted/${query.trim()}" }?.second

    private fun String.fold() = replace('ё', 'е').replace('Ё', 'Е')

    /** Ищет слова по всей книге на выбранном языке; «е» и «ё» не различает. */
    suspend fun search(toc: Toc, query: String, wanted: Lang): List<Found> = withContext(Dispatchers.Default) {
        val q = query.trim().fold()
        if (q.length < 2) return@withContext emptyList()
        val titles = toc.all.filter { it.title(wanted).fold().contains(q, true) || it.en.contains(q, true) }
            .map { page -> page.title(wanted).let { t -> Found(page, null, t, t.fold().indexOf(q, ignoreCase = true).let { if (it < 0) IntRange.EMPTY else it until it + q.length }) } }
        val texts = mutableListOf<Found>()
        for (page in toc.all) {
            var here = 0
            blocks(page, langOf(page, wanted)).forEachIndexed { i, b ->
                if (here >= 3 || texts.size >= 80) return@forEachIndexed
                val text = b.plain()
                val at = text.fold().indexOf(q, ignoreCase = true)
                if (at >= 0) {
                    here++
                    val from = (at - 50).coerceAtLeast(0)
                    val cut = (if (from > 0) "…" else "") + text.substring(from, (at + q.length + 90).coerceAtMost(text.length)).replace('\n', ' ')
                    val shift = at - from + if (from > 0) 1 else 0
                    texts += Found(page, i, cut, shift until shift + q.length)
                }
            }
        }
        (titles + texts).also { last = "$wanted/${query.trim()}" to it }
    }
}
