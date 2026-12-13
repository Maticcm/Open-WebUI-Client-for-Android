package com.maticcm.openwebuiclient.audio

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PcmFrameReaderTest {
    @Test fun combinesPartialReadsAndTemporarySilence() = runBlocking {
        val frame = ByteArray(4)
        val counts = ArrayDeque(listOf(2, 0, 2))
        var clock = 0L
        readPcmFrame(frame, { bytes, offset, _ ->
            val count = counts.removeFirst()
            repeat(count) { bytes[offset + it] = (offset + it + 1).toByte() }
            count
        }, { clock }, { clock += 10 })
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), frame)
    }

    @Test fun persistentSilenceAndInvalidReadFail() {
        var clock = 0L
        assertThrows(IllegalStateException::class.java) {
            runBlocking { readPcmFrame(ByteArray(4), { _, _, _ -> 0 }, { clock }, { clock += 1_000 }) }
        }
        assertThrows(IllegalStateException::class.java) {
            runBlocking { readPcmFrame(ByteArray(4), { _, _, _ -> -1 }, { 0 }, {}) }
        }
        assertThrows(IllegalStateException::class.java) {
            runBlocking { readPcmFrame(ByteArray(4), { _, _, _ -> 5 }, { 0 }, {}) }
        }
    }

    @Test fun cancellationInterruptsWaitingForAudio() = runBlocking {
        val waiting = CompletableDeferred<Unit>()
        val job = launch {
            readPcmFrame(ByteArray(4), { _, _, _ -> 0 }, { 0 }, {
                waiting.complete(Unit)
                awaitCancellation()
            })
        }
        withTimeout(1_000) { waiting.await() }
        withTimeout(1_000) { job.cancelAndJoin() }
    }
}
