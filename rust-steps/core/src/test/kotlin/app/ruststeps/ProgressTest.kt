package app.ruststeps

import app.ruststeps.core.AppJson
import app.ruststeps.core.Lang
import app.ruststeps.core.Place
import app.ruststeps.core.Progress
import app.ruststeps.core.Spent
import app.ruststeps.core.Stamped
import app.ruststeps.core.Stats
import app.ruststeps.core.Step
import app.ruststeps.core.Store
import app.ruststeps.core.TimeTracker
import app.ruststeps.core.merge
import java.io.File
import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressTest {
    private fun random(r: Random): Progress {
        fun <T> map(make: () -> T) = (0 until r.nextInt(4)).associate { "k${r.nextInt(4)}" to make() }
        fun <T> stamped(v: T) = Stamped(v, r.nextLong(5))
        return Progress(
            read = map { stamped(r.nextBoolean()) },
            marks = map { stamped(r.nextBoolean()) },
            notes = map { stamped("n${r.nextInt(3)}") },
            place = map { stamped(Place(r.nextInt(3), "ru")) },
            last = if (r.nextBoolean()) stamped("p${r.nextInt(3)}") else null,
            quiz = map { stamped(r.nextBoolean()) },
            code = map { stamped("c${r.nextInt(3)}") },
            done = map { r.nextLong(5) },
            tries = map { map { r.nextInt(5) } },
            time = map { map { Spent(r.nextInt(5), r.nextInt(5), r.nextInt(5)) } },
            goal = if (r.nextBoolean()) stamped(r.nextInt(3)) else null,
        )
    }

    @Test
    fun `слияние не зависит от порядка и повторов`() {
        val r = Random(7)
        repeat(3000) {
            val (a, b, c) = List(3) { random(r) }
            assertEquals(merge(a, b), merge(b, a))
            assertEquals(merge(merge(a, b), c), merge(a, merge(b, c)))
            assertEquals(a, merge(a, a))
            assertEquals(merge(a, b), merge(merge(a, b), b))
        }
    }

    @Test
    fun `два устройства порознь — ничего не пропадает`() {
        val dir = tempDir()
        val phone = Store(File(dir, "phone.json"), "phone") { 1000 }
        val pc = Store(File(dir, "pc.json"), "pc") { 2000 }
        phone.setRead("ch01", true)
        phone.addTime("2026-12-27", Spent(read = 600))
        phone.checked("a", passed = false)
        phone.checked("a", passed = true)
        pc.addTime("2026-12-27", Spent(ide = 300))
        pc.checked("a", passed = false)
        pc.setCode("b", "fn main() {}")
        phone.merge(pc.value)
        pc.merge(phone.value)
        assertEquals(phone.value, pc.value)
        assertEquals(Spent(read = 600, ide = 300), Stats.day(pc.value, LocalDate.of(2026, 12, 27)))
        assertEquals(3, pc.value.triesOf("a"))
        assertTrue(pc.value.isDone("a") && pc.value.isRead("ch01"))
        assertEquals("fn main() {}", phone.value.code["b"]?.v)
    }

    @Test
    fun `отстающие часы не мешают новой правке`() {
        val dir = tempDir()
        val pc = Store(File(dir, "pc.json"), "pc") { 1_000_000 }
        val phone = Store(File(dir, "phone.json"), "phone") { 5 } // часы сбиты
        pc.setCode("a", "старый")
        phone.merge(pc.value)
        phone.setCode("a", "новый")
        pc.merge(phone.value)
        assertEquals("новый", pc.value.code["a"]?.v)
    }

    @Test
    fun `файл переживает порчу`() {
        val file = File(tempDir(), "p.json")
        Store(file, "d").apply { setRead("a", true); save(); setRead("b", true); save() }
        assertEquals(setOf("a", "b"), Store(file, "d").value.read.keys)
        file.writeText("{ обрыв")
        assertEquals("берём предыдущую версию", setOf("a"), Store(file, "d").value.read.keys)
        File(file.path + ".bak").writeText("тоже плохо")
        assertEquals(Progress(), Store(file, "d").value)
    }

    @Test
    fun `старые и новые версии понимают файлы друг друга`() {
        assertEquals(Progress(), AppJson.decodeFromString<Progress>("""{"новое поле":1}"""))
    }

    @Test
    fun `минуты по частям сходятся с общим временем`() {
        assertEquals(Spent(9, 1, 0), Spent(8 * 60 + 50, 60 + 25, 0).minutes())
        assertEquals(Spent(0, 0, 0), Spent(20, 20, 10).minutes())
        repeat(300) { seed ->
            val r = Random(seed)
            val s = Spent(r.nextInt(5000), r.nextInt(5000), r.nextInt(5000))
            assertEquals("$s", s.total / 60, s.minutes().total)
        }
    }

    @Test
    fun `серия дней`() {
        val today = LocalDate.of(2026, 12, 27)
        fun days(vararg back: Int) = Progress(time = mapOf("d" to back.associate { today.minusDays(it.toLong()).toString() to Spent(read = 400) }))
        assertEquals(0, Stats.streak(days(), today))
        assertEquals(3, Stats.streak(days(0, 1, 2, 4), today))
        assertEquals("сегодня ещё не занимались", 2, Stats.streak(days(1, 2), today))
        assertEquals(0, Stats.streak(days(2, 3), today))
        assertEquals("меньше пяти минут не считаем", 0, Stats.streak(Progress(time = mapOf("d" to mapOf("$today" to Spent(read = 299)))), today))
    }

    @Test
    fun `тема проходится по шагам и ведёт к следующей`() {
        val store = Store(File(tempDir(), "p.json"), "d")
        val page = toc.page("ch04-01-what-is-ownership")!!
        val steps = practice.steps(page.id)
        assertEquals(Step.Theory(page.id), steps.first())
        assertTrue("сначала вопросы, потом код", steps.filterIsInstance<Step.Quiz>().size > 1 && steps.last() is Step.Code)

        assertEquals(toc.all.first(), Stats.nextTopic(store.value, toc, practice))
        store.open(page.id)
        assertEquals(page, Stats.nextTopic(store.value, toc, practice))
        val whole = Stats.minutesLeft(store.value, listOf(page), practice, Lang.RU)
        for ((i, step) in steps.withIndex()) {
            assertEquals(step, Stats.nextStep(store.value, page, practice))
            assertEquals(i.toFloat() / steps.size, Stats.share(store.value, listOf(page), practice), 1e-4f)
            when (step) {
                is Step.Theory -> store.setRead(step.page, true)
                is Step.Quiz -> { store.answer(step.question.id, false); assertFalse("ошибка не засчитывается", Stats.done(store.value, step)); store.answer(step.question.id, true) }
                is Step.Code -> store.checked(step.task.id, true)
            }
        }
        assertTrue(Stats.isComplete(store.value, page, practice))
        assertTrue(whole > page.minutes(Lang.RU))
        assertEquals(0, Stats.minutesLeft(store.value, listOf(page), practice, Lang.RU))
        assertEquals("пройденную тему открываем с теории", steps.first(), Stats.nextStep(store.value, page, practice))
        assertEquals("ch04-02-references-and-borrowing", Stats.nextTopic(store.value, toc, practice).id)
    }

    @Test
    fun `какое задание решать дальше`() {
        val store = Store(File(tempDir(), "p.json"), "d")
        store.setRead("ch04-01-what-is-ownership", true)
        assertEquals("из прочитанного раздела", "ch04-01-a", Stats.nextTask(store.value, practice)?.id)
        store.checked("ch05-03-b", false)
        assertEquals("сначала начатое", "ch05-03-b", Stats.nextTask(store.value, practice)?.id)
    }

    @Test
    fun `таймер считает только занятия`() {
        var now = 0L
        val store = Store(File(tempDir(), "p.json"), "d")
        val today = LocalDate.of(2026, 12, 27)
        val t = TimeTracker(store, { today }, { now })
        fun run(seconds: Int) = repeat(seconds) { now += 1_000_000_000; t.tick() }
        fun total() = Stats.day(store.value, today) + t.pending.value

        run(60)
        assertEquals("окно ещё не показано", 0, total().total)
        t.visible = true
        run(60)
        assertEquals("экран не учебный", 0, total().total)
        t.kind = TimeTracker.Kind.READ
        run(60)
        assertEquals(Spent(read = 60), total())
        t.kind = TimeTracker.Kind.PRACTICE
        run(30)
        assertEquals(Spent(read = 60, practice = 30), total())
        t.togglePause()
        run(100)
        assertEquals(90, total().total)
        t.togglePause()
        run(600)
        assertEquals("без касаний — не больше трёх минут", 90 + 179, total().total)
        assertFalse(t.running.value)
        t.touch()
        now += 3600L * 1_000_000_000
        t.touch()
        t.tick()
        assertTrue("сон устройства не считается", total().total <= 90 + 179 + 2)
        t.visible = false
        assertEquals("при сворачивании всё записано", 0, t.pending.value.total)
    }
}
