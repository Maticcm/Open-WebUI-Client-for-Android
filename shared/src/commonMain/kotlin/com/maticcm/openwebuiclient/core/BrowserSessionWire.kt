package com.maticcm.openwebuiclient.core

import kotlinx.serialization.json.*

/** Open WebUI native-session wire format shared by each platform transport. */
object BrowserSessionWire {
    val apiPath = listOf("api", "v1", "auths", "sessions")

    private val sessionId = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
    private val state = Regex("""[A-Za-z0-9_-]{32,256}""")
    private val challenge = Regex("""[A-Za-z0-9_-]{43}""")
    private val verifier = Regex("""[A-Za-z0-9._~-]{43,128}""")
    private val redirect = Regex("""http://127\.0\.0\.1:([0-9]{1,5})(?:/[^?#\\\s]*)?""")
    private val headerName = Regex("[!#$%&'*+.^_|~0-9A-Za-z-]+")
    private val callbackCode = Regex("[A-Za-z0-9._~-]+")

    private fun validRedirect(value: String): Boolean {
        if (value.length > 2048) return false
        val port = redirect.matchEntire(value)?.groupValues?.get(1)?.toIntOrNull() ?: return false
        return port in 1..65535
    }

    private fun validSecret(value: String) = value.length in 1..8192 && value.all { it in '!'..'~' }
    private fun invalidRequest() = ApiException(null, "Invalid browser sign-in request.")
    private fun invalidResponse(): Nothing = throw ApiException(null, "The server returned an unexpected response.")
    private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.long(key: String) = (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull

    fun requestBody(request: BrowserSessionChallenge): JsonObject {
        val name = request.name.trim()
        if (name.length !in 1..100 || name.any { it.isISOControl() } ||
            !validRedirect(request.redirectUri) || !state.matches(request.state) || !challenge.matches(request.codeChallenge)
        ) throw invalidRequest()
        return buildJsonObject {
            put("name", name)
            put("redirect_uri", request.redirectUri)
            put("state", request.state)
            put("code_challenge", request.codeChallenge)
        }
    }

    fun requestId(response: JsonObject): String =
        response.string("session_id")?.takeIf(sessionId::matches) ?: invalidResponse()

    fun authorizationPath(id: String): List<String> {
        if (!sessionId.matches(id)) throw invalidRequest()
        return listOf("auth", "sessions", id)
    }

    fun exchangeBody(exchange: BrowserSessionExchange): JsonObject {
        if (!sessionId.matches(exchange.sessionId) || !validSecret(exchange.code) ||
            !verifier.matches(exchange.codeVerifier) || !validRedirect(exchange.redirectUri)
        ) throw invalidRequest()
        return buildJsonObject {
            put("session_id", exchange.sessionId)
            put("code", exchange.code)
            put("code_verifier", exchange.codeVerifier)
            put("redirect_uri", exchange.redirectUri)
        }
    }

    fun refreshBody(id: String, refreshToken: String, requestId: String): JsonObject {
        if (!sessionId.matches(id) || !validSecret(refreshToken) || !sessionId.matches(requestId)) throw invalidRequest()
        return buildJsonObject {
            put("refresh_token", refreshToken)
            put("request_id", requestId)
        }
    }

    fun revokePath(id: String): List<String> {
        if (!sessionId.matches(id)) throw invalidRequest()
        return apiPath + id
    }

    fun tokens(response: JsonObject, expectedId: String): BrowserSessionTokens {
        val id = requestId(response)
        val token = response.string("token")?.takeIf(::validSecret) ?: invalidResponse()
        val refresh = response.string("refresh_token")?.takeIf(::validSecret) ?: invalidResponse()
        val expiresAt = response.long("expires_at") ?: invalidResponse()
        val refreshExpiresAt = response.long("refresh_expires_at") ?: invalidResponse()
        if (!id.equals(expectedId, ignoreCase = true) || response.string("token_type") != "Bearer" ||
            expiresAt <= 0 || refreshExpiresAt < expiresAt
        ) invalidResponse()
        return BrowserSessionTokens(id, token, expiresAt, refresh, refreshExpiresAt)
    }

    /** Bounded HTTP/1.1 header text from a socket already bound to IPv4 loopback. */
    fun callback(headers: String, expectedPath: String, port: Int, expectedState: String): String? {
        val lines = headers.split("\r\n")
        if (headers.length > 16_384 || lines.any { line -> line.any { it !in ' '..'~' } }) return null
        val request = lines.first().split(' ')
        if (request.size != 3 || request[0] != "GET" || request[2] != "HTTP/1.1") return null
        val target = request[1]
        if (target.substringBefore('?') != expectedPath || '?' !in target || '#' in target) return null
        var host: String? = null
        var lengthSeen = false
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon <= 0) return null
            val name = line.substring(0, colon)
            if (!headerName.matches(name)) return null
            val value = line.substring(colon + 1).trim()
            when {
                name.equals("host", true) -> {
                    if (host != null) return null
                    host = value
                }
                name.equals("transfer-encoding", true) -> return null
                name.equals("content-length", true) -> {
                    if (lengthSeen || value != "0") return null
                    lengthSeen = true
                }
            }
        }
        if (host != "127.0.0.1:$port") return null
        val parameters = mutableMapOf<String, String>()
        for (pair in target.substringAfter('?').split('&')) {
            val separator = pair.indexOf('=')
            if (separator <= 0) return null
            val key = decodeQueryPart(pair.substring(0, separator)) ?: return null
            val value = decodeQueryPart(pair.substring(separator + 1)) ?: return null
            if ((key != "state" && key != "code") || parameters.put(key, value) != null) return null
        }
        val returnedState = parameters["state"] ?: return null
        var difference = expectedState.length xor returnedState.length
        for (index in expectedState.indices) {
            difference = difference or (expectedState[index].code xor (returnedState.getOrNull(index)?.code ?: 0))
        }
        if (difference != 0) return null
        return parameters["code"]?.takeIf { it.length in 1..8192 && callbackCode.matches(it) }
    }

    // Only the ASCII unreserved state and code can pass the validation above.
    private fun decodeQueryPart(value: String): String? = buildString {
        var index = 0
        while (index < value.length) {
            val char = value[index++]
            if (char == '%') {
                if (index + 1 >= value.length) return null
                val high = value[index++].digitToIntOrNull(16) ?: return null
                val low = value[index++].digitToIntOrNull(16) ?: return null
                append((high * 16 + low).toChar())
            } else append(if (char == '+') ' ' else char)
        }
    }
}
