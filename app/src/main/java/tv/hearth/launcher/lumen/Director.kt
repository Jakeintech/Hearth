package tv.hearth.launcher.lumen

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import tv.hearth.launcher.now.Lyric
import tv.hearth.launcher.now.Part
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

/** A stretch of the song from [at] on, in milliseconds. */
internal class Section(val at: Long, val part: Part)

/**
 * The song cut into verses, choruses and pauses, as far as that can be known ahead. A chorus begins at each moment; it lasts as long as lines that come back
 * go on, or, going by what was heard the last time, until the sound thins out.
 */
internal fun sections(moments: List<Moment>, lines: List<Lyric>, score: Score?): List<Section> {
    val sung = lines.filter { it.text.any(Char::isLetter) }
    fun plain(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    val often = sung.groupingBy { plain(it.text) }.eachCount()
    val out = arrayListOf(Section(0, Part.Normal))
    for ((i, m) in moments.withIndex()) {
        val next = moments.getOrNull(i + 1)?.at ?: Long.MAX_VALUE
        out.add(Section(m.at, Part.Chorus))
        val after = sung.filter { it.at() >= m.at && it.at() < next }
        val end = if (after.isNotEmpty() && m.strength >= 1f) {
            // The first line that is sung only once, or a long breath.
            after.zipWithNext().firstOrNull { (a, b) -> often.getValue(plain(b.text)) == 1 || b.at() - a.at() > 9_000 }?.let { (a, b) -> if (b.at() - a.at() > 9_000) a.at() + 4_000 else b.at() } ?: score?.thins(m.at)
        } else score?.thins(m.at) ?: (m.at + 16_000)
        val rest = end?.coerceAtLeast(m.at + 8_000) ?: (m.at + 24_000)
        if (rest < next - 3_000) out.add(Section(rest, if (score?.thin(rest, min(next, rest + 8_000)) == true) Part.Quiet else Part.Normal))
    }
    // Long gaps in the singing where the sound is thin as well.
    for ((a, b) in sung.zipWithNext()) if (b.at() - a.at() > 11_000 && score?.thin(a.at() + 4_000, b.at()) == true) out.add(Section(a.at() + 4_000, Part.Quiet))
    return out.sortedBy { it.at }
}

private fun Lyric.at() = atMillis

/**
 * What was heard of a song, so that it can be staged from the start the next time: the note and the fullness of the sound ten times a
 * second. Numbers only; no sound is kept, and it stays on the TV.
 */
internal class Score(seconds: Int) {
    private val notes = ByteArray(seconds * STEPS)
    private val strength = ByteArray(seconds * STEPS)
    private val full = ByteArray(seconds * STEPS)

    /** Every kick, clap and new note: when, in milliseconds, times four, and which. */
    private var hits = IntArray(256)
    private var many = 0

    /** The style the song was given in the end, or -1. */
    @Volatile var style = -1

    @Synchronized fun hit(voice: Voice, position: Long) {
        if (position < 0 || many >= 24_000) return
        if (many == hits.size) hits = hits.copyOf(many * 2)
        hits[many++] = position.toInt() * 4 + voice.ordinal
    }

    /** When, between [from] and [to], any of [voices] sounded. */
    fun hits(voices: List<Voice>, from: Long, to: Long): List<Long> {
        val want = voices.map { it.ordinal }
        val out = ArrayList<Long>()
        for (i in 0 until many) { val h = hits[i]; if (h / 4 in from..to && h % 4 in want) out.add((h / 4).toLong()) }
        return out.apply { sort() }
    }

    private fun mean(from: Long, to: Long): Float {
        val a = (from * STEPS / 1000).toInt().coerceIn(0, full.size)
        val b = (to * STEPS / 1000).toInt().coerceIn(a, full.size)
        return if (b - a < 5) 0f else (a until b).sumOf { full[it].toInt() }.toFloat() / (b - a) / 30
    }

    private val usual by lazy { full.filter { it > 0 }.map { it / 30f }.sorted() }

    /** Whether the sound from [from] to [to] is among the thinnest of the song. */
    fun thin(from: Long, to: Long) = usual.size > 100 && mean(from, to) < usual[usual.size / 4] + 0.02f

    /** Where after [at] the fullness that began there is over, or null if it goes on to the end. */
    fun thins(at: Long): Long? {
        if (usual.size < 100) return null
        val bar = mean(at + 500, at + 8_000) - 0.6f * max(0.15f, mean(at + 500, at + 8_000) - mean(at - 6_000, at))
        var t = at + 8_000
        while (t < full.size * 1000L / STEPS - 4_000) { if (mean(t, t + 4_000) < bar) return t; t += 500 }
        return null
    }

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
        DataOutputStream(part.outputStream().buffered()).use { o -> o.writeInt(VERSION); o.writeInt(notes.size); o.write(notes); o.write(strength); o.write(full); o.writeInt(style); o.writeInt(many); for (i in 0 until many) o.writeInt(hits[i]) }
        part.renameTo(file)
        // The last few hundred songs are plenty.
        file.parentFile?.listFiles()?.sortedByDescending { it.lastModified() }?.drop(400)?.forEach { it.delete() }
    }

    companion object {
        private const val STEPS = 10
        private const val VERSION = 2

        fun load(file: File): Score? = runCatching {
            DataInputStream(file.inputStream().buffered()).use { i ->
                // The first kind had the notes and the fullness only.
                val version = i.readInt()
                if (version !in 1..VERSION) return null
                val n = i.readInt()
                if (n !in 1..36_000) return null
                Score(0).let { Score((n + STEPS - 1) / STEPS) }.also { s -> i.readFully(s.notes, 0, n); i.readFully(s.strength, 0, n); i.readFully(s.full, 0, n)
                    if (version > 1) {
                        s.style = i.readInt()
                        val m = i.readInt()
                        if (m !in 0..24_000) return null
                        s.hits = IntArray(max(256, m)) { k -> if (k < m) i.readInt() else 0 }
                        s.many = m
                    }
                }
            }
        }.getOrNull()
    }
}

