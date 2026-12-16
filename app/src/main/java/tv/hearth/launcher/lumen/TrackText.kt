package tv.hearth.launcher.lumen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min

/** Where each word of a line goes along the side of the track, in metres from the first, how wide it is there, and the height of its capitals. */
internal class Lettering(val at: List<Float>, val wide: List<Float>, val tall: Float) {
    val length = at.last() + wide.last()

    companion object {
        /** The least height of a capital that can be read from a sofa, and the room between two words for capitals 1 high. */
        const val LEAST = 0.055f
        private const val SPACE = 0.42f

        /**
         * Sets words whose widths are [widths] for capitals 1 high, so that each begins where the marble is as it is sung, at [places]; one that has not room enough
         * pushes the next on a little. They are as large as goes, up to [most]; the line has to be over by [end]. Null if it would be too small to read.
         */
        fun set(widths: List<Float>, places: List<Float>, end: Float, most: Float): Lettering? {
            if (widths.isEmpty() || widths.size != places.size) return null
            var tall = most
            while (tall >= LEAST) {
                val at = ArrayList<Float>()
                var late = 0f
                for (i in widths.indices) {
                    val x = if (i == 0) places[0] else max(places[i], at[i - 1] + (widths[i - 1] + SPACE) * tall)
                    late = max(late, x - places[i])
                    at.add(x)
                }
                // A word may be behind its time by a hand or so, not more.
                if (at.last() + widths.last() * tall <= end && late < 0.28f) return Lettering(at.map { it - at[0] }, widths.map { it * tall }, tall)
                tall *= 0.93f
            }
            return null
        }
    }
}

/** A line of the song painted on the front of the track: red is the letters, green how far along the line each place is. It begins [from] metres along the run. */
internal class TrackText(val line: Int, @Volatile var from: Float, val length: Float, private val starts: List<Long>, val picture: Bitmap) {
    /** How much of it has been sung at [position], 0 to 1. */
    fun sung(position: Long): Float {
        val i = starts.indexOfLast { it <= position }
        if (i < 0) return 0f
        val next = starts.getOrNull(i + 1) ?: (starts[i] + 450)
        return (i + ((position - starts[i]).toFloat() / (next - starts[i]).coerceAtLeast(1)).coerceIn(0f, 1f)) / starts.size
    }

    companion object {
        const val WIDE = 2048
        const val HIGH = 128

        fun paint(face: Typeface?, mood: Mood?, type: WallType) = Paint(Paint.ANTI_ALIAS_FLAG).also { type.set(it, face, mood, true); it.textSize = 100f }

        /** The height of a capital at a text size of 100, and how wide each word is for capitals 1 high. */
        fun measure(paint: Paint, words: List<String>): Pair<Float, List<Float>> {
            val box = android.graphics.Rect().also { paint.getTextBounds("H", 0, 1, it) }
            val cap = box.height().toFloat()
            return cap to words.map { paint.measureText(it) / cap }
        }

        /** Draws it for a side that is [side] metres high. */
        fun draw(words: List<String>, set: Lettering, side: Float, paint: Paint, cap: Float): Bitmap {
            val picture = Bitmap.createBitmap(WIDE, HIGH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(picture)
            val along = WIDE / set.length
            val up = HIGH / side
            paint.textSize = 100f * set.tall * up / cap
            // The picture is not to the same scale both ways.
            paint.textScaleX = along / up
            val band = Paint()
            for (i in words.indices) {
                val x0 = if (i == 0) 0f else set.at[i] * along
                val x1 = if (i == words.lastIndex) WIDE.toFloat() else set.at[i + 1] * along
                val parts = 24
                for (k in 0 until parts) {
                    band.color = Color.rgb(0, (255 * (i + min(1f, k / parts.toFloat())) / words.size).toInt(), 0)
                    canvas.drawRect(x0 + (x1 - x0) * k / parts, 0f, x0 + (x1 - x0) * (k + 1) / parts + 1, HIGH.toFloat(), band)
                }
            }
            paint.color = Color.rgb(255, 0, 0)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
            val foot = HIGH * 0.54f + set.tall * up / 2
            for (i in words.indices) canvas.drawText(words[i], set.at[i] * along, foot, paint)
            return picture
        }
    }
}
