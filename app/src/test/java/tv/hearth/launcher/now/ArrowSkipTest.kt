package tv.hearth.launcher.now

import org.junit.Assert.assertEquals
import org.junit.Test

class ArrowSkipTest {
    private val calls = mutableListOf<String>()
    private fun controls(seek: Boolean) = object : Controls {
        override fun playPause() { calls += "playPause" }
        override fun next() { calls += "next" }
        override fun previous() { calls += "previous" }
        override fun open() {}
        override fun seekTo(positionMillis: Long) { calls += "seek$positionMillis" }
        override val canSeek: Boolean get() = seek
    }

    /** Paused at [at] in a [length] song, so the position does not move while the test runs. */
    private fun song(at: Long, length: Long? = 200_000, seek: Boolean = true) =
        NowPlaying("p", "t", "a", null, null, false, at, 0, 1f, length, controls(seek))

    @Test fun right_jumpsFifteenSeconds() {
        arrowSkip(song(60_000), forward = true, doubleTap = false, clockMillis = 0)
        assertEquals(listOf("seek75000"), calls)
    }

    @Test fun right_withFifteenSecondsOrLessLeft_goesToTheNextSong() {
        arrowSkip(song(190_000), forward = true, doubleTap = false, clockMillis = 0)
        arrowSkip(song(185_000), forward = true, doubleTap = false, clockMillis = 0)
        assertEquals(listOf("next", "next"), calls)
    }

    @Test fun left_jumpsBackFifteenSeconds_orGoesToThePreviousSongNearTheStart() {
        arrowSkip(song(60_000), forward = false, doubleTap = false, clockMillis = 0)
        arrowSkip(song(10_000), forward = false, doubleTap = false, clockMillis = 0)
        assertEquals(listOf("seek45000", "previous"), calls)
    }

    @Test fun aDoubleTap_skipsTheSong_inEitherDirection() {
        arrowSkip(song(60_000), forward = true, doubleTap = true, clockMillis = 0)
        arrowSkip(song(60_000), forward = false, doubleTap = true, clockMillis = 0)
        assertEquals(listOf("next", "previous"), calls)
    }

    @Test fun anAppThatCannotSeek_skipsSongsInstead() {
        arrowSkip(song(60_000, seek = false), forward = true, doubleTap = false, clockMillis = 0)
        arrowSkip(song(60_000, seek = false), forward = false, doubleTap = false, clockMillis = 0)
        assertEquals(listOf("next", "previous"), calls)
    }

    @Test fun anUnknownLength_cannotBeSeekedForward_soItSkips() {
        arrowSkip(song(60_000, length = null), forward = true, doubleTap = false, clockMillis = 0)
        assertEquals(listOf("next"), calls)
    }
}
