package com.wanderstar.app

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The ships you can fly: each built from curved surfaces (a lofted hull, wings, engines, a glass canopy, fins,
 * landing legs) to its own design, painted and shaded like real metal and glass, and each handling its own way.
 * Built nose along +z, top along +y, left side along +x.
 */
class ShipModel {
    /** One ship: its name and handling, and the shape it's built to. */
    class Design(
        val name: String, val role: String, val about: String,
        /** Top speeds, turning, and the pulse drive's speed, against the standard fighter's (1). */
        val speed: Float, val agility: Float, val pulse: Float,
        val paint: FloatArray, val accent: FloatArray, val glow: FloatArray,
        /** Hull half-width, half-height and middle height along its length (pairs of z, value), and how square its sections are. */
        val halfW: FloatArray, val halfH: FloatArray, val midY: FloatArray, val square: Float,
        /** Canopy: middle y, z, then radii x, y, z. */
        val canopy: FloatArray,
        /** Wings: root x, span, root chord, tip chord, leading edge z at the root, sweep back, thickness, tip lift; empty for none. */
        val wing: FloatArray,
        /** Engines: x, y, radius, length each (all end at the tail). */
        val engines: Array<FloatArray>,
        /** Tail fins: root x, lean outward, height, chord, leading edge z; empty for none. */
        val fin: FloatArray,
        /** A glowing halo round the hull instead of fins. */
        val ring: Boolean = false,
    ) {
        val tail get() = halfW[0]
        val nose get() = halfW[halfW.size - 2]
        /** Where the exhausts are (model space). */
        val nozzles get() = engines.map { floatArrayOf(it[0], it[1], tail - 0.55f) }.toTypedArray()
    }

    private val vao = IntArray(DESIGNS.size); private val count = IntArray(DESIGNS.size)

    /** A decoded picture: width, height, and ARGB pixels. */
    class Image(val w: Int, val h: Int, val argb: IntArray)
    /** A made (downloaded, CC0) model, uploaded: its vertex array, index count, painted texture and bounds (model space). */
    class Mesh(val vao: Int, val count: Int, val tex: Int, val lo: FloatArray = FloatArray(3), val hi: FloatArray = FloatArray(3))
    /** Reads an asset by name (null if it isn't there), and decodes a JPG/PNG: set by whoever made the renderer. */
    var loadAsset: (String) -> ByteArray? = { null }
    var decodeImage: (ByteArray) -> Image? = { null }
    private val shipMesh = arrayOfNulls<Mesh>(DESIGNS.size)
    private val pirateMesh = arrayOfNulls<Mesh>(PIRATES.size)
    private var bsMesh: Mesh? = null
    /** The battleship's turrets (bases and heads: [0] twin guns, [1] single) and its reactor dome (Kenney Space Kit). */
    private val turretBaseMesh = arrayOfNulls<Mesh>(2)
    private val turretHeadMesh = arrayOfNulls<Mesh>(2)
    private var reactorMesh: Mesh? = null
    /** A missile's body (Kenney Space Kit rocket pieces). */
    private var missileMesh: Mesh? = null
    /** The handheld mining tool (Quaternius Sci-Fi Essentials Kit pistol). */
    private var toolMesh: Mesh? = null
    /** The fuel cab (Kenney Space Kit cargo craft, in cab yellow). */
    private var cabMesh: Mesh? = null
    /** Places to find on worlds (Places.POD, OUTPOST, WRECK, MONOLITH: built from Kenney Space Kit pieces), and the crater a pod or wreck sits in. */
    private val placeMesh = arrayOfNulls<Mesh>(4)
    private var craterMesh: Mesh? = null
    /** Mineral deposits ([mineral][one of three]: Kenney's crystal rocks in its colour) and asteroids (Kenney rocks). */
    private val crystalMesh = Array(Trade.RES.size) { arrayOfNulls<Mesh>(3) }
    private val asteroidMesh = arrayOfNulls<Mesh>(7)
    private val missileFrame = Frame()
    /** The station designs (STATION_FILES): built from Kenney Space Kit pieces. */
    private val stationMeshes = arrayOfNulls<Mesh>(STATION_FILES.size)
    /** Inside the station: the hangar a docked ship sits in (floor at y = 0, open toward +z). */
    private var hangarMesh: Mesh? = null
    /** Whether there's a hangar to show when docked. */
    val hasHangar get() = hangarMesh != null

    /**
     * Loads models/[name].wsm and its texture models/[name].jpg; null (and the made-up model is used) if either's missing
     * or bad. [recolor], if given, can change each vertex's 14 numbers (in the array, from the offset) first.
     */
    private fun loadMesh(gl: Gl, name: String, recolor: ((FloatArray, Int) -> Unit)? = null): Mesh? {
        return try {
            val bytes = loadAsset("models/$name.wsm") ?: return null
            val img = loadAsset("models/$name.jpg")?.let { decodeImage(it) } ?: return null
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            if (bb.get().toInt() != 'W'.code || bb.get().toInt() != 'S'.code || bb.get().toInt() != 'M'.code || bb.get().toInt() != '1'.code) return null
            val nv = bb.int; val ni = bb.int
            if (nv <= 0 || ni <= 0 || nv > 65535 || 12 + 24 + nv.toLong() * 56 + ni.toLong() * 2 > bytes.size) return null
            val lo = FloatArray(3) { bb.float }; val hi = FloatArray(3) { bb.float }
            val f = FloatArray(nv * 14) { bb.float }
            if (recolor != null) for (i in 0 until nv) recolor(f, i * 14)
            val v = ByteBuffer.allocateDirect(nv * 56).order(ByteOrder.nativeOrder())
            for (x in f) v.putFloat(x)
            v.flip()
            val idx = ShortArray(ni) { bb.short }
            for (k in idx) if ((k.toInt() and 0xffff) >= nv) return null
            Mesh(uploadTextured(gl, v, idx), ni, uploadTexture(gl, img), lo, hi)
        } catch (_: Exception) { null }
    }

