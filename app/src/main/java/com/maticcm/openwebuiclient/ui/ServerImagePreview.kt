package com.maticcm.openwebuiclient.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.MaxAttachmentBytes
import com.maticcm.openwebuiclient.core.ServerFile
import com.maticcm.openwebuiclient.core.ServerFiles
import java.io.File
import kotlinx.coroutines.*

private fun sample(width: Int, height: Int): Int {
    require(width > 0 && height > 0 && width.toLong() * height <= 100_000_000L)
    var factor = 1
    while (maxOf(width, height) / factor > 1600) factor *= 2
    return factor
}

internal fun decodePreview(source: File): Bitmap {
    if (Build.VERSION.SDK_INT >= 28) {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(source)) { decoder, info, _ ->
            decoder.setTargetSampleSize(sample(info.size.width, info.size.height))
        }
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(source.path, options)
    options.inSampleSize = sample(options.outWidth, options.outHeight)
    options.inJustDecodeBounds = false
    return checkNotNull(BitmapFactory.decodeFile(source.path, options))
}

@Composable
internal fun ServerImagePreview(files: ServerFiles, file: ServerFile) {
    if ((file.bytes ?: 0) > MaxAttachmentBytes) {
        Text("Save the full image to view it.", style = MaterialTheme.typography.bodyMedium)
        return
    }
    key(files, file.id) { BoundedImage(files, file) }
}

@Composable
private fun BoundedImage(files: ServerFiles, file: ServerFile) {
    val context = LocalContext.current
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        failed = false
        try {
            bitmap = withContext(Dispatchers.IO) {
                val temp = File.createTempFile("preview-", ".img", context.cacheDir)
                try {
                    var size = 0L
                    temp.outputStream().use { output ->
                        files.download(file) { bytes, length ->
                            size += length
                            check(size <= MaxAttachmentBytes)
                            output.write(bytes, 0, length)
                        }
                    }
                    ensureActive()
                    decodePreview(temp)
                } finally {
                    temp.delete()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    val image = bitmap
    when {
        image != null -> Image(image.asImageBitmap(), "Preview of ${file.name}",
            Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(12.dp)))
        failed -> MenuAction("Couldn’t load image. Try again", { attempt++ }, Glyph.Refresh)
        else -> Text("Loading image…", style = MaterialTheme.typography.bodyMedium)
    }
}
