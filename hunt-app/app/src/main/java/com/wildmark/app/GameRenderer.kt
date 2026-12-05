package com.wildmark.app

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What the touch overlay shows, copied from the hunt once a frame (so the two threads never share lists). */
class HudState {
    var mode = 0; var result = 0; var resultT = 0f
    var hp = 0f; var red = 0f; var stamina = 0f; var spirit = 0f; var level = 0; var potions = 0; var shocked = false
    var faints = 0; var questT = 0f; var introCard = -1f; var carve = 0
    var enraged = false; var tired = false; var limping = false; var sleeping = false; var dead = false
    var lockX = 0f; var lockY = 0f; var lockVisible = false; var locked = false
    var lockPart = -1; var lockWeak = false; var lockSince = 9f
    /** What ATTACK and SPIRIT would do next (a cut's number, -1 nothing in particular), for the buttons' hints. */
    var atkHint = -1; var spHint = -1
    var dodgeFlash = 0f
    var hurtFlash = 0f; var counterFlash = 0f; var flash = 0f
    var drawn = false; var state = HState.IDLE; var noticed = false
    val numX = FloatArray(24); val numY = FloatArray(24); val numV = IntArray(24); val numWeak = BooleanArray(24); val numT = FloatArray(24)
    var numN = 0
    val notes = arrayOfNulls<String>(4); val noteColor = IntArray(4); val noteT = FloatArray(4)
    var noteN = 0
    var rewards: List<String> = emptyList()
    var maxHp = Hunter.MAX_HP; var maxStamina = Hunter.MAX_STAMINA
    /** The monster's name and title (for its roar card), and the name of the part locked on. */
    var monName = ""; var monTitle = ""; var monColor = 0; var lockName = ""
    /** Hunter's ailments: burning, frozen, poisoned (seconds left). */
    var burn = 0f; var frost = 0f; var poison = 0f
    /** Standing by the tent in camp during a hunt (the TENT button shows). */
    var nearTent = false
}

class GameRenderer(private val game: Hunt) : GLSurfaceView.Renderer {

    private var prog = 0
    private var aPos = 0; private var aNor = 0; private var aCol = 0; private var aSway = 0
    private var uMVP = 0; private var uModel = 0; private var uTint = 0; private var uEmit = 0; private var uLight = 0; private var uCam = 0
    private var uFog = 0; private var uAlpha = 0; private var uPL = 0; private var uPC = 0; private var uTex = 0; private var uMat = 0
    private var uLocal = 0; private var uTexScale = 0; private var uSpec = 0; private var uTexK = 0; private var uTime = 0; private var uSky = 0
    private var uAmb = 0; private var uSun = 0; private var uWind = 0; private var uTexAmt = 0; private var uFlick = 0
    private var pProg = 0; private var pPos = 0; private var pCol = 0; private var pSize = 0; private var pMVP = 0; private var pScale = 0
    private var tProg = 0; private var tPos = 0; private var tVP = 0; private var tColor = 0

    private lateinit var world: Mesh
    private lateinit var sky: Mesh
    private val shapes = arrayOfNulls<Mesh>(Shapes.COUNT)
    /** Plainer round shapes for whatever is far from the camera (most of Vorrun, most of the time). */
    private val lowShapes = arrayOfNulls<Mesh>(Shapes.COUNT)
    private var eyeX = 0f; private var eyeY = 0f; private var eyeZ = 0f

    /**
     * What the graphics card is given: the castle, the shapes and the texture. Made on a background thread, so the
     * screen never waits on it (Android waits for the first frame before it lets the app answer a touch), and kept,
     * so if the graphics are ever lost they come back at once.
     */
    private class Built(val texture: IntArray, val shapes: Array<MeshBuilder>, val low: Array<MeshBuilder?>, val world: MeshBuilder, val sky: MeshBuilder)
    @Volatile private var built: Built? = null
    private val buildStarted = java.util.concurrent.atomic.AtomicBoolean(false)
    private var uploaded = false
    private val models = Models()

    private val proj = FloatArray(16); private val view = FloatArray(16); private val vp = FloatArray(16)
    private val mvp = FloatArray(16); private val ident = FloatArray(16); private val skyM = FloatArray(16)
    private val shadowM = FloatArray(16)
    private var width = 1; private var height = 1
    @Volatile var firstFrameDone = false
    /** Counts the frames drawn (the controls on top redraw when it moves). */
    @Volatile var frameNo = 0L
    /** The controls' size in pixels (the 3D view may draw at fewer pixels than that; see [onSlow]). */
    @Volatile var hudW = 0
    @Volatile var hudH = 0
    /** Called (on the drawing thread) when the phone hasn't kept up for a few seconds: the activity then draws the 3D view at fewer pixels. */
    @Volatile var onSlow: (() -> Unit)? = null
    private var avgFrame = 0f; private var settleT = 0f; private var slowT = 0f
    private var lastNs = 0L
    private var smoothDt = 0f; private var timeDebt = 0f; private var frameDt = 0f
    private var texId = 0
    private val fog = World.FOG
    private val lightDir = floatArrayOf(-World.SUN[0], -World.SUN[1], -World.SUN[2])
    private val plPos = FloatArray(9); private val plCol = FloatArray(9)
    private val tmp4 = FloatArray(4); private val out4 = FloatArray(4)
    private val evPos = FloatArray(3)
    val hud = HudState()
    /** Sound and vibration for each event in the hunt (set by the activity). */
    @Volatile var onEvent: ((Int, Float) -> Unit)? = null
    /** Show the damage dealt beside the dragon's health bar. */
    @Volatile var showNumbers = true

