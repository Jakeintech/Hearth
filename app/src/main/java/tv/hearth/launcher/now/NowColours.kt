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
    for (candidate in order.drop(1)) {
        if (picked.size == 3) break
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
