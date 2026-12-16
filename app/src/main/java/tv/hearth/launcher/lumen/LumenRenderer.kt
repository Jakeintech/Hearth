package tv.hearth.launcher.lumen

import android.content.res.AssetManager
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** Everything one frame is drawn from. Places are in the world; the renderer moves them to where the eye is the origin. */
internal class Scene {
    var eye = V(0f, 0f, 0f)
    var look = V(1f, 0f, 0f)
    var up = V(0f, 0f, 1f)

    /** The line of the song that is on the wall, how much of it has been sung, how plainly it shows, where it is, and its paint. */
    var wallText: android.graphics.Bitmap? = null
    var wallSung = 0f
    var wallMuch = 0f
    var wallX = 0f
    var wallY = 0f

    /** Half the width of its picture on the screen, how it is turned, and how much it has to come forward to be read. */
    var wallSize = 0.5f
    var wallLean = 0f
    var wallFront = 0f

    /** How it is written, and, where it lies on the floor, its four corners there: near left, near right, far left, far right. */
    var wallType = WallType.Spray
    var wallWord = 0.2f
    var wallLies = false
    val wallCorners = Array(4) { V(0f, 0f, 0f) }

    /** Two lines of the song on the front of the track: their pictures, how far each block is from where each begins, how long they are and how much has been sung. */
    val lines = arrayOfNulls<android.graphics.Bitmap>(2)
    val long = FloatArray(RING * 2) { -9f }
    val lineSpans = floatArrayOf(1f, 1f, 0f, 0f)
    var lined = 0f
    val paint = FloatArray(3)

    /** The six strings: swing, waves and turn of each. */
    val strings = FloatArray(18)

    /** The first four colours of the song, for the towers. */
    val palette = FloatArray(12)

    /** Half the height of the view over its distance, and how far the middle of the picture is moved right (1 is the edge). */
    var wide = 0.32f
    var shift = 0f
    var floor = -1f
    var pieces: List<Placed> = emptyList()
    var ball = V(0f, 0f, 0f)
    var ballTangent = V(1f, 0f, 0f)
    var ballLeft = V(0f, 1f, 0f)
    var ballZone = 0f
    /** The marble's turn, as a matrix from the world to the marble, by columns. */
    val turn = FloatArray(9)
    /** Linear light of each zone, as RGBA, for the [RING] zones the run is passing through. */
    val zones = FloatArray(RING * 4)
    var dim = 0f

    /** How high the far rail stands over the near one, [RAIL] places to a zone. */
    val rail = FloatArray(RING * RAIL)

    /** The song's cover, to go round the marble. */
    @Volatile var cover: android.graphics.Bitmap? = null

    /** The strongest lit blocks: where they are in the world, and their linear light. */
    val lamps = FloatArray(LAMPS * 3)
    val glows = FloatArray(LAMPS * 3)

    /** The middle of the room. Its wall is plain, so that nobody sees it keep up with the run. */
    var middle = V(0f, 0f, 0f)

    companion object { const val RING = 512; const val RAIL = 4; const val LAMPS = 6 }
}

/**
 * Draws the run with OpenGL ES 3, in passes sized for a television's chip: the room in the light of the lit blocks, small; those blocks,
 * small, for the glow round them; then the picture, full size and smoothed by the hardware.
 */
internal class LumenRenderer(private val assets: AssetManager, private val pace: (Float) -> Unit = {}, private val update: (Scene, Float) -> Unit) : GLSurfaceView.Renderer {
    private class Mesh(val array: Int, val count: Int, val buffers: IntArray)
    private class Target(val frame: Int, val texture: Int, val w: Int, val h: Int)

    private val scene = Scene()
    private val meshes = HashMap<Piece, Mesh>()
    private var body = 0
    private var ball = 0
    private var room = 0
    private var copy = 0
    private var blur = 0
    private var bloom = 0
    private var rod = 0
    private var corners = 0
    private var rods = 0
    private var rodBuffer = 0
    private var zoneTexture = 0
    private var coverTexture = 0
    private var railTexture = 0
    private var longTexture = 0
    private var lineTexture = 0
    private val longData = floats(Scene.RING * 2)
    private val drawn = arrayOfNulls<android.graphics.Bitmap>(2)
    private val railData = floats(Scene.RING * Scene.RAIL)
    private var covered: android.graphics.Bitmap? = null
    private lateinit var behind: Target
    private lateinit var glareA: Target
    private lateinit var glareB: Target
    private var w = 1
    private var h = 1
    private var last = 0L
    private var paced = 0f
    private var pacedFrames = 0
    private var settled = 0
    private val zoneData = floats(Scene.RING * 4)
    private val rodData = floats(40 * 6 * 9)
    private val places = HashMap<String, Int>()

