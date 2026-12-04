package ua.chudo.scanner.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Швидкий запуск: збережена підтверджена анкета — одразу головний екран, без очікування мережі
 * (шлюз телефонів, анкета, права — це кілька запитів, на слабкому Wi-Fi магазину секунди).
 * Перевірка з сервером іде у фоні й змінює стан, якщо співробітника заблокували, зняли підтвердження
 * або телефон не підтверджено. Доступ до даних однаково перевіряє сервер (RLS і сесія пристрою).
 */
object QuickStart {
    fun encode(e: Employee): String = buildJsonObject {
        put("uid", e.uid); put("name", e.name); put("phone", e.phone); put("region", e.region)
        put("shop", e.shop); put("shopId", e.shopId); put("approved", e.approved); put("admin", e.admin)
        put("stockAdmin", e.stockAdmin); put("superAdmin", e.superAdmin)
        put("mustChangePassword", e.mustChangePassword); e.jobTitle?.let { put("jobTitle", it.code) }
        put("highlightCounts", e.highlightCounts)
    }.toString()

    /** Анкета для швидкого запуску: того ж облікового запису, підтверджена, без обов'язкової зміни пароля. */
    fun decode(saved: String?, uid: String?): Employee? {
        if (saved == null || uid == null) return null
        val o: JsonObject = runCatching { Json.parseToJsonElement(saved).jsonObject }.getOrNull() ?: return null
        fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull.orEmpty()
        fun b(k: String) = o[k]?.jsonPrimitive?.booleanOrNull == true
        val e = Employee(
            uid = s("uid"), name = s("name"), phone = s("phone"), region = s("region"), shop = s("shop"), shopId = s("shopId"),
            approved = b("approved"), admin = b("admin"), stockAdmin = b("stockAdmin"), superAdmin = b("superAdmin"),
            mustChangePassword = b("mustChangePassword"), jobTitle = JobTitle.of(o["jobTitle"]?.jsonPrimitive?.contentOrNull),
            highlightCounts = b("highlightCounts"),
        )
        return e.takeIf { it.uid == uid && it.approved && !it.mustChangePassword && it.shopId.isNotEmpty() }
    }

    /** Після швидкого запуску тимчасова помилка (мережа, сервер) не виганяє з застосунку на екран помилки. */
    fun keep(current: AuthState, next: AuthState): Boolean = current is AuthState.Ready && next is AuthState.Failed
}
