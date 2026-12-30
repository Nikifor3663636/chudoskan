package ua.chudo.scanner.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Этап заказа на самовывоз в магазине. */
enum class OrderStage(val title: String) { NEW("Нові"), PICKING("Збираю"), DONE("Завершені") }

/** Чим закінчилося збирання — цей статус повертаємо туди, звідки прийшло замовлення. */
enum class OrderResult(val title: String) { FULL("Зібрано"), PARTIAL("Зібрано частково"), REFUSED("Відмова") }

/** Готові причини відмови; ще одна — «Інше» зі своїм текстом. */
val REFUSE_REASONS = listOf("Немає в наявності", "Товар пошкоджений", "Покупець передумав")

/** Строка заказа: сколько нужно, сколько уже собрали сканером, сколько есть в магазине (`null` — не знаем). */
data class OrderLine(val barcode: String, val name: String, val qty: Int, val picked: Int = 0, val inStock: Int? = null, /** Чому не зібрано — лише для завершених частково. */ val reason: String = "", val article: String = "", val code: String = "") {
    val done: Boolean get() = picked >= qty
    /** Скільки ще не зібрано. */
    val left: Int get() = (qty - picked).coerceAtLeast(0)
}

/** Интернет-заказ на самовывоз. */
data class PickupOrder(
    val number: String,
    val customer: String,
    /** Время оформления «18:05». */
    val createdAt: String,
    val total: Double,
    /** `null` — 1С не повідомила. */
    val paid: Boolean?,
    val lines: List<OrderLine>,
    val stage: OrderStage = OrderStage.NEW,
    /** Лише для завершених. */
    val result: OrderResult? = null,
    /** Причина відмови. */
    val reason: String = "",
    val comment: String = "",
    /** Склад у 1С «ЧО 62 Одеса (ТРЦ Острів)» і адреса; порожньо — сервер їх ще не надсилає. */
    val store: String = "",
    val address: String = "",
    /** Лише в історії: коли 1С закрила замовлення; порожньо — зникло зі списку без закриття. */
    val closedAt: String = "",
) {
    val items: Int get() = lines.sumOf { it.qty }
    val picked: Int get() = lines.sumOf { minOf(it.picked, it.qty) }
    val allPicked: Boolean get() = lines.all { it.done }
    /** Чого не зібрали. */
    val unpicked: List<OrderLine> get() = lines.filterNot { it.done }

    /** Позиций, которых нет в магазине. */
    val missing: Int get() = lines.count { it.inStock == 0 }
}

/** Откуда приходят заказы. Сейчас — только демо; настоящий источник (сайт / 1С) подключается сюда. */
interface OrdersSource {
    /** Демо-данные: экран честно об этом пишет. */
    val demo: Boolean
    fun load(shopId: String): List<PickupOrder>
}

/** Примеры заказов для показа экрана, пока источник заказов не подключён. */
object DemoOrders : OrdersSource {
    override val demo = true
    override fun load(shopId: String) = listOf(
        PickupOrder(
            "100045871", "Олена К.", "18:05", 1298.0, paid = true,
            lines = listOf(
                OrderLine("5702016911114", "LEGO Duplo Потяг із цифрами", 1, inStock = 4),
                OrderLine("2000999159305", "Crayola, набір для творчості «Gabby's Dollhouse»", 2, inStock = 6),
                OrderLine("6903317562084", "Crackin Eggs, м'яка іграшка у яйці", 2, inStock = 12),
            ),
        ),
        PickupOrder(
            "100045902", "Андрій П.", "18:31", 629.0, paid = false,
            lines = listOf(OrderLine("5702016911114", "LEGO Duplo Потяг із цифрами", 1, inStock = 4)),
        ),
        PickupOrder(
            "100045917", "Ірина С.", "18:40", 2147.0, paid = true,
            lines = listOf(
                OrderLine("2000999159305", "Crayola, набір для творчості", 1, inStock = 6),
                OrderLine("4823077601231", "Конструктор магнітний, 64 деталі", 1, inStock = 0),
            ),
        ),
        PickupOrder(
            "100045790", "Марія Д.", "17:52", 3460.0, paid = true, stage = OrderStage.PICKING,
            lines = listOf(
                OrderLine("5702016911114", "LEGO Duplo Потяг із цифрами", 2, picked = 2, inStock = 4),
                OrderLine("6903317562084", "Crackin Eggs, м'яка іграшка у яйці", 3, picked = 1, inStock = 12),
            ),
        ),
        PickupOrder("100045755", "Олег В.", "17:20", 899.0, paid = true, stage = OrderStage.DONE, result = OrderResult.FULL,
            lines = listOf(OrderLine("2000999159305", "Crayola, набір для творчості", 1, picked = 1, inStock = 6))),
        PickupOrder("100045731", "Світлана Г.", "16:58", 459.0, paid = false, stage = OrderStage.DONE, result = OrderResult.PARTIAL,
            lines = listOf(OrderLine("6903317562084", "Crackin Eggs, м'яка іграшка у яйці", 2, picked = 1, inStock = 1, reason = "Немає в наявності"))),
    )
}

