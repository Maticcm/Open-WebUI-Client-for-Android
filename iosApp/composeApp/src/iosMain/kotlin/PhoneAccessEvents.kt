@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import com.maticcm.openwebuiclient.core.ChatChangeFeed
import com.maticcm.openwebuiclient.core.ServerEndpoint
import io.ktor.http.Url
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import platform.Foundation.*
import platform.darwin.NSObject
import kotlin.coroutines.resume
import kotlin.time.TimeSource

private class AccessSocketDelegate : NSObject(), NSURLSessionTaskDelegateProtocol {
    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        willPerformHTTPRedirection: NSHTTPURLResponse,
        newRequest: NSURLRequest,
        completionHandler: (NSURLRequest?) -> Unit,
    ) = completionHandler(null)
}

/**
 * Collect only while the profile is foregrounded. A new token means a new collection.
 * The socket only invalidates permissions. The identity endpoint remains authoritative.
 */
internal fun phoneAccessEvents(server: ServerEndpoint, token: String): Flow<Unit> = flow {
    if (token.isBlank() || token.startsWith("sk-")) return@flow
    val endpoint = runCatching { phoneEndpoint(server.baseUrl) }.getOrNull()
    if (endpoint != server) return@flow
    val origin = Url(server.baseUrl)
    val scheme = if (server.allowInsecure) "ws" else "wss"
    val address = "$scheme://" + server.baseUrl.substringAfter("://") + "/ws/socket.io/?EIO=4&transport=websocket"
    val target = NSURL.URLWithString(address) ?: return@flow
    // Foundation and the HTTP client must agree on the destination before any connection.
    if (target.host?.trim('[', ']')?.equals(origin.host.trim('[', ']'), ignoreCase = true) != true ||
        (target.port?.intValue ?: if (server.allowInsecure) 80 else 443) != origin.port ||
        target.user != null || target.password != null) return@flow
    val configuration = NSURLSessionConfiguration.ephemeralSessionConfiguration.apply {
        setHTTPCookieStorage(null)
        setURLCredentialStorage(null)
        setURLCache(null)
    }
    val session = NSURLSession.sessionWithConfiguration(configuration, AccessSocketDelegate(), null)
    try {
        var failures = 0
        while (currentCoroutineContext().isActive && failures < 7) {
            val socket = session.webSocketTaskWithURL(target)
            val started = TimeSource.Monotonic.markNow()
            try {
                socket.maximumMessageSize = 1_048_576L
                socket.resume()
                val heartbeat = withTimeoutOrNull(10_000L) { socket.joinAccessFeed(target, token) }
                if (heartbeat != null) {
                    // Reconcile changes made during a network interruption, including the first join.
                    emit(Unit)
                    val feed = ChatChangeFeed()
                    while (currentCoroutineContext().isActive) {
                        val packet = withTimeoutOrNull(heartbeat) { socket.nextPacket() } ?: break
                        when {
                            packet == "2" -> if (!socket.writePacket("3")) break
                            packet == "1" || packet == "41" || packet.startsWith("44") -> break
                            feed.receive(packet)?.accessChanged == true -> emit(Unit)
                        }
                    }
                    if (started.elapsedNow().inWholeSeconds >= 30) failures = 0
                }
                val status = (socket.response as? NSHTTPURLResponse)?.statusCode
                if (status != null && status in 300L..499L && status != 429L) break
            } finally {
                socket.cancel()
            }
            failures++
            if (failures < 7) delay((1_000L shl (failures - 1)).coerceAtMost(30_000L))
        }
    } finally {
        session.invalidateAndCancel()
    }
}.conflate().flowOn(Dispatchers.Default)

private suspend fun NSURLSessionWebSocketTask.joinAccessFeed(target: NSURL, token: String): Long? {
    val opening = nextPacket()?.takeIf { it.startsWith("0{") } ?: return null
    val options = socketObject(opening.drop(1)) ?: return null
    val interval = (options["pingInterval"] as? JsonPrimitive)?.longOrNull ?: return null
    val timeout = (options["pingTimeout"] as? JsonPrimitive)?.longOrNull ?: return null
    if (interval !in 1L..300_000L || timeout !in 1L..300_000L) return null
    // The upgrade request never contains credentials. Recheck the final URL before Socket.IO auth.
    val actual = currentRequest?.URL?.absoluteString ?: return null
    val expected = target.absoluteString ?: return null
    // URLSession may express the HTTP upgrade using its corresponding HTTP(S) scheme.
    if (actual != expected && actual != "http" + expected.removePrefix("ws")) return null
    currentCoroutineContext().ensureActive()
    if (!writePacket("40" + buildJsonObject { put("token", token) })) return null
    while (true) {
        val packet = nextPacket() ?: return null
        when {
            packet == "2" -> if (!writePacket("3")) return null
            packet.startsWith("40{") -> {
                val sid = socketObject(packet.drop(2))?.get("sid") as? JsonPrimitive ?: return null
                if (!sid.isString || sid.content.isBlank() || sid.content.length > 256) return null
                return interval + timeout
            }
            packet.startsWith("42[") -> continue // Some servers send initial room events before the acknowledgement.
            else -> return null
        }
    }
}

private fun socketObject(source: String): JsonObject? =
    runCatching { Json.parseToJsonElement(source) as? JsonObject }.getOrNull()

private suspend fun NSURLSessionWebSocketTask.nextPacket(): String? = suspendCancellableCoroutine { continuation ->
    receiveMessageWithCompletionHandler { message, error ->
        continuation.resume(if (error == null) message?.string else null)
    }
}

private suspend fun NSURLSessionWebSocketTask.writePacket(text: String): Boolean =
    withTimeoutOrNull(5_000L) {
        suspendCancellableCoroutine<Boolean> { continuation ->
            sendMessage(NSURLSessionWebSocketMessage(text)) { error -> continuation.resume(error == null) }
        }
    } ?: false
