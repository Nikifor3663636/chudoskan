package ua.chudo.scanner.data

import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Картка співробітника в адмінці застосунку — як у вебадмінці: дії, ролі в мережі, права за функціями,
// доступ, перевід, посада, ПІБ, входи й пристрій, останні дії щодо людини.

/** Анкета з усіма полями доступу (public.users). */
@Serializable
data class StaffCardRow(
    val uid: String,
    val name: String = "",
    val phone: String = "",
    val shop: String = "",
    @SerialName("shop_id") val shopId: String = "",
    val region: String = "",
    val approved: Boolean = false,
    val admin: Boolean = false,
    val blocked: Boolean = false,
    @SerialName("super_admin") val superAdmin: Boolean = false,
    @SerialName("stock_admin") val stockAdmin: Boolean = false,
    @SerialName("job_title") val jobTitle: String = "",
    val leadership: Boolean? = null,
    @SerialName("audit_access") val auditAccess: Boolean? = null,
    @SerialName("stock_counts") val stockCounts: Boolean? = null,
    @SerialName("highlight_counts") val highlightCounts: Boolean? = null,
)

@Serializable
data class PermOverride(val perm: String, val allowed: Boolean)

/** Рядок «Права в застосунку»: що діє зараз і чи це окрема позначка, а не типове для посади. */
data class PermRow(val perm: String, val label: String, val allowed: Boolean, val custom: Boolean)

/** Дія над анкетою (як staffActions у вебадмінці). */
enum class StaffCardAction(val log: String, val title: String) {
    APPROVE("approve", "Підтвердити"),
    UNBLOCK("unblock", "Розблокувати"),
    MAKE_ADMIN("makeAdmin", "Зробити адміном магазину"),
    DROP_ADMIN("removeAdmin", "Зняти адміна магазину"),
    BLOCK("block", "Заблокувати"),
}

data class StaffCard(
    val person: StaffCardRow,
    val overrides: List<PermOverride>?,
    val history: List<AdminLogLine>,
    val live: LiveRow?,
    val sessions: List<LoginEvent>?,
    val owners: List<String>,
    val amOwner: Boolean,
)

/** Чисті правила картки — перевіряються тестами. */
object StaffRules {
    val PERMISSIONS = listOf(
        "scan" to "Сканування й пошук товару", "stock_own" to "Залишки свого магазину", "stock_network" to "Залишки всієї мережі",
        "cart" to "Кошик покупця", "cashier" to "Каса: «Показати касиру»", "orders_pick" to "Збирати замовлення",
        "orders_issue" to "Видавати замовлення", "print_single" to "Друк цінника", "print_batch" to "Пакетний друк цінників",
        "offline" to "Робота без інтернету", "printers" to "Принтери магазину", "shop_team" to "Колектив магазину",
        "block_staff" to "Блокувати співробітників",
    )

    /** Типові права посади — як app.default_perms у базі. */
    fun defaultPerms(job: String?): Set<String> {
        val seller = listOf("scan", "stock_own", "cart", "orders_pick", "print_single", "offline")
        val cashier = seller + listOf("cashier", "orders_issue")
        val senior = cashier + listOf("stock_network", "print_batch", "printers")
        return when (job) {
            "manager" -> senior + listOf("shop_team", "block_staff")
            "senior" -> senior
            "cashier" -> cashier
            else -> seller
        }.toSet()
    }

    fun permissionRows(job: String?, overrides: List<PermOverride>): List<PermRow> {
        val base = defaultPerms(job)
        val own = overrides.associate { it.perm to it.allowed }
        return PERMISSIONS.map { (perm, label) ->
            val fallback = perm in base
            val allowed = own[perm] ?: fallback
            PermRow(perm, label, allowed, custom = perm in own && own[perm] != fallback)
        }
    }

    /** Що передати в set_staff_permission, щоб право стало [allowed]: збіг із посадою — null (прибрати позначку). */
    fun permissionValue(job: String?, perm: String, allowed: Boolean): Boolean? =
        if ((perm in defaultPerms(job)) == allowed) null else allowed

