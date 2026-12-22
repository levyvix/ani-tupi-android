package dev.levyvix.anitupi

import androidx.media3.exoplayer.offline.Download
import dev.levyvix.anitupi.download.Downloads
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadRetryTest {
    @Test
    fun onlyFailedDownloadsCanBeRetried() {
        assertTrue(Downloads.canRetry(Download.STATE_FAILED))
        assertFalse(Downloads.canRetry(Download.STATE_QUEUED))
        assertFalse(Downloads.canRetry(Download.STATE_STOPPED))
        assertFalse(Downloads.canRetry(Download.STATE_DOWNLOADING))
        assertFalse(Downloads.canRetry(Download.STATE_COMPLETED))
        assertFalse(Downloads.canRetry(Download.STATE_REMOVING))
        assertFalse(Downloads.canRetry(Download.STATE_RESTARTING))
    }

    @Test
    fun identifiesStatesThatNeedProgressPolling() {
        assertTrue(Downloads.isActiveState(Download.STATE_DOWNLOADING))
        assertTrue(Downloads.isActiveState(Download.STATE_QUEUED))
        assertTrue(Downloads.isActiveState(Download.STATE_STOPPED))
        assertTrue(Downloads.isActiveState(Download.STATE_RESTARTING))
        assertFalse(Downloads.isActiveState(Download.STATE_FAILED))
        assertFalse(Downloads.isActiveState(Download.STATE_COMPLETED))
    }
}
