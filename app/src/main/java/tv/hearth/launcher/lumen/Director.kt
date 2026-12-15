package tv.hearth.launcher.lumen

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import tv.hearth.launcher.now.Lyric
import tv.hearth.launcher.now.wordStarts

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

/** A line of the lyrics that the marble plays on tiles: when each word is sung, in milliseconds. The first is as timed; the rest are spread by length. */
internal class Sung(val words: List<String>, val starts: List<Long>)

/**
 * Decides what the run does for the song, and when. Where there is singing, every other line or so is laid out in the marble's way, word by word, to be
 * struck as it is sung. Between the lines the beat has the run: hills, and now and then a leap, a great fall with a loop, or a row of tiles in the rhythm.
 * The start of a chorus always gets one of the big ones. It knows the song from its lyrics and from having heard it before; where it knows nothing it keeps
 * to the sixteen beats most music is built in.
 */
internal class Director(val moments: List<Moment>, private val score: Score?, lines: List<Lyric> = emptyList(), groove: Float = 0.45f, seed: Int = 0, mood: Mood? = null) {
    /** What comes between the lines, in this song's own order: what suits its mood comes oftener, and the rest is dealt out by the song's number. */
    private val order = deal(seed, mood)
    /** Beats from one thing to the next: the more there is to dance to, the more happens. */
    private val stride = if (groove > 0.6f) 8 else if (groove > 0.25f) 12 else 16
    private val gentle = groove < 0.25f
    private val sung: List<Sung>
    private val told = ArrayList<Pair<Long, Cue.Kind>>()

    init {
        val out = ArrayList<Sung>()
        var free = Long.MIN_VALUE
        // Words that say what a marble does, wherever they are sung, and not too often.
        var last = -20_000L
        for ((i, l) in lines.withIndex()) {
            val words = l.text.split(' ').filter { it.isNotBlank() }
            for ((w, t) in words.zip(wordStarts(words, l.atMillis, lines.getOrNull(i + 1)?.atMillis))) {
                val move = MOVES[w.lowercase().filter { it.isLetter() }] ?: continue
                if (t - last < 9_000 || moments.any { abs(it.at - t) < 7_000 }) continue
                told.add(t to move)
                last = t
            }
        }
        for ((i, l) in lines.withIndex()) {
            val words = l.text.split(' ').map { w -> w.filter { it.isLetterOrDigit() || it == '\'' } }.filter { it.isNotEmpty() }
            if (words.size < 2) continue
            val starts = wordStarts(words, l.atMillis, lines.getOrNull(i + 1)?.atMillis)
            if (l.atMillis < free || moments.any { l.atMillis > it.at - 4_500 && l.atMillis < it.at + 5_500 || it.at > l.atMillis && it.at < starts.last() + 4_500 } || told.any { it.first > l.atMillis - 5_500 && it.first < starts.last() + 4_000 }) continue
            out.add(Sung(words, starts))
            free = starts.last() + 7_000
        }
        sung = out
    }

    /**
     * The cues from a little after [beat] to [reach] beats on. [position] is where the song is at that beat, or negative if that is not
     * known, and [period] is milliseconds to a beat.
     */
    fun cues(beat: Double, position: Long, period: Double, reach: Double = 40.0): List<Cue> {
        val out = ArrayList<Cue>()
        val note = { b: Double -> if (position >= 0) score?.note((position + (b - beat) * period).toLong()) else null }
        fun on(ms: Long) = beat + (ms - position) / period
        val taken = ArrayList<Pair<Double, Double>>()
        fun add(c: Cue, long: Double) { out.add(c); taken.add(c.beat - 3 to c.beat + long) }
        if (position >= 0) {
            for ((i, m) in moments.withIndex()) {
                val at = Math.rint(on(m.at))
                if (at < beat - 8 || at > beat + reach) continue
                add(Cue(at, if (i % 2 == 0) Cue.Kind.Loop else Cue.Kind.Hook, note = note), 9.0)
            }
            for ((t, kind) in told) {
                val at = Math.rint(on(t))
                if (at >= beat - 8 && at <= beat + reach) add(Cue(at, kind, if (kind == Cue.Kind.Zigzag) (if (period < 420) BACK_AND_FORTH.map { it * 2 } else BACK_AND_FORTH).take(5) else emptyList(), note = note), 8.0)
            }
            for (s in sung) {
                val first = on(s.starts[0])
                if (first < beat - 8 || first > beat + reach) continue
                // A word is played like the keys of a piano, letter by letter on the half beats. There is not time for all of them: the marble takes up the
                // next that begins once it has done with the last and a breath has passed, so that two words never run into one; a short one only if nothing longer is near. The words after the first are only guessed
                // at, so they are taken to be sung on the nearest beat.
                val step = if (period * Run.SLOW >= 230) 0.5 else if (period * Run.SLOW >= 115) 1.0 else 2.0
                val keys = ArrayList<Double>()
                val letters = ArrayList<String>()
                for ((i, w) in s.words.withIndex()) {
                    val at = if (i == 0) 0.0 else Math.rint(on(s.starts[i])) - first
                    if (keys.isNotEmpty() && at < keys.last() + 2 * step - 0.01 || keys.size + w.length > 12 && keys.size > 2) continue
                    if (w.length < 3 && i < s.words.lastIndex && keys.isNotEmpty()) continue
                    val m = min(w.length, 7)
                    for (j in 0 until m) { keys.add(at + j * step); letters.add((if (j > 0) "+" else "") + w.substring(w.length * j / m, w.length * (j + 1) / m)) }
                }
                add(Cue(first, Cue.Kind.Tiles, keys, letters, note), keys.last() + 3)
            }
        }
        // Between those, something every [stride] beats or so, kept to the same beats of the song however often this is asked.
        val phase = if (position >= 0 && moments.isNotEmpty()) Math.rint(on(moments[0].at)) else 0.0
        var k = Math.ceil((beat - 8 - phase) / stride)
        while (phase + k * stride <= beat + reach) {
            val at = phase + k * stride + 4
            val n = k.toLong()
            val kind = order[n.mod(order.size.toLong()).toInt()].let { if (gentle && it in ROUGH) Cue.Kind.Weave else it }
            val hits = if (kind == Cue.Kind.Cascade) STAIRS[n.mod(STAIRS.size.toLong()).toInt()].map { if (period < 420) it * 2 else it }.filter { it <= 9 } else if (kind == Cue.Kind.Zigzag) (if (period < 420) BACK_AND_FORTH.map { it * 2 } else BACK_AND_FORTH) else if (kind == Cue.Kind.Tiles) RHYTHMS[n.mod(RHYTHMS.size.toLong()).toInt()] else emptyList()
            val long = if (hits.isNotEmpty()) hits.last() + 3 else 7.0
            if (taken.none { at - 3 < it.second && at + long > it.first }) out.add(Cue(at, kind, hits, note = note))
            k++
        }
        return out.sortedBy { it.beat }
    }

