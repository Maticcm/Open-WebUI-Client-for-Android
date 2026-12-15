@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.io.encoding.ExperimentalEncodingApi::class)

import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.BrowserSessionChallenge
import com.maticcm.openwebuiclient.core.BrowserSessionExchange
import com.maticcm.openwebuiclient.core.BrowserSessionRecord
import com.maticcm.openwebuiclient.core.BrowserSessionTokens
import com.maticcm.openwebuiclient.core.BrowserSessionWire
import com.maticcm.openwebuiclient.core.ServerEndpoint
import com.maticcm.openwebuiclient.core.requireValidBrowserSessionRecord
import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.readAvailable
import kotlin.io.encoding.Base64
import kotlin.time.TimeSource
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import kotlinx.coroutines.selects.select
import kotlinx.serialization.json.*
import platform.CoreCrypto.CC_SHA256
import platform.CoreFoundation.CFSwapInt16BigToHost
import platform.CoreFoundation.CFSwapInt32HostToBig
import platform.Foundation.NSURL
import platform.SafariServices.SFSafariViewController
import platform.SafariServices.SFSafariViewControllerDelegateProtocol
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault
import platform.UIKit.*
import platform.darwin.NSObject
import platform.posix.*

/** The caller owns profile storage, serialization of refreshes, and stable in-memory account identity. */
internal class PhoneBrowserAuth(private val http: HttpClient) {
    suspend fun authorize(server: ServerEndpoint, host: UIViewController): BrowserSessionRecord {
        val verifier = secureBytes(32).base64Url()
        val challenge = sha256(verifier.encodeToByteArray()).base64Url()
        val callback = PhoneLoopback.open()
        val tokens = try {
            val request = BrowserSessionChallenge("Open WebUI Mobile", callback.redirectUri, callback.state, challenge)
            val requested = exchange(server, BrowserSessionWire.apiPath + "requests", BrowserSessionWire.requestBody(request))
            val id = BrowserSessionWire.requestId(requested)
            val browserUrl = NSURL.URLWithString(server.baseUrl + "/" + BrowserSessionWire.authorizationPath(id).joinToString("/"))
                ?: throw ApiException(null, "Could not open this server’s sign-in page.")
            val code = awaitBrowserCode(host, browserUrl, callback)
            val grant = BrowserSessionExchange(id, code, verifier, callback.redirectUri)
            BrowserSessionWire.tokens(
                exchange(server, BrowserSessionWire.apiPath + "exchange", BrowserSessionWire.exchangeBody(grant)),
                id,
            )
        } finally {
            callback.close()
        }
        val identity = user(server, tokens.accessToken)
        val record = BrowserSessionRecord(
            ownerId = secureBytes(32).hex(),
            serverSessionId = tokens.sessionId,
            userId = identity.id,
            displayName = identity.name,
            accessToken = tokens.accessToken,
            accessExpiresAt = tokens.expiresAt,
            refreshToken = tokens.refreshToken,
            refreshExpiresAt = tokens.refreshExpiresAt,
        )
        requireValidBrowserSessionRecord(record)
        return record
    }

    /** Call only with a durably prepared record. Reusing its request ID also recovers a lost response. */
    suspend fun refresh(server: ServerEndpoint, prepared: BrowserSessionRecord): PhoneBrowserRotation {
        requireValidBrowserSessionRecord(prepared)
        val journal = checkNotNull(prepared.preparedRefresh)
        val response = exchange(server, BrowserSessionWire.apiPath + "refresh",
            BrowserSessionWire.refreshBody(prepared.serverSessionId, journal.oldRefreshToken, journal.requestId))
        val tokens = BrowserSessionWire.tokens(response, prepared.serverSessionId)
        return PhoneBrowserRotation(tokens, user(server, tokens.accessToken).id)
    }

    suspend fun revoke(server: ServerEndpoint, record: BrowserSessionRecord) {
        val response = exchange(server, BrowserSessionWire.revokePath(record.serverSessionId),
            token = record.accessToken, method = HttpMethod.Delete)
        if (response["status"] != JsonPrimitive(true))
            throw ApiException(null, "The server did not confirm sign-out.")
    }

