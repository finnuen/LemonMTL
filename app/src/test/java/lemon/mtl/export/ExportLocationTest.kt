package lemon.mtl.export

import org.junit.Assert.assertEquals
import org.junit.Test

class ExportLocationTest {

    @Test
    fun `no folder means the default Exports tree`() {
        assertEquals("Lemon MTL / Exports", ExportLocation.label(""))
    }

    @Test
    fun `the format's own folder is part of the label`() {
        assertEquals("Lemon MTL / Exports / Comic Archive", ExportLocation.label("", ExportFormat.CBZ))
        assertEquals("Lemon MTL / Exports / Images", ExportLocation.label("", ExportFormat.IMAGES))
    }

    @Test
    fun `an external storage tree shows the readable path`() {
        val uri = "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FLemon%20MTL"
        assertEquals("Download / Lemon MTL", ExportLocation.label(uri))
    }

    @Test
    fun `a tree without a volume prefix still reads`() {
        val uri = "content://com.android.providers.downloads.documents/tree/My%20Comics"
        assertEquals("My Comics", ExportLocation.label(uri))
    }

    @Test
    fun `describe appends the format folder and the project`() {
        assertEquals(
            "Download / Lemon MTL / Images / My Project",
            ExportLocation.describe(
                "content://x/tree/primary%3ADownload%2FLemon%20MTL",
                ExportFormat.IMAGES,
                "My Project",
            ),
        )
    }

    @Test
    fun `describe names the group before the project`() {
        assertEquals(
            "Lemon MTL / Exports / Images / blind / blind 24",
            ExportLocation.describe("", ExportFormat.IMAGES, "blind 24", group = "blind"),
        )
    }

    @Test
    fun `the save-location label names a project's group, not a group export's`() {
        assertEquals("Lemon MTL / Exports / Images", ExportLocation.label("", ExportFormat.IMAGES))
        assertEquals(
            "Lemon MTL / Exports / Images / blind",
            ExportLocation.label("", ExportFormat.IMAGES, group = "blind"),
        )
    }
}
