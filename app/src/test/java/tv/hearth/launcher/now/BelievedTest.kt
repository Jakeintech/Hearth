package tv.hearth.launcher.now

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class BelievedTest {
    private object None : Controls {
        override fun playPause() = Unit
        override fun next() = Unit
        override fun previous() = Unit
        override fun skipTo(id: Long) = Unit
        override fun seekTo(positionMillis: Long) = Unit
        override val canSeek = false
        override fun open() = Unit
    }

    private fun song(at: Long, updated: Long, title: String = "A song") = NowPlaying("player", title, "Somebody", null, null, true, at, updated, 1f, 200_000, None)

    @Test fun aPlayerThatSaysItIsBufferingLongAgo_isNotBelieved() {
        val before = song(23_000, 100_000)
        val got = believed(before, song(7_949, 105_000), buffering = true, now = 105_000)
        assertEquals(28_000, positionAt(got.positionMillis, got.updatedAt, got.speed, true, got.durationMillis, 105_000))
    }

    @Test fun whatItSaysWhilePlaying_isAlwaysBelieved_evenAfterGoingBack() {
        val next = song(7_949, 105_000)
        assertSame(next, believed(song(23_000, 100_000), next, buffering = false, now = 105_000))
    }

    @Test fun anotherSong_startsWhereItSays() {
        val next = song(0, 105_000, "Another")
        assertSame(next, believed(song(23_000, 100_000), next, buffering = true, now = 105_000))
        assertSame(next, believed(null, next, buffering = true, now = 105_000))
    }
}
