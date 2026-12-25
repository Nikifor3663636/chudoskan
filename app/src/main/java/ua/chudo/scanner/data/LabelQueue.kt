package ua.chudo.scanner.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Товар списку цінників, як він лежить на телефоні: дані 1С і скільки цінників. */
@Serializable
data class SavedLabel(val barcode: String, val name: String = "", val code: String = "", val article: String = "", val copies: Int = 1)

/**
 * Список «Друк цінників»: один на весь застосунок (сканер, «Залишки», картка товару) і зберігається
 * на телефоні окремо для кожного співробітника й магазину — закрили застосунок, а набране лишилось.
 */
class LabelQueue(private val read: (String) -> String?, private val write: (String, String) -> Unit) {
    private val json = Json { ignoreUnknownKeys = true }
    private var owner: String? = null
    private val _items = MutableStateFlow<List<NetAvailability>>(emptyList())
    val items: StateFlow<List<NetAvailability>> = _items.asStateFlow()
    private val _copies = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** Скільки цінників кожного товару (штрихкод → кількість; немає — 1). */
    val copies: StateFlow<Map<String, Int>> = _copies.asStateFlow()

    /** Чий список: [owner] — співробітник і магазин. Інший — його власний збережений список. */
    fun attach(owner: String) {
        if (owner == this.owner) return
        this.owner = owner
        val saved = runCatching { json.decodeFromString(ListSerializer(SavedLabel.serializer()), read(owner) ?: "[]") }.getOrDefault(emptyList())
        _items.value = saved.map { NetAvailability(it.barcode, NetItem(it.name, it.code, it.article, emptyMap()), null, null, emptyList(), null, null) }
        _copies.value = saved.filter { it.copies > 1 }.associate { it.barcode to it.copies.coerceIn(1, 99) }
    }

    fun contains(barcode: String) = _items.value.any { it.barcode == barcode }
    fun count(barcode: String): Int = _copies.value[barcode] ?: 1

    fun addAll(list: List<NetAvailability>) {
        val fresh = list.distinctBy { it.barcode }.filterNot { contains(it.barcode) }
        if (fresh.isEmpty()) return
        _items.value = _items.value + fresh
        save()
    }

    /** Скан чи кнопка «До цінників»: новий товар — у кінець; уже є — ще один цінник ([addCopy]). */
    fun add(av: NetAvailability) = if (contains(av.barcode)) addCopy(av.barcode) else addAll(listOf(av))

    /** Ще один цінник товару зі списку; товар стає останнім — у сканері він угорі, видно нову кількість. */
    fun addCopy(barcode: String) {
        val item = _items.value.firstOrNull { it.barcode == barcode } ?: return
        _items.value = _items.value.filter { it.barcode != barcode } + item
        setCopies(barcode, count(barcode) + 1)
    }

    /** Кількість цінників товару: 1…99. */
    fun setCopies(barcode: String, n: Int) {
        if (!contains(barcode)) return
        _copies.value = _copies.value + (barcode to n.coerceIn(1, 99))
        save()
    }

    fun remove(codes: Set<String>) {
        _items.value = _items.value.filterNot { it.barcode in codes }
        _copies.value = _copies.value - codes
        save()
    }

    private fun save() {
        val key = owner ?: return
        val list = _items.value.map { SavedLabel(it.barcode, it.item.name, it.item.code, it.item.article, count(it.barcode)) }
        write(key, json.encodeToString(ListSerializer(SavedLabel.serializer()), list))
    }
}

/** Скільки всього цінників надрукується: товари з їхніми кількостями. */
fun labelTotal(barcodes: List<String>, copies: Map<String, Int>): Int = barcodes.sumOf { copies[it] ?: 1 }