    private fun floats(n: Int): FloatBuffer = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    /** Set when a chip will not take the shaders. This is the home screen: it goes without the picture rather than come down with it. */
    private var broken = false

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        broken = runCatching { create() }.onFailure { android.util.Log.e("HearthLumen", "cannot draw", it) }.isFailure
    }

    private fun create() {
        meshes.clear()
        places.clear()
        body = program("body.vert", "body.frag")
        ball = program("marble.vert", "marble.frag")
        room = program("screen.vert", "room.frag")
        copy = program("screen.vert", "copy.frag")
        blur = program("screen.vert", "blur.frag")
        bloom = program("screen.vert", "bloom.frag")
        rod = program("rod.vert", "rod.frag")
        wall = program("wall.vert", "wall.frag")
        val ids = IntArray(2)
        glGenVertexArrays(1, ids, 0)
        corners = ids[0]
        glBindVertexArray(corners)
        glGenBuffers(1, ids, 0)
        glBindBuffer(GL_ARRAY_BUFFER, ids[0])
        glBufferData(GL_ARRAY_BUFFER, 32, floats(8).apply { put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)); flip() }, GL_STATIC_DRAW)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, 0)
        glGenVertexArrays(1, ids, 0)
        rods = ids[0]
        glBindVertexArray(rods)
        glGenBuffers(1, ids, 0)
        rodBuffer = ids[0]
        glBindBuffer(GL_ARRAY_BUFFER, rodBuffer)
        glBufferData(GL_ARRAY_BUFFER, rodData.capacity() * 4, null, GL_DYNAMIC_DRAW)
        var at = 0
        for ((i, n) in intArrayOf(3, 3, 2, 1).withIndex()) { glEnableVertexAttribArray(i); glVertexAttribPointer(i, n, GL_FLOAT, false, 36, at * 4); at += n }
        glBindVertexArray(0)
        glGenTextures(1, ids, 0)
        zoneTexture = ids[0]
        glBindTexture(GL_TEXTURE_2D, zoneTexture)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, Scene.RING, 1, 0, GL_RGBA, GL_FLOAT, null)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        glGenVertexArrays(1, ids, 0)
        wallArray = ids[0]
        walled = null
        covered = null
        glGenTextures(1, ids, 0)
        wallTexture = ids[0]
        glBindTexture(GL_TEXTURE_2D, wallTexture)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        glGenTextures(1, ids, 0)
        railTexture = ids[0]
        glBindTexture(GL_TEXTURE_2D, railTexture)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_R16F, Scene.RING * Scene.RAIL, 1, 0, GL_RED, GL_FLOAT, null)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        glGenTextures(1, ids, 0)
        coverTexture = ids[0]
        covered = null
        glGenTextures(2, ids, 0)
        longTexture = ids[0]
        lineTexture = ids[1]
        glBindTexture(GL_TEXTURE_2D, longTexture)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RG16F, Scene.RING, 1, 0, GL_RG, GL_FLOAT, null)
        for (k in intArrayOf(GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER)) glTexParameteri(GL_TEXTURE_2D, k, GL_NEAREST)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT)
        glBindTexture(GL_TEXTURE_2D, lineTexture)
        glTexStorage2D(GL_TEXTURE_2D, 6, GL_RGBA8, TrackText.WIDE, 2 * TrackText.HIGH)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        drawn.fill(null)
        // Made now rather than as each first comes into view, which would be a missed frame.
        for (n in Kit.names) { mesh(Kit.piece(n)); if (Kit.piece(n).bends) mesh(Kit.piece(n, true)) }
        last = 0L
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        w = width
        h = height
        settled = 0
        if (this::behind.isInitialized) for (t in listOf(behind, glareA, glareB)) { glDeleteFramebuffers(1, intArrayOf(t.frame), 0); glDeleteTextures(1, intArrayOf(t.texture), 0) }
        behind = target(width / 4, height / 4)
        glareA = target(width / 6, height / 6)
        glareB = target(width / 6, height / 6)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (broken) { glClearColor(0f, 0f, 0f, 1f); glClear(GL_COLOR_BUFFER_BIT); return }
        val now = System.nanoTime()
        val dt = if (last == 0L) 1f / 60 else ((now - last) / 1e9f).coerceIn(0f, 0.1f)
        last = now
        // Every couple of seconds, how long a frame has been taking.
        paced += dt
        if (++pacedFrames >= 50) { if (settled++ > 0) pace(paced / pacedFrames); paced = 0f; pacedFrames = 0 }
        val s = scene
        update(s, dt)
        made = 0
        tidy()
        glBindTexture(GL_TEXTURE_2D, zoneTexture)
        zoneData.clear()
        zoneData.put(s.zones).flip()
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, Scene.RING, 1, GL_RGBA, GL_FLOAT, zoneData)
        glBindTexture(GL_TEXTURE_2D, railTexture)
        railData.clear()
        railData.put(s.rail).flip()
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, Scene.RING * Scene.RAIL, 1, GL_RED, GL_FLOAT, railData)

        if (s.lined > 0.01f) {
            glBindTexture(GL_TEXTURE_2D, longTexture)
            longData.clear()
            longData.put(s.long).flip()
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, Scene.RING, 1, GL_RG, GL_FLOAT, longData)
            glBindTexture(GL_TEXTURE_2D, lineTexture)
            for (i in 0..1) { val p = s.lines[i]; if (p != null && p !== drawn[i]) { drawn[i] = p; android.opengl.GLUtils.texSubImage2D(GL_TEXTURE_2D, 0, 0, i * TrackText.HIGH, p); glGenerateMipmap(GL_TEXTURE_2D) } }
        }

        val view = FloatArray(16)
        val see = FloatArray(16)
        val all = FloatArray(16)
        Matrix.setLookAtM(view, 0, 0f, 0f, 0f, s.look.x - s.eye.x, s.look.y - s.eye.y, s.look.z - s.eye.z, s.up.x, s.up.y, s.up.z)
        val near = 0.04f
        val up = near * s.wide
        val across = up * w / h
        Matrix.frustumM(see, 0, -across * (1 + s.shift), across * (1 - s.shift), -up, up, near, 40f)
        Matrix.multiplyMM(all, 0, see, 0, view, 0)
        val back = FloatArray(16)
        Matrix.invertM(back, 0, all, 0)
        for (i in 0 until Scene.LAMPS) {
            lamps[i * 3] = s.lamps[i * 3] - s.eye.x; lamps[i * 3 + 1] = s.lamps[i * 3 + 1] - s.eye.y; lamps[i * 3 + 2] = s.lamps[i * 3 + 2] - s.eye.z
        }

        glDisable(GL_SCISSOR_TEST)
        glDisable(GL_DEPTH_TEST)
        glDisable(GL_BLEND)
        glClearColor(0f, 0f, 0f, 1f)
        glBindFramebuffer(GL_FRAMEBUFFER, behind.frame)
        glViewport(0, 0, behind.w, behind.h)
        glClear(GL_COLOR_BUFFER_BIT)
        glUseProgram(room)
        glUniformMatrix4fv(place(room, "uBack"), 1, false, back, 0)
        val grid = 0.34f * 64
        glUniform3f(place(room, "uFoot"), s.eye.x.mod(grid), s.eye.y.mod(grid), s.eye.z - s.floor)
        glUniform2f(place(room, "uMiddle"), s.middle.x - s.eye.x, s.middle.y - s.eye.y)
        light(room)
        glBindVertexArray(corners)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)

        glBindFramebuffer(GL_FRAMEBUFFER, glareA.frame)
        glViewport(0, 0, glareA.w, glareA.h)
        glClear(GL_COLOR_BUFFER_BIT)
        acrylic(all, reach = 6f, LIT_ONES)
        glDisable(GL_BLEND)
        glUseProgram(blur)
        glBindVertexArray(corners)
        glUniform1i(place(blur, "uFrom"), 0)
        // Only what is bright, and close round it: a halo, not a fog.
        for ((i, wide) in floatArrayOf(0.9f).withIndex()) {
            glBindFramebuffer(GL_FRAMEBUFFER, glareB.frame)
            glBindTexture(GL_TEXTURE_2D, glareA.texture)
            glUniform1f(place(blur, "uKeep"), if (i == 0) 1f else 0f)
            glUniform2f(place(blur, "uStep"), wide / glareA.w, 0f)
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
            glBindFramebuffer(GL_FRAMEBUFFER, glareA.frame)
            glBindTexture(GL_TEXTURE_2D, glareB.texture)
            glUniform1f(place(blur, "uKeep"), 0f)
            glUniform2f(place(blur, "uStep"), 0f, wide / glareA.h)
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        }

        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        glViewport(0, 0, w, h)
        glDepthMask(true)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        glUseProgram(copy)
        glBindTexture(GL_TEXTURE_2D, behind.texture)
        glUniform1i(place(copy, "uFrom"), 0)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)

        words(all, front = false)
        glDisable(GL_BLEND)
        glEnable(GL_DEPTH_TEST)
        glBindTexture(GL_TEXTURE_2D, zoneTexture)
        // Nearest first, so that nothing hidden is worked out.
        acrylic(all, reach = 6.5f, SOLID)
        marble(all)
        glDisable(GL_BLEND)
        rods(all)
        glDepthMask(false)
        glEnable(GL_BLEND)

        glDisable(GL_DEPTH_TEST)
        words(all, front = true)
        glUseProgram(bloom)
        glBindTexture(GL_TEXTURE_2D, glareA.texture)
        glUniform1i(place(bloom, "uFrom"), 0)
        glUniform1f(place(bloom, "uMuch"), 0.26f * (1 - s.dim))
        glUniform1f(place(bloom, "uDim"), s.dim)
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        glBindVertexArray(corners)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        glDepthMask(true)
    }

    private val model = FloatArray(16)

    /** How many meshes were made this frame. Pieces made to measure get theirs as they come into range, a couple at a time. */
    private var made = 0

    /** Lets go of the meshes of made-to-measure pieces that have been passed. */
    private fun tidy() {
        if (meshes.size < 60) return
        val seen = scene.pieces.mapTo(HashSet()) { it.piece }
        val gone = meshes.keys.filter { it.custom && it !in seen }
        for (p in gone) meshes.remove(p)?.let { glDeleteVertexArrays(1, intArrayOf(it.array), 0); glDeleteBuffers(2, it.buffers, 0) }
    }

    private val lamps = FloatArray(Scene.LAMPS * 3)

    private fun light(program: Int) {
        glUniform3fv(place(program, "uLamp"), Scene.LAMPS, lamps, 0)
        glUniform3fv(place(program, "uGlow"), Scene.LAMPS, scene.glows, 0)
    }

    private fun acrylic(view: FloatArray, reach: Float, which: Int) {
        glUseProgram(body)
        glBindTexture(GL_TEXTURE_2D, zoneTexture)
        glUniform1i(place(body, "uZones"), 0)
        glUniform1i(place(body, "uRail"), 2)
        glActiveTexture(GL_TEXTURE2)
        glBindTexture(GL_TEXTURE_2D, railTexture)
        glUniform1i(place(body, "uLong"), 3)
        glUniform1i(place(body, "uLine"), 4)
        glActiveTexture(GL_TEXTURE3)
        glBindTexture(GL_TEXTURE_2D, longTexture)
        glActiveTexture(GL_TEXTURE4)
        glBindTexture(GL_TEXTURE_2D, lineTexture)
        glActiveTexture(GL_TEXTURE0)
        glUniform1f(place(body, "uLined"), if (which == SOLID) scene.lined else 0f)
        glUniform4fv(place(body, "uLines"), 1, scene.lineSpans, 0)
        glUniform3f(place(body, "uInk"), 1f, 0.94f, 0.83f)
        glUniformMatrix4fv(place(body, "uView"), 1, false, view, 0)
        glUniform3f(place(body, "uEye"), 0f, 0f, 0f)
        glUniform3fv(place(body, "uString"), 6, scene.strings, 0)
        glUniform3f(place(body, "uWay"), scene.ballTangent.x, scene.ballTangent.y, scene.ballTangent.z)
        glUniform3f(place(body, "uBall"), scene.ball.x - scene.eye.x, scene.ball.y - scene.eye.y, scene.ball.z - scene.eye.z)
        light(body)
        glEnable(GL_CULL_FACE)
        glUniform4f(place(body, "uOwn"), 0f, 0f, 0f, -1f)
        glDisable(GL_BLEND)
        val eye = scene.eye
        for (p in if (which == SOLID) order.asReversed() else order) {
            if (p.second > reach) continue
            val q = p.first
            if (which == SOLID && hides(q, p.second)) continue
            // A funnel that has been left, and that the eye is all but in: it has had its turn.
            val bowl = q.piece.funnel
            if (bowl != null && scene.ballZone > q.zone + q.piece.zones && (q.place(bowl.axis) - eye).let { it.x * it.x + it.y * it.y } < 1.2f * 1.2f) continue
            if (which == LIT_ONES && (q.zone > scene.ballZone + 1 || q.zone + q.piece.zones < scene.ballZone - 60)) continue
            val m = meshes[q.piece] ?: if (made < 2) { made++; mesh(q.piece) } else continue
            val o = q.at - eye
            val c = kotlin.math.cos(q.heading)
            val n = kotlin.math.sin(q.heading)
            model.fill(0f)
            model[0] = c; model[1] = n; model[4] = -n; model[5] = c; model[10] = 1f; model[15] = 1f
            model[12] = o.x; model[13] = o.y; model[14] = o.z
            glUniformMatrix4fv(place(body, "uPlace"), 1, false, model, 0)
            glUniform1f(place(body, "uZone"), (q.zone % Scene.RING).toFloat())
            glUniform1f(place(body, "uKeys"), if (q.piece.name == "tiles") 1f else 0f)
            glBindVertexArray(m.array)
            glDrawElements(GL_TRIANGLES, m.count, GL_UNSIGNED_SHORT, 0)
        }
        glDisable(GL_CULL_FACE)
    }

    /** Whether [q] stands between the eye and the marble, or right before the lens. It is left out: the marble is what one watches. Never what the marble is on. */
    private fun hides(q: Placed, near: Float): Boolean {
        val here = scene.ballZone
        if (here >= q.zone - 1 && here <= q.zone + q.piece.zones + 1) return false
        val eye = scene.eye
        val way = scene.ball - eye
        val far = way.length
        val to = way * (1 / far)
        val r = if (q.piece.look == Look.Slab) 0.24f else if (q.piece.look == Look.Rails) 0.07f else 0.18f
        if (near < r + 0.10f) return true
        return q.rough.any { p -> val v = p - eye; val along = v.dot(to); along > 0 && along < far - 0.16f && (v - to * along).length < r * 0.75f }
    }

    /** The pieces, furthest first, with how far each is. */
    private val order: List<Pair<Placed, Float>>
        get() {
            val eye = scene.eye
            if (sortedFor !== scene.pieces || sortedEye !== eye) {
                sorted = scene.pieces.map { p -> p to p.rough.minOf { (it - eye).length } }.sortedByDescending { it.second }
                sortedFor = scene.pieces
                sortedEye = eye
            }
            return sorted
        }
    private var sorted: List<Pair<Placed, Float>> = emptyList()
    private var sortedFor: List<Placed>? = null
    private var sortedEye: V? = null

    private var wall = 0
    private var wallArray = 0
    private var wallTexture = 0
    private var walled: android.graphics.Bitmap? = null
    private val flat = FloatArray(12)

    /** The words on the wall, behind everything but the wall; and once more in front, as far as something stands before them. */
    private fun words(view: FloatArray, front: Boolean) {
        val s = scene
        val text = s.wallText ?: return
        val much = s.wallMuch * if (front) s.wallFront * (1 - s.dim) else 1f
        if (much < 0.02f) return
        glBindTexture(GL_TEXTURE_2D, wallTexture)
        if (text !== walled) {
            walled = text
            android.opengl.GLUtils.texImage2D(GL_TEXTURE_2D, 0, text, 0)
            glGenerateMipmap(GL_TEXTURE_2D)
        }
        glUseProgram(wall)
        glUniform1i(place(wall, "uWords"), 0)
        glUniform4f(place(wall, "uPlace"), s.wallX, s.wallY, s.wallSize, s.wallSize * WallSpot.TALL)
        glUniform1f(place(wall, "uLean"), s.wallLean)
        glUniform1f(place(wall, "uLies"), if (s.wallLies) 1f else 0f)
        glUniform1f(place(wall, "uType"), s.wallType.ordinal.toFloat())
        glUniform1f(place(wall, "uWord"), s.wallWord)
        glUniformMatrix4fv(place(wall, "uView"), 1, false, view, 0)
        for ((i, c) in s.wallCorners.withIndex()) { flat[i * 3] = c.x - s.eye.x; flat[i * 3 + 1] = c.y - s.eye.y; flat[i * 3 + 2] = c.z - s.eye.z }
        glUniform3fv(place(wall, "uCorner"), 4, flat, 0)
        glUniform3f(place(wall, "uPaint"), s.paint[0], s.paint[1], s.paint[2])
        glUniform1f(place(wall, "uSung"), s.wallSung)
        glUniform1f(place(wall, "uMuch"), much)
        glUniform1f(place(wall, "uFront"), if (front) 1f else 0f)
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        glBindVertexArray(wallArray)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun marble(view: FloatArray) {
        val s = scene
        glUseProgram(ball)
        glActiveTexture(GL_TEXTURE1)
        glBindTexture(GL_TEXTURE_2D, coverTexture)
        val art = s.cover
        if (art != null && art !== covered && !art.isRecycled) {
            covered = art
            val small = android.graphics.Bitmap.createScaledBitmap(art.copy(android.graphics.Bitmap.Config.ARGB_8888, false), 256, 256, true)
            android.opengl.GLUtils.texImage2D(GL_TEXTURE_2D, 0, small, 0)
            glGenerateMipmap(GL_TEXTURE_2D)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_MIRRORED_REPEAT)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_MIRRORED_REPEAT)
        }
        glUniform1i(place(ball, "uCover"), 1)
        glActiveTexture(GL_TEXTURE0)
        glUniform1i(place(ball, "uZones"), 0)
        glUniformMatrix4fv(place(ball, "uView"), 1, false, view, 0)
        glUniform3f(place(ball, "uEye"), 0f, 0f, 0f)
        val b = s.ball - s.eye
        glUniform3f(place(ball, "uBall"), b.x, b.y, b.z)
        glUniform1f(place(ball, "uRadius"), MARBLE)
        glUniformMatrix3fv(place(ball, "uTurn"), 1, false, s.turn, 0)
        glUniform3f(place(ball, "uTan"), s.ballTangent.x, s.ballTangent.y, s.ballTangent.z)
        glUniform3f(place(ball, "uLeft"), s.ballLeft.x, s.ballLeft.y, s.ballLeft.z)
        glUniform1f(place(ball, "uHere"), s.ballZone % Scene.RING)
        // The lamp goes with the eye, a little above and beside it, so the marble is never a dark shape.
        val to = (s.eye - s.ball).unit()
        val lamp = (to + V(0f, 0f, 0.9f) + to.cross(V(0f, 0f, 1f)) * 0.35f).unit()
        glUniform3f(place(ball, "uKey"), lamp.x, lamp.y, lamp.z)
        glEnable(GL_BLEND)
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        glBindVertexArray(corners)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun rods(view: FloatArray) {
        rodData.clear()
        var n = 0
        for ((p, far) in order) {
            if (far > 7f || n >= 40) continue
            val s = p.piece.spans[0]
            val i = s.p.size / 2
            val head = p.place(s.p[i] + V(0f, 0f, UNDERSIDE)) - scene.eye
            val z = ((p.zone + s.zones / 2) % Scene.RING) + 0.5f
            for (c in ROD) { rodData.put(head.x).put(head.y).put(scene.floor - scene.eye.z).put(head.x).put(head.y).put(head.z).put(c[0]).put(c[1]).put(z) }
            n++
        }
        rodData.flip()
        glBindBuffer(GL_ARRAY_BUFFER, rodBuffer)
        glBufferSubData(GL_ARRAY_BUFFER, 0, n * 6 * 36, rodData)
        glUseProgram(rod)
        glBindTexture(GL_TEXTURE_2D, zoneTexture)
        glUniform3fv(place(rod, "uPalette"), 4, scene.palette, 0)
        glUniform1i(place(rod, "uZones"), 0)
        glUniformMatrix4fv(place(rod, "uView"), 1, false, view, 0)
        glBindVertexArray(rods)
        glDrawArrays(GL_TRIANGLES, 0, n * 6)
    }

    private fun mesh(piece: Piece) = meshes.getOrPut(piece) {
        val b = piece.body ?: Body(piece); piece.body = null
        upload(b.corners, b.faces)
    }

    private fun upload(corners: FloatArray, faces: ShortArray): Mesh {
        val ids = IntArray(2)
        glGenVertexArrays(1, ids, 0)
        val array = ids[0]
        glBindVertexArray(array)
        glGenBuffers(2, ids, 0)
        glBindBuffer(GL_ARRAY_BUFFER, ids[0])
        glBufferData(GL_ARRAY_BUFFER, corners.size * 4, floats(corners.size).apply { put(corners); flip() }, GL_STATIC_DRAW)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ids[1])
        val f = ByteBuffer.allocateDirect(faces.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().apply { put(faces); flip() }
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, faces.size * 2, f, GL_STATIC_DRAW)
        var at = 0
        for ((i, n) in intArrayOf(3, 3, 3, 2, 3, 1, 2).withIndex()) { glEnableVertexAttribArray(i); glVertexAttribPointer(i, n, GL_FLOAT, false, Body.FLOATS * 4, at * 4); at += n }
        glBindVertexArray(0)
        return Mesh(array, faces.size, ids)
    }

    private fun target(w: Int, h: Int): Target {
        val id = IntArray(1)
        glGenTextures(1, id, 0)
        val texture = id[0]
        glBindTexture(GL_TEXTURE_2D, texture)
        glTexStorage2D(GL_TEXTURE_2D, 1, GL_RGBA8, w, h)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        glGenFramebuffers(1, id, 0)
        glBindFramebuffer(GL_FRAMEBUFFER, id[0])
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0)
        return Target(id[0], texture, w, h)
    }

    private fun place(program: Int, name: String) = places.getOrPut("$program$name") { glGetUniformLocation(program, name) }

    private fun text(name: String) = assets.open("lumen/$name").bufferedReader().use { it.readText() }

    private fun program(vertex: String, fragment: String): Int {
        fun shader(kind: Int, name: String): Int {
            val head = "#version 300 es\nprecision highp float;\nprecision highp sampler2D;\n"
            val id = glCreateShader(kind)
            glShaderSource(id, head + (if (kind == GL_FRAGMENT_SHADER && name in LIT) text("light.glsl") else "") + (if (name == "body.vert" || name == "room.frag") text("lamps.glsl") else "") + text(name))
            glCompileShader(id)
            val ok = IntArray(1)
            glGetShaderiv(id, GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "$name: ${glGetShaderInfoLog(id)}" }
            return id
        }
        val id = glCreateProgram()
        glAttachShader(id, shader(GL_VERTEX_SHADER, vertex))
        glAttachShader(id, shader(GL_FRAGMENT_SHADER, fragment))
        val names = when (vertex) {
            "body.vert" -> listOf("aPos", "aTan", "aLeft", "aQ", "aN", "aZone", "aEnd")
            "wall.vert" -> emptyList()
            "rod.vert" -> listOf("aFoot", "aHead", "aCorner", "aZone")
            else -> listOf("aCorner")
        }
        names.forEachIndexed { i, n -> glBindAttribLocation(id, i, n) }
        glLinkProgram(id)
        val ok = IntArray(1)
        glGetProgramiv(id, GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "$vertex, $fragment: ${glGetProgramInfoLog(id)}" }
        return id
    }

    private companion object {
        /** The ones that shine, for the glow. */
        const val LIT_ONES = 0
        const val SOLID = 1
        val LIT = setOf("body.frag", "marble.frag", "rod.frag", "room.frag")
        val ROD = arrayOf(floatArrayOf(-1f, 0f), floatArrayOf(1f, 0f), floatArrayOf(-1f, 1f), floatArrayOf(1f, 0f), floatArrayOf(1f, 1f), floatArrayOf(-1f, 1f))
    }
}