    /** Себе не змінюють; адміна мережі змінює лише адмін мережі; заблокованого — лише розблокувати. */
    fun actions(p: StaffCardRow, meUid: String, meSuper: Boolean): List<StaffCardAction> {
        if (p.uid == meUid || (p.superAdmin && !meSuper)) return emptyList()
        if (p.blocked) return listOf(StaffCardAction.UNBLOCK)
        return buildList {
            if (!p.approved) add(StaffCardAction.APPROVE)
            else if (!p.superAdmin) add(if (p.admin) StaffCardAction.DROP_ADMIN else StaffCardAction.MAKE_ADMIN)
            add(StaffCardAction.BLOCK)
        }
    }

    fun question(a: StaffCardAction, name: String): String = when (a) {
        StaffCardAction.APPROVE -> "Підтвердити доступ для $name?"
        StaffCardAction.UNBLOCK -> "Розблокувати $name? Доступ відкриється знову."
        StaffCardAction.BLOCK -> "Заблокувати $name? Вхід закриється на всіх пристроях одразу. Історію дій буде збережено."
        StaffCardAction.MAKE_ADMIN -> "Зробити $name адміном магазину? З’явиться доступ до співробітників і принтерів магазину."
        StaffCardAction.DROP_ADMIN -> "Зняти з $name права адміна магазину?"
    }

    fun role(p: StaffCardRow): String = when {
        p.superAdmin -> "Адмін мережі"
        p.stockAdmin -> "Адмін залишків"
        p.admin -> "Адмін магазину"
        else -> "Консультант"
    }

    fun status(p: StaffCardRow): String = when {
        p.blocked -> "Заблоковано"
        p.approved -> "Активний"
        else -> "Очікує"
    }

    /** ПІБ з поля вводу: зайві пробіли прибрано (як set_staff_name). */
    fun cleanName(v: String): String = v.replace(Regex("\\s+"), " ").trim()

    fun nameError(v: String): String? {
        val n = cleanName(v)
        return when {
            n.length < 2 -> "Введіть прізвище та ім’я."
            n.length > 200 -> "Задовге ПІБ — до 200 символів."
            else -> null
        }
    }
}

object AdminStaff {
    private val db get() = Supabase.client

    private val CARD_COLUMNS = Columns.list(
        "uid", "name", "phone", "shop", "shop_id", "region", "approved", "admin", "blocked", "super_admin", "stock_admin", "job_title",
        "leadership", "audit_access", "stock_counts", "highlight_counts",
    )

    @Serializable
    private data class TargetLog(
        val id: Long,
        val at: String? = null,
        @SerialName("by_uid") val byUid: String? = null,
        val action: String = "",
        val details: kotlinx.serialization.json.JsonElement? = null,
    )

    @Serializable
    private data class WhoRow(val uid: String, val name: String = "", val phone: String = "")

    suspend fun card(uid: String): StaffCard = coroutineScope {
        val person = async {
            runCatching { db.from("users").select(CARD_COLUMNS) { filter { eq("uid", uid) } }.decodeList<StaffCardRow>().firstOrNull() }.getOrNull()
                // Стара база без колонок доступу — основні поля.
                ?: db.from("users").select { filter { eq("uid", uid) } }.decodeList<StaffCardRow>().first()
        }
        val overrides = async {
            runCatching { db.from("staff_permissions").select(Columns.list("perm", "allowed")) { filter { eq("uid", uid) } }.decodeList<PermOverride>() }.getOrNull()
        }
        val history = async { runCatching { targetHistory(uid) }.getOrDefault(emptyList()) }
        val live = async { runCatching { AdminSecurity.live().firstOrNull { it.uid == uid } }.getOrNull() }
        val sessions = async { runCatching { SupabaseUsers.logins(uid, 10) }.getOrNull() }
        val owners = async { runCatching { db.postgrest.rpc("network_owner_uids").decodeList<String>() }.getOrDefault(emptyList()) }
        val amOwner = async { runCatching { db.postgrest.rpc("am_network_owner").decodeAs<Boolean>() }.getOrDefault(false) }
        StaffCard(person.await(), overrides.await(), history.await(), live.await(), sessions.await(), owners.await(), amOwner.await())
    }

