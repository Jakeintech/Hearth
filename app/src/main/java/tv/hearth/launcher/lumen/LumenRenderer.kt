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

    companion object { const val RING = 512 }
}

/**
 * Draws the run with OpenGL ES 3, in passes sized for a television's chip: the run mirrored in the floor, small; the run itself,
 * small, for the glare round its lights; then the picture, full size and smoothed by the hardware.
 */
internal class LumenRenderer(private val assets: AssetManager, private val update: (Scene, Float) -> Unit) : GLSurfaceView.Renderer {
    private class Mesh(val array: Int, val count: Int, val buffers: IntArray)
    private class Target(val frame: Int, val texture: Int, val w: Int, val h: Int)

    private val scene = Scene()
    private val meshes = HashMap<Piece, Mesh>()
    private var body = 0
    private var ball = 0
    private var floor = 0
    private var blur = 0
    private var bloom = 0
    private var rod = 0
    private var corners = 0
    private var rods = 0
    private var rodBuffer = 0
    private var zoneTexture = 0
    private lateinit var mirror: Target
    private lateinit var glareA: Target
    private lateinit var glareB: Target
    private lateinit var mistA: Target
    private lateinit var mistB: Target
    private var w = 1
    private var h = 1
    private var last = 0L
    private val zoneData = floats(Scene.RING * 4)
    private val rodData = floats(40 * 6 * 9)
    private val places = HashMap<String, Int>()

