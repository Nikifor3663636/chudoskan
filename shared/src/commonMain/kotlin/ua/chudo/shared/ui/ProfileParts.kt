package ua.chudo.shared.ui

import ua.chudo.shared.auth.Employee

/** Версія застосунку, з якою збігається веб (та сама, що versionName в app/build.gradle.kts). */
const val APP_VERSION = "3.3.42"

/** Підпис під ім'ям, як на Android: «Адмін мережі», «Адмін залишків», «Старший продавець · Адмін магазину», «Співробітник». */
fun roleLine(e: Employee): String = when {
    e.superAdmin -> "Адмін мережі"
    e.stockAdmin && e.jobTitle == null && !e.admin -> "Адмін залишків"
    else -> listOfNotNull(e.jobTitle?.title, "Адмін магазину".takeIf { e.admin }).joinToString(" · ").ifEmpty { "Співробітник" }
}

/** «+380 66 123 45 36» → «+380 66 ••• •• 36». */
fun maskPhone(formatted: String): String {
    val parts = formatted.split(' ')
    return if (parts.size == 5 && parts[0] == "+380") "${parts[0]} ${parts[1]} ••• •• ${parts[4]}" else formatted
}

/** «Олена Коваль» → «ОК»; без імені — «?». */
fun initials(name: String): String =
    name.split(Regex("""\s+""")).filter { it.isNotEmpty() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