/** Звідки зараз список: ще питаємо сервер, демо, справжні замовлення з 1С або сервер не відповів. */
enum class OrdersMode { LOADING, DEMO, REAL, FAILED }

/** Відповідь `my_store_orders`: `null` — магазин ще не отримував замовлень з 1С (показуємо демо). Незрозуміла — помилка. */
fun parseStoreOrders(body: String): List<PickupOrder>? {
    val root = Json.parseToJsonElement(body)
    if (root is JsonNull) return null
    fun JsonObject.text(k: String) = this[k]?.jsonPrimitive?.contentOrNull.orEmpty()
    val seen = mutableMapOf<String, Int>()
    return root.jsonArray.map { it.jsonObject }.map { o ->
        // Однаковий номер у двох замовлень — обидва мають бути у списку, тож другому додаємо «(2)».
        val number = o.text("number"); val n = (seen[number] ?: 0) + 1; seen[number] = n
        PickupOrder(
            number = if (n == 1) number else "$number ($n)", customer = "", createdAt = o.text("created"),
            total = (o["total_kop"]?.jsonPrimitive?.longOrNull ?: 0L) / 100.0, paid = o["paid"]?.jsonPrimitive?.booleanOrNull,
            comment = o.text("comment"), store = o.text("store"), address = o.text("address"), closedAt = o.text("closed"),
            lines = o["lines"]!!.jsonArray.map { it.jsonObject }.map { l ->
                OrderLine(l.text("barcode"), l.text("name"), l["qty"]!!.jsonPrimitive.int, inStock = l["in_stock"]?.jsonPrimitive?.intOrNull, article = l.text("article"), code = l.text("code"))
            },
        )
    }
}

/** Результат сканирования при сборке — для snackbar. */
sealed interface ScanResult {
    data class Added(val name: String, val order: PickupOrder) : ScanResult
    data class Completed(val order: PickupOrder) : ScanResult
    data object NotInOrder : ScanResult
    data object AlreadyEnough : ScanResult
    data object NothingPicking : ScanResult
}

/**
 * Заказы магазина и сборка сканером. Состояние живёт всю сессию приложения
 * (переход между вкладками его не сбрасывает).
 */
