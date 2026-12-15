package com.maticcm.openwebuiclient.ui

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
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
import com.maticcm.openwebuiclient.core.backgroundAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.ChatAttachment
import com.maticcm.openwebuiclient.core.MaxAttachmentBytes
import com.maticcm.openwebuiclient.core.MaxDraftAttachments
import com.maticcm.openwebuiclient.core.isRasterAttachmentType
import com.maticcm.openwebuiclient.core.Destination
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
    val files = LocalServerFiles.current
    var browsing by androidx.compose.runtime.remember(files, state.conversation?.id, state.selectedModel?.id) { mutableStateOf(false) }
    if (files != null && browsing && state.canAttachFiles) {
        ServerFileSheet(files, state, onAction) { browsing = false }
    }
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var pendingProfile by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingOwner by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingConversation by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingModel by rememberSaveable { mutableStateOf<String?>(null) }
    var tooMany by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf(false) }
    var extensions by rememberSaveable(state.sessionGeneration, state.conversation?.id, state.selectedModel?.id) {
        mutableStateOf(false)
    }
    var unavailable by rememberSaveable { mutableStateOf(false) }
    val camera = LocalCameraCapture.current
    val remaining = MaxDraftAttachments - state.draftAttachments.size
    val canPick = state.destination == Destination.CHAT && state.canAttachFiles && !state.pendingUserSave &&
        state.activeProfile != null && state.captureSessionId != null && !state.isBusy && !state.isSending &&
        !state.isStreaming && !state.staleConversation && !state.restoringSession && remaining > 0

    fun receive(files: List<Uri>, imagesOnly: Boolean) {
        val profile = pendingProfile
        val owner = pendingOwner
        val chat = pendingConversation
        val model = pendingModel
        pendingProfile = null
        pendingOwner = null
        pendingConversation = null
        pendingModel = null
        if (!canPick || files.isEmpty() || profile == null || profile != state.activeProfile?.id ||
            owner == null || owner != state.captureSessionId || chat != state.conversation?.id ||
            model != state.selectedModel?.id || (imagesOnly && !state.canAttachImages)) return
        val unique = files.distinct()
        // The system document fallback cannot enforce the Photo Picker's maximum.
        if (imagesOnly && unique.size > remaining) {
            tooMany = true
            return
        }
        onAction(ClientAction.AttachFiles(
            profile, unique.map { DocumentSource(context.contentResolver, it, imagesOnly) }, owner, chat,
        ))
    }

    val documents = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        receive(it, imagesOnly = false)
    }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        receive(listOfNotNull(it), imagesOnly = true)
    }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MaxDraftAttachments)) {
        receive(it, imagesOnly = true)
    }

    fun launch(imagesOnly: Boolean) {
        open = false
        if (!canPick || (imagesOnly && !state.canAttachImages)) return
        pendingProfile = state.activeProfile?.id
        pendingOwner = state.captureSessionId
        pendingConversation = state.conversation?.id
        pendingModel = state.selectedModel?.id
        try {
            if (imagesOnly) {
                val request = PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly)
                if (remaining == 1) photo.launch(request.build())
                else photos.launch(request.setMaxItems(remaining).build())
            } else {
                documents.launch(if (state.canAttachImages) DocumentTypes + "image/*" else DocumentTypes)
            }
        } catch (_: ActivityNotFoundException) {
            receive(emptyList(), imagesOnly)
            unavailable = true
        } catch (_: SecurityException) {
            receive(emptyList(), imagesOnly)
            unavailable = true
        }
    }

    if (state.canAttachFiles || state.selectedModel != null) Box {
        IconAction(Glyph.Plus, if (state.canAttachFiles) "Attach files" else "Chat tools", {
            focus.clearFocus()
            keyboard?.hide()
            open = true
        }, enabled = !state.isBusy, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        InkMenu(open, { open = false }) {
            if (state.canAttachFiles) MenuAction("Upload Files", { launch(false) }, Glyph.Attach, enabled = canPick)
            if (state.canAttachFiles && files != null) MenuAction("My files", {
                open = false
                browsing = true
            }, Glyph.Folder, enabled = !state.pendingUserSave)
            if (state.canAttachFiles && state.canAttachImages) {
                MenuAction("Choose images", { launch(true) }, Glyph.Image, enabled = canPick)
                MenuAction("Take photo", {
                    open = false
                    focus.clearFocus()
                    keyboard?.hide()
                    camera?.invoke()
                }, Glyph.Camera, enabled = canPick && camera != null)
            }
            state.backgroundAction()?.let { action ->
                MenuAction("Send in background", {
                    open = false
                    onAction(action)
                }, Glyph.Clock)
            }
            if (state.selectedModel != null) MenuAction("Search & tools", {
                open = false
                extensions = true
                onAction(ClientAction.LoadChatExtensions)
            }, Glyph.Sliders, enabled = !state.isBusy && !state.pendingUserSave)
            if (state.canAttachFiles) Text("Files upload to your Open WebUI server.", Modifier.width(272.dp).padding(start = 38.dp, end = 12.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (extensions) ChatExtensionsSheet(state, onAction) { extensions = false }
    if (tooMany) {
        InkDialog("Too many photos", { tooMany = false }, "OK", { tooMany = false }, showCancel = false) {
            Text("No photos were added. Choose fewer photos to stay within the limit of $MaxDraftAttachments files per message.")
        }
    }
    if (unavailable) {
        InkDialog("Picker unavailable", { unavailable = false }, "OK", { unavailable = false }, showCancel = false) {
            Text("Android could not open the requested camera or file picker.")
        }
    }

}

private val LocalCameraCapture = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Own the launcher above session-keyed destinations so Android can redeliver a pending result. */
@Composable
internal fun CameraCaptureHost(state: ClientState, onAction: (ClientAction) -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var path by rememberSaveable { mutableStateOf<String?>(null) }
    var owner by rememberSaveable { mutableStateOf<String?>(null) }
    var profile by rememberSaveable { mutableStateOf<String?>(null) }
    var chat by rememberSaveable { mutableStateOf<String?>(null) }
    // Android preserves this private instance state while the external camera owns foreground.
    var cameraDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraFiles by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var status by rememberSaveable { mutableStateOf("") }
    var unavailable by rememberSaveable { mutableStateOf(false) }
    var blocked by rememberSaveable { mutableStateOf(false) }

    fun clearCapture() {
        path = null
        owner = null
        profile = null
        chat = null
        cameraDraft = null
        cameraFiles = arrayListOf()
        status = ""
        blocked = false
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success && path != null) status = "ready"
        else {
            path?.let { File(it).delete() }
            path = null
            status = "canceled"
        }
    }

    LaunchedEffect(status, state.captureSessionId, state.activeProfile?.id, state.conversation?.id,
        state.isBusy, state.restoringSession, state.destination, state.canAttachImages, state.draftAttachments,
        state.draft, state.pendingUserSave) {
        if (status !in listOf("ready", "canceled") || state.restoringSession || state.isBusy || state.accountName == null) return@LaunchedEffect
        if (owner == null || owner != state.captureSessionId || profile != state.activeProfile?.id) {
            blocked = true
            return@LaunchedEffect
        }
        if (state.destination != Destination.CHAT) return@LaunchedEffect
        if (chat != state.conversation?.id) {
            // Reopen the original saved conversation after a process restart. A new draft
            // cannot be substituted for an existing chat.
            if (chat != null && state.conversation == null) {
                status = if (status == "canceled") "opening-canceled" else "opening"
                onAction(ClientAction.OpenConversation(checkNotNull(chat)))
            } else blocked = true
            return@LaunchedEffect
        }
        val originalDraft = cameraDraft.orEmpty()
        val originalFiles = cameraFiles.chunked(3).mapNotNull { item ->
            if (item.size == 3) ChatAttachment(item[0], item[1], item[2]) else null
        }
        if (state.pendingUserSave || cameraFiles.size != originalFiles.size * 3 ||
            (state.draft.isNotEmpty() && state.draft != originalDraft) ||
            (state.draftAttachments.isNotEmpty() && state.draftAttachments != originalFiles)) {
            blocked = true
            return@LaunchedEffect
        }
        if (state.draft != originalDraft || state.draftAttachments != originalFiles) {
            onAction(ClientAction.RestoreCameraDraft(checkNotNull(profile), checkNotNull(owner), chat, originalDraft, originalFiles))
        }
        if (status == "canceled") {
            clearCapture()
            return@LaunchedEffect
        }
        if (!state.canAttachImages || maxOf(state.draftAttachments.size, originalFiles.size) >= MaxDraftAttachments) {
            blocked = true
            return@LaunchedEffect
        }
        val file = path?.let(::File)
        if (file != null && file.isFile) {
            val target = checkNotNull(profile)
            val captureOwner = checkNotNull(owner)
            val captureChat = chat
            clearCapture()
            onAction(ClientAction.AttachFiles(target, listOf(CameraSource(file)), captureOwner, captureChat))
        } else {
            clearCapture()
            unavailable = true
        }
    }
    LaunchedEffect(status, state.isBusy, state.conversation?.id) {
        if (status in listOf("opening", "opening-canceled") && !state.isBusy) {
            if (state.conversation?.id == chat) status = if (status == "opening") "ready" else "canceled"
            else blocked = true
        }
    }

    val capture: () -> Unit = {
        if (status.isNotEmpty()) {
            blocked = true
        } else if (state.captureSessionId == null || state.activeProfile == null) {
            unavailable = true
        } else {
            try {
                val directory = File(context.cacheDir, "camera").apply { mkdirs() }
                val file = File.createTempFile("capture-", ".jpg", directory)
                path = file.absolutePath
                owner = state.captureSessionId
                profile = state.activeProfile?.id
                chat = state.conversation?.id
                cameraDraft = state.draft
                cameraFiles = ArrayList(state.draftAttachments.flatMap { listOf(it.id, it.name, it.contentType) })
                status = "capturing"
                launcher.launch(FileProvider.getUriForFile(context, "${context.packageName}.camera-files", file))
            } catch (_: ActivityNotFoundException) {
                path?.let { File(it).delete() }; clearCapture(); unavailable = true
            } catch (_: IOException) {
                path?.let { File(it).delete() }; clearCapture(); unavailable = true
            } catch (_: SecurityException) {
                path?.let { File(it).delete() }; clearCapture(); unavailable = true
            }
        }
    }
    CompositionLocalProvider(LocalCameraCapture provides capture) { content() }
    if (blocked || unavailable) OpenWebUiTheme(state.appearance, state.reading.typography.applicationFont, state.reading.theme) {
        if (blocked) {
            InkDialog("Camera draft waiting", { blocked = false }, "Discard", {
                path?.let { File(it).delete() }; clearCapture()
            }, destructive = true) {
                Text("Your camera draft belongs to its original signed-in session and conversation. Return there to restore it, or discard it.")
            }
        }
        if (unavailable) {
            InkDialog("Camera unavailable", { unavailable = false }, "OK", { unavailable = false }) {
                Text("The camera could not be opened or the captured photo is unavailable.")
            }
        }
    }
}

private class DocumentSource(
    private val resolver: ContentResolver, private val uri: Uri, private val imagesOnly: Boolean,
) : AttachmentSource {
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
            if (imagesOnly && !isRasterAttachmentType(contentType)) {
                throw ApiException(null, "Choose a supported photo, such as a JPEG or PNG.")
            }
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
