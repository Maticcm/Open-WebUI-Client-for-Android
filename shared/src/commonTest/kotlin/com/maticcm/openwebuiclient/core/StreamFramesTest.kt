package com.maticcm.openwebuiclient.core

import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class StreamFramesTest {
    @Test fun aPauseDoesNotStrandTheLastUpdate() = runTest {
        val frames = mutableListOf<Pair<Long, Int>>()
        var received = 1
        val gate = StreamFrames(this, testScheduler.timeSource) { frames += currentTime to received }
        gate.changed()
        assertEquals(listOf(0L to 1), frames)
        delay(1)
        repeat(5_000) {
            received++
            gate.changed()
        }
        delay(1_000)
        assertEquals(listOf(0L to 1, 40L to 5001), frames)
        gate.finish()
    }

    @Test fun finishBeforeTheNextTickFlushesOnce() = runTest {
        var count = 0
        val gate = StreamFrames(this, testScheduler.timeSource) { count++ }
        gate.changed()
        gate.changed()
        gate.finish()
        assertEquals(2, count)
        delay(100)
        assertEquals(2, count)
    }

    @Test fun sustainedTrafficDoesNotRestartTheTimerOrDropTheTail() = runTest {
        val frames = mutableListOf<Pair<Long, Int>>()
        var received = 0
        val gate = StreamFrames(this, testScheduler.timeSource) { frames += currentTime to received }
        repeat(1_000) {
            received++
            gate.changed()
            delay(1)
        }
        gate.finish()
        advanceUntilIdle()
        assertEquals(26, frames.size)
        assertEquals(1_000L to 1_000, frames.last())
        assertTrue(frames.zipWithNext().all { (a, b) -> b.first - a.first == 40L && b.second > a.second })
    }

    @Test fun cancellationDiscardsPendingCallback() = runTest {
        var count = 0
        val job = launch {
            val gate = StreamFrames(this, testScheduler.timeSource) { count++ }
            gate.changed()
            gate.changed()
            awaitCancellation()
        }
        runCurrent()
        job.cancelAndJoin()
        delay(100)
        assertEquals(1, count)
    }
}
