package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.auth.JobTitle
import ua.chudo.shared.ui.parseTeam
import ua.chudo.shared.ui.teamGroups

/** «Колектив магазину» на iPhone — як на Android: групи за посадами, без телефонів. */
class TeamTest {
    private val body = """[{"uid":"a","name":"Оля","job_title":"seller","admin":false},
        {"uid":"b","name":"Іра","job_title":"manager","admin":true},{"uid":"c","name":"Юля","job_title":"","admin":false}]"""

    @Test fun parsesMembers() {
        val m = parseTeam(body)
        assertEquals(3, m.size)
        assertEquals(JobTitle.MANAGER, m[1].job)
        assertEquals(true, m[1].admin)
    }

    @Test fun groupsByPosition() = assertEquals(
        listOf("Керуючий магазином", "Продавці", "Посаду не вказано"),
        teamGroups(parseTeam(body)).map { it.first },
    )

    /** Посада «Касир» з адмінки — не «Посаду не вказано». */
    @Test fun cashierFromAdmin() {
        val m = parseTeam("""[{"uid":"g","name":"Ганна","job_title":"cashier","admin":false}]""")
        assertEquals(JobTitle.CASHIER, m.single().job)
        assertEquals(listOf("Касири"), teamGroups(m).map { it.first })
        assertEquals("Касир", ua.chudo.shared.ui.teamSubtitle(m.single().job, false))
    }
}

class TeamLabelsTest {
    @org.junit.Test fun likeAndroid() {
        org.junit.Assert.assertEquals("Посаду не вказано · 3", ua.chudo.shared.ui.teamSection(ua.chudo.shared.ui.NO_JOB, 3))
        org.junit.Assert.assertEquals("Керуючий магазином", ua.chudo.shared.ui.teamSection("Керуючий магазином", 1))
        org.junit.Assert.assertEquals("Співробітник", ua.chudo.shared.ui.teamSubtitle(null, false))
        org.junit.Assert.assertEquals("Продавець · Адмін магазину", ua.chudo.shared.ui.teamSubtitle(ua.chudo.shared.auth.JobTitle.SELLER, true))
    }
}
