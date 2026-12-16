package tv.hearth.launcher.now

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.min

/** The colours of a cover: three vivid ones to draw with, and a deep one to tint the room with. */
data class NowColours(val accent: Color, val second: Color, val third: Color, val deep: Color) {
    val trio get() = listOf(accent, second, third)

    companion object {
        /** For a cover with no colour in it, or none yet: a cool silver. */
        val Neutral = NowColours(Color(0xFFE6E9F5), Color(0xFFB9C3E8), Color(0xFFF4F1EC), Color(0xFF3A3F55))
    }
}

private const val BUCKETS = 12

/**
 * Picks the covers' colours by hue: each pixel votes for its hue with the weight of its saturation and
 * brightness, so a vivid sunset beats the grey around it. The three strongest, different hues are
 * brightened to be drawn with. A cover with almost no colour gets [NowColours.Neutral], tinted by its
 * own brightness.
 */
fun coloursOf(pixels: IntArray): NowColours {
    if (pixels.isEmpty()) return NowColours.Neutral
    val weight = FloatArray(BUCKETS)
    val hueSum = FloatArray(BUCKETS)
    val satSum = FloatArray(BUCKETS)
    val valSum = FloatArray(BUCKETS)
    var lightness = 0f
    val hsv = FloatArray(3)
    for (pixel in pixels) {
        android.graphics.Color.colorToHSV(pixel, hsv)
        lightness += hsv[2]
        val w = hsv[1] * hsv[1] * hsv[2]
        if (w < 0.01f) continue
        val bucket = (hsv[0] / 360f * BUCKETS).toInt().coerceIn(0, BUCKETS - 1)
        weight[bucket] += w
        hueSum[bucket] += hsv[0] * w
        satSum[bucket] += hsv[1] * w
        valSum[bucket] += hsv[2] * w
    }
    val total = weight.sum()
    if (total < pixels.size * 0.015f) {
        val mean = lightness / pixels.size
        val deep = Color(0xFF000000).copy(alpha = 1f).let { Color(android.graphics.Color.HSVToColor(floatArrayOf(230f, 0.25f, (0.18f + mean * 0.3f).coerceAtMost(0.5f)))) }
        return NowColours.Neutral.copy(deep = deep)
    }
    fun colour(bucket: Int): Color {
        val w = weight[bucket]
        val h = hueSum[bucket] / w
        val s = (satSum[bucket] / w).coerceIn(0.55f, 0.95f)
        val v = (valSum[bucket] / w).coerceIn(0.85f, 1f)
        return Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)))
    }
    fun hueOf(bucket: Int) = hueSum[bucket] / weight[bucket]
    val order = (0 until BUCKETS).filter { weight[it] > 0f }.sortedByDescending { weight[it] }
    val first = order.first()
    val picked = mutableListOf(first)
    // Only hues a fair share of the cover is made of; see [shadesOf].
    val solid = shadesOf(pixels).hues
    for (candidate in order.drop(1)) {
        if (picked.size == 3) break
        if (solid.none { hueGap(it, hueOf(candidate)) < 25f }) continue
        if (picked.all { hueGap(hueOf(candidate), hueOf(it)) >= 28f }) picked += candidate
    }
    // Fewer hues than three: lean on the strongest one, turned a little, so the trio still has range.
    val base = colour(first)
    fun turned(by: Float): Color {
        android.graphics.Color.colorToHSV(base.toArgb(), hsv)
        return Color(android.graphics.Color.HSVToColor(floatArrayOf((hsv[0] + by + 360f) % 360f, hsv[1], hsv[2])))
    }
    val accent = base
    val second = picked.getOrNull(1)?.let(::colour) ?: turned(-32f)
    val third = picked.getOrNull(2)?.let(::colour) ?: turned(36f)
    android.graphics.Color.colorToHSV(accent.toArgb(), hsv)
    val deep = Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], min(hsv[1], 0.8f), 0.28f)))
    return NowColours(accent, second, third, deep)
}

/** A light's colour: hue in degrees, saturation and lightness 0 to 1. */
internal data class Tone(val hue: Float, val saturation: Float, val lightness: Float)

