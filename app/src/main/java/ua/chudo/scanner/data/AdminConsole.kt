package ua.chudo.scanner.data

import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Count
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// Адмінка мережі в застосунку — ті самі дані й права, що у вебадмінці (web-stock): читає й пише лише те,
// що дозволяють RLS-політики Supabase адміну мережі.

/** Принтер мережі зі станом зв'язку (як printerState у web-stock/src/admin.js). */
data class AdminPrinter(
    val id: String,
    val name: String,
    val model: String,
    val shopId: String,
    val shop: String,
    val a4: Boolean,
    val transport: String,
    val state: PrinterLink,
)

enum class PrinterLinkKind { ONLINE, ERROR, OFFLINE, NETWORK }

data class PrinterLink(val kind: PrinterLinkKind, val text: String, val queue: Int? = null) {
    /** Godex через комп'ютер, який не на зв'язку або з помилкою — на «Огляд» у «Потребує уваги». */
    val broken: Boolean get() = kind == PrinterLinkKind.OFFLINE || kind == PrinterLinkKind.ERROR
}

/** Комп'ютер з «ЧудоСкан Друк» (devices). */
data class AdminComputer(val uid: String, val name: String, val shopId: String, val shop: String, val pairedAt: Date?)

/** Товар у залишках мережі: кількість по складах 1С (код → шт). */
data class AdminProduct(val barcode: String, val name: String, val article: String, val code: String, val q: Map<String, Double>) {
    val total: Double get() = q.values.sum()
}

enum class PasswordStatus(val key: String, val title: String) {
    NEW("new", "Нові"), ALLOWED("allowed", "Чекають нового пароля"), DONE("done", "Скинуто"), REJECTED("rejected", "Відхилено")
}

/** Порожній список запитів пароля — як фільтри вебадмінки. */
fun passwordListEmpty(status: PasswordStatus): String = when (status) {
    PasswordStatus.NEW -> "Нових запитів немає."
    PasswordStatus.ALLOWED -> "Ніхто не чекає нового пароля."
    else -> "Записів немає."
}

/**
 * Як адмін скидає пароль: запит із секретом — `password_reset_allow`, стара версія без секрету —
 * тимчасовий пароль. Те саме розгалуження, що в web-stock (`row.self_service`).
 */
fun passwordResetUsesAllow(selfService: Boolean): Boolean = selfService

/** Текст підтвердження «Скинути пароль» — як passwordQuestion у вебадмінці. */
fun passwordResetConfirm(selfService: Boolean, who: String, phone: String): String =
    if (selfService) "Скинути пароль для $who ($phone)? Співробітник одразу придумає новий пароль на своєму телефоні — нічого передавати не треба. Дозвіл діє 24 години."
    else "Скинути пароль для $who ($phone)? Запит зі старої версії застосунку — буде створено тимчасовий пароль, передайте його особисто. Під час входу застосунок попросить придумати новий."

/**
 * Підпис і підказка для запиту пароля: є в цьому магазині — ім’я; є в іншому — «Ім’я · інший магазин»;
 * номера немає ніде — «Не зареєстрований» (скидати нічого, людині треба пройти «Реєстрацію»).
 */
internal fun passwordRequestOwner(name: String?, here: Boolean, otherName: String?, otherShop: String?): Pair<String, String?> = when {
    here -> (name?.ifBlank { null } ?: "Без імені") to null
    otherShop != null -> "${otherName?.ifBlank { null } ?: "Без імені"} · інший магазин" to
        "Номер зареєстрований у магазині «${otherShop.ifBlank { "—" }}». Пароль скидається лише там: відхиліть запит і попросіть надіслати його, вибравши цей магазин."
    else -> "Не зареєстрований" to
        "Номер ще не реєструвався — скидати нічого. Відхиліть запит і попросіть пройти «Реєстрацію» (ім’я, телефон, свій пароль, магазин), потім підтвердіть анкету."
}

/**
 * Запит «Забули пароль?» з будь-якого магазину. [uid] — співробітник з тим самим номером саме в цьому магазині
 * (лише його можна скинути); інакше [who] — «Не зареєстрований» або «Ім’я · інший магазин», а [hint] — що робити.
 */
data class AdminPasswordRequest(
    val id: String,
    val phone: String,
    val shopId: String,
    val shop: String,
    val createdAt: Date?,
    val status: PasswordStatus,
    val uid: String?,
    val who: String?,
    val hint: String? = null,
    /** Запит із секретом телефона: адмін дозволяє, співробітник сам ставить пароль. */
    val selfService: Boolean = false,
) {
    fun request() = PasswordRequest(id, phone, createdAt, uid, who, selfService, status.key)
}

