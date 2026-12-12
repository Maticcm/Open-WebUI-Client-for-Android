package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An authenticated search scope. Its caller owns the session and cancels work on dismissal. */
interface ConversationSearch {
    suspend fun page(query: String, number: Int): ChatSearchPage
    suspend fun snippet(query: String, id: String): String?
}

enum class SearchFailure { OFFLINE, DENIED, UNSUPPORTED, EXPIRED, FAILED }

data class SearchResults(
    val page: ChatSearchPage = ChatSearchPage(),
    val loading: Boolean = false,
    val failure: SearchFailure? = null,
    val started: Boolean = false,
)

/** One instance per query and account. Never retain results on disk or mix different sessions. */
class ConversationMatches(private val service: ConversationSearch, val query: String) {
    private val mutable = MutableStateFlow(SearchResults())
    val state = mutable.asStateFlow()
    private val snippets = linkedMapOf<String, String?>()

    suspend fun next() {
        val before = mutable.value
        if (before.loading || query.isBlank()) return
        val number = if (!before.started) 1 else before.page.nextPage ?: return
        if (!mutable.compareAndSet(before, before.copy(loading = true, failure = null))) return
        try {
            if (number == 1 && before.failure == null) delay(200)
            val page = service.page(query, number)
            currentCoroutineContext().ensureActive()
            mutable.value = SearchResults(before.page.append(page), started = true)
        } catch (cancelled: CancellationException) {
            mutable.value = before
            throw cancelled
        } catch (error: ApiException) {
            val failure = when {
                error.offline -> SearchFailure.OFFLINE
                error.status == 401 -> SearchFailure.EXPIRED
                error.status == 403 -> SearchFailure.DENIED
                error.status == 404 || error.status == 405 -> SearchFailure.UNSUPPORTED
                else -> SearchFailure.FAILED
            }
            mutable.value = before.copy(failure = failure)
        }
    }

    /** Access on the UI dispatcher. Transient errors are not cached as empty matches. */
    suspend fun excerpt(id: String): String? {
        if (id in snippets) return snippets[id]
        if (state.value.page.chats.none { it.id == id }) return null
        return try {
            val value = service.snippet(query, id)?.take(1000)?.replace(Regex("""\s+"""), " ")?.trim()
            currentCoroutineContext().ensureActive()
            if (snippets.size >= 96) snippets.remove(snippets.keys.first())
            snippets[id] = value
            value
        } catch (_: ApiException) {
            null
        }
    }
}

fun SearchResults.additionalChats(local: List<ConversationSummary>, byName: Boolean): List<ConversationSummary> {
    if (page.chats.isEmpty()) return emptyList()
    val shown = local.mapTo(mutableSetOf()) { it.id }
    val other = page.chats.filterNot { it.id in shown }
    return if (byName) other.sortedBy { it.title.lowercase() } else other
}
