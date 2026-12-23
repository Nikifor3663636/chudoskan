package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PromoSheetTest {
    @Test
    fun readsCampaignsWithQuotedMultilineConditions() {
        val csv = "\uFEFFТема акції,Статус,Початок,Кінець,Період у механіці,Умови,Артикулів\r\n" +
            "\"Акція, зима\",Діє,27.11.2026,30.11.2026,27–30 листопада,\"Діє на \"\"вибрані\"\"\nтовари\",42\r\n" +
            ",,,,,,\r\n"
        val campaign = parsePromoSheet(csv).single()
        assertEquals("Акція, зима", campaign.title)
        assertEquals(listOf("Умови" to "Діє на \"вибрані\"\nтовари", "Артикулів" to "42"), campaign.details)
        assertTrue(campaign.isActive(LocalDate.of(2026, 11, 30)))
        assertFalse(campaign.isActive(LocalDate.of(2026, 12, 1)))
    }

    @Test
    fun readsStoresFromChannels() {
        assertEquals(setOf("13", "14", "16", "34", "36", "62", "65", "69", "73"),
            promoStores("Офлайн та онлайн; лише магазини ЧО 13, 14, 16, 34, 36, 62, 65, 69, 73"))
        assertEquals(setOf("9", "12", "22"), promoStores("Офлайн та онлайн; лише магазини ЧО 09, 12, 22"))
        // «ЧО (у пропозиції від 18.11: …)» — дата не є номером магазину.
        assertEquals(setOf("17", "74", "76", "77", "78", "80", "81", "82", "84", "85"),
            promoStores("Офлайн; 10 магазинів ЧО (у пропозиції від 18.11: ЧО 17, 74, 76, 77, 78, 80, 81, 82, 84, 85)"))
        assertEquals(setOf("5", "7"), promoStores("лише ЧО 5, ЧО 7"))
        assertNull(promoStores("Офлайн та онлайн"))
        assertNull(promoStores("усі магазини Чудо Острів"))
        assertNull(promoStores(""))
        assertTrue(promoOnlineOnly("Онлайн"))
        assertFalse(promoOnlineOnly("Офлайн та онлайн"))
        assertFalse(promoOnlineOnly(""))
    }

    @Test
    fun showsStoreCampaignsOnlyInThoseStores() {
        val csv = "Тема акції,Статус,Початок,Кінець,Канали і магазини\n" +
            "Для всіх,Діє,01.11.2026,30.11.2026,Офлайн та онлайн\n" +
            "Мережа,Діє,01.11.2026,30.11.2026,усі магазини Чудо Острів\n" +
            "Окремі,Діє,01.11.2026,30.11.2026,\"Офлайн та онлайн; лише магазини ЧО 09, 22\"\n" +
            "Сайт,Діє,01.11.2026,30.11.2026,Онлайн\n"
        val all = parsePromoSheet(csv)
        fun titles(code: String?) = all.filter { it.appliesTo(code) }.map { it.title }
        assertEquals(listOf("Для всіх", "Мережа", "Окремі"), titles("22"))
        assertEquals(listOf("Для всіх", "Мережа", "Окремі"), titles("9"))
        assertEquals(listOf("Для всіх", "Мережа"), titles("62"))
        assertEquals(listOf("Для всіх", "Мережа"), titles(null))
        assertTrue(all.single { it.title == "Окремі" }.limitedToStores)
        assertFalse(all.first().limitedToStores)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWrongTabHeaders() {
        parsePromoSheet("Огляд,Коли\nПідсумок,Сьогодні")
    }
}
