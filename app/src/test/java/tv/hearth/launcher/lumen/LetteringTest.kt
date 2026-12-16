package tv.hearth.launcher.lumen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LetteringTest {
    @Test fun eachWord_isWhereTheMarbleIsAsItIsSung_ifThereIsRoom() {
        val places = listOf(0f, 0.5f, 1.1f, 1.6f)
        val l = Lettering.set(listOf(2f, 3f, 2.5f, 3f), places, 2.4f, 0.10f)!!
        assertEquals(places, l.at)
        assertEquals(0.10f, l.tall, 1e-6f)
    }

    @Test fun wordsNeverRunIntoOneAnother_andTheLineEndsInTime() {
        val widths = listOf(3f, 1.2f, 6f, 2f, 4f, 3f)
        val places = List(6) { it * 0.33f }
        val l = Lettering.set(widths, places, 2.3f, 0.16f)!!
        for (i in 1 until 6) assertTrue(l.at[i] >= l.at[i - 1] + l.wide[i - 1])
        assertTrue(l.length <= 2.3f && l.tall >= Lettering.LEAST)
        for (i in 0 until 6) assertTrue(abs(l.at[i] - places[i]) < 0.28f)
    }

    @Test fun whatWouldBeTooSmallToRead_isNotPainted() {
        assertEquals(null, Lettering.set(List(14) { 5f }, List(14) { it * 0.1f }, 1.5f, 0.10f))
    }

    @Test fun howFarAlongTheMarbleIs_growsWithTheBeat_andRunsThroughThePieces() {
        val r = Run(5)
        var n = 0
        while (r.placed.size < 12 && n++ < 200) r.lay(Run.Ask(0.5f, false, false, 0.5f))
        var last = -1f
        var b = 12.0
        while (true) {
            val (x, _) = r.along(b) ?: break
            assertTrue("$b: $last to $x", x >= last - 1e-3f && (last < 0 || x - last < 0.35f))
            last = x
            b += 0.1
        }
        assertTrue(last > 5f)
        assertEquals(null, r.along(10_000.0))
    }
}
