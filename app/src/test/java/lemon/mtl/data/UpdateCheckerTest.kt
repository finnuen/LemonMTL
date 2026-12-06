package lemon.mtl.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun `the release body and APK come from the API reply`() {
        val json = """
            {
              "tag_name": "1.151",
              "body": "- **A change**\n  The details.",
              "html_url": "https://github.com/finnuen/LemonMTL/releases/tag/1.151",
              "assets": [
                {
                  "name": "LemonMTL.apk",
                  "browser_download_url": "https://github.com/finnuen/LemonMTL/releases/download/1.151/LemonMTL.apk",
                  "size": 106534120
                }
              ]
            }
        """.trimIndent()
        val release = UpdateChecker.parseRelease(json, "1.151")
        assertEquals("1.151", release.latest)
        assertEquals("https://github.com/finnuen/LemonMTL/releases/tag/1.151", release.downloadUrl)
        assertEquals("- **A change**\n  The details.", release.notes)
        assertEquals(
            "https://github.com/finnuen/LemonMTL/releases/download/1.151/LemonMTL.apk",
            release.assetUrl,
        )
        // The size is how a downloaded APK is recognised as complete.
        assertEquals(106534120L, release.assetSize)
    }

    @Test
    fun `a reply without an asset falls back to the latest download`() {
        val release = UpdateChecker.parseRelease(
            """{"tag_name":"v1.151","body":"","html_url":"","assets":[]}""",
            "1.151",
        )
        assertEquals("1.151", release.latest)
        assertEquals(UpdateChecker.DOWNLOAD_URL, release.downloadUrl)
        assertEquals(UpdateChecker.APK_URL, release.assetUrl)
    }

    @Test
    fun `newer numeric version wins`() {
        assertTrue(UpdateChecker.isNewer("1.10", "1.9"))
        assertTrue(UpdateChecker.isNewer("v1.1", "1.0"))
        assertTrue(UpdateChecker.isNewer("1.0.1", "1.0"))
        assertTrue(UpdateChecker.isNewer("2.0", "1.99"))
    }

    @Test
    fun `same or older is not newer`() {
        assertFalse(UpdateChecker.isNewer("1.0", "1.0"))
        assertFalse(UpdateChecker.isNewer("v1.0", "1.0"))
        assertFalse(UpdateChecker.isNewer("1.9", "1.10"))
        assertFalse(UpdateChecker.isNewer("0.9", "1.0"))
    }

    @Test
    fun `the leading v and a suffix are ignored`() {
        assertTrue(UpdateChecker.isNewer("v1.34", "1.33"))
        assertFalse(UpdateChecker.isNewer("v1.33-beta", "1.33"))
    }
}