    private var pts: FloatBuffer = ByteBuffer.allocateDirect(8 * 4 * 1600).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val trailBuf: FloatBuffer = ByteBuffer.allocateDirect(4 * 4 * 2 * 200).order(ByteOrder.nativeOrder()).asFloatBuffer()

    // ------------------------------------------------------------------ setup

    /** Starts making the castle in the background (the activity calls this as it starts; safe to call again). */
    fun prepare() {
        if (built != null || !buildStarted.compareAndSet(false, true)) return
        val t = Thread({
            try {
                fun trim(m: MeshBuilder) = m.also { it.data = it.data.copyOf(it.size) }
                built = Built(TextureGen.build(), Array(Shapes.COUNT) { trim(Shapes.build(it)) }, Array(Shapes.COUNT) { Shapes.buildLow(it)?.let { m -> trim(m) } },
                    trim(World.build()), trim(World.sky()))
            } catch (e: Throwable) {
                android.util.Log.e("Wildmark", "Couldn't build the castle", e)
                buildStarted.set(false)
            }
        }, "wildmark-build")
        t.start()
    }

    /** Hands what was built to the graphics card (on the drawing thread, once it's ready). */
    private fun upload(b: Built) {
        // Textures made in code: mottled hide and bark, worn metal, leather grain
        val ids = IntArray(1); GLES20.glGenTextures(1, ids, 0); texId = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        val bmp = android.graphics.Bitmap.createBitmap(b.texture, TextureGen.SIZE, TextureGen.SIZE, android.graphics.Bitmap.Config.ARGB_8888)
        android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        bmp.recycle()
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        for (k in 0 until Shapes.COUNT) { shapes[k] = Mesh(b.shapes[k]); lowShapes[k] = b.low[k]?.let { Mesh(it) } }
        world = Mesh(b.world)
        sky = Mesh(b.sky)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        prog = link(VS, FS)
        aPos = GLES20.glGetAttribLocation(prog, "aPos"); aNor = GLES20.glGetAttribLocation(prog, "aNor")
        aCol = GLES20.glGetAttribLocation(prog, "aCol"); aSway = GLES20.glGetAttribLocation(prog, "aSway")
        fun u(n: String) = GLES20.glGetUniformLocation(prog, n)
        uMVP = u("uMVP"); uModel = u("uModel"); uTint = u("uTint"); uEmit = u("uEmit"); uLight = u("uLight"); uCam = u("uCam")
        uFog = u("uFog"); uAlpha = u("uAlpha"); uPL = u("uPL"); uPC = u("uPC"); uTex = u("uTex"); uMat = u("uMat")
        uLocal = u("uLocal"); uTexScale = u("uTexScale"); uSpec = u("uSpec"); uTexK = u("uTexK"); uTime = u("uTime"); uSky = u("uSky")
        uAmb = u("uAmb"); uSun = u("uSun"); uWind = u("uWind"); uTexAmt = u("uTexAmt"); uFlick = u("uFlick")
        pProg = link(PVS, PFS)
        pPos = GLES20.glGetAttribLocation(pProg, "aPos"); pCol = GLES20.glGetAttribLocation(pProg, "aCol"); pSize = GLES20.glGetAttribLocation(pProg, "aSize")
        pMVP = GLES20.glGetUniformLocation(pProg, "uMVP"); pScale = GLES20.glGetUniformLocation(pProg, "uScale")
        tProg = link(TVS, TFS)
        tPos = GLES20.glGetAttribLocation(tProg, "aP"); tVP = GLES20.glGetUniformLocation(tProg, "uVP"); tColor = GLES20.glGetUniformLocation(tProg, "uColor")
        // (A new graphics context has nothing in it: hand everything over again, as soon as it's built)
        uploaded = false
        prepare()
        Matrix.setIdentityM(ident, 0)
        GLES20.glClearColor(fog[0], fog[1], fog[2], 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        lastNs = 0L
        trail.clear()
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w; height = h
        GLES20.glViewport(0, 0, w, h)
        Matrix.perspectiveM(proj, 0, 58f, w.toFloat() / h, 0.2f, 900f)
    }

    // ------------------------------------------------------------------ the shapes, drawn by the graphics card

    private var curMat = -1f; private var curLocal = -1f
    private val sink = object : Sink {
        override fun shape(kind: Int, m: FloatArray, mo: Int, r: Float, g: Float, b: Float, mat: Int, spec: Float,
                           er: Float, eg: Float, eb: Float, alpha: Float, tx: Float, ty: Float, tz: Float) {
            val mf = mat.toFloat()
            if (mf != curMat) { GLES20.glUniform1f(uMat, mf); curMat = mf }
            if (curLocal != 1f) { GLES20.glUniform1f(uLocal, 1f); curLocal = 1f }
            GLES20.glUniform1f(uSpec, spec)
            GLES20.glUniform3f(uTexScale, tx * 2.2f, ty * 2.2f, tz * 2.2f)
            Matrix.multiplyMM(mvp, 0, vp, 0, m, mo)
            GLES20.glUniformMatrix4fv(uMVP, 1, false, mvp, 0)
            GLES20.glUniformMatrix4fv(uModel, 1, false, m, mo)
            GLES20.glUniform3f(uTint, r, g, b)
            GLES20.glUniform3f(uEmit, er, eg, eb)
            // Far from the camera, a round shape is drawn with fewer facets (nobody can see the difference there)
            val dx = m[mo + 12] - eyeX; val dy = m[mo + 13] - eyeY; val dz = m[mo + 14] - eyeZ
            val mesh = (if (lowDetail || dx * dx + dy * dy + dz * dz > 16f * 16f) lowShapes[kind] else null) ?: shapes[kind]!!
            if (alpha < 0.999f) {
                GLES20.glUniform1f(uAlpha, alpha)
                GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA); GLES20.glDepthMask(false)
                mesh.draw(aPos, aNor, aCol, aSway)
                GLES20.glDepthMask(true); GLES20.glDisable(GLES20.GL_BLEND)
                GLES20.glUniform1f(uAlpha, 1f)
            } else mesh.draw(aPos, aNor, aCol, aSway)
        }
    }

