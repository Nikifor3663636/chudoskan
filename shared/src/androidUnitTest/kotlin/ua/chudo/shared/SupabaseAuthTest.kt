package ua.chudo.shared

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.auth.AuthRepository

class SupabaseAuthTest {
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject

    @Test fun staffUidKeepsFirebaseUidAfterMigration() {
        assertEquals("fbUid123", AuthRepository.staffUid(obj("""{"id":"6f1c0d6e-1","app_metadata":{"fb_uid":"fbUid123"}}""")))
        assertEquals("6f1c0d6e-1", AuthRepository.staffUid(obj("""{"id":"6f1c0d6e-1","app_metadata":{}}""")))
        assertEquals("6f1c0d6e-1", AuthRepository.staffUid(obj("""{"id":"6f1c0d6e-1","app_metadata":{"fb_uid":""}}""")))
    }

    @Test fun supabaseErrorsMapToKnownMessages() {
        assertEquals("INVALID_LOGIN_CREDENTIALS",
            AuthRepository.supabaseErrorCode("""{"code":400,"error_code":"invalid_credentials","msg":"Invalid login credentials"}"""))
        assertEquals("EMAIL_EXISTS", AuthRepository.supabaseErrorCode("""{"code":422,"error_code":"user_already_exists"}"""))
        assertEquals("WEAK_PASSWORD", AuthRepository.supabaseErrorCode("""{"error_code":"weak_password"}"""))
        assertEquals("INVALID_REFRESH_TOKEN", AuthRepository.supabaseErrorCode("""{"error_code":"refresh_token_not_found"}"""))
        assertEquals("INVALID_REFRESH_TOKEN", AuthRepository.supabaseErrorCode("""{"error":"invalid_grant"}"""))
        assertEquals("not json", AuthRepository.supabaseErrorCode("not json"))
    }

    @Test fun migrateOutcome() {
        assertNull(AuthRepository.migrateFailure(200))
        assertEquals("INVALID_LOGIN_CREDENTIALS", AuthRepository.migrateFailure(401))
        assertEquals("INVALID_LOGIN_CREDENTIALS", AuthRepository.migrateFailure(409))
        assertEquals("INVALID_LOGIN_CREDENTIALS", AuthRepository.migrateFailure(503))
        assertEquals("TOO_MANY_ATTEMPTS", AuthRepository.migrateFailure(429))
        assertEquals("USER_DISABLED", AuthRepository.migrateFailure(403))
    }

    @Test fun registrationCheck() {
        assertTrue(AuthRepository.checkSaysExists("""{"exists":true}"""))
        assertFalse(AuthRepository.checkSaysExists("""{"exists":false}"""))
        assertFalse(AuthRepository.checkSaysExists("oops"))
    }
}
