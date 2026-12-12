package com.maticcm.openwebuiclient.core

/** Read-only Workspace access for one authenticated session. Keep template contents in memory. */
interface PromptLibrary {
    suspend fun page(filter: PromptFilter = PromptFilter(), number: Int = 1): PromptPage
    suspend fun tags(): List<String>
    suspend fun detail(id: String): WorkspacePrompt
}

enum class PromptView { ALL, CREATED, SHARED }
enum class PromptOrder { UPDATED, CREATED, NAME }

data class PromptFilter(
    val query: String = "",
    val tag: String = "",
    val view: PromptView = PromptView.ALL,
    val order: PromptOrder = PromptOrder.UPDATED,
    val ascending: Boolean = false,
)

data class PromptSummary(
    val id: String,
    val name: String,
    /** Display format includes the leading slash. */
    val command: String,
    val author: String? = null,
    val tags: List<String> = emptyList(),
    val active: Boolean = true,
    val writable: Boolean = false,
    val updatedAt: Long? = null,
    val preview: String = "",
)

/** Raw template text, including variables, is never evaluated by the library. */
data class WorkspacePrompt(val summary: PromptSummary, val content: String)

data class PromptPage(
    val items: List<PromptSummary> = emptyList(),
    val total: Int = 0,
    val nextPage: Int? = null,
) {
    /** Retain server ordering across page boundaries even when prompts are edited during a search. */
    fun append(other: PromptPage): PromptPage {
        val merged = (items + other.items).distinctBy { it.id }
        return PromptPage(merged, other.total, other.nextPage?.takeIf { merged.size > items.size })
    }

    companion object {
        // Both 0.13.5 and 0.14.0 use a fixed PAGE_ITEM_COUNT in routers/prompts.py.
        private const val PAGE_SIZE = 30

        fun fromServer(items: List<PromptSummary>, total: Int, number: Int): PromptPage {
            require(number > 0 && total >= 0)
            val more = items.isNotEmpty() && number.toLong() * PAGE_SIZE < total
            return PromptPage(items.distinctBy { it.id }, total, if (more) number + 1 else null)
        }
    }
}
