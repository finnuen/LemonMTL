package lemon.mtl.vm

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsDefaultsTest {

    @Test
    fun `the default palette is ocean`() {
        assertEquals("ocean", SettingsState().palette)
    }

    @Test
    fun `the default appearance follows the system`() {
        assertEquals("system", SettingsState().theme)
    }
}
