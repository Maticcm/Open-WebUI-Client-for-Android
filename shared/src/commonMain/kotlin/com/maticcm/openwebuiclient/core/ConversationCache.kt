package com.maticcm.openwebuiclient.core

/** Access only from the session owner. Memory only, never persisted in saved state. */
class ConversationCache(private val capacity: Int = 6, private val characterBudget: Long = 750_000) {
    private data class Snapshot(val conversation: Conversation, val savedAt: Long, val cost: Long)
    private val entries = linkedMapOf<String, Snapshot>()

    fun put(chat: Conversation, now: Long) {
        remove(chat.id)
        if (chat.id.isBlank() || chat.messages.size > 2000) return
        val cost = chat.messages.sumOf { message ->
            message.text.length.toLong() + message.reasoning.length +
                message.citations.sumOf { it.title.length.toLong() + (it.excerpt?.length ?: 0) + (it.url?.length ?: 0) } +
                message.attachments.sumOf { it.name.length.toLong() + it.id.length }
        }
        if (cost > characterBudget || capacity <= 0) return
        entries[chat.id] = Snapshot(chat, now, cost)
        while (entries.size > capacity || entries.values.sumOf { it.cost } > characterBudget) remove(entries.keys.first())
    }

    fun get(id: String, now: Long): Conversation? {
        val snapshot = entries.remove(id) ?: return null
        if (now - snapshot.savedAt !in 0L..900_000L) return null
        entries[id] = snapshot
        return snapshot.conversation
    }

    /** Only call after a complete active catalog read. Never extend a snapshot's offline lifetime. */
    fun reconcileActive(rows: List<ConversationSummary>) {
        if (entries.isEmpty()) return
        val stale = entries.keys.toMutableSet()
        for (row in rows) {
            val chat = entries[row.id]?.conversation ?: continue
            if (!row.archived && !chat.archived && row.updatedAt == chat.updatedAt &&
                row.title == chat.title && row.pinned == chat.pinned && row.folderId == chat.folderId
            ) stale.remove(row.id)
            if (stale.isEmpty()) return
        }
        stale.forEach(::remove)
    }

    fun remove(id: String) { entries.remove(id) }
    fun clear() { entries.clear() }
}