    // ------------------------------------------------------------------ frame

    override fun onDrawFrame(gl: GL10?) {
        if (!uploaded) {
            val b = built
            if (b == null) {
                // The castle is still being built (a moment, the first time): an evening-coloured screen meanwhile
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
                lastNs = 0L
                return
            }
            upload(b)
            uploaded = true
        }
        val now = System.nanoTime()
        val raw = if (lastNs == 0L) 0f else ((now - lastNs) / 1e9f)
        lastNs = now
        watchPace(raw)
        // Phones' frame times jitter even at a steady rate: step with a smoothed time, paying back the difference
        val dtIn = min(raw, 0.1f)
        smoothDt = if (smoothDt == 0f) dtIn else smoothDt + (dtIn - smoothDt) * 0.18f
        timeDebt += dtIn - smoothDt
        val pay = timeDebt * 0.12f
        timeDebt -= pay
        val dt = (smoothDt + pay).coerceIn(0f, 0.1f)
        frameDt = dt
        val g = game
        g.update(dt)
        drainEvents()

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val sh = g.shake * 0.22f
        val jx = (Math.random().toFloat() - 0.5f) * sh; val jy = (Math.random().toFloat() - 0.5f) * sh
        Matrix.setLookAtM(view, 0, g.camX + jx, g.camY + jy, g.camZ, g.lookX, g.lookY + jy, g.lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

        GLES20.glUseProgram(prog)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glUniform1i(uTex, 0)
        GLES20.glUniform1f(uTexK, 0.35f)
        GLES20.glUniform3f(uLight, lightDir[0], lightDir[1], lightDir[2])
        GLES20.glUniform3f(uCam, g.camX, g.camY, g.camZ)
        eyeX = g.camX; eyeY = g.camY; eyeZ = g.camZ
        GLES20.glUniform3f(uFog, fog[0], fog[1], fog[2])
        GLES20.glUniform3f(uAmb, World.AMB[0], World.AMB[1], World.AMB[2])
        GLES20.glUniform3f(uSun, World.SUN_C[0], World.SUN_C[1], World.SUN_C[2])
        GLES20.glUniform1f(uTime, g.time % 3600f)
        GLES20.glUniform1f(uFlick, (g.time * 4f) % 6.2831855f)
        GLES20.glUniform1f(uWind, 1f)
        GLES20.glUniform1f(uAlpha, 1f)
        GLES20.glUniform3f(uEmit, 0f, 0f, 0f)
        GLES20.glUniform3f(uTint, 1f, 1f, 1f)
        lights(g)

        // Sky: around the camera, behind everything
        GLES20.glUniform1f(uSky, 1f)
        GLES20.glDepthMask(false); GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        Matrix.setIdentityM(skyM, 0); Matrix.translateM(skyM, 0, g.camX, 0f, g.camZ)
        Matrix.multiplyMM(mvp, 0, vp, 0, skyM, 0)
        GLES20.glUniformMatrix4fv(uMVP, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, skyM, 0)
        sky.draw(aPos, aNor, aCol, aSway)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST); GLES20.glDepthMask(true)
        GLES20.glUniform1f(uSky, 0f)

        // The castle
        GLES20.glUniform1f(uMat, Mat.EARTH.toFloat()); curMat = Mat.EARTH.toFloat()
        GLES20.glUniform1f(uLocal, 0f); curLocal = 0f
        GLES20.glUniform1f(uSpec, 0.08f)
        GLES20.glUniform1f(uTexAmt, 0.35f)
        GLES20.glUniformMatrix4fv(uMVP, 1, false, vp, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, ident, 0)
        world.draw(aPos, aNor, aCol, aSway)
        GLES20.glUniform1f(uTexAmt, 1f)

        shadows(g)

        // Everything that moves (no wind on them)
        GLES20.glDisableVertexAttribArray(aSway)
        GLES20.glVertexAttrib1f(aSway, 0f)
        if (g.mode != Hunt.MODE_CAMP) models.drawBoss(sink, g)
        models.drawTail(sink, g)
        if (smithDistance2(g) < 70f * 70f) models.drawSmith(sink, g)
        models.drawHunter(sink, g, frameDt)
        models.drawStorm(sink, g)
        models.drawLife(sink, g)
        GLES20.glUniform3f(uEmit, 0f, 0f, 0f)

        trail.commit(g.time, frameDt, models.bladeActive, models.blade, 6f, 12f)
        drawTrail(g)
        drawParticles(g)
        fillHud(g)
        frameNo++
        firstFrameDone = true
    }

