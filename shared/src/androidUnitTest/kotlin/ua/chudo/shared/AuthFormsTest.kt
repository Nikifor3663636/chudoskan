package ua.chudo.shared

import ua.chudo.shared.ui.filterShops
import ua.chudo.shared.ui.loginProblem
import ua.chudo.shared.ui.phoneDigits
import ua.chudo.shared.ui.profileProblem
import ua.chudo.shared.ui.temporaryPasswordText
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

class AuthFormsTest {
    @Test
    fun phoneAcceptsPasteInAnyForm() {
        assertEquals("671234567", phoneDigits("0671234567"))
        assertEquals("671234567", phoneDigits("+380 67 123 45 67"))
        assertEquals("671234567", phoneDigits("67 123 45 67 99"))
    }

    @Test
    fun loginChecksPhoneThenPassword() {
        assertEquals("Введи номер повністю: +380 XX XXX XX XX.", loginProblem("67123", "secret"))
        assertEquals("Введи пароль.", loginProblem("671234567", ""))
        assertNull(loginProblem("671234567", "secret"))
    }

    @Test
    fun questionnaireLikeAndroid() {
        assertEquals("Введи ім'я.", profileProblem(" ", "ЧО 22", true, "671234567", "secret"))
        assertEquals("Обери свій магазин.", profileProblem("Олена", "", true, "671234567", "secret"))
        assertEquals("Пароль — щонайменше 6 символів.", profileProblem("Олена", "ЧО 22", true, "671234567", "123"))
        assertNull(profileProblem("Олена", "ЧО 22", true, "671234567", "secret"))
        // Дозаповнення анкети: телефон і пароль уже є.
        assertNull(profileProblem("Олена", "ЧО 22", false, "", ""))
    }

    @Test
    fun shopSearchByAddressOrCity() {
        val shops = listOf("вул. Генуезька, 5/2, ТРЦ Gagarinn Plaza", "пр. Шевченка, 1")
        assertEquals(shops, filterShops(shops, "", "Одеса"))
        assertEquals(shops, filterShops(shops, "оде", "Одеса"))
        assertEquals(listOf(shops[0]), filterShops(shops, "gagarinn", "Одеса"))
        assertEquals(emptyList<String>(), filterShops(shops, "Київ", "Одеса"))
    }

    @Test
    fun temporaryPasswordAddressesByName() {
        assertEquals(
            "Олено, ви увійшли з тимчасовим паролем від адміна. Задайте свій — його знатимете лише ви.",
            temporaryPasswordText("Олена Коваль"),
        )
        assertEquals(
            "Ви увійшли з тимчасовим паролем від адміна. Задайте свій — його знатимете лише ви.",
            temporaryPasswordText(""),
        )
    }
}
