package tv.hearth.launcher.lumen

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import tv.hearth.launcher.now.BeatHand
import tv.hearth.launcher.now.Lyric
import tv.hearth.launcher.now.Part
import tv.hearth.launcher.now.Pulse
import tv.hearth.launcher.now.Shades
import tv.hearth.launcher.now.Tone
import tv.hearth.launcher.now.sampleOf
import tv.hearth.launcher.now.shadesOf

/** Linear light for an LED of this tone: as pure as it goes, for the brightness is the strip's own business. */
internal fun lightOf(t: Tone): FloatArray {
    val c = Color.hsl(t.hue, if (t.saturation < 0.2f) 0.30f else (t.saturation * 0.90f).coerceIn(0.74f, 0.86f), if (t.saturation < 0.2f) 0.80f else 0.5f).convert(ColorSpaces.LinearSrgb)
    val most = max(c.red, max(c.green, c.blue)).coerceAtLeast(1e-3f)
    return floatArrayOf(c.red / most, c.green / most, c.blue / most)
}

/**
 * Directs the run for one song: keeps track laid ahead of the marble, shows the marble where the beat says it is, lights the
 * strips and moves the eye. Called on the drawing thread; new track is worked out on a thread of its own.
 */
internal class Show(private val seed: Int, private val pulse: Pulse, private val file: File? = null, seconds: Int = 0) {
    private val run = Run(seed)

    /** What is written down of the song this time, and what was the last time. */
    private val score = if (seconds > 0) Score(seconds) else null
    @Volatile private var known: Score? = null
    @Volatile private var director = Director(emptyList(), null, seed = seed)
    @Volatile private var lines: List<Lyric> = emptyList()

    /** The line on the wall and the one after it, drawn ahead by the thread that lays the track. */
    private val walls = java.util.concurrent.ConcurrentHashMap<Int, WallText>()
    @Volatile var face: android.graphics.Typeface? = null

    private fun paintAhead() {
        val now = position()
        val all = lines
        if (now < 0 || all.isEmpty() || face == null) return
        val at = all.indexOfLast { it.atMillis <= now + 200 }.coerceAtLeast(0)
        for (i in walls.keys) if (i < at || i > at + 2) walls.remove(i)
        for (i in at..min(at + 1, all.lastIndex)) {
            if (walls.containsKey(i)) continue
            val words = all[i].text.split(' ').filter { it.isNotBlank() }
            if (words.none { w -> w.any(Char::isLetterOrDigit) }) continue
            val next = all.getOrNull(i + 1)?.atMillis
            val starts = tv.hearth.launcher.now.wordStarts(words, all[i].atMillis, next)
            walls[i] = WallText(words, starts, min(next ?: Long.MAX_VALUE, starts.last() + 2_500), face)
        }
    }
    @Volatile var lyrics: List<Lyric>? = null
        set(value) { if (field !== value) { field = value; plan() } }

    /** Where the song is, in milliseconds, or negative. */
    @Volatile var position: () -> Long = { -1L }

    private fun plan() {
        val said = lyrics?.let(Shape::of).orEmpty()
        val heard = known?.takeIf { it.known > 0.6f }?.moments().orEmpty()
        val moments = (said + heard.filter { h -> said.none { abs(it.at - h.at) < 9_000 } }).sortedBy { it.at }
        character = Character.of(lyrics)
        director = Director(moments, known, lyrics.orEmpty(), character.groove, seed, character.mood)
        lines = lyrics.orEmpty()
        dress()
        if (Log.isLoggable("HearthSync", Log.DEBUG)) Log.d("HearthSync", "lumen plan: said ${said.map { it.at / 1000 }} heard ${heard.map { it.at / 1000 }} known ${known?.known}")
    }
    private val hand = BeatHand()
    @Volatile private var character = Character.Unknown
    @Volatile private var shades: Shades = Shades.Pearl
    @Volatile var ofCover: Shades = Shades.Pearl
        set(value) { if (field !== value) { field = value; dress() } }

    private fun dress() {
        shades = character.shades(ofCover)
        if (Log.isLoggable("HearthSync", Log.DEBUG)) Log.d("HearthSync", "lumen character: ${character.mood} sure ${character.sure} groove ${character.groove} sung ${character.sung} cover ${ofCover.hues} gives ${shades.hues}")
    }
    @Volatile var playing = true
    @Volatile var cover: Bitmap? = null
    /** Whether words stand on the left; the marble is then shown further to the right. */
    @Volatile var beside = false
    @Volatile var calm = false
    @Volatile var closed = false
    @Volatile private var ask = Run.Ask(0.5f, calm = false, big = false, period = 0.5f)
    @Volatile private var beat = 0.0

    private val builder = Thread({
        known = file?.takeIf { it.exists() }?.let(Score::load)
        if (known != null) plan()
        while (!closed) {
            val ahead = synchronized(run.lock) { run.placed.lastOrNull()?.beat ?: -1.0 }
            paintAhead()
            if (ahead < beat + AHEAD) run.lay(ask) else Thread.sleep(15)
        }
        // Kept if it is better than what there was.
        if (file != null && score != null && score.known > max(0.6f, (known?.known ?: 0f) - 0.02f)) score.save(file)
    }, "track").apply { priority = Thread.NORM_PRIORITY - 1; isDaemon = true; start() }

    private var time = 0f
    private var frame = 0.033f
    private var clock = 0.0
    private val litAt = FloatArray(Scene.RING) { -1f }
    private val litZone = IntArray(Scene.RING) { -1 }
    /** The note each zone was lit with: 0 for the lowest to 1, or negative for none; and how loud it was. */
    private val litNote = FloatArray(Scene.RING) { -1f }
    private val litLoud = FloatArray(Scene.RING)
    private var lastZone = -1
    private val turn = floatArrayOf(0.35f, 0.5f, 0.1f, 0.78f)
    private var heading = 0f
    private var headed = false
    private val headTo = Follow(0.32f)
    private val side = Follow(0.9f)
    private val far = Follow(1.2f)
    private val height = Follow(0.30f)
    private val aside = Follow(0.7f)
    private val alongX = Follow(0.11f)
    private val alongY = Follow(0.11f)
    private var opening = Follow(0.45f)
    private var wasFunnel = false
    private val dropped = Follow(0.25f)
    private var lastBowl = V(0f, 0f, 0f)
    private val roomX = Follow(2.5f)
    private val roomY = Follow(2.5f)

    private var flash = 0f
    private val claps = FloatArray(2)
    private var clapped = 0.0

