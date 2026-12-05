package lemon.mtl.export

import org.junit.Assert.assertEquals
import org.junit.Test

class ExportNamingTest {

    @Test
    fun `a page keeps its name after the export number`() {
        assertEquals("0001_Chapter 1.jpg", exportImageName(0, "Chapter 1", "jpg", true))
        assertEquals("0010_Page 10.png", exportImageName(9, "Page 10", "png", true))
    }

    @Test
    fun `the original name can be dropped`() {
        assertEquals("0001.png", exportImageName(0, "Chapter 1", "png", false))
        assertEquals("0003.webp", exportImageName(2, "Chapter 1", "webp", false))
    }

    @Test
    fun `the number follows the export order, not the page's own name`() {
        assertEquals("0002.png", exportImageName(1, "Zzz", "png", false))
    }

    @Test
    fun `a name a file system refuses is cleaned`() {
        assertEquals("0001_a_b_c_d_e_f_g_h_i_j.jpg", exportImageName(0, "a:b/c\\d*e?f\"g<h>i|j", "jpg", true))
    }

    @Test
    fun `a blank name becomes page`() {
        assertEquals("0001_page.png", exportImageName(0, "   ", "png", true))
    }

    @Test
    fun `a trailing dot is dropped so the extension stays the extension`() {
        assertEquals("0001_Chapter 1.png", exportImageName(0, "Chapter 1.", "png", true))
    }

    @Test
    fun `the comic archive is named zip only when the setting says so`() {
        assertEquals("Comic archive", ExportFormat.CBZ.title())
        assertEquals("Comic archive (ZIP)", ExportFormat.CBZ.title(archiveAsZip = true))
        assertEquals(ExportFormat.CBZ.detail, ExportFormat.CBZ.description())
        assertEquals(
            true,
            ExportFormat.CBZ.description(archiveAsZip = true).contains(".zip"),
        )
        // Every other format's sheet text is unchanged by the archive setting.
        ExportFormat.entries.filter { it != ExportFormat.CBZ }.forEach { format ->
            assertEquals(format.label, format.title(archiveAsZip = true))
            assertEquals(format.detail, format.description(archiveAsZip = true))
        }
    }
}
