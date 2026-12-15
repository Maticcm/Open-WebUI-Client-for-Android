@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.*
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import platform.Foundation.*
import platform.UIKit.*
import platform.PhotosUI.*
import platform.AVFoundation.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import platform.UniformTypeIdentifiers.*
import platform.darwin.NSObject

private class DocumentSelection(val selected: (List<NSURL>) -> Unit) :
    NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        selected(didPickDocumentsAtURLs.filterIsInstance<NSURL>().distinctBy { it.path })
    }
}

private class PhotoSelection(private val selected: (List<NSItemProvider>) -> Unit) :
    NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(!UIAccessibilityIsReduceMotionEnabled(), null)
        val items = didFinishPicking.filterIsInstance<PHPickerResult>().map { it.itemProvider }
        if (items.isNotEmpty()) selected(items)
    }
}

private class CameraSelection(private val finish: (UIImage?) -> Unit) :
    NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
        picker.dismissViewControllerAnimated(!UIAccessibilityIsReduceMotionEnabled(), null)
    }

    override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
        val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
        picker.dismissViewControllerAnimated(!UIAccessibilityIsReduceMotionEnabled()) { finish(image) }
    }
}

private data class ImportItem(val name: String, val url: NSURL? = null, val photo: NSItemProvider? = null,
                              val capture: UIImage? = null)

private data class ImportRecovery(
    val receipt: SavedUpload,
    val filename: String,
    val remaining: List<ImportItem>,
    val total: Int,
)

private fun List<ImportItem>.discardCopies() = forEach { it.url?.let(::discardCopy) }

private suspend fun cameraInput(name: String, image: UIImage): AttachmentInput = withContext(Dispatchers.Default) {
    // Re-encode pixels without copying camera location metadata or writing to the photo library.
    val jpeg = UIImageJPEGRepresentation(image, 0.88) ?: throw ApiException(null, "Couldn’t prepare the photo.")
    if (jpeg.length == 0uL || jpeg.length > MaxAttachmentBytes.toULong())
        throw ApiException(null, "Choose a photo under 16 MB.")
    AttachmentInput(name, "image/jpeg", checkNotNull(jpeg.bytes).readBytes(jpeg.length.toInt()))
}

internal class SavedUpload(val resumeAttachment: suspend () -> Unit) :
    Exception("The server saved this file. Retry attaching it without uploading again.")

// The provider owns its URL only for the lifetime of the callback. Copy a bounded
// representation before returning and clean it up even if cancellation wins.
private suspend fun NSItemProvider.photoCopy(): NSURL = suspendCancellableCoroutine { continuation ->
    val progress = loadFileRepresentationForTypeIdentifier(UTTypeImage.identifier) { source, _ ->
        if (!continuation.isActive) return@loadFileRepresentationForTypeIdentifier
        val fm = NSFileManager.defaultManager
        try {
            val path = checkNotNull(source?.path)
            val ext = source?.pathExtension.orEmpty().lowercase()
            val mime = UTType.typeWithFilenameExtension(ext)?.preferredMIMEType.orEmpty()
            if (!isRasterAttachmentType(mime)) throw ApiException(null, "Choose a JPEG, PNG or another supported photo.")
            val bytes = fm.attributesOfItemAtPath(path, null)?.get(NSFileSize) as? NSNumber
            if (bytes == null || bytes.longLongValue !in 1..MaxAttachmentBytes.toLong())
                throw ApiException(null, "Choose a photo under 16 MB.")
            val dest = NSURL.fileURLWithPath(NSTemporaryDirectory() + "Photo-" + NSUUID().UUIDString.take(8) + "." + ext)
            if (!fm.copyItemAtURL(checkNotNull(source), dest, null)) {
                discardCopy(dest)
                throw ApiException(null, "Couldn’t copy the selected photo.")
            }
            continuation.resume(dest) { _, value, _ -> discardCopy(value) }
        } catch (e: Exception) {
            continuation.resumeWithException(e)
        }
    }
    continuation.invokeOnCancellation { progress.cancel() }
}