    /** When the last kick, clap and new note were. */
    private var kickAt = -9f
    private var clapAt = -9f
    private var noteAt = -9f
    private var lastBeat = -1L
    private var lastNote = 0
    private val floor = Follow(2.2f)
    private val shift = Follow(0.6f)
    private var sideNow = 1f
    private var sideSince = 0f
    private var piece = -1
    private val lights = HashMap<Tone, FloatArray>()

    fun update(scene: Scene, dt: Float) {
        // What is worked out now is on the screen a frame and a half later.
        frame += (dt - frame) * 0.05f
        val now = SystemClock.uptimeMillis() / 1000.0 + min(0.09f, 1.5f * frame + 0.012f)
        val grid = pulse.grid
        val feel = pulse.feel
        // Wait for the first stretch of track.
        val ready = synchronized(run.lock) { run.placed.size > 1 && run.placed.last().beat > hand.beat + 3 }
        if (playing && ready) hand.step(now, dt.toDouble(), grid, 60.0 / (82 + 40 * pulse.energy()))
        beat = hand.beat
        val at = position()
        val ms = hand.period * 1000
        val cues = director.cues(hand.beat, at, ms)
        // Close to a moment that is known to be big, the run builds for it whatever is sounding now.
        ask = Run.Ask(feel.energy, feel.part == Part.Quiet, feel.part == Part.Chorus, hand.period.toFloat(), cues, guess(hand.beat, at, ms), character.groove, if (claps[0] > claps[1]) 1 else 0)
        val tune = pulse.tune
        if (playing && at >= 0) score?.write(at, tune?.takeIf { it.sure > 0.35f }?.midi, tune?.strength ?: 0f, pulse.fullness)
        if (!ready) return
        time += dt
        val was = clock
        val s: Sample
        val ahead: Sample
        val behind: Sample
        val trail: Sample
        val front: Sample
        val pieces: List<Placed>
        synchronized(run.lock) {
            clock = max(was, run.clock(hand.beat))
            s = run.at(clock)
            ahead = run.at(clock + 0.20)
            behind = run.at(clock - 0.10)
            trail = run.at(clock - 0.21)
            front = run.at(clock + 0.24)
            pieces = run.placed.subList(max(0, s.piece - 6), min(run.placed.size, s.piece + 9)).toList()
            run.keep = min(run.placed.size, s.piece + KEPT)
            run.forget(clock - 1.0)
        }
        if (s.piece != piece) {
            piece = s.piece
            if (Log.isLoggable("HearthSync", Log.DEBUG)) {
                val off = grid?.let { val b = (now - it.at) / it.period; (b - Math.rint(b)) * it.period * 1000 }
                Log.d("HearthSync", "lumen piece=${piece} ${synchronized(run.lock) { run.placed[s.piece].piece.name }} up=${(now * 1000).toLong()} off=${off?.toInt()} period=${grid?.period} speed=${s.speed} part=${feel.part}")
            }
        }
        spin(s.spin, (clock - was).toFloat())
        val ball = heard(s, now, dt)
        eye(scene, s, ahead, behind, pieces, feel.part, dt)
        ride(scene, s, trail, front, pieces, dt)
        clearOf(scene, s, pieces, dt)
        dance(scene, s, pieces, feel.energy, feel.part, dt)
        // Last of all, so that nothing the shots or the music do takes the marble out of the picture.
        scene.look = Framing.keep(scene.eye, scene.look, scene.up, scene.wide, scene.shift, ball)
        wall(scene, at, pieces, dt)
        strings(scene, dt)
        stage(scene, feel.energy, feel.part, dt)
        sparks(scene, ball, s, dt)
        light(scene, s, pieces, feel.energy, feel.part, dt)
        rail(scene, s, pieces, dt)
        scene.ball = ball
        scene.cover = cover
        scene.ballTangent = s.tangent
        scene.ballLeft = s.left
        scene.ballZone = s.zone
        scene.pieces = pieces
        scene.parts = pieces.flatMap { p ->
            p.piece.parts.map { q ->
                // One that goes with a leap belongs to the end of its ramp.
                val zone = p.zone + if (q.zone < 0) p.piece.spans[0].zones - 1 else q.zone
                val k = zone % Scene.RING
                val passed = if (zone < lastZone && litZone[k] == zone) time - litAt[k] else -1f
                // The band plays whether the marble is there or not: each to the sound that is its own.
                val age = when (q.kind) { Part3.Kind.Drum -> time - kickAt; Part3.Kind.Cymbal -> time - clapAt; Part3.Kind.Chimes -> time - noteAt; else -> passed }
                // Parts are always in the colour that comes after that of the track they stand by.
                val c = colour(Math.floor((p.on.getOrElse(zone - p.zone) { 0f } + 0.01 - (if (claps[0] > claps[1]) 1 else 0)) / 4).toInt() + 1)
                val band = q.kind == Part3.Kind.Drum || q.kind == Part3.Kind.Cymbal || q.kind == Part3.Kind.Chimes
                val much = if (age < 0) IDLE else if (band) IDLE + 1.7f * exp(-age / (if (q.kind == Part3.Kind.Chimes) 0.45f else 0.22f)) else 1f + 0.9f * exp(-age / 0.25f)
                Scene.Standing(q.kind, FloatArray(16).also { q.place(p, age, it) }, floatArrayOf(c[0] * much, c[1] * much, c[2] * much, if (much < 0.3f) 0f else 1f))
            }
        }
        for (i in 0 until 4) colour(i).copyInto(scene.palette, i * 3)
        scene.dim = if (calm) 0.62f else 0f
    }

    /**
     * The note to expect on a beat: the one written down the last time, or else the one that sounded there eight or four bars ago, for most
     * tunes come round again. Only the shape of the track hangs on it; the lights answer to what is heard.
     */
    private fun guess(beat: Double, at: Long, ms: Double): (Double) -> Int? = { b ->
        if (at < 0) null else {
            val then = at + (b - beat) * ms
            known?.note(then.toLong()) ?: score?.run { note((then - 32 * ms).toLong()) ?: note((then - 16 * ms).toLong()) }
        }
    }

    /** A clap or a snare: the block the marble is on flashes. */
    private fun heard(s: Sample, now: Double, dt: Float): V {
        val clap = pulse.clap
        if (clap != null && clap.at > clapped && now >= clap.at) {
            clapped = clap.at
            // Claps fall between the strong beats; which those are is told by where most claps have been.
            val b = hand.beat - (now - clap.at) / hand.period
            claps[0] *= 0.95f; claps[1] *= 0.95f
            if (abs(b - Math.rint(b)) < 0.2) claps[Math.rint(b).toLong().mod(2L).toInt()] += clap.strength
            if (now - clap.at < 0.2) {
                flash = 0.5f + 0.5f * clap.strength
                clapAt = time
            }
        }
        flash *= exp(-dt / 0.13f)
        // With nothing to hear, claps fall between the strong beats, as they mostly do.
        val beat = Math.floor(hand.beat).toLong()
        if (beat != lastBeat) { lastBeat = beat; kickAt = time; if (!pulse.live && beat % 2 == 1L) clapAt = time; if (!pulse.live) noteAt = time }
        val tune = pulse.tune
        if (tune != null && tune.sure > 0.3f && abs(tune.midi - lastNote) > 1) { lastNote = tune.midi; noteAt = time }
        return s.at
    }

