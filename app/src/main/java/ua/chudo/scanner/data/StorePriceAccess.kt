package ua.chudo.scanner.data

/**
 * Чи бачить поточний співробітник ціну магазину. Вирішує сервер (`my_store_prices`):
 * галочка мережі в адмінці «Показувати ціну магазину співробітникам»; адмін мережі, адмін залишків і «Керівництво» — завжди.
 * Без неї картка показує лише ціну інтернет-магазину, а з копії без інтернету ціни прибираються.
 */
object StorePriceAccess {
    /** Сервер не відповів — лишається останнє відоме значення. */
    @Volatile var visible: Boolean = true
}

/** Копія без цін, якщо їх показувати не можна і вони ще лежать у файлі; інакше `null` — переписувати нічого. */
internal fun NetworkStockFile.withoutHiddenPrices(visible: Boolean): NetworkStockFile? =
    if (visible || prices.isEmpty()) null else copy(prices = emptyMap(), pricesAt = null)
