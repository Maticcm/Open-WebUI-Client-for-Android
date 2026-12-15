package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

class MfaRepositoryTest {
    private val secret = "sample-login-challenge-token"
    private val setupKey = "ABCDEFGHIJKLMNOP234567AB"
    private val reset = "synthetic-operator-reset-token"
    private fun challenge(step: String, token: String = secret) = buildJsonObject {
        put("next_step", step)
        put("challenge_token", token)
        put("expires_in", 120)
    }

    @Test
    fun signupAndLoginRejectInvalidChallengesWithoutTreatingThemAsSessions() {
        val verify = challenge("verify")
        val required = assertFailsWith<MfaRequired> { parseRegistrationResult(verify) }
        assertEquals(MfaStep.Verify, required.challenge.step)
        assertEquals(120, required.challenge.expiresIn)
        assertFalse(required.toString().contains(secret))
        assertFalse(required.challenge.toString().contains(secret))
        assertNull(parseMfaChallenge(buildJsonObject { put("token", "ordinary") }))
        assertNull(parseMfaChallenge(buildJsonObject { put("next_step", "pending") }))
        assertFailsWith<ApiException> { parseMfaChallenge(challenge("unknown")) }
        assertFailsWith<ApiException> { parseMfaChallenge(challenge("verify", "short")) }
        assertFailsWith<ApiException> { parseMfaChallenge(JsonObject(verify + ("expires_in" to JsonPrimitive(0)))) }
        assertFailsWith<ApiException> { parseMfaChallenge(JsonObject(verify - "next_step")) }
    }

    @Test
    fun verifiesAuthenticatorOrRecoveryCodeAndPreservesLeadingZeroes() = runTest {
        val login = checkNotNull(parseMfaChallenge(challenge("verify")))
        var calls = 0
        val repository = MfaRepository { path, body, delete ->
            assertEquals("api/v1/auths/mfa/verify", path.joinToString("/"))
            assertFalse(delete)
            assertEquals(secret, checkNotNull(body)["challenge_token"]?.jsonPrimitive?.content)
            val recovery = calls++ == 1
            assertEquals(JsonPrimitive(recovery), body["recovery"])
            assertEquals(JsonPrimitive(if (recovery) "fixture-recovery" else "012345"), body["code"])
            buildJsonObject { put("token", "session"); put("name", "Ada") }
        }
        assertFailsWith<ApiException> { repository.verify(login, "abc123") }
        assertFailsWith<ApiException> { repository.start(login) }
        assertEquals("session", repository.verify(login, " 012345 ").token)
        assertEquals("Ada", repository.verify(login, "fixture-recovery", recovery = true).displayName)
        assertEquals(2, calls)
    }

    @Test
    fun operatorResetUsesFreshChallengeForEnrollmentAndStoresNoDiagnostics() = runTest {
        val login = checkNotNull(parseMfaChallenge(challenge("recover")))
        val fresh = "new-enrollment-challenge-value"
        val routes = mutableListOf<String>()
        val repository = MfaRepository { path, payload, _ ->
            val route = path.drop(4).joinToString("/")
            routes += route
            val body = checkNotNull(payload)
            assertEquals(JsonPrimitive(if (route == "recover") secret else fresh), body["challenge_token"])
            when (route) {
                "recover" -> {
                    assertEquals(JsonPrimitive(reset), body["reset_token"])
                    challenge("enroll", fresh)
                }
                "enroll/start" -> buildJsonObject { put("manual_key", setupKey) }
                "enroll/confirm" -> buildJsonObject {
                    assertEquals(JsonPrimitive("234567"), body["code"])
                    put("token", "enrolled-session")
                    putJsonArray("recovery_codes") { add("first-code"); add("second-code") }
                }
                else -> error("Unexpected route")
            }
        }
        val enrollment = repository.recover(login, reset)
        val setup = repository.start(enrollment)
        assertEquals(setupKey, setup.manualKey)
        assertFalse(setup.toString().contains(setupKey))
        val enrolled = repository.confirm(enrollment, "234567")
        assertEquals("enrolled-session", enrolled.account?.token)
        assertEquals(listOf("first-code", "second-code"), enrolled.recoveryCodes)
        assertFalse(enrolled.toString().contains("first-code"))
        assertEquals(listOf("recover", "enroll/start", "enroll/confirm"), routes)
    }

    @Test
    fun replacementAndRegenerationReturnCodesWithoutCreatingSessions() = runTest {
        val repository = MfaRepository { path, body, _ ->
            when (path.drop(4).joinToString("/")) {
                "status" -> buildJsonObject {
                    assertNull(body)
                    put("enabled", true)
                    put("required", false)
                    put("recovery_codes_remaining", 7)
                }
                "replace" -> {
                    assertEquals(JsonPrimitive(true), body?.get("recovery"))
                    challenge("enroll")
                }
                "enroll/confirm", "recovery/codes" -> buildJsonObject {
                    assertNotNull(body)
                    putJsonArray("recovery_codes") { add("new-code") }
                }
                else -> error("Unexpected route")
            }
        }
        assertEquals(MfaStatus(true, false, 7), repository.status())
        val replacement = repository.replace("backup", true)
        val replaced = repository.confirm(replacement, "123456")
        assertNull(replaced.account)
        assertEquals(listOf("new-code"), replaced.recoveryCodes)
        assertEquals(listOf("new-code"), repository.regenerate("123456"))
    }

    @Test
    fun failuresDoNotLeakCodesRetryOrSwallowCancellation() = runTest {
        var calls = 0
        val failed = MfaRepository { _, _, _ -> calls++; throw ApiException(401, "Untrusted detail 123456") }
        val failure = assertFailsWith<ApiException> { failed.regenerate("123456") }
        assertEquals(401, failure.status)
        assertFalse(failure.toString().contains("123456"))
        assertEquals(1, calls)
        val cancelled = MfaRepository { _, _, _ -> throw CancellationException() }
        assertFailsWith<CancellationException> { cancelled.status() }
        val malformed = MfaRepository { _, _, _ ->
            buildJsonObject { putJsonArray("recovery_codes") { add("duplicate"); add("duplicate") } }
        }
        assertFailsWith<ApiException> { malformed.regenerate("123456") }
    }
}