    /** Turns the marble by what it rolled. */
    private fun spin(w: V, dt: Float) {
        val a = w.length * dt
        if (a > 1e-6f) {
            val k = w.unit() * sin(a / 2)
            val c = cos(a / 2)
            val (x, y, z, n) = turn
            turn[0] = c * x + k.x * n + k.y * z - k.z * y
            turn[1] = c * y - k.x * z + k.y * n + k.z * x
            turn[2] = c * z + k.x * y - k.y * x + k.z * n
            turn[3] = c * n - k.x * x - k.y * y - k.z * z
            val l = sqrt(turn[0] * turn[0] + turn[1] * turn[1] + turn[2] * turn[2] + turn[3] * turn[3])
            for (i in 0..3) turn[i] /= l
        }
    }

    private fun matrix(o: FloatArray) {
        val (x, y, z, w) = turn
        o[0] = 1 - 2 * (y * y + z * z); o[1] = 2 * (x * y - w * z); o[2] = 2 * (x * z + w * y)
        o[3] = 2 * (x * y + w * z); o[4] = 1 - 2 * (x * x + z * z); o[5] = 2 * (y * z - w * x)
        o[6] = 2 * (x * z - w * y); o[7] = 2 * (y * z + w * x); o[8] = 1 - 2 * (x * x + y * y)
    }

    /** The eye goes along a little behind the marble and to one side, low, and stands back where there is something to show. */
    private fun eye(scene: Scene, s: Sample, ahead: Sample, behind: Sample, pieces: List<Placed>, part: Part, dt: Float) {
        val d = ahead.at - behind.at
        var a = atan2(d.y, d.x)
        if (!headed) { heading = a; headed = true }
        val at = pieces.firstOrNull { it.zone + it.piece.zones > s.zone } ?: pieces.last()
        val next = pieces.getOrNull(pieces.indexOf(at) + 1) ?: at
        // Over the top of a loop the marble goes backwards; the eye does not.
        if (at.piece.name == "loop" || at.piece.funnel != null) a = at.heading
        // Unwrapped, so that it never swings the long way round.
        while (a - heading > PI) a -= (2 * PI).toFloat()
        while (a - heading < -PI) a += (2 * PI).toFloat()
        heading = a
        val h = headTo.to(a, dt)
        fun among(vararg names: String) = at.piece.name in names || next.piece.name in names
        val words = at.piece.tiles.any { it.word != null } || next.piece.tiles.any { it.word != null }
        val zigzag = at.piece.tiles.any { it.face != null } || next.piece.tiles.any { it.face != null }
        // Back for what is tall, and back a little with speed, which then shows as the track streaming by.
        val stand = if (among("loop")) 2.0f else if (among("leap")) 1.65f else if (words) 1.40f else if (zigzag) 1.9f else if (among("tiles")) 1.6f else if (at.piece.name in GRAND || next.piece.name in GRAND) 1.35f else 1f
        val k = far.to(stand * (if (part == Part.Chorus) 1.08f else if (part == Part.Quiet) 0.94f else 1f) + 0.12f * (s.speed - 1.7f), dt)
        val z = height.to(if (at.piece.name == "loop") (at.at.z + 0.16f) else s.at.z, dt)
        val profile = aside.to(if (words) 1.2f else if (zigzag) 0.15f else if (among("tiles", "loop")) 1f else if (at.piece.name == "ride") 0.6f else 0f, dt)
        // The eye is a little late: the marble runs ahead of it down a hill, and it catches up on the crest.
        val x = alongX.to(s.at.x, dt)
        val y = alongY.to(s.at.y, dt)
        fun from(side: Float, k: Float): V {
            val c = cos(h)
            val n = sin(h)
            // Rows of tiles are seen from the side, so that every strike shows.
            val back = 0.34f * k * (1 - 0.8f * profile)
            val off = 0.70f * k * side
            return V(x - c * back + n * off, y - n * back - c * off, z + 0.25f + 0.22f * (k - 0.9f) * (1 - 0.5f * profile))
        }
        sideSince += dt
        // Words are read from the right of the track.
        if (words) { if (sideNow < 0) { sideNow = 1f; sideSince = 0f } } else if (sideSince > 2.5f) {
            fun room(side: Float): Float {
                val e = from(side, k)
                var least = 1f
                for (p in pieces) for (q in p.rough) {
                    val near = (q + V(0f, 0f, 0.03f) - e).length
                    if (near < least) least = near
                }
                return min(least, 0.5f)
            }
            if (room(-sideNow) > room(sideNow) + 0.10f) { sideNow = -sideNow; sideSince = 0f }
        }
        // At the opening it looks down into the funnel from outside, and goes round with the marble a little; then it comes down to the run.
        // The moment the next piece begins, which is on a beat, it cuts to the run: there is no way past the rim that does not go through it.
        if (at.piece.funnel == null && wasFunnel) opening = Follow(0.45f)
        wasFunnel = at.piece.funnel != null
        val over = opening.to(if (wasFunnel) 1f else 0f, dt)
        // Once it has dropped through, the eye comes down beside the chute, still clear of the rim.
        val under = dropped.to(if (at.piece.funnel != null && !s.flying) 1f else 0f, dt)
        val bowl = at.piece.funnel?.let { at.place(it.axis + V(0f, 0f, it.side(0.22f))) } ?: lastBowl
        lastBowl = bowl
        val w = 2.2f + time * 0.10f
        val e = mix(from(side.to(sideNow, dt), k), bowl + V(cos(w) * (1.35f + 0.35f * under), sin(w) * (1.35f + 0.35f * under), 0.95f - 0.85f * under), over)
        val c = cos(h)
        val n = sin(h)
        scene.eye = e
        scene.look = mix(V(x + c * 0.17f, y + n * 0.17f, z + 0.030f - 0.09f * profile * (if (at.piece.tiles.isNotEmpty()) 1f else 0f)), mix(bowl, s.at, under), over)
        scene.middle = V(roomX.to(s.at.x, dt), roomY.to(s.at.y, dt), 0f)
        scene.wide = 0.325f + 0.05f * (k - 1)
        scene.shift = shift.to(if (beside) 0.30f else 0.08f, dt)
        var low = Float.MAX_VALUE
        for (p in pieces) low = min(low, p.low)
        val rest = floor.to(low - 0.16f - s.at.z, dt)
        scene.floor = s.at.z + min(rest, low - 0.05f - s.at.z)
        matrix(scene.turn)
    }