/**
 * The cover's colours as families of shades, strongest first. Each family is one hue the cover really has. [tone] walks
 * through a family's neighbours on the colour wheel, lighter one way and deeper the other, so that a row of lights is
 * variations on one colour; going from row to row brings in the cover's other hues, which is where the contrast comes from.
 * [bold] shades keep each hue as it is, yellow included, and give every family its turn, for songs that want all their colours at once.
 */
internal class Shades(private val families: List<Pair<Float, Float>>, val bold: Boolean = false) {
    /** The colour at [place] (0 to 1) along row [row]. [lively] from 0 to 1 takes it from deep to bright. */
    fun tone(row: Int, place: Float, lively: Float = 0.5f): Tone {
        val (own, saturation) = families[if (row.mod(2) == 0 || families.size == 1) 0 else 1 + (row / 2).mod(families.size - 1)]
        // Back and forth from row to row, so a row starts in the shade the one before it of the same family ended in.
        val along = (if ((row / 2).mod(2) == 0) place else 1 - place) * 2 - 1
        if (saturation < GREY) return Tone(own, saturation, 0.74f + 0.08f * along + 0.06f * lively)
        // Past gold lies olive, which no sunset has: an orange or a gold takes its shades from the red side instead.
        val hue = if (own in 10f..GOLD + 12f) min(own, GOLD - SPREAD) else own
        // Towards yellow is towards light, and away from it towards depth: the way shades of one colour lie in daylight.
        val bright = if (gapTo(hue + SPREAD, 60f) < gapTo(hue - SPREAD, 60f)) along else -along
        return Tone((hue + SPREAD * along).mod(360f), saturation, (0.50f + 0.07f * bright + 0.08f * lively).coerceIn(0.4f, 0.68f))
    }

    /**
     * The colour of bar number [bar]. Two colours carry the song, the first and the one set against it, bar by bar; once in eight bars one of the others comes
     * in as an accent.
     */
    fun bar(bar: Int): Tone {
        val some = if (families.size > 1) families else listOf(families[0], (families[0].first + 32f).mod(360f) to families[0].second)
        val rest = some.drop(1).sortedByDescending { hueGap(it.first, some[0].first) }
        val (hue, saturation) = if (bar.mod(2) == 0) some[0] else if (bar.mod(8) == 5 && rest.size > 1) rest[1 + Math.floorDiv(bar, 8).mod(rest.size - 1)] else rest[0]
        return Tone(hue, saturation, 0.5f)
    }

    /** Two colours to set against each other: the first family, and the one furthest from it round the wheel, or its opposite if there is only the one. */
    fun side(which: Int): Tone {
        val (hue, saturation) = families[0]
        if (which == 0) return Tone(hue, saturation, 0.55f)
        val far = families.drop(1).maxByOrNull { hueGap(it.first, hue) }?.takeIf { hueGap(it.first, hue) > 40f } ?: ((hue + 165f).mod(360f) to saturation)
        return Tone(far.first, far.second, 0.55f)
    }

    /** A colour for words that go over both of the song's two: as far round the wheel from each as it can be, and of two such the lighter. */
    fun paint(): Tone {
        val (one, two) = side(0) to side(1)
        if (one.saturation < GREY) return Tone(12f, 0.9f, 0.6f)
        fun light(h: Float): Float { val t = Math.toRadians((h - 60f).toDouble()); return (0.5 + 0.5 * Math.cos(t)).toFloat() }
        val hue = (0 until 72).map { it * 5f }.maxBy { h -> minOf(hueGap(h, one.hue), hueGap(h, two.hue), 75f) + 22f * light(h) }
        return Tone(hue, 0.95f, 0.6f)
    }

    val hues get() = families.map { it.first }

    /** The hues that have some colour to them. */
    val vivid get() = families.filter { it.second >= GREY }.map { it.first }

    companion object {
        /** How far a row strays to each side of its hue, in degrees. */
        const val SPREAD = 17f
        private const val GREY = 0.2f
        private const val GOLD = 43f

        /** A cover with no colour in it: pearl, a little cool and a little warm. */
        val Pearl = Shades(listOf(222f to 0.14f, 36f to 0.10f))

        private fun gapTo(a: Float, b: Float) = hueGap(a.mod(360f), b)
    }
}

/**
 * Finds the hues a cover is made of. Pixels vote as in [coloursOf], but a hue counts only if a fair share of the cover is
 * that colour: a few dark leaves at the foot of an orange sky do not make green one of its colours.
 */
