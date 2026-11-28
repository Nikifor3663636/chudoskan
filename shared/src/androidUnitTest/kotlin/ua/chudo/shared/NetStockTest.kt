package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.NetItem
import ua.chudo.shared.data.NetworkAvailability
import ua.chudo.shared.data.StockLevel
import ua.chudo.shared.data.StoreDoc
import ua.chudo.shared.data.localDate
import ua.chudo.shared.data.qtyText
import ua.chudo.shared.data.stockLevel
import ua.chudo.shared.ui.isBarcode

class NetStockTest {
    private val stores = mapOf(
        "22" to StoreDoc("ЧО 22 Дерибасівська", "Одеса", "odesa_abc"),
        "23" to StoreDoc("ЧО 23 Таїрова", "Одеса", null),
        "24" to StoreDoc("ЧО 24 Фонтан", " одеса ", null),
        "30" to StoreDoc("ЧО 30 Хрещатик", "Київ", null),
    )
    private val item = NetItem("Лего", "BOC022446", "60337", mapOf("22" to 0.0, "23" to 2.0, "24" to 5.0, "30" to 7.0))

    @Test fun ownStoreByLinkedShopThenCode1C() {
        assertEquals("22", NetworkAvailability.ownCode("odesa_abc", stores, null))
        assertEquals("41", NetworkAvailability.ownCode("other", stores, " 41 "))
        assertNull(NetworkAvailability.ownCode("other", stores, ""))
        assertNull(NetworkAvailability.ownCode("", stores, null))
    }

    @Test fun availabilityShowsOwnAndSameCityByQuantity() {
        val a = NetworkAvailability.of("4600", item, "22", stores, null)
        assertEquals(0.0, a.own!!, 0.0)
        assertEquals("Одеса", a.cityName)
        assertEquals(listOf("24", "23"), a.city.map { it.code })
        assertEquals(14.0, a.item.total, 0.0)
    }

    @Test fun unknownOwnStoreHasNoOwnQuantity() {
        val a = NetworkAvailability.of("4600", item, null, stores, null)
        assertNull(a.own)
        assertTrue(a.city.isEmpty())
    }

    @Test fun citiesPutOwnCityAndOwnStoreFirst() {
        val cities = NetworkAvailability.cities(item, stores, "22", "Мій магазин")
        assertEquals(listOf("Одеса", "Київ"), cities.map { it.name })
        assertEquals("Мій магазин", cities[0].rows[0].name)
        assertTrue(cities[0].rows[0].own)
        assertEquals(7.0, cities[0].total, 0.0)
    }

    @Test fun cityGenitive() {
        assertEquals("Магазини Одеси", NetworkAvailability.shopsOfCity("Одеса"))
        assertEquals("Магазини Києва", NetworkAvailability.shopsOfCity("Київ"))
        assertEquals("Магазини Львова", NetworkAvailability.shopsOfCity("Львів"))
        assertEquals("Магазини", NetworkAvailability.shopsOfCity(""))
    }

    @Test fun levelsAndQuantityText() {
        assertEquals(StockLevel.NONE, stockLevel(0.0))
        assertEquals(StockLevel.LOW, stockLevel(2.0))
        assertEquals(StockLevel.OK, stockLevel(3.0))
        assertEquals("3", qtyText(3.0))
        assertEquals("2,5", qtyText(2.5))
    }

    @Test fun stampInKyivTimeAcrossMidnight() {
        assertEquals("Залишки з 1С на сьогодні, 09:30", NetworkAvailability.stamp("2026-11-28T07:30:00.123+00:00", "2026-11-28", 120))
        assertEquals("Залишки з 1С на 01.12, 01:15", NetworkAvailability.stamp("2026-11-30T23:15:00+00:00", "2026-12-05", 120))
        assertEquals("Залишки з 1С на 01.01, 00:10", NetworkAvailability.stamp("2026-12-31T22:10:00Z", null, 120))
        assertNull(NetworkAvailability.stamp("вчора", null, 120))
        assertNull(NetworkAvailability.stamp(null, null, 120))
    }

    @Test fun localDateFromEpoch() {
        assertEquals("1970-01-01", localDate(0, 0))
        // 2026-11-28T22:30Z: у Києві (+2) уже 29-те, в UTC ще 28-ме.
        assertEquals("2026-11-29", localDate(1_795_905_000_000, 120))
        assertEquals("2026-11-28", localDate(1_795_905_000_000, 0))
    }

    @Test fun barcodeQueries() {
        assertTrue(isBarcode("4823082715430"))
        assertTrue(isBarcode(" 12345678 "))
        assertFalse(isBarcode("60337"))
        assertFalse(isBarcode("BOC022446"))
    }
}
