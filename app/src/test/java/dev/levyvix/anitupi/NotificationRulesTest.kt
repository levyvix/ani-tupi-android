package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.model.AppNotification
import dev.levyvix.anitupi.data.model.NotificationKind
import dev.levyvix.anitupi.domain.NotificationRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationRulesTest {
    private fun item(
        id: String,
        createdAt: Long,
        read: Boolean = false,
    ) = AppNotification(
        id = id,
        kind = NotificationKind.NEW_EPISODE,
        title = "Anime",
        body = "EP 1 disponível",
        createdAt = createdAt,
        read = read,
    )

    @Test
    fun buildsNewEpisodeNotificationWithRange() {
        val single =
            NotificationRules.newEpisode(
                anilistId = 10,
                animeTitle = "Frieren",
                cover = "cover.jpg",
                episodes = listOf(5),
                createdAt = 1000,
            )
        assertEquals("new-episode-10-5", single?.id)
        assertEquals(NotificationKind.NEW_EPISODE, single?.kind)
        assertEquals("EP 5 disponível", single?.body)
        assertEquals(5, single?.episodeNumber)

        val range =
            NotificationRules.newEpisode(
                anilistId = 10,
                animeTitle = "Frieren",
                cover = null,
                episodes = listOf(7, 5, 6),
                createdAt = 2000,
            )
        assertEquals("EPs 5–7 disponíveis", range?.body)
        assertEquals(7, range?.episodeNumber)

        assertNull(
            NotificationRules.newEpisode(
                anilistId = 10,
                animeTitle = "Frieren",
                cover = null,
                episodes = emptyList(),
                createdAt = 2000,
            ),
        )
    }

    @Test
    fun buildsAnimeAddedAndDownloadNotifications() {
        val added = NotificationRules.animeAdded(42, "Dandadan", "c.jpg", createdAt = 10)
        assertEquals("anime-added-42", added.id)
        assertEquals(NotificationKind.ANIME_ADDED, added.kind)
        assertEquals("Dandadan", added.title)
        assertFalse(added.read)

        val download =
            NotificationRules.downloadCompleted(
                animeTitle = "Dandadan",
                episodes = listOf(3),
                anilistId = 42,
                cover = "c.jpg",
                audio = "DUB",
                createdAt = 20,
            )
        assertEquals("download-42-dublado", download.id)
        assertEquals("EP 3 baixado · Dublado", download.body)
        assertEquals(listOf(3), download.episodeNumbers)
        assertEquals(NotificationKind.DOWNLOAD_COMPLETED, download.kind)
    }

    @Test
    fun groupsDownloadedEpisodesOfSameAnime() {
        var items = emptyList<AppNotification>()
        for (ep in listOf(1, 2, 3, 4)) {
            items =
                NotificationRules.addDownload(
                    existing = items,
                    animeTitle = "Dandadan",
                    episodeNumber = ep,
                    anilistId = 42,
                    cover = "c.jpg",
                    audio = "LEG",
                    createdAt = ep.toLong(),
                )
        }
        val single = items.single()
        assertEquals(NotificationKind.DOWNLOAD_COMPLETED, single.kind)
        assertEquals(listOf(1, 2, 3, 4), single.episodeNumbers)
        assertEquals(4, single.episodeNumber)
        assertEquals("EPs 1–4 baixados · Legendado", single.body)
        assertEquals(4L, single.createdAt)

        val nonContiguous =
            NotificationRules
                .addDownload(
                    existing = items,
                    animeTitle = "Dandadan",
                    episodeNumber = 6,
                    anilistId = 42,
                    cover = "c.jpg",
                    audio = "LEG",
                    createdAt = 10,
                ).single()
        assertEquals(listOf(1, 2, 3, 4, 6), nonContiguous.episodeNumbers)
        assertEquals("EPs 1–4, 6 baixados · Legendado", nonContiguous.body)

        val otherAudio =
            NotificationRules.addDownload(
                existing = items,
                animeTitle = "Dandadan",
                episodeNumber = 1,
                anilistId = 42,
                cover = "c.jpg",
                audio = "DUB",
                createdAt = 11,
            )
        assertEquals(2, otherAudio.size)
        assertEquals("EP 1 baixado · Dublado", otherAudio.first().body)

        val otherAnime =
            NotificationRules.addDownload(
                existing = items,
                animeTitle = "Frieren",
                episodeNumber = 1,
                anilistId = null,
                cover = null,
                audio = null,
                createdAt = 12,
            )
        assertEquals(2, otherAnime.size)
        assertEquals("EP 1 baixado", otherAnime.first().body)
    }

    @Test
    fun dedupesByNewestIdAndRespectsCap() {
        val first = item("a", createdAt = 1)
        val second = item("b", createdAt = 2)
        assertEquals(listOf("b", "a"), NotificationRules.add(listOf(first), second).map { it.id })

        val replaced = item("a", createdAt = 3, read = false)
        val afterReplace = NotificationRules.add(listOf(first, second), replaced)
        assertEquals(listOf("a", "b"), afterReplace.map { it.id })
        assertEquals(2, afterReplace.size)

        var many = emptyList<AppNotification>()
        repeat(NotificationRules.MAX_ITEMS + 5) { index ->
            many = NotificationRules.add(many, item("n$index", createdAt = index.toLong()))
        }
        assertEquals(NotificationRules.MAX_ITEMS, many.size)
        assertEquals("n${NotificationRules.MAX_ITEMS + 4}", many.first().id)
    }

    @Test
    fun tracksUnreadAndMutations() {
        val unread = listOf(item("a", 3), item("b", 2), item("c", 1, read = true))
        assertEquals(2, NotificationRules.unreadCount(unread))

        val afterRead = NotificationRules.markRead(unread, "a")
        assertTrue(afterRead.first { it.id == "a" }.read)
        assertEquals(1, NotificationRules.unreadCount(afterRead))

        val allRead = NotificationRules.markAllRead(unread)
        assertEquals(0, NotificationRules.unreadCount(allRead))
        assertTrue(allRead.all { it.read })

        assertEquals(listOf("a", "c"), NotificationRules.remove(unread, "b").map { it.id })
    }

    @Test
    fun formatsRelativeTimeLabels() {
        val now = 10_000_000_000L
        assertEquals("agora", NotificationRules.timeLabel(now, now))
        assertEquals("agora", NotificationRules.timeLabel(now - 30_000L, now))
        assertEquals("há 5 min", NotificationRules.timeLabel(now - 5 * 60_000L, now))
        assertEquals("há 2 h", NotificationRules.timeLabel(now - 2 * 3_600_000L, now))
        assertEquals("há 3 d", NotificationRules.timeLabel(now - 3 * 86_400_000L, now))
    }
}
