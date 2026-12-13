package com.maticcm.openwebuiclient.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.*
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.media.audiofx.Visualizer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal class AndroidAudio(private val context: Context, private val interrupted: () -> Unit) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val focus = AudioManager.OnAudioFocusChangeListener {
        if (it < 0) Handler(Looper.getMainLooper()).post { interrupted() }
    }
    private var held = false
    private var oldMode: Int? = null
    private var oldSpeakerphone: Boolean? = null
    private var player: MediaPlayer? = null
    var audible by mutableStateOf(false)
        private set
    private val engineReady = CompletableDeferred<Boolean>()
    private val engine by lazy {
        TextToSpeech(context) { engineReady.complete(it == TextToSpeech.SUCCESS) }
    }
    private var initialized = false
    private val attributes = AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .setUsage(AudioAttributes.USAGE_MEDIA).build()

    @Suppress("DEPRECATION")
    fun acquire(call: Boolean) {
        if (!held) {
            held = manager.requestAudioFocus(focus, AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            check(held)
        }
        if (call && oldMode == null) {
            oldMode = manager.mode
            if (Build.VERSION.SDK_INT < 31) oldSpeakerphone = manager.isSpeakerphoneOn
            manager.mode = AudioManager.MODE_IN_COMMUNICATION
        }
    }

    fun routes(): Map<Int, String> = if (Build.VERSION.SDK_INT >= 31) {
        manager.availableCommunicationDevices.associate {
            it.id to when (it.type) {
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth headset"
                else -> it.productName.toString()
            }
        }
    } else mapOf(0 to "Automatic", 1 to "Speaker")

    @Suppress("DEPRECATION")
    fun route(id: Int) {
        if (Build.VERSION.SDK_INT >= 31) {
            check(manager.setCommunicationDevice(manager.availableCommunicationDevices.first { it.id == id }))
        } else manager.isSpeakerphoneOn = id == 1
    }

    @Suppress("DEPRECATION")
    fun releaseFocus() {
        oldMode?.let {
            if (Build.VERSION.SDK_INT >= 31) manager.clearCommunicationDevice()
            else oldSpeakerphone?.let { previous -> manager.isSpeakerphoneOn = previous }
            manager.mode = it
        }
        oldMode = null
        oldSpeakerphone = null
        if (held) manager.abandonAudioFocus(focus)
        held = false
    }

    fun capture(rate: Int): Flow<ByteArray> = flow {
        check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val channel = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val frameSize = rate / 50 * 2
        val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate, channel, encoding,
            maxOf(AudioRecord.getMinBufferSize(rate, channel, encoding), frameSize * 8))
        val effects = mutableListOf<android.media.audiofx.AudioEffect>()
        try {
            check(recorder.state == AudioRecord.STATE_INITIALIZED)
            if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(recorder.audioSessionId)?.let(effects::add)
            if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(recorder.audioSessionId)?.let(effects::add)
            effects.forEach { it.enabled = true }
            recorder.startRecording()
            check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            while (currentCoroutineContext().isActive) {
                val frame = ByteArray(frameSize)
                var offset = 0
                val frameStarted = SystemClock.elapsedRealtime()
                while (offset < frameSize) {
                    currentCoroutineContext().ensureActive()
                    val count = recorder.read(frame, offset, frameSize - offset, AudioRecord.READ_NON_BLOCKING)
                    check(count >= 0)
                    if (count == 0) {
                        check(SystemClock.elapsedRealtime() - frameStarted < 5_000) { "Microphone stopped delivering audio" }
                        delay(10)
                        continue
                    }
                    offset += count
                }
                emit(frame)
            }
        } finally {
            try {
                effects.forEach { effect ->
                    try { effect.release() } catch (_: RuntimeException) { /* Continue releasing the recorder. */ }
                }
            } finally {
                recorder.release()
            }
        }
    }.flowOn(Dispatchers.IO).buffer(4)

    private suspend fun ready(): TextToSpeech {
        initialized = true
        val speech = engine
        check(withTimeout(10000) { engineReady.await() })
        return speech
    }

    suspend fun voices() = withContext(Dispatchers.IO) {
        ready().voices.orEmpty().filterNot { it.isNetworkConnectionRequired }.sortedBy { it.locale.displayName }
            .associate { it.name to (it.locale.displayName + " · " + it.name) }
    }

    private suspend fun synthesize(text: String, voice: String, file: File) {
        val tts = ready()
        val chosen = tts.voices?.find { it.name == voice } ?: tts.defaultVoice
        if (chosen != null) tts.voice = chosen
        val id = UUID.randomUUID().toString()
        val done = CompletableDeferred<Unit>()
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) = Unit
            override fun onDone(utteranceId: String) { if (utteranceId == id) done.complete(Unit) }
            @Deprecated("Android TTS callback")
            override fun onError(utteranceId: String) {
                if (utteranceId == id) done.completeExceptionally(IllegalStateException())
            }
        })
        try {
            check(tts.synthesizeToFile(text, null, file, id) == TextToSpeech.SUCCESS)
            withTimeout(45000) { done.await() }
        } finally {
            if (!done.isCompleted) tts.stop()
        }
    }

    val isPlaying get() = player?.isPlaying == true

    fun pause(paused: Boolean) {
        player?.let {
            if (paused) it.pause() else it.start()
            audible = !paused
        }
    }

    fun attributesForPlayback(): AudioAttributes = if (oldMode == null) attributes else
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    suspend fun play(text: String, voice: String, speed: Float, bytes: ByteArray?, paused: StateFlow<Boolean>, level: (Float) -> Unit) {
        val file = File.createTempFile("spoken-", ".audio", context.cacheDir)
        val media = MediaPlayer()
        var meter: Visualizer? = null
        try {
            withContext(Dispatchers.IO) {
                if (bytes == null) synthesize(text, voice, file) else file.writeBytes(bytes)
                media.setAudioAttributes(attributesForPlayback())
                media.setDataSource(file.path)
                media.prepare()
            }
            val done = CompletableDeferred<Unit>()
            media.setOnCompletionListener { done.complete(Unit) }
            media.setOnErrorListener { _, _, _ -> done.completeExceptionally(IllegalStateException()); true }
            paused.first { !it }
            if (oldMode != null && context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                // Capture only this player's session. Some devices do not offer the effect.
                runCatching {
                    meter = Visualizer(media.audioSessionId)
                    meter?.captureSize = Visualizer.getCaptureSizeRange().first()
                    meter?.enabled = true
                }.onFailure { meter?.release(); meter = null }
            }
            player = media
            media.playbackParams = PlaybackParams().setSpeed(speed.coerceIn(.5f, 2f))
            media.start()
            audible = true
            coroutineScope {
                val analyzer = meter
                val monitor = if (analyzer != null) launch(Dispatchers.IO) {
                    val samples = ByteArray(analyzer.captureSize)
                    while (isActive) {
                        if (analyzer.getWaveForm(samples) != Visualizer.SUCCESS) break
                        val peak = samples.maxOf { kotlin.math.abs((it.toInt() and 255) - 128) } / 128f
                        withContext(Dispatchers.Main) { level(peak * .2f) }
                        delay(40)
                    }
                } else null
                try { done.await() } finally { monitor?.cancel() }
            }
        } finally {
            if (player === media) {
                player = null
                audible = false
            }
            meter?.release()
            media.release()
            file.delete()
        }
    }

    suspend fun playRealtime(packets: Flow<ByteArray>, level: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val format = AudioFormat.Builder().setSampleRate(24000).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        val track = AudioTrack.Builder().setAudioFormat(format).setAudioAttributes(attributesForPlayback())
            .setBufferSizeInBytes(maxOf(4800, AudioTrack.getMinBufferSize(24000, format.channelMask, format.encoding))).build()
        try {
            track.play()
            packets.collect { packet ->
                var start = 0
                while (start < packet.size) {
                    ensureActive()
                    val end = minOf(start + 960, packet.size)
                    level(com.maticcm.openwebuiclient.core.audioLevel(packet.copyOfRange(start, end)))
                    val n = track.write(packet, start, end - start)
                    check(n > 0)
                    start += n
                }
            }
        } finally {
            track.pause()
            track.flush()
            track.release()
        }
    }

    fun close() {
        releaseFocus()
        if (initialized) engine.shutdown()
    }
}
