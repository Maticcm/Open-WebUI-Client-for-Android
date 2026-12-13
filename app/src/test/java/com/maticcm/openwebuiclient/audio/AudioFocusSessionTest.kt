package com.maticcm.openwebuiclient.audio

import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AudioFocusSessionTest {
    private val requests = mutableListOf<AudioManager.OnAudioFocusChangeListener>()
    private val abandoned = mutableListOf<AudioManager.OnAudioFocusChangeListener>()
    private val posted = ArrayDeque<() -> Unit>()
    private var interruptions = 0
    private var granted = true
    private val focus = AudioFocusSession(
        request = { requests += it; granted },
        abandon = { abandoned += it },
        post = { posted.addLast(it) },
        interrupted = { interruptions++ },
    )

    private fun drain() {
        while (posted.isNotEmpty()) posted.removeFirst().invoke()
    }

    @Test fun queuedLossFromStoppedPlaybackCannotDisconnectNextCall() {
        focus.acquire()
        requests.single().onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        focus.release()
        focus.acquire()
        drain()
        assertEquals(0, interruptions)
    }

    @Test fun lateSystemCallbackFromPreviousCallIsIgnored() {
        focus.acquire()
        val previous = requests.single()
        focus.release()
        focus.acquire()
        previous.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        drain()
        assertEquals(0, interruptions)
        requests.last().onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        drain()
        assertEquals(1, interruptions)
    }

    @Test fun failedRequestCanRetryAndRepeatedSentencesReuseFocus() {
        granted = false
        assertThrows(IllegalStateException::class.java) { focus.acquire() }
        granted = true
        focus.acquire()
        focus.acquire()
        requests.last().onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        drain()
        assertEquals(0, interruptions)
        focus.release()
        focus.release()
        assertEquals(2, requests.size)
        assertEquals(listOf(requests.last()), abandoned)
    }
}
