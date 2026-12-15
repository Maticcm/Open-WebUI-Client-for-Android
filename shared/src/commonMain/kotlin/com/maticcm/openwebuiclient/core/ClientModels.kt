package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

class Account(val access: StateFlow<String>, val displayName: String, val captureSessionId: String? = null) {
    constructor(token: String, displayName: String, captureSessionId: String? = null) :
        this(MutableStateFlow(token).asStateFlow(), displayName, captureSessionId)

    val token: String get() = access.value
}
data class SignInCapabilities(
    val passwordEnabled: Boolean = true,
    val ldapEnabled: Boolean = false,
    val registration: RegistrationCapabilities = RegistrationCapabilities(),
    val browserEnabled: Boolean = false,
)
// These types deliberately avoid generated toString methods: state, authorization
// codes, PKCE verifiers and refresh tokens must not appear in logs.
class BrowserSessionChallenge(val name: String, val redirectUri: String, val state: String, val codeChallenge: String)
class BrowserSessionExchange(val sessionId: String, val code: String, val codeVerifier: String, val redirectUri: String)
class BrowserSessionTokens(
    val sessionId: String,
    val accessToken: String,
    val expiresAt: Long,
    val refreshToken: String,
    val refreshExpiresAt: Long,
)
data class ChatModel(
    val id: String,
    val name: String,
    val description: String? = null,
    val fileUpload: Boolean? = null,
    val vision: Boolean? = null,
)
enum class Role { USER, ASSISTANT }
data class Citation(val title: String, val url: String? = null, val excerpt: String? = null)
data class ChatMessage(
    val id: String,
    val role: Role,
    val text: String,
    val reasoning: String = "",
    val citations: List<Citation> = emptyList(),
    val attachments: List<ChatAttachment> = emptyList(),
    val modelId: String? = null,
    val alternatives: List<String> = emptyList(),
    /** Null for local messages and servers which omit the completion flag. */
    val serverDone: Boolean? = null,
)

sealed interface ReplyEvent {
    data class Text(val delta: String) : ReplyEvent
    data class Reasoning(val delta: String) : ReplyEvent
    data class Sources(val citations: List<Citation>) : ReplyEvent
}
enum class ReplyRecovery { LOCAL_COPY, IN_MEMORY, RESTORED }

data class Conversation(
    val id: String,
    val title: String,
    val messages: List<ChatMessage>,
    val modelId: String? = null,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val folderId: String? = null,
    val updatedAt: Long? = null,
    val supportsBranchEdits: Boolean = false,
    val unconfirmedReply: Boolean = false,
    val pendingTurns: List<PendingTurn> = emptyList(),
    val recovery: ReplyRecovery? = null,
)
data class ConversationSummary(
    val id: String,
    val title: String,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val folderId: String? = null,
    val updatedAt: Long? = null,
    val lastReadAt: Long? = null,
    val generating: Boolean = false,
    val pendingApproval: Boolean = false,
)

data class ChatFolder(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val isExpanded: Boolean = false,
)

enum class Destination { CHAT, PROMPTS, SERVERS, SIGN_IN, SETTINGS, TYPOGRAPHY, FONT_LICENSES, THEMES }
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
    val voiceByProfile: Map<String, VoicePreferences> = emptyMap(),
    val typography: TypographyPreferences = TypographyPreferences(),
    val theme: ThemePreferences = ThemePreferences(),
)

