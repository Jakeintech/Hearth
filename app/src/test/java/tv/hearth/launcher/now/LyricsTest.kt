package tv.hearth.launcher.now

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LyricsTest {
    private val lrc = """
        [ar:Someone]
        [00:01.50] First line
        [00:05.00]Second line
        [00:09.25]
        [01:02.00] [01:30.5] Chorus
    """.trimIndent()

    @Test fun parse_readsTimesAndWords_skipsTags_andRepeatsAChorusAtEachTime() {
        val lines = parseLrc(lrc)
        assertEquals(
            listOf(1_500L to "First line", 5_000L to "Second line", 9_250L to "", 62_000L to "Chorus", 90_500L to "Chorus"),
            lines.map { it.atMillis to it.text },
        )
    }

    @Test fun parse_ofNothingUseful_isEmpty() {
        assertEquals(emptyList<Lyric>(), parseLrc(""))
        assertEquals(emptyList<Lyric>(), parseLrc("just words\nno times"))
    }

    @Test fun lineAt_isTheLastOneStarted_andNoneBeforeTheFirst() {
        val lines = parseLrc(lrc)
        assertEquals(-1, lineAt(lines, 1_000))
        assertEquals(0, lineAt(lines, 1_500))
        assertEquals(1, lineAt(lines, 8_999))
        assertEquals(2, lineAt(lines, 9_250))
        assertEquals(4, lineAt(lines, 3_600_000))
    }

    private val body = """{"syncedLyrics":"[00:01.00] Hello","instrumental":false}"""

    @Test fun find_asksByArtistTitleAndLength_andCachesTheAnswer() {
        val asked = mutableListOf<String>()
        val source = LyricsSource { url -> asked += url; body }
        val first = source.find("The Band", "A song & more", 214_000)
        assertEquals(listOf("Hello"), first?.map { it.text })
        assertEquals(first, source.find("The Band", "A song & more", 214_000))
        assertEquals(1, asked.size)
        val url = asked.single()
        assertEquals(true, url.startsWith("https://lrclib.net/api/get?"))
        assertEquals(true, "artist_name=The+Band" in url && "track_name=A+song+%26+more" in url && "duration=214" in url)
    }

    @Test fun find_remembersThatThereAreNone_andDoesNotAskAgain() {
        var asked = 0
        val source = LyricsSource { asked++; null }
        assertNull(source.find("A", "B", 1_000))
        assertNull(source.find("A", "B", 1_000))
        assertEquals(1 + 1, asked) // the exact lookup and the search, once
    }

    @Test fun find_fallsBackToSearch_andTakesTheFirstWithTimes() {
        val source = LyricsSource { url ->
            if ("/api/get?" in url) null
            else """[{"syncedLyrics":null},{"syncedLyrics":"[00:02.00] Found it"}]"""
        }
        assertEquals(listOf("Found it"), source.find("A", "B", null)?.map { it.text })
    }

    @Test fun find_takesTheVersionNearestInLength_andNoneThatIsAnotherEdit() {
        val source = LyricsSource { url ->
            if ("/api/get?" in url) null
            else """[{"duration":230,"syncedLyrics":"[00:20.00] Long intro"},{"duration":201,"syncedLyrics":"[00:02.00] This one"}]"""
        }
        assertEquals(listOf("This one"), source.find("A", "B", 200_000)?.map { it.text })
        assertNull(source.find("A", "B", 260_000))
    }

    @Test fun find_ignoresInstrumentals_andBlankNames() {
        val source = LyricsSource { """{"syncedLyrics":"[00:01.00] x","instrumental":true}""" }
        assertNull(source.find("A", "B", 1_000))
        assertNull(LyricsSource { body }.find("", "B", 1_000))
    }

    @org.junit.Test fun wordStarts_runFromTheLineStart_inOrder_andFinishBeforeTheNextLine() {
        val starts = wordStarts(listOf("Is", "this", "the", "real", "life?"), 10_000, 14_000)
        assertEquals(10_000L, starts.first())
        assertEquals(starts.sorted(), starts)
        org.junit.Assert.assertTrue(starts.last() < 14_000)
        assertEquals(emptyList<Long>(), wordStarts(emptyList(), 0, 1000))
    }
}
