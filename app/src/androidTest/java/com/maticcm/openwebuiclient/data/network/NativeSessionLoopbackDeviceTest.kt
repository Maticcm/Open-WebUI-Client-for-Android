package com.maticcm.openwebuiclient.data.network

import java.net.Socket
import java.net.URI
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

class NativeSessionLoopbackDeviceTest {
    @Test fun loopbackCallbackReturnsOnlyTheMatchingCode() = runBlocking {
        NativeSessionLoopback.open().use { listener ->
            val uri = URI(listener.redirectUri)
            val waiting = async(start = CoroutineStart.UNDISPATCHED) { listener.awaitCode(5_000) }
            Socket("127.0.0.1", uri.port).use { socket ->
                socket.soTimeout = 2_000
                val target = "${uri.rawPath}?code=fixture.jwt.code&state=${listener.state}"
                val request = "GET $target HTTP/1.1\r\nHost: 127.0.0.1:${uri.port}\r\n\r\n"
                socket.getOutputStream().write(request.toByteArray(Charsets.US_ASCII))
                val response = socket.getInputStream().bufferedReader(Charsets.US_ASCII).readText()
                check(response.startsWith("HTTP/1.1 200"))
                check(!response.contains("fixture.jwt.code") && !response.contains(listener.state))
            }
            check(withTimeout(3_000) { waiting.await() } == "fixture.jwt.code")
        }
    }
}
