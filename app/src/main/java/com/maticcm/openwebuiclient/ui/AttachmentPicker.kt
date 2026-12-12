package com.maticcm.openwebuiclient.ui

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.AttachmentInput
import com.maticcm.openwebuiclient.core.AttachmentSource
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.MaxAttachmentBytes
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.File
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
    var pendingSession by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingConversation by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var open by rememberSaveable { mutableStateOf(false) }
    var unavailable by rememberSaveable { mutableStateOf(false) }
    var photoLost by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { files ->
        val profile = pendingProfile
        pendingProfile = null
        if (profile != null && profile == state.activeProfile?.id && pendingSession == state.sessionGeneration &&
            pendingConversation == state.conversation?.id && files.isNotEmpty()) {
            val resolver = context.contentResolver
            onAction(ClientAction.AttachFiles(profile, files.distinct().map { uri -> DocumentSource(resolver, uri) }))
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = cameraPath?.let(::File)
        cameraPath = null
        val profile = pendingProfile
        pendingProfile = null
        if (success && file != null && profile != null && profile == state.activeProfile?.id &&
            pendingSession == state.sessionGeneration && pendingConversation == state.conversation?.id) {
            onAction(ClientAction.AttachFiles(profile, listOf(CameraSource(file))))
        } else {
            file?.delete()
            if (success) photoLost = true
        }
    }

    fun rememberDestination() {
        pendingProfile = state.activeProfile?.id
        pendingSession = state.sessionGeneration
        pendingConversation = state.conversation?.id
    }

    fun launchCamera() {
        open = false
        rememberDestination()
        try {
            val directory = File(context.cacheDir, "camera").apply { mkdirs() }
            directory.listFiles()?.filter { it.name.startsWith("capture-") && it.name.endsWith(".jpg") }?.forEach { it.delete() }
            val file = File.createTempFile("capture-", ".jpg", directory)
            cameraPath = file.absolutePath
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.camera-files", file)
            camera.launch(uri)
        } catch (_: ActivityNotFoundException) {
            cameraPath?.let { File(it).delete() }
            cameraPath = null
            pendingProfile = null
            unavailable = true
        } catch (_: IOException) {
            cameraPath?.let { File(it).delete() }
            cameraPath = null
            pendingProfile = null
            unavailable = true
        } catch (_: SecurityException) {
            cameraPath?.let { File(it).delete() }
            cameraPath = null
            pendingProfile = null
            unavailable = true
        }
    }

    fun launch(types: Array<String>) {
        open = false
        rememberDestination()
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
            MenuAction("Upload Files", { launch(DocumentTypes) }, Glyph.Attach)
            if (state.canAttachImages) {
                MenuAction("Choose images", { launch(arrayOf("image/*")) }, Glyph.Image)
                MenuAction("Take photo", { launchCamera() }, Glyph.Image)
            }
            Text("Files upload to your Open WebUI server.", Modifier.width(272.dp).padding(start = 38.dp, end = 12.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (photoLost) {
        InkDialog("Photo not attached", { photoLost = false }, "OK", { photoLost = false }) {
            Text("The conversation or session changed while the camera was open. Please take the photo again.")
        }
    }
    if (unavailable) {
        InkDialog("Picker unavailable", { unavailable = false }, "OK", { unavailable = false }) {
            Text("Android could not open the requested camera or file picker.")
        }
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

internal class CameraSource(private val file: File) : AttachmentSource {
    override fun dispose() { file.delete() }
    override suspend fun read(): AttachmentInput = withContext(Dispatchers.IO) {
        try {
            val bytes = file.inputStream().use { stream ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    ensureActive()
                    val count = stream.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > MaxAttachmentBytes) {
                        throw ApiException(null, "The photo exceeds 16 MB. Take it again.")
                    }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            if (bytes.isEmpty()) throw ApiException(null, "The photo is empty. Take it again.")
            AttachmentInput("photo.jpg", "image/jpeg", bytes)
        } catch (_: IOException) {
            throw ApiException(null, "The photo could not be read. Take it again.")
        } finally {
            file.delete()
        }
    }
}
