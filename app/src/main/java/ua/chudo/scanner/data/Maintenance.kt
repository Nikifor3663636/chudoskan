package ua.chudo.scanner.data

import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.Serializable

/**
 * «Технічна перерва» (`rpc/maintenance_state`): адмін мережі вмикає її у вебадмінці.
 * [bypass] — перерва мене не стосується (адмін мережі). Сервер у цей час і так не віддає даних.
 */
@Serializable
data class Maintenance(val active: Boolean = false, val message: String? = null, val bypass: Boolean = false) {
    /** Показати екран перерви замість застосунку. */
    val blocks: Boolean get() = active && !bypass
    val text: String get() = message?.takeIf { it.isNotBlank() } ?: MAINTENANCE_DEFAULT
}

const val MAINTENANCE_DEFAULT = "Проводимо технічні роботи. Спробуйте трохи пізніше."

/** Перший рядок відповіді; порожньо — null (тоді не заважаємо працювати). */
fun maintenanceOf(rows: List<Maintenance>): Maintenance? = rows.firstOrNull()

object MaintenanceCheck {
    /** Запит до сервера: з сеансом — від співробітника, без нього — анонімно (ключ застосунку). */
    suspend fun load(): Maintenance? =
        if (!Backend.isSupabase) null
        else maintenanceOf(Supabase.client.postgrest.rpc("maintenance_state").decodeList<Maintenance>())
}
