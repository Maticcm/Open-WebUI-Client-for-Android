package com.maticcm.openwebuiclient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maticcm.openwebuiclient.core.Account
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ChatMessage
import com.maticcm.openwebuiclient.core.Citation
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.Conversation
import com.maticcm.openwebuiclient.core.ConversationSummary
import com.maticcm.openwebuiclient.core.Destination
import com.maticcm.openwebuiclient.core.OpenWebUiGateway
import com.maticcm.openwebuiclient.core.ReplyEvent
import com.maticcm.openwebuiclient.core.Role
import com.maticcm.openwebuiclient.core.ServerProfile
import com.maticcm.openwebuiclient.core.replyBranch
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.local.ServerAddress
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class ClientViewModel(
    private val gateway: OpenWebUiGateway,
    private val store: ClientStore,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ClientState(isBusy = true))
    val state = mutableState.asStateFlow()
    private val current get() = state.value
    private var account: Account? = null
    private var work: Job? = null

    init {
        operate {
            val saved = store.load()
            val active = saved.profiles.find { it.id == saved.activeId }
            mutableState.update { it.copy(profiles = saved.profiles, appearance = saved.appearance, reading = saved.reading) }
            if (active != null) activate(active)
        }
    }

    fun acceptSharedText(text: String) {
        val shared = text.take(12_000).trim()
        if (shared.isNotEmpty()) {
            update { it.copy(draft = listOf(it.draft, shared).filter(String::isNotBlank).joinToString("\n\n").take(12_000)) }
        }
    }

    fun dispatch(action: ClientAction) {
        when (action) {
            ClientAction.NewChat -> if (!current.isBusy) update {
                it.copy(conversation = null, draft = "", notice = null,
                    selectedModel = it.models.find { model -> model.id == it.activeProfile?.defaultModelId } ?: it.selectedModel)
            }
            ClientAction.Send -> send()
            ClientAction.Stop -> if (current.isStreaming) work?.cancel()
            ClientAction.Regenerate -> regenerate()
            ClientAction.OpenServers -> show(Destination.SERVERS)
            ClientAction.OpenSettings -> show(Destination.SETTINGS)
            ClientAction.OpenTypography -> show(Destination.TYPOGRAPHY)
            ClientAction.OpenFontLicenses -> show(Destination.FONT_LICENSES)
            ClientAction.OpenChat -> show(chatDestination())
            ClientAction.Refresh -> refresh()
            ClientAction.SignOut -> signOut()
            ClientAction.DismissNotice -> update { it.copy(notice = null) }
            is ClientAction.Draft -> update { it.copy(draft = action.text.take(12_000)) }
            is ClientAction.SelectModel -> if (!current.isBusy) {
                current.models.find { it.id == action.id }?.let { model ->
                    update { it.copy(selectedModel = model) }
                }
            }
            is ClientAction.SetDefaultModel -> setDefaultModel(action.id)
            is ClientAction.OpenConversation -> open(action.id)
            is ClientAction.DeleteConversation -> delete(action.id)
            is ClientAction.RenameConversation -> rename(action.id, action.title)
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
            is ClientAction.SignIn -> signIn(action)
            is ClientAction.SetAppearance -> {
                update { it.copy(appearance = action.appearance) }
                persistPreference { store.saveAppearance(action.appearance) }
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
        val version = gateway.probe(endpoint)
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
        val switchingServers = current.activeProfile?.id?.let { it != profile.id } == true
        account = null
        update {
            it.copy(
                activeProfile = profile, accountName = null, models = emptyList(),
                selectedModel = null, history = emptyList(), conversation = null,
                draft = if (switchingServers) "" else it.draft,
                destination = Destination.SIGN_IN,
            )
        }
        if (profile.requiresHttpConsent()) {
            update { it.copy(destination = Destination.SERVERS, notice = "Confirm HTTP access for this saved server or connect using HTTPS.") }
            return
        }
        val restored = store.loadSession(profile) ?: return
        account = restored
        update { it.copy(accountName = restored.displayName, destination = Destination.CHAT) }
        loadCatalog(profile, restored)
    }

    private fun signIn(action: ClientAction.SignIn) {
        val profile = current.activeProfile ?: return
        if (profile.requiresHttpConsent()) return
        operate {
            val signedIn = gateway.signIn(profile.endpoint, action.email.trim(), action.password)
            store.saveSession(profile, signedIn)
            account = signedIn
            update { it.copy(accountName = signedIn.displayName, destination = Destination.CHAT) }
            loadCatalog(profile, signedIn)
        }
    }

    private suspend fun loadCatalog(profile: ServerProfile, session: Account) {
        val models = gateway.getModels(profile.endpoint, session.token)
        update {
            val preferred = it.selectedModel?.id ?: profile.defaultModelId
            it.copy(models = models, selectedModel = models.find { model -> model.id == preferred } ?: models.firstOrNull())
        }
        val history = gateway.getHistory(profile.endpoint, session.token)
        update { it.copy(history = history) }
    }

    private fun refresh() = authenticated { profile, session -> loadCatalog(profile, session) }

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

    private fun open(id: String) = authenticated { profile, session ->
        val conversation = gateway.loadConversation(profile.endpoint, session.token, id)
        update {
            it.copy(
                conversation = conversation,
                selectedModel = it.models.find { model -> model.id == conversation.modelId } ?: it.selectedModel,
                destination = Destination.CHAT,
                draft = "",
            )
        }
    }

    private fun delete(id: String) = authenticated { profile, session ->
        gateway.deleteConversation(profile.endpoint, session.token, id)
        update {
            it.copy(history = it.history.filterNot { entry -> entry.id == id },
                conversation = it.conversation?.takeUnless { chat -> chat.id == id })
        }
    }

    private fun rename(id: String, title: String) = authenticated { profile, session ->
        val name = title.trim().take(100)
        if (name.isEmpty()) return@authenticated
        val chat = gateway.loadConversation(profile.endpoint, session.token, id)
        val renamed = gateway.saveConversation(profile.endpoint, session.token, chat.copy(title = name))
        update {
            it.copy(
                history = it.history.map { entry -> if (entry.id == id) entry.copy(title = renamed.title) else entry },
                conversation = if (it.conversation?.id == id) renamed else it.conversation,
            )
        }
    }

    private fun send() {
        val prompt = current.draft.trim()
        val model = current.selectedModel ?: return
        val previous = current.conversation
        if (prompt.isEmpty()) return
        authenticated { profile, session ->
            val turns = previous?.messages.orEmpty()
            val user = ChatMessage(identifier(), Role.USER, prompt)
            val requested = Conversation(
                id = previous?.id.orEmpty(),
                title = previous?.title ?: prompt.lineSequence().first().take(64),
                messages = turns + user,
                modelId = model.id,
            )
            val saved = gateway.saveConversation(profile.endpoint, session.token, requested).copy(modelId = model.id)
            remember(saved)
            update { it.copy(draft = it.draft.takeUnless { draft -> draft.trim() == prompt }.orEmpty()) }
            generate(profile, session, saved, saved)
        }
    }

    private fun regenerate() {
        val chat = current.conversation ?: return
        val model = current.selectedModel ?: return
        val branch = chat.replyBranch(model.id) ?: return
        authenticated { profile, session -> generate(profile, session, branch, chat) }
    }

    private suspend fun generate(profile: ServerProfile, session: Account, branch: Conversation, previous: Conversation) {
        val model = requireNotNull(branch.modelId)
        val reply = ChatMessage(identifier(), Role.ASSISTANT, "")
        val response = StringBuilder()
        val reasoning = StringBuilder()
        val citations = linkedSetOf<Citation>()
        fun message() = reply.copy(text = response.toString(), reasoning = reasoning.toString(), citations = citations.toList())
        update { it.copy(isStreaming = true, conversation = branch.withReply(reply)) }
        try {
            gateway.streamReply(profile.endpoint, session.token, model, branch.messages).collect { event ->
                when (event) {
                    is ReplyEvent.Text -> response.append(event.delta)
                    is ReplyEvent.Reasoning -> if (reasoning.length < MAX_REASONING_LENGTH) {
                        reasoning.append(event.delta.take(MAX_REASONING_LENGTH - reasoning.length))
                    } else Unit
                    is ReplyEvent.Sources -> citations.addAll(event.citations.take((MAX_CITATIONS - citations.size).coerceAtLeast(0)))
                }
                if (response.length > MAX_REPLY_LENGTH) throw ApiException(null, "This reply exceeds the client’s size limit.")
                update { it.copy(conversation = branch.withReply(message())) }
            }
            if (response.isEmpty()) throw ApiException(null, "The model returned an empty response.")
            update { it.copy(isStreaming = false) }
            val final = gateway.saveConversation(
                profile.endpoint, session.token, branch.withReply(message()),
            )
            remember(final)
        } catch (cancelled: CancellationException) {
            update { it.copy(conversation = previous, notice = "Generation stopped. The prompt is saved in history.") }
            throw cancelled
        } catch (error: Exception) {
            update { it.copy(conversation = previous) }
            throw error
        }
    }

    private fun remember(conversation: Conversation) = update {
        val entry = ConversationSummary(conversation.id, conversation.title)
        it.copy(conversation = conversation, history = listOf(entry) + it.history.filterNot { item -> item.id == entry.id })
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
            update { it.copy(profiles = remaining, activeProfile = it.activeProfile?.takeUnless { active -> active.id == id }) }
        }
    }

    private fun signOut() {
        val profile = current.activeProfile ?: return
        operate {
            store.saveSession(profile, null)
            clearAccount(Destination.SIGN_IN)
        }
    }

    private fun clearAccount(destination: Destination) {
        account = null
        update {
            it.copy(accountName = null, models = emptyList(), selectedModel = null,
                history = emptyList(), conversation = null, draft = "", destination = destination)
        }
    }

    private fun chatDestination(): Destination = when {
        current.activeProfile?.requiresHttpConsent() != false -> Destination.SERVERS
        account == null -> Destination.SIGN_IN
        else -> Destination.CHAT
    }

    private fun show(destination: Destination) {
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
            } catch (error: Exception) {
                if (error is ApiException && error.status == 401 && account != null) {
                    val profile = current.activeProfile
                    clearAccount(Destination.SIGN_IN)
                    if (profile != null) runCatching { store.saveSession(profile, null) }
                    update { it.copy(notice = "Your session expired. Sign in again to continue.") }
                } else {
                    update { it.copy(notice = failure(error)) }
                }
            } finally {
                update { it.copy(isBusy = false, isStreaming = false) }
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
    private inline fun update(transform: (ClientState) -> ClientState) = mutableState.update(transform)

    private companion object {
        const val MAX_REPLY_LENGTH = 2_000_000
        const val MAX_REASONING_LENGTH = 120_000
        const val MAX_CITATIONS = 40
    }
}
