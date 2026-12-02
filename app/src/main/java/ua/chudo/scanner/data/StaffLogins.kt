package ua.chudo.scanner.data

import java.util.Date

/** Вхід співробітника з журналу безпеки (security_events): коли, звідки, з якого пристрою. */
data class LoginEvent(val at: Date?, val action: String, val ip: String?, val device: String?)

/**
 * Для адміна мережі в застосунку — те саме, що у вебадмінці: входи й пристрій співробітника,
 * зміна ПІБ і галочки мережі («Показувати кількість», «Показувати ціну магазину»).
 */
object StaffLogins {
    /** Події входу, які показує картка співробітника. */
    val ACTIONS = listOf("session.allowed", "session.denied", "session.revoked", "session.web", "session.app")

    fun title(action: String): String = when (action) {
        "session.allowed" -> "Вхід з телефону"
        "session.denied" -> "Вхід заборонено"
        "session.revoked" -> "Сеанс завершено"
        "session.web" -> "Вхід у вебадмінку"
        "session.app" -> "Вхід з iPhone / вебу"
        else -> action
    }

    /** «02.12.2026 19:48 · IP 203.0.113.7 · iPhone · iOS 18.1 · Safari 18». */
    fun line(e: LoginEvent, format: (Date) -> String): String =
        listOfNotNull(e.at?.let(format), e.ip?.takeIf { it.isNotBlank() }?.let { "IP $it" }, e.device?.takeIf { it.isNotBlank() })
            .joinToString(" · ")

    /** ПІБ з поля вводу: зайві пробіли прибрано (так само робить сервер, set_staff_name). */
    fun cleanName(value: String): String = value.trim().replace(Regex("\\s+"), " ")

    /** Що не так з ПІБ; `null` — можна зберігати. */
    fun nameError(value: String): String? {
        val name = cleanName(value)
        return when {
            name.length < 2 -> "Введіть прізвище та ім’я."
            name.length > 200 -> "Задовге ПІБ — до 200 символів."
            else -> null
        }
    }
}

/** Галочка мережі в «Налаштування мережі»: як читати й змінювати на сервері і що пояснити адміну. */
enum class NetworkSetting(val title: String, val read: String, val write: String, val on: String, val off: String) {
    STOCK_COUNTS(
        "Показувати кількість співробітникам", "stock_counts_setting", "set_stock_counts_visible",
        "Співробітники й адміни магазинів бачать, скільки штук у магазині.",
        "Співробітники бачать лише «є» / «немає». Ви й адмін залишків бачите кількість завжди.",
    ),
    STORE_PRICES(
        "Показувати ціну магазину співробітникам", "store_prices_setting", "set_store_prices_visible",
        "Співробітники бачать на картці ціну в магазині поруч із ціною сайту.",
        "Співробітники бачать лише ціну інтернет-магазину. Ви, адмін залишків і «Керівництво» бачите ціну магазину завжди.",
    ),
    ;

    fun text(visible: Boolean) = if (visible) on else off
}
