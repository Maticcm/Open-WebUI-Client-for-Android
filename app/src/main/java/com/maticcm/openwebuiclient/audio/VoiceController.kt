package com.maticcm.openwebuiclient.audio

import android.content.Context
import androidx.compose.runtime.*
import com.maticcm.openwebuiclient.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlin.math.sqrt

internal class VoiceController(
    context: Context,
    private val service: VoiceService,
    private val current: () -> ClientState,
    private val dispatch: (ClientAction) -> Unit,
    private val saveTurn: (String, String, String) -> Unit,
    private val input: ((Int) -> Flow<ByteArray>)? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val audio = AndroidAudio(context.applicationContext) { disconnect("Audio interrupted") }
    var config by mutableStateOf<VoiceConfig?>(null)
        private set
    val options: VoicePreferences get() = current().reading.voiceByProfile[current().activeProfile?.id]
        ?: config?.defaults ?: VoicePreferences()
    val realtime get() = options.realtime && config?.realtimeModel != null
    var error by mutableStateOf<String?>(null)
    var overflowTranscript by mutableStateOf<String?>(null)
        private set

    fun dismissTranscript() {
        overflowTranscript = null
    }
    var call by mutableStateOf(false)
        private set
    var muted by mutableStateOf(false)
        private set
    var recording by mutableStateOf(false)
        private set
    var transcribing by mutableStateOf(false)
        private set
    var disconnected by mutableStateOf(false)
        private set
    var levels by mutableStateOf(List(42) { 0f })
        private set
    var speakingId by mutableStateOf<String?>(null)
        private set
    val paused = MutableStateFlow(false)
    private var capture: Job? = null
    private var transcription: Job? = null
    private var playback: Job? = null
    private var bridge: VoiceBridge? = null
    private var packets: Channel<ByteArray>? = null
    private var streamPlayer: Job? = null
    private var online by mutableStateOf(false)
    private var epoch = 0
    private var resumeGeneration = 0
    private var question = ""
    var liveText by mutableStateOf("")
        private set
    var remoteSpeaking by mutableStateOf(false)
        private set
    private var lastPacket: Job? = null
    private val frames = mutableListOf<ByteArray>()
    private data class CapturedTurn(val frames: List<ByteArray>, val modelId: String?, val language: String)
    private val pendingAudio = ArrayDeque<CapturedTurn>()
    private var speakingModel: String? = null
    private var speakingLanguage: String? = null
    private var detector = TurnDetector(900)
    private var chunks: SpeechChunks? = null
    private var queue: Channel<String>? = null
    private var autoId: String? = null
    private var ignored: String? = null
    private var busyTurn = false
    private var submittedDraft: String? = null
    private var callReplyId: String? = null
    private data class Editor(val text: String, val files: List<ChatAttachment>, val model: String?)
    private var initialEditor: Editor? = null
    private fun ClientState.editor() = Editor(draft, draftAttachments, selectedModel?.id)
    private val ownerGeneration = current().sessionGeneration
    private var origin: String? = null
    private var dictationLeaf: String? = null
    private var firstPrompt: String? = null
    var limitReached by mutableStateOf(false)
        private set
    var bufferingAudio by mutableStateOf(false)
        private set
    var resumingAudio by mutableStateOf(false)
        private set

    // Audio events can arrive before Compose observes a navigation or account change.
    private fun ClientState.inSession() = sessionGeneration == ownerGeneration &&
        destination == Destination.CHAT && !staleConversation

    private fun checkTarget(state: ClientState = current()): Boolean {
        val chat = state.conversation
        if (state.inSession()) {
            // A new call acquires its chat ID when its first turn is persisted.
            if (call && origin == null && chat != null && firstPrompt != null &&
                chat.messages.firstOrNull()?.let { it.role == Role.USER && it.text == firstPrompt } == true) {
                origin = chat.id
                firstPrompt = null
            }
            val dictating = !call && (recording || transcribing)
            if (origin == chat?.id && (!dictating || dictationLeaf == chat?.messages?.lastOrNull()?.id)) return true
        }
        end()
        return false
    }

    fun configure() {
        scope.launch {
            try {
                config = service.configuration()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Couldn’t load audio settings."
            }
        }
    }

    private fun level(value: Float) {
        levels = levels.drop(1) + sqrt((value * 4f).coerceIn(0f, 1f))
    }

    fun permissionRequest(handsFree: Boolean): (Boolean) -> Unit {
        val target = VoiceCaptureTarget(current(), handsFree)
        val requestEpoch = epoch
        var consumed = false
        return permission@{ allowed ->
            if (consumed) return@permission
            consumed = true
            if (!scope.isActive || requestEpoch != epoch || !target.matches(current())) return@permission
            if (allowed) begin(target.handsFree)
            else error = "Microphone access is off. Allow it in Android app settings to speak."
        }
    }

    fun begin(handsFree: Boolean) {
        if (overflowTranscript != null) return
        if (!scope.isActive || recording || transcribing || current().isBusy || !current().inSession()) return
        val allowed = config ?: return
        if (handsFree && (!allowed.call || (!realtime && !(allowed.dictate && allowed.read)))) return
        if (handsFree && current().pendingUserSave) {
            error = "Check your pending message before starting voice mode."
            return
        }
        if (handsFree && (current().activeServerRuns ?: 0) > 0) {
            error = "Wait for the server response before starting voice mode."
            return
        }
        if (handsFree && realtime && current().unsavedVoice != null) {
            error = "Review your unsaved voice messages before starting another call."
            return
        }
        if (!handsFree && !allowed.dictate) return
        if (handsFree && (current().draft.isNotBlank() || current().draftAttachments.isNotEmpty())) return
        stopPlayback()
        error = null
        disconnected = false
        origin = current().conversation?.id
        dictationLeaf = current().conversation?.messages?.lastOrNull()?.id
        initialEditor = if (handsFree) null else current().editor()
        limitReached = false
        call = handsFree
        muted = false
        detector = TurnDetector(options.silenceMs)
        frames.clear()
        recording = true
        val session = ++epoch
        try {
            audio.acquire(call)
            if (call && realtime) {
                val model = current().selectedModel?.id ?: error("No model")
                bridge = service.connect(current().conversation, model) { event ->
                    scope.launch { if (epoch == session && checkTarget() && !stopForNewDraft(current())) handle(event) }
                }
                scope.launch {
                    delay(15000)
                    if (session == epoch && !online) disconnect("Voice server didn’t respond")
                }
            }
            startCapture(session)
        } catch (_: Exception) {
            disconnect("Couldn’t start audio")
        }
    }

    private fun startCapture(session: Int, previous: Job? = null) {
        if (previous != null) {
            val attempt = ++resumeGeneration
            scope.launch {
                delay(5_000)
                if (session == epoch && resumeGeneration == attempt && resumingAudio) {
                    disconnect("Microphone couldn’t resume. Try reconnecting.")
                }
            }
        }
        capture = scope.launch(start = CoroutineStart.LAZY) {
            try {
                previous?.join()
                if (session != epoch || !recording) return@launch
                if (previous != null) audio.acquire(call)
                val rate = if (bridge == null) 16000 else 24000
                (input?.invoke(rate) ?: audio.capture(rate)).collect { frame ->
                    if (session == epoch && recording) resumingAudio = false
                    if (session == epoch && !muted && recording && !limitReached && checkTarget()) process(frame)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (session == epoch) disconnect("Microphone unavailable")
            }
        }
        capture?.start()
    }

    private fun process(frame: ByteArray) {
        val volume = audioLevel(frame)
        if (!remoteSpeaking && !audio.audible) level(volume)
        if (!call) {
            frames.add(frame)
            if (frames.size >= 3000) {
                capture?.cancel()
                audio.releaseFocus()
                limitReached = true
            }
            return
        }
        bridge?.let {
            if (online) it.append(frame)
            return
        }
        val wasSpeaking = detector.speaking
        val turn = detector.push(frame, volume)
        if (!wasSpeaking && detector.speaking) {
            speakingModel = current().selectedModel?.id
            speakingLanguage = options.language
        }
        if (detector.speaking && (speakingId != null || current().isStreaming)) {
            stopPlayback()
            if (current().isStreaming) dispatch(ClientAction.Stop)
        }
        if (turn != null) {
            pendingAudio.addLast(CapturedTurn(turn, speakingModel, speakingLanguage ?: options.language))
            speakingModel = null
            speakingLanguage = null
            // Pause before a fourth turn can be accepted. Earlier audio stays
            // queued, and listening resumes once it has been processed.
            if (pendingAudio.size >= 3) {
                bufferingAudio = true
                recording = false
                error = "Microphone paused while earlier turns are processed."
                capture?.cancel()
            }
            drainAudio()
        }
    }

    private fun drainAudio() {
        val state = current()
        if (!call || disconnected || transcribing || busyTurn || state.isBusy) return
        if (!checkTarget(state) || stopForNewDraft(state)) return
        if (pendingAudio.isEmpty()) {
            if (bufferingAudio) {
                bufferingAudio = false
                resumingAudio = true
                recording = true
                if (error == "Microphone paused while earlier turns are processed.") error = null
                startCapture(epoch, capture)
            }
            return
        }
        val turn = pendingAudio.removeFirst()
        transcribe(turn.frames, turn.modelId, turn.language)
    }

    val canAttachRecording: Boolean
        get() = recording && !call && current().canAttachRecording()

    fun attachRecording() {
        if (!recording || call || !checkTarget()) return
        val state = current()
        if (!state.canAttachRecording()) return
        if (frames.isEmpty()) {
            error = "No audio yet. Speak before attaching the recording."
            return
        }
        val action = ClientAction.AttachFiles(
            checkNotNull(state.activeProfile).id, listOf(RecordedAudioSource(frames)),
            checkNotNull(state.captureSessionId), state.conversation?.id,
        )
        end()
        dispatch(action)
    }

    fun confirm() {
        if (!recording || call) return
        if (!checkTarget()) return
        capture?.cancel()
        recording = false
        audio.releaseFocus()
        transcribe(frames.toList())
        frames.clear()
    }

    // Shares and file picker results can reach the editor while voice owns the screen.
    private fun stopForNewDraft(state: ClientState): Boolean {
        if (!call) return false
        val ownTurn = busyTurn && state.draft == submittedDraft
        if (state.draftAttachments.isEmpty() && (state.draft.isBlank() || ownTurn)) return false
        end()
        error = "Voice ended because your draft changed. Review it before sending."
        return true
    }

    private fun transcribe(samples: List<ByteArray>, capturedModel: String? = current().selectedModel?.id,
        language: String = options.language) {
        if (samples.isEmpty() || stopForNewDraft(current())) return
        transcribing = true
        val session = epoch
        transcription = scope.launch {
            try {
                val wav = withContext(Dispatchers.Default) { waveFile(samples) }
                if (session != epoch || !checkTarget() || stopForNewDraft(current())) return@launch
                val result = service.transcribe(wav, language)
                val state = current()
                if (session != epoch || !checkTarget(state) || stopForNewDraft(state)) return@launch
                if (result.isBlank()) {
                    if (!call) error = "No speech detected. Try again."
                    return@launch
                }
                val combined = listOf(state.draft, result).filter(String::isNotBlank).joinToString(" ")
                if (combined.length > 12_000) {
                    end()
                    overflowTranscript = result
                    return@launch
                }
                if (call && state.selectedModel?.id != capturedModel) {
                    end()
                    dispatch(ClientAction.Draft(combined))
                    error = "The model changed during your turn. Review the transcript before sending."
                    return@launch
                }
                val send = call || (options.autoSend && initialEditor == state.editor())
                dispatch(ClientAction.Draft(combined))
                val updated = current()
                if (send && updated.extensions.isEmpty && session == epoch && checkTarget(updated) && updated.canSubmitTranscript(state, combined)) {
                    if (call) {
                        callReplyId = null
                        dictationLeaf = state.conversation?.messages?.lastOrNull()?.id
                        liveText = combined
                        busyTurn = true
                        submittedDraft = combined
                        if (origin == null) firstPrompt = combined.trim()
                    }
                    dispatch(ClientAction.Send)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (epoch == session) disconnect("Couldn’t transcribe. Check your connection.")
            } finally {
                if (epoch == session) {
                    transcribing = false
                    initialEditor = null
                    drainAudio()
                }
            }
        }
    }

    fun observe(state: ClientState) {
        if ((call || recording || transcribing || speakingId != null) && !checkTarget(state)) return
        if (call && (state.activeServerRuns ?: 0) > 0) {
            end()
            error = "Voice ended because the server is responding. Review your draft before continuing."
            return
        }
        if (!state.inSession() || disconnected) return
        if (stopForNewDraft(state)) return
        if (initialEditor != null && initialEditor != state.editor()) initialEditor = null
        if (speakingId != null && state.conversation?.messages?.any { it.id == speakingId } != true) stopPlayback()
        // A fast response can start and finish between two UI frames. Bind playback once
        // to the assistant immediately following our spoken turn, never to an older answer.
        val path = state.conversation?.messages.orEmpty()
        val reply = path.lastOrNull()
        val newCallReply = call && busyTurn && callReplyId == null && reply?.role == Role.ASSISTANT &&
            path.getOrNull(path.lastIndex - 1)?.let { it.role == Role.USER && it.text == submittedDraft?.trim() } == true &&
            path.getOrNull(path.lastIndex - 2)?.id == dictationLeaf && reply.id != dictationLeaf &&
            (state.isStreaming || (reply.text.isNotBlank() && state.notice == null))
        if (newCallReply) callReplyId = reply?.id
        if (busyTurn && !state.isBusy) {
            busyTurn = false
            submittedDraft = null
            if (call && state.notice != null && state.draft.isNotEmpty()) disconnect("Couldn’t send your message")
        }
        drainAudio()
        if (bridge != null || config?.read != true) return
        if (call && reply != null && reply.id == callReplyId && reply.text.isNotBlank()) {
            liveText = reply.text
        }
        if (reply?.role == Role.ASSISTANT && reply.id != autoId && reply.id != ignored &&
            (newCallReply || (!call && state.isStreaming && options.autoPlay))) {
            startPlayback(reply.id)
            autoId = reply.id
        }
        if (autoId != null) {
            if (reply == null || reply.id != autoId) stopPlayback()
            else feed(reply.text, !state.isStreaming)
        }
    }

    fun read(message: ChatMessage) {
        if (config?.read != true || recording || transcribing || call || !current().inSession() ||
            current().conversation?.messages?.contains(message) != true) return
        startPlayback(message.id)
        feed(message.text, true)
    }

    private fun feed(text: String, final: Boolean) {
        chunks?.consume(text, final)?.forEach { queue?.trySend(it) }
        if (final) {
            queue?.close()
            autoId = null
        }
    }

    private fun startPlayback(id: String) {
        stopPlayback()
        if (!call) origin = current().conversation?.id
        speakingId = id
        val speech = Channel<String>(Channel.UNLIMITED)
        queue = speech
        chunks = SpeechChunks(config?.split ?: "punctuation")
        fun canPlay() = queue === speech && checkTarget() &&
            current().conversation?.messages?.any { it.id == id } == true
        playback = scope.launch {
            try {
                for (line in speech) {
                    if (!canPlay()) return@launch
                    val prefs = options
                    val bytes = if (config?.serverSpeech == true && !prefs.deviceSpeech)
                        service.synthesize(line, prefs.serverVoice) else null
                    if (!canPlay()) return@launch
                    audio.acquire(call)
                    audio.play(line, prefs.deviceVoice, prefs.speed, bytes, paused, ::level)
                }
            } catch (e: Exception) {
                if (e is CancellationException && e !is TimeoutCancellationException) throw e
                if (queue !== speech) return@launch
                if (call) disconnect("Playback unavailable. Check your voice settings.")
                else error = "Couldn’t play audio. Check your voice settings."
            } finally {
                speech.cancel()
                if (queue === speech) {
                    // A failed synthesis must not leave the streaming producer feeding a dead queue.
                    ignored = autoId ?: ignored
                    autoId = null
                    queue = null
                    chunks = null
                    paused.value = false
                    speakingId = null
                    if (!recording && !call) audio.releaseFocus()
                }
            }
        }
    }

    fun pause() {
        paused.value = !paused.value
        audio.pause(paused.value)
    }

    fun stopPlayback() {
        ignored = autoId ?: ignored
        autoId = null
        queue?.cancel()
        queue = null
        chunks = null
        playback?.cancel()
        speakingId = null
        paused.value = false
        if (!recording && !call) audio.releaseFocus()
    }

    fun toggleMute() {
        muted = !muted
        detector.reset()
        speakingModel = null
        speakingLanguage = null
        levels = List(42) { 0f }
        if (muted) bridge?.clear()
    }

    private fun clearRemote() {
        packets?.close()
        packets = null
        streamPlayer?.cancel()
        lastPacket?.cancel()
        remoteSpeaking = false
    }

    private fun handle(event: VoiceEvent) {
        when (event) {
            VoiceEvent.Ready -> online = true
            VoiceEvent.Disconnected -> disconnect("Connection lost")
            VoiceEvent.Interrupt -> clearRemote()
            is VoiceEvent.Speech -> {
                liveText = event.text
                if (event.role == Role.USER) question = event.text
                else if (question.isNotBlank()) {
                    if (origin == null && firstPrompt == null) firstPrompt = question
                    saveTurn(question, event.text, config?.realtimeModel.orEmpty())
                    question = ""
                }
            }
            is VoiceEvent.Audio -> {
                if (packets == null) {
                    val channel = Channel<ByteArray>(256)
                    packets = channel
                    streamPlayer = scope.launch {
                        try {
                            audio.playRealtime(channel.receiveAsFlow()) { sample ->
                                scope.launch {
                                    remoteSpeaking = true
                                    level(sample)
                                    lastPacket?.cancel()
                                    lastPacket = scope.launch { delay(250); remoteSpeaking = false }
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            disconnect("Playback unavailable")
                        }
                    }
                }
                if (packets?.trySend(event.pcm)?.isFailure == true) disconnect("Audio connection stalled")
            }
        }
    }

    val connecting get() = bridge != null && !online

    fun disconnect(reason: String) {
        val wasCall = call
        end()
        call = wasCall
        disconnected = wasCall
        error = reason
    }

    fun end() {
        epoch++
        call = false
        busyTurn = false
        initialEditor = null
        firstPrompt = null
        callReplyId = null
        dictationLeaf = null
        submittedDraft = null
        recording = false
        transcribing = false
        limitReached = false
        bufferingAudio = false
        resumingAudio = false
        disconnected = false
        capture?.cancel()
        transcription?.cancel()
        frames.clear()
        pendingAudio.clear()
        speakingModel = null
        speakingLanguage = null
        bridge?.close()
        bridge = null
        online = false
        clearRemote()
        question = ""
        liveText = ""
        stopPlayback()
        levels = List(42) { 0f }
    }

    fun dispose() {
        end()
        scope.cancel()
        audio.close()
    }
}
