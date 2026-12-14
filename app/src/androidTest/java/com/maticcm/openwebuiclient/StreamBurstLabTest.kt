package com.maticcm.openwebuiclient

import android.os.Debug
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Measures the real Android state writer, excluding network, composition and disk latency. */
class StreamBurstLabTest {
    @Test fun boundedSnapshotsAndExactTail() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("streamBurst") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ClientStore(context)
        val api = OpenWebUiApi()
        val chunk = "Kotlin! "
        val count = 2_000
        val answer = chunk.repeat(count)
        val results = mutableListOf<String>()
        lateinit var model: ClientViewModel
        val gateway = object : OpenWebUiGateway by api, ChatExtensionsGateway by api {
            override fun streamReply(server: ServerEndpoint, token: String, modelId: String,
                messages: List<ChatMessage>, extensions: ChatExtensionSelection) = flow {
                check(extensions.temporary)
                val delta = ReplyEvent.Text(chunk)
                var changes = 0
                var observed = 0
                val start = Debug.threadCpuTimeNanos()
                repeat(count) { index ->
                    emit(delta)
                    val size = model.state.value.conversation!!.messages.last().text.length
                    if (index == 0) check(size == chunk.length)
                    if (size != observed) {
                        changes++
                        observed = size
                    }
                }
                val elapsed = Debug.threadCpuTimeNanos() - start
                results += "$count,$changes,$elapsed"
            }
        }
        runBlocking(Dispatchers.Main) {
            val saved = store.load()
            check(saved.profiles.single { it.id == saved.activeId }.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            model = ClientViewModel(gateway, store)
            withTimeout(30_000) { model.state.first { !it.isBusy && it.models.isNotEmpty() } }
            repeat(12) {
                model.dispatch(ClientAction.NewTemporaryChat)
                check(model.state.value.isTemporary)
                model.dispatch(ClientAction.Draft("Local burst"))
                model.dispatch(ClientAction.Send)
                val done = withTimeout(15_000) { model.state.first { !it.isBusy } }
                check(done.conversation?.messages?.lastOrNull()?.text == answer)
                model.dispatch(ClientAction.NewChat)
            }
        }
        check(results.size == 12)
        File(context.cacheDir, "stream-burst.csv").writeText(
            "events,inline_changes,producer_cpu_ns\n" + results.drop(2).joinToString("\n") + "\n")
    }
}
