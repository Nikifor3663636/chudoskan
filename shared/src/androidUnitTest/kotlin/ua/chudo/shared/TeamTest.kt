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
        listOf("Керуючий магазином", "Продавці", "Без посади"),
        teamGroups(parseTeam(body)).map { it.first },
    )
}
