package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.shared.auth.JobTitle
import ua.chudo.shared.auth.ResetRequestResult
import ua.chudo.shared.auth.problem
import ua.chudo.shared.auth.resetPhone

class PasswordResetTest {
    @Test fun phoneNeedsNineDigits() {
        assertEquals("+380671234567", resetPhone("67 123 45 67"))
        assertNull(resetPhone("6712345"))
        assertNull(resetPhone("0671234567"))
    }

    @Test fun serverAnswers() {
        assertEquals(ResetRequestResult.OK, ResetRequestResult.parse("\"ok\""))
        assertEquals(ResetRequestResult.TOO_SOON, ResetRequestResult.parse("too_soon"))
        assertNull(ResetRequestResult.OK.problem())
        assertNotNull(ResetRequestResult.BAD_SHOP.problem())
    }

    @Test(expected = IllegalStateException::class) fun unknownAnswerFails() {
        ResetRequestResult.parse("what")
    }

    @Test fun jobTitles() {
        assertEquals(JobTitle.SENIOR, JobTitle.of("senior"))
        assertNull(JobTitle.of(null))
        assertNull(JobTitle.of("boss"))
    }
}
