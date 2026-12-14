package com.maticcm.openwebuiclient.core

/** Validate before native URL parsers can normalize away ambiguous input. */
object ServerAddressPolicy {
    private val schemeDelimiter = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
    private val webSchemePrefix = Regex("^https?(?::|//)", RegexOption.IGNORE_CASE)
    private val ambiguousEscape = Regex("%(?:2f|5c|00|0[1-9a-f]|1[0-9a-f]|7f)", RegexOption.IGNORE_CASE)
    private val malformedEscape = Regex("%(?![0-9a-fA-F]{2})")
    private val encodedDot = Regex("%2e", RegexOption.IGNORE_CASE)

    fun prepare(address: String): String {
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

        return rawAddress
    }

    fun validateHost(parsedHost: String) {
        val host = parsedHost.removeSuffix(".")
        require(host.isNotEmpty() && host.split('.').none { it.isEmpty() }) {
            "Check the dots in your server name."
        }
        if (host.all { it in '0'..'9' || it == '.' }) {
            val octets = host.split('.')
            require(octets.size == 4 && octets.all { (it.toIntOrNull() ?: -1) in 0..255 && (it == "0" || !it.startsWith('0')) }) {
                "Use a full IPv4 address, such as 192.168.1.20."
            }
        }
    }

    /** Compare the literal authority as well as the parsed host. Never resolve a name for HTTP consent. */
    fun isPrivateHttp(address: String, parsedHost: String): Boolean {
        if (!address.startsWith("http://", ignoreCase = true)) return false
        val authority = address.substringAfter("://").substringBefore('/')
        if (authority.substringBefore(':') != parsedHost) return false
        val port = authority.substringAfter(':', "")
        if (':' in authority && (port.any { it !in '0'..'9' } || (port.toIntOrNull() ?: 0) !in 1..65535))
            return false
        val parts = parsedHost.split('.')
        if (parts.size != 4 || parts.any { part ->
                part.isEmpty() || part.length > 3 || part.any { it !in '0'..'9' } ||
                    (part.length > 1 && part.first() == '0') || part.toInt() !in 0..255
            }) return false
        return when (parts[0]) {
            "10" -> true
            "172" -> parts[1].toInt() in 16..31
            "192" -> parts[1] == "168"
            else -> false
        }
    }
}
