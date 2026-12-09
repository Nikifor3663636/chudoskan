package ua.chudo.shared.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Повідомлення від адміна мережі (`rpc/my_notices`). У веб-версії — вікно при відкритті застосунку. */
data class StaffNotice(val id: Long, val title: String, val body: String)

/** Відповідь `my_notices`; зіпсовані рядки пропускаємо. */
fun parseNotices(body: String): List<StaffNotice> = runCatching {
    Json.parseToJsonElement(body).jsonArray.mapNotNull { item ->
        val row = item.jsonObject
        val id = row["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
        StaffNotice(id, row["title"]?.jsonPrimitive?.contentOrNull.orEmpty(), row["body"]?.jsonPrimitive?.contentOrNull.orEmpty())
    }
}.getOrDefault(emptyList())

/** Що показати: лише новіші за [after], без повторів, за зростанням id. */
fun freshNotices(rows: List<StaffNotice>, after: Long): List<StaffNotice> =
    rows.filter { it.id > after }.distinctBy { it.id }.sortedBy { it.id }