    /** The ways of looking at the run. */
    private enum class Shot {
        /** From the side, going along with it. */
        Side,
        /** From a drone that floats after the marble, down the track and through whatever is on it. */
        Drone,
        /** Slowly round it. */
        Orbit,
        /** From high up, looking down. */
        Above,
        /** From ahead, the marble coming at you. */
        Front,
    }

    private var shot = Shot.Side
    private var shotSince = 0.0
    private var shotPiece = -1
    private var shots = 0
    private val riding get() = shot == Shot.Drone
    private val away = Follow(0.50f)
    private val floats = List(9) { Follow(if (it < 3) 0.20f else if (it < 6) 0.15f else 0.28f) }
    private val lens = Follow(1.1f)

    /**
     * Chooses how to look at each piece as it begins, and flies there: an eye on springs, so that it swoops from one place to the next and is never jerked
     * about. Words are always seen from the side, to be read. A shot is held for at least two bars.
     */
    private fun ride(scene: Scene, s: Sample, trail: Sample, front: Sample, pieces: List<Placed>, dt: Float) {
        val at = pieces.firstOrNull { it.zone + it.piece.zones > s.zone } ?: return
        val words = at.piece.tiles.any { it.word != null }
        if (s.piece != shotPiece) {
            shotPiece = s.piece
            if (words || at.piece.funnel != null) { shot = Shot.Side; shotSince = hand.beat }
            // A loop is seen whole, from outside, or it is not seen at all.
            else if (at.piece.name == "loop") { shot = Shot.Orbit; shotSince = hand.beat - 4 }
            else if (hand.beat - shotSince >= 8) {
                shots++
                val hoop = at.piece.parts.any { it.kind == Part3.Kind.Hoop }
                val zigzag = at.piece.tiles.any { it.face != null }
                val some = when {
                    abs(at.piece.turn) > 4f -> arrayOf(Shot.Orbit, Shot.Above, Shot.Drone)
                    hoop -> arrayOf(Shot.Drone, Shot.Front, Shot.Side)
                    zigzag -> arrayOf(Shot.Drone, Shot.Above)
                    at.piece.name == "tiles" -> arrayOf(Shot.Front, Shot.Orbit, Shot.Side)
                    else -> arrayOf(Shot.Drone, Shot.Side, Shot.Orbit, Shot.Drone, Shot.Front)
                }
                shot = some[shots % some.size]
                // From above there is no wall to read the words on.
                if (shot == Shot.Above && lines.isNotEmpty()) shot = Shot.Orbit
                shotSince = hand.beat
            }
        }
        val drift = time * 0.45f
        val up = V(0f, 0f, 1f)
        // Where this shot would have the eye, what it looks at and which way is up.
        val (eye, look, head) = when (shot) {
            Shot.Drone -> { val u = trail.tangent.cross(trail.left); Triple(trail.at + u * 0.19f, mix(s.at, front.at, 0.75f) + u * 0.02f, mix(up, u, if (at.piece.name == "loop") 1f else 0.5f)) }
            Shot.Orbit -> {
                val c = if (at.piece.name == "loop") at.place(at.piece.spans[0].p[at.piece.spans[0].p.size / 2]) + V(0f, 0f, -0.15f) else s.at
                val far = if (at.piece.name == "loop") 1.65f else 1.25f
                Triple(c + V(cos(drift) * far, sin(drift) * far, 0.55f), mix(c, s.at, 0.5f), up)
            }
            Shot.Above -> Triple(s.at + V(cos(drift * 0.5f) * 0.45f, sin(drift * 0.5f) * 0.45f, 1.65f), s.at, up)
            Shot.Front -> Triple(front.at + front.tangent * 0.55f + front.left * 0.30f + up * 0.32f, s.at, up)
            Shot.Side -> Triple(scene.eye, scene.look, up)
        }
        val a = floatArrayOf(eye.x, eye.y, eye.z, look.x, look.y, look.z, head.x, head.y, head.z)
        // From the side there is already a spring; here the springs only have to keep up with it, so as to be there when the next shot begins.
        for (i in a.indices) a[i] = floats[i].to(a[i], dt)
        val k = away.to(if (shot == Shot.Side) 0f else 1f, dt)
        scene.eye = mix(scene.eye, V(a[0], a[1], a[2]), k)
        scene.look = mix(scene.look, V(a[3], a[4], a[5]), k)
        scene.up = mix(up, V(a[6], a[7], a[8]), k).unit()
        val wide = when (shot) { Shot.Drone -> 0.44f; Shot.Above -> 0.42f; Shot.Side -> scene.wide; else -> 0.38f }
        scene.wide = lens.to(wide, dt)
    }

    private val spotX = Follow(0.20f)
    private val spotY = Follow(0.20f)
    private val hiddenNow = Follow(0.15f)
    private val things = FloatArray(700 * 3)
    private var hidden = FloatArray(WallSpot.PLACES.size)
    private var spot = -1
    private var looked = 0f
    private var lineNow: WallText? = null
    private var pin: V? = null
    private var wallMuch = 0f