/** Рядок журналу дій з іменами замість uid. */
data class AdminLogLine(
    val id: Long,
    val at: Date?,
    val action: String,
    val who: String,
    val whom: String?,
    val shop: String?,
    val details: String,
)

/** Усе для «Огляду» (головний екран адмінки). null — немає прав або не вдалося. */
data class AdminOverview(
    val pending: Long?,
    val passwords: Long?,
    val approved: Long?,
    val blocked: Long?,
    val printers: Long?,
    val brokenPrinters: List<AdminPrinter>,
    val stock: NetworkStockInfo?,
    val recent: List<AdminLogLine>,
    val shops: Long?,
    val computers: Long?,
)

/** Чисті правила адмінки (тексти, стани) — перевіряються тестами без мережі. */
object AdminText {
    const val AGENT_STALE_MS = 3 * 60 * 1000L

    fun ago(ms: Long): String {
        val minutes = maxOf(1L, Math.round(ms / 60000.0))
        if (minutes < 60) return "$minutes хв тому"
        val hours = Math.round(minutes / 60.0)
        if (hours < 48) return "$hours год тому"
        return "${Math.round(hours / 24.0)} дн тому"
    }

    /** Стан принтера: Godex через комп'ютер — за станом агента; мережевий — коли востаннє друкував. */
    fun printerState(transport: String, printerSeen: Date?, agent: AgentState?, now: Long = System.currentTimeMillis()): PrinterLink {
        if (transport == "agent") {
            if (agent == null) return PrinterLink(PrinterLinkKind.OFFLINE, "Комп’ютер не підключено")
            val seen = agent.lastSeen?.time
            val fresh = agent.online && seen != null && now - seen <= AGENT_STALE_MS
            if (fresh) {
                val err = agent.lastError?.ifBlank { null }
                return PrinterLink(if (err != null) PrinterLinkKind.ERROR else PrinterLinkKind.ONLINE, if (err != null) "Онлайн · $err" else "Онлайн", agent.queue)
            }
            return PrinterLink(PrinterLinkKind.OFFLINE, if (seen != null) "Офлайн · ${ago(now - seen)}" else "Офлайн", agent.queue)
        }
        val seen = printerSeen?.time
        return PrinterLink(PrinterLinkKind.NETWORK, if (seen != null) "Друкував ${ago(now - seen)}" else "Ще не друкував")
    }

    /** Залишки не з поточного дня магазину (Київ). Немає дати — false. */
    fun stockStale(updatedAt: Date?, now: Long = System.currentTimeMillis()): Boolean {
        val at = updatedAt?.time ?: return false
        return kyivDay(at) != kyivDay(now)
    }

    private fun kyivDay(ms: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("Europe/Kyiv")
        return fmt.format(Date(ms))
    }

    /** «ЧО 22 Одеса · ТРЦ Gagarin Plaza» → «ЧО 22 Одеса». */
    fun shopShort(address: String?): String = address.orEmpty().trim().substringBefore(" · ")

    val AUDIT_TITLES = mapOf(
        "approve" to "Підтверджено анкету", "reject" to "Відхилено анкету", "makeAdmin" to "Призначено адміном", "removeAdmin" to "Знято адміна",
        "transfer" to "Переведено в інший магазин", "disable" to "Вимкнено доступ", "block" to "Заблоковано", "unblock" to "Розблоковано",
        "passwordReset" to "Скинуто пароль", "passwordResetAllow" to "Дозволено придумати новий пароль",
        "passwordSelfSet" to "Співробітник задав новий пароль", "passwordReject" to "Відхилено запит пароля",
        "pairPc" to "Підключено комп’ютер", "devicePair" to "Підключено комп’ютер", "unpairPc" to "Відключено комп’ютер",
        "linkStore" to "Прив’язано склад 1С", "printerRename" to "Перейменовано принтер", "printerDelete" to "Видалено принтер",
        "actAs" to "Адмін мережі працював у магазині", "jobTitle" to "Змінено посаду",
        "stockImport" to "Завантажено залишки", "staff.permission" to "Змінено право", "staff.access" to "Змінено доступ",
        "device.oneAccount" to "Один телефон — один обліковий запис", "device.required" to "Лише з прив’язаного телефону",
        "device.policy" to "Прив’язка телефонів для мережі", "stock.counts" to "Кількість у залишках для співробітників",
        "stock.storePrices" to "Ціна магазину для співробітників", "staff.stockCounts" to "Кількість у залишках співробітнику",
        "staff.highlightCounts" to "Кількість новинок і акцій співробітнику", "device.exempt" to "Виняток для браузера",
        "staff.name" to "Змінено ПІБ",
    )

