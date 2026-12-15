package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.BrowserSessionWire
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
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
                val code = request?.let { BrowserSessionWire.callback(it, path, listener.localPort, state) }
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
