package ua.chudo.scanner.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.Date

/** «Безпека» адмінки в застосунку — ті самі правила, що у вебадмінці (security.js, feed.js). */
class SecurityTextTest {
    // 05.12.2026 12:00 за Києвом (10:00 UTC).
    private val now = Instant.parse("2026-12-05T10:00:00Z").toEpochMilli()

    @Test fun lastSeenText() {
        assertEquals("Не входив", SecurityText.lastSeen(null, now))
        assertEquals("щойно", SecurityText.lastSeen(Date(now - 20_000), now))
        assertEquals("15 хв тому", SecurityText.lastSeen(Date(now - 15 * 60_000L), now))
        assertEquals("сьогодні о 09:30", SecurityText.lastSeen(Date.from(Instant.parse("2026-12-05T07:30:00Z")), now))
        assertEquals("вчора о 18:05", SecurityText.lastSeen(Date.from(Instant.parse("2026-12-04T16:05:00Z")), now))
        assertEquals("01.12.2026", SecurityText.lastSeen(Date.from(Instant.parse("2026-12-01T10:00:00Z")), now))
    }

    @Test fun bindingAndFilters() {
        val r = LiveRow("u", name = "Оля", approved = true)
        assertEquals("Без телефону" to false, SecurityText.binding(r, enforceAll = false))
        assertEquals("Обов’язкова, телефону немає" to true, SecurityText.binding(r, enforceAll = true))
        assertEquals("Лише з цього телефону" to false, SecurityText.binding(r.copy(bound = true), enforceAll = true))
        assertEquals("Виняток: браузер" to false, SecurityText.binding(r.copy(exempt = true), enforceAll = true))
        assertEquals("Новий телефон чекає" to true, SecurityText.binding(r.copy(pending = true), enforceAll = false))

        val online = r.copy(lastSeenAt = Instant.ofEpochMilli(now - 30_000).toString())
        assertTrue(SecurityText.matches(online, LiveFilter.ONLINE, "", now))
        assertEquals(false, SecurityText.matches(r, LiveFilter.ONLINE, "", now))
        assertTrue(SecurityText.matches(r, LiveFilter.NO_PHONE, "оля", now))
        assertEquals(false, SecurityText.matches(r, LiveFilter.NO_PHONE, "петро", now))
    }

    @Test fun feedTexts() {
        fun j(s: String) = Json.parseToJsonElement(s)
        assertEquals("Скан 4820001 · price", SecurityText.feedText(FeedRow("a1", source = "app", kind = "scan", detail = j("""{"code":"4820001","mode":"price"}"""))))
        assertEquals("У кошик: Лего × 2", SecurityText.feedText(FeedRow("a2", source = "app", kind = "cart_add", detail = j("""{"name":"Лего","qty":2}"""))))
        assertEquals("Вхід з телефону · телефон перевірено", SecurityText.feedText(FeedRow("s1", source = "security", kind = "session.allowed", detail = j("""{"outcome":"device_verified:1"}"""))))
        assertEquals("Змінено ПІБ · «А» → «Б»", SecurityText.feedText(FeedRow("l1", source = "admin", kind = "staff.name", detail = j("""{"details":{"from":"А","to":"Б"}}"""))))
        assertEquals(FeedGroup.CART, SecurityText.group(FeedRow("x", source = "app", kind = "order")))
        assertEquals(FeedGroup.SECURITY, SecurityText.group(FeedRow("x", source = "security", kind = "session.web")))
    }

    @Test fun mergeKeepsNewestWithoutRepeats() {
        val old = listOf(FeedRow("a1", at = "2026-12-05T09:00:00Z"))
        val merged = SecurityText.merge(old, listOf(FeedRow("a2", at = "2026-12-05T09:05:00Z"), FeedRow("a1", at = "2026-12-05T09:00:00Z")))
        assertEquals(listOf("a2", "a1"), merged.map { it.key })
        assertEquals("2026-12-05T09:04:58Z", SecurityText.since(merged))
        assertNull(SecurityText.since(emptyList()))
    }

    @Test fun feedTimeToday() {
        assertEquals("11:59:30", SecurityText.feedTime(Date(now - 30_000), now))
        assertEquals("04.12 18:05", SecurityText.feedTime(Date.from(Instant.parse("2026-12-04T16:05:00Z")), now))
    }
}
