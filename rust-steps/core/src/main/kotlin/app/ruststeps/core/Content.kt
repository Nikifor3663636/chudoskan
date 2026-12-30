package app.ruststeps.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

/** Язык книги. */
enum class Lang(val code: String) { RU("ru"), EN("en") }

/** Страница книги; у глав есть вложенные [pages]. */
@Serializable
data class Page(
    val id: String,
    val en: String,
    val ru: String? = null,
    /** «4.2», «A»; у предисловия и введения номера нет. */
    val num: String? = null,
    /** Язык → количество слов. Нет языка — нет перевода страницы. */
    val words: Map<String, Int> = emptyMap(),
    val pages: List<Page> = emptyList(),
) {
    fun title(lang: Lang) = if (lang == Lang.RU) ru ?: en else en
    fun has(lang: Lang) = lang.code in words

    /** Примерное время чтения: 170 слов в минуту, текст с кодом читают медленнее обычного. */
    fun minutes(lang: Lang) = ((words[lang.code] ?: words.values.firstOrNull() ?: 0) / 170).coerceAtLeast(1)
}

@Serializable
data class Toc(val en: String, val ru: String, val site: String, val chapters: List<Page>) {
    /** Все страницы по порядку чтения. */
    val all: List<Page> by lazy { chapters.flatMap { listOf(it) + it.pages } }
    private val index by lazy { all.withIndex().associate { it.value.id to it.index } }

    fun page(id: String): Page? = index[id]?.let(all::get)
    fun chapterOf(id: String): Page? = chapters.firstOrNull { c -> c.id == id || c.pages.any { it.id == id } }
    fun next(id: String): Page? = index[id]?.let { all.getOrNull(it + 1) }
    fun previous(id: String): Page? = index[id]?.let { all.getOrNull(it - 1) }
    fun url(id: String) = "$site$id.html"
}

/** Кусок строки: [style] — сумма [BOLD], [ITALIC], [CODE]. */
@Serializable(RunSerializer::class)
data class Run(val text: String, val style: Int = 0, val href: String? = null) {
    companion object {
        const val BOLD = 1
        const val ITALIC = 2
        const val CODE = 4
    }
}

/** В файлах книги кусок записан массивом `[текст, стиль, ссылка?]` — так вдвое короче. */
object RunSerializer : KSerializer<Run> {
    override val descriptor = buildClassSerialDescriptor("Run")

    override fun deserialize(decoder: Decoder): Run {
        val a = (decoder as JsonDecoder).decodeJsonElement().jsonArray
        return Run(a[0].jsonPrimitive.content, a[1].jsonPrimitive.int, a.getOrNull(2)?.jsonPrimitive?.content)
    }

    override fun serialize(encoder: Encoder, value: Run) = (encoder as JsonEncoder).encodeJsonElement(
        buildJsonArray {
            add(JsonPrimitive(value.text))
            add(JsonPrimitive(value.style))
            value.href?.let { add(JsonPrimitive(it)) }
        },
    )
}

/** Блок страницы. Поле [t]: h, p, code, cap, img, list, note, table, hr. */
@Serializable
data class Block(
    val t: String,
    val l: Int = 0,
    val id: String? = null,
    val r: List<Run> = emptyList(),
    val lang: String = "",
    val text: String = "",
    /** Полная программа для запуска, если на странице показана только её часть. */
    val full: String? = null,
    val run: Int = 0,
    val file: String? = null,
    val flags: List<String> = emptyList(),
    val src: String = "",
    val alt: String = "",
    val start: Int? = null,
    val items: List<List<Block>> = emptyList(),
    val b: List<Block> = emptyList(),
    val rows: List<List<List<Run>>> = emptyList(),
) {
    /** Весь текст блока: для поиска. */
    fun plain(): String = when (t) {
        "code" -> text
        "list" -> items.joinToString("\n") { item -> item.joinToString("\n") { it.plain() } }
        "note" -> b.joinToString("\n") { it.plain() }
        "table" -> rows.joinToString("\n") { row -> row.joinToString(" ") { c -> c.joinToString("") { it.text } } }
        else -> r.joinToString("") { it.text }
    }
}

@Serializable
data class Task(
    val id: String,
    val page: String,
    val level: Int,
    val title: String,
    val text: String,
    val hints: List<String>,
    val start: String,
    val solution: String,
    val tests: String,
) {
    val fileName get() = id.replace('-', '_')
}

@Serializable
data class Question(
    val id: String,
    val page: String,
    val q: String,
    val code: String? = null,
    val options: List<String>,
    val right: List<Int>,
    val why: String,
) {
    /** Верный ответ в файле всегда первый — перемешиваем, но для одного вопроса всегда одинаково. */
    val shuffled: List<Int> by lazy { options.indices.shuffled(kotlin.random.Random(id.hashCode())) }
}

/** Шаг темы. Тема — страница книги вместе с вопросами и заданиями к ней: сначала теория, потом вопросы, потом код. */
sealed interface Step {
    val page: String

    data class Theory(override val page: String) : Step
    data class Quiz(val question: Question) : Step {
        override val page get() = question.page
    }
    data class Code(val task: Task) : Step {
        override val page get() = task.page
    }
}

@Serializable
data class Practice(val mark: String, val tasks: List<Task>, val quiz: List<Question>) {
    private val taskById by lazy { tasks.associateBy { it.id } }
    private val quizById by lazy { quiz.associateBy { it.id } }
    private val steps by lazy {
        val questions = quiz.groupBy { it.page }
        val code = tasks.groupBy { it.page }
        (questions.keys + code.keys).associateWith { page ->
            listOf(Step.Theory(page)) + questions[page].orEmpty().map(Step::Quiz) + code[page].orEmpty().map(Step::Code)
        }
    }

    fun task(id: String) = taskById[id]
    fun question(id: String) = quizById[id]
    fun steps(page: String): List<Step> = steps[page] ?: listOf(Step.Theory(page))
}
