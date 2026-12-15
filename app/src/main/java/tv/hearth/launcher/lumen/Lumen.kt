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
    val c = Color.hsl(t.hue, if (t.saturation < 0.2f) 0.30f else max(t.saturation, 0.92f), if (t.saturation < 0.2f) 0.80f else 0.5f).convert(ColorSpaces.LinearSrgb)
    val most = max(c.red, max(c.green, c.blue)).coerceAtLeast(1e-3f)
    return floatArrayOf(c.red / most, c.green / most, c.blue / most)
}

/**
 * Directs the run for one song: keeps track laid ahead of the marble, shows the marble where the beat says it is, lights the
 * strips and moves the eye. Called on the drawing thread; new track is worked out on a thread of its own.
 */
internal class Show(seed: Int, private val pulse: Pulse, private val file: File? = null, seconds: Int = 0) {
    private val run = Run(seed)

    /** What is written down of the song this time, and what was the last time. */
    private val score = if (seconds > 0) Score(seconds) else null
    @Volatile private var known: Score? = null
    @Volatile private var moments: List<Moment> = emptyList()
    @Volatile var lyrics: List<Lyric>? = null
        set(value) { if (field !== value) { field = value; plan() } }

    /** Where the song is, in milliseconds, or negative. */
    @Volatile var position: () -> Long = { -1L }

