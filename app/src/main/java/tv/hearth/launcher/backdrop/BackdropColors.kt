package tv.hearth.launcher.backdrop

import kotlin.math.pow

data class BackdropColors(val top: Int, val bottom: Int)

private val Neutral = BackdropColors(0xFF1C1C1E.toInt(), 0xFF000000.toInt())
private const val HUES = 24
/** White text keeps a 4.5:1 contrast on anything no brighter than this. */
private const val MAX_LUMINANCE = 0.183

/** The colours of the gradient behind an app: its icon's strongest hue, deep enough for white text. */
fun backdropColors(pixels: IntArray): BackdropColors {
    val weight = FloatArray(HUES)
    val red = FloatArray(HUES)
    val green = FloatArray(HUES)
    val blue = FloatArray(HUES)
    for (p in pixels) {
        val r = p shr 16 and 0xFF
        val g = p shr 8 and 0xFF
        val b = p and 0xFF
        val max = maxOf(r, g, b)
        val spread = max - minOf(r, g, b)
        // Clear, grey and nearly black pixels say nothing about an app's colour.
        if (p ushr 24 < 128 || max < 48 || spread * 4 < max) continue
        val sixth = when (max) {
            r -> ((g - b).toFloat() / spread + 6f) % 6f
            g -> (b - r).toFloat() / spread + 2f
            else -> (r - g).toFloat() / spread + 4f
        }
        val bin = (sixth / 6f * HUES).toInt() % HUES
        val w = spread / 255f
        weight[bin] += w
        red[bin] += r * w
        green[bin] += g * w
        blue[bin] += b * w
    }
    val best = weight.indices.maxBy { weight[it] }
    if (weight[best] <= 0f) return Neutral
    val w = weight[best]
    val top = readable(red[best] / w, green[best] / w, blue[best] / w)
    return BackdropColors(top, scale(top, 0.35f))
}

private fun linear(v: Float) = (v / 255f).let { if (it <= 0.04045f) it / 12.92f else ((it + 0.055f) / 1.055f).pow(2.4f) }

private fun readable(r: Float, g: Float, b: Float): Int {
    var factor = 1f
    while (0.2126f * linear(r * factor) + 0.7152f * linear(g * factor) + 0.0722f * linear(b * factor) > MAX_LUMINANCE) {
        factor *= 0.95f
    }
    return argb(r * factor, g * factor, b * factor)
}

private fun scale(c: Int, f: Float) = argb((c shr 16 and 0xFF) * f, (c shr 8 and 0xFF) * f, (c and 0xFF) * f)

private fun argb(r: Float, g: Float, b: Float) =
    (0xFF shl 24) or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
