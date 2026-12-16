package tv.hearth.launcher.lumen

import tv.hearth.launcher.lumen.Cue.Kind

/**
 * The kinds of run there are. A song gets one, and keeps it: a few moves out of all there are, what its track is made of, and how it opens a chorus. That is
 * what makes two songs look like two songs. Each part of a song has four moves of eight beats, that come round again with the part; [Kind.Rest] is plain hills
 * to the tune.
 */
internal enum class Style(
    val verse: List<Kind>, val chorus: List<Kind>, val pause: List<Kind>,
    /** What lands on the first beat of a chorus, or sets off on it. */
    val opener: Kind,
    val plain: Look, val full: Look,
    /** How high its hills are against the usual, and how many beats there are to a block. */
    val hills: Float, val long: Int,
    /** How thick the blocks are that it lands on. */
    val pads: Float,
) {
    /** A tune picked out on keys, down stairs and round bends. */
    Keys(listOf(Kind.Cascade, Kind.Rest, Kind.Tiles, Kind.Sweep), listOf(Kind.Cascade, Kind.Spiral, Kind.Cascade, Kind.Leap), listOf(Kind.Glide, Kind.Bowl), Kind.Cascade, Look.Ribbon, Look.Ribbon, 0.8f, 1, 0.05f),
    /** The kick on every beat: block after block to land on, and a great fall where the bass comes in. */
    Pulse(listOf(Kind.Pads, Kind.Rest, Kind.Pads, Kind.Sweep), listOf(Kind.Pads, Kind.Valley, Kind.Pads, Kind.Rest), listOf(Kind.Glide, Kind.Spiral), Kind.Drop, Look.Block, Look.Slab, 0.9f, 1, 0.08f),
    /** Heavy, and off the beat: thick blocks, deep valleys. */
    Pocket(listOf(Kind.Pads, Kind.Valley, Kind.Pads, Kind.Rest), listOf(Kind.Pads, Kind.Zigzag, Kind.Pads, Kind.Dip), listOf(Kind.Glide, Kind.Valley), Kind.Drop, Look.Slab, Look.Slab, 1.0f, 1, 0.14f),
    /** Long bends in one breath. */
    Ribbon(listOf(Kind.Sweep, Kind.Rest, Kind.Spiral, Kind.Rest), listOf(Kind.Valley, Kind.Spiral, Kind.Valley, Kind.Cascade), listOf(Kind.Glide, Kind.Bowl), Kind.Hook, Look.Ribbon, Look.Ribbon, 0.8f, 2, 0.05f),
    /** Quick and light on its feet. */
    Bounce(listOf(Kind.Pads, Kind.Rest, Kind.Leap, Kind.Pads), listOf(Kind.Leap, Kind.Pads, Kind.Zigzag, Kind.Leap), listOf(Kind.Glide, Kind.Tiles), Kind.Hook, Look.Block, Look.Block, 1.1f, 1, 0.06f),
    /** A roller coaster. */
    Coaster(listOf(Kind.Valley, Kind.Rest, Kind.Dip, Kind.Weave), listOf(Kind.Loop, Kind.Valley, Kind.Dip, Kind.Loop), listOf(Kind.Glide, Kind.Spiral), Kind.Loop, Look.Rails, Look.Rails, 1.35f, 1, 0.08f),
    /** Hardly touching anything. */
    Glide(listOf(Kind.Glide, Kind.Rest, Kind.Bowl, Kind.Glide), listOf(Kind.Spiral, Kind.Valley, Kind.Glide, Kind.Cascade), listOf(Kind.Glide, Kind.Glide), Kind.Dip, Look.Rails, Look.Ribbon, 0.5f, 2, 0.05f),
    /** From side to side, and never straight for long. */
    Slalom(listOf(Kind.Weave, Kind.Pads, Kind.Weave, Kind.Rest), listOf(Kind.Weave, Kind.Zigzag, Kind.Weave, Kind.Loop), listOf(Kind.Glide, Kind.Sweep), Kind.Loop, Look.Block, Look.Ribbon, 1.0f, 1, 0.07f);

    companion object {
        /**
         * The style for a song, by its words, its pace and, once some of it has been heard, its rhythm. The song's number decides only between styles that
         * suit it about as well.
         */
        fun of(seed: Int, mood: Mood?, groove: Float, heard: Heard? = null): Style {
            val score = FloatArray(entries.size)
            fun add(much: Float, vararg s: Style) { for (x in s) score[x.ordinal] += much }
            when (mood) {
                Mood.Sassy -> { add(1.0f, Pocket); add(0.8f, Bounce, Slalom) }
                Mood.Party -> { add(1.0f, Pulse); add(0.8f, Slalom, Bounce) }
                Mood.Sunny -> { add(1.0f, Bounce); add(0.8f, Slalom, Keys) }
                Mood.Love -> { add(1.0f, Ribbon); add(0.8f, Keys, Pulse) }
                Mood.Dreamy -> { add(1.0f, Glide); add(0.8f, Ribbon, Keys) }
                Mood.Sad -> { add(1.0f, Keys); add(0.8f, Glide, Ribbon) }
                Mood.Fierce -> { add(1.0f, Coaster); add(0.8f, Pocket, Pulse) }
                null -> add(0.6f, Pulse, Keys, Slalom, Ribbon, Coaster)
            }
            add(0.5f * (groove - 0.45f), Pulse, Pocket, Bounce, Slalom, Coaster)
            add(0.5f * (0.45f - groove), Glide, Ribbon, Keys)
            if (heard != null) {
                if (heard.four) add(0.8f, Pulse)
                add(1.3f * heard.syncopation, Pocket)
                if (heard.kicks == 0) { add(0.9f, Glide, Ribbon); add(0.6f, Keys) } else if (heard.kicks <= 2) add(0.3f, Ribbon, Keys)
                add(0.10f * (heard.notes - 5), Keys)
                if (heard.claps >= 2) add(0.25f, Slalom, Pocket, Bounce)
                if (heard.tempo > 122) add(0.35f, Bounce, Coaster) else if (heard.tempo < 92) add(0.35f, Pocket, Ribbon, Keys)
            }
            val r = java.util.Random(seed * 131L + 17)
            for (i in score.indices) score[i] += 0.55f * r.nextFloat()
            return entries.maxBy { score[it.ordinal] }
        }
    }

    /** What the rhythm of a song has shown itself to be. */
    class Heard(val four: Boolean, val syncopation: Float, val kicks: Int, val claps: Int, val notes: Int, val tempo: Double) {
        constructor(g: Groove, period: Double) : this(g.four(), g.syncopation(), g.rate(Voice.Kick), g.rate(Voice.Clap), g.rate(Voice.Note), 60 / period)
    }
}
