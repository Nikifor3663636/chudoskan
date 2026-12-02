package ua.chudo.shared.data

/**
 * Пристрій для журналу входів (`note_app_login`): «iPhone · iOS 18.1 · Safari 18».
 * IP визначає сервер із заголовків запиту — застосунок його не знає й не надсилає.
 */
fun browserLabel(userAgent: String, screen: Screen? = null): String {
    val ua = userAgent
    val system = when {
        "iPad" in ua || "iPhone" in ua -> {
            val device = if ("iPad" in ua) "iPad" else screen?.let(::iphoneModel) ?: "iPhone"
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

/** Екран у точках CSS (будь-яка орієнтація) і щільність пікселів. */
data class Screen(val width: Int, val height: Int, val ratio: Double)

/**
 * Safari не називає модель iPhone (правило Apple) — оцінюємо за розміром екрана: «≈ iPhone 14 Pro / 15 / 16» (≈ — приблизно).
 * Це приблизно: моделі з однаковим екраном не розрізнити, а «Масштаб дисплея» в налаштуваннях змінює розмір.
 */
fun iphoneModel(screen: Screen): String? {
    val short = minOf(screen.width, screen.height)
    val long = maxOf(screen.width, screen.height)
    val dense = screen.ratio >= 2.5
    return when (short to long) {
        320 to 568 -> "iPhone SE (1) / 5s"
        375 to 667 -> "iPhone SE (2–3) / 6–8"
        414 to 736 -> "iPhone 6–8 Plus"
        375 to 812 -> "iPhone X / XS / 11 Pro / 12 mini / 13 mini"
        414 to 896 -> if (dense) "iPhone XS Max / 11 Pro Max" else "iPhone XR / 11"
        390 to 844 -> "iPhone 12 / 13 / 14"
        428 to 926 -> "iPhone 12–13 Pro Max / 14 Plus"
        393 to 852 -> "iPhone 14 Pro / 15 / 15 Pro / 16"
        430 to 932 -> "iPhone 14 Pro Max / 15 Plus / 15 Pro Max / 16 Plus"
        402 to 874 -> "iPhone 16 Pro / 17 / 17 Pro"
        440 to 956 -> "iPhone 16 Pro Max / 17 Pro Max"
        420 to 912 -> "iPhone Air"
        else -> null
    }?.let { "≈ $it" }
}
