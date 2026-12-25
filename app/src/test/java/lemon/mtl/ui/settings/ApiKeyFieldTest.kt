package lemon.mtl.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ApiKeyFieldTest {

    @Test
    fun `known prefix stays whole with four characters and ellipsis`() {
        assertEquals(
            "ok_live_8nJn...ab12",
            keyIndicator("ok_live_8nJnAbCdEfGh12ab12"),
        )
        assertEquals(
            "sk-proj-AbCd...wxyz",
            keyIndicator("sk-proj-AbCdEfGh1234wxyz"),
        )
        assertEquals(
            "sk-or-v1-AbCd...wxyz",
            keyIndicator("sk-or-v1-AbCdEfGh1234wxyz"),
        )
        assertEquals(
            "vck_AbCd...wxyz",
            keyIndicator("vck_AbCdEfGh1234wxyz"),
        )
    }

    @Test
    fun `a hyphen or underscore in the body is not part of the prefix`() {
        assertEquals(
            "sk-abc-...5678",
            keyIndicator("sk-abc-def-12345678"),
        )
        assertEquals(
            "ok_live_8nJn...ab12",
            keyIndicator("ok_live_8nJn_abcd12ab12"),
        )
    }

    @Test
    fun `without a known prefix it shows four characters from each end`() {
        assertEquals(
            "AbCd...wxyz",
            keyIndicator("AbCdEfGh1234wxyz"),
        )
        assertEquals(
            "AIzaSyDx...abcd",
            keyIndicator("AIzaSyDx12345678abcd"),
        )
    }

    @Test
    fun `short keys stay all bullets`() {
        assertEquals("\u2022\u2022\u2022\u2022\u2022\u2022", keyIndicator("abc123"))
        assertEquals("\u2022".repeat(10), keyIndicator("1234567890"))
    }

    @Test
    fun `a prefix that would reveal the whole key falls back to the unprefixed form`() {
        assertEquals(
            "sk-p...5678",
            keyIndicator("sk-proj-12345678"),
        )
        assertEquals(
            "sk-a...6789",
            keyIndicator("sk-ant-api03-123456789"),
        )
        assertEquals(
            "sk-p...8901",
            keyIndicator("sk-proj-12345678901"),
        )
    }

    @Test
    fun `a prefix keeps four hidden characters between the visible ends`() {
        assertEquals(
            "sk-proj-1234...9012",
            keyIndicator("sk-proj-123456789012"),
        )
    }
}
