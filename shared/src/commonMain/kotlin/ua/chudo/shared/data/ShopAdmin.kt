package ua.chudo.shared.data

import io.ktor.http.encodeURLParameter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import ua.chudo.shared.auth.AuthRepository
import ua.chudo.shared.auth.JobTitle

/** Анкета співробітника магазину — для «Мій магазин». */
data class StaffMember(
    val uid: String,
    val name: String,
    val phone: String,
    val shopId: String,
    val shop: String,
    val approved: Boolean,
    val admin: Boolean = false,
    val superAdmin: Boolean = false,
    val job: JobTitle? = null,
    val requestedJob: JobTitle? = null,
) {
    /** Ще не підтверджений і має магазин (відхилені — з порожнім shopId). */
    val pending: Boolean get() = !approved && shopId.isNotEmpty()
}

/** Що адмін магазину робить з анкетою (відхилення й переведення — лише адмін мережі, на Android). */
enum class StaffAction(val log: String, val title: String) {
    APPROVE("approve", "Підтвердити"),
    MAKE_ADMIN("makeAdmin", "Зробити адміном"),
    REMOVE_ADMIN("removeAdmin", "Зняти адміна"),
    DISABLE("disable", "Вимкнути доступ"),
}

/** Запит на скидання пароля. [uid] — співробітник з цим номером у магазині; `null` — такого немає. */
data class PasswordRequest(val id: String, val phone: String, val createdAt: String?, val uid: String?, val name: String?)

/** Запис журналу дій. */
data class AdminLogEntry(val by: String, val action: String, val target: String, val details: String, val at: String?)

/** Рядок «Журналу дій»: що зроблено, хто → з ким. */
data class ShopLogLine(val title: String, val detail: String, val action: String)

/** Чисті правила «Мого магазину» — як NetworkAdmin / ShopLog на Android, щоб покрити тестами. */
object ShopAdminRules {
    /** Себе й адмінів мережі не змінюємо; непідтвердженого — підтвердити; підтвердженого — адмін / вимкнути. */
    fun actions(m: StaffMember, actorUid: String): List<StaffAction> {
        if (m.uid == actorUid || m.superAdmin) return emptyList()
        return buildList {
            if (m.pending) add(StaffAction.APPROVE)
            if (m.approved) add(if (m.admin) StaffAction.REMOVE_ADMIN else StaffAction.MAKE_ADMIN)
            if (m.approved) add(StaffAction.DISABLE)
        }
    }

    /** Колонки users для дії (дозволені RLS); [now] — changed_at (сервер замінить на свій час). */
    fun update(action: StaffAction, actorUid: String, now: String = ""): JsonObject = buildJsonObject {
        when (action) {
            StaffAction.APPROVE -> put("approved", true)
            StaffAction.MAKE_ADMIN -> put("admin", true)
            StaffAction.REMOVE_ADMIN -> put("admin", false)
            StaffAction.DISABLE -> { put("approved", false); put("admin", false) }
        }
        put("approved_by", actorUid)
        if (now.isNotEmpty()) put("changed_at", now)
    }

    fun confirmText(action: StaffAction, m: StaffMember): String = when (action) {
        StaffAction.APPROVE -> "Підтвердити ${m.name}? Співробітник отримає доступ до магазину «${m.shop}»."
        StaffAction.MAKE_ADMIN -> "Зробити ${m.name} адміном магазину «${m.shop}»?"
        StaffAction.REMOVE_ADMIN -> "Зняти з ${m.name} права адміна магазину?"
        StaffAction.DISABLE -> "Вимкнути доступ ${m.name}? Застосунок перестане показувати дані магазину."
    }

    /** Заявки першими, далі за абеткою (українською: «і» після «и»). */
    fun sorted(staff: List<StaffMember>): List<StaffMember> =
        staff.sortedWith(compareBy<StaffMember> { !it.pending }.thenBy { ukKey(it.name) })

    private const val UK = "абвгґдеєжзиіїйклмнопрстуфхцчшщьюя"
    private fun ukKey(s: String): String = s.lowercase().map { c -> UK.indexOf(c).let { i -> if (i < 0) c else 'а' + i } }.joinToString("")

    private val LOG_TITLES = mapOf(
        "approve" to "Підтверджено анкету",
        "reject" to "Відхилено анкету",
        "makeAdmin" to "Призначено адміном",
        "removeAdmin" to "Знято адміна",
        "transfer" to "Переведено в інший магазин",
        "disable" to "Вимкнено доступ",
        "passwordReset" to "Скинуто пароль",
        "pairPc" to "Підключено комп’ютер",
        "devicePair" to "Підключено комп’ютер",
        "unpairPc" to "Відключено комп’ютер",
        "linkStore" to "Прив’язано склад 1С",
        "actAs" to "Адмін мережі працював у магазині",
        "jobTitle" to "Змінено посаду",
    )

    /** «Підтверджено анкету» / «Олена Коваль → Денис Т.»; невідомий автор — «Адмін мережі». */
    fun logLine(e: AdminLogEntry, names: Map<String, String>): ShopLogLine {
        val who = names[e.by]?.takeIf(String::isNotBlank) ?: "Адмін мережі"
        val whom = e.target.takeIf(String::isNotBlank)?.let { names[it]?.takeIf(String::isNotBlank) ?: it }
        val detail = listOfNotNull(who, whom).joinToString(" → ") + e.details.takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty()
        return ShopLogLine(LOG_TITLES[e.action] ?: e.action, detail, e.action)
    }

