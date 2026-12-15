package tv.hearth.launcher.lumen

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import tv.hearth.launcher.now.Lyric

/** A moment in the song worth staging, in milliseconds: the start of a chorus, or the music coming back after a break. */
internal class Moment(val at: Long, val strength: Float)

/**
 * The shape of a song as its timed lyrics give it away. Lines that come back are the chorus; where a chorus begins is the moment
 * everything leads to. A long gap between lines is a break, and its end is the next best.
 */
internal object Shape {
    fun of(lines: List<Lyric>): List<Moment> {
        val sung = lines.filter { it.text.any(Char::isLetter) }
        if (sung.size < 6) return emptyList()
        fun plain(s: String) = s.lowercase().filter { it.isLetterOrDigit() || it == ' ' }.trim()
        val often = sung.groupingBy { plain(it.text) }.eachCount()
        val gaps = sung.zipWithNext { a, b -> b.atMillis - a.atMillis }.sorted()
        val usual = gaps[gaps.size / 2]
        // Verses: lines that follow on from one another.
        val verses = ArrayList<MutableList<Lyric>>()
        var last: Lyric? = null
        for (l in sung) {
            val rest = last?.let { a -> lines.any { it.text.isBlank() && it.atMillis > a.atMillis && it.atMillis < l.atMillis } } ?: false
            val from = last
            if (from == null || l.atMillis - from.atMillis > max(usual * 2, 5_000L) || rest && l.atMillis - from.atMillis > usual) verses.add(ArrayList())
            verses.last().add(l)
            last = l
        }
        val out = ArrayList<Moment>()
        for ((i, v) in verses.withIndex()) {
            // Within a run of lines a chorus may begin without a pause: at the first of three lines in a row that come back.
            val back = v.map { often.getValue(plain(it.text)) > 1 && plain(it.text).length > 5 }
            var k = 0
            while (k < v.size) {
                val start = back[k] && (k == 0 || !back[k - 1]) && (k + 1 >= v.size || back[k + 1])
                if (start && (out.isEmpty() || v[k].atMillis - out.last().at > 18_000)) out.add(Moment(v[k].atMillis, 1f))
                k++
            }
            val before = verses.getOrNull(i - 1)?.last()
            if (before != null && v[0].atMillis - before.atMillis > 11_000 && out.none { abs(it.at - v[0].atMillis) < 12_000 }) out.add(Moment(v[0].atMillis, 0.7f))
        }
        return out.sortedBy { it.at }
    }
}

/**
 * What was heard of a song, so that it can be staged from the start the next time: the note and the fullness of the sound ten times a
 * second. Numbers only; no sound is kept, and it stays on the TV.
 */
internal class Score(seconds: Int) {
    private val notes = ByteArray(seconds * STEPS)
    private val strength = ByteArray(seconds * STEPS)
    private val full = ByteArray(seconds * STEPS)

    fun write(position: Long, midi: Int?, loud: Float, fullness: Float) {
        val i = (position * STEPS / 1000).toInt()
        if (i !in notes.indices) return
        notes[i] = (midi ?: 0).toByte()
        strength[i] = (loud * 100).toInt().coerceIn(0, 100).toByte()
        full[i] = (fullness * 30).toInt().coerceIn(1, 127).toByte()
    }

    /** The share of the song that has been heard. */
    val known: Float get() = full.count { it > 0 }.toFloat() / max(1, full.size)

    /** The note sounding about [position], or null when none was clear. */
    fun note(position: Long): Int? {
        val i = (position * STEPS / 1000).toInt()
        for (d in intArrayOf(1, 0, 2, -1)) { val n = notes.getOrElse(i + d) { 0 }.toInt(); if (n > 0) return n }
        return null
    }

    /** Where the sound suddenly opens up: the drops, and choruses the words do not give away. */
    fun moments(): List<Moment> {
        val w = 4 * STEPS
        if (full.size < 6 * w) return emptyList()
        val sums = IntArray(full.size + 1)
        for (i in full.indices) sums[i + 1] = sums[i] + full[i]
        val rise = FloatArray(full.size)
        for (i in w until full.size - w) rise[i] = (sums[i + w] - 2 * sums[i] + sums[i - w]).toFloat() / w / 30
        val bar = max(0.22f, rise.sorted()[rise.size * 97 / 100] * 0.7f)
        val out = ArrayList<Moment>()
        for (i in w until full.size - w) if (rise[i] >= bar && (i - w / 2..i + w / 2).all { rise[it] <= rise[i] }) {
            val at = i * 1000L / STEPS
            if (out.isEmpty() || at - out.last().at > 12_000) out.add(Moment(at, min(1f, rise[i])))
        }
        return out
    }

    fun save(file: File) = runCatching {
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        DataOutputStream(part.outputStream().buffered()).use { o -> o.writeInt(VERSION); o.writeInt(notes.size); o.write(notes); o.write(strength); o.write(full) }
        part.renameTo(file)
        // The last few hundred songs are plenty.
        file.parentFile?.listFiles()?.sortedByDescending { it.lastModified() }?.drop(400)?.forEach { it.delete() }
    }

    companion object {
        private const val STEPS = 10
        private const val VERSION = 1

        fun load(file: File): Score? = runCatching {
            DataInputStream(file.inputStream().buffered()).use { i ->
                if (i.readInt() != VERSION) return null
                val n = i.readInt()
                if (n !in 1..36_000) return null
                Score(0).let { Score((n + STEPS - 1) / STEPS) }.also { s -> i.readFully(s.notes, 0, n); i.readFully(s.strength, 0, n); i.readFully(s.full, 0, n) }
            }
        }.getOrNull()
    }
}

/**
 * Decides what the run does for the song, and when: a leap that comes down on the start of a chorus, a steep fall into the next, a row
 * of tiles in between for the marble to play. It knows the song from its lyrics and from having heard it before; where it knows
 * nothing it keeps to the sixteen beats most music is built in.
 */
internal class Director(private val moments: List<Moment>, private val score: Score?) {
    /**
     * The cues from a little after [beat] to [reach] beats on. [position] is where the song is at that beat, or negative if that is not
     * known, and [period] is milliseconds to a beat.
     */
    fun cues(beat: Double, position: Long, period: Double, reach: Double = 44.0): List<Cue> {
        val out = ArrayList<Cue>()
        val staged = if (position >= 0) moments else emptyList()
        for ((i, m) in staged.withIndex()) {
            val at = Math.rint(beat + (m.at - position) / period)
            if (at < beat || at > beat + reach) continue
            out.add(Cue(at, if (i % 2 == 0) Cue.Kind.Leap else Cue.Kind.Dip))
        }
        // Between those, something about every sixteen beats, kept to the same beats of the song however often this is asked.
        val phase = if (position >= 0 && moments.isNotEmpty()) Math.rint(beat + (moments[0].at - position) / period) else 0.0
        var k = Math.ceil((beat - phase) / 16)
        while (phase + k * 16 <= beat + reach) {
            val at = phase + k * 16 + 4
            if (out.none { abs(it.beat - at) < 13 }) {
                val known = staged.isNotEmpty()
                val kind = if (known || k.toLong().mod(2L) == 0L) Cue.Kind.Tiles else if (k.toLong().mod(4L) == 1L) Cue.Kind.Leap else Cue.Kind.Dip
                out.add(Cue(at, kind) { b -> if (position >= 0) score?.note((position + (b - beat) * period).toLong()) else null })
            }
            k++
        }
        return out.sortedBy { it.beat }
    }
}
