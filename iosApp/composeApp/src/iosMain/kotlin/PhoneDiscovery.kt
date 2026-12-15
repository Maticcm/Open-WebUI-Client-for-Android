import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ServerEndpoint
import com.maticcm.openwebuiclient.core.SignInCapabilities
import com.maticcm.openwebuiclient.core.RegistrationCapabilities
import com.maticcm.openwebuiclient.core.registrationCapabilities

internal enum class PhoneSignInMethod { Password, Ldap }

internal data class PhoneServerDiscovery(
    val endpoint: ServerEndpoint,
    val name: String,
    val version: String,
    val methods: SignInCapabilities,
    val browserSignIn: Boolean,
    val setupRequired: Boolean,
    val accountsEnabled: Boolean,
    val registration: RegistrationCapabilities,
)

private val releaseVersion = Regex("""[vV]?[0-9]+(?:\.[0-9]+)+(?:[A-Za-z+-][A-Za-z0-9.+_-]*)?""")
private val legacyConfigStatuses = setOf(404, 405, 501)
private fun JsonObject.flag(key: String) = (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.serverVersion() = string("version")?.trim()?.takeIf {
    it.length <= 80 && releaseVersion.matches(it)
}

internal suspend fun HttpClient.discoverPhoneServer(endpoint: ServerEndpoint): PhoneServerDiscovery =
    withTimeoutOrNull(12_000) {
        val config = discoveryResource(endpoint, "config", allowMissing = true)
        val version = config?.serverVersion() ?: discoveryResource(endpoint, "version")?.serverVersion()
            ?: throw ApiException(null, "This server did not report a valid Open WebUI version.")
        val features = config?.get("features") as? JsonObject ?: JsonObject(emptyMap())
        val providers = (config?.get("oauth") as? JsonObject)?.get("providers") as? JsonObject
        val setupRequired = config?.flag("onboarding") == true
        val trustedHeader = features.flag("auth_trusted_header") == true
        val accountsEnabled = features.flag("auth") != false
        PhoneServerDiscovery(
            endpoint = endpoint,
            name = config?.string("name")?.trim()?.take(100)?.takeIf(String::isNotEmpty) ?: "Open WebUI",
            version = version,
            methods = SignInCapabilities(
                passwordEnabled = accountsEnabled && !trustedHeader && !setupRequired &&
                    features.flag("enable_login_form") != false,
                ldapEnabled = accountsEnabled && !trustedHeader && features.flag("enable_ldap") == true,
            ),
            browserSignIn = accountsEnabled && features.flag("auth_sessions") != false &&
                (features.flag("auth_sessions") == true || trustedHeader || providers?.isNotEmpty() == true),
            setupRequired = setupRequired,
            accountsEnabled = accountsEnabled,
            registration = config?.registrationCapabilities() ?: RegistrationCapabilities(),
        )
    } ?: throw ApiException(null, "The server did not respond. Check your connection and try again.")

private suspend fun HttpClient.discoveryResource(
    endpoint: ServerEndpoint,
    resource: String,
    allowMissing: Boolean = false,
): JsonObject? = prepareGet(endpoint.baseUrl + "/api/" + resource) {
    accept(ContentType.Application.Json)
}.execute { response ->
    val status = response.status.value
    if (allowMissing && status in legacyConfigStatuses) return@execute null
    if (!response.status.isSuccess()) throw ApiException(status, when (status) {
        in 300..399 -> "Use the final Open WebUI address, including any proxy path."
        401, 403 -> "A gateway is blocking Open WebUI. Ask your administrator about API access."
        404 -> "Open WebUI was not found. Check the address and any proxy path."
        else -> "Could not check this server (HTTP $status). Try again."
    })
    // Public configuration may include localization. Read only a bounded payload.
    val bytes = ByteArray(1024 * 1024 + 1)
    val channel = response.bodyAsChannel()
    var size = 0
    while (size < bytes.size) {
        val read = channel.readAvailable(bytes, size, bytes.size - size)
        if (read == -1) break
        size += read
    }
    if (size == bytes.size) throw ApiException(null, "The server sent an unusually large configuration.")
    val parsed = try {
        Json.parseToJsonElement(bytes.decodeToString(endIndex = size))
    } catch (_: IllegalArgumentException) {
        throw ApiException(null, "The address did not return an Open WebUI response. Check the proxy path.")
    }
    parsed as? JsonObject
        ?: throw ApiException(null, "The address did not return an Open WebUI response. Check the proxy path.")
}
