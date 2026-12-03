package ua.chudo.shared

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.OfflineItem
import ua.chudo.shared.data.OfflineSnapshot
import ua.chudo.shared.data.OfflineStock

/** «Залишки» свого магазину — одразу зі знімка на телефоні. */
class OwnStockInstantTest {
    private val snap = OfflineSnapshot(
        "shop", "22", updatedAt = 1_000, savedAt = 2_000,
        rows = listOf(
            OfflineItem("1", "Б-м'яч", "", "", 1.0),
            OfflineItem("2", "Лялька", "", "", 0.0),
            OfflineItem("3", "А-кубики", "", "", 5.0),
        ),
    )

    @Test
    fun ownLinesSortedWithoutZero() {
        assertEquals(listOf("3", "1"), snap.ownLines.map { it.barcode })
    }

    @Test
    fun snapshotStillSavesAndLoadsTheSame() {
        val json = Json { ignoreUnknownKeys = true }
        val text = json.encodeToString(OfflineSnapshot.serializer(), snap)
        assertFalse("список не пишемо у сховище", "ownLines" in text)
        assertEquals(snap, json.decodeFromString(OfflineSnapshot.serializer(), text))
    }

    @Test
    fun newReportIn1cRefreshesCopy() {
        assertTrue(OfflineStock.needsNewReport(snap, 5_000))
        assertFalse(OfflineStock.needsNewReport(snap, 1_000))
        assertFalse("без мережі — лишаємо копію", OfflineStock.needsNewReport(snap, null))
    }
}
