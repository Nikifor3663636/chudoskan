package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.parsePromoSheet
import ua.chudo.shared.data.promoDate
import ua.chudo.shared.data.promoOnlineOnly
import ua.chudo.shared.data.promoStores
import ua.chudo.shared.ui.visiblePromos

class PromoTest {
    // Рядки — як у справжній таблиці акцій мережі.
    private val csv = "﻿Тема акції,ТМ,Постачальник,Початок,Кінець,Статус,Умови,Канали і магазини\r\n" +
        "Акція Сімба,\"JADA, SIMBA TOYS\",Сімба,20.10.2026,31.01.2027,Діє,Знижка до 51%,Офлайн та онлайн\r\n" +
        "Механіка Carioca 1+1=3,Carioca,,17.11.2026,07.12.2026,Діє,\"Три товари — знижка 99%\",усі магазини Чудо Острів\r\n" +
        "Акція Міні Мі,MiniMi,Міні Мі,03.11.2026,,Діє,Знижка,\"Офлайн та онлайн; лише магазини ЧО 13, 14, 16, 34\"\r\n" +
        "Квест «Знайди свою знижку»,,,01.12.2026,31.12.2026,Заплановано,Стікери,\"Офлайн; 10 магазинів ЧО (у пропозиції від 18.11: ЧО 17, 74, 76)\"\r\n" +
        "Акція Брашмі,Brushme,Брашмі,19.10.2026,19.11.2026,Завершено,Знижка,Офлайн та онлайн\r\n" +
        "Лише сайт,X,Y,01.11.2026,30.12.2026,Діє,Знижка,Онлайн\r\n" +
        ",,,,,,,\r\n"
    private val all = parsePromoSheet(csv)

    @Test fun readsAllCampaignsWithStoresAndChannels() {
        assertEquals(6, all.size)
        assertEquals("JADA, SIMBA TOYS", all[0].brand)
        assertNull(all[0].stores)
        assertNull(all[1].stores)
        assertEquals(setOf("13", "14", "16", "34"), all[2].stores)
        assertEquals(setOf("17", "74", "76"), all[3].stores) // «18.11» — дата, не магазин
        assertTrue(all[5].onlineOnly)
        assertTrue(all.none { c -> c.details.any { it.first == "Період у механіці" } })
        assertEquals("Три товари — знижка 99%", all[1].details.first { it.first == "Умови" }.second)
    }

    @Test fun storeCodesIgnoreLeadingZerosAndRepeatedPrefix() {
        assertEquals(setOf("9", "12"), promoStores("лише магазини ЧО 09, 12"))
        assertEquals(setOf("5", "7"), promoStores("лише ЧО 5, ЧО 7"))
        assertNull(promoStores("усі магазини Чудо Острів"))
        assertFalse(promoOnlineOnly("Офлайн та онлайн"))
        assertTrue(promoOnlineOnly("Онлайн"))
    }

    @Test fun employeeSeesNetworkPromosAndOwnStoreOnly() {
        val today = 20261129
        assertEquals(listOf("Акція Сімба", "Механіка Carioca 1+1=3", "Акція Міні Мі", "Акція Брашмі"),
            visiblePromos(all, "13", "", today).map { it.title })
        assertEquals(listOf("Акція Сімба", "Механіка Carioca 1+1=3", "Квест «Знайди свою знижку»", "Акція Брашмі"),
            visiblePromos(all, "74", "", today).map { it.title })
        // Код магазину невідомий — лише акції всієї мережі, сайт-онлайн — ніколи.
        assertEquals(listOf("Акція Сімба", "Механіка Carioca 1+1=3", "Акція Брашмі"), visiblePromos(all, null, "", today).map { it.title })
        assertEquals(listOf("Механіка Carioca 1+1=3"), visiblePromos(all, "13", "carioca", today).map { it.title })
        assertEquals(listOf("Акція Сімба"), visiblePromos(all, "13", "сімба", today).map { it.title })
    }

    @Test fun activeMeansStatusAndDates() {
        assertTrue(all[0].isActive(20261129))
        assertFalse(all[1].isActive(20261208)) // закінчилася 07.12
        assertTrue(all[2].isActive(20270601)) // без кінця — до розпродажу
        assertFalse(all[3].isActive(20261205)) // «Заплановано»
        assertEquals(20261015, promoDate("15.10.2026"))
        assertNull(promoDate("31.13.2026"))
        assertNull(promoDate(""))
    }
}