    private fun floats(n: Int): FloatBuffer = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        meshes.clear()
        places.clear()
        body = program("body.vert", "body.frag")
        ball = program("marble.vert", "marble.frag")
        floor = program("screen.vert", "floor.frag")
        blur = program("screen.vert", "blur.frag")
        bloom = program("screen.vert", "bloom.frag")
        rod = program("rod.vert", "rod.frag")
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
        // Made now rather than as each first comes into view, which would be a missed frame.
        for (n in Kit.names) { mesh(Kit.piece(n)); if (Kit.piece(n).bends) mesh(Kit.piece(n, true)) }
        last = 0L
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        w = width
        h = height
        mirror = target(width / 4, height / 4, mips = true)
        mistA = target(width / 16, height / 16)
        mistB = target(width / 16, height / 16)
        glareA = target(width / 5, height / 5)
        glareB = target(width / 5, height / 5)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 1f / 60 else ((now - last) / 1e9f).coerceIn(0f, 0.1f)
        last = now
        val s = scene
        update(s, dt)
        made = 0
        tidy()
        glBindTexture(GL_TEXTURE_2D, zoneTexture)
        zoneData.clear()
        zoneData.put(s.zones).flip()
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, Scene.RING, 1, GL_RGBA, GL_FLOAT, zoneData)

        val view = FloatArray(16)
        val see = FloatArray(16)
        val all = FloatArray(16)
        Matrix.setLookAtM(view, 0, 0f, 0f, 0f, s.look.x - s.eye.x, s.look.y - s.eye.y, s.look.z - s.eye.z, 0f, 0f, 1f)
        val near = 0.04f
        val up = near * s.wide
        val across = up * w / h
        Matrix.frustumM(see, 0, -across * (1 + s.shift), across * (1 - s.shift), -up, up, near, 40f)
        Matrix.multiplyMM(all, 0, see, 0, view, 0)
        // The floor as a mirror: the same view of a run turned upside down about it.
        val down = s.floor - s.eye.z
        val over = FloatArray(16)
        Matrix.setIdentityM(over, 0)
        over[10] = -1f
        over[14] = 2 * down
        val below = FloatArray(16)
        Matrix.multiplyMM(below, 0, all, 0, over, 0)

        glDisable(GL_SCISSOR_TEST)
        glBindFramebuffer(GL_FRAMEBUFFER, mirror.frame)
        glViewport(0, 0, mirror.w, mirror.h)
        glClearColor(0f, 0f, 0f, 1f)
        glClear(GL_COLOR_BUFFER_BIT)
        glDisable(GL_DEPTH_TEST)
        acrylic(below, flipped = true, reach = 5.5f, EVERY)
        glBindTexture(GL_TEXTURE_2D, mirror.texture)
        glGenerateMipmap(GL_TEXTURE_2D)

        glBindFramebuffer(GL_FRAMEBUFFER, glareA.frame)
        glViewport(0, 0, glareA.w, glareA.h)
        glClear(GL_COLOR_BUFFER_BIT)
        acrylic(all, flipped = false, reach = 5f, EVERY)
        glDisable(GL_BLEND)
        glUseProgram(blur)
        glBindVertexArray(corners)
        glBindFramebuffer(GL_FRAMEBUFFER, glareB.frame)
        glBindTexture(GL_TEXTURE_2D, glareA.texture)
        glUniform1i(place(blur, "uFrom"), 0)
        // The mist first: the whole run, spread far and wide. Then the glare: only what is bright, kept close.
        glUniform1f(place(blur, "uKeep"), 0f)
        glViewport(0, 0, mistA.w, mistA.h)
        glBindFramebuffer(GL_FRAMEBUFFER, mistA.frame)
        glUniform2f(place(blur, "uStep"), 1.5f / mistA.w, 0f)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        for (wide in floatArrayOf(1.5f, 0.8f)) {
            glBindFramebuffer(GL_FRAMEBUFFER, mistB.frame)
            glBindTexture(GL_TEXTURE_2D, mistA.texture)
            glUniform2f(place(blur, "uStep"), 0f, wide / mistA.h)
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
            glBindFramebuffer(GL_FRAMEBUFFER, mistA.frame)
            glBindTexture(GL_TEXTURE_2D, mistB.texture)
            glUniform2f(place(blur, "uStep"), wide / mistA.w, 0f)
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        }
        glViewport(0, 0, glareA.w, glareA.h)
        glBindFramebuffer(GL_FRAMEBUFFER, glareB.frame)
        glBindTexture(GL_TEXTURE_2D, glareA.texture)
        glUniform1f(place(blur, "uKeep"), 1f)
        glUniform2f(place(blur, "uStep"), 1.3f / glareA.w, 0f)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        glBindFramebuffer(GL_FRAMEBUFFER, glareA.frame)
        glBindTexture(GL_TEXTURE_2D, glareB.texture)
        glUniform1f(place(blur, "uKeep"), 0f)
        glUniform2f(place(blur, "uStep"), 0f, 1.3f / glareA.h)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)

        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        glViewport(0, 0, w, h)
        glDepthMask(true)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        glUseProgram(floor)
        glBindTexture(GL_TEXTURE_2D, mirror.texture)
        val back = FloatArray(16)
        Matrix.invertM(back, 0, all, 0)
        glUniform1i(place(floor, "uMirror"), 0)
        glUniformMatrix4fv(place(floor, "uBack"), 1, false, back, 0)
        glUniform1f(place(floor, "uDown"), -down)
        glBindVertexArray(corners)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)

        glEnable(GL_DEPTH_TEST)
        glBindTexture(GL_TEXTURE_2D, zoneTexture)
        // Blocks away from the marble are drawn solid, nearest first, so that nothing hidden is worked out; those it runs in let it
        // show through their walls.
        acrylic(all, flipped = false, reach = 9f, SOLID)
        marble(all)
        glDepthMask(false)
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        rods(all)
        acrylic(all, flipped = false, reach = 9f, GLASSY)

        glDisable(GL_DEPTH_TEST)
        glUseProgram(bloom)
        glBindTexture(GL_TEXTURE_2D, glareA.texture)
        glUniform1i(place(bloom, "uFrom"), 0)
        glUniform1i(place(bloom, "uMist"), 1)
        glActiveTexture(GL_TEXTURE1)
        glBindTexture(GL_TEXTURE_2D, mistA.texture)
        glActiveTexture(GL_TEXTURE0)
        glUniform1f(place(bloom, "uMuch"), 0.42f * (1 - s.dim))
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

    private fun acrylic(view: FloatArray, flipped: Boolean, reach: Float, which: Int) {
        glUseProgram(body)
        glBindTexture(GL_TEXTURE_2D, zoneTexture)
        glUniform1i(place(body, "uZones"), 0)
        glUniformMatrix4fv(place(body, "uView"), 1, false, view, 0)
        // Seen in the floor, the eye is as far under it as it is above.
        glUniform3f(place(body, "uEye"), 0f, 0f, if (flipped) 2 * (scene.floor - scene.eye.z) else 0f)
        glEnable(GL_CULL_FACE)
        glFrontFace(if (flipped) GL_CW else GL_CCW)
        if (which == SOLID) glDisable(GL_BLEND) else { glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA) }
        glUniform1f(place(body, "uSolid"), if (which == GLASSY) 0.46f else 1f)
        val eye = scene.eye
        for (p in if (which == SOLID) order.asReversed() else order) {
            if (p.second > reach) continue
            val q = p.first
            val by = scene.ballZone > q.zone - 0.8f && scene.ballZone < q.zone + q.piece.zones + 0.8f
            if (which == SOLID && by || which == GLASSY && !by) continue
            val m = meshes[q.piece] ?: if (made < 2) { made++; mesh(q.piece) } else continue
            val o = q.at - eye
            val c = kotlin.math.cos(q.heading)
            val n = kotlin.math.sin(q.heading)
            model.fill(0f)
            model[0] = c; model[1] = n; model[4] = -n; model[5] = c; model[10] = 1f; model[15] = 1f
            model[12] = o.x; model[13] = o.y; model[14] = o.z
            glUniformMatrix4fv(place(body, "uPlace"), 1, false, model, 0)
            glUniform1f(place(body, "uZone"), (q.zone % Scene.RING).toFloat())
            glBindVertexArray(m.array)
            glDrawElements(GL_TRIANGLES, m.count, GL_UNSIGNED_SHORT, 0)
        }
        glDisable(GL_CULL_FACE)
        glFrontFace(GL_CCW)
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

    private fun marble(view: FloatArray) {
        val s = scene
        glUseProgram(ball)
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
        glUniform1i(place(rod, "uZones"), 0)
        glUniformMatrix4fv(place(rod, "uView"), 1, false, view, 0)
        glBindVertexArray(rods)
        glDrawArrays(GL_TRIANGLES, 0, n * 6)
    }

    private fun mesh(piece: Piece) = meshes.getOrPut(piece) {
        val b = piece.body ?: Body(piece); piece.body = null
        val ids = IntArray(2)
        glGenVertexArrays(1, ids, 0)
        val array = ids[0]
        glBindVertexArray(array)
        glGenBuffers(2, ids, 0)
        glBindBuffer(GL_ARRAY_BUFFER, ids[0])
        glBufferData(GL_ARRAY_BUFFER, b.corners.size * 4, floats(b.corners.size).apply { put(b.corners); flip() }, GL_STATIC_DRAW)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ids[1])
        val f = ByteBuffer.allocateDirect(b.faces.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().apply { put(b.faces); flip() }
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, b.faces.size * 2, f, GL_STATIC_DRAW)
        var at = 0
        for ((i, n) in intArrayOf(3, 3, 3, 2, 3, 1).withIndex()) { glEnableVertexAttribArray(i); glVertexAttribPointer(i, n, GL_FLOAT, false, Body.FLOATS * 4, at * 4); at += n }
        glBindVertexArray(0)
        Mesh(array, b.faces.size, ids)
    }

    private fun target(w: Int, h: Int, mips: Boolean = false): Target {
        val id = IntArray(1)
        glGenTextures(1, id, 0)
        val texture = id[0]
        glBindTexture(GL_TEXTURE_2D, texture)
        glTexStorage2D(GL_TEXTURE_2D, if (mips) 5 else 1, GL_RGBA8, w, h)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, if (mips) GL_LINEAR_MIPMAP_LINEAR else GL_LINEAR)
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
            glShaderSource(id, head + (if (kind == GL_FRAGMENT_SHADER && name in LIT) text("light.glsl") else "") + text(name))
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
            "body.vert" -> listOf("aPos", "aTan", "aLeft", "aQ", "aN", "aZone")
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
        const val EVERY = 0
        const val SOLID = 1
        const val GLASSY = 2
        val LIT = setOf("body.frag", "marble.frag", "rod.frag")
        val ROD = arrayOf(floatArrayOf(-1f, 0f), floatArrayOf(1f, 0f), floatArrayOf(-1f, 1f), floatArrayOf(1f, 0f), floatArrayOf(1f, 1f), floatArrayOf(-1f, 1f))
    }
}
