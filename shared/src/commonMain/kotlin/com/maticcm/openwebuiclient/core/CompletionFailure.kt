package com.maticcm.openwebuiclient.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

const val MAX_COMPLETION_ERROR_BYTES = 4096

/** Only for /api/chat/completions. Never surface provider text, even when it contains a known phrase. */
fun completionFailure(status: Int?, body: String): ApiException? {
    val payload = if (body.length > MAX_COMPLETION_ERROR_BYTES) null else try {
        Json.parseToJsonElement(body) as? JsonObject
    } catch (_: SerializationException) {
        null
    }
    return payload?.modelFailure(status) ?: when (status) {
        502, 503, 504 -> ApiException(status, "The model provider or server gateway is unavailable. Try again shortly.")
        else -> null
    }
}

internal fun JsonObject.modelFailure(status: Int?): ApiException? {
    fun JsonElement?.text() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    val error = this["error"] ?: this["detail"]
    val detail = error.text() ?: (error as? JsonObject)?.get("message").text()
    // v0.14 utils/access_control explicitly denies with 403. The main chat router deliberately
    // returns the same 400 for unregistered, missing and restricted models.
    val message = when {
        status == 403 && detail == "Model not found" ->
            "This account can’t use the selected model. Choose another model or ask your administrator for access."
        status in setOf(null, 400, 404) && (detail == "Model not found" || detail == "Model '' was not found") ->
            "The selected model is missing or restricted. Refresh the model list and choose another model."
        status in setOf(null, 500, 502, 503, 504) && detail == "Open WebUI: Server Connection Error" ->
            "Open WebUI couldn’t reach the model provider. Try another model or try again later."
        (status == null || status == 503) && (detail == "OpenAI API is disabled" ||
            detail == "The Ollama API is disabled. Please enable it to use this feature.") ->
            "This model’s provider is disabled on the server. Choose another model or contact your administrator."
        else -> return null
    }
    return ApiException(status, message)
}
