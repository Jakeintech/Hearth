package tv.hearth.launcher.lumen

import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.tanh

/** Keeps the marble in the picture, whatever the shot: it is what one watches. */
internal object Framing {
    /** Within this much of the middle the marble goes where it likes; from there on the eye turns with it, more and more, and it never gets to [EDGE]. */
    private const val FREE = 0.40f
    const val EDGE = 0.66f

    private fun held(x: Float) = if (abs(x) <= FREE) x else sign(x) * (FREE + (EDGE - FREE) * tanh((abs(x) - FREE) / (EDGE - FREE)))

    /** Where [p] is in the picture, -1 to 1 each way, or null if it is behind the eye. */
    fun place(eye: V, look: V, up: V, wide: Float, shift: Float, p: V): Pair<Float, Float>? {
        val f = (look - eye).unit()
        val right = f.cross(up).unit()
        val v = p - eye
        val away = v.dot(f)
        if (away < 0.05f) return null
        return v.dot(right) / (away * wide * 16 / 9) + shift to v.dot(right.cross(f)) / (away * wide)
    }

    /** What the eye should look at for the marble at [ball] to stay well in the picture: [look] itself, while it does. */
    fun keep(eye: V, look: V, up: V, wide: Float, shift: Float, ball: V): V {
        var at = look
        // Each turn changes what is right and up a little, so it is done over until it holds.
        repeat(4) {
            val (x, y) = place(eye, at, up, wide, shift, ball) ?: run { at = mix(at, ball, 0.75f); return@repeat }
            val wantX = held(x)
            val wantY = held(y)
            if (abs(wantX - x) < 0.004f && abs(wantY - y) < 0.004f) return at
            val f = (at - eye).unit()
            val right = f.cross(up).unit()
            val v = ball - eye
            val away = v.dot(f)
            at = eye + (v - right * ((wantX - shift) * away * wide * 16 / 9) - right.cross(f) * (wantY * away * wide))
        }
        return at
    }
}
