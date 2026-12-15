package tv.hearth.launcher.lumen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LettersTest {
    private val square = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
    private val hole = floatArrayOf(0.25f, 0.25f, 0.25f, 0.75f, 0.75f, 0.75f, 0.75f, 0.25f)

    @Test fun aLetterWithAHole_isFilledRoundIt() {
        val l = Letters(listOf(square, hole))
        assertEquals(0.75f, l.area, 0.01f)
        assertEquals(1f, l.width, 1e-4f)
    }

    @Test fun itsSides_faceOutwards() {
        for (e in Letters(listOf(square, hole)).edges) {
            val x = (e[0] + e[2]) / 2 - 0.5f
            val y = (e[1] + e[3]) / 2 - 0.5f
            val outer = maxOf(Math.abs(x), Math.abs(y)) > 0.4f
            // Away from the middle on the outside, towards it in the hole.
            assertEquals(outer, x * e[4] + y * e[5] > 0)
        }
    }

    @Test fun aTileWithAWord_isBuiltOfItsLetters() {
        Letters.outline = { listOf(square, hole) }
        val with = Kit.tiles(1.7f, 0.2f, listOf(0.2f, 0.25f, 0.2f), 0.2f, 0.26f, emptyList(), listOf("O", null))!!
        assertEquals(listOf("O", null), with.tiles.map { it.word })
        val b = Body(with)
        assertTrue(b.corners.all { it.isFinite() } && b.faces.size % 3 == 0)
        Letters.outline = null
    }
}
