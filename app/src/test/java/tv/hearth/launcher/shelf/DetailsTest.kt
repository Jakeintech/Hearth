package tv.hearth.launcher.shelf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DetailsTest {
    private val minute = 60_000L

    @Test fun progress_isKnownOnlyPartWayThrough() {
        assertEquals(0.25f, progress(10 * minute, 40 * minute)!!, 0.001f)
        assertNull(progress(null, 40 * minute))
        assertNull(progress(10 * minute, null))
        assertNull(progress(0, 40 * minute))
        assertNull(progress(40 * minute, 40 * minute))
        assertNull(progress(10 * minute, 0))
    }

    @Test fun minutesLeft_roundsUp() {
        assertEquals(30, minutesLeft(10 * minute, 40 * minute))
        assertEquals(1, minutesLeft(40 * minute - 5_000, 40 * minute))
        assertNull(minutesLeft(0, 40 * minute))
    }

    @Test fun postersByApp_keepsWhatTheAppSaidAboutTheEpisode() {
        val row = Row(
            "a", "A show", "https://x.test/a.png", null, true,
            episodeTitle = "The one", season = "2", episode = "5", description = "What happens.",
            durationMillis = 40 * minute, positionMillis = 10 * minute, kind = 1,
        )
        val poster = postersByApp(listOf(row)).getValue("a").single()
        assertEquals(listOf("The one", "2", "5", "What happens."), listOf(poster.episodeTitle, poster.season, poster.episode, poster.description))
        assertEquals(30, minutesLeft(poster.positionMillis, poster.durationMillis))
        assertEquals(1, poster.kind)
    }
}