    /**
     * Plainer drawing, for a phone that can't keep up: round shapes with fewer facets at any distance, and the
     * smallest details (warts, a second row of teeth, studs) left out. The first thing given up when it's slow.
     */
    private var lowDetail = false

    /** Under about 33 frames a second for a few seconds, once things have settled: plainer drawing first, then fewer pixels. */
    private fun watchPace(raw: Float) {
        if (raw <= 0f) return
        val f = min(raw, 0.5f)
        avgFrame = if (avgFrame == 0f) f else avgFrame + (f - avgFrame) * 0.05f
        settleT += f
        if (settleT < 4f) return
        slowT = if (avgFrame > 0.03f) slowT + f else max(0f, slowT - f)
        if (slowT > 2.5f) {
            slowT = 0f; settleT = 0f; avgFrame = 0f
            if (!lowDetail) { lowDetail = true; models.fine = false } else onSlow?.invoke()
        }
    }

    private fun drainEvents() {
        val cb = onEvent
        while (true) {
            val k = game.nextEvent(evPos)
            if (k < 0) break
            if (cb == null) continue
            // Quieter the further away from the camera
            val dx = evPos[0] - game.camX; val dy = evPos[1] - game.camY; val dz = evPos[2] - game.camZ
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            cb(k, (1.2f - d / 60f).coerceIn(0.15f, 1f))
        }
    }

    /** The two fires nearest the hunter (braziers, the campfire), and Vorrun's lightning (its orbs, its charge). */
    private fun lights(g: Hunt) {
        val t = g.time
        val px = if (g.mode == Hunt.MODE_TITLE) g.camX else g.hunter.x; val pz = if (g.mode == Hunt.MODE_TITLE) g.camZ else g.hunter.z
        var b0 = 0; var b1 = 1; var d0 = 1e9f; var d1 = 1e9f
        val nb = Land.BRAZIERS.size
        fun fireX(i: Int) = if (i == nb) Land.CAMP[0] + 3f else Land.BRAZIERS[i][0]
        fun fireZ(i: Int) = if (i == nb) Land.CAMP[1] + 1.5f else Land.BRAZIERS[i][1]
        for (i in 0..nb) {
            val d = (fireX(i) - px) * (fireX(i) - px) + (fireZ(i) - pz) * (fireZ(i) - pz)
            if (d < d0) { d1 = d0; b1 = b0; d0 = d; b0 = i } else if (d < d1) { d1 = d; b1 = i }
        }
        for ((slot, bi) in intArrayOf(b0, b1).withIndex()) {
            val flick = 0.82f + 0.18f * sin(t * 9f + bi) * sin(t * 13.7f + bi * 2f)
            plPos[slot * 3] = fireX(bi); plPos[slot * 3 + 1] = if (bi == nb) 1.0f else 2.1f; plPos[slot * 3 + 2] = fireZ(bi)
            plCol[slot * 3] = 1.6f * flick; plCol[slot * 3 + 1] = 0.72f * flick; plCol[slot * 3 + 2] = 0.26f * flick
        }
        val flick = 0.85f + 0.15f * sin(t * 9f) * sin(t * 13.7f)
        var fx = 0f; var fy = -50f; var fz = 0f; var k = 0f
        val m = g.mon
        // The third light: something it spat, or its element glowing through its body
        var cr = 0.5f; var cg = 0.72f; var cb = 1.25f
        val shot = g.shots.firstOrNull { it.kind != Shot.MUD }
        val glow = if (m.state == WState.DEAD || g.mode != Hunt.MODE_HUNT) 0f else g.species.glow(m)
        if (shot != null) {
            fx = shot.x; fy = max(1.2f, shot.y); fz = shot.z; k = 2.2f * (0.8f + 0.2f * sin(t * 47f))
            when (shot.kind) { Shot.FIRE -> { cr = 1.3f; cg = 0.6f; cb = 0.2f }; Shot.ICE -> { cr = 0.6f; cg = 0.85f; cb = 1.2f } }
        } else if (glow > 0.05f) {
            g.rig.at(WyvernRig.CHEST, 0f, -0.6f, 0.6f, evPos); fx = evPos[0]; fy = evPos[1]; fz = evPos[2]
            k = 1.75f * glow * (0.85f + 0.15f * flick)
            val c = g.species.glowColor; cr = c[0]; cg = c[1]; cb = c[2]
        }
        plPos[6] = fx; plPos[7] = fy; plPos[8] = fz
        plCol[6] = k * cr; plCol[7] = k * cg; plCol[8] = k * cb
        GLES20.glUniform3fv(uPL, 3, plPos, 0)
        GLES20.glUniform3fv(uPC, 3, plCol, 0)
    }

