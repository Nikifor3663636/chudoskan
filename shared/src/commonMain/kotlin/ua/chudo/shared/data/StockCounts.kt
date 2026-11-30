package ua.chudo.shared.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ua.chudo.shared.auth.Employee

/**
 * Чи бачить поточний співробітник кількість у залишках. Вирішує сервер (`my_stock_counts`):
 * галочка мережі в адмінці «Показувати кількість співробітникам»; адмін мережі й адмін залишків — завжди.
 * Без кількості співробітник бачить лише «є» / «немає».
 */
object StockCounts {
    var visible by mutableStateOf(true)
}

/** Сервер не відповів (чи немає мережі) — кількість бачать лише ті, хто бачить її завжди. */
fun stockCountsFallback(e: Employee): Boolean = e.stockAdmin || e.superAdmin

/** Відповідь `rpc/my_stock_counts` («true» / «false»). */
fun parseStockCounts(body: String): Boolean? = when (body.trim()) {
    "true" -> true
    "false" -> false
    else -> null
}

/** «12 шт» / «немає»; без кількості — «є» / «немає». */
fun stockLabel(qty: Double, counts: Boolean, format: (Double) -> String): String = when {
    qty <= 0 -> "немає"
    counts -> "${format(qty)} шт"
    else -> "є"
}

/** Велика цифра в картках («12»); без кількості — «Є» / «Ні». */
fun stockBig(qty: Double, counts: Boolean, format: (Double) -> String): String = when {
    counts -> format(qty)
    qty > 0 -> "Є"
    else -> "Ні"
}
