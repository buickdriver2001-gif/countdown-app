package com.wanderstar.app

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Draws a frame: space and its stars, the sun, every planet (ground, sea, air, clouds and rings) from the
 * farthest to the nearest each with its own depth range (so a planet a thousand kilometres off and a pebble
 * by your feet are both drawn sharply), the ship, then the glow and film-like finish.
 */
class Renderer(private val gl: Gl, private val read: (String) -> String) : Terrain.Gpu {

    class Prog(private val gl: Gl, val id: Int) {
        private val locs = HashMap<String, Int>()
        fun u(n: String): Int = locs.getOrPut(n) { gl.uniformLocation(id, n) }
    }

    private lateinit var pTerrain: Prog
    private lateinit var pSky: Prog
    private lateinit var pClouds: Prog
    private lateinit var pCloudVol: Prog
    private lateinit var pCloudMix: Prog
    private lateinit var pRing: Prog
    private lateinit var pSun: Prog
    private lateinit var pStars: Prog
    private lateinit var pSpace: Prog
    private lateinit var pGen: Prog
    private lateinit var pPost: Prog
    private lateinit var pFinal: Prog
    private lateinit var pShip: Prog
    private lateinit var pFoliage: Prog
    private lateinit var pShield: Prog
    private lateinit var pStar: Prog
    private lateinit var pDisk: Prog
    private var diskVao = 0; private var diskCount = 0
    private val floraVao = IntArray(FloraModel.COUNT); private val floraCount = IntArray(FloraModel.COUNT)
    private lateinit var pFx: Prog
    private lateinit var pRope: Prog
    private lateinit var pPuff: Prog
    // The world drawn as the sun sees it (only depth), for shadows
    private lateinit var pNebula: Prog
    private lateinit var pGiant: Prog
    private lateinit var pTerrainSh: Prog
    private lateinit var pFoliageSh: Prog
    private lateinit var pShipSh: Prog
    /** Animals with bones: lit like ships, and their shadows. */
    private lateinit var pSkin: Prog
    private lateinit var pSkinSh: Prog

    // ---- High-end extras (set from the graphics setting) ----
    /** Size of the sun's shadow map in texels (0: no real shadows). */
    @Volatile var shadowSize = 0
    /** Smooth jagged edges in the last pass. */
    @Volatile var smoothEdges = false
    /** Mirror the real sky and clouds in the ship and the sea, in a planet's air. */
    @Volatile var airReflections = false
    /** Cloud decks drawn as this many layers (more look thicker, more like real volumes). */
    @Volatile var cloudLayers = 1
    /** Volumetric clouds: steps through the cloud layer (0: off, the flat clouds instead). */
    @Volatile var cloudSteps = 22
    // The weather's fog where you are, worked out each frame
    private val fogCol = FloatArray(3); private var fogDensity = 0f; private var weatherDark = 0f
    private var shadowTex = 0; private var shadowFb = 0; private var shadowMade = 0; private var noShadowTex = 0
    private val shadowVP = FloatArray(16)
    private var shadowOn = false
    private var shadowTexel = 0f
    private var envAir = 0; private var envAirFb = 0; private var envAirFace = 0
    private var envAirReady = false; private var envAirOn = false; private var envAirBody: Body? = null
    private val faceView = FloatArray(16); private val faceProj = FloatArray(16); private val faceVP = FloatArray(16)

    private var terrainIbo = 0
    private var sphereVao = 0; private var sphereCount = 0
    private var ringVao = 0; private var ringCount = 0
    private var quadVao = 0
    private var starsVao = 0; private var starsVbo = 0; private var starCount = 0
    private var detailTex = 0
    private var noiseCube = 0
    private var skyCube = 0
    /** The system the sky was made for (by its seed: the same number in another galaxy is another system). */
    private var skyFor = Long.MIN_VALUE

    // Scene buffer and the glow's chain of ever-smaller copies
    private var hdr = true
    private var enc = 1f
    private var colorFormat = Gl.RGBA16F
    private var sceneFb = 0; private var sceneTex = 0; private var depthRb = 0
    // The volumetric clouds' half-size picture, and the ground's depth copied for them to stop at
    private var cloudFb = 0; private var cloudTex = 0; private var cloudDepthFb = 0; private var cloudDepthTex = 0
    private var cloudW = 0; private var cloudH = 0
    /** The current planet pass's near and far planes. */
    private var passNear = 1f; private var passFar = 1000f
    private val bloomFb = IntArray(BLOOM); private val bloomTex = IntArray(BLOOM)
    private val bloomW = IntArray(BLOOM); private val bloomH = IntArray(BLOOM)
    var width = 1; private set
    var height = 1; private set
    var fbW = 1; private set
    var fbH = 1; private set
    /** Fraction of the screen's pixels the scene is drawn at (lowered on slow phones). */
    var scale = 1f; private set

    val ship = ShipModel()
    private val fx = Effects()

    private val view = FloatArray(16)
    private val proj = FloatArray(16)
    private val vp = FloatArray(16)
    private val planes = DoubleArray(24)
    private val planesRel = DoubleArray(24)
    private val tmp3 = FloatArray(3)

    var exposure = 1f
    /** Patches put on the graphics card this frame, and drawn (for the checks). */
    var uploadsLeft = 0
    var chunksDrawn = 0; private set

    /** Where each planet showed on screen last frame (x, y in 0..1 from top left, or NaN if behind), for the HUD. */
    val marks = HashMap<Body, FloatArray>()

    /** Done setting up (programs, meshes, textures): drawing can begin. */
    val ready get() = initStage > LAST_STAGE
    private var initStage = 0
    private var pendingW = 0; private var pendingH = 0; private var pendingScale = 1f

    /** Starts setting up again from nothing (a new graphics context: the old handles are gone). */
    fun init() { initStage = 0; initSub = 0 }
    private var initSub = 0

