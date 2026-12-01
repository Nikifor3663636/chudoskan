package ua.chudo.shared.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import ua.chudo.shared.data.LookupResult

/**
 * Товар у списку, з якого відкрили картку: [urlKey] сайту або [code] (штрихкод/артикул 1С, який
 * ще треба знайти на сайті). Свайп по картці вліво/вправо — сусідній товар того самого списку (як на Android).
 */
data class ProductRef(val urlKey: String? = null, val code: String? = null)

/** Список для гортання: пошук, каталог, «Новинки», «Акції», «Недавні», залишки. */
object ProductBrowse {
    var refs: List<ProductRef> = emptyList()
        private set

    fun set(list: List<ProductRef>) { refs = list.distinct() }

    fun ofKeys(keys: List<String>) = set(keys.map { ProductRef(urlKey = it) })

    fun ofCodes(codes: List<String>) = set(codes.filter { it.isNotBlank() }.map { ProductRef(code = it) })

    /** Де в списку ця картка: за url_key або за кодом, яким її знайшли. */
    fun indexOf(urlKey: String?, codes: List<String?>): Int = refs.indexOfFirst { r ->
        (r.urlKey != null && r.urlKey == urlKey) || (r.code != null && r.code in codes)
    }

    /** Сусід зі зсувом [offset] (−1 / +1); краї — `null`. */
    fun neighbor(index: Int, offset: Int): ProductRef? = if (index < 0) null else refs.getOrNull(index + offset)
}

/** Відкрити сусіда: url_key — одразу картка; код — шукаємо на сайті, не знайшли — пошук за кодом. */
suspend fun Navigator.openNeighbor(graph: AppGraph, ref: ProductRef) {
    val key = ref.urlKey
    if (key != null) { replace(Screen.Product(key, null)); return }
    val code = ref.code ?: return
    val found = runCatching { graph.repo.lookup(code) }.getOrNull()
    if (found is LookupResult.Single) replace(Screen.Product(found.urlKey, null, code)) else replace(Screen.Results(code))
}

/** Свайп вліво — наступний, вправо — попередній (поріг 64 dp, як на Android). */
fun Modifier.swipeProducts(onPrevious: (() -> Unit)?, onNext: (() -> Unit)?): Modifier =
    if (onPrevious == null && onNext == null) this else pointerInput(onPrevious, onNext) {
        var distance = 0f
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            onDragEnd = {
                if (distance < -64.dp.toPx()) onNext?.invoke()
                if (distance > 64.dp.toPx()) onPrevious?.invoke()
            },
        ) { change, amount -> change.consume(); distance += amount }
    }

/** «Залишки»: штрихкоди списку, з якого відкрили картку залишку, — свайп до сусіднього (як на Android). */
object StockBrowse {
    var codes: List<String> = emptyList()

    fun neighbor(code: String, offset: Int): String? {
        val i = codes.indexOf(code)
        return if (i < 0) null else codes.getOrNull(i + offset)
    }
}
