package app.ruststeps

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import app.ruststeps.core.Block
import app.ruststeps.core.Lang
import app.ruststeps.ui.book.BlockView
import app.ruststeps.ui.book.Library
import app.ruststeps.ui.book.Reading
import app.ruststeps.ui.book.highlight
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.lightPalette
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Вся книга целиком: каждая страница на каждом языке рисуется, а подсветка не теряет ни буквы. */
@OptIn(ExperimentalTestApi::class)
class BookTest {
    private fun pages(lang: Lang): List<Pair<String, List<Block>>> = runBlocking {
        Stand.toc.all.filter { it.has(lang) }.map { it.id to Library.blocks(it, lang) }
    }

    private fun draw(lang: Lang) {
        val s = Stand(false)
        val pages = pages(lang)
        assertTrue(pages.size > 100)
        s.use {
            runDesktopComposeUiTest(PHONE_W, PHONE_H) {
                var blocks by mutableStateOf(emptyList<Block>())
                val reading = Reading(1f) {}
                var height = 0
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f), LocalApp provides s.app) {
                        Look(desktop = false, dark = false) {
                            val scroll = rememberScrollState()
                            height = scroll.maxValue
                            Column(Modifier.verticalScroll(scroll)) { blocks.forEach { BlockView(it, reading) } }
                        }
                    }
                }
                for ((id, all) in pages) {
                    blocks = all
                    waitForIdle()
                    assertTrue("$id пустая", all.isNotEmpty() && (height > 0 || all.size < 12))
                }
            }
        }
    }

    @Test fun все_русские_страницы_рисуются() = draw(Lang.RU)
    @Test fun все_английские_страницы_рисуются() = draw(Lang.EN)

    @Test fun подсветка_сохраняет_код() {
        val c = lightPalette()
        fun walk(blocks: List<Block>): List<Block> = blocks.flatMap { b -> listOf(b) + walk(b.b) + b.items.flatMap(::walk) }
        val code = Lang.entries.flatMap { pages(it) }.flatMap { walk(it.second) }.filter { it.t == "code" }
        assertTrue(code.size > 1500)
        for (b in code) assertEquals(b.text, highlight(b.text, b.lang, c).text)
        for (t in Stand.practice.tasks) assertEquals(t.solution, highlight(t.solution, "rust", c).text)
    }

    @Test fun подсветка_понимает_трудные_места() {
        val c = lightPalette()
        fun color(code: String, part: String) = highlight(code, "rust", c).let { s ->
            val at = code.indexOf(part)
            s.spanStyles.lastOrNull { it.start <= at && it.end >= at + part.length }?.item?.color ?: c.syntax.plain
        }
        assertEquals("время жизни — не символ", color("fn a<'a>(x: &'a str) {}", "'a"), color("impl<'b> X<'b> {}", "'b"))
        assertEquals(c.syntax.string, color("let c = 'x';", "'x'"))
        assertEquals(c.syntax.string, color("let s = r#\"тут \"кавычки\" внутри\"#; let n = 1;", "\"кавычки\""))
        assertEquals(c.syntax.comment, color("/* снаружи /* внутри */ снова */ let a = 1;", "снова"))
        assertEquals(c.syntax.keyword, color("let mut a = 1;", "mut"))
        assertEquals("слово внутри имени не выделяется", c.syntax.plain, color("letter = 1", "let"))
    }
}
