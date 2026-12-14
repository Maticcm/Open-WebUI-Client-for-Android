package com.maticcm.openwebuiclient

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Test

class ChatOptionsLabTest {
    @Test
    fun serverOptionsAndPersonalMemory() {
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
                val repo = checkNotNull(model.memoryRepository())
                check(repo.available())
                val marker = "Mobile memory lab " + java.util.UUID.randomUUID()
                val item = repo.add(marker)
                try {
                    check(repo.list().contains(item))
                    val updated = repo.edit(item, "$marker revised")
                    check(updated.content == "$marker revised" && updated in repo.list())
                } finally {
                    repo.list().singleOrNull { it.id == item.id && it.content.startsWith(marker) }?.let { repo.delete(it) }
                }
                check(repo.list().none { it.id == item.id })
                check(ready.selectedModel?.id == "fixture-model")
                model.dispatch(ClientAction.LoadChatExtensions)
                val catalog = checkNotNull(state.first { !it.extensionsLoading }.extensionCatalog)
                check(catalog.allowParameters)
                val collections = args.getString("collectionId")?.let { id ->
                    check(catalog.knowledge.any { it.id == id })
                    setOf(id)
                }.orEmpty()
                val selection = ChatExtensionSelection(knowledgeIds = collections,
                    parameters = GenerationParameters(0.25, 0.9, 128, 42))
                model.dispatch(ClientAction.SelectChatExtensions(selection))
                check(state.value.extensions == selection)
                val answer = StringBuilder()
                api.streamReply(server, session.token, "fixture-model",
                    listOf(ChatMessage("sample", Role.USER, "What is the marker in the field notebook?")), selection).collect {
                    if (it is ReplyEvent.Text) answer.append(it.delta)
                }
                check(answer.isNotBlank())
                if (collections.isNotEmpty()) check("marmalade-orbit-624" in answer) {
                    "The model did not receive the marker from the test collection"
                }
                model.dispatch(ClientAction.NewTemporaryChat)
                check(state.value.isTemporary && state.value.extensions.isEmpty && state.value.extensionCatalog == null)
                model.dispatch(ClientAction.NewChat)
                check(state.value.draft == ready.draft)
            }
        }
    }
}
