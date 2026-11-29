package ua.chudo.shared.print

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Принтер магазину з реєстру (таблиця `printers`, як на Android). */
data class ShopPrinter(
    val id: String,
    val model: String,
    val name: String,
    val kind: LabelKind,
    val ip: String,
    val port: Int = 9100,
    val transport: String = "tcp",
) {
    val title: String get() = name.ifBlank { model.ifBlank { ip } }

    /** З телефону — лише Brother A4 по мережі; Godex друкує ПК магазину («ЧудоСкан Друк»). */
    val phonePrintable: Boolean get() = kind == LabelKind.PLAIN && transport == "tcp" && ip.isNotBlank()
}

object Printers {
    fun path(shopId: String): String = "printers?select=id,model,kind,name,ip,port,transport&shop_id=eq.$shopId"

    fun parse(body: String): List<ShopPrinter> = Json.parseToJsonElement(body).jsonArray.mapNotNull { e ->
        val o = e.jsonObject
        fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull.orEmpty()
        val kind = LabelKind.ofWire(s("kind")) ?: return@mapNotNull null
        ShopPrinter(s("id"), s("model"), s("name"), kind, s("ip"), o["port"]?.jsonPrimitive?.intOrNull ?: 9100, s("transport").ifBlank { "tcp" })
    }

    /** Для цінників з iPhone — Brother по мережі; кілька — перший за назвою. */
    fun forPhone(all: List<ShopPrinter>, preferredId: String? = null): ShopPrinter? =
        all.filter { it.phonePrintable }.let { ok -> ok.firstOrNull { it.id == preferredId } ?: ok.minByOrNull { it.title } }
}

/** Надіслати байти на принтер (TCP 9100). Лише iPhone; веб і Android-модуль shared — помилка. */
expect suspend fun sendToPrinter(ip: String, port: Int, bytes: ByteArray)

/**
 * Друк пакета цінників на Brother з iPhone: кожен товар × [copies], аркуші A4 300 dpi → PCL → TCP 9100.
 * Без ціни цінник не друкується ([requirePrices]).
 */
suspend fun printTags(
    printer: ShopPrinter, tags: List<PriceTag>, template: Template, promo: Boolean, landscape: Boolean, copies: Int,
): Int {
    val items = expand(tags.map { it.toItem() to copies })
    requirePrices(items)
    val withPromo = promo && items.any { it.canPromo }
    val pages = sheetPages(items, template, withPromo, landscape, loadTagFonts())
    sendToPrinter(printer.ip, printer.port, PclRaster().render(PrintJob(pages.map { PrintPage(it) })))
    return pages.size
}
