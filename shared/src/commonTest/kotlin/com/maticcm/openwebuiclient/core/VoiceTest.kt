package com.maticcm.openwebuiclient.core

import kotlin.test.*

class VoiceTest {
    @Test fun recordingRequiresASignedInWritableEditorWithRoom() {
        val state = ClientState(destination = Destination.CHAT,
            activeProfile = ServerProfile("server", "Server", ServerEndpoint("https://example.test")),
            captureSessionId = "owner", fileUploadAllowed = true, selectedModel = ChatModel("voice", "Voice"))
        assertTrue(state.canAttachRecording())
        assertFalse(state.copy(captureSessionId = null).canAttachRecording())
        assertFalse(state.copy(fileUploadAllowed = false).canAttachRecording())
        assertFalse(state.copy(isBusy = true).canAttachRecording())
        assertFalse(state.copy(staleConversation = true).canAttachRecording())
        assertFalse(state.copy(pendingUserSave = true).canAttachRecording())
        assertFalse(state.copy(draftAttachments = List(MaxDraftAttachments) {
            ChatAttachment("$it", "file", "text/plain")
        }).canAttachRecording())
    }

    @Test fun retryIsBoundToOneEditorAndSession() = kotlinx.coroutines.test.runTest {
        val state = ClientState(destination = Destination.CHAT,
            activeProfile = ServerProfile("server", "Server", ServerEndpoint("https://example.test")),
            captureSessionId = "owner", fileUploadAllowed = true, selectedModel = ChatModel("voice", "Voice"))
        val source = RecordedAudioSource(listOf(byteArrayOf(1, 2)))
        val upload = ClientAction.AttachFiles("server", listOf(source), "owner", null)
        val pending = RecordingRetry(upload, state.sessionGeneration)
        assertTrue(pending.matches(state.copy(draft = "keep this")))
        assertFalse(pending.matches(state.copy(sessionGeneration = 2)))
        assertFalse(pending.matches(state.copy(captureSessionId = "another")))
        assertFalse(pending.matches(state.copy(activeProfile = null)))
        assertFalse(RecordingRetry(upload.copy(captureChatId = "other"), 0).matches(state))
        assertContentEquals(source.read().bytes, source.read().bytes)
        pending.dispose()
        assertFailsWith<ApiException> { source.read() }
    }

    @Test fun recordingOutlivesCaptureUntilUploadFinishes() = kotlinx.coroutines.test.runTest {
        val frames = mutableListOf(byteArrayOf(1, 2), byteArrayOf(3, 4))
        val source = RecordedAudioSource(frames)
        frames.clear()
        val file = source.read()
        assertEquals("audio/wav", file.contentType)
        assertEquals("Recording.wav", file.name)
        assertContentEquals(byteArrayOf(1, 2, 3, 4), file.bytes.copyOfRange(44, file.bytes.size))
        source.dispose()
        assertFailsWith<ApiException> { source.read() }
    }

    @Test fun longSpeechKeepsSurrogatePairsIntactAcrossRequests() {
        val text = "a".repeat(1799) + "💬" + "茶".repeat(1797) + "🌊" + "end"
        val parts = SpeechChunks("none").consume(text, true)
        assertEquals(text, parts.joinToString(""))
        assertTrue(parts.all { it.length in 1..1800 && !it.first().isLowSurrogate() && !it.last().isHighSurrogate() })
    }

    @Test fun speechPrefersWholeWordsAndKeepsTheNextStreamOffset() {
        val words = "word ".repeat(359).trimEnd()
        val paragraph = "$words unfinished sentence\n"
        val chunks = SpeechChunks("paragraphs")
        assertEquals(listOf(words, "unfinished sentence"), chunks.consume(paragraph + "next", false))
        assertEquals(listOf("next line"), chunks.consume(paragraph + "next line", true))
        assertTrue(chunks.consume(paragraph + "next line", true).isEmpty())
    }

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
