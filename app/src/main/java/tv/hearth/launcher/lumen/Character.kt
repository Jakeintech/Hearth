package tv.hearth.launcher.lumen

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import tv.hearth.launcher.now.Lyric
import tv.hearth.launcher.now.Shades

/** The kinds of song the run knows how to dress for, each with its hues (and how full they are), the deep notes' first. */
internal enum class Mood(val hues: List<Pair<Float, Float>>, val lift: Float) {
    /** Cheek and attitude: hot pink, yellow, turquoise, orange. */
    Sassy(listOf(326f to 0.96f, 188f to 0.92f, 22f to 0.96f, 50f to 0.96f), 0.30f),
    /** A night out: violet, magenta, electric blue, lime. */
    Party(listOf(268f to 0.94f, 312f to 0.95f, 196f to 0.95f, 78f to 0.90f), 0.28f),
    /** Daylight and good cheer: coral, gold, sky. */
    Sunny(listOf(204f to 0.90f, 12f to 0.94f, 34f to 0.96f, 50f to 0.96f), 0.15f),
    /** Rose, wine and peach. */
    Love(listOf(344f to 0.90f, 8f to 0.88f, 320f to 0.80f, 24f to 0.88f), 0f),
    /** Adrift: lavender, sea green, soft blue. */
    Dreamy(listOf(236f to 0.72f, 268f to 0.70f, 176f to 0.66f, 300f to 0.60f), -0.10f),
    /** Blues, and one warm light far off. */
    Sad(listOf(222f to 0.82f, 204f to 0.74f, 246f to 0.66f, 30f to 0.70f), -0.25f),
    /** Anger and menace: red, ember, cold violet. */
    Fierce(listOf(356f to 0.96f, 14f to 0.96f, 280f to 0.80f, 2f to 0.96f), 0.15f),
}

/**
 * What a song is like, told from its words: the [mood], if one stands out, how sure that is, the colours and coloured things it sings about, and how much
 * it begs to be danced to ([groove], 0 to 1). It is worked out on the TV from lyrics already there; nothing is asked of anyone.
 */
internal class Character(val mood: Mood?, val sure: Float, val sung: List<Float>, val groove: Float) {
    /**
     * The colours for it. The cover leads only where the words say nothing clear; otherwise the mood does, taking the cover's own hue wherever the two are
     * near each other, and a colour the song keeps singing about always has a place.
     */
    fun shades(cover: Shades): Shades {
        val told = sung.take(2)
        if (mood == null) {
            if (told.isEmpty()) return cover
            return Shades(told.map { it to 0.94f } + cover.hues.filter { h -> told.none { gap(it, h) < 30 } }.map { it to 0.85f }, bold = true)
        }
        val hues = mood.hues.map { (h, s) -> (cover.vivid.firstOrNull { gap(it, h) < 22 } ?: h) to s }.toMutableList()
        for (t in told) if (hues.none { gap(it.first, t) < 14 }) hues[hues.indices.drop(1).minBy { gap(hues[it].first, t) }] = t to 0.95f
        return Shades(hues, bold = true)
    }

