package ua.chudo.shared.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * «Технічна перерва» (`rpc/maintenance_state`): адмін мережі вмикає її у вебадмінці.
 * [bypass] — перерва мене не стосується (адмін мережі). Сервер у цей час і так не віддає даних.
 */
data class Maintenance(val active: Boolean, val message: String, val bypass: Boolean) {
    /** Показати екран перерви замість застосунку. */
    val blocks: Boolean get() = active && !bypass
    val text: String get() = message.ifBlank { MAINTENANCE_DEFAULT }
}

const val MAINTENANCE_DEFAULT = "Проводимо технічні роботи. Спробуйте трохи пізніше."

/** Відповідь PostgREST — масив з одного рядка; незрозуміла відповідь — null (тоді не заважаємо працювати). */
fun parseMaintenance(body: String): Maintenance? = runCatching {
    val row = Json.parseToJsonElement(body).jsonArray.firstOrNull()?.jsonObject ?: return null
    Maintenance(
        active = row["active"]?.jsonPrimitive?.booleanOrNull ?: return null,
        message = row["message"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        bypass = row["bypass"]?.jsonPrimitive?.booleanOrNull ?: false,
    )
}.getOrNull()
