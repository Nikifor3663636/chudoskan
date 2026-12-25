package ua.chudo.shared.print

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ua.chudo.shared.auth.AuthRepository
import kotlin.time.Clock
import kotlin.time.Instant

/** Принтер магазину з реєстру (таблиця `printers`, як на Android). */
data class ShopPrinter(
    val id: String,
    val model: String,
    val name: String,
    val kind: LabelKind,
    val ip: String,
    val port: Int = 9100,
    val transport: String = "tcp",
    /** ПК магазину («ЧудоСкан Друк»), через який друкує Godex, і ім'я принтера в Windows. */
    val agentId: String = "",
    val printerName: String = "",
    val density: Int? = null,
    val speed: Int? = null,
    val windowsDriver: Boolean = false,
    val computerName: String = "",
    /** Основна черга ПК: для A4 — вибрана в «ЧудоСкан Друк», її бере «Автоматично». */
    val mainQueue: Boolean = false,
) {
    /** Етикетки 40×24 — Godex через ПК магазину (як на Android). */
    val viaAgent: Boolean get() = transport == "agent" && agentId.isNotBlank()

    val title: String get() = name.ifBlank { model.ifBlank { ip } }

    /** З телефону — лише Brother A4 по мережі; Godex друкує ПК магазину («ЧудоСкан Друк»). */
    val phonePrintable: Boolean get() = kind == LabelKind.PLAIN &&
        (transport == "tcp" && ip.isNotBlank() || viaAgent && windowsDriver)
}

object Printers {
    fun path(shopId: String): String = "printers?select=id,model,kind,name,ip,port,transport,agent_id,printer_name,density,speed&shop_id=eq.$shopId"

    /** Godex магазину для етикеток 40×24 — через ПК («ЧудоСкан Друк»). */
    fun forLabels(all: List<ShopPrinter>): ShopPrinter? = all.filter { it.viaAgent && it.kind == LabelKind.STICKY }.minByOrNull { it.title }