    /**
     * Puts the line being sung where it can be read. It belongs to a point on the wall behind, and so moves a little against the view as paint on a wall does; but
     * only a little, for the wall would carry it off the screen.
     */
    private fun wall(scene: Scene, at: Long, pieces: List<Placed>, dt: Float) {
        val line = if (at < 0) null else walls.values.filter { it.from <= at + 120 && at < it.until }.maxByOrNull { it.from }
        wallMuch += ((if (line != null) 1f else 0f) - wallMuch) * (1 - exp(-dt / 0.10f))
        scene.wallMuch = wallMuch
        val f = (scene.look - scene.eye).unit()
        val right = f.cross(scene.up).unit()
        val up = right.cross(f)
        val tall = scene.wide
        val broad = scene.wide * 16 / 9
        val show = line ?: lineNow ?: return
        val size = WallSpot.size(show.across, show.down)
        looked += dt
        if (line != null && (line !== lineNow || looked > 0.25f)) {
            // Everything that could stand in front of the words, as the eye has it.
            var n = 0
            fun thing(p: V, r: Float) {
                val v = p - scene.eye
                val away = v.dot(f)
                if (away < 0.12f || n >= 700) return
                val x = v.dot(right) / (away * broad) + scene.shift
                val y = v.dot(up) / (away * tall)
                val round = r / (away * tall)
                if (abs(x) < 1.1f + round && abs(y) < 1.1f + round) { things[n * 3] = x; things[n * 3 + 1] = y; things[n * 3 + 2] = round; n++ }
            }
            for (p in pieces) {
                for (q in p.rough) thing(q, 0.14f)
                for (t in p.piece.tiles) thing(p.place(t.at + V(0f, 0f, if (t.word != null) -0.12f else 0f)), if (t.word != null) 0.20f else 0.17f)
            }
            thing(scene.ball, 0.10f)
            val wide = size * show.across
            val high = size * show.down * WallSpot.TALL
            hidden = WallSpot.hidden(things, n, wide, high)
            // A new line goes where it is best off; one that is being read moves only if that gains it much.
            spot = WallSpot.choose(hidden, spot, if (line !== lineNow) 0.08f else 0.35f)
            looked = 0f
        }
        if (line != null) { lineNow = line; scene.wallText = line.picture; scene.wallSung = line.sung(at) }
        val (wantX, wantY) = WallSpot.PLACES[spot.coerceAtLeast(0)]
        val x = spotX.to(wantX, dt)
        val y = spotY.to(wantY, dt)
        var offX = 0f
        var offY = 0f
        pin?.let { p ->
            val v = p - scene.eye
            val away = v.dot(f)
            if (away > 0.3f) {
                // It comes back to its place by and by.
                val back = exp(-dt / 0.5f)
                offX = ((v.dot(right) / (away * broad) + scene.shift - x) * back).coerceIn(-0.05f, 0.05f)
                offY = ((v.dot(up) / (away * tall) - y) * back).coerceIn(-0.04f, 0.04f)
            }
        }
        val d = f + right * ((x + offX - scene.shift) * broad) + up * ((y + offY) * tall)
        pin = scene.eye + d * 2.4f
        scene.wallX = x + offX
        scene.wallY = y + offY
        scene.wallSize = size
        // Turned a little to the way it is carried, as a wall seen aslant.
        scene.wallLean = -offX * 2.2f
        scene.wallFront = hiddenNow.to(hidden[spot.coerceAtLeast(0)], dt).let { ((it - 0.12f) / 0.30f).coerceIn(0f, 1f) }
        // Paint that shows on either of the colours the track goes by turns: one that is neither, and light.
        val c = lightOf(shades.paint())
        for (j in 0..2) scene.paint[j] = sqrt(c[j])
        val bright = 0.30f * scene.paint[0] + 0.59f * scene.paint[1] + 0.11f * scene.paint[2]
        val white = max(0.10f, (0.74f - bright) / (1 - bright).coerceAtLeast(0.05f))
        for (j in 0..2) scene.paint[j] += (1 - scene.paint[j]) * white
    }

    private val plucked = FloatArray(6)
    private val waves = FloatArray(6) { 30f }
    private val turns = FloatArray(6)

    /** Six strings, tuned as a guitar's. The note that is heard sounds the string it would be played on, stopped as short as it is high; the bass, the low two. */
    private fun strings(scene: Scene, dt: Float) {
        for (i in 0..5) plucked[i] *= exp(-dt / 0.38f)
        val tune = pulse.tune
        if (tune != null && tune.sure > 0.22f) {
            val i = OPEN.indexOfLast { it <= tune.midi }.coerceAtLeast(0)
            plucked[i] = max(plucked[i], (0.35f + 0.75f * tune.strength).coerceAtMost(1f))
            // Twice as many waves to an octave, as there are on a string stopped half way.
            waves[i] = 16f * 2f.pow((tune.midi - OPEN[0]) / 24f)
        } else if (!pulse.live && time - noteAt < dt * 1.5f) {
            val i = (lastBeat * 5 % 6).toInt()
            plucked[i] = 1f
            waves[i] = 16f * 2f.pow((OPEN[i] + 4 - OPEN[0]) / 24f)
        }
        pulse.band(0.03f)?.let { plucked[0] = max(plucked[0], 0.8f * it * it) }
        pulse.band(0.10f)?.let { plucked[1] = max(plucked[1], 0.7f * it * it) }
        for (i in 0..5) {
            turns[i] = (turns[i] + dt * (34f + 7f * i)) % (2 * PI).toFloat()
            scene.strings[i * 3] = plucked[i]; scene.strings[i * 3 + 1] = waves[i]; scene.strings[i * 3 + 2] = turns[i]
        }
    }

    private val lean = Follow(0.20f)
    private val pan = Follow(0.7f)

    private val lift = Follow(0.28f)

    /** Keeps the eye from being run into by track. */
    private fun clearOf(scene: Scene, s: Sample, pieces: List<Placed>, dt: Float) {
        var least = 1f
        for (p in pieces) for (q in p.rough) { val d = (q + V(0f, 0f, 0.02f) - scene.eye).length; if (d < least) least = d }
        // Up and over whatever is in the way, well before it is reached. The track right behind the marble does not count for the drone, which rides over it.
        val want = if (shot == Shot.Drone && !s.flying) 0.17f else 0.46f
        scene.eye += V(0f, 0f, 1f) * lift.to(max(0f, want - least) * 1.5f, dt)
    }

    /**
     * Lets the eye move to the music, on top of where the shot has it: the least push on the kick, a lean to one side and the other from beat to beat, a slow
     * pan that turns round every two bars, and a drawing near as the big moment comes. Hardly at all in a quiet part, or where there are words to read.
     */
    private fun dance(scene: Scene, s: Sample, pieces: List<Placed>, energy: Float, part: Part, dt: Float) {
        val at = pieces.firstOrNull { it.zone + it.piece.zones > s.zone }
        val words = at != null && at.piece.tiles.any { it.word != null }
        val much = (when (part) { Part.Quiet -> 0.25f; Part.Normal -> 0.75f; Part.Chorus -> 1.15f }) * (0.6f + 0.6f * character.groove) * (if (words) 0.3f else 1f)
        val since = (hand.beat - Math.floor(hand.beat)).toFloat() * hand.period.toFloat()
        val kick = exp(-since / 0.13f)
        val beat = Math.floor(hand.beat).toLong()
        val side = lean.to(if (beat % 2 == 0L) 1f else -1f, dt)
        val turn = pan.to(sin(hand.beat.toFloat() * PI.toFloat() / 4), dt)
        val view = scene.look - scene.eye
        val right = view.cross(scene.up).unit()
        scene.eye += right * (much * (0.016f * side + 0.09f * turn)) + view * (much * 0.010f * kick * (0.6f + 0.6f * energy))
        scene.up = (scene.up + right * (much * 0.020f * side)).unit()
        val now = position()
        val next = if (now >= 0) director.moments.firstOrNull { it.at > now } else null
        val past = if (now >= 0) director.moments.lastOrNull { it.at <= now } else null
        val ms = hand.period.toFloat() * 1000
        // Closing in over the last bar before the big moment, and flung wide open on it.
        val close = next?.let { (1 - (it.at - now) / ms / 4).coerceIn(0f, 1f) } ?: 0f
        val open = past?.let { exp(-(now - it.at) / ms / 1.2f) } ?: 0f
        // It is the eye that travels; the lens itself hardly changes.
        scene.eye += view * (0.16f * close * close * (3 - 2 * close) - 0.10f * open)
        scene.wide *= 1 + 0.05f * open
    }

