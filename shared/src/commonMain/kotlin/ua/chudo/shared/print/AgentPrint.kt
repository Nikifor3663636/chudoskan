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
    return EzplGraphic(EzplSettings(darkness = printer.density, speed = printer.speed)).render(PrintJob(labelPages(items, copies, fonts)))
}

private fun labelPages(items: List<LabelItem>, copies: Int, fonts: Map<TagFont, ByteArray>): List<PrintPage> {
    val (w, h) = TagLayout.sizeDots(LabelFormat.Label40x24, GODEX_DPI)
    return items.map { item ->
        val c = newTagCanvas(w, h, fonts) ?: throw PrintException("Друк етикеток на цьому пристрої недоступний")
        TagLayout.draw(c, item, LabelFormat.Label40x24, GODEX_DPI)
        PrintPage(c.toMono(), copies)
    }
}

internal fun windowsRaster(pages: List<PrintPage>, label: Boolean): ByteArray {
    if (pages.size !in 1..100 || pages.sumOf { it.copies.toLong() } > 1000 ||
        pages.sumOf { it.image.data.size.toLong() } > 32_000_000) {
        throw PrintException("Завдання завелике для друку через Windows. Друкуйте меншими частинами.")
    }
    val out = Bytes()
    fun writeInt(value: Int) {
        for (shift in 24 downTo 0 step 8) out.write(value ushr shift)
    }
    out.write("WPR1".encodeToByteArray())
    out.write(if (label) 1 else 0)
    writeInt(pages.size)
    val max = if (label) 640 else 3600
    for ((image, copies) in pages) {
        if (image.width !in 1..max || image.height !in 1..max || copies !in 1..1000 ||
            image.data.size != ((image.width + 7) / 8) * image.height) {
            throw PrintException("Некоректний формат сторінки для друку через Windows.")
        }
        writeInt(image.width)
        writeInt(image.height)
        writeInt(copies)
        out.write(PackBits.encode(image.data))
    }
    return out.toByteArray()
}

/**
 * Етикетки 40×24 з телефона чи браузера — як на Android: завдання в `print_jobs` для ПК магазину
 * («ЧудоСкан Друк»), він друкує на Godex. Чекаємо «done» або «error» до хвилини.
 */
suspend fun printLabelsViaAgent(auth: AuthRepository, shopId: String, printer: ShopPrinter, tags: List<PriceTag>, copies: Int) {
    val items = tags.map { it.toItem() }
    requirePrices(items)
    val fonts = loadTagFonts()
    val bytes = if (printer.windowsDriver) windowsRaster(labelPages(items, copies, fonts), label = true)
        else labelsEzpl(items, copies, printer, fonts)
    sendAgentJob(auth, shopId, printer, if (printer.windowsDriver) "WINDOWS" else "EZPL", bytes)
}

suspend fun printA4ViaAgent(auth: AuthRepository, shopId: String, printer: ShopPrinter, pages: List<MonoImage>) {
    if (!printer.windowsDriver || printer.kind != LabelKind.PLAIN) throw PrintException("Виберіть чергу A4 через Windows.")
    sendAgentJob(auth, shopId, printer, "WINDOWS", windowsRaster(pages.map { PrintPage(it) }, label = false))
}

private suspend fun sendAgentJob(auth: AuthRepository, shopId: String, printer: ShopPrinter, language: String, bytes: ByteArray) {
    if (bytes.size > 900_000) throw PrintException("Завдання завелике. Друкуйте меншими частинами.")
    val created = auth.restInsert("print_jobs", buildJsonObject {
        put("agent_id", printer.agentId); put("printer", printer.printerName.take(200)); put("shop_id", shopId)
        put("lang", language); put("data", byteaHex(bytes)); put("size", bytes.size)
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
