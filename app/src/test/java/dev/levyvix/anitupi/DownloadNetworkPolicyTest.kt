package dev.levyvix.anitupi

import dev.levyvix.anitupi.download.DownloadNetworkPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNetworkPolicyTest {
    @Test
    fun wifiOnlyRequiresUnmeteredNetwork() {
        assertTrue(DownloadNetworkPolicy.usesUnmetered(true))
        assertFalse(DownloadNetworkPolicy.usesUnmetered(false))
    }
}
