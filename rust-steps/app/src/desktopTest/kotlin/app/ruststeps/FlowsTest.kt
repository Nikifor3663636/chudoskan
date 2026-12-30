package app.ruststeps

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import app.ruststeps.Stand.Companion.save
import app.ruststeps.core.CodeRunner
import app.ruststeps.core.Lang
import app.ruststeps.core.RunResult
import app.ruststeps.core.Settings
import app.ruststeps.core.Stats
import app.ruststeps.core.Step
import app.ruststeps.core.Store
import app.ruststeps.desktop.LocalRunner
import app.ruststeps.ui.Route
import app.ruststeps.ui.Tab
import app.ruststeps.ui.book.Library
import app.ruststeps.ui.topic.name
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Главные пути по приложению — нажатиями, как их проходит человек. */
@OptIn(ExperimentalTestApi::class)
class FlowsTest {
    private val people = sample(Stand.toc, Stand.practice)

    private fun DesktopComposeUiTest.wait(text: String, seconds: Long = 10) =
        waitUntil("на экране есть «$text»", seconds * 1000) { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.tap(text: String) = onAllNodesWithText(text).onFirst().performClick()

    /** Прокручивает список экрана к тексту; [key] — ключ элемента списка, если текст далеко. */
    private fun DesktopComposeUiTest.scrollTo(text: String, key: String? = null): SemanticsNodeInteraction {
        val list = onAllNodes(hasScrollToNodeAction()).onFirst()
        if (key != null) list.performScrollToKey(key)
        list.performScrollToNode(hasText(text, substring = true))
        return onAllNodesWithText(text, substring = true).onFirst()
    }

    private fun DesktopComposeUiTest.loaded(s: Stand, page: String) = waitUntil("страница $page загружена", 5_000) { Library.loaded(s.app.toc.page(page)!!, Lang.RU) != null }

    @Test fun поиск_открывает_найденное_место() {
        val s = Stand(false, people)
        on(s) {
            onNodeWithContentDescription("Поиск по книге").performClick()
            onNodeWithContentDescription("Слово или фраза").performTextInput("заимствован")
            wait("совпаден")
            save("search")
            onAllNodesWithText("4.2. Ссылки и заимствование", substring = true).onFirst().performClick()
            waitUntil { s.app.nav.top?.route is Route.Read }
            wait("Шаг 1 из")
            assertEquals("ch04-02-references-and-borrowing", (s.app.nav.top!!.route as Route.Read).page)
            onNodeWithContentDescription("Назад").performClick()
            // Возврат из конца списка — туда же, а не к началу.
            val far = Library.found("заимствован", Lang.RU)!!.last().page
            scrollTo(far.name(Lang.RU)).performClick()
            waitUntil { (s.app.nav.top?.route as? Route.Read)?.page == far.id }
            wait("Шаг 1 из")
            onNodeWithContentDescription("Назад").performClick()
            waitForIdle()
            onAllNodesWithText(far.name(Lang.RU), substring = true).onFirst().assertIsDisplayed()
            onNodeWithContentDescription("Назад").performClick()
            onNodeWithContentDescription("Поиск по книге").performClick()
            onNodeWithContentDescription("Слово или фраза").performTextInput("ещё раз")
            wait("совпаден")
            val yo = Library.found("ещё раз", Lang.RU)!!.size
            onNodeWithContentDescription("Слово или фраза").performTextReplacement("еще раз")
            waitUntil { Library.found("еще раз", Lang.RU)?.size == yo }
            onNodeWithContentDescription("Слово или фраза").performTextReplacement("ъъъ")
            wait("Ничего не найдено")
        }
    }

    @Test fun тема_проходится_от_теории_до_следующей_темы() {
        val sure = object : CodeRunner {
            override val where = "Стенд"
            override suspend fun run(program: String, test: Boolean) = RunResult(RunResult.Kind.OK, where = where)
        }
        val s = Stand(false, runner = sure)
        val page = "ch03-01-variables-and-mutability"
        val steps = Stand.practice.steps(page)
        on(s) {
            s.app.store.open(page)
            waitForIdle()
            tap("Продолжить")
            loaded(s, page)
            assertEquals(Tab.PLAN, s.app.nav.tab)
            scrollTo("Начать практику", "next").performClick()
            for (step in steps.drop(1)) {
                waitForIdle()
                when (step) {
                    is Step.Quiz -> {
                        assertEquals(Route.Ask(step.question.id), s.app.nav.top!!.route)
                        step.question.right.forEach { onAllNodesWithText(step.question.options[it].replace("`", "")).onFirst().performClick() }
                        tap("Ответить")
                    }
                    is Step.Code -> {
                        assertEquals(Route.Solve(step.task.id), s.app.nav.top!!.route)
                        tap("Проверить")
                    }
                    is Step.Theory -> error("теория — всегда первый шаг")
                }
                wait("Верно")
                tap(if (step == steps.last()) "Следующая тема" else "Продолжить")
            }
            waitForIdle()
            assertTrue(steps.all { Stats.done(s.app.store.value, it) })
            assertEquals(Route.Read(s.app.toc.next(page)!!.id), s.app.nav.top!!.route)
            // Сколько бы шагов ни прошли, «Назад» сразу ведёт к плану.
            onNodeWithContentDescription("Назад").performClick()
            wait("Учебный план")
            save("plan-after-topic")
        }
    }

    @Test fun вопрос_прощает_ошибку_и_помнит_верный_ответ() {
        val s = Stand(false)
        val q = Stand.practice.quiz.first { it.page == "ch03-01-variables-and-mutability" && it.right.size == 1 }
        on(s) {
            s.app.nav.open(Route.Ask(q.id), Tab.PLAN)
            waitForIdle()
            tap(q.options[q.options.indices.first { it !in q.right }].replace("`", ""))
            tap("Ответить")
            wait("Неверно")
            assertFalse(s.app.store.value.quiz[q.id]!!.v)
            save("quiz-wrong")
            tap("Попробовать ещё раз")
            tap(q.options[q.right.first()].replace("`", ""))
            tap("Ответить")
            wait("Верно")
            assertTrue(s.app.store.value.quiz[q.id]!!.v)
            save("quiz-right")
        }
    }

    @Test fun задание_проверяет_настоящий_компилятор() {
        assumeTrue("нужен rustc", LocalRunner.find() != null)
        val s = Stand(false)
        on(s) {
            s.app.nav.open(Route.Solve("ch03-01-a"), Tab.PRACTICE)
            tap("Проверить")
            wait("Не компилируется", 40)
            save("task-compile-error")
            assertFalse(s.app.store.value.isDone("ch03-01-a"))
            onNodeWithContentDescription("Редактор кода").performTextReplacement(Stand.practice.task("ch03-01-a")!!.solution.replace("+= 2", "+= 5"))
            tap("Проверить")
            wait("Пройдено тестов: 0 из 1", 40)
            save("task-test-failed")
            onNodeWithContentDescription("Редактор кода").performTextReplacement(Stand.practice.task("ch03-01-a")!!.solution)
            tap("Проверить")
            wait("Верно", 40)
            save("task-solved")
            assertTrue(s.app.store.value.isDone("ch03-01-a"))
            assertTrue("mut visitors" in s.app.store.value.code["ch03-01-a"]!!.v!!)
        }
    }

    @Test fun набранный_код_сразу_в_прогрессе() {
        val s = Stand(false)
        val id = "ch03-01-a"
        fun code() = s.app.store.value.code[id]?.v
        on(s) {
            s.app.nav.open(Route.Solve(id), Tab.PRACTICE)
            waitForIdle()
            assertNull("открыть — ещё не значит изменить", code())
            val field = onNodeWithContentDescription("Редактор кода")
            field.performTextReplacement("")
            field.performClick()
            val insert = field.fetchSemanticsNode().config[SemanticsActions.InsertTextAtCursor].action!!
            val line = "fn main() { let word = \"да\"; println!(\"{word}\"); }"
            for (letter in line) {
                runOnIdle { insert(AnnotatedString("$letter")) }
                mainClock.advanceTimeByFrame()
            }
            waitForIdle()
            assertEquals(line, code())

            // Пока экран открыт, то же задание дописали в RustRover, и код пришёл с ПК.
            val pc = Store(File(s.dir, "pc.json"), "pc").apply { merge(s.app.store.value); setCode(id, "fn main() {}") }
            runOnIdle { s.app.store.merge(pc.value) }
            wait("fn main() {}")
            // Последняя буква перед уходом с экрана не теряется.
            runOnIdle { insert(AnnotatedString("!")); s.app.nav.back() }
            waitForIdle()
            assertEquals("fn main() {}!", code())
        }
    }

    @Test fun подсказки_и_решение_открываются_по_просьбе() {
        val s = Stand(true, people)
        val task = Stand.practice.tasks.first { it.hints.size > 1 }
        on(s, 1280, 820, 1f) {
            s.app.nav.open(Route.Solve(task.id), Tab.PRACTICE)
            onNodeWithText("Подсказка 1 из ${task.hints.size}").performClick()
            wait(task.hints[0].substringBefore('`').take(20))
            onNodeWithText("Показать решение").performClick()
            if (!s.app.store.value.isDone(task.id)) {
                wait("Показать решение?")
                save("ask")
                tap("Показать")
            }
            wait("Одно из решений")
            save("task-help")
        }
    }

    @Test fun диаграмма_показывает_цифры_дня() {
        for (theme in listOf(Settings.Theme.LIGHT, Settings.Theme.DARK)) {
            val s = Stand(true, people, theme = theme)
            on(s, 1100, 900, 1f) {
                s.app.nav.select(Tab.PROGRESS)
                val chart = onNode(hasContentDescription("Время занятий по дням", substring = true))
                chart.performTouchInput { click(Offset(width * 0.5f, height * 0.6f)) }
                wait("RustRover")
                save("chart-week-${theme.name.lowercase()}")
                onNodeWithText("Месяц").performClick()
                waitForIdle()
                save("chart-month-${theme.name.lowercase()}")
                onNodeWithContentDescription("Показать таблицей").performClick()
                wait("Минуты")
                save("chart-table-${theme.name.lowercase()}")
            }
        }
    }

    @Test fun страница_отмечается_и_настраивается() {
        val s = Stand(false)
        val page = "ch03-02-data-types"
        on(s) {
            s.app.nav.open(Route.Read(page), Tab.PLAN)
            loaded(s, page)
            onNodeWithContentDescription("Поставить закладку").performClick()
            assertTrue(s.app.store.value.isMarked(page))
            save("read-toast")
            scrollTo("Моя заметка", "note")
            onNodeWithContentDescription("Что важно запомнить", substring = true).performTextInput("Целые по умолчанию i32")
            assertEquals("Целые по умолчанию i32", s.app.store.value.note(page))
            save("read-end")
            scrollTo("Отметить прочитанной", "next").performClick()
            assertTrue(s.app.store.value.isRead(page))
            wait("Снять отметку")
            onNodeWithContentDescription("Вид страницы").performClick()
            wait("Размер текста")
            save("read-options")
            onNodeWithContentDescription("Крупнее").performClick()
            onNodeWithText("English").performClick()
            assertEquals(Lang.EN, s.app.settings.value.lang)
            assertTrue(s.app.settings.value.textScale > 1f)
            s.app.overlay.closeSheet()
            s.app.nav.open(Route.Saved, Tab.PLAN)
            waitForIdle()
            onNodeWithText("Целые по умолчанию i32").assertIsDisplayed()
            save("saved")
        }
    }

    @Test fun код_со_страницы_запускается() {
        assumeTrue("нужен rustc", LocalRunner.find() != null)
        val s = Stand(true)
        val page = "ch01-02-hello-world"
        on(s, 1280, 820, 1f) {
            s.app.nav.open(Route.Read(page), Tab.PLAN)
            loaded(s, page)
            onAllNodes(hasScrollToNodeAction())[1].performScrollToNode(hasContentDescription("Запустить"))
            onAllNodes(hasContentDescription("Запустить")).onFirst().performClick()
            wait("Вывод · Этот компьютер", 20)
            assertEquals("программа, терминал и её вывод", true, onAllNodesWithText("Привет, мир!", substring = true).fetchSemanticsNodes().size >= 2)
            save("run-output")
        }
    }

    @Test fun без_проверяющего_приложение_честно_говорит_об_этом() {
        val offline = object : CodeRunner {
            override val where = "Rust Playground"
            override suspend fun run(program: String, test: Boolean) = RunResult(RunResult.Kind.UNAVAILABLE, output = "Нет интернета. Проверьте сеть или подключите ПК.")
        }
        val s = Stand(false, runner = offline)
        on(s) {
            s.app.nav.open(Route.Solve("ch03-01-a"), Tab.PRACTICE)
            tap("Проверить")
            wait("Проверить не удалось")
            save("task-offline")
            assertNull(s.app.store.value.tries["ch03-01-a"])
        }
    }

    @Test fun настройки_меняются_и_сохраняются() {
        val s = Stand(false, people)
        on(s) {
            s.app.nav.select(Tab.SETTINGS)
            scrollTo("Цель на день").performClick()
            wait("Сколько минут в день")
            save("goal")
            tap("45")
            waitForIdle()
            assertEquals(45, s.app.store.value.goalMinutes)
            s.app.overlay.closeSheet()
            scrollTo("Тёмная").performClick()
            assertEquals(Settings.Theme.DARK, s.app.settings.value.theme)
            waitForIdle()
            save("settings-dark")
            s.app.nav.open(Route.About, Tab.SETTINGS)
            waitForIdle()
            save("about")
        }
    }

    @Test fun телефон_предлагает_ввести_код_если_сканера_нет() {
        var trouble: Exception = Phone.ScannerLoading()
        val s = Stand(false, scanner = { throw trouble })
        on(s) {
            s.app.nav.select(Tab.SETTINGS)
            tap("Сканировать QR-код")
            wait("Google Play ещё загружает сканер")
            save("pair-sheet")
            // Попробовать снова можно прямо отсюда.
            trouble = IllegalStateException()
            onAllNodesWithText("Сканировать QR-код").onLast().performClick()
            wait("Сканер на этом телефоне недоступен")
            onNodeWithContentDescription("Код: XXXX", substring = true).performTextInput("abcd-efgh-jkmn-pqrs")
            waitForIdle()
            onAllNodesWithText("Подключить").onFirst().assertIsEnabled()
        }
    }
}
