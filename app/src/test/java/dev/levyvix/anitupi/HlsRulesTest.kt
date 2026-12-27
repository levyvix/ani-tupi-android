package dev.levyvix.anitupi

import dev.levyvix.anitupi.domain.DownloadQuality
import dev.levyvix.anitupi.domain.HlsRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsRulesTest {
    private val master =
        listOf(
            "#EXTM3U",
            "#EXT-X-VERSION:3",
            "#EXT-X-INDEPENDENT-SEGMENTS",
            "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aud\",NAME=\"PT\",DEFAULT=YES,AUTOSELECT=YES,URI=\"audio/pt.m3u8\"",
            "#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,CODECS=\"avc1.42c01e,mp4a.40.2\",AUDIO=\"aud\"",
            "360/video.m3u8",
            "#EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720,CODECS=\"avc1.4d401f,mp4a.40.2\",AUDIO=\"aud\"",
            "720/video.m3u8",
            "#EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080,CODECS=\"avc1.640028,mp4a.40.2\",AUDIO=\"aud\"",
            "1080/video.m3u8",
        ).joinToString("\r\n")

    @Test
    fun selectsOnlyTheRequestedVariantAndKeepsAudioRendition() {
        val filtered = HlsRules.filterMasterPlaylist(master, DownloadQuality.P720)
        assertNotNull(filtered)
        filtered!!
        assertTrue(filtered.contains("720/video.m3u8"))
        assertFalse(filtered.contains("360/video.m3u8"))
        assertFalse(filtered.contains("1080/video.m3u8"))
        assertTrue(filtered.contains("#EXT-X-MEDIA:TYPE=AUDIO"))
        assertTrue(filtered.contains("audio/pt.m3u8"))
        assertTrue(filtered.startsWith("#EXTM3U"))
        assertTrue(filtered.endsWith("\n"))
    }

    @Test
    fun selectsBestAndEconomyVariants() {
        val best = HlsRules.filterMasterPlaylist(master, DownloadQuality.BEST)!!
        assertTrue(best.contains("1080/video.m3u8"))
        assertFalse(best.contains("720/video.m3u8"))
        assertFalse(best.contains("360/video.m3u8"))

        val economy = HlsRules.filterMasterPlaylist(master, DownloadQuality.ECONOMY)!!
        assertTrue(economy.contains("360/video.m3u8"))
        assertFalse(economy.contains("720/video.m3u8"))
        assertFalse(economy.contains("1080/video.m3u8"))
    }

    @Test
    fun capsTargetHeightOrFallsBackToLowestAvailable() {
        val p480 = HlsRules.filterMasterPlaylist(master, DownloadQuality.P480)!!
        assertTrue(p480.contains("360/video.m3u8"))
        assertFalse(p480.contains("720/video.m3u8"))

        val onlyHigh =
            listOf(
                "#EXTM3U",
                "#EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720",
                "720/video.m3u8",
                "#EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080",
                "1080/video.m3u8",
            ).joinToString("\n")
        val capped = HlsRules.filterMasterPlaylist(onlyHigh, DownloadQuality.P480)!!
        assertTrue(capped.contains("720/video.m3u8"))
        assertFalse(capped.contains("1080/video.m3u8"))
    }

    @Test
    fun normalizesUnknownQualityToDefault() {
        val filtered = HlsRules.filterMasterPlaylist(master, "unknown")!!
        assertTrue(filtered.contains("720/video.m3u8"))
        assertFalse(filtered.contains("1080/video.m3u8"))
        assertEquals(DownloadQuality.DEFAULT, DownloadQuality.normalize("unknown"))
        assertEquals(DownloadQuality.P720, DownloadQuality.normalize(null))
        assertEquals("Menor", DownloadQuality.label(DownloadQuality.ECONOMY))
        assertEquals(480, DownloadQuality.targetHeight(DownloadQuality.P480))
        assertNull(DownloadQuality.targetHeight(DownloadQuality.BEST))
    }

    @Test
    fun picksByBandwidthWhenResolutionIsMissing() {
        val noResolution =
            listOf(
                "#EXTM3U",
                "#EXT-X-STREAM-INF:BANDWIDTH=900000",
                "low.m3u8",
                "#EXT-X-STREAM-INF:BANDWIDTH=3000000",
                "high.m3u8",
            ).joinToString("\n")
        assertTrue(HlsRules.filterMasterPlaylist(noResolution, DownloadQuality.ECONOMY)!!.contains("low.m3u8"))
        assertTrue(HlsRules.filterMasterPlaylist(noResolution, DownloadQuality.BEST)!!.contains("high.m3u8"))
    }

    @Test
    fun ignoresMediaPlaylistsAndSingleVariantMasters() {
        val mediaPlaylist =
            listOf(
                "#EXTM3U",
                "#EXT-X-TARGETDURATION:10",
                "#EXTINF:10.0,",
                "seg0.ts",
                "#EXT-X-ENDLIST",
            ).joinToString("\n")
        assertNull(HlsRules.filterMasterPlaylist(mediaPlaylist, DownloadQuality.P720))

        val singleVariant =
            listOf(
                "#EXTM3U",
                "#EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720",
                "720/video.m3u8",
            ).joinToString("\n")
        assertNull(HlsRules.filterMasterPlaylist(singleVariant, DownloadQuality.P720))
        assertNull(HlsRules.filterMasterPlaylist("", DownloadQuality.P720))
    }
}