// Request an imported copy. Never remove the original from an external provider.
private fun discardCopy(url: NSURL) {
    val directory = NSTemporaryDirectory().trimEnd('/') + "/"
    if (url.isFileURL() && url.standardizedURL?.path?.startsWith(directory) == true)
        NSFileManager.defaultManager.removeItemAtURL(url, null)
}

private suspend fun readCopy(url: NSURL): AttachmentInput = withContext(Dispatchers.Default) {
    val name = url.lastPathComponent.orEmpty()
    if (!url.isFileURL() || !ServerFiles.validName(name)) throw ApiException(null, "Choose a file with a valid name.")
    val type = UTType.typeWithFilenameExtension(url.pathExtension.orEmpty())?.preferredMIMEType
        ?: "application/octet-stream"
    val stream = NSInputStream.inputStreamWithURL(url) ?: throw ApiException(null, "Couldn’t open the file.")
    val bytes = NSMutableData()
    val chunk = ByteArray(64 * 1024)
    stream.open()
    try {
        chunk.usePinned { pin ->
            while (true) {
                ensureActive()
                val count = stream.read(pin.addressOf(0).reinterpret(), chunk.size.toULong())
                if (count < 0) throw ApiException(null, "Couldn’t read the file.")
                if (count == 0L) break
                if (bytes.length + count.toULong() > MaxAttachmentBytes.toULong())
                    throw ApiException(null, "Choose a file under 16 MB.")
                bytes.appendBytes(pin.addressOf(0), count.toULong())
            }
        }
        if (bytes.length == 0uL) throw ApiException(null, "The file is empty.")
        AttachmentInput(name, type, checkNotNull(bytes.bytes).readBytes(bytes.length.toInt()))
    } finally {
        stream.close()
    }
}

