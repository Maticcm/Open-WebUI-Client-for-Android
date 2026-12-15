@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.*
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.jetbrains.skia.Image as SkiaImage
import platform.CoreGraphics.*
import platform.Foundation.*
import platform.UIKit.*

private val transfers = Semaphore(2)

private suspend fun ServerFiles.contents(file: ServerFile): NSData {
    require((file.bytes ?: 0L) in 0L..MaxAttachmentBytes.toLong())
    val data = NSMutableData()
    download(file) { bytes, length ->
        require(data.length + length.toULong() <= MaxAttachmentBytes.toULong())
        if (length > 0) bytes.usePinned { data.appendBytes(it.addressOf(0), length.toULong()) }
    }
    return data
}

private suspend fun ServerFiles.thumbnail(file: ServerFile, pixels: Int): ImageBitmap =
    transfers.withPermit {
        withContext(Dispatchers.Default) {
            val image = checkNotNull(UIImage.imageWithData(contents(file)))
            val scaled = checkNotNull(image.imageByPreparingThumbnailOfSize(CGSizeMake(pixels.toDouble(), pixels.toDouble())))
            val png = checkNotNull(UIImagePNGRepresentation(scaled))
            SkiaImage.makeFromEncoded(checkNotNull(png.bytes).readBytes(png.length.toInt())).toComposeImageBitmap()
        }
    }

@Composable
internal fun AttachmentIcon(files: ServerFiles, file: ChatAttachment) {
    var image by remember(files, file.id) { mutableStateOf<ImageBitmap?>(null) }
    if (file.isImage) LaunchedEffect(files, file.id) {
        try {
            image = files.thumbnail(ServerFile(file, null, false), 112)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The detail sheet has an explicit retry and error state.
        }
    }
    val bitmap = image
    Box(Modifier.size(if (file.isImage) 30.dp else 18.dp), contentAlignment = Alignment.Center) {
        if (bitmap == null) SystemGlyph(if (file.isImage) "photo" else "doc", Ink.current, 17)
        else Image(bitmap, null, Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop)
    }
}

@Composable
internal fun MessageAttachment(files: ServerFiles, file: ChatAttachment, state: ClientState, user: Boolean) {
    val host = LocalUIViewController.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start) {
        Row(Modifier.widthIn(max = 300.dp).clickable(role = Role.Button) {
            host.presentAttachment(files, file, state)
        }.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AttachmentIcon(files, file)
            Label(file.name, 15, secondary = true, lines = 2)
        }
    }
}

private fun UIViewController.presentAttachment(files: ServerFiles, ref: ChatAttachment, state: ClientState) {
    presentPhoneSheet {
        PhoneSurface(state) {
            val owner = LocalUIViewController.current
            var file by remember { mutableStateOf<ServerFile?>(null) }
            var failed by remember { mutableStateOf(false) }
            var attempt by remember { mutableIntStateOf(0) }
            LaunchedEffect(attempt) {
                failed = false
                try { file = files.detail(ref.id) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { failed = true }
            }
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(file?.name ?: ref.name, 17, strong = true, modifier = Modifier.weight(1f), lines = 2)
                    Control(Symbol.Close) { owner.dismissViewControllerAnimated(!UIAccessibilityIsReduceMotionEnabled(), null) }
                }
                val current = file
                when {
                    failed -> Action("File unavailable. Retry") { attempt++ }
                    current == null -> Label("Opening…", secondary = true)
                    else -> FileContent(files, current, true)
                }
            }
        }
    }
}

@Composable
internal fun ColumnScope.FileContent(files: ServerFiles, file: ServerFile, enabled: Boolean) {
    val owner = LocalUIViewController.current
    val scope = rememberCoroutineScope()
    var text by remember(file) { mutableStateOf<List<String>?>(null) }
    var image by remember(file) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(file) { mutableStateOf(false) }
    var attempt by remember(file) { mutableIntStateOf(0) }
    var job by remember(file) { mutableStateOf<Job?>(null) }
    var error by remember(file) { mutableStateOf<String?>(null) }
    val large = (file.bytes ?: 0L) > MaxAttachmentBytes
    LaunchedEffect(files, file, attempt) {
        failed = false
        try {
            if (file.attachment.isImage) {
                if (!large) image = files.thumbnail(file, 1600)
            } else {
                val content = files.text(file.id)
                text = withContext(Dispatchers.Default) { previewSections(content) }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failed = true }
    }
    val bitmap = image
    if (bitmap != null) Image(bitmap, file.name, Modifier.fillMaxWidth().weight(1f), contentScale = ContentScale.Fit)
    else LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(10.dp)) {
        when {
            large && file.attachment.isImage -> item { Label("Image exceeds the 16 MB preview limit.") }
            failed -> item { Action("Couldn’t load preview. Retry") { attempt++ } }
            text == null -> item { Label("Loading preview…", secondary = true) }
            text.isNullOrEmpty() -> item { Label("No extracted text available.", secondary = true) }
            else -> items(text.orEmpty()) { part -> SelectionContainer { Label(part) } }
        }
    }
    error?.let { Label(it, 15, secondary = true) }
    if (large) Label("Sharing is limited to 16 MB per file.", 15, secondary = true)
    else if (job != null) Action("Cancel download", Modifier.fillMaxWidth()) { job?.cancel() }
    else Action("Save or share", Modifier.fillMaxWidth(), enabled = enabled) {
        error = null
        job = scope.launch {
            val directory = NSURL.fileURLWithPath(NSTemporaryDirectory() + "Export-" + NSUUID().UUIDString)
            fun cleanup() { NSFileManager.defaultManager.removeItemAtURL(directory, null) }
            var presented = false
            try {
                val url = withContext(Dispatchers.Default) {
                    require(ServerFiles.validName(file.name))
                    val bytes = transfers.withPermit { files.contents(file) }
                    val url = checkNotNull(directory.URLByAppendingPathComponent(file.name))
                    check(NSFileManager.defaultManager.createDirectoryAtURL(directory, false, null, null))
                    check(bytes.writeToURL(url, NSDataWritingAtomic or NSDataWritingFileProtectionComplete, null))
                    url
                }
                check(owner.presentedViewController == null && owner.view.window != null)
                val share = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
                share.popoverPresentationController?.let {
                    it.sourceView = owner.view
                    it.sourceRect = owner.view.bounds.useContents {
                        CGRectMake(size.width / 2, size.height - 88.0, 1.0, 1.0)
                    }
                }
                share.completionWithItemsHandler = { _, _, _, failure ->
                    cleanup()
                    if (failure != null) error = "Couldn’t share this file."
                }
                owner.presentViewController(share, !UIAccessibilityIsReduceMotionEnabled(), null)
                presented = true
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { error = "Couldn’t download the file. Try again." }
            finally {
                if (!presented) cleanup()
                job = null
            }
        }
    }
}
