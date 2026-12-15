package com.maticcm.openwebuiclient.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class RegistrationCapabilities(
    val available: Boolean = false,
    val initialSetup: Boolean = false,
    val confirmPassword: Boolean = false,
)

// Provider names alone do not guarantee support for native PKCE session exchange.
fun JsonObject.signInMethods(): SignInCapabilities {
    val features = get("features") as? JsonObject ?: return SignInCapabilities()
    val accounts = features.flag("auth") != false
    val direct = accounts && features.flag("auth_trusted_header") != true
    val setup = flag("onboarding") == true
    return SignInCapabilities(
        passwordEnabled = direct && !setup && features.flag("enable_login_form") != false,
        ldapEnabled = direct && features.flag("enable_ldap") == true,
        registration = registrationCapabilities(),
        browserEnabled = accounts && !setup && features.flag("auth_sessions") == true,
    )
}

fun JsonObject.registrationCapabilities(): RegistrationCapabilities {
    val features = get("features") as? JsonObject ?: return RegistrationCapabilities()
    val firstAccount = flag("onboarding") == true
    val available = features.flag("auth") != false && features.flag("auth_trusted_header") != true &&
        features.flag("enable_login_form") == true && (firstAccount || features.flag("enable_signup") == true)
    return RegistrationCapabilities(
        available = available,
        initialSetup = firstAccount && available,
        confirmPassword = features.flag("enable_signup_password_confirmation") == true,
    )
}

// Keep credentials out of generated toString output.
class RegistrationRequest(val name: String, val email: String, val password: String) {
    fun body(): JsonObject = buildJsonObject {
        put("name", name.trim())
        put("email", email.trim())
        put("password", password)
    }
}

sealed interface RegistrationResult {
    class SignedIn(val account: Account) : RegistrationResult
    data object PendingApproval : RegistrationResult
    data object VerificationRequired : RegistrationResult
}

enum class RegistrationNotice { PendingApproval, VerificationRequired }

fun parseRegistrationResult(response: JsonObject): RegistrationResult {
    if (response.text("next_step") == "pending" || response.text("role") == "pending") {
        return RegistrationResult.PendingApproval
    }
    parseMfaChallenge(response)?.let { throw MfaRequired(it) }
    val token = response.text("token")?.takeIf(String::isNotBlank)
        ?: throw ApiException(null, "Open WebUI did not confirm registration. Check your account by signing in.")
    return RegistrationResult.SignedIn(Account(token, response.text("name").orEmpty()))
}

private fun JsonObject.flag(key: String) = (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