    /** Помилка функції reset-password → зрозумілий текст. */
    fun resetError(code: Int, error: String?): String = when {
        error == "no_employee" -> "Співробітника з цим номером у вашому магазині немає. Відхиліть запит."
        error == "closed" -> "Запит уже закрито."
        code == 401 || code == 403 || error == "forbidden" -> "Немає прав скинути цей пароль."
        else -> "Не вдалося скинути пароль ($code). Спробуйте ще раз."
    }

    /** Журнал з бази: details — {"text": …} або будь-що інше як текст. */
    fun detailsText(d: JsonElement?): String =
        (d as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull ?: d?.takeUnless { it is kotlinx.serialization.json.JsonNull }?.toString().orEmpty()
}

@Serializable
private data class UserRow(
    val uid: String,
    val name: String = "",
    val phone: String = "",
    val shop: String = "",
    @SerialName("shop_id") val shopId: String = "",
    val approved: Boolean = false,
    val admin: Boolean = false,
    @SerialName("super_admin") val superAdmin: Boolean = false,
    @SerialName("job_title") val jobTitle: String? = null,
    @SerialName("requested_job_title") val requestedJobTitle: String? = null,
)

@Serializable
private data class RequestRow(
    val id: String,
    val phone: String,
    @SerialName("created_at") val createdAt: String? = null,
    val uid: String? = null,
    val name: String? = null,
)

@Serializable
private data class LogRow(
    @SerialName("by_uid") val byUid: String = "",
    val action: String = "",
    val target: String? = null,
    val details: JsonElement? = null,
    val at: String? = null,
)

/** «Мій магазин» (Supabase): анкети свого магазину, посади, запити на пароль і журнал. Доступ вирішує RLS. */
@OptIn(kotlin.time.ExperimentalTime::class)
class ShopAdmin(private val auth: AuthRepository) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun staff(shopId: String): List<StaffMember> =
        json.decodeFromString<List<UserRow>>(
            auth.supabaseGet("users?select=uid,name,phone,shop,shop_id,approved,admin,super_admin,job_title,requested_job_title&shop_id=eq.${shopId.encodeURLParameter()}"),
        ).map { StaffMember(it.uid, it.name, it.phone, it.shopId, it.shop, it.approved, it.admin, it.superAdmin,
            JobTitle.of(it.jobTitle), JobTitle.of(it.requestedJobTitle)) }

    suspend fun apply(actorUid: String, m: StaffMember, action: StaffAction) {
        auth.supabaseWrite("PATCH", "users?uid=eq.${m.uid.encodeURLParameter()}", ShopAdminRules.update(action, actorUid, kotlin.time.Clock.System.now().toString()))
        log(action.log, m.uid, m.shopId)
    }

    suspend fun setJob(m: StaffMember, job: JobTitle?) {
        auth.supabaseWrite("PATCH", "users?uid=eq.${m.uid.encodeURLParameter()}", buildJsonObject { put("job_title", job?.code.orEmpty()) })
        log("jobTitle", m.uid, m.shopId, job?.title ?: "Без посади")
    }

    private suspend fun log(action: String, target: String, shopId: String, details: String? = null) {
        runCatching {
            auth.supabaseWrite("POST", "admin_log", buildJsonObject {
                put("action", action); put("target", target.take(200)); put("shop_id", shopId.take(40))
                details?.let { put("details", buildJsonObject { put("text", it.take(1000)) }) }
            })
        }
    }

    suspend fun history(shopId: String, limit: Int = 30): List<AdminLogEntry> =
        json.decodeFromString<List<LogRow>>(
            auth.supabaseGet("admin_log?select=by_uid,action,target,details,at&shop_id=eq.${shopId.encodeURLParameter()}&order=at.desc&limit=$limit"),
        ).map { AdminLogEntry(it.byUid, it.action, it.target.orEmpty(), ShopAdminRules.detailsText(it.details), it.at) }

    suspend fun passwordRequests(shopId: String): List<PasswordRequest> =
        json.decodeFromString<List<RequestRow>>(auth.supabaseRpc("password_requests_for", buildJsonObject { put("p_shop", shopId) }))
            .map { PasswordRequest(it.id, it.phone, it.createdAt, it.uid, it.name?.ifBlank { null }) }

    suspend fun reject(id: String, adminUid: String) {
        auth.supabaseWrite("PATCH", "password_requests?id=eq.$id", buildJsonObject {
            put("status", "rejected"); put("done_by", adminUid); put("done_at", kotlin.time.Clock.System.now().toString())
        })
    }

    /** Тимчасовий пароль — повертається один раз, ніде не зберігається. */
    suspend fun reset(id: String): String {
        val (code, body) = auth.supabaseFunction("reset-password", buildJsonObject { put("request_id", id) })
        val o = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        if (code !in 200..299) throw IllegalStateException(ShopAdminRules.resetError(code, o?.get("error")?.jsonPrimitive?.contentOrNull))
        return o?.get("password")?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotEmpty)
            ?: throw IllegalStateException(ShopAdminRules.resetError(code, null))
    }
}
