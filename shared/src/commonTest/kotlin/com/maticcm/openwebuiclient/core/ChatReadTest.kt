package com.maticcm.openwebuiclient.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChatReadTest {
    private val chat = ConversationSummary("chat", "Title", updatedAt = 18, lastReadAt = 0)

    @Test fun activeUnknownAndArchivedRowsDoNotShowUnreadIndicators() {
        assertTrue(chat.isUnread(null))
        assertFalse(chat.isUnread(chat.id))
        assertFalse(chat.copy(lastReadAt = null).isUnread(null))
        assertFalse(chat.copy(archived = true).isUnread(null))
        assertTrue(chat.copy(updatedAt = null).isUnread("other"))
    }

    @Test fun newActivityAfterServerReadTimeRestoresTheIndicator() {
        val read = chat.markedRead()
        assertEquals(chat.copy(lastReadAt = 18), read)
        assertFalse(read.isUnread(null))
        assertTrue(read.copy(updatedAt = 19).isUnread(null))
        assertFalse(read.copy(updatedAt = 17).isUnread(null))
    }

    @Test fun bulkReadPreservesArchiveAndFolderMembership() {
        val archived = chat.copy(archived = true)
        val pinned = chat.copy(pinned = true, folderId = "group")
        assertEquals(archived, archived.markedRead())
        assertEquals(pinned.copy(lastReadAt = 18), pinned.markedRead())
    }
}
