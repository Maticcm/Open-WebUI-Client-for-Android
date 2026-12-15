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

fun JsonObject.chatPermissions(): ChatPermissions {
    val role = string("role")
    if (role == "admin") return ChatPermissions(
        uploadFiles = true, importChats = true, editChats = true, workspacePrompts = true,
        exportPrompts = true, importPrompts = true, deleteMessages = true, deleteResponses = true,
        temporaryChatAllowed = true, exportChats = true, shareChats = true,
    )
    if (role != "user") return ChatPermissions()
    val chat = nested("permissions")?.nested("chat")
    return ChatPermissions(
        workspacePrompts = nested("permissions")?.nested("workspace")?.boolean("prompts") == true,
        exportPrompts = nested("permissions")?.nested("workspace")?.boolean("prompts_export") == true,
        importPrompts = nested("permissions")?.nested("workspace")?.boolean("prompts_import") == true,
        uploadFiles = chat?.boolean("file_upload") == true,
        // Older sessions omit chat.import. Upstream allows it by default and checks it on each write.
        editChats = chat?.containsKey("edit") != true || chat.boolean("edit") == true,
        deleteMessages = chat?.boolean("delete_message") == true,
        // Upstream defaults missing permission differently for user messages and responses.
        deleteResponses = chat?.containsKey("delete_message") != true || chat.boolean("delete_message") == true,
        importChats = chat?.containsKey("import") != true || chat.boolean("import") == true,
        shareChats = chat?.boolean("share") == true,
        exportChats = chat?.containsKey("export") != true || chat.boolean("export") == true,
        temporaryChatAllowed = chat?.boolean("temporary") == true,
        temporaryChatEnforced = chat?.boolean("temporary") == true && chat.boolean("temporary_enforced") == true,
    )
}

internal fun List<ChatMessage>.inputDocuments() = asSequence()
    .filter { it.role == Role.USER }
    .flatMap { it.attachments }
    .filterNot { it.isImage || it.outputMedia != null }
    .distinctBy { it.id }
    .map { it.chatFile() }
    .toList()

fun JsonObjectBuilder.putCompletionInputs(
    messages: List<ChatMessage>,
    selection: ChatExtensionSelection = ChatExtensionSelection(),
    catalog: ChatExtensionCatalog = ChatExtensionCatalog(),
) {
    put("messages", JsonArray(messages.map(ChatMessage::completionMessage)))
    putChatExtensions(selection, catalog, messages.inputDocuments())
}
