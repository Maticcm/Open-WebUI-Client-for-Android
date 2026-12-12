package com.maticcm.openwebuiclient.core

import kotlin.test.*

class VoiceTest {
    @Test fun silenceDoesNotStartATurnAndVoicedOnsetIsPreserved() {
        val vad = TurnDetector(500)
        val frame = ByteArray(640)
        repeat(300) { assertNull(vad.push(frame, 0f)) }
        repeat(2) { assertNull(vad.push(frame, .3f)) }
        repeat(25) { assertNull(vad.push(frame, 0f)) }
        assertFalse(vad.speaking)
        repeat(8) { assertNull(vad.push(frame, .2f)) }
        assertTrue(vad.speaking)
        repeat(24) { assertNull(vad.push(frame, 0f)) }
        assertTrue(assertNotNull(vad.push(frame, 0f)).size > 33)
        assertFalse(vad.speaking)
    }

    @Test fun waveIsPcm16MonoWithExactPayload() {
        val raw = byteArrayOf(0, -128, 0, 0)
        val encoded = waveFile(listOf(raw))
        assertEquals("RIFF", encoded.decodeToString(0, 4))
        assertEquals("WAVE", encoded.decodeToString(8, 12))
        assertEquals(4, encoded[40].toInt())
        assertContentEquals(raw, encoded.copyOfRange(44, 48))
        assertEquals(.7071f, audioLevel(raw), .001f)
        assertEquals(0f, audioLevel(ByteArray(640)))
    }

    @Test fun streamedSentencesAreNotPlayedTwice() {
        val split = SpeechChunks("punctuation")
        assertTrue(split.consume("The cost is 1.", false).isEmpty())
        assertEquals(listOf("The cost is 1.50."), split.consume("The cost is 1.50. More", false))
        assertEquals(listOf("More"), split.consume("The cost is 1.50. More", true))
        assertTrue(split.consume("The cost is 1.50. More", true).isEmpty())
        val full = SpeechChunks("none")
        assertTrue(full.consume("One. Two.", false).isEmpty())
        assertEquals(listOf("One. Two."), full.consume("One. Two.", true))
    }
}
