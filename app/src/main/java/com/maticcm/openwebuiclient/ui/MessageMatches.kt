package com.maticcm.openwebuiclient.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ConversationMatches
import com.maticcm.openwebuiclient.core.ConversationSearch
import com.maticcm.openwebuiclient.core.ConversationSummary
import com.maticcm.openwebuiclient.core.SearchFailure
import com.maticcm.openwebuiclient.core.SearchResults
import kotlinx.coroutines.launch

internal val LocalConversationSearch = staticCompositionLocalOf<ConversationSearch?> { null }

@Composable
internal fun MessageMatch(
    chat: ConversationSummary,
    search: ConversationMatches,
    selected: Boolean,
    enabled: Boolean,
    onOpen: (String) -> Unit,
) {
    val snippet = key(search, chat.id) {
        produceState<String?>(null) { value = search.excerpt(chat.id) }.value
    }
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .selectable(selected, enabled = enabled, role = Role.Button) { onOpen(chat.id) }
            .heightIn(min = Layout.touchTarget).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp, androidx.compose.ui.Alignment.CenterVertically),
    ) {
        Text(chat.title.ifBlank { "Untitled chat" }, style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!snippet.isNullOrBlank()) {
            val excerpt = remember(snippet, search.query, colors.onSurface) {
                val hit = snippet.indexOf(search.query, ignoreCase = true)
                val cut = (hit - 32).coerceAtLeast(0)
                val start = if (cut > 0 && snippet[cut].isLowSurrogate()) cut - 1 else cut
                buildAnnotatedString {
                    if (start > 0) append("…")
                    val offset = length - start
                    append(snippet.substring(start))
                    if (hit >= 0) addStyle(SpanStyle(color = colors.onSurface, fontWeight = FontWeight.SemiBold),
                        hit + offset, hit + offset + search.query.length)
                }
            }
            Text(excerpt, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun SearchStatus(search: ConversationMatches, results: SearchResults, noHits: Boolean) {
    val scope = rememberCoroutineScope()
    val message = when (results.failure) {
        SearchFailure.DENIED -> "You don’t have permission to search messages."
        SearchFailure.UNSUPPORTED -> "Message search isn’t available on this server."
        SearchFailure.EXPIRED -> "Sign in again to search messages."
        SearchFailure.OFFLINE -> "Offline. Showing loaded results only."
        SearchFailure.FAILED -> "Couldn’t search messages."
        null -> when {
            results.loading || !results.started -> "Searching messages…"
            noHits && results.page.nextPage == null -> "No matching conversations."
            else -> null
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
        if (message != null) Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val retry = results.failure == SearchFailure.OFFLINE || results.failure == SearchFailure.FAILED
        if (!results.loading && (retry || results.failure == null && results.page.nextPage != null)) {
            InkButton(if (retry) "Retry" else "Load more", { scope.launch { search.next() } }, filled = false)
        }
    }
}
