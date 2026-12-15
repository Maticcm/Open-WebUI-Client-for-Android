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

private data class ImportItem(val name: String, val url: NSURL? = null, val photo: NSItemProvider? = null)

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
    fun start(items: List<ImportItem>) {
        if (items.isEmpty() || items.size > remaining || job != null) {
            items.forEach { it.url?.let(::discardCopy) }
            notice = "Choose up to $remaining more files."
            return
        }
        notice = null
        onBusy(true)
        job = scope.launch {
            try {
                for ((index, item) in items.withIndex()) {
                    filename = item.name
                    val prefix = if (items.size > 1) "${index + 1} of ${items.size} · " else ""
                    stage = prefix + "Opening"
                    val url = item.url ?: checkNotNull(item.photo).photoCopy()
                    val input = try { readCopy(url) } finally { if (item.photo != null) discardCopy(url) }
                    filename = input.name
                    stage = prefix + "Uploading"
                    upload(input) { stage = prefix + it }
                }
                close()
            } catch (cancelled: CancellationException) {
                notice = "Cancelled. Completed uploads remain in My files."
                throw cancelled
            } catch (e: Exception) {
                notice = (e as? ApiException)?.message ?: "Check My files before trying again."
            } finally {
                items.forEach { it.url?.let(::discardCopy) }
                onBusy(false)
                job = null
                refresh()
            }
        }
    }
    val selection = remember(remaining, upload) {
        DocumentSelection { urls -> start(urls.map { ImportItem(it.lastPathComponent.orEmpty(), url = it) }) }
    }
    val photoSelection = remember(remaining, upload) {
        PhotoSelection { providers -> start(providers.map { ImportItem("Photo", photo = it) }) }
    }
    Row(Modifier.fillMaxWidth().clickable(enabled = job == null && remaining > 0, role = Role.Button) {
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
            Label(if (job != null) stage else if (remaining > 0) "Upload to this server and attach" else "Attachment limit reached",
                13, secondary = true, lines = 2)
        }
        if (job != null) Action("Cancel") { job?.cancel() }
    }
    if (photos && job == null && remaining > 0) {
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
    }
    notice?.let { Label(it, 15, modifier = Modifier.padding(10.dp)) }
}
