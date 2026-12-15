package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import kotlin.time.TimeSource
import kotlin.time.Duration.Companion.seconds

enum class MfaStep { Enroll, Verify, Recover }
data class MfaStatus(val enabled: Boolean, val required: Boolean, val recoveryCodesRemaining: Int)

// Keep short-lived secrets out of generated toString(), serialization and saved UI state.
class MfaChallenge internal constructor(
    val step: MfaStep,
    val expiresIn: Int,
    internal val token: String,
    internal val replacement: Boolean,
) {
    private val deadline = TimeSource.Monotonic.markNow() + expiresIn.seconds
    val expired: Boolean get() = deadline.hasPassedNow()
}

class MfaRequired(val challenge: MfaChallenge) : ApiException(null, "Complete two-step verification.")
class MfaSetup internal constructor(val manualKey: String)
class MfaEnrollment internal constructor(val account: Account?, val recoveryCodes: List<String>)

/** Native password/LDAP/registration responses supply a challenge directly.
 * The POST /challenge bootstrap relies on browser cookies and stays in the browser. */
fun parseMfaChallenge(response: JsonObject): MfaChallenge? = response.challenge(replacement = false)

private fun JsonObject.challenge(replacement: Boolean): MfaChallenge? {
    val step = when (this["next_step"]?.stringValue()) {
        "enroll" -> MfaStep.Enroll
        "verify" -> MfaStep.Verify
        "recover" -> MfaStep.Recover
        null, "pending" -> {
            if (containsKey("challenge_token")) {
                throw ApiException(403, "This account requires a second sign-in factor. Continue in your browser.")
            }
            return null
        }
        else -> invalidMfa()
    }
    val token = this["challenge_token"]?.stringValue()?.takeIf {
        it.length in 20..160 && it.all { c -> c.code in 33..126 }
    } ?: invalidMfa()
    val ttl = number("expires_in")
    if (ttl <= 0) throw ApiException(null, "Verification expired. Start again.")
    return MfaChallenge(step, ttl, token, replacement)
}

/** Bind the transport to the endpoint and session that initiated this flow. Never replay a code. */
class MfaRepository(
    private val request: suspend (List<String>, JsonObject?, Boolean) -> JsonElement,
) {
    suspend fun status(): MfaStatus {
        val result = exchange("status")
        return MfaStatus(result.flag("enabled"), result.flag("required"),
            result.number("recovery_codes_remaining").takeIf { it >= 0 } ?: invalidMfa())
    }

    suspend fun start(challenge: MfaChallenge): MfaSetup {
        val result = exchange("enroll/start", challenge.body(MfaStep.Enroll))
        // Use the manual Base32 setup key. Do not execute or decode server-supplied SVG.
        return MfaSetup(result["manual_key"]?.stringValue()?.takeIf {
            it.length in 16..128 && it.all { c -> c in 'A'..'Z' || c in '2'..'7' }
        } ?: invalidMfa())
    }

    suspend fun confirm(challenge: MfaChallenge, code: String): MfaEnrollment {
        val result = exchange("enroll/confirm", challenge.body(MfaStep.Enroll) {
            put("code", factorCode(code, false))
        })
        // Replacing a factor revokes every login. Only initial enrollment establishes a session.
        return MfaEnrollment(if (challenge.replacement) null else result.session(), result.codes())
    }

    suspend fun verify(challenge: MfaChallenge, code: String, recovery: Boolean = false): Account =
        exchange("verify", challenge.body(MfaStep.Verify) { factor(code, recovery) }).session()

    suspend fun recover(challenge: MfaChallenge, resetToken: String): MfaChallenge {
        val result = exchange("recover", challenge.body(MfaStep.Recover) {
            val token = resetToken.trim()
            if (token.length !in 20..160) throw ApiException(null, "Enter the reset token from your administrator.")
            put("reset_token", token)
        })
        return result.enrollmentChallenge(replacement = false)
    }

    suspend fun replace(code: String, recovery: Boolean = false): MfaChallenge =
        exchange("replace", buildJsonObject { factor(code, recovery) }).enrollmentChallenge(replacement = true)

    suspend fun regenerate(code: String, recovery: Boolean = false): List<String> =
        exchange("recovery/codes", buildJsonObject { factor(code, recovery) }).codes()

    private fun JsonObject.enrollmentChallenge(replacement: Boolean) =
        challenge(replacement)?.takeIf { it.step == MfaStep.Enroll } ?: invalidMfa()

    private fun MfaChallenge.body(step: MfaStep, form: JsonObjectBuilder.() -> Unit = {}): JsonObject {
        if (expired || this.step != step) throw ApiException(null, "Restart two-step verification.")
        return buildJsonObject {
            put("challenge_token", token)
            form()
        }
    }

    private fun JsonObjectBuilder.factor(code: String, recovery: Boolean) {
        put("code", factorCode(code, recovery))
        put("recovery", recovery)
    }

    private fun factorCode(raw: String, recovery: Boolean): String {
        val code = raw.trim()
        if (recovery) {
            if (code.length !in 1..128) throw ApiException(null, "Enter one of your recovery codes.")
        } else if (code.length != 6 || !code.all { it in '0'..'9' }) {
            throw ApiException(null, "Enter the six digits from your authenticator.")
        }
        return code
    }

    private fun JsonObject.session(): Account {
        if (containsKey("challenge_token") || this["role"]?.stringValue() == "pending") invalidMfa()
        val access = this["token"]?.stringValue() ?: invalidMfa()
        return Account(normalizeAccessCredential(access), this["name"]?.stringValue().orEmpty())
    }

    private fun JsonObject.codes(): List<String> {
        val values = this["recovery_codes"] as? JsonArray ?: invalidMfa()
        if (values.size !in 1..100) invalidMfa()
        val codes = values.map { entry ->
            entry.stringValue()?.takeIf { it.length in 1..128 && it.all { c -> c.code in 33..126 } } ?: invalidMfa()
        }
        if (codes.toSet().size != codes.size) invalidMfa()
        return codes
    }

    private suspend fun exchange(route: String, body: JsonObject? = null): JsonObject {
        val result = try {
            request(listOf("api", "v1", "auths", "mfa") + route.split('/'), body, false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val status = (error as? ApiException)?.status
            // A 401 can indicate a bad factor, not necessarily an expired user session.
            throw ApiException(status, when (status) {
                401 -> when (route) {
                    "status" -> "Sign in again to check verification settings."
                    "recover" -> "The reset token is invalid or expired."
                    "enroll/start" -> "Verification expired. Start again."
                    else -> "Check the code or restart verification if it expired."
                }
                403 -> "Sign in again. If this continues, ask your administrator about two-step verification."
                404, 405 -> "This server doesn’t support two-step verification."
                409 -> "Verification changed on another device. Start again."
                422 -> "Check your verification details and try again."
                429 -> "Too many attempts. Wait before trying again."
                else -> "Couldn’t confirm verification with the server. Check your connection."
            })
        }
        return result as? JsonObject ?: invalidMfa()
    }
}

private fun invalidMfa(): Nothing = throw ApiException(null, "Unexpected verification response. Start again.")
private fun JsonElement.stringValue() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.number(key: String) =
    (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: invalidMfa()
private fun JsonObject.flag(key: String) =
    (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull ?: invalidMfa()
