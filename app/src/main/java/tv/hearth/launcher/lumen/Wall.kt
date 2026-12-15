package tv.hearth.launcher.lumen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface

/**
 * One line of the lyrics, laid out to be sprayed on the wall. In the picture red is the letters, and green how far along the line each place is, so that
 * the shader can fill the words in one after another as they are sung. [starts] is when each word is, in milliseconds.
 */
internal class WallText(val words: List<String>, private val starts: List<Long>, val until: Long, face: Typeface?) {
    val from = starts.first()
    val picture: Bitmap = Bitmap.createBitmap(WIDE, HIGH, Bitmap.Config.ARGB_8888)

    init {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; fontVariationSettings = "'wght' 900"; letterSpacing = -0.01f }
        var rows: List<IntRange> = emptyList()
        // As large as goes on three rows.
        for (size in 190 downTo 60 step 10) {
            paint.textSize = size.toFloat()
            rows = rows(paint)
            if (rows.size * size * 1.02f <= HIGH - 40 && rows.all { width(paint, it) <= WIDE - 60 }) break
        }
        val canvas = Canvas(picture)
        val step = paint.textSize * 1.02f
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

    /** How much of it has been sung at [position], 0 to 1. */
    fun sung(position: Long): Float {
        val i = starts.indexOfLast { it <= position }
        if (i < 0) return 0f
        val next = starts.getOrNull(i + 1) ?: (starts[i] + 450)
        return (i + ((position - starts[i]).toFloat() / (next - starts[i]).coerceAtLeast(1)).coerceIn(0f, 1f)) / words.size
    }

    companion object { const val WIDE = 1024; const val HIGH = 512 }
}
