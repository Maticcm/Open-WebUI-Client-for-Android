package com.maticcm.openwebuiclient

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.Role
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Only the disposable lab account. No existing draft is edited or submitted. */
class TemporaryChatLabTest {
    @Test
    fun twoTurnsAndStopStayOutsideHistoryAndDraftRecovery() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking(Dispatchers.Main) {
            val profiles = store.load()
            val profile = profiles.profiles.single { it.id == profiles.activeId }
            val server = profile.endpoint
            check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(profile))
            val api = OpenWebUiApi()
            val model = ClientViewModel(api, store)
            val state = model.state
            withTimeout(120_000) {
                val ready = state.first { !it.isBusy }
                check(ready.temporaryChatAllowed && !ready.temporaryChatEnforced)
                check(!ready.pendingUserSave && ready.conversation == null &&
                    ready.draftAttachments.isEmpty() && ready.alternateDrafts.isEmpty())
                val before = api.getHistory(server, session.token).map { it.id }.toSet()
                val welcome = ready.draft.ifEmpty { "Return to this unsent draft" }
                val local = "Do not retain this temporary draft"
                if (ready.draft.isEmpty()) model.dispatch(ClientAction.Draft(welcome))
                try {
                    model.dispatch(ClientAction.NewTemporaryChat)
                    val temp = state.value
                    check(temp.isTemporary && !temp.canAttachFiles && temp.draft.isEmpty())
                    val id = checkNotNull(temp.conversation).id
                    val selected = args.getString("temporaryModel") ?: "fixture-model"
                    model.dispatch(ClientAction.SelectModel(selected))
                    check(state.value.selectedModel?.id == selected)
                    repeat(2) { index ->
                        model.dispatch(ClientAction.Draft("Show the reading demo"))
                        model.dispatch(ClientAction.Send)
                        val done = state.first { !it.isBusy }
                        check(done.isTemporary && !done.pendingUserSave && !done.isStreaming && done.draft.isEmpty())
                        val chat = checkNotNull(done.conversation)
                        check(chat.id == id && chat.messages.size == (index + 1) * 2)
                        check(chat.messages.last().role == Role.ASSISTANT && chat.messages.last().text.isNotBlank())
                    }
                    model.dispatch(ClientAction.Draft("Show the reading demo"))
                    model.dispatch(ClientAction.Send)
                    state.first { it.isStreaming && it.conversation?.messages?.lastOrNull()?.text?.isNotEmpty() == true }
                    model.dispatch(ClientAction.Stop)
                    val stopped = state.first { !it.isBusy }
                    check(stopped.notice == "Generation stopped." && stopped.conversation?.messages?.size == 6)
                    model.dispatch(ClientAction.Draft(local))
                    model.flushDrafts()
                    while (store.loadUnsent(profile, session).none { it.chatId == null && it.text == welcome }) delay(50)
                    check(store.loadUnsent(profile, session).none { it.chatId == id || it.text == local })
                    check(store.loadPendingUserSave(profile, session) == null)
                    check(store.interrupted(profile, session, id) { false } == null)
                    check(api.getHistory(server, session.token).map { it.id }.toSet() == before)
                    model.dispatch(ClientAction.NewChat)
                    check(!state.value.isTemporary && state.value.conversation == null && state.value.draft == welcome)
                } finally {
                    if (state.value.isStreaming) model.dispatch(ClientAction.Stop)
                    state.first { !it.isBusy }
                    if (state.value.isTemporary) model.dispatch(ClientAction.NewChat)
                    if (ready.draft.isEmpty() && state.value.draft == welcome) {
                        model.dispatch(ClientAction.Draft(""))
                        model.flushDrafts()
                        while (store.loadUnsent(profile, session).any { it.text == welcome }) delay(50)
                    }
                }
            }
        }
    }
}
