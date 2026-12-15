package com.maticcm.openwebuiclient.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.maticcm.openwebuiclient.core.ServerFile
import com.maticcm.openwebuiclient.core.ServerFiles
import java.io.File
import kotlinx.coroutines.*

internal fun clearExpiredShares(context: Context) {
    val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
    File(context.cacheDir, "shared-files").listFiles()?.forEach {
        if (it.isFile && it.lastModified() < cutoff) it.delete()
    }
}

private fun ServerFile.safeName() = name.map {
    if (it.isISOControl() || it == '/' || it == '\\' || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069') '_' else it
}.joinToString("").trim().takeIf(ServerFiles::validName) ?: "download"

@Composable
internal fun FileTransferActions(files: ServerFiles, file: ServerFile) = key(files, file.id) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mime = file.attachment.contentType.takeIf { it.matches(Regex("[a-zA-Z0-9.+_-]+/[a-zA-Z0-9.+_-]+")) }
        ?: "application/octet-stream"
    var choosing by remember { mutableStateOf(false) }
    var transfer by remember { mutableStateOf<Job?>(null) }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    fun report(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    fun start(destination: Uri?) {
        if (transfer != null) return
        transfer = scope.launch(Dispatchers.Main.immediate) {
            var staged: File? = null
            try {
                withContext(Dispatchers.IO) {
                    val folder = if (destination == null) File(context.cacheDir, "shared-files").apply { mkdirs() }
                        else context.cacheDir
                    val suffix = file.safeName().substringAfterLast('.', "").takeIf {
                        it.matches(Regex("[A-Za-z0-9]{1,12}"))
                    } ?: "bin"
                    val temp = File.createTempFile("transfer-", ".$suffix", folder)
                    staged = temp
                    temp.outputStream().use { output ->
                        files.download(file) { bytes, length -> output.write(bytes, 0, length) }
                    }
                    if (destination != null) {
                        check(destination.scheme == "content" && destination.authority != "${context.packageName}.camera-files")
                        checkNotNull(context.contentResolver.openOutputStream(destination, "wt")).use { out ->
                            temp.inputStream().use { input ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    ensureActive()
                                    val size = input.read(buffer)
                                    if (size == -1) break
                                    out.write(buffer, 0, size)
                                }
                            }
                        }
                    }
                }
                if (destination == null) {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.camera-files",
                        checkNotNull(staged), file.safeName())
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = mime
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newRawUri(file.safeName(), uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    chooser.launch(Intent.createChooser(send, null))
                    staged = null
                } else report("File saved")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                report("Couldn’t transfer this file. Check access and available storage.")
            } finally {
                transfer = null
                staged?.let { withContext(NonCancellable + Dispatchers.IO) { it.delete() } }
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        if (choosing && uri != null) start(uri)
        choosing = false
    }
    if (transfer != null) {
        MenuAction("Cancel download", { transfer?.cancel() }, Glyph.Close)
    } else {
        MenuAction("Save to device", {
            try {
                choosing = true
                picker.launch(file.safeName())
            } catch (_: android.content.ActivityNotFoundException) {
                choosing = false
                report("No document picker available.")
            }
        }, Glyph.Import, enabled = !choosing)
        MenuAction("Share file", { start(null) }, Glyph.Share, enabled = !choosing)
    }
}
