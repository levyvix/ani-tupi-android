package dev.levyvix.anitupi

import dev.levyvix.anitupi.playback.TrackingPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackingPolicyTest {
    @Test
    fun tracksWhenIncognitoIsOff() {
        assertTrue(TrackingPolicy.shouldTrack(incognito = false))
    }

    @Test
    fun skipsTrackingWhenIncognitoIsOn() {
        assertFalse(TrackingPolicy.shouldTrack(incognito = true))
    }
}
