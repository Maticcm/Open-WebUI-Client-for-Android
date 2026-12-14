package com.maticcm.openwebuiclient.core

import kotlin.test.*

class HistoryIndexTest {
    private val cutoff = HistoryCutoffs(100, 90, 50, 20)
    private val folder = ChatFolder("work", "Design")

    @Test fun localBoundariesPinningAndMissingFolders() {
        val chats = listOf(100L, 90L, 50L, 20L, 19L, 0L).map {
            ConversationSummary("$it", "Chat $it", folderId = "missing", updatedAt = it)
        }
        val pin = ConversationSummary("pin", "Pinned", pinned = true, folderId = "work")
        val index = HistoryIndex(chats.reversed() + pin, listOf(folder), cutoff)
        assertEquals(HistoryPeriod.entries.toList(), index.groups().keys.toList())
        assertEquals(chats, index.groups().values.flatten())
        assertEquals(listOf(pin), index.pinned)
        assertTrue(index.chatsIn("work").isEmpty())
    }

    @Test fun cyclesAndOrphansRemainReachableOnce() {
        val folders = listOf(folder, ChatFolder("child", "Nested", "work"),
            ChatFolder("a", "A", "b"), ChatFolder("b", "B", "a"), ChatFolder("lost", "Lost", "gone"))
        val index = HistoryIndex(emptyList(), folders, cutoff)
        assertEquals(3, index.visibleFolders(emptySet()).size)
        assertEquals(folders.size, index.visibleFolders(setOf("work", "a", "b")).size)
        assertEquals(5, index.tree.distinctBy { it.folder.id }.size)
    }

    @Test fun largeHistoryMatchesWordsAcrossTitleAndFolder() {
        val chats = List(10001) { ConversationSummary("$it", "Topic $it", folderId = folder.id) }
        val index = HistoryIndex(chats, listOf(folder), cutoff, alphabetical = true)
        assertEquals(listOf(chats.last()), index.search("  DESIGN  10000 "))
        assertEquals(10001, index.chatsIn("work").size)
        assertTrue(index.groups().isEmpty())
    }

    @Test fun recencyDoesNotExtendOfflineLifetime() {
        val cache = ConversationCache(2)
        fun chat(id: String) = Conversation(id, id, emptyList())
        cache.put(chat("a"), 10)
        cache.put(chat("b"), 20)
        assertEquals(chat("a"), cache.get("a", 30))
        cache.put(chat("c"), 40)
        assertNull(cache.get("b", 50))
        assertNull(cache.get("a", 900011))
        cache.clear()
        assertNull(cache.get("c", 900012))
    }

    @Test fun catalogRefreshRetainsOnlyUnchangedActiveSnapshotsWithoutRenewal() {
        val cache = ConversationCache()
        val chat = Conversation("a", "Title", emptyList(), updatedAt = 19)
        listOf("a", "removed", "renamed", "edited", "moved", "archived").forEach {
            cache.put(chat.copy(id = it), 0)
        }
        val row = ConversationSummary("a", "Title", updatedAt = 19)
        cache.reconcileActive(listOf(row, row.copy(id = "renamed", title = "Other"),
            row.copy(id = "edited", updatedAt = 20), row.copy(id = "moved", folderId = "work"),
            row.copy(id = "archived", archived = true)))
        assertEquals(chat, cache.get("a", 900_000))
        assertNull(cache.get("a", 900_001))
        listOf("removed", "renamed", "edited", "moved", "archived").forEach {
            assertNull(cache.get(it, 100))
        }
        cache.put(chat, 10)
        cache.reconcileActive(emptyList())
        assertNull(cache.get("a", 11))
    }

    @Test fun rejectedReplacementNeverResurrectsOldContent() {
        val cache = ConversationCache(characterBudget = 4)
        val chat = Conversation("a", "A", emptyList())
        cache.put(chat, 0)
        cache.put(chat.copy(messages = listOf(ChatMessage("1", Role.USER, "12345"))), 1)
        assertNull(cache.get("a", 2))
        cache.put(chat, 3)
        cache.remove(chat.id)
        assertNull(cache.get("a", 4))
    }
}