data class ClientState(
    val profiles: List<ServerProfile> = emptyList(),
    val activeProfile: ServerProfile? = null,
    val signInCapabilities: SignInCapabilities = SignInCapabilities(),
    val registrationNotice: RegistrationNotice? = null,
    val accountName: String? = null,
    val sessionGeneration: Long = 0,
    val captureSessionId: String? = null,
    val workspacePrompts: Boolean = false,
    val unsavedVoice: UnsavedVoice? = null,
    val models: List<ChatModel> = emptyList(),
    val selectedModel: ChatModel? = null,
    val history: List<ConversationSummary> = emptyList(),
    val archivedHistory: List<ConversationSummary>? = null,
    val folders: List<ChatFolder> = emptyList(),
    val foldersEnabled: Boolean = false,
    val conversation: Conversation? = null,
    val staleConversation: Boolean = false,
    val serverRuns: ServerRuns? = null,
    val pendingUserSave: Boolean = false,
    val queuedTurns: List<QueuedTurn> = emptyList(),
    val draft: String = "",
    val alternateDrafts: List<EditorDraft> = emptyList(),
    val savedEditCount: Long = 0,
    val chatEditAllowed: Boolean = false,
    val chatDeleteMessageAllowed: Boolean = false,
    val chatDeleteResponseAllowed: Boolean = false,
    val chatImportAllowed: Boolean = false,
    val fileUploadAllowed: Boolean = false,
    val draftAttachments: List<ChatAttachment> = emptyList(),
    val attachmentProgress: AttachmentProgress? = null,
    val recordingUploadFailed: Boolean = false,
    val attachmentError: String? = null,
    val processingErrorId: String? = null,
    val isSending: Boolean = false,
    val isBusy: Boolean = false,
    val awaitingBrowser: Boolean = false,
    val restoringSession: Boolean = false,
    val isStreaming: Boolean = false,
    val notice: String? = null,
    val titleSuggestion: TitleSuggestion? = null,
    val appearance: Appearance = Appearance.SYSTEM,
    val reading: ReadingPreferences = ReadingPreferences(),
    val destination: Destination = Destination.SERVERS,
    val chatExportAllowed: Boolean = false,
    val chatSharingAllowed: Boolean = false,
    val temporaryChatAllowed: Boolean = false,
    val temporaryChatEnforced: Boolean = false,
    val isTemporary: Boolean = false,
    val extensionCatalog: ChatExtensionCatalog? = null,
    val extensions: ChatExtensionSelection = ChatExtensionSelection(),
    val extensionsLoading: Boolean = false,
    val extensionError: String? = null,
) {
    val activeServerRuns: Int? get() = serverRuns?.ids?.size
    val canAttachFiles: Boolean get() = !isTemporary && fileUploadAllowed && selectedModel?.let { it.fileUpload != false } == true
    val processingFile: ChatAttachment? get() = draftAttachments.firstOrNull { it.processing }
    fun processingRetry(id: String): ChatAttachment? {
        if (isBusy || pendingUserSave || !canAttachFiles) return null
        return draftAttachments.firstOrNull { it.processing && it.id == id }
    }

    fun removeDraftFile(id: String): ClientState {
        if (isBusy || draftAttachments.none { it.id == id }) return this
        return copy(draftAttachments = draftAttachments.filterNot { it.id == id },
            attachmentError = attachmentError.takeUnless { processingErrorId == id },
            processingErrorId = processingErrorId.takeUnless { it == id })
    }
    val canAttachImages: Boolean get() = canAttachFiles && processingFile == null && selectedModel?.vision != false
    val attachmentsSupported: Boolean get() =
        draftAttachments.isEmpty() || (processingFile == null && canAttachFiles && (canAttachImages || draftAttachments.none { it.isImage }))
}

data class TitleSuggestion(val chatId: String, val title: String? = null, val error: String? = null)

class UnsavedVoice(val transcript: String, val retry: Boolean, val uncertain: Boolean)

