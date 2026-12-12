package com.maticcm.openwebuiclient

import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.ui.PromptImportJournal
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class PromptImportJournalTest {
    @Test fun countsSurviveNewInstancesAndAreIsolatedBySession() {
        val owner = UUID.randomUUID().toString()
        val other = UUID.randomUUID().toString()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val first = PromptImportJournal(context)
        try {
            assertTrue(first.save(owner, 0, 3))
            val restored = PromptImportJournal(context)
            assertEquals(PromptImportJournal.Pending(0, 3), restored.read(owner))
            assertNull(restored.read(other))
            assertTrue(restored.save(owner, 2, 3))
            assertEquals(PromptImportJournal.Pending(2, 3), PromptImportJournal(context).read(owner))
            assertTrue(restored.clear(owner))
            assertNull(first.read(owner))
        } finally { first.clear(owner); first.clear(other) }
    }
}
