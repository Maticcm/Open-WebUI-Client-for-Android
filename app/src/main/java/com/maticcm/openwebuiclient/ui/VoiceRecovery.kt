package com.maticcm.openwebuiclient.ui

import android.content.ClipData
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.UnsavedVoice
import kotlinx.coroutines.launch

@Composable
internal fun VoiceRecovery(unsaved: UnsavedVoice, busy: Boolean, dispatch: (ClientAction) -> Unit) {
    var reviewing by remember { mutableStateOf(false) }
    var discard by remember(unsaved) { mutableStateOf(false) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Voice messages pending", Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium)
        InkButton("Review", { reviewing = true }, filled = false)
    }
    if (discard) {
        InkDialog("Discard pending messages?", { discard = false }, "Discard",
            { dispatch(ClientAction.DiscardVoiceSave(unsaved)) }, enabled = !busy, destructive = true) {
            Text("This removes your local transcript. Messages already on the server will stay in chat history.")
        }
    } else if (reviewing) {
        InkSheet({ reviewing = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                SheetHeading("Pending voice messages") { reviewing = false }
                Text(when {
                    unsaved.uncertain -> "The server may have saved this chat. Refresh history and open it to check before creating another copy."
                    unsaved.retry -> "The save didn’t finish. Retry to check the chat and save any missing messages."
                    else -> "Open the original chat and branch to save these messages."
                }, style = MaterialTheme.typography.bodyMedium)
                Text("This copy is held in memory. Copy it before signing out or closing the app.",
                    Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (unsaved.retry) MenuAction("Retry save", {
                    reviewing = false
                    dispatch(ClientAction.RetryVoiceSave)
                }, Glyph.Refresh, enabled = !busy)
                MenuAction("Copy transcript", {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Voice transcript", unsaved.transcript)))
                    }
                }, Glyph.Copy)
                MenuAction("Discard local copy", { discard = true }, Glyph.Trash, enabled = !busy, destructive = true)
            }
        }
    }
}
