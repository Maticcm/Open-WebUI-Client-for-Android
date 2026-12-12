package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
data class ServerEndpoint(val baseUrl: String, val allowInsecure: Boolean = false)

@Serializable
data class ServerProfile(
    val id: String,
    val name: String,
    val endpoint: ServerEndpoint,
    val version: String? = null,
    val defaultModelId: String? = null,
)

class Account(val token: String, val displayName: String)
data class ChatModel(val id: String, val name: String)
enum class Role { USER, ASSISTANT }
data class Citation(val title: String, val url: String? = null, val excerpt: String? = null)
data class ChatMessage(
    val id: String,
    val role: Role,
    val text: String,
    val reasoning: String = "",
    val citations: List<Citation> = emptyList(),
)

sealed interface ReplyEvent {
    data class Text(val delta: String) : ReplyEvent
    data class Reasoning(val delta: String) : ReplyEvent
    data class Sources(val citations: List<Citation>) : ReplyEvent
}
data class Conversation(
    val id: String,
    val title: String,
    val messages: List<ChatMessage>,
    val modelId: String? = null,
)
data class ConversationSummary(val id: String, val title: String)

enum class Destination { CHAT, SERVERS, SIGN_IN, SETTINGS, TYPOGRAPHY, FONT_LICENSES }
enum class Appearance { SYSTEM, LIGHT, DARK }
enum class ReadingSize(val multiplier: Float) { COMPACT(.90f), STANDARD(1f), LARGE(1.15f), EXTRA_LARGE(1.30f) }
enum class ReadingTypeface { SYSTEM, SERIF }

@Serializable
data class ReadingPreferences(
    val size: ReadingSize = ReadingSize.STANDARD,
    val typeface: ReadingTypeface = ReadingTypeface.SYSTEM,
    val compactSpacing: Boolean = false,
    val starterIdeas: Boolean = true,
    val animateComposer: Boolean = true,
    val hideKeyboardAfterSending: Boolean = false,
    val typography: TypographyPreferences = TypographyPreferences(),
)

data class ClientState(
    val profiles: List<ServerProfile> = emptyList(),
    val activeProfile: ServerProfile? = null,
    val accountName: String? = null,
    val models: List<ChatModel> = emptyList(),
    val selectedModel: ChatModel? = null,
    val history: List<ConversationSummary> = emptyList(),
    val conversation: Conversation? = null,
    val draft: String = "",
    val isBusy: Boolean = false,
    val isStreaming: Boolean = false,
    val notice: String? = null,
    val appearance: Appearance = Appearance.SYSTEM,
    val reading: ReadingPreferences = ReadingPreferences(),
    val destination: Destination = Destination.SERVERS,
)

sealed interface ClientAction {
    data object NewChat : ClientAction
    data object Send : ClientAction
    data object Stop : ClientAction
    data object Regenerate : ClientAction
    data object OpenServers : ClientAction
    data object OpenSettings : ClientAction
    data object OpenTypography : ClientAction
    data object OpenFontLicenses : ClientAction
    data object OpenChat : ClientAction
    data object Refresh : ClientAction
    data object SignOut : ClientAction
    data object DismissNotice : ClientAction
    data class Draft(val text: String) : ClientAction
    data class SelectModel(val id: String) : ClientAction
    data class SetDefaultModel(val id: String?) : ClientAction
    data class OpenConversation(val id: String) : ClientAction
    data class DeleteConversation(val id: String) : ClientAction
    data class RenameConversation(val id: String, val title: String) : ClientAction
    data class Connect(val name: String, val address: String, val allowHttp: Boolean) : ClientAction
    data class SelectServer(val id: String) : ClientAction
    data class RemoveServer(val id: String) : ClientAction
    class SignIn(val email: String, val password: String) : ClientAction
    data class SetAppearance(val appearance: Appearance) : ClientAction
    data class SetReading(val reading: ReadingPreferences) : ClientAction
}

class ApiException(val status: Int?, message: String) : Exception(message)

interface OpenWebUiGateway {
    suspend fun probe(server: ServerEndpoint): String
    suspend fun signIn(server: ServerEndpoint, email: String, password: String): Account
    suspend fun getModels(server: ServerEndpoint, token: String): List<ChatModel>
    suspend fun getHistory(server: ServerEndpoint, token: String): List<ConversationSummary>
    suspend fun loadConversation(server: ServerEndpoint, token: String, id: String): Conversation
    suspend fun saveConversation(server: ServerEndpoint, token: String, conversation: Conversation): Conversation
    fun streamReply(
        server: ServerEndpoint,
        token: String,
        modelId: String,
        messages: List<ChatMessage>,
    ): Flow<ReplyEvent>
    suspend fun deleteConversation(server: ServerEndpoint, token: String, id: String)
}
