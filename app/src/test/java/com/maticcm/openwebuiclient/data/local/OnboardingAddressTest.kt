package com.maticcm.openwebuiclient.data.local

import com.maticcm.openwebuiclient.core.ServerEndpoint
import org.junit.Assert.*
import org.junit.Test

class OnboardingAddressTest {
    @Test fun preservesHomeNetworkNamesAndCaseSensitiveProxyPaths() {
        assertEquals(ServerEndpoint("https://nas.local:8443/Home%20AI"),
            ServerAddress.parse("  NAS.local:8443/Home%20AI/ ", false))
        assertEquals(ServerEndpoint("https://[fd00::7]/AI"),
            ServerAddress.parse("fd00::7/AI", false))
        assertEquals(ServerEndpoint("https://work_lan"),
            ServerAddress.parse("work_lan", false))
        assertEquals(ServerEndpoint("http://[::1]:8080/UI", allowInsecure = true),
            ServerAddress.parse("HTTP://[::1]:8080/UI/", true))
        assertFalse(ServerAddress.parse("192.168.10.8:8080", true).allowInsecure)
    }

    @Test fun rejectsInvalidPortHostAndMistypedProtocolBeforeAnyRequest() {
        for (input in listOf(
            "https://", "https:///site", "server:", "server:0", "server:8080x", "server:65536",
            "https://[fd00::1]:", "https://https://example.test", "https:/example.test", "http//example.test",
            "example..test", ".example.test", "https://999.1.1.1", "127.1", "192.168.01.4", "https://server:+80",
        )) {
            assertThrows(input, IllegalArgumentException::class.java) { ServerAddress.parse(input, true) }
        }
    }

    @Test fun privateInputIsNeverEchoedAndHttpRequiresConsent() {
        for (input in listOf("https://private@server", "server?token=private", "https://server/private#fragment",
            "http://private.local", "https://server/private%2fother", "server/%2e./private")) {
            val error = assertThrows(input, IllegalArgumentException::class.java) { ServerAddress.parse(input, false) }
            assertFalse(error.message.orEmpty().contains("private"))
        }
    }
}