internal fun shadesOf(pixels: IntArray): Shades {
    val votes = FloatArray(72)
    val colourful = FloatArray(72)
    val hsv = FloatArray(3)
    for (pixel in pixels) {
        android.graphics.Color.colorToHSV(pixel, hsv)
        val w = hsv[1] * hsv[1] * hsv[2] * hsv[2]
        if (w < 0.008f) continue
        val at = (hsv[0] / 5f).toInt().coerceIn(0, 71)
        votes[at] += w
        colourful[at] += w * hsv[1]
    }
    if (votes.sum() < pixels.size * 0.01f) return Shades.Pearl
    fun around(at: Int, of: FloatArray, reach: Int = 3): Float { var sum = 0f; for (k in -reach..reach) sum += of[(at + k).mod(72)]; return sum }
    val order = (0 until 72).sortedByDescending { around(it, votes) }
    val most = around(order.first(), votes)
    val picked = ArrayList<Pair<Float, Float>>()
    for (at in order) {
        val share = around(at, votes)
        if (picked.size == 3 || share < 0.16f * most) break
        var turn = 0f
        for (k in -3..3) turn += k * votes[(at + k).mod(72)]
        val hue = ((at + 0.5f + turn / share) * 5f).mod(360f)
        if (picked.any { hueGap(it.first, hue) < 38f }) continue
        // As colourful as the cover is, and a little more: it is light, not paint.
        picked += hue to (0.28f + around(at, colourful) / share).coerceIn(0.66f, 0.96f)
    }
    return Shades(picked)
}

/**
 * For a cover that [shadesOf] finds no colour in: the faint ones, if there are any. A dim green room or a pale face is a colour too; light in it can be as full as
 * one likes. Null for one that is truly grey.
 */
internal fun faintShadesOf(pixels: IntArray): Shades? {
    val votes = FloatArray(36)
    val hsv = FloatArray(3)
    for (pixel in pixels) {
        android.graphics.Color.colorToHSV(pixel, hsv)
        if (hsv[1] > 0.14f && hsv[2] > 0.10f) votes[(hsv[0] / 10f).toInt().coerceIn(0, 35)] += hsv[1] * hsv[2]
    }
    if (votes.sum() < pixels.size * 0.008f) return null
    fun around(at: Int) = votes[(at - 1).mod(36)] + votes[at] + votes[(at + 1).mod(36)]
    val picked = ArrayList<Pair<Float, Float>>()
    for (at in (0 until 36).sortedByDescending(::around)) {
        if (picked.size == 3 || picked.isNotEmpty() && around(at) < 0.12f * votes.sum()) break
        val hue = at * 10f + 5f
        if (picked.none { hueGap(it.first, hue) < 45f }) picked += hue to 0.88f
    }
    // One colour alone is set against its opposite.
    if (picked.size == 1) picked += (picked[0].first + 165f).mod(360f) to 0.80f
    return Shades(picked, bold = true)
}

private fun hueGap(a: Float, b: Float): Float = abs(a - b).let { if (it > 180f) 360f - it else it }

/** The pixels of [art] on a small grid, for [coloursOf]. */
fun sampleOf(art: Bitmap, side: Int = 24): IntArray {
    val soft = if (art.config == Bitmap.Config.HARDWARE) art.copy(Bitmap.Config.ARGB_8888, false) else art
    val small = Bitmap.createScaledBitmap(soft, side, side, true)
    return IntArray(side * side).also { small.getPixels(it, 0, side, 0, 0, side, side) }
}

/** How lively the song is about now, 0.2 (a gap) to 1 (the words come thick and fast), from its lyrics. */
fun energyAt(lines: List<Lyric>, positionMillis: Long): Float {
    if (lines.isEmpty()) return 0.7f
    val now = lineAt(lines, positionMillis)
    val upcoming = lines.getOrNull(now + 1)?.atMillis
    if (now >= 0 && lines[now].text.isEmpty() && (upcoming == null || upcoming - positionMillis > 3_000)) return 0.2f
    val window = lines.filter { it.atMillis in (positionMillis - 1_000)..(positionMillis + 5_000) }
    val words = window.sumOf { it.text.split(' ').count(String::isNotBlank) }
    return (0.28f + words / 6f / 3.4f).coerceIn(0.28f, 1f)
}
