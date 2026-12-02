package ua.chudo.shared.data

/**
 * Пристрій для журналу входів (`note_app_login`): «iPhone · iOS 18.1 · Safari 18».
 * IP визначає сервер із заголовків запиту — застосунок його не знає й не надсилає.
 */
fun browserLabel(userAgent: String): String {
    val ua = userAgent
    val system = when {
        "iPad" in ua || "iPhone" in ua -> {
            val device = if ("iPad" in ua) "iPad" else "iPhone"
            Regex("""OS (\d+)[_.](\d+)""").find(ua)?.let { "$device · iOS ${it.groupValues[1]}.${it.groupValues[2]}" } ?: device
        }
        "Android" in ua -> Regex("""Android (\d+(?:\.\d+)?)""").find(ua)?.let { "Android ${it.groupValues[1]}" } ?: "Android"
        "Windows" in ua -> "Windows"
        "Mac OS X" in ua || "Macintosh" in ua -> "Mac"
        "Linux" in ua -> "Linux"
        else -> null
    }
    val apple = "iPhone" in ua || "iPad" in ua
    val browser = listOf(
        Regex("""EdgA?/(\d+)""") to "Edge", Regex("""OPR/(\d+)""") to "Opera", Regex("""(?:Firefox|FxiOS)/(\d+)""") to "Firefox",
        Regex("""CriOS/(\d+)""") to "Chrome", Regex("""Chrome/(\d+)""") to "Chrome", Regex("""Version/(\d+)[^ ]* .*Safari""") to "Safari",
    ).firstNotNullOfOrNull { (re, name) -> re.find(ua)?.let { "$name ${it.groupValues[1]}" } }
        ?: if (apple && "AppleWebKit" in ua) "Safari" else "Браузер"
    return listOfNotNull(system, browser).joinToString(" · ").take(80)
}
