package ua.chudo.shared

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.DeviceKeyRepository
import ua.chudo.shared.data.DeviceKeyState
import ua.chudo.shared.data.DeviceSession
import ua.chudo.shared.data.PasskeyAsserted
import ua.chudo.shared.data.PasskeyCancelled
import ua.chudo.shared.data.PasskeyCreated
import ua.chudo.shared.data.blocksApp
import ua.chudo.shared.data.deviceKeyStateOf
import ua.chudo.shared.data.hostMatches

/** Прив'язка iPhone (Face ID): відповіді шлюзу `/v1/passkey/…` → екран. */
class DeviceKeyTest {
    private fun state(json: String) = deviceKeyStateOf(Json.parseToJsonElement(json).jsonObject)

    @After fun clean() = DeviceSession.clear()

    @Test fun gatewayAnswers() {
        assertEquals(
            DeviceKeyState.Enroll(false, "n", "chudoskan.pages.dev", "u"),
            state("""{"status":"enroll","nonce":"n","rp_id":"chudoskan.pages.dev","user_id":"u","required":false}"""),
        )
        assertEquals(
            DeviceKeyState.Prove(true, "n", "chudoskan.pages.dev", "c"),
            state("""{"status":"prove","nonce":"n","expires_at":1,"credential_id":"c","rp_id":"chudoskan.pages.dev"}"""),
        )
        assertEquals(DeviceKeyState.Pending(false), state("""{"status":"pending","required":false}"""))
        assertEquals(DeviceKeyState.Pending(true), state("""{"status":"another_pending"}"""))
        assertEquals(DeviceKeyState.Blocked, state("""{"status":"blocked","required":true}"""))
        assertTrue(state("""{"status":"enroll"}""") is DeviceKeyState.Failed)
        assertTrue(state("""{"status":"what"}""") is DeviceKeyState.Failed)
    }

    @Test fun softModeNeverBlocksTheApp() {
        assertFalse(DeviceKeyState.Enroll(false, "n", "r", "u").blocksApp())
        assertFalse(DeviceKeyState.Pending(false).blocksApp())
        assertFalse(DeviceKeyState.Prove(false, "n", "r", "c").blocksApp())
        assertFalse(DeviceKeyState.Failed("x", false).blocksApp())
        assertFalse(DeviceKeyState.Failed("x", null).blocksApp())
        assertFalse(DeviceKeyState.Unsupported("x").blocksApp())
        assertFalse(DeviceKeyState.Checking.blocksApp())
        assertFalse(DeviceKeyState.Approved.blocksApp())
    }

    @Test fun requiredBlocksUntilApproved() {
        assertTrue(DeviceKeyState.Enroll(true, "n", "r", "u").blocksApp())
        assertTrue(DeviceKeyState.Pending(true).blocksApp())
        assertTrue(DeviceKeyState.Prove(true, "n", "r", "c").blocksApp())
        assertTrue(DeviceKeyState.Blocked.blocksApp())
    }

    @Test fun passkeyOnlyOnItsSite() {
        assertTrue(hostMatches("chudoskan.pages.dev", "chudoskan.pages.dev"))
        assertTrue(hostMatches("preview.chudoskan.pages.dev", "chudoskan.pages.dev"))
        assertFalse(hostMatches("nikifor3663636.github.io", "chudoskan.pages.dev"))
        assertFalse(hostMatches("evilchudoskan.pages.dev", "chudoskan.pages.dev"))
        assertFalse(hostMatches("", "chudoskan.pages.dev"))
    }

    private class Calls { val paths = mutableListOf<String>(); val bodies = mutableListOf<String>() }

    private fun repo(
        calls: Calls,
        host: String? = "chudoskan.pages.dev",
        answers: Map<String, String>,
        create: suspend (String, String, String, String) -> PasskeyCreated = { _, _, _, _ -> PasskeyCreated("cd", "att") },
        get: suspend (String, String, String) -> PasskeyAsserted = { _, _, _ -> PasskeyAsserted("cd", "ad", "sig") },
    ) = DeviceKeyRepository(
        HttpClient(MockEngine { request ->
            val path = request.url.encodedPath.substringAfterLast('/')
            calls.paths += path
            calls.bodies += (request.body as io.ktor.http.content.TextContent).text
            assertEquals("Bearer t", request.headers[HttpHeaders.Authorization])
            respond(answers.getValue(path), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }),
        bearer = { "t" }, host = { host }, create = create, get = get, device = { "iPhone · iOS 18" },
    )

    @Test fun enrollSendsTheNewKey() = runBlocking {
        val calls = Calls()
        val keys = repo(calls, answers = mapOf(
            "begin" to """{"status":"enroll","nonce":"n1","rp_id":"chudoskan.pages.dev","user_id":"u1","required":false}""",
            "enroll" to """{"status":"pending","required":false}""",
        ))
        keys.check("uid")
        keys.enroll("Микита")
        assertEquals(listOf("begin", "enroll"), calls.paths)
        val body = Json.parseToJsonElement(calls.bodies[1]).jsonObject
        assertEquals("\"n1\"", body["nonce"].toString())
        assertEquals("\"att\"", body["attestation"].toString())
        assertEquals("\"iPhone · iOS 18\"", body["device"].toString())
        assertEquals(DeviceKeyState.Pending(false), keys.state.value)
    }

    @Test fun proveOpensDeviceSession() = runBlocking {
        val calls = Calls()
        val keys = repo(calls, answers = mapOf(
            "begin" to """{"status":"prove","nonce":"n2","expires_at":1,"credential_id":"c","rp_id":"chudoskan.pages.dev","required":true}""",
            "prove" to """{"status":"approved","session":"0b9a3a52-6f7e-4a59-9d39-3b8f3c0a1f11"}""",
        ))
        keys.check("uid")
        assertTrue(keys.state.value.blocksApp())
        keys.prove("uid")
        assertEquals(DeviceKeyState.Approved, keys.state.value)
        assertEquals("0b9a3a52-6f7e-4a59-9d39-3b8f3c0a1f11", DeviceSession.id)
        // Сеанс є — повторна перевірка не йде на шлюз і не просить Face ID.
        keys.check("uid", force = true)
        assertEquals(listOf("begin", "prove"), calls.paths)
    }

    @Test fun cancelledFaceIdKeepsTheButton() = runBlocking {
        val calls = Calls()
        val keys = repo(calls, answers = mapOf(
            "begin" to """{"status":"enroll","nonce":"n","rp_id":"chudoskan.pages.dev","user_id":"u","required":true}""",
        ), create = { _, _, _, _ -> throw PasskeyCancelled() })
        keys.check("uid")
        val before = keys.state.value
        keys.enroll("x")
        assertEquals(before, keys.state.value)
        assertEquals(listOf("begin"), calls.paths)
    }

    @Test fun wrongSiteIsUnsupported() = runBlocking {
        val keys = repo(Calls(), host = "nikifor3663636.github.io", answers = mapOf(
            "begin" to """{"status":"enroll","nonce":"n","rp_id":"chudoskan.pages.dev","user_id":"u","required":false}""",
        ))
        keys.check("uid")
        assertTrue(keys.state.value is DeviceKeyState.Unsupported)
        assertNull(DeviceSession.id)
    }

    @Test fun nativeAppsSkipTheGateway() = runBlocking {
        val calls = Calls()
        val keys = repo(calls, host = null, answers = emptyMap())
        assertFalse(keys.supported)
        keys.check("uid")
        assertTrue(calls.paths.isEmpty())
    }
}