    /** Like [upload], for made models: 14 floats a vertex (the last two its texture coordinates, attribute 4). */
    private fun uploadTextured(gl: Gl, v: ByteBuffer, idx: ShortArray): Int {
        val vao = gl.genVertexArray()
        gl.bindVertexArray(vao)
        val vb = gl.genBuffer(); gl.bindBuffer(Gl.ARRAY_BUFFER, vb)
        gl.bufferData(Gl.ARRAY_BUFFER, v.limit(), v, Gl.STATIC_DRAW)
        val s = 56
        gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, Gl.FLOAT, false, s, 0)
        gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 3, Gl.FLOAT, false, s, 12)
        gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 3, Gl.FLOAT, false, s, 24)
        gl.enableVertexAttribArray(3); gl.vertexAttribPointer(3, 3, Gl.FLOAT, false, s, 36)
        gl.enableVertexAttribArray(4); gl.vertexAttribPointer(4, 2, Gl.FLOAT, false, s, 48)
        val ib = gl.genBuffer(); gl.bindBuffer(Gl.ELEMENT_ARRAY_BUFFER, ib)
        val b = ByteBuffer.allocateDirect(idx.size * 2).order(ByteOrder.nativeOrder())
        b.asShortBuffer().put(idx)
        b.limit(idx.size * 2)
        gl.bufferData(Gl.ELEMENT_ARRAY_BUFFER, idx.size * 2, b, Gl.STATIC_DRAW)
        gl.bindVertexArray(0)
        return vao
    }

    /** A picture as a mipmapped, repeating RGBA texture. */
    private fun uploadTexture(gl: Gl, img: Image): Int {
        val buf = ByteBuffer.allocateDirect(img.w * img.h * 4).order(ByteOrder.nativeOrder())
        for (p in img.argb) { buf.put((p shr 16).toByte()); buf.put((p shr 8).toByte()); buf.put(p.toByte()); buf.put((p ushr 24).toByte()) }
        buf.flip()
        val t = gl.genTexture()
        gl.bindTexture(Gl.TEXTURE_2D, t)
        gl.texImage2D(Gl.TEXTURE_2D, 0, Gl.RGBA8, img.w, img.h, Gl.RGBA, Gl.UNSIGNED_BYTE, buf)
        gl.generateMipmap(Gl.TEXTURE_2D)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MIN_FILTER, Gl.LINEAR_MIPMAP_LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MAG_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_S, Gl.REPEAT)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_T, Gl.REPEAT)
        gl.bindTexture(Gl.TEXTURE_2D, 0)
        return t
    }

    /** Draws a made model (its texture on unit 5) and puts the shader back to vertex colours. */
    private fun drawMesh(gl: Gl, p: Renderer.Prog, m: Mesh) {
        gl.activeTexture(Gl.TEXTURE0 + 5); gl.bindTexture(Gl.TEXTURE_2D, m.tex)
        gl.uniform1i(p.u("uTex"), 5); gl.uniform1f(p.u("uUseTex"), 1f)
        gl.bindVertexArray(m.vao)
        gl.drawElements(Gl.TRIANGLES, m.count, Gl.UNSIGNED_SHORT, 0)
        gl.uniform1f(p.u("uUseTex"), 0f)
    }
    private var gearVao = 0; private var gearCount = 0
    private var gunVao = 0; private var gunCount = 0
    private var stationVao = 0; private var stationCount = 0
    private var bsVao = 0; private var bsCount = 0
    private var turretVao = 0; private var turretCount = 0
    private var coreVao = 0; private var coreCount = 0
    private var rockVao = 0; private var rockCount = 0
    private var cabVao = 0; private var cabCount = 0
    private var hoseVao = 0; private var hoseCount = 0
    /** Laser bolts as solid glowing bodies (a unit spindle, 0..1 along z, radius 1), one per colour: yours,
     * your battleship's, pirates', a battleship's heavy guns. */
    private val boltVao = IntArray(4); private var boltCount = 0
    private var hoseEndVao = 0; private var hoseEndCount = 0
    private val rockFrame = Frame()
    private val turretFrame = Frame()
    private val mountFrame = Frame()
    private val pirateVao = IntArray(PIRATES.size); private val pirateCount = IntArray(PIRATES.size)
    private val crystalVao = IntArray(Trade.RES.size); private val crystalCount = IntArray(Trade.RES.size)
    private val thing = Frame()
    private val gunFrame = Frame()
    private val model = FloatArray(16)
    private val gearM = FloatArray(16)
    /** Which design is being flown. */
    @Volatile var design = 0

    /** Where the current ship's exhausts are (model space); they point along -z. */
    val nozzles: Array<FloatArray> get() { val k = design.coerceIn(0, DESIGNS.size - 1); return if (shipMesh[k] != null) MODEL_NOZZLES[k] else NOZZLES[k] }
    /** How wide each of [nozzles]' exhausts is (metres, radius). */
    fun nozzleRadius(e: Int): Float {
        val k = design.coerceIn(0, DESIGNS.size - 1)
        return if (shipMesh[k] != null) MODEL_NOZZLES[k].getOrNull(e)?.get(3) ?: 0.5f else DESIGNS[k].engines.getOrNull(e)?.get(2) ?: 0.5f
    }
    /** A pirate's exhausts (x, y, z, radius each) and whether its made model is showing. */
    fun pirateNozzles(design: Int): Array<FloatArray> {
        val k = design.coerceIn(0, PIRATES.size - 1)
        return if (pirateMesh[k] != null) PIRATE_NOZZLES[k] else PIRATES[k].engines.map { floatArrayOf(it[0], it[1], PIRATES[k].tail - 0.55f, it[2]) }.toTypedArray()
    }
    /** Height of the hull's belly above the feet of the legs, fully down. */
    val legHeight = 3.15f

    /** Builds and uploads one piece of the models each call (so no single frame takes long); true once all are done. */
    fun initPart(gl: Gl, part: Int): Boolean {
        val ships = DESIGNS.size
        when {
            part < ships -> {
                val b = Builder()
                build(b, DESIGNS[part])
                val (v, i) = b.finish()
                vao[part] = upload(gl, v, i); count[part] = i.size
                shipMesh[part] = loadMesh(gl, MODEL_FILES[part])
            }
            part == ships -> {
                val gear = Builder()
                buildGear(gear)
                val (gv, gi) = gear.finish()
                gearVao = upload(gl, gv, gi); gearCount = gi.size
                val gun = Builder()
                buildGun(gun)
                val (uv, ui) = gun.finish()
                gunVao = upload(gl, uv, ui); gunCount = ui.size
            }
            part == ships + 1 -> for ((k, d) in PIRATES.withIndex()) {
                val b = Builder()
                build(b, d)
                val (v, i) = b.finish()
                pirateVao[k] = upload(gl, v, i); pirateCount[k] = i.size
                pirateMesh[k] = loadMesh(gl, PIRATE_FILES[k])
            }
            part == ships + 2 -> {
                val st = Builder()
                buildStation(st)
                val (sv, si) = st.finish()
                stationVao = upload(gl, sv, si); stationCount = si.size
                for ((k, n) in STATION_FILES.withIndex()) stationMeshes[k] = loadMesh(gl, n)
                hangarMesh = loadMesh(gl, "hangar")
            }
            part == ships + 3 -> {
                val b = Builder(); buildBattleship(b)
                val (v, i) = b.finish(); bsVao = upload(gl, v, i); bsCount = i.size
                bsMesh = loadMesh(gl, "battleship")
                for (k in 0 until 2) {
                    val n = if (k == 0) "bs_turret" else "bs_turret1"
                    turretBaseMesh[k] = loadMesh(gl, n + "_base"); turretHeadMesh[k] = loadMesh(gl, n + "_head")
                }
                reactorMesh = loadMesh(gl, "bs_reactor")
                missileMesh = loadMesh(gl, "missile")
                toolMesh = loadMesh(gl, "tool")
                cabMesh = loadMesh(gl, "cab")
                for ((k, n) in PLACE_FILES.withIndex()) placeMesh[k] = loadMesh(gl, n)
                craterMesh = loadMesh(gl, "crater")
                for (k in 0 until 7) asteroidMesh[k] = loadMesh(gl, "asteroid_" + "abcdefg"[k])
                val t = Builder(); buildTurret(t)
                val (tv, ti) = t.finish(); turretVao = upload(gl, tv, ti); turretCount = ti.size
                val c = Builder(); ellipsoid(c, 0f, 0f, 0f, 2.75f, 2.75f, 2.75f, 14, 24, Mat(floatArrayOf(1f, 0.32f, 0.12f), 0f, 0.4f, 1f), false)
                val (cv, ci) = c.finish(); coreVao = upload(gl, cv, ci); coreCount = ci.size
                val rb = Builder(); buildRock(rb)
                val (rv, ri) = rb.finish(); rockVao = upload(gl, rv, ri); rockCount = ri.size
                val cb = Builder(); buildCab(cb)
                val (cv2, ci2) = cb.finish(); cabVao = upload(gl, cv2, ci2); cabCount = ci2.size
                // The hose: a unit tube (radius 1, 0..1 along z), stretched piece by piece along its sagging line
                for ((k, col) in BOLT_CORE.withIndex()) {
                    val bb = Builder(); ellipsoid(bb, 0f, 0f, 0.5f, 1f, 1f, 0.5f, 10, 12, Mat(col, 0f, 0.4f, 1f), false)
                    val (bv, bi) = bb.finish(); boltVao[k] = upload(gl, bv, bi); boltCount = bi.size
                }
                val hb = Builder(); cylinder(hb, 0f, 0f, 0f, 0f, 0f, 1f, 1f, Mat(lin(floatArrayOf(0.12f, 0.12f, 0.13f)), 0.1f, 0.75f, -1f))
                val (hv, hi) = hb.finish(); hoseVao = upload(gl, hv, hi); hoseCount = hi.size
                val he = Builder(); cylinder(he, 0f, 0f, 0f, 0f, 0f, 1f, 1f, Mat(floatArrayOf(1f, 0.72f, 0.25f), 0f, 0.4f, 1f))
                val (ev, ei) = he.finish(); hoseEndVao = upload(gl, ev, ei); hoseEndCount = ei.size
            }
            else -> {
                for ((k, r) in Trade.RES.withIndex()) {
                    if (!r.crystal) continue
                    val cb = Builder()
                    buildCrystals(cb, k)
                    val (cv, ci) = cb.finish()
                    crystalVao[k] = upload(gl, cv, ci); crystalCount[k] = ci.size
                    // (the made ones: the crystal, the glowing part, in this mineral's colour, and the rock it's in veined
                    // with it)
                    val c = lin(r.color)
                    for (j in 0 until 3) crystalMesh[k][j] = loadMesh(gl, "crystals_" + "abc"[j]) { a, o ->
                        if (a[o + 11] > 0f) { a[o + 6] = c[0]; a[o + 7] = c[1]; a[o + 8] = c[2] }
                        else for (q in 0..2) a[o + 6 + q] = a[o + 6 + q] * 0.6f + c[q] * 0.35f
                    }
                }
                return true
            }
        }
        return false
    }

    fun upload(gl: Gl, v: ByteBuffer, idx: ShortArray): Int {
        val vao = gl.genVertexArray()
        gl.bindVertexArray(vao)
        val vb = gl.genBuffer(); gl.bindBuffer(Gl.ARRAY_BUFFER, vb)
        gl.bufferData(Gl.ARRAY_BUFFER, v.limit(), v, Gl.STATIC_DRAW)
        val s = Builder.STRIDE
        gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, Gl.FLOAT, false, s, 0)
        gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 3, Gl.FLOAT, false, s, 12)
        gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 3, Gl.FLOAT, false, s, 24)
        gl.enableVertexAttribArray(3); gl.vertexAttribPointer(3, 3, Gl.FLOAT, false, s, 36)
        val ib = gl.genBuffer(); gl.bindBuffer(Gl.ELEMENT_ARRAY_BUFFER, ib)
        val b = ByteBuffer.allocateDirect(idx.size * 2).order(ByteOrder.nativeOrder())
        b.asShortBuffer().put(idx)
        b.limit(idx.size * 2)
        gl.bufferData(Gl.ELEMENT_ARRAY_BUFFER, idx.size * 2, b, Gl.STATIC_DRAW)
        gl.bindVertexArray(0)
        return vao
    }

    fun draw(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray,
             inAir: Float, env: Int, enc: Float) {
        val x = (s.shipPos.x - s.cam.x).toFloat(); val y = (s.shipPos.y - s.cam.y).toFloat(); val z = (s.shipPos.z - s.cam.z).toFloat()
        M4.model(model, x, y, z, s.shipFrame, 1f)
        if (s.stretch > 0.001f) {
            // Falling into a black hole: drawn out long and thin
            val k = 1f + 2.4f * s.stretch; val q = 1f - 0.5f * s.stretch
            for (i in 0..2) { model[8 + i] *= k; model[i] *= q; model[4 + i] *= q }
        }
        begin(gl, p, vp, s, s.shipPos, sunDir, sunCol, amb, gnd, inAir, env, enc, s.engine)
        gl.uniformMatrix4fv(p.u("uModel"), model)
        val k = design.coerceIn(0, DESIGNS.size - 1)
        val made = shipMesh[k]
        if (made != null) drawMesh(gl, p, made) else {
            gl.bindVertexArray(vao[k])
            gl.drawElements(Gl.TRIANGLES, count[k], Gl.UNSIGNED_SHORT, 0)
        }
        // Legs: slide out of the belly as they come down
        if (s.gear > 0.02f) {
            val g = s.gear
            System.arraycopy(model, 0, gearM, 0, 16)
            // scale along the model's up axis about the belly, and drop into place
            for (k in 4..6) gearM[k] = model[k] * g
            val drop = (1f - g) * 0.4f
            gearM[12] = model[12] + model[4] * drop; gearM[13] = model[13] + model[5] * drop; gearM[14] = model[14] + model[6] * drop
            gl.uniformMatrix4fv(p.u("uModel"), gearM)
            gl.bindVertexArray(gearVao)
            gl.drawElements(Gl.TRIANGLES, gearCount, Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
    }

    /** Someone else's ship, in their colours, at [at]. */
    fun drawGhost(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, at: V3, fr: Frame, which: Int, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray, env: Int, enc: Float) {
        val k = which.coerceIn(0, DESIGNS.size - 1)
        M4.model(model, (at.x - s.cam.x).toFloat(), (at.y - s.cam.y).toFloat(), (at.z - s.cam.z).toFloat(), fr, 1f)
        begin(gl, p, vp, s, at, sunDir, sunCol, amb, gnd, 0f, env, enc, 0.35f)
        gl.uniformMatrix4fv(p.u("uModel"), model)
        val made = shipMesh[k]
        if (made != null) drawMesh(gl, p, made) else {
            gl.bindVertexArray(vao[k])
            gl.drawElements(Gl.TRIANGLES, count[k], Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
    }

    /** Your battleship: Quaternius "Imperial" (Ultimate Spaceships, CC0), in a pale gold so it isn't a pirate's. About 220 m. */
    fun drawCorvette(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, at: V3, fr: Frame, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray, env: Int, enc: Float) {
        val made = bsMesh ?: return
        M4.model(model, (at.x - s.cam.x).toFloat(), (at.y - s.cam.y).toFloat(), (at.z - s.cam.z).toFloat(), fr, Game.CV_SCALE)
        begin(gl, p, vp, s, at, sunDir, sunCol, amb, gnd, 0f, env, enc, 0.2f)
        gl.uniform4f(p.u("uPaint"), 0.92f / BS_HULL_LUM, 0.84f / BS_HULL_LUM, 0.62f / BS_HULL_LUM, 1f)
        gl.uniformMatrix4fv(p.u("uModel"), model)
        drawMesh(gl, p, made)
        gl.bindVertexArray(0)
    }

    /** The terrain tool, held in front of the camera (drawn last, over everything). */
    fun drawGun(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray,
                inAir: Float, env: Int, enc: Float) {
        val o = s.gunPose(gunFrame)
        M4.model(model, o.x.toFloat(), o.y.toFloat(), o.z.toFloat(), gunFrame, 0.85f)
        begin(gl, p, vp, s, s.cam, sunDir, sunCol, amb, gnd, inAir, env, enc, 0.35f + 0.65f * s.beam)
        gl.uniformMatrix4fv(p.u("uModel"), model)
        val tm = toolMesh
        if (tm != null) {
            // (its lit parts glow steadily, brighter while the beam's on)
            gl.uniform1f(p.u("uSteady"), 1f + 1.5f * s.beam)
            drawMesh(gl, p, tm)
        } else {
            gl.bindVertexArray(gunVao)
            gl.drawElements(Gl.TRIANGLES, gunCount, Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
    }

    /** A pirate ship. */
    fun drawPirate(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, pr: Pirate, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray, env: Int, enc: Float) {
        val k = pr.design.coerceIn(0, PIRATES.size - 1)
        M4.model(model, (pr.pos.x - s.cam.x).toFloat(), (pr.pos.y - s.cam.y).toFloat(), (pr.pos.z - s.cam.z).toFloat(), pr.frame, 1f)
        begin(gl, p, vp, s, pr.pos, sunDir, sunCol, amb, gnd, 0f, env, enc, 0.9f)
        gl.uniformMatrix4fv(p.u("uModel"), model)
        // (in its own colours)
        val pp = Combat.PIRATE_PAINTS[pr.paint.coerceIn(0, Combat.PIRATE_PAINTS.size - 1)]
        val lum = PIRATE_LUM[k]
        gl.uniform4f(p.u("uPaint"), pp[0] / lum, pp[1] / lum, pp[2] / lum, pp[3])
        val made = pirateMesh[k]
        if (made != null) drawMesh(gl, p, made) else {
            gl.bindVertexArray(pirateVao[k])
            gl.drawElements(Gl.TRIANGLES, pirateCount[k], Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
    }

    /** The system's trade station, turning slowly about its bay. */
    fun drawStation(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray, env: Int, enc: Float) {
        val a = s.time * 0.035
        val f = s.stationFwd; val u0 = s.stationUp
        val r0 = V3().cross(f, u0)
        thing.look(f, V3(u0.x * cos(a) + r0.x * sin(a), u0.y * cos(a) + r0.y * sin(a), u0.z * cos(a) + r0.z * sin(a)))
        M4.model(model, (s.stationPos.x - s.cam.x).toFloat(), (s.stationPos.y - s.cam.y).toFloat(), (s.stationPos.z - s.cam.z).toFloat(), thing, 1f)
        begin(gl, p, vp, s, s.stationPos, sunDir, sunCol, amb, gnd, 0f, env, enc, 1f)
        gl.uniformMatrix4fv(p.u("uModel"), model)
        // (its lit windows and bay shine steadily: no engines or blinking lights)
        gl.uniform1f(p.u("uSteady"), 1f)
        // (its own design, or the ring station if that one can't be read)
        val made = stationMeshes[s.stationKind.coerceIn(0, STATION_FILES.size - 1)] ?: stationMeshes[0]
        if (made != null) drawMesh(gl, p, made) else {
            gl.bindVertexArray(stationVao)
            gl.drawElements(Gl.TRIANGLES, stationCount, Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
    }

    /** How long the ship being flown is, nose to tail (metres). */
    fun shipLength(): Float {
        val k = design.coerceIn(0, DESIGNS.size - 1)
        val m = shipMesh[k]
        return if (m != null) m.hi[2] - m.lo[2] else DESIGNS[k].nose - DESIGNS[k].tail
    }

    private val level = Frame().apply { look(V3(0.0, 0.0, 1.0), V3(0.0, 1.0, 0.0)) }

    /**
     * Docked: the station's hangar, seen from [cam] (hangar space: floor at y = 0, open toward +z), lit by its own
     * lamps, with the ship parked on the pad at [shipZ], legs down, nose toward the way out.
     */
    fun drawHangar(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, cam: V3, shipZ: Double, env: Int, enc: Float) {
        val room = hangarMesh ?: return
        // (lamps overhead: the reflections are of the room's light, not the stars; no sun shadows in here)
        begin(gl, p, vp, s, s.shipPos, HANGAR_LIGHT_DIR, HANGAR_LIGHT, HANGAR_AMB, HANGAR_GND, 1f, env, enc, 0f)
        gl.uniform3f(p.u("uUp"), 0f, 1f, 0f)
        gl.uniform1f(p.u("uShadowOn"), 0f)
        gl.uniform1f(p.u("uEnvAirOn"), 0f)
        gl.uniform1f(p.u("uSteady"), 1f)
        M4.model(model, (-cam.x).toFloat(), (-cam.y).toFloat(), (-cam.z).toFloat(), level, 1f)
        gl.uniformMatrix4fv(p.u("uModel"), model)
        drawMesh(gl, p, room)
        gl.uniform1f(p.u("uSteady"), 0f)
        // The ship, standing on its legs on the pad (as it stands on the ground)
        M4.model(model, (-cam.x).toFloat(), (HANGAR_PAD_TOP + legHeight + 0.05 - cam.y).toFloat(), (shipZ - cam.z).toFloat(), level, 1f)
        gl.uniformMatrix4fv(p.u("uModel"), model)
        val k = design.coerceIn(0, DESIGNS.size - 1)
        val made = shipMesh[k]
        if (made != null) drawMesh(gl, p, made) else {
            gl.bindVertexArray(vao[k])
            gl.drawElements(Gl.TRIANGLES, count[k], Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(gearVao)
        gl.drawElements(Gl.TRIANGLES, gearCount, Gl.UNSIGNED_SHORT, 0)
        gl.bindVertexArray(0)
    }

    private val cf = Frame()
    private val formFrame = Frame()
    private var leviVao = 0
    private var leviVbo = 0
    private var leviCount = 0
    private var mouthVao = 0
    private var mouthCount = 0
    private var tubeMesh = 0
    private var tubeCount = 0

    /** A world's animals near the camera: each body part posed for its walk, graze, hop or flight. */
    /** A move of a made animal: per frame, per bone, a 3x4 matrix (rows). */
    class Clip(val frames: Int, val fps: Float, val mats: FloatArray)
    /** A made animal on the graphics card: its skinned mesh, how many bones, and its moves by name. */
    class Animal(val vao: Int, val count: Int, val bones: Int, val clips: Map<String, Clip>)
    private val animals = HashMap<String, Animal?>()

    /** A made animal, loaded the first time it's wanted (null if it's missing or bad: then its built shape is drawn). */
    private fun animal(gl: Gl, name: String): Animal? {
        if (animals.containsKey(name)) return animals[name]
        val a = try { loadAnimal(gl, name) } catch (_: Exception) { null }
        animals[name] = a
        return a
    }

    private fun loadAnimal(gl: Gl, name: String): Animal? {
        val bytes = loadAsset("models/creature_$name.wsc") ?: return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bb.get().toInt() != 'W'.code || bb.get().toInt() != 'S'.code || bb.get().toInt() != 'C'.code || bb.get().toInt() != '1'.code) return null
        val nv = bb.int; val ni = bb.int; val nb = bb.int; val nc = bb.int
        if (nv <= 0 || nv >= 32768 || ni <= 0 || ni % 3 != 0 || nb <= 0 || nb > MAX_BONES || nc <= 0 || nc > 8) return null
        if (bb.remaining() < nv.toLong() * 80 + ni.toLong() * 2) return null
        val v = ByteBuffer.allocateDirect(nv * 80).order(ByteOrder.nativeOrder())
        for (i in 0 until nv * 20) {
            val x = bb.float
            // (bone numbers must be bones it has)
            if (i % 20 in 12..15 && (x < 0f || x >= nb)) return null
            v.putFloat(x)
        }
        v.flip()
        val idx = ShortArray(ni) { bb.short }
        for (k in idx) if ((k.toInt() and 0xffff) >= nv) return null
        if (ni % 2 == 1) bb.short
        val clips = HashMap<String, Clip>()
        repeat(nc) {
            val nm = ByteArray(16); bb.get(nm)
            val clipName = String(nm, Charsets.US_ASCII).trimEnd('\u0000')
            val frames = bb.int; val fps = bb.float
            if (frames <= 1 || frames > 400 || !(fps > 0f && fps < 120f)) return null
            if (bb.remaining() < frames.toLong() * nb * 48) return null
            val mats = FloatArray(frames * nb * 12) { bb.float }
            clips[clipName] = Clip(frames, fps, mats)
        }
        val vao = gl.genVertexArray()
        gl.bindVertexArray(vao)
        val vb = gl.genBuffer(); gl.bindBuffer(Gl.ARRAY_BUFFER, vb)
        gl.bufferData(Gl.ARRAY_BUFFER, v.limit(), v, Gl.STATIC_DRAW)
        val st = 80
        gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, Gl.FLOAT, false, st, 0)
        gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 3, Gl.FLOAT, false, st, 12)
        gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 3, Gl.FLOAT, false, st, 24)
        gl.enableVertexAttribArray(3); gl.vertexAttribPointer(3, 3, Gl.FLOAT, false, st, 36)
        gl.enableVertexAttribArray(5); gl.vertexAttribPointer(5, 4, Gl.FLOAT, false, st, 48)
        gl.enableVertexAttribArray(6); gl.vertexAttribPointer(6, 4, Gl.FLOAT, false, st, 64)
        val ib = gl.genBuffer(); gl.bindBuffer(Gl.ELEMENT_ARRAY_BUFFER, ib)
        val ibuf = ByteBuffer.allocateDirect(ni * 2).order(ByteOrder.nativeOrder())
        ibuf.asShortBuffer().put(idx)
        ibuf.limit(ni * 2)
        gl.bufferData(Gl.ELEMENT_ARRAY_BUFFER, ni * 2, ibuf, Gl.STATIC_DRAW)
        gl.bindVertexArray(0)
        return Animal(vao, ni, nb, clips)
    }

    private val pose = FloatArray(MAX_BONES * 12)
    private val pose2 = FloatArray(MAX_BONES * 12)

    /** A move's bones at [t] seconds into it (looping, between frames blended). */
    private fun sample(cl: Clip, nb: Int, t: Double, out: FloatArray) {
        val len = cl.frames / cl.fps.toDouble()
        var x = t % len; if (x < 0) x += len
        val f = x * cl.fps
        val i0 = f.toInt().coerceIn(0, cl.frames - 1); val i1 = (i0 + 1) % cl.frames
        val fr = (f - i0).toFloat().coerceIn(0f, 1f)
        val n = nb * 12; val a = i0 * n; val b = i1 * n
        val m = cl.mats
        for (j in 0 until n) out[j] = m[a + j] + (m[b + j] - m[a + j]) * fr
    }

    /** A space leviathan: a long plated creature, swimming. Built in metres, nose along +z. */
    fun drawLeviathan(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray, env: Int, enc: Float) {
        if (!s.leviathan) return
        val b = Builder()
        buildLeviathan(b, s.leviTime.toFloat())
        val (v, idx) = b.finish()
        putLeviathan(gl, v, idx)
        val at = s.leviPos
        begin(gl, p, vp, s, at, sunDir, sunCol, amb, gnd, 0f, env, enc, 0f)
        M4.model(model, (at.x - s.cam.x).toFloat(), (at.y - s.cam.y).toFloat(), (at.z - s.cam.z).toFloat(), s.leviFrame, 1f)
        gl.uniformMatrix4fv(p.u("uModel"), model)
        gl.bindVertexArray(leviVao)
        gl.drawElements(Gl.TRIANGLES, leviCount, Gl.UNSIGNED_SHORT, 0)
        gl.bindVertexArray(0)
    }

    /** The wormhole mouth: a disc and a throat, in metres, opening toward +z. */
    fun drawWormMouth(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray, env: Int, enc: Float) {
        if (!s.worm) return
        if (mouthVao == 0) {
            val b = Builder()
            buildWormMouth(b)
            val (v, idx) = b.finish()
            mouthVao = upload(gl, v, idx)
            mouthCount = idx.size
        }
        val p0 = s.wormPos
        var fx = p0.x; var fy = p0.y; var fz = p0.z
        var fl = sqrt(fx * fx + fy * fy + fz * fz)
        if (fl < 1.0) { fx = 0.0; fy = 0.0; fz = 1.0; fl = 1.0 }
        formFrame.look(V3(fx / fl, fy / fl, fz / fl), V3(0.0, 1.0, 0.0))
        formFrame.roll(s.time * 0.22)
        begin(gl, p, vp, s, p0, sunDir, sunCol, amb, gnd, 0f, env, enc, 0f)
        M4.model(model, (p0.x - s.cam.x).toFloat(), (p0.y - s.cam.y).toFloat(), (p0.z - s.cam.z).toFloat(), formFrame, 1f)
        gl.uniformMatrix4fv(p.u("uModel"), model)
        gl.bindVertexArray(mouthVao)
        gl.drawElements(Gl.TRIANGLES, mouthCount, Gl.UNSIGNED_SHORT, 0)
        gl.bindVertexArray(0)
    }

    /** The tunnel you fly down. It sits in front of the camera and rolls as you go. */
    fun drawTunnel(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, env: Int, enc: Float) {
        if (tubeMesh == 0) {
            val b = Builder()
            buildTunnel(b)
            val (v, idx) = b.finish()
            tubeMesh = upload(gl, v, idx)
            tubeCount = idx.size
        }
        formFrame.set(s.camFrame)
        formFrame.roll(s.time * 0.45)
        val sun = floatArrayOf(0.55f, 0.45f, 0.9f)
        begin(gl, p, vp, s, s.cam, V3(0.2, 0.7, 0.4).norm(), sun, floatArrayOf(0.05f, 0.04f, 0.08f), floatArrayOf(0.02f, 0.01f, 0.04f), 0f, env, enc, 0f)
        M4.model(model, 0f, 0f, 0f, formFrame, 1f)
        gl.uniformMatrix4fv(p.u("uModel"), model)
        gl.bindVertexArray(tubeMesh)
        gl.drawElements(Gl.TRIANGLES, tubeCount, Gl.UNSIGNED_SHORT, 0)
        gl.bindVertexArray(0)
    }

    private fun putLeviathan(gl: Gl, v: ByteBuffer, idx: ShortArray) {
        if (leviVao == 0) {
            leviVao = gl.genVertexArray()
            gl.bindVertexArray(leviVao)
            leviVbo = gl.genBuffer()
            gl.bindBuffer(Gl.ARRAY_BUFFER, leviVbo)
            gl.bufferData(Gl.ARRAY_BUFFER, v.limit(), v, Gl.DYNAMIC_DRAW)
            val st = Builder.STRIDE
            gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, Gl.FLOAT, false, st, 0)
            gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 3, Gl.FLOAT, false, st, 12)
            gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 3, Gl.FLOAT, false, st, 24)
            gl.enableVertexAttribArray(3); gl.vertexAttribPointer(3, 3, Gl.FLOAT, false, st, 36)
            val ib = gl.genBuffer()
            gl.bindBuffer(Gl.ELEMENT_ARRAY_BUFFER, ib)
            val b = ByteBuffer.allocateDirect(idx.size * 2).order(ByteOrder.nativeOrder())
            b.asShortBuffer().put(idx)
            b.limit(idx.size * 2)
            gl.bufferData(Gl.ELEMENT_ARRAY_BUFFER, idx.size * 2, b, Gl.STATIC_DRAW)
            leviCount = idx.size
            gl.bindVertexArray(0)
        } else {
            gl.bindBuffer(Gl.ARRAY_BUFFER, leviVbo)
            gl.bufferData(Gl.ARRAY_BUFFER, v.limit(), v, Gl.DYNAMIC_DRAW)
        }
    }

    /** Side swing, lift, and the z of a point [u] along the creature (0 tail, 1 nose). */
    private fun swimAt(u: Float, t: Float): FloatArray {
        val phase = t * 1.7f
        val side = sin(phase - u * 7.2f) * 24f * (1.05f - u)
        val lift = cos(phase * 0.65f - u * 4.2f) * 6f
        return floatArrayOf(side, lift, -108f + u * 196f)
    }

    private fun bodyRad(u: Float): Float = when {
        u < 0.07f -> 1.5f + u / 0.07f * 7f
        u < 0.5f -> 8.5f + sin((u - 0.07f) / 0.43f * PI.toFloat()) * 14f
        u < 0.8f -> 16f - (u - 0.5f) / 0.3f * 7f
        else -> 9f + sin((u - 0.8f) / 0.2f * PI.toFloat()) * 5f
    }

    private fun buildLeviathan(b: Builder, t: Float) {
        val hide = Mat(lin(floatArrayOf(0.07f, 0.09f, 0.08f)), 0.25f, 0.55f, 0f)
        val plate = Mat(lin(floatArrayOf(0.04f, 0.06f, 0.055f)), 0.45f, 0.4f, 0f)
        val belly = Mat(lin(floatArrayOf(0.05f, 0.28f, 0.24f)), 0.05f, 0.35f, 0.45f)
        val eye = Mat(lin(floatArrayOf(0.35f, 1f, 0.85f)), 0.1f, 0.15f, 1.3f)
        val horn = Mat(lin(floatArrayOf(0.16f, 0.14f, 0.12f)), 0.3f, 0.45f, 0f)
        val nu = 28; val nv = 14
        b.grid(nu, nv, true, false, { i, j, out ->
            val u = i / (nu - 1f)
            val sw = swimAt(u, t)
            val a = 2f * PI.toFloat() * j / nv
            var rad = bodyRad(u)
            if (j % 2 == 0 && u in 0.15f..0.75f) rad += 1.3f
            val jaw = if (u > 0.84f && sin(a) < 0f) sin(t * 2.1f) * 5f * (u - 0.84f) / 0.16f else 0f
            out[0] = sw[0] + cos(a) * rad
            out[1] = sw[1] + sin(a) * rad - jaw
            out[2] = sw[2]
        }) { p, _ -> if (p[1] < swimAt(0.5f, t)[1] - 2f) belly else if (((p[2] * 0.15f).toInt()) % 2 == 0) plate else hide }
        fun fin(side: Float, u0: Float) {
            val sw = swimAt(u0, t)
            b.grid(7, 3, false, side < 0f, { i, j, out ->
                val u = i / 6f
                val v = j / 2f - 0.5f
                val flap = sin(t * 2.4f) * side
                out[0] = sw[0] + side * (bodyRad(u0) + u * 36f)
                out[1] = sw[1] - 2f + v * 2.4f + flap * u * 16f
                out[2] = sw[2] - u * 18f
            }) { _, _ -> hide }
        }
        fin(1f, 0.42f); fin(-1f, 0.42f)
        val tail = swimAt(0.02f, t)
        b.grid(6, 4, false, false, { i, j, out ->
            val u = i / 5f
            val v = j / 3f - 0.5f
            val wag = sin(t * 1.7f) * 10f
            out[0] = tail[0] + v * (8f + u * 28f) + wag * (1f - u)
            out[1] = tail[1] + v * v * 4f
            out[2] = tail[2] - 6f - u * 22f
        }) { _, _ -> plate }
        val head = swimAt(0.93f, t)
        ellipsoid(b, head[0] + 5f, head[1] + 6f, head[2] + 4f, 2.1f, 2.1f, 2.4f, 5, 8, eye, false)
        ellipsoid(b, head[0] - 5f, head[1] + 6f, head[2] + 4f, 2.1f, 2.1f, 2.4f, 5, 8, eye, false)
        ellipsoid(b, head[0] + 3.5f, head[1] + 12f, head[2] - 2f, 1.1f, 7f, 1.1f, 4, 6, horn, false)
        ellipsoid(b, head[0] - 3.5f, head[1] + 12f, head[2] - 2f, 1.1f, 7f, 1.1f, 4, 6, horn, false)
        for (k in 0 until 5) {
            val u = 0.22f + k * 0.1f
            val sw = swimAt(u, t)
            ellipsoid(b, sw[0], sw[1] + bodyRad(u) + 1.5f, sw[2], 1.2f, 4.5f, 2.2f, 4, 6, plate, false)
        }
    }

    private fun buildWormMouth(b: Builder) {
        val shell = Mat(lin(floatArrayOf(0.10f, 0.045f, 0.16f)), 0.55f, 0.32f, 0.12f)
        val band = Mat(lin(floatArrayOf(0.42f, 0.22f, 0.95f)), 0.15f, 0.22f, 0.85f)
        val hot = Mat(lin(floatArrayOf(0.72f, 0.55f, 1f)), 0.05f, 0.18f, 1.35f)
        val pit = Mat(lin(floatArrayOf(0.012f, 0.004f, 0.02f)), 0.05f, 0.85f, 0.05f)
        torus(b, 0f, 0f, 0f, 230f, 28f, 56, 14) { _ -> shell }
        torus(b, 0f, 0f, -6f, 160f, 10f, 40, 10) { _ -> band }
        torus(b, 0f, 0f, -16f, 96f, 6f, 32, 8) { _ -> hot }
        b.grid(18, 24, true, true, { i, j, out ->
            val u = i / 17f
            val a = 2f * PI.toFloat() * j / 24f
            val rad = 78f * (1f - u * 0.55f)
            val twist = u * 2.4f
            out[0] = cos(a + twist) * rad
            out[1] = sin(a + twist) * rad
            out[2] = -8f - u * 260f
        }) { p, _ -> if (p[2] < -180f) pit else band }
        ellipsoid(b, 0f, 0f, -280f, 34f, 34f, 18f, 8, 14, pit, false)
    }

    private fun buildTunnel(b: Builder) {
        val wall = Mat(lin(floatArrayOf(0.08f, 0.04f, 0.14f)), 0.2f, 0.4f, 0.15f)
        val rib = Mat(lin(floatArrayOf(0.5f, 0.32f, 1f)), 0.1f, 0.25f, 0.9f)
        val end = Mat(lin(floatArrayOf(0.85f, 0.75f, 1f)), 0.05f, 0.15f, 1.6f)
        val rings = 36
        val sides = 18
        b.grid(rings, sides, true, true, { i, j, out ->
            val u = i / (rings - 1f)
            val a = 2f * PI.toFloat() * j / sides
            val wob = 1f + 0.08f * sin(u * 18f + a * 3f)
            val rad = (78f - u * 10f) * wob
            out[0] = cos(a) * rad
            out[1] = sin(a) * rad
            out[2] = 30f + u * 1100f
        }) { p, _ ->
            val band = ((p[2] / 70f).toInt()) % 3 == 0
            if (p[2] > 1000f) end else if (band) rib else wall
        }
    }

    fun drawCreatures(gl: Gl, p: Renderer.Prog, ps: Renderer.Prog, vp: FloatArray, s: Scene, b: Body, fauna: Fauna, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray, env: Int, enc: Float, visible: (Double, Double, Double, Double) -> Boolean) {
        if (fauna.near.isEmpty()) return
        // The made animals, moved by their bones
        var shapes = false
        begin(gl, ps, vp, s, s.cam, sunDir, sunCol, amb, gnd, 1f, env, enc, 0f)
        val sm = ps.u("uModel"); val sb = ps.u("uBones"); val stl = ps.u("uTint"); val sta = ps.u("uTintAmt")
        for (c in fauna.near) {
            val sp = c.species
            val an = if (sp.model.isEmpty()) null else animal(gl, sp.model)
            if (an == null) { shapes = true; continue }
            val wx = b.pos.x + c.pos.x - s.cam.x; val wy = b.pos.y + c.pos.y - s.cam.y; val wz = b.pos.z + c.pos.z - s.cam.z
            // (scaled from a body length of 1, or a wingspan of 1 for flyers)
            val k = sp.size * when (sp.plan) { Fauna.FLYER -> 2.2; Fauna.HOPPER -> 1.4; else -> 1.8 }
            if (wx * wx + wy * wy + wz * wz > 240.0 * 240.0 || !visible(wx, wy, wz, k + 1)) continue
            val nb = an.bones
            // Its moves: flying; or standing (idling) blended into walking, running when it bolts, or hopping
            if (sp.flyer) {
                val fly = an.clips["fly"] ?: an.clips.values.first()
                sample(fly, nb, c.animT, pose)
            } else {
                val idle = an.clips["idle"]
                val go = (if (sp.plan == Fauna.HOPPER) an.clips["hop"] else if (c.fleeing > 0) an.clips["run"] ?: an.clips["walk"] else an.clips["walk"]) ?: idle
                val goT = when { go === an.clips["run"] -> c.animT * 0.45; go === an.clips["hop"] -> c.animT * 0.8; else -> c.animT }
                val idleT = s.time + (c.hashCode() and 1023) * 0.017
                val w = c.move.toFloat().coerceIn(0f, 1f)
                if (idle != null) sample(idle, nb, idleT, pose) else if (go != null) sample(go, nb, goT, pose)
                if (go != null && idle != null && w > 0.01f) {
                    sample(go, nb, goT, pose2)
                    for (j in 0 until nb * 12) pose[j] += (pose2[j] - pose[j]) * w
                }
            }
            gl.uniform4fv(sb, nb * 3, pose)
            // The species' own colouring over the animal's
            val ca = sp.colA
            val mx = max(ca[0], max(ca[1], ca[2])).coerceAtLeast(0.05f)
            gl.uniform3f(stl, ca[0] / mx, ca[1] / mx, ca[2] / mx)
            gl.uniform1f(sta, 0.5f)
            val up = V3(c.pos.x, c.pos.y, c.pos.z).norm()
            cf.look(c.heading, up)
            M4.model(model, wx.toFloat(), wy.toFloat(), wz.toFloat(), cf, k.toFloat())
            gl.uniformMatrix4fv(sm, model)
            gl.bindVertexArray(an.vao)
            gl.drawElements(Gl.TRIANGLES, an.count, Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
        if (!shapes) return
        // Any without a made animal: built from shapes, each part posed
        begin(gl, p, vp, s, s.cam, sunDir, sunCol, amb, gnd, 1f, env, enc, 0f)
        val mloc = p.u("uModel")
        for (c in fauna.near) {
            val sp = c.species
            if (sp.model.isNotEmpty() && animal(gl, sp.model) != null) continue
            if (!sp.uploaded) {
                val parts = fauna.build(sp)
                for (k in 0 until Fauna.PARTS) {
                    if (parts[k].size == 0) continue
                    val (v, i) = parts[k].finish(); sp.vao[k] = upload(gl, v, i); sp.count[k] = i.size
                }
                sp.uploaded = true
            }
            val wx = b.pos.x + c.pos.x - s.cam.x; val wy = b.pos.y + c.pos.y - s.cam.y; val wz = b.pos.z + c.pos.z - s.cam.z
            if (wx * wx + wy * wy + wz * wz > 240.0 * 240.0 || !visible(wx, wy, wz, sp.size * 2.0 + 1)) continue
            val k = sp.size.toDouble()
            val up = V3(c.pos.x, c.pos.y, c.pos.z).norm()
            val fw = c.heading
            val moving = (c.speed / max(0.1, sp.speed)).coerceIn(0.0, 1.0)
            val grazing = !sp.flyer && c.speed < 0.05
            // Hoppers bound; everyone bobs a little with each step
            val hop = if (sp.plan == Fauna.HOPPER) abs(sin(c.phase * 0.5)) * 0.5 * moving else 0.04 * abs(sin(c.phase)) * moving
            val legH = if (sp.flyer) 0.0 else sp.legLen.toDouble()
            val bodyC = V3(wx, wy, wz).add(up, (legH + sp.bodyH * 0.45 + hop) * k)
            cf.look(fw, up)
            fun put(pos: V3, f: Frame, part: Int, mirror: Boolean = false) {
                if (sp.count[part] == 0) return
                M4.model(model, pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat(), f, k.toFloat())
                if (mirror) { model[0] = -model[0]; model[1] = -model[1]; model[2] = -model[2] }
                gl.uniformMatrix4fv(mloc, model)
                gl.bindVertexArray(sp.vao[part])
                gl.drawElements(Gl.TRIANGLES, sp.count[part], Gl.UNSIGNED_SHORT, 0)
            }
            put(bodyC, cf, Fauna.BODY)
            val right = V3().cross(fw, up)
            // Legs: swinging in turn (all together for a hopper), hanging under the body
            val hipY = -sp.bodyH * 0.3
            val hips = when (sp.plan) {
                Fauna.QUAD -> arrayOf(doubleArrayOf(0.32, sp.bodyLen * 0.32), doubleArrayOf(-0.32, sp.bodyLen * 0.32), doubleArrayOf(0.32, -sp.bodyLen * 0.32), doubleArrayOf(-0.32, -sp.bodyLen * 0.32))
                else -> arrayOf(doubleArrayOf(0.28, 0.0), doubleArrayOf(-0.28, 0.0))
            }
            for ((li, hp) in hips.withIndex()) {
                val off = when (sp.plan) { Fauna.QUAD -> if (li == 0 || li == 3) 0.0 else PI; Fauna.HOPPER -> 0.0; else -> li * PI }
                val swing = if (sp.flyer) -0.9 else sin(c.phase + off) * (0.25 + 0.4 * moving) * moving
                val j = V3(bodyC.x, bodyC.y, bodyC.z).add(right, hp[0] * sp.bodyH * k).add(fw, hp[1] * k).add(up, hipY * k)
                val d = V3(-up.x * cos(swing) + fw.x * sin(swing), -up.y * cos(swing) + fw.y * sin(swing), -up.z * cos(swing) + fw.z * sin(swing))
                val fp = V3(fw.x, fw.y, fw.z).add(d, -fw.dot(d)).norm()
                val lf = Frame(); lf.look(fp, V3(-d.x, -d.y, -d.z))
                put(j, lf, Fauna.LEG)
            }
            // Head: out front on its neck, bobbing as it goes, down to the ground when grazing
            val nod = if (grazing) 0.55 + 0.1 * sin(c.phase * 3 + s.time * 2) else 0.06 * sin(c.phase * 2)
            val head = V3(bodyC.x, bodyC.y, bodyC.z).add(fw, (sp.bodyLen * 0.5 + sp.headR * 0.2) * k)
                .add(up, (sp.neck + sp.bodyH * 0.15 - (if (grazing) sp.legLen * 0.8 + sp.neck else 0.0)) * k)
            val hf = Frame(); hf.look(V3(fw.x, fw.y, fw.z).add(up, -nod).norm(), up)
            put(head, hf, Fauna.HEAD)
            // Tail, swaying
            val sway = sin(c.phase * 1.3 + s.time) * 0.35
            val tf = Frame(); tf.look(V3(fw.x, fw.y, fw.z).add(right, sway).norm(), up)
            put(V3(bodyC.x, bodyC.y, bodyC.z).add(fw, -sp.bodyLen * 0.45 * k), tf, Fauna.TAIL)
            // Wings, flapping
            if (sp.flyer) {
                val flap = sin(c.phase * 1.6) * 0.7
                for (sd in intArrayOf(1, -1)) {
                    val wf = Frame(); wf.look(fw, V3(up.x, up.y, up.z).add(right, -sd * sin(flap)).norm())
                    put(V3(bodyC.x, bodyC.y, bodyC.z).add(right, sd * sp.bodyH * 0.3 * k), wf, Fauna.WING, mirror = sd > 0)
                }
            }
        }
        gl.bindVertexArray(0)
    }

    /** The asteroid field's rocks near the camera, each tumbling slowly. */
    /** Missiles in flight: each pointed along its way, turning slowly about its length. */
    fun drawMissiles(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, missiles: List<Missile>, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray, env: Int, enc: Float) {
        val mm = missileMesh ?: return
        begin(gl, p, vp, s, s.cam, sunDir, sunCol, amb, gnd, 0f, env, enc, 0f)
        for (m in missiles) {
            val x = m.pos.x - s.cam.x; val y = m.pos.y - s.cam.y; val z = m.pos.z - s.cam.z
            if (x * x + y * y + z * z > (if (m.heavy) 2.5e8 else 4e6)) continue
            val l = m.vel.len()
            if (l < 1e-6) continue
            val f = V3(m.vel.x / l, m.vel.y / l, m.vel.z / l)
            val ref = if (abs(f.y) < 0.9) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)
            val a = m.life * 5.0
            val t1 = V3().cross(f, ref).norm(); val t2 = V3().cross(t1, f)
            missileFrame.look(f, V3(t1.x * cos(a) + t2.x * sin(a), t1.y * cos(a) + t2.y * sin(a), t1.z * cos(a) + t2.z * sin(a)))
            M4.model(model, x.toFloat(), y.toFloat(), z.toFloat(), missileFrame, if (m.heavy) 8f else 1f)
            gl.uniformMatrix4fv(p.u("uModel"), model)
            drawMesh(gl, p, mm)
        }
        gl.bindVertexArray(0)
    }

    /**
     * Laser bolts as solid glowing 3D bodies, so they read from any side (even end on, or coming at you), never
     * reaching back past the gun they came from. Their soft glow is drawn over them with the other effects.
     */
    fun drawBolts(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, bolts: List<Bolt>, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray, env: Int, enc: Float) {
        if (boltVao[0] == 0 || bolts.isEmpty()) return
        begin(gl, p, vp, s, s.cam, sunDir, sunCol, amb, gnd, 0f, env, enc, 0f)
        gl.uniform1f(p.u("uSteady"), 2.6f)
        for (k in 0 until 4) {
            var bound = false
            for (b in bolts) {
                val kind = when { b.big -> 3; b.mine && b.heavy -> 1; b.mine -> 0; else -> 2 }
                if (kind != k) continue
                val x = b.pos.x - s.cam.x; val y = b.pos.y - s.cam.y; val z = b.pos.z - s.cam.z
                if (x * x + y * y + z * z > (if (b.big) 2.5e8 else 4e7)) continue
                val l = b.vel.len(); if (l < 1e-6) continue
                val dx = b.vel.x / l; val dy = b.vel.y / l; val dz = b.vel.z / l
                val len = BOLT_LEN[k]; val run = b.pos.dist(b.origin)
                val back = kotlin.math.min(len, run)
                if (back < 0.3) continue
                val head = V3(b.pos.x + dx * len * 0.06, b.pos.y + dy * len * 0.06, b.pos.z + dz * len * 0.06)
                val tail = V3(b.pos.x - dx * back, b.pos.y - dy * back, b.pos.z - dz * back)
                if (!bound) { gl.bindVertexArray(boltVao[k]); bound = true }
                segment(tail, head, BOLT_R[k], s)
                gl.uniformMatrix4fv(p.u("uModel"), model)
                gl.drawElements(Gl.TRIANGLES, boltCount, Gl.UNSIGNED_SHORT, 0)
            }
        }
        gl.bindVertexArray(0)
        gl.uniform1f(p.u("uSteady"), 0f)
    }

    fun drawRocks(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, rocks: List<Rock>, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray, env: Int, enc: Float) {
        if (rocks.isEmpty()) return
        begin(gl, p, vp, s, s.cam, sunDir, sunCol, amb, gnd, 0f, env, enc, 0f)
        gl.bindVertexArray(rockVao)
        val made = asteroidMesh.filterNotNull()
        for (rk in rocks) {
            val a = rk.phase + rk.spin * s.time
            val ax = rk.axis
            val ref = if (kotlin.math.abs(ax.y) < 0.9) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)
            val t1 = V3().cross(ax, ref).norm(); val t2 = V3().cross(ax, t1)
            val f = V3(t1.x * kotlin.math.cos(a) + t2.x * kotlin.math.sin(a), t1.y * kotlin.math.cos(a) + t2.y * kotlin.math.sin(a), t1.z * kotlin.math.cos(a) + t2.z * kotlin.math.sin(a))
            rockFrame.look(f, ax)
            M4.model(model, (rk.pos.x - s.cam.x).toFloat(), (rk.pos.y - s.cam.y).toFloat(), (rk.pos.z - s.cam.z).toFloat(), rockFrame, rk.r.toFloat())
            gl.uniformMatrix4fv(p.u("uModel"), model)
            if (made.isNotEmpty()) {
                drawMesh(gl, p, made[((rk.phase * 13.0).toLong() % made.size).toInt().coerceAtLeast(0)])
                continue
            }
            gl.drawElements(Gl.TRIANGLES, rockCount, Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
    }

    /**
     * A pirate battleship in its own paint: its hull, its turrets (each head turned toward you on its base; a destroyed
     * turret's base left standing) and its reactor dome glowing at the stern.
     */
    fun drawBattleship(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, bs: Battleship, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray, env: Int, enc: Float) {
        val k = Combat.BS_SCALE
        val paint = Combat.BS_PAINTS[bs.paint.coerceIn(0, Combat.BS_PAINTS.size - 1)]
        // (the hull's texture and the turrets' and reactor's colours are their own brightness: each comes out the paint's colour on average)
        fun painted(lum: Float = BS_PARTS_LUM) = gl.uniform4f(p.u("uPaint"), paint[0] / lum, paint[1] / lum, paint[2] / lum, paint[3])
        M4.model(model, (bs.pos.x - s.cam.x).toFloat(), (bs.pos.y - s.cam.y).toFloat(), (bs.pos.z - s.cam.z).toFloat(), bs.frame, k)
        begin(gl, p, vp, s, bs.pos, sunDir, sunCol, amb, gnd, 0f, env, enc, if (bs.dying >= 0) 0.2f else 0.8f)
        painted(BS_HULL_LUM)
        gl.uniformMatrix4fv(p.u("uModel"), model)
        val made = bsMesh
        if (made != null) drawMesh(gl, p, made) else {
            gl.bindVertexArray(bsVao)
            gl.drawElements(Gl.TRIANGLES, bsCount, Gl.UNSIGNED_SHORT, 0)
        }
        val rm = reactorMesh
        for (w in bs.weak) {
            if (w.reactor && rm != null) {
                if (!w.alive) continue
                // The reactor's dome: its glass glowing, pulsing brighter once its shield is down, flashing when hit
                val pulse = if (bs.exposed) 1.3f + 0.7f * kotlin.math.sin(s.time * 6.0).toFloat() else 0.9f
                begin(gl, p, vp, s, w.pos, sunDir, sunCol, amb, gnd, 0f, env, enc, 0f)
                painted()
                gl.uniform1f(p.u("uSteady"), pulse)
                gl.uniform1f(p.u("uFlash"), w.hit)
                M4.model(model, (w.pos.x - s.cam.x).toFloat(), (w.pos.y - s.cam.y).toFloat(), (w.pos.z - s.cam.z).toFloat(), bs.frame, k)
                gl.uniformMatrix4fv(p.u("uModel"), model)
                drawMesh(gl, p, rm)
                continue
            }
            val tb = turretBaseMesh[w.kind.coerceIn(0, 1)]; val th = turretHeadMesh[w.kind.coerceIn(0, 1)]
            if (!w.reactor && tb != null && th != null) {
                // Its base, standing out from the hull (a wreck once destroyed), and its head turned toward you
                val m = w.mount
                val up = V3(-bs.frame.right.x * m.x + bs.frame.up.x * m.y + bs.frame.fwd.x * m.z,
                    -bs.frame.right.y * m.x + bs.frame.up.y * m.y + bs.frame.fwd.y * m.z,
                    -bs.frame.right.z * m.x + bs.frame.up.z * m.y + bs.frame.fwd.z * m.z).norm()
                val along = V3(bs.frame.fwd.x, bs.frame.fwd.y, bs.frame.fwd.z).add(up, -bs.frame.fwd.dot(up)).norm()
                mountFrame.look(along, up)
                val x = (w.pos.x - s.cam.x).toFloat(); val y = (w.pos.y - s.cam.y).toFloat(); val z = (w.pos.z - s.cam.z).toFloat()
                begin(gl, p, vp, s, w.pos, sunDir, sunCol, amb, gnd, 0f, env, enc, 0f)
                painted()
                gl.uniform1f(p.u("uFlash"), if (w.alive) w.hit else 0f)
                M4.model(model, x, y, z, mountFrame, k)
                gl.uniformMatrix4fv(p.u("uModel"), model)
                drawMesh(gl, p, tb)
                if (!w.alive) continue
                // (it can lift its guns most of the way up, and dip them a little below level)
                val to = V3(s.shipPos.x - w.pos.x, s.shipPos.y - w.pos.y, s.shipPos.z - w.pos.z)
                val l = to.len()
                val aim = if (l < 1.0) V3(along.x, along.y, along.z) else to.scale(1.0 / l)
                val el = kotlin.math.asin(aim.dot(up).coerceIn(-1.0, 1.0)).coerceIn(-0.15, 1.25)
                val flat = V3(aim.x, aim.y, aim.z).add(up, -aim.dot(up))
                val h = if (flat.len() < 1e-4) along else flat.norm()
                turretFrame.look(V3(h.x * cos(el) + up.x * sin(el), h.y * cos(el) + up.y * sin(el), h.z * cos(el) + up.z * sin(el)), up)
                M4.model(model, x, y, z, turretFrame, k)
                gl.uniformMatrix4fv(p.u("uModel"), model)
                drawMesh(gl, p, th)
                continue
            }
            if (!w.alive) continue
            if (w.reactor) {
                // The reactor: brighter (and pulsing) once its shield is down
                val pulse = if (bs.exposed) 0.8f + 0.6f * kotlin.math.sin(s.time * 6.0).toFloat() else 0.5f
                begin(gl, p, vp, s, w.pos, sunDir, sunCol, amb, gnd, 0f, env, enc, pulse + w.hit)
                M4.model(model, (w.pos.x - s.cam.x).toFloat(), (w.pos.y - s.cam.y).toFloat(), (w.pos.z - s.cam.z).toFloat(), bs.frame, k)
                gl.uniformMatrix4fv(p.u("uModel"), model)
                gl.bindVertexArray(coreVao)
                gl.drawElements(Gl.TRIANGLES, coreCount, Gl.UNSIGNED_SHORT, 0)
                continue
            }
            // A turret, swung round to face you
            val to = V3(s.shipPos.x - w.pos.x, s.shipPos.y - w.pos.y, s.shipPos.z - w.pos.z)
            if (to.len() < 1.0) continue
            turretFrame.look(to.norm(), bs.frame.up)
            M4.model(model, (w.pos.x - s.cam.x).toFloat(), (w.pos.y - s.cam.y).toFloat(), (w.pos.z - s.cam.z).toFloat(), turretFrame, k)
            if (w.hit > 0.01f) begin(gl, p, vp, s, w.pos, sunDir, sunCol, amb, gnd, 0f, env, enc, 0.8f + w.hit * 3f)
            gl.uniformMatrix4fv(p.u("uModel"), model)
            gl.bindVertexArray(turretVao)
            gl.drawElements(Gl.TRIANGLES, turretCount, Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
    }

    /** The fuel cab, and its hose when it's run out to your ship (with fuel pulsing along it as it fills). */
    fun drawCab(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, cab: FuelCab, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray, env: Int, enc: Float) {
        if (cabVao == 0) return
        M4.model(model, (cab.pos.x - s.cam.x).toFloat(), (cab.pos.y - s.cam.y).toFloat(), (cab.pos.z - s.cam.z).toFloat(), cab.frame, 1f)
        // Its roof sign and lights blink gently
        val blink = 0.75f + 0.25f * kotlin.math.sin(s.time * 3.0).toFloat()
        begin(gl, p, vp, s, cab.pos, sunDir, sunCol, amb, gnd, 0f, env, enc, blink)
        gl.uniformMatrix4fv(p.u("uModel"), model)
        val cm = cabMesh
        if (cm != null) drawMesh(gl, p, cm) else {
            gl.bindVertexArray(cabVao)
            gl.drawElements(Gl.TRIANGLES, cabCount, Gl.UNSIGNED_SHORT, 0)
        }
        if (cab.hose > 0.002) {
            val a = cab.nozzle(V3()); val b = cab.port(s.shipPos, s.shipFrame, V3())
            val down = V3(-s.shipFrame.up.x, -s.shipFrame.up.y, -s.shipFrame.up.z)
            val n = 14
            val pts = Array(n + 1) { FuelCab.hosePoint(a, b, down, cab.hose, it / n.toDouble(), V3()) }
            gl.bindVertexArray(hoseVao)
            for (i in 0 until n) { segment(pts[i], pts[i + 1], 0.16, s); gl.uniformMatrix4fv(p.u("uModel"), model); gl.drawElements(Gl.TRIANGLES, hoseCount, Gl.UNSIGNED_SHORT, 0) }
            // The coupling at its head, and pulses of fuel running along it while it fills
            gl.bindVertexArray(hoseEndVao)
            val tip = pts[n]; val back = pts[n - 1]
            val dir = V3(tip.x - back.x, tip.y - back.y, tip.z - back.z).norm()
            segment(V3(tip.x - dir.x * 0.5, tip.y - dir.y * 0.5, tip.z - dir.z * 0.5), tip, 0.28, s)
            gl.uniformMatrix4fv(p.u("uModel"), model); gl.drawElements(Gl.TRIANGLES, hoseEndCount, Gl.UNSIGNED_SHORT, 0)
            if (cab.phase == FuelCab.Phase.FILLING) {
                for (k in 0 until 3) {
                    val u = ((s.time * 0.7 + k / 3.0) % 1.0)
                    val c0 = FuelCab.hosePoint(a, b, down, 1.0, u, V3()); val c1 = FuelCab.hosePoint(a, b, down, 1.0, kotlin.math.min(1.0, u + 0.035), V3())
                    segment(c0, c1, 0.2, s)
                    gl.uniformMatrix4fv(p.u("uModel"), model); gl.drawElements(Gl.TRIANGLES, hoseEndCount, Gl.UNSIGNED_SHORT, 0)
                }
            }
        }
        gl.bindVertexArray(0)
    }

    /** [model] made to stretch the unit tube from a to b (absolute), [r] thick. */
    private fun segment(a: V3, b: V3, r: Double, s: Scene) {
        val dx = b.x - a.x; val dy = b.y - a.y; val dz = b.z - a.z
        val l = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-4)
        val ax = dx / l; val ay = dy / l; val az = dz / l
        var ux = -az; var uy = 0.0; var uz = ax
        if (abs(ux) + abs(uz) < 1e-4) { ux = 1.0; uy = 0.0; uz = 0.0 }
        val ul = sqrt(ux * ux + uy * uy + uz * uz); ux /= ul; uy /= ul; uz /= ul
        val vx = ay * uz - az * uy; val vy = az * ux - ax * uz; val vz = ax * uy - ay * ux
        model[0] = (ux * r).toFloat(); model[1] = (uy * r).toFloat(); model[2] = (uz * r).toFloat(); model[3] = 0f
        model[4] = (vx * r).toFloat(); model[5] = (vy * r).toFloat(); model[6] = (vz * r).toFloat(); model[7] = 0f
        // (a touch longer, so the pieces overlap at the joins)
        model[8] = (dx * 1.06).toFloat(); model[9] = (dy * 1.06).toFloat(); model[10] = (dz * 1.06).toFloat(); model[11] = 0f
        model[12] = (a.x - s.cam.x - dx * 0.03).toFloat(); model[13] = (a.y - s.cam.y - dy * 0.03).toFloat(); model[14] = (a.z - s.cam.z - dz * 0.03).toFloat(); model[15] = 1f
    }

    /** Crystal deposits near the walker (each shrinking as it's mined). */
    fun drawDeposits(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, b: Body, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray,
                     inAir: Float, env: Int, enc: Float) {
        if (s.deposits.isEmpty()) return
        begin(gl, p, vp, s, s.cam, sunDir, sunCol, amb, gnd, inAir, env, enc, s.crystalGlow)
        for (dp in s.deposits) {
            val x = b.pos.x + dp.local.x - s.cam.x; val y = b.pos.y + dp.local.y - s.cam.y; val z = b.pos.z + dp.local.z - s.cam.z
            if (x * x + y * y + z * z > 300.0 * 300.0) continue
            val vao = crystalVao[dp.res]
            if (vao == 0) continue
            thing.look(dp.fwd, dp.up)
            val k = dp.size * (1f - 0.65f * dp.mined)
            M4.model(model, x.toFloat(), y.toFloat(), z.toFloat(), thing, k)
            gl.uniformMatrix4fv(p.u("uModel"), model)
            // (one of the made crystal rocks, the same one for this deposit every time; or the built one)
            val made = crystalMesh[dp.res][((dp.key % 3 + 3) % 3).toInt()]
            if (made != null) { drawMesh(gl, p, made); continue }
            gl.bindVertexArray(vao)
            gl.drawElements(Gl.TRIANGLES, crystalCount[dp.res], Gl.UNSIGNED_SHORT, 0)
        }
        gl.bindVertexArray(0)
    }

    /**
     * The places on the world below: pods (in their craters), outposts, wrecks (in theirs) and monoliths, their lamps
     * and glyphs lit steady (dimmer once used). A crater takes the colour of the world's rock, scorched dark.
     */
    fun drawPlaces(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, b: Body, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray,
                   inAir: Float, env: Int, enc: Float) {
        if (s.places.isEmpty()) return
        begin(gl, p, vp, s, s.cam, sunDir, sunCol, amb, gnd, inAir, env, enc, 0f)
        val rk = b.spec.rock
        for (pl in s.places) {
            val x = b.pos.x + pl.local.x - s.cam.x; val y = b.pos.y + pl.local.y - s.cam.y; val z = b.pos.z + pl.local.z - s.cam.z
            if (x * x + y * y + z * z > PLACE_DRAW * PLACE_DRAW) continue
            val mesh = placeMesh.getOrNull(pl.kind) ?: continue
            thing.look(pl.fwd, pl.up)
            M4.model(model, x.toFloat(), y.toFloat(), z.toFloat(), thing, 1f)
            gl.uniformMatrix4fv(p.u("uModel"), model)
            gl.uniform1f(p.u("uSteady"), if (pl.key in s.placesUsed) 0.55f else 1.6f)
            drawMesh(gl, p, mesh)
            val cm = craterMesh
            if (cm != null && (pl.kind == Places.POD || pl.kind == Places.WRECK)) {
                M4.model(model, x.toFloat(), y.toFloat(), z.toFloat(), thing, if (pl.kind == Places.WRECK) 1.6f else 1f)
                gl.uniformMatrix4fv(p.u("uModel"), model)
                // (scorched: the world's rock, darkened)
                gl.uniform4f(p.u("uPaint"), rk[0] * 0.62f, rk[1] * 0.58f, rk[2] * 0.55f, 0.95f)
                drawMesh(gl, p, cm)
                gl.uniform4f(p.u("uPaint"), 0f, 0f, 0f, 0f)
            }
        }
        gl.uniform1f(p.u("uSteady"), 0f)
        gl.bindVertexArray(0)
    }

    private fun begin(gl: Gl, p: Renderer.Prog, vp: FloatArray, s: Scene, at: V3, sunDir: V3, sunCol: FloatArray, amb: FloatArray, gnd: FloatArray,
                      inAir: Float, env: Int, enc: Float, glow: Float) {
        gl.enable(Gl.DEPTH_TEST); gl.depthFunc(Gl.LEQUAL); gl.depthMask(true)
        gl.enable(Gl.CULL_FACE); gl.cullFace(Gl.BACK)
        gl.disable(Gl.BLEND)
        gl.useProgram(p.id)
        gl.uniformMatrix4fv(p.u("uVP"), vp)
        gl.uniform3f(p.u("uSunDir"), sunDir.x.toFloat(), sunDir.y.toFloat(), sunDir.z.toFloat())
        gl.uniform3f(p.u("uSunCol"), sunCol[0], sunCol[1], sunCol[2])
        gl.uniform3f(p.u("uAmb"), amb[0], amb[1], amb[2])
        gl.uniform3f(p.u("uGnd"), gnd[0], gnd[1], gnd[2])
        // "Up" for the sky's light: away from the nearest planet
        val near = s.near
        if (near != null) {
            val u = V3(at.x - near.pos.x, at.y - near.pos.y, at.z - near.pos.z).norm()
            gl.uniform3f(p.u("uUp"), u.x.toFloat(), u.y.toFloat(), u.z.toFloat())
        } else gl.uniform3f(p.u("uUp"), 0f, 1f, 0f)
        gl.uniform1f(p.u("uInAir"), inAir)
        gl.uniform1f(p.u("uEngine"), glow)
        gl.uniform1f(p.u("uUseTex"), 0f)
        gl.uniform1f(p.u("uSteady"), 0f)
        gl.uniform4f(p.u("uPaint"), 0f, 0f, 0f, 0f)
        gl.uniform1f(p.u("uFlash"), 0f)
        gl.uniform1f(p.u("uTime"), (s.time % 1000.0).toFloat())
        gl.uniform1f(p.u("uEnc"), enc)
        gl.activeTexture(Gl.TEXTURE0 + 3); gl.bindTexture(Gl.TEXTURE_CUBE_MAP, env)
        gl.uniform1i(p.u("uEnv"), 3)
    }

    // ---- Building the shape ----

    /** Collects vertices: position, normal, colour (linear), and metal / roughness / glow. */
    class Builder {
        private val f = ArrayList<Float>(40000)
        private val idx = ArrayList<Short>(60000)
        val size get() = f.size / 12

        fun vert(px: Float, py: Float, pz: Float, nx: Float, ny: Float, nz: Float, c: FloatArray, metal: Float, rough: Float, glow: Float = 0f): Int {
            val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
            f.add(px); f.add(py); f.add(pz); f.add(nx / l); f.add(ny / l); f.add(nz / l)
            f.add(c[0]); f.add(c[1]); f.add(c[2]); f.add(metal); f.add(rough); f.add(glow)
            return size - 1
        }
        fun tri(a: Int, b: Int, c: Int) { idx.add(a.toShort()); idx.add(b.toShort()); idx.add(c.toShort()) }

        /**
         * A smooth surface from a grid of points (rows along [u], columns around [v]), normals from the grid,
         * coloured per point by [paint]. [closeV]: the columns wrap round.
         */
        fun grid(nu: Int, nv: Int, closeV: Boolean, flip: Boolean, pos: (Int, Int, FloatArray) -> Unit, paint: (FloatArray, FloatArray) -> Mat) {
            val px = Array(nu) { FloatArray(nv * 3) }
            val t = FloatArray(3)
            for (i in 0 until nu) for (j in 0 until nv) { pos(i, j, t); px[i][j * 3] = t[0]; px[i][j * 3 + 1] = t[1]; px[i][j * 3 + 2] = t[2] }
            val base = size
            val n = FloatArray(3)
            for (i in 0 until nu) for (j in 0 until nv) {
                val i0 = max(0, i - 1); val i1 = minOf(nu - 1, i + 1)
                val j0 = if (closeV) (j - 1 + nv) % nv else max(0, j - 1)
                val j1 = if (closeV) (j + 1) % nv else minOf(nv - 1, j + 1)
                val ux = px[i1][j * 3] - px[i0][j * 3]; val uy = px[i1][j * 3 + 1] - px[i0][j * 3 + 1]; val uz = px[i1][j * 3 + 2] - px[i0][j * 3 + 2]
                val vx = px[i][j1 * 3] - px[i][j0 * 3]; val vy = px[i][j1 * 3 + 1] - px[i][j0 * 3 + 1]; val vz = px[i][j1 * 3 + 2] - px[i][j0 * 3 + 2]
                n[0] = uy * vz - uz * vy; n[1] = uz * vx - ux * vz; n[2] = ux * vy - uy * vx
                if (flip) { n[0] = -n[0]; n[1] = -n[1]; n[2] = -n[2] }
                val p = floatArrayOf(px[i][j * 3], px[i][j * 3 + 1], px[i][j * 3 + 2])
                val m = paint(p, n)
                vert(p[0], p[1], p[2], n[0], n[1], n[2], m.color, m.metal, m.rough, m.glow)
            }
            val cols = if (closeV) nv else nv - 1
            for (i in 0 until nu - 1) for (j in 0 until cols) {
                val a = base + i * nv + j; val b = base + i * nv + (j + 1) % nv
                val c = base + (i + 1) * nv + j; val d = base + (i + 1) * nv + (j + 1) % nv
                if (!flip) { tri(a, c, b); tri(b, c, d) } else { tri(a, b, c); tri(b, d, c) }
            }
        }

        fun finish(): Pair<ByteBuffer, ShortArray> {
            check(f.size / 12 < 32768) { "too many vertices for one mesh" }
            val b = ByteBuffer.allocateDirect(f.size * 4).order(ByteOrder.nativeOrder())
            b.asFloatBuffer().put(f.toFloatArray())    // (in one go: much quicker than float by float)
            b.limit(f.size * 4)
            return b to idx.toShortArray()
        }

        companion object { const val STRIDE = 48 }
    }

    class Mat(val color: FloatArray, val metal: Float, val rough: Float, val glow: Float = 0f)

    private fun lin(c: FloatArray) = floatArrayOf(c[0].pow(2.2f), c[1].pow(2.2f), c[2].pow(2.2f))
    private val metal = Mat(floatArrayOf(0.27f, 0.28f, 0.3f), 0.95f, 0.3f)
    private val darkMetal = Mat(floatArrayOf(0.04f, 0.04f, 0.045f), 0.9f, 0.4f)
    private val glass = Mat(floatArrayOf(0.002f, 0.008f, 0.013f), 0.0f, 0.05f)

    /** Smoothly through the given (z, value) points. */
    private fun curve(z: Float, pts: FloatArray): Float {
        val n = pts.size / 2
        if (z <= pts[0]) return pts[1]
        if (z >= pts[(n - 1) * 2]) return pts[(n - 1) * 2 + 1]
        var k = 0
        while (k < n - 2 && z > pts[(k + 1) * 2]) k++
        val z0 = pts[k * 2]; val z1 = pts[(k + 1) * 2]
        val t = (z - z0) / (z1 - z0)
        val p0 = pts[max(0, k - 1) * 2 + 1]; val p1 = pts[k * 2 + 1]; val p2 = pts[(k + 1) * 2 + 1]; val p3 = pts[minOf(n - 1, k + 2) * 2 + 1]
        // Catmull-Rom
        return 0.5f * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t * t * t)
    }

    private fun build(b: Builder, d: Design) {
        val paint = Mat(lin(d.paint), 0.15f, 0.38f)
        val paintDark = Mat(lin(floatArrayOf(d.paint[0] * 0.35f, d.paint[1] * 0.37f, d.paint[2] * 0.4f)), 0.35f, 0.45f)
        val accent = Mat(lin(d.accent), 0.1f, 0.35f)
        val glow = Mat(d.glow, 0f, 0.6f, 1f)
        val z0 = d.tail; val z1 = d.nose
        // The hull: rounded-square sections, drawn to a point at the nose
        loft(b, d.halfW, d.halfH, d.midY, d.square, 44, 40, darkMetal) { p ->
            val z = p[2]
            val w = curve(z, d.halfW); val cy = curve(z, d.midY); val h = curve(z, d.halfH)
            val side = abs(p[0]) / max(w, 0.01f)
            val low = (p[1] - cy) / max(h, 0.01f)
            val len = z1 - z0
            when {
                z < z0 + 0.3f -> darkMetal
                low < -0.55f -> paintDark
                side > 0.8f && abs(low) < 0.28f && z > z0 + len * 0.15f && z < z1 - len * 0.17f -> accent
                z > z1 - 0.8f -> darkMetal
                else -> paint
            }
        }
        // Canopy and its frame
        val cp = d.canopy
        ellipsoid(b, 0f, cp[0], cp[1], cp[2], cp[3], cp[4], 24, 32, glass, upperOnly = true)
        ellipsoid(b, 0f, cp[0] - 0.02f, cp[1], cp[2] * 1.06f, cp[3] * 0.36f, cp[4] * 1.03f, 8, 32, metal, upperOnly = true)
        if (d.wing.isNotEmpty()) for (sd in intArrayOf(1, -1)) wing(b, sd.toFloat(), d.wing, paint, paintDark, accent)
        for (en in d.engines) engine(b, en, z0, paint, paintDark, accent, glow)
        if (d.fin.isNotEmpty()) for (sd in intArrayOf(1, -1)) fin(b, sd.toFloat(), d.fin, paint, accent)
        if (d.ring) tailRing(b, accent, glow)
        greebles(b, d, paint, paintDark, accent)
    }

    /** The small things that make a hull look built: intakes, vents, an antenna, thrusters, lights, wing pods. */
    private fun greebles(b: Builder, d: Design, paint: Mat, paintDark: Mat, accent: Mat) {
        val z0 = d.tail; val z1 = d.nose; val len = z1 - z0
        fun top(z: Float) = curve(z, d.midY) + curve(z, d.halfH)
        fun bottom(z: Float) = curve(z, d.midY) - curve(z, d.halfH)
        // Air intakes low on each side, ahead of the wings
        val zi = z0 + len * 0.58f
        for (sd in intArrayOf(1, -1)) {
            val w = curve(zi, d.halfW)
            ellipsoid(b, sd * w * 0.93f, curve(zi, d.midY) - curve(zi, d.halfH) * 0.2f, zi, 0.16f, curve(zi, d.halfH) * 0.38f, len * 0.09f, 6, 14, darkMetal, false)
            // Manoeuvring thrusters near the nose
            val zr = z1 - len * 0.2f
            box(b, sd * curve(zr, d.halfW) * 0.92f, curve(zr, d.midY), zr, 0.07f, 0.1f, 0.16f, darkMetal)
        }
        // Vents along the spine behind the canopy
        val zc = d.canopy[1] - d.canopy[4] - 0.35f
        for (k in 0 until 3) {
            val z = zc - k * 0.42f
            box(b, 0f, top(z) - 0.02f, z, 0.32f, 0.045f, 0.13f, darkMetal)
        }
        // An antenna near the tail, with a light on top
        val za = z0 + len * 0.16f
        cylinder(b, 0.25f, top(za) - 0.05f, za, 0.25f, top(za) + 0.55f, za - 0.15f, 0.025f, metal)
        ellipsoid(b, 0.25f, top(za) + 0.57f, za - 0.16f, 0.045f, 0.045f, 0.045f, 4, 8, Mat(floatArrayOf(1f, 0.2f, 0.15f), 0f, 0.4f, 1f), false)
        // Landing lights under the nose
        val zl = z1 - len * 0.18f
        for (sd in intArrayOf(1, -1)) ellipsoid(b, sd * 0.28f, bottom(zl) + 0.03f, zl, 0.07f, 0.04f, 0.07f, 4, 8, Mat(floatArrayOf(1f, 0.95f, 0.85f), 0f, 0.3f, 1f), false)
        // Pods under the wings
        if (d.wing.isNotEmpty()) {
            val w = d.wing
            for (sd in intArrayOf(1, -1)) {
                val t = 0.45f
                val x = sd * (w[0] + w[1] * t)
                val lead = w[4] - w[5] * t
                val chord = w[2] + (w[3] - w[2]) * t
                val r = w[6] * 0.55f
                val y = 0.03f + w[7] * t * t - w[6] * 0.55f - r
                cylinder(b, x, y, lead - chord * 0.1f, x, y, lead - chord * 0.85f, r, paintDark)
                ellipsoid(b, x, y, lead - chord * 0.1f, r, r, r * 2.2f, 6, 12, accent, false)
                box(b, x, y + r * 0.9f, lead - chord * 0.45f, 0.03f, r * 0.6f, chord * 0.2f, darkMetal)
            }
        }
    }

    /**
     * A smooth body swept along z: at each z a rounded square [halfW] wide and [halfH] high about [midY] (pairs of
     * z and value), rounder the lower [square] is; flat plates close both ends.
     */
    private fun loft(b: Builder, halfW: FloatArray, halfH: FloatArray, midY: FloatArray, square: Float, nu: Int, nv: Int, ends: Mat, paint: (FloatArray) -> Mat) {
        val z0 = halfW[0]; val z1 = halfW[halfW.size - 2]
        val e = 2f / square
        fun sx(a: Float, w: Float) = sign(cos(a)) * abs(cos(a)).pow(e) * w
        fun sy(a: Float, h: Float) = sign(sin(a)) * abs(sin(a)).pow(e) * h
        b.grid(nu, nv, true, true, { i, j, out ->
            val z = z0 + (z1 - z0) * i / (nu - 1)
            val a = 2 * PI.toFloat() * j / nv
            out[0] = sx(a, curve(z, halfW)); out[1] = curve(z, midY) + sy(a, curve(z, halfH)); out[2] = z
        }) { p, _ -> paint(p) }
        for (end in 0..1) {
            val z = if (end == 0) z0 else z1
            val nz = if (end == 0) -1f else 1f
            val c = b.vert(0f, curve(z, midY), z + nz * 0.002f, 0f, 0f, nz, ends.color, ends.metal, ends.rough, ends.glow)
            val ring = IntArray(nv)
            for (j in 0 until nv) {
                val a = 2 * PI.toFloat() * j / nv
                ring[j] = b.vert(sx(a, curve(z, halfW)), curve(z, midY) + sy(a, curve(z, halfH)), z, 0f, 0f, nz, ends.color, ends.metal, ends.rough, ends.glow)
            }
            for (j in 0 until nv) if (end == 0) b.tri(c, ring[(j + 1) % nv], ring[j]) else b.tri(c, ring[j], ring[(j + 1) % nv])
        }
    }

    private fun ellipsoid(b: Builder, cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float, nu: Int, nv: Int, m: Mat, upperOnly: Boolean) {
        val top = if (upperOnly) PI.toFloat() / 2f else PI.toFloat()
        b.grid(nu + 1, nv, true, false, { i, j, out ->
            val th = top * i / nu                       // from the top down
            val ph = 2 * PI.toFloat() * j / nv
            out[0] = cx + rx * sin(th) * sin(ph)
            out[1] = cy + ry * cos(th)
            out[2] = cz + rz * sin(th) * cos(ph)
        }) { _, _ -> m }
    }

    private fun wing(b: Builder, side: Float, w: FloatArray, paint: Mat, paintDark: Mat, accent: Mat) {
        val rootX = w[0]; val span = w[1]; val rootC = w[2]; val tipC = w[3]; val lead0 = w[4]; val sweep = w[5]; val thick0 = w[6]; val lift = w[7]
        val nu = 14; val nv = 24
        b.grid(nu, nv, true, side < 0, { i, j, out ->
            val t = i / (nu - 1f)
            val chord = rootC + (tipC - rootC) * t
            val lead = lead0 - sweep * t
            val thick = thick0 * (1f - 0.7f * t)
            val a = 2 * PI.toFloat() * j / nv
            // An airfoil: round at the front, thin at the back
            val u = 0.5f - 0.5f * cos(a)
            val thk = thick * (1f - u).pow(0.35f) * u.pow(0.25f) * 1.6f
            out[0] = side * (rootX + span * t)
            out[1] = 0.03f + lift * t * t + (if (sin(a) >= 0f) thk else -thk * 0.55f)
            out[2] = lead - chord * u
        }) { p, _ ->
            val t = (abs(p[0]) - rootX) / span
            when { t > 0.86f -> accent; p[1] < 0.0f -> paintDark; else -> paint }
        }
        // Lights at the tips: red on the left, green on the right
        val tipX = side * (rootX + span); val tipZ = lead0 - sweep
        val lightCol = if (side > 0) floatArrayOf(1f, 0.08f, 0.05f) else floatArrayOf(0.1f, 1f, 0.25f)
        box(b, tipX, 0.15f + lift, tipZ - tipC * 0.45f, 0.05f, 0.3f, tipC * 0.4f, paintDark)
        ellipsoid(b, tipX, 0.03f + lift, tipZ - 0.05f, 0.07f, 0.07f, 0.07f, 8, 12, Mat(lightCol, 0f, 0.4f, 0.9f), false)
    }

    private fun engine(b: Builder, en: FloatArray, tail: Float, paint: Mat, paintDark: Mat, accent: Mat, glow: Mat) {
        val x = en[0]; val y = en[1]; val r = en[2]; val len = en[3]
        val zb = tail - 0.55f
        val nu = 22; val nv = 28
        // A nacelle: rounded at the intake, a cylinder, then a nozzle that narrows and flares
        val prof = floatArrayOf(0f, 0.8f, 0.08f, 0.93f, 0.28f, 1f, 0.7f, 0.97f, 0.88f, 0.83f, 0.97f, 0.6f, 1f, 0.08f)
        b.grid(nu, nv, true, true, { i, j, out ->
            val t = i / (nu - 1f)
            val rr = curve(t, prof) * r
            val a = 2 * PI.toFloat() * j / nv
            out[0] = x + cos(a) * rr; out[1] = y + sin(a) * rr; out[2] = zb + len * t
        }) { p, _ -> val t = (p[2] - zb) / len; if (t < 0.08f) darkMetal else if (t < 0.2f) metal else if (abs(p[1] - y) < r * 0.25f && t > 0.25f) accent else paint }
        // Inside the nozzle: blue light in the opening, whatever colour the rest of the ship is
        val throat = Mat(floatArrayOf(0.22f, 0.58f, 1f), 0f, 0.55f, 1f)
        val c = b.vert(x, y, zb + len * 0.92f, 0f, 0f, -1f, throat.color, 0f, 0.55f, 1f)
        val ring = IntArray(nv)
        for (j in 0 until nv) {
            val a = 2 * PI.toFloat() * j / nv
            ring[j] = b.vert(x + cos(a) * r * 0.62f, y + sin(a) * r * 0.62f, zb + len * 0.78f, 0f, 0f, -1f, throat.color, 0f, 0.55f, 0.85f)
        }
        for (j in 0 until nv) b.tri(c, ring[(j + 1) % nv], ring[j])
        // A strut to the hull
        if (abs(x) > 0.5f) box(b, x * 0.6f, y, zb + len * 0.45f, abs(x) * 0.42f, 0.11f, len * 0.25f, paintDark)
    }

    private fun fin(b: Builder, side: Float, f: FloatArray, paint: Mat, accent: Mat) {
        val rootX = f[0]; val lean = f[1]; val height = f[2]; val chord0 = f[3]; val lead0 = f[4]
        val nu = 10; val nv = 16
        b.grid(nu, nv, true, true, { i, j, out ->
            val t = i / (nu - 1f)
            val chord = chord0 * (1f - 0.55f * t)
            val lead = lead0 - chord0 * 0.6f * t
            val a = 2 * PI.toFloat() * j / nv
            val u = 0.5f - 0.5f * cos(a)
            val thk = (0.14f - 0.08f * t) * (1f - u).pow(0.35f) * u.pow(0.25f) * 1.6f
            val h = 0.5f + height * t
            out[0] = side * (rootX + h * lean) + (if (sin(a) >= 0f) thk else -thk)
            out[1] = h
            out[2] = lead - chord * u
        }) { p, _ -> if (p[1] > 0.5f + height * 0.8f) accent else paint }
    }

    /** A flat halo round the hull, glowing along its inside edge, held out on three spokes a side. */
    private fun tailRing(b: Builder, accent: Mat, glow: Mat) {
        val rx = 2.7f; val rz = 3.5f; val zc = -0.6f; val r = 0.2f
        b.grid(64, 14, true, false, { i, j, out ->
            val a = 2 * PI.toFloat() * i / 63
            val t = 2 * PI.toFloat() * j / 14
            val k = 1f + r * cos(t) / rx
            out[0] = cos(a) * rx * k; out[1] = 0.05f + r * 0.7f * sin(t); out[2] = zc + sin(a) * rz * k
        }) { p, _ ->
            val q = (p[0] / rx) * (p[0] / rx) + ((p[2] - zc) / rz) * ((p[2] - zc) / rz)
            if (q < 0.93f) glow else accent
        }
        for (k in 0 until 3) for (sd in intArrayOf(1, -1)) {
            val a = (0.35f + 0.65f * k) * sd
            cylinder(b, sd * 0.7f, 0.05f, zc + sin(a) * 1.6f, cos(a) * (rx - r), 0.05f, zc + sin(a) * (rz - r), 0.07f, metal)
        }
    }

    private fun box(b: Builder, cx: Float, cy: Float, cz: Float, hx: Float, hy: Float, hz: Float, m: Mat) {
        // A box with softly rounded edges (a rounded-square tube capped by flat ends)
        val nv = 24
        b.grid(2, nv, true, true, { i, j, out ->
            val a = 2 * PI.toFloat() * j / nv
            val ca = cos(a); val sa = sin(a); val e = 2f / 5f
            out[0] = cx + sign(ca) * abs(ca).pow(e) * hx
            out[1] = cy + sign(sa) * abs(sa).pow(e) * hy
            out[2] = cz + (if (i == 0) -hz else hz)
        }) { _, _ -> m }
        for (end in 0..1) {
            val z = cz + (if (end == 0) -hz else hz); val nz = if (end == 0) -1f else 1f
            val c = b.vert(cx, cy, z, 0f, 0f, nz, m.color, m.metal, m.rough, m.glow)
            val ring = IntArray(nv)
            for (j in 0 until nv) {
                val a = 2 * PI.toFloat() * j / nv
                val ca = cos(a); val sa = sin(a); val e = 2f / 5f
                ring[j] = b.vert(cx + sign(ca) * abs(ca).pow(e) * hx, cy + sign(sa) * abs(sa).pow(e) * hy, z, 0f, 0f, nz, m.color, m.metal, m.rough, m.glow)
            }
            for (j in 0 until nv) if (end == 0) b.tri(c, ring[(j + 1) % nv], ring[j]) else b.tri(c, ring[j], ring[(j + 1) % nv])
        }
    }

    private fun sphere(b: Builder, cx: Float, cy: Float, cz: Float, r: Float, m: Mat) = ellipsoid(b, cx, cy, cz, r, r, r, 8, 12, m, false)

    private fun cylinder(b: Builder, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, r: Float, m: Mat) {
        val dx = x1 - x0; val dy = y1 - y0; val dz = z1 - z0
        val l = sqrt(dx * dx + dy * dy + dz * dz)
        val ax = dx / l; val ay = dy / l; val az = dz / l
        // Two directions square to the axis
        var ux = -az; var uy = 0f; var uz = ax
        if (abs(ux) + abs(uz) < 1e-3f) { ux = 1f; uy = 0f; uz = 0f }
        val ul = sqrt(ux * ux + uy * uy + uz * uz); ux /= ul; uy /= ul; uz /= ul
        val vx = ay * uz - az * uy; val vy = az * ux - ax * uz; val vz = ax * uy - ay * ux
        val nv = 12
        b.grid(2, nv, true, true, { i, j, out ->
            val a = 2 * PI.toFloat() * j / nv
            val c = cos(a) * r; val s = sin(a) * r
            out[0] = (if (i == 0) x0 else x1) + ux * c + vx * s
            out[1] = (if (i == 0) y0 else y1) + uy * c + vy * s
            out[2] = (if (i == 0) z0 else z1) + uz * c + vz * s
        }) { _, _ -> m }
    }

    private fun buildGear(b: Builder) {
        // Three full-length landing assemblies: one under the nose and two aft.
        // The collars and diagonal braces keep the struts visibly connected to the belly.
        val legs = arrayOf(floatArrayOf(0f, 3.0f), floatArrayOf(1.4f, -2.4f), floatArrayOf(-1.4f, -2.4f))
        val foot = -legHeight
        val collar = Mat(lin(floatArrayOf(0.62f, 0.65f, 0.68f)), 0.55f, 0.32f)
        for (l in legs) {
            val x = l[0]; val z = l[1]
            val upperX = x * 0.78f
            // The upper mount deliberately reaches inside the hull so no leg appears detached.
            ellipsoid(b, upperX, 0.02f, z, 0.34f, 0.20f, 0.42f, 8, 16, darkMetal, false)
            cylinder(b, upperX, 0.12f, z, upperX, -0.38f, z, 0.19f, collar)
            // Full-length hydraulic strut from the hull mount to the lower shock assembly.
            cylinder(b, upperX, 0.08f, z, x, foot + 0.22f, z + 0.05f, 0.15f, metal)
            // A substantial diagonal brace ties the strut into the reinforced belly mount.
            cylinder(b, upperX, -0.12f, z - 0.42f, x, foot + 0.48f, z - 0.02f, 0.09f, darkMetal)
            // Lower shock sleeve and piston.
            cylinder(b, x, foot + 0.58f, z + 0.02f, x, foot + 0.18f, z + 0.04f, 0.18f, darkMetal)
            cylinder(b, x, foot + 0.62f, z + 0.02f, x, foot + 0.43f, z + 0.03f, 0.105f, collar)
            // Wide, reinforced landing shoe.
            ellipsoid(b, x, foot + 0.07f, z + 0.05f, 0.46f, 0.10f, 0.52f, 8, 18, darkMetal, false)
            ellipsoid(b, x, foot + 0.15f, z + 0.05f, 0.32f, 0.04f, 0.37f, 6, 16, collar, false)
        }
    }

    /** The terrain tool: a smooth handheld emitter with a glowing cell along its top and a grip, about 40 cm long, pointing along +z. */
    private fun buildGun(b: Builder) {
        val body = Mat(lin(floatArrayOf(0.84f, 0.85f, 0.87f)), 0.25f, 0.3f)
        val trim = Mat(lin(floatArrayOf(0.95f, 0.55f, 0.15f)), 0.15f, 0.35f)
        val cell = Mat(floatArrayOf(0.45f, 0.85f, 1f), 0f, 0.25f, 0.85f)
        loft(b, floatArrayOf(-0.175f, 0.008f, -0.155f, 0.03f, -0.1f, 0.043f, 0.04f, 0.04f, 0.12f, 0.028f, 0.16f, 0.022f),
            floatArrayOf(-0.175f, 0.01f, -0.155f, 0.036f, -0.1f, 0.05f, 0.04f, 0.046f, 0.12f, 0.03f, 0.16f, 0.024f),
            floatArrayOf(-0.175f, 0f, 0.16f, 0.004f), 2.6f, 26, 28, body) { p ->
            if (p[1] < -0.022f && p[2] > -0.12f) trim else body
        }
        // Barrel, its collar and the emitter's glowing tip
        cylinder(b, 0f, 0.004f, 0.15f, 0f, 0.004f, 0.27f, 0.017f, metal)
        cylinder(b, 0f, 0.004f, 0.2f, 0f, 0.004f, 0.235f, 0.026f, darkMetal)
        ellipsoid(b, 0f, 0.004f, 0.272f, 0.016f, 0.016f, 0.01f, 6, 12, Mat(floatArrayOf(1f, 0.85f, 0.6f), 0f, 0.3f, 1f), false)
        // The power cell along the top, in a dark cradle
        ellipsoid(b, 0f, 0.05f, -0.03f, 0.018f, 0.018f, 0.075f, 8, 16, cell, false)
        ellipsoid(b, 0f, 0.042f, -0.03f, 0.024f, 0.012f, 0.085f, 6, 16, darkMetal, false)
        // Grip, leaning back
        cylinder(b, 0f, -0.03f, -0.08f, 0f, -0.13f, -0.115f, 0.024f, darkMetal)
        ellipsoid(b, 0f, -0.13f, -0.115f, 0.025f, 0.012f, 0.025f, 6, 12, darkMetal, false)
        // Orange flashes down the sides
        for (sd in intArrayOf(1, -1)) ellipsoid(b, sd * 0.039f, 0.008f, 0.02f, 0.006f, 0.014f, 0.07f, 6, 12, trim, false)
    }

    /** A trade station about 150 m across: a long hub with a lit docking ring at its bay (+z), a turning habitat ring, solar wings. */
    /** The pirate battleship, 100 units long (drawn 40 times bigger: four kilometres). Nose toward +z. */
    private fun buildBattleship(b: Builder) {
        val hull = Mat(lin(floatArrayOf(0.2f, 0.21f, 0.23f)), 0.75f, 0.5f)
        val plate = Mat(lin(floatArrayOf(0.33f, 0.33f, 0.35f)), 0.6f, 0.45f)
        val red = Mat(lin(floatArrayOf(0.62f, 0.07f, 0.05f)), 0.3f, 0.45f)
        val window = Mat(floatArrayOf(1f, 0.55f, 0.25f), 0f, 0.4f, 0.9f)
        val engine = Mat(floatArrayOf(1f, 0.35f, 0.12f), 0f, 0.4f, 1f)
        val dark = Mat(lin(floatArrayOf(0.06f, 0.06f, 0.07f)), 0.8f, 0.5f)
        // The hull: a long armoured wedge
        loft(b, floatArrayOf(-50f, 8.5f, -42f, 10f, 18f, 10f, 38f, 6f, 50f, 1.4f),
            floatArrayOf(-50f, 6f, -40f, 6.75f, 24f, 6f, 44f, 3f, 50f, 1f),
            floatArrayOf(-50f, 0f, 50f, 0f), 3.2f, 48, 28, dark) { p ->
            val z = p[2]; val y = p[1]; val x = p[0]
            when {
                abs(z - 30f) < 1.3f || abs(z + 18f) < 1.3f -> red
                abs(y) < 1.2f && abs(x) > 8f && (((z + 50f) * 0.9f).toInt() % 3 == 0) -> window
                y > 4.5f && ((x * 0.5f).toInt() + (z * 0.25f).toInt()) % 2 == 0 -> plate
                else -> hull
            }
        }
        // The command tower near the stern, its bridge windows and an antenna
        box(b, 0f, 9.5f, -30f, 3.2f, 3f, 6.5f, plate)
        box(b, 0f, 13.3f, -33f, 2.4f, 1.1f, 3.4f, hull)
        box(b, 0f, 13.4f, -29.4f, 2.1f, 0.35f, 0.25f, window)
        cylinder(b, 0f, 14f, -35f, 0f, 21f, -35f, 0.25f, plate)
        ellipsoid(b, 0f, 21.2f, -35f, 0.45f, 0.45f, 0.45f, 6, 10, Mat(floatArrayOf(1f, 0.1f, 0.08f), 0f, 0.4f, 1f), false)
        // Armour ridges along the deck and sides
        for (sd in intArrayOf(1, -1)) {
            box(b, sd * 7.6f, 6.6f, 5f, 0.7f, 0.5f, 30f, plate)
            box(b, sd * 10.2f, -2.2f, -5f, 0.6f, 1.6f, 34f, plate)
            box(b, sd * 10.1f, 2.4f, -12f, 0.5f, 0.8f, 22f, red)
        }
        // Engines at the stern, glowing
        for (e in arrayOf(floatArrayOf(6.2f, -1f), floatArrayOf(-6.2f, -1f), floatArrayOf(0f, 3.6f))) {
            cylinder(b, e[0], e[1], -48f, e[0], e[1], -55f, 2.9f, hull)
            ellipsoid(b, e[0], e[1], -55.2f, 2.4f, 2.4f, 0.6f, 8, 16, engine, false)
        }
        // The hangar under the bow
        box(b, 0f, -5.4f, 28f, 4.2f, 0.7f, 7f, dark)
        box(b, 0f, -6.05f, 28f, 3.6f, 0.12f, 6.2f, Mat(floatArrayOf(1f, 0.7f, 0.35f), 0f, 0.4f, 0.8f))
        // Running lights along the sides
        for (i in 0 until 10) for (sd in intArrayOf(1, -1)) box(b, sd * 10.65f, 0.5f, -40f + i * 8.5f, 0.15f, 0.15f, 0.4f, Mat(if (sd > 0) floatArrayOf(0.2f, 1f, 0.3f) else floatArrayOf(1f, 0.15f, 0.1f), 0f, 0.4f, 1f))
    }

    /**
     * The fuel cab: a stubby tanker about 21 m long in cab yellow, a black-and-white chequered band along its cockpit,
     * a glowing sign on its roof, two big silver tanks slung either side, twin engines, and the hose boom on its port side.
     */
    private fun buildCab(b: Builder) {
        val yellow = Mat(lin(floatArrayOf(0.98f, 0.76f, 0.1f)), 0.25f, 0.35f)
        val dark = Mat(lin(floatArrayOf(0.09f, 0.09f, 0.1f)), 0.7f, 0.45f)
        val white = Mat(lin(floatArrayOf(0.92f, 0.92f, 0.9f)), 0.1f, 0.4f)
        val steel = Mat(lin(floatArrayOf(0.72f, 0.74f, 0.77f)), 0.9f, 0.25f)
        val glass = Mat(lin(floatArrayOf(0.05f, 0.09f, 0.14f)), 0.9f, 0.08f, 0.12f)
        val sign = Mat(floatArrayOf(1f, 0.86f, 0.45f), 0f, 0.4f, 1f)
        val engine = Mat(floatArrayOf(1f, 0.5f, 0.18f), 0f, 0.4f, 1f)
        val amber = Mat(floatArrayOf(1f, 0.6f, 0.12f), 0f, 0.4f, 1f)
        // The cockpit up front, its windscreen, and the roof sign
        box(b, 0f, 0.1f, 7.4f, 2.25f, 1.7f, 3.0f, yellow)
        ellipsoid(b, 0f, 0.75f, 9.45f, 1.75f, 0.8f, 1.25f, 10, 18, glass, false)
        box(b, 0f, 1.95f, 6.9f, 0.35f, 0.3f, 0.35f, dark)
        box(b, 0f, 2.45f, 6.9f, 1.25f, 0.34f, 0.5f, sign)
        // The chequered band down each side of the cockpit
        for (sd in intArrayOf(1, -1)) for (i in 0 until 7) for (row in 0..1) {
            val m = if ((i + row) % 2 == 0) dark else white
            box(b, sd * 2.28f, -0.55f + row * 0.5f, 4.9f + i * 0.72f, 0.06f, 0.24f, 0.35f, m)
        }
        // The spine back to the engines
        box(b, 0f, -0.1f, -1.3f, 1.45f, 1.25f, 7.6f, dark)
        box(b, 0f, 1.25f, -1.3f, 1.1f, 0.2f, 6.8f, yellow)
        // The tanks: one each side, with yellow bands and rounded ends
        for (sd in intArrayOf(1, -1)) {
            val x = sd * 2.85f
            cylinder(b, x, 0.1f, -7.2f, x, 0.1f, 4.4f, 1.6f, steel)
            ellipsoid(b, x, 0.1f, 4.4f, 1.6f, 1.6f, 1.05f, 10, 18, steel, false)
            ellipsoid(b, x, 0.1f, -7.2f, 1.6f, 1.6f, 1.05f, 10, 18, steel, false)
            for (z in floatArrayOf(-4.6f, -0.4f, 2.6f)) cylinder(b, x, 0.1f, z - 0.3f, x, 0.1f, z + 0.3f, 1.66f, yellow)
            // struts to the spine
            box(b, sd * 1.6f, 0.1f, -3.5f, 0.5f, 0.3f, 0.5f, dark); box(b, sd * 1.6f, 0.1f, 2.0f, 0.5f, 0.3f, 0.5f, dark)
            // running lights: red to port, green to starboard
            ellipsoid(b, sd * 4.42f, 0.1f, 3.9f, 0.16f, 0.16f, 0.16f, 5, 8, Mat(if (sd > 0) floatArrayOf(1f, 0.12f, 0.08f) else floatArrayOf(0.15f, 1f, 0.3f), 0f, 0.4f, 1f), false)
            ellipsoid(b, x, 1.75f, -6.6f, 0.18f, 0.18f, 0.18f, 5, 8, amber, false)
        }
        // The engines
        for (sd in intArrayOf(1, -1)) {
            cylinder(b, sd * 1.7f, 0.3f, -7.5f, sd * 1.7f, 0.3f, -10.1f, 0.85f, dark)
            ellipsoid(b, sd * 1.7f, 0.3f, -10.15f, 0.68f, 0.68f, 0.16f, 6, 12, engine, false)
        }
        // The hose boom on the port side, with its glowing coupling
        cylinder(b, 2.4f, 1.6f, 0.6f, 4.6f, 1.0f, 0.6f, 0.26f, dark)
        box(b, 3.0f, 1.75f, 0.6f, 0.6f, 0.4f, 0.55f, yellow)
        ellipsoid(b, 4.9f, 0.9f, 0.6f, 0.34f, 0.34f, 0.34f, 6, 10, amber, false)
    }

    /** A lumpy, cratered rock about one unit across. */
    private fun buildRock(b: Builder) {
        val n = Noise(0x0A57E01DL)
        val nu = 18; val nv = 30
        val dark = Mat(lin(floatArrayOf(0.36f, 0.33f, 0.3f)), 0.05f, 0.9f, -1f)
        val pale = Mat(lin(floatArrayOf(0.5f, 0.46f, 0.41f)), 0.05f, 0.85f, -1f)
        b.grid(nu + 1, nv, true, false, { i, j, out ->
            val th = PI.toFloat() * i / nu
            val ph = 2 * PI.toFloat() * j / nv
            val x = sin(th) * sin(ph); val y = cos(th); val z = sin(th) * cos(ph)
            val k = 1f + 0.28f * n.fbm(x * 1.4f, y * 1.4f, z * 1.4f, 4f) + 0.07f * n.fbm(x * 5f + 3f, y * 5f, z * 5f, 3f)
            out[0] = x * k * 1.1f; out[1] = y * k * 0.8f; out[2] = z * k
        }) { p, _ -> if (n.fbm(p[0] * 3f, p[1] * 3f, p[2] * 3f, 2f) > 0.1f) pale else dark }
    }

    /** A battleship's turret (same scale as the ship): a domed mount with twin barrels toward +z. */
    private fun buildTurret(b: Builder) {
        val hull = Mat(lin(floatArrayOf(0.28f, 0.28f, 0.3f)), 0.7f, 0.45f)
        val red = Mat(lin(floatArrayOf(0.6f, 0.08f, 0.05f)), 0.3f, 0.45f)
        cylinder(b, 0f, -0.9f, 0f, 0f, -0.3f, 0f, 1.2f, hull)
        ellipsoid(b, 0f, -0.3f, 0f, 1.05f, 0.85f, 1.05f, 8, 16, red, true)
        for (sd in intArrayOf(1, -1)) {
            cylinder(b, sd * 0.38f, 0.05f, 0.4f, sd * 0.38f, 0.05f, 2.9f, 0.17f, hull)
            ellipsoid(b, sd * 0.38f, 0.05f, 2.95f, 0.16f, 0.16f, 0.1f, 4, 8, Mat(floatArrayOf(1f, 0.4f, 0.15f), 0f, 0.4f, 1f), false)
        }
    }

    private fun buildStation(b: Builder) {
        val hull = Mat(lin(floatArrayOf(0.78f, 0.79f, 0.8f)), 0.35f, 0.4f)
        val hullDark = Mat(lin(floatArrayOf(0.32f, 0.34f, 0.37f)), 0.6f, 0.45f)
        val stripe = Mat(lin(floatArrayOf(0.95f, 0.5f, 0.12f)), 0.1f, 0.4f)
        val window = Mat(floatArrayOf(1f, 0.78f, 0.45f), 0f, 0.4f, 0.9f)
        val bayGlow = Mat(floatArrayOf(0.4f, 0.85f, 1f), 0f, 0.4f, 1f)
        val solar = Mat(floatArrayOf(0.01f, 0.025f, 0.07f), 0.6f, 0.15f)
        loft(b, floatArrayOf(-62f, 8f, -52f, 15f, -20f, 18f, 20f, 18f, 38f, 14f, 46f, 10f),
            floatArrayOf(-62f, 8f, -52f, 15f, -20f, 18f, 20f, 18f, 38f, 14f, 46f, 10f),
            floatArrayOf(-62f, 0f, 46f, 0f), 2.3f, 40, 36, hullDark) { p ->
            val z = p[2]
            when {
                abs(z - 12f) < 2.5f || abs(z + 34f) < 2.5f -> stripe
                abs(z - 28f) < 1.2f && (p[1] > 0f) -> window
                z < -50f || z > 40f -> hullDark
                else -> hull
            }
        }
        // The bay mouth: a glowing ring
        torus(b, 0f, 0f, 47f, 10.5f, 1.4f, 48, 10) { _ -> bayGlow }
        // The habitat ring, lit windows round its outer face, and its spokes
        torus(b, 0f, 0f, -4f, 70f, 7f, 120, 18) { p ->
            val rr = sqrt(p[0] * p[0] + p[1] * p[1])
            if (rr > 75.5f && abs(p[2] + 4f) < 2.2f) window else if (abs(p[2] + 4f) > 5.5f) hullDark else hull
        }
        for (k in 0 until 4) {
            val a = (k + 0.5f) * PI.toFloat() / 2
            cylinder(b, cos(a) * 16f, sin(a) * 16f, -4f, cos(a) * 64f, sin(a) * 64f, -4f, 2.6f, hullDark)
        }
        // Solar wings off the back
        for (sd in intArrayOf(1, -1)) {
            cylinder(b, sd * 12f, 0f, -50f, sd * 105f, 0f, -50f, 1.6f, hullDark)
            for (i in 0 until 3) box(b, sd * (34f + i * 26f), 0f, -50f, 11.5f, 0.5f, 10f, solar)
        }
        // Antenna and its beacon
        cylinder(b, 0f, 0f, -62f, 0f, 0f, -84f, 0.9f, hull)
        ellipsoid(b, 0f, 0f, -85f, 1.6f, 1.6f, 1.6f, 6, 12, Mat(floatArrayOf(1f, 0.15f, 0.1f), 0f, 0.4f, 1f), false)
        // Guide lights round the bay
        for (k in 0 until 8) {
            val a = k * PI.toFloat() / 4
            val col = if (k % 2 == 0) floatArrayOf(0.15f, 1f, 0.3f) else floatArrayOf(1f, 0.9f, 0.6f)
            ellipsoid(b, cos(a) * 14f, sin(a) * 14f, 44f, 0.9f, 0.9f, 0.9f, 6, 10, Mat(col, 0f, 0.4f, 1f), false)
        }
        stationDetail(b, hull, hullDark, stripe, window, bayGlow)
    }

    /** Everything that makes the station look lived in: containers, trusses, a dish, docking arms, radiators, lights. */
    private fun stationDetail(b: Builder, hull: Mat, hullDark: Mat, stripe: Mat, window: Mat, bayGlow: Mat) {
        val rng = Rng(4242)
        val cargoCols = arrayOf(floatArrayOf(0.85f, 0.42f, 0.12f), floatArrayOf(0.2f, 0.38f, 0.7f), floatArrayOf(0.82f, 0.82f, 0.8f),
            floatArrayOf(0.6f, 0.14f, 0.12f), floatArrayOf(0.3f, 0.5f, 0.32f))
        // Cargo containers stacked round the hub, two rings of them
        for (ringZ in floatArrayOf(-28f, -16f)) for (k in 0 until 10) {
            val a = (k + if (ringZ > -20f) 0.5f else 0f) * 2 * PI.toFloat() / 10
            if (rng.f() < 0.15f) continue
            val c = cargoCols[rng.int(cargoCols.size)]
            val m = Mat(lin(c), 0.4f, 0.5f)
            val r = 20.5f
            // (a box turned to sit flat against the hull: built along z, so placed by its centre and size only)
            box(b, cos(a) * r, sin(a) * r, ringZ, 3.2f, 3.2f, 5.2f, m)
        }
        // Long trusses out to the solar wings: two rails and zigzag struts
        for (sd in intArrayOf(1, -1)) {
            for (rail in floatArrayOf(-1.8f, 1.8f)) cylinder(b, sd * 14f, rail, -46f, sd * 108f, rail, -46f, 0.45f, hullDark)
            var x = 14f
            var up = true
            while (x < 106f) {
                val x2 = x + 6f
                cylinder(b, sd * x, if (up) -1.8f else 1.8f, -46f, sd * x2, if (up) 1.8f else -1.8f, -46f, 0.3f, hull)
                x = x2; up = !up
            }
            // A warning light at each tip
            ellipsoid(b, sd * 109f, 0f, -50f, 1.1f, 1.1f, 1.1f, 6, 10, Mat(floatArrayOf(1f, 0.2f, 0.15f), 0f, 0.4f, 1f), false)
        }
        // Radiator fins above and below the back of the hub
        for (sd in intArrayOf(1, -1)) box(b, 0f, sd * 22f, -41f, 0.4f, 6.5f, 6f, Mat(lin(floatArrayOf(0.9f, 0.9f, 0.88f)), 0.1f, 0.6f))
        // A comms dish on a mast
        cylinder(b, 0f, 15f, -22f, 0f, 30f, -22f, 0.8f, hullDark)
        ellipsoid(b, 0f, 33f, -22f, 7f, 2.2f, 7f, 8, 20, Mat(lin(floatArrayOf(0.85f, 0.86f, 0.88f)), 0.3f, 0.35f), true)
        cylinder(b, 0f, 33f, -22f, 0f, 37f, -22f, 0.3f, hull)
        // A second, smaller habitat ring further back
        torus(b, 0f, 0f, -36f, 34f, 3.2f, 72, 12) { p -> if (abs(p[2] + 36f) < 1.2f && sqrt(p[0] * p[0] + p[1] * p[1]) > 36.4f) window else hull }
        for (k in 0 until 6) {
            val a = k * PI.toFloat() / 3
            cylinder(b, cos(a) * 16f, sin(a) * 16f, -36f, cos(a) * 31f, sin(a) * 31f, -36f, 1.3f, hullDark)
        }
        // Pods on the big ring
        for (k in 0 until 8) {
            val a = (k + 0.25f) * PI.toFloat() / 4
            ellipsoid(b, cos(a) * 70f, sin(a) * 70f, -4f, 9f, 9f, 10f, 10, 18, hull, false)
            ellipsoid(b, cos(a) * 77.5f, sin(a) * 77.5f, -4f, 2.2f, 2.2f, 7f, 6, 12, window, false)
        }
        // Docking arms reaching forward round the bay, lit along their length
        for (k in 0 until 4) {
            val a = k * PI.toFloat() / 2
            val x0 = cos(a) * 12f; val y0 = sin(a) * 12f
            val x1 = cos(a) * 22f; val y1 = sin(a) * 22f
            cylinder(b, x0, y0, 38f, x1, y1, 62f, 1.2f, hullDark)
            box(b, x1, y1, 66f, 1.4f, 1.4f, 4.5f, hull)
            for (j in 0 until 4) {
                val t = (j + 0.5f) / 4
                ellipsoid(b, x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, 38f + 24f * t, 0.5f, 0.5f, 0.5f, 4, 8, Mat(floatArrayOf(0.3f, 0.9f, 1f), 0f, 0.4f, 1f), false)
            }
        }
        // The bay's dark mouth and the lit runway into it
        ellipsoid(b, 0f, 0f, 45.5f, 8.4f, 8.4f, 2.5f, 6, 24, Mat(floatArrayOf(0.004f, 0.005f, 0.008f), 0f, 0.9f), false)
        // Little lit windows down the hub
        for (k in 0 until 16) {
            val a = k * 2 * PI.toFloat() / 16
            for (z in floatArrayOf(-6f, 2f, 22f)) ellipsoid(b, cos(a) * 18.1f, sin(a) * 18.1f, z, 0.7f, 0.7f, 1.6f, 4, 8, window, false)
        }
        // Stripes round the docking ring
        torus(b, 0f, 0f, 40f, 14.6f, 0.6f, 40, 8) { _ -> stripe }
    }

    /** A ring of tube [r] round the z axis, [R] out, centred at z [cz]. */
    private fun torus(b: Builder, cx: Float, cy: Float, cz: Float, R: Float, r: Float, nu: Int, nv: Int, mat: (FloatArray) -> Mat) {
        b.grid(nu, nv, true, false, { i, j, out ->
            val a = 2 * PI.toFloat() * i / (nu - 1)
            val t = 2 * PI.toFloat() * j / nv
            val rr = R + r * cos(t)
            out[0] = cx + cos(a) * rr; out[1] = cy + sin(a) * rr; out[2] = cz + r * sin(t)
        }) { p, _ -> mat(p) }
    }

    /** A cluster of glowing crystal shards for resource [res], about a metre high, growing up (+y) from the ground. */
    private fun buildCrystals(b: Builder, res: Int) {
        val c = Trade.RES[res].color
        val main = Mat(lin(c), 0.05f, 0.12f, 0.5f)
        val pale = Mat(lin(floatArrayOf(0.5f + 0.5f * c[0], 0.5f + 0.5f * c[1], 0.5f + 0.5f * c[2])), 0.05f, 0.1f, 0.3f)
        val rng = Rng(9100L + res * 31L)
        val rock = Mat(lin(floatArrayOf(0.25f, 0.24f, 0.23f)), 0f, 0.8f)
        ellipsoid(b, 0f, -0.05f, 0f, 0.55f, 0.22f, 0.5f, 6, 12, rock, false)
        for (k in 0 until 7) {
            val ang = rng.range(0f, 6.283f)
            val off = if (k == 0) 0f else rng.range(0.12f, 0.38f)
            val bx = cos(ang) * off; val bz = sin(ang) * off
            val tilt = if (k == 0) rng.range(0f, 0.15f) else rng.range(0.25f, 0.7f)
            val dx = cos(ang) * sin(tilt); val dy = cos(tilt); val dz = sin(ang) * sin(tilt)
            val len = if (k == 0) 1.4f else rng.range(0.5f, 1.05f)
            val rad = if (k == 0) 0.2f else rng.range(0.08f, 0.15f)
            // Two axes across the shard
            val ax = if (abs(dy) < 0.9f) floatArrayOf(dz, 0f, -dx) else floatArrayOf(1f, 0f, 0f)
            val al = sqrt(ax[0] * ax[0] + ax[1] * ax[1] + ax[2] * ax[2]); ax[0] /= al; ax[1] /= al; ax[2] /= al
            val bxv = floatArrayOf(dy * ax[2] - dz * ax[1], dz * ax[0] - dx * ax[2], dx * ax[1] - dy * ax[0])
            val m = if (k % 3 == 2) pale else main
            b.grid(4, 6, true, true, { i, j, out ->
                val t = floatArrayOf(-0.25f, 0.72f, 0.88f, 1f)[i] * len
                val rr = floatArrayOf(1f, 1f, 0.55f, 0.0f)[i] * rad
                val a = 2 * PI.toFloat() * j / 6
                val ca = cos(a) * rr; val sa = sin(a) * rr
                out[0] = bx + dx * t + ax[0] * ca + bxv[0] * sa
                out[1] = dy * t + ax[1] * ca + bxv[1] * sa
                out[2] = bz + dz * t + ax[2] * ca + bxv[2] * sa
            }) { _, _ -> m }
        }
    }

    companion object {
        /** Laser bolts' cores (glowing; the light's colour), lengths and radii (metres): yours, your battleship's,
         * pirates', a battleship's heavy guns. */
        val BOLT_CORE = arrayOf(floatArrayOf(0.32f, 0.58f, 1f), floatArrayOf(0.3f, 0.56f, 1f), floatArrayOf(1f, 0.42f, 0.36f), floatArrayOf(1f, 0.62f, 0.3f))
        val BOLT_LEN = doubleArrayOf(22.0, 120.0, 18.0, 36.0)
        val BOLT_R = doubleArrayOf(0.13, 0.6, 0.12, 0.5)
        private fun c(r: Float, g: Float, b: Float) = floatArrayOf(r, g, b)
        val DESIGNS = arrayOf(
            Design("Kestrel", "Fighter", "Quick and nimble, with an engine pod on each wingtip: the ship you start with.", 1f, 1.15f, 1f,
                c(0.86f, 0.85f, 0.82f), c(0.95f, 0.45f, 0.12f), c(0.35f, 0.75f, 1f),
                floatArrayOf(-5.6f, 0.75f, -4.2f, 1.05f, -1.5f, 1.3f, 1.0f, 1.22f, 3.0f, 0.95f, 4.8f, 0.5f, 6.2f, 0.06f),
                floatArrayOf(-5.6f, 0.5f, -4.2f, 0.66f, -1.5f, 0.86f, 1.0f, 0.88f, 3.0f, 0.7f, 4.8f, 0.36f, 6.2f, 0.05f),
                floatArrayOf(-5.6f, 0.12f, -3.0f, 0.05f, 1.0f, 0.02f, 4.0f, -0.08f, 6.2f, -0.18f), 2.8f,
                floatArrayOf(0.62f, 2.1f, 0.62f, 0.5f, 1.9f),
                floatArrayOf(0.9f, 4.6f, 3.9f, 1.3f, 1.6f, 3.1f, 0.26f, 0.42f),
                arrayOf(floatArrayOf(1.35f, 0.02f, 0.6f, 5.6f), floatArrayOf(-1.35f, 0.02f, 0.6f, 5.6f)),
                floatArrayOf(0.55f, 0.38f, 1.25f, 2.3f, -2.6f)),
            Design("Longreach", "Explorer", "A long-range delta: the fastest pulse drive, wide swept wings, gentle in the turns.", 1.2f, 0.85f, 1.35f,
                c(0.9f, 0.92f, 0.93f), c(0.1f, 0.62f, 0.66f), c(0.4f, 1f, 0.9f),
                floatArrayOf(-6.4f, 0.7f, -4.5f, 0.9f, -1.0f, 1.0f, 2.5f, 0.85f, 5.0f, 0.5f, 7.6f, 0.05f),
                floatArrayOf(-6.4f, 0.45f, -4.5f, 0.6f, -1.0f, 0.75f, 2.5f, 0.66f, 5.0f, 0.4f, 7.6f, 0.05f),
                floatArrayOf(-6.4f, 0.1f, -2.0f, 0.05f, 3.0f, 0.0f, 7.6f, -0.12f), 2.4f,
                floatArrayOf(0.5f, 3.0f, 0.52f, 0.45f, 2.0f),
                floatArrayOf(0.8f, 6.2f, 4.4f, 1.0f, 0.8f, 4.2f, 0.22f, 0.8f),
                arrayOf(floatArrayOf(0f, 0.15f, 0.75f, 5.2f), floatArrayOf(1.3f, -0.15f, 0.42f, 4.2f), floatArrayOf(-1.3f, -0.15f, 0.42f, 4.2f)),
                floatArrayOf(0.3f, 0.1f, 1.6f, 2.6f, -3.3f)),
            Design("Bulwark", "Hauler", "A big, broad hauler with a wide cargo hull: slower to turn, but it shrugs off scrapes.", 0.82f, 0.7f, 0.95f,
                c(0.36f, 0.38f, 0.4f), c(0.98f, 0.76f, 0.12f), c(1f, 0.62f, 0.3f),
                floatArrayOf(-6.2f, 1.5f, -4.0f, 1.8f, 0.0f, 1.85f, 3.0f, 1.7f, 5.0f, 1.25f, 6.4f, 0.4f),
                floatArrayOf(-6.2f, 0.95f, -4.0f, 1.2f, 0.0f, 1.3f, 3.0f, 1.2f, 5.0f, 0.9f, 6.4f, 0.3f),
                floatArrayOf(-6.2f, 0.35f, 0.0f, 0.3f, 4.0f, 0.15f, 6.4f, -0.1f), 4.2f,
                floatArrayOf(1.3f, 3.6f, 0.9f, 0.5f, 1.4f),
                floatArrayOf(1.7f, 2.2f, 3.4f, 2.0f, 1.0f, 1.0f, 0.34f, 0.1f),
                arrayOf(floatArrayOf(1.1f, 0.85f, 0.55f, 4.0f), floatArrayOf(-1.1f, 0.85f, 0.55f, 4.0f),
                    floatArrayOf(1.1f, -0.35f, 0.55f, 4.0f), floatArrayOf(-1.1f, -0.35f, 0.55f, 4.0f)),
                floatArrayOf()),
            Design("Wren", "Shuttle", "A small, rounded shuttle that's easy to fly: a good all-rounder.", 0.92f, 1f, 1f,
                c(0.8f, 0.2f, 0.16f), c(0.95f, 0.9f, 0.8f), c(1f, 0.8f, 0.45f),
                floatArrayOf(-4.2f, 0.9f, -2.5f, 1.3f, 0.5f, 1.4f, 2.6f, 1.1f, 4.4f, 0.3f),
                floatArrayOf(-4.2f, 0.75f, -2.5f, 1.0f, 0.5f, 1.1f, 2.6f, 0.95f, 4.4f, 0.25f),
                floatArrayOf(-4.2f, 0.2f, 0.5f, 0.15f, 4.4f, 0.0f), 2.1f,
                floatArrayOf(0.75f, 2.1f, 0.85f, 0.6f, 1.4f),
                floatArrayOf(1.1f, 2.6f, 2.6f, 1.6f, 0.6f, 0.6f, 0.28f, 0.25f),
                arrayOf(floatArrayOf(0.8f, 0.0f, 0.5f, 3.4f), floatArrayOf(-0.8f, 0.0f, 0.5f, 3.4f)),
                floatArrayOf(0.4f, 0.0f, 1.0f, 1.8f, -2.4f)),
            Design("Seraph", "Exotic", "A strange, sharp-pronged ship: the quickest of all in a turn.", 1.18f, 1.35f, 1.2f,
                c(0.92f, 0.76f, 0.42f), c(0.55f, 0.2f, 0.85f), c(0.85f, 0.4f, 1f),
                floatArrayOf(-5.0f, 0.6f, -3.0f, 1.0f, 0.0f, 1.15f, 3.0f, 0.85f, 5.2f, 0.35f, 6.4f, 0.04f),
                floatArrayOf(-5.0f, 0.55f, -3.0f, 0.85f, 0.0f, 0.95f, 3.0f, 0.75f, 5.2f, 0.32f, 6.4f, 0.04f),
                floatArrayOf(-5.0f, 0.1f, 0.0f, 0.1f, 6.4f, 0.0f), 2.0f,
                floatArrayOf(0.55f, 2.4f, 0.55f, 0.45f, 1.7f),
                floatArrayOf(),
                arrayOf(floatArrayOf(0f, 0.1f, 0.65f, 4.6f)),
                floatArrayOf(), ring = true),
            // (its built stand-in has the Kestrel's shape)
            Design("Comet", "Racer", "A racer built round a huge pulse drive: over 100,000 mph between worlds. It carries little and costs a fortune.", 1.45f, 1.1f, 2.8f,
                c(0.93f, 0.94f, 0.96f), c(0.1f, 0.42f, 1f), c(0.45f, 0.78f, 1f),
                floatArrayOf(-5.6f, 0.75f, -4.2f, 1.05f, -1.5f, 1.3f, 1.0f, 1.22f, 3.0f, 0.95f, 4.8f, 0.5f, 6.2f, 0.06f),
                floatArrayOf(-5.6f, 0.5f, -4.2f, 0.66f, -1.5f, 0.86f, 1.0f, 0.88f, 3.0f, 0.7f, 4.8f, 0.36f, 6.2f, 0.05f),
                floatArrayOf(-5.6f, 0.12f, -3.0f, 0.05f, 1.0f, 0.02f, 4.0f, -0.08f, 6.2f, -0.18f), 2.8f,
                floatArrayOf(0.62f, 2.1f, 0.62f, 0.5f, 1.9f),
                floatArrayOf(0.9f, 4.6f, 3.9f, 1.3f, 1.6f, 3.1f, 0.26f, 0.42f),
                arrayOf(floatArrayOf(1.35f, 0.02f, 0.6f, 5.6f), floatArrayOf(-1.35f, 0.02f, 0.6f, 5.6f)),
                floatArrayOf(0.55f, 0.38f, 1.25f, 2.3f, -2.6f)),
        )
        val NOZZLES: Array<Array<FloatArray>> = Array(DESIGNS.size) { DESIGNS[it].nozzles }
        /** The made models (assets/models, CC0, Quaternius "Ultimate Spaceships") for each design and pirate. */
        val MODEL_FILES = arrayOf("kestrel", "longreach", "bulwark", "wren", "seraph", "comet")
        val PIRATE_FILES = arrayOf("raider", "marauder", "corsair", "reaver", "brute")
        /** The trade station designs: a ring, four arms out to modules, twin rings, and a wheel. */
        val STATION_FILES = arrayOf("station", "station_spoke", "station_twin", "station_wheel")
        /** The places' models, by kind (Places.POD, OUTPOST, WRECK, MONOLITH), and how far off they're drawn (metres). */
        val PLACE_FILES = arrayOf("pod", "outpost", "wreck", "monolith")
        const val PLACE_DRAW = 3600.0
        /** Which design [sys]'s station is (the same every time). */
        fun stationKind(sys: StarSystem) = Rng(Rng.mix(sys.seed, 0x57A710L)).int(STATION_FILES.size)
        /** How bright each pirate model's texture is on average (linear), the battleship hull's, and its parts' (for repainting). */
        val PIRATE_LUM = floatArrayOf(0.162f, 0.12f, 0.133f, 0.074f, 0.118f)
        const val BS_HULL_LUM = 0.065f
        const val BS_PARTS_LUM = 0.09f
        /** The most bones a made animal can have (skin.vert's uBones holds 3 rows each). */
        const val MAX_BONES = 48
        /** The hangar's lamps (from above, a little forward), the light all round, and what bounces off the floor. */
        val HANGAR_LIGHT_DIR = V3(0.25, 0.9, 0.35).norm()
        val HANGAR_LIGHT = floatArrayOf(2.4f, 2.3f, 2.1f)
        val HANGAR_AMB = floatArrayOf(0.34f, 0.37f, 0.42f)
        val HANGAR_GND = floatArrayOf(0.16f, 0.15f, 0.14f)
        /** Height of the landing pad's top (the hangar's floor is at 0). */
        const val HANGAR_PAD_TOP = 0.125
        private fun pair(x: Float, y: Float, z: Float, r: Float) = arrayOf(floatArrayOf(x, y, z, r), floatArrayOf(-x, y, z, r))
        /** Where the made models' engines are (x, y, z, radius; model space, read off their geometry). */
        val MODEL_NOZZLES: Array<Array<FloatArray>> = arrayOf(
            pair(5.47f, 1.8f, -3.6f, 0.55f) + pair(5.49f, -0.11f, -3.6f, 0.55f),
            arrayOf(floatArrayOf(0f, -0.16f, -7.1f, 0.7f)) + pair(1.72f, -0.03f, -4.7f, 0.6f),
            arrayOf(floatArrayOf(0f, 0.59f, -4.9f, 0.75f)) + pair(1.94f, 0.17f, -4.25f, 0.8f),
            arrayOf(floatArrayOf(0f, 0.41f, -4.85f, 0.8f)),
            arrayOf(floatArrayOf(0f, 1.37f, -6.1f, 0.6f)) + pair(1.7f, 0.88f, -4.6f, 0.55f),
            pair(8.37f, 4.06f, -6.4f, 0.55f) + pair(8.37f, 1.57f, -6.4f, 0.55f))
        val PIRATE_NOZZLES: Array<Array<FloatArray>> = arrayOf(
            arrayOf(floatArrayOf(0f, 0.58f, -5.6f, 0.85f)) + pair(2.15f, 0f, -5.4f, 0.55f),
            pair(1.37f, -0.1f, -5.65f, 0.85f) + pair(5.55f, 0.12f, -5.85f, 0.55f),
            arrayOf(floatArrayOf(0f, -0.05f, -5.95f, 1.0f)) + pair(3.53f, 0.06f, -5.2f, 0.55f),
            arrayOf(floatArrayOf(0f, 1.2f, -5.45f, 1.0f)) + pair(1.85f, 0.88f, -5.1f, 0.45f),
            arrayOf(floatArrayOf(0f, 0.18f, -4.05f, 0.8f)) + pair(1.45f, 0.41f, -3.1f, 0.9f) + pair(4.4f, 0.16f, -2.8f, 0.65f))

        private fun recolor(d: Design, name: String, paint: FloatArray, accent: FloatArray, glow: FloatArray) = Design(name, "Pirate", "", d.speed, d.agility, d.pulse,
            paint, accent, glow, d.halfW, d.halfH, d.midY, d.square, d.canopy, d.wing, d.engines, d.fin, d.ring)
        /**
         * Pirate ships (their made models are PIRATE_FILES; these built shapes stand in if a model can't be read, and
         * give their engines' glow): familiar shapes in black and blood red, gunmetal and hazard yellow, and so on.
         */
        val PIRATES = arrayOf(
            recolor(DESIGNS[0], "Raider", c(0.13f, 0.13f, 0.14f), c(0.8f, 0.1f, 0.07f), c(1f, 0.35f, 0.2f)),
            recolor(DESIGNS[3], "Marauder", c(0.25f, 0.25f, 0.27f), c(0.95f, 0.7f, 0.08f), c(1f, 0.45f, 0.15f)),
            recolor(DESIGNS[1], "Corsair", c(0.2f, 0.22f, 0.2f), c(0.45f, 0.75f, 0.2f), c(0.6f, 1f, 0.35f)),
            recolor(DESIGNS[4], "Reaver", c(0.16f, 0.12f, 0.12f), c(0.7f, 0.12f, 0.1f), c(1f, 0.3f, 0.25f)),
            recolor(DESIGNS[2], "Brute", c(0.28f, 0.24f, 0.2f), c(0.95f, 0.5f, 0.1f), c(1f, 0.55f, 0.2f)),
        )
    }
}
