package ua.chudo.scanner.data

import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date

// «Безпека» адмінки мережі в застосунку: стрічка дій, онлайн і прив'язка телефонів, доступ пристроїв,
// події безпеки — ті самі функції бази, що у вебадмінці (міграції security_control, staff_activity).

/** Рядок security_live(): людина, її телефон, коли була на зв'язку, стан прив'язки. */
@Serializable
data class LiveRow(
    val uid: String,
    val name: String? = null,
    @SerialName("shop_id") val shopId: String? = null,
    val shop: String? = null,
    @SerialName("job_title") val jobTitle: String? = null,
    val approved: Boolean = false,
    val blocked: Boolean = false,
    @SerialName("super_admin") val superAdmin: Boolean = false,
    val device: String? = null,
    @SerialName("last_ip") val lastIp: String? = null,
    @SerialName("last_seen_at") val lastSeenAt: String? = null,
    val bound: Boolean = false,
    val pending: Boolean = false,
    val required: Boolean = false,
    val exempt: Boolean = false,
    @SerialName("web_seen_at") val webSeenAt: String? = null,
    @SerialName("shared_with") val sharedWith: String? = null,
)

/** security_policy(): прив'язка для всієї мережі й правило «один телефон — один обліковий запис». */
@Serializable
data class SecurityPolicy(
    @SerialName("enforce_all") val enforceAll: Boolean = false,
    @SerialName("required_count") val requiredCount: Int = 0,
    @SerialName("exempt_count") val exemptCount: Int = 0,
    @SerialName("me_exempt") val meExempt: Boolean = false,
    @SerialName("me_device") val meDevice: Boolean = false,
    @SerialName("one_account_per_device") val oneAccountPerDevice: Boolean? = null,
    @SerialName("shared_devices") val sharedDevices: Int = 0,
)

/** Рядок «Доступ пристроїв» (view device_access). */
@Serializable
data class DeviceAccessRow(
    val id: String,
    val uid: String,
    val name: String? = null,
    val purpose: Int = 1,
    val status: String = "",
    @SerialName("requested_at") val requestedAt: String? = null,
    @SerialName("request_ip") val requestIp: String? = null,
    @SerialName("last_ip") val lastIp: String? = null,
    @SerialName("seen_at") val seenAt: String? = null,
    val device: String? = null,
    val enforced: Boolean = false,
    @SerialName("device_owner") val deviceOwner: String? = null,
)

/** Рядок staff_feed(): дія в застосунку, вхід чи дія в адмінці. */
@Serializable
data class FeedRow(
    val key: String,
    val at: String? = null,
    val source: String = "",
    val kind: String = "",
    val uid: String? = null,
    val name: String? = null,
    @SerialName("shop_id") val shopId: String? = null,
    val detail: JsonElement? = null,
    val ip: String? = null,
    val device: String? = null,
)

/** Подія безпеки з іменами. */
data class SecurityLine(
    val id: Long,
    val at: Date?,
    val action: String,
    val who: String,
    val whom: String?,
    val shop: String?,
    val ip: String?,
    val device: String?,
    val outcome: String,
)

enum class LiveFilter(val title: String) { ONLINE("Онлайн зараз"), ALL("Усі"), NO_PHONE("Без телефону"), PENDING("Чекають"), REQUIRED("Обов’язкова й винятки") }

enum class DeviceFilter(val key: String?, val title: String) { PENDING("pending", "Очікують"), APPROVED("approved", "Підтверджені"), BLOCKED("blocked", "Заблоковані"), ALL(null, "Усі") }

enum class FeedGroup(val title: String) { ALL("Усе"), SCAN("Скани"), SEARCH("Пошук і товари"), CART("Кошик і замовлення"), PRINT("Друк"), SCREEN("Екрани"), SECURITY("Входи"), ADMIN("Адмінка") }

/** Чисті правила «Безпеки» (як web-stock/src/security.js і feed.js). */
object SecurityText {
    /** Застосунок підтверджує телефон кожні 30 с: без підтвердження 2 хв — уже не в мережі. */
    const val ONLINE_MS = 2 * 60 * 1000L
    const val WEB_ONLINE_MS = 10 * 60 * 1000L
    private val KYIV = ZoneId.of("Europe/Kyiv")
    private val TIME = DateTimeFormatter.ofPattern("HH:mm")
    private val TIME_S = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val DAY = DateTimeFormatter.ofPattern("dd.MM")
    private val FULL = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    /** «щойно» / «5 хв тому» / «сьогодні о 09:15» / «вчора о 18:02» / «01.12.2026»; немає — «Не входив». */
    fun lastSeen(at: Date?, now: Long = System.currentTimeMillis()): String {
        val t = at?.time ?: return "Не входив"
        val minutes = (now - t) / 60000
        if (minutes < 1) return "щойно"
        if (minutes < 60) return "$minutes хв тому"
        val day = Instant.ofEpochMilli(t).atZone(KYIV).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(KYIV).toLocalDate()
        val time = Instant.ofEpochMilli(t).atZone(KYIV).format(TIME)
        return when (day) {
            today -> "сьогодні о $time"
            today.minusDays(1) -> "вчора о $time"
            else -> Instant.ofEpochMilli(t).atZone(KYIV).format(FULL)
        }
    }