sealed interface ClientAction {
    data object RetryVoiceSave : ClientAction
    data class DiscardVoiceSave(val snapshot: UnsavedVoice) : ClientAction
    data object NewChat : ClientAction
    data object NewTemporaryChat : ClientAction
    data object LoadChatExtensions : ClientAction
    data class SelectChatExtensions(val selection: ChatExtensionSelection) : ClientAction
    data object SwitchDraft : ClientAction
    data object Send : ClientAction
    data object CheckPendingUserSave : ClientAction
    data object AllowPendingUserRetry : ClientAction
    data object Stop : ClientAction
    data object Regenerate : ClientAction
    data object OpenServers : ClientAction
    data object OpenSettings : ClientAction
    data object OpenTypography : ClientAction
    data object OpenThemes : ClientAction
    data object OpenFontLicenses : ClientAction
    data object OpenChat : ClientAction
    data object Refresh : ClientAction
    data object RefreshHistory : ClientAction
    data object LoadArchivedHistory : ClientAction
    data object SignOut : ClientAction
    data object DismissNotice : ClientAction
    data object CancelUpload : ClientAction
    data class ResumeProcessing(val fileId: String) : ClientAction
    data class RemovePendingTurn(val turn: PendingTurn, val generation: Long) : ClientAction
    data class SendInBackground(val chatId: String?, val parentId: String?, val generation: Long) : ClientAction
    data class QueueOnServer(val chatId: String, val parentId: String, val generation: Long) : ClientAction
    data object QueueDraft : ClientAction
    data class MoveQueuedEarlier(val id: String) : ClientAction
    data class RemoveQueued(val id: String) : ClientAction
    data class RestoreQueued(val id: String) : ClientAction
    data object RetryRecording : ClientAction
    data object DismissAttachmentError : ClientAction
    data class Draft(val text: String) : ClientAction
    data class AttachFiles(
        val profileId: String, val sources: List<AttachmentSource>,
        val captureSessionId: String? = null, val captureChatId: String? = null,
    ) : ClientAction
    data class RestoreCameraDraft(
        val profileId: String, val captureSessionId: String, val chatId: String?,
        val text: String, val files: List<ChatAttachment>,
    ) : ClientAction
    data class RemoveDraftAttachment(val id: String) : ClientAction
    data class ReuseFile(val generation: Long, val chatId: String?, val file: ServerFile) : ClientAction
    data class SelectModel(val id: String) : ClientAction
    data class SetDefaultModel(val id: String?) : ClientAction
    data class CancelServerRuns(val expected: ServerRuns, val generation: Long) : ClientAction
    data class RefreshConversation(val id: String) : ClientAction
    data class OpenConversation(val id: String) : ClientAction
    data class DeleteMessage(val chatId: String, val messageId: String) : ClientAction
    data class EditTurn(
        val id: String, val messageId: String, val text: String, val baseText: String, val role: Role,
    ) : ClientAction {
        fun matches(chat: Conversation): Boolean = id == chat.id && chat.messages.any {
            it.id == messageId && it.role == role && it.text == baseText && it.attachments.isEmpty()
        }
    }
    data class SelectBranch(val id: String, val fromMessageId: String, val toMessageId: String) : ClientAction
    data class CloneConversation(val id: String) : ClientAction
    data class ForkConversation(val id: String, val messageId: String) : ClientAction
    data class DeleteConversation(val id: String) : ClientAction
    data class SuggestConversationTitle(val id: String) : ClientAction
    data object ClearTitleSuggestion : ClientAction
    data class RenameConversation(val id: String, val title: String) : ClientAction
    data class CreateFolder(val name: String, val parentId: String? = null) : ClientAction
    data class MoveToFolder(val id: String, val folderId: String?) : ClientAction
    data class MarkUnread(val id: String) : ClientAction
    data object OpenPrompts : ClientAction
    data object MarkAllRead : ClientAction
    data class SetConversationPinned(val id: String, val pinned: Boolean) : ClientAction
    data class SetConversationArchived(val id: String, val archived: Boolean) : ClientAction
    data class Connect(val name: String, val address: String, val allowHttp: Boolean) : ClientAction
    data class SelectServer(val id: String) : ClientAction
    data class RemoveServer(val id: String) : ClientAction
    data object BrowserSignIn : ClientAction
    data object CancelBrowserSignIn : ClientAction
    class SignIn(val email: String, val password: String) : ClientAction
    class SignInWithToken(val credential: String) : ClientAction
    class SignInLdap(val username: String, val password: String) : ClientAction
    class Register(val request: RegistrationRequest) : ClientAction
    data object DismissRegistrationNotice : ClientAction
    data class SetAppearance(val appearance: Appearance, val resetPalette: Boolean = false) : ClientAction {
        fun applyTo(state: ClientState) = state.copy(
            appearance = appearance,
            reading = if (resetPalette) state.reading.copy(theme = ThemePreferences()) else state.reading,
        )
    }
    data class SetReading(val reading: ReadingPreferences) : ClientAction
}

open class ApiException(val status: Int?, message: String, val offline: Boolean = false) : Exception(message)

data class ChatPermissions(
    val uploadFiles: Boolean = false,
    val importChats: Boolean = false,
    val editChats: Boolean = false,
    val workspacePrompts: Boolean = false,
    val exportPrompts: Boolean = false,
    val importPrompts: Boolean = false,
    val deleteMessages: Boolean = false,
    val deleteResponses: Boolean = false,
    val temporaryChatAllowed: Boolean = false,
    val temporaryChatEnforced: Boolean = false,
    val exportChats: Boolean = false,
    val shareChats: Boolean = false,
)

