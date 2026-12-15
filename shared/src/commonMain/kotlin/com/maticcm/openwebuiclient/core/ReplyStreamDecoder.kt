package com.maticcm.openwebuiclient.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

const val MAX_EVENT_CHARS = 2 * 1024 * 1024

private fun JsonElement?.stringValue() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.string(key: String) = get(key).stringValue()
private fun JsonObject.nested(key: String) = get(key) as? JsonObject

private fun JsonObject.primaryChoice(): JsonObject? = (get("choices") as? JsonArray).orEmpty()
    .mapNotNull { it as? JsonObject }
    .firstOrNull { ((it["index"] as? JsonPrimitive)?.intOrNull ?: 0) == 0 }

fun JsonObject.reasoningText(): String? =
    listOf("reasoning_content", "reasoning", "thinking").firstNotNullOfOrNull { key -> string(key) }

fun JsonObject.citations(normalizeUrl: (String) -> String?): List<Citation> =
    (this["sources"] as? JsonArray).orEmpty().take(40).mapNotNull { item ->
        val entry = item as? JsonObject ?: return@mapNotNull null
        val source = entry.nested("source") ?: entry
        val url = source.string("url")?.let(normalizeUrl)
        val excerpt = (entry["document"] as? JsonArray)?.firstNotNullOfOrNull { it.stringValue() }
            ?.take(600)?.trim()?.takeIf(String::isNotEmpty)
        val title = (source.string("name") ?: source.string("title") ?: url.orEmpty()).take(160).trim()
        if (title.isEmpty() && excerpt == null) null else Citation(title.ifEmpty { "Source" }, url, excerpt)
    }.distinct()

fun JsonObject.replyEvents(container: String, normalizeUrl: (String) -> String? = { null }): List<ReplyEvent> {
    val choice = primaryChoice()
    if (get("error")?.let { it != JsonNull } == true || choice?.string("finish_reason") == "error") {
        modelFailure(null)?.let { throw it }
        throw ApiException(null, "The model provider could not complete this response.")
    }
    if (choice?.string("finish_reason") in setOf("tool_calls", "function_call")) {
        throw ApiException(null, "This response requires a tool the client cannot run.")
    }
    val data = choice?.nested(container)
    val sources = citations(normalizeUrl)
    return buildList {
        if (sources.isNotEmpty()) add(ReplyEvent.Sources(sources))
        data?.reasoningText()?.takeIf(String::isNotEmpty)?.let { add(ReplyEvent.Reasoning(it)) }
        data?.string("content")?.takeIf(String::isNotEmpty)?.let { add(ReplyEvent.Text(it)) }
    }
}

/** One per request. Transport adapters bound each UTF-8 line before passing it here. */
class ReplyStreamDecoder(private val normalizeUrl: (String) -> String? = { null }) {
    private val event = StringBuilder()
    private var errorEvent = false
    private var firstLine = true
    private var sawFinish = false
    var done = false
        private set

    fun feed(raw: String): List<ReplyEvent> {
        if (done) return emptyList()
        val line = if (firstLine) raw.removePrefix("\ufeff") else raw
        firstLine = false
        if (line.isNotEmpty()) {
            if (line == "event" || line.startsWith("event:")) {
                errorEvent = line.substringAfter(':', "").removePrefix(" ") == "error"
            } else if (line == "data" || line.startsWith("data:")) {
                val data = line.substringAfter(':', "").removePrefix(" ")
                if (data.length >= MAX_EVENT_CHARS - event.length) {
                    throw ApiException(null, "A streaming response exceeded the size supported by this client.")
                }
                if (event.isNotEmpty()) event.append('\n')
                event.append(data)
            }
            return emptyList()
        }
        if (errorEvent) {
            // A named error can contain arbitrary provider text, including sensitive data.
            if (event.length <= MAX_COMPLETION_ERROR_BYTES) completionFailure(null, event.toString())?.let { throw it }
            throw ApiException(null, "The model provider could not complete this response.")
        }
        if (event.isEmpty()) return emptyList()
        val payload = event.toString()
        event.clear()
        if (payload == "[DONE]") {
            done = true
            return emptyList()
        }
        val parsed = try {
            Json.parseToJsonElement(payload) as? JsonObject
        } catch (_: SerializationException) {
            null
        } ?: throw ApiException(null, "The server returned an invalid streaming event.")
        val result = parsed.replyEvents("delta", normalizeUrl)
        val reason = parsed.primaryChoice()?.string("finish_reason")
        // A provider can start another phase after a finish marker. Usage and source
        // metadata alone do not reopen the response, but new assistant output does.
        if (result.any { it is ReplyEvent.Text || it is ReplyEvent.Reasoning }) sawFinish = false
        if (!reason.isNullOrBlank()) sawFinish = true
        return result
    }

    fun end() {
        if (!done && (!sawFinish || event.isNotEmpty() || errorEvent)) {
            throw ApiException(null, "The streaming response ended before it finished.")
        }
        done = true
    }
}