@Composable
internal fun UploadFromFiles(
    remaining: Int, photos: Boolean, upload: suspend (AttachmentInput, (String) -> Unit) -> Unit,
    onBusy: (Boolean) -> Unit, refresh: () -> Unit, close: () -> Unit,
) {
    val host = LocalUIViewController.current
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var stage by remember { mutableStateOf("") }
    var filename by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    var saved by remember(upload) { mutableStateOf<ImportRecovery?>(null) }
    DisposableEffect(upload) {
        onDispose {
            job?.cancel()
            saved?.remaining?.discardCopies()
        }
    }

    fun runBatch(items: List<ImportItem>, recovery: ImportRecovery? = null) {
        saved = null
        notice = null
        onBusy(true)
        job = scope.launch(start = CoroutineStart.LAZY) {
            var next = 0
            var paused = false
            val total = recovery?.total ?: items.size
            try {
                if (recovery != null) {
                    filename = recovery.filename
                    stage = "Checking saved file"
                    recovery.receipt.resumeAttachment()
                }
                while (next < items.size) {
                    val item = items[next++]
                    filename = item.name
                    val position = total - items.size + next
                    val prefix = if (total > 1) "$position of $total · " else ""
                    stage = prefix + "Opening"
                    val input = if (item.capture != null) cameraInput(item.name, item.capture) else {
                        val url = item.url ?: checkNotNull(item.photo).photoCopy()
                        try { readCopy(url) } finally { discardCopy(url) }
                    }
                    filename = input.name
                    stage = prefix + "Uploading"
                    upload(input) { stage = prefix + it }
                }
                close()
            } catch (cancelled: CancellationException) {
                notice = "Cancelled. Completed uploads remain in My files."
                throw cancelled
            } catch (e: SavedUpload) {
                ensureActive()
                val remainingItems = items.drop(next)
                saved = ImportRecovery(e, filename, remainingItems, total)
                paused = true
                notice = e.message + if (remainingItems.isEmpty()) "" else " Then the other selected files will upload."
            } catch (e: Exception) {
                val message = (e as? ApiException)?.message ?: "Check My files before trying again."
                notice = message + if (next == items.size) "" else " The remaining files were not uploaded."
            } finally {
                if (!paused) items.drop(next).discardCopies()
                job = null
                onBusy(paused)
                refresh()
            }
        }
        job?.start()
    }

    fun start(items: List<ImportItem>) {
        if (!scope.isActive || job != null || saved != null || items.isEmpty() || items.size > remaining) {
            items.discardCopies()
            if (scope.isActive && job == null && saved == null) notice = "Choose up to $remaining more files."
            return
        }
        runBatch(items)
    }

    val selection = remember(remaining, upload) {
        DocumentSelection { urls -> start(urls.map { ImportItem(it.lastPathComponent.orEmpty(), url = it) }) }
    }
    val camera = remember(remaining, upload) {
        CameraSelection { image ->
            if (image == null) notice = "Couldn’t read the photo. Try again."
            else start(listOf(ImportItem("Camera-" + NSUUID().UUIDString.take(8) + ".jpg", capture = image)))
        }
    }
    val photoSelection = remember(remaining, upload) {
        PhotoSelection { providers -> start(providers.map { ImportItem("Photo", photo = it) }) }
    }
    Row(Modifier.fillMaxWidth().clickable(enabled = job == null && saved == null && remaining > 0, role = Role.Button) {
        notice = null
        host.view.endEditing(true)
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeData), asCopy = true)
        picker.delegate = selection
        picker.allowsMultipleSelection = remaining > 1
        host.presentViewController(picker, !UIAccessibilityIsReduceMotionEnabled(), null)
    }.heightIn(min = 60.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SystemGlyph("arrow.up.doc", Ink.current, 20)
        Column(Modifier.weight(1f)) {
            Label(if (job == null) "Upload from Files" else filename, 16, strong = true, lines = 1)
            Label(when {
                job != null -> stage
                saved != null -> "Finish attaching the saved file first"
                remaining > 0 -> "Upload to this server and attach"
                else -> "Attachment limit reached"
            },
                13, secondary = true, lines = 2)
        }
        if (job != null) Action("Cancel") { job?.cancel() }
    }
    if (photos && job == null && saved == null && remaining > 0) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
            notice = null
            host.view.endEditing(true)
            val config = PHPickerConfiguration()
            config.filter = PHPickerFilter.imagesFilter
            config.selectionLimit = remaining.toLong()
            val picker = PHPickerViewController(configuration = config)
            picker.delegate = photoSelection
            host.presentViewController(picker, !UIAccessibilityIsReduceMotionEnabled(), null)
        }.heightIn(min = 50.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SystemGlyph("photo.on.rectangle", Ink.current, 20)
            Label("Upload from Photos", 16, strong = true)
        }
        if (UIImagePickerController.isSourceTypeAvailable(UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera)) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                host.view.endEditing(true)
                notice = null
                fun present() {
                    if (host.view.window == null || host.presentedViewController != null || !scope.isActive) return
                    val picker = UIImagePickerController()
                    picker.sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
                    picker.delegate = camera
                    picker.modalPresentationStyle = UIModalPresentationFullScreen
                    host.presentViewController(picker, !UIAccessibilityIsReduceMotionEnabled(), null)
                }
                val denied = "Allow camera access in Settings or choose an existing photo."
                when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
                    AVAuthorizationStatusAuthorized -> present()
                    AVAuthorizationStatusNotDetermined -> AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
                        scope.launch { if (granted) present() else notice = denied }
                    }
                    else -> notice = denied
                }
            }.heightIn(min = 50.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SystemGlyph("camera", Ink.current, 20)
                Label("Take a photo", 16, strong = true)
            }
        }
    }
    notice?.let { Label(it, 15, modifier = Modifier.padding(10.dp)) }
    val retry = saved
    if (retry != null && job == null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Action("Stop") {
            if (job == null && saved === retry) {
                retry.remaining.discardCopies()
                saved = null
                notice = "The saved file is available in My files."
                onBusy(false)
            }
        }
        Action("Retry attachment") {
            if (job == null && saved === retry) runBatch(retry.remaining, retry)
        }
    }
}
