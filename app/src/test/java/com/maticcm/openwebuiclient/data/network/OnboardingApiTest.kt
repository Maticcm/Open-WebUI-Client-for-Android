package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ServerEndpoint
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class OnboardingApiTest {
    private val backend = MockWebServer()
    private val api = OpenWebUiApi()
    private fun endpoint() = ServerEndpoint(backend.url("/Home%20AI").toString(), true)
    private fun enqueue(body: String, status: Int = 200) {
        backend.enqueue(MockResponse().setResponseCode(status).setBody(body))
    }
    private fun probeError() = assertThrows(ApiException::class.java) { runBlocking { api.probe(endpoint()) } }

    @Before fun start() = backend.start()
    @After fun stop() = backend.shutdown()

    @Test fun discoversLoginPolicyAnonymouslyUnderReverseProxy() = runBlocking {
        for (version in listOf("0.13.5", "0.14.0", "v0.14.1-rc.2")) {
            enqueue("""{"version":"$version","deployment_id":""}""")
            enqueue("""{"features":{"auth":true,"enable_login_form":true,"enable_ldap":true}}""")
            assertEquals(version, api.probe(endpoint()))
            for (resource in listOf("version", "config")) {
                val request = backend.takeRequest()
                assertEquals("/Home%20AI/api/$resource", request.path)
                assertEquals("GET", request.method)
                assertNull(request.getHeader("Authorization"))
            }
        }
    }

    @Test fun configIsOptionalOnOlderServers() = runBlocking {
        enqueue("""{"version":"0.6.1"}""")
        enqueue("No config", 404)
        assertEquals("0.6.1", api.probe(endpoint()))
        assertEquals(2, backend.requestCount)
    }

    @Test fun incompatibleLoginPoliciesStopBeforeSolicitingCredentials() {
        for (policy in listOf(
            """{"features":{"enable_login_form":false}}""",
            """{"features":{"auth":false}}""",
            """{"features":{"auth_trusted_header":true}}""",
            """{"onboarding":true}""",
        )) {
            enqueue("""{"version":"0.14.0"}""")
            enqueue(policy)
            assertTrue(probeError().message.orEmpty().contains("Open WebUI"))
        }
        assertEquals(8, backend.requestCount)
    }

    @Test fun htmlRedirectsAndInvalidVersionsDoNotMasqueradeAsCompatibleServers() {
        for (invalid in listOf("<html>private gateway</html>", """{"version":"private"}""",
            """{"version":42}""", """{"version":null}""", "{}", "[]", "private")) {
            enqueue(invalid)
            val message = probeError().message.orEmpty()
            assertTrue(message.contains("Open WebUI"))
            assertFalse(message.contains("private"))
        }
        backend.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/private"))
        assertEquals(302, probeError().status)
        assertEquals(8, backend.requestCount)
    }

    @Test fun gatewayAndMissingPathGiveDistinctRecoveryAdvice() {
        for ((status, hint) in listOf(401 to "gateway", 403 to "gateway", 404 to "proxy path", 503 to "unavailable")) {
            enqueue("private", status)
            val failure = probeError()
            assertEquals(status, failure.status)
            assertTrue(failure.message.orEmpty().contains(hint))
            assertFalse(failure.message.orEmpty().contains("private"))
        }
        enqueue("""{"version":"0.14.0"}""")
        enqueue("private", 401)
        assertEquals(401, probeError().status)
    }

    @Test fun loginRejectionPreservesStatusWithoutProviderDetails() {
        for (status in listOf(400, 401, 403, 422, 429)) {
            enqueue("""{"detail":"private"}""", status)
            val error = assertThrows(ApiException::class.java) {
                runBlocking { api.signIn(endpoint(), "user@example.test", "synthetic") }
            }
            assertEquals(status, error.status)
            assertFalse(error.message.orEmpty().contains("private"))
            if (status in setOf(400, 401)) assertEquals("Check your email and password and try again.", error.message)
        }
    }
}
