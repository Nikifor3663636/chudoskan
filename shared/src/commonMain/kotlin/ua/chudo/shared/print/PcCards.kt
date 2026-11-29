package ua.chudo.shared.print

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Комп'ютер магазину з «ЧудоСкан Друк»: devices + пульс agents — як `PcCard` на Android. */
data class PcCard(
    val uid: String,
    val pcName: String,
    val online: Boolean,
    /** Godex на ПК; `null` — Godex не знайдено. */
    val printer: String?,
    val printerText: String?,
    val printerOk: Boolean,
    val queue: Int,
    val lastError: String,
)

object PcPairing {
    /** Агент на зв'язку, якщо пульс не старший за 3 хв. */
    const val ONLINE_MS = 3 * 60 * 1000L

    /** «123 456» → «123456». */
    fun normalize(code: String) = code.filter(Char::isDigit)

    fun formatError(code: String): String? =
        if (Regex("^[1-9]\\d{5}$").matches(normalize(code))) null else "Код — 6 цифр із вікна програми «ЧудоСкан Друк»"

    /** Відповідь `device_pairing_get`: немає — неправильний код, минув — новий код у вікні. */
    fun pairingError(exists: Boolean, expiresMs: Long?, nowMs: Long): String? = when {
        !exists -> "Неправильний код. Перевірте цифри у вікні програми."
        expiresMs == null || expiresMs <= nowMs -> "Код минув — у вікні програми вже новий код."
        else -> null
    }

    fun online(lastSeenMs: Long?, onlineFlag: Boolean?, nowMs: Long): Boolean =
        onlineFlag != false && lastSeenMs != null && nowMs - lastSeenMs < ONLINE_MS

    /**
     * devices (`uid`, `name`) + agents (`uid`, `pc_name`, `online`, `last_seen`, `queue`, `last_error`, `printers`)
     * → картки ПК за назвою. [time] — ISO-час з бази → мс.
     */
    fun cards(devicesJson: String, agentsJson: String, nowMs: Long, time: (String?) -> Long?): List<PcCard> {
        val agents = Json.parseToJsonElement(agentsJson).jsonArray.map { it.jsonObject }
            .associateBy { it.s("uid") }
        return Json.parseToJsonElement(devicesJson).jsonArray.map { it.jsonObject }.map { d ->
            val uid = d.s("uid")
            val a = agents[uid]
            val printers = runCatching { a?.get("printers")?.jsonArray?.map { it.jsonObject } }.getOrNull().orEmpty()
            val main = printers.firstOrNull { it["isDefault"]?.jsonPrimitive?.booleanOrNull == true } ?: printers.firstOrNull()
            PcCard(
                uid = uid,
                pcName = a?.s("pc_name")?.ifBlank { null } ?: d.s("name"),
                online = online(time(a?.s("last_seen")?.ifBlank { null }), a?.get("online")?.jsonPrimitive?.booleanOrNull, nowMs),
                printer = main?.s("name")?.ifBlank { null },
                printerText = main?.s("text")?.ifBlank { null },
                printerOk = (main?.s("state")?.ifBlank { null } ?: "ok") == "ok",
                queue = a?.get("queue")?.jsonPrimitive?.intOrNull ?: 0,
                lastError = a?.s("last_error").orEmpty(),
            )
        }.sortedBy { it.pcName }
    }

    private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.contentOrNull.orEmpty()
}

/** Ідентифікатор принтера в реєстрі, як `PrinterIds.of` на Android (без MAC — за моделлю). */
fun printerIdFor(model: String): String {
    val base = model.lowercase().replace("series", " ").replace(Regex("[^a-z0-9а-яіїєґ]+"), "-").trim('-')
    return "m-" + base.ifEmpty { "printer" }.take(80)
}

/** IPv4 «172.17.15.25» — чотири числа 0–255. */
fun validIp(ip: String): Boolean {
    val parts = ip.trim().split('.')
    return parts.size == 4 && parts.all { p -> p.isNotEmpty() && p.length <= 3 && p.all(Char::isDigit) && p.toInt() in 0..255 }
}
