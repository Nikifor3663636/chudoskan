package ua.chudo.shared.auth

/** Посада в магазині (users.job_title), як на Android. */
enum class JobTitle(val code: String, val title: String) {
    MANAGER("manager", "Керуючий"),
    SENIOR("senior", "Старший продавець"),
    SELLER("seller", "Продавець"),
    CASHIER("cashier", "Касир"),
    ;

    companion object {
        fun of(code: String?): JobTitle? = entries.firstOrNull { it.code == code }
    }
}

/** Відповідь `request_password_reset` (supabase/migrations/…_password_requests.sql). */
enum class ResetRequestResult {
    OK, TOO_SOON, TOO_MANY, BAD_PHONE, BAD_SHOP;

    companion object {
        fun parse(raw: String): ResetRequestResult = when (raw.trim().trim('"')) {
            "ok" -> OK
            "too_soon" -> TOO_SOON
            "too_many" -> TOO_MANY
            "bad_phone" -> BAD_PHONE
            "bad_shop" -> BAD_SHOP
            else -> error("Невідома відповідь сервера: $raw")
        }
    }
}

/** Повідомлення під кнопкою «Надіслати запит»; `null` — запит прийнято. */
fun ResetRequestResult.problem(): String? = when (this) {
    ResetRequestResult.OK -> null
    ResetRequestResult.TOO_SOON -> "Запит з цього номера вже надіслано. Повторити можна за 10 хвилин."
    ResetRequestResult.TOO_MANY -> "Забагато запитів у цей магазин. Спробуй за годину або звернись до адміна особисто."
    ResetRequestResult.BAD_PHONE -> "Введи номер повністю: +380 XX XXX XX XX."
    ResetRequestResult.BAD_SHOP -> "Цей магазин ще не зареєстрований у застосунку. Обери свій магазин."
}

/** Номер у форматі бази: 9 цифр після +380 → «+380XXXXXXXXX», інакше `null`. */
fun resetPhone(digits: String): String? = digits.filter(Char::isDigit).takeIf { it.length == 9 }?.let { "+380$it" }