    fun online(at: Date?, now: Long = System.currentTimeMillis()): Boolean = at != null && now - at.time <= ONLINE_MS
    fun webOnline(at: Date?, now: Long = System.currentTimeMillis()): Boolean = at != null && now - at.time <= WEB_ONLINE_MS

    /** Стан прив'язки людини: текст і чи це проблема (червоним). */
    fun binding(row: LiveRow, enforceAll: Boolean): Pair<String, Boolean> = when {
        row.exempt -> "Виняток: браузер" to false
        row.required || (enforceAll && row.approved) -> if (row.bound) "Лише з цього телефону" to false else "Обов’язкова, телефону немає" to true
        row.pending -> "Новий телефон чекає" to true
        row.bound -> "Телефон прив’язано" to false
        else -> "Без телефону" to false
    }

    fun matches(row: LiveRow, filter: LiveFilter, query: String, now: Long = System.currentTimeMillis()): Boolean {
        val ok = when (filter) {
            LiveFilter.ONLINE -> online(parseTime(row.lastSeenAt), now) || webOnline(parseTime(row.webSeenAt), now)
            LiveFilter.ALL -> true
            LiveFilter.NO_PHONE -> !row.bound && row.approved
            LiveFilter.PENDING -> row.pending
            LiveFilter.REQUIRED -> row.required || row.exempt
        }
        val q = query.trim().lowercase()
        return ok && (q.isEmpty() || listOf(row.name, row.shop, row.device, row.lastIp).any { it.orEmpty().lowercase().contains(q) })
    }

    val SECURITY_TITLES = mapOf(
        "session.allowed" to "Вхід з телефону", "session.denied" to "Вхід заборонено", "session.revoked" to "Сеанс завершено",
        "session.web" to "Вхід у вебадмінку", "session.app" to "Вхід з iPhone / вебу", "account.registered" to "Реєстрація",
        "account.profile_changed" to "Змінено анкету", "account.access_changed" to "Змінено доступ", "printer.added" to "Додано принтер",
        "printer.changed" to "Змінено принтер", "printer.removed" to "Видалено принтер", "device.paired" to "Підключено комп’ютер",
        "device.unpaired" to "Відключено комп’ютер", "print.queued" to "Друк у черзі", "print.status_changed" to "Стан друку",
        "stock.imported" to "Завантажено залишки",
    )

    fun securityTitle(action: String): String = SECURITY_TITLES[action] ?: action

    fun outcome(outcome: String?): String {
        val t = outcome.orEmpty()
        if (t.isEmpty()) return ""
        if (t.startsWith("device_verified")) return "телефон перевірено"
        return mapOf(
            "awaiting_device_approval" to "чекає підтвердження телефону", "web_admin" to "браузер", "web_app" to "", "blocked" to "заблоковано",
            "device_required" to "потрібен прив’язаний телефон", "done" to "готово", "failed" to "помилка",
        )[t] ?: t
    }

    val DEVICE_KINDS = mapOf(1 to "Android", 2 to "Адмінка", 3 to "Принтер", 4 to "iPhone")

    fun deviceStatus(status: String): String =
        mapOf("pending" to "Очікує", "approved" to "Підтверджено", "blocked" to "Заблоковано", "replaced" to "Замінено")[status] ?: status

