package dev.levyvix.anitupi

import androidx.media3.exoplayer.offline.Download
import dev.levyvix.anitupi.domain.DownloadRules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadRetryTest {
    @Test
    fun onlyFailedDownloadsCanBeRetried() {
        assertTrue(DownloadRules.canRetry(Download.STATE_FAILED))
        assertFalse(DownloadRules.canRetry(Download.STATE_QUEUED))
        assertFalse(DownloadRules.canRetry(Download.STATE_STOPPED))
        assertFalse(DownloadRules.canRetry(Download.STATE_DOWNLOADING))
        assertFalse(DownloadRules.canRetry(Download.STATE_COMPLETED))
        assertFalse(DownloadRules.canRetry(Download.STATE_REMOVING))
        assertFalse(DownloadRules.canRetry(Download.STATE_RESTARTING))
    }

    @Test
    fun identifiesStatesThatNeedProgressPolling() {
        assertTrue(DownloadRules.isActiveState(Download.STATE_DOWNLOADING))
        assertTrue(DownloadRules.isActiveState(Download.STATE_QUEUED))
        assertTrue(DownloadRules.isActiveState(Download.STATE_STOPPED))
        assertTrue(DownloadRules.isActiveState(Download.STATE_RESTARTING))
        assertFalse(DownloadRules.isActiveState(Download.STATE_FAILED))
        assertFalse(DownloadRules.isActiveState(Download.STATE_COMPLETED))
    }
}
