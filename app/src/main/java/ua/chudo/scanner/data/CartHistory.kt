package ua.chudo.scanner.data

import java.util.Calendar

/** Товар в історії кошика: що й коли додавали (рядок кошика без кількості й стану пошуку). */
data class CartHistoryItem(val line: CartLine, val at: Long)

/**
 * «Історія» кошика: усі товари, які додавали в кошик, — навіть прибрані чи після «Очистити»,
 * щоб переглянути й повернути в кошик. Новіші вгорі; той самий товар — один рядок (час оновлюється).
 */
object CartHistory {
    /** Скільки товарів пам'ятаємо. */
    const val MAX = 200

    /** Скільки днів пам'ятаємо. */
    const val DAYS = 14

    /** Додали товар (уже знайдений): нагору; той самий ключ — замінюємо; старше [DAYS] днів і понад [MAX] — забуваємо. */
    fun record(items: List<CartHistoryItem>, line: CartLine, now: Long): List<CartHistoryItem> {
        if (line.loading || line.failed) return items
        val entry = CartHistoryItem(line.copy(qty = 1, loading = false, failed = false), now)
        val keep = now - DAYS * DAY_MS
        return (listOf(entry) + items.filter { it.line.barcode != line.barcode && it.at >= keep }).take(MAX)
    }

    /** Заголовок групи: «Сьогодні», «Учора» або «04.12». */
    fun dayTitle(at: Long, now: Long): String {
        val day = Calendar.getInstance().apply { timeInMillis = at }
        val today = Calendar.getInstance().apply { timeInMillis = now }
        fun same(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        if (same(day, today)) return "Сьогодні"
        if (same(day, today.apply { add(Calendar.DAY_OF_YEAR, -1) })) return "Учора"
        return "%02d.%02d".format(day.get(Calendar.DAY_OF_MONTH), day.get(Calendar.MONTH) + 1)
    }

    /** Час у рядку: «19:50». */
    fun time(at: Long): String = Calendar.getInstance().apply { timeInMillis = at }
        .let { "%02d:%02d".format(it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE)) }

    /** Групи за днями в порядку списку. */
    fun byDay(items: List<CartHistoryItem>, now: Long): List<Pair<String, List<CartHistoryItem>>> =
        items.groupBy { dayTitle(it.at, now) }.toList()

    private const val DAY_MS = 24L * 60 * 60 * 1000
}