    private val sweep = FloatArray(Scene.BEAMS)

    /** The lights of the room: beams that stand round the run in two colours, side against side, swinging over on the beat and flaring on the kick. */
    private fun stage(scene: Scene, energy: Float, part: Part, dt: Float) {
        val since = (hand.beat - Math.floor(hand.beat)).toFloat()
        val kick = exp(-since * hand.period.toFloat() / 0.18f)
        // How far off the next big moment is, and how long ago the last one was, in beats. Before it the beams draw together and quicken; for the last beat
        // the room goes dark; and then everything opens at once, the colours having changed sides.
        val now = position()
        val ms = hand.period.toFloat() * 1000
        val moments = if (now >= 0) director.moments else emptyList()
        val ahead = moments.firstOrNull { it.at > now }?.let { (it.at - now) / ms } ?: 99f
        val past = moments.lastOrNull { it.at <= now }?.let { (now - it.at) / ms } ?: 99f
        val build = if (ahead < 8f) 1 - ahead / 8f else 0f
        val dark = if (ahead < 1f) 0.08f else 1f
        val burst = exp(-past / 1.6f)
        val swap = moments.count { it.at <= now }
        val bar = Math.floor(hand.beat / 4).toLong()
        val lively = when (part) { Part.Quiet -> 0.25f; Part.Normal -> 0.7f; Part.Chorus -> 1.25f }
        val two = arrayOf(shades.side(0), shades.side(1)).map { t -> lights.getOrPut(t) { lightOf(t) } }
        for (i in 0 until Scene.BEAMS) {
            val half = if (i % 2 == 0) 1f else -1f
            // Where each leans to changes with the bar; it swings over in the first beat and stands.
            val open = half * 0.55f * sin(bar * 1.7f + i * 2.1f + (if (part == Part.Chorus) hand.beat.toFloat() * 0.8f else 0f))
            val to = open * (1 - build) + 0.12f * build * sin(hand.beat.toFloat() * PI.toFloat() * (1 + (3 * build).toInt()) + i) + half * 0.5f * burst
            sweep[i] += (to - sweep[i]) * (1 - exp(-dt / 0.14f))
            val a = heading + half * (0.55f + 0.42f * (i / 2)) + 0.2f
            scene.beams[i * 4] = scene.middle.x + 2.3f * cos(a)
            scene.beams[i * 4 + 1] = scene.middle.y + 2.3f * sin(a)
            scene.beams[i * 4 + 2] = sweep[i] * -sin(a)
            scene.beams[i * 4 + 3] = sweep[i] * cos(a)
            val c = two[(i + swap) % 2]
            val on = if ((bar + i / 2) % 3 == 0L && part != Part.Chorus) 0.35f else 1f
            val much = dark * (lively * on * (0.25f + 0.95f * kick * (0.5f + 0.5f * energy)) + 0.5f * build * kick + 1.8f * burst)
            for (j in 0..2) scene.beamLight[i * 3 + j] = c[j] * much
        }
        val c = two[(Math.floor(hand.beat).toLong() % 2).toInt()]
        for (j in 0..2) scene.ring[j] = c[j] * dark * (lively * (0.05f + 0.55f * kick) + 0.5f * build * kick + 1.2f * burst)
    }

    private class Spark(val at: V, val go: V, val colour: FloatArray, val born: Float, val life: Float, val size: Float)
    private val flying = ArrayDeque<Spark>()
    private val chance = java.util.Random(7)
    private var sparked = -1
    private var trailFrom: V? = null

    /** What flies off a block as it is struck, and the light the marble leaves in the air behind it. */
    private fun sparks(scene: Scene, ball: V, s: Sample, dt: Float) {
        val zone = s.zone.toInt()
        val k = zone % Scene.RING
        val c = if (litZone[k] == zone && scene.zones[k * 4 + 3] > 0.5f) floatArrayOf(scene.zones[k * 4], scene.zones[k * 4 + 1], scene.zones[k * 4 + 2]).also { v -> val m = max(v[0], max(v[1], v[2])).coerceAtLeast(0.01f); for (i in 0..2) v[i] = v[i] / m } else floatArrayOf(1f, 1f, 1f)
        if (zone != sparked) {
            sparked = zone
            val n = if (s.flying) 16 else 7
            repeat(n) {
                val go = V(chance.nextGaussian().toFloat(), chance.nextGaussian().toFloat(), abs(chance.nextGaussian().toFloat()) + 0.6f) * 0.45f + s.tangent * (0.25f * s.speed)
                flying.addLast(Spark(ball + V(0f, 0f, -0.05f), go, c, time, 0.18f + 0.30f * chance.nextFloat(), 0.0035f + 0.0035f * chance.nextFloat()))
            }
        }
        // Laid close enough to be one line of light.
        val from = trailFrom ?: ball
        val steps = ((ball - from).length / 0.007f).toInt().coerceIn(1, 9)
        for (i in 1..steps) flying.addLast(Spark(mix(from, ball, i.toFloat() / steps), V(0f, 0f, 0f), c, time - dt * (1 - i.toFloat() / steps), 0.30f, 0.034f))
        trailFrom = ball
        while (flying.size > Scene.SPARKS || flying.isNotEmpty() && time - flying.first().born > 1f) flying.removeFirst()
        var n = 0
        for (f in flying) {
            val age = time - f.born
            if (age > f.life) continue
            val still = f.go.x == 0f && f.go.y == 0f
            val left = 1 - age / f.life
            val p = if (still) f.at else f.at + f.go * age + V(0f, 0f, -1.6f * age * age)
            val o = n * 7
            scene.sparks[o] = p.x; scene.sparks[o + 1] = p.y; scene.sparks[o + 2] = p.z
            val much = left * left * (if (still) (if (riding) 0f else 0.16f) else 1f)
            for (j in 0..2) scene.sparks[o + 3 + j] = (if (still) f.colour[j] else 0.35f + 0.65f * f.colour[j]) * much
            scene.sparks[o + 6] = if (still) f.size * (0.4f + 0.6f * left) else f.size
            n++
        }
        scene.sparkCount = n
    }

