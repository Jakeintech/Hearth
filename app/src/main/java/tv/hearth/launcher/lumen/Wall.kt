package tv.hearth.launcher.lumen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface

/** How the words of a song are written: sprayed, printed in clean paint, or thrown as light through a stencil. One for the whole song, so that it has a hand of its own. */
internal enum class WallType {
    Spray, Print, Light;

    /** From one row to the next, for letters 1 high: enough that what hangs down from one stays out of the other. */
    val row get() = when (this) { Spray -> 1.02f; Print -> 1.14f; Light -> 1.22f }

    /** Sets [paint] for this hand. [face] is the app's own; the others are the TV's. */
    fun set(paint: Paint, face: Typeface?, mood: Mood?, loud: Boolean) {
        paint.letterSpacing = 0f
        paint.fontVariationSettings = null
        when (this) {
            Spray -> { paint.typeface = face; paint.fontVariationSettings = "'wght' 900"; paint.letterSpacing = -0.01f }
            Print -> if (mood == Mood.Sassy || mood == Mood.Fierce) paint.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                else { paint.typeface = face; paint.fontVariationSettings = if (loud) "'wght' 800" else "'wght' 600" }
            Light -> { paint.typeface = Typeface.create(Typeface.SERIF, if (loud) Typeface.BOLD else Typeface.NORMAL); paint.letterSpacing = 0.015f }
        }
    }

    companion object {
        /** Spray is for cheek and for anger, and then not always; soft songs are written in light. */
        fun of(mood: Mood?, seed: Int) = when (mood) {
            Mood.Sassy, Mood.Fierce -> if (seed.mod(5) < 3) Spray else Print
            Mood.Love, Mood.Sad, Mood.Dreamy -> Light
            Mood.Party, Mood.Sunny -> Print
            null -> if (seed.mod(3) == 0) Light else Print
        }
    }
}

/**
 * One line of the lyrics, laid out to be put on the wall or the floor. In the picture red is the letters, and green how far along the line each place is, so that
 * the shader can fill the words in one after another as they are sung. [starts] is when each word is, in milliseconds.
 */
internal class WallText(val words: List<String>, private val starts: List<Long>, val until: Long, face: Typeface?, type: WallType = WallType.Spray, mood: Mood? = null, loud: Boolean = false) {
    val from = starts.first()
    val picture: Bitmap = Bitmap.createBitmap(WIDE, HIGH, Bitmap.Config.ARGB_8888)

    /** How much of the picture the letters take up, across and down. */
    val across: Float
    val down: Float

    init {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).also { type.set(it, face, mood, loud) }
        var rows: List<IntRange> = emptyList()
        // As large as goes on three rows.
        for (size in 190 downTo 60 step 10) {
            paint.textSize = size.toFloat()
            rows = rows(paint)
            if (rows.size * size * type.row <= HIGH - 40 && rows.all { width(paint, it) <= WIDE - 60 }) break
        }
        across = (rows.maxOf { width(paint, it) } / WIDE).coerceIn(0.05f, 1f)
        down = (rows.size * paint.textSize * type.row / HIGH).coerceIn(0.05f, 1f)
        val canvas = Canvas(picture)
        val step = paint.textSize * type.row
        var y = (HIGH - rows.size * step) / 2
        val band = Paint()
        for (row in rows) {
            var x = (WIDE - width(paint, row)) / 2
            for (i in row) {
                val w = paint.measureText(words[i] + " ")
                // How far along: this word's share of the line, from its first letter to the next word's.
                val parts = 24
                for (k in 0 until parts) {
                    band.color = android.graphics.Color.rgb(0, (255 * (i + k / parts.toFloat()) / words.size).toInt(), 0)
                    canvas.drawRect(if (i == row.first && k == 0) 0f else x + w * k / parts, y, if (i == row.last && k == parts - 1) WIDE.toFloat() else x + w * (k + 1) / parts + 1, y + step + 1, band)
                }
                x += w
            }
            y += step
        }
        paint.color = android.graphics.Color.rgb(255, 0, 0)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
        y = (HIGH - rows.size * step) / 2
        for (row in rows) {
            canvas.drawText(row.joinToString(" ") { words[it] }, (WIDE - width(paint, row)) / 2, y + step * 0.80f, paint)
            y += step
        }
    }

    private fun width(paint: Paint, row: IntRange) = paint.measureText(row.joinToString(" ") { words[it] })

    private fun rows(paint: Paint): List<IntRange> {
        val out = ArrayList<IntRange>()
        var first = 0
        for (i in words.indices) if (i > first && width(paint, first..i) > WIDE - 60) { out.add(first until i); first = i }
        out.add(first..words.lastIndex)
        return out
    }

    /** The share of the line one word is. */
    val word get() = 1f / words.size

    /** How much of it has been sung at [position], 0 to 1. */
    fun sung(position: Long): Float {
        val i = starts.indexOfLast { it <= position }
        if (i < 0) return 0f
        val next = starts.getOrNull(i + 1) ?: (starts[i] + 450)
        return (i + ((position - starts[i]).toFloat() / (next - starts[i]).coerceAtLeast(1)).coerceIn(0f, 1f)) / words.size
    }

    companion object { const val WIDE = 1024; const val HIGH = 512 }
}

/**
 * Where on the screen a line goes, so that it can be read: one of a few places that keep off the edges and the song's title, whichever the track covers least.
 * Places and sizes are as the graphics chip has them: from -1 to 1 each way, up being up.
 */
internal object WallSpot {
    /** The middles of the places, the best liked first. */
    val PLACES = listOf(0.42f to 0.46f, 0.42f to -0.42f, -0.42f to -0.42f)

    /** The most a line may take up to each side of its middle. */
    const val HALF_WIDE = 0.46f
    const val HALF_HIGH = 0.38f

    /** How large to draw the picture of a line, as half its width, so that letters that take up [across] and [down] of it fit. Short lines are not blown up. */
    fun size(across: Float, down: Float): Float = minOf(HALF_WIDE / across, HALF_HIGH / (down * TALL), 0.62f)

    /** Half the height of the picture for half a width of 1: it is twice as wide as high, on a screen of 16 to 9. */
    const val TALL = 16f / 9 / 2

    /** How much of each place is hidden, 0 to 1, by [n] round things in [things], each an x, a y and a radius (in screen heights, as y is). */
    fun hidden(things: FloatArray, n: Int, wide: Float, high: Float): FloatArray = FloatArray(PLACES.size) { i ->
        val (x, y) = PLACES[i]
        var covered = 0
        for (a in 0 until 9) for (b in 0 until 5) {
            val px = x + wide * (a / 4f - 1)
            val py = y + high * (b / 2f - 1)
            for (k in 0 until n) {
                val dx = (things[k * 3] - px) * 16 / 9
                val dy = things[k * 3 + 1] - py
                val r = things[k * 3 + 2]
                if (dx * dx + dy * dy < r * r) { covered++; break }
            }
        }
        covered / 45f
    }

    /** The place to take: the least hidden, though not for a small gain over the one it is [now] at, or over one that is better liked. */
    fun choose(hidden: FloatArray, now: Int, gain: Float): Int {
        var best = 0
        for (i in hidden.indices) if (hidden[i] + 0.06f < hidden[best]) best = i
        return if (now in hidden.indices && hidden[best] + gain >= hidden[now]) now else best
    }
}
