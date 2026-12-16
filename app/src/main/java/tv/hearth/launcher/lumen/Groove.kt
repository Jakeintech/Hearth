package tv.hearth.launcher.lumen

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One of the parts of the music the marble can play. It keeps to one at a time, as a player does. */
internal enum class Voice { Kick, Clap, Note }

/**
 * The rhythm of the song: on which sixteenths of the bar its kicks, claps and notes fall. Music goes round in bars, so what was played in the last few is
 * the best guess at what will be in the next, and the track is cut to that. Nothing is made up: where too little has been heard it says so.
 */
internal class Groove {
    private val weight = Array(Voice.entries.size) { FloatArray(STEPS) }
    private var bars = 0f
    private var lastBeat = Double.NaN

    /** Lets what was heard long ago fade as the song goes on. Called with the beat the song is at. */
    @Synchronized fun pass(beat: Double) {
        val gone = if (lastBeat.isNaN()) 0.0 else (beat - lastBeat) / 4
        lastBeat = beat
        if (gone <= 0 || gone > 2) return
        val keep = Math.pow(FADE, gone).toFloat()
        bars = bars * keep + gone.toFloat()
        for (w in weight) for (i in w.indices) w[i] *= keep
    }

    /** A sound of [voice] was heard on [beat]. */
    @Synchronized fun hear(voice: Voice, beat: Double, strength: Float = 1f) {
        val step = Math.rint(beat * 4)
        if (abs(beat * 4 - step) > 0.42) return
        weight[voice.ordinal][step.toLong().mod(STEPS.toLong()).toInt()] += 0.4f + 0.6f * strength
    }

    /** Whether enough has been heard to go by. */
    val known: Boolean @Synchronized get() = bars >= 1.8f

    /** How regularly [voice] sounds on each sixteenth of the bar, 0 to 1. */
    @Synchronized fun bar(voice: Voice) = FloatArray(STEPS) { min(1f, weight[voice.ordinal][it] / max(1f, bars) / 0.8f) }

    /** How many times a bar it sounds, as far as it does so regularly. */
    fun rate(voice: Voice) = bar(voice).filter { it > REGULAR }.size

    /** How much of the kick is off the beat, 0 to 1. */
    fun syncopation(): Float { val b = bar(Voice.Kick); val all = b.sum(); return if (all < 0.5f) 0f else b.filterIndexed { i, _ -> i % 4 != 0 }.sum() / all }

    /** Whether the kick is on all four beats. */
    fun four(): Boolean { val b = bar(Voice.Kick); return (0 until 4).all { b[it * 4] > REGULAR } }

    /**
     * When to strike, in beats from [from], for [long] beats: where [voices] sound, the surest first, no two closer than [apart], and no more than [most] to
     * a bar. Null if they hardly sound at all.
     */
    fun hits(voices: List<Voice>, from: Double, long: Double, apart: Double, most: Int): List<Double>? {
        if (!known) return null
        val all = FloatArray(STEPS)
        for (v in voices) bar(v).forEachIndexed { i, w -> all[i] = max(all[i], w) }
        val first = Math.rint(from * 4).toLong()
        val want = all.indices.filter { all[it] > REGULAR }.sortedByDescending { all[it] + (if (it % 4 == 0) 0.15f else if (it % 2 == 0) 0.05f else 0f) }
        val kept = ArrayList<Int>()
        for (i in want) if (kept.size < most && kept.none { k -> abs(k - i).let { min(it, STEPS - it) } < apart * 4 - 0.01 }) kept.add(i)
        if (kept.size < 2) return null
        return (0..(long * 4).toInt()).filter { (first + it).mod(STEPS.toLong()).toInt() in kept }.map { it / 4.0 }.ifEmpty { null }
    }

    companion object {
        const val STEPS = 16
        private const val FADE = 0.80
        private const val REGULAR = 0.42f
    }
}
