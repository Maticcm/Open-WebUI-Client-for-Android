package com.maticcm.openwebuiclient.core

/** A ranked page for a single authenticated search. Never merge across queries or users. */
data class ChatSearchPage(
    val chats: List<ConversationSummary> = emptyList(),
    val nextPage: Int? = null,
) {
    fun append(page: ChatSearchPage): ChatSearchPage {
        val merged = (chats + page.chats).distinctBy { it.id }
        // Some older proxies ignore the page parameter. Stop on a repeated page.
        return ChatSearchPage(merged, page.nextPage.takeIf { merged.size > chats.size })
    }

    companion object {
        /** Open WebUI v0.13.5 and v0.14.0 both paginate this route by 60 raw rows. */
        fun fromServer(rows: List<ConversationSummary>, page: Int): ChatSearchPage {
            val next = if (rows.size >= 60 && page < Int.MAX_VALUE) page + 1 else null
            return ChatSearchPage(rows.distinctBy { it.id }, next)
        }
    }
}

interface ChatSearchGateway {
    suspend fun searchChats(
        server: ServerEndpoint,
        token: String,
        query: String,
        page: Int = 1,
    ): ChatSearchPage

    /** Nullable server-supplied plain text. A title-only match need not include a snippet. */
    suspend fun searchSnippet(server: ServerEndpoint, token: String, id: String, query: String): String?
}