/** A line of the lyrics that the marble plays on tiles: when each word is sung, in milliseconds. The first is as timed; the rest are spread by length. */
internal class Sung(val words: List<String>, val starts: List<Long>)

/**
 * Decides what the run does for the song, and when, out of the few moves its [style] has. Each part of the song has its own order of them, eight beats to a
 * move, and goes through it from the start each time it comes round: the second chorus runs as the first did. What is struck on the way is struck in the
 * song's own rhythm, one voice of it at a time. The start of a chorus always gets the opener. Once in a while a line of it is laid out in letters, to be played as keys.
 */
internal class Director(
    val moments: List<Moment>, private val score: Score?, lines: List<Lyric> = emptyList(), seed: Int = 0, val style: Style = Style.Pulse,
    /** The rhythm heard so far. */ private val groove: Groove? = null,
) {
    private val sections = sections(moments, lines, score)
    private val sure = moments.isNotEmpty()
    private val orders: Map<Part, List<Cue.Kind>>
    private val sung: List<Sung>
    private val told = ArrayList<Pair<Long, Cue.Kind>>()

    init {
        // Two songs of one style still differ: where each order starts, and one move of the verse that is the song's own.
        val random = java.util.Random(seed * 31L + 7)
        fun turned(l: List<Cue.Kind>): List<Cue.Kind> { val k = random.nextInt(l.size); return l.drop(k) + l.take(k) }
        val own = OWN[random.nextInt(OWN.size)]
        val verse = turned(style.verse).toMutableList()
        val at = verse.indices.filter { verse[it] != Cue.Kind.Rest && verse.count { k -> k == verse[it] } > 1 }.ifEmpty { listOf(verse.lastIndex) }.last()
        if (own !in verse) verse[at] = own
        orders = mapOf(Part.Normal to verse, Part.Chorus to turned(style.chorus), Part.Quiet to style.pause)

        // Words that say what a marble does, wherever they are sung, and not too often.
        var last = -30_000L
        for ((i, l) in lines.withIndex()) {
            val words = l.text.split(' ').filter { it.isNotBlank() }
            for ((w, t) in words.zip(wordStarts(words, l.atMillis, lines.getOrNull(i + 1)?.atMillis))) {
                val move = MOVES[w.lowercase().filter { it.isLetter() }] ?: continue
                if (t - last < 14_000 || moments.any { abs(it.at - t) < 7_000 }) continue
                told.add(t to move)
                last = t
            }
        }
        val out = ArrayList<Sung>()
        var free = Long.MIN_VALUE
        // In a chorus it is always the same line, so that it comes round with the rest; in a verse now and then one.
        val hooks = moments.mapNotNull { m -> lines.indexOfFirst { it.atMillis >= m.at + 7_500 && it.text.count(Char::isLetter) > 4 }.takeIf { it >= 0 && lines[it].atMillis < m.at + 20_000 } }.toSet()
        for ((i, l) in lines.withIndex()) {
            val words = l.text.split(' ').map { w -> w.filter { it.isLetterOrDigit() || it == '\'' } }.filter { it.isNotEmpty() }
            if (words.size < 2 && i !in hooks || words.isEmpty()) continue
            if (i !in hooks && moments.isNotEmpty() && part(l.atMillis) == Part.Chorus) continue
            val starts = wordStarts(words, l.atMillis, lines.getOrNull(i + 1)?.atMillis)
            if (i !in hooks && (l.atMillis < free || sure && l.atMillis < 14_000) || moments.any { l.atMillis > it.at - 4_500 && l.atMillis < it.at + 5_500 || it.at > l.atMillis && it.at < starts.last() + 4_500 } || told.any { it.first > l.atMillis - 5_500 && it.first < starts.last() + 4_000 }) continue
            out.add(Sung(words, starts))
            free = starts.last() + 30_000
        }
        sung = out
    }

    /** Whether the line that begins at [at] is one of those laid out in letters on the track. */
    fun isLaid(at: Long) = sung.any { it.starts[0] == at }

    /** The part of the song at [position], or null where that is not known ahead. */
    fun part(position: Long): Part? = if (!sure || position < 0) null else sections.last { it.at <= position }.part

    /** How many beats it is from [position] to the next chorus, and since the last one began; 99 where there is none. */
    fun until(position: Long, period: Double): Pair<Float, Float> {
        if (position < 0) return 99f to 99f
        val next = moments.firstOrNull { it.at > position }?.let { (it.at - position) / period } ?: 99.0
        val past = moments.lastOrNull { it.at <= position }?.let { (position - it.at) / period } ?: 99.0
        return next.toFloat() to past.toFloat()
    }

    /**
     * The cues from a little after [beat] to [reach] beats on. [position] is where the song is at that beat, or negative if that is not
     * known, and [period] is milliseconds to a beat. [now] is the part it sounds to be in, for where nothing is known ahead.
     */
    fun cues(beat: Double, position: Long, period: Double, reach: Double = 40.0, now: Part = Part.Normal): List<Cue> {
        val out = ArrayList<Cue>()
        val note = { b: Double -> if (position >= 0) score?.note((position + (b - beat) * period).toLong()) else null }
        fun on(ms: Long) = beat + (ms - position) / period
        val taken = ArrayList<Pair<Double, Double>>()
        fun add(c: Cue, long: Double) { out.add(c); taken.add(c.beat - 3 to c.beat + long) }
        val ahead = position >= 0 && sure
        if (ahead) for (m in moments) {
            val at = Math.rint(on(m.at))
            if (at < beat - 8 || at > beat + reach) continue
            val kind = style.opener
            add(cue(kind, at, Part.Chorus, beat, position, period, note, whole = true), if (kind == Cue.Kind.Cascade) 8.0 else 7.0)
        }
        if (position >= 0) {
            for ((t, kind) in told) {
                val at = Math.rint(on(t))
                if (at >= beat - 8 && at <= beat + reach) add(cue(kind, at, Part.Normal, beat, position, period, note, whole = true), 7.0)
            }
            for (s in sung) {
                val first = on(s.starts[0])
                if (first < beat - 8 || first > beat + reach) continue
                val (keys, letters) = stones(s, period) { on(it) - first }
                add(Cue(first, Cue.Kind.Tiles, keys, letters, note), keys.last() + 2)
            }
        }
        // Between those each part goes through its moves, counted from where it began.
        val parts = if (ahead) sections.mapIndexed { i, s -> Triple(Math.rint(on(s.at)), sections.getOrNull(i + 1)?.let { Math.rint(on(it.at)) } ?: 1e9, s.part) } else listOf(Triple(0.0, 1e9, now))
        for ((from, to, part) in parts) {
            if (to < beat - 8 || from > beat + reach) continue
            val order = orders.getValue(part)
            var k = max(0.0, Math.ceil((beat - 8 - from) / MOVE))
            while (from + k * MOVE <= min(beat + reach, to - 5)) {
                val kind = order[(k.toLong() % order.size).toInt()]
                // What is struck needs a run-up, which is the first two beats of its eight.
                val at = from + k * MOVE + (if (kind in STRUCK) 2 else 0)
                // The bar before a chorus is left plain: it is the breath before the jump.
                if (kind != Cue.Kind.Rest && (to > 1e8 || at + 9 < to)) {
                    val c = cue(kind, at, part, beat, position, period, note)
                    val long = if (c.hits.isNotEmpty()) c.hits.last() + 1 else 5.0
                    if (taken.none { c.beat - 2.1 < it.second && c.beat + long > it.first }) out.add(c)
                }
                k++
            }
        }
        return out.sortedBy { it.beat }
    }

    /**
     * The whole line as stepping stones: a word to a strike, on the half beat nearest to where it is sung. Words that follow too closely to be struck one by one share a
     * stone with the one before; a long word that is held is struck twice.
     */
    private fun stones(s: Sung, period: Double, on: (Long) -> Double): Pair<List<Double>, List<String>> {
        val step = if (period * Run.SLOW >= 230) 0.5 else 1.0
        val keys = ArrayList<Double>()
        val words = ArrayList<String>()
        for ((i, w) in s.words.withIndex()) {
            val at = if (i == 0) 0.0 else Math.rint(on(s.starts[i]) / step) * step
            if (keys.isNotEmpty() && at < keys.last() + step - 0.01) words[words.lastIndex] = words.last() + " " + w else { keys.add(at); words.add(w) }
        }
        for (i in words.indices.reversed()) {
            val room = (keys.getOrNull(i + 1) ?: (keys[i] + 2)) - keys[i]
            if (words[i].length >= 6 && ' ' !in words[i] && room >= 2 * step - 0.01) {
                val half = (words[i].length + 1) / 2
                val rest = words[i].substring(half)
                words[i] = words[i].substring(0, half)
                words.add(i + 1, "+$rest"); keys.add(i + 1, keys[i] + step)
            }
        }
        return keys to words
    }

    /** A cue of [kind] about [at], with the rhythm it is struck in. [whole] is for those that have to fall on the beat itself. */
    private fun cue(kind: Cue.Kind, at: Double, part: Part, beat: Double, position: Long, period: Double, note: (Double) -> Int?, whole: Boolean = false): Cue {
        val quick = period < 420
        val voices = when (kind) {
            Cue.Kind.Pads -> listOf(Voice.Kick, Voice.Clap)
            Cue.Kind.Tiles, Cue.Kind.Cascade -> listOf(Voice.Note)
            else -> emptyList()
        }
        val drawn = when (kind) {
            Cue.Kind.Drop -> return Cue(at, kind, listOf(0.0, 1.0, 2.0, 3.0).map { if (quick) it * 2 else it }.filter { it <= 4 }, note = note)
            Cue.Kind.Zigzag -> return Cue(at, kind, if (quick) listOf(0.0, 2.0, 4.0, 6.0) else listOf(0.0, 1.0, 2.0, 3.0, 4.0), note = note)
            Cue.Kind.Pads -> RHYTHMS[(style.ordinal + part.ordinal) % RHYTHMS.size]
            Cue.Kind.Cascade, Cue.Kind.Tiles -> STAIRS[(style.ordinal + part.ordinal) % STAIRS.size]
            else -> return Cue(at, kind, note = note)
        }
        val long = if (kind == Cue.Kind.Cascade && whole) 7.0 else 4.0
        // No closer than a fifth of a second, which is as quick as still looks unhurried.
        val apart = max(0.25, Math.ceil(200 / period * 4 - 0.05) / 4)
        val most = if (part == Part.Chorus) 6 else if (part == Part.Quiet) 2 else 4
        val real = if (position >= 0 && score != null) real(voices, at, long, beat, position, period, apart, most) else null
        val hits = real ?: groove?.hits(voices, at, long, apart, most) ?: groove?.hits(Voice.entries, at, long, apart, most) ?: drawn.map { if (quick) it * 2 else it }.filter { it <= long }
        if (whole) return Cue(at, kind, listOf(0.0) + hits.filter { it >= apart }, note = note)
        return Cue(at + hits[0], kind, hits.map { it - hits[0] }, note = note)
    }

    /** The strikes as they were heard the last time the song played, to the nearest quarter of a beat, thinned out to [most] a bar. */
    private fun real(voices: List<Voice>, at: Double, long: Double, beat: Double, position: Long, period: Double, apart: Double, most: Int): List<Double>? {
        val from = position + (at - beat) * period
        val heard = score!!.hits(voices, (from - 60).toLong(), (from + long * period).toLong()).map { Math.rint((it - from) / period * 4) / 4 }.filter { it >= 0 }.distinct()
        val out = ArrayList<Double>()
        // Those on the beat first, then those between.
        for (grain in doubleArrayOf(1.0, 0.5, 0.25)) for (h in heard) if (abs(h / grain - Math.rint(h / grain)) < 1e-6 && h !in out && out.none { abs(it - h) < apart - 0.01 } && out.count { abs(it - h) < 2 } < most) out.add(h)
        return out.sorted().takeIf { it.size >= 3 }
    }

    companion object {
        /** How many beats each move has. */
        const val MOVE = 8
        private val STRUCK = setOf(Cue.Kind.Tiles, Cue.Kind.Cascade, Cue.Kind.Zigzag, Cue.Kind.Pads, Cue.Kind.Drop, Cue.Kind.Leap)

        private val OWN = listOf(Cue.Kind.Leap, Cue.Kind.Dip, Cue.Kind.Tiles, Cue.Kind.Sweep, Cue.Kind.Weave, Cue.Kind.Valley, Cue.Kind.Spiral, Cue.Kind.Bowl)

        private fun all(words: String, kind: Cue.Kind) = words.split(' ').map { it to kind }

        /** What the marble does on a word. */
        private val MOVES = (
            all("down drop dropped dropping fall falls falling fell dive low deep under slide", Cue.Kind.Dip) +
                all("over roll rolling rollin loop back again upside", Cue.Kind.Loop) +
                all("world circle circles bowl drain sink", Cue.Kind.Bowl) +
                all("round around spin spinning turn turning twirl dizzy whirl merry", Cue.Kind.Spiral) +
                all("shake shaking twist twisting wiggle sway swaying swing swinging dance dancing move moving groove side hips snake", Cue.Kind.Weave) +
                all("jump jumping fly flying high higher up sky leap launch free", Cue.Kind.Hook) +
                all("bounce bouncing hit hitting knock kick kicking beat clap stomp stomping bang slam rock pop left right", Cue.Kind.Zigzag)
            ).toMap()

        /** The rhythm to strike blocks in until the song's own is known, in beats from the first. */
        private val RHYTHMS = listOf(listOf(0.0, 1.0, 2.0, 3.0, 4.0, 5.0), listOf(0.0, 1.0, 1.5, 2.0, 3.0, 4.0, 5.0), listOf(0.0, 1.0, 2.0, 2.5, 3.0, 4.0, 5.0), listOf(0.0, 1.5, 2.0, 3.0, 3.5, 4.0, 5.0))

        /** And keys, going down a stair. */
        private val STAIRS = listOf(
            listOf(0.0, 1.0, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 7.0), listOf(0.0, 0.5, 1.0, 2.0, 2.5, 3.0, 4.0, 4.5, 5.0, 6.0, 7.0), listOf(0.0, 1.0, 2.0, 3.0, 3.5, 4.0, 4.5, 5.0, 6.0, 7.0),
        )
    }
}