    fun auditTitle(action: String): String = AUDIT_TITLES[action] ?: action

    val PERMISSION_LABELS = mapOf(
        "scan" to "Сканування й пошук товару", "stock_own" to "Залишки свого магазину", "stock_network" to "Залишки всієї мережі",
        "cart" to "Кошик покупця", "cashier" to "Каса: «Показати касиру»", "orders_pick" to "Збирати замовлення",
        "orders_issue" to "Видавати замовлення", "print_single" to "Друк цінника", "print_batch" to "Пакетний друк цінників",
        "offline" to "Робота без інтернету", "printers" to "Принтери магазину", "shop_team" to "Колектив магазину",
    )

    /** details журналу (jsonb) → короткий текст, як detailsText у вебадмінці. */
    fun detailsText(details: JsonElement?): String {
        if (details == null || details is JsonNull) return ""
        if (details is JsonPrimitive) return details.contentOrNull.orEmpty()
        val o = details as? JsonObject ?: return details.toString()
        fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
        fun b(k: String) = (o[k] as? JsonPrimitive)?.booleanOrNull
        if (s("text") != null && "on" !in o) return s("text").orEmpty()
        if ("enforce_all" in o) return if (b("enforce_all") == true) "увімкнено для всієї мережі" else "вимкнено для мережі"
        if ("on" in o && "perm" !in o) return (if (b("on") == true) "увімкнено" else "вимкнено") + (s("text")?.let { " · $it" } ?: "")
        if ("perm" in o) {
            val allowed = b("allowed")
            val state = when (allowed) { null -> "як у посади"; true -> "дозволено"; false -> "заборонено" }
            return "${PERMISSION_LABELS[s("perm")] ?: s("perm")}: $state"
        }
        if ("leadership" in o || "audit_access" in o) {
            fun yes(v: Boolean?) = if (v == true) "так" else "ні"
            return listOfNotNull(
                b("leadership")?.let { "Керівництво: ${yes(it)}" },
                b("audit_access")?.let { "журнал магазину: ${yes(it)}" },
            ).joinToString(", ")
        }
        if ("visible" in o) return if (b("visible") == true) "показувати" else "приховати"
        if ("from" in o && "to" in o) return "«${s("from")?.ifBlank { null } ?: "—"}» → «${s("to").orEmpty()}»"
        return o.toString()
    }

    /** Кількість без зайвих «.0»: 3.0 → «3», 2.5 → «2,5». */
    fun qty(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else v.toString().replace('.', ',')
}

/** Стан агента «ЧудоСкан Друк» для [AdminText.printerState]. */
data class AgentState(val online: Boolean, val lastSeen: Date?, val queue: Int?, val lastError: String?)

object AdminConsole {
    private val db get() = Supabase.client
    const val PAGE = 30

    @Serializable
    private data class AcNameRow(val uid: String, val name: String = "", val phone: String = "", @SerialName("shop_id") val shopId: String = "")

    @Serializable
    private data class AcShopName(val id: String, val address: String = "")

    @Serializable
    private data class AcPrinterRow(
        val id: String,
        val name: String? = null,
        val model: String? = null,
        @SerialName("shop_id") val shopId: String = "",
        val kind: String? = null,
        val transport: String = "",
        @SerialName("agent_id") val agentId: String? = null,
        @SerialName("last_seen") val lastSeen: String? = null,
    )

    @Serializable
    private data class AcAgentRow(
        val uid: String,
        val online: Boolean = false,
        @SerialName("last_seen") val lastSeen: String? = null,
        val queue: Int? = null,
        @SerialName("last_error") val lastError: String? = null,
    )

    @Serializable
    private data class AcDeviceRow(val uid: String, val name: String? = null, @SerialName("shop_id") val shopId: String = "", @SerialName("paired_at") val pairedAt: String? = null)

    @Serializable
    private data class AcPasswordRow(
        val id: String,
        val phone: String = "",
        @SerialName("shop_id") val shopId: String = "",
        @SerialName("created_at") val createdAt: String? = null,
        val status: String = "new",
        @SerialName("self_service") val selfService: Boolean = false,
    )

