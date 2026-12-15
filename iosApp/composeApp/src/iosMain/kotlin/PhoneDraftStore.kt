@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import com.maticcm.openwebuiclient.core.*
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import platform.Foundation.*

@Serializable
internal data class PhoneDraft(
    val chat: String?, val text: String, val model: String?,
    val files: List<PhoneFileRef> = emptyList(),
)

@Serializable
internal data class PhoneFileRef(val id: String, val name: String, val type: String) {
    fun attachment() = ChatAttachment(id, name, type)
}

internal fun ChatEditors.snapshot(state: ClientState, temporary: Boolean): List<PhoneDraft> = buildList {
    fun keep(id: String?, editor: EditorDraft) {
        if (editor.hasContent || (id != null && editor.modelId != null))
            add(PhoneDraft(id, editor.text, editor.modelId, editor.files.map {
                PhoneFileRef(it.id, it.name, it.contentType)
            }))
    }
    for ((id, editor) in inactive) {
        if (temporary || state.conversation?.id != id) keep(id, editor)
    }
    if (!temporary) keep(state.conversation?.id, active(state))
}

/** The scope is random and held in the device-only Keychain session. No account data in paths. */
internal class PhoneDraftStore(private val scope: String) {
    init { require(Regex("[0-9A-Fa-f]{8}(-[0-9A-Fa-f]{4}){3}-[0-9A-Fa-f]{12}").matches(scope)) }

    private fun location(): NSURL {
        val fm = NSFileManager.defaultManager
        val support = checkNotNull(fm.URLForDirectory(NSApplicationSupportDirectory, NSUserDomainMask,
            appropriateForURL = null, create = true, error = null))
        val directory = checkNotNull(support.URLByAppendingPathComponent("ChatDrafts", isDirectory = true))
        check(fm.createDirectoryAtURL(directory, withIntermediateDirectories = true, attributes = null, error = null))
        check(directory.setResourceValue(NSNumber.numberWithBool(true), NSURLIsExcludedFromBackupKey, null))
        return checkNotNull(directory.URLByAppendingPathComponent("$scope.json"))
    }

    fun read(): List<PhoneDraft> {
        val url = location()
        if (!NSFileManager.defaultManager.fileExistsAtPath(checkNotNull(url.path))) return emptyList()
        val data = checkNotNull(NSData.dataWithContentsOfURL(url))
        require(data.length in 1uL..2_000_000uL)
        val bytes = checkNotNull(data.bytes).readBytes(data.length.toInt())
        return Json.decodeFromString<List<PhoneDraft>>(bytes.decodeToString()).also { list ->
            require(list.map { it.chat }.distinct().size == list.size)
        }
    }

    fun write(rows: List<PhoneDraft>) {
        val url = location()
        if (rows.isEmpty()) {
            val fm = NSFileManager.defaultManager
            if (fm.fileExistsAtPath(checkNotNull(url.path))) check(fm.removeItemAtURL(url, null))
            return
        }
        val bytes = Json.encodeToString(rows).encodeToByteArray()
        require(bytes.size <= 2_000_000)
        val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        check(data.writeToURL(url, NSDataWritingAtomic or NSDataWritingFileProtectionComplete, null))
    }
}

/** UI-thread snapshots, serialized background writes. A late save cannot undo logout. */
internal class PhoneDraftWriter(private val store: PhoneDraftStore, private val failed: () -> Unit) {
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val lock = Mutex()
    private var revision = 0L
    private var closed = false
    private var writing: Job? = null
    private var latest: List<PhoneDraft> = emptyList()

    fun enqueue(rows: List<PhoneDraft>, flush: Boolean = false) {
        if (closed) return
        latest = rows
        revision++
        if (flush) writing?.cancel() else if (writing?.isActive == true) return
        writing = worker.launch {
            do {
                val version = revision
                val snapshot = latest
                try {
                    lock.withLock { withContext(Dispatchers.Default) { store.write(snapshot) } }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failed()
                }
                delay(300)
            } while (revision != version)
        }
    }

    suspend fun flush(rows: List<PhoneDraft>) {
        if (closed) return
        writing?.cancelAndJoin()
        lock.withLock { withContext(Dispatchers.Default) { store.write(rows) } }
    }

    fun close() {
        closed = true
        worker.cancel()
    }

    suspend fun erase() {
        closed = true
        try {
            writing?.cancelAndJoin()
            lock.withLock { withContext(Dispatchers.Default) { store.write(emptyList()) } }
        } catch (failure: Exception) {
            closed = false
            throw failure
        }
        worker.cancel()
    }
}
