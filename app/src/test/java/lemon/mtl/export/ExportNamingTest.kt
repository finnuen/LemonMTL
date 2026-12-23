package lemon.mtl.export

import org.junit.Assert.assertEquals
import org.junit.Test

class ExportNamingTest {

    @Test
    fun `a page keeps its name after a three-digit export number`() {
        assertEquals("001_Chapter 1.jpg", exportImageName(0, "Chapter 1", "jpg", true))
        assertEquals("010_Page 10.png", exportImageName(9, "Page 10", "png", true))
    }

    @Test
    fun `the original name can be dropped`() {
        assertEquals("001.png", exportImageName(0, "Chapter 1", "png", false))
        assertEquals("003.webp", exportImageName(2, "Chapter 1", "webp", false))
    }

    @Test
    fun `the number follows the export order, not the page's own name`() {
        assertEquals("002.png", exportImageName(1, "Zzz", "png", false))
    }

    @Test
    fun `the number is not cut at the chosen width`() {
        assertEquals("1000_Chapter 1.png", exportImageName(999, "Chapter 1", "png", true))
    }

    @Test
    fun `the chosen width pads the number`() {
        assertEquals("1_Chapter 1.png", exportImageName(0, "Chapter 1", "png", true, digits = 1))
        assertEquals("01.png", exportImageName(0, "Chapter 1", "png", false, digits = 2))
        assertEquals("0001.png", exportImageName(0, "Chapter 1", "png", false, digits = 4))
    }

    @Test
    fun `zero digits drops the page number and keeps the page name`() {
        assertEquals("Chapter 1.png", exportImageName(0, "Chapter 1", "png", true, digits = 0))
        assertEquals("Chapter 1.png", exportImageName(4, "Chapter 1", "png", false, digits = 0))
        assertEquals("page.png", exportImageName(0, "  ", "png", false, digits = 0))
    }

    @Test
    fun `a repeated page name gets a suffix instead of colliding`() {
        val used = HashSet<String>()
        assertEquals("Chapter 1.png", uniqueExportName("Chapter 1.png", used))
        assertEquals("Chapter 1_2.png", uniqueExportName("Chapter 1.png", used))
        assertEquals("Chapter 1_3.png", uniqueExportName("Chapter 1.png", used))
        assertEquals("page.png", uniqueExportName("page.png", used))
        assertEquals("page_2.png", uniqueExportName("page.png", used))
    }

    @Test
    fun `a name a file system refuses is cleaned`() {
        assertEquals("001_a_b_c_d_e_f_g_h_i_j.jpg", exportImageName(0, "a:b/c\\d*e?f\"g<h>i|j", "jpg", true))
    }

    @Test
    fun `a blank name becomes page`() {
        assertEquals("001_page.png", exportImageName(0, "   ", "png", true))
    }

    @Test
    fun `a folder name folds the characters a file system refuses`() {
        // The dedupe key is this name, so two groups that differ only in such a
        // character share one key - and one folder.
        assertEquals("A_B", safeFolderName("A:B"))
        assertEquals(safeFolderName("A:B"), safeFolderName("A_B"))
        assertEquals("Lemon MTL", safeFolderName("  "))
    }

    @Test
    fun `projects that share a name export to separate destinations`() {
        val used = HashSet<String>()
        assertEquals("Chapter 1", uniqueProjectExportName("Chapter 1", used))
        assertEquals("Chapter 1 (2)", uniqueProjectExportName("Chapter 1", used))
        assertEquals("Chapter 1 (3)", uniqueProjectExportName("Chapter 1", used))
    }

    @Test
    fun `a trailing dot is dropped so the extension stays the extension`() {
        assertEquals("001_Chapter 1.png", exportImageName(0, "Chapter 1.", "png", true))
    }

    @Test
    fun `an export carries the project's group folder`() {
        // Ungrouped: the format's folder alone, or with the project's own
        // folder for a per-page format.
        assertEquals(listOf("Images"), exportFolderPath("Images", group = null))
        assertEquals(listOf("Images", "Chapter 1"), exportFolderPath("Images", null, "Chapter 1"))
        // Grouped: the group between the format and the project.
        assertEquals(
            listOf("Images", "blind", "blind 24"),
            exportFolderPath("Images", "blind", "blind 24"),
        )
        // A blank group is no group.
        assertEquals(listOf("OCR texts"), exportFolderPath("OCR texts", "  "))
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