    @Serializable
    private data class AcLogRow(
        val id: Long,
        val at: String? = null,
        @SerialName("by_uid") val byUid: String? = null,
        val action: String = "",
        val target: String? = null,
        @SerialName("shop_id") val shopId: String? = null,
        val details: JsonElement? = null,
    )

    /** Кількість рядків; null — немає прав або помилка (плитка показує «—»). */
    private suspend fun count(table: String, column: String, where: io.github.jan.supabase.postgrest.query.filter.PostgrestFilterBuilder.() -> Unit = {}): Long? =
        runCatching {
            db.from(table).select(Columns.list(column)) {
                filter { where() }
                count(Count.EXACT)
                limit(1)
            }.countOrNull()
        }.getOrNull()

    private suspend fun shopNames(ids: Collection<String>): Map<String, String> {
        val list = ids.filter { it.isNotBlank() }.distinct()
        if (list.isEmpty()) return emptyMap()
        return runCatching {
            db.from("shops").select(Columns.list("id", "address")) { filter { isIn("id", list) } }.decodeList<AcShopName>()
                .associate { it.id to AdminText.shopShort(it.address) }
        }.getOrDefault(emptyMap())
    }

    private suspend fun userNames(uids: Collection<String>): Map<String, String> {
        val list = uids.filter { it.isNotBlank() }.distinct()
        if (list.isEmpty()) return emptyMap()
        return runCatching {
            db.from("users").select(Columns.list("uid", "name", "phone")) { filter { isIn("uid", list) } }.decodeList<AcNameRow>()
                .associate { it.uid to it.name.ifBlank { it.phone } }
        }.getOrDefault(emptyMap())
    }

    suspend fun overview(): AdminOverview = coroutineScope {
        val pending = async { count("users", "uid") { eq("super_admin", false); eq("approved", false); eq("blocked", false); neq("shop", "") } }
        val passwords = async { count("password_requests", "id") { eq("status", "new") } }
        val approved = async { count("users", "uid") { eq("super_admin", false); eq("approved", true) } }
        val blocked = async { count("users", "uid") { eq("super_admin", false); eq("blocked", true) } }
        val printerCount = async { count("printers", "id") }
        val shops = async { count("shops", "id") }
        val computers = async { count("devices", "uid") }
        val printers = async { runCatching { printers() }.getOrDefault(emptyList()) }
        val stock = async {
            runCatching {
                db.from("meta_stock").select(Columns.list("updated_at", "updated_by", "items", "stores")).decodeList<MetaRow>().firstOrNull()?.info()
            }.getOrNull()
        }
        val recent = async { runCatching { log(limit = 8) }.getOrDefault(emptyList()) }
        AdminOverview(
            pending.await(), passwords.await(), approved.await(), blocked.await(), printerCount.await(),
            printers.await().filter { it.state.broken }, stock.await(), recent.await(), shops.await(), computers.await(),
        )
    }

    /** Журнал дій (admin_log) з іменами: новіші — першими. */
    suspend fun log(limit: Long = PAGE.toLong(), beforeId: Long? = null, action: String? = null): List<AdminLogLine> {
        val rows = db.from("admin_log").select(Columns.list("id", "at", "by_uid", "action", "target", "shop_id", "details")) {
            filter {
                beforeId?.let { lt("id", it) }
                action?.let { eq("action", it) }
            }
            order("id", Order.DESCENDING)
            limit(limit)
        }.decodeList<AcLogRow>()
        val names = userNames(rows.flatMap { listOfNotNull(it.byUid, it.target) })
        val shops = shopNames(rows.mapNotNull { it.shopId })
        return rows.map { r ->
            AdminLogLine(
                r.id, parseTime(r.at), r.action,
                who = r.byUid?.let { names[it] } ?: "Адмін",
                whom = r.target?.takeIf { it.isNotBlank() }?.let { names[it] ?: it },
                shop = r.shopId?.let { shops[it] },
                details = AdminText.detailsText(r.details),
            )
        }
    }

