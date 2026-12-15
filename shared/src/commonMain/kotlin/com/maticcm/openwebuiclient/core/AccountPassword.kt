package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Bound to a single authenticated session. A successful update revokes existing sessions. */
class AccountPassword(
    private val request: suspend (List<String>, JsonObject?, Boolean) -> JsonElement,
) {
    suspend fun change(current: String, replacement: String, confirmation: String) {
        require(current.isNotEmpty() && replacement.isNotEmpty())
        require(replacement == confirmation && current != replacement)
        // Never retry an uncertain write, echo server-provided validation text or trim passwords.
        val result = try {
            request(listOf("api", "v1", "auths", "update", "password"), buildJsonObject {
                put("password", current)
                put("new_password", replacement)
            }, false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val status = (failure as? ApiException)?.status
            throw ApiException(status, when (status) {
                400, 422 -> "Check your current password and the server’s password requirements."
                401, 409 -> "Your session changed. Sign in again before trying to change your password."
                403, 404, 405 -> "Password changes are unavailable for this account."
                429 -> "Too many attempts. Wait a few minutes before trying again."
                else -> "Couldn’t confirm the change. Check which password works before trying again."
            })
        }
        if (result != JsonPrimitive(true)) throw ApiException(null, "The server didn’t confirm the password change.")
    }

    companion object {
        fun warning(current: String, replacement: String, confirmation: String): String? = when {
            replacement.isNotEmpty() && current == replacement -> "Choose a different password."
            confirmation.isNotEmpty() && replacement != confirmation -> "The new passwords don’t match."
            else -> null
        }
    }
}
