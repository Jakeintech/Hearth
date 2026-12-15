package tv.hearth.launcher.lumen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.hearth.launcher.now.Lyric
import tv.hearth.launcher.now.Shades

/** The lines here are made up for the test. */
class CharacterTest {
    private fun song(every: Long, vararg lines: String) = Character.of(lines.mapIndexed { i, l -> Lyric(i * every, l) })

    private val cheer = song(
        2_000, "hey girl you talk that trash", "bring it to the bleachers then", "ooh huh shake it out", "stomp it like a boss", "yellow yellow y e l l o w", "ooh huh shake it out",
        "stomp it like a boss", "yellow yellow y e l l o w", "ooh huh shake it out", "stomp it like a boss", "hey hey hey uh huh",
    )
    private val lament = song(
        5_000, "I am alone and the house is cold", "you left without goodbye", "tears on an empty bed", "I miss the way you were", "everything is broken and gone", "never thought that I could hurt",
    )

    @Test fun aChantWithAttitude_isSassy_whateverItsCoverLooksLike() {
        assertEquals(Mood.Sassy, cheer.mood)
        val grey = cheer.shades(Shades.Pearl)
        assertTrue("${grey.hues}", grey.bold && grey.hues.any { it in 315f..340f } && grey.hues.any { it in 44f..56f })
        assertTrue("${cheer.groove}", cheer.groove > 0.7f)
    }

    @Test fun aLament_isBlue_andKeepsStill() {
        assertEquals(Mood.Sad, lament.mood)
        assertTrue("${lament.groove}", lament.groove < 0.3f && lament.groove < cheer.groove - 0.4f)
    }

    @Test fun theCoversOwnHue_isTakenWhereItSuits() {
        val h = cheer.shades(Shades(listOf(335f to 0.9f))).hues
        assertTrue("$h", 335f in h)
    }

    @Test fun withoutWords_theCoverLeads() {
        assertNull(Character.of(null).mood)
        val cover = Shades(listOf(120f to 0.9f))
        assertTrue(Character.of(emptyList()).shades(cover) === cover)
    }

    @Test fun yellow_staysYellow() {
        val bold = Shades(listOf(50f to 0.95f), bold = true)
        for (p in listOf(0f, 0.5f, 0.99f)) assertTrue(bold.note(p, 0, 0.5f).hue in 42f..58f)
    }
}