    /** Soft dark patches under the hunter and under Kaelos's body, feet and tail (fainter the higher it flies). */
    private fun shadows(g: Hunt) {
        GLES20.glUniform1f(uMat, Mat.PLAIN.toFloat()); curMat = Mat.PLAIN.toFloat()
        GLES20.glUniform1f(uLocal, 0f); curLocal = 0f
        GLES20.glUniform1f(uSpec, 0f)
        GLES20.glUniform3f(uEmit, 0f, 0f, 0f)
        GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        blob(g.hunter.x, g.hunter.z, 0.55f, 0.45f)
        if (g.mode != Hunt.MODE_CAMP) for (i in 0 until g.hsN) {
            val p = g.hsP[i]
            if ((p == Monster.WING_L || p == Monster.WING_R) && g.species.hasWings) continue
            val h = g.hsY[i]
            val a = (0.36f * (1f - h / 12f)).coerceIn(0.05f, 0.36f)
            blob(g.hsX[i], g.hsZ[i], g.hsR[i] * (1.2f + h * 0.05f), a)
        }
        GLES20.glDepthMask(true); GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUniform1f(uAlpha, 1f)
    }

    private fun blob(x: Float, z: Float, r: Float, a: Float) {
        GLES20.glUniform1f(uAlpha, a)
        Matrix.setIdentityM(shadowM, 0)
        Matrix.translateM(shadowM, 0, x, 0.04f, z)
        Matrix.scaleM(shadowM, 0, r, 1f, r)
        Matrix.multiplyMM(mvp, 0, vp, 0, shadowM, 0)
        GLES20.glUniformMatrix4fv(uMVP, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, shadowM, 0)
        GLES20.glUniform3f(uTint, 0.04f, 0.02f, 0.03f)
        shapes[Shapes.DISC]!!.draw(aPos, aNor, aCol, aSway)
    }

    // ------------------------------------------------------------------ the sword's trail

    private class Trail {
        val n = 40
        val b = FloatArray(n * 3); val tp = FloatArray(n * 3); val a = FloatArray(n); val tm = FloatArray(n)
        var count = 0; var head = -1
        fun clear() { count = 0; head = -1 }
        fun commit(time: Float, dt: Float, active: Boolean, cur: FloatArray, minSpeed: Float, fullSpeed: Float) {
            var alpha = 0f
            if (active && head >= 0 && dt > 0f) {
                val dx = cur[3] - tp[head * 3]; val dy = cur[4] - tp[head * 3 + 1]; val dz = cur[5] - tp[head * 3 + 2]
                alpha = ((sqrt(dx * dx + dy * dy + dz * dz) / dt - minSpeed) / (fullSpeed - minSpeed)).coerceIn(0f, 1f)
            }
            head = (head + 1) % n
            for (k in 0 until 3) { b[head * 3 + k] = cur[k]; tp[head * 3 + k] = cur[3 + k] }
            a[head] = alpha; tm[head] = time
            if (count < n) count++
        }
    }
    private val trail = Trail()
    private val ptsB = FloatArray(40 * 3); private val ptsT = FloatArray(40 * 3); private val ptsA = FloatArray(40); private val ptsAge = FloatArray(40)