    private fun colour(bar: Int): FloatArray { val t = shades.bar(bar); return lights.getOrPut(t) { lightOf(t) } }

    private val bright = FloatArray(256)
    private val where = arrayOfNulls<V>(256)
    private val which = IntArray(256)

    /** The far rail, four places to a block: how high it is to stand there, and when the marble came by. */
    private val railTo = FloatArray(Scene.RING * Scene.RAIL)
    private val railAt = FloatArray(Scene.RING * Scene.RAIL) { -9f }
    private val railFor = IntArray(Scene.RING * Scene.RAIL) { -1 }
    private var railed = -1
    private var loud = 0.5f

    /**
     * The rail on the far side is the song written down: low ahead of the marble, and where it has passed as high as the note that sounded and the sound was
     * full. It dips at the ends of a piece, where a phrase does.
     */
    private fun rail(scene: Scene, s: Sample, pieces: List<Placed>, dt: Float) {
        loud += ((if (pulse.live) pulse.energy() / 1.6f else 0.45f + 0.35f * sin(hand.beat.toFloat() * 2.3f) * sin(hand.beat.toFloat() * 0.9f)) - loud) * (1 - exp(-dt / 0.05f))
        val tune = pulse.tune?.takeIf { it.sure > 0.2f }
        val pitch = tune?.let { ((it.midi - 50) / 30f).coerceIn(0f, 1f) } ?: (0.5f + 0.5f * sin(hand.beat.toFloat() * 1.7f))
        val now = (s.zone * Scene.RAIL).toInt()
        if (railed < 0 || now < railed) railed = now
        while (railed <= now) {
            val k = railed % railTo.size
            // Half of it is what was there before, so that it swells and sinks rather than jags.
            val high = 0.010f + 0.135f * (0.55f * pitch + 0.45f * loud.coerceIn(0f, 1f)) * (0.35f + 0.65f * loud.coerceIn(0f, 1f))
            railTo[k] = 0.3f * high + 0.7f * railTo[(railed - 1).mod(railTo.size)]
            railAt[k] = time
            railFor[k] = railed
            railed++
        }
        for (p in pieces) {
            val first = p.zone * Scene.RAIL
            val last = (p.zone + p.piece.zones) * Scene.RAIL - 1
            for (i in first..last) {
                val k = i % railTo.size
                val edge = min(i - first, last - i)
                scene.rail[k] = if (edge == 0 || railFor[k] != i) 0f else {
                    val age = (time - railAt[k]).coerceAtLeast(0f)
                    // It rises once the marble is by, and stays.
                    val up = (1 - exp(-max(0f, age - 0.05f) / 0.16f))
                    railTo[k] * up * (edge / 5f).coerceAtMost(1f).let { it * it * (3 - 2 * it) }
                }
            }
        }
    }

    /**
     * A block waits in a dark glow, about a tenth of what it has in it, until the marble runs over it. Then it is a lamp, in the colour of the note it was
     * struck with, and stays lit; the strongest of them light the room.
     */
    private fun light(scene: Scene, s: Sample, pieces: List<Placed>, energy: Float, part: Part, dt: Float) {
        val reached = (s.zone + 0.02f).toInt()
        if (lastZone < 0) lastZone = reached
        val tune = pulse.tune?.takeIf { it.sure > 0.25f }
        while (lastZone <= reached) {
            val k = lastZone % Scene.RING
            litAt[k] = time; litZone[k] = lastZone
            litNote[k] = tune?.let { ((it.midi - 50) / 30f).coerceIn(0f, 1f) } ?: -1f
            litLoud[k] = tune?.strength ?: 0.6f
            lastZone++
        }
        val since = (hand.beat - Math.floor(hand.beat)).toFloat() * hand.period.toFloat()
        val kick = exp(-since / 0.15f)
        val z = scene.zones
        if (lights.size > 400) lights.clear()
        val strong = if (claps[0] > claps[1]) 1 else 0
        var found = 0
        for (p in pieces) {
            for (i in 0 until p.piece.zones) {
                val zone = p.zone + i
                val k = zone % Scene.RING
                val lit = zone < lastZone && litZone[k] == zone
                // One colour to a bar of the song, the palette's in their order, so that blocks that sound together look together.
                val c = colour(Math.floor(((p.on.getOrElse(i) { 0f } + 0.01f - strong) / 4).toDouble()).toInt())
                // Waiting for the marble it glows darkly, at about a tenth.
                if (!lit) { for (j in 0..2) z[k * 4 + j] = c[j] * IDLE; z[k * 4 + 3] = 0f; continue }
                val age = time - litAt[k]
                val off = zone + 0.5f - s.zone
                var level = 1f + 0.9f * litLoud[k] * exp(-age / 0.30f)
                level *= 1 + (0.35f * kick + 0.6f * flash) * exp(-abs(off) / 2f)
                // In a chorus waves of light run back through what has been played.
                if (part == Part.Chorus) level += 0.5f * max(0f, sin(2 * PI.toFloat() * (zone / 9f + (hand.beat / 2).toFloat() % 1f))).pow(5) * (0.4f + 0.6f * energy)
                val white = if (abs(off) < 1.2f) 0.35f * flash else 0f
                level *= min(1f, age / 0.04f + 0.4f)
                z[k * 4] = c[0] * level + white
                z[k * 4 + 1] = c[1] * level + white
                z[k * 4 + 2] = c[2] * level + white
                // More than 1 is how far down a key is.
                z[k * 4 + 3] = 1f + (if (age < 0.05f) age / 0.05f else exp(-(age - 0.05f) / 0.13f))
                if (found < bright.size) {
                    val at = p.place(p.piece.centres[i])
                    val d = at - s.at
                    bright[found] = (level + white) / (1 + 0.7f * d.dot(d))
                    where[found] = at
                    which[found] = k
                    found++
                }
            }
        }
        // The strongest as lamps. Each counts by how much it is stronger than the first that is left out, so that none comes or goes with a jump.
        val n = min(found, Scene.LAMPS + 1)
        for (i in 0 until n) {
            var m = i
            for (j in i + 1 until found) if (bright[j] > bright[m]) m = j
            val b = bright[i]; bright[i] = bright[m]; bright[m] = b
            val w = where[i]; where[i] = where[m]; where[m] = w
            val q = which[i]; which[i] = which[m]; which[m] = q
        }
        val least = if (found > Scene.LAMPS) bright[Scene.LAMPS] else 0f
        for (i in 0 until Scene.LAMPS) {
            val w = where[i]?.takeIf { i < n }
            val much = if (w == null) 0f else 1 - least / bright[i].coerceAtLeast(1e-4f)
            for (j in 0..2) {
                scene.glows[i * 3 + j] = if (w == null) 0f else z[which[i] * 4 + j] * much
                scene.lamps[i * 3 + j] = if (w == null) 0f else if (j == 0) w.x else if (j == 1) w.y else w.z
            }
        }
    }

