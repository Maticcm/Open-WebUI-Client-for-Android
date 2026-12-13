package com.maticcm.openwebuiclient.data.network

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class NativeSessionLoopbackTest {
    private fun socket(uri: URI): Socket = Socket().apply {
        connect(InetSocketAddress(InetAddress.getByName("127.0.0.1"), uri.port), 1_000)
        soTimeout = 2_000
    }

    private fun request(uri: URI, target: String, host: String = "127.0.0.1:${uri.port}",
        method: String = "GET", extra: String = ""): String = socket(uri).use { client ->
        val request = "$method $target HTTP/1.1\r\nHost: $host\r\n$extra\r\n"
        client.getOutputStream().write(request.toByteArray(Charsets.US_ASCII))
        client.getInputStream().bufferedReader(Charsets.US_ASCII).readText()
    }

    @Test fun unpredictableAttemptsBindOnlyLoopbackAndDoNotReuseThePort() {
        NativeSessionLoopback.open().use { first ->
            NativeSessionLoopback.open().use { second ->
                val a = URI(first.redirectUri)
                val b = URI(second.redirectUri)
                assertEquals("http", a.scheme)
                assertEquals("127.0.0.1", a.host)
                assertTrue(first.boundAddress.isLoopbackAddress)
                assertEquals("127.0.0.1", first.boundAddress.hostAddress)
                assertTrue(a.port in 1..65535)
                assertNotEquals(a.path, b.path)
                assertNotEquals(first.state, second.state)
                assertEquals(64, first.state.length)
                val duplicate = ServerSocket()
                try {
                    duplicate.reuseAddress = false
                    assertTrue(runCatching {
                        duplicate.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), a.port))
                    }.isFailure)
                } finally { duplicate.close() }
            }
        }
    }

    @Test fun invalidRequestsDoNotConsumeValidCallbackAndSuccessCannotReplay() = runBlocking {
        NativeSessionLoopback.open().use { listener ->
            val uri = URI(listener.redirectUri)
            val code = "header.payload-signature~ok"
            val good = "${uri.rawPath}?code=$code&state=${listener.state}"
            val result = async(start = CoroutineStart.UNDISPATCHED) { listener.awaitCode(5_000) }
            assertTrue(request(uri, "${uri.rawPath}?code=$code&state=wrong").startsWith("HTTP/1.1 400"))
            assertTrue(request(uri, "/wrong?code=$code&state=${listener.state}").startsWith("HTTP/1.1 400"))
            assertTrue(request(uri, "${uri.rawPath}?code=$code").startsWith("HTTP/1.1 400"))
            assertTrue(request(uri, "${uri.rawPath}?code=&state=${listener.state}").startsWith("HTTP/1.1 400"))
            assertTrue(request(uri, "$good&unexpected=value").startsWith("HTTP/1.1 400"))
            assertTrue(request(uri, "$good&state=${listener.state}").startsWith("HTTP/1.1 400"))
            assertTrue(request(uri, "$good&code=other").startsWith("HTTP/1.1 400"))
            assertTrue(request(uri, "${uri.rawPath}?code=bad%0Acode&state=${listener.state}").startsWith("HTTP/1.1 400"))
            assertTrue(request(uri, good, host = "evil.example:${uri.port}").startsWith("HTTP/1.1 400"))
            assertTrue(request(uri, good, method = "POST").startsWith("HTTP/1.1 400"))
            assertTrue(request(uri, good, extra = "Content-Length: 1\r\n").startsWith("HTTP/1.1 400"))
            assertTrue(request(uri, good, extra = "Host: 127.0.0.1:${uri.port}\r\n").startsWith("HTTP/1.1 400"))
            assertTrue(request(uri, good).startsWith("HTTP/1.1 200"))
            assertEquals(code, withTimeout(3_000) { result.await() })
            assertTrue(runCatching { socket(uri).close() }.isFailure)
            assertTrue(runCatching { listener.awaitCode(100) }.isFailure)
        }
    }

    @Test fun oversizedAndSlowConnectionsCannotBlockAValidCallback() = runBlocking {
        NativeSessionLoopback.open().use { listener ->
            val uri = URI(listener.redirectUri)
            val result = async(start = CoroutineStart.UNDISPATCHED) { listener.awaitCode(5_000) }
            socket(uri).use { slow ->
                slow.getOutputStream().write("GET / HTTP/1.1\r\nHost: ".toByteArray())
                // Dripped bytes must not extend the fixed per-client deadline.
                repeat(5) {
                    TimeUnit.MILLISECONDS.sleep(300)
                    runCatching { slow.getOutputStream().write('x'.code) }
                }
            }
            runCatching { request(uri, "/${"a".repeat(17_000)}") }
            val target = "${uri.rawPath}?state=${listener.state}&code=valid.jwt"
            assertTrue(request(uri, target).startsWith("HTTP/1.1 200"))
            assertEquals("valid.jwt", withTimeout(3_000) { result.await() })
        }
    }

    @Test fun cancellationClosesTheListenerAndAnIncompleteConnection() = runBlocking {
        NativeSessionLoopback.open().use { listener ->
            val uri = URI(listener.redirectUri)
            val result = async(start = CoroutineStart.UNDISPATCHED) { listener.awaitCode(5_000) }
            socket(uri).use { client ->
                client.getOutputStream().write("GET / HTTP/1.1\r\n".toByteArray())
                result.cancelAndJoin()
                val read = runCatching { client.getInputStream().read() }
                assertTrue(read.getOrNull() == -1 || read.exceptionOrNull() is java.net.SocketException)
            }
            assertTrue(runCatching { socket(uri).close() }.isFailure)
        }
    }

    @Test fun timeoutClosesListenerAndNeverReturnsAnAuthorizationCode() = runBlocking {
        NativeSessionLoopback.open().use { listener ->
            val uri = URI(listener.redirectUri)
            val error = runCatching { listener.awaitCode(150) }.exceptionOrNull()
            assertTrue(error is java.net.SocketTimeoutException)
            assertTrue(runCatching { socket(uri).close() }.isFailure)
        }
    }
}
