package com.maticcm.openwebuiclient

import android.os.ParcelFileDescriptor
import android.media.AudioManager
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.audio.VoiceController
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Explicit opt-in. Sends only the generated lab phrase to the disposable emulator lab. */
class VoiceLabTest {
    @Test fun failedStreamingSpeechClearsPauseAndDoesNotRestartOnLaterDeltas() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val reply = ChatMessage("reply", Role.ASSISTANT, "One. Two. ")
        val chat = Conversation("chat", "Title", listOf(reply))
        var state = ClientState(destination = Destination.CHAT, conversation = chat, isStreaming = true)
        val release = CompletableDeferred<Unit>()
        var requests = 0
        val service = object : VoiceService {
            override suspend fun configuration() = VoiceConfig(false, true, false, true, emptyMap(),
                "punctuation", null, VoicePreferences(autoPlay = true))
            override suspend fun transcribe(wav: ByteArray, language: String) = error("Unexpected recording")
            override suspend fun synthesize(input: String, voice: String): ByteArray {
                requests++
                release.await()
                error("Simulated unavailable speech provider")
            }
            override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit) =
                error("Unexpected bridge")
        }
        withContext(Dispatchers.Main) {
            val controller = VoiceController(context, service, { state }, {}, { _, _, _ -> })
            try {
                controller.configure()
                controller.observe(state)
                withTimeout(5_000) { while (requests == 0) delay(10) }
                controller.pause()
                check(controller.paused.value)
                release.complete(Unit)
                withTimeout(5_000) { while (controller.speakingId != null) delay(10) }
                check(!controller.paused.value && controller.error != null)
                state = state.copy(conversation = chat.copy(messages = listOf(reply.copy(text = "One. Two. Three. "))))
                controller.observe(state)
                check(requests == 1 && controller.speakingId == null)
            } finally {
                controller.dispose()
            }
        }
    }

    @Test fun oldResumeTimeoutCannotDisconnectNewCall() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var state = ClientState(destination = Destination.CHAT, selectedModel = ChatModel("test", "Test"))
        val input = Channel<ByteArray>(Channel.UNLIMITED)
        var opens = 0
        val service = object : VoiceService {
            override suspend fun configuration() = VoiceConfig(true, true, true, false, emptyMap(),
                "punctuation", null, VoicePreferences())
            override suspend fun transcribe(wav: ByteArray, language: String) = ""
            override suspend fun synthesize(input: String, voice: String) = error("Unexpected playback")
            override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit) = error("Unexpected bridge")
        }
        withContext(Dispatchers.Main) {
            val voice = VoiceController(context, service, { state }, {}, { _, _, _ -> }) {
                when (++opens) {
                    1 -> input.receiveAsFlow()
                    2 -> emptyFlow()
                    else -> flow { awaitCancellation() }
                }
            }
            try {
                voice.configure()
                voice.begin(true)
                state = state.copy(isBusy = true)
                val speech = ByteArray(640) { if (it % 2 == 0) 0 else 64 }
                repeat(3) {
                    repeat(7) { input.send(speech) }
                    repeat(60) { input.send(ByteArray(640)) }
                }
                withTimeout(3_000) { while (!voice.bufferingAudio) delay(10) }
                state = state.copy(isBusy = false)
                voice.observe(state)
                withTimeout(3_000) { while (!voice.resumingAudio) delay(10) }
                voice.end()
                voice.begin(true)
                check(voice.call && voice.recording)
                delay(5_300)
                check(voice.call && voice.recording && !voice.disconnected)
            } finally {
                voice.dispose()
                input.close()
            }
        }
    }

    @Test fun failedMicrophoneResumeDisconnectsClearly() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var state = ClientState(destination = Destination.CHAT, selectedModel = ChatModel("test", "Test"))
        val input = Channel<ByteArray>(Channel.UNLIMITED)
        var opens = 0
        val service = object : VoiceService {
            override suspend fun configuration() = VoiceConfig(true, true, true, false, emptyMap(),
                "punctuation", null, VoicePreferences())
            override suspend fun transcribe(wav: ByteArray, language: String) = ""
            override suspend fun synthesize(input: String, voice: String) = error("Unexpected playback")
            override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit) = error("Unexpected bridge")
        }
        withContext(Dispatchers.Main) {
            val voice = VoiceController(context, service, { state }, {}, { _, _, _ -> }) {
                if (++opens == 1) input.receiveAsFlow() else emptyFlow()
            }
            try {
                voice.configure()
                voice.begin(true)
                state = state.copy(isBusy = true)
                val speech = ByteArray(640) { if (it % 2 == 0) 0 else 64 }
                repeat(3) {
                    repeat(7) { input.send(speech) }
                    repeat(60) { input.send(ByteArray(640)) }
                }
                withTimeout(3_000) { while (!voice.bufferingAudio) delay(10) }
                state = state.copy(isBusy = false)
                voice.observe(state)
                withTimeout(8_000) { while (!voice.disconnected) delay(10) }
                check(voice.error?.contains("couldn’t resume") == true && !voice.recording)
            } finally {
                voice.dispose()
                input.close()
            }
        }
    }

    @Test fun modelChangeDuringHandsFreeTranscriptionRequiresReview() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var state = ClientState(destination = Destination.CHAT, selectedModel = ChatModel("first", "First"))
        val input = Channel<ByteArray>(Channel.UNLIMITED)
        val started = CompletableDeferred<Unit>()
        val result = CompletableDeferred<String>()
        val actions = mutableListOf<ClientAction>()
        val service = object : VoiceService {
            override suspend fun configuration() = VoiceConfig(true, true, true, false, emptyMap(),
                "punctuation", null, VoicePreferences())
            override suspend fun transcribe(wav: ByteArray, language: String): String {
                started.complete(Unit)
                return result.await()
            }
            override suspend fun synthesize(input: String, voice: String) = error("Unexpected playback")
            override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit) = error("Unexpected bridge")
        }
        withContext(Dispatchers.Main) {
            val voice = VoiceController(context, service, { state }, { action ->
                actions.add(action)
                if (action is ClientAction.Draft) state = state.copy(draft = action.text)
            }, { _, _, _ -> }) { input.receiveAsFlow() }
            try {
                voice.configure()
                voice.begin(true)
                check(voice.recording)
                val speech = ByteArray(640) { if (it % 2 == 0) 0 else 64 }
                repeat(7) { input.send(speech) }
                repeat(60) { input.send(ByteArray(640)) }
                withTimeout(3_000) { started.await() }
                state = state.copy(selectedModel = ChatModel("second", "Second"))
                result.complete("Keep this transcript")
                withTimeout(3_000) { while (voice.transcribing) delay(10) }
                check(actions == listOf(ClientAction.Draft("Keep this transcript")))
                check(!voice.call && voice.error?.contains("model changed") == true)
            } finally {
                voice.dispose()
                input.close()
            }
        }
    }

    @Test fun handsFreePausesAndDrainsBufferedTurnsInOrder() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var state = ClientState(destination = Destination.CHAT, selectedModel = ChatModel("test", "Test"))
        val input = Channel<ByteArray>(Channel.UNLIMITED)
        val transcribed = mutableListOf<Int>()
        val service = object : VoiceService {
            override suspend fun configuration() = VoiceConfig(true, true, true, false, emptyMap(),
                "punctuation", null, VoicePreferences())
            override suspend fun transcribe(wav: ByteArray, language: String): String {
                val firstSpeech = (44 until wav.size - 1 step 2).first { wav[it + 1] == 64.toByte() }
                transcribed.add(wav[firstSpeech].toInt())
                return ""
            }
            override suspend fun synthesize(input: String, voice: String) = error("Unexpected playback")
            override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit) = error("Unexpected bridge")
        }
        withContext(Dispatchers.Main) {
            val voice = VoiceController(context, service, { state }, {}, { _, _, _ -> }) { input.receiveAsFlow() }
            try {
                voice.configure()
                voice.begin(true)
                check(voice.recording)
                state = state.copy(isBusy = true)
                repeat(3) { turn ->
                    val speech = ByteArray(640) { if (it % 2 == 0) (turn + 1).toByte() else 64 }
                    repeat(7) { input.send(speech) }
                    repeat(60) { input.send(ByteArray(640)) }
                }
                withTimeout(3_000) { while (!voice.bufferingAudio) delay(10) }
                check(!voice.disconnected && !voice.recording)
                val audioManager = context.getSystemService(AudioManager::class.java)
                check(audioManager.mode == AudioManager.MODE_IN_COMMUNICATION)
                voice.stopPlayback()
                check(audioManager.mode == AudioManager.MODE_IN_COMMUNICATION)
                state = state.copy(isBusy = false)
                voice.observe(state)
                withTimeout(3_000) { while (voice.bufferingAudio || !voice.recording || transcribed.size < 3) delay(10) }
                check(transcribed == listOf(1, 2, 3) && voice.error == null)
                val resumedSpeech = ByteArray(640) { if (it % 2 == 0) 4 else 64 }
                repeat(7) { input.send(resumedSpeech) }
                repeat(60) { input.send(ByteArray(640)) }
                withTimeout(3_000) { while (transcribed.size < 4) delay(10) }
                check(transcribed == listOf(1, 2, 3, 4))
            } finally {
                voice.dispose()
                input.close()
            }
        }
    }

    @Test fun completedBetweenFramesIsReadOnceAfterTheSpokenTurn() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val old = ChatMessage("old", Role.ASSISTANT, "Do not repeat")
        val chat = Conversation("saved", "Test", listOf(old))
        var state = ClientState(destination = Destination.CHAT, selectedModel = ChatModel("test", "Test"), conversation = chat)
        val input = Channel<ByteArray>(Channel.UNLIMITED)
        val requests = mutableListOf<String>()
        val service = object : VoiceService {
            override suspend fun configuration() = VoiceConfig(true, true, true, true, emptyMap(),
                "punctuation", null, VoicePreferences())
            override suspend fun transcribe(wav: ByteArray, language: String) = "Question"
            override suspend fun synthesize(input: String, voice: String): ByteArray {
                requests += input
                awaitCancellation()
            }
            override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit) = error("Unexpected bridge")
        }
        withContext(Dispatchers.Main) {
            val voice = VoiceController(context, service, { state }, { action ->
                when (action) {
                    is ClientAction.Draft -> state = state.copy(draft = action.text)
                    ClientAction.Send -> state = state.copy(draft = "", isBusy = true)
                    else -> Unit
                }
            }, { _, _, _ -> }) { input.receiveAsFlow() }
            try {
                voice.configure()
                voice.begin(true)
                repeat(7) { input.send(ByteArray(640) { if (it % 2 == 0) 0 else 64 }) }
                repeat(60) { input.send(ByteArray(640)) }
                withTimeout(3_000) { while (!state.isBusy) delay(10) }
                voice.observe(state)
                check(requests.isEmpty() && voice.liveText == "Question")
                state = state.copy(isBusy = false, conversation = chat.copy(messages = listOf(old,
                    ChatMessage("question", Role.USER, "Question"), ChatMessage("answer", Role.ASSISTANT, "Answer."))))
                voice.observe(state)
                withTimeout(3_000) { while (requests.isEmpty()) delay(10) }
                check(voice.liveText == "Answer." && voice.speakingId == "answer")
                voice.stopPlayback()
                repeat(3) { voice.observe(state) }
                check(requests.size == 1 && voice.speakingId == null)
                voice.end()
                check(voice.liveText.isEmpty())
            } finally {
                voice.dispose()
                input.close()
            }
        }
    }

    @Test fun handsFreeBuffersTurnDuringTranscription() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var state = ClientState(destination = Destination.CHAT, selectedModel = ChatModel("test", "Test"))
        val input = Channel<ByteArray>(Channel.UNLIMITED)
        val releaseFirst = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()
        var calls = 0
        val service = object : VoiceService {
            override suspend fun configuration() = VoiceConfig(true, true, true, false, emptyMap(),
                "punctuation", null, VoicePreferences())
            override suspend fun transcribe(wav: ByteArray, language: String): String {
                if (++calls == 1) releaseFirst.await() else secondStarted.complete(Unit)
                return "Turn $calls"
            }
            override suspend fun synthesize(input: String, voice: String) = error("Unexpected playback")
            override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit) = error("Unexpected bridge")
        }
        withContext(Dispatchers.Main) {
            val voice = VoiceController(context, service, { state }, { action ->
                when (action) {
                    is ClientAction.Draft -> state = state.copy(draft = action.text)
                    ClientAction.Send -> state = state.copy(draft = "", isBusy = true)
                    else -> Unit
                }
            }, { _, _, _ -> }) { input.receiveAsFlow() }
            try {
                voice.configure()
                voice.begin(true)
                check(voice.recording)
                suspend fun speak() {
                    val speech = ByteArray(640) { if (it % 2 == 0) 0 else 64 }
                    repeat(7) { input.send(speech) }
                    repeat(60) { input.send(ByteArray(640)) }
                    yield()
                }
                speak()
                withTimeout(3_000) { while (calls == 0) delay(10) }
                speak()
                releaseFirst.complete(Unit)
                withTimeout(3_000) { while (!state.isBusy) delay(10) }
                state = state.copy(isBusy = false)
                voice.observe(state)
                withTimeout(3_000) { secondStarted.await() }
                check(calls == 2)
            } finally {
                voice.dispose()
                input.close()
            }
        }
    }

    @Test fun handsFreeTurnWaitsWhileChatIsBusy() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var state = ClientState(destination = Destination.CHAT, selectedModel = ChatModel("test", "Test"))
        val input = MutableSharedFlow<ByteArray>(extraBufferCapacity = 128)
        val transcribed = CompletableDeferred<Unit>()
        val actions = mutableListOf<ClientAction>()
        val service = object : VoiceService {
            override suspend fun configuration() = VoiceConfig(true, true, true, false, emptyMap(),
                "punctuation", null, VoicePreferences())
            override suspend fun transcribe(wav: ByteArray, language: String): String {
                transcribed.complete(Unit)
                return "Hello"
            }
            override suspend fun synthesize(input: String, voice: String) = error("Unexpected playback")
            override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit) = error("Unexpected bridge")
        }
        withContext(Dispatchers.Main) {
            val voice = VoiceController(context, service, { state }, { action ->
                actions.add(action)
                if (action is ClientAction.Draft) state = state.copy(draft = action.text)
            }, { _, _, _ -> }) { input }
            try {
                voice.configure()
                voice.begin(true)
                check(voice.recording)
                input.subscriptionCount.first { it > 0 }
                state = state.copy(isBusy = true)
                val speech = ByteArray(640) { if (it % 2 == 0) 0 else 64 }
                repeat(7) { input.emit(speech) }
                repeat(60) { input.emit(ByteArray(640)) }
                yield()
                state = state.copy(conversation = Conversation("other", "Other", emptyList()))
                voice.observe(state)
                check(!voice.call && !voice.recording && !transcribed.isCompleted)
                state = state.copy(conversation = null, isBusy = false)
                voice.begin(true)
                check(voice.recording)
                input.subscriptionCount.first { it > 0 }
                state = state.copy(isBusy = true)
                repeat(7) { input.emit(speech) }
                repeat(60) { input.emit(ByteArray(640)) }
                yield()
                state = state.copy(isBusy = false, selectedModel = ChatModel("other", "Other"))
                voice.observe(state)
                withTimeout(3_000) { transcribed.await() }
                withTimeout(3_000) { while (voice.transcribing) delay(10) }
                check(actions == listOf(ClientAction.Draft("Hello")) && !voice.call)
            } finally {
                voice.dispose()
            }
        }
    }

    @Test fun changingEditorDuringVoiceRequiresReview() = runBlocking {
        var afterInsert: (ClientState) -> ClientState = { it }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val empty = ClientState(destination = Destination.CHAT, selectedModel = ChatModel("test", "Test"),
            fileUploadAllowed = true)
        var state = empty
        val actions = mutableListOf<ClientAction>()
        var pending = CompletableDeferred<String>()
        var started = CompletableDeferred<Unit>()
        val service = object : VoiceService {
            override suspend fun configuration() = VoiceConfig(true, true, true, false, emptyMap(),
                "punctuation", null, VoicePreferences(autoSend = true))
            override suspend fun transcribe(wav: ByteArray, language: String): String {
                started.complete(Unit)
                return pending.await()
            }
            override suspend fun synthesize(input: String, voice: String) = error("Unexpected playback")
            override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit) =
                error("Unexpected bridge")
        }
        withContext(Dispatchers.Main) {
            val voice = VoiceController(context, service, { state }, { action ->
                actions.add(action)
                if (action is ClientAction.Draft) state = afterInsert(state.copy(draft = action.text))
            }, { _, _, _ -> error("Unexpected save") }) {
                flow { emit(ByteArray(640)); awaitCancellation() }
            }
            try {
                voice.configure()
                val oldRequest = voice.permissionRequest(false)
                state = empty.copy(conversation = Conversation("changed", "Other chat", emptyList()))
                oldRequest(true)
                check(!voice.recording && !voice.call)
                state = empty
                oldRequest(true)
                check(!voice.recording)
                val abandoned = voice.permissionRequest(true)
                voice.end()
                abandoned(true)
                check(!voice.recording && !voice.call)
                val denied = voice.permissionRequest(false)
                denied(false)
                check(voice.error != null && !voice.recording)
                denied(true)
                check(!voice.recording)
                voice.error = null
                state = empty.copy(pendingUserSave = true)
                voice.begin(true)
                check(!voice.call && !voice.recording)
                state = empty.copy(serverRuns = com.maticcm.openwebuiclient.core.ServerRuns("chat", setOf("run"), com.maticcm.openwebuiclient.core.RunProtocol.RUNS))
                voice.begin(true)
                check(!voice.call && !voice.recording)
                state = empty
                voice.begin(true)
                check(voice.call && voice.recording)
                state = empty.copy(draft = "Shared")
                voice.observe(state)
                check(!voice.call && !voice.recording && actions.isEmpty() && state.draft == "Shared")

                suspend fun dictate(changed: ClientState, initial: ClientState = empty, transcript: String = "Hello") {
                    actions.clear()
                    state = initial
                    pending = CompletableDeferred()
                    started = CompletableDeferred()
                    voice.begin(false)
                    voice.confirm()
                    check(voice.transcribing)
                    withTimeout(5000) { started.await() }
                    state = changed // No observe call. The result can arrive before recomposition.
                    pending.complete(transcript)
                    withTimeout(5000) { while (voice.transcribing) delay(10) }
                }
                dictate(empty.copy(draft = "Shared"))
                check(actions == listOf(ClientAction.Draft("Shared Hello")))
                val file = ChatAttachment("one", "notes.txt", "text/plain")
                val full = empty.copy(draft = "a".repeat(11_995), draftAttachments = listOf(file))
                dictate(full, full)
                check(actions.isEmpty() && state == full && voice.overflowTranscript == "Hello")
                voice.begin(false)
                check(!voice.recording)
                voice.dismissTranscript()
                val oversized = "茶".repeat(12_001)
                dictate(empty, transcript = oversized)
                check(actions.isEmpty() && voice.overflowTranscript == oversized)
                voice.dismissTranscript()
                val exact = "a".repeat(12_000)
                dictate(empty, transcript = exact)
                check(actions == listOf(ClientAction.Draft(exact), ClientAction.Send))
                dictate(empty.copy(draftAttachments = listOf(file)))
                check(actions == listOf(ClientAction.Draft("Hello")) && state.draftAttachments == listOf(file))
                dictate(empty.copy(selectedModel = ChatModel("other", "Other")))
                check(actions == listOf(ClientAction.Draft("Hello")))
                dictate(empty.copy(sessionGeneration = 1))
                check(actions.isEmpty())
                dictate(empty.copy(staleConversation = true))
                check(actions.isEmpty())
                fun branch(id: String) = empty.copy(conversation = Conversation(
                    "same", "Title", listOf(ChatMessage(id, Role.ASSISTANT, "Answer"))))
                dictate(branch("second"), branch("first"))
                check(actions.isEmpty())
                dictate(empty.copy(pendingUserSave = true))
                check(actions == listOf(ClientAction.Draft("Hello")))
                dictate(empty.copy(serverRuns = com.maticcm.openwebuiclient.core.ServerRuns("chat", setOf("run"), com.maticcm.openwebuiclient.core.RunProtocol.RUNS)))
                check(actions == listOf(ClientAction.Draft("Hello")))
                dictate(empty)
                check(actions == listOf(ClientAction.Draft("Hello"), ClientAction.Send))
                afterInsert = { it.copy(isBusy = true) }
                dictate(empty)
                check(actions == listOf(ClientAction.Draft("Hello")) && state.draft == "Hello")
                afterInsert = { it.copy(attachmentError = "Upload failed") }
                dictate(empty)
                check(actions == listOf(ClientAction.Draft("Hello")) && state.draft == "Hello")
            } finally {
                voice.dispose()
            }
        }
    }

    @Test fun realtimeCallbacksStayInTheOriginatingSession() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var state = ClientState(destination = Destination.CHAT, selectedModel = ChatModel("test", "Test"))
        var closed = false
        lateinit var emit: (VoiceEvent) -> Unit
        val saved = mutableListOf<String>()
        val service = object : VoiceService {
            override suspend fun configuration() = VoiceConfig(true, true, true, false, emptyMap(),
                "punctuation", "realtime", VoicePreferences(realtime = true))
            override suspend fun transcribe(wav: ByteArray, language: String) = error("Unexpected transcription")
            override suspend fun synthesize(input: String, voice: String) = error("Unexpected playback")
            override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit): VoiceBridge {
                emit = receive
                return object : VoiceBridge {
                    override fun append(pcm: ByteArray) = Unit
                    override fun clear() = Unit
                    override fun close() { closed = true }
                }
            }
        }
        withContext(Dispatchers.Main) {
            val voice = VoiceController(context, service, { state }, { error("Unexpected action") },
                { _, response, _ -> saved.add(response) }) { flow { awaitCancellation() } }
            try {
                voice.configure()
                voice.begin(true)
                emit(VoiceEvent.Ready)
                emit(VoiceEvent.Speech("Question", Role.USER))
                emit(VoiceEvent.Speech("Answer", Role.ASSISTANT))
                state = state.copy(conversation = Conversation("saved", "Title", listOf(
                    ChatMessage("1", Role.USER, "Question"), ChatMessage("2", Role.ASSISTANT, "Answer"))))
                voice.observe(state)
                check(voice.call && !closed && saved == listOf("Answer"))
                emit(VoiceEvent.Speech("Second question", Role.USER))
                state = state.copy(sessionGeneration = 1)
                emit(VoiceEvent.Speech("Late answer", Role.ASSISTANT))
                check(!voice.call && closed && saved == listOf("Answer") && voice.liveText.isEmpty())
                voice.begin(true)
                check(!voice.recording)
            } finally {
                voice.dispose()
            }
        }
    }

    @Test fun dictationStopsAtLimitAndCannotCrossChats() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val model = ChatModel("test", "Test")
        var state = ClientState(destination = Destination.CHAT, selectedModel = model,
            conversation = Conversation("one", "One", emptyList()), draft = "First")
        var requests = 0
        val service = object : VoiceService {
            override suspend fun configuration() = VoiceConfig(true, true, true, false, emptyMap(),
                "punctuation", null, VoicePreferences(autoSend = true))
            override suspend fun transcribe(wav: ByteArray, language: String): String {
                requests++
                return "Unexpected"
            }
            override suspend fun synthesize(input: String, voice: String) = error("Unexpected playback")
            override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit) =
                error("Unexpected bridge")
        }
        withContext(Dispatchers.Main) {
            val voice = VoiceController(context, service, { state }, { error("Unexpected action") },
                { _, _, _ -> error("Unexpected save") }) {
                flow {
                    repeat(3000) { emit(ByteArray(640)) }
                    awaitCancellation()
                }
            }
            try {
                voice.configure()
                voice.begin(false)
                check(voice.limitReached && requests == 0)
                state = state.copy(conversation = Conversation("two", "Two", emptyList()), draft = "Other")
                voice.confirm()
                check(!voice.recording && !voice.transcribing && requests == 0 && state.draft == "Other")
            } finally {
                voice.dispose()
            }
        }
    }

    @Test fun queuedTurnsSurviveLostAcknowledgement() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("voiceLab") == "true")
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking(Dispatchers.Main) {
            val snapshot = store.load()
            val profile = snapshot.profiles.first { it.id == snapshot.activeId }
            check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val account = checkNotNull(store.loadSession(profile))
            val api = OpenWebUiApi()
            val release = CompletableDeferred<Unit>()
            var writes = 0
            var created: String? = null
            val delayed = object : OpenWebUiGateway by api {
                override suspend fun saveConversation(
                    server: ServerEndpoint, token: String, conversation: Conversation,
                ): Conversation {
                    release.await()
                    val saved = api.saveConversation(server, token, conversation)
                    if (conversation.id.isBlank()) created = saved.id
                    if (++writes == 2) throw ApiException(null, "Lost acknowledgement")
                    return saved
                }
            }
            val model = ClientViewModel(delayed, store)
            try {
                withTimeout(45000) {
                    model.state.first { !it.isBusy && it.models.isNotEmpty() }
                    for (n in 1..3) model.saveVoiceTurn("Voice queue check $n", "Answer $n", "fixture-model")
                    release.complete(Unit)
                    val failed = model.state.first { !it.isBusy && it.unsavedVoice != null }
                    check(failed.unsavedVoice?.retry == true && writes == 2)
                    model.dispatch(ClientAction.RetryVoiceSave)
                    val restored = model.state.first { !it.isBusy && it.unsavedVoice == null }
                    check(writes == 3)
                    val reader = OpenWebUiApi()
                    val chat = reader.loadConversation(profile.endpoint, account.token, checkNotNull(created))
                    check(chat.messages.map { it.text } == (1..3).flatMap { listOf("Voice queue check $it", "Answer $it") })
                    check(chat.messages.map { it.id } == restored.conversation?.messages?.map { it.id })
                }
            } finally {
                created?.let { api.deleteConversation(profile.endpoint, account.token, it) }
            }
        }
    }

    @Test fun whisperTurnPlaybackAndHistory() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("voiceLab") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val wav = ParcelFileDescriptor.AutoCloseInputStream(
            inst.uiAutomation.executeShellCommand("cat /data/local/tmp/test16.wav")
        ).use { it.readBytes() }
        check(wav.size > 32000)
        val start = (0 until wav.size - 8).first {
            wav[it] == 100.toByte() && wav[it + 1] == 97.toByte() && wav[it + 2] == 116.toByte() && wav[it + 3] == 97.toByte()
        } + 8
        runBlocking {
            val store = ClientStore(context)
            val snapshot = store.load()
            val profile = snapshot.profiles.first { it.id == snapshot.activeId }
            check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val api = OpenWebUiApi()
            val account = checkNotNull(store.loadSession(profile))
            withContext(Dispatchers.Main) {
                val model = ClientViewModel(api, store)
                withTimeout(30000) { model.state.first { !it.isBusy && it.models.isNotEmpty() } }
                model.dispatch(ClientAction.SelectModel("fixture-model"))
                check(model.state.value.selectedModel?.id == "fixture-model")
                val service = checkNotNull(model.voiceService())
                val voice = VoiceController(context, service, { model.state.value }, model::dispatch, model::saveVoiceTurn) {
                    flow {
                        for (i in start..wav.size - 640 step 640) {
                            emit(wav.copyOfRange(i, i + 640))
                            delay(20)
                        }
                        repeat(105) { emit(ByteArray(640)); delay(20) }
                        awaitCancellation()
                    }
                }
                val observer = launch { model.state.collect { voice.observe(it) } }
                suspend fun waitFor(label: String, condition: () -> Boolean) {
                    check(withTimeoutOrNull(40000) {
                        while (!condition()) {
                            check(voice.error == null) { "$label failed: ${voice.error}" }
                            delay(40)
                        }
                        true
                    } == true) { "$label timed out" }
                }
                var createdChatId: String? = null
                try {
                    voice.configure()
                    waitFor("configuration") { voice.config != null }
                    model.dispatch(ClientAction.Draft("Keep this"))
                    voice.begin(false)
                    waitFor("input") { voice.levels.any { it > .01f } }
                    voice.end()
                    check(model.state.value.draft == "Keep this")
                    model.dispatch(ClientAction.Draft(""))
                    voice.begin(true)
                    waitFor("saved voice turn") {
                        val state = model.state.value
                        !state.isBusy && state.conversation?.messages?.lastOrNull()?.role == Role.ASSISTANT
                    }
                    val id = checkNotNull(model.state.value.conversation).id
                    createdChatId = id
                    val chat = api.loadConversation(profile.endpoint, account.token, id)
                    check(chat.messages.first().text.contains("blue bicycle", true))
                    check(chat.messages.last().text.isNotBlank())
                    waitFor("speech playback") { voice.audio.isPlaying }
                    voice.pause()
                    check(!voice.audio.isPlaying)
                    voice.pause()
                    waitFor("resumed playback") { voice.audio.isPlaying }
                    voice.stopPlayback()
                    voice.toggleMute()
                    check(voice.muted && voice.speakingId == null)
                } finally {
                    observer.cancel()
                    voice.dispose()
                    createdChatId?.let { api.deleteConversation(profile.endpoint, account.token, it) }
                }
            }
        }
    }
}