    private companion object {
        val ROUGH = setOf(Cue.Kind.Loop, Cue.Kind.Dip, Cue.Kind.Hook, Cue.Kind.Zigzag)

        fun deal(seed: Int, mood: Mood?): List<Cue.Kind> {
            val k = Cue.Kind.entries
            val more = when (mood) {
                Mood.Sassy -> listOf(Cue.Kind.Zigzag, Cue.Kind.Tiles, Cue.Kind.Weave, Cue.Kind.Zigzag, Cue.Kind.Hook)
                Mood.Party -> listOf(Cue.Kind.Loop, Cue.Kind.Tiles, Cue.Kind.Zigzag, Cue.Kind.Leap, Cue.Kind.Loop)
                Mood.Sunny -> listOf(Cue.Kind.Leap, Cue.Kind.Tiles, Cue.Kind.Bowl, Cue.Kind.Leap)
                Mood.Love -> listOf(Cue.Kind.Bowl, Cue.Kind.Spiral, Cue.Kind.Weave, Cue.Kind.Tiles)
                Mood.Dreamy -> listOf(Cue.Kind.Spiral, Cue.Kind.Bowl, Cue.Kind.Weave, Cue.Kind.Spiral)
                Mood.Sad -> listOf(Cue.Kind.Spiral, Cue.Kind.Dip, Cue.Kind.Weave, Cue.Kind.Bowl)
                Mood.Fierce -> listOf(Cue.Kind.Dip, Cue.Kind.Loop, Cue.Kind.Hook, Cue.Kind.Dip, Cue.Kind.Zigzag)
                null -> listOf(Cue.Kind.Tiles, Cue.Kind.Zigzag)
            }
            val random = java.util.Random(seed * 31L + 7)
            val left = (k + more + List(3) { Cue.Kind.Tiles } + List(5) { Cue.Kind.Cascade }).shuffled(random).toMutableList()
            val out = ArrayList<Cue.Kind>()
            // Never the same twice running, where that can be helped.
            while (left.isNotEmpty()) { val at = left.indexOfFirst { it != out.lastOrNull() }.coerceAtLeast(0); out.add(left.removeAt(at)) }
            return out
        }

        private fun all(words: String, kind: Cue.Kind) = words.split(' ').map { it to kind }

        /** The longer ones, for falling down a stair. */
        val STAIRS = listOf(
            listOf(0.0, 1.0, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 6.5, 7.0, 8.0), listOf(0.0, 0.5, 1.0, 2.0, 2.5, 3.0, 4.0, 4.5, 5.0, 6.0, 7.0, 8.0), listOf(0.0, 1.0, 2.0, 3.0, 3.5, 4.0, 4.5, 5.0, 6.0, 7.0),
        )

        /** Angled blocks are struck on the main beats, one after another. */
        val BACK_AND_FORTH = listOf(0.0, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0)

        /** What the marble does on a word. */
        val MOVES = (
            all("down drop dropped dropping fall falls falling fell dive low deep under slide", Cue.Kind.Dip) +
                all("over roll rolling rollin loop back again upside", Cue.Kind.Loop) +
                all("world circle circles bowl drain sink", Cue.Kind.Bowl) +
                all("round around spin spinning turn turning twirl dizzy whirl merry", Cue.Kind.Spiral) +
                all("shake shaking twist twisting wiggle sway swaying swing swinging dance dancing move moving groove side hips snake", Cue.Kind.Weave) +
                all("jump jumping fly flying high higher up sky leap launch free", Cue.Kind.Hook) +
                all("bounce bouncing hit hitting knock kick kicking beat clap stomp stomping bang slam rock pop left right", Cue.Kind.Zigzag)
            ).toMap()

        /** When the tiles of a row are struck, in beats from the first. */
        val RHYTHMS = listOf(
            listOf(0.0, 0.5, 1.0, 1.5, 2.0, 3.0, 3.5, 4.0, 5.0), listOf(0.0, 0.5, 1.0, 2.0, 2.5, 3.0, 4.0, 4.5, 5.0), listOf(0.0, 1.0, 1.5, 2.0, 3.0, 3.5, 4.0, 4.5, 5.0),
            listOf(0.0, 0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0),
        )
    }
}
