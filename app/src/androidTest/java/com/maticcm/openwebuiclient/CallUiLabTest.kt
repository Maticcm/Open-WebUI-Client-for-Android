package com.maticcm.openwebuiclient

import android.os.ParcelFileDescriptor
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.audio.VoiceController
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import com.maticcm.openwebuiclient.ui.LocalVoice
import com.maticcm.openwebuiclient.ui.OpenWebUiApp
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** The only audio source is the lab's synthetic 16 kHz PCM phrase. */
class CallUiLabTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun standardTurn() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("callUi") == "true")
        val runner = InstrumentationRegistry.getInstrumentation()
        val context = runner.targetContext
        val light = InstrumentationRegistry.getArguments().getString("callTheme") == "light"
        compose.runOnUiThread {
            val bars = androidx.activity.SystemBarStyle.auto(0, 0) { !light }
            compose.activity.enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            compose.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        val wav = ParcelFileDescriptor.AutoCloseInputStream(
            runner.uiAutomation.executeShellCommand("cat /data/local/tmp/test16.wav")
        ).use { it.readBytes() }
        val start = (0 until wav.size - 8).first { String(wav, it, 4, Charsets.US_ASCII) == "data" } + 8
        val store = ClientStore(context)
        val snapshot = runBlocking { store.load() }
        val profile = snapshot.profiles.first { it.id == snapshot.activeId }
        val server = profile.endpoint
        check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        val session = runBlocking { checkNotNull(store.loadSession(profile)) }
        val api = OpenWebUiApi()
        fun uuid() = UUID.randomUUID().toString()
        val seed = Conversation("", "Voice lab", listOf(
            ChatMessage(uuid(), Role.USER, "How do I get to the park?"),
            ChatMessage(uuid(), Role.ASSISTANT, "Take the path by the river. ".repeat(8), modelId = "fixture-model")
        ), modelId = "fixture-model")
        val id = runBlocking { api.saveConversation(server, session.token, seed).id }
        lateinit var voice: VoiceController
        lateinit var model: ClientViewModel
        val phrases = Channel<Unit>(1)
        var delivered = CompletableDeferred<Unit>()
        val holdResult = CompletableDeferred<Unit>()
        val resultReady = CompletableDeferred<Unit>()
        val returned = CompletableDeferred<Unit>()
        var intercept = false
        var sendAttempts = 0
        fun wait(label: String, condition: () -> Boolean) {
            val until = android.os.SystemClock.elapsedRealtime() + 60_000
            while (!compose.runOnUiThread(condition)) {
                check(voice.error == null && android.os.SystemClock.elapsedRealtime() < until) {
                    "$label failed, audio error = ${voice.error}, busy = ${model.state.value.isBusy}"
                }
                compose.mainClock.advanceTimeByFrame()
                Thread.sleep(60)
            }
        }
        fun tap(label: String) {
            compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodesWithContentDescription(label).onLast().performClick()
        }
        fun capture(label: String) {
            compose.waitForIdle()
            Thread.sleep(300)
            val image = runner.uiAutomation.takeScreenshot()
            try {
                File(context.cacheDir, if (light) "voice-light-$label.png" else "voice-$label.png").outputStream().use {
                    check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally { image.recycle() }
        }
        try {
            compose.runOnUiThread { model = ClientViewModel(api, store) }
            compose.waitUntil(30_000) { !model.state.value.isBusy && model.state.value.models.isNotEmpty() }
            compose.runOnUiThread { model.dispatch(ClientAction.OpenConversation(id)) }
            compose.waitUntil(30_000) { !model.state.value.isBusy && model.state.value.conversation?.id == id }
            check(model.state.value.selectedModel?.id == "fixture-model")
            compose.runOnUiThread {
                val real = checkNotNull(model.voiceService())
                val delayed = object : VoiceService by real {
                    override suspend fun transcribe(wav: ByteArray, language: String): String {
                        val transcript = real.transcribe(wav, language)
                        if (intercept) {
                            check(transcript.contains("blue bicycle", true))
                            resultReady.complete(Unit)
                            // Simulate a provider returning even after cancellation.
                            withContext(NonCancellable) { holdResult.await() }
                            returned.complete(Unit)
                        }
                        return transcript
                    }
                }
                voice = VoiceController(context, delayed, {
                    val current = model.state.value
                    if (!intercept) current else current.copy(reading = current.reading.copy(
                        voiceByProfile = mapOf(profile.id to VoicePreferences(autoSend = true))))
                }, { action ->
                    if (intercept && action == ClientAction.Send) sendAttempts++ else model.dispatch(action)
                }, model::saveVoiceTurn) {
                    flow {
                        for (phrase in phrases) {
                            for (i in start..wav.size - 640 step 640) {
                                emit(wav.copyOfRange(i, i + 640))
                                delay(20)
                            }
                            repeat(105) { emit(ByteArray(640)); delay(20) }
                            delivered.complete(Unit)
                        }
                    }
                }
                voice.configure()
            }
            try {
                compose.setContent {
                    val state by model.state.collectAsState()
                    LaunchedEffect(state) { voice.observe(state) }
                    CompositionLocalProvider(LocalVoice provides voice) {
                        OpenWebUiApp(state.copy(appearance = if (light) Appearance.LIGHT else Appearance.DARK), model::dispatch)
                    }
                }
                wait("config") { voice.config != null }
                check(!voice.options.autoSend && !voice.realtime)
                tap("Read aloud")
                wait("read") { voice.audio.isPlaying }
                tap("Pause")
                wait("pause") { !voice.audio.isPlaying }
                capture("paused")
                tap("Resume")
                wait("resume") { voice.audio.isPlaying }
                tap("Stop reading")
                wait("stop") { voice.speakingId == null }
                val editor = compose.onNode(hasContentDescription("Message") and hasSetTextAction())
                editor.performTextReplacement("Keep this")
                tap("Dictate")
                check(phrases.trySend(Unit).isSuccess)
                wait("wave") { voice.levels.any { it > .01f } }
                capture("wave")
                wait("input") { delivered.isCompleted }
                tap("Confirm recording")
                wait("transcript") { model.state.value.draft.contains("blue bicycle", true) }
                check(model.state.value.draft.startsWith("Keep this"))
                editor.performTextReplacement(model.state.value.draft.replace("blue bicycle", "red bicycle", true))
                wait("edit") { model.state.value.draft.contains("red bicycle") }
                capture("draft")
                editor.performTextReplacement("")
                tap("Start voice call")
                wait("call") { voice.call && voice.recording }
                tap("Mute")
                wait("mute") { voice.muted }
                capture("muted")
                tap("Unmute")
                wait("unmute") { !voice.muted }
                capture("ready")
                check(phrases.trySend(Unit).isSuccess)
                wait("listening") { voice.levels.any { it > .01f } }
                capture("listening")
                wait("reply") { voice.audio.isPlaying && voice.liveText.isNotBlank() }
                tap("Pause")
                capture("call")
                tap("Resume")
                wait("resumed") { voice.audio.isPlaying }
                tap("Stop reading")
                wait("saved") { !model.state.value.isBusy && model.state.value.conversation?.messages?.size == 4 }
                check(voice.liveText == model.state.value.conversation?.messages?.last()?.text)
                check(voice.recording && !voice.muted && voice.speakingId == null)
                check(phrases.trySend(Unit).isSuccess)
                wait("next hands-free answer") {
                    voice.audio.isPlaying && model.state.value.conversation?.messages?.size == 6
                }
                tap("Stop reading")
                wait("second save") { !model.state.value.isBusy }
                tap("Transcript")
                compose.onAllNodesWithText("blue bicycle", substring = true, ignoreCase = true).assertCountEquals(2)
                capture("transcript")
                androidx.test.espresso.Espresso.pressBack()
                tap("End call")
                wait("ended") { !voice.call && !voice.recording }
                val saved = runBlocking { api.loadConversation(server, session.token, id) }
                check(saved.messages.size == 6 && listOf(2, 4).all { saved.messages[it].text.contains("blue bicycle", true) })
                check(saved.messages.distinctBy { it.id }.size == 6)
                check(saved.messages.last().let { it.role == Role.ASSISTANT && it.text.isNotBlank() })
                val other = runBlocking {
                    api.saveConversation(server, session.token, Conversation("", "Second voice lab",
                        listOf(ChatMessage(uuid(), Role.USER, "Second chat")), modelId = "fixture-model"))
                }
                try {
                    compose.runOnUiThread {
                        intercept = true
                        delivered = CompletableDeferred()
                        check(voice.options.autoSend)
                    }
                    tap("Dictate")
                    check(phrases.trySend(Unit).isSuccess)
                    wait("second recording") { delivered.isCompleted }
                    tap("Confirm recording")
                    wait("held transcription") { resultReady.isCompleted }
                    compose.runOnUiThread { model.dispatch(ClientAction.OpenConversation(other.id)) }
                    wait("other chat") { model.state.value.conversation?.id == other.id && !voice.transcribing }
                    editor.performTextReplacement("Other draft")
                    holdResult.complete(Unit)
                    wait("provider returned") { returned.isCompleted }
                    compose.waitForIdle()
                    check(sendAttempts == 0 && model.state.value.draft == "Other draft")
                    check(runBlocking { api.loadConversation(server, session.token, other.id) }.messages.size == 1)
                    check(runBlocking { api.loadConversation(server, session.token, id) }.messages.size == 6)
                    editor.performTextReplacement("")
                } finally {
                    holdResult.complete(Unit)
                    runBlocking { api.deleteConversation(server, session.token, other.id) }
                }
            } finally {
                compose.runOnUiThread { voice.dispose() }
            }
        } finally {
            runBlocking { api.deleteConversation(server, session.token, id) }
        }
    }
}
