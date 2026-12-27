package ua.chudo.scanner.data

import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Кошик, який продавець переслав касирам магазину («Переслати касиру»). Як у вебі (shared/CartHandoffs.kt). */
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
    val title: String get() = "Кошик від " + fromName.trim().ifBlank { "продавця" }

    /** «3 товари · 2 589 грн». */
    val detail: String get() = listOfNotNull(
        CartHandoffs.goods(Cart.units(lines)),
        totalKop.takeIf { it > 0 }?.let(Cart::money),
    ).joinToString(" · ")
}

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
 * Пересилання кошика касиру: надіслати, і для касира — кошики для нього з позначкою «прочитано» (з сервера).
 * Рядки — у тому самому JSON, що й у вебі (поля CartLine), тож кошик з iPhone відкривається на Android і навпаки.
 */
class CartHandoffs(private val rpc: suspend (String, JsonObject) -> String = ::supabaseRpc) {
    private val _list = MutableStateFlow<List<CartHandoff>>(emptyList())
    val list: StateFlow<List<CartHandoff>> = _list.asStateFlow()

    suspend fun refresh() {
        try {
            _list.value = parse(rpc("my_cart_handoffs", JsonObject(emptyMap())))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /** Надіслати кошик касирам свого магазину. Повертає, скільки касирів його побачать (0 — касирів немає). */
    suspend fun send(lines: List<CartLine>): Int =
        rpc("send_cart_to_cashier", request(lines)).trim().toIntOrNull() ?: 0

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
        rpc("send_cart_to", JsonObject(request(lines) + ("p_uid" to JsonPrimitive(uid))))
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

    companion object {
        /** Як часто касир перевіряє, чи не переслали йому кошик (поки відкрита головна чи «Сповіщення»). */
        const val POLL_MS = 30_000L

        internal suspend fun supabaseRpc(name: String, params: JsonObject): String =
            Supabase.client.postgrest.rpc(name, params).data

        fun goods(n: Int): String = "$n " + when {
            n % 100 in 11..14 -> "товарів"
            n % 10 == 1 -> "товар"
            n % 10 in 2..4 -> "товари"
            else -> "товарів"
        }

        /** Тіло для `send_cart_to_cashier`: лише знайдені товари, без залишку магазину продавця. */
        fun request(lines: List<CartLine>): JsonObject {
            val send = lines.filter { !it.loading && !it.failed }
            return buildJsonObject {
                put("p_lines", buildJsonArray { send.forEach { add(lineJson(it)) } })
                put("p_total_kop", Cart.total(send))
            }
        }

        fun lineJson(l: CartLine): JsonObject = buildJsonObject {
            put("barcode", l.barcode); put("name", l.name); put("article", l.article); put("code1C", l.code1C)
            l.image?.let { put("image", it) }; l.urlKey?.let { put("urlKey", it) }
            l.priceKop?.let { put("priceKop", it) }; l.regularKop?.let { put("regularKop", it) }
            put("qty", l.qty); put("ean", l.ean)
        }

        private fun lineOf(e: JsonElement): CartLine? = runCatching {
            val o = e.jsonObject
            fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull.orEmpty()
            CartLine(
                barcode = s("barcode").ifEmpty { return null }, name = s("name"), article = s("article"), code1C = s("code1C"),
                image = s("image").ifEmpty { null }, urlKey = s("urlKey").ifEmpty { null },
                priceKop = o["priceKop"]?.jsonPrimitive?.longOrNull, regularKop = o["regularKop"]?.jsonPrimitive?.longOrNull,
                qty = (o["qty"]?.jsonPrimitive?.intOrNull ?: 1).coerceIn(1, Cart.MAX_QTY), ean = s("ean"),
            )
        }.getOrNull()

        /** Відповідь `my_cart_handoffs`. Битий рядок пропускаємо. */
        fun parse(body: String): List<CartHandoff> = runCatching {
            Json.parseToJsonElement(body).jsonArray.mapNotNull { e ->
                runCatching {
                    val o = e.jsonObject
                    CartHandoff(
                        id = o["id"]!!.jsonPrimitive.longOrNull!!,
                        fromName = o["from_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        at = o["created_at"]?.jsonPrimitive?.contentOrNull
                            ?.let { runCatching { java.time.OffsetDateTime.parse(it.replace(" ", "T")).toInstant().toEpochMilli() }.getOrNull() } ?: 0L,
                        lines = (o["lines"] as? JsonArray).orEmpty().mapNotNull(::lineOf),
                        totalKop = o["total_kop"]?.jsonPrimitive?.longOrNull ?: 0L,
                        read = o["read"]?.jsonPrimitive?.booleanOrNull == true,
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }
}
