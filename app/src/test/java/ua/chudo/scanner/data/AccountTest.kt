package ua.chudo.scanner.data

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountTest {
    private fun obj(s: String) = Supabase.json.parseToJsonElement(s).jsonObject

    @Test fun migratedStaffKeepsFirebaseUid() {
        assertEquals("fbUid123", Account.staffUid(obj("""{"id":"6f1c-1","app_metadata":{"fb_uid":"fbUid123"}}""")))
        assertEquals("6f1c-1", Account.staffUid(obj("""{"id":"6f1c-1","app_metadata":{}}""")))
    }

    @Test fun phoneFromLogin() {
        assertEquals("+380501234567", Account.phoneOfLogin("380501234567@tel.chudoostriv.app"))
        assertEquals("", Account.phoneOfLogin("pc-x@pc.chudoostriv.app"))
        assertEquals("", Account.phoneOfLogin(null))
    }

    @Test fun supabaseErrors() {
        assertEquals("INVALID_LOGIN_CREDENTIALS", Account.supabaseErrorCode("""{"error_code":"invalid_credentials"}"""))
        assertEquals("EMAIL_EXISTS", Account.supabaseErrorCode("""{"error_code":"user_already_exists"}"""))
        assertEquals("INVALID_REFRESH_TOKEN", Account.supabaseErrorCode("""{"error_code":"refresh_token_not_found"}"""))
    }

    @Test fun migrateAndCheck() {
        assertNull(Account.migrateFailure(200))
        assertEquals("INVALID_LOGIN_CREDENTIALS", Account.migrateFailure(409))
        assertEquals("TOO_MANY_ATTEMPTS", Account.migrateFailure(429))
        assertTrue(Account.checkSaysExists("""{"exists":true}"""))
        assertFalse(Account.checkSaysExists("""{"exists":false}"""))
    }
}
