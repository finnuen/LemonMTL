package lemon.mtl.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class BannerStateTest {
    @Test
    fun clearingTheOtherFieldLeavesTheBannerAlone() {
        val message = Notice("Could not save")
        val error = BannerState().show(message, BannerSource.MESSAGE)
        assertSame(error, error.fieldCleared(BannerSource.ERROR))
        assertNull(error.fieldCleared(BannerSource.MESSAGE).shown)
    }

    @Test
    fun sameTextReplacementGetsItsOwnIdentity() {
        val firstNotice = Notice("Saved")
        val secondNotice = Notice("Saved")
        val first = BannerState().show(firstNotice, BannerSource.MESSAGE)
        val second = first.show(secondNotice, BannerSource.MESSAGE)
        assertEquals("Saved", second.shown?.text)
        val afterStale = second.timeout(first.shown!!)
        assertSame(second.shown, afterStale.shown)
        assertNull(second.timeout(second.shown!!).shown)
    }

    @Test
    fun staleTimeoutCannotClearANewerBanner() {
        val first = BannerState().show(Notice("Busy"), BannerSource.MESSAGE)
        val replaced = first.show(Notice("Run failed"), BannerSource.ERROR)
        assertEquals(replaced, replaced.timeout(first.shown!!))
        assertNull(replaced.timeout(replaced.shown!!).shown)
    }

    @Test
    fun dismissClearsTheVisibleBanner() {
        val shown = BannerState().show(Notice("Saved"), BannerSource.MESSAGE)
        assertNull(shown.dismiss().shown)
    }

    @Test
    fun latestNoticesStayTrackedAcrossSources() {
        val message = Notice("Saved")
        val error = Notice("Run failed")
        val state = BannerState()
            .show(message, BannerSource.MESSAGE)
            .show(error, BannerSource.ERROR)
        assertSame(message, state.latestMessage)
        assertSame(error, state.latestError)
        val cleared = state.fieldCleared(BannerSource.MESSAGE)
        assertSame(error, cleared.shown?.notice)
        assertNull(cleared.latestMessage)
        assertSame(error, cleared.latestError)
    }

    @Test
    fun clearIfSameComparesIdentityAndKeepsANewerNotice() {
        val first = Any()
        val second = Any()
        assertNull(clearIfSame(first, first))
        assertSame(second, clearIfSame(second, first))
        assertNull(clearIfSame(null, null))
        assertSame(second, clearIfSame(second, null))
    }
}