interface OpenWebUiGateway : ChatSearchGateway, ChatReadGateway {
    suspend fun probe(server: ServerEndpoint): String
    suspend fun signInWithToken(server: ServerEndpoint, credential: String): Account =
        throw ApiException(null, "Token sign-in is unavailable.")
    suspend fun signInCapabilities(server: ServerEndpoint): SignInCapabilities
    suspend fun register(server: ServerEndpoint, registration: RegistrationRequest): RegistrationResult =
        throw ApiException(null, "Registration is unavailable.")
    suspend fun signIn(server: ServerEndpoint, email: String, password: String): Account
    suspend fun signInLdap(server: ServerEndpoint, username: String, password: String): Account
    suspend fun signOut(server: ServerEndpoint, token: String)
    suspend fun requestBrowserSession(server: ServerEndpoint, challenge: BrowserSessionChallenge): String
    suspend fun exchangeBrowserSession(server: ServerEndpoint, exchange: BrowserSessionExchange): BrowserSessionTokens
    suspend fun refreshBrowserSession(server: ServerEndpoint, sessionId: String, refreshToken: String, requestId: String): BrowserSessionTokens
    suspend fun getModels(server: ServerEndpoint, token: String): List<ChatModel>
    suspend fun getChatPermissions(server: ServerEndpoint, token: String): ChatPermissions
    suspend fun uploadAttachment(
        server: ServerEndpoint,
        token: String,
        file: AttachmentInput,
        onProcessing: suspend (ChatAttachment) -> Unit,
    ): ChatAttachment
    suspend fun awaitUploadedFile(server: ServerEndpoint, token: String, fileId: String, initial: String? = null)
    suspend fun suggestTitle(server: ServerEndpoint, token: String, model: String, messages: List<ChatMessage>): String
    suspend fun activeRuns(server: ServerEndpoint, token: String, chatId: String): ServerRuns
    suspend fun cancelServerRuns(server: ServerEndpoint, token: String, expected: ServerRuns)
    suspend fun getHistory(server: ServerEndpoint, token: String): List<ConversationSummary>
    /** A missing recent result is inconclusive and must never trigger automatic replay. */
    suspend fun recoveryCandidates(server: ServerEndpoint, token: String): List<String> =
        getHistory(server, token).take(40).map { it.id }
    suspend fun getFolders(server: ServerEndpoint, token: String): List<ChatFolder>?
    suspend fun getFolderHistory(server: ServerEndpoint, token: String, folders: List<ChatFolder>): List<ConversationSummary>
    suspend fun createFolder(server: ServerEndpoint, token: String, name: String, parentId: String?): ChatFolder
    suspend fun moveToFolder(server: ServerEndpoint, token: String, id: String, folderId: String?): ConversationSummary
    suspend fun getArchivedHistory(server: ServerEndpoint, token: String): List<ConversationSummary>
    suspend fun setConversationPinned(server: ServerEndpoint, token: String, id: String, pinned: Boolean): ConversationSummary
    suspend fun setConversationArchived(server: ServerEndpoint, token: String, id: String, archived: Boolean): ConversationSummary
    suspend fun loadConversation(server: ServerEndpoint, token: String, id: String): Conversation
    suspend fun saveEditedTurn(
        server: ServerEndpoint, token: String, source: Conversation, messageId: String, replacement: ChatMessage,
    ): Conversation
    suspend fun selectBranch(
        server: ServerEndpoint, token: String, id: String, fromMessageId: String, toMessageId: String,
    ): Conversation
    suspend fun duplicateConversation(server: ServerEndpoint, token: String, id: String): Conversation
    suspend fun forkConversation(server: ServerEndpoint, token: String, id: String, messageId: String): Conversation
    suspend fun renameConversation(server: ServerEndpoint, token: String, id: String, title: String): Conversation
    suspend fun saveConversation(server: ServerEndpoint, token: String, conversation: Conversation): Conversation
    fun streamReply(
        server: ServerEndpoint,
        token: String,
        modelId: String,
        messages: List<ChatMessage>,
    ): Flow<ReplyEvent>
    suspend fun deleteMessage(server: ServerEndpoint, token: String, chatId: String, messageId: String): Conversation
    suspend fun deleteConversation(server: ServerEndpoint, token: String, id: String)
}
