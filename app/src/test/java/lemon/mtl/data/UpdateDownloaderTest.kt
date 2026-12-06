package lemon.mtl.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files

class UpdateDownloaderTest {

    @Test
    fun `the apk is named after the version`() {
        val dir = Files.createTempDirectory("updates").toFile()
        try {
            assertEquals("LemonMTL_1.160.apk", UpdateDownloader.fileFor(dir, "1.160").name)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `an apk at the expected size counts as downloaded`() {
        val dir = Files.createTempDirectory("updates").toFile()
        try {
            val file = UpdateDownloader.fileFor(dir, "1.160")
            file.writeBytes(ByteArray(1024))
            assertEquals(file, UpdateDownloader.complete(dir, "1.160", 1024))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `a short or missing apk does not count`() {
        val dir = Files.createTempDirectory("updates").toFile()
        try {
            assertNull(UpdateDownloader.complete(dir, "1.160", 1024))
            UpdateDownloader.fileFor(dir, "1.160").writeBytes(ByteArray(512))
            // A transfer cut short is not an APK to offer the installer.
            assertNull(UpdateDownloader.complete(dir, "1.160", 1024))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `without a known size any existing apk counts`() {
        val dir = Files.createTempDirectory("updates").toFile()
        try {
            val file = UpdateDownloader.fileFor(dir, "1.160")
            file.writeBytes(ByteArray(10))
            assertEquals(file, UpdateDownloader.complete(dir, "1.160", expected = 0))
        } finally {
            dir.deleteRecursively()
        }
    }
}