    suspend fun printers(): List<AdminPrinter> {
        val rows = db.from("printers").select(Columns.list("id", "name", "model", "shop_id", "kind", "transport", "agent_id", "last_seen")) {
            order("shop_id", Order.ASCENDING)
            limit(500)
        }.decodeList<AcPrinterRow>()
        val agentIds = rows.filter { it.transport == "agent" }.mapNotNull { it.agentId }.distinct()
        val agents = if (agentIds.isEmpty()) emptyMap() else runCatching {
            db.from("agents").select(Columns.list("uid", "online", "last_seen", "queue", "last_error")) { filter { isIn("uid", agentIds) } }
                .decodeList<AcAgentRow>().associate { it.uid to AgentState(it.online, parseTime(it.lastSeen), it.queue, it.lastError) }
        }.getOrDefault(emptyMap())
        val shops = shopNames(rows.map { it.shopId })
        val now = System.currentTimeMillis()
        return rows.map { p ->
            AdminPrinter(
                p.id, p.name?.ifBlank { null } ?: p.model.orEmpty(), p.model.orEmpty(), p.shopId, shops[p.shopId] ?: p.shopId,
                a4 = p.kind == "a4", transport = p.transport,
                state = AdminText.printerState(p.transport, parseTime(p.lastSeen), p.agentId?.let { agents[it] }, now),
            )
        }
    }

    suspend fun computers(): List<AdminComputer> {
        val rows = db.from("devices").select(Columns.list("uid", "name", "shop_id", "paired_at")) { limit(500) }.decodeList<AcDeviceRow>()
        val shops = shopNames(rows.map { it.shopId })
        return rows.map { AdminComputer(it.uid, it.name?.ifBlank { null } ?: "Комп’ютер", it.shopId, shops[it.shopId] ?: it.shopId, parseTime(it.pairedAt)) }
            .sortedWith(compareBy({ it.shop }, { it.name }))
    }

    /** Товари залишків мережі: пошук за назвою, артикулом, штрихкодом або кодом 1С. */
    suspend fun products(query: String, offset: Int): List<AdminProduct> {
        val q = query.trim()
        return db.from("stock").select(Columns.list("barcode", "name", "code", "article", "q")) {
            if (q.isNotEmpty()) filter {
                val p = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
                or {
                    ilike("name", p)
                    ilike("article", p)
                    ilike("barcode", p)
                    ilike("code", p)
                }
            }
            order("name", Order.ASCENDING)
            range(offset.toLong(), (offset + PAGE - 1).toLong())
        }.decodeList<SbStockRow>().map { AdminProduct(it.barcode, it.name, it.article, it.code, it.q) }
    }

    /** Склади 1С: код → «ЧО NN Місто». */
    suspend fun storeTitles(): Map<String, String> = runCatching {
        db.from("stores").select(Columns.list("code", "name", "city", "shop_id")).decodeList<StoreRow>()
            .associate { it.code to listOf("ЧО ${it.code}", it.city).filter { s -> s.isNotBlank() }.joinToString(" ") }
    }.getOrDefault(emptyMap())

    /** Запити пароля зі всіх магазинів за станом; нові — найсвіжіші першими. */
    suspend fun passwordRequests(status: PasswordStatus): List<AdminPasswordRequest> {
        val rows = db.from("password_requests").select(Columns.list("id", "phone", "shop_id", "created_at", "status", "self_service")) {
            filter { eq("status", status.key) }
            order("created_at", Order.DESCENDING)
            limit(100)
        }.decodeList<AcPasswordRow>()
        val phones = rows.map { it.phone }.distinct()
        val users = if (phones.isEmpty()) emptyList() else runCatching {
            db.from("users").select(Columns.list("uid", "name", "phone", "shop_id")) { filter { isIn("phone", phones) } }.decodeList<AcNameRow>()
        }.getOrDefault(emptyList())
        // Магазини запитів і ті, де номер зареєстрований насправді, — щоб назвати «інший магазин».
        val shops = shopNames(rows.map { it.shopId } + users.map { it.shopId })
        return rows.map { r ->
            val user = users.firstOrNull { it.phone == r.phone && it.shopId == r.shopId }
            val elsewhere = if (user == null) users.firstOrNull { it.phone == r.phone } else null
            val (who, hint) = passwordRequestOwner(user?.name, user != null, elsewhere?.name, elsewhere?.let { shops[it.shopId] ?: it.shopId })
            AdminPasswordRequest(
                r.id, r.phone, r.shopId, shops[r.shopId] ?: r.shopId, parseTime(r.createdAt),
                PasswordStatus.entries.firstOrNull { it.key == r.status } ?: PasswordStatus.NEW,
                uid = user?.uid, who = who, hint = hint, selfService = r.selfService,
            )
        }
    }
}
