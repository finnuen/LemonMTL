package lemon.mtl.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageCompletenessTest {

    private fun jpeg(tail: ByteArray): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) +
            ByteArray(24) + tail

    private fun png(tail: ByteArray): ByteArray =
        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) +
            ByteArray(24) + tail

    private val jpegEnd = byteArrayOf(0xFF.toByte(), 0xD9.toByte())
    private val pngEnd = byteArrayOf(0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte())

    @Test
    fun `a whole jpeg passes and a truncated one does not`() {
        assertTrue(SceneFiles.isCompleteImage(jpeg(jpegEnd)))
        assertFalse(SceneFiles.isCompleteImage(jpeg(byteArrayOf(1, 2, 3, 4))))
    }

    @Test
    fun `a whole png passes and a truncated one does not`() {
        assertTrue(SceneFiles.isCompleteImage(png(pngEnd)))
        assertFalse(SceneFiles.isCompleteImage(png(ByteArray(8))))
    }

    @Test
    fun `a webp declares its own length`() {
        val body = ByteArray(24)
        // The RIFF size counts everything after the first eight bytes.
        val declared = 12 + body.size - 8
        val head = byteArrayOf(
            'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
            (declared and 0xFF).toByte(),
            ((declared shr 8) and 0xFF).toByte(),
            ((declared shr 16) and 0xFF).toByte(),
            ((declared shr 24) and 0xFF).toByte(),
            'W'.code.toByte(), 'E'.code.toByte(), 'B'.code.toByte(), 'P'.code.toByte(),
        )
        assertTrue(SceneFiles.isCompleteImage(head + body))
        assertFalse(SceneFiles.isCompleteImage(head + body + ByteArray(8)))
    }

    @Test
    fun `an unknown format is left to the decoder`() {
        assertTrue(SceneFiles.isCompleteImage(ByteArray(32) { 7 }))
    }
}