    private suspend fun user(server: ServerEndpoint, token: String): BrowserIdentity {
        val response = exchange(server, listOf("api", "v1", "auths", ""), token = token, method = HttpMethod.Get)
        fun string(key: String) = (response[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val id = string("id")?.takeIf { it.isNotBlank() && it.length <= 256 && it.none(Char::isISOControl) }
            ?: throw ApiException(null, "The server did not return a valid sign-in identity.")
        return BrowserIdentity(id, string("name")?.take(2048).orEmpty())
    }

    private suspend fun exchange(
        server: ServerEndpoint, path: List<String>, body: JsonObject? = null,
        token: String? = null, method: HttpMethod = HttpMethod.Post,
    ): JsonObject = withTimeoutOrNull(12_000) {
        http.prepareRequest(server.baseUrl + "/" + path.joinToString("/")) {
            this.method = method
            accept(ContentType.Application.Json)
            if (token != null) bearerAuth(token)
            if (body != null) {
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        }.execute { response ->
            val status = response.status.value
            if (!response.status.isSuccess()) throw ApiException(status, when (status) {
                401 -> "This sign-in attempt expired. Sign in again."
                403 -> "Your account cannot use this sign-in method."
                404, 405 -> "Browser sign-in is unavailable on this Open WebUI server."
                409 -> "The browser sign-in request expired or was already used."
                429 -> "Too many sign-in attempts. Try again shortly."
                else -> "Could not finish browser sign-in (HTTP $status)."
            })
            // These endpoints return a small challenge, token pair, identity or acknowledgement.
            val bytes = ByteArray(65_537)
            val channel = response.bodyAsChannel()
            var size = 0
            while (size < bytes.size) {
                val read = channel.readAvailable(bytes, size, bytes.size - size)
                if (read < 0) break
                size += read
            }
            if (size == bytes.size) throw ApiException(null, "The server returned an unexpected sign-in response.")
            val parsed = try {
                Json.parseToJsonElement(bytes.decodeToString(endIndex = size))
            } catch (_: IllegalArgumentException) {
                throw ApiException(null, "The server returned an unexpected sign-in response.")
            }
            parsed as? JsonObject ?: throw ApiException(null, "The server returned an unexpected sign-in response.")
        }
    } ?: throw ApiException(null, "The server did not finish browser sign-in. Try again.")

    private class BrowserIdentity(val id: String, val name: String)
}

internal class PhoneBrowserRotation(val tokens: BrowserSessionTokens, val verifiedUserId: String)

private suspend fun awaitBrowserCode(
    host: UIViewController, url: NSURL, callback: PhoneLoopback,
): String = withContext(Dispatchers.Main.immediate) {
    if (host.presentedViewController != null || host.view.window == null)
        throw ApiException(null, "Close the open screen before starting browser sign-in.")
    val browser = SFSafariViewController(url)
    val dismissed = CompletableDeferred<Unit>()
    val delegate = object : NSObject(), SFSafariViewControllerDelegateProtocol {
        override fun safariViewControllerDidFinish(controller: SFSafariViewController) {
            dismissed.complete(Unit)
        }
    }
    browser.delegate = delegate
    host.view.endEditing(true)
    host.presentViewController(browser, !UIAccessibilityIsReduceMotionEnabled(), null)
    try {
        withTimeoutOrNull(120_000) {
            coroutineScope {
                val received = async { callback.awaitCode() }
                try {
                    select {
                        received.onAwait { it }
                        dismissed.onAwait { throw ApiException(null, "Browser sign-in was cancelled.") }
                    }
                } finally {
                    received.cancel()
                }
            }
        } ?: throw ApiException(null, "Browser sign-in timed out. Try again.")
    } finally {
        browser.delegate = null
        if (browser.presentingViewController != null && !browser.isBeingDismissed()) {
            browser.dismissViewControllerAnimated(!UIAccessibilityIsReduceMotionEnabled(), null)
        }
    }
}

/**
 * Open WebUI accepts only an ephemeral HTTP IPv4 loopback callback. Safari remains
 * visible while the app owns the listener. All server traffic uses the app HTTP client.
 */
private class PhoneLoopback private constructor(
    private val listener: Int, private val port: Int, private val path: String, val state: String,
) {
    val redirectUri = "http://127.0.0.1:$port$path"

    // The owner closes the listener only after this structured coroutine exits.
    suspend fun awaitCode(): String = withContext(Dispatchers.IO) {
        while (true) {
            ensureActive()
            if (!readable(listener)) continue
            val socket = accept(listener, null, null)
            if (socket < 0) {
                if (errno == EAGAIN || errno == EWOULDBLOCK || errno == EINTR) continue
                throw ApiException(null, "The browser sign-in callback could not be received.")
            }
            try {
                if (fcntl(socket, F_SETFL, O_NONBLOCK) < 0 || !disableSigpipe(socket)) continue
                val headers = readHeaders(socket)
                val code = headers?.let { BrowserSessionWire.callback(it, path, port, state) }
                sendReply(socket, code != null)
                if (code != null) return@withContext code
            } finally {
                platform.posix.close(socket)
            }
        }
        error("Unreachable")
    }

    private suspend fun readHeaders(socket: Int): String? {
        val receipt = TimeSource.Monotonic.markNow()
        val bytes = ByteArray(16_384)
        var size = 0
        while (size < bytes.size && receipt.elapsedNow().inWholeMilliseconds < 1_000) {
            currentCoroutineContext().ensureActive()
            if (!readable(socket)) continue
            val count = bytes.usePinned { recv(socket, it.addressOf(size), (bytes.size - size).convert(), 0) }
            if (count < 0 && (errno == EINTR || errno == EAGAIN || errno == EWOULDBLOCK)) continue
            if (count <= 0) return null
            val before = size
            size += count.toInt()
            for (end in maxOf(3, before) until size) {
                if (bytes[end - 3] == 13.toByte() && bytes[end - 2] == 10.toByte() &&
                    bytes[end - 1] == 13.toByte() && bytes[end] == 10.toByte()) {
                    if (end + 1 != size) return null
                    return bytes.decodeToString(endIndex = end - 3)
                }
            }
        }
        return null
    }

    private fun sendReply(socket: Int, accepted: Boolean) {
        val message = if (accepted) "Sign-in received. Return to the app to continue." else "Invalid request."
        val status = if (accepted) "200 OK" else "400 Bad Request"
        val bytes = ("HTTP/1.1 $status\r\nContent-Type: text/plain; charset=utf-8\r\n" +
            "Content-Length: ${message.encodeToByteArray().size}\r\nCache-Control: no-store\r\n" +
            "Referrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff\r\nConnection: close\r\n\r\n" +
            message).encodeToByteArray()
        // The small non-blocking response is best effort. A closed browser cannot leak or replay its code.
        bytes.usePinned { send(socket, it.addressOf(0), bytes.size.convert(), 0) }
    }

    fun close() { platform.posix.close(listener) }

    companion object {
        fun open(): PhoneLoopback {
            val descriptor = socket(AF_INET, SOCK_STREAM, IPPROTO_TCP)
            if (descriptor < 0) throw unavailable()
            try {
                val port = memScoped {
                    val address = alloc<sockaddr_in>()
                    memset(address.ptr, 0, sizeOf<sockaddr_in>().convert())
                    address.sin_len = sizeOf<sockaddr_in>().convert()
                    address.sin_family = AF_INET.convert()
                    address.sin_port = 0u
                    address.sin_addr.s_addr = CFSwapInt32HostToBig(INADDR_LOOPBACK)
                    val length = alloc<UIntVar>()
                    length.value = sizeOf<sockaddr_in>().convert()
                    val pointer = address.ptr.reinterpret<sockaddr>()
                    if (fcntl(descriptor, F_SETFL, O_NONBLOCK) < 0 ||
                        bind(descriptor, pointer, length.value) < 0 || listen(descriptor, 8) < 0 ||
                        getsockname(descriptor, pointer, length.ptr) < 0) throw unavailable()
                    CFSwapInt16BigToHost(address.sin_port).toInt().takeIf { it in 1..65535 } ?: throw unavailable()
                }
                return PhoneLoopback(descriptor, port, "/callback/${secureBytes(16).hex()}", secureBytes(32).hex())
            } catch (failure: Exception) {
                platform.posix.close(descriptor)
                throw failure
            }
        }

        private fun unavailable() = ApiException(null, "The local browser sign-in callback is unavailable.")

        private fun readable(descriptor: Int): Boolean = memScoped {
            val watch = alloc<pollfd>()
            watch.fd = descriptor
            watch.events = POLLIN.toShort()
            watch.revents = 0
            val result = poll(watch.ptr, 1.convert(), 100)
            if (result < 0 && errno != EINTR) throw unavailable()
            result > 0
        }

        private fun disableSigpipe(descriptor: Int): Boolean = memScoped {
            val option = alloc<IntVar>()
            option.value = 1
            setsockopt(descriptor, SOL_SOCKET, SO_NOSIGPIPE, option.ptr, sizeOf<IntVar>().convert()) == 0
        }
    }
}

private fun secureBytes(count: Int): ByteArray = ByteArray(count).also { bytes ->
    val status = bytes.usePinned { SecRandomCopyBytes(kSecRandomDefault, bytes.size.convert(), it.addressOf(0)) }
    if (status != 0) throw ApiException(null, "Could not securely start browser sign-in.")
}

private fun sha256(bytes: ByteArray): ByteArray = ByteArray(32).also { digest ->
    bytes.usePinned { source ->
        digest.usePinned { output ->
            checkNotNull(CC_SHA256(source.addressOf(0), bytes.size.convert(), output.addressOf(0).reinterpret<UByteVar>()))
        }
    }
}

private fun ByteArray.base64Url() = Base64.UrlSafe.encode(this).trimEnd('=')

private fun ByteArray.hex(): String {
    val digits = "0123456789abcdef"
    return buildString(size * 2) {
        for (byte in this@hex) {
            val value = byte.toInt() and 0xff
            append(digits[value ushr 4])
            append(digits[value and 0xf])
        }
    }
}
