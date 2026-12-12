package com.maticcm.openwebuiclient.data.local

import com.maticcm.openwebuiclient.core.ServerEndpoint
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object ServerAddress {
    private val schemeDelimiter = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
    private val webSchemePrefix = Regex("^https?:", RegexOption.IGNORE_CASE)
    private val ambiguousEscape = Regex("%(?:2f|5c|00|0[1-9a-f]|1[0-9a-f]|7f)", RegexOption.IGNORE_CASE)
    private val malformedEscape = Regex("%(?![0-9a-fA-F]{2})")
    private val encodedDot = Regex("%2e", RegexOption.IGNORE_CASE)

    fun parse(address: String, allowHttp: Boolean): ServerEndpoint {
        val input = address.trim()
        require(input.isNotEmpty()) { "Enter your Open WebUI server address." }
        require(input.none { it.isWhitespace() || it.isISOControl() || it in "\\?#" }) {
            "Enter a server address without spaces, backslashes, a query, or a fragment."
        }

        val scheme = schemeDelimiter.find(input)
        val rawAddress = when {
            scheme != null -> {
                require(scheme.value.equals("https://", true) || scheme.value.equals("http://", true)) {
                    "Use an HTTPS or HTTP server address."
                }
                input
            }
            webSchemePrefix.containsMatchIn(input) -> throw IllegalArgumentException("Use https:// or http:// before the server name.")
            else -> {
                val host = input.substringBefore('/')
                if (!host.startsWith('[') && host.count { it == ':' } > 1) {
                    "https://[$host]${input.drop(host.length)}"
                } else {
                    "https://$input"
                }
            }
        }

        val authorityAndPath = rawAddress.substringAfter("://")
        val authority = authorityAndPath.substringBefore('/')
        val path = authorityAndPath.substringAfter('/', "")
        require(authority.isNotEmpty() && '@' !in authority && '%' !in authority) {
            "Enter a server host without embedded credentials."
        }
        require(!ambiguousEscape.containsMatchIn(path) && !malformedEscape.containsMatchIn(path) &&
            path.split('/').none { segment -> encodedDot.replace(segment, ".") in setOf(".", "..") }
        ) { "Enter a server path without ambiguous percent escapes or parent segments." }

        val url = rawAddress.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Enter a valid server host and port.")
        require(url.isHttps || allowHttp) { "Confirm that you want to use an unencrypted HTTP connection." }
        return ServerEndpoint(baseUrl = url.toString().trimEnd('/'), allowInsecure = !url.isHttps)
    }
}