    /**
     * Sets up a little at a time, one piece per frame (so the app never stops answering while it starts):
     * returns true once everything is ready.
     */
    fun initStep(): Boolean {
        when (initStage) {
            0 -> {
                sceneFb = 0; sceneTex = 0; depthRb = 0
                cloudFb = 0; cloudTex = 0; cloudDepthFb = 0; cloudDepthTex = 0
                bloomFb.fill(0); bloomTex.fill(0)
                skyCube = 0; skyFor = Long.MIN_VALUE; skyFace = 0; starsVao = 0; starsVbo = 0; noiseCube = 0
                shadowTex = 0; shadowFb = 0; shadowMade = 0; noShadowTex = 0
                envAir = 0; envAirFb = 0; envAirFace = 0; envAirReady = false; envAirBody = null
                Textures.prepare()
                val ext = gl.extensions()
                hdr = ext.contains("GL_EXT_color_buffer_half_float") || ext.contains("GL_EXT_color_buffer_float")
                pTerrain = program("terrain.vert", "terrain.frag")
                pSky = program("sphere.vert", "sky.frag")
                pClouds = program("sphere.vert", "clouds.frag")
                pCloudVol = program("sphere.vert", "cloudvol.frag")
                pCloudMix = program("quad.vert", "cloudmix.frag")
            }
            1 -> {
                pRing = program("ring.vert", "ring.frag")
                pSun = program("sun.vert", "sun.frag")
                pStars = program("stars.vert", "stars.frag")
                pSpace = program("quad.vert", "space.frag")
                pGen = program("quad.vert", "gen.frag")
            }
            2 -> {
                pPost = program("quad.vert", "post.frag")
                pFinal = program("quad.vert", "final.frag")
                pShip = program("ship.vert", "ship.frag")
                pSkin = program("skin.vert", "ship.frag")
                pFx = program("fx.vert", "fx.frag")
                pRope = program("rope.vert", "rope.frag")
                pPuff = program("puff.vert", "puff.frag")
                pFoliage = program("foliage.vert", "foliage.frag")
                pShield = program("shield.vert", "shield.frag")
                pStar = program("sphere.vert", "star.frag")
                pDisk = program("disk.vert", "disk.frag")
                pNebula = program("sphere.vert", "nebula.frag")
                pGiant = program("sphere.vert", "giant.frag")
                pTerrainSh = program("terrain.vert", "depth.frag")
                pFoliageSh = program("foliage.vert", "depth.frag")
                pShipSh = program("ship.vert", "depth.frag")
                pSkinSh = program("skin.vert", "depth.frag")
            }
            3 -> {
                if (initSub == 0) {
                    // Every terrain patch shares one set of triangles
                    val idx = Terrain.INDICES
                    terrainIbo = gl.genBuffer()
                    gl.bindBuffer(Gl.ELEMENT_ARRAY_BUFFER, terrainIbo)
                    gl.bufferData(Gl.ELEMENT_ARRAY_BUFFER, idx.size * 2, shorts(idx), Gl.STATIC_DRAW)
                    val (sv, si) = Textures.sphere(64, 128)
                    sphereVao = meshVao(sv, si, 12); sphereCount = si.size
                    // A flat ring (angle round it, and how far across it) for a black hole's glowing disc
                    run {
                        val segs = 128; val rings = 12
                        val vb = ByteBuffer.allocateDirect((segs + 1) * (rings + 1) * 12).order(ByteOrder.nativeOrder())
                        for (i in 0..rings) for (j in 0..segs) {
                            val a = 2 * PI * j / segs
                            vb.putFloat(cos(a).toFloat()); vb.putFloat(sin(a).toFloat()); vb.putFloat(i / rings.toFloat())
                        }
                        vb.flip()
                        val idx = ShortArray(rings * segs * 6)
                        var n = 0
                        for (i in 0 until rings) for (j in 0 until segs) {
                            val a = i * (segs + 1) + j; val b = a + 1; val c = a + segs + 1; val dd = c + 1
                            idx[n++] = a.toShort(); idx[n++] = c.toShort(); idx[n++] = b.toShort()
                            idx[n++] = b.toShort(); idx[n++] = c.toShort(); idx[n++] = dd.toShort()
                        }
                        diskVao = meshVao(vb, idx, 12); diskCount = idx.size
                    }
                    val (rv, ri) = Textures.ring(0.3f, 256)
                    ringVao = meshVao(rv, ri, 12); ringCount = ri.size
                    quadVao = gl.genVertexArray()
                    // The sun's square: four corners
                    val q = ByteBuffer.allocateDirect(4 * 8).order(ByteOrder.nativeOrder())
                    for (c in floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)) q.putFloat(c)
                    q.flip()
                    sunVao = gl.genVertexArray(); gl.bindVertexArray(sunVao)
                    val sb = gl.genBuffer(); gl.bindBuffer(Gl.ARRAY_BUFFER, sb); gl.bufferData(Gl.ARRAY_BUFFER, 32, q, Gl.STATIC_DRAW)
                    gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 2, Gl.FLOAT, false, 8, 0)
                    gl.bindVertexArray(0)
                    // A tiny shadow map that's all light, for when real shadows are off
                    noShadowTex = depthTexture(4)
                    initSub = 1
                    return false
                }
                // The ships, station and the rest, a piece a frame
                if (!ship.initPart(gl, initSub - 1)) { initSub++; return false }
                initSub = 0
                fx.init(gl)
                for (k in 0 until FloraModel.COUNT) {
                    val (fv, fi) = FloraModel.made(k, ship.loadAsset) ?: FloraModel.build(k).finish()
                    floraVao[k] = ship.upload(gl, fv, fi); floraCount[k] = fi.size
                }
            }
            4 -> {
                // The ground's detail picture is painted on another thread: wait for it
                val d = Textures.detailData ?: return false
                detailTex = texture2D(DETAIL, DETAIL, d, true, Gl.REPEAT)
                noiseCube = cubeTexture(NOISE_CUBE, false)
            }
            in 5..10 -> paintCube(noiseCube, NOISE_CUBE, 0, initStage - 5) {}
            else -> return true
        }
        initStage++
        if (initStage > LAST_STAGE && pendingW > 0) resize(pendingW, pendingH, pendingScale)
        return initStage > LAST_STAGE
    }

    private var sunVao = 0

    /** Called when the screen's size changes (or the detail level does). */
    fun resize(w: Int, h: Int, renderScale: Float) {
        if (!ready) { pendingW = w; pendingH = h; pendingScale = renderScale; return }
        width = w; height = h; scale = renderScale
        fbW = max(1, (w * renderScale).toInt()); fbH = max(1, (h * renderScale).toInt())
        if (sceneFb != 0) { gl.deleteFramebuffer(sceneFb); gl.deleteTexture(sceneTex); gl.deleteRenderbuffer(depthRb) }
        for (i in 0 until BLOOM) if (bloomFb[i] != 0) { gl.deleteFramebuffer(bloomFb[i]); gl.deleteTexture(bloomTex[i]) }
        // The scene in half-float colour where the phone can, else in 10-bit colour scaled down to fit
        colorFormat = if (hdr) Gl.RGBA16F else Gl.RGB10_A2
        if (!makeScene()) { hdr = false; colorFormat = Gl.RGB10_A2; makeScene() }
        enc = if (hdr) 1f else 0.25f
        makeCloudTargets()
        var bw = fbW; var bh = fbH
        for (i in 0 until BLOOM) {
            bw = max(1, bw / 2); bh = max(1, bh / 2)
            bloomW[i] = bw; bloomH[i] = bh
            bloomTex[i] = colorTexture(bw, bh)
            bloomFb[i] = gl.genFramebuffer()
            gl.bindFramebuffer(bloomFb[i])
            gl.framebufferTexture2D(Gl.COLOR_ATTACHMENT0, Gl.TEXTURE_2D, bloomTex[i], 0)
            gl.checkFramebufferStatus()
        }
        gl.bindFramebuffer(0)
    }

    private fun makeScene(): Boolean {
        if (sceneFb != 0) { gl.deleteFramebuffer(sceneFb); gl.deleteTexture(sceneTex); gl.deleteRenderbuffer(depthRb) }
        sceneTex = colorTexture(fbW, fbH)
        depthRb = gl.genRenderbuffer()
        gl.renderbufferStorage(depthRb, Gl.DEPTH_COMPONENT24, fbW, fbH)
        sceneFb = gl.genFramebuffer()
        gl.bindFramebuffer(sceneFb)
        gl.framebufferTexture2D(Gl.COLOR_ATTACHMENT0, Gl.TEXTURE_2D, sceneTex, 0)
        gl.framebufferRenderbuffer(Gl.DEPTH_ATTACHMENT, depthRb)
        return gl.checkFramebufferStatus() == Gl.FRAMEBUFFER_COMPLETE
    }

    /** The volumetric clouds' half-size picture (with room for how thick they are) and a depth copy the same size. */
    private fun makeCloudTargets() {
        if (cloudFb != 0) { gl.deleteFramebuffer(cloudFb); gl.deleteTexture(cloudTex); gl.deleteFramebuffer(cloudDepthFb); gl.deleteTexture(cloudDepthTex) }
        cloudW = max(1, fbW / 2); cloudH = max(1, fbH / 2)
        cloudTex = gl.genTexture()
        gl.bindTexture(Gl.TEXTURE_2D, cloudTex)
        if (hdr) gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.RGBA16F, cloudW, cloudH, Gl.RGBA, Gl.HALF_FLOAT, null)
        else gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.RGBA8, cloudW, cloudH, Gl.RGBA, Gl.UNSIGNED_BYTE, null)
        for ((k, v) in listOf(Gl.TEXTURE_MIN_FILTER to Gl.LINEAR, Gl.TEXTURE_MAG_FILTER to Gl.LINEAR, Gl.TEXTURE_WRAP_S to Gl.CLAMP_TO_EDGE, Gl.TEXTURE_WRAP_T to Gl.CLAMP_TO_EDGE)) gl.texParameteri(Gl.TEXTURE_2D, k, v)
        cloudFb = gl.genFramebuffer()
        gl.bindFramebuffer(cloudFb)
        gl.framebufferTexture2D(Gl.COLOR_ATTACHMENT0, Gl.TEXTURE_2D, cloudTex, 0)
        val okColour = gl.checkFramebufferStatus() == Gl.FRAMEBUFFER_COMPLETE
        cloudDepthTex = gl.genTexture()
        gl.bindTexture(Gl.TEXTURE_2D, cloudDepthTex)
        gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.DEPTH_COMPONENT24, cloudW, cloudH, Gl.DEPTH_COMPONENT, Gl.UNSIGNED_INT, null)
        for ((k, v) in listOf(Gl.TEXTURE_MIN_FILTER to Gl.NEAREST, Gl.TEXTURE_MAG_FILTER to Gl.NEAREST, Gl.TEXTURE_WRAP_S to Gl.CLAMP_TO_EDGE, Gl.TEXTURE_WRAP_T to Gl.CLAMP_TO_EDGE)) gl.texParameteri(Gl.TEXTURE_2D, k, v)
        cloudDepthFb = gl.genFramebuffer()
        gl.bindFramebuffer(cloudDepthFb)
        gl.framebufferTexture2D(Gl.DEPTH_ATTACHMENT, Gl.TEXTURE_2D, cloudDepthTex, 0)
        val okDepth = gl.checkFramebufferStatus() == Gl.FRAMEBUFFER_COMPLETE
        // (a phone that can't make them keeps the flat clouds)
        cloudsOk = okColour && okDepth
        gl.bindTexture(Gl.TEXTURE_2D, 0)
    }
    private var cloudsOk = false

    private fun colorTexture(w: Int, h: Int): Int {
        val t = gl.genTexture()
        gl.bindTexture(Gl.TEXTURE_2D, t)
        if (colorFormat == Gl.RGBA16F) gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.RGBA16F, w, h, Gl.RGBA, Gl.HALF_FLOAT, null)
        else gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.RGB10_A2, w, h, Gl.RGBA, Gl.UNSIGNED_INT_2_10_10_10_REV, null)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MIN_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MAG_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_S, Gl.CLAMP_TO_EDGE)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_T, Gl.CLAMP_TO_EDGE)
        return t
    }

    // ---- Terrain patches on and off the graphics card ----

    override fun upload(c: Terrain.Chunk): Boolean {
        val data = c.data ?: return false
        val vbo = gl.genBuffer()
        val vao = gl.genVertexArray()
        gl.bindVertexArray(vao)
        gl.bindBuffer(Gl.ARRAY_BUFFER, vbo)
        gl.bufferData(Gl.ARRAY_BUFFER, data.limit(), data, Gl.STATIC_DRAW)
        val s = Terrain.STRIDE
        gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, Gl.FLOAT, false, s, 0)
        gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 4, Gl.BYTE, true, s, 12)
        gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 4, Gl.UNSIGNED_BYTE, true, s, 16)
        gl.enableVertexAttribArray(3); gl.vertexAttribPointer(3, 2, Gl.FLOAT, false, s, 20)
        gl.bindBuffer(Gl.ELEMENT_ARRAY_BUFFER, terrainIbo)
        gl.bindVertexArray(0)
        c.vbo = vbo; c.vao = vao
        c.data = null
        return true
    }

    override fun free(c: Terrain.Chunk) {
        if (c.vao != 0) gl.deleteVertexArray(c.vao)
        if (c.vbo != 0) gl.deleteBuffer(c.vbo)
        c.vao = 0; c.vbo = 0
    }

    /** Lets go of a body's graphics (when leaving its system). */
    fun release(b: Body) {
        b.terrain.dispose()
        b.foliage?.dispose(gl); b.foliage = null
        if (b.lutTex != 0) { gl.deleteTexture(b.lutTex); b.lutTex = 0 }
        marks.remove(b)
    }

    // ---- The frame ----

    private var lastScene: Scene? = null

    /** Where a point (camera-relative) is on screen, as the other marks: x, y (0..1), distance, and the edge arrow. */
    fun project(rx: Double, ry: Double, rz: Double, out: FloatArray) { lastScene?.let { markInto(out, it, rx, ry, rz) } }

    fun draw(s: Scene) {
        lastScene = s
        ship.design = s.shipDesign
        val sys = s.system ?: return
        if (!ready || sceneFb == 0) return
        if (skyFor != sys.seed) makeSky(sys)
        for (b in s.bodies) if (b.lutTex == 0) b.lutTex = texture2D(Air.LUT_W, Air.LUT_H, b.air.lut, false, Gl.CLAMP_TO_EDGE)
        val cf = s.camFrame
        M4.view(view, cf.right, cf.up, cf.fwd)
        val aspect = fbW.toFloat() / fbH

        // Which side of the screen each planet's patches must be on (for skipping the rest)
        M4.perspective(proj, s.fov, aspect, 1f, 1000f)
        M4.mul(vp, proj, view)
        framePlanes(vp, planes)

        extras(s)

        gl.bindFramebuffer(sceneFb)
        gl.viewport(0, 0, fbW, fbH)
        gl.clearColor(0f, 0f, 0f, 1f)
        // (depth writes must be on for a clear to reach the depth buffer)
        gl.depthMask(true)
        gl.clear(Gl.COLOR_BUFFER_BIT or Gl.DEPTH_BUFFER_BIT)

        // The air the camera is in decides how bright things look
        val inAir = s.near?.takeIf { it.spec.hasAir && it.altitude(s.cam) < it.spec.airHeight * 1.05 }
        val sunCam = sunAt(s, s.cam, inAir)
        exposure = lerpF(exposure, if (s.hangar) HANGAR_EXPOSURE else targetExposure(s, inAir), 0.08f)
        // The weather's fog and gloom where you are
        val wb = s.weatherBody
        if (wb != null && s.weatherAmt > 0.001f) {
            // The fog takes the colour of the sky at the horizon here (right by day, at dusk and at night), tinted and dimmed
            val zen = FloatArray(3); val hor = FloatArray(3)
            skyColours(s, wb, wb.pos.x - s.cam.x, wb.pos.y - s.cam.y, wb.pos.z - s.cam.z, zen, hor)
            val tint = Weather.FOG_TINT[s.weather]
            val avg = (tint[0] + tint[1] + tint[2]) / 3f
            val k = 0.85f * (1f - Weather.DARK[s.weather] * s.weatherAmt * 0.6f)
            val lum = (hor[0] + hor[1] + hor[2]) / 3f
            for (i in 0..2) fogCol[i] = (lum * 0.6f + hor[i] * 0.4f) * tint[i] / avg * k
            fogDensity = Weather.FOG_DENSITY[s.weather] * s.weatherAmt
            weatherDark = Weather.DARK[s.weather] * s.weatherAmt
        } else { fogDensity = 0f; weatherDark = 0f }

        if (s.hangar && ship.hasHangar) {
            drawHangar(s, aspect, sunCam)
            gl.invalidateDepth()
            post(s)
            return
        }
        if (s.tube > 0.5f) {
            drawTube(s, aspect)
            gl.invalidateDepth()
            post(s)
            return
        }
        drawBackground(s, aspect, inAir, sunCam)
        drawNebula(s, aspect)
        drawDust(s, aspect)

        // Planets, farthest first
        val order = s.bodies.sortedByDescending { it.pos.dist(s.cam) }
        uploadsLeft = UPLOADS_PER_FRAME
        chunksDrawn = 0
        var shipDone = false
        // The station: drawn in turn with the planets (farthest first), or with the ship when it's close
        val srx = s.stationPos.x - s.cam.x; val sry = s.stationPos.y - s.cam.y; val srz = s.stationPos.z - s.cam.z
        val sDist = sqrt(srx * srx + sry * sry + srz * srz)
        markInto(stationMark, s, srx, sry, srz)
        if (s.courseOn) markInto(courseMark, s, s.courseDir.x * 1e12, s.courseDir.y * 1e12, s.courseDir.z * 1e12)
        markInto(holeMark, s, -s.cam.x, -s.cam.y, -s.cam.z)
        val bsh = s.combat?.battleship
        var brx = 0.0; var bry = 0.0; var brz = 0.0; var bsDist = 0.0
        if (bsh != null) { brx = bsh.pos.x - s.cam.x; bry = bsh.pos.y - s.cam.y; brz = bsh.pos.z - s.cam.z; bsDist = sqrt(brx * brx + bry * bry + brz * brz); markInto(bsMark, s, brx, bry, brz) }
        else bsMark[2] = -1f
        // The battleship: close by, it shares the ship's pass (so pirates and bolts pass behind it properly); far off, its own
        val gsList = sys.giants
        val gDistA = DoubleArray(gsList.size)
        val gDone = BooleanArray(gsList.size)
        if (gsList.isEmpty()) giantMark[2] = -1f
        else for (i in gsList.indices) {
            val g = gsList[i]
            val dx = g.x - s.cam.x; val dy = g.y - s.cam.y; val dz = g.z - s.cam.z
            gDistA[i] = sqrt(dx * dx + dy * dy + dz * dz)
            if (i == 0) markInto(giantMark, s, dx, dy, dz)
        }
        val bsNear = bsh != null && bsDist < 16000
        var bsDone = bsh == null || bsNear || !sphereVisible(brx, bry, brz, Combat.BS_HALF_LEN * 1.05)
        val cmb = s.combat
        if (cmb != null) {
            val tmp = FloatArray(5)
            for ((k, pr) in cmb.pirates.take(4).withIndex()) {
                markInto(tmp, s, pr.pos.x - s.cam.x, pr.pos.y - s.cam.y, pr.pos.z - s.cam.z)
                System.arraycopy(tmp, 0, pirateMarks, k * 5, 5)
            }
            if (cmb.leadOn) markInto(leadMark, s, cmb.lead.x - s.cam.x, cmb.lead.y - s.cam.y, cmb.lead.z - s.cam.z)
        }
        val nf = s.shipFrame.fwd
        markInto(noseMark, s, s.shipPos.x + nf.x * 1500 - s.cam.x, s.shipPos.y + nf.y * 1500 - s.cam.y, s.shipPos.z + nf.z * 1500 - s.cam.z)
        val stationWithShip = sDist < 2500 && !s.onFoot && !s.shipNearGround
        var stationDone = stationWithShip || sDist > 250_000 || !sphereVisible(srx, sry, srz, 160.0)
        val starDist = s.cam.len()
        var starDone = inAir != null
        var wormDone = !s.worm
        var wDist = 0.0
        if (s.worm) {
            val dx = s.wormPos.x - s.cam.x; val dy = s.wormPos.y - s.cam.y; val dz = s.wormPos.z - s.cam.z
            wDist = sqrt(dx * dx + dy * dy + dz * dz)
            if (wDist > 800_000 || !sphereVisible(dx, dy, dz, 280.0)) wormDone = true
        }
        for (b in order) {
            val rx = b.pos.x - s.cam.x; val ry = b.pos.y - s.cam.y; val rz = b.pos.z - s.cam.z
            val dist = sqrt(rx * rx + ry * ry + rz * rz)
            if (!starDone && starDist > dist) { drawStarPass(s, aspect, starDist); starDone = true }
            if (!stationDone && sDist > dist) { drawStationPass(s, aspect, sDist); stationDone = true }
            if (!wormDone && wDist > dist) { drawWormPass(s, aspect, wDist); wormDone = true }
            if (!bsDone && bsDist > dist) { drawBattleshipPass(s, aspect, bsDist); bsDone = true }
            for (i in gsList.indices) if (!gDone[i] && gDistA[i] > dist) { drawGiantPass(s, aspect, gsList[i], gDistA[i]); gDone[i] = true }
            mark(s, b, rx, ry, rz)
            // Keep the patches up to date (the camera, planet-relative), seen or not
            for (k in 0 until 6) {
                val o = k * 4
                planesRel[o] = planes[o]; planesRel[o + 1] = planes[o + 1]; planesRel[o + 2] = planes[o + 2]
                planesRel[o + 3] = planes[o + 3] + planes[o] * rx + planes[o + 1] * ry + planes[o + 2] * rz
            }
            uploadsLeft = b.terrain.update(-rx, -ry, -rz, planesRel, uploadsLeft, fbH / s.fov.toDouble())
            if (!sphereVisible(rx, ry, rz, b.reach)) continue
            val alt = dist - b.R
            val shipHere = s.shipShown && s.near === b && s.shipNearGround
            val near = when {
                s.onFoot -> 0.15f
                shipHere -> 0.25f
                else -> {
                    val n0 = max(0.25, (alt - b.spec.maxHeight) * 0.35).toFloat()
                    // (seen from outside its air: never so deep that the air's edge is cut off at the screen's sides)
                    if (dist > b.reach) min(n0, safeNear(dist - b.reach, s, aspect, 0.25)) else n0
                }
            }
            val far = (dist + b.reach * 1.02).toFloat()
            passNear = near; passFar = max(far, near * 10f)
            M4.perspective(proj, s.fov, aspect, near, max(far, near * 10f))
            M4.mul(vp, proj, view)
            gl.depthMask(true)
            gl.clear(Gl.DEPTH_BUFFER_BIT)
            drawPlanet(s, b, rx, ry, rz, inAir === b, far)
            // Pods, outposts, wrecks and monoliths on its ground
            if (s.near === b && s.places.isNotEmpty()) drawShip(s, b, what = PLACES)
            if (shipHere || (s.onFoot && s.near === b)) {
                if (s.shipShown) drawShip(s, b)
                if (s.corvetteParked) drawParkedCorvette(s, aspect, false)
                if (s.onFoot) drawShip(s, b, what = DEPOSITS)
                if (b.fauna != null) drawShip(s, b, what = CREATURES)
                drawCombat(s, b)
                // Dust, streaks and flames, in the same depth range so the hull and hills hide them properly
                fx.draw(gl, pFx, pPuff, vp, s, enc, ship)
                fx.drawRope(gl, pRope, vp, s, enc)
                shipDone = true
                // The terrain tool in hand, over everything (so it never pokes into the ground)
                if (s.onFoot && s.gun) {
                    gl.depthMask(true)
                    gl.clear(Gl.DEPTH_BUFFER_BIT)
                    drawShip(s, b, what = GUN)
                }
            }
        }
        if (!starDone) drawStarPass(s, aspect, starDist)
        if (!stationDone) drawStationPass(s, aspect, sDist)
        if (!wormDone) drawWormPass(s, aspect, wDist)
        for (i in gsList.indices) if (!gDone[i]) { drawGiantPass(s, aspect, gsList[i], gDistA[i]); gDone[i] = true }
        if (!bsDone) drawBattleshipPass(s, aspect, bsDist)
        if (!shipDone) {
            // (deeper when a battleship's close, so it shares the pass with the fighters round it)
            if (bsNear) M4.perspective(proj, s.fov, aspect, 0.5f, (bsDist + Combat.BS_HALF_LEN * 1.1).toFloat().coerceAtLeast(9000f))
            else M4.perspective(proj, s.fov, aspect, 0.25f, 9000f)
            M4.mul(vp, proj, view)
            gl.depthMask(true)
            gl.clear(Gl.DEPTH_BUFFER_BIT)
            if (stationWithShip) drawShip(s, null, what = STATION)
            if (bsNear) drawShip(s, s.near, what = BATTLESHIP)
            if (s.rocks.isNotEmpty()) drawShip(s, null, what = ROCKS)
            if (s.shipShown) drawShip(s, s.near)
            if (s.corvetteParked) drawParkedCorvette(s, aspect, false)
            drawCombat(s, s.near)
            fx.draw(gl, pFx, pPuff, vp, s, enc, ship)
            fx.drawRope(gl, pRope, vp, s, enc)
        }
        drawOtherPilots(s, aspect)
        drawLeviathanPass(s, aspect)
        gl.invalidateDepth()
        post(s)
    }

    /** The wormhole: the ship and the tunnel, and none of the system behind it. */
    private fun drawTube(s: Scene, aspect: Float) {
        M4.perspective(proj, s.fov, aspect, 0.4f, 5000f)
        M4.mul(vp, proj, view)
        gl.depthMask(true)
        gl.clear(Gl.DEPTH_BUFFER_BIT)
        if (s.shipShown) drawShip(s, null)
        ship.drawTunnel(gl, pShip, vp, s, skyCube, enc)
        fx.draw(gl, pFx, pPuff, vp, s, enc, ship)
    }

    /** The leviathan, in its own depth range so it still reads when it is far off. */
    private fun drawLeviathanPass(s: Scene, aspect: Float) {
        if (!s.leviathan) return
        val dx = s.leviPos.x - s.cam.x
        val dy = s.leviPos.y - s.cam.y
        val dz = s.leviPos.z - s.cam.z
        val dist = sqrt(dx * dx + dy * dy + dz * dz)
        if (dist > 450_000 || dist < 8 || !sphereVisible(dx, dy, dz, 1000.0)) return
        val near = safeNear(dist - 140.0, s, aspect, 1.0)
        val far = (dist + 260).toFloat().coerceAtLeast(near * 8f)
        M4.perspective(proj, s.fov, aspect, near, far)
        M4.mul(vp, proj, view)
        gl.depthMask(true)
        gl.clear(Gl.DEPTH_BUFFER_BIT)
        val at = s.leviPos
        val sunDir = V3(-at.x, -at.y, -at.z).norm()
        val sunCol = sunAt(s, at, null)
        val amb = floatArrayOf(0.05f, 0.06f, 0.05f)
        val gnd = floatArrayOf(0.01f, 0.014f, 0.012f)
        ship.drawLeviathan(gl, pShip, vp, s, sunDir, sunCol, amb, gnd, skyCube, enc)
    }

    /** The wormhole mouth, in a depth range of its own, the same way a planet is drawn from far off. */
    private fun drawWormPass(s: Scene, aspect: Float, dist: Double) {
        val near = min(max(0.5, (dist - 280) * 0.5).toFloat(), safeNear(dist - 280, s, aspect, 0.5))
        M4.perspective(proj, s.fov, aspect, near, (dist + 320).toFloat().coerceAtLeast(near * 8f))
        M4.mul(vp, proj, view)
        gl.depthMask(true)
        gl.clear(Gl.DEPTH_BUFFER_BIT)
        val at = s.wormPos
        val sunDir = V3(-at.x, -at.y, -at.z).norm()
        val sunCol = sunAt(s, at, null)
        val amb = floatArrayOf(0.06f, 0.04f, 0.08f)
        val gnd = floatArrayOf(0.02f, 0.01f, 0.03f)
        ship.drawWormMouth(gl, pShip, vp, s, sunDir, sunCol, amb, gnd, skyCube, enc)
    }

    /** Other pilots in this system: each in their own depth range, so a ship far off still reads. */
    private fun drawOtherPilots(s: Scene, aspect: Float) {
        val here = s.system ?: return
        val pilots = Room.pilots()
        if (pilots.isEmpty()) return
        val fr = Frame()
        val at = V3()
        for (p in pilots) {
            if (p.onFoot || p.universe != Universe.current || p.galaxy != Galaxy.index || p.system != here.index) continue
            val dx = p.x - s.cam.x; val dy = p.y - s.cam.y; val dz = p.z - s.cam.z
            val dist = sqrt(dx * dx + dy * dy + dz * dz)
            val reach = if (p.big) 280.0 else 48.0
            if (dist > 140_000 || dist < 3 || !sphereVisible(dx, dy, dz, reach)) continue
            val near = safeNear(dist - reach, s, aspect, 0.4)
            val far = (dist + reach * 1.4).toFloat().coerceAtLeast(near * 8f)
            M4.perspective(proj, s.fov, aspect, near, far)
            M4.mul(vp, proj, view)
            gl.depthMask(true)
            gl.clear(Gl.DEPTH_BUFFER_BIT)
            at.set(p.x, p.y, p.z)
            fr.look(V3(p.fx, p.fy, p.fz), V3(p.ux, p.uy, p.uz))
            val sunDir = V3(-at.x, -at.y, -at.z).norm()
            val sunCol = sunAt(s, at, null)
            val amb = floatArrayOf(0.035f, 0.04f, 0.05f)
            val gnd = floatArrayOf(0.012f, 0.012f, 0.014f)
            if (p.big) ship.drawCorvette(gl, pShip, vp, s, at, fr, sunDir, sunCol, amb, gnd, skyCube, enc)
            else ship.drawGhost(gl, pShip, vp, s, at, fr, p.ship, sunDir, sunCol, amb, gnd, skyCube, enc)
        }
    }

    /** The parked corvette, in the pass that's already set up, when it's near enough to share that depth range. */
    private fun drawParkedCorvette(s: Scene, aspect: Float, clearDepth: Boolean) {
        if (!s.corvetteParked) return
        val dx = s.corvettePos.x - s.cam.x; val dy = s.corvettePos.y - s.cam.y; val dz = s.corvettePos.z - s.cam.z
        val dist = sqrt(dx * dx + dy * dy + dz * dz)
        if (dist > 7000 || !sphereVisible(dx, dy, dz, 160.0)) return
        if (clearDepth) {
            M4.perspective(proj, s.fov, aspect, 1f, (dist + 200).toFloat())
            M4.mul(vp, proj, view)
            gl.depthMask(true)
            gl.clear(Gl.DEPTH_BUFFER_BIT)
        }
        drawShip(s, s.near, what = CORVETTE)
    }

    private fun mark(s: Scene, b: Body, rx: Double, ry: Double, rz: Double) = markInto(marks.getOrPut(b) { FloatArray(5) }, s, rx, ry, rz)

    /**
     * A near plane that clips nothing of a thing whose nearest part is [closest] metres from the camera, wherever on
     * screen it is. (Depth runs along the view, so off to the side a thing is shallower than it is far: in the screen's
     * corners, by the cosine of the angle out to them.)
     */
    private fun safeNear(closest: Double, s: Scene, aspect: Float, least: Double = 1.0): Float {
        val t = tan(s.fov / 2.0)
        val cosCorner = 1.0 / sqrt(1.0 + t * t * (1.0 + aspect.toDouble() * aspect))
        return max(least, closest * cosCorner * 0.97).toFloat()
    }

    private val hangarCam = V3()
    private val hangarFrame = Frame()

    /**
     * Docked: inside the station's hangar. The camera drifts slowly from one front quarter of the parked ship to the
     * other (never out past the open front), far enough back to see all of it.
     */
    private fun drawHangar(s: Scene, aspect: Float, sunCam: FloatArray) {
        val len = ship.shipLength().toDouble().coerceIn(6.0, 30.0)
        val th = 1.05 * sin(s.hangarAng)
        val r = len * 0.95 + 7.0
        val cx = (sin(th) * r).coerceIn(-HANGAR_HALF_W, HANGAR_HALF_W)
        val cz = (HANGAR_SHIP_Z + cos(th) * r).coerceIn(-HANGAR_BACK, HANGAR_FRONT)
        val cy = 3.0 + len * 0.1
        hangarCam.set(cx, cy, cz)
        val ax = 0.0; val ay = 2.0 + len * 0.04; val az = HANGAR_SHIP_Z
        hangarFrame.look(V3(ax - cx, ay - cy, az - cz).norm(), V3(0.0, 1.0, 0.0))
        M4.view(view, hangarFrame.right, hangarFrame.up, hangarFrame.fwd)
        // (space, beyond the open front)
        drawBackground(s, aspect, null, sunCam)
        M4.perspective(proj, s.fov, aspect, 0.2f, 400f)
        M4.mul(vp, proj, view)
        gl.depthMask(true)
        gl.clear(Gl.DEPTH_BUFFER_BIT)
        ship.drawHangar(gl, pShip, vp, s, hangarCam, HANGAR_SHIP_Z, skyCube, enc)
    }

    /** Where the station, and the star you've set course for, are on screen (as [marks]). */
    val stationMark = FloatArray(5)
    val courseMark = FloatArray(5)
    /** Where a black hole (at the system's middle) is on screen. */
    val holeMark = FloatArray(5)
    /** The battleship's place on screen (as the other marks; distance -1 when there's none). */
    val bsMark = FloatArray(5)
    /** The gas giant's place on screen (as the other marks). */
    val giantMark = FloatArray(5)
    /** Up to four pirates (5 numbers each, as [marks]), the lock's lead point, and where the ship's nose points. */
    val pirateMarks = FloatArray(20)
    val leadMark = FloatArray(5)
    val noseMark = FloatArray(5)

    private fun markInto(m: FloatArray, s: Scene, rx: Double, ry: Double, rz: Double) {
        val cf = s.camFrame
        val z = rx * cf.fwd.x + ry * cf.fwd.y + rz * cf.fwd.z
        val x = rx * cf.right.x + ry * cf.right.y + rz * cf.right.z
        val y = rx * cf.up.x + ry * cf.up.y + rz * cf.up.z
        m[2] = (sqrt(rx * rx + ry * ry + rz * rz)).toFloat()
        // Which way it is across the screen (x right, y down), even when it's behind
        val l = sqrt(x * x + y * y).coerceAtLeast(1e-9)
        m[3] = (x / l).toFloat(); m[4] = (-y / l).toFloat()
        if (z <= 0) { m[0] = Float.NaN; return }
        val t = tan(s.fov / 2.0)
        m[0] = (0.5 + x / z / t / (width.toDouble() / height) * 0.5).toFloat()
        m[1] = (0.5 - y / z / t * 0.5).toFloat()
    }

    /** Sunlight as it reaches point [p] (through [air] if it's in one). */
    private fun sunAt(s: Scene, p: V3, air: Body?): FloatArray {
        val c = s.system!!.starColor
        val out = FloatArray(3)
        for (k in 0..2) out[k] = c[k] * SUN
        if (air != null) {
            val dx = p.x - air.pos.x; val dy = p.y - air.pos.y; val dz = p.z - air.pos.z
            val r = sqrt(dx * dx + dy * dy + dz * dz)
            val mu = (dx * air.sunDir.x + dy * air.sunDir.y + dz * air.sunDir.z) / r
            air.air.sunTrans(r - air.R, mu, tmp3)
            for (k in 0..2) out[k] *= tmp3[k]
        }
        return out
    }

    private fun targetExposure(s: Scene, air: Body?): Float {
        if (air == null) return 0.45f
        // Darker skies (dusk, night) open the lens up, like an eye adjusting
        val dx = s.cam.x - air.pos.x; val dy = s.cam.y - air.pos.y; val dz = s.cam.z - air.pos.z
        val r = sqrt(dx * dx + dy * dy + dz * dz)
        val mu = ((dx * air.sunDir.x + dy * air.sunDir.y + dz * air.sunDir.z) / r).toFloat()
        val day = smoothF(-0.25f, 0.3f, mu)
        return lerpF(1.6f, 0.6f, day)
    }

    private fun drawBackground(s: Scene, aspect: Float, inAir: Body?, sunCam: FloatArray) {
        M4.perspective(proj, s.fov, aspect, 0.5f, 20000f)
        M4.mul(vp, proj, view)
        gl.disable(Gl.DEPTH_TEST); gl.depthMask(false)
        gl.disable(Gl.CULL_FACE)
        gl.disable(Gl.BLEND)
        // Inverse of the turn-and-project matrix: the turn's inverse is its transpose
        val inv = FloatArray(16)
        invertVP(inv, s, aspect)
        gl.useProgram(pSpace.id)
        gl.uniformMatrix4fv(pSpace.u("uInvVP"), inv)
        gl.activeTexture(Gl.TEXTURE0); gl.bindTexture(Gl.TEXTURE_CUBE_MAP, skyCube)
        gl.uniform1i(pSpace.u("uSky"), 0)
        gl.uniform1f(pSpace.u("uDim"), s.warp)
        gl.uniform1f(pSpace.u("uEnc"), enc)
        gl.bindVertexArray(quadVao)
        gl.drawArrays(Gl.TRIANGLES, 0, 3)
        // Stars
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE)
        gl.useProgram(pStars.id)
        gl.uniformMatrix4fv(pStars.u("uVP"), vp)
        gl.uniform1f(pStars.u("uPx"), fbH / 720f * 1.6f)
        gl.uniform1f(pStars.u("uDim"), max(s.warp, s.pulse * 0.3f))
        gl.uniform1f(pStars.u("uEnc"), enc)
        gl.bindVertexArray(starsVao)
        gl.drawArrays(Gl.POINTS, 0, starCount)
        // The sun, when there's no air between (inside air it's drawn with the planet, behind the hills)
        // (out of any air the star is drawn full size, as a sphere, in turn with the planets)
        if (inAir == null && s.courseOn && s.cruise > 0.01f) drawCourseStar(s)
        gl.disable(Gl.BLEND)
        gl.bindVertexArray(0)
    }

    private fun invertVP(out: FloatArray, s: Scene, aspect: Float) {
        // inverse(P * V) = V^T * inverse(P), with P a plain perspective
        val t = tan(s.fov / 2f)
        // (a screen point (x, y, 1, 1) maps to the view direction (x * t * aspect, y * t, -1), with w = 1)
        val ip = FloatArray(16)
        ip[0] = t * aspect; ip[5] = t; ip[14] = -1f; ip[15] = 1f
        val vt = FloatArray(16)
        for (r in 0 until 4) for (c in 0 until 4) vt[c * 4 + r] = view[r * 4 + c]
        M4.mul(out, vt, ip)
    }

    /** The star you're cruising toward: a point that swells into a blazing sun as you near it. */
    private fun drawCourseStar(s: Scene) {
        val dist = 5000f
        val p = s.cruiseProgress
        val ang = 0.0025f + 0.03f * p * p * p
        val size = dist * tan(ang * 12f)
        val cf = s.camFrame
        val d = s.courseDir
        val k = s.cruise * (0.25f + 2.5f * p * p)
        val col = if (s.courseTo < 0) floatArrayOf(0.85f, 0.88f, 1f) else Galaxy.starColor(s.courseTo.coerceIn(0, Galaxy.COUNT - 1))
        gl.useProgram(pSun.id)
        gl.uniformMatrix4fv(pSun.u("uVP"), vp)
        gl.uniform3f(pSun.u("uPos"), (d.x * dist).toFloat(), (d.y * dist).toFloat(), (d.z * dist).toFloat())
        gl.uniform3f(pSun.u("uRight"), cf.right.x.toFloat(), cf.right.y.toFloat(), cf.right.z.toFloat())
        gl.uniform3f(pSun.u("uUp"), cf.up.x.toFloat(), cf.up.y.toFloat(), cf.up.z.toFloat())
        gl.uniform1f(pSun.u("uSize"), size)
        gl.uniform1f(pSun.u("uDisk"), 1f / 12f)
        gl.uniform1f(pSun.u("uGlow"), 1f)
        gl.uniform1f(pSun.u("uTime"), s.time.toFloat())
        gl.uniform3f(pSun.u("uColor"), col[0] * k, col[1] * k, col[2] * k)
        gl.uniform1f(pSun.u("uEnc"), enc)
        gl.disable(Gl.DEPTH_TEST)
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE)
        gl.bindVertexArray(sunVao)
        gl.drawArrays(Gl.TRIANGLE_STRIP, 0, 4)
    }

    private fun drawSun(s: Scene, dist: Float, col: FloatArray, depthTest: Boolean) {
        val sys = s.system!!
        // Toward the star (at the system's centre)
        val dx = -s.cam.x; val dy = -s.cam.y; val dz = -s.cam.z
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        val fx = (dx / d).toFloat(); val fy = (dy / d).toFloat(); val fz = (dz / d).toFloat()
        // Its true size (seen through air, kept to a size the sky can bear)
        val ang = atan(sys.starRadius / d).toFloat().coerceIn(0.009f, 0.06f)
        val size = dist * tan(ang * 12f)
        val cf = s.camFrame
        gl.useProgram(pSun.id)
        gl.uniformMatrix4fv(pSun.u("uVP"), vp)
        gl.uniform3f(pSun.u("uPos"), fx * dist, fy * dist, fz * dist)
        gl.uniform3f(pSun.u("uRight"), cf.right.x.toFloat(), cf.right.y.toFloat(), cf.right.z.toFloat())
        gl.uniform3f(pSun.u("uUp"), cf.up.x.toFloat(), cf.up.y.toFloat(), cf.up.z.toFloat())
        gl.uniform1f(pSun.u("uSize"), size)
        gl.uniform1f(pSun.u("uDisk"), 1f / 12f)
        gl.uniform1f(pSun.u("uGlow"), 1f)
        gl.uniform1f(pSun.u("uTime"), s.time.toFloat())
        gl.uniform3f(pSun.u("uColor"), col[0] / SUN, col[1] / SUN, col[2] / SUN)
        gl.uniform1f(pSun.u("uEnc"), enc)
        if (depthTest) { gl.enable(Gl.DEPTH_TEST); gl.depthFunc(Gl.LEQUAL) } else gl.disable(Gl.DEPTH_TEST)
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE)
        gl.bindVertexArray(sunVao)
        gl.drawArrays(Gl.TRIANGLE_STRIP, 0, 4)
    }

    private fun air(p: Prog, s: Scene, b: Body, rx: Double, ry: Double, rz: Double) {
        val sp = b.spec
        gl.uniform3f(p.u("uPlanetC"), rx.toFloat(), ry.toFloat(), rz.toFloat())
        gl.uniform1f(p.u("uR"), b.R.toFloat())
        gl.uniform1f(p.u("uRa"), b.airTop.toFloat())
        gl.uniform3f(p.u("uBetaR"), sp.betaR[0], sp.betaR[1], sp.betaR[2])
        gl.uniform1f(p.u("uBetaM"), sp.betaM)
        gl.uniform1f(p.u("uHR"), sp.hR)
        gl.uniform1f(p.u("uHM"), sp.hM)
        gl.uniform1f(p.u("uMieG"), sp.mieG)
        gl.uniform3f(p.u("uSunDir"), b.sunDir.x.toFloat(), b.sunDir.y.toFloat(), b.sunDir.z.toFloat())
        val c = s.system!!.starColor
        // (the weather where you are: darker under storm clouds, and its fog)
        val here = b === s.weatherBody
        val dim = if (here) 1f - weatherDark else 1f
        gl.uniform3f(p.u("uSunCol"), c[0] * SUN * dim, c[1] * SUN * dim, c[2] * SUN * dim)
        gl.uniform1f(p.u("uFog"), if (here) fogDensity else 0f)
        gl.uniform3f(p.u("uFogCol"), fogCol[0], fogCol[1], fogCol[2])
        gl.uniform1f(p.u("uAir"), if (sp.hasAir) 1f else 0f)
        gl.activeTexture(Gl.TEXTURE0 + 1); gl.bindTexture(Gl.TEXTURE_2D, b.lutTex)
        gl.uniform1i(p.u("uTrans"), 1)
        gl.uniform1f(p.u("uEnc"), enc)
    }

    private fun clouds(p: Prog, s: Scene, b: Body) {
        val sp = b.spec
        gl.activeTexture(Gl.TEXTURE0 + 2); gl.bindTexture(Gl.TEXTURE_CUBE_MAP, noiseCube)
        gl.uniform1i(p.u("uNoiseCube"), 2)
        // The weather drifts slowly round the planet
        val turn = b.cloudTurn
        val a = s.time * 0.0016
        val ca = kotlin.math.cos(a); val sa = kotlin.math.sin(a)
        val m = FloatArray(9)
        // rows: the cloud frame's axes, turned about the planet's up axis by the drift
        val rx = turn.right; val ux = turn.up; val fx = turn.fwd
        m[0] = (rx.x * ca + fx.x * sa).toFloat(); m[3] = (rx.y * ca + fx.y * sa).toFloat(); m[6] = (rx.z * ca + fx.z * sa).toFloat()
        m[1] = ux.x.toFloat(); m[4] = ux.y.toFloat(); m[7] = ux.z.toFloat()
        m[2] = (fx.x * ca - rx.x * sa).toFloat(); m[5] = (fx.y * ca - rx.y * sa).toFloat(); m[8] = (fx.z * ca - rx.z * sa).toFloat()
        gl.uniformMatrix3fv(p.u("uCloudRot"), m)
        val wc = if (b === s.weatherBody) Weather.COVER[s.weather] * s.weatherAmt else 0f
        gl.uniform1f(p.u("uCover"), (sp.cloudCover + wc).coerceIn(0f, 1f))
        gl.uniform1f(p.u("uCloudR"), (b.R + sp.cloudHeight).toFloat())
    }

    private fun skyLight(s: Scene, b: Body): FloatArray {
        if (!b.skyLightReady) {
            // Light from the whole sky on flat ground with the sun well up: the zenith's colour times pi,
            // with a little of the horizon's
            val sun = b.sunDir
            val up = V3(sun.x, sun.y, sun.z)
            // Stand where the sun is 50 degrees up
            val side = V3().cross(up, if (kotlin.math.abs(up.y) < 0.9) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)).norm()
            val gnd = V3(up.x * 0.766 + side.x * 0.643, up.y * 0.766 + side.y * 0.643, up.z * 0.766 + side.z * 0.643).norm()
            val r = b.R + 2.0
            val c = s.system!!.starColor
            val sc = floatArrayOf(c[0] * SUN, c[1] * SUN, c[2] * SUN)
            b.air.sky(gnd.x * r, gnd.y * r, gnd.z * r, gnd.x, gnd.y, gnd.z, sun, sc, tmp3)
            for (k in 0..2) b.skyLight[k] = tmp3[k] * 2.6f + c[k] * 0.02f
            b.skyLightReady = true
        }
        return b.skyLight
    }

    private fun drawPlanet(s: Scene, b: Body, rx: Double, ry: Double, rz: Double, camInAir: Boolean, far: Float) {
        val sp = b.spec
        val t = b.terrain
        val amb = skyLight(s, b)
        // Sky colours where the camera is (for water's reflections)
        val zen = FloatArray(3); val hor = FloatArray(3)
        skyColours(s, b, rx, ry, rz, zen, hor)

        // Ground and sea
        gl.enable(Gl.DEPTH_TEST); gl.depthFunc(Gl.LEQUAL); gl.depthMask(true)
        gl.enable(Gl.CULL_FACE); gl.cullFace(Gl.BACK)
        gl.disable(Gl.BLEND)
        val p = pTerrain
        gl.useProgram(p.id)
        gl.uniformMatrix4fv(p.u("uVP"), vp)
        air(p, s, b, rx, ry, rz)
        clouds(p, s, b)
        gl.activeTexture(Gl.TEXTURE0); gl.bindTexture(Gl.TEXTURE_2D, detailTex)
        gl.uniform1i(p.u("uDetail"), 0)
        gl.uniform1f(p.u("uTime"), (s.time % 10000.0).toFloat())
        gl.uniform1i(p.u("uLiquid"), when (sp.liquid) { Liquid.NONE -> 0; Liquid.WATER -> 1; Liquid.ICE -> 2; Liquid.LAVA -> 3; Liquid.ACID -> 4 })
        gl.uniform3f(p.u("uDeep"), sp.deep[0], sp.deep[1], sp.deep[2])
        gl.uniform3f(p.u("uShallow"), sp.shallow[0], sp.shallow[1], sp.shallow[2])
        gl.uniform3f(p.u("uSkyZen"), zen[0], zen[1], zen[2])
        gl.uniform3f(p.u("uSkyHor"), hor[0], hor[1], hor[2])
        gl.uniform3f(p.u("uAmb"), amb[0], amb[1], amb[2])
        gl.uniform3f(p.u("uNight"), 0.012f, 0.014f, 0.022f)
        gl.uniform1f(p.u("uSeaR"), (b.R + sp.seaLevel).toFloat())
        // The ship's shadow on the ground under it
        if (s.shipShown && s.near === b && s.shipNearGround && !shadowOn) {
            val sx = s.shipPos.x - s.cam.x; val sy = s.shipPos.y - s.cam.y; val sz = s.shipPos.z - s.cam.z
            // Cast away from the sun onto the ground: go down along -sun until we reach the ground height
            val h = max(0.0, b.aboveGround(s.shipPos))
            val sd = b.sunDir
            val up = V3(s.shipPos.x - b.pos.x, s.shipPos.y - b.pos.y, s.shipPos.z - b.pos.z).norm()
            val cosA = max(0.25, sd.dot(up))
            val k = h / cosA
            gl.uniform4f(p.u("uShipSh"), (sx - sd.x * k).toFloat(), (sy - sd.y * k).toFloat(), (sz - sd.z * k).toFloat(), if (h < 60) 9f else 0f)
        } else gl.uniform4f(p.u("uShipSh"), 0f, 0f, 0f, 0f)
        val loc = p.u("uChunkCam"); val locL = p.u("uChunkLocal")
        for (c in t.drawList) {
            gl.uniform3f(loc, (c.cx + rx).toFloat(), (c.cy + ry).toFloat(), (c.cz + rz).toFloat())
            gl.uniform3f(locL, c.cx.toFloat(), c.cy.toFloat(), c.cz.toFloat())
            gl.bindVertexArray(c.vao)
            gl.drawElements(Gl.TRIANGLES, Terrain.INDICES.size, Gl.UNSIGNED_SHORT, 0)
        }
        chunksDrawn += t.drawList.size
        gl.bindVertexArray(0)
        drawFoliage(s, b, rx, ry, rz, amb)

        // The air: its far side seen through (the glow at the edge from space, the sky from below)
        gl.depthMask(false)
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
        if (sp.hasAir) {
            gl.cullFace(Gl.FRONT)
            gl.useProgram(pSky.id)
            gl.uniformMatrix4fv(pSky.u("uVP"), vp)
            gl.uniform1f(pSky.u("uScale"), (b.airTop * 1.002).toFloat())
            gl.uniform3f(pSky.u("uCenter"), rx.toFloat(), ry.toFloat(), rz.toFloat())
            air(pSky, s, b, rx, ry, rz)
            gl.bindVertexArray(sphereVao)
            gl.drawElements(Gl.TRIANGLES, sphereCount, Gl.UNSIGNED_SHORT, 0)
        }
        // The sun, from under this planet's air: behind hills and through the air
        if (camInAir) {
            gl.disable(Gl.CULL_FACE)
            // (hidden behind thick weather)
            val sc = sunAt(s, s.cam, b)
            if (b === s.weatherBody) { val k = (1f - weatherDark * 1.5f).coerceIn(0f, 1f); for (i in sc.indices) sc[i] *= k }
            drawSun(s, far * 0.97f, sc, true)
            gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
            gl.enable(Gl.CULL_FACE)
        }
        // Clouds: the far layer, then the near
        drawClouds(s, b, rx, ry, rz, vp, amb)
        // Rings
        if (sp.rings) {
            gl.disable(Gl.CULL_FACE)
            gl.useProgram(pRing.id)
            gl.uniformMatrix4fv(pRing.u("uVP"), vp)
            gl.uniform3f(pRing.u("uCenter"), rx.toFloat(), ry.toFloat(), rz.toFloat())
            val n = sp.ringNormal
            // Two directions across the ring's plane, then its normal (columns)
            val ax = V3(n[0], n[1], n[2])
            val u = V3().cross(ax, V3(0.0, 0.0, 1.0)).norm()
            val v = V3().cross(u, ax).norm()
            gl.uniformMatrix3fv(pRing.u("uBasis"), floatArrayOf(u.x.toFloat(), u.y.toFloat(), u.z.toFloat(), ax.x.toFloat(), ax.y.toFloat(), ax.z.toFloat(), v.x.toFloat(), v.y.toFloat(), v.z.toFloat()))
            gl.uniform1f(pRing.u("uOut"), sp.ringOuter.toFloat())
            gl.uniform1f(pRing.u("uIn"), sp.ringInner.toFloat())
            gl.uniform1f(pRing.u("uPR"), b.R.toFloat())
            gl.uniform3f(pRing.u("uSunDir"), b.sunDir.x.toFloat(), b.sunDir.y.toFloat(), b.sunDir.z.toFloat())
            val c = s.system!!.starColor
            gl.uniform3f(pRing.u("uSunCol"), c[0] * SUN, c[1] * SUN, c[2] * SUN)
            gl.uniform3f(pRing.u("uRingCol"), sp.ringColor[0], sp.ringColor[1], sp.ringColor[2])
            gl.uniform1f(pRing.u("uSeed"), (sp.seed % 1000).toFloat() * 0.37f)
            gl.uniform1f(pRing.u("uEnc"), enc)
            gl.bindVertexArray(ringVao)
            gl.drawElements(Gl.TRIANGLES, ringCount, Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
        gl.depthMask(true)
        gl.disable(Gl.BLEND)
        gl.enable(Gl.CULL_FACE)
    }

    /** A planet's clouds (the far side of the layer, then the near), drawn with view [m]. */
    private fun drawClouds(s: Scene, b: Body, rx: Double, ry: Double, rz: Double, m: FloatArray, amb: FloatArray) {
        val sp = b.spec
        if (sp.cloudCover <= 0.01f) return
        // Volumetric clouds wherever their depth could show: everywhere the cloud layer is a couple of pixels thick or
        // more on screen. Only where the whole layer's thinner than a pixel (a world far off: they'd look the same, and
        // a few blocky pixels per cloud would only sparkle) the flat cloud map takes over, faded across
        var vol = 0f
        if (m === vp && cloudSteps > 0 && cloudsOk) {
            val span = cloudSpan(b)
            val top = b.R + sp.cloudHeight + span * 0.65
            val off = max(0.0, sqrt(rx * rx + ry * ry + rz * rz) - top)
            val pixel = off * s.fov / max(1, cloudH)
            vol = 1f - smoothF(0.45f, 0.9f, (pixel / span).toFloat())
            if (vol > 0.001f) drawVolClouds(s, b, rx, ry, rz, amb, vol)
        }
        if (vol > 0.999f) return
        gl.useProgram(pClouds.id)
        gl.uniform1f(pClouds.u("uFade"), 1f - vol)
        gl.uniformMatrix4fv(pClouds.u("uVP"), m)
        val cr = b.R + sp.cloudHeight
        gl.uniform1f(pClouds.u("uScale"), cr.toFloat())
        gl.uniform3f(pClouds.u("uCenter"), rx.toFloat(), ry.toFloat(), rz.toFloat())
        air(pClouds, s, b, rx, ry, rz)
        clouds(pClouds, s, b)
        gl.uniform3f(pClouds.u("uCloudCol"), sp.cloudColor[0], sp.cloudColor[1], sp.cloudColor[2])
        gl.uniform3f(pClouds.u("uAmb"), amb[0], amb[1], amb[2])
        gl.uniform3f(pClouds.u("uNight"), 0.01f, 0.012f, 0.02f)
        val camR = sqrt(rx * rx + ry * ry + rz * rz)
        gl.uniform1f(pClouds.u("uBelow"), if (camR < cr) 1f else 0f)
        gl.activeTexture(Gl.TEXTURE0); gl.bindTexture(Gl.TEXTURE_2D, detailTex)
        gl.uniform1i(pClouds.u("uDetail"), 0)
        gl.bindVertexArray(sphereVao)
        // A thick deck: layers a little apart (the camera's side last, so the nearest is drawn over the rest)
        val n = if (m === vp) cloudLayers.coerceIn(1, 3) else 1
        val below = camR < cr
        for (k in 0 until n) {
            val layer = if (n == 1) 0f else (if (below) 1f - 2f * k / (n - 1) else -1f + 2f * k / (n - 1))
            val shift = if (n == 1) 0.0 else layer * 220.0
            gl.uniform1f(pClouds.u("uScale"), (cr + shift).toFloat())
            gl.uniform1f(pClouds.u("uCloudR"), (cr + shift).toFloat())
            gl.uniform1f(pClouds.u("uLayer"), if (n == 1) 0f else layer * 0.85f)
            gl.cullFace(Gl.FRONT)
            gl.drawElements(Gl.TRIANGLES, sphereCount, Gl.UNSIGNED_SHORT, 0)
            gl.cullFace(Gl.BACK)
            gl.drawElements(Gl.TRIANGLES, sphereCount, Gl.UNSIGNED_SHORT, 0)
        }
    }

    /** How thick a planet's cloud layer is (metres): a fifth of its air or so. */
    private fun cloudSpan(b: Body) = (b.spec.airHeight * 0.22).coerceIn(150.0, 700.0)

    /**
     * The volumetric clouds: the ground's depth copied (half size), the clouds marched into a half-size picture
     * (cloudvol.frag), then laid over the scene, faded by [fade]. Leaves the state as drawPlanet had it.
     */
    private fun drawVolClouds(s: Scene, b: Body, rx: Double, ry: Double, rz: Double, amb: FloatArray, fade: Float) {
        val sp = b.spec
        val span = cloudSpan(b)
        val cr = b.R + sp.cloudHeight
        val rin = cr - span * 0.35; val rout = cr + span * 0.65
        gl.blitDepth(sceneFb, cloudDepthFb, fbW, fbH, cloudW, cloudH)
        gl.bindFramebuffer(cloudFb)
        gl.viewport(0, 0, cloudW, cloudH)
        gl.clearColor(0f, 0f, 0f, 0f)
        gl.clear(Gl.COLOR_BUFFER_BIT)
        gl.disable(Gl.DEPTH_TEST); gl.depthMask(false); gl.disable(Gl.BLEND)
        // (from outside, the layer's near face; from inside it, all of it round you)
        val camR = sqrt(rx * rx + ry * ry + rz * rz)
        gl.enable(Gl.CULL_FACE); gl.cullFace(if (camR > rout * 1.004) Gl.BACK else Gl.FRONT)
        val p = pCloudVol
        gl.useProgram(p.id)
        gl.uniformMatrix4fv(p.u("uVP"), vp)
        gl.uniform1f(p.u("uScale"), (rout * 1.004).toFloat())
        gl.uniform3f(p.u("uCenter"), rx.toFloat(), ry.toFloat(), rz.toFloat())
        air(p, s, b, rx, ry, rz)
        clouds(p, s, b)
        gl.activeTexture(Gl.TEXTURE0 + 4); gl.bindTexture(Gl.TEXTURE_2D, cloudDepthTex)
        gl.uniform1i(p.u("uDepth"), 4)
        gl.activeTexture(Gl.TEXTURE0); gl.bindTexture(Gl.TEXTURE_2D, detailTex)
        gl.uniform1i(p.u("uDetail"), 0)
        gl.uniform1f(p.u("uNear"), passNear); gl.uniform1f(p.u("uFar"), passFar)
        val f = s.camFrame.fwd
        gl.uniform3f(p.u("uCamFwd"), f.x.toFloat(), f.y.toFloat(), f.z.toFloat())
        gl.uniform1f(p.u("uRin"), rin.toFloat()); gl.uniform1f(p.u("uRout"), rout.toFloat())
        val steps = cloudSteps.coerceIn(8, 64)
        gl.uniform1i(p.u("uSteps"), steps)
        gl.uniform1i(p.u("uLightSteps"), if (steps >= 20) 3 else 2)
        gl.uniform3f(p.u("uCloudCol"), sp.cloudColor[0], sp.cloudColor[1], sp.cloudColor[2])
        gl.uniform3f(p.u("uAmb"), amb[0], amb[1], amb[2])
        gl.uniform3f(p.u("uNight"), 0.01f, 0.012f, 0.02f)
        gl.uniform1f(p.u("uTime"), (s.time % 10000.0).toFloat())
        gl.uniform1f(p.u("uPixAng"), s.fov / cloudH)
        gl.bindVertexArray(sphereVao)
        gl.drawElements(Gl.TRIANGLES, sphereCount, Gl.UNSIGNED_SHORT, 0)
        // Laid over the scene
        gl.bindFramebuffer(sceneFb)
        gl.viewport(0, 0, fbW, fbH)
        gl.disable(Gl.CULL_FACE)
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
        gl.useProgram(pCloudMix.id)
        gl.activeTexture(Gl.TEXTURE0); gl.bindTexture(Gl.TEXTURE_2D, cloudTex)
        gl.uniform1i(pCloudMix.u("uTex"), 0)
        gl.uniform1f(pCloudMix.u("uFade"), fade)
        gl.uniform1f(pCloudMix.u("uEnc"), enc)
        gl.bindVertexArray(quadVao)
        gl.drawArrays(Gl.TRIANGLES, 0, 3)
        gl.bindVertexArray(0)
        // (back as drawPlanet had it: depth tested, not written, blending over)
        gl.enable(Gl.DEPTH_TEST); gl.depthFunc(Gl.LEQUAL)
        gl.enable(Gl.CULL_FACE)
    }

    private fun skyColours(s: Scene, b: Body, rx: Double, ry: Double, rz: Double, zen: FloatArray, hor: FloatArray) {
        // From the camera (planet-relative), straight up and toward the horizon on the sun's side
        val ox = -rx; val oy = -ry; val oz = -rz
        val r = sqrt(ox * ox + oy * oy + oz * oz)
        val ux = ox / r; val uy = oy / r; val uz = oz / r
        val inside = r < b.airTop
        val px = if (inside) ox else ux * (b.R + 50); val py = if (inside) oy else uy * (b.R + 50); val pz = if (inside) oz else uz * (b.R + 50)
        val c = s.system!!.starColor
        val sc = floatArrayOf(c[0] * SUN, c[1] * SUN, c[2] * SUN)
        b.air.sky(px, py, pz, ux, uy, uz, b.sunDir, sc, zen)
        val sd = b.sunDir
        val d = sd.x * ux + sd.y * uy + sd.z * uz
        var hx = sd.x - ux * d; var hy = sd.y - uy * d; var hz = sd.z - uz * d
        val hl = sqrt(hx * hx + hy * hy + hz * hz)
        if (hl < 1e-6) { hx = uy; hy = -ux; hz = 0.0 } else { hx /= hl; hy /= hl; hz /= hl }
        // A little above the horizon
        val ex = hx * 0.97 + ux * 0.24; val ey = hy * 0.97 + uy * 0.24; val ez = hz * 0.97 + uz * 0.24
        val el = sqrt(ex * ex + ey * ey + ez * ez)
        b.air.sky(px, py, pz, ex / el, ey / el, ez / el, b.sunDir, sc, hor)
    }

    /** Plants and rocks round the camera, on the world it's on or over. */
    private fun drawFoliage(s: Scene, b: Body, rx: Double, ry: Double, rz: Double, amb: FloatArray) {
        if (s.near !== b) return
        val cx = -rx; val cy = -ry; val cz = -rz
        val alt = b.altitude(s.cam)
        if (alt > Foliage.MAX_ALT * 1.3 && b.foliage == null) return
        val f = b.foliage ?: Foliage(b).also { b.foliage = it }
        val ship = if (s.shipNearGround || s.onFoot) V3(s.shipPos.x - b.pos.x, s.shipPos.y - b.pos.y, s.shipPos.z - b.pos.z) else null
        f.update(gl, cx, cy, cz, alt, ship, b.world.edits?.version ?: 0)
        if (!f.shown || alt > Foliage.MAX_ALT) return
        val p = pFoliage
        gl.useProgram(p.id)
        gl.enable(Gl.DEPTH_TEST); gl.depthFunc(Gl.LEQUAL); gl.depthMask(true)
        gl.disable(Gl.CULL_FACE); gl.disable(Gl.BLEND)
        gl.uniformMatrix4fv(p.u("uVP"), vp)
        air(p, s, b, rx, ry, rz)
        clouds(p, s, b)
        gl.uniform3f(p.u("uOrigin"), (rx + f.ox).toFloat(), (ry + f.oy).toFloat(), (rz + f.oz).toFloat())
        gl.uniform3f(p.u("uOriginLocal"), f.ox.toFloat(), f.oy.toFloat(), f.oz.toFloat())
        gl.uniform1f(p.u("uTime"), (s.time % 10000.0).toFloat())
        gl.uniform3f(p.u("uAmb"), amb[0], amb[1], amb[2])
        gl.uniform3f(p.u("uNight"), 0.012f, 0.014f, 0.022f)
        val farLoc = p.u("uFar")
        for (k in 0 until FloraModel.COUNT) {
            val n = f.counts[k]
            if (n == 0 || f.buffer(k) == 0) continue
            gl.uniform1f(farLoc, when {
                FloraModel.hasFar(k) -> 1e6f
                k == FloraModel.GRASS -> (42.0 * Foliage.reach).toFloat()
                FloraModel.isShrub(k) -> (150.0 * Foliage.reach).toFloat()
                k == FloraModel.ROCK -> 220f
                else -> Foliage.TREE_REACH.toFloat()
            })
            gl.bindVertexArray(floraVao[k])
            gl.bindBuffer(Gl.ARRAY_BUFFER, f.buffer(k))
            val st = Foliage.INST * 4
            gl.enableVertexAttribArray(4); gl.vertexAttribPointer(4, 4, Gl.FLOAT, false, st, 0); gl.vertexAttribDivisor(4, 1)
            gl.enableVertexAttribArray(5); gl.vertexAttribPointer(5, 4, Gl.FLOAT, false, st, 16); gl.vertexAttribDivisor(5, 1)
            gl.enableVertexAttribArray(6); gl.vertexAttribPointer(6, 3, Gl.FLOAT, false, st, 32); gl.vertexAttribDivisor(6, 1)
            gl.drawElementsInstanced(Gl.TRIANGLES, floraCount[k], Gl.UNSIGNED_SHORT, 0, n)
        }
        gl.bindVertexArray(0)
        gl.enable(Gl.CULL_FACE)
    }

    /** Pirates and the shield bubbles (yours and theirs) that flare when hit. */
    private fun drawCombat(s: Scene, b: Body?) {
        s.cab?.let { if (it.shown && it.pos.dist(s.cam) < 8800) drawShip(s, b, what = CAB) }
        val c = s.combat ?: return
        for (pr in c.pirates) if (pr.pos.dist(s.cam) < 8500) drawShip(s, b, what = PIRATE, pirate = pr)
        if (c.missiles.isNotEmpty()) drawShip(s, b, what = MISSILES)
        if (c.bolts.isNotEmpty()) drawShip(s, b, what = BOLTS)
        val bubbles = ArrayList<Triple<V3, Frame, Float>>()
        if (c.shieldHit > 0.01f && s.shipShown) bubbles.add(Triple(s.shipPos, s.shipFrame, c.shieldHit))
        for (pr in c.pirates) if (pr.shieldHit > 0.01f) bubbles.add(Triple(pr.pos, pr.frame, pr.shieldHit))
        if (bubbles.isEmpty()) return
        val p = pShield
        gl.useProgram(p.id)
        gl.uniformMatrix4fv(p.u("uVP"), vp)
        gl.uniform1f(p.u("uEnc"), enc)
        gl.uniform1f(p.u("uTime"), (s.time % 1000.0).toFloat())
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE)
        gl.depthMask(false); gl.disable(Gl.CULL_FACE)
        gl.bindVertexArray(sphereVao)
        for ((at, f, amt) in bubbles) {
            val mine = at === s.shipPos
            gl.uniform3f(p.u("uCenter"), (at.x - s.cam.x).toFloat(), (at.y - s.cam.y).toFloat(), (at.z - s.cam.z).toFloat())
            gl.uniform3f(p.u("uAx"), (f.right.x * 7.5).toFloat(), (f.right.y * 7.5).toFloat(), (f.right.z * 7.5).toFloat())
            gl.uniform3f(p.u("uAy"), (f.up.x * 3.8).toFloat(), (f.up.y * 3.8).toFloat(), (f.up.z * 3.8).toFloat())
            gl.uniform3f(p.u("uAz"), (f.fwd.x * 8.5).toFloat(), (f.fwd.y * 8.5).toFloat(), (f.fwd.z * 8.5).toFloat())
            if (mine) gl.uniform3f(p.u("uColor"), 0.35f, 0.85f, 1.6f) else gl.uniform3f(p.u("uColor"), 1.6f, 0.45f, 0.3f)
            gl.uniform1f(p.u("uAmt"), amt)
            gl.drawElements(Gl.TRIANGLES, sphereCount, Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
        gl.depthMask(true); gl.disable(Gl.BLEND); gl.enable(Gl.CULL_FACE)
    }

    /** The star itself, its true size: a blazing sphere with a churning surface, and its corona round it. */
    private fun drawStarPass(s: Scene, aspect: Float, dist: Double) {
        val sys = s.system ?: return
        val R = sys.starRadius
        val ext = if (sys.starKind == Galaxy.STAR_HOLE) 9.0 else 4.5
        val near = safeNear(dist - R * ext, s, aspect)
        M4.perspective(proj, s.fov, aspect, near, (dist + R * ext).toFloat())
        M4.mul(vp, proj, view)
        gl.depthMask(true)
        gl.clear(Gl.DEPTH_BUFFER_BIT)
        gl.enable(Gl.DEPTH_TEST); gl.depthFunc(Gl.LEQUAL)
        gl.enable(Gl.CULL_FACE); gl.cullFace(Gl.BACK)
        gl.disable(Gl.BLEND)
        val col = sys.starColor
        val cx = (-s.cam.x).toFloat(); val cy = (-s.cam.y).toFloat(); val cz = (-s.cam.z).toFloat()
        if (sys.starKind == Galaxy.STAR_HOLE) { drawHole(s, R, cx, cy, cz); return }
        gl.useProgram(pStar.id)
        gl.uniformMatrix4fv(pStar.u("uVP"), vp)
        gl.uniform3f(pStar.u("uCenter"), cx, cy, cz)
        gl.uniform1f(pStar.u("uScale"), R.toFloat())
        gl.uniform3f(pStar.u("uColor"), col[0], col[1], col[2])
        gl.uniform1f(pStar.u("uTime"), (s.time % 10000.0).toFloat())
        gl.uniform1f(pStar.u("uEnc"), enc)
        gl.bindVertexArray(sphereVao)
        gl.drawElements(Gl.TRIANGLES, sphereCount, Gl.UNSIGNED_SHORT, 0)
        gl.bindVertexArray(0)
        // The corona: a glow round the disc, facing the camera at the star's centre (the sphere hides its middle)
        val cf = s.camFrame
        gl.useProgram(pSun.id)
        gl.uniformMatrix4fv(pSun.u("uVP"), vp)
        gl.uniform3f(pSun.u("uPos"), cx, cy, cz)
        gl.uniform3f(pSun.u("uRight"), cf.right.x.toFloat(), cf.right.y.toFloat(), cf.right.z.toFloat())
        gl.uniform3f(pSun.u("uUp"), cf.up.x.toFloat(), cf.up.y.toFloat(), cf.up.z.toFloat())
        gl.uniform1f(pSun.u("uSize"), (R * 4.0).toFloat())
        gl.uniform1f(pSun.u("uDisk"), 0.25f)
        gl.uniform1f(pSun.u("uGlow"), 1.6f)
        gl.uniform1f(pSun.u("uTime"), s.time.toFloat())
        gl.uniform3f(pSun.u("uColor"), col[0], col[1], col[2])
        gl.uniform1f(pSun.u("uEnc"), enc)
        gl.depthMask(false)
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE)
        gl.disable(Gl.CULL_FACE)
        gl.bindVertexArray(sunVao)
        gl.drawArrays(Gl.TRIANGLE_STRIP, 0, 4)
        gl.bindVertexArray(0)
        gl.depthMask(true); gl.disable(Gl.BLEND); gl.enable(Gl.CULL_FACE)
    }

    /**
     * A black hole: a perfectly black sphere, its glowing disc of infalling gas (hot white-blue inside, red at the
     * rim, brighter on the side swinging toward you), the far side of the disc bent up over the top and round
     * the bottom by its gravity, and a faint glow.
     */
    private fun drawHole(s: Scene, R: Double, cx: Float, cy: Float, cz: Float) {
        // The horizon: black, and hiding what's behind it
        gl.useProgram(pStar.id)
        gl.uniformMatrix4fv(pStar.u("uVP"), vp)
        gl.uniform3f(pStar.u("uCenter"), cx, cy, cz)
        gl.uniform1f(pStar.u("uScale"), R.toFloat())
        gl.uniform3f(pStar.u("uColor"), 0f, 0f, 0f)
        gl.uniform1f(pStar.u("uHole"), 1f)
        gl.uniform1f(pStar.u("uEnc"), enc)
        gl.bindVertexArray(sphereVao)
        gl.drawElements(Gl.TRIANGLES, sphereCount, Gl.UNSIGNED_SHORT, 0)
        gl.uniform1f(pStar.u("uHole"), 0f)
        // The disc, tilted a little, and its bent-over image facing the camera
        val p = pDisk
        gl.useProgram(p.id)
        gl.uniformMatrix4fv(p.u("uVP"), vp)
        gl.uniform3f(p.u("uCenter"), cx, cy, cz)
        gl.uniform1f(p.u("uTime"), (s.time % 10000.0).toFloat())
        gl.uniform1f(p.u("uEnc"), enc)
        // (the Rift's gas burns violet and blue-white)
        val rift = s.system?.rift == true
        gl.uniform1f(p.u("uRift"), if (rift) 1f else 0f)
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE)
        gl.depthMask(false); gl.disable(Gl.CULL_FACE)
        gl.enable(Gl.DEPTH_TEST); gl.depthFunc(Gl.LEQUAL)
        val nrm = V3(0.18, 1.0, 0.12).norm()
        val ax = V3().cross(nrm, V3(0.0, 0.0, 1.0)).norm()
        val az = V3().cross(ax, nrm).norm()
        // (the camera's position across the disc, for which side is coming toward you)
        val toCam = V3(-cx.toDouble(), -cy.toDouble(), -cz.toDouble()).norm()
        fun disc(a: V3, b: V3, inner: Double, outer: Double, k: Float, lensed: Float) {
            gl.uniform3f(p.u("uAx"), a.x.toFloat(), a.y.toFloat(), a.z.toFloat())
            gl.uniform3f(p.u("uAz"), b.x.toFloat(), b.y.toFloat(), b.z.toFloat())
            gl.uniform1f(p.u("uInner"), (inner * R).toFloat()); gl.uniform1f(p.u("uOuter"), (outer * R).toFloat())
            gl.uniform1f(p.u("uBright"), k)
            gl.uniform1f(p.u("uLensed"), lensed)
            gl.uniform3f(p.u("uView"), toCam.dot(a).toFloat(), toCam.dot(b).toFloat(), 0f)
            gl.bindVertexArray(diskVao)
            gl.drawElements(Gl.TRIANGLES, diskCount, Gl.UNSIGNED_SHORT, 0)
        }
        disc(ax, az, 2.3, 7.5, 1f, 0f)
        val cf = s.camFrame
        disc(V3(cf.right.x, cf.right.y, cf.right.z), V3(cf.up.x, cf.up.y, cf.up.z), 1.02, 2.4, 0.55f, 1f)
        gl.bindVertexArray(0)
        // A soft glow round it all
        gl.useProgram(pSun.id)
        gl.uniformMatrix4fv(pSun.u("uVP"), vp)
        gl.uniform3f(pSun.u("uPos"), cx, cy, cz)
        gl.uniform3f(pSun.u("uRight"), cf.right.x.toFloat(), cf.right.y.toFloat(), cf.right.z.toFloat())
        gl.uniform3f(pSun.u("uUp"), cf.up.x.toFloat(), cf.up.y.toFloat(), cf.up.z.toFloat())
        gl.uniform1f(pSun.u("uSize"), (R * 9.0).toFloat())
        gl.uniform1f(pSun.u("uDisk"), 0.11f)
        gl.uniform1f(pSun.u("uGlow"), 0.5f)
        gl.uniform1f(pSun.u("uTime"), s.time.toFloat())
        if (rift) gl.uniform3f(pSun.u("uColor"), 0.36f, 0.24f, 0.62f) else gl.uniform3f(pSun.u("uColor"), 0.5f, 0.35f, 0.25f)
        gl.uniform1f(pSun.u("uEnc"), enc)
        gl.bindVertexArray(sunVao)
        gl.drawArrays(Gl.TRIANGLE_STRIP, 0, 4)
        gl.bindVertexArray(0)
        gl.depthMask(true); gl.disable(Gl.BLEND); gl.enable(Gl.CULL_FACE)
    }

    /** The station in a depth range of its own. */
    private fun drawStationPass(s: Scene, aspect: Float, dist: Double) {
        val near = min(max(0.5, (dist - 200) * 0.5).toFloat(), safeNear(dist - 200, s, aspect, 0.5))
        M4.perspective(proj, s.fov, aspect, near, (dist + 200).toFloat())
        M4.mul(vp, proj, view)
        gl.depthMask(true)
        gl.clear(Gl.DEPTH_BUFFER_BIT)
        drawShip(s, null, what = STATION)
    }

    /** The system's vast dust cloud, if it has one: glowing gas over the stars (drawn before the worlds, which stand in front of it). */
    private fun drawNebula(s: Scene, aspect: Float) {
        val nb = s.system?.nebula ?: return
        val cx = nb.x - s.cam.x; val cy = nb.y - s.cam.y; val cz = nb.z - s.cam.z
        val dist = sqrt(cx * cx + cy * cy + cz * cz)
        M4.perspective(proj, s.fov, aspect, 100f, (dist + nb.radius * 1.2).toFloat())
        M4.mul(vp, proj, view)
        gl.disable(Gl.DEPTH_TEST); gl.depthMask(false)
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
        gl.enable(Gl.CULL_FACE); gl.cullFace(Gl.FRONT)
        val p = pNebula
        gl.useProgram(p.id)
        gl.uniformMatrix4fv(p.u("uVP"), vp)
        gl.uniform1f(p.u("uScale"), nb.radius.toFloat())
        gl.uniform3f(p.u("uCenter"), cx.toFloat(), cy.toFloat(), cz.toFloat())
        gl.uniform1f(p.u("uRadius"), nb.radius.toFloat())
        gl.uniform3f(p.u("uColA"), nb.colA[0], nb.colA[1], nb.colA[2])
        gl.uniform3f(p.u("uColB"), nb.colB[0], nb.colB[1], nb.colB[2])
        gl.uniform1f(p.u("uSeed"), nb.seed)
        gl.uniform1f(p.u("uBright"), 1.5f)
        gl.uniform1f(p.u("uDust"), 0f)
        gl.uniform1f(p.u("uEnc"), enc)
        gl.activeTexture(Gl.TEXTURE0 + 2); gl.bindTexture(Gl.TEXTURE_CUBE_MAP, noiseCube)
        gl.uniform1i(p.u("uNoiseCube"), 2)
        gl.activeTexture(Gl.TEXTURE0)
        gl.bindVertexArray(sphereVao)
        gl.drawElements(Gl.TRIANGLES, sphereCount, Gl.UNSIGNED_SHORT, 0)
        gl.bindVertexArray(0)
        gl.cullFace(Gl.BACK); gl.disable(Gl.BLEND); gl.depthMask(true)
    }

    /** Dust clouds in the system: the same raymarched volume, softer, and you can fly through them. */
    private fun drawDust(s: Scene, aspect: Float) {
        val clouds = s.system?.dust ?: return
        if (clouds.isEmpty()) return
        gl.disable(Gl.DEPTH_TEST); gl.depthMask(false)
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
        gl.enable(Gl.CULL_FACE); gl.cullFace(Gl.FRONT)
        val p = pNebula
        gl.useProgram(p.id)
        gl.uniform1f(p.u("uDust"), 1f)
        gl.uniform1f(p.u("uBright"), 1.7f)
        gl.uniform1f(p.u("uEnc"), enc)
        gl.activeTexture(Gl.TEXTURE0 + 2); gl.bindTexture(Gl.TEXTURE_CUBE_MAP, noiseCube)
        gl.uniform1i(p.u("uNoiseCube"), 2)
        gl.activeTexture(Gl.TEXTURE0)
        gl.bindVertexArray(sphereVao)
        for (nb in clouds) {
            val cx = nb.x - s.cam.x; val cy = nb.y - s.cam.y; val cz = nb.z - s.cam.z
            val dist = sqrt(cx * cx + cy * cy + cz * cz)
            if (dist > nb.radius * 3.2) continue
            M4.perspective(proj, s.fov, aspect, 80f, (dist + nb.radius * 1.3).toFloat().coerceAtLeast(500f))
            M4.mul(vp, proj, view)
            gl.uniformMatrix4fv(p.u("uVP"), vp)
            gl.uniform1f(p.u("uScale"), nb.radius.toFloat())
            gl.uniform3f(p.u("uCenter"), cx.toFloat(), cy.toFloat(), cz.toFloat())
            gl.uniform1f(p.u("uRadius"), nb.radius.toFloat())
            gl.uniform3f(p.u("uColA"), nb.colA[0], nb.colA[1], nb.colA[2])
            gl.uniform3f(p.u("uColB"), nb.colB[0], nb.colB[1], nb.colB[2])
            gl.uniform1f(p.u("uSeed"), nb.seed)
            gl.drawElements(Gl.TRIANGLES, sphereCount, Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
        gl.uniform1f(p.u("uDust"), 0f)
        gl.cullFace(Gl.BACK); gl.disable(Gl.BLEND); gl.depthMask(true)
    }

    /** The system's gas giant, if it has one, and its rings: its own pass with a depth range that fits it. */
    private fun drawGiantPass(s: Scene, aspect: Float, gs: GiantSpec, dist: Double) {
        val reach = gs.radius * (if (gs.rings) 2.4 else 1.05)
        // (the nearest of it: the cloud tops, or the rings, which can be much nearer when you're among them)
        var closest = dist - gs.radius * 1.02
        if (gs.rings) {
            val rx = s.cam.x - gs.x; val ry = s.cam.y - gs.y; val rz = s.cam.z - gs.z
            val h = rx * RING_AXIS.x + ry * RING_AXIS.y + rz * RING_AXIS.z
            val rho = sqrt(max(0.0, rx * rx + ry * ry + rz * rz - h * h))
            val edge = rho.coerceIn(gs.radius * 1.35, gs.radius * 2.3)
            closest = min(closest, sqrt(h * h + (rho - edge) * (rho - edge)))
        }
        M4.perspective(proj, s.fov, aspect, safeNear(closest, s, aspect), (dist + reach).toFloat())
        M4.mul(vp, proj, view)
        gl.depthMask(true); gl.clear(Gl.DEPTH_BUFFER_BIT)
        gl.enable(Gl.DEPTH_TEST); gl.depthFunc(Gl.LEQUAL)
        gl.enable(Gl.CULL_FACE); gl.cullFace(Gl.BACK); gl.disable(Gl.BLEND)
        val cx = (gs.x - s.cam.x).toFloat(); val cy = (gs.y - s.cam.y).toFloat(); val cz = (gs.z - s.cam.z).toFloat()
        val gl0 = sqrt(gs.x * gs.x + gs.y * gs.y + gs.z * gs.z)
        val sx = (-gs.x / gl0).toFloat(); val sy = (-gs.y / gl0).toFloat(); val sz = (-gs.z / gl0).toFloat()
        val c = s.system!!.starColor
        val p = pGiant
        gl.useProgram(p.id)
        gl.uniformMatrix4fv(p.u("uVP"), vp)
        gl.uniform1f(p.u("uScale"), gs.radius.toFloat())
        gl.uniform3f(p.u("uCenter"), cx, cy, cz)
        gl.uniform3f(p.u("uColA"), gs.colA[0], gs.colA[1], gs.colA[2])
        gl.uniform3f(p.u("uColB"), gs.colB[0], gs.colB[1], gs.colB[2])
        gl.uniform3f(p.u("uSunDir"), sx, sy, sz)
        gl.uniform3f(p.u("uSunCol"), c[0] * SUN, c[1] * SUN, c[2] * SUN)
        gl.uniform1f(p.u("uSeed"), gs.seed)
        gl.uniform1f(p.u("uTime"), (s.time % 100000.0).toFloat())
        gl.uniform1f(p.u("uEnc"), enc)
        gl.activeTexture(Gl.TEXTURE0 + 2); gl.bindTexture(Gl.TEXTURE_CUBE_MAP, noiseCube)
        gl.uniform1i(p.u("uNoiseCube"), 2)
        gl.activeTexture(Gl.TEXTURE0)
        gl.bindVertexArray(sphereVao)
        gl.drawElements(Gl.TRIANGLES, sphereCount, Gl.UNSIGNED_SHORT, 0)
        if (gs.rings) {
            gl.disable(Gl.CULL_FACE)
            gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
            gl.depthMask(false)
            gl.useProgram(pRing.id)
            gl.uniformMatrix4fv(pRing.u("uVP"), vp)
            gl.uniform3f(pRing.u("uCenter"), cx, cy, cz)
            val ax = RING_AXIS
            val u = V3().cross(ax, V3(0.0, 0.0, 1.0)).norm()
            val v = V3().cross(u, ax).norm()
            gl.uniformMatrix3fv(pRing.u("uBasis"), floatArrayOf(u.x.toFloat(), u.y.toFloat(), u.z.toFloat(), ax.x.toFloat(), ax.y.toFloat(), ax.z.toFloat(), v.x.toFloat(), v.y.toFloat(), v.z.toFloat()))
            gl.uniform1f(pRing.u("uOut"), (gs.radius * 2.3).toFloat())
            gl.uniform1f(pRing.u("uIn"), (gs.radius * 1.35).toFloat())
            gl.uniform1f(pRing.u("uPR"), gs.radius.toFloat())
            gl.uniform3f(pRing.u("uSunDir"), sx, sy, sz)
            gl.uniform3f(pRing.u("uSunCol"), c[0] * SUN, c[1] * SUN, c[2] * SUN)
            gl.uniform3f(pRing.u("uRingCol"), gs.colA[0], gs.colA[1], gs.colA[2])
            gl.uniform1f(pRing.u("uSeed"), gs.seed * 0.37f)
            gl.uniform1f(pRing.u("uEnc"), enc)
            gl.bindVertexArray(ringVao)
            gl.drawElements(Gl.TRIANGLES, ringCount, Gl.UNSIGNED_SHORT, 0)
            gl.depthMask(true); gl.disable(Gl.BLEND)
        }
        gl.bindVertexArray(0)
        gl.enable(Gl.CULL_FACE)
    }

    /** A battleship far off: drawn on its own, with a depth range that fits its four kilometres. */
    private fun drawBattleshipPass(s: Scene, aspect: Float, dist: Double) {
        val near = safeNear(dist - Combat.BS_HALF_LEN * 1.1, s, aspect)
        M4.perspective(proj, s.fov, aspect, near, (dist + Combat.BS_HALF_LEN * 1.1).toFloat())
        M4.mul(vp, proj, view)
        gl.depthMask(true)
        gl.clear(Gl.DEPTH_BUFFER_BIT)
        drawShip(s, s.near, what = BATTLESHIP)
        drawReactorShield(s)
    }

    /** The battleship's reactor shield (while its turrets still stand): a dim bubble that flares when hit. */
    private fun drawReactorShield(s: Scene) {
        val bs = s.combat?.battleship ?: return
        val r = bs.reactor
        if (bs.exposed || !r.alive || bs.dying >= 0) return
        val p = pShield
        gl.useProgram(p.id)
        gl.uniformMatrix4fv(p.u("uVP"), vp)
        gl.uniform1f(p.u("uEnc"), enc)
        gl.uniform1f(p.u("uTime"), (s.time % 1000.0).toFloat())
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE)
        gl.depthMask(false); gl.disable(Gl.CULL_FACE)
        gl.bindVertexArray(sphereVao)
        val f = bs.frame; val k = Combat.REACTOR_R * 1.5
        gl.uniform3f(p.u("uCenter"), (r.pos.x - s.cam.x).toFloat(), (r.pos.y - s.cam.y).toFloat(), (r.pos.z - s.cam.z).toFloat())
        gl.uniform3f(p.u("uAx"), (f.right.x * k).toFloat(), (f.right.y * k).toFloat(), (f.right.z * k).toFloat())
        gl.uniform3f(p.u("uAy"), (f.up.x * k).toFloat(), (f.up.y * k).toFloat(), (f.up.z * k).toFloat())
        gl.uniform3f(p.u("uAz"), (f.fwd.x * k).toFloat(), (f.fwd.y * k).toFloat(), (f.fwd.z * k).toFloat())
        gl.uniform3f(p.u("uColor"), 1.6f, 0.5f, 0.3f)
        gl.uniform1f(p.u("uAmt"), 0.35f + 0.65f * r.hit)
        gl.drawElements(Gl.TRIANGLES, sphereCount, Gl.UNSIGNED_SHORT, 0)
        gl.bindVertexArray(0)
        gl.depthMask(true); gl.disable(Gl.BLEND); gl.enable(Gl.CULL_FACE)
    }

    private fun drawShip(s: Scene, b: Body?, what: Int = SHIP, pirate: Pirate? = null) {
        val at = when (what) { GUN, DEPOSITS, ROCKS, CREATURES, MISSILES, BOLTS, PLACES -> s.cam; STATION -> s.stationPos; PIRATE -> pirate!!.pos; BATTLESHIP -> s.combat!!.battleship!!.pos; CAB -> s.cab!!.pos; CORVETTE -> s.corvettePos; else -> s.shipPos }
        val sunCol = sunAt(s, at, b?.takeIf { it.spec.hasAir && it.altitude(at) < it.spec.airHeight })
        // Light from the sky round the ship (or from nearly nothing, out in space)
        val amb = FloatArray(3); val gnd = FloatArray(3)
        val sunDir: V3
        if (b != null) {
            sunDir = b.sunDir
            val air = b.altitude(at) < b.spec.airHeight * 1.5
            if (air && b.spec.hasAir) {
                val sl = skyLight(s, b)
                val up = V3(at.x - b.pos.x, at.y - b.pos.y, at.z - b.pos.z).norm()
                val day = smoothF(-0.2f, 0.25f, up.dot(sunDir).toFloat())
                for (k in 0..2) { amb[k] = sl[k] * day * 0.6f + 0.015f; gnd[k] = (b.spec.low[k] * 0.6f + 0.1f) * sl[k] * day * 0.5f + 0.01f }
            } else for (k in 0..2) { amb[k] = 0.02f; gnd[k] = 0.01f }
        } else {
            sunDir = V3(-at.x, -at.y, -at.z).norm()
            for (k in 0..2) { amb[k] = 0.02f; gnd[k] = 0.01f }
        }
        val inAirAmt = if (b != null && b.spec.hasAir) (1.0 - clampD(b.altitude(at) / b.spec.airHeight, 0.0, 1.0)).toFloat() else 0f
        when (what) {
            GUN -> ship.drawGun(gl, pShip, vp, s, sunDir, sunCol, amb, gnd, inAirAmt, skyCube, enc)
            STATION -> ship.drawStation(gl, pShip, vp, s, sunDir, sunCol, amb, gnd, skyCube, enc)
            PIRATE -> ship.drawPirate(gl, pShip, vp, s, pirate!!, sunDir, sunCol, amb, gnd, skyCube, enc)
            CAB -> ship.drawCab(gl, pShip, vp, s, s.cab!!, sunDir, sunCol, amb, gnd, skyCube, enc)
            MISSILES -> ship.drawMissiles(gl, pShip, vp, s, s.combat!!.missiles, sunDir, sunCol, amb, gnd, skyCube, enc)
            BOLTS -> ship.drawBolts(gl, pShip, vp, s, s.combat!!.bolts, sunDir, sunCol, amb, gnd, skyCube, enc)
            ROCKS -> ship.drawRocks(gl, pShip, vp, s, s.rocks.filter { sphereVisible(it.pos.x - s.cam.x, it.pos.y - s.cam.y, it.pos.z - s.cam.z, it.r * 1.2) }, sunDir, sunCol, amb, gnd, skyCube, enc)
            BATTLESHIP -> { ship.drawBattleship(gl, pShip, vp, s, s.combat!!.battleship!!, sunDir, sunCol, amb, gnd, skyCube, enc); drawReactorShield(s) }
            DEPOSITS -> if (b != null) ship.drawDeposits(gl, pShip, vp, s, b, sunDir, sunCol, amb, gnd, inAirAmt, skyCube, enc)
            PLACES -> if (b != null) ship.drawPlaces(gl, pShip, vp, s, b, sunDir, sunCol, amb, gnd, inAirAmt, skyCube, enc)
            CREATURES -> { val fa = b?.fauna; if (b != null && fa != null) ship.drawCreatures(gl, pShip, pSkin, vp, s, b, fa, sunDir, sunCol, amb, gnd, skyCube, enc) { x, y, z, r -> sphereVisible(x, y, z, r) } }
            CORVETTE -> ship.drawCorvette(gl, pShip, vp, s, s.corvettePos, s.corvetteFrame, sunDir, sunCol, amb, gnd, skyCube, enc)
            else -> if (s.corvetteFly) ship.drawCorvette(gl, pShip, vp, s, s.shipPos, s.shipFrame, sunDir, sunCol, amb, gnd, skyCube, enc)
                else ship.draw(gl, pShip, vp, s, sunDir, sunCol, amb, gnd, inAirAmt, skyCube, enc)
        }
    }

    // ---- Shadows and reflections (drawn before the scene, each frame) ----

    /** The sun's shadow map round the camera and a face of the sky's reflection map; then tells the shaders. */
    private fun extras(s: Scene) {
        shadowOn = false; envAirOn = false
        val b = s.near
        if (b != null) {
            val rx = b.pos.x - s.cam.x; val ry = b.pos.y - s.cam.y; val rz = b.pos.z - s.cam.z
            val alt = b.altitude(s.cam)
            if (shadowSize > 0 && alt < 1500) drawShadowMap(s, b, rx, ry, rz, alt)
            if (airReflections && b.spec.hasAir && alt < b.spec.airHeight) updateEnvAir(s, b, rx, ry, rz)
        }
        // (bound every frame, on or off, so these never share a texture unit with another kind of picture)
        gl.activeTexture(Gl.TEXTURE0 + 6); gl.bindTexture(Gl.TEXTURE_2D, if (shadowOn) shadowTex else noShadowTex)
        gl.activeTexture(Gl.TEXTURE0 + 7); gl.bindTexture(Gl.TEXTURE_CUBE_MAP, if (envAirOn) envAir else skyCube)
        gl.activeTexture(Gl.TEXTURE0)
        for (p in arrayOf(pTerrain, pFoliage, pShip, pSkin)) {
            gl.useProgram(p.id)
            gl.uniform1i(p.u("uShadow"), 6)
            gl.uniform1i(p.u("uEnvAir"), 7)
            gl.uniform1f(p.u("uShadowOn"), if (shadowOn) 1f else 0f)
            gl.uniform1f(p.u("uEnvAirOn"), if (envAirOn) 1f else 0f)
            gl.uniformMatrix4fv(p.u("uShadowVP"), shadowVP)
            gl.uniform1f(p.u("uShadowTexel"), shadowTexel)
            gl.uniform1f(p.u("uShadowUV"), 1f / max(1, shadowMade))
        }
    }

    private fun depthTexture(n: Int): Int {
        val t = gl.genTexture()
        gl.bindTexture(Gl.TEXTURE_2D, t)
        gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.DEPTH_COMPONENT24, n, n, Gl.DEPTH_COMPONENT, Gl.UNSIGNED_INT, if (n <= 4) ByteBuffer.allocateDirect(n * n * 4).order(ByteOrder.nativeOrder()).apply { asIntBuffer().put(IntArray(n * n) { -1 }) } else null)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MIN_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MAG_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_S, Gl.CLAMP_TO_EDGE)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_T, Gl.CLAMP_TO_EDGE)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_COMPARE_MODE, Gl.COMPARE_REF_TO_TEXTURE)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_COMPARE_FUNC, Gl.LEQUAL)
        return t
    }

    /** Ground, plants, rocks and the ship near the camera, as the sun sees them: only how far each texel's surface is. */
    private fun drawShadowMap(s: Scene, b: Body, rx: Double, ry: Double, rz: Double, alt: Double) {
        val L = b.sunDir
        val cr = sqrt(rx * rx + ry * ry + rz * rz)
        if ((-rx * L.x - ry * L.y - rz * L.z) / cr < -0.08) return      // the sun's down
        val size = shadowSize
        if (shadowTex == 0 || shadowMade != size) {
            if (shadowTex != 0) gl.deleteTexture(shadowTex)
            if (shadowFb == 0) shadowFb = gl.genFramebuffer()
            shadowTex = depthTexture(size)
            gl.bindFramebuffer(shadowFb)
            gl.framebufferTexture2D(Gl.DEPTH_ATTACHMENT, Gl.TEXTURE_2D, shadowTex, 0)
            shadowMade = size
            // A phone that can't draw into a depth picture keeps the soft shadow under the ship instead
            if (gl.checkFramebufferStatus() != Gl.FRAMEBUFFER_COMPLETE) { shadowSize = 0; gl.bindFramebuffer(0); return }
        }
        // How much ground it covers: close round you on foot, wider from the ship
        val R = when { s.onFoot -> 42.0; s.shipNearGround -> 85.0; else -> 140.0 + alt * 0.12 }
        val D = 700.0
        val f = s.camFrame.fwd
        var cx = f.x * R * 0.5; var cy = f.y * R * 0.5; var cz = f.z * R * 0.5
        // The map's axes, across and up as the sun sees it
        val ref = if (abs(L.y) < 0.9) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)
        val ax = V3().cross(V3(-L.x, -L.y, -L.z), ref).norm()
        val ay = V3().cross(ax, V3(-L.x, -L.y, -L.z)).norm()
        // Snapped to whole texels (measured from the planet's middle), so shadow edges don't crawl as you move
        val texel = 2 * R / size
        val px = cx - rx; val py = cy - ry; val pz = cz - rz
        val a = px * ax.x + py * ax.y + pz * ax.z; val bq = px * ay.x + py * ay.y + pz * ay.z
        val da = floor(a / texel) * texel - a; val db = floor(bq / texel) * texel - bq
        cx += ax.x * da + ay.x * db; cy += ax.y * da + ay.y * db; cz += ax.z * da + ay.z * db
        val m = shadowVP
        m[0] = (ax.x / R).toFloat(); m[4] = (ax.y / R).toFloat(); m[8] = (ax.z / R).toFloat(); m[12] = (-(cx * ax.x + cy * ax.y + cz * ax.z) / R).toFloat()
        m[1] = (ay.x / R).toFloat(); m[5] = (ay.y / R).toFloat(); m[9] = (ay.z / R).toFloat(); m[13] = (-(cx * ay.x + cy * ay.y + cz * ay.z) / R).toFloat()
        m[2] = (-L.x / D).toFloat(); m[6] = (-L.y / D).toFloat(); m[10] = (-L.z / D).toFloat(); m[14] = ((cx * L.x + cy * L.y + cz * L.z) / D).toFloat()
        m[3] = 0f; m[7] = 0f; m[11] = 0f; m[15] = 1f

        gl.bindFramebuffer(shadowFb)
        gl.viewport(0, 0, size, size)
        gl.enable(Gl.DEPTH_TEST); gl.depthFunc(Gl.LEQUAL); gl.depthMask(true)
        gl.clear(Gl.DEPTH_BUFFER_BIT)
        gl.disable(Gl.BLEND); gl.disable(Gl.CULL_FACE)
        // The ground: only patches the map covers
        val p = pTerrainSh
        gl.useProgram(p.id)
        gl.uniformMatrix4fv(p.u("uVP"), m)
        val loc = p.u("uChunkCam")
        for (c in b.terrain.drawList) {
            val qx = c.cx + rx - cx; val qy = c.cy + ry - cy; val qz = c.cz + rz - cz
            val reach = R + c.bound
            if (abs(qx * ax.x + qy * ax.y + qz * ax.z) > reach || abs(qx * ay.x + qy * ay.y + qz * ay.z) > reach) continue
            gl.uniform3f(loc, (c.cx + rx).toFloat(), (c.cy + ry).toFloat(), (c.cz + rz).toFloat())
            gl.bindVertexArray(c.vao)
            gl.drawElements(Gl.TRIANGLES, Terrain.INDICES.size, Gl.UNSIGNED_SHORT, 0)
        }
        // Trees, bushes and rocks (grass is too small to bother)
        val fo = b.foliage
        if (fo != null && fo.shown && alt < Foliage.MAX_ALT) {
            val q = pFoliageSh
            gl.useProgram(q.id)
            gl.uniformMatrix4fv(q.u("uVP"), m)
            gl.uniform3f(q.u("uOrigin"), (rx + fo.ox).toFloat(), (ry + fo.oy).toFloat(), (rz + fo.oz).toFloat())
            gl.uniform1f(q.u("uTime"), (s.time % 10000.0).toFloat())
            val st = Foliage.INST * 4
            for (k in 0 until FloraModel.COUNT) {
                if (k == FloraModel.GRASS) continue
                // (close round you on foot, trees far off can't reach the map)
                if (R < 50 && FloraModel.isFar(k)) continue
                val n = fo.counts[k]
                if (n == 0 || fo.buffer(k) == 0) continue
                gl.bindVertexArray(floraVao[k])
                gl.bindBuffer(Gl.ARRAY_BUFFER, fo.buffer(k))
                gl.enableVertexAttribArray(4); gl.vertexAttribPointer(4, 4, Gl.FLOAT, false, st, 0); gl.vertexAttribDivisor(4, 1)
                gl.enableVertexAttribArray(5); gl.vertexAttribPointer(5, 4, Gl.FLOAT, false, st, 16); gl.vertexAttribDivisor(5, 1)
                gl.enableVertexAttribArray(6); gl.vertexAttribPointer(6, 3, Gl.FLOAT, false, st, 32); gl.vertexAttribDivisor(6, 1)
                gl.drawElementsInstanced(Gl.TRIANGLES, floraCount[k], Gl.UNSIGNED_SHORT, 0, n)
            }
        }
        gl.bindVertexArray(0)
        // Animals
        b.fauna?.let { fa -> val none = FloatArray(3); ship.drawCreatures(gl, pShipSh, pSkinSh, m, s, b, fa, L, none, none, none, skyCube, enc) { _, _, _, _ -> true } }
        // The ship
        if (s.shipShown && s.near === b && (s.shipNearGround || s.onFoot)) {
            val none = FloatArray(3)
            ship.draw(gl, pShipSh, m, s, L, none, none, none, 0f, skyCube, enc)
        }
        gl.disable(Gl.CULL_FACE)
        shadowTexel = texel.toFloat()
        shadowOn = true
    }

    /** One face (of six, in turn) of a small map of the sky and clouds round the camera, for reflections. */
    private fun updateEnvAir(s: Scene, b: Body, rx: Double, ry: Double, rz: Double) {
        if (envAir == 0) {
            envAir = gl.genTexture()
            gl.activeTexture(Gl.TEXTURE0 + 7)
            gl.bindTexture(Gl.TEXTURE_CUBE_MAP, envAir)
            for (f in 0 until 6) {
                if (colorFormat == Gl.RGBA16F) gl.texImage2D(Gl.TEXTURE_CUBE_MAP_POSITIVE_X + f, 0, Gl.RGBA16F, ENV_AIR, ENV_AIR, Gl.RGBA, Gl.HALF_FLOAT, null)
                else gl.texImage2D(Gl.TEXTURE_CUBE_MAP_POSITIVE_X + f, 0, Gl.RGB10_A2, ENV_AIR, ENV_AIR, Gl.RGBA, Gl.UNSIGNED_INT_2_10_10_10_REV, null)
            }
            gl.texParameteri(Gl.TEXTURE_CUBE_MAP, Gl.TEXTURE_MIN_FILTER, Gl.LINEAR_MIPMAP_LINEAR)
            gl.texParameteri(Gl.TEXTURE_CUBE_MAP, Gl.TEXTURE_MAG_FILTER, Gl.LINEAR)
            gl.texParameteri(Gl.TEXTURE_CUBE_MAP, Gl.TEXTURE_WRAP_S, Gl.CLAMP_TO_EDGE)
            gl.texParameteri(Gl.TEXTURE_CUBE_MAP, Gl.TEXTURE_WRAP_T, Gl.CLAMP_TO_EDGE)
            gl.texParameteri(Gl.TEXTURE_CUBE_MAP, Gl.TEXTURE_WRAP_R, Gl.CLAMP_TO_EDGE)
            gl.generateMipmap(Gl.TEXTURE_CUBE_MAP)
            gl.activeTexture(Gl.TEXTURE0)
            envAirFb = gl.genFramebuffer()
            gl.bindFramebuffer(envAirFb)
            gl.framebufferTexture2D(Gl.COLOR_ATTACHMENT0, Gl.TEXTURE_CUBE_MAP_POSITIVE_X, envAir, 0)
            if (gl.checkFramebufferStatus() != Gl.FRAMEBUFFER_COMPLETE) { airReflections = false; gl.bindFramebuffer(0); return }
        }
        if (envAirBody !== b) { envAirBody = b; envAirReady = false; envAirFace = 0 }
        val f = envAirFace
        gl.bindFramebuffer(envAirFb)
        gl.framebufferTexture2D(Gl.COLOR_ATTACHMENT0, Gl.TEXTURE_CUBE_MAP_POSITIVE_X + f, envAir, 0)
        gl.viewport(0, 0, ENV_AIR, ENV_AIR)
        gl.clearColor(0f, 0f, 0f, 1f)
        gl.clear(Gl.COLOR_BUFFER_BIT)
        gl.disable(Gl.DEPTH_TEST); gl.depthMask(false)
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE_MINUS_SRC_ALPHA)
        gl.enable(Gl.CULL_FACE)
        val dist = sqrt(rx * rx + ry * ry + rz * rz)
        M4.perspective(faceProj, (PI / 2).toFloat(), 1f, 1f, (dist + b.airTop * 1.05).toFloat())
        val fd = FACE_DIR[f]; val fu = FACE_UP[f]
        val fwd = V3(fd[0], fd[1], fd[2])
        val right = V3().cross(fwd, V3(fu[0], fu[1], fu[2])).norm()
        val up = V3().cross(right, fwd)
        M4.view(faceView, right, up, fwd)
        M4.mul(faceVP, faceProj, faceView)
        // The air, then the clouds
        gl.cullFace(Gl.FRONT)
        gl.useProgram(pSky.id)
        gl.uniformMatrix4fv(pSky.u("uVP"), faceVP)
        gl.uniform1f(pSky.u("uScale"), (b.airTop * 1.002).toFloat())
        gl.uniform3f(pSky.u("uCenter"), rx.toFloat(), ry.toFloat(), rz.toFloat())
        air(pSky, s, b, rx, ry, rz)
        gl.bindVertexArray(sphereVao)
        gl.drawElements(Gl.TRIANGLES, sphereCount, Gl.UNSIGNED_SHORT, 0)
        drawClouds(s, b, rx, ry, rz, faceVP, skyLight(s, b))
        gl.bindVertexArray(0)
        gl.disable(Gl.BLEND); gl.cullFace(Gl.BACK); gl.depthMask(true)
        envAirFace = (f + 1) % 6
        if (f == 5) {
            gl.bindFramebuffer(0)
            gl.activeTexture(Gl.TEXTURE0 + 7)
            gl.bindTexture(Gl.TEXTURE_CUBE_MAP, envAir)
            gl.generateMipmap(Gl.TEXTURE_CUBE_MAP)
            gl.activeTexture(Gl.TEXTURE0)
            envAirReady = true
        }
        envAirOn = envAirReady
    }

    private fun post(s: Scene) {
        gl.disable(Gl.DEPTH_TEST); gl.disable(Gl.CULL_FACE); gl.disable(Gl.BLEND); gl.depthMask(false)
        gl.useProgram(pPost.id)
        gl.uniform1i(pPost.u("uTex"), 0)
        gl.uniform1f(pPost.u("uEnc"), enc)
        gl.uniform1f(pPost.u("uDec"), 1f / enc)
        gl.uniform1f(pPost.u("uThreshold"), 1.5f / max(0.3f, exposure))
        gl.bindVertexArray(quadVao)
        gl.activeTexture(Gl.TEXTURE0)
        var src = sceneTex; var sw = fbW; var sh = fbH
        for (i in 0 until BLOOM) {
            gl.bindFramebuffer(bloomFb[i])
            gl.viewport(0, 0, bloomW[i], bloomH[i])
            gl.bindTexture(Gl.TEXTURE_2D, src)
            gl.uniform1i(pPost.u("uStep"), if (i == 0) 0 else 1)
            gl.uniform2f(pPost.u("uTexel"), 1f / sw, 1f / sh)
            gl.drawArrays(Gl.TRIANGLES, 0, 3)
            src = bloomTex[i]; sw = bloomW[i]; sh = bloomH[i]
        }
        // Back up the chain, each level added onto the next larger
        gl.enable(Gl.BLEND); gl.blendFunc(Gl.ONE, Gl.ONE)
        gl.uniform1i(pPost.u("uStep"), 2)
        for (i in BLOOM - 1 downTo 1) {
            gl.bindFramebuffer(bloomFb[i - 1])
            gl.viewport(0, 0, bloomW[i - 1], bloomH[i - 1])
            gl.bindTexture(Gl.TEXTURE_2D, bloomTex[i])
            gl.uniform2f(pPost.u("uTexel"), 1f / bloomW[i], 1f / bloomH[i])
            gl.drawArrays(Gl.TRIANGLES, 0, 3)
        }
        gl.disable(Gl.BLEND)
        // To the screen
        gl.bindFramebuffer(0)
        gl.viewport(0, 0, width, height)
        gl.useProgram(pFinal.id)
        gl.activeTexture(Gl.TEXTURE0); gl.bindTexture(Gl.TEXTURE_2D, sceneTex)
        gl.uniform1i(pFinal.u("uScene"), 0)
        gl.activeTexture(Gl.TEXTURE0 + 1); gl.bindTexture(Gl.TEXTURE_2D, bloomTex[0])
        gl.uniform1i(pFinal.u("uBloom"), 1)
        gl.uniform1f(pFinal.u("uDec"), 1f / enc)
        gl.uniform1f(pFinal.u("uEnc"), enc)
        gl.uniform1f(pFinal.u("uExposure"), exposure)
        gl.uniform1f(pFinal.u("uBloomAmt"), 0.12f)
        gl.uniform1f(pFinal.u("uPulse"), s.pulse)
        gl.uniform1f(pFinal.u("uCruise"), s.cruise)
        gl.uniform1f(pFinal.u("uSuper"), s.superPulse)
        // Where on the screen you're travelling toward, and how much it's in view (the pulse's rush comes from there)
        run {
            val v = s.vel; val sp = v.len()
            val d = if (sp > 1.0) V3(v.x / sp, v.y / sp, v.z / sp) else V3(s.shipFrame.fwd.x, s.shipFrame.fwd.y, s.shipFrame.fwd.z)
            val cf = s.camFrame
            val x = d.dot(cf.right); val y = d.dot(cf.up); val z = d.dot(cf.fwd)
            val th = kotlin.math.tan(s.fov / 2.0)
            val aspect = width.toDouble() / max(1, height)
            var fx = 0.5; var fy = 0.5; var ahead = 0.0
            if (z > 0.02) {
                val nx = x / (z * th * aspect); val ny = y / (z * th)
                fx = 0.5 + 0.5 * nx; fy = 0.5 + 0.5 * ny
                val out = max(kotlin.math.abs(nx), kotlin.math.abs(ny))
                ahead = smoothstepD(0.15, 0.55, z) * (1.0 - smoothstepD(0.95, 1.6, out))
            }
            gl.uniform2f(pFinal.u("uFocus"), fx.coerceIn(-0.5, 1.5).toFloat(), fy.coerceIn(-0.5, 1.5).toFloat())
            gl.uniform1f(pFinal.u("uAhead"), ahead.toFloat())
            if (System.getProperty("ws.focus") != null) println("FOCUS d=$d cam=${cf.fwd} z=$z f=($fx,$fy) ahead=$ahead pulse=${s.pulse}")
        }
        gl.uniform1f(pFinal.u("uFlash"), s.flash)
        gl.uniform1f(pFinal.u("uCurtain"), s.curtain)
        gl.uniform1f(pFinal.u("uDeath"), s.death)
        gl.uniform1f(pFinal.u("uTime"), (s.time % 1000.0).toFloat())
        gl.uniform2f(pFinal.u("uRes"), width.toFloat(), height.toFloat())
        gl.uniform1f(pFinal.u("uAA"), if (smoothEdges) 1f else 0f)
        gl.uniform1f(pFinal.u("uLightning"), s.lightning)
        gl.uniform2f(pFinal.u("uSceneTexel"), 1f / fbW, 1f / fbH)
        gl.drawArrays(Gl.TRIANGLES, 0, 3)
        gl.bindVertexArray(0)
        gl.activeTexture(Gl.TEXTURE0)
    }

    // ---- Things made once ----

    private var skyFace = 0
    private var skyBuilding = -1
    private val skyA = FloatArray(3); private val skyB = FloatArray(3); private val skyC = FloatArray(3)
    private val skySeed = FloatArray(3); private val skyCore = FloatArray(3)
    private var skyNeb = 0f

    /** Paints this system's sky (dust lanes and nebulae), a face a frame, then loads its stars. */
    private fun makeSky(sys: StarSystem) {
        if (skyCube == 0) skyCube = cubeTexture(SKY_CUBE, true)
        if (skyBuilding != sys.index) {
            skyBuilding = sys.index; skyFace = 0
            val r = Rng(Rng.mix(sys.seed, 404))
            val h = r.f()
            PlanetSpec.hsv(h, 0.65f + r.f() * 0.3f, 0.9f, skyA)
            PlanetSpec.hsv(h + 0.12f + r.f() * 0.25f, 0.6f, 0.85f, skyB)
            PlanetSpec.hsv(h + 0.5f, 0.5f, 0.9f, skyC)
            val gx = -Galaxy.x[sys.index]; val gy = -Galaxy.y[sys.index]; val gz = -Galaxy.z[sys.index]
            val gl0 = sqrt(gx * gx + gy * gy + gz * gz).coerceAtLeast(1f)
            skyCore[0] = gx / gl0; skyCore[1] = gy / gl0; skyCore[2] = gz / gl0
            skyNeb = 0.35f + r.f() * 0.9f
            skySeed[0] = r.f() * 50f; skySeed[1] = r.f() * 50f; skySeed[2] = r.f() * 50f
        }
        paintCube(skyCube, SKY_CUBE, 1, skyFace) { p ->
            gl.uniform3f(p.u("uSeed"), skySeed[0], skySeed[1], skySeed[2])
            gl.uniform3f(p.u("uColA"), skyA[0], skyA[1], skyA[2])
            gl.uniform3f(p.u("uColB"), skyB[0], skyB[1], skyB[2])
            gl.uniform3f(p.u("uColC"), skyC[0], skyC[1], skyC[2])
            gl.uniform3f(p.u("uCore"), skyCore[0], skyCore[1], skyCore[2])
            gl.uniform3f(p.u("uPlane"), 0f, 1f, 0f)
            gl.uniform1f(p.u("uNeb"), skyNeb)
        }
        skyFace++
        if (skyFace < 6) return
        gl.bindTexture(Gl.TEXTURE_CUBE_MAP, skyCube)
        gl.generateMipmap(Gl.TEXTURE_CUBE_MAP)
        // The stars
        if (starsVao == 0) { starsVao = gl.genVertexArray(); starsVbo = gl.genBuffer() }
        val data = Textures.stars(sys.index, STARS)
        gl.bindVertexArray(starsVao)
        gl.bindBuffer(Gl.ARRAY_BUFFER, starsVbo)
        gl.bufferData(Gl.ARRAY_BUFFER, data.limit(), data, Gl.STATIC_DRAW)
        gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, Gl.FLOAT, false, 28, 0)
        gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 4, Gl.FLOAT, false, 28, 12)
        gl.bindVertexArray(0)
        starCount = STARS
        skyFor = sys.seed
        skyBuilding = -1
    }

    private fun cubeTexture(size: Int, mips: Boolean): Int {
        val t = gl.genTexture()
        gl.bindTexture(Gl.TEXTURE_CUBE_MAP, t)
        for (f in 0 until 6) gl.texImage2D(Gl.TEXTURE_CUBE_MAP_POSITIVE_X + f, 0, Gl.RGBA8, size, size, Gl.RGBA, Gl.UNSIGNED_BYTE, null)
        gl.texParameteri(Gl.TEXTURE_CUBE_MAP, Gl.TEXTURE_MIN_FILTER, if (mips) Gl.LINEAR_MIPMAP_LINEAR else Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_CUBE_MAP, Gl.TEXTURE_MAG_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_CUBE_MAP, Gl.TEXTURE_WRAP_S, Gl.CLAMP_TO_EDGE)
        gl.texParameteri(Gl.TEXTURE_CUBE_MAP, Gl.TEXTURE_WRAP_T, Gl.CLAMP_TO_EDGE)
        gl.texParameteri(Gl.TEXTURE_CUBE_MAP, Gl.TEXTURE_WRAP_R, Gl.CLAMP_TO_EDGE)
        return t
    }

    /** Paints face [f] of cube map [tex]. */
    private fun paintCube(tex: Int, size: Int, mode: Int, f: Int, setup: (Prog) -> Unit) {
        val fb = gl.genFramebuffer()
        gl.bindFramebuffer(fb)
        gl.viewport(0, 0, size, size)
        gl.disable(Gl.DEPTH_TEST); gl.disable(Gl.BLEND); gl.disable(Gl.CULL_FACE)
        gl.useProgram(pGen.id)
        gl.uniform1i(pGen.u("uMode"), mode)
        gl.uniform1f(pGen.u("uEnc"), 1f)
        setup(pGen)
        gl.bindVertexArray(quadVao)
        gl.framebufferTexture2D(Gl.COLOR_ATTACHMENT0, Gl.TEXTURE_CUBE_MAP_POSITIVE_X + f, tex, 0)
        gl.uniform1i(pGen.u("uFace"), f)
        gl.drawArrays(Gl.TRIANGLES, 0, 3)
        gl.bindVertexArray(0)
        gl.bindFramebuffer(0)
        gl.deleteFramebuffer(fb)
    }

    private fun texture2D(w: Int, h: Int, data: ByteBuffer, mips: Boolean, wrap: Int): Int {
        val t = gl.genTexture()
        gl.bindTexture(Gl.TEXTURE_2D, t)
        gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.RGBA8, w, h, Gl.RGBA, Gl.UNSIGNED_BYTE, data)
        if (mips) gl.generateMipmap(Gl.TEXTURE_2D)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MIN_FILTER, if (mips) Gl.LINEAR_MIPMAP_LINEAR else Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MAG_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_S, wrap)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_T, wrap)
        return t
    }

    private fun meshVao(v: ByteBuffer, idx: ShortArray, stride: Int): Int {
        val vao = gl.genVertexArray()
        gl.bindVertexArray(vao)
        val vb = gl.genBuffer(); gl.bindBuffer(Gl.ARRAY_BUFFER, vb)
        gl.bufferData(Gl.ARRAY_BUFFER, v.limit(), v, Gl.STATIC_DRAW)
        gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, Gl.FLOAT, false, stride, 0)
        val ib = gl.genBuffer(); gl.bindBuffer(Gl.ELEMENT_ARRAY_BUFFER, ib)
        gl.bufferData(Gl.ELEMENT_ARRAY_BUFFER, idx.size * 2, shorts(idx), Gl.STATIC_DRAW)
        gl.bindVertexArray(0)
        return vao
    }

    private fun shorts(a: ShortArray): ByteBuffer {
        val b = ByteBuffer.allocateDirect(a.size * 2).order(ByteOrder.nativeOrder())
        for (v in a) b.putShort(v)
        b.flip()
        return b
    }

    // ---- Shaders ----

    private fun source(name: String): String {
        val sb = StringBuilder()
        for (line in read(name).lines()) {
            val t = line.trim()
            if (t.startsWith("#include ")) sb.append(read(t.removePrefix("#include ").trim() + ".glsl")).append('\n')
            else sb.append(line).append('\n')
        }
        return sb.toString()
    }

    private fun program(vs: String, fs: String): Prog {
        val head = "#version 300 es\nprecision highp float;\nprecision highp int;\n"
        val v = shader(Gl.VERTEX_SHADER, head + source(vs), vs)
        val f = shader(Gl.FRAGMENT_SHADER, head + source(fs), fs)
        val p = gl.createProgram()
        gl.attachShader(p, v); gl.attachShader(p, f)
        gl.linkProgram(p)
        if (!gl.programOk(p)) throw IllegalStateException("Couldn't link $vs + $fs: ${gl.programLog(p)}")
        gl.deleteShader(v); gl.deleteShader(f)
        return Prog(gl, p)
    }

    private fun shader(type: Int, src: String, name: String): Int {
        val s = gl.createShader(type)
        gl.shaderSource(s, src)
        gl.compileShader(s)
        if (!gl.shaderOk(s)) throw IllegalStateException("Couldn't compile $name: ${gl.shaderLog(s)}")
        return s
    }

    // ---- Seeing what's on screen ----

    /** The four side planes and the near plane of [m] (a projection x view), each (a, b, c, d) with a*x + b*y + c*z + d >= 0 inside. */
    private fun framePlanes(m: FloatArray, out: DoubleArray) {
        fun row(i: Int, k: Int) = m[k * 4 + i].toDouble()
        val sets = arrayOf(intArrayOf(0, 1), intArrayOf(0, -1), intArrayOf(1, 1), intArrayOf(1, -1), intArrayOf(2, 1))
        for ((n, st) in sets.withIndex()) {
            val r = st[0]; val sg = st[1].toDouble()
            var a = row(3, 0) + sg * row(r, 0); var b = row(3, 1) + sg * row(r, 1)
            var c = row(3, 2) + sg * row(r, 2); var d = row(3, 3) + sg * row(r, 3)
            val l = sqrt(a * a + b * b + c * c)
            a /= l; b /= l; c /= l; d /= l
            out[n * 4] = a; out[n * 4 + 1] = b; out[n * 4 + 2] = c; out[n * 4 + 3] = if (n == 4) 0.0 else d
        }
        // (a sixth that lets everything through)
        out[20] = 0.0; out[21] = 0.0; out[22] = 0.0; out[23] = 1.0
    }

    private fun sphereVisible(x: Double, y: Double, z: Double, r: Double): Boolean {
        for (k in 0 until 5) {
            val o = k * 4
            if (planes[o] * x + planes[o + 1] * y + planes[o + 2] * z + planes[o + 3] < -r) return false
        }
        return true
    }

    companion object {
        const val SUN = 9f
        const val DETAIL = 512
        const val NOISE_CUBE = 384
        const val SKY_CUBE = 512
        const val STARS = 5000
        const val BLOOM = 5
        const val UPLOADS_PER_FRAME = 10
        /** The hangar (see ShipModel.drawHangar): where the ship stands, how far the camera may go, and its exposure. */
        const val HANGAR_SHIP_Z = -1.0
        const val HANGAR_HALF_W = 17.0
        const val HANGAR_BACK = 12.5
        const val HANGAR_FRONT = 13.5
        const val HANGAR_EXPOSURE = 0.5f
        /** Which way a gas giant's rings face. */
        val RING_AXIS = V3(0.18, 1.0, 0.1).norm()
        /** Size of each face of the sky's reflection map. */
        const val ENV_AIR = 48
        // Which way each face of a cube map looks, and its up (the usual layout: +x, -x, +y, -y, +z, -z)
        private val FACE_DIR = arrayOf(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(-1.0, 0.0, 0.0), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(0.0, -1.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0), doubleArrayOf(0.0, 0.0, -1.0))
        private val FACE_UP = arrayOf(doubleArrayOf(0.0, -1.0, 0.0), doubleArrayOf(0.0, -1.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0), doubleArrayOf(0.0, 0.0, -1.0), doubleArrayOf(0.0, -1.0, 0.0), doubleArrayOf(0.0, -1.0, 0.0))
        private const val LAST_STAGE = 10
        private const val SHIP = 0
        private const val GUN = 1
        private const val STATION = 2
        private const val DEPOSITS = 3
        private const val PIRATE = 4
        private const val BATTLESHIP = 5
        private const val ROCKS = 6
        private const val CREATURES = 7
        private const val CAB = 8
        private const val MISSILES = 9
        private const val CORVETTE = 10
        private const val BOLTS = 11
        private const val PLACES = 12
    }

/** 0 below [a], 1 above [b], smooth between. */
private fun smoothstepD(a: Double, b: Double, x: Double): Double {
    val t = ((x - a) / (b - a)).coerceIn(0.0, 1.0)
    return t * t * (3 - 2 * t)
}
}