    companion object {
        val Unknown = Character(null, 0f, emptyList(), 0.45f)

        private fun gap(a: Float, b: Float) = abs(a - b).mod(360f).let { min(it, 360 - it) }
        private fun set(s: String) = s.split(' ').toSet()

        private val SAID = mapOf(
            Mood.Sassy to set("girl girls boy boys bitch shit ass damn sassy boss queen diva bad attitude talk talking trash fight bring stomp cheer cheerleader cheerleading bleachers school principal gum gossip jealous hips shake booty twerk strut heels lipstick purse diamonds money rich fancy flawless hot hottie sexy juicy fly bounce drop holla haters hater mad wanna gonna gotta ya yo huh uh ooh hey ha oh-oh beat brat pop"),
            Mood.Party to set("party dance dancing dancefloor floor dj club night tonight weekend friday saturday drink drinks shots bottle bottles hands lights loud bass beat music song rhythm groove disco funk move jump crowd everybody turn up celebrate champagne rave wild crazy boogie body"),
            Mood.Sunny to set("sun sunshine sunny summer happy happiness smile smiling beach day morning good great beautiful wonderful fun laugh clap bright sky shine shining holiday paradise island breeze walking feeling alright lucky"),
            Mood.Love to set("love loving lover heart kiss kisses kissing hold darling honey sweet sweetheart forever marry arms touch eyes romance valentine mine yours together adore baby babe rose roses"),
            Mood.Dreamy to set("dream dreams dreaming float floating clouds cloud moon moonlight stars star space sea ocean waves wave sleep slow drift drifting haze whisper silence river rain echo heaven angel angels fade"),
            Mood.Sad to set("cry crying cries tears tear alone lonely goodbye gone lost miss missing sorry hurt hurts pain broken break sad sadness empty cold leave leaving left never regret sorrow grave die died without wish fall falling blue"),
            Mood.Fierce to set("kill blood war hell hate burn burning fire devil demon rage enemy gun guns knife scream fear dark darkness death dead monster break destroy power revolution battle soldier bones black bullet bullets bleed"),
        )

        /** Colours, and things everyone knows the colour of. */
        private val HUES = mapOf(
            "yellow" to 50f, "banana" to 50f, "bananas" to 50f, "lemon" to 52f, "lemonade" to 52f, "gold" to 42f, "golden" to 42f, "honey" to 38f, "orange" to 24f,
            "red" to 358f, "cherry" to 352f, "strawberry" to 350f, "blood" to 358f, "pink" to 328f, "bubblegum" to 326f, "purple" to 276f, "violet" to 270f, "lavender" to 262f,
            "blue" to 214f, "ocean" to 204f, "sky" to 206f, "green" to 132f, "emerald" to 150f, "watermelon" to 346f, "peach" to 18f, "peaches" to 18f,
        )

        private val CALLS = set("hey ho oh ooh oooh uh huh yeah yo ha la na whoa woah ah da doo ay ayy woo")

        /** Reads the words. With none, or few, there is nothing to go by. */
        fun of(lines: List<Lyric>?): Character {
            val sung = lines.orEmpty().map { l -> l.at(l.text) }.filter { it.second.isNotEmpty() }
            val words = sung.flatMap { it.second }
            if (words.size < 25) return Unknown
            val counts = words.groupingBy { it }.eachCount()
            val scores = SAID.mapValues { (_, set) -> counts.filterKeys { it in set }.values.sumOf { sqrt(it.toDouble()) }.toFloat() }.toMutableMap()
            // Lines that come back over and over, calls, and words spelled out letter by letter are a chant: cheek, not sorrow.
            val again = sung.groupingBy { it.second.joinToString(" ") }.eachCount().values.filter { it > 1 }.sum().toFloat() / sung.size
            val calls = words.count { it in CALLS }.toFloat() / words.size
            val spelled = words.windowed(4).count { w -> w.all { it.length == 1 } }
            val chant = (again * 0.8f + calls * 3f + min(spelled, 6) * 0.10f).coerceIn(0f, 1f)
            // How thick and fast the words come while there is singing, in words a second.
            val gaps = lines!!.zipWithNext().mapNotNull { (a, b) -> val n = a.text.split(' ').count(String::isNotBlank); val t = (b.atMillis - a.atMillis) / 1000f; if (n > 1 && t in 0.5f..8f) n / t else null }.sorted()
            val pace = gaps.getOrElse(gaps.size / 2) { 1.8f }
            scores[Mood.Sassy] = scores.getValue(Mood.Sassy) * (0.8f + 0.5f * chant) + 4f * chant + 1.5f * max(0f, pace - 2f) + 1.5f * min(spelled, 4)
            scores[Mood.Party] = scores.getValue(Mood.Party) * (0.95f + 0.4f * chant)
            scores[Mood.Sad] = scores.getValue(Mood.Sad) * (1.1f - 0.6f * chant)
            scores[Mood.Dreamy] = scores.getValue(Mood.Dreamy) * (1.2f - 0.5f * chant)
            val order = scores.entries.sortedByDescending { it.value }
            val size = sqrt(words.size.toFloat())
            val sure = (order[0].value / size * 1.1f).coerceIn(0f, 1f) * (0.5f + 0.5f * min(1f, (order[0].value - order[1].value) / (0.25f * order[0].value + 0.1f)))
            val mood = order[0].key.takeIf { sure > 0.19f }
            val hues = counts.filterKeys { it in HUES }.entries.groupBy({ HUES.getValue(it.key) }, { it.value }).mapValues { it.value.sum() }.filterValues { it >= 3 }.entries.sortedByDescending { it.value }.map { it.key }
            val groove = (0.30f + 0.35f * chant + 0.14f * (pace - 1.4f) + (mood?.lift ?: 0f)).coerceIn(0f, 1f)
            return Character(mood, sure, hues, groove)
        }

        private fun Lyric.at(text: String) = atMillis to text.lowercase().replace('-', ' ').split(' ').map { w -> w.filter { it.isLetter() } }.filter { it.isNotEmpty() }
    }
}
