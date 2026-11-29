package ua.chudo.shared.print

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import ua.chudo.shared.auth.AuthRepository

/** Godex 203 dpi — етикетка 40×24 мм, як на Android (LabelRenderer.GODEX_DPI). */
const val GODEX_DPI = 203f

/** Байти для колонки bytea у PostgREST: «\x0a1b…». */
fun byteaHex(bytes: ByteArray): String = buildString(bytes.size * 2 + 2) {
    append("\\x")
    bytes.forEach { b -> val v = b.toInt() and 0xFF; append("0123456789abcdef"[v shr 4]); append("0123456789abcdef"[v and 15]) }
}

/** Етикетки 40×24: кожен товар × [copies], EZPL з налаштуваннями принтера — як на Android. */
fun labelsEzpl(items: List<LabelItem>, copies: Int, printer: ShopPrinter, fonts: Map<TagFont, ByteArray>): ByteArray {
    val (w, h) = TagLayout.sizeDots(LabelFormat.Label40x24, GODEX_DPI)
    val pages = items.map { item ->
        val c = newTagCanvas(w, h, fonts) ?: throw PrintException("Друк етикеток на цьому пристрої недоступний")
        TagLayout.draw(c, item, LabelFormat.Label40x24, GODEX_DPI)
        PrintPage(c.toMono(), copies)
    }
    return EzplGraphic(EzplSettings(darkness = printer.density, speed = printer.speed)).render(PrintJob(pages))
}

/**
 * Етикетки 40×24 з телефона чи браузера — як на Android: завдання в `print_jobs` для ПК магазину
 * («ЧудоСкан Друк»), він друкує на Godex. Чекаємо «done» або «error» до хвилини.
 */
suspend fun printLabelsViaAgent(auth: AuthRepository, shopId: String, printer: ShopPrinter, tags: List<PriceTag>, copies: Int) {
    val items = tags.map { it.toItem() }
    requirePrices(items)
    val bytes = labelsEzpl(items, copies, printer, loadTagFonts())
    val created = auth.restInsert("print_jobs", buildJsonObject {
        put("agent_id", printer.agentId); put("printer", printer.printerName.take(200)); put("shop_id", shopId)
        put("lang", "EZPL"); put("data", byteaHex(bytes)); put("size", bytes.size)
    })
    val id = Json.parseToJsonElement(created).jsonArray.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
        ?: throw PrintException("Не вдалося передати етикетки на ПК магазину")
    var status: String? = null
    var error: String? = null
    withTimeoutOrNull(60_000) {
        while (status != "done" && status != "error") {
            delay(1500)
            val row = Json.parseToJsonElement(auth.restGet("print_jobs?select=status,error&id=eq.$id")).jsonArray.firstOrNull()?.jsonObject
            status = row?.get("status")?.jsonPrimitive?.contentOrNull
            error = row?.get("error")?.jsonPrimitive?.contentOrNull
        }
    }
    when (status) {
        "done" -> Unit
        "error" -> throw PrintException(error ?: "ПК магазину не зміг надрукувати етикетки")
        else -> throw PrintException("ПК магазину не відповідає — перевірте, що «ЧудоСкан Друк» запущено")
    }
}
