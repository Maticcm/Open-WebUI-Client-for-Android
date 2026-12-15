package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.*

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AttachmentProcessingTest {
    @Test fun onlyCompletedReceiptsCanBeSent() {
        val file = ChatAttachment("receipt", "document.txt", "text/plain", processing = true)
        val editor = ClientState(selectedModel = ChatModel("model", "Model"), fileUploadAllowed = true,
            draftAttachments = listOf(file))
        assertFalse(editor.attachmentsSupported)
        assertFalse(editor.canAttachImages)
        assertTrue(editor.copy(draftAttachments = listOf(file.copy(processing = false))).attachmentsSupported)
    }

    @Test fun receiptCanFinishWithoutPolling() = runTest {
        awaitAttachmentProcessing("completed") { error("unexpected poll") }
        assertFailsWith<ApiException> { awaitAttachmentProcessing("failed") { error("unexpected poll") } }
    }

    @Test fun finalPollCanSucceed() = runTest {
        var requests = 0
        awaitAttachmentProcessing(null) { if (++requests == 60) "completed" else "pending" }
        assertEquals(60, requests)
        assertEquals(60_000L, testScheduler.currentTime)
    }

    @Test fun finalFailureIsDistinctFromTimeout() = runTest {
        for (status in listOf("failed", "pending", "not_found")) {
            var requests = 0
            val error = assertFailsWith<ApiException> {
                awaitAttachmentProcessing("pending") { if (++requests == 60) status else "pending" }
            }
            assertEquals(60, requests)
            when (status) {
                "failed" -> assertTrue(error.message.orEmpty().contains("could not process"))
                "pending" -> assertTrue(error.message.orEmpty().contains("still processing"))
                else -> assertEquals(404, error.status)
            }
        }
    }

    @Test fun cancellationStopsFurtherPolling() = runTest {
        var requests = 0
        val job = launch { awaitAttachmentProcessing("pending") { requests++; "pending" } }
        testScheduler.advanceTimeBy(1_500)
        job.cancelAndJoin()
        assertEquals(1, requests)
    }
}
