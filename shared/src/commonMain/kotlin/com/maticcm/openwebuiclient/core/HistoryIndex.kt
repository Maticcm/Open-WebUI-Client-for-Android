package com.maticcm.openwebuiclient.core

/** Boundaries are supplied in local time by the platform, including daylight-saving changes. */
data class HistoryCutoffs(val today: Long, val yesterday: Long, val week: Long, val month: Long)

enum class HistoryPeriod { TODAY, YESTERDAY, WEEK, MONTH, OLDER, UNKNOWN }

class HistoryIndex(entries: List<ConversationSummary>, folders: List<ChatFolder>, private val cutoffs: HistoryCutoffs, private val alphabetical: Boolean = false) {
    val foldersById = folders.associateBy { it.id }
    private val children = foldersById.values.groupBy { it.parentId }
    private val sorted = if (alphabetical) entries.sortedBy { it.title.lowercase() }
        else entries.sortedByDescending { it.updatedAt }
    val pinned = sorted.filter { it.pinned }
    private val unpinned = sorted.filterNot { it.pinned }
    private val filed = unpinned.groupBy { it.folderId }
    private val inbox = unpinned.filter { it.folderId !in foldersById }
    private val all = sorted

    fun chatsIn(folder: String) = filed[folder].orEmpty()

    fun groups(): Map<HistoryPeriod, List<ConversationSummary>> = inbox.groupBy {
        val time = it.updatedAt
        when {
            alphabetical || time == null || time <= 0 -> HistoryPeriod.UNKNOWN
            time >= cutoffs.today -> HistoryPeriod.TODAY
            time >= cutoffs.yesterday -> HistoryPeriod.YESTERDAY
            time >= cutoffs.week -> HistoryPeriod.WEEK
            time >= cutoffs.month -> HistoryPeriod.MONTH
            else -> HistoryPeriod.OLDER
        }
    }

    fun search(query: String, byName: Boolean): List<ConversationSummary> {
        val terms = query.trim().split(' ').filter(String::isNotEmpty)
        val matches = if (terms.isEmpty()) all else all.filter { entry ->
            val title = entry.title.ifBlank { "Untitled chat" }
            val folder = foldersById[entry.folderId]?.name.orEmpty()
            terms.all { title.contains(it, true) || folder.contains(it, true) }
        }
        return if (byName && !alphabetical) matches.sortedBy { it.title.lowercase() } else matches
    }

    data class Node(val folder: ChatFolder, val depth: Int)

    /** Walk iteratively so a malformed parent chain cannot overflow the stack or hide an orphan. */
    val tree: List<Node> by lazy {
        val seen = mutableSetOf<String>()
        val pending = ArrayDeque<Node>()
        val result = mutableListOf<Node>()
        fun visit(root: ChatFolder) {
            pending.add(Node(root, 0))
            while (pending.isNotEmpty()) {
                val node = pending.removeLast()
                if (!seen.add(node.folder.id)) continue
                result.add(node)
                children[node.folder.id].orEmpty().asReversed().forEach { pending.add(Node(it, node.depth + 1)) }
            }
        }
        foldersById.values.filter { it.parentId !in foldersById }.forEach(::visit)
        foldersById.values.filter { it.id !in seen }.forEach(::visit)
        result
    }

    fun visibleFolders(expanded: Set<String>): List<Node> {
        var depth = 0
        return tree.filter { node ->
            if (node.depth > depth) false else {
                depth = node.depth + if (node.folder.id in expanded) 1 else 0
                true
            }
        }
    }
}
