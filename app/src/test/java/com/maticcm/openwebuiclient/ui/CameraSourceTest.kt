package com.maticcm.openwebuiclient.ui

import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.MaxAttachmentBytes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CameraSourceTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun readsPhotoAndRemovesTemporaryFile() = runBlocking {
        val file = folder.newFile("photo.jpg")
        val content = byteArrayOf(1, 2, 3, 4)
        file.writeBytes(content)
        val result = CameraSource(file).read()
        assertEquals("photo.jpg", result.name)
        assertEquals("image/jpeg", result.contentType)
        assertArrayEquals(content, result.bytes)
        assertFalse(file.exists())
    }

    @Test fun rejectsOversizedAndEmptyPhotosAndRemovesThem() = runBlocking {
        for (size in listOf(0, MaxAttachmentBytes + 1)) {
            val file = folder.newFile()
            java.io.RandomAccessFile(file, "rw").use { it.setLength(size.toLong()) }
            val error = runCatching { CameraSource(file).read() }.exceptionOrNull()
            assertTrue("Expected attachment error for $size bytes", error is ApiException)
            assertFalse(file.exists())
        }
    }

    @Test fun disposeRemovesRejectedCapture() {
        val file = folder.newFile()
        val source = CameraSource(file)
        source.dispose()
        source.dispose()
        assertFalse(file.exists())
    }
}
