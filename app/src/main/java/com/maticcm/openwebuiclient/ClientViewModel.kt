package com.maticcm.openwebuiclient

import com.maticcm.openwebuiclient.core.RecordedAudioSource
import com.maticcm.openwebuiclient.core.RecordingRetry
import com.maticcm.openwebuiclient.core.canAttachRecording
import com.maticcm.openwebuiclient.core.canReuse
import com.maticcm.openwebuiclient.core.ServerFiles
import com.maticcm.openwebuiclient.core.ServerInformationRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maticcm.openwebuiclient.core.InterruptedReply
import com.maticcm.openwebuiclient.core.Account
import com.maticcm.openwebuiclient.core.AccountSessions
import com.maticcm.openwebuiclient.core.MfaRequired
import com.maticcm.openwebuiclient.core.MfaRepository
import com.maticcm.openwebuiclient.core.MfaChallenge
import com.maticcm.openwebuiclient.core.AccountApiKeys
import com.maticcm.openwebuiclient.core.AccountPassword
import com.maticcm.openwebuiclient.core.canStopRuns
import com.maticcm.openwebuiclient.core.forReply
import com.maticcm.openwebuiclient.core.ServerRuns
import com.maticcm.openwebuiclient.core.queueDraft
import com.maticcm.openwebuiclient.core.canQueueOnServer
import com.maticcm.openwebuiclient.core.backgroundAction
import com.maticcm.openwebuiclient.core.BackgroundTurns
import com.maticcm.openwebuiclient.core.ServerTurnQueue
import com.maticcm.openwebuiclient.core.removeQueued
import com.maticcm.openwebuiclient.core.removePendingTurn
import com.maticcm.openwebuiclient.core.moveQueuedEarlier
import com.maticcm.openwebuiclient.core.restoreQueued
import com.maticcm.openwebuiclient.core.consumeQueue
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ConversationChanged
import com.maticcm.openwebuiclient.core.confirmsPrompt
import com.maticcm.openwebuiclient.core.TitleSuggestion
import com.maticcm.openwebuiclient.core.AttachmentProgress
import com.maticcm.openwebuiclient.core.AttachmentStage
import com.maticcm.openwebuiclient.core.ChatAttachment
import com.maticcm.openwebuiclient.core.AttachmentProcessingFailed
import com.maticcm.openwebuiclient.core.ChatMessage
import com.maticcm.openwebuiclient.core.beginTemporaryChat
import com.maticcm.openwebuiclient.core.forEachRecoverableDraft
import com.maticcm.openwebuiclient.core.ChatPermissions
import com.maticcm.openwebuiclient.core.ChatExtensionSelection
import com.maticcm.openwebuiclient.core.ChatExtensionsGateway
import com.maticcm.openwebuiclient.core.Citation
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.Conversation
import com.maticcm.openwebuiclient.core.ConversationSummary
import com.maticcm.openwebuiclient.core.ConversationSearch
import com.maticcm.openwebuiclient.core.Destination
import com.maticcm.openwebuiclient.core.ChatEditors
import com.maticcm.openwebuiclient.core.EditorDraft
import com.maticcm.openwebuiclient.core.switchDraft
import com.maticcm.openwebuiclient.core.withoutUnavailableChat
import com.maticcm.openwebuiclient.core.MaxDraftAttachments
import com.maticcm.openwebuiclient.core.OpenWebUiGateway
import com.maticcm.openwebuiclient.core.PromptEditing
import com.maticcm.openwebuiclient.core.PromptDraft
import com.maticcm.openwebuiclient.core.WorkspacePrompt
import com.maticcm.openwebuiclient.core.PromptFilter
import com.maticcm.openwebuiclient.core.PromptLibrary
import com.maticcm.openwebuiclient.core.ReplyEvent
import com.maticcm.openwebuiclient.core.Role
import com.maticcm.openwebuiclient.core.ReplyRecovery
import com.maticcm.openwebuiclient.core.ServerProfile
import com.maticcm.openwebuiclient.core.RegistrationNotice
import com.maticcm.openwebuiclient.core.RegistrationResult
import com.maticcm.openwebuiclient.core.SignInCapabilities
import com.maticcm.openwebuiclient.core.UnsavedVoice
import com.maticcm.openwebuiclient.core.VoiceTurnQueue
import com.maticcm.openwebuiclient.core.isRasterAttachmentType
import com.maticcm.openwebuiclient.core.isUnread
import com.maticcm.openwebuiclient.core.markedRead
import com.maticcm.openwebuiclient.core.replyBranch
import com.maticcm.openwebuiclient.core.reviseTurn
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.local.PendingAttachment
import com.maticcm.openwebuiclient.data.local.PendingUserSaveRecord
import com.maticcm.openwebuiclient.data.local.ServerAddress
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import com.maticcm.openwebuiclient.data.local.UnsentText
import com.maticcm.openwebuiclient.data.network.BrowserSessionRepository
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import com.maticcm.openwebuiclient.data.network.objectValue
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.channels.Channel
import com.maticcm.openwebuiclient.core.ChatChanges
import com.maticcm.openwebuiclient.core.readChatSnapshot
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class ClientViewModel(
    private val gateway: OpenWebUiGateway,
    private val store: ClientStore,
    private val browserSessions: BrowserSessionRepository? =
        (gateway as? OpenWebUiApi)?.let { BrowserSessionRepository(store, it) },
    private val openBrowser: ((String) -> Unit)? = null,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ClientState(isBusy = true, restoringSession = true))
    val state = mutableState.asStateFlow()
    private val current get() = state.value
    private var account: Account? = null
    private var generation = UUID.randomUUID().mostSignificantBits
    private var recordingRetry: RecordingRetry? = null

    override fun onCleared() {
        recordingRetry?.dispose()
        super.onCleared()
    }

    private var work: Job? = null
    private var stopRequested = false
    private data class PendingUserSave(
        val profileId: String, val owner: Account, val chatId: String?,
        val user: ChatMessage, val modelId: String, val draft: String,
        val files: List<ChatAttachment>,
    )
    private var pendingUserSave: PendingUserSave? = null
    private var pendingUserSaveEnvelope: String? = null
    val promptEditor = MutableStateFlow<PromptEditing?>(null)
    private val pendingReads = mutableMapOf<String, Job>()
    private val cache = com.maticcm.openwebuiclient.core.ConversationCache()
    private var reloadChatId: String? = null
    private var draftWrite: Job? = null
    private var receiptCheckpoint: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    private var draftsReady = false
    private var draftRevision = 0L
    private val drafts = ChatEditors()

    private val voiceTurns = VoiceTurnQueue(::identifier)
    private var waitingForSave: Job? = null

    init {
        operate {
            val saved = store.load()
            val active = saved.profiles.find { it.id == saved.activeId }
            mutableState.update { it.copy(profiles = saved.profiles, appearance = saved.appearance, reading = saved.reading) }
            if (active != null) activate(active)
        }
    }

    private suspend fun <T> sessionRequest(owner: Account, block: suspend () -> T): T {
        if (account !== owner) throw CancellationException()
        return try {
            block().also { if (account !== owner) throw CancellationException() }
        } catch (error: ApiException) {
            if (error.status == 401 && account === owner) {
                viewModelScope.launch {
                    while (account === owner && work?.isCompleted == false) work?.join()
                    if (account === owner) authenticated { _, _ -> throw error }
                }
            }
            throw error
        }
    }

    internal suspend fun canExportChat(snapshot: ClientState): Boolean {
        val owner = account ?: return false
        val server = snapshot.activeProfile?.endpoint ?: return false
        val chat = snapshot.conversation ?: return false
        fun matches() = owner === account && snapshot.sessionGeneration == current.sessionGeneration &&
            snapshot.activeProfile == current.activeProfile && current.conversation === chat &&
            !snapshot.isTemporary && !current.isTemporary && snapshot.chatExportAllowed && current.chatExportAllowed &&
            !current.isStreaming && !current.staleConversation && !chat.unconfirmedReply
        return matches() && sessionRequest(owner) { gateway.getChatPermissions(server, owner.token).exportChats } && matches()
    }

    internal fun chatSharing(): com.maticcm.openwebuiclient.core.ChatSharing? {
        val owner = account ?: return null
        val api = gateway as? com.maticcm.openwebuiclient.data.network.OpenWebUiApi ?: return null
        val server = current.activeProfile?.endpoint ?: return null
        return com.maticcm.openwebuiclient.core.ChatSharing(server) { path, body, delete ->
            sessionRequest(owner) { api.sharingRequest(server, owner.token, path, body, delete) }
        }
    }

    internal fun serverFiles(): ServerFiles? {
        val owner = account ?: return null
        val api = gateway as? com.maticcm.openwebuiclient.data.network.OpenWebUiApi ?: return null
        val server = current.activeProfile?.endpoint ?: return null
        return ServerFiles(transfer = { path, write ->
            sessionRequest(owner) { api.downloadFile(server, path, owner.token, write) }
        }) { path, query, body, delete ->
            sessionRequest(owner) { api.request(server, path, owner.token, query, body, delete) }
        }
    }

    internal fun serverInformation(): ServerInformationRepository? {
        val owner = account ?: return null
        val api = gateway as? OpenWebUiApi ?: return null
        val server = current.activeProfile?.endpoint ?: return null
        return ServerInformationRepository { path ->
            sessionRequest(owner) { api.request(server, path, owner.token, htmlAsMissing = true).objectValue() }
        }
    }

    internal class LoginFactor(val profile: ServerProfile, val challenge: MfaChallenge, val repository: MfaRepository)
    private val pendingFactor = MutableStateFlow<LoginFactor?>(null)
    internal val loginFactor = pendingFactor.asStateFlow()

    internal fun dismissFactor(factor: LoginFactor) {
        pendingFactor.compareAndSet(factor, null)
    }

    internal fun completeFactor(factor: LoginFactor, verified: Account) {
        if (current.activeProfile != factor.profile || account != null || current.destination != Destination.SIGN_IN) return
        operate {
            if (!pendingFactor.compareAndSet(factor, null)) return@operate
            store.saveSession(factor.profile, verified)
            enterSession(factor.profile, checkNotNull(store.loadSession(factor.profile)))
        }
    }

    internal fun mfaRepository(): MfaRepository? {
        val profile = current.activeProfile ?: return null
        val owner = account
        val api = gateway as? OpenWebUiApi ?: return null
        if (profile.endpoint.allowInsecure || owner?.token?.startsWith("sk-") == true) return null
        fun checkOwner() {
            if (owner !== account || profile != current.activeProfile) throw CancellationException()
        }
        return MfaRepository { path, body, delete ->
            checkOwner()
            api.request(profile.endpoint, path, owner?.token, body = body, delete = delete).also { checkOwner() }
        }
    }

    internal fun accountSessions(): AccountSessions? {
        val owner = account ?: return null
        val api = gateway as? OpenWebUiApi ?: return null
        val server = current.activeProfile?.endpoint ?: return null
        if (server.allowInsecure || owner.token.startsWith("sk-")) return null
        return AccountSessions(browserSessions?.sessionId(owner)) { path, body, delete ->
            sessionRequest(owner) { api.request(server, path, owner.token, body = body, delete = delete) }
        }
    }

    internal fun accountPassword(): AccountPassword? {
        val owner = account ?: return null
        val api = gateway as? OpenWebUiApi ?: return null
        val server = current.activeProfile?.endpoint ?: return null
        if (server.allowInsecure || !server.baseUrl.startsWith("https://", ignoreCase = true)) return null
        if (owner.token.startsWith("sk-")) return null
        return AccountPassword { path, body, delete ->
            sessionRequest(owner) { api.request(server, path, owner.token, body = body, delete = delete) }
        }
    }

    internal fun accountApiKeys(): AccountApiKeys? {
        val owner = account ?: return null
        val api = gateway as? OpenWebUiApi ?: return null
        val server = current.activeProfile?.endpoint ?: return null
        if (server.allowInsecure || owner.token.startsWith("sk-")) return null
        return AccountApiKeys { path, body, delete ->
            sessionRequest(owner) { api.request(server, path, owner.token, body = body, delete = delete) }
        }
    }

    internal fun memoryRepository(): com.maticcm.openwebuiclient.core.MemoryRepository? {
        val owner = account ?: return null
        val api = gateway as? com.maticcm.openwebuiclient.data.network.OpenWebUiApi ?: return null
        val server = current.activeProfile?.endpoint ?: return null
        return com.maticcm.openwebuiclient.core.MemoryRepository { path, body, delete ->
            sessionRequest(owner) { api.request(server, path, owner.token, body = body, delete = delete) }
        }
    }

    fun promptLibrary(): PromptLibrary? {
        val owner = account ?: return null
        if (!current.workspacePrompts) return null
        val api = gateway as? com.maticcm.openwebuiclient.data.network.OpenWebUiApi ?: return null
        val service = com.maticcm.openwebuiclient.data.network.ServerPromptLibrary(
            api, current.activeProfile?.endpoint ?: return null, { owner.token },
        )
        return object : PromptLibrary {
            override val importRecoveryOwner: String? = owner.captureSessionId
            override suspend fun page(filter: PromptFilter, number: Int) =
                sessionRequest(owner) { service.page(filter, number) }
            override suspend fun detail(id: String) = sessionRequest(owner) { service.detail(id) }
            override suspend fun tags() = sessionRequest(owner) { service.tags() }
            override suspend fun canImport() = sessionRequest(owner) {
                gateway.getChatPermissions(current.activeProfile?.endpoint ?: throw CancellationException(), owner.token).importPrompts
            }
            override suspend fun importPrompt(draft: com.maticcm.openwebuiclient.core.PromptDraft) = sessionRequest(owner) {
                if (!gateway.getChatPermissions(current.activeProfile?.endpoint ?: throw CancellationException(), owner.token).importPrompts)
                    throw ApiException(403, "Prompt import is unavailable.")
                service.importPrompt(draft)
            }
            override suspend fun canExport() = sessionRequest(owner) {
                gateway.getChatPermissions(current.activeProfile?.endpoint ?: throw CancellationException(), owner.token).exportPrompts
            }
            override suspend fun export(id: String) = sessionRequest(owner) {
                if (!gateway.getChatPermissions(current.activeProfile?.endpoint ?: throw CancellationException(), owner.token).exportPrompts)
                    throw ApiException(403, "Prompt export is unavailable.")
                service.export(id)
            }

            // Workspace writes may return 401 for a revoked grant on a still-valid session.
            private suspend fun <T> write(block: suspend () -> T) = sessionRequest(owner) {
                try { block() } catch (failure: ApiException) {
                    if (failure.status != 401) throw failure
                    gateway.getChatPermissions(current.activeProfile?.endpoint ?: throw CancellationException(), owner.token)
                    throw ApiException(403, "This prompt is read only.")
                }
            }

            override suspend fun clone(source: WorkspacePrompt, draft: PromptDraft, copySharing: Boolean) =
                write { service.clone(source, draft, copySharing) }

            override suspend fun save(original: WorkspacePrompt?, draft: PromptDraft) =
                write { service.save(original, draft) }
            override suspend fun delete(original: WorkspacePrompt) = write { service.delete(original) }
        }
    }

    fun conversationSearch(): ConversationSearch? {
        val owner = account ?: return null
        val endpoint = current.activeProfile?.endpoint ?: return null
        return object : ConversationSearch {
            override suspend fun page(query: String, number: Int) = sessionRequest(owner) {
                gateway.searchChats(endpoint, owner.token, query, number)
            }

            override suspend fun snippet(query: String, id: String) = sessionRequest(owner) {
                gateway.searchSnippet(endpoint, owner.token, id, query)
            }
        }
    }

    fun voiceService(): com.maticcm.openwebuiclient.core.VoiceService? {
        val api = gateway as? com.maticcm.openwebuiclient.data.network.OpenWebUiApi ?: return null
        val owner = account ?: return null
        return com.maticcm.openwebuiclient.data.network.ServerVoice(api, current.activeProfile?.endpoint ?: return null) {
            owner.token
        }
    }

    fun saveVoiceTurn(prompt: String, response: String, model: String) {
        if (account == null || current.isTemporary) return
        if (!voiceTurns.enqueue(current, prompt, response, model)) {
            update { it.copy(notice = "This voice reply could not be added to the current chat.") }
            return
        }
        if (voiceTurns.failed) publishUnsentVoice() else drainVoice()
    }

    private fun publishUnsentVoice() {
        val unsaved = if (voiceTurns.pending == 0) null else UnsavedVoice(
            voiceTurns.transcript(), voiceTurns.matches(current) && (!voiceTurns.failed || voiceTurns.canRetry),
            voiceTurns.failed && !voiceTurns.canRetry,
        )
        update { it.copy(unsavedVoice = unsaved) }
    }

    private fun drainVoice(retry: Boolean = false) {
        val owner = account ?: return
        if (waitingForSave?.isActive == true) return
        waitingForSave = viewModelScope.launch {
            while (account === owner && work?.isCompleted == false) work?.join()
            if (account !== owner || voiceTurns.pending == 0) return@launch
            if (!voiceTurns.matches(current) || (voiceTurns.failed && !retry)) {
                publishUnsentVoice()
                return@launch
            }
            authenticated { profile, session ->
                try {
                    while (account === owner && voiceTurns.pending > 0) {
                        val saved = voiceTurns.saveNext(current,
                            load = { gateway.loadConversation(profile.endpoint, session.token, it) },
                            save = { gateway.saveConversation(profile.endpoint, session.token, it) },
                            retry = retry,
                        ) ?: break
                        if (account === owner) remember(saved)
                    }
                } catch (error: Exception) {
                    if (error is CancellationException || error is ApiException && error.status == 401) throw error
                    // Recovery is presented once, with access to the transcript.
                } finally {
                    if (account === owner) publishUnsentVoice()
                }
            }
        }
    }

    fun acceptSharedText(text: String) {
        val shared = text.take(12_000).trim()
        if (shared.isNotEmpty()) {
            update { it.copy(draft = listOf(it.draft, shared).filter(String::isNotBlank).joinToString("\n\n").take(12_000)) }
        }
    }

    private fun startTemporaryChat() {
        if (account == null || voiceTurns.pending > 0) return
        val next = drafts.beginTemporaryChat(current, identifier()) ?: return
        update { next }
    }

    private var catalogJob: Job? = null

    private fun loadChatExtensions() {
        val owner = account ?: return
        val snapshot = current
        val model = snapshot.selectedModel?.id ?: return
        val endpoint = snapshot.activeProfile?.endpoint ?: return
        if (snapshot.isTemporary || snapshot.isBusy || snapshot.pendingUserSave) return
        catalogJob?.cancel()
        update { it.copy(extensionsLoading = true, extensionError = null) }
        catalogJob = viewModelScope.launch {
            try {
                val catalog = sessionRequest(owner) {
                    (gateway as? ChatExtensionsGateway)?.chatExtensions(endpoint, owner.token, model)
                        ?: throw ApiException(null, "Chat options unavailable")
                }
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                update { it.copy(extensionCatalog = catalog, extensionsLoading = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                update { it.copy(extensionsLoading = false, extensionError = "Could not load chat options. Check your connection and try again.") }
            }
        }
    }

    private fun ClientState.sameEditor(other: ClientState) =
        sessionGeneration == other.sessionGeneration && activeProfile == other.activeProfile &&
            selectedModel?.id == other.selectedModel?.id && conversation?.id == other.conversation?.id &&
            isTemporary == other.isTemporary

    private fun ClientState.clearOptions() = copy(extensions = ChatExtensionSelection(),
        extensionCatalog = null, extensionsLoading = false, extensionError = null)

    fun dispatch(action: ClientAction) {
        if (current.isTemporary) when (action) {
            ClientAction.SwitchDraft, ClientAction.QueueDraft, ClientAction.Regenerate,
            ClientAction.RetryRecording, is ClientAction.RestoreCameraDraft, is ClientAction.AttachFiles,
            is ClientAction.QueueOnServer, is ClientAction.RefreshConversation, is ClientAction.EditTurn,
            is ClientAction.DeleteMessage, is ClientAction.SelectBranch, is ClientAction.ForkConversation -> return
            else -> Unit
        }
        when (action) {
            ClientAction.SwitchDraft -> update { it.switchDraft().clearOptions() }
            ClientAction.LoadChatExtensions -> loadChatExtensions()
            is ClientAction.SelectChatExtensions -> if (!current.isTemporary && !current.isBusy &&
                !action.selection.temporary && (action.selection.isEmpty || current.extensionCatalog != null)) {
                update { it.copy(extensions = action.selection) }
            }
            ClientAction.NewTemporaryChat -> if (!current.isBusy) startTemporaryChat()
            ClientAction.NewChat -> if (!current.isBusy) {
                catalogJob?.cancel()
                update { it.clearOptions() }
                if (current.temporaryChatEnforced) return startTemporaryChat()
                val editor = drafts.switch(current, null, fromTemporary = current.isTemporary)
                update {
                    it.copy(isTemporary = false, conversation = null, staleConversation = false, serverRuns = null, draft = editor.text, draftAttachments = editor.files,
                        attachmentError = null, notice = null,
                        selectedModel = it.models.find { model -> model.id == (editor.modelId ?: it.activeProfile?.defaultModelId) } ?: it.selectedModel)
                }
                if (current.unsavedVoice != null) publishUnsentVoice()
            }
            ClientAction.RetryVoiceSave -> if (!current.isBusy && current.unsavedVoice?.retry == true) {
                drainVoice(retry = true)
            }
            is ClientAction.DiscardVoiceSave -> if (!current.isBusy && current.unsavedVoice === action.snapshot) {
                voiceTurns.discard()
                publishUnsentVoice()
            }
            is ClientAction.RemovePendingTurn -> {
                val chat = current.conversation ?: return
                if (action.generation != current.sessionGeneration || !current.chatDeleteMessageAllowed ||
                    current.destination != Destination.CHAT || current.isBusy || current.staleConversation ||
                    current.pendingUserSave || current.isStreaming || chat.unconfirmedReply ||
                    action.turn !in chat.pendingTurns || action.turn.chatId != chat.id) return
                authenticated { profile, session ->
                    cache.remove(chat.id)
                    reloadChatId = chat.id
                    val saved = gateway.removePendingTurn(profile.endpoint, session.token, action.turn)
                    if (account === session && current.conversation?.id == chat.id) {
                        remember(saved)
                        reloadChatId = null
                    }
                }
            }
            is ClientAction.QueueOnServer -> if (current.canQueueOnServer() &&
                current.sessionGeneration == action.generation && current.conversation?.id == action.chatId &&
                current.conversation?.messages?.lastOrNull()?.id == action.parentId) send(action)
            ClientAction.QueueDraft -> {
                val id = identifier()
                update { state ->
                    val queued = state.queueDraft(id)
                    if (queued === state) state.copy(notice = "Couldn’t queue this message. Your draft is unchanged.")
                    else queued
                }
            }
            is ClientAction.MoveQueuedEarlier -> update { it.moveQueuedEarlier(action.id) }
            is ClientAction.RemoveQueued -> update { it.removeQueued(action.id) }
            is ClientAction.RestoreQueued -> update { it.restoreQueued(action.id) }
            is ClientAction.SendInBackground -> if (action == current.backgroundAction()) send(background = true)
            ClientAction.Send -> send()
            ClientAction.CheckPendingUserSave -> checkPendingUserSave()
            ClientAction.AllowPendingUserRetry -> if (!current.isBusy && current.pendingUserSave) {
                authenticated { profile, session ->
                    val envelope = checkNotNull(pendingUserSaveEnvelope) { "The recovery record is unavailable. Check history before retrying." }
                    store.clearPendingUserSave(profile, session, envelope)
                    pendingUserSave = null
                    pendingUserSaveEnvelope = null
                    update { it.copy(pendingUserSave = false, notice = "The previous message may already be in history. Check before sending again.") }
                }
            }
            ClientAction.Stop -> if (current.isStreaming) { stopRequested = true; work?.cancel() }
            ClientAction.Regenerate -> regenerate()
            ClientAction.OpenPrompts -> if (current.workspacePrompts) show(Destination.PROMPTS)
            ClientAction.OpenServers -> show(Destination.SERVERS)
            ClientAction.OpenSettings -> show(Destination.SETTINGS)
            ClientAction.OpenTypography -> show(Destination.TYPOGRAPHY)
            ClientAction.OpenThemes -> show(Destination.THEMES)
            ClientAction.OpenFontLicenses -> show(Destination.FONT_LICENSES)
            ClientAction.OpenChat -> show(chatDestination())
            ClientAction.Refresh -> refresh()
            ClientAction.RefreshHistory -> authenticated { profile, session ->
                // Keep the previous rows intact until the complete folder projection is available.
                val sidebar = readSidebar(profile, session, allowFallback = false)
                cache.reconcileActive(sidebar.rows)
                update { sidebar.applyTo(it) }
            }
            ClientAction.LoadArchivedHistory -> loadArchivedHistory()
            ClientAction.SignOut -> signOut()
            ClientAction.DismissNotice -> update { it.copy(notice = null) }
            ClientAction.CancelUpload -> if (current.attachmentProgress != null) {
                val fileId = current.attachmentProgress?.fileId
                work?.cancel()
                update { it.copy(draftAttachments = it.draftAttachments.filterNot { file -> file.processing && file.id == fileId },
                    attachmentError = if (fileId == null) "Upload canceled. Choose the file again to retry." else null) }
            }
            is ClientAction.ResumeProcessing -> resumeProcessing(action.fileId)
            ClientAction.RetryRecording -> {
                val retry = recordingRetry ?: return
                if (retry.matches(current) && current.canAttachRecording() && work?.isCompleted != false && account != null) {
                    recordingRetry = null
                    attachFiles(retry.upload)
                }
            }
            ClientAction.DismissAttachmentError -> update { it.copy(attachmentError = null) }
            is ClientAction.Draft -> update { it.copy(draft = action.text.take(12_000)) }
            is ClientAction.RestoreCameraDraft -> {
                val state = current
                if (!state.isBusy && !state.pendingUserSave && state.activeProfile?.id == action.profileId &&
                    state.captureSessionId == action.captureSessionId && state.conversation?.id == action.chatId &&
                    (state.draft.isEmpty() || state.draft == action.text) &&
                    (state.draftAttachments.isEmpty() || state.draftAttachments == action.files) &&
                    action.text.length <= 12_000 && action.files.size <= MaxDraftAttachments &&
                    action.files.all { it.id.isNotBlank() } && action.files.map { it.id }.distinct().size == action.files.size) {
                    update { it.copy(draft = action.text, draftAttachments = action.files) }
                }
            }
            is ClientAction.AttachFiles -> attachFiles(action)
            is ClientAction.RemoveDraftAttachment -> update { it.removeDraftFile(action.id) }
            is ClientAction.ReuseFile -> if (account != null && current.sessionGeneration == action.generation &&
                current.conversation?.id == action.chatId && current.canReuse(action.file)) {
                update { it.copy(draftAttachments = it.draftAttachments + action.file.attachment) }
            }
            is ClientAction.SelectModel -> if (!current.isBusy) {
                current.models.find { it.id == action.id }?.let { model ->
                    val unchanged = current.selectedModel?.id == model.id
                    if (!current.isTemporary) drafts.select(current.conversation, model.id)
                    update { it.copy(selectedModel = model) }
                    // The picker can confirm the already displayed fallback.
                    if (!current.isTemporary && unchanged && current.conversation != null) queueDraftWrite(immediate = true)
                }
            }
            is ClientAction.SetDefaultModel -> setDefaultModel(action.id)
            is ClientAction.CancelServerRuns -> if (current.canStopRuns(action)) {
                authenticated { profile, session ->
                    val id = action.expected.chatId
                    gateway.cancelServerRuns(profile.endpoint, session.token, action.expected)
                    val remaining = gateway.activeRuns(profile.endpoint, session.token, id)
                    val remote = gateway.loadConversation(profile.endpoint, session.token, id)
                    remember(remote)
                    update { it.copy(serverRuns = remaining.forReply(remote), notice = if (remaining.ids.isEmpty())
                        "No replies are running in this chat." else "Waiting for the server to stop.") }
                }
            }
            is ClientAction.RefreshConversation -> if (!current.staleConversation && !current.pendingUserSave &&
                !current.isBusy && current.conversation?.id == action.id && current.conversation?.unconfirmedReply == false) {
                open(action.id, force = true)
            }
            is ClientAction.OpenConversation -> open(action.id)
            is ClientAction.DeleteMessage -> deleteMessage(action)
            is ClientAction.EditTurn -> editTurn(action)
            is ClientAction.SelectBranch -> selectBranch(action)
            is ClientAction.CloneConversation -> copyChat(action.id)
            is ClientAction.ForkConversation -> copyChat(action.id, action.messageId)
            is ClientAction.DeleteConversation -> delete(action.id)
            is ClientAction.SuggestConversationTitle -> suggestTitle(action.id)
            ClientAction.ClearTitleSuggestion -> update { it.copy(titleSuggestion = null) }
            is ClientAction.RenameConversation -> rename(action.id, action.title)
            is ClientAction.CreateFolder -> createFolder(action)
            is ClientAction.MoveToFolder -> moveToFolder(action)
            is ClientAction.MarkUnread -> if (current.history.any { it.id == action.id && !it.archived }) {
                authenticated { profile, session ->
                    pendingReads[action.id]?.join()
                    gateway.markChatUnread(profile.endpoint, session.token, action.id)
                    update { state -> state.copy(history = state.history.map {
                        if (it.id == action.id) it.copy(lastReadAt = 0L) else it
                    }) }
                }
            }
            ClientAction.MarkAllRead -> authenticated { profile, session ->
                gateway.markAllChatsRead(profile.endpoint, session.token)
                update { state -> state.copy(history = state.history.map { it.markedRead() }) }
            }
            is ClientAction.SetConversationPinned -> setPinned(action.id, action.pinned)
            is ClientAction.SetConversationArchived -> setArchived(action.id, action.archived)
            is ClientAction.Connect -> connect(action)
            is ClientAction.SelectServer -> current.profiles.find { it.id == action.id }?.let { profile ->
                if (current.activeProfile?.id == profile.id && account != null) {
                    show(Destination.CHAT)
                } else operate {
                    store.saveProfiles(current.profiles, profile.id)
                    activate(profile)
                }
            }
            is ClientAction.RemoveServer -> remove(action.id)
            ClientAction.BrowserSignIn -> browserSignIn()
            ClientAction.CancelBrowserSignIn -> if (current.awaitingBrowser) work?.cancel()
            is ClientAction.SignIn -> signIn(action)
            is ClientAction.SignInWithToken -> signInWithToken(action)
            is ClientAction.SignInLdap -> signInLdap(action)
            is ClientAction.Register -> register(action)
            ClientAction.DismissRegistrationNotice -> update { it.copy(registrationNotice = null) }
            is ClientAction.SetAppearance -> {
                update(action::applyTo)
                val reading = current.reading.takeIf { action.resetPalette }
                persistPreference { store.saveAppearance(action.appearance, reading) }
            }
            is ClientAction.SetReading -> {
                update { it.copy(reading = action.reading) }
                persistPreference { store.saveReading(action.reading) }
            }
        }
    }

    private fun persistPreference(save: suspend () -> Unit) = viewModelScope.launch {
        try {
            save()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            update { it.copy(notice = "Could not save your display preference.") }
        }
    }

    private fun connect(action: ClientAction.Connect) = operate {
        val endpoint = ServerAddress.parse(action.address, action.allowHttp)
        val version = try {
            gateway.probe(endpoint)
        } catch (failure: ApiException) {
            // A challenge on a new host has no authority over the current account.
            if (failure.status == 401) throw ApiException(403,
                "This server requires access before sign-in. Check the proxy or VPN with your administrator.")
            throw failure
        }
        val existing = current.profiles.firstOrNull { it.endpoint.baseUrl == endpoint.baseUrl }
        val profile = ServerProfile(
            id = existing?.id ?: identifier(),
            name = action.name.trim().ifEmpty { endpoint.baseUrl.substringAfter("://") }.take(80),
            endpoint = endpoint,
            version = version,
            defaultModelId = existing?.defaultModelId,
        )
        val profiles = if (existing == null) current.profiles + profile else {
            current.profiles.map { if (it.id == profile.id) profile else it }
        }
        store.saveProfiles(profiles, profile.id)
        update { it.copy(profiles = profiles) }
        activate(profile)
    }

    private suspend fun activate(profile: ServerProfile) {
        draftWrite?.join()
        val switchingServers = current.activeProfile?.id?.let { it != profile.id } == true
        cache.clear()
        reloadChatId = null
        draftsReady = false
        drafts.clear()
        browserSessions?.release(account)
        account = null
        pendingUserSave = null
        pendingUserSaveEnvelope = null
        promptEditor.value = null
        pendingReads.values.toList().forEach { it.cancel() }
        pendingReads.clear()
        voiceTurns.discard()
        generation++
        update {
            it.copy(
                activeProfile = profile, accountName = null, signInCapabilities = SignInCapabilities(), registrationNotice = null, pendingUserSave = false, alternateDrafts = emptyList(), sessionGeneration = generation, captureSessionId = null, unsavedVoice = null, models = emptyList(),
                selectedModel = null, history = emptyList(), archivedHistory = null, folders = emptyList(), foldersEnabled = false, conversation = null, staleConversation = false, serverRuns = null,
                draft = if (switchingServers || it.isTemporary) "" else it.draft,
                isTemporary = false, temporaryChatAllowed = false, temporaryChatEnforced = false, chatExportAllowed = false, chatSharingAllowed = false,
                extensionCatalog = null, extensions = ChatExtensionSelection(), extensionsLoading = false, extensionError = null,
                workspacePrompts = false, chatEditAllowed = false, chatDeleteMessageAllowed = false, chatDeleteResponseAllowed = false, chatImportAllowed = false, fileUploadAllowed = false,
                draftAttachments = if (switchingServers) emptyList() else it.draftAttachments,
                attachmentError = null,
                // A version probe says nothing about which sign-in methods are available.
                // Keep the form hidden until the session and capabilities have been checked.
                restoringSession = true, destination = Destination.SIGN_IN,
            )
        }
        if (profile.requiresHttpConsent()) {
            update { it.copy(destination = Destination.SERVERS, notice = "Confirm HTTP access for this saved server or connect using HTTPS.") }
            return
        }
        val restored = store.loadSession(profile) ?: browserSessions?.resume(profile)
        if (restored == null) {
            refreshSignInCapabilities(profile)
            return
        }
        enterSession(profile, restored)
    }

    private suspend fun refreshSignInCapabilities(profile: ServerProfile) {
        val capabilities = try {
            kotlinx.coroutines.withTimeoutOrNull(5_000) { gateway.signInCapabilities(profile.endpoint) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: ApiException) {
            if (failure.status == 403 && current.activeProfile?.id == profile.id) {
                update { it.copy(signInCapabilities = SignInCapabilities(false, false), notice = failure.message) }
                return
            }
            null
        } catch (_: Exception) {
            null
        }
        if (capabilities != null && current.activeProfile?.id == profile.id) {
            update { it.copy(signInCapabilities = capabilities) }
        } else if (capabilities == null && current.activeProfile?.id == profile.id) {
            update { it.copy(signInCapabilities = SignInCapabilities(false, false),
                notice = it.notice ?: "Couldn’t load sign-in methods. Check your connection and reconnect to refresh them.") }
        }
    }

    private suspend fun enterSession(profile: ServerProfile, session: Account) {
        account = session
        // Never flash a signed-in chat before the first authenticated request can reject a stale session.
        try {
            loadCatalog(profile, session, opening = true)
        } catch (failure: Exception) {
            if (failure is CancellationException || failure is ApiException && failure.status == 401) throw failure
            if (current.accountName == null) revealChat(session)
            restoreEditors(profile, session)
            throw failure
        }
        restoreEditors(profile, session)
    }

    private suspend fun restoreEditors(profile: ServerProfile, session: Account) {
        val saved = recoveryOrNull { store.loadUnsent(profile, session) }
        for (entry in saved.orEmpty()) {
            val files = entry.files.map { ChatAttachment(it.id, it.name, it.contentType, it.processing) }
            val editor = EditorDraft(entry.text, files, entry.modelId)
            if (entry.chatId != null) drafts.retain(entry.chatId, editor)
            else if (current.draft.isEmpty() && current.draftAttachments.isEmpty()) update { state ->
                state.copy(draft = editor.text, draftAttachments = files,
                    selectedModel = state.models.find { it.id == editor.modelId } ?: state.selectedModel)
            }
            else if (current.draft != editor.text || current.draftAttachments != files) update {
                it.copy(alternateDrafts = it.alternateDrafts + editor)
            }
        }
        restorePendingUserSave(profile, session)
        if (current.temporaryChatEnforced && current.conversation == null) startTemporaryChat()
        draftsReady = true
        // The composer can receive text while history and pending writes are loading.
        // Checkpoint the merged editor without relying on another keystroke. Never
        // replace an unreadable snapshot or save a temporary session's input here.
        if (saved != null && !current.temporaryChatEnforced && !current.isTemporary &&
            unsentSnapshot().any { it.chatId == null && it !in saved }) {
            queueDraftWrite(immediate = true)
        }
    }

    private fun revealChat(session: Account) {
        generation++
        update { it.copy(restoringSession = false, accountName = session.displayName,
            sessionGeneration = generation, captureSessionId = session.captureSessionId, destination = Destination.CHAT) }
    }

    private fun signInWithToken(action: ClientAction.SignInWithToken) {
        val profile = current.activeProfile ?: return
        if (profile.endpoint.allowInsecure || current.destination != Destination.SIGN_IN || account != null) return
        operate {
            val signedIn = gateway.signInWithToken(profile.endpoint, action.credential)
            store.saveSession(profile, signedIn)
            enterSession(profile, checkNotNull(store.loadSession(profile)) { "Unable to restore the saved session." })
        }
    }

    private fun browserSignIn() {
        val profile = current.activeProfile ?: return
        val sessions = browserSessions ?: return
        val launch = openBrowser ?: return
        if (account != null || current.destination != Destination.SIGN_IN || profile.requiresHttpConsent()) return
        operate {
            update { it.copy(awaitingBrowser = true) }
            try {
                val restored = sessions.authorize(profile, launch) { update { it.copy(awaitingBrowser = false) } }
                enterSession(profile, restored)
            } catch (_: android.content.ActivityNotFoundException) {
                throw ApiException(null, "No browser is available. Install a browser and try again.")
            } finally {
                update { it.copy(awaitingBrowser = false) }
            }
        }
    }

    private fun signIn(action: ClientAction.SignIn) {
        val profile = current.activeProfile ?: return
        if (profile.requiresHttpConsent() || !current.signInCapabilities.passwordEnabled) return
        operate {
            val signedIn = gateway.signIn(profile.endpoint, action.email.trim(), action.password)
            store.saveSession(profile, signedIn)
            enterSession(profile, checkNotNull(store.loadSession(profile)) { "Unable to restore the saved session." })
        }
    }

    private fun register(action: ClientAction.Register) {
        val profile = current.activeProfile ?: return
        if (profile.requiresHttpConsent() || !current.signInCapabilities.registration.available ||
            current.destination != Destination.SIGN_IN || account != null
        ) return
        operate {
            val status = when (val result = gateway.register(profile.endpoint, action.request)) {
                is RegistrationResult.SignedIn -> {
                    store.saveSession(profile, result.account)
                    enterSession(profile, checkNotNull(store.loadSession(profile)) { "Unable to restore the saved session." })
                    return@operate
                }
                RegistrationResult.PendingApproval -> RegistrationNotice.PendingApproval
                RegistrationResult.VerificationRequired -> RegistrationNotice.VerificationRequired
            }
            update { it.copy(registrationNotice = status) }
            refreshSignInCapabilities(profile)
        }
    }

    private fun signInLdap(action: ClientAction.SignInLdap) {
        val profile = current.activeProfile ?: return
        if (profile.requiresHttpConsent() || !current.signInCapabilities.ldapEnabled) return
        operate {
            val signedIn = gateway.signInLdap(profile.endpoint, action.username, action.password)
            store.saveSession(profile, signedIn)
            enterSession(profile, checkNotNull(store.loadSession(profile)) { "Unable to restore the saved session." })
        }
    }

    private data class Sidebar(
        val rows: List<ConversationSummary>,
        val folders: List<com.maticcm.openwebuiclient.core.ChatFolder>?,
        val failed: Boolean = false,
    ) {
        fun applyTo(state: ClientState) = state.copy(
            history = rows, folders = folders.orEmpty(), foldersEnabled = folders != null,
            notice = if (failed) "Folders could not be loaded. Showing all chats together." else state.notice,
        )
    }

    private suspend fun readSidebar(profile: ServerProfile, session: Account, allowFallback: Boolean): Sidebar {
        val history = gateway.getHistory(profile.endpoint, session.token)
        return try {
            val folders = gateway.getFolders(profile.endpoint, session.token)
            val members = gateway.getFolderHistory(profile.endpoint, session.token, folders.orEmpty())
            // The global title list excludes folder_id. Keep its order and enrich with folder summaries.
            val byId = members.associateBy { it.id }
            val organized = history.map { entry -> if (entry.pinned) entry else byId[entry.id] ?: entry }
            Sidebar((organized + members.filterNot { it.archived }).distinctBy { it.id }, folders)
        } catch (failure: ApiException) {
            if (!allowFallback || failure.status == 401) throw failure
            Sidebar(history, null, failed = true)
        }
    }

    private fun applyPermissions(permissions: ChatPermissions) {
        if (!permissions.workspacePrompts) promptEditor.value = null
        update { it.copy(fileUploadAllowed = permissions.uploadFiles, chatEditAllowed = permissions.editChats, chatDeleteMessageAllowed = permissions.deleteMessages, chatDeleteResponseAllowed = permissions.deleteResponses,
            temporaryChatAllowed = permissions.temporaryChatAllowed, temporaryChatEnforced = permissions.temporaryChatEnforced,
            chatExportAllowed = permissions.exportChats, chatSharingAllowed = permissions.shareChats,
            workspacePrompts = permissions.workspacePrompts, chatImportAllowed = permissions.importChats) }
    }

    private suspend fun monitorGrants(profile: ServerProfile, session: Account, signals: Channel<Unit>) {
        for (signal in signals) {
            kotlinx.coroutines.delay(350)
            signals.tryReceive()
            if (session !== account || profile.id != current.activeProfile?.id) return
            try {
                val grants = gateway.getChatPermissions(profile.endpoint, session.token)
                if (session !== account) return
                applyPermissions(grants)
                val catalog = gateway.getModels(profile.endpoint, session.token)
                if (session !== account) return
                update { state ->
                    val selected = state.selectedModel?.id
                    val retained = catalog.firstOrNull { it.id == selected }
                    state.copy(models = catalog, selectedModel = retained,
                        notice = if (selected != null && retained == null)
                            "Your model access changed. Choose an available model." else state.notice)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (session === account) update { it.copy(notice = "Access changed. Refresh your account to check permissions.") }
            }
        }
    }

    private suspend fun loadCatalog(profile: ServerProfile, session: Account, opening: Boolean = false) {
        val models = gateway.getModels(profile.endpoint, session.token)
        update {
            val preferred = it.selectedModel?.id ?: profile.defaultModelId
            it.copy(models = models, selectedModel = models.find { model -> model.id == preferred } ?: models.firstOrNull())
        }
        if (opening) revealChat(session)
        val sidebar = readSidebar(profile, session, allowFallback = true)
        cache.clear()
        update { sidebar.applyTo(it).copy(archivedHistory = null) }
        val permissions = try {
            gateway.getChatPermissions(profile.endpoint, session.token)
        } catch (failure: ApiException) {
            if (failure.status == 401) throw failure
            ChatPermissions()
        }
        applyPermissions(permissions)
        if (!opening && current.temporaryChatEnforced && current.conversation == null) startTemporaryChat()
    }

    private fun refresh() = authenticated { profile, session -> loadCatalog(profile, session) }

    private fun loadArchivedHistory() = authenticated { profile, session ->
        val archive = gateway.getArchivedHistory(profile.endpoint, session.token)
        update { it.copy(archivedHistory = archive) }
    }

    private fun createFolder(action: ClientAction.CreateFolder) = authenticated { profile, session ->
        val name = action.name.trim()
        if (!current.foldersEnabled || name.isEmpty()) return@authenticated
        if (action.parentId != null && current.folders.none { it.id == action.parentId }) {
            throw ApiException(null, "The parent folder is unavailable. Refresh your chats.")
        }
        if (current.folders.any { it.parentId == action.parentId && it.name == name }) {
            throw ApiException(null, "A folder with this name already exists here.")
        }
        val created = gateway.createFolder(profile.endpoint, session.token, name, action.parentId)
        update { it.copy(folders = (it.folders + created).distinctBy { folder -> folder.id }) }
    }

    private fun moveToFolder(action: ClientAction.MoveToFolder) = authenticated { profile, session ->
        if (!current.foldersEnabled) return@authenticated
        if (action.folderId != null && current.folders.none { it.id == action.folderId }) {
            throw ApiException(null, "This folder is unavailable. Refresh your chats.")
        }
        val entry = gateway.moveToFolder(profile.endpoint, session.token, action.id, action.folderId)
        cache.remove(entry.id)
        update { it.withConversationOrganization(entry) }
    }

    private fun setPinned(id: String, pinned: Boolean) = authenticated { profile, session ->
        val entry = gateway.setConversationPinned(profile.endpoint, session.token, id, pinned)
        val notice = "This conversation’s pin status changed on the server. Try again."
            .takeIf { entry.pinned != pinned }
        cache.remove(entry.id)
        update { it.withConversationOrganization(entry).copy(notice = notice) }
    }

    private fun setArchived(id: String, archived: Boolean) = authenticated { profile, session ->
        val entry = gateway.setConversationArchived(profile.endpoint, session.token, id, archived)
        val notice = "This conversation’s archive status changed on the server. Try again."
            .takeIf { entry.archived != archived }
        cache.remove(entry.id)
        update { it.withConversationOrganization(entry).copy(notice = notice) }
    }

    private fun setDefaultModel(id: String?) {
        val profile = current.activeProfile ?: return
        if (id != null && current.models.none { it.id == id }) return
        operate {
            val saved = profile.copy(defaultModelId = id)
            val profiles = current.profiles.map { if (it.id == saved.id) saved else it }
            store.saveProfiles(profiles, saved.id)
            update { it.copy(activeProfile = saved, profiles = profiles) }
        }
    }

    private fun ClientState.visibleChat(): Conversation? = conversation?.takeIf {
        !isTemporary && destination == Destination.CHAT && !isBusy && !isStreaming && !pendingUserSave &&
            !staleConversation && !it.unconfirmedReply && it.id.isNotBlank()
    }

    /** One account socket while resumed, including the welcome screen. Split signals before
     * conflating so a burst of sidebar events cannot displace an open-chat invalidation. */
    internal suspend fun maintainBrowserSession() {
        val sessions = browserSessions ?: return
        state.map { it.sessionGeneration.takeIf { _ -> it.accountName != null } }
            .distinctUntilChanged().collectLatest { generationId ->
                if (generationId == null) return@collectLatest
                val profile = current.activeProfile ?: return@collectLatest
                val owner = account ?: return@collectLatest
                var backoff = 1_000L
                while (owner === account) {
                    val wait = try {
                        val next = sessions.renew(profile, owner) ?: return@collectLatest
                        backoff = 1_000L
                        next
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (error is ApiException && error.status == 401) {
                            while (owner === account && work?.isCompleted == false) work?.join()
                            if (owner === account) authenticated { _, _ -> throw error }
                            return@collectLatest
                        }
                        backoff.also { backoff = (backoff * 2).coerceAtMost(30_000L) }
                    }
                    kotlinx.coroutines.delay(wait)
                }
            }
    }

    internal suspend fun watchVisibleConversation() {
        state.map { snapshot ->
            snapshot.sessionGeneration.takeIf { snapshot.destination == Destination.CHAT && snapshot.accountName != null }
        }.distinctUntilChanged().collectLatest { generationId ->
            if (generationId == null) return@collectLatest
            val profile = current.activeProfile ?: return@collectLatest
            val session = account ?: return@collectLatest
            kotlinx.coroutines.coroutineScope {
                val grants = Channel<Unit>(Channel.CONFLATED)
                val sidebar = Channel<Unit>(Channel.CONFLATED)
                val transcript = Channel<String>(Channel.CONFLATED)
                val completion = Channel<String>(Channel.CONFLATED)
                val source = gateway as? ChatChanges
                if (source != null) {
                    launch {
                        val room = state.map {
                            if (!it.isTemporary && it.destination == Destination.CHAT && it.sessionGeneration == generationId)
                                it.conversation?.id?.takeIf(String::isNotBlank) else null
                        }.distinctUntilChanged()
                        session.access.collectLatest { token ->
                            source.changes(profile.endpoint, token, room).collect { change ->
                                if (change.accessChanged) grants.trySend(Unit)
                                if (change.history) sidebar.trySend(Unit)
                                current.visibleChat()?.id?.takeIf(change::affects)?.let { id ->
                                    transcript.trySend(id)
                                    if ((change.terminal || change.id == null) && (current.activeServerRuns ?: 0) > 0)
                                        completion.trySend(id)
                                }
                            }
                        }
                    }
                    launch { monitorGrants(profile, session, grants) }
                    launch { refreshSidebarOnChange(profile, session, sidebar) }
                }
                var resumedId = current.visibleChat()?.id
                state.map { it.visibleChat()?.id }.distinctUntilChanged().collectLatest visible@ { id ->
                    val refresh = resumedId != null && resumedId == id
                    resumedId = null
                    if (id == null) return@visible
                    var wait = if (refresh) 0L else 2_500L
                    while (true) {
                        if (wait > 0) {
                            if ((current.activeServerRuns ?: 0) > 0) {
                                // Completion or a fresh connection overrides polling backoff.
                                // Ordinary deltas never accelerate the active-run polling cadence.
                                kotlinx.coroutines.withTimeoutOrNull(wait) {
                                    while (completion.receive() != id) Unit
                                }
                            } else {
                                if (transcript.receive() != id) continue
                                kotlinx.coroutines.delay(250)
                                transcript.tryReceive()
                            }
                        }
                        wait = reconcileVisibleChat(profile, session, generationId, id, wait) ?: break
                    }
                }
            }
        }
    }

    private suspend fun refreshSidebarOnChange(profile: ServerProfile, session: Account, signals: Channel<Unit>) {
        for (signal in signals) {
            kotlinx.coroutines.delay(400)
            signals.tryReceive()
            val before = state.first { !it.isBusy && !it.isStreaming }
            if (session !== account || before.destination != Destination.CHAT) return
            val sidebar = try {
                readChatSnapshot(shouldRetry = {
                    val available = session === account && current.destination == Destination.CHAT && !current.isBusy
                    if (!available) signals.trySend(Unit)
                    available
                }) {
                    kotlinx.coroutines.withTimeoutOrNull(15_000) { readSidebar(profile, session, allowFallback = false) }
                }
            } catch (failure: ApiException) {
                null // Keep the last complete folder projection during network outages.
            } ?: continue
            if (session !== account || current.destination != Destination.CHAT) return
            if (current.isBusy || current.history !== before.history || current.folders !== before.folders) {
                signals.trySend(Unit) // A local operation won the race. Read after it settles.
                continue
            }
            cache.reconcileActive(sidebar.rows)
            update { sidebar.applyTo(it) }
        }
    }

    /** Returns the next active-run polling interval, or null if this observer is obsolete. */
    private suspend fun reconcileVisibleChat(
        profile: ServerProfile, session: Account, generationId: Long, chatId: String, wait: Long,
    ): Long? {
        val before = current.visibleChat() ?: return null
        if (before.id != chatId || current.sessionGeneration != generationId || session !== account) return null
        fun stillVisible() = current.visibleChat() === before && session === account &&
            current.sessionGeneration == generationId
        // Renames and organization updates can replace the snapshot without changing the
        // observed ID. Drop the stale read but keep listening for this chat.
        fun nextIfReplaced(): Long? = 2_500L.takeIf {
            current.visibleChat()?.id == chatId && session === account && current.sessionGeneration == generationId
        }
        try {
            suspend fun snapshot() = kotlinx.coroutines.withTimeoutOrNull(12_000) {
                val runs = try {
                    gateway.activeRuns(profile.endpoint, session.token, before.id)
                } catch (failure: ApiException) {
                    if (failure.status == 401) throw failure
                    null
                }
                val remote = gateway.loadConversation(profile.endpoint, session.token, before.id)
                check(remote.id == before.id)
                remote to runs
            }
            // Active runs already poll with backoff. Idle chats may never see another signal.
            val result = if ((current.activeServerRuns ?: 0) > 0) snapshot() else readChatSnapshot(::stillVisible) { snapshot() }
            if (!stillVisible()) return nextIfReplaced()
            if (result != null) {
                val (remote, runs) = result
                if (before != remote) remember(remote)
                // Never unlock a known active run when the status request failed.
                if (runs != null) update { it.copy(serverRuns = runs.forReply(remote)) }
            }
            return if (result?.second == null) (wait * 2).coerceIn(5_000L, 30_000L) else 2_500L
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (!stillVisible()) return nextIfReplaced()
            if (failure is ApiException && failure.status in listOf(401, 403, 404)) {
                // Reuse the normal access-loss path, including session expiry handling.
                open(before.id, force = true)
                return null
            }
            return (wait * 2).coerceIn(5_000L, 30_000L)
        }
    }

    private suspend fun removeUnavailableChat(profile: ServerProfile, session: Account, id: String): Boolean {
        cache.remove(id)
        recoveryOrNull { store.interrupted(profile, session, id) { true } }
        if (account !== session) return false
        val active = current.conversation?.id == id
        val welcome = if (active) drafts.take(null) else null
        update { it.withoutUnavailableChat(id, welcome) }
        return active
    }

    private fun open(id: String, force: Boolean = false) {
        if (!force && current.conversation?.id == id && !current.staleConversation && reloadChatId != id) return
        authenticated { profile, session ->
            val now = android.os.SystemClock.elapsedRealtime()
            var stale = false
            suspend fun readRuns() = try {
                kotlinx.coroutines.withTimeoutOrNull(5_000) { gateway.activeRuns(profile.endpoint, session.token, id) }
            } catch (failure: ApiException) {
                if (failure.status == 401) throw failure
                null
            }
            // Read status first for a running chat so its final history is fetched after completion.
            val refreshingRun = current.serverRuns?.let { it.chatId == id && it.ids.isNotEmpty() } == true
            val priorRuns = if (refreshingRun) readRuns() else null
            val conversation = try {
                gateway.loadConversation(profile.endpoint, session.token, id).also {
                    cache.put(it, now)
                    reloadChatId = null
                }
            } catch (failure: ApiException) {
                if (!failure.offline) {
                    if (failure.status in listOf(403, 404)) {
                        if (removeUnavailableChat(profile, session, id)) return@authenticated
                    } else cache.remove(id)
                    throw failure
                }
                stale = true
                cache.get(id, android.os.SystemClock.elapsedRealtime()) ?: throw failure
            }
            val runs = when {
                stale -> null
                refreshingRun -> priorRuns
                else -> readRuns()
            }
            val discardId = current.conversation?.takeIf { it.id == id && it.unconfirmedReply }
                ?.messages?.lastOrNull()?.id
            val recovered = if (stale) null else recoveryOrNull {
                store.interrupted(profile, session, id) { record ->
                    record.replyId == discardId || record.restore(conversation) == null
                }?.restore(conversation)
            }
            val editor = drafts.switch(current, conversation, fromTemporary = current.isTemporary)
            update {
                it.copy(
                    isTemporary = false, conversation = recovered ?: conversation,
                    staleConversation = stale || recovered != null,
                    serverRuns = (runs ?: it.serverRuns?.takeIf { previous ->
                        previous.ids.isNotEmpty() && it.conversation?.id == id && previous.chatId == id
                    })?.forReply(conversation),
                    selectedModel = editor.resolveModel(it.models, conversation.modelId)
                        ?: it.selectedModel,
                    destination = Destination.CHAT,
                    draft = editor.text,
                    draftAttachments = editor.files,
                    attachmentError = null,
                )
            }
            if (!stale && !conversation.archived) confirmRead(profile, session, id)
        }
    }

    private fun confirmRead(profile: ServerProfile, session: Account, id: String) {
        val entry = current.history.find { it.id == id }
        if (entry?.isUnread(null) == false || id in pendingReads) return
        val job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val readAt = gateway.markChatRead(profile.endpoint, session.token, id)
                if (account === session) update { state ->
                    state.copy(history = state.history.map { row ->
                        if (row.id != id) row else row.copy(lastReadAt = maxOf(readAt, row.lastReadAt ?: 0L))
                    })
                }
            } catch (_: ApiException) {
                // Keep the unread marker until a later open or refresh confirms the change.
            } finally {
                if (pendingReads[id] === coroutineContext[Job]) pendingReads.remove(id)
            }
        }
        pendingReads[id] = job
        job.start()
    }

    private fun deleteMessage(action: ClientAction.DeleteMessage) {
        val state = current
        val chat = state.conversation ?: return
        val index = chat.messages.indexOfFirst { it.id == action.messageId }
        if (index < 0 || !chat.supportsBranchEdits || state.isBusy || state.isStreaming || (state.activeServerRuns ?: 0) > 0 || state.staleConversation ||
            state.pendingUserSave || chat.unconfirmedReply || chat.id != action.chatId) return
        val message = chat.messages[index]
        if (message.role == Role.USER && (!state.chatDeleteMessageAllowed || (index == 0 && message.alternatives.size < 2))) return
        if (message.role == Role.ASSISTANT && (!state.chatDeleteResponseAllowed || message.alternatives.size < 2)) return
        authenticated { profile, session ->
            // Recheck the frontend permission before using an owner-only endpoint.
            val permission = gateway.getChatPermissions(profile.endpoint, session.token)
            if (!(if (message.role == Role.USER) permission.deleteMessages else permission.deleteResponses)) {
                update { it.copy(chatDeleteMessageAllowed = permission.deleteMessages, chatDeleteResponseAllowed = permission.deleteResponses) }
                throw ApiException(403, "Message deletion is no longer allowed for this account.")
            }
            try {
                // The server deletes the selected node and its direct children, then repairs the tree.
                val result = gateway.deleteMessage(profile.endpoint, session.token, chat.id, action.messageId)
                reloadChatId = null
                remember(result)
            } catch (failure: ApiException) {
                reloadChatId = chat.id
                cache.remove(chat.id)
                if (failure.status == 401) {
                    // The delete endpoint also returns 401 for a chat the user does not own.
                    // Revalidate the account before treating that response as an expired session.
                    gateway.getChatPermissions(profile.endpoint, session.token)
                    throw ApiException(403, "You can't delete messages in this conversation.")
                }
                update { it.copy(staleConversation = true) }
                throw failure
            }
        }
    }

    private fun editTurn(action: ClientAction.EditTurn) {
        val state = current
        val source = state.conversation ?: return
        if (!state.chatEditAllowed || state.staleConversation || state.isBusy || (state.activeServerRuns ?: 0) > 0 || source.id != action.id) return
        if (!action.matches(source)) {
            update { it.copy(notice = "This message changed. Review the latest version before saving.") }
            return
        }
        val revision = source.reviseTurn(action.messageId, action.text, identifier(), state.selectedModel?.id) ?: return
        authenticated { profile, session ->
            val saved = try {
                gateway.saveEditedTurn(profile.endpoint, session.token, source, action.messageId, revision)
            } catch (failure: ApiException) {
                reloadChatId = source.id
                cache.remove(source.id)
                if (failure.status == 409) {
                    // Reconcile without replaying a possibly committed edit.
                    val latest = gateway.loadConversation(profile.endpoint, session.token, source.id)
                    if (latest.id == source.id && session === account && current.conversation?.id == source.id) {
                        remember(latest)
                        reloadChatId = null
                        throw ApiException(409, "Conversation refreshed. Check the latest messages before saving again.")
                    }
                }
                throw failure
            }
            update { it.copy(savedEditCount = it.savedEditCount + 1) }
            remember(saved)
            if (revision.role == Role.USER) {
                generate(profile, session, saved.copy(modelId = revision.modelId), saved)
            }
        }
    }

    private fun selectBranch(action: ClientAction.SelectBranch) {
        val chat = current.conversation ?: return
        if (current.isBusy || current.staleConversation || (current.activeServerRuns ?: 0) > 0 || chat.id != action.id) return
        val from = chat.messages.find { it.id == action.fromMessageId } ?: return
        if (from.id == action.toMessageId || action.toMessageId !in from.alternatives) return
        authenticated { profile, session ->
            val selected = try {
                gateway.selectBranch(profile.endpoint, session.token, chat.id, from.id, action.toMessageId)
            } catch (failure: ApiException) {
                // A failed readback may follow a committed cursor change. Reopening must consult the server.
                reloadChatId = chat.id
                cache.remove(chat.id)
                throw failure
            }
            reloadChatId = null
            remember(selected)
        }
    }

    private fun copyChat(id: String, messageId: String? = null) {
        val state = current
        if (!state.chatImportAllowed || state.isBusy || id.isBlank()) return
        if (state.staleConversation && state.conversation?.id == id) return
        if (messageId != null) {
            val chat = state.conversation ?: return
            if (chat.id != id || chat.messages.none { it.id == messageId }) return
        } else if (state.history.none { it.id == id } && state.archivedHistory.orEmpty().none { it.id == id }) return
        authenticated { profile, session ->
            val copy = if (messageId == null) {
                gateway.duplicateConversation(profile.endpoint, session.token, id)
            } else {
                gateway.forkConversation(profile.endpoint, session.token, id, messageId)
            }
            // Only switch after the server returns a distinct saved chat. Keep pending edits on the source.
            require(copy.id.isNotBlank() && copy.id != id) { "The server did not create a separate chat." }
            cache.put(copy, android.os.SystemClock.elapsedRealtime())
            val entry = ConversationSummary(copy.id, copy.title, copy.pinned, copy.archived, copy.folderId, copy.updatedAt)
            val switch = current.destination == Destination.CHAT
            if (switch) drafts.switch(current, copy, fromTemporary = current.isTemporary)
            update { previous ->
                val listed = previous.withConversationSummary(entry)
                if (!switch) listed else listed.copy(
                    isTemporary = false, conversation = copy, draft = "", draftAttachments = emptyList(),
                    staleConversation = false, attachmentError = null,
                    selectedModel = listed.models.find { it.id == copy.modelId } ?: listed.selectedModel,
                )
            }
        }
    }

    private fun delete(id: String) = authenticated { profile, session ->
        gateway.deleteConversation(profile.endpoint, session.token, id)
        recoveryOrNull { store.interrupted(profile, session, id) { true } }
        cache.remove(id)
        drafts.take(id)
        queueDraftWrite()
        val editor = if (current.conversation?.id == id) drafts.take(null) ?: EditorDraft() else null
        update {
            it.copy(staleConversation = it.staleConversation && editor == null,
                selectedModel = it.models.find { model -> model.id == editor?.modelId } ?: it.selectedModel,
                draft = editor?.text ?: it.draft,
                draftAttachments = editor?.files ?: it.draftAttachments,
                attachmentError = it.attachmentError.takeIf { editor == null },
                history = it.history.filterNot { entry -> entry.id == id },
                archivedHistory = it.archivedHistory?.filterNot { entry -> entry.id == id },
                conversation = it.conversation?.takeUnless { chat -> chat.id == id })
        }
    }

    private fun suggestTitle(id: String) = authenticated { profile, session ->
        update { it.copy(titleSuggestion = null) }
        try {
            val conversation = gateway.loadConversation(profile.endpoint, session.token, id)
            val model = conversation.messages.lastOrNull { it.role == Role.ASSISTANT }?.modelId
                ?: conversation.modelId ?: current.selectedModel?.id
            if (model == null || current.models.none { it.id == model }) {
                throw ApiException(null, "The conversation's model is unavailable.")
            }
            val suggested = gateway.suggestTitle(profile.endpoint, session.token, model, conversation.messages)
            update { it.copy(titleSuggestion = TitleSuggestion(id, title = suggested)) }
        } catch (failure: ApiException) {
            if (failure.status == 401) throw failure
            update { it.copy(titleSuggestion = TitleSuggestion(id, error = failure.message ?: "Could not generate a title.")) }
        }
    }

    private fun rename(id: String, title: String) = authenticated { profile, session ->
        val name = title.trim().take(100)
        if (name.isEmpty()) return@authenticated
        val renamed = gateway.renameConversation(profile.endpoint, session.token, id, name)
        cache.put(renamed, android.os.SystemClock.elapsedRealtime())
        update {
            it.copy(
                history = it.history.map { entry -> if (entry.id == id) entry.copy(
                    title = renamed.title, updatedAt = renamed.updatedAt ?: entry.updatedAt,
                ) else entry },
                archivedHistory = it.archivedHistory?.map { entry -> if (entry.id == id) entry.copy(
                    title = renamed.title, updatedAt = renamed.updatedAt ?: entry.updatedAt,
                ) else entry },
                conversation = it.conversation?.let { active ->
                    when {
                        active.id != id -> active
                        active.unconfirmedReply -> active.copy(title = renamed.title)
                        else -> renamed
                    }
                },
            )
        }
    }

    private fun resumeProcessing(id: String) {
        val file = current.processingRetry(id) ?: return
        authenticated { profile, session ->
            update { it.copy(attachmentError = null,
                attachmentProgress = AttachmentProgress(file.name, AttachmentStage.PROCESSING, id)) }
            try {
                gateway.awaitUploadedFile(profile.endpoint, session.token, id)
                update { it.copy(draftAttachments = it.draftAttachments.map { item ->
                    if (item == file) item.copy(processing = false) else item
                }) }
            } catch (error: Exception) {
                if (error is CancellationException || (error is ApiException && error.status == 401)) throw error
                processingFailure(file, error)
            } finally {
                update { it.copy(attachmentProgress = null) }
            }
        }
    }

    private fun processingFailure(file: ChatAttachment, error: Exception): String {
        val terminal = error is AttachmentProcessingFailed || (error is ApiException && error.status == 404)
        val reason = if (terminal) failure(error) else "Check processing again when the server is ready."
        val message = "${file.name} · $reason"
        update { it.copy(attachmentError = message, processingErrorId = file.id.takeUnless { terminal },
            draftAttachments = if (terminal) it.draftAttachments - file else it.draftAttachments) }
        return message
    }

    private fun attachFiles(action: ClientAction.AttachFiles) {
        if (action.profileId != current.activeProfile?.id || account == null || !current.canAttachFiles ||
            (action.captureSessionId != null && (action.captureSessionId != current.captureSessionId ||
                action.captureChatId != current.conversation?.id || current.pendingUserSave)) ||
            action.sources.isEmpty() || work?.isCompleted == false) {
            action.sources.forEach { it.dispose() }
            return
        }
        val generation = current.sessionGeneration
        val space = MaxDraftAttachments - current.draftAttachments.size
        if (space <= 0) {
            update { it.copy(attachmentError = "You can attach up to $MaxDraftAttachments files per message.") }
            action.sources.forEach { it.dispose() }
            return
        }
        authenticated { profile, session ->
            try {
                update { it.copy(attachmentError = null) }
                var failure: String? = null
                for (source in action.sources.take(space)) {
                    var name: String? = null
                    var receipt: ChatAttachment? = null
                    try {
                        val file = source.read()
                        name = file.name
                        if (file.contentType.startsWith("image/") &&
                            (!current.canAttachImages || !isRasterAttachmentType(file.contentType))
                        ) throw ApiException(null, "This model or server does not support the selected image.")
                        update { it.copy(attachmentProgress = AttachmentProgress(file.name, AttachmentStage.UPLOADING)) }
                        val saved = gateway.uploadAttachment(profile.endpoint, session.token, file) { pending ->
                            receipt = pending
                            update { it.copy(draftAttachments = it.draftAttachments + pending,
                                attachmentProgress = AttachmentProgress(file.name, AttachmentStage.PROCESSING, pending.id)) }
                            // Wait for this write attempt only, never for a pause in typing.
                            receiptCheckpoint?.await()
                        }
                        update { it.copy(draftAttachments = it.draftAttachments.filterNot { item ->
                            item.processing && item.id == saved.id
                        } + saved) }
                    } catch (error: Exception) {
                        if (error is CancellationException || (error is ApiException && error.status == 401)) throw error
                        val pending = receipt
                        if (pending != null && (source !is RecordedAudioSource ||
                            (error !is AttachmentProcessingFailed && (error !is ApiException || error.status != 404)))) {
                            failure = processingFailure(pending, error)
                        } else if (source is RecordedAudioSource && name != null && action.sources.size == 1) {
                            if (pending != null) update { it.copy(draftAttachments = it.draftAttachments - pending) }
                            val retry = RecordingRetry(action, generation)
                            if (!retry.matches(current)) throw error
                            failure = this@ClientViewModel.failure(error)
                            recordingRetry = retry
                            update { it.copy(attachmentError = failure, recordingUploadFailed = true) }
                        } else if (error !is ApiException) {
                            throw error
                        } else if (failure == null) {
                            failure = listOfNotNull(name, error.message, "Choose the file again to retry.").joinToString(" ")
                        }
                    } finally {
                        update { it.copy(attachmentProgress = null) }
                    }
                }
                val limit = "You can attach up to $MaxDraftAttachments files per message."
                    .takeIf { action.sources.size > space }
                update { it.copy(attachmentError = failure ?: limit) }
            } finally {
                if (recordingRetry?.upload !== action) action.sources.forEach { it.dispose() }
            }
        }
    }

    private fun send(queue: ClientAction.QueueOnServer? = null, background: Boolean = false) {
        if (current.staleConversation || current.pendingUserSave || (queue == null && (current.activeServerRuns ?: 0) > 0)) return
        val options = current.extensions
        if (queue != null && !options.isEmpty) return
        val prompt = current.draft.trim()
        val files = current.draftAttachments
        val model = current.selectedModel ?: return
        val previous = current.conversation
        if ((prompt.isEmpty() && files.isEmpty()) || !current.attachmentsSupported) return
        authenticated { profile, session ->
            val turns = previous?.messages.orEmpty()
            val user = ChatMessage(identifier(), Role.USER, prompt, attachments = files)
            val requested = Conversation(
                id = previous?.id.orEmpty(),
                title = previous?.title ?: prompt.lineSequence().first().ifBlank { files.first().name }.take(64),
                messages = turns + user,
                modelId = model.id,
                folderId = previous?.folderId,
                updatedAt = previous?.updatedAt,
            )
            if (current.isTemporary) {
                if (previous == null || files.isNotEmpty() || queue != null) return@authenticated
                val permissions = gateway.getChatPermissions(profile.endpoint, session.token)
                if (!permissions.temporaryChatAllowed && !permissions.temporaryChatEnforced)
                    throw ApiException(null, "Temporary chats are unavailable. Refresh your account permissions.")
                if (current.conversation !== previous || current.draft.trim() != prompt) return@authenticated
                update { it.copy(draft = "") }
                generate(profile, session, requested, previous)
                return@authenticated
            }
            if (current.temporaryChatEnforced && previous == null) {
                throw ApiException(null, "This account requires a temporary chat. Start a new chat to continue.")
            }
            val pending = PendingUserSave(profile.id, session, previous?.id, user, model.id, current.draft, files)
            var receipt: ServerRuns? = null
            val submit: (suspend () -> Unit)? = if (background) {
                val service = gateway as? BackgroundTurns ?: throw ApiException(null, "Background responses unavailable.")
                val start = service.prepareBackgroundTurn(profile.endpoint, session.token, previous, model.id, user, identifier())
                suspend { receipt = start() }
            } else if (queue == null) null else {
                val service = gateway as? ServerTurnQueue ?: throw ApiException(null, "Server queue unavailable.")
                service.prepareQueuedTurn(profile.endpoint, session.token, queue.chatId, queue.parentId,
                    model.id, user, identifier())
            }
            // Commit the recovery record before the server request. A process kill at any
            // later point must not turn an ambiguous server write into a blind replay.
            draftWrite?.cancel()
            draftWrite?.join()
            val envelope = store.savePendingUserSave(profile, session, pending.record(), unsentSnapshot())
            pendingUserSave = pending
            pendingUserSaveEnvelope = envelope
            update { it.copy(isSending = true, pendingUserSave = true) }
            val saved = try {
                if (submit == null) {
                    gateway.saveConversation(profile.endpoint, session.token, requested).copy(modelId = model.id)
                } else {
                    submit()
                    // After a receipt, a failed read must never authorize a second submission.
                    try {
                        val target = receipt?.chatId ?: requested.id
                        gateway.loadConversation(profile.endpoint, session.token, target).also { chat ->
                            if (background) check(chat.id == target && chat.messages.any { it.id == user.id && it.role == Role.USER })
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        throw ApiException(null, "The server accepted the message. Check history before retrying.")
                    }
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                // A server error or lost response can occur after the write committed.
                // Do not resend until the user either finds the exact message or accepts the risk.
                if (failure is ApiException && failure.status in listOf(400, 401, 403, 404, 409, 413, 422)) {
                    store.clearPendingUserSave(profile, session, envelope)
                    pendingUserSave = null
                    pendingUserSaveEnvelope = null
                    update { it.copy(pendingUserSave = false) }
                    if (failure is ConversationChanged && submit == null && failure.latest.id == previous?.id) {
                        remember(failure.latest)
                        reloadChatId = null
                        update { it.copy(notice = "This chat changed. Review your draft before sending.") }
                        return@authenticated
                    }
                    if (previous != null && failure.status in listOf(403, 404)) {
                        // A read-only chat can reject writes while remaining accessible.
                        // Confirm access loss independently and never replay the rejected turn.
                        try {
                            gateway.loadConversation(profile.endpoint, session.token, previous.id)
                        } catch (read: ApiException) {
                            if (read.status == 401) throw read
                            if (read.status in listOf(403, 404) &&
                                removeUnavailableChat(profile, session, previous.id)) return@authenticated
                        }
                    }
                    throw failure
                }
                update { it.copy(notice = "Message save could not be confirmed.") }
                return@authenticated
            }
            // If cleanup fails, keep the write-ahead record and draft for reconciliation.
            try {
                store.clearPendingUserSave(profile, session, envelope)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                update { it.copy(notice = "Message was saved, but local recovery could not be cleared. Check history.") }
                return@authenticated
            }
            pendingUserSave = null
            pendingUserSaveEnvelope = null
            remember(saved)
            update {
                val runs = receipt?.forReply(saved)
                val history = if (runs == null) it.history else it.history.map { entry ->
                    if (entry.id == saved.id) entry.copy(generating = runs.ids.isNotEmpty()) else entry
                }
                it.copy(serverRuns = runs ?: it.serverRuns, history = history,
                    isSending = false, pendingUserSave = false, draft = it.draft.takeUnless { draft -> draft.trim() == prompt }.orEmpty(),
                    draftAttachments = it.draftAttachments.filterNot(files::contains), attachmentError = null)
            }
            if (submit == null) {
                catalogJob?.cancel()
                update { it.clearOptions() }
                generate(profile, session, saved, saved, options)
            }
        }
    }

    private fun checkPendingUserSave() {
        val pending = pendingUserSave ?: run {
            if (current.pendingUserSave) update { it.copy(notice = "The recovery record could not be read. Check history before allowing retry.") }
            return
        }
        if (current.activeProfile?.id != pending.profileId || account !== pending.owner) return
        val envelope = pendingUserSaveEnvelope ?: return
        authenticated { profile, session ->
            // /chats/new assigns its own ID. Search recent titles and compare the exact
            // client-generated message ID, never message text alone. A missing match is
            // inconclusive because history may be paged, delayed, or concurrently edited.
            val found = try {
                kotlinx.coroutines.withTimeoutOrNull(20_000) {
                    val ids = pending.chatId?.let(::listOf)
                        ?: gateway.recoveryCandidates(profile.endpoint, session.token)
                    var match: Conversation? = null
                    for (id in ids) {
                        val candidate = try {
                            gateway.loadConversation(profile.endpoint, session.token, id)
                        } catch (error: ApiException) {
                            if (error.status == 404 || error.status == 403) continue
                            throw error
                        }
                        if (candidate.id == id && candidate.confirmsPrompt(pending.user)) {
                            match = candidate
                            break
                        }
                    }
                    match
                }
            } catch (error: ApiException) {
                if (error.status == 401) throw error
                null
            }
            if (found == null) {
                update { it.copy(notice = "Could not confirm the message in recent history. It may still appear later.") }
                return@authenticated
            }
            // A lost background receipt can still have an active server-owned response.
            // Discover its IDs before releasing the editor to another send.
            val recoveredRuns = if (found.messages.lastOrNull()?.let { it.role == Role.ASSISTANT && it.serverDone == false } == true) {
                gateway.activeRuns(profile.endpoint, session.token, found.id).forReply(found)
            } else null
            // Do not alter drafts if another operation replaced this recovery record.
            store.clearPendingUserSave(profile, session, envelope)
            val activeId = current.conversation?.id
            val source = if (activeId == pending.chatId) {
                EditorDraft(current.draft, current.draftAttachments, current.selectedModel?.id)
            } else drafts.inactive[pending.chatId] ?: EditorDraft()
            val target = drafts.switch(current, found)
            val cleared = source.copy(
                text = source.text.takeUnless { it == pending.draft }.orEmpty(),
                files = source.files.filterNot(pending.files::contains),
            )
            val recoveredEditor = if (pending.chatId == found.id) cleared else target
            if (pending.chatId != found.id) drafts.retain(pending.chatId, cleared)
            pendingUserSave = null
            pendingUserSaveEnvelope = null
            remember(found.copy(modelId = found.modelId ?: pending.modelId))
            update {
                it.copy(pendingUserSave = false, serverRuns = recoveredRuns, draft = recoveredEditor.text,
                    draftAttachments = recoveredEditor.files,
                    selectedModel = it.models.find { model -> model.id == (recoveredEditor.modelId ?: found.modelId ?: pending.modelId) }
                        ?: it.selectedModel,
                    destination = Destination.CHAT,
                    notice = "Message found in history.")
            }
        }
    }

    private fun PendingUserSave.record() = PendingUserSaveRecord(
        chatId = chatId, messageId = user.id, text = user.text, draft = draft, modelId = modelId,
        files = files.map { PendingAttachment(it.id, it.name, it.contentType) },
    )

    private suspend fun restorePendingUserSave(profile: ServerProfile, session: Account) {
        val record = try {
            val envelope = store.loadPendingUserSaveEnvelope(profile, session) ?: return
            pendingUserSaveEnvelope = envelope
            store.decryptPendingUserSave(profile, session, envelope)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            update { it.copy(pendingUserSave = true, notice = "Saved message recovery is unavailable. Check history before allowing retry.") }
            return
        }
        val files = record.files.map { ChatAttachment(it.id, it.name, it.contentType) }
        val user = ChatMessage(record.messageId, Role.USER, record.text, attachments = files)
        pendingUserSave = PendingUserSave(profile.id, session, record.chatId, user, record.modelId, record.draft, files)
        record.chatId?.let { id ->
            if (id !in drafts.inactive) drafts.retain(id, EditorDraft(record.draft, files, record.modelId))
        }
        update {
            val displaced = record.chatId == null && (it.draft.isNotEmpty() || it.draftAttachments.isNotEmpty()) &&
                (it.draft != record.draft || it.draftAttachments != files)
            it.copy(pendingUserSave = true,
                alternateDrafts = when {
                    displaced -> it.alternateDrafts + EditorDraft(it.draft, it.draftAttachments, it.selectedModel?.id)
                    else -> it.alternateDrafts
                },
                draft = if (record.chatId == null) record.draft else it.draft,
                draftAttachments = if (record.chatId == null) files else it.draftAttachments,
                selectedModel = if (record.chatId == null) it.models.find { model -> model.id == record.modelId } ?: it.selectedModel else it.selectedModel,
                notice = if (record.chatId == null) "A previous message may have been saved. Check history before retrying."
                    else "A previous message may have been saved. Its draft is in the original conversation.")
        }
    }

    private fun regenerate() {
        if (current.staleConversation || (current.activeServerRuns ?: 0) > 0) return
        val chat = current.conversation ?: return
        val model = current.selectedModel ?: return
        val branch = chat.replyBranch(model.id) ?: return
        authenticated { profile, session -> generate(profile, session, branch, chat) }
    }

    private suspend fun <T> recoveryOrNull(block: suspend () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Local recovery is optional. Do not lose a live reply or block reading server history.
        null
    }

    private suspend fun generate(profile: ServerProfile, session: Account, branch: Conversation, previous: Conversation,
        options: ChatExtensionSelection = ChatExtensionSelection()) {
        val model = requireNotNull(branch.modelId)
        val reply = ChatMessage(identifier(), Role.ASSISTANT, "", modelId = model)
        val response = StringBuilder()
        val reasoning = StringBuilder()
        val citations = linkedSetOf<Citation>()
        val temporary = current.isTemporary
        val recoverable = !temporary && previous.messages.lastOrNull()?.role == Role.USER
        var checkpointAttempted = false
        suspend fun clearCheckpoint() {
            if (checkpointAttempted) recoveryOrNull {
                store.interrupted(profile, session, branch.id) { it.replyId == reply.id }
            }
        }
        var awaitingSave = false
        fun message() = reply.copy(text = response.toString(), reasoning = reasoning.toString(), citations = citations.toList())
        fun restoreTemporaryTurn() {
            if (response.isEmpty() && reasoning.isEmpty() && citations.isEmpty()) update {
                // Keep a new draft typed during streaming, even when the previous turn failed.
                if (it.draft.isEmpty()) it.copy(conversation = previous, draft = branch.messages.last().text)
                else it.copy(conversation = branch)
            }
        }
        update { it.copy(isStreaming = true, conversation = branch.withReply(reply)) }
        try {
            kotlinx.coroutines.coroutineScope {
                // A single writer samples the visible answer, never one disk write per token.
                // Keep it a child of the stream so cleanup cannot race a late checkpoint.
                val writer = if (recoverable) launch {
                    var savedLength = 0
                    kotlinx.coroutines.delay(750)
                    while (true) {
                        if (response.length > savedLength && response.length <= MAX_REPLY_LENGTH) {
                            val snapshot = reply.copy(text = response.toString())
                            InterruptedReply.capture(branch, snapshot)?.let { record ->
                                checkpointAttempted = true
                                recoveryOrNull {
                                    store.saveInterrupted(profile, session, record, live = true)
                                    savedLength = snapshot.text.length
                                }
                            }
                        }
                        kotlinx.coroutines.delay(2_000)
                    }
                } else null
                try {
                    val requestOptions = if (temporary) ChatExtensionSelection(temporary = true) else options
                    val stream = if (!requestOptions.isEmpty)
                        (gateway as? ChatExtensionsGateway ?: throw ApiException(null, "Chat options unavailable."))
                            .streamReply(profile.endpoint, session.token, model, branch.messages, requestOptions)
                    else gateway.streamReply(profile.endpoint, session.token, model, branch.messages)
                    val frames = com.maticcm.openwebuiclient.core.StreamFrames(this, kotlin.time.TimeSource.Monotonic) {
                        update { it.copy(conversation = branch.withReply(message())) }
                    }
                    try {
                        stream.collect { event ->
                            when (event) {
                                is ReplyEvent.Text -> response.append(event.delta)
                                is ReplyEvent.Reasoning -> if (reasoning.length < MAX_REASONING_LENGTH) {
                                    reasoning.append(event.delta.take(MAX_REASONING_LENGTH - reasoning.length))
                                } else Unit
                                is ReplyEvent.Sources -> citations.addAll(event.citations.take((MAX_CITATIONS - citations.size).coerceAtLeast(0)))
                            }
                            if (response.length > MAX_REPLY_LENGTH) throw ApiException(null, "This reply exceeds the client’s size limit.")
                            frames.changed()
                        }
                    } finally {
                        // Even a cancelled temporary turn needs its last accepted text.
                        frames.finish()
                    }
                } finally {
                    writer?.cancel()
                }
            }
            if (response.isEmpty()) throw ApiException(null, "The model returned an empty response.")
            update { it.copy(isStreaming = false) }
            if (temporary) return
            awaitingSave = true
            val final = gateway.saveConversation(
                profile.endpoint, session.token, branch.withReply(message()),
            )
            remember(final)
            clearCheckpoint()
            if (current.queuedTurns.isNotEmpty()) {
                val owner = kotlinx.coroutines.currentCoroutineContext()[Job]
                viewModelScope.launch {
                    owner?.join()
                    if (session !== account || work?.isCompleted == false || current.conversation !== final) return@launch
                    val ready = current.consumeQueue(reply.id)
                    if (ready !== current) {
                        update { ready }
                        send()
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            update { it.copy(isStreaming = false) }
            if (temporary) {
                restoreTemporaryTurn()
                stopRequested = false
                update { it.copy(notice = "Generation stopped.") }
                throw cancelled
            }
            if (stopRequested && (response.isNotEmpty() || reasoning.isNotEmpty() || citations.isNotEmpty())) {
                // The direct streaming API has no server-side message to restore. Persist the
                // displayed prefix once, after cancelling the response body. Never retry a
                // failed write because the server may have committed it already.
                withContext(NonCancellable) {
                    try {
                        val stopped = withTimeout(15_000) {
                            gateway.saveConversation(profile.endpoint, session.token, branch.withReply(message()))
                        }
                        remember(stopped)
                        clearCheckpoint()
                        update { it.copy(notice = "Generation stopped. The partial response was saved.") }
                    } catch (failure: Exception) {
                        cache.remove(branch.id)
                        reloadChatId = branch.id
                        update { it.copy(conversation = branch.withReply(message()).copy(unconfirmedReply = true),
                            staleConversation = true) }
                    }
                }
            } else {
                update { it.copy(conversation = previous, notice = "Generation stopped. The prompt is saved in history.") }
            }
            stopRequested = false
            throw cancelled
        } catch (error: Exception) {
            if (temporary) {
                restoreTemporaryTurn()
                throw error
            }
            val interrupted = !awaitingSave && (response.isNotEmpty() || reasoning.isNotEmpty())
            if ((awaitingSave || interrupted) && error is ApiException && error.status !in listOf(401, 403, 404)) {
                update { it.copy(isStreaming = false) }
                val retained = if (interrupted && recoverable) {
                    InterruptedReply.capture(branch, message())?.let { record ->
                        recoveryOrNull { store.saveInterrupted(profile, session, record) }
                    }
                } else null
                // A failed acknowledgement may still have committed. An interrupted stream
                // has no final write. In both cases reload by reading, never replay a turn.
                cache.remove(branch.id)
                reloadChatId = branch.id
                val recovery = when {
                    retained != null -> ReplyRecovery.LOCAL_COPY
                    interrupted -> ReplyRecovery.IN_MEMORY
                    else -> null
                }
                update { it.copy(conversation = branch.withReply(message()).copy(
                    unconfirmedReply = true, recovery = recovery), staleConversation = true) }
            } else {
                if (error is ApiException && error.status in listOf(401, 403, 404)) clearCheckpoint()
                update { it.copy(conversation = previous) }
                throw error
            }
        }
    }

    private fun remember(conversation: Conversation) {
        cache.put(conversation, android.os.SystemClock.elapsedRealtime())
        update { state ->
            val entry = ConversationSummary(conversation.id, conversation.title, conversation.pinned, conversation.archived,
                conversation.folderId, conversation.updatedAt)
            val prior = state.history.firstOrNull { it.id == conversation.id }
            val summary = entry.copy(generating = prior?.generating == true, pendingApproval = prior?.pendingApproval == true)
            state.withConversationSummary(summary).copy(conversation = conversation, staleConversation = false,
                serverRuns = if (state.conversation?.id == conversation.id) state.serverRuns else null)
        }
    }

    private fun ClientState.withConversationOrganization(entry: ConversationSummary): ClientState {
        val active = conversation
        val updated = if (active?.id == entry.id) active.copy(
            pinned = entry.pinned, archived = entry.archived, folderId = entry.folderId, updatedAt = entry.updatedAt,
        ) else active
        return withConversationSummary(entry).copy(conversation = updated)
    }

    private fun ClientState.withConversationSummary(entry: ConversationSummary): ClientState {
        val active = history.filterNot { it.id == entry.id }
        val archive = archivedHistory?.filterNot { it.id == entry.id }
        return copy(
            history = if (entry.archived) active else listOf(entry) + active,
            archivedHistory = if (entry.archived && archive != null) listOf(entry) + archive else archive,
        )
    }

    private fun Conversation.withReply(reply: ChatMessage) = copy(messages = messages + reply)

    private fun remove(id: String) {
        val profile = current.profiles.find { it.id == id } ?: return
        operate {
            val remaining = current.profiles.filterNot { it.id == id }
            val activeId = current.activeProfile?.id?.takeUnless { it == id }
            store.saveSession(profile, null)
            store.saveProfiles(remaining, activeId)
            if (activeId == null) clearAccount(Destination.SERVERS)
            if (id in current.reading.voiceByProfile) {
                val settings = current.reading.copy(voiceByProfile = current.reading.voiceByProfile - id)
                update { it.copy(reading = settings) }
                store.saveReading(settings)
            }
            update { it.copy(profiles = remaining, activeProfile = it.activeProfile?.takeUnless { active -> active.id == id }) }
        }
    }

    private fun signOut() {
        val profile = current.activeProfile ?: return
        val session = account
        operate {
            store.saveSession(profile, null)
            clearAccount(Destination.SIGN_IN)
            val remoteSignedOut = if (session == null) true else try {
                kotlinx.coroutines.withTimeoutOrNull(5_000) {
                    gateway.signOut(profile.endpoint, session.token)
                    true
                } == true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            refreshSignInCapabilities(profile)
            update { it.copy(notice = if (remoteSignedOut) "Signed out on this device. Server token revocation depends on server settings."
                else "Signed out on this device. Server sign-out could not be confirmed.") }
        }
    }

    private fun clearAccount(destination: Destination) {
        browserSessions?.release(account)
        account = null
        pendingUserSave = null
        pendingUserSaveEnvelope = null
        promptEditor.value = null
        pendingReads.values.toList().forEach { it.cancel() }
        pendingReads.clear()
        voiceTurns.discard()
        generation++
        cache.clear()
        reloadChatId = null
        draftsReady = false
        drafts.clear()
        val profileId = current.activeProfile?.id
        if (profileId != null) {
            val settings = current.reading.copy(voiceByProfile = current.reading.voiceByProfile - profileId)
            update { it.copy(reading = settings) }
            persistPreference { store.saveReading(settings) }
        }
        update {
            it.copy(accountName = null, pendingUserSave = false, alternateDrafts = emptyList(), sessionGeneration = generation, captureSessionId = null, unsavedVoice = null, models = emptyList(), selectedModel = null,
                history = emptyList(), archivedHistory = null, folders = emptyList(), foldersEnabled = false, conversation = null, staleConversation = false, serverRuns = null, draft = "",
                isTemporary = false, temporaryChatAllowed = false, temporaryChatEnforced = false, chatExportAllowed = false, chatSharingAllowed = false,
                extensionCatalog = null, extensions = ChatExtensionSelection(), extensionsLoading = false, extensionError = null,
                workspacePrompts = false, chatEditAllowed = false, chatDeleteMessageAllowed = false, chatDeleteResponseAllowed = false, chatImportAllowed = false, fileUploadAllowed = false, draftAttachments = emptyList(), attachmentProgress = null,
                attachmentError = null, destination = destination)
        }
    }

    private fun chatDestination(): Destination = when {
        current.activeProfile?.requiresHttpConsent() != false -> Destination.SERVERS
        account == null -> Destination.SIGN_IN
        else -> Destination.CHAT
    }

    private fun show(destination: Destination) {
        if (current.isBusy && current.destination in listOf(Destination.SERVERS, Destination.SIGN_IN)) return
        update { it.copy(destination = destination, notice = null) }
    }

    private fun authenticated(task: suspend (ServerProfile, Account) -> Unit) {
        val profile = current.activeProfile ?: return
        val session = account ?: return
        operate { task(profile, session) }
    }

    private fun operate(task: suspend () -> Unit) {
        if (work?.isCompleted == false) return
        work = viewModelScope.launch {
            update { it.copy(isBusy = true, notice = null) }
            try {
                task()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (factor: MfaRequired) {
                val profile = current.activeProfile
                val repository = mfaRepository()
                if (profile != null && account == null && current.destination == Destination.SIGN_IN && repository != null) {
                    pendingFactor.value = LoginFactor(profile, factor.challenge, repository)
                } else update { it.copy(notice = "Two-step verification requires HTTPS. Reconnect securely.") }
            } catch (error: Exception) {
                if (error is ApiException && error.status == 401 && account != null) {
                    val profile = current.activeProfile
                    clearAccount(Destination.SIGN_IN)
                    if (profile != null) runCatching { store.saveSession(profile, null) }
                    if (profile != null) refreshSignInCapabilities(profile)
                    update { it.copy(notice = it.notice ?: "Your session expired. Sign in again to continue.") }
                } else {
                    update { it.copy(notice = failure(error)) }
                }
            } finally {
                update { it.copy(isBusy = false, isSending = false, isStreaming = false, restoringSession = false) }
                if (current.unsavedVoice != null) {
                    val recovered = voiceTurns.recover(current)
                    publishUnsentVoice()
                    if (recovered && voiceTurns.pending > 0) drainVoice()
                }
            }
        }
    }

    private fun failure(error: Exception): String = when (error) {
        is ApiException, is IllegalArgumentException -> error.message ?: "Check the server settings and try again."
        is UnknownHostException -> "The server name could not be found. Check the address and your network."
        is SocketTimeoutException -> "The server did not respond in time. Try again."
        is SSLException -> "Could not verify the server’s HTTPS connection. Check its certificate."
        is ConnectException -> "Could not reach the server. Check your connection and server address."
        else -> "Could not complete the request. Check the connection and try again."
    }

    private fun identifier() = UUID.randomUUID().toString()
    private fun ServerProfile.requiresHttpConsent() = endpoint.baseUrl.startsWith("http://") && !endpoint.allowInsecure
    private fun unsentSnapshot(): List<UnsentText> = buildList {
        drafts.forEachRecoverableDraft(current) { id, editor ->
            add(UnsentText(id, editor.text, editor.files.map { PendingAttachment(it.id, it.name, it.contentType, it.processing) },
                editor.modelId))
        }
    }

    fun flushDrafts() {
        if (draftWrite?.isActive == true) queueDraftWrite(immediate = true)
    }

    private fun queueDraftWrite(immediate: Boolean = false) {
        val profile = current.activeProfile ?: return
        val owner = account ?: return
        if (!draftsReady || owner.captureSessionId == null) return
        draftRevision++
        if (!immediate && draftWrite?.isActive == true) return
        draftWrite?.cancel()
        val checkpoint = if (immediate && current.processingFile != null)
            kotlinx.coroutines.CompletableDeferred<Unit>() else null
        receiptCheckpoint = checkpoint
        draftWrite = viewModelScope.launch {
            // Save the first edit immediately. Continuous typing must not postpone every checkpoint.
            while (account === owner && draftsReady) {
                val revision = draftRevision
                val pending = if (current.pendingUserSave) pendingUserSave ?: break else null
                val expected = if (pending != null) pendingUserSaveEnvelope ?: break else null
                val editors = unsentSnapshot()
                val snapshot = if (pending == null) editors else editors.filterNot(pending.record()::owns)
                recoveryOrNull { store.saveUnsent(profile, owner, snapshot, expected) }
                checkpoint?.complete(Unit)
                kotlinx.coroutines.delay(300)
                if (revision == draftRevision) break
            }
        }.also { job ->
            if (checkpoint != null) job.invokeOnCompletion { checkpoint.complete(Unit) }
        }
    }

    private inline fun update(transform: (ClientState) -> ClientState) {
        val before = current
        mutableState.update { state ->
            val transformed = transform(state)
            val changed = if (state.sameEditor(transformed)) transformed else transformed.clearOptions()
            val next = if (changed.sessionGeneration != state.sessionGeneration) changed.copy(queuedTurns = emptyList())
                else changed
            if (next.recordingUploadFailed && (next.attachmentError == null || recordingRetry?.matches(next) != true))
                next.copy(recordingUploadFailed = false, attachmentError = null)
            else if (next.processingErrorId != null && (next.attachmentError == null ||
                    next.draftAttachments.none { it.processing && it.id == next.processingErrorId } ||
                    (next.processingErrorId == state.processingErrorId && next.attachmentError != state.attachmentError)))
                next.copy(processingErrorId = null)
            else next
        }
        if (!before.sameEditor(current)) catalogJob?.cancel()
        if (!current.recordingUploadFailed) {
            recordingRetry?.dispose()
            recordingRetry = null
        }
        if (before.isTemporary && current.isTemporary) return
        drafts.saved(current.conversation)
        if (before.draft != current.draft || before.draftAttachments != current.draftAttachments ||
            before.conversation?.id != current.conversation?.id || before.alternateDrafts != current.alternateDrafts ||
            (before.selectedModel?.id != current.selectedModel?.id && (current.conversation != null ||
                current.draft.isNotEmpty() || current.draftAttachments.isNotEmpty())) ||
            before.conversation?.modelId != current.conversation?.modelId ||
            before.pendingUserSave != current.pendingUserSave) {
            queueDraftWrite(immediate = before.draftAttachments != current.draftAttachments ||
                (before.draft.isNotEmpty() && current.draft.isEmpty()))
        }
    }

    private companion object {
        const val MAX_REPLY_LENGTH = 2_000_000
        const val MAX_REASONING_LENGTH = 120_000
        const val MAX_CITATIONS = 40
    }
}
