package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.model.IntroSkip
import org.junit.Assert.assertEquals
import org.junit.Test

class IntroSkipTest {
    @Test
    fun exposesAllowedOptionsAndDefault() {
        assertEquals(listOf(60, 80, 90, 120), IntroSkip.OPTIONS)
        assertEquals(80, IntroSkip.DEFAULT_SECONDS)
        assertEquals(80, IntroSkip.sanitize(80))
    }

    @Test
    fun keepsValidOptions() {
        IntroSkip.OPTIONS.forEach { seconds ->
            assertEquals(seconds, IntroSkip.sanitize(seconds))
        }
    }

    @Test
    fun fallsBackToDefaultForInvalidValues() {
        assertEquals(IntroSkip.DEFAULT_SECONDS, IntroSkip.sanitize(0))
        assertEquals(IntroSkip.DEFAULT_SECONDS, IntroSkip.sanitize(-30))
        assertEquals(IntroSkip.DEFAULT_SECONDS, IntroSkip.sanitize(75))
        assertEquals(IntroSkip.DEFAULT_SECONDS, IntroSkip.sanitize(999))
    }
}
