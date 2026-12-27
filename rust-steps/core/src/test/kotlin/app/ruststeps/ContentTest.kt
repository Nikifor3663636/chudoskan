package app.ruststeps

import app.ruststeps.core.AppJson
import app.ruststeps.core.Block
import app.ruststeps.core.Lang
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentTest {
    private fun blocks(lang: String, id: String): List<Block> = AppJson.decodeFromString(File(content, "book/$lang/$id.json").readText())

    @Test
    fun `вся книга читается, картинки и ссылки на месте`() {
        val kinds = setOf("h", "p", "code", "cap", "img", "list", "note", "table", "hr")
        fun walk(b: Block, where: String) {
            assertTrue("$where: блок ${b.t}", b.t in kinds)
            if (b.t == "img") assertTrue("$where: нет рисунка ${b.src}", File(content, "img/${b.src}.png").length() > 1000)
            if (b.t == "code") assertTrue("$where: пустой код", b.text.isNotBlank())
            b.r.mapNotNull { it.href }.filter { it.startsWith("book:") }.forEach {
                assertNotNull("$where: ссылка $it", toc.page(it.removePrefix("book:").substringBefore('#')))
            }
            b.items.flatten().forEach { walk(it, where) }
            b.b.forEach { walk(it, where) }
        }
        for (page in toc.all) for (lang in page.words.keys) {
            val all = blocks(lang, page.id)
            assertTrue("$lang/${page.id} пустая", all.isNotEmpty())
            all.forEach { walk(it, "$lang/${page.id}") }
        }
    }

    @Test
    fun `в книге все главы, на русском нет только главы 17`() {
        assertEquals((1..21).map { "$it" }, toc.chapters.mapNotNull { it.num }.filter { it.toIntOrNull() != null })
        assertEquals(listOf("17", "17.1", "17.2", "17.3", "17.4", "17.5", "17.6"), toc.all.filter { !it.has(Lang.RU) }.map { it.num })
        assertTrue(toc.all.all { it.has(Lang.EN) && it.ru != null })
    }

    @Test
    fun `практика есть в каждом разделе глав 1–21`() {
        val covered = practice.tasks.map { it.page }.toSet() + practice.quiz.map { it.page }
        assertEquals(emptyList<String>(), toc.chapters.filter { it.num?.toIntOrNull() != null }.flatMap { it.pages }.map { it.id }.filter { it !in covered })
        assertTrue(practice.quiz.all { q -> q.right.isNotEmpty() && q.shuffled.sorted() == q.options.indices.toList() })
        assertTrue("верный ответ не должен всегда стоять первым", practice.quiz.count { it.shuffled.first() in it.right } < practice.quiz.size * 2 / 3)
    }
}