    private fun JsonElement?.field(vararg keys: String): String {
        val o = this as? JsonObject ?: return ""
        return keys.firstNotNullOfOrNull { k -> (o[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() } }.orEmpty()
    }

    /** Дія в застосунку людською мовою (як appActionText у вебадмінці). */
    fun appAction(kind: String, d: JsonElement?): String {
        val item = d.field("name", "code")
        val qty = d.field("qty").takeIf { it.isNotEmpty() }?.let { " × $it" }.orEmpty()
        return when (kind) {
            "scan" -> "Скан ${d.field("code")}" + d.field("mode").takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty()
            "search" -> "Пошук «${d.field("query")}»" + d.field("results").takeIf { it.isNotEmpty() }?.let { " · $it знайдено" }.orEmpty()
            "product" -> "Відкрив товар $item" + d.field("screen").takeIf { it.isNotEmpty() && it != "Картка товару" }?.let { " · $it" }.orEmpty()
            "stock" -> "Залишок товару $item"
            "catalog" -> "Каталог: ${d.field("category")}"
            "cart_add" -> "У кошик: $item$qty"
            "cart_remove" -> "З кошика: $item"
            "cart_clear" -> "Кошик очищено" + d.field("count").takeIf { it.isNotEmpty() }?.let { " ($it позицій)" }.orEmpty()
            "order" -> listOf(d.field("name").ifEmpty { "Замовлення" }, d.field("sum", "order")).filter { it.isNotEmpty() }.joinToString(" · ")
            "tag_print" -> "Друк цінника: " + d.field("name").ifEmpty { d.field("count").takeIf { it.isNotEmpty() }?.let { "$it товарів" }.orEmpty() }
            "screen" -> "Екран «${d.field("screen")}»"
            else -> kind
        }
    }

    fun group(row: FeedRow): FeedGroup = when {
        row.source == "security" -> FeedGroup.SECURITY
        row.source == "admin" -> FeedGroup.ADMIN
        row.kind == "scan" -> FeedGroup.SCAN
        row.kind in setOf("search", "product", "stock", "catalog") -> FeedGroup.SEARCH
        row.kind in setOf("cart_add", "cart_remove", "cart_clear", "order") -> FeedGroup.CART
        row.kind == "tag_print" -> FeedGroup.PRINT
        else -> FeedGroup.SCREEN
    }

    fun feedText(row: FeedRow): String = when (row.source) {
        "security" -> listOf(securityTitle(row.kind), outcome(row.detail.field("outcome"))).filter { it.isNotEmpty() }.joinToString(" · ")
        "admin" -> listOf(AdminText.auditTitle(row.kind), AdminText.detailsText((row.detail as? JsonObject)?.get("details"))).filter { it.isNotEmpty() }.joinToString(" · ")
        else -> appAction(row.kind, row.detail)
    }

    /** Нові рядки зверху, без повторів, не більше [keep]. */
    fun merge(current: List<FeedRow>, incoming: List<FeedRow>, keep: Int = 500): List<FeedRow> {
        val seen = HashSet<String>()
        return (incoming + current).filter { seen.add(it.key) }
            .sortedByDescending { parseTime(it.at)?.time ?: 0L }
            .take(keep)
    }

    /** Мітка наступного запиту: найновіший час мінус 2 с (запис міг закомітитись із меншим часом). */
    fun since(rows: List<FeedRow>): String? {
        val t = rows.firstOrNull()?.let { parseTime(it.at) } ?: return null
        return Instant.ofEpochMilli(t.time - 2000).toString()
    }

    fun filter(rows: List<FeedRow>, group: FeedGroup, query: String): List<FeedRow> {
        val q = query.trim().lowercase()
        return rows.filter { r ->
            (group == FeedGroup.ALL || group(r) == group) &&
                (q.isEmpty() || listOf(r.name, r.shopId?.let { "чо $it" }, feedText(r), r.device).any { it.orEmpty().lowercase().contains(q) })
        }
    }

    /** «14:05:09» сьогодні, інакше «01.12 14:05» (київський час). */
    fun feedTime(at: Date?, now: Long = System.currentTimeMillis()): String {
        val t = at?.time ?: return ""
        val z = Instant.ofEpochMilli(t).atZone(KYIV)
        return if (z.toLocalDate() == Instant.ofEpochMilli(now).atZone(KYIV).toLocalDate()) z.format(TIME_S) else "${z.format(DAY)} ${z.format(TIME)}"
    }
}

object AdminSecurity {
    private val db get() = Supabase.client

    suspend fun live(): List<LiveRow> = db.postgrest.rpc("security_live").decodeList<LiveRow>()

    suspend fun policy(): SecurityPolicy? = db.postgrest.rpc("security_policy").decodeList<SecurityPolicy>().firstOrNull()

    suspend fun setDevicePolicy(on: Boolean) {
        db.postgrest.rpc("set_device_policy", buildJsonObject { put("p_enforce", on) })
    }

    suspend fun setOneAccount(on: Boolean) {
        db.postgrest.rpc("set_one_account_per_device", buildJsonObject { put("p_on", on) })
    }