class OrdersRepository(
    private val source: OrdersSource = DemoOrders,
    /** Функція бази від імені співробітника; `null` — лише [source]. */
    private val rpc: (suspend (String, JsonObject) -> String)? = null,
) {
    private val _mode = MutableStateFlow(OrdersMode.LOADING)
    val mode: StateFlow<OrdersMode> = _mode.asStateFlow()
    val demo: Boolean get() = _mode.value == OrdersMode.DEMO && source.demo
    private val _orders = MutableStateFlow<List<PickupOrder>>(emptyList())
    val orders: StateFlow<List<PickupOrder>> = _orders.asStateFlow()
    private val _history = MutableStateFlow<List<PickupOrder>?>(null)
    /** Замовлення, яких уже немає у списку, — від останніх; `null` — ще не завантажено. */
    val history: StateFlow<List<PickupOrder>?> = _history.asStateFlow()
    private val _historyFailed = MutableStateFlow(false)
    val historyFailed: StateFlow<Boolean> = _historyFailed.asStateFlow()
    private var loadedFor: String? = null
    /** Останнє відкрите замовлення: 1С закрила його, поки картку читають, — картка лишається. */
    private var lastOpened: PickupOrder? = null
    private val _activeNumber = MutableStateFlow<String?>(null)
    val activeNumber = _activeNumber.asStateFlow()

    @Synchronized
    fun load(shopId: String) {
        if (loadedFor == shopId) return
        val incoming = if (rpc == null) source.load(shopId) else emptyList()
        loadedFor = shopId
        lastOpened = null
        _history.value = null
        _historyFailed.value = false
        _mode.value = if (rpc == null) OrdersMode.DEMO else OrdersMode.LOADING
        _orders.value = incoming
        _activeNumber.value = _orders.value.filter { it.stage == OrderStage.PICKING }.singleOrNull()?.number
    }

    /** Оновити з сервера. Немає зв'язку — лишаємо, що було; демо — лише коли сервер сказав, що замовлень з 1С ще немає. */
    suspend fun refresh() {
        val shop = loadedFor ?: return
        val call = rpc ?: return
        try {
            val list = parseStoreOrders(call("my_store_orders", JsonObject(emptyMap())))
            apply(shop, list, if (list == null) OrdersMode.DEMO else OrdersMode.REAL)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // На сервері ще немає приймання замовлень (PostgREST: Could not find the function) — теж демо.
            if ("Could not find the function" in e.message.orEmpty()) apply(shop, null, OrdersMode.DEMO)
            else if (_mode.value == OrdersMode.LOADING) apply(shop, emptyList(), OrdersMode.FAILED)
        }
    }

    @Synchronized
    private fun apply(shop: String, list: List<PickupOrder>?, mode: OrdersMode) {
        if (loadedFor != shop) return
        // Демо вже на екрані — не скидаємо те, що в ньому встигли «зібрати».
        if (mode == OrdersMode.DEMO && _mode.value == OrdersMode.DEMO) return
        _orders.value = list ?: source.load(shop)
        _activeNumber.value = if (mode == OrdersMode.DEMO) _orders.value.filter { it.stage == OrderStage.PICKING }.singleOrNull()?.number else null
        _mode.value = mode
    }

    /** Історія з сервера. Немає зв'язку — лишаємо, що було. */
    suspend fun refreshHistory() {
        val shop = loadedFor ?: return
        val call = rpc ?: return
        try {
            val list = parseStoreOrders(call("my_store_orders_history", JsonObject(emptyMap()))).orEmpty()
            if (loadedFor == shop) { _history.value = list; _historyFailed.value = false }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (loadedFor == shop) _historyFailed.value = true
        }
    }

    /** Замовлення для відкритої картки: свіже зі списку, а якщо його вже закрито — яким бачили востаннє. */
    @Synchronized
    fun opened(number: String): PickupOrder? {
        (_orders.value.firstOrNull { it.number == number } ?: _history.value?.firstOrNull { it.number == number })?.let { lastOpened = it }
        return lastOpened?.takeIf { it.number == number }
    }

    /** Заказ, который сейчас собирают (один за раз). */
    fun current(): PickupOrder? = _orders.value.firstOrNull { it.number == _activeNumber.value && it.stage == OrderStage.PICKING }

    /** «Почати збирати»: новый → в сборку. */
    @Synchronized
    fun start(number: String) {
        val order = _orders.value.firstOrNull { it.number == number } ?: return
        if (order.stage == OrderStage.DONE) return
        if (order.stage == OrderStage.NEW) {
            _orders.update { list -> list.map { if (it.number == number) it.copy(stage = OrderStage.PICKING) else it } }
        }
        _activeNumber.value = number
    }

    /** Отсканировали товар: +1 к строке текущего заказа; всё собрано — заказ «Завершені». */
    @Synchronized
    fun scan(code: String): ScanResult {
        val order = current() ?: return ScanResult.NothingPicking
        val barcode = code.trim()
        val index = order.lines.indexOfFirst { it.barcode == barcode && !it.done }
        if (index == -1) return if (order.lines.any { it.barcode == barcode }) ScanResult.AlreadyEnough else ScanResult.NotInOrder
        val line = order.lines[index]
        val lines = order.lines.mapIndexed { at, item -> if (at == index) item.copy(picked = item.picked + 1) else item }
        val done = lines.all { it.done }
        val updated = order.copy(lines = lines, stage = if (done) OrderStage.DONE else OrderStage.PICKING, result = OrderResult.FULL.takeIf { done })
        _orders.update { list -> list.map { if (it.number == order.number) updated else it } }
        if (done) _activeNumber.value = null
        return if (done) ScanResult.Completed(updated) else ScanResult.Added(line.name, updated)
    }

    /**
     * Позначити рядок вручну (товар без штрихкоду або не читається): зібрано повністю,
     * повторне натискання знімає позначку. Усе зібрано — замовлення «Завершені».
     */
    @Synchronized
    fun togglePicked(number: String, index: Int): PickupOrder? {
        val order = _orders.value.firstOrNull { it.number == number && it.stage == OrderStage.PICKING } ?: return null
        val line = order.lines.getOrNull(index) ?: return null
        val lines = order.lines.mapIndexed { at, item -> if (at == index) item.copy(picked = if (line.done) 0 else line.qty) else item }
        val done = lines.all { it.done }
        val updated = order.copy(lines = lines, stage = if (done) OrderStage.DONE else OrderStage.PICKING, result = OrderResult.FULL.takeIf { done })
        _orders.update { list -> list.map { if (it.number == number) updated else it } }
        if (done && _activeNumber.value == number) _activeNumber.value = null
        return updated
    }

    /**
     * Завершити збирання: зібрано все — «Зібрано», лише частину — «Зібрано частково».
     * [reasons] — причина для кожного неповного рядка (за номером рядка); без неї — `null`.
     * Нічого не зібрано — теж `null`: для цього є відмова з причиною.
     */
    @Synchronized
    fun finish(number: String, reasons: Map<Int, String> = emptyMap()): PickupOrder? = close(number) { o ->
        val lines = o.lines.mapIndexed { i, l -> if (l.done) l else l.copy(reason = reasons[i].orEmpty().trim()) }
        if (o.picked == 0 || lines.any { !it.done && it.reason.isEmpty() }) null
        else o.copy(stage = OrderStage.DONE, result = if (o.allPicked) OrderResult.FULL else OrderResult.PARTIAL, lines = lines)
    }

    /** Відмова: замовлення не збираємо. Без причини — `null`. */
    @Synchronized
    fun refuse(number: String, reason: String): PickupOrder? = close(number) { o ->
        reason.trim().ifEmpty { null }?.let { o.copy(stage = OrderStage.DONE, result = OrderResult.REFUSED, reason = it) }
    }

    private fun close(number: String, change: (PickupOrder) -> PickupOrder?): PickupOrder? {
        val order = _orders.value.firstOrNull { it.number == number && it.stage == OrderStage.PICKING } ?: return null
        val updated = change(order) ?: return null
        _orders.update { list -> list.map { if (it.number == number) updated else it } }
        if (_activeNumber.value == number) _activeNumber.value = null
        return updated
    }

    /** Завершили помилково — назад у «Збираю», зібране лишається. */
    @Synchronized
    fun reopen(number: String): PickupOrder? {
        val order = _orders.value.firstOrNull { it.number == number && it.stage == OrderStage.DONE } ?: return null
        val updated = order.copy(stage = OrderStage.PICKING, result = null, reason = "", lines = order.lines.map { it.copy(reason = "") })
        _orders.update { list -> list.map { if (it.number == number) updated else it } }
        _activeNumber.value = number
        return updated
    }
}