    private fun plan() {
        val said = lyrics?.let(Shape::of).orEmpty()
        val heard = known?.takeIf { it.known > 0.6f }?.moments().orEmpty()
        moments = (said + heard.filter { h -> said.none { abs(it.at - h.at) < 9_000 } }).sortedBy { it.at }
        if (Log.isLoggable("HearthSync", Log.DEBUG)) Log.d("HearthSync", "lumen plan: said ${said.map { it.at / 1000 }} heard ${heard.map { it.at / 1000 }} known ${known?.known}")
    }
    private val hand = BeatHand()
    @Volatile var shades: Shades = Shades.Pearl
    @Volatile var playing = true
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
            if (ahead < beat + AHEAD) run.lay(ask) else Thread.sleep(15)
        }
        // Kept if it is better than what there was.
        if (file != null && score != null && score.known > max(0.6f, (known?.known ?: 0f) - 0.02f)) score.save(file)
    }, "track").apply { priority = Thread.NORM_PRIORITY - 1; isDaemon = true; start() }

    private var time = 0f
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
    private val far = Follow(0.8f)
    private val height = Follow(0.40f)
    private val aside = Follow(0.7f)
    private val floor = Follow(2.2f)
    private val shift = Follow(0.6f)
    private var sideNow = 1f
    private var sideSince = 0f
    private var piece = -1
    private val lights = HashMap<Tone, FloatArray>()

    fun update(scene: Scene, dt: Float) {
        val now = SystemClock.uptimeMillis() / 1000.0
        val grid = pulse.grid
        val feel = pulse.feel
        // Wait for the first stretch of track.
        val ready = synchronized(run.lock) { run.placed.size > 4 && run.placed.last().beat > hand.beat + 3 }
        if (playing && ready) hand.step(now, dt.toDouble(), grid, 60.0 / (82 + 40 * pulse.energy()))
        beat = hand.beat
        val at = position()
        val ms = hand.period * 1000
        val cues = Director(moments, known).cues(hand.beat, at, ms)
        // Close to a moment that is known to be big, the run builds for it whatever is sounding now.
        ask = Run.Ask(feel.energy, feel.part == Part.Quiet, feel.part == Part.Chorus, hand.period.toFloat(), cues, guess(hand.beat, at, ms))
        val tune = pulse.tune
        if (playing && at >= 0) score?.write(at, tune?.takeIf { it.sure > 0.35f }?.midi, tune?.strength ?: 0f, pulse.fullness)
        if (!ready) return
        time += dt
        val was = clock
        val s: Sample
        val ahead: Sample
        val behind: Sample
        val pieces: List<Placed>
        synchronized(run.lock) {
            clock = max(was, run.clock(hand.beat))
            s = run.at(clock)
            ahead = run.at(clock + 0.20)
            behind = run.at(clock - 0.10)
            pieces = run.placed.subList(max(0, s.piece - 10), min(run.placed.size, s.piece + 15)).toList()
            run.keep = min(run.placed.size, s.piece + 8)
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
        eye(scene, s, ahead, behind, pieces, feel.part, dt)
        light(scene, s, pieces, feel.energy, feel.part)
        scene.ball = s.at
        scene.ballTangent = s.tangent
        scene.ballLeft = s.left
        scene.ballZone = s.zone
        scene.pieces = pieces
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
        // Unwrapped, so that it never swings the long way round.
        while (a - heading > PI) a -= (2 * PI).toFloat()
        while (a - heading < -PI) a += (2 * PI).toFloat()
        heading = a
        val h = headTo.to(a, dt)
        val at = pieces.firstOrNull { it.zone + it.piece.zones > s.zone } ?: pieces.last()
        val next = pieces.getOrNull(pieces.indexOf(at) + 1) ?: at
        val show = at.piece.name in GRAND || next.piece.name in GRAND
        val k = far.to((if (at.piece.name == "leap" || next.piece.name == "leap") 1.8f else if (show) 1.45f else 1f) * (if (part == Part.Chorus) 1.15f else if (part == Part.Quiet) 0.94f else 1f), dt)
        val z = height.to(s.at.z, dt)
        val profile = aside.to(if (at.piece.name == "tiles" || next.piece.name == "tiles") 1f else if (at.piece.name == "ride") 0.6f else 0f, dt)
        fun from(side: Float, k: Float): V {
            val c = cos(h)
            val n = sin(h)
            // Rows of tiles are seen from the side, so that every strike shows.
            val back = 0.34f * k * (1 - 0.8f * profile)
            val off = 0.70f * k * side
            return V(s.at.x - c * back + n * off, s.at.y - n * back - c * off, z + 0.17f + 0.22f * (k - 0.9f))
        }
        sideSince += dt
        if (sideSince > 2.5f) {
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
        val e = from(side.to(sideNow, dt), k)
        val c = cos(h)
        val n = sin(h)
        scene.eye = e
        scene.look = V(s.at.x + c * 0.10f, s.at.y + n * 0.10f, z + 0.030f)
        scene.wide = 0.315f + 0.05f * (k - 1)
        scene.shift = shift.to(if (beside) 0.30f else 0.08f, dt)
        var low = Float.MAX_VALUE
        for (p in pieces) low = min(low, p.low)
        val rest = floor.to(low - 0.16f - s.at.z, dt)
        scene.floor = s.at.z + min(rest, low - 0.05f - s.at.z)
        matrix(scene.turn)
    }

    /** Ahead of the marble the strips only just glow; each lights as the marble comes to it, and what has been played stays lit a while. */
    private fun light(scene: Scene, s: Sample, pieces: List<Placed>, energy: Float, part: Part) {
        val reached = (s.zone + 0.35f).toInt()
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
        val lively = when (part) { Part.Quiet -> 0f; Part.Normal -> 0.5f; Part.Chorus -> 1f }
        val z = scene.zones
        if (lights.size > 400) lights.clear()
        var inPhrase = 0
        var phrase = -1
        for (p in pieces) {
            if (p.phrase != phrase) { phrase = p.phrase; inPhrase = 0 }
            for (i in 0 until p.piece.zones) {
                val zone = p.zone + i
                val off = zone + 0.5f - s.zone
                val k = zone % Scene.RING
                val lit = zone < lastZone && litZone[k] == zone
                // What has been played keeps the colour of its note: the deep ones in the cover's deepest shades, the high in its brightest.
                val told = if (lit) litNote[k] else p.piece.notes.getOrNull(i)?.let { ((it - 50) / 30f).coerceIn(0f, 1f) } ?: -1f
                val place = if (told >= 0) told else ((inPhrase + i.toFloat() / p.piece.zones) / 4).coerceAtMost(1f)
                val tone = shades.tone(if (told >= 0) phrase and 1 else phrase, (place * 24).toInt() / 24f, lively)
                val c = lights.getOrPut(tone) { lightOf(tone) }
                val tile = p.piece.tiles.isNotEmpty() && i >= p.piece.spans[0].zones && i < p.piece.spans[0].zones + p.piece.tiles.size
                var level = if (lit) {
                    val age = time - litAt[k]
                    val voice = pulse.band(((zone * 0.618f) % 1f) * 0.8f)
                    (0.8f * exp(-age / 0.40f) + 0.75f * exp(-age / 5f) + 0.30f) * (if (voice != null) 0.65f + 0.8f * voice else 1f)
                } else {
                    0.15f + 0.35f * exp(-max(off, 0f) / 1.3f)
                }
                // A tile waits half lit, so that the eye goes on ahead to it, and rings out when it is struck, as loud as its note.
                if (tile) level = if (lit) 0.25f + (1.3f + 1.3f * litLoud[k]) * exp(-(time - litAt[k]) / 0.55f) else 0.34f
                level *= 1 + 0.7f * kick * exp(-abs(off) / 3.5f)
                // In a chorus waves of light run on ahead of the marble.
                if (part == Part.Chorus) level += 0.55f * max(0f, sin(2 * PI.toFloat() * (zone / 9f - (hand.beat / 2).toFloat() % 1f))).pow(5) * (0.4f + 0.6f * energy)
                level *= 1.6f
                z[k * 4] = c[0] * level
                z[k * 4 + 1] = c[1] * level
                z[k * 4 + 2] = c[2] * level
                z[k * 4 + 3] = 1f
            }
            inPhrase++
        }
    }

    private companion object {
        /** How many beats of track lie ready ahead. */
        const val AHEAD = 18.0
        val GRAND = setOf("spiral270", "downturn180", "hairpin180", "jump_transfer", "steep_descent", "wide_banked90", "leap", "tiles", "ride")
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

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(Config)
        // Most of the picture is soft light. The TV's own scaler stretches it over the panel for nothing; the words over it are
        // drawn apart from this, at full size.
        val lines = android.provider.Settings.Global.getInt(context.contentResolver, "hearth_lumen_lines", 720)
        holder.setFixedSize(lines * 16 / 9, lines)
        preserveEGLContextOnPause = true
        setRenderer(LumenRenderer(context.assets) { scene, dt -> show?.update(scene, dt) })
        isFocusable = false
    }
}

/** LUMEN: a glass marble on a run of clear acrylic lit from inside, laid for the song as it plays. */
@Composable
internal fun Lumen(
    art: Bitmap?, seed: Int, pulse: Pulse, calm: Boolean, beside: Boolean, playing: Boolean, modifier: Modifier = Modifier,
    lyrics: List<Lyric>? = null, seconds: Int = 0, position: () -> Long = { -1L },
) {
    val shades = remember(art) { art?.let { shadesOf(sampleOf(it, 40)) } ?: Shades.Pearl }
    val context = LocalContext.current
    val show = remember(seed, pulse) { Show(seed, pulse, File(context.filesDir, "lumen/$seed.score"), seconds) }
    DisposableEffect(show) {
        pulse.follow(true)
        pulse.hearNotes(true)
        onDispose { show.closed = true; pulse.hearNotes(false); pulse.follow(false) }
    }
    DisposableEffect(seed) { pulse.newSong(); onDispose { } }
    SideEffect { show.shades = shades; show.playing = playing; show.calm = calm; show.beside = beside; show.lyrics = lyrics; show.position = position }
    AndroidView({ LumenSurface(it) }, modifier.fillMaxSize(), onRelease = { it.onPause() }, update = { it.show = show })
    // Track may pass behind the words; a soft shade keeps them easy to read.
    if (beside) {
        Box(modifier.fillMaxSize().drawBehind {
            drawRect(Brush.horizontalGradient(0f to Color(0xC0000000), 0.30f to Color(0x99000000), 0.46f to Color.Transparent))
        })
    }
}
