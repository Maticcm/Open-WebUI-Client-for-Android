package com.maticcm.openwebuiclient.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class AccountApiKeySecret internal constructor(val value: String) {
    override fun toString(): String = "AccountApiKeySecret(redacted)"
}

data class AccountApiKey(val hint: String, val secret: AccountApiKeySecret? = null)

class AccountApiKeyChanged(val current: AccountApiKey?) :
    ApiException(409, "The API key changed. Review its current status before trying again.")

/** Open WebUI exposes a single API key per account. Keep this transport bound to one session. */
class AccountApiKeys(
    private val request: suspend (path: List<String>, body: JsonObject?, delete: Boolean) -> JsonElement,
) {
    suspend fun current(): AccountApiKey? {
        val response = try {
            request(PATH, null, false)
        } catch (error: ApiException) {
            if (error.status == 404) return null
            throw error
        }
        val key = response.key()
        if (HINT.matches(key)) return AccountApiKey(key)
        // Older versions return the full key on GET. Use a hint until the user reveals it.
        return key.fullKey()
    }

    suspend fun generate(expectedHint: String?): AccountApiKey {
        checkCurrent(expectedHint)
        return request(PATH, JsonObject(emptyMap()), false).key().fullKey()
    }

    suspend fun revoke(expectedHint: String) {
        checkCurrent(expectedHint)
        if (request(PATH, null, true) != JsonPrimitive(true)) {
            throw ApiException(null, "The server did not confirm revocation.")
        }
    }

    private suspend fun checkCurrent(expectedHint: String?) {
        val current = current()
        if (current?.hint != expectedHint) throw AccountApiKeyChanged(current)
    }

    private fun JsonElement.key(): String =
        ((this as? JsonObject)?.get("api_key") as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: throw ApiException(null, "The server returned an invalid API key response.")

    private fun String.fullKey(): AccountApiKey {
        // Stock Open WebUI uses a UUID without separators.
        if (!KEY.matches(this)) throw ApiException(null, "The server returned an invalid API key.")
        return AccountApiKey("sk-…${takeLast(4)}", AccountApiKeySecret(this))
    }

    private companion object {
        val PATH = listOf("api", "v1", "auths", "api_key")
        val HINT = Regex("sk-…[0-9a-fA-F]{4}")
        val KEY = Regex("sk-[0-9a-fA-F]{32}")
    }
}
