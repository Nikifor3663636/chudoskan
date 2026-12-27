package ua.chudo.shared.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import ua.chudo.shared.auth.JobTitle

/** Кошик, який продавець переслав касирам магазину («Переслати касиру»). */
data class CartHandoff(
    val id: Long,
    val fromName: String,
    /** Коли надіслано, мс від епохи. */
    val at: Long,
    val lines: List<CartLine>,
    val totalKop: Long,
    /** Я (касир) уже відкривав — на сервері, тож однаково на всіх пристроях. */
    val read: Boolean,
) {
    /** «Кошик від Вакаренко Микита». */
    val title: String get() = "Кошик від " + fromName.trim().ifBlank { "продавця" }

    /** «3 товари · 2 589 грн». */
    val detail: String get() = listOfNotNull(
        handoffGoods(Cart.units(lines)),
        totalKop.takeIf { it > 0 }?.let(Cart::money),
    ).joinToString(" · ")
}

/** «1 товар», «3 товари», «5 товарів». */
fun handoffGoods(n: Int): String = "$n " + when {
    n % 100 in 11..14 -> "товарів"
    n % 10 == 1 -> "товар"
    n % 10 in 2..4 -> "товари"
    else -> "товарів"
}

/** Рядки кошика для пересилання: лише знайдені товари, без службових позначок пристрою. */
fun handoffLines(lines: List<CartLine>): List<CartLine> =
    lines.filter { !it.loading && !it.failed }.map { it.copy(inShop = null, loading = false, failed = false) }

private val handoffJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

/** Тіло для `send_cart_to_cashier`. */
fun handoffRequest(lines: List<CartLine>): JsonObject = buildJsonObject {
    val send = handoffLines(lines)
    put("p_lines", handoffJson.encodeToJsonElement(ListSerializer(CartLine.serializer()), send))
    put("p_total_kop", Cart.total(send))
}

/** Відповідь `my_cart_handoffs`. Битий рядок пропускаємо. */
fun parseHandoffs(body: String): List<CartHandoff> = runCatching {
    handoffJson.parseToJsonElement(body).jsonArray.mapNotNull { e ->
        runCatching {
            val o = e.jsonObject
            CartHandoff(
                id = o["id"]!!.jsonPrimitive.longOrNull!!,
                fromName = o["from_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                at = parseIsoMillis(o["created_at"]?.jsonPrimitive?.contentOrNull.orEmpty()) ?: 0L,
                lines = handoffJson.decodeFromJsonElement(ListSerializer(CartLine.serializer()), o["lines"] as? JsonArray ?: JsonArray(emptyList()))
                    .map { it.copy(qty = it.qty.coerceIn(1, Cart.MAX_QTY), loading = false, failed = false) },
                totalKop = o["total_kop"]?.jsonPrimitive?.longOrNull ?: 0L,
                read = o["read"]?.jsonPrimitive?.booleanOrNull == true,
            )
        }.getOrNull()
    }
}.getOrDefault(emptyList())

/** «2026-12-04T10:15:30.123+00:00» → мс; не розібрали — `null`. */
@OptIn(kotlin.time.ExperimentalTime::class)
fun parseIsoMillis(s: String): Long? = runCatching { kotlin.time.Instant.parse(s.replace(" ", "T")).toEpochMilliseconds() }.getOrNull()

/** Колега, якому можна переслати кошик. */
data class CartColleague(val uid: String, val name: String, val job: JobTitle?)

/** Відповідь `cart_pick`: [send] — можна обрати людину, [inbox] — мені можуть надіслати кошик. */
data class CartPick(val send: Boolean, val inbox: Boolean, val people: List<CartColleague>)

/** Не розібрали або функції ще немає — `null` (працює «Переслати касиру»). */
fun parseCartPick(body: String): CartPick? = runCatching {
    val o = Json.parseToJsonElement(body).jsonObject
    CartPick(
        send = o["send"]?.jsonPrimitive?.booleanOrNull == true,
        inbox = o["inbox"]?.jsonPrimitive?.booleanOrNull == true,
        people = (o["people"] as? JsonArray).orEmpty().mapNotNull { e ->
            val p = e.jsonObject
            fun s(k: String) = p[k]?.jsonPrimitive?.contentOrNull.orEmpty()
            CartColleague(s("uid").ifEmpty { return@mapNotNull null }, s("name").trim().ifEmpty { "Без імені" }, JobTitle.of(s("job")))
        },
    )
}.getOrNull()

/**
 * Пересилання кошика касиру: надіслати, і для касира — список кошиків для нього з позначкою «прочитано» (з сервера).
 * [rpc] — виклик функції бази від імені співробітника.
 */
class CartHandoffs(private val rpc: suspend (String, JsonObject) -> String) {
    private val _list = MutableStateFlow<List<CartHandoff>>(emptyList())
    val list: StateFlow<List<CartHandoff>> = _list.asStateFlow()

    /** Є непрочитані — червона точка на дзвіночку. */
    val hasUnread: Boolean get() = _list.value.any { !it.read }

    /** Оновити з сервера; помилка (немає мережі) — лишаємо, що було. */
    suspend fun refresh() {
        try {
            _list.value = parseHandoffs(rpc("my_cart_handoffs", JsonObject(emptyMap())))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /** Надіслати кошик касирам свого магазину. Повертає, скільки касирів його побачать (0 — касирів немає). */
    suspend fun send(lines: List<CartLine>): Int =
        rpc("send_cart_to_cashier", handoffRequest(lines)).trim().toIntOrNull() ?: 0

    private val _pick = MutableStateFlow<CartPick?>(null)
    /** Кому я можу переслати кошик; `null` — ще не знаємо. */
    val pick: StateFlow<CartPick?> = _pick.asStateFlow()
    private var owner: String? = null

    /** Оновити [pick] для співробітника [uid]. Увійшов інший — кошики попереднього прибираємо одразу. */
    suspend fun loadPick(uid: String): CartPick? {
        if (owner != uid) { clear(); owner = uid }
        try {
            _pick.value = parseCartPick(rpc("cart_pick", JsonObject(emptyMap())))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        return _pick.value
    }

    /** Надіслати кошик одній людині зі свого магазину. */
    suspend fun sendTo(uid: String, lines: List<CartLine>) {
        rpc("send_cart_to", JsonObject(handoffRequest(lines) + ("p_uid" to JsonPrimitive(uid))))
    }

    /** Позначити прочитаними — одразу на екрані, і на сервері (для всіх моїх пристроїв). */
    suspend fun markRead(ids: List<Long>) {
        if (ids.isEmpty()) return
        _list.update { cur -> cur.map { if (it.id in ids) it.copy(read = true) else it } }
        try {
            rpc("read_cart_handoffs", buildJsonObject { put("p_ids", JsonArray(ids.map { JsonPrimitive(it) })) })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    fun clear() { _list.value = emptyList(); _pick.value = null; owner = null }
}
