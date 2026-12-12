package com.maticcm.openwebuiclient.ui

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.AttachmentInput
import com.maticcm.openwebuiclient.core.AttachmentSource
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.MaxAttachmentBytes
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private val DocumentTypes = arrayOf(
    "text/*", "application/pdf", "application/json", "application/rtf",
    "application/msword", "application/vnd.ms-excel", "application/vnd.ms-powerpoint",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/vnd.oasis.opendocument.text", "application/vnd.oasis.opendocument.spreadsheet",
)

@Composable
internal fun AttachmentMenu(state: ClientState, onAction: (ClientAction) -> Unit) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var pendingProfile by rememberSaveable { mutableStateOf<String?>(null) }
    var open by rememberSaveable { mutableStateOf(false) }
    var unavailable by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { files ->
        val profile = pendingProfile
        pendingProfile = null
        if (profile != null && files.isNotEmpty()) {
            val resolver = context.contentResolver
            onAction(ClientAction.AttachFiles(profile, files.distinct().map { uri -> DocumentSource(resolver, uri) }))
        }
    }

    fun launch(types: Array<String>) {
        open = false
        pendingProfile = state.activeProfile?.id
        try {
            picker.launch(types)
        } catch (_: ActivityNotFoundException) {
            pendingProfile = null
            unavailable = true
        }
    }

    if (state.canAttachFiles) Box {
        IconAction(Glyph.Plus, "Attach files", {
            focus.clearFocus()
            keyboard?.hide()
            open = true
        }, enabled = !state.isBusy, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        InkMenu(open, { open = false }) {
            AttachmentChoice(Glyph.Attach, "Upload Files") { launch(DocumentTypes) }
            if (state.canAttachImages) {
                AttachmentChoice(Glyph.Image, "Choose images") { launch(arrayOf("image/*")) }
            }
            Text("Files upload to your Open WebUI server.", Modifier.width(272.dp).padding(start = 38.dp, end = 12.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (unavailable) {
        InkDialog("File picker unavailable", { unavailable = false }, "OK", { unavailable = false }) {
            Text("Android could not find a file picker.")
        }
    }

}

@Composable
private fun AttachmentChoice(icon: Glyph, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = Layout.touchTarget).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(icon, size = 18.dp)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

private class DocumentSource(private val resolver: ContentResolver, private val uri: Uri) : AttachmentSource {
    override suspend fun read(): AttachmentInput = withContext(Dispatchers.IO) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw ApiException(null, "Choose a file using Android’s file picker.")
        try {
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }?.substringAfterLast('/')?.substringAfterLast('\\')?.filterNot(Char::isISOControl)?.take(160)
                ?.takeIf(String::isNotBlank) ?: "Attachment"
            val contentType = resolver.getType(uri)?.lowercase()
                ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
                ?: "application/octet-stream"
            val bytes = resolver.openInputStream(uri)?.use { stream ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    ensureActive()
                    val read = stream.read(buffer)
                    if (read < 0) break
                    if (output.size() + read > MaxAttachmentBytes) {
                        throw ApiException(null, "Each attachment must be 16 MB or smaller.")
                    }
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            } ?: throw ApiException(null, "The selected file could not be opened.")
            if (bytes.isEmpty()) throw ApiException(null, "The selected file is empty.")
            AttachmentInput(name, contentType, bytes)
        } catch (_: IOException) {
            throw ApiException(null, "The selected file could not be read.")
        } catch (_: SecurityException) {
            throw ApiException(null, "Android could not grant access to the selected file. Choose it again.")
        }
    }
}
