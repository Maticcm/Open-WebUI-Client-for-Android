package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*

/** Only renewable app sessions are listed by Open WebUI. Browser cookies are outside this API. */
data class AccountSession internal constructor(
    val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val expiresAt: Long,
    val current: Boolean,
)

data class SessionListing(val sessions: List<AccountSession> = emptyList(), val notice: String? = null)

class AccountSessions(
    private val currentSessionId: String?,
    private val request: suspend (List<String>, JsonObject?, Boolean) -> JsonElement,
) {
    suspend fun list(): SessionListing = try {
        val response = request(BrowserSessionWire.apiPath, null, false) as? JsonArray ?: invalid()
        val seen = mutableSetOf<String>()
        val rows = response.map { entry ->
            val row = entry as? JsonObject ?: invalid()
            val id = row.text("id").lowercase()
            BrowserSessionWire.revokePath(id) // Validate before exposing any selectable action.
            if (!seen.add(id)) invalid()
            val name = row.text("name").replace(unsafeName, " ").trim()
            if (name.isBlank() || name.length > 200) invalid()
            AccountSession(id, name, row.timestamp("created_at"), row.timestamp("updated_at"),
                row.timestamp("expires_at"), id.equals(currentSessionId, ignoreCase = true))
        }
        SessionListing(rows)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        SessionListing(notice = when ((error as? ApiException)?.status) {
            401, 403 -> "Sign in again with your account to manage sessions."
            404, 405 -> "This server doesn’t support app session management."
            else -> "Couldn’t load app sessions. Try refreshing."
        })
    }

    /** Never replay an uncertain DELETE. A fresh listing lets the user reconcile a lost receipt. */
    suspend fun revoke(session: AccountSession): SessionListing {
        require(!session.current && !session.id.equals(currentSessionId, ignoreCase = true))
        val receipt = try {
            val result = request(BrowserSessionWire.revokePath(session.id), null, true)
            (result as? JsonObject)?.get("status") == JsonPrimitive(true)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        val fresh = list()
        return when {
            fresh.notice != null -> fresh.copy(notice = if (receipt) "Session revoked. Refresh to see the remaining sessions."
                else "Couldn’t confirm the change. Refresh before trying again.")
            fresh.sessions.any { it.id == session.id } -> fresh.copy(notice = "This session is still active.")
            else -> fresh.copy(notice = if (receipt) "Session revoked." else "This session is no longer active.")
        }
    }

    private fun JsonObject.text(key: String) =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: invalid()

    private fun JsonObject.timestamp(key: String) =
        (get(key) as? JsonPrimitive)?.longOrNull?.takeIf { it in 1..253402300799L } ?: invalid()

    private fun invalid(): Nothing = throw ApiException(null, "Invalid app session list.")

    private companion object {
        val unsafeName = Regex("[\\x00-\\x1f\\x7f\\u2028-\\u202e\\u2066-\\u2069]")
    }
}