    companion object {
        /** How many pieces from the marble on are never taken up again. */
        const val KEPT = 4

        /** How many beats of track lie ready ahead. */
        const val AHEAD = 16.0
        const val IDLE = 0.07f

        /** E A D G B E, as notes. */
        val OPEN = intArrayOf(40, 45, 50, 55, 59, 64)
        val GRAND = setOf("spiral270", "downturn180", "hairpin180", "jump_transfer", "steep_descent", "wide_banked90", "leap", "tiles", "loop")
    }
}

/** Asks for four samples a pixel, which a television's chip smooths edges with almost for free; takes what there is. */
private object Config : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        for (samples in intArrayOf(4, 2, 0)) {
            val want = intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, 0x40, EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0, EGL10.EGL_SAMPLES, samples, EGL10.EGL_NONE,
            )
            val count = IntArray(1)
            val found = arrayOfNulls<EGLConfig>(1)
            if (egl.eglChooseConfig(display, want, found, 1, count) && count[0] > 0) return found[0]!!
        }
        error("no way to draw")
    }
}

private class LumenSurface(context: Context) : GLSurfaceView(context) {
    var show: Show? = null

    private companion object {
        /** How many lines this TV has been found to manage. */
        var lines = 720
    }

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(Config)
        // Most of the picture is soft light. The TV's own scaler stretches it over the panel for nothing; the words over it are
        // drawn apart from this, at full size.
        val set = android.provider.Settings.Global.getInt(context.contentResolver, "hearth_lumen_lines", 0)
        if (set > 0) lines = set
        holder.setFixedSize(lines * 16 / 9, lines)
        preserveEGLContextOnPause = true
        setRenderer(LumenRenderer(context.assets, { mean ->
            // Too slow for this chip: draw it smaller. It is not made larger again, for a picture that keeps changing its size is worse than a soft one.
            if (set == 0 && mean > 0.0345f && lines > 450) post { lines = max(450, lines * 8 / 9 / 2 * 2); holder.setFixedSize(lines * 16 / 9, lines) }
        }) { scene, dt -> show?.update(scene, dt) })
        isFocusable = false
    }
}

/** Draws words for the run's letters in a round, heavy display face, as outlines. */
private fun outlines(context: Context): (String) -> List<FloatArray> {
    val paint = android.graphics.Paint().apply {
        typeface = androidx.core.content.res.ResourcesCompat.getFont(context, tv.hearth.launcher.R.font.outfit)
        fontVariationSettings = "'wght' 900"
        textSize = 100f
        letterSpacing = 0.07f
    }
    val box = android.graphics.Rect().also { paint.getTextBounds("H", 0, 1, it) }
    val tall = box.height().toFloat()
    return { word ->
        val path = android.graphics.Path()
        synchronized(paint) { paint.getTextPath(word, 0, word.length, 0f, 0f, path) }
        // The strokes of a letter lie over one another in this kind of font; joined, they have one outline.
        path.op(android.graphics.Path(path), android.graphics.Path.Op.UNION)
        val measure = android.graphics.PathMeasure(path, true)
        val out = ArrayList<FloatArray>()
        val at = FloatArray(2)
        do {
            val long = measure.length
            if (long < 1f) continue
            // Walked in small steps, keeping a point wherever the line has turned by some degrees since the last: many round a curve, two to a straight.
            val step = 0.5f
            val n = max(8, (long / step).toInt())
            val way = FloatArray(2)
            val kept = ArrayList<FloatArray>()
            var last = floatArrayOf(9f, 9f)
            var before: FloatArray? = null
            for (i in 0 until n) {
                measure.getPosTan(long * i / n, at, way)
                val p = floatArrayOf(at[0] / tall, -at[1] / tall)
                if (last[0] * way[0] + last[1] * way[1] < 0.985f || last[0] > 2f) {
                    // At a corner the point before it belongs as well, or the corner is cut off.
                    if (before != null && last[0] * way[0] + last[1] * way[1] < 0.9f) kept.add(before)
                    kept.add(p)
                    last = way.copyOf()
                }
                before = p
            }
            if (kept.size >= 3) out.add(FloatArray(kept.size * 2) { kept[it / 2][it % 2] })
        } while (measure.nextContour())
        out
    }
}

/** LUMEN: a glass marble on a run of dark acrylic that lights up under it, laid for the song as it plays. */
@Composable
internal fun Lumen(
    art: Bitmap?, seed: Int, pulse: Pulse, calm: Boolean, beside: Boolean, playing: Boolean, modifier: Modifier = Modifier,
    lyrics: List<Lyric>? = null, seconds: Int = 0, position: () -> Long = { -1L },
) {
    val shades = remember(art) { art?.let { val s = sampleOf(it, 40); shadesOf(s).takeIf { c -> c !== Shades.Pearl } ?: tv.hearth.launcher.now.faintShadesOf(s) } ?: Shades.Pearl }
    val context = LocalContext.current
    val show = remember(seed, pulse) { Show(seed, pulse, File(context.filesDir, "lumen/$seed.score"), seconds) }
    DisposableEffect(show) {
        if (show.face == null) show.face = androidx.core.content.res.ResourcesCompat.getFont(context, tv.hearth.launcher.R.font.outfit)
        if (Letters.outline == null) Letters.outline = outlines(context.applicationContext)
        pulse.follow(true)
        pulse.hearNotes(true)
        onDispose { show.closed = true; pulse.hearNotes(false); pulse.follow(false) }
    }
    DisposableEffect(seed) { pulse.newSong(); onDispose { } }
    SideEffect { show.ofCover = shades; show.cover = art; show.playing = playing; show.calm = calm; show.beside = beside; show.lyrics = lyrics; show.position = position }
    AndroidView({ LumenSurface(it) }, modifier.fillMaxSize(), onRelease = { it.onPause() }, update = { it.show = show })
    // Track may pass behind the words; a soft shade keeps them easy to read.
    if (beside) {
        Box(modifier.fillMaxSize().drawBehind {
            drawRect(Brush.horizontalGradient(0f to Color(0xC0000000), 0.30f to Color(0x99000000), 0.46f to Color.Transparent))
        })
    }
}
