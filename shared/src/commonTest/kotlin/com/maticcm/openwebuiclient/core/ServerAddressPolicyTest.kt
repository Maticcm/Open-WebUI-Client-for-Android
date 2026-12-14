package com.maticcm.openwebuiclient.core

import kotlin.test.*

class ServerAddressPolicyTest {
    @Test fun defaultsToHttpsAndRetainsPrefix() {
        assertEquals("https://nas.local:8443/a%20b/", ServerAddressPolicy.prepare(" nas.local:8443/a%20b/ "))
        assertEquals("https://[fd00::7]/AI", ServerAddressPolicy.prepare("fd00::7/AI"))
        assertFalse(ServerAddressPolicy.isPrivateHttp("https://10.1.1.1", "10.1.1.1"))
    }

    @Test fun rejectsAmbiguityBeforeParsing() {
        listOf("https://a@b", "https://a/b?c", "http://a/#fragment", "http://10.0.0.1:0",
            "https://a/%2F", "http://a/x/%2e./y", "http://a:65536", "file:///test").forEach {
            assertFailsWith<IllegalArgumentException>(it) { ServerAddressPolicy.prepare(it) }
        }
    }

    @Test fun consentIsLimitedToLiteralPrivateIpv4() {
        listOf("10.0.2.2", "172.16.0.1", "172.31.255.254", "192.168.1.114").forEach {
            assertTrue(ServerAddressPolicy.isPrivateHttp("http://$it:8080/proxy", it))
        }
        listOf("172.15.0.1", "172.32.0.1", "192.169.0.1", "192.168.00.1", "10.1", "10.0.0.256",
            "10.1.1.1.example", "10.1.1.1.", "nas.local", "127.0.0.1", "8.8.8.8", "10.0.0.+1").forEach {
            assertFalse(ServerAddressPolicy.isPrivateHttp("http://$it", it), it)
        }
        assertFalse(ServerAddressPolicy.isPrivateHttp("http://10.0.0.1:80@other", "10.0.0.1"))
        assertFalse(ServerAddressPolicy.isPrivateHttp("http://other", "10.0.0.1"))
    }
}
