package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountApiKeysTest {
    private val syntheticKey = "sk-00000000000000000000000000001234"

    @Test
    fun legacyReadsRetainTheSecretWithoutExposingItInTheHintOrDiagnosticString() = runTest {
        val keys = AccountApiKeys { path, body, delete ->
            assertEquals(listOf("api", "v1", "auths", "api_key"), path)
            assertNull(body)
            assertFalse(delete)
            JsonObject(mapOf("api_key" to JsonPrimitive(syntheticKey)))
        }
        val active = checkNotNull(keys.current())
        assertEquals("sk-…1234", active.hint)
        assertEquals(syntheticKey, active.secret?.value)
        assertFalse(active.toString().contains(syntheticKey))
    }

    @Test
    fun changedHintPreventsRotationOrRevocation() = runTest {
        val keys = AccountApiKeys { _, body, delete ->
            assertNull(body)
            assertFalse(delete)
            JsonObject(mapOf("api_key" to JsonPrimitive("sk-…1234")))
        }
        val conflict = assertFailsWith<AccountApiKeyChanged> { keys.generate("sk-…4567") }
        assertEquals("sk-…1234", conflict.current?.hint)
        assertNull(conflict.current?.secret)
        assertFailsWith<AccountApiKeyChanged> { keys.revoke("sk-…4567") }
    }

    @Test
    fun generationWithNoKeyPostsOnceAndReturnsTheNewSecret() = runTest {
        var requests = 0
        val keys = AccountApiKeys { _, body, delete ->
            assertFalse(delete)
            requests++
            if (body == null) throw ApiException(404, "Fixture has no key.")
            JsonObject(mapOf("api_key" to JsonPrimitive(syntheticKey)))
        }
        assertEquals(syntheticKey, keys.generate(null).secret?.value)
        assertEquals(2, requests)
    }

    @Test
    fun revocationRequiresAnAffirmativeReceipt() = runTest {
        var revoked = false
        val keys = AccountApiKeys { _, _, delete ->
            if (!delete) JsonObject(mapOf("api_key" to JsonPrimitive("sk-…1234")))
            else JsonPrimitive(revoked)
        }
        assertFailsWith<ApiException> { keys.revoke("sk-…1234") }
        revoked = true
        keys.revoke("sk-…1234")
        assertTrue(revoked)
    }
}