    @OptIn(kotlin.time.ExperimentalTime::class)
    suspend fun load(auth: AuthRepository, shopId: String): List<ShopPrinter> {
        val registered = parse(auth.restGet(path(shopId)))
        return try {
            val paired = Json.parseToJsonElement(auth.restGet("devices?select=uid&shop_id=eq.$shopId")).jsonArray
                .mapNotNull { it.jsonObject.text("uid") }.toSet()
            val now = Clock.System.now()
            val live = Json.parseToJsonElement(auth.restGet("agents?select=uid,pc_name,online,last_seen,printers&shop_id=eq.$shopId"))
                .jsonArray.flatMap { element ->
                    val agent = element.jsonObject
                    val uid = agent.text("uid").orEmpty()
                    val seen = runCatching { Instant.parse(agent.text("last_seen").orEmpty().replace(' ', 'T')) }.getOrNull()
                    if (uid !in paired || agent["online"]?.jsonPrimitive?.booleanOrNull == false ||
                        seen == null || (now - seen).inWholeMilliseconds >= 180_000) return@flatMap emptyList()
                    (agent["printers"] as? JsonArray).orEmpty().mapNotNull { item ->
                        val queue = item as? JsonObject ?: return@mapNotNull null
                        val name = queue.text("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val kind = LabelKind.ofWire(queue.text("kind")) ?: return@mapNotNull null
                        val windows = queue["windowsDriver"]?.jsonPrimitive?.booleanOrNull == true
                        if (kind == LabelKind.PLAIN && !windows) return@mapNotNull null
                        val saved = registered.firstOrNull { it.agentId == uid && it.printerName == name }
                        val id = saved?.id ?: "agent:$uid:$name"
                        ShopPrinter(id, name, saved?.name.orEmpty(), kind, "", transport = "agent", agentId = uid,
                            printerName = name, density = saved?.density, speed = saved?.speed, windowsDriver = windows,
                            computerName = agent.text("pc_name").orEmpty(),
                            mainQueue = queue["isDefault"]?.jsonPrimitive?.booleanOrNull == true)
                    }
                }
            registered.filterNot { it.viaAgent } + live.distinctBy { it.id }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            registered.filterNot { it.viaAgent }
        }
    }

    private fun JsonObject.text(key: String) = get(key)?.jsonPrimitive?.contentOrNull

    fun parse(body: String): List<ShopPrinter> = Json.parseToJsonElement(body).jsonArray.mapNotNull { e ->
        val o = e.jsonObject
        fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull.orEmpty()
        val kind = LabelKind.ofWire(s("kind")) ?: return@mapNotNull null
        ShopPrinter(
            s("id"), s("model"), s("name"), kind, s("ip"), o["port"]?.jsonPrimitive?.intOrNull ?: 9100, s("transport").ifBlank { "tcp" },
            s("agent_id"), s("printer_name"), o["density"]?.jsonPrimitive?.intOrNull, o["speed"]?.jsonPrimitive?.intOrNull,
        )
    }

    /** Для цінників з iPhone — Brother по мережі; кілька — перший за назвою. */
    fun forPhone(all: List<ShopPrinter>, preferredId: String? = null): ShopPrinter? =
        all.filter { it.phonePrintable }.let { ok ->
            ok.firstOrNull { it.id == preferredId } ?: ok.minWithOrNull(compareBy({ it.viaAgent }, { !it.mainQueue }, { it.title }))
        }

    /** Браузер: аркуш A4 — через черги Windows на ПК магазину («ЧудоСкан Друк»): вибрана там для паперу, інакше перша за назвою. */
    fun forBrowserPaper(all: List<ShopPrinter>): ShopPrinter? =
        all.filter { it.viaAgent && it.phonePrintable }.minWithOrNull(compareBy({ !it.mainQueue }, { it.title }))

    /** Чому ПК магазину не дає принтер [kind]: щоб людина знала, що виправити. Помилка мережі — null. */
    @OptIn(kotlin.time.ExperimentalTime::class)
    suspend fun whyNoAgent(auth: AuthRepository, shopId: String, kind: LabelKind, time: (Long) -> String): String? = try {
        val paired = Json.parseToJsonElement(auth.restGet("devices?select=uid&shop_id=eq.$shopId")).jsonArray
            .mapNotNull { it.jsonObject.text("uid") }.toSet()
        val agents = Json.parseToJsonElement(auth.restGet("agents?select=uid,pc_name,online,last_seen,printers&shop_id=eq.$shopId")).jsonArray
        agentNote(agents, paired, Clock.System.now().toEpochMilliseconds(), kind, time)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** [whyNoAgent] без мережі: agents (`uid`, `pc_name`, `online`, `last_seen`, `printers`) + підключені uid. */
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun agentNote(agents: JsonArray, paired: Set<String>, nowMs: Long, kind: LabelKind, time: (Long) -> String): String {
        val what = if (kind == LabelKind.STICKY) "принтера етикеток 40×24" else "черги A4 через Windows"
        val mine = agents.mapNotNull { it as? JsonObject }.filter { it.text("uid") in paired }
        if (mine.isEmpty()) return "ЧудоСкан Друк не підключено до магазину: адмін вводить код з ПК у «Принтерах»"
        fun name(a: JsonObject) = a.text("pc_name")?.ifBlank { null }?.let { "ПК «$it»" } ?: "ПК магазину"
        fun seen(a: JsonObject) = runCatching { Instant.parse(a.text("last_seen").orEmpty().replace(' ', 'T')).toEpochMilliseconds() }.getOrNull()
        val live = mine.filter { a ->
            val s = seen(a)
            a["online"]?.jsonPrimitive?.booleanOrNull != false && s != null && nowMs - s < 180_000
        }
        if (live.isEmpty()) {
            val last = mine.maxByOrNull { seen(it) ?: 0L }!!
            val at = seen(last)?.let { " з ${time(it)}" }.orEmpty()
            return "${name(last)} не в мережі$at — увімкніть ПК і ЧудоСкан Друк"
        }
        return "На ${name(live.first())} немає $what — підключіть принтер у ЧудоСкан Друк"
    }
}

/** Надіслати байти на принтер (TCP 9100). Лише iPhone; веб і Android-модуль shared — помилка. */
expect suspend fun sendToPrinter(ip: String, port: Int, bytes: ByteArray)

/** Браузер (Safari на iPhone): друк через системне вікно друку — AirPrint на Brother магазину. */
expect val printsViaSystemDialog: Boolean

/** Підготувати аркуші для системного вікна друку (браузер). */
expect suspend fun prepareSystemPrint(pages: List<MonoImage>)

/** Відкрити системне вікно друку — лише з натискання кнопки (вимога Safari). */
expect fun openSystemPrint()

/** Цінники × кількість → аркуші A4 300 dpi, як на Android. Без ціни цінник не друкується. */
suspend fun renderTags(tags: List<PriceTag>, template: Template, promo: Boolean, landscape: Boolean, copies: Int): List<MonoImage> {
    val items = expand(tags.map { it.toItem() to copies })
    requirePrices(items)
    val withPromo = promo && items.any { it.canPromo }
    return sheetPages(items, template, withPromo, landscape, loadTagFonts())
}

/** Друк на Brother по мережі (TCP 9100) — там, де це можливо (не в браузері). */
suspend fun printTags(
    printer: ShopPrinter, tags: List<PriceTag>, template: Template, promo: Boolean, landscape: Boolean, copies: Int,
): Int {
    val pages = renderTags(tags, template, promo, landscape, copies)
    sendToPrinter(printer.ip, printer.port, PclRaster().render(PrintJob(pages.map { PrintPage(it) })))
    return pages.size
}
