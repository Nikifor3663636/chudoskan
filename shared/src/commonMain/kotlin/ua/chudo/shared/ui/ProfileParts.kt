package ua.chudo.shared.ui

import ua.chudo.shared.auth.Employee

/** Версія застосунку, з якою збігається веб (та сама, що versionName в app/build.gradle.kts). */
const val APP_VERSION = "3.3.100"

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

/** Рядок про права внизу входу й «Профілю»: «© 2026 ЧудоСкан. Усі права захищено.» */
fun copyrightLine(year: Int): String = "© $year ЧудоСкан. Усі права захищено."

/** Рік за київським часом (UTC+2, без переходу на літній — для року різниці немає, крім години на Новий рік). */
fun kyivYear(epochMs: Long): Int {
    // Дні від 1970-01-01 → цивільна дата (алгоритм Г. Хіннанта).
    val days = (epochMs + 2 * 3_600_000L).floorDiv(86_400_000L) + 719_468
    val era = days.floorDiv(146_097L)
    val doe = days - era * 146_097
    val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val month = if (mp < 10) mp + 3 else mp - 9
    return (yoe + era * 400 + if (month <= 2) 1 else 0).toInt()
}

/** «© 2026 ЧудоСкан. Усі права захищено.» — дрібно й неяскраво, внизу екрана. */
@androidx.compose.runtime.Composable
@OptIn(kotlin.time.ExperimentalTime::class)
fun CopyrightText(modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier) {
    androidx.compose.material3.Text(
        copyrightLine(kyivYear(kotlin.time.Clock.System.now().toEpochMilliseconds())),
        modifier,
        fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp),
        color = Mine.colors.textTertiary,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}