    suspend fun setRequired(uid: String, on: Boolean) {
        db.postgrest.rpc("set_device_required", buildJsonObject { put("p_uid", uid); put("p_on", on) })
    }

    suspend fun setExempt(uid: String, on: Boolean, reason: String? = null) {
        db.postgrest.rpc("set_device_exempt", buildJsonObject {
            put("p_uid", uid); put("p_on", on)
            reason?.let { put("p_reason", it.take(200)) }
        })
    }

    suspend fun deviceAccess(status: DeviceFilter, query: String = ""): List<DeviceAccessRow> =
        db.from("device_access").select(
            Columns.list("id", "uid", "name", "purpose", "status", "requested_at", "request_ip", "last_ip", "seen_at", "device", "enforced", "device_owner"),
        ) {
            filter {
                status.key?.let { eq("status", it) }
                query.trim().takeIf { it.isNotEmpty() }?.let { ilike("name", "%" + it.replace("%", "\\%").replace("_", "\\_") + "%") }
            }
            order("requested_at", Order.DESCENDING)
            limit(100)
        }.decodeList<DeviceAccessRow>()

    /** approve / move («Перенести сюди») / block; false — запит змінився або немає доступу. */
    suspend fun decide(id: String, action: String): Boolean =
        db.postgrest.rpc("decide_device_access", buildJsonObject { put("p_id", id); put("p_action", action) }).decodeAs<Boolean>()

    suspend fun feed(since: String?): List<FeedRow> =
        db.postgrest.rpc("staff_feed", buildJsonObject {
            if (since != null) { put("p_since", since); put("p_limit", 500) } else put("p_limit", 300)
        }).decodeList<FeedRow>()

    @Serializable
    private data class EventRow(
        val id: Long,
        val at: String? = null,
        @SerialName("by_uid") val byUid: String? = null,
        val action: String = "",
        val target: String? = null,
        @SerialName("shop_id") val shopId: String? = null,
        val ip: String? = null,
        val device: String? = null,
        val outcome: String? = null,
    )

    @Serializable
    private data class SecName(val uid: String, val name: String = "", val phone: String = "")

    @Serializable
    private data class SecShop(val id: String, val address: String = "")

    suspend fun events(beforeId: Long? = null, limit: Long = 30): List<SecurityLine> {
        val rows = db.from("security_events").select(Columns.list("id", "at", "by_uid", "action", "target", "shop_id", "ip", "device", "outcome")) {
            filter { beforeId?.let { lt("id", it) } }
            order("id", Order.DESCENDING)
            limit(limit)
        }.decodeList<EventRow>()
        val uids = rows.flatMap { listOfNotNull(it.byUid, it.target) }.filter { it.isNotBlank() }.distinct()
        val names = if (uids.isEmpty()) emptyMap() else runCatching {
            db.from("users").select(Columns.list("uid", "name", "phone")) { filter { isIn("uid", uids) } }.decodeList<SecName>()
                .associate { it.uid to it.name.ifBlank { it.phone } }
        }.getOrDefault(emptyMap())
        val shopIds = rows.mapNotNull { it.shopId }.filter { it.isNotBlank() }.distinct()
        val shops = if (shopIds.isEmpty()) emptyMap() else runCatching {
            db.from("shops").select(Columns.list("id", "address")) { filter { isIn("id", shopIds) } }.decodeList<SecShop>()
                .associate { it.id to AdminText.shopShort(it.address) }
        }.getOrDefault(emptyMap())
        return rows.map { r ->
            SecurityLine(
                r.id, parseTime(r.at), r.action, r.byUid?.let { names[it] ?: it } ?: "—", r.target?.takeIf { it.isNotBlank() }?.let { names[it] ?: it },
                r.shopId?.let { shops[it] ?: it }, r.ip, r.device, SecurityText.outcome(r.outcome),
            )
        }
    }

    /** Видалити принтер зі списку магазину (телефон знайде мережевий принтер знову). */
    suspend fun deletePrinter(p: AdminPrinter) {
        db.from("printers").delete { filter { eq("shop_id", p.shopId); eq("id", p.id) } }
        runCatching { SupabaseUsers.log("printerDelete", p.id, p.shopId, p.name) }
    }

    /** Відключити комп'ютер «ЧудоСкан Друк» — друк через нього зупиниться до нового підключення кодом. */
    suspend fun unpairComputer(c: AdminComputer) {
        db.from("devices").delete { filter { eq("uid", c.uid) } }
        runCatching { SupabaseUsers.log("unpairPc", c.uid, c.shopId, c.name) }
    }
}
