package lemon.mtl.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Both language dropdowns read these lists, so they must be A -> Z. */
class LanguagesTest {

    @Test
    fun `source and target languages are listed A to Z`() {
        assertEquals(Languages.SOURCES.sorted(), Languages.SOURCES)
        assertEquals(Languages.TARGETS.sorted(), Languages.TARGETS)
        assertTrue(Languages.SOURCES.isNotEmpty())
        assertTrue(Languages.TARGETS.isNotEmpty())
    }
}