    private fun drawTrail(g: Hunt) {
        val t = trail
        if (t.count < 2 || t.head < 0) return
        val maxAge = 0.18f
        var m = 0; var idx = t.head
        for (k in 0 until t.count) { if (g.time - t.tm[idx] > maxAge) break; m++; idx = (idx - 1 + t.n) % t.n }
        if (m < 2) return
        var any = false
        idx = t.head
        for (k in m - 1 downTo 0) {
            for (c in 0 until 3) { ptsB[k * 3 + c] = t.b[idx * 3 + c]; ptsT[k * 3 + c] = t.tp[idx * 3 + c] }
            ptsA[k] = t.a[idx]; ptsAge[k] = g.time - t.tm[idx]
            if (t.a[idx] > 0.01f) any = true
            idx = (idx - 1 + t.n) % t.n
        }
        if (!any) return
        trailBuf.clear()
        var verts = 0
        val sub = 4
        for (i in 0 until m - 1) {
            val i0 = if (i == 0) 0 else i - 1; val i1 = i; val i2 = i + 1; val i3 = if (i + 2 < m) i + 2 else m - 1
            val steps = if (i == m - 2) sub + 1 else sub
            for (s in 0 until steps) {
                val u = s.toFloat() / sub; val u2 = u * u; val u3 = u2 * u
                val w0 = -0.5f * u3 + u2 - 0.5f * u; val w1 = 1.5f * u3 - 2.5f * u2 + 1f
                val w2 = -1.5f * u3 + 2f * u2 + 0.5f * u; val w3 = 0.5f * u3 - 0.5f * u2
                val al = ptsA[i1] + (ptsA[i2] - ptsA[i1]) * u
                val age = ptsAge[i1] + (ptsAge[i2] - ptsAge[i1]) * u
                val fade = (1f - age / maxAge).coerceIn(0f, 1f)
                val av = al * fade * fade
                for (end in 0..1) {
                    val src = if (end == 0) ptsB else ptsT
                    for (c in 0 until 3) trailBuf.put(w0 * src[i0 * 3 + c] + w1 * src[i1 * 3 + c] + w2 * src[i2 * 3 + c] + w3 * src[i3 * 3 + c])
                    trailBuf.put(if (end == 0) av * 0.1f else av)
                    verts++
                }
            }
        }
        if (verts < 4) return
        trailBuf.position(0)
        GLES20.glUseProgram(tProg)
        GLES20.glUniformMatrix4fv(tVP, 1, false, vp, 0)
        // White at first, then the spirit level's colour: yellow, red
        when (g.hunter.level) {
            2 -> GLES20.glUniform3f(tColor, 1f, 0.85f, 0.35f)
            3 -> GLES20.glUniform3f(tColor, 1f, 0.35f, 0.25f)
            else -> GLES20.glUniform3f(tColor, 0.85f, 0.93f, 1f)
        }
        GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE); GLES20.glDepthMask(false)
        GLES20.glEnableVertexAttribArray(tPos)
        GLES20.glVertexAttribPointer(tPos, 4, GLES20.GL_FLOAT, false, 16, trailBuf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, verts)
        GLES20.glDisableVertexAttribArray(tPos)
        GLES20.glDepthMask(true); GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUseProgram(prog)
    }

    // ------------------------------------------------------------------ particles

    /** Two passes: what glows (sparks, flames, embers, healing light) adds light; smoke, dust and the rest are see-through. */
    private fun drawParticles(g: Hunt) {
        val list = g.sparks
        val n = min(list.size, 1600)
        if (n == 0) return
        GLES20.glUseProgram(pProg)
        GLES20.glUniformMatrix4fv(pMVP, 1, false, vp, 0)
        GLES20.glUniform1f(pScale, height * 0.012f)
        GLES20.glEnable(GLES20.GL_BLEND); GLES20.glDepthMask(false)
        for (pass in 0..1) {
            pts.clear()
            var count = 0
            for (i in 0 until n) {
                val s = list[i]
                val glowing = s.kind == Hunt.P_SPARK || s.kind == Hunt.P_FLAME || s.kind == Hunt.P_EMBER || s.kind == Hunt.P_HEAL || s.kind == Hunt.P_STAR || s.kind == Hunt.P_ZAP
                if (glowing != (pass == 1)) continue
                val life = (s.life / s.maxLife).coerceIn(0f, 1f)
                var r: Float; var gg: Float; var b: Float; var a: Float; var size: Float
                when (s.kind) {
                    Hunt.P_SPARK -> { r = 1f; gg = 0.85f; b = 0.5f; a = life; size = 1.2f }
                    Hunt.P_EMBER -> { r = 1f; gg = 0.45f; b = 0.12f; a = life; size = 1.0f }
                    Hunt.P_FLAME -> { r = 1f; gg = 0.4f + 0.4f * life; b = 0.1f; a = life * 0.9f; size = 3.2f * (0.5f + life) }
                    Hunt.P_HEAL -> { r = 0.5f; gg = 1f; b = 0.6f; a = life; size = 1.6f }
                    Hunt.P_ZAP -> { r = 0.8f; gg = 0.9f; b = 1f; a = min(1f, life * 6f); size = 1.1f }
                    Hunt.P_ZZZ -> { r = 0.9f; gg = 0.95f; b = 1f; a = life * 0.8f; size = 2f }
                    Hunt.P_STAR -> { r = 1f; gg = 0.95f; b = 0.5f; a = life; size = 1.8f }
                    Hunt.P_SMOKE -> { r = 0.2f; gg = 0.17f; b = 0.17f; a = life * 0.5f; size = 7f * (1.6f - life) }
                    Hunt.P_DUST -> { r = 0.55f; gg = 0.44f; b = 0.38f; a = life * 0.4f; size = 6f * (1.4f - life * 0.6f) }
                    Hunt.P_ASH -> { r = 0.42f; gg = 0.38f; b = 0.37f; a = 0.65f * min(1f, life * 3f); size = 0.7f }
                    Hunt.P_DROP -> { r = 0.75f; gg = 0.88f; b = 1f; a = life * 0.8f; size = 0.9f }
                    Hunt.P_LEAF -> { r = 0.35f; gg = 0.55f; b = 0.2f; a = min(1f, life * 3f); size = 1.3f }
                    Hunt.P_BLOOD -> { r = 0.75f; gg = 0.16f; b = 0.12f; a = life; size = 1.1f }
                    Hunt.P_MIST -> { r = 0.85f; gg = 0.93f; b = 1f; a = life * 0.6f; size = 2.2f }
                    Hunt.P_POISON -> { r = 0.62f; gg = 0.3f; b = 0.82f; a = life * 0.7f; size = 2.4f }
                    else -> { r = 1f; gg = 1f; b = 1f; a = life; size = 1f }
                }
                pts.put(s.x).put(s.y).put(s.z).put(r).put(gg).put(b).put(a).put(size)
                count++
            }
            if (count == 0) continue
            if (pass == 1) GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE) else GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            pts.position(0)
            GLES20.glEnableVertexAttribArray(pPos); GLES20.glVertexAttribPointer(pPos, 3, GLES20.GL_FLOAT, false, 32, pts)
            pts.position(3)
            GLES20.glEnableVertexAttribArray(pCol); GLES20.glVertexAttribPointer(pCol, 4, GLES20.GL_FLOAT, false, 32, pts)
            pts.position(7)
            GLES20.glEnableVertexAttribArray(pSize); GLES20.glVertexAttribPointer(pSize, 1, GLES20.GL_FLOAT, false, 32, pts)
            GLES20.glDrawArrays(GLES20.GL_POINTS, 0, count)
            GLES20.glDisableVertexAttribArray(pPos); GLES20.glDisableVertexAttribArray(pCol); GLES20.glDisableVertexAttribArray(pSize)
        }
        GLES20.glDepthMask(true); GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUseProgram(prog)
    }

    // ------------------------------------------------------------------ the overlay's copy

    private fun project(x: Float, y: Float, z: Float): Boolean {
        tmp4[0] = x; tmp4[1] = y; tmp4[2] = z; tmp4[3] = 1f
        Matrix.multiplyMV(out4, 0, vp, 0, tmp4, 0)
        if (out4[3] < 0.2f) return false
        // (In the controls' pixels, which may be more than the 3D view's)
        val ow = if (hudW > 0) hudW else width; val oh = if (hudH > 0) hudH else height
        out4[0] = (out4[0] / out4[3] * 0.5f + 0.5f) * ow
        out4[1] = (1f - (out4[1] / out4[3] * 0.5f + 0.5f)) * oh
        return true
    }

    private fun fillHud(g: Hunt) {
        val h = g.hunter; val m = g.mon
        synchronized(hud) {
            hud.mode = g.mode; hud.result = g.result; hud.resultT = g.resultT
            hud.hp = h.hp; hud.red = h.red; hud.stamina = h.stamina; hud.spirit = h.spirit; hud.level = h.level
            hud.potions = h.potions; hud.shocked = h.shockT > 0f; hud.faints = h.faints; hud.questT = g.questT
            hud.introCard = g.introCard; hud.carve = g.carveTarget()
            hud.enraged = m.enraged && m.state != WState.DEAD; hud.tired = m.tired && m.state != WState.DEAD
            hud.limping = m.state == WState.LIMP; hud.sleeping = m.state == WState.SLEEP; hud.dead = m.state == WState.DEAD
            hud.hurtFlash = h.hurtFlash; hud.counterFlash = g.counterFlash; hud.flash = g.flash
            hud.drawn = h.drawn; hud.state = h.state; hud.locked = g.locked; hud.noticed = m.noticed
            hud.lockPart = g.lockPart; hud.lockWeak = g.lockWeak(); hud.lockSince = g.lockSince
            hud.atkHint = g.attackHint(); hud.spHint = g.spiritHint(); hud.dodgeFlash = g.dodgeFlash
            hud.lockVisible = g.locked && project(g.lockX, g.lockY, g.lockZ)
            hud.lockX = out4[0]; hud.lockY = out4[1]
            var n = 0
            if (showNumbers) for (d in g.nums) {
                if (n >= 24) break
                if (!project(d.x, d.y + d.t * 0.9f, d.z)) continue
                hud.numX[n] = out4[0]; hud.numY[n] = out4[1]; hud.numV[n] = d.value; hud.numWeak[n] = d.weak; hud.numT[n] = d.t
                n++
            }
            hud.numN = n
            var k = 0
            for (note in g.notes) { if (k >= 4) break; hud.notes[k] = note.text; hud.noteColor[k] = note.color; hud.noteT[k] = note.t; k++ }
            hud.noteN = k
            if (g.result != Hunt.RESULT_NONE && hud.rewards.size != g.rewards.size) hud.rewards = ArrayList(g.rewards)
            hud.maxHp = h.maxHp; hud.maxStamina = h.maxStamina
            hud.monName = g.species.name; hud.monTitle = g.species.title; hud.monColor = g.species.titleColor; hud.lockName = g.lockName()
            hud.burn = h.burnT; hud.frost = h.frostT; hud.poison = h.poisonT
            hud.nearTent = g.nearTent()
        }
    }

    // ------------------------------------------------------------------ shaders

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException("Shader error: " + GLES20.glGetShaderInfoLog(s))
        return s
    }

    private fun link(vs: String, fs: String): Int {
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, compile(GLES20.GL_VERTEX_SHADER, vs))
        GLES20.glAttachShader(p, compile(GLES20.GL_FRAGMENT_SHADER, fs))
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException("Link error: " + GLES20.glGetProgramInfoLog(p))
        return p
    }

    companion object {
        const val VS = """
            uniform mat4 uMVP;
            uniform mat4 uModel;
            uniform vec3 uTexScale;
            uniform float uTime;
            uniform float uWind;
            attribute vec3 aPos;
            attribute vec3 aNor;
            attribute vec3 aCol;
            attribute float aSway;
            varying vec3 vCol;
            varying vec3 vNor;
            varying vec3 vWorld;
            varying vec3 vLocal;
            varying vec3 vLNor;
            varying float vSway;
            void main() {
                vec3 p = aPos;
                if (aSway > 0.01 && aSway < 1.5) {
                    // Wind through the grass and leaves: gusts rolling across the valley
                    float ph = uTime * 1.7 + p.x * 0.31 + p.z * 0.23;
                    float gust = 0.7 + 0.3 * sin(uTime * 0.6 + p.x * 0.05);
                    p.x += sin(ph) * 0.11 * aSway * uWind * gust;
                    p.z += cos(ph * 0.83) * 0.08 * aSway * uWind * gust;
                }
                vec4 w = uModel * vec4(p, 1.0);
                vWorld = w.xyz;
                vNor = (uModel * vec4(aNor, 0.0)).xyz;
                vLocal = aPos * uTexScale;
                vLNor = aNor;
                vCol = aCol;
                vSway = aSway;
                gl_Position = uMVP * vec4(p, 1.0);
            }
        """
        const val FS = """
            precision mediump float;
            uniform vec3 uTint;
            uniform vec3 uEmit;
            uniform vec3 uLight;
            uniform vec3 uCam;
            uniform vec3 uFog;
            uniform vec3 uAmb;
            uniform vec3 uSun;
            uniform float uAlpha;
            uniform vec3 uPL[3];
            uniform vec3 uPC[3];
            uniform sampler2D uTex;
            uniform float uMat;
            uniform float uLocal;
            uniform float uSpec;
            uniform float uTexK;
            uniform float uTexAmt;
            uniform float uFlick;
            uniform float uSky;
            varying vec3 vCol;
            varying vec3 vNor;
            varying vec3 vWorld;
            varying vec3 vLocal;
            varying vec3 vLNor;
            varying float vSway;
            void main() {
                if (uSky > 0.5) { gl_FragColor = vec4(vCol, 1.0); return; }
                float fogK = clamp((length(vWorld - uCam) - 45.0) / 260.0, 0.0, 0.85);
                if (vSway > 3.5) {
                    // Lit from within (windows, coals, the sunset on the clouds): a slow flicker, half lost in the haze
                    vec3 e = vCol * (1.04 + 0.1 * sin(uFlick + vWorld.x * 1.3 + vWorld.z * 0.7));
                    gl_FragColor = vec4(mix(e, uFog, fogK * 0.6), uAlpha);
                    return;
                }
                vec3 n = normalize(vNor);
                float m = 0.75;
                if (uMat < 2.5) {
                    vec3 p = mix(vWorld * uTexK, vLocal, uLocal);
                    vec3 an = abs(normalize(mix(vNor, vLNor, uLocal)));
                    an = an / (an.x + an.y + an.z);
                    vec4 tx = texture2D(uTex, p.yz) * an.x + texture2D(uTex, p.xz) * an.y + texture2D(uTex, p.xy) * an.z;
                    m = uMat < 0.5 ? tx.r : (uMat < 1.5 ? tx.g : tx.b);
                    m = mix(0.75, m, uTexAmt);
                }
                vec3 base = vCol * uTint * (0.5 + 0.65 * m);
                vec3 V = normalize(uCam - vWorld);
                float dif = max(dot(n, -uLight), 0.0);
                float skyK = 0.6 + 0.4 * n.y;
                vec3 c = base * (uAmb * skyK + uSun * dif);
                vec3 H = normalize(V - uLight);
                c += uSun * pow(max(dot(n, H), 0.0), 28.0) * uSpec * (0.3 + m) * dif;
                for (int i = 0; i < 3; i++) {
                    vec3 L = uPL[i] - vWorld;
                    float d = length(L);
                    vec3 l = L / d;
                    float att = 1.0 / (1.0 + d * d * 0.05);
                    c += base * uPC[i] * max(dot(n, l), 0.0) * att;
                }
                // A warm rim of sunset round the figures so they stand out against the stone
                c += vec3(0.42, 0.22, 0.12) * pow(1.0 - max(dot(n, V), 0.0), 3.0) * uLocal * 0.7;
                // Figures darken toward the ground they stand on (a soft contact shadow)
                c *= 1.0 - uLocal * 0.3 * (1.0 - clamp(vWorld.y / 0.8, 0.0, 1.0));
                c += uEmit;
                c = mix(c, uFog, fogK);
                gl_FragColor = vec4(c, uAlpha);
            }
        """
        const val TVS = """
            uniform mat4 uVP;
            attribute vec4 aP;
            varying float vA;
            void main() { vA = aP.w; gl_Position = uVP * vec4(aP.xyz, 1.0); }
        """
        const val TFS = """
            precision mediump float;
            uniform vec3 uColor;
            varying float vA;
            void main() { gl_FragColor = vec4(uColor, vA); }
        """
        const val PVS = """
            uniform mat4 uMVP;
            uniform float uScale;
            attribute vec3 aPos;
            attribute vec4 aCol;
            attribute float aSize;
            varying vec4 vCol;
            void main() {
                gl_Position = uMVP * vec4(aPos, 1.0);
                gl_PointSize = clamp(uScale * aSize * 4.0 / gl_Position.w, 1.5, 96.0);
                vCol = aCol;
            }
        """
        const val PFS = """
            precision mediump float;
            varying vec4 vCol;
            void main() {
                vec2 d = gl_PointCoord - vec2(0.5);
                float a = 1.0 - smoothstep(0.15, 0.5, length(d));
                gl_FragColor = vec4(vCol.rgb, vCol.a * a);
            }
        """
    }
}
