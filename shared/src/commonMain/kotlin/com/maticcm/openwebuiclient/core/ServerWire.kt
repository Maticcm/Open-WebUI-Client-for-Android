package com.maticcm.openwebuiclient.core

import kotlinx.serialization.json.*

fun passwordRequest(email: String, password: String): JsonObject = buildJsonObject {
    put("email", email.trim())
    put("password", password)
}

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.boolean(key: String) = (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
private fun JsonObject.nested(key: String) = get(key) as? JsonObject

fun parseChatModels(data: JsonArray): List<ChatModel> = data.mapNotNull { item ->
    val value = item as? JsonObject ?: return@mapNotNull null
    val id = value.string("id")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
    val metadata = value.nested("info")?.nested("meta")
    val capabilities = metadata?.nested("capabilities")
    ChatModel(
        id = id,
        name = value.string("name")?.takeIf(String::isNotBlank) ?: id,
        description = metadata?.string("description")?.takeIf(String::isNotBlank)?.take(1000),
        fileUpload = capabilities?.boolean("file_upload"),
        vision = capabilities?.boolean("vision"),
    )
}.distinctBy { it.id }
