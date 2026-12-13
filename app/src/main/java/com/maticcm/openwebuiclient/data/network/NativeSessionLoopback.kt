package com.maticcm.openwebuiclient.data.network

import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** One browser authorization attempt. The caller owns PKCE and must close this on cancellation. */
internal class NativeSessionLoopback private constructor(
    private val listener: ServerSocket,
    private val path: String,
    val state: String,
) : Closeable {
    val redirectUri: String = "http://127.0.0.1:${listener.localPort}$path"
    internal val boundAddress: InetAddress get() = listener.inetAddress
    private val closed = AtomicBoolean(false)
    private val awaited = AtomicBoolean(false)
    private val active = AtomicReference<Socket?>(null)

    /** Wait once, without blocking the main thread. Invalid local requests do not consume the attempt. */
    suspend fun awaitCode(timeoutMillis: Long = 120_000): String {
        require(timeoutMillis in 1..600_000)
        check(awaited.compareAndSet(false, true)) { "Authorization listener already used" }
        check(!closed.get()) { "Authorization listener closed" }
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { close() }
            try {
                Thread({
                    try {
                        val code = listen(timeoutMillis)
                        close()
                        if (continuation.isActive) continuation.resume(code)
                    } catch (failure: Exception) {
                        close()
                        if (continuation.isActive) continuation.resumeWithException(failure)
                    } finally {
                        close()
                    }
                }, "native-session-loopback").apply { isDaemon = true }.start()
            } catch (failure: Exception) {
                close()
                if (continuation.isActive) continuation.resumeWithException(failure)
            }
        }
    }

    private fun listen(timeoutMillis: Long): String {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        while (!closed.get()) {
            val remaining = remainingMillis(deadline)
            if (remaining <= 0) throw SocketTimeoutException("Authorization timed out")
            listener.soTimeout = minOf(remaining, 250).toInt()
            val socket = try { listener.accept() } catch (_: SocketTimeoutException) { continue }
            active.set(socket)
            try {
                if (closed.get() || !socket.inetAddress.isLoopbackAddress) continue
                val request = readHeaders(socket, deadline)
                val code = request?.let { parseCode(it) }
                respond(socket, code != null)
                if (code != null) return code
            } catch (_: IOException) {
                // A disconnected or slow client must not consume the authorization attempt.
            } finally {
                active.compareAndSet(socket, null)
                runCatching { socket.close() }
            }
        }
        throw IOException("Authorization listener closed")
    }

    private fun readHeaders(socket: Socket, deadline: Long): String? {
        val input = socket.getInputStream()
        val clientDeadline = minOf(deadline, System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(CLIENT_TIMEOUT_MS))
        val bytes = ByteArray(MAX_REQUEST_BYTES)
        var size = 0
        while (size < bytes.size) {
            val remaining = remainingMillis(clientDeadline)
            if (remaining <= 0 || closed.get()) return null
            socket.soTimeout = minOf(remaining, CLIENT_TIMEOUT_MS).toInt()
            val value = input.read()
            if (value < 0 || (value !in 0x20..0x7e && value != 10 && value != 13)) return null
            bytes[size++] = value.toByte()
            if (size >= 4 && bytes[size - 4] == 13.toByte() && bytes[size - 3] == 10.toByte() &&
                bytes[size - 2] == 13.toByte() && bytes[size - 1] == 10.toByte()) {
                return String(bytes, 0, size - 4, Charsets.US_ASCII)
            }
        }
        return null
    }

    private fun parseCode(headers: String): String? {
        val lines = headers.split("\r\n")
        if (lines.any { '\r' in it || '\n' in it }) return null
        val request = lines.firstOrNull()?.split(' ') ?: return null
        if (request.size != 3 || request[0] != "GET" || request[2] != "HTTP/1.1") return null
        val target = request[1]
        if (!target.startsWith("/") || target.startsWith("//")) return null
        val uri = try { URI(target) } catch (_: Exception) { return null }
        if (uri.rawPath != path || uri.rawFragment != null || uri.rawAuthority != null) return null
        var host: String? = null
        var lengthSeen = false
        for (line in lines.drop(1)) {
            val separator = line.indexOf(':')
            if (separator <= 0) return null
            val name = line.substring(0, separator)
            if (!HEADER_NAME.matches(name)) return null
            val value = line.substring(separator + 1).trim()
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
        if (host != "127.0.0.1:${listener.localPort}") return null
        val query = uri.rawQuery ?: return null
        val params = mutableMapOf<String, String>()
        for (entry in query.split('&')) {
            val separator = entry.indexOf('=')
            if (separator <= 0) return null
            val key: String
            val value: String
            try {
                key = URLDecoder.decode(entry.substring(0, separator), "UTF-8")
                value = URLDecoder.decode(entry.substring(separator + 1), "UTF-8")
            } catch (_: IllegalArgumentException) { return null }
            if (key !in setOf("state", "code") || params.put(key, value) != null) return null
        }
        val returnedState = params["state"] ?: return null
        if (!MessageDigest.isEqual(state.toByteArray(Charsets.US_ASCII), returnedState.toByteArray(Charsets.UTF_8))) return null
        return params["code"]?.takeIf { it.length in 1..8192 && CODE.matches(it) }
    }

    private fun respond(socket: Socket, accepted: Boolean) {
        val body = if (accepted) "Return to the app to finish signing in." else "Invalid request."
        val status = if (accepted) "200 OK" else "400 Bad Request"
        val response = "HTTP/1.1 $status\r\nContent-Type: text/plain; charset=utf-8\r\n" +
            "Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\nCache-Control: no-store\r\n" +
            "Referrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff\r\nConnection: close\r\n\r\n$body"
        try { socket.getOutputStream().write(response.toByteArray(Charsets.UTF_8)) } catch (_: IOException) { }
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            runCatching { active.getAndSet(null)?.close() }
            runCatching { listener.close() }
        }
    }

    companion object {
        private const val MAX_REQUEST_BYTES = 16_384
        private const val CLIENT_TIMEOUT_MS = 1_000L
        private val HEADER_NAME = Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]+")
        private val CODE = Regex("[A-Za-z0-9._~-]+")

        fun open(): NativeSessionLoopback {
            val random = SecureRandom()
            fun nonce(bytes: Int): String = ByteArray(bytes).also(random::nextBytes)
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            val server = ServerSocket()
            try {
                server.reuseAddress = false
                server.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 8)
                return NativeSessionLoopback(server, "/callback/${nonce(16)}", nonce(32))
            } catch (failure: Exception) {
                runCatching { server.close() }
                throw failure
            }
        }

        private fun remainingMillis(deadline: Long): Long {
            val nanos = deadline - System.nanoTime()
            return if (nanos <= 0) 0 else TimeUnit.NANOSECONDS.toMillis(nanos).coerceAtLeast(1)
        }
    }
}