    private suspend fun targetHistory(uid: String): List<AdminLogLine> {
        val rows = db.from("admin_log").select(Columns.list("id", "at", "by_uid", "action", "details")) {
            filter { eq("target", uid) }
            order("id", Order.DESCENDING)
            limit(8)
        }.decodeList<TargetLog>()
        val uids = rows.mapNotNull { it.byUid }.distinct()
        val names = if (uids.isEmpty()) emptyMap() else runCatching {
            db.from("users").select(Columns.list("uid", "name", "phone")) { filter { isIn("uid", uids) } }.decodeList<WhoRow>()
                .associate { it.uid to it.name.ifBlank { it.phone } }
        }.getOrDefault(emptyMap())
        return rows.map { AdminLogLine(it.id, parseTime(it.at), it.action, it.byUid?.let { u -> names[u] } ?: "Адмін", null, null, AdminText.detailsText(it.details)) }
    }

    /** Дія над анкетою з умовою на blocked — щоб не перезаписати чужу зміну; і запис у журнал. */
    suspend fun act(person: StaffCardRow, action: StaffCardAction, meUid: String) {
        val now = java.time.OffsetDateTime.now().toString()
        val patch = buildJsonObject {
            when (action) {
                StaffCardAction.APPROVE -> { put("approved", true); put("approved_by", meUid) }
                StaffCardAction.UNBLOCK -> { put("approved", true); put("approved_by", meUid); put("blocked", false) }
                StaffCardAction.BLOCK -> { put("blocked", true); put("approved", false); put("admin", false) }
                StaffCardAction.MAKE_ADMIN -> put("admin", true)
                StaffCardAction.DROP_ADMIN -> put("admin", false)
            }
            put("changed_at", now)
        }
        val changed = db.from("users").update(patch) {
            select(Columns.list("uid"))
            filter { eq("uid", person.uid); eq("blocked", action == StaffCardAction.UNBLOCK) }
        }.decodeList<WhoRow>()
        if (changed.isEmpty()) error("Запис змінився або у вас немає доступу. Оновіть картку.")
        runCatching { SupabaseUsers.log(action.log, person.uid, person.shopId, null) }
    }

    suspend fun setPermission(uid: String, perm: String, allowed: Boolean?) {
        db.postgrest.rpc("set_staff_permission", buildJsonObject {
            put("p_uid", uid); put("p_perm", perm)
            if (allowed == null) put("p_allowed", JsonNull) else put("p_allowed", allowed)
        })
    }

    suspend fun setAccess(uid: String, leadership: Boolean? = null, auditAccess: Boolean? = null) {
        db.postgrest.rpc("set_staff_access", buildJsonObject {
            put("p_uid", uid)
            if (leadership == null) put("p_leadership", JsonNull) else put("p_leadership", leadership)
            if (auditAccess == null) put("p_audit_access", JsonNull) else put("p_audit_access", auditAccess)
        })
    }

    suspend fun setStockCounts(uid: String, on: Boolean) {
        db.postgrest.rpc("set_staff_stock_counts", buildJsonObject { put("p_uid", uid); put("p_on", on) })
    }

    suspend fun setHighlightCounts(uid: String, on: Boolean) {
        db.postgrest.rpc("set_staff_highlight_counts", buildJsonObject { put("p_uid", uid); put("p_on", on) })
    }

    /** role: "super" — адмін мережі (лише власник), "stock" — адмін залишків. */
    suspend fun setNetworkRole(uid: String, role: String, on: Boolean) {
        db.postgrest.rpc("set_network_role", buildJsonObject { put("p_uid", uid); put("p_role", role); put("p_on", on) })
    }

    suspend fun setJob(person: StaffCardRow, job: JobTitle?) {
        SupabaseUsers.setJobTitle(person.uid, job)
        runCatching { SupabaseUsers.log("jobTitle", person.uid, person.shopId, job?.title ?: "Без посади") }
    }

    /** Перевести в інший магазин: права адміна старого магазину знімаються. */
    suspend fun transfer(person: StaffCardRow, shop: ShopDoc, meUid: String) {
        val changed = db.from("users").update(buildJsonObject {
            put("shop_id", shop.id); put("shop", shop.address); put("region", shop.region); put("admin", false)
            put("approved_by", meUid); put("changed_at", java.time.OffsetDateTime.now().toString())
        }) {
            select(Columns.list("uid"))
            filter { eq("uid", person.uid) }
        }.decodeList<WhoRow>()
        if (changed.isEmpty()) error("Немає прав перевести цього співробітника.")
        runCatching {
            SupabaseUsers.log("transfer", person.uid, shop.id, "з «${AdminText.shopShort(person.shop).ifBlank { person.shopId }}» у «${AdminText.shopShort(shop.address)}»")
        }
    }
}
