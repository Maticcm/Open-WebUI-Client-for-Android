package com.maticcm.openwebuiclient.core

import kotlinx.serialization.Serializable
import kotlin.math.sqrt

@Serializable
data class VoicePreferences(
    val language: String = "",
    val autoSend: Boolean = false,
    val autoPlay: Boolean = false,
    val deviceSpeech: Boolean = false,
    val serverVoice: String = "",
    val deviceVoice: String = "",
    val speed: Float = 1f,
    val silenceMs: Int = 900,
    val realtime: Boolean = false,
)

data class VoiceConfig(
    val dictate: Boolean,
    val read: Boolean,
    val call: Boolean,
    val serverSpeech: Boolean,
    val voices: Map<String, String>,
    val split: String,
    val realtimeModel: String?,
    val defaults: VoicePreferences,
)

interface VoiceService {
    suspend fun configuration(): VoiceConfig
    suspend fun transcribe(wav: ByteArray, language: String): String
    suspend fun synthesize(input: String, voice: String): ByteArray
    fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit): VoiceBridge
}

interface VoiceBridge {
    fun append(pcm: ByteArray)
    fun clear()
    fun close()
}

sealed interface VoiceEvent {
    data object Ready : VoiceEvent
    data object Disconnected : VoiceEvent
    data object Interrupt : VoiceEvent
    data class Audio(val pcm: ByteArray) : VoiceEvent
    data class Speech(val text: String, val role: Role) : VoiceEvent
}

fun audioLevel(pcm: ByteArray): Float {
    if (pcm.size < 2) return 0f
    var energy = 0.0
    for (i in 0 until pcm.size - 1 step 2) {
        val sample = ((pcm[i].toInt() and 255) or (pcm[i + 1].toInt() shl 8)) / 32768.0
        energy += sample * sample
    }
    return sqrt(energy / (pcm.size / 2)).toFloat()
}

/** Twenty millisecond frames. Keep the onset, reject short clicks and bound every turn. */
class TurnDetector(private val silenceMs: Int) {
    private val frames = ArrayDeque<ByteArray>()
    private var voiced = 0
    private var quiet = 0
    var speaking = false
        private set

    fun push(frame: ByteArray, level: Float): List<ByteArray>? {
        frames.addLast(frame)
        if (level >= .016f) {
            voiced++
            quiet = 0
        } else {
            quiet++
            if (quiet >= 3) voiced = 0
        }
        if (voiced >= 6) speaking = true
        if (!speaking && frames.size > 14) frames.removeFirst()
        if (speaking && (quiet * 20 >= silenceMs || frames.size >= 3000)) {
            val result = frames.toList()
            reset()
            return result
        }
        return null
    }

    fun reset() {
        frames.clear()
        speaking = false
        quiet = 0
        voiced = 0
    }
}

fun waveFile(frames: List<ByteArray>, rate: Int = 16000): ByteArray {
    val size = frames.sumOf { it.size }
    val out = ByteArray(44 + size)
    var at = 0
    fun put(n: Int, bytes: Int = 4) {
        repeat(bytes) { out[at++] = (n ushr (8 * it)).toByte() }
    }
    fun label(value: String) { value.forEach { out[at++] = it.code.toByte() } }
    label("RIFF"); put(size + 36); label("WAVEfmt "); put(16)
    put(1, 2); put(1, 2); put(rate); put(rate * 2); put(2, 2); put(16, 2)
    label("data"); put(size)
    frames.forEach { it.copyInto(out, at); at += it.size }
    return out
}

class SpeechChunks(private val split: String) {
    private var offset = 0
    fun consume(text: String, final: Boolean): List<String> {
        val parts = mutableListOf<String>()
        while (offset < text.length) {
            val rest = text.substring(offset)
            val boundary = when (split) {
                "punctuation" -> Regex("""[.!?。！？](?:\s+|(?=[^\x00-\x7F]))|\n+""").find(rest)
                "paragraphs", "paragraph" -> Regex("""\n+""").find(rest)
                else -> null
            }
            val length = boundary?.range?.last?.plus(1) ?: if (final) rest.length else break
            val clean = rest.take(length).replace(Regex("""[*_#\x60]"""), "").trim()
            if (clean.isNotEmpty()) parts.addAll(clean.chunked(1800))
            offset += length
        }
        return parts
    }
}
