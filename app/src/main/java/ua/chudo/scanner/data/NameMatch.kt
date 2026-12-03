package ua.chudo.scanner.data

/**
 * Товар 1С без артикула → товар сайту за назвою. «Роликові ковзани 2E Lumi, розмір 33-36, Зелений» на сайті —
 * «Роликові ковзани 2E Lumi (33-36) (LSW-HA33-GREEN)». Беремо лише однозначний збіг: усі числа й розміри з 1С є в назві
 * (чи артикулі) сайту, колір теж (українською або англійською, як в артикулі), і щонайменше два значущі слова назви.
 * Кілька однаково підходять або жоден — нічого (краще без ціни, ніж чужа ціна).
 */
object NameMatch {
    private val NUMBER = Regex("""(?<![\p{L}\d])\d+(?:[.,]\d+)?(?:\s*[-–xх×*]\s*\d+(?:[.,]\d+)?)*(?![\p{L}\d])""")
    private val WORD = Regex("""[\p{L}\d]+""")
    private val NOISE = setOf("розмір", "розміри", "колір", "кол", "р", "шт", "для", "та", "і", "в", "з", "на", "асорт", "асортименті")

    /** Колір українською → як його пишуть в артикулах сайту. */
    private val COLORS = mapOf(
        "зелений" to "green", "зелена" to "green", "рожевий" to "pink", "рожева" to "pink",
        "синій" to "blue", "синя" to "blue", "блакитний" to "blue", "блакитна" to "blue",
        "фіолетовий" to "violet", "фіолетова" to "violet", "червоний" to "red", "червона" to "red",
        "жовтий" to "yellow", "жовта" to "yellow", "чорний" to "black", "чорна" to "black",
        "білий" to "white", "біла" to "white", "сірий" to "grey", "сіра" to "grey",
        "помаранчевий" to "orange", "помаранчева" to "orange", "бузковий" to "lilac", "бірюзовий" to "turquoise",
    )

    /** Запит до сайту: назва до першої коми (без розміру й кольору), до 6 слів; надто коротка — `null`. */
    fun query(oneC: String): String? {
        val head = oneC.substringBefore(',').trim()
        val words = WORD.findAll(head).map { it.value }.filter { it.lowercase() !in NOISE }.take(6).toList()
        return if (words.size < 2) null else words.joinToString(" ")
    }

    /** Номер єдиного відповідного товару серед [candidates] (назва, артикул); `null` — збігу немає або він не однозначний. */
    fun pick(oneC: String, candidates: List<Pair<String, String?>>): Int? {
        val source = oneC.lowercase()
        val numbers = NUMBER.findAll(source).map { norm(it.value) }.toSet()
        val words = WORD.findAll(source).map { it.value }
            .filter { it.length >= 3 && it.any(Char::isLetter) && it !in NOISE && it !in COLORS }.toSet()
        val colors = WORD.findAll(source).mapNotNull { w -> COLORS[w.value]?.let { w.value to it } }.toList()
        val fits = candidates.indices.filter { i ->
            val (name, article) = candidates[i]
            val text = (name + " " + article.orEmpty()).lowercase()
            val theirNumbers = NUMBER.findAll(text).map { norm(it.value) }.toSet()
            val theirWords = WORD.findAll(text).map { it.value }.toSet()
            numbers.all { it in theirNumbers } &&
                colors.all { (ua, en) -> ua in theirWords || en in text } &&
                words.count { it in theirWords } >= minOf(2, words.size)
        }
        return fits.singleOrNull()
    }

    private fun norm(n: String) = n.replace(" ", "").replace('–', '-').replace('х', 'x').replace('×', 'x').replace('*', 'x').replace(',', '.')
}
