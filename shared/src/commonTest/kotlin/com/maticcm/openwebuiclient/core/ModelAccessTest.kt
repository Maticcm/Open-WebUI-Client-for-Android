package com.maticcm.openwebuiclient.core

import kotlin.test.*

class ModelAccessTest {
    private val a = ChatModel("a", "Alpha")
    private val b = ChatModel("b", "Beta")

    @Test fun neverRouteDraftThroughDifferentModel() {
        val state = ClientState(models = listOf(a), selectedModel = a, draft = "Unsent")
        val removed = state.reconcileModelAccess(emptyList())
        assertNull(removed.selectedModel)
        assertNull(removed.notice)
        val restored = removed.reconcileModelAccess(listOf(b))
        assertEquals("Unsent", restored.draft)
        assertNull(restored.selectedModel)
        assertNotNull(restored.notice)
        assertNull(restored.chooseAvailableModel(b).notice)
    }

    @Test fun refreshMetadataAndPreserveIndependentNotices() {
        val initial = ClientState(notice = "Upload paused").reconcileModelAccess(listOf(a))
        assertEquals(a, initial.selectedModel)
        val renamed = ChatModel("a", "Renamed")
        val updated = initial.reconcileModelAccess(listOf(b, renamed))
        assertEquals(renamed, updated.selectedModel)
        assertEquals("Upload paused", updated.notice)
    }
}
