package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Page file names carry the chapter order (1.529, reshaped 1.531, `pg-` back
 * 1.536).
 *
 * The order has to read off the folder because a recovered project has no scene
 * (1.525): sorting `pg-a1b2c3d4` by name is random order.
 */
class PageNamesTest {

    @Test
    fun `the number is prepended and the full page id follows`() {
        assertEquals("0001-pg-a1b2c3d4.png", PageNames.pageImageName(1, "pg-a1b2c3d4", "png"))
        assertEquals("0042-pg-a1b2c3d4.webp", PageNames.pageImageName(42, "pg-a1b2c3d4", "webp"))
        assertEquals("9999-pg-a1b2c3d4.jpg", PageNames.pageImageName(9999, "pg-a1b2c3d4", "jpg"))
    }

    @Test
    fun `a fifth digit still parses`() {
        // Past 9999 the number is wider than the padding, and splitting on a
        // fixed offset would eat the first digit of the id.
        val name = PageNames.pageImageName(12345, "pg-a1b2c3d4", "png")
        assertEquals("12345-pg-a1b2c3d4.png", name)
        assertEquals("pg-a1b2c3d4", PageNames.pageIdOf(name))
        assertEquals(12345, PageNames.positionOf(name))
    }

    @Test
    fun `the 1_536 shape reads back`() {
        assertEquals("pg-a1b2c3d4", PageNames.pageIdOf("0003-pg-a1b2c3d4.png"))
        assertEquals(3, PageNames.positionOf("0003-pg-a1b2c3d4.png"))
    }

    @Test
    fun `the 1_531 shape still reads back`() {
        assertEquals("pg-a1b2c3d4", PageNames.pageIdOf("0003-a1b2c3d4.png"))
        assertEquals(3, PageNames.positionOf("0003-a1b2c3d4.png"))
    }

    @Test
    fun `the 1_529 shape still reads back`() {
        assertEquals("pg-a1b2c3d4", PageNames.pageIdOf("pg-0003-pg-a1b2c3d4.png"))
        assertEquals(3, PageNames.positionOf("pg-0003-pg-a1b2c3d4.png"))
    }

    @Test
    fun `the older unnumbered shape still reads back`() {
        assertEquals("pg-a1b2c3d4", PageNames.pageIdOf("pg-a1b2c3d4.png"))
        assertNull("an old file carries no order", PageNames.positionOf("pg-a1b2c3d4.png"))
    }

    @Test
    fun `a legacy id that begins with digits is read whole`() {
        // `pg-0003abcd` is an old id, not position 3: there is no dash after the
        // digits, and the number branch must not fire.
        assertEquals("pg-0003abcd", PageNames.pageIdOf("pg-0003abcd.png"))
        assertNull(PageNames.positionOf("pg-0003abcd.png"))
    }

    @Test
    fun `a missing extension still yields the id`() {
        assertEquals("pg-a1b2c3d4", PageNames.pageIdOf("0001-a1b2c3d4"))
        assertEquals("pg-a1b2c3d4", PageNames.pageIdOf("0001-pg-a1b2c3d4"))
        assertEquals("pg-a1b2c3d4", PageNames.pageIdOf("pg-0001-pg-a1b2c3d4"))
    }

    @Test
    fun `a file that is not a page is refused`() {
        assertNull(PageNames.pageIdOf("cover.png"))
        assertNull(PageNames.pageIdOf("pg-.png"))
        assertNull(PageNames.pageIdOf("pg-0002-.png"))
        assertNull(PageNames.pageIdOf("0002-.png"))
        assertNull(PageNames.pageIdOf("0002-pg-.png"))
        // A pre-1.529 adopted folder keeps its original names.
        assertNull(PageNames.pageIdOf("123-cover.jpg"))
        assertNull(PageNames.pageIdOf("0003-nothex.png"))
        assertNull(PageNames.pageIdOf("0003-a1b2c3d.png"))
        assertNull(PageNames.pageIdOf("0003-pg-a1b2c3d.png"))
    }

    @Test
    fun `matching finds the page in any shape`() {
        assertTrue(PageNames.matchesPage("0001-pg-a1b2c3d4.png", "pg-a1b2c3d4"))
        assertTrue(PageNames.matchesPage("0001-a1b2c3d4.png", "pg-a1b2c3d4"))
        assertTrue(PageNames.matchesPage("pg-0001-pg-a1b2c3d4.png", "pg-a1b2c3d4"))
        assertTrue(PageNames.matchesPage("pg-a1b2c3d4.png", "pg-a1b2c3d4"))
        assertFalse(PageNames.matchesPage("0001-ffffffff.png", "pg-a1b2c3d4"))
        assertFalse(PageNames.matchesPage("0001-pg-ffffffff.png", "pg-a1b2c3d4"))
    }

    @Test
    fun `renaming keeps the id, so overlays keep their name`() {
        // Overlays are `<pageId>-<millis>.png`; the whole point of moving the
        // order into the image name is that this stays true.
        val before = "pg-a1b2c3d4"
        val after = PageNames.pageIdOf(PageNames.pageImageName(7, before, "png"))
        assertEquals(before, after)
    }
}
