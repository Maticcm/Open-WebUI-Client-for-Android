package com.maticcm.openwebuiclient.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.audio.VoiceController
import com.maticcm.openwebuiclient.core.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Opt-in emulator test: Android captures audio; only the delayed server response is simulated. */
class VoiceToolbarCaptureTest {
    @get:Rule val compose = createComposeRule()

    @Test fun attachingSpeechKeepsTheDraftWithoutSendingOrDictating() {
        assumeTrue(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val state = ClientState(destination = Destination.CHAT, selectedModel = ChatModel("test", "Test"),
            fileUploadAllowed = true, captureSessionId = "session", draft = "Keep this",
            activeProfile = ServerProfile("server", "Server", ServerEndpoint("https://example.test")),
            conversation = Conversation("chat", "Title", emptyList()))
        val actions = mutableListOf<ClientAction>()
        val service = object : VoiceService {
            override suspend fun configuration() = VoiceConfig(true, true, true, false, emptyMap(),
                "punctuation", null, VoicePreferences(autoSend = true))
            override suspend fun transcribe(wav: ByteArray, language: String) = error("Unexpected transcription")
            override suspend fun synthesize(input: String, voice: String) = error("Unexpected playback")
            override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit) =
                error("Unexpected call")
        }
        lateinit var voice: VoiceController
        val frame = ByteArray(640) { it.toByte() }
        compose.runOnUiThread {
            voice = VoiceController(context, service, { state }, { actions.add(it) }, { _, _, _ -> error("Unexpected save") }) {
                flow { emit(frame); awaitCancellation() }
            }
            voice.configure()
            voice.begin(false)
        }
        try {
            compose.setContent {
                MaterialTheme {
                    androidx.compose.runtime.CompositionLocalProvider(LocalVoice provides voice) {
                        Row { VoiceToolbar(empty = false, enabled = true, attachments = {}, models = {}, send = {}) }
                    }
                }
            }
            compose.onNodeWithContentDescription("Recording options").performClick()
            compose.onNodeWithText("Attach recording").performClick()
            val action = compose.runOnIdle {
                check(!voice.recording && !voice.transcribing)
                actions.single() as ClientAction.AttachFiles
            }
            check(action.profileId == "server" && action.captureChatId == "chat" && action.captureSessionId == "session")
            val source = action.sources.single()
            val data = runBlocking { source.read() }
            source.dispose()
            check(data.contentType == "audio/wav" && data.bytes.contentEquals(waveFile(listOf(frame))))
        } finally {
            compose.runOnUiThread { voice.dispose() }
        }
    }

    @Test fun editorChangesDuringRealMicrophoneCaptureRequireReview() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("voiceCaptureLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val initial = ClientState(destination = Destination.CHAT, selectedModel = ChatModel("test", "Test"), fileUploadAllowed = true)
        var state = initial
        var automatic = false
        var response = CompletableDeferred<String>()
        var entered = false
        var receivedBytes = 0
        val actions = mutableListOf<ClientAction>()
        val service = object : VoiceService {
            override suspend fun configuration() = VoiceConfig(true, true, true, false, emptyMap(), "punctuation", null, VoicePreferences())
            override suspend fun transcribe(wav: ByteArray, language: String): String {
                receivedBytes = wav.size
                entered = true
                return response.await()
            }
            override suspend fun synthesize(input: String, voice: String) = error("Unexpected playback")
            override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit) = error("Unexpected bridge")
        }
        lateinit var voice: VoiceController
        compose.runOnUiThread {
            voice = VoiceController(context, service, { state }, { action ->
                actions.add(action)
                if (action is ClientAction.Draft) state = state.copy(draft = action.text)
            }, { _, _, _ -> error("Unexpected save") })
            voice.configure()
        }
        compose.setContent {
            MaterialTheme {
                androidx.compose.runtime.CompositionLocalProvider(LocalVoice provides voice) {
                    Row { VoiceToolbar(empty = true, enabled = true, attachments = {}, models = {}, send = {}) }
                }
            }
        }
        try {
            compose.waitUntil(5_000) { voice.config != null }
            for (autoSend in listOf(false, true)) {
                automatic = autoSend
                for (change in listOf("unchanged", "draft", "attachment", "chat")) {
                    compose.runOnIdle {
                        state = initial.copy(reading = initial.reading.copy(voiceByProfile = emptyMap()))
                        // Configuration defaults carry the switch when no server profile exists.
                        actions.clear()
                        response = CompletableDeferred()
                        entered = false
                        receivedBytes = 0
                    }
                    // Set the preference through a synthetic profile, as the real screen does.
                    compose.runOnIdle {
                        val profile = ServerProfile("fixture", "Fixture", ServerEndpoint("https://example.test"))
                        state = state.copy(activeProfile = profile, reading = state.reading.copy(
                            voiceByProfile = mapOf(profile.id to VoicePreferences(autoSend = automatic))))
                    }
                    compose.onNodeWithContentDescription("Dictate").performClick()
                    compose.waitUntil(5_000) { voice.recording }
                    // Allow Android's AudioRecord to deliver real PCM frames before confirming.
                    Thread.sleep(500)
                    compose.onNodeWithContentDescription("Confirm recording").performClick()
                    compose.waitUntil(5_000) { entered }
                    check(receivedBytes > 44) { "No captured PCM reached the transcription service." }
                    compose.runOnIdle {
                        state = when (change) {
                            "draft" -> state.copy(draft = "Shared")
                            "attachment" -> state.copy(draftAttachments = listOf(ChatAttachment("file", "notes.txt", "text/plain")))
                            "chat" -> state.copy(conversation = Conversation("other", "Other", emptyList()))
                            else -> state
                        }
                        response.complete("Hello")
                    }
                    compose.waitUntil(5_000) { !voice.transcribing }
                    compose.runOnIdle {
                        val expected = when (change) {
                            "chat" -> emptyList()
                            "draft" -> listOf(ClientAction.Draft("Shared Hello"))
                            else -> listOf(ClientAction.Draft("Hello")) +
                                if (change == "unchanged" && autoSend) listOf(ClientAction.Send) else emptyList()
                        }
                        check(actions == expected) { "Unexpected actions for $change with auto-send=$autoSend: $actions" }
                    }
                }
            }
        } finally {
            compose.runOnUiThread { voice.dispose() }
        }
    }
}
