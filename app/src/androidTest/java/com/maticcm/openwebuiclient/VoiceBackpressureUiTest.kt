package com.maticcm.openwebuiclient

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.audio.VoiceController
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.ui.CallScreen
import com.maticcm.openwebuiclient.ui.OpenWebUiTheme
import java.io.File
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import org.junit.Rule
import org.junit.Test

class VoiceBackpressureUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun queuedStateIsClearInBothThemes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val input = Channel<ByteArray>(Channel.UNLIMITED)
        var state by mutableStateOf(ClientState(destination = Destination.CHAT,
            selectedModel = ChatModel("test", "Test")))
        var appearance by mutableStateOf(Appearance.DARK)
        val service = object : VoiceService {
            override suspend fun configuration() = VoiceConfig(true, true, true, false, emptyMap(),
                "punctuation", null, VoicePreferences())
            override suspend fun transcribe(wav: ByteArray, language: String): String = error("Unexpected transcription")
            override suspend fun synthesize(input: String, voice: String) = error("Unexpected playback")
            override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit) = error("Unexpected bridge")
        }
        lateinit var voice: VoiceController
        instrumentation.runOnMainSync {
            voice = VoiceController(instrumentation.targetContext, service, { state }, {}, { _, _, _ -> }) { input.receiveAsFlow() }
            voice.configure()
            voice.begin(true)
            check(voice.recording)
            state = state.copy(isBusy = true)
        }
        try {
            compose.setContent {
                OpenWebUiTheme(appearance) {
                    Surface(Modifier.fillMaxSize()) { CallScreen(voice, state) {} }
                }
            }
            val speech = ByteArray(640) { if (it % 2 == 0) 0 else 64 }
            repeat(3) {
                repeat(7) { check(input.trySend(speech).isSuccess) }
                repeat(60) { check(input.trySend(ByteArray(640)).isSuccess) }
            }
            compose.waitUntil(5_000) { voice.bufferingAudio }
            compose.onNodeWithText("Finishing queued turns…").assertIsDisplayed()
            compose.onNodeWithText("Microphone paused while earlier turns are processed.").assertIsDisplayed()
            fun capture(name: String) {
                val bitmap = instrumentation.uiAutomation.takeScreenshot()
                try {
                    val directory = checkNotNull(instrumentation.targetContext.getExternalFilesDir(null))
                    File(directory, name).outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                } finally { bitmap.recycle() }
            }
            capture("voice-buffer-paused-dark.png")
            compose.runOnIdle { appearance = Appearance.LIGHT }
            compose.waitForIdle()
            compose.onNodeWithText("Finishing queued turns…").assertIsDisplayed()
            capture("voice-buffer-paused-light.png")
        } finally {
            instrumentation.runOnMainSync { voice.dispose() }
            input.close()
        }
    }
}
