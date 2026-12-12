package com.maticcm.openwebuiclient.data.local

import com.maticcm.openwebuiclient.core.ServerEndpoint
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object ServerAddress {
    private val schemeDelimiter = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
    private val webSchemePrefix = Regex("^https?(?::|//)", RegexOption.IGNORE_CASE)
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
        require(authority.isNotEmpty()) { "Enter a server name or IP address after the protocol." }
        require('@' !in authority && '%' !in authority) {
            "Enter a server host without embedded credentials."
        }
        val portSuffix = authority.substringAfterLast(']')
        if (':' in portSuffix) {
            val port = portSuffix.substringAfter(':')
            require(port.isNotEmpty() && port.all { it in '0'..'9' } && (port.toIntOrNull() ?: 0) in 1..65535) {
                "Use a port between 1 and 65535."
            }
        }
        require(!ambiguousEscape.containsMatchIn(path) && !malformedEscape.containsMatchIn(path) &&
            path.split('/').none { segment -> encodedDot.replace(segment, ".") in setOf(".", "..") }
        ) { "Enter a server path without ambiguous percent escapes or parent segments." }

        val url = rawAddress.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Enter a valid server host and port.")
        val host = url.host.removeSuffix(".")
        require(host.isNotEmpty() && host.split('.').none { it.isEmpty() }) {
            "Check the dots in your server name."
        }
        if (host.all { it in '0'..'9' || it == '.' }) {
            val octets = host.split('.')
            require(octets.size == 4 && octets.all { (it.toIntOrNull() ?: -1) in 0..255 && (it == "0" || !it.startsWith('0')) }) {
                "Use a full IPv4 address, such as 192.168.1.20."
            }
        }
        require(url.isHttps || allowHttp) { "Confirm that you want to use an unencrypted HTTP connection." }
        return ServerEndpoint(baseUrl = url.toString().trimEnd('/'), allowInsecure = !url.isHttps)
    }
}
