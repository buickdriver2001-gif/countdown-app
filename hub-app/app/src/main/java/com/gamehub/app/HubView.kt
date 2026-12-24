package com.gamehub.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** One game in the hub. */
class GameEntry(val name: String, val pkg: String, val accent: Int, val icon: Int,
                val custom: Boolean = false, val drawable: android.graphics.drawable.Drawable? = null) {
    var installed = false
    /** Tile size in grid cells (width × height). */
    var tileW = 2
    var tileH = 1

    // Text layout, worked out once per tile size rather than every frame
    internal var rowsW = -1f; internal var rowsStep = -1f; internal var rowsSub: String? = null; internal var rowsBase = -1; internal var rows = 1
    internal var planW = -1f; internal var planH = -1f; internal var planBase = -1f; internal var planSub: String? = null
    internal var plan: TileText.Plan? = null
    // PS2 menu: the name as shown on its line (shortened with … only if it's too long), worked out once
    internal var listName: String? = null; internal var listNameW = -1f
}

/**
 * The hub screen: a dark void full of slowly turning towers of glowing glass cubes,
 * drifting motes of light, and a simple glowing menu of games.
 */
@SuppressLint("ViewConstructor")
class HubView(context: Context, var games: List<GameEntry>, private val onPick: (GameEntry) -> Unit,
              private val onAdd: () -> Unit, private val onRemove: (GameEntry) -> Unit, private val sfx: Sfx,
              private val onSettings: () -> Unit, private val onReorder: (Int, Int) -> Unit,
              private val onDrawer: () -> Unit, private val onRecent: () -> Unit,
              private val onSystem: () -> Unit) : View(context) {

    private val d = resources.displayMetrics.density
    /** Apps can be held and dragged to a new place (not while they're in A–Z order: then they always go back). */
    var canReorder = true
    /** An app was dragged while the list is in A–Z order (set by NEXUS: it says how to arrange them). */
    var onReorderBlocked: () -> Unit = {}
    private val rnd = Random(3)

    /** A column of small glass blocks. Heights slowly rise and fall. */
    private class Tower(val x: Float, val z: Float, val cubes: Int, val size: Float, val phase: Float, val swing: Float)
    /** Towers stand in clusters around you, like a city of light. */
    private class Cluster(val x: Float, val z: Float)
    private val clusters = List(8) {
        val a = it / 8f * 6.283f + rnd.nextFloat() * 0.5f
        val r = 7f + rnd.nextFloat() * 8f
        Cluster(sin(a) * r, cos(a) * r)
    }
    private val towers = clusters.flatMap { cl ->
        List(4 + rnd.nextInt(4)) {
            val ox = (rnd.nextFloat() - 0.5f) * 2.6f; val oz = (rnd.nextFloat() - 0.5f) * 2.6f
            Tower(cl.x + ox, cl.z + oz, 3 + rnd.nextInt(13), 0.42f + rnd.nextFloat() * 0.12f, rnd.nextFloat() * 6.283f, 1f + rnd.nextFloat() * 3f)
        }
    }
    /** Soft clouds of blue haze drifting through the scene (screen space). */
    private class Haze(var x: Float, val y: Float, val r: Float, val speed: Float, val alpha: Int)
    private val haze = List(7) { Haze(rnd.nextFloat(), 0.15f + rnd.nextFloat() * 0.7f, 0.35f + rnd.nextFloat() * 0.45f, (rnd.nextFloat() - 0.5f) * 0.02f, 18 + rnd.nextInt(22)) }
    private class Mote(var x: Float, var y: Float, var z: Float, val speed: Float)
    private val motes = List(70) { Mote((rnd.nextFloat() - 0.5f) * 30f, -4f + rnd.nextFloat() * 10f, (rnd.nextFloat() - 0.5f) * 30f, 0.15f + rnd.nextFloat() * 0.3f) }

    private var yaw = 0f
    private var t = 0f
    /** The world behind the menu: grey glass towers and balls of coloured light (after the PS2's start-up screen). */
    private val world = Ps2World(context)
    /** A NEXUS panel (Settings and the like) is open over the home screen: crystals come out, the menu steps back. */
    var panelOpen = false
        set(v) { field = v; invalidate() }
    private var crystalK = 0f
    /** The PS2-style crystals: a slow ring of them turning in the space above the menu. */
    private val crystals by lazy { Crystals(context) }
    private var homeCrystalK = 0f
    /** Start-up animation clock (the hub appears when it finishes). */
    private var bootT = 0f
    var booting = true
    private val BOOT_LEN = 5.2f
    /** How long the home screen takes to fade up: slow after the start-up show, quick otherwise. */
    private var introLen = 2.5f
    /** Taps count once the home screen has been fading up this long. */
    private var readyT = 1.2f

    /**
     * Straight to the home screen with a quick fade (no start-up show): used whenever Android simply
     * brings NEXUS back (after unlocking, from Recent Apps, or if it had to restart NEXUS in the background).
     */
    fun skipIntro() { booting = false; t = 0f; introLen = 0.45f; readyT = 0.12f; lastNs = 0L; invalidate() }
    private class Spark(val a: Float, val r0: Float, val speed: Float, val size: Float)
    private val bootSparks = List(140) { Spark(rnd.nextFloat() * 6.283f, 0.6f + rnd.nextFloat() * 0.8f, 0.6f + rnd.nextFloat() * 0.8f, 0.6f + rnd.nextFloat() * 1.6f) }
    private var lastNs = 0L
    private var selected = -1
    private var launchFlash = 0f
    private var pending: GameEntry? = null
    /** Fade up from black when coming back from an app. */
    private var enterFade = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.create("sans-serif-light", Typeface.NORMAL) }
    private val path = Path()
    private val rect = RectF()
    /** The clock follows the phone's 12 / 24-hour setting. */
    private var clock = SimpleDateFormat("h:mm a", Locale.getDefault())
    private var clock24: Boolean? = null

    private val rows = ArrayList<RectF>()
    /** Reused every frame: the tiles' touch areas, and the cached tile layout. */
    private val hitPool = ArrayList<RectF>()
    private val tileR = RectF()
    private val glyphR = RectF()
    private var packGames: List<GameEntry>? = null
    private var packSig = 0
    private var packOrder = ArrayList<Int>()
    private var packPos: Array<IntArray> = emptyArray()

    // Shaders made once and placed by moving/scaling the canvas, so drawing a frame creates no new objects
    private val hLine3 = LinearGradient(-1f, 0f, 1f, 0f, intArrayOf(Color.TRANSPARENT, Color.WHITE, Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
    private val ruleShader = LinearGradient(-1f, 0f, 1f, 0f, intArrayOf(Color.TRANSPARENT, Color.rgb(130, 180, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
    private val streakShader = LinearGradient(0f, 0f, 1f, 0f, Color.TRANSPARENT, Color.rgb(190, 220, 255), Shader.TileMode.CLAMP)
    private val shotShade = LinearGradient(0f, 0f, 0f, 1f, Color.argb(40, 2, 4, 14), Color.argb(235, 2, 4, 14), Shader.TileMode.CLAMP)
    private val flashGlow = RadialGradient(0f, 0f, 1f, Color.argb(200, 170, 210, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
    private val emberGlow = RadialGradient(0f, 0f, 1f, Color.argb(110, 255, 140, 50), Color.TRANSPARENT, Shader.TileMode.CLAMP)
    private val topFade = LinearGradient(0f, 0f, 0f, 1f, Color.rgb(4, 8, 24), Color.TRANSPARENT, Shader.TileMode.CLAMP)
    private val bottomFade = LinearGradient(0f, 0f, 0f, 1f, Color.TRANSPARENT, Color.rgb(2, 4, 12), Shader.TileMode.CLAMP)
    /** PS2 menu: a soft dark band behind the menu, so names stand out from the world behind. */
    private val menuScrim = LinearGradient(0f, 0f, 0f, 1f,
        intArrayOf(Color.TRANSPARENT, Color.argb(120, 2, 4, 14), Color.argb(120, 2, 4, 14), Color.TRANSPARENT),
        floatArrayOf(0f, 0.18f, 0.82f, 1f), Shader.TileMode.CLAMP)

    // Date and clock text, worked out once a second rather than every frame
    private var clockSec = -1L
    private var dateText = ""
    private var clockText = ""
    private fun updateClock() {
        val now = System.currentTimeMillis()
        if (now / 1000 == clockSec) return
        clockSec = now / 1000
        val h24 = try { android.text.format.DateFormat.is24HourFormat(context) } catch (_: Exception) { false }
        if (h24 != clock24) { clock24 = h24; clock = SimpleDateFormat(if (h24) "H:mm" else "h:mm a", Locale.getDefault()) }
        val date = Date(now)
        dateText = dateFmt.format(date).uppercase(); clockText = clock.format(date)
    }

    // ------------------------------------------------------------------ 3D helpers

    private var px = 0f; private var py = 0f; private var pz = 0f
    private val camY = 0.6f

    /** World point to screen; returns false when behind the camera. */
    private fun project(x: Float, y: Float, z: Float): Boolean {
        val c = cos(yaw); val s = sin(yaw)
        val xr = x * c - z * s
        val zr = x * s + z * c
        if (zr < 0.6f) return false
        val f = width * 0.95f
        px = width / 2f + xr / zr * f
        py = height * 0.42f - (y - camY) / zr * f
        pz = zr
        return true
    }

    // ------------------------------------------------------------------ drawing

    /** True while something covers NEXUS (the app drawer): stop animating to save battery. */
    var covered = false
        set(v) { field = v; if (!v) { lastNs = 0L; invalidate() } }

    /** Draws a frame; if anything ever goes wrong while drawing, that frame is skipped and noted, never a crash. */
    override fun onDraw(c: Canvas) {
        val saved = c.saveCount
        val t0 = System.nanoTime()
        try { drawFrame(c); notePerf(System.nanoTime() - t0) } catch (t: Throwable) {
            c.restoreToCount(saved)
            if (!drawProblemNoted) { drawProblemNoted = true; App.noteProblem(context, "the home screen", t) }
            postInvalidateOnAnimation()
        }
    }
    private var drawProblemNoted = false

    // ---- How long frames take to draw, for the diagnostics log (Settings → Help & guide → Report a problem):
    // a line a minute while the home screen is moving, so a slow phone's report shows where the time goes
    private var perfFrames = 0
    private var perfAll = 0L; private var perfWorld = 0L; private var perfObjects = 0L; private var perfSlow = 0
    private var perfSince = 0L
    private fun notePerf(ns: Long) {
        if (booting) return
        perfFrames++; perfAll += ns; if (ns > 16_000_000L) perfSlow++
        val now = android.os.SystemClock.uptimeMillis()
        if (perfSince == 0L) perfSince = now
        if (now - perfSince >= 60_000L && perfFrames > 30) {
            val secs = (now - perfSince) / 1000f
            fun ms(x: Long) = String.format(java.util.Locale.US, "%.1f", x / 1e6 / perfFrames)
            try {
                LockTrace.log(context, "home drawing: ${(perfFrames / secs).toInt()} frames a second, ${ms(perfAll)} ms each " +
                    "(world ${ms(perfWorld)}, objects ${ms(perfObjects)}), ${perfSlow * 100 / perfFrames}% slow, detail $quality")
            } catch (_: Throwable) {}
            perfFrames = 0; perfAll = 0; perfWorld = 0; perfObjects = 0; perfSlow = 0; perfSince = now
        }
    }

    private fun drawFrame(c: Canvas) {
        drewAt = android.os.SystemClock.uptimeMillis()
        // (A frame came before the Terminal rest ended: the rest is over; it starts again if all is still quiet)
        if (resting) { resting = false; removeCallbacks(nextFrame); framePosted = false }
        val now = System.nanoTime()
        val dt = if (lastNs == 0L) 0f else min(0.05f, (now - lastNs) / 1e9f)
        lastNs = now
        if (booting) {
            bootT += dt
            drawBoot(c)
            if (bootT >= BOOT_LEN) { booting = false; t = 0f; introLen = 2.5f; readyT = 1.2f }
            postInvalidateOnAnimation()
            return
        }
        t += dt
        yaw += dt * 0.045f
        // (A frame held back on purpose to save work isn't a sign of a slow phone)
        if (!pacedFrame) adaptQuality(dt)
        pacedFrame = false
        val w = width.toFloat(); val h = height.toFloat()
        val intro = min(1f, t / introLen)

        // Deep blue-black void with a soft horizon glow (or the archive's gray room; drawn once, then reused).
        // Terminal: its console is solid black over the whole screen, so nothing is drawn behind it (the world
        // and the spinning objects would only be hidden again, at a real cost every frame)
        if (terminal) c.drawColor(Color.BLACK)
        else {
            c.drawBitmap(backdrop(), 0f, 0f, null)
            when {
                archive -> drawDust(c, intro)
                dashboard -> drawRibbons(c, intro)
                desktop -> {}
                else -> {
                    val tw = System.nanoTime()
                    drawHaze(c, dt, intro)
                    world.quality = shownQuality()
                    world.draw(c, width, height, dt, intro, 0.6f, if (ps2Menu) 0.62f else if (dataGrid) 0.7f else 0.8f)
                    perfWorld += System.nanoTime() - tw
                }
            }
        }
        // (A panel open: the menu steps back; the panel's own layer shows the crystals)
        crystalK = if (panelOpen) min(1f, crystalK + dt * 2.5f) else max(0f, crystalK - dt * 3f)
        // The spinning objects (Settings → Spinning objects), across the whole screen behind the apps, in every
        // style, exactly as Object Studio's scene shows them and as they go on behind Settings (the same clock and
        // the same places, so they carry on without a jump when a panel opens: the panel's layer takes over)
        if (objectsOnHome && !objectsFailed) {
            homeCrystalK = if (panelOpen) max(0f, homeCrystalK - dt * 3f) else min(1f, homeCrystalK + dt * 1.2f)
            val ck = homeCrystalK * intro * 0.85f
            // (Notification boxes at the top: the objects step back behind them while they're there)
            val ckb = ck * (1f - 0.5f * boxesA * boxesVis)
            // (Should drawing them ever fail, they're left out rather than the home screen stopping)
            // (On a phone that's struggling, with less detail: see [adaptQuality])
            crystals.quality = shownQuality()
            val to = System.nanoTime()
            if (ckb > 0.01f && !terminal) try { crystals.draw(c, width, height, dt, ckb); perfObjects += System.nanoTime() - to } catch (e: Throwable) {
                objectsFailed = true; try { LockTrace.log(context, "spinning objects left out: ${e.javaClass.simpleName}") } catch (_: Throwable) {}
            }
        }
        drawMenu(c, intro, dt)

        if (launchFlash > 0f) {
            launchFlash -= dt
            val k = 1f - (launchFlash / LAUNCH_LEN).coerceIn(0f, 1f)
            // A soft glow blooms out of the chosen row, then everything sinks into deep blue-black
            val row = rows.getOrNull(selected)
            if (row != null) {
                val rad = max(1f, w * (0.2f + 1.4f * k))
                c.save(); c.translate(row.centerX(), row.centerY()); c.scale(rad, rad)
                fill.color = Color.WHITE; fill.alpha = (255 * (1f - k * 0.6f)).toInt(); fill.shader = flashGlow
                c.drawRect(-row.centerX() / rad, -row.centerY() / rad, (w - row.centerX()) / rad, (h - row.centerY()) / rad, fill); fill.shader = null
                c.restore()
            }
            if (archive) fill.color = Color.argb((235 * (k * k)).toInt().coerceIn(0, 255), 40, 42, 47)
            else fill.color = Color.argb((255 * (k * k)).toInt().coerceIn(0, 255), 2, 4, 14)
            c.drawRect(0f, 0f, w, h, fill)
            if (terminal && terminalDotX > 0f) {
                // The selected phosphor dot flashes, then breaks into a short-lived spray of green pixels.
                if (k < 0.12f) {
                    fill.color = Color.argb((255 * (1f - k / 0.12f)).toInt(), 155, 255, 175)
                    drawTerminalMark(c, terminalDotX, terminalDotY, (3.2f * (1f - k / 0.12f) + 0.5f) * d, fill.color)
                }
                for (i in 0 until 12) {
                    val angle = i * (Math.PI.toFloat() / 6f)
                    val travel = (5f + 27f * k) * d
                    val x = terminalDotX + cos(angle) * travel
                    val y = terminalDotY + sin(angle) * travel + k * k * 10f * d
                    val alpha = (220f * (1f - k)).toInt().coerceIn(0, 220)
                    if (alpha > 0) {
                        fill.color = Color.argb(alpha, 90 + (i % 3) * 18, 255, 125 + (i % 2) * 22)
                        c.drawCircle(x, y, (1.8f - 0.8f * k) * d, fill)
                    }
                }
            }
            // The app starts opening just after the glow begins (no waiting for the animation to finish);
            // the rest of the animation plays underneath as the app rises in over it. (Archive: it grows out of the
            // block where it's flown to.)
            if (k >= LAUNCH_START || launchFlash <= 0f) {
                if (archive && pending != null && !flyRect.isEmpty) launchRect.set(flyRect)
                val p = pending; pending = null; p?.let(onPick)
            }
        }
        if (enterFade > 0f) {
            enterFade -= dt
            val r = (enterFade / ENTER_LEN).coerceIn(0f, 1f)
            if (archive) fill.color = Color.argb((235 * r * r).toInt(), 40, 42, 47)
            else fill.color = Color.argb((255 * r * r).toInt(), 2, 4, 14)
            c.drawRect(0f, 0f, w, h, fill)
        }
        // Fade in from black at start-up
        if (intro < 1f) { fill.color = Color.argb(((1f - intro) * 255).toInt(), 0, 0, 0); c.drawRect(0f, 0f, w, h, fill) }
        if (!covered) {
            // Under NEXUS's cover (an app opening or closing, apps being closed): hold this frame and pause, so the
            // phone puts everything into the change; carry on the moment the cover starts to lift
            if (!NexusAccessibility.homeHidden) ignoreHidden = false
            if (NexusAccessibility.homeHidden && launchFlash <= 0f && !ignoreHidden) { removeCallbacks(resumeAfterCover); postDelayed(resumeAfterCover, 50) }
            // Nothing moving but the slow background: 30 frames a second (20 with battery saver on) whatever the
            // screen's refresh rate (it looks the same, for a half to a quarter of the work); a touch brings back
            // every frame at once
            else if (idle(intro)) {
                // (One frame waiting at a time, so an extra redraw from elsewhere can't start a second chain)
                val now = android.os.SystemClock.uptimeMillis()
                if (terminal && !scrollingNow()) rest()
                else if (!framePosted || now - framePostedAt > 250L) { framePosted = true; framePostedAt = now; pacedFrame = true; FramePace.idle(this, nextFrame) }
            }
            else postInvalidateOnAnimation()
        }
    }

    /**
     * Terminal style with nothing moving: nothing on it changes but the clock, so no frames at all until the clock's
     * minute turns over (or the phone's own bars are due to step back). A touch, or anything else that changes it,
     * brings frames back at once.
     */
    private var resting = false
    private fun rest() {
        removeCallbacks(nextFrame)
        var wait = 60_000L - System.currentTimeMillis() % 60_000L + 40L
        val bars = phoneBarsUntil
        if (bars != 0L && bars != Long.MAX_VALUE) wait = min(wait, bars - android.os.SystemClock.uptimeMillis() + 20L)
        // Terminal has a few slow ambient effects (scope trace, scan sweep and status LEDs).
        // Pace these at a light 8 FPS while idle rather than keeping the display at full refresh.
        if (terminal) wait = 120L
        wait = wait.coerceIn(16L, 60_040L)
        framePosted = true; framePostedAt = android.os.SystemClock.uptimeMillis(); pacedFrame = true
        resting = true
        postDelayed(nextFrame, wait)
    }

    private var framePosted = false
    private var framePostedAt = 0L
    /** The frame being drawn was paced on purpose (see [FramePace]). */
    private var pacedFrame = false
    private val nextFrame = Runnable { framePosted = false; postInvalidateOnAnimation() }
    /** When the screen was last touched. */
    private var touchedAt = 0L

    /** Terminal's still screen may sleep between touches, but never while a finger is moving. */
    private fun scrollingNow(): Boolean = dragging || scrollVel != 0f || homing || !snapTo.isNaN() || settling

    /** Only the slow background is moving (no touch for a moment, no scrolling or animations of the menu itself). */
    private fun idle(intro: Float): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - touchedAt < 2500L) return false
        if (intro < 1f || dragging || moveIndex >= 0 || scrollVel != 0f || homing || !snapTo.isNaN() || settling) return false
        if (launchFlash > 0f || enterFade > 0f || settle > 0f || pending != null) return false
        if (crystalK != 0f && crystalK != 1f) return false
        if ((boxesA != 0f && boxesA != 1f) || offMode != OFF_NONE || boxDown != BOX_NONE || innerVel != 0f) return false
        if (ps2Menu && homeCrystalK != 0f && homeCrystalK != 1f) return false
        return now - nothingOpenAt > NOTE_MS
    }

    private val resumeAfterCover = object : Runnable {
        override fun run() {
            if (!NexusAccessibility.homeHidden) { heldSince = 0L; invalidate(); return }
            val now = android.os.SystemClock.uptimeMillis()
            if (heldSince == 0L) heldSince = now
            // Held far longer than any screen change takes, with Recent Apps not up: something was left marked as
            // covering the home screen. Clear it, carry on, and note it
            if (now - heldSince > 3000L && !NexusAccessibility.recentsShowing) {
                LockTrace.log(context, "home screen held still for ${now - heldSince}ms: " + NexusAccessibility.unstickHome())
                heldSince = 0L; ignoreHidden = true; lastNs = 0L; invalidate()
                return
            }
            postDelayed(this, 50)
        }
    }
    /** When the home screen last drew a frame, and since when it has been holding still under a cover. */
    private var drewAt = 0L
    private var heldSince = 0L
    /** A cover marked as up was found to be left over: the home screen carries on until it's really gone. */
    private var ignoreHidden = false
    /** Is something really covering the home screen (All apps)? Set by NEXUS. */
    var stillCovered: () -> Boolean = { true }

    /**
     * A touch on a home screen that hasn't drawn a frame for a while: something left it paused (marked covered
     * with nothing over it, or a fade marked as up that isn't). It carries on at once, and the log says why.
     */
    private fun wake(ms: Long) {
        val why = ArrayList<String>()
        if (covered && !stillCovered()) { why.add("marked covered with nothing over it"); covered = false }
        if (NexusAccessibility.homeHidden && !NexusAccessibility.recentsShowing) { why.add(NexusAccessibility.unstickHome()); ignoreHidden = true }
        if (covered) return
        if (why.isEmpty()) why.add("its frames had stopped")
        LockTrace.log(context, "home screen hadn't moved for ${ms}ms (${why.joinToString()}): woken up")
        lastNs = 0L; invalidate()
    }

    /**
     * Start-up: sparks of light spiral in out of the dark, gather into a turning glass cube,
     * a burst of light, then the name, then the hub fades up.
     */
    private fun drawBoot(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val bt = bootT
        val cx0 = w / 2; val cy0 = h * 0.45f
        c.drawColor(Color.BLACK)
        val unit = min(w, h)
        // 1) Sparks spiral inward
        if (bt < 2.6f) {
            for (sp in bootSparks) {
                val k = ((bt * sp.speed) / 2.2f).coerceIn(0f, 1f)
                val r = sp.r0 * unit * (1f - k * k)
                val ang = sp.a + k * 3.5f
                val a = (min(1f, bt / 0.6f) * (1f - k * 0.3f) * 230).toInt()
                fill.color = Color.argb(a, 150, 195, 255)
                c.drawCircle(cx0 + cos(ang) * r, cy0 + sin(ang) * r * 0.75f, sp.size * d, fill)
            }
        }
        // 2) The glass cube forms and turns
        if (bt in 1.6f..4.2f) {
            val k = ((bt - 1.6f) / 0.9f).coerceIn(0f, 1f)
            val fade = 1f - ((bt - 3.6f) / 0.6f).coerceIn(0f, 1f)
            val size = unit * 0.12f * (0.4f + 0.6f * k)
            fill.shader = RadialGradient(cx0, cy0, size * 3f, intArrayOf(Color.argb((120 * k * fade).toInt(), 70, 130, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            c.drawCircle(cx0, cy0, size * 3f, fill); fill.shader = null
            bootCube(c, cx0, cy0, size, bt * 1.4f, (k * fade))
            // Light rays
            line.strokeWidth = 1.5f * d
            for (i in 0 until 12) {
                val a = i / 12f * 6.283f + bt * 0.4f
                line.color = Color.argb((60 * k * fade).toInt(), 160, 200, 255)
                c.drawLine(cx0 + cos(a) * size * 1.4f, cy0 + sin(a) * size * 1.4f, cx0 + cos(a) * size * (3f + 2f * k), cy0 + sin(a) * size * (3f + 2f * k), line)
            }
        }
        // 3) A burst of light
        if (bt in 3.3f..4.3f) {
            val k = (bt - 3.3f) / 1f
            val a = (sin(k * Math.PI).toFloat() * 255).toInt().coerceIn(0, 255)
            fill.shader = RadialGradient(cx0, cy0, unit * (0.2f + k * 1.2f), intArrayOf(Color.argb(a, 230, 240, 255), Color.argb(a / 3, 120, 170, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, fill); fill.shader = null
        }
        // 4) The name
        if (bt > 3.7f) {
            val k = ((bt - 3.7f) / 0.8f).coerceIn(0f, 1f)
            val out = ((bt - 4.6f) / 0.6f).coerceIn(0f, 1f)
            val a = (255 * k * (1f - out)).toInt()
            text.textAlign = Paint.Align.CENTER
            text.textSize = 36 * d
            text.letterSpacing = 0.9f - 0.55f * k
            text.setShadowLayer(18 * d, 0f, 0f, Color.argb(a, 80, 150, 255))
            text.color = Color.argb(a, 240, 246, 255)
            // (No name shown: just the light)
            text.setShadowLayer(0f, 0f, 0f, 0)
            text.letterSpacing = 0.15f
        }
    }

    private val bx = FloatArray(8); private val by = FloatArray(8)

    private fun bootCube(c: Canvas, cx0: Float, cy0: Float, s: Float, ang: Float, alpha: Float) {
        val ca = cos(ang); val sa = sin(ang); val cb = cos(0.5f); val sb = sin(0.5f)
        var i = 0
        for (yy in 0..1) for (zz in 0..1) for (xx in 0..1) {
            val x = (xx * 2 - 1).toFloat(); val y = (yy * 2 - 1).toFloat(); val z = (zz * 2 - 1).toFloat()
            val x1 = x * ca + z * sa; val z1 = -x * sa + z * ca
            val y2 = y * cb - z1 * sb; val z2 = y * sb + z1 * cb
            val persp = 3.2f / (3.2f + z2)
            bx[i] = cx0 + x1 * s * persp; by[i] = cy0 - y2 * s * persp
            i++
        }
        val faces = arrayOf(intArrayOf(0, 1, 3, 2), intArrayOf(4, 5, 7, 6), intArrayOf(0, 1, 5, 4), intArrayOf(2, 3, 7, 6), intArrayOf(0, 2, 6, 4), intArrayOf(1, 3, 7, 5))
        for (f in faces) {
            path.reset(); path.moveTo(bx[f[0]], by[f[0]])
            for (j in 1..3) path.lineTo(bx[f[j]], by[f[j]])
            path.close()
            fill.color = Color.argb((40 * alpha).toInt(), 90, 150, 255)
            c.drawPath(path, fill)
        }
        line.strokeWidth = 1.8f * d
        line.color = Color.argb((230 * alpha).toInt(), 170, 210, 255)
        val edges = intArrayOf(0, 1, 1, 3, 3, 2, 2, 0, 4, 5, 5, 7, 7, 6, 6, 4, 0, 4, 1, 5, 2, 6, 3, 7)
        var e = 0
        while (e < edges.size) { c.drawLine(bx[edges[e]], by[edges[e]], bx[edges[e + 1]], by[edges[e + 1]], line); e += 2 }
    }

    /**
     * Detail level for the background: 2 = everything, 1 = no grid floor, 0 = also no far towers / extras.
     * If the phone starts dropping frames, detail is lowered so taps and transitions stay smooth;
     * when there's room again it comes back.
     */
    private var quality = 2
    private var frameAvg = 1f / 60f
    private var slowFor = 0f
    private var fastFor = 0f

    /** The detail drawn: as much as the phone keeps up with, and at most medium while battery saver is on. */
    private fun shownQuality(): Int = if (FramePace.saverOn(this)) min(quality, 1) else quality

    private fun adaptQuality(dt: Float) {
        if (dt <= 0f || dt > 0.25f) return // ignore pauses (screen off, app switch)
        frameAvg += (dt - frameAvg) * 0.08f
        if (frameAvg > 1f / 45f) { slowFor += dt; fastFor = 0f } else if (frameAvg < 1f / 57f) { fastFor += dt; slowFor = 0f } else { slowFor = 0f; fastFor = 0f }
        if (slowFor > 1.2f && quality > 0) { quality--; slowFor = 0f }
        if (fastFor > 6f && quality < 2) { quality++; fastFor = 0f }
    }

    private var bgBmp: android.graphics.Bitmap? = null
    /** Which style's background [bgBmp] is. */
    private var bgArchive = ""
    private fun styleKey() = when { archive -> "archive"; dashboard -> "dash"; desktop -> "desk"; else -> "" }

    private fun backdrop(): android.graphics.Bitmap {
        val cur = bgBmp
        if (cur != null && cur.width == width && cur.height == height && bgArchive == styleKey()) return cur
        cur?.recycle()
        val w = width.toFloat(); val h = height.toFloat()
        val b = android.graphics.Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        bgArchive = styleKey()
        // (The same backgrounds as Recent Apps and the lock screen use, so they all match the style)
        StyleBackdrop.draw(c, w, h, d, when { archive -> "archive"; dashboard -> "dash"; desktop -> "desk"; else -> "nexus" })
        bgBmp = b
        return b
    }

    private val order = ArrayList<Int>()

    // Batched drawing buffers (reused every frame, so nothing is created while animating)
    private var vtx = FloatArray(6 * 2 * 5 * 12)
    private var vcol = IntArray(6 * 5 * 12 * 2)
    private var vn = 0
    private val lineBuf = Array(3) { FloatArray(4 * 12 * 12) }
    private val lineN = IntArray(3)
    private val useVertices = android.os.Build.VERSION.SDK_INT >= 29

    /** A soft round glow, drawn once and reused (scaled) for every glow on screen. */
    private val glowBmp: android.graphics.Bitmap by lazy {
        // (High resolution, with a smooth bell-shaped falloff: no rings, sharp at any size)
        val s = 256
        val b = android.graphics.Bitmap.createBitmap(s, s, android.graphics.Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(s / 2f, s / 2f, s / 2f,
            intArrayOf(Color.argb(255, 120, 170, 255), Color.argb(200, 105, 160, 255), Color.argb(130, 90, 150, 255), Color.argb(70, 80, 140, 255),
                Color.argb(30, 75, 130, 255), Color.argb(8, 70, 120, 255), Color.TRANSPARENT),
            floatArrayOf(0f, 0.14f, 0.3f, 0.48f, 0.66f, 0.84f, 1f), Shader.TileMode.CLAMP)
        Canvas(b).drawCircle(s / 2f, s / 2f, s / 2f, p)
        b
    }
    private val glowPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val glowDst = RectF()

    private fun glow(c: Canvas, x: Float, y: Float, r: Float, alpha: Int) {
        if (alpha <= 0 || r < 1f) return
        glowPaint.alpha = alpha.coerceIn(0, 255)
        glowDst.set(x - r, y - r, x + r, y + r)
        c.drawBitmap(glowBmp, null, glowDst, glowPaint)
    }

    private fun drawTowers(c: Canvas, intro: Float) {
        // Draw far towers first
        order.clear(); order.addAll(towers.indices)
        val cy = cos(yaw); val sy = sin(yaw)
        order.sortByDescending { val tw = towers[it]; tw.x * sy + tw.z * cy }
        for (i in order) {
            val tw = towers[i]
            if (quality == 0 && (tw.x * sy + tw.z * cy) > 11f) continue
            val bob = sin(t * 0.4f + tw.phase) * 0.06f
            // Heights breathe slowly, like the towers are alive
            val live = (tw.cubes + sin(t * 0.28f + tw.phase * 2f) * tw.swing).coerceAtLeast(1f)
            val built = (intro * 1.4f * live).toInt().coerceAtMost(live.toInt())
            vn = 0; lineN.fill(0)
            var fogT = 1f
            for (k in 0 until built) {
                val y0 = -3.4f + k * tw.size * 1.12f + bob
                fogT = addCube(tw.x, y0, tw.z, tw.size, k, tw)
            }
            flushTower(c, fogT)
        }
    }

    /** Glow pooled under each cluster of towers. */
    private fun clusterGlows(c: Canvas) {
        for (cl in clusters) if (project(cl.x, -3.5f, cl.z)) glow(c, px, py, width * 2.2f / pz, (110 * fogK(pz)).toInt())
    }

    private fun drawHaze(c: Canvas, dt: Float, intro: Float) {
        val w = width.toFloat(); val h = height.toFloat()
        for (hz in haze) {
            hz.x += hz.speed * dt
            if (hz.x < -0.6f) hz.x += 2.2f
            if (hz.x > 1.6f) hz.x -= 2.2f
            glow(c, hz.x * w, hz.y * h, hz.r * w, (hz.alpha * intro).toInt())
        }
    }

    /** A soft orb of light wandering slowly through the towers. */
    private fun drawOrb(c: Canvas, intro: Float) {
        val ox = sin(t * 0.07f) * 6f; val oz = cos(t * 0.05f) * 6f + 2f
        val oy = 0.8f + sin(t * 0.23f) * 1.2f
        if (!project(ox, oy, oz)) return
        val r = width * 0.9f / pz
        val pulse = 0.8f + 0.2f * sin(t * 1.7f)
        glow(c, px, py, r * 2.6f, (70 * intro * pulse).toInt())
        glow(c, px, py, r, (190 * intro * pulse).toInt())
        fill.color = Color.argb((235 * intro).toInt(), 235, 245, 255)
        c.drawCircle(px, py, max(1.5f, r * 0.14f), fill)
    }

    private fun flushTower(c: Canvas, fog: Float) {
        if (vn > 0) {
            if (useVertices) {
                c.drawVertices(Canvas.VertexMode.TRIANGLES, vn * 2, vtx, 0, null, 0, vcol, 0, null, 0, 0, fill.apply { color = Color.WHITE; shader = null })
            } else {
                // Older Android: draw the triangles as small paths
                var v = 0
                while (v < vn) {
                    path.reset(); path.moveTo(vtx[v * 2], vtx[v * 2 + 1]); path.lineTo(vtx[v * 2 + 2], vtx[v * 2 + 3]); path.lineTo(vtx[v * 2 + 4], vtx[v * 2 + 5]); path.close()
                    fill.color = vcol[v]; c.drawPath(path, fill); v += 3
                }
            }
        }
        line.strokeWidth = max(0.6f, 1.2f * d * fog)
        for (b in 0 until 3) {
            if (lineN[b] == 0) continue
            line.color = Color.argb(((70 + 60 * b) * fog).toInt(), 150 + 30 * b, 195 + 20 * b, 255)
            c.drawLines(lineBuf[b], 0, lineN[b], line)
        }
    }

    private fun fogK(z: Float) = (1f - (z - 4f) / 16f).coerceIn(0.12f, 1f)

    private val cx = FloatArray(8); private val cyA = FloatArray(8)
    private val faces = arrayOf(intArrayOf(4, 5, 7, 6), intArrayOf(0, 1, 5, 4), intArrayOf(2, 3, 7, 6), intArrayOf(0, 2, 6, 4), intArrayOf(1, 3, 7, 5))
    private val quadOrder = intArrayOf(0, 1, 2, 0, 2, 3)
    private val edges = intArrayOf(0, 1, 1, 3, 3, 2, 2, 0, 4, 5, 5, 7, 7, 6, 6, 4, 0, 4, 1, 5, 2, 6, 3, 7)

    /** Adds one glass cube's faces and edges to the batch. Returns its fog amount. */
    private fun addCube(x: Float, y: Float, z: Float, s: Float, k: Int, tw: Tower): Float {
        val h = s / 2
        var i = 0
        for (dy in 0..1) for (dz in 0..1) for (dx in 0..1) {
            if (!project(x + (dx * 2 - 1) * h, y + dy * s, z + (dz * 2 - 1) * h)) return 1f
            cx[i] = px; cyA[i] = py
            i++
        }
        project(x, y + h, z)
        val fog = fogK(pz)
        // Some cubes shimmer brighter now and then
        val twinkle0 = max(0f, sin(t * 1.3f + tw.phase * 3f + k * 1.7f)).let { it * it * it * it }
        // Every few seconds a band of white light passes across all the towers
        val pass = (t % PASS_EVERY) / PASS_LEN
        val bandX = -0.3f * width + pass * width * 1.6f
        val sweep = if (pass <= 1f) kotlin.math.exp(-((px - bandX) / (70 * d)).let { it * it }) else 0f
        val twinkle = min(1f, twinkle0 + sweep * 1.2f)
        val base = 26 + (40 * twinkle).toInt()
        if (vtx.size < (vn + 30) * 2) { vtx = vtx.copyOf(vtx.size * 2); vcol = vcol.copyOf(vcol.size * 2) }
        for (fi in faces.indices) {
            val f = faces[fi]
            val top = fi == 0
            val col = Color.argb(((if (top) base + 20 else base) * fog).toInt(), if (top) 120 else 60, if (top) 170 else 115, 255)
            for (j in quadOrder) {
                vtx[vn * 2] = cx[f[j]]; vtx[vn * 2 + 1] = cyA[f[j]]; vcol[vn] = col; vn++
            }
        }
        // Edges go into one of three brightness groups
        val b = (twinkle * 2.99f).toInt().coerceIn(0, 2)
        var buf = lineBuf[b]
        if (buf.size < lineN[b] + 48) { buf = buf.copyOf(buf.size * 2); lineBuf[b] = buf }
        var e = 0
        while (e < edges.size) {
            buf[lineN[b]++] = cx[edges[e]]; buf[lineN[b]++] = cyA[edges[e]]
            buf[lineN[b]++] = cx[edges[e + 1]]; buf[lineN[b]++] = cyA[edges[e + 1]]
            e += 2
        }
        return fog
    }

    private val PASS_EVERY = 6.5f
    private val PASS_LEN = 2.2f

    /** A faint grid far below, with a scan ring pulsing out from the middle. */
    private val gridBuf = Array(4) { FloatArray(1024) }
    private val gridN = IntArray(4)

    private fun drawGrid(c: Canvas, intro: Float) {
        val gy = -3.6f
        val span = 22f
        gridN.fill(0)
        var gx = -span
        while (gx <= span) {
            gridLine(gx, gy, -span, gx, gy, span)
            gridLine(-span, gy, gx, span, gy, gx)
            gx += 2.75f
        }
        // Nearer lines are brighter: four brightness groups, one draw call each
        line.strokeWidth = 1f * d
        for (b in 0 until 4) {
            if (gridN[b] == 0) continue
            line.color = Color.argb(((8 + b * 8) * intro).toInt(), 110, 160, 255)
            c.drawLines(gridBuf[b], 0, gridN[b], line)
        }
        // Scan ring
        val k = (t % 5f) / 5f
        val rr = 1f + k * 21f
        val a = ((1f - k) * 120 * intro).toInt()
        line.color = Color.argb(a, 120, 180, 255); line.strokeWidth = 1.4f * d
        var prevOk = false; var lx = 0f; var ly = 0f
        for (i in 0..56) {
            val ang = i / 56f * 6.283f
            val ok = project(sin(ang) * rr, gy, cos(ang) * rr)
            if (ok && prevOk) c.drawLine(lx, ly, px, py, line)
            prevOk = ok; lx = px; ly = py
        }
    }

    private fun gridLine(x0: Float, y: Float, z0: Float, x1: Float, y1: Float, z1: Float) {
        // Short pieces so the far end can fade and pieces behind the camera are skipped
        val n = 6
        var prevOk = false; var lx = 0f; var ly = 0f; var lz = 0f
        for (i in 0..n) {
            val u = i.toFloat() / n
            val ok = project(x0 + (x1 - x0) * u, y + (y1 - y) * u, z0 + (z1 - z0) * u)
            if (ok && prevOk) {
                val b = (fogK((pz + lz) / 2) * 3.99f).toInt().coerceIn(0, 3)
                var buf = gridBuf[b]
                if (buf.size < gridN[b] + 4) { buf = buf.copyOf(buf.size * 2); gridBuf[b] = buf }
                buf[gridN[b]++] = lx; buf[gridN[b]++] = ly; buf[gridN[b]++] = px; buf[gridN[b]++] = py
            }
            prevOk = ok; lx = px; ly = py; lz = pz
        }
    }

    /** One thin tilted ring around the whole scene, with a light travelling along it. */
    private fun drawOrbit(c: Canvas, intro: Float) {
        val r = 9.5f
        line.strokeWidth = 1f * d
        var prevOk = false; var lx = 0f; var ly = 0f
        val tilt = 0.22f
        for (i in 0..96) {
            val ang = i / 96f * 6.283f
            val x = sin(ang) * r; val z = cos(ang) * r
            val ok = project(x, 1.2f + sin(ang + 1f) * r * tilt, z)
            if (ok && prevOk) { line.color = Color.argb((34 * fogK(pz) * intro).toInt(), 160, 200, 255); c.drawLine(lx, ly, px, py, line) }
            prevOk = ok; lx = px; ly = py
        }
        val ang = t * 0.35f
        if (project(sin(ang) * r, 1.2f + sin(ang + 1f) * r * tilt, cos(ang) * r)) {
            val rad = max(2f, 30 * d / pz)
            glow(c, px, py, rad * 3f, (230 * intro).toInt())
        }
    }

    private class Streak(var x: Float, val y: Float, val len: Float, val speed: Float, val alpha: Int)
    private val streaks = ArrayList<Streak>()

    /** Faint lines of light that zip across now and then. */
    private fun drawStreaks(c: Canvas, dt: Float, intro: Float) {
        if (rnd.nextFloat() < dt * 0.9f) {
            val dir = if (rnd.nextBoolean()) 1f else -1f
            streaks.add(Streak(if (dir > 0) -200 * d else width + 200 * d, height * (0.05f + rnd.nextFloat() * 0.85f),
                (60 + rnd.nextFloat() * 140) * d, dir * (500 + rnd.nextFloat() * 700) * d, 40 + rnd.nextInt(70)))
        }
        val it = streaks.iterator()
        while (it.hasNext()) {
            val s = it.next()
            s.x += s.speed * dt
            if (s.x < -400 * d || s.x > width + 400 * d) { it.remove(); continue }
            val tail = s.x - kotlin.math.sign(s.speed) * s.len
            val span = s.x - tail
            if (kotlin.math.abs(span) < 0.5f) continue
            c.save(); c.translate(tail, 0f); c.scale(span, 1f)
            fill.color = Color.WHITE; fill.alpha = (s.alpha * intro).toInt().coerceIn(0, 255); fill.shader = streakShader
            c.drawRect(0f, s.y, 1f, s.y + 1f * d, fill); fill.shader = null
            c.restore()
        }
    }

    private fun drawMotes(c: Canvas, dt: Float, intro: Float) {
        for (mi in motes.indices) {
            val m = motes[mi]
            if (quality == 0 && mi % 2 == 1) continue
            m.y += m.speed * dt
            if (m.y > 7f) { m.y = -4f }
            if (!project(m.x, m.y, m.z)) continue
            val a = (fogK(pz) * 200 * intro * (0.5f + 0.5f * sin(t * 2f + m.x))).toInt().coerceIn(0, 255)
            fill.color = Color.argb(a, 180, 215, 255)
            c.drawCircle(px, py, max(1f, 2.4f * d * 6f / pz), fill)
        }
    }

    /** Room left at the bottom for NEXUS's Back / Home / Recent buttons (0 when they're off). */
    var navInset = 0f
        set(v) { field = v; invalidate() }

    // Scrolling list state
    private var scroll = 0f
    private var scrollVel = 0f
    /** Gliding back to the top (Home pressed while already on NEXUS). */
    private var homing = false
    /** Swiping down from the top of the list: opens the notifications (set by NEXUS). */
    var onPullDown: () -> Unit = {}
    private var pullArmed = false
    // ---- Notification boxes at the top of the home screen, like the NEXUS lock screen's (while there are any). They're
    // part of the list: scroll down through your apps and they go up and away with it. Up to two show at a time (a
    // third peeks out when there are more): swipe up and down on them to scroll through. Tap one to open it, swipe
    // it sideways to clear it.
    // What they say shows, as in the phone's own notification shade: the phone is unlocked here (never while it's locked).
    var notifBoxes = true
    /** A box was tapped: open what the notification leads to (set by NEXUS), from where the box is. */
    var onNotification: (NexusNotifications.Item, RectF) -> Unit = { _, _ -> }
    private class Box(val item: NexusNotifications.Item, val head: String, val title: String, val body: String, val icon: android.graphics.drawable.Drawable?)
    private var boxes: List<Box> = emptyList()
    private var boxesFrom: List<NexusNotifications.Item>? = null
    private var boxesW = -1f
    private var boxesMinute = -1L
    private val boxRects = Array(MAX_BOXES) { RectF() }
    private var boxShown = 0
    /** The part of the screen the notification area shows in right now. */
    private val vpRect = RectF()
    /** The room the boxes take (grows and shrinks smoothly) and how far they've faded in. */
    private var boxesH = 0f
    private var boxesA = 0f
    /** How much of the area is still on screen (it goes up with the list): the crystals behind dim only while it shows. */
    private var boxesVis = 0f
    /** Scrolling through the notifications themselves (when more than fit). */
    private var innerScroll = 0f
    private var innerVel = 0f
    private var innerMax = 0f
    /** A swipe on the boxes going up or down (scrolls them, then the list), and whether they took the last of it. */
    private var boxVertical = false
    private var boxInner = false
    /** Tiles: the room at the top of the list the notification area takes (it scrolls with the tiles). */
    private var tileHdr = 0f
    /** Boxes swiped away, until the notifications are really gone. */
    private val clearedKeys = HashSet<String>()
    private var boxDown = BOX_NONE
    private var boxSwiping = false
    /** One box moved sideways: held under the finger, springing back, or flying off to be cleared. */
    private var offKey: String? = null
    private var offItem: NexusNotifications.Item? = null
    private var offDx = 0f
    private var offMode = OFF_NONE
    private val boxTp = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var lockedAt = 0L
    private var locked = false

    /** The phone's lock is on (the home screen only glimpsed behind the lock screen): the boxes never show then. */
    private fun phoneLocked(): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lockedAt > 400L || lockedAt == 0L) {
            lockedAt = now
            locked = try { context.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true } catch (_: Exception) { false }
        }
        return locked
    }

    /** Builds the boxes' text (shortened to fit) when the notifications, the width or the minute change. */
    private fun buildBoxes(w: Float) {
        val items = NexusNotifications.homeItems
        val minute = System.currentTimeMillis() / 60_000
        if (items === boxesFrom && w == boxesW && minute == boxesMinute) return
        boxesFrom = items; boxesW = w; boxesMinute = minute
        if (clearedKeys.isNotEmpty()) { val live = items.flatMap { it.keys }.toHashSet(); clearedKeys.retainAll(live) }
        val textW = w - 32 * d - 14 * d - 30 * d - 12 * d - 14 * d
        boxTp.typeface = text.typeface
        boxes = items.filter { it.key !in clearedKeys }.map { it2 ->
            val ago = ((System.currentTimeMillis() - it2.time) / 60_000).coerceAtLeast(0)
            val whenTxt = when { ago < 1 -> "now"; ago < 60 -> "${ago}m"; ago < 24 * 60 -> "${ago / 60}h"; else -> "${ago / (24 * 60)}d" }
            boxTp.letterSpacing = 0.08f; boxTp.textSize = 11 * d
            val head = android.text.TextUtils.ellipsize(it2.app.uppercase() + (if (it2.count > 1) "  ·  ${it2.count}" else "") + "  ·  " + whenTxt,
                boxTp, textW, android.text.TextUtils.TruncateAt.END).toString()
            boxTp.letterSpacing = 0.01f; boxTp.textSize = 14.5f * d
            val title = android.text.TextUtils.ellipsize(it2.title, boxTp, textW, android.text.TextUtils.TruncateAt.END).toString()
            boxTp.textSize = 13 * d
            val body = android.text.TextUtils.ellipsize(it2.text, boxTp, textW, android.text.TextUtils.TruncateAt.END).toString()
            // The app's icon (or, for one NEXUS has no icon for, that notification's own small symbol)
            Box(it2, head, title, body, AppCache.get(context, it2.pkg)?.icon
                ?: NexusNotifications.barIcons.firstOrNull { b -> b.pkg == it2.pkg }?.drawable)
        }
    }

    /**
     * Draws the notification area from [top] (it scrolls with the list, so this moves up as you scroll down), never
     * above [clipTop]. Up to two boxes show, with the top of a third peeking out when there are more: they scroll.
     */
    private fun drawBoxes(c: Canvas, w: Float, top: Float, clipTop: Float, fade: Float, dt: Float) {
        val boxH = 64 * d; val step = 72 * d
        // The one moved sideways: springing back, or flying off (then it's cleared, as in the notification shade)
        when (offMode) {
            OFF_BACK -> { offDx *= kotlin.math.exp(-dt * 16f); if (kotlin.math.abs(offDx) < 0.5f) { offMode = OFF_NONE; offKey = null; offDx = 0f } }
            OFF_FLY -> {
                offDx += (if (offDx < 0f) -1f else 1f) * dt * 2400f * d
                if (kotlin.math.abs(offDx) > w) {
                    offItem?.let { it2 -> clearedKeys.addAll(it2.keys); NexusNotifications.swipedAway(context, it2) }
                    offMode = OFF_NONE; offKey = null; offItem = null; offDx = 0f; boxesFrom = null
                }
            }
        }
        // Scrolling through them: a flick glides on and stops at the ends
        val n = min(boxes.size, MAX_BOXES)
        innerMax = max(0f, n * step - 8 * d - boxesH)
        if (innerVel != 0f && boxDown == BOX_NONE) {
            innerScroll += innerVel * dt
            innerVel *= kotlin.math.exp(-dt * 2.6f)
            if (kotlin.math.abs(innerVel) < 20f * d || innerScroll <= 0f || innerScroll >= innerMax) innerVel = 0f
        }
        innerScroll = innerScroll.coerceIn(0f, innerMax)
        vpRect.set(16 * d, max(top, clipTop), w - 16 * d, top + boxesH)
        boxShown = 0
        if (vpRect.height() <= 1f) { for (i in 0 until MAX_BOXES) boxRects[i].setEmpty(); return }
        c.save()
        c.clipRect(0f, vpRect.top, w, vpRect.bottom)
        for (i in 0 until MAX_BOXES) {
            val r = boxRects[i]
            if (i >= n) { r.setEmpty(); continue }
            val y = top + i * step - innerScroll
            if (y >= vpRect.bottom || y + boxH <= vpRect.top) { r.setEmpty(); continue }
            val b = boxes[i]
            val dx = if (b.item.key == offKey) offDx else 0f
            // Partly out of the area (the one peeking out below, or one scrolled half away): softer
            val inArea = (min(1f, (top + boxesH - y) / (boxH * 0.85f)) * min(1f, (y + boxH - top) / (boxH * 0.85f))).coerceIn(0f, 1f)
            // Going up under the status row as the list scrolls: it fades on the way
            val under = ((y + boxH - clipTop - 12 * d) / boxH).coerceIn(0f, 1f)
            val fa = fade * inArea * under * (1f - (kotlin.math.abs(dx) / (w * 0.7f)).coerceIn(0f, 1f))
            r.set(16 * d + dx, y, w - 16 * d + dx, y + boxH)
            boxShown = i + 1
            if (fa > 0.01f) drawBox(c, b, r, fa, i == boxDown && !boxSwiping && !boxVertical && !dragging)
        }
        c.restore()
        // More than fit: a thin scroll bar beside them
        if (innerMax > 0f) {
            val trackT = top + 6 * d; val trackH = boxesH - 12 * d
            val thumbH = max(18 * d, trackH * boxesH / (boxesH + innerMax))
            val ty = trackT + (trackH - thumbH) * (innerScroll / innerMax)
            glyphR.set(w - 10 * d, max(ty, vpRect.top), w - 8 * d, ty + thumbH)
            if (glyphR.height() > 1f) { fill.color = Color.argb((130 * fade).toInt(), 140, 190, 255); c.drawRoundRect(glyphR, d, d, fill) }
        }
        text.textAlign = Paint.Align.LEFT; text.letterSpacing = 0.12f
    }

    /** One box: dark glass with a thin light edge, the app's icon, then app · count · time, the title and the message. */
    private fun drawBox(c: Canvas, b: Box, r: RectF, fa: Float, pressed: Boolean) {
        val rad = 16 * d
        // Nearly solid, so the crystals behind never show through the words
        fill.color = Color.argb((205 * fa).toInt(), 10, 22, 54)
        c.drawRoundRect(r, rad, rad, fill)
        fill.color = Color.argb(((if (pressed) 80 else 34) * fa).toInt(), 50, 110, 230)
        c.drawRoundRect(r, rad, rad, fill)
        line.strokeWidth = 1f * d; line.color = Color.argb(((if (pressed) 170 else 100) * fa).toInt(), 140, 190, 255)
        c.drawRoundRect(r, rad, rad, line)
        val ix = r.left + 14 * d; val isz = 30 * d; val iy = r.centerY() - isz / 2
        b.icon?.let { ic -> ic.setBounds(ix.toInt(), iy.toInt(), (ix + isz).toInt(), (iy + isz).toInt()); ic.alpha = (255 * fa).toInt(); ic.draw(c); ic.alpha = 255 }
        val tx = ix + isz + 12 * d
        text.textAlign = Paint.Align.LEFT
        text.textSize = 11 * d; text.letterSpacing = 0.08f; text.color = Color.argb((150 * fa).toInt(), 170, 200, 245)
        val hasTitle = b.title.isNotEmpty()
        c.drawText(b.head, tx, if (hasTitle) r.top + 19 * d else r.top + 25 * d, text)
        text.letterSpacing = 0.01f
        if (hasTitle) {
            text.textSize = 14.5f * d; text.color = Color.argb((240 * fa).toInt(), 240, 245, 255)
            c.drawText(b.title, tx, r.top + 38 * d, text)
            text.textSize = 13 * d; text.color = Color.argb((175 * fa).toInt(), 205, 220, 245)
            c.drawText(b.body, tx, r.top + 55 * d, text)
        } else {
            text.textSize = 14 * d; text.color = Color.argb((220 * fa).toInt(), 225, 235, 255)
            c.drawText(b.body, tx, r.top + 46 * d, text)
        }
    }

    private fun boxAt(x: Float, y: Float): Int {
        if (boxesA < 0.6f || !vpRect.contains(x, y)) return BOX_NONE
        for (i in 0 until boxShown) if (boxRects[i].contains(x, y)) return i
        return BOX_NONE
    }

    /** Clears a box's notifications at once (TalkBack's Dismiss). */
    private fun clearBox(b: Box) {
        clearedKeys.addAll(b.item.keys); NexusNotifications.swipedAway(context, b.item); boxesFrom = null; invalidate()
    }

    /** NEXUS's buttons step aside while the phone's own buttons show over them (set by NEXUS). */
    var onPhoneBars: (Boolean) -> Unit = {}
    /** Notification icons in the status bar (Settings → Home screen). */
    var notifIcons = true
    /** The touch started on the status bar: it's for the notifications and never moves the list. */
    private var fromBar = false
    private var barPulled = false
    /**
     * A swipe down from the top shows the phone's own status bar and buttons over NEXUS's for a moment (and as the
     * notification shade closes): until when NEXUS's status row and buttons stay out of their way, so there's never
     * two of each (0: not now; MAX: until NEXUS is back in front).
     */
    private var phoneBarsUntil = 0L
    private var stripA = 1f

    private fun phoneBarsComing() {
        phoneBarsUntil = android.os.SystemClock.uptimeMillis() + 3000L
        onPhoneBars(true); invalidate()
    }

    /** NEXUS's window lost or got back the focus (e.g. the notification shade came down over it or went away). */
    fun focusChanged(has: Boolean) {
        if (phoneBarsUntil == 0L) return
        phoneBarsUntil = if (has) android.os.SystemClock.uptimeMillis() + 600L else Long.MAX_VALUE
        invalidate()
    }

    /** NEXUS left for an app (or a picture of it is taken): its own status row and buttons are simply there. */
    fun phoneBarsGone() {
        if (phoneBarsUntil == 0L && stripA >= 1f) return
        phoneBarsUntil = 0L; stripA = 1f; onPhoneBars(false)
    }
    private var maxScroll = 0f
    private var listTop = 0f
    private var listBottom = 0f
    /**
     * Home screen style: the PS2-style menu (one app per line, big soft glowing words, the one in the middle
     * shining brightest) or tiles on a grid. NEXUS settings → Home screen style.
     */
    /** The spinning objects on the home screen (Settings → Spinning objects → On the home screen). */
    var objectsOnHome = true
    /** Drawing them failed once: left out from then on (until NEXUS starts again). */
    private var objectsFailed = false
    var ps2Menu = true
    /**
     * Data grid home style: the apps as glass blocks, three across, each with its icon floating inside and turning
     * gently; tap one to choose it (it lights up, its icon lifts and spins, and its name shows at the top), tap it
     * again to open it. Uses the tiles' grid underneath (scrolling, holding to move, the notification boxes).
     */
    var dataGrid = false
    /**
     * Archive home style (with [dataGrid]'s layout and taps): a soft gray room with dust drifting through it, each app
     * a solid 3D block (its icon on the front, shaded sides) floating over its shadow. Tap one to choose it: it lifts,
     * glows and turns all the way round. Tap it again: it spins up and flies toward you as the others fade, then the
     * app opens.
     */
    var archive = false
    /**
     * Dashboard home style (with the list's scrolling): each app a big panel; the one in the middle grows, lights up
     * bright with a green edge and glows, the others step back, over dark slate with ribbons of light flowing past.
     */
    var dashboard = false
    /**
     * Desktop home style (with the data grid's taps): icons with their names under them on a desktop wallpaper,
     * four across, a highlight box around the one selected, and a taskbar along the bottom with a start button
     * (All apps), Add app, and the time and date.
     */
    var desktop = false
    /** Monochrome phosphor-green command-console home screen. */
    var terminal = false
    /** PS2 menu: room above the first line and below the last, so each can sit in the middle. */
    private var listPad = 0f
    /** PS2 menu: the distance from one line to the next. */
    private var listStep = 0f
    /** PS2 menu: where the list is gliding to (an app that was tapped comes to the middle), or NaN. */
    private var snapTo = Float.NaN
    /** PS2 menu: the line that was chosen and is opening (its confirm flash plays), or -1. */
    private var launchIdx = -1
    /** PS2 menu: the line in the middle last frame (a tick plays each time another one comes to the middle). */
    private var lastCentred = -1
    private var lastTickAt = 0L

    /** The style was switched: back to the top, laid out afresh. */
    fun styleChanged() { scroll = 0f; scrollVel = 0f; selected = -1; packSig = -1; homing = false; invalidate() }

    // ---- Terminal style: worked out once rather than every frame
    private val termMono: Typeface = Typeface.create("monospace", Typeface.NORMAL)
    private val termLight: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private val termMeasure = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
    /** Each app's line, fitted to the width ("[ ]  NAME" and ">  NAME"), by name; made again if the width changes. */
    private val termLabels = HashMap<String, Array<String>>()
    private var termLabelsW = -1f
    private var terminalDotX = 0f
    private var terminalDotY = 0f
    private fun termLabel(name: String, width: Float, chosen: Boolean): String {
        val pair = termLabels.getOrPut(name) {
            termMeasure.set(text)
            val fitted = android.text.TextUtils.ellipsize(name, termMeasure, width, android.text.TextUtils.TruncateAt.END)
                .toString().uppercase(Locale.getDefault())
            arrayOf(fitted, fitted)
        }
        return pair[if (chosen) 1 else 0]
    }
    /**
     * Terminal style's scrolling (the other styles do theirs as they draw): a flick glides on and slows down, the
     * list springs back if pulled past an end, "back to the top" glides there, and an app chosen with a tap slides
     * fully into view if it was partly out of it (it doesn't move otherwise).
     */
    private fun terminalScroll(dt: Float, rowH: Float, viewH: Float) {
        if (dragging || moveIndex >= 0) return
        if (!snapTo.isNaN()) {
            scrollVel = 0f; homing = false
            val sel = selected
            val target = if (sel in games.indices) {
                val lo = sel * rowH + 9f * d - viewH; val hi = sel * rowH
                (if (lo > hi) hi else scroll.coerceIn(lo, hi)).coerceIn(0f, maxScroll)
            } else snapTo.coerceIn(0f, maxScroll)
            scroll += (target - scroll) * min(1f, dt * 13f)
            if (kotlin.math.abs(target - scroll) < 0.5f) { scroll = target; snapTo = Float.NaN }
            return
        }
        if (homing) {
            scrollVel = 0f
            scroll += (0f - scroll) * min(1f, dt * 9f)
            if (kotlin.math.abs(scroll) < 0.5f) { scroll = 0f; homing = false }
            return
        }
        val bound = scroll.coerceIn(0f, maxScroll)
        if (bound != scroll) {
            if (scrollVel * (scroll - bound) > 0f) {
                // Gliding past an end: it eases a little way past, then springs back (no hard stop)
                scrollVel *= kotlin.math.exp(-dt * 26f)
                if (kotlin.math.abs(scrollVel) < 60f * d) scrollVel = 0f
                scroll += scrollVel * dt
            } else {
                scrollVel = 0f
                scroll += (bound - scroll) * min(1f, dt * 11f)
                if (kotlin.math.abs(bound - scroll) < 0.5f) scroll = bound
            }
        } else if (scrollVel != 0f) {
            scroll += scrollVel * dt
            scrollVel *= kotlin.math.exp(-dt * 2.3f)
            if (kotlin.math.abs(scrollVel) < 5f) scrollVel = 0f
        }
    }

    private fun drawTerminalMenu(c: Canvas, w: Float, h: Float, a: Float, dt: Float) {
        bottomPulse = max(0f, bottomPulse - dt * 5f)
        terminalDotX = 0f; terminalDotY = 0f
        val green = Color.rgb(112, 255, 142)
        val dim = Color.rgb(52, 142, 76)
        val left = 22f * d
        val right = w - 22f * d
        // Keep the first app row clear of the status/header block, even on compact screens.
        val top = 214f * d
        val bottom = h - 154f * d - navInset
        listTop = top
        listBottom = bottom
        val rowH = 64f * d
        listStep = rowH
        maxScroll = max(0f, games.size * rowH - (bottom - top))
        terminalScroll(dt, rowH, bottom - top)
        // (The phone's own bars over NEXUS's for a moment after a swipe down: NEXUS's come back when they go)
        if (phoneBarsUntil != 0L && android.os.SystemClock.uptimeMillis() >= phoneBarsUntil) { phoneBarsUntil = 0L; onPhoneBars(false) }
        // (Things the other styles settle as they draw, settled here too, so the screen can go quiet)
        if (settle > 0f) settle = max(0f, settle - dt / 0.42f)
        if (settling) { settleT -= dt; if (settleT <= 0f) settling = false }
        boxesA = max(0f, boxesA - dt * 6f); boxShown = 0; innerVel = 0f
        if (offMode != OFF_NONE) { offMode = OFF_NONE; offKey = null; offItem = null; offDx = 0f }
        rows.clear()
        while (hitPool.size < games.size) hitPool.add(RectF())
        for (hi in games.indices) { hitPool[hi].setEmpty(); rows.add(hitPool[hi]) }
        fill.color = Color.BLACK
        c.drawRect(0f, 0f, w, h, fill)
        line.strokeWidth = 1f * d
        // Desktop terminal window: title bar, menu strip, shell prompt and process table.
        fill.color = Color.rgb(3, 10, 7)
        c.drawRect(11f * d, 11f * d, w - 11f * d, 198f * d, fill)
        line.color = Color.argb((180 * a).toInt(), 42, 150, 78)
        c.drawRect(10f * d, 10f * d, w - 10f * d, h - 10f * d - navInset, line)

        // Ambient CRT scan sweep: a very soft phosphor pass that travels down the whole display.
        // It is deliberately faint so text and app artwork remain easy to read.
        val sweepY = ((t * 24f) % (h + 34f * d)) - 17f * d
        fill.color = Color.argb((7f * a).toInt(), 105, 255, 145)
        c.drawRect(14f * d, sweepY - 5f * d, w - 14f * d, sweepY + 5f * d, fill)
        line.color = Color.argb((18f * a).toInt(), 105, 255, 145)
        line.strokeWidth = 1f * d
        c.drawLine(14f * d, sweepY, w - 14f * d, sweepY, line)

        // Fine side rails and slowly breathing diagnostic nodes add detail beyond the header.
        val railTop = 218f * d
        val railBottom = h - 166f * d - navInset
        line.color = Color.argb((34f * a).toInt(), 55, 170, 88)
        line.strokeWidth = 0.7f * d
        c.drawLine(15f * d, railTop, 15f * d, railBottom, line)
        c.drawLine(w - 15f * d, railTop, w - 15f * d, railBottom, line)
        for (node in 0..5) {
            val ny = railTop + (railBottom - railTop) * node / 5f
            val pulse = (0.5f + 0.5f * sin(t * 1.15f + node * 1.4f)).coerceIn(0f, 1f)
            fill.color = Color.argb(((24f + pulse * 42f) * a).toInt(), 90, 235, 125)
            c.drawCircle(15f * d, ny, (1.1f + pulse * 0.7f) * d, fill)
            c.drawCircle(w - 15f * d, ny, (1.1f + pulse * 0.7f) * d, fill)
        }

        fill.color = Color.argb((220 * a).toInt(), 45, 220, 100)
        c.drawRect(10f * d, 10f * d, 13f * d, 198f * d, fill)

        // Window title bar and familiar desktop controls.
        fill.color = Color.rgb(8, 28, 16)
        c.drawRect(11f * d, 11f * d, w - 11f * d, 43f * d, fill)
        text.typeface = termMono
        text.letterSpacing = 0.02f
        text.textAlign = Paint.Align.LEFT
        text.textSize = 9f * d
        text.color = Color.argb((245 * a).toInt(), 125, 255, 155)
        c.drawText("NEXUS TERMINAL", left + 3f * d, 31f * d, text)
        text.textAlign = Paint.Align.RIGHT
        text.textSize = 8f * d
        text.color = Color.argb((170 * a).toInt(), 75, 180, 105)
        c.drawText("TTY-01  |  LOCAL SESSION", right - 66f * d, 30f * d, text)
        val controlY = 26f * d
        val controlX = right - 12f * d
        fill.color = Color.argb((190 * a).toInt(), 80, 210, 110)
        c.drawCircle(controlX, controlY, 3f * d, fill)
        fill.color = Color.argb((150 * a).toInt(), 160, 190, 90)
        c.drawCircle(controlX - 12f * d, controlY, 3f * d, fill)
        fill.color = Color.argb((150 * a).toInt(), 190, 90, 75)
        c.drawCircle(controlX - 24f * d, controlY, 3f * d, fill)

        // Desktop menu strip.
        fill.color = Color.rgb(5, 18, 10)
        c.drawRect(11f * d, 44f * d, w - 11f * d, 65f * d, fill)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 8f * d
        text.color = Color.argb((170 * a).toInt(), 90, 190, 115)
        c.drawText("FILE     EDIT     VIEW     TERMINAL     HELP", left + 3f * d, 58f * d, text)

        line.color = Color.argb((100 * a).toInt(), 45, 150, 75)
        c.drawLine(left, 65f * d, right, 65f * d, line)

        updateClock()
        text.textSize = 8f * d
        text.color = Color.argb((160 * a).toInt(), 75, 185, 105)
        c.drawText("SESSION  LOCAL     USER  ROOT     HOST  NEXUS", left + 3f * d, 82f * d, text)
        text.textAlign = Paint.Align.RIGHT
        c.drawText(dateText + "  " + clockText, right - 3f * d, 82f * d, text)

        // Shell command, status, and a compact system telemetry readout.
        text.textAlign = Paint.Align.LEFT
        text.textSize = 10f * d
        text.color = Color.argb((250 * a).toInt(), 135, 255, 160)
        val cursorAlpha = (115f + 140f * (0.5f + 0.5f * sin(t * 3.2f))).toInt()
        text.color = Color.argb((cursorAlpha * a).toInt(), 135, 255, 160)
        c.drawText("root@nexus:~$ ps --apps  ▌", left + 3f * d, 108f * d, text)
        text.textSize = 8f * d
        text.color = Color.argb((165 * a).toInt(), 75, 185, 105)
        c.drawText("PROCESS TABLE  /  APPLICATION INDEX", left + 3f * d, 132f * d, text)
        text.textAlign = Paint.Align.RIGHT
        text.color = Color.argb((220 * a).toInt(), 100, 230, 130)
        c.drawText("● SYSTEM READY", right - 48f * d, 132f * d, text)
        fill.color = Color.argb(((105f + 100f * (0.5f + 0.5f * sin(t * 2.1f))) * a).toInt(), 95, 255, 135)
        c.drawCircle(right - 8f * d, 128.5f * d, (2.1f + 0.6f * sin(t * 2.1f)) * d, fill)

        // Settings gets its own larger control, lower in the header and well above the app list.
        val gearCx = right - 17f * d
        val gearCy = 109f * d
        gearRect.set(gearCx - 22f * d, gearCy - 22f * d, gearCx + 22f * d, gearCy + 22f * d)
        fill.color = Color.argb((34 * a).toInt(), 55, 210, 95)
        c.drawRoundRect(gearRect, 8f * d, 8f * d, fill)
        line.color = Color.argb((155 * a).toInt(), 60, 195, 95)
        line.strokeWidth = 1f * d
        c.drawRoundRect(gearRect, 8f * d, 8f * d, line)
        drawGear(c, gearCx, gearCy, 12f * d, Color.argb((255 * a).toInt(), 112, 255, 142))

        text.textAlign = Paint.Align.LEFT
        text.textSize = 7f * d
        text.color = Color.argb((145 * a).toInt(), 65, 165, 90)
        val installedCount = games.count { it.installed }
        c.drawText("INDEXED ${games.size.toString().padStart(2, '0')}  /  READY ${installedCount.toString().padStart(2, '0')}  /  SESSION LOCAL", left + 3f * d, 164f * d, text)

        // Segmented index meter reflects the actual installed-app count.
        val meterLeft = right - 66f * d
        val meterTop = 158f * d
        val meterW = 62f * d
        val meterH = 5f * d
        fill.color = Color.argb((48 * a).toInt(), 55, 145, 80)
        c.drawRoundRect(meterLeft, meterTop, meterLeft + meterW, meterTop + meterH, 2f * d, 2f * d, fill)
        val readyRatio = if (games.isEmpty()) 0f else installedCount.toFloat() / games.size
        fill.color = Color.argb((210 * a).toInt(), 90, 235, 125)
        if (readyRatio > 0f) c.drawRoundRect(meterLeft, meterTop, meterLeft + meterW * readyRatio, meterTop + meterH, 2f * d, 2f * d, fill)

        // Compact waveform display: a terminal scope trace with a faint grid and signal peaks.
        val waveLeft = left + 4f * d
        val waveTop = 140f * d
        val waveW = 86f * d
        val waveH = 15f * d
        line.color = Color.argb((45 * a).toInt(), 55, 170, 85)
        line.strokeWidth = 0.6f * d
        for (g in 1..3) c.drawLine(waveLeft, waveTop + g * waveH / 4f, waveLeft + waveW, waveTop + g * waveH / 4f, line)
        val wave = Path()
        for (i in 0..32) {
            val x = waveLeft + waveW * i / 32f
            val pulse = sin(i * 0.72f + t * 1.8f) * 2.2f +
                (if (i % 8 == 4) -5.5f else 0f) + (if (i % 8 == 5) 3f else 0f)
            val y = waveTop + waveH * 0.52f + pulse * d
            if (i == 0) wave.moveTo(x, y) else wave.lineTo(x, y)
        }
        line.color = Color.argb((150 * a).toInt(), 80, 235, 125)
        line.strokeWidth = 1f * d
        c.drawPath(wave, line)

        // Tiny circuit trace and terminal nodes balance the opposite side of the header.
        val traceX = right - 91f * d
        val traceY = 145f * d
        line.color = Color.argb((105 * a).toInt(), 55, 175, 90)
        line.strokeWidth = 0.8f * d
        c.drawLine(traceX, traceY, traceX + 15f * d, traceY, line)
        c.drawLine(traceX + 15f * d, traceY, traceX + 23f * d, traceY - 5f * d, line)
        c.drawLine(traceX + 23f * d, traceY - 5f * d, traceX + 39f * d, traceY - 5f * d, line)
        c.drawLine(traceX + 39f * d, traceY - 5f * d, traceX + 47f * d, traceY + 3f * d, line)
        c.drawLine(traceX + 47f * d, traceY + 3f * d, traceX + 62f * d, traceY + 3f * d, line)
        fill.color = Color.argb((190 * a).toInt(), 95, 245, 130)
        c.drawCircle(traceX + 15f * d, traceY, 1.4f * d, fill)
        c.drawCircle(traceX + 39f * d, traceY - 5f * d, 1.4f * d, fill)
        c.drawCircle(traceX + 62f * d, traceY + 3f * d, 1.4f * d, fill)

        // Fine activity rail and small calibration ticks.
        line.color = Color.argb((55 * a).toInt(), 45, 150, 75)
        line.strokeWidth = 0.7f * d
        c.drawLine(left, 174f * d, right, 174f * d, line)
        for (i in 0 until 24) {
            val x = left + i * ((right - left) / 23f)
            val tickH = if (i % 4 == 0) 4f else 2f
            fill.color = Color.argb(((if (i % 4 == 0) 95 else 45) * a).toInt(), 70, 190, 100)
            c.drawRect(x, 171f * d, x + 0.7f * d, (171f + tickH) * d, fill)
        }

        // Terminal command output column headings.
        text.textAlign = Paint.Align.LEFT
        text.textSize = 8f * d
        text.color = Color.argb((185 * a).toInt(), 75, 190, 105)
        c.drawText("PID", left + 3f * d, 188f * d, text)
        c.drawText("PROCESS / APPLICATION", left + 31f * d, 188f * d, text)
        text.textAlign = Paint.Align.RIGHT
        c.drawText("STATUS", right - 3f * d, 188f * d, text)
        line.color = Color.argb((115 * a).toInt(), 55, 175, 85)
        c.drawLine(left, 198f * d, right, 198f * d, line)

        text.typeface = termMono
        text.textAlign = Paint.Align.LEFT
        // (Rows slide in and out of view under the header and above the bottom line, rather than popping)
        c.save()
        c.clipRect(0f, top, w, bottom)
        val first = max(0, (scroll / rowH).toInt() - 1)
        val end = min(games.size, ((scroll + (bottom - top)) / rowH).toInt() + 2)
        text.textSize = 15f * d
        val nameLeft = left + 31f * d
        val nameW = right - nameLeft - 105f * d
        if (termLabelsW != nameW || termLabels.size > games.size * 2 + 64) { termLabels.clear(); termLabelsW = nameW }
        for (idx in first until end) {
            val y = top + idx * rowH + rowH * 0.5f - scroll
            val r = rows[idx]
            // Every visible row is one large, full-width touch target.
            r.set(0f, y - rowH * 0.5f, w, y + rowH * 0.5f)
            val chosen = idx == selected
            if (chosen) {
                val focusPulse = 0.5f + 0.5f * sin(t * 2.4f)
                fill.color = Color.argb(((25f + 15f * focusPulse) * a).toInt(), 60, 255, 110)
                c.drawRect(r, fill)
                line.color = Color.argb((170 * a).toInt(), 90, 255, 130)
                line.strokeWidth = 1f * d
                c.drawLine(left, r.bottom, right, r.bottom, line)
                fill.color = Color.argb((245 * a).toInt(), 95, 255, 135)
                c.drawRect(left - 7f * d, r.top + 7f * d, left - 4f * d, r.bottom - 7f * d, fill)
                // HUD-style corner brackets make the focused process feel like a terminal selection frame.
                line.color = Color.argb((205 * a).toInt(), 85, 245, 125)
                line.strokeWidth = 1.2f * d
                val corner = 10f * d
                c.drawLine(left + 1f * d, r.top + 7f * d, left + corner, r.top + 7f * d, line)
                c.drawLine(left + 1f * d, r.top + 7f * d, left + 1f * d, r.top + 7f * d + corner, line)
                c.drawLine(right - corner, r.top + 7f * d, right - 1f * d, r.top + 7f * d, line)
                c.drawLine(right - 1f * d, r.top + 7f * d, right - 1f * d, r.top + 7f * d + corner, line)
                c.drawLine(left + 1f * d, r.bottom - 7f * d, left + corner, r.bottom - 7f * d, line)
                c.drawLine(left + 1f * d, r.bottom - 7f * d - corner, left + 1f * d, r.bottom - 7f * d, line)
                c.drawLine(right - corner, r.bottom - 7f * d, right - 1f * d, r.bottom - 7f * d, line)
                c.drawLine(right - 1f * d, r.bottom - 7f * d - corner, right - 1f * d, r.bottom - 7f * d, line)
            }
            text.textAlign = Paint.Align.LEFT
            text.textSize = 8f * d
            text.color = Color.argb(((if (chosen) 245 else 125) * a).toInt(), 70, if (chosen) 230 else 165, 95)
            c.drawText((idx + 1).toString().padStart(2, '0'), left + 2f * d, y, text)
            text.textSize = 15f * d
            text.color = Color.argb(((if (chosen) 255 else 185) * a).toInt(), if (chosen) 150 else 82, 255, if (chosen) 172 else 118)
            // Use the app's original full-colour launcher artwork, centered between the brackets.
            text.textAlign = Paint.Align.LEFT
            text.textSize = 23f * d
            text.color = Color.argb(((if (chosen) 255 else 205) * a).toInt().coerceIn(0, 255), 112, 255, 142)
            c.drawText("[", nameLeft, y + 7f * d, text)
            c.drawText("]", nameLeft + 39f * d, y + 7f * d, text)
            val appIconSize = 22f * d
            iconR.set(nameLeft + 26f * d - appIconSize * 0.5f, y - appIconSize * 0.5f,
                nameLeft + 26f * d + appIconSize * 0.5f, y + appIconSize * 0.5f)
            if (chosen) {
                fill.color = Color.argb((38 * a).toInt(), 95, 255, 135)
                c.drawCircle(iconR.centerX(), iconR.centerY(), 15f * d, fill)
            }
            drawTerminalAppIcon(c, games[idx], iconR, a)
            text.textSize = 15f * d
            text.color = Color.argb(((if (chosen) 255 else 185) * a).toInt(), if (chosen) 150 else 82, 255, if (chosen) 172 else 118)
            // Raise the label slightly so its visual center aligns with the bracket glyphs.
            c.drawText(termLabel(games[idx].name, nameW, chosen), nameLeft + 54f * d, y + 5f * d, text)
            if (chosen) {
                terminalDotX = nameLeft + 26f * d
                terminalDotY = y - 1f * d
                if (launchFlash <= 0f) {
                    fill.color = Color.argb((48 * a).toInt(), 112, 255, 142)
                    drawTerminalMark(c, terminalDotX, terminalDotY, 9f * d, fill.color)
                    fill.color = Color.argb((255 * a).toInt(), 190, 255, 205)
                    drawTerminalMark(c, terminalDotX, terminalDotY, 3f * d, fill.color)
                }
            }
            text.textAlign = Paint.Align.RIGHT
            text.textSize = 8f * d
            text.color = if (games[idx].installed) Color.argb((170 * a).toInt(), 80, 220, 115) else Color.argb((170 * a).toInt(), 220, 150, 70)
            // Four tiny signal bars give each app a compact process/status graphic.
            val signalX = right - 45f * d
            for (bar in 0 until 4) {
                val bh = (3f + bar * 2f) * d
                fill.color = Color.argb(((if (games[idx].installed) 165 else 85) * a).toInt(),
                    if (games[idx].installed) 85 else 205, if (games[idx].installed) 235 else 150, 105)
                c.drawRect(signalX + bar * 4f * d, y + 3f * d - bh, signalX + (bar * 4f + 2f) * d, y + 3f * d, fill)
            }
            c.drawText(if (games[idx].installed) "READY" else "MISSING", right - 3f * d, y, text)
        }
        c.restore()
        if (games.isEmpty()) {
            text.textAlign = Paint.Align.LEFT; text.textSize = 12f * d; text.color = Color.argb((210 * a).toInt(), 112, 255, 142)
            c.drawText("NO APPLICATIONS INDEXED", left, top + 18f * d, text)
            text.textSize = 10f * d; c.drawText("Choose ALL APPS below to browse or add installed apps.", left, top + 40f * d, text)
        }
        line.color = Color.argb((110 * a).toInt(), 60, 190, 90)
        c.drawLine(left, bottom + 5f * d, right, bottom + 5f * d, line)

        // A compact activity strip lives in the lower console margin; its marker glides
        // gently across the ticks like a terminal bus monitor.
        val stripY = bottom + 15f * d
        val stripLeft = left + 3f * d
        val stripRight = right - 3f * d
        line.color = Color.argb((48f * a).toInt(), 50, 165, 82)
        line.strokeWidth = 0.7f * d
        c.drawLine(stripLeft, stripY, stripRight, stripY, line)
        for (tick in 0..30) {
            val tx = stripLeft + (stripRight - stripLeft) * tick / 30f
            val th = if (tick % 5 == 0) 4f else 2f
            fill.color = Color.argb(((if (tick % 5 == 0) 85f else 38f) * a).toInt(), 75, 205, 110)
            c.drawRect(tx, stripY - th * d * 0.5f, tx + 0.7f * d, stripY + th * d * 0.5f, fill)
        }
        val markerX = stripLeft + (stripRight - stripLeft) * ((t * 0.075f) % 1f)
        fill.color = Color.argb((165f * a).toInt(), 125, 255, 155)
        c.drawCircle(markerX, stripY, 2f * d, fill)

        text.textAlign = Paint.Align.LEFT; text.textSize = 9f * d
        text.color = Color.argb((180 * a).toInt(), 76, 190, 98)
        c.drawText("TAP TO SELECT  /  TAP AGAIN TO OPEN", left, bottom + 23f * d, text)

        // Live battery readout in the terminal footer. The existing battery receiver updates
        // immediately on charge changes; readStatus also refreshes the level periodically.
        readStatus()
        val batteryText = if (batLevel >= 0) "BAT ${batLevel}%" else "BAT --%"
        text.textAlign = Paint.Align.RIGHT
        text.textSize = 9f * d
        val batteryColor = if (batLevel in 0..15) Color.rgb(255, 170, 115) else Color.rgb(90, 220, 115)
        text.color = Color.argb((185 * a).toInt(), Color.red(batteryColor), Color.green(batteryColor), Color.blue(batteryColor))
        c.drawText(batteryText, right, bottom + 23f * d, text)
        val batteryTextW = text.measureText(batteryText)
        val batteryX = right - batteryTextW - 17f * d
        val batteryY = bottom + 14f * d
        line.color = Color.argb((190 * a).toInt(), 90, 225, 120)
        line.strokeWidth = 1f * d
        c.drawRoundRect(batteryX, batteryY, batteryX + 12f * d, batteryY + 8f * d, 1.5f * d, 1.5f * d, line)
        fill.color = line.color
        c.drawRect(batteryX + 12f * d, batteryY + 2.5f * d, batteryX + 14f * d, batteryY + 5.5f * d, fill)
        val batteryFill = if (batLevel >= 0) batLevel / 100f else 0f
        fill.color = Color.argb((175 * a).toInt(), Color.red(batteryColor), Color.green(batteryColor), Color.blue(batteryColor))
        if (batteryFill > 0f) c.drawRect(batteryX + 1.5f * d, batteryY + 1.5f * d, batteryX + 1.5f * d + 9f * d * batteryFill, batteryY + 6.5f * d, fill)
        if (batCharging) {
            text.textAlign = Paint.Align.LEFT
            text.textSize = 8f * d
            text.color = Color.argb((210 * a).toInt(), 125, 255, 150)
            c.drawText("+", batteryX - 7f * d, bottom + 22f * d, text)
        }
        val barTop = h - 108f * d - navInset; val barBottom = h - 64f * d - navInset
        addRect.setEmpty()
        allAppsRect.set(w * 0.2f, barTop, w * 0.8f, barBottom)
        bottomPill(c, allAppsRect, "ALL APPS", 2, a)
        text.textAlign = Paint.Align.LEFT
        // Fine CRT scan lines. Keep the pass deliberately sparse: this screen is often redrawn
        // during a finger scroll, so hundreds of individual Canvas calls add avoidable work.
        fill.color = Color.argb((8 * a).toInt(), 70, 255, 120)
        val step = 8f * d
        val thick = 0.7f * d
        var sy = 0f
        while (sy < h) {
            c.drawRect(0f, sy, w, sy + thick, fill)
            sy += step
        }
        text.typeface = termLight
        text.letterSpacing = 0.01f; text.textAlign = Paint.Align.CENTER
    }
    private val dateFmt = SimpleDateFormat("EEE d MMM", Locale.getDefault())

    private fun drawMenu(c: Canvas, intro: Float, dt: Float) {
        val w = width.toFloat(); val h = height.toFloat()
        val a = ((intro - 0.4f) / 0.6f).coerceIn(0f, 1f) * (1f - 0.8f * crystalK)
        if (a <= 0f) return
        if (terminal) { drawTerminalMenu(c, w, h, a, dt); return }
        // (No title: the apps start right under the status row)
        // The phone's own status bar showing over it for a moment (a swipe down from the top): NEXUS's steps aside
        if (phoneBarsUntil != 0L && android.os.SystemClock.uptimeMillis() >= phoneBarsUntil) { phoneBarsUntil = 0L; onPhoneBars(false) }
        stripA = if (phoneBarsUntil != 0L) max(0f, stripA - dt * 10f) else min(1f, stripA + dt * 5f)
        val sa = a * stripA
        // Status corners: date left, clock right, thin brackets
        text.letterSpacing = 0.12f; text.textSize = 11.5f * d
        text.color = Color.argb((170 * sa).toInt(), 190, 210, 245)
        updateClock()
        text.textAlign = Paint.Align.LEFT; c.drawText(dateText, 20 * d, 32 * d, text)
        val dateEnd = 20 * d + text.measureText(dateText)
        text.textAlign = Paint.Align.RIGHT; c.drawText(clockText, w - 20 * d, 32 * d, text)
        // NEXUS's own status bar: signal and battery beside the clock, notification icons beside the date
        val clockStart = w - 20 * d - text.measureText(clockText)
        if (sa > 0.01f) drawStatus(c, dateEnd, clockStart, 32 * d, sa)
        // Settings gear under the clock
        gearRect.set(w - 50 * d, 40 * d, w - 14 * d, 76 * d)
        drawGear(c, gearRect.centerX(), gearRect.centerY(), 8 * d, Color.argb((150 * a).toInt(), 180, 205, 245))
        line.strokeWidth = 1f * d; line.color = Color.argb((70 * a).toInt(), 140, 190, 255)


        // App tiles on a home-screen grid, or the PS2-style menu (one app per line) - both scroll
        rows.clear()
        val list = ps2Menu
        val grid = dataGrid && !list
        // (Data grid: a little more room at the top, for the chosen app's name)
        listTop = if (grid && !desktop) max(h * 0.13f, 104 * d) else max(h * 0.12f, 88 * d); listBottom = h - 76 * d - navInset
        val gap = if (list) (if (dashboard) 12 * d else 4 * d) else if (grid) (if (desktop) 6 * d else 14 * d) else 10 * d
        val left = 18 * d; val right = w - 18 * d
        val cols = if (list) 1 else if (grid) (if (desktop) 4 else 3) else gridCols.coerceIn(2, 6)
        layoutCols = cols
        cellW = (right - left - gap * (cols - 1)) / cols
        cellH = if (list) (if (dashboard) 88 * d else 56 * d) else if (grid) (if (desktop) cellW * 1.22f else cellW)
                else ((listBottom - listTop - gap * (gridRows - 1)) / gridRows).coerceIn(cellW * 0.7f, cellW * 1.3f)
        // (The chosen app's icon keeps turning; faster as it opens)
        if (grid) gridSpin = (gridSpin + dt * (if (launchFlash > 0f) (if (archive) 1150f else 760f) else if (archive) 80f else 95f)) % 360f
        // (Nothing chosen: the next one chosen starts its turn facing you)
        if (selected < 0) gridSpinFor = -2
        val stepX = cellW + gap; val stepY = cellH + gap
        listPad = if (list) max(0f, (listBottom - listTop) / 2 - cellH / 2) else 0f
        if (list) listStep = stepY
        // Notification boxes at the top (when there are any): part of the list, so they scroll up and away with it.
        // PS2 menu: they sit in the open space above the first app. Tiles: the tiles start below them.
        buildBoxes(w)
        val wantBoxes = notifBoxes && boxes.isNotEmpty() && !booting
        // (While the phone is locked they're never drawn; the room stays, so nothing shifts as you unlock)
        val lockedNow = phoneLocked()
        val nBox = if (wantBoxes) min(boxes.size, MAX_BOXES) else 0
        val boxTop = if (list) 84 * d else listTop
        var boxesTarget = when { nBox == 0 -> 0f; nBox == 1 -> 64 * d; nBox == 2 -> 136 * d; else -> 144 * d + 22 * d }
        // (PS2 menu: never into the first app's place)
        if (list) boxesTarget = min(boxesTarget, max(0f, listTop + listPad - 16 * d - boxTop))
        boxesH += (boxesTarget - boxesH) * min(1f, dt * 9f)
        if (kotlin.math.abs(boxesTarget - boxesH) < 0.5f) boxesH = boxesTarget
        boxesA = if (lockedNow) 0f else if (wantBoxes) min(1f, boxesA + dt * 4f) else max(0f, boxesA - dt * 6f)
        tileHdr = if (!list && boxesH > 0.5f) boxesH + 14 * d else 0f
        val boxY = boxTop - scroll
        val boxClip = if (list) 46 * d else listTop - 8 * d
        boxesVis = if (boxesH > 0.5f) ((boxY + boxesH - boxClip) / boxesH).coerceIn(0f, 1f) else 0f
        // Pack tiles in order (first free spot that fits, like a phone home screen). (Adding apps is handled inside All Apps.)
        var target = -1
        val order: ArrayList<Int>
        val pos: Array<IntArray>
        if (moveIndex in games.indices) {
            order = ArrayList(games.size)
            // Where would the dragged tile land? Look at the layout without it and find the tile under the finger
            val rest = games.indices.filter { it != moveIndex }
            val restPos = pack(rest, cols)
            val fx = lastX; val fy = moveY + scroll - listTop - listPad - tileHdr
            var hit = rest.size
            for ((k, idx) in rest.withIndex()) {
                val p = restPos[k]
                val x0 = left + p[0] * stepX; val y0 = p[1] * stepY
                if (fx >= x0 && fx <= x0 + p[2] * stepX && fy >= y0 && fy <= y0 + p[3] * stepY) { hit = k; break }
                if (idx >= 0 && fy < y0) { hit = k; break }
            }
            // (A–Z order: the others stay where they are, and it goes back to its place)
            target = if (canReorder) hit.coerceIn(0, rest.size) else moveIndex.coerceIn(0, rest.size)
            if (target != lastTarget) { if (lastTarget >= 0) sfx.scroll(); lastTarget = target }
            order.addAll(rest); order.add(target, moveIndex)
            pos = pack(order, cols)
        } else {
            // Not moving anything: the layout only changes when the apps, their sizes or the grid change
            var sig = cols * 31 + games.size
            for (g in games) sig = (sig * 31 + g.tileW) * 31 + rowsFor(g, cols)
            if (games !== packGames || sig != packSig || packOrder.size != games.size) {
                packGames = games; packSig = sig
                packOrder = ArrayList<Int>(games.size).apply { addAll(games.indices) }
                packPos = pack(packOrder, cols)
            }
            order = packOrder; pos = packPos
        }
        var usedRows = 0
        for (p in pos) usedRows = max(usedRows, p[1] + p[3])
        val total = usedRows * stepY - gap + 2 * listPad + tileHdr
        maxScroll = max(0f, total - (listBottom - listTop))
        // PS2 menu: gliding to the app that was tapped (it comes to the middle)
        if (!snapTo.isNaN() && !dragging) {
            scrollVel = 0f; homing = false
            scroll += (snapTo - scroll) * min(1f, dt * 13f)
            if (kotlin.math.abs(snapTo - scroll) < 0.5f) { scroll = snapTo; snapTo = Float.NaN }
        }
        // Fling with friction, springing back at the ends
        if (homing && !dragging) {
            scrollVel = 0f
            scroll += (0f - scroll) * min(1f, dt * 9f)
            if (kotlin.math.abs(scroll) < 0.5f) { scroll = 0f; homing = false }
        }
        if (!dragging && snapTo.isNaN()) {
            val bound = scroll.coerceIn(0f, maxScroll)
            if (bound != scroll) {
                if (scrollVel * (scroll - bound) > 0f) {
                    // Gliding past an end: it eases a little way past, then springs back (no hard stop)
                    scrollVel *= kotlin.math.exp(-dt * 26f)
                    if (kotlin.math.abs(scrollVel) < 60f * d) scrollVel = 0f
                    scroll += scrollVel * dt
                } else {
                    scrollVel = 0f
                    scroll += (bound - scroll) * min(1f, dt * 11f)
                    if (kotlin.math.abs(bound - scroll) < 0.5f) scroll = bound
                }
            } else {
                scroll += scrollVel * dt
                // Lighter friction than before, so a flick glides on naturally
                scrollVel *= kotlin.math.exp(-dt * 2.3f)
                if (kotlin.math.abs(scrollVel) < 5f) scrollVel = 0f
                // PS2 menu: once it's nearly stopped, it settles with an app in the middle
                if (list && moveIndex < 0 && kotlin.math.abs(scrollVel) < 240f * d) {
                    scrollVel = 0f
                    val target = (kotlin.math.round(scroll / stepY) * stepY).coerceIn(0f, maxScroll)
                    scroll += (target - scroll) * min(1f, dt * 12f)
                    if (kotlin.math.abs(target - scroll) < 0.5f) scroll = target
                }
            }
        }
        // PS2 menu: a soft tick (and the lightest buzz) each time another app comes to the middle, like turning
        // a wheel - at most about 20 a second on a fast flick
        if (list && listStep > 0f && moveIndex < 0) {
            val centred = kotlin.math.round(scroll / listStep).toInt().coerceIn(0, max(0, games.size - 1))
            if (centred != lastCentred) {
                val now = android.os.SystemClock.uptimeMillis()
                if (lastCentred >= 0 && a > 0.5f && now - lastTickAt > 48) {
                    lastTickAt = now
                    sfx.scroll(); performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                }
                lastCentred = centred
            }
        }
        if (list) {
            val top = listTop - 40 * d; val bot = listBottom + 30 * d
            c.save(); c.translate(0f, top); c.scale(1f, bot - top)
            fill.color = Color.WHITE; fill.alpha = (255 * a).toInt().coerceIn(0, 255); fill.shader = menuScrim
            c.drawRect(0f, 0f, w, 1f, fill); fill.shader = null
            c.restore()
        }
        val startY = listTop + listPad - scroll + tileHdr
        if (anim.size != games.size) anim = Array(games.size) { RectF(Float.NaN, 0f, 0f, 0f) }
        val k = min(1f, dt * 14f)
        while (hitPool.size < games.size) hitPool.add(RectF())
        for (hi in games.indices) hitPool[hi].setEmpty()
        c.save()
        c.clipRect(0f, listTop - 8 * d, w, listBottom + 8 * d)
        if (settle > 0f) {
            settle = (settle - dt / 0.42f).coerceAtLeast(0f)
            val k = settle * settle
            c.scale(1f + 0.06f * k, 1f + 0.06f * k, w / 2, (listTop + listBottom) / 2)
        }
        for (oi in order.indices) {
            val idx = order[oi]
            val p = pos[oi]
            val x0 = left + p[0] * stepX; val y0 = startY + p[1] * stepY
            val tr = tileR
            tr.set(x0, y0, x0 + p[2] * stepX - gap, y0 + p[3] * stepY - gap)
            hitPool[idx].set(tr)
            val ar = anim[idx]
            // Tiles glide to their new spots (while moving apps, and just after dropping)
            if (ar.left.isNaN() || (moveIndex < 0 && !settling)) ar.set(tr)
            else ar.set(ar.left + (tr.left - ar.left) * k, ar.top + (tr.top - ar.top) * k, ar.right + (tr.right - ar.right) * k, ar.bottom + (tr.bottom - ar.bottom) * k)
            if (idx != moveIndex && ar.bottom > listTop - 10 * d && ar.top < listBottom + 10 * d) {
                if (list && dashboard) drawDashItem(c, games[idx], ar, idx == downRow && !dragging && moveIndex < 0 && !longFired, a,
                    if (idx == launchIdx && launchFlash > 0f) 1f - launchFlash / LAUNCH_LEN else -1f, idx == selected && moveIndex < 0)
                else if (list) drawListItem(c, games[idx], ar, idx == downRow && !dragging && moveIndex < 0 && !longFired, a,
                    if (idx == launchIdx && launchFlash > 0f) 1f - launchFlash / LAUNCH_LEN else -1f, idx == selected && moveIndex < 0)
                else if (grid && desktop) drawDesktopCell(c, games[idx], ar, idx == selected && moveIndex < 0,
                    idx == downRow && !dragging && moveIndex < 0 && !longFired, a, idx)
                else if (grid && archive) {
                    // (The one opening flies out of the list: drawn after it, unclipped)
                    if (idx == selected && launchFlash > 0f) { flyFrom.set(ar); flyIdx = idx }
                    else drawArchiveCell(c, games[idx], ar, idx == selected && moveIndex < 0,
                        idx == downRow && !dragging && moveIndex < 0 && !longFired, a * archiveFade(), idx)
                }
                else if (grid) drawDataCell(c, games[idx], ar, idx == selected && moveIndex < 0,
                    idx == downRow && !dragging && moveIndex < 0 && !longFired, a, idx)
                else drawTile(c, games[idx], ar, idx == selected && moveIndex < 0, a)
            }
        }
        for (hi in games.indices) rows.add(hitPool[hi])
        if (settling) { settleT -= dt; if (settleT <= 0f) settling = false }
        c.restore()
        // Archive: the app being opened, flying toward you
        if (archive && flyIdx >= 0 && launchFlash > 0f) games.getOrNull(flyIdx)?.let { drawArchiveFly(c, it, w, h, a) }
        else flyRect.setEmpty()
        flyIdx = -1
        // Data grid: the chosen app's name at the top
        if (grid && !desktop) drawGridTitle(c, w, listTop - 18 * d, a)
        // No apps on the home screen at all: say how to add some
        if (games.isEmpty()) {
            text.textAlign = Paint.Align.CENTER; text.letterSpacing = 0.08f
            text.textSize = 15 * d; text.color = Color.argb((210 * a).toInt(), 200, 220, 250)
            val my = (listTop + listBottom) / 2
            c.drawText("No apps here yet", w / 2, my - 6 * d, text)
            text.textSize = 12 * d; text.color = Color.argb((160 * a).toInt(), 170, 195, 235)
            c.drawText("Tap ALL APPS below to browse or add apps", w / 2, my + 18 * d, text)
        }
        // The tile being moved floats above everything, a little bigger and glowing
        if (moveIndex in games.indices) {
            if (moveY < listTop + 50 * d) scroll = max(0f, scroll - dt * 230f * d)
            if (moveY > listBottom - 50 * d) scroll = min(maxScroll, scroll + dt * 230f * d)
            val g = games[moveIndex]
            val tw = min(g.tileW, cols) * stepX - gap; val th = rowsFor(g, cols) * stepY - gap
            val r = RectF(lastX - grabFx * tw, moveY - grabFy * th, lastX - grabFx * tw + tw, moveY - grabFy * th + th)
            c.save(); c.scale(1.05f, 1.05f, r.centerX(), r.centerY())
            if (list && dashboard) drawDashItem(c, g, r, false, a, -1f, false)
            else if (list) drawListItem(c, g, r, false, a, -1f, false)
            else if (grid && desktop) drawDesktopCell(c, g, r, true, false, a, moveIndex)
            else if (grid && archive) drawArchiveCell(c, g, r, true, false, a, moveIndex)
            else if (grid) drawDataCell(c, g, r, true, false, a, moveIndex)
            else {
                glow(c, r.centerX(), r.centerY(), max(r.width(), r.height()) * 0.9f, 150)
                fill.color = Color.argb(210, 6, 12, 30); c.drawRoundRect(r, 8 * d, 8 * d, fill)
                drawTile(c, g, r, true, a)
            }
            c.restore()
        }
        // Soft fades where the list scrolls under the edges (the PS2 menu fades its lines by itself)
        if (maxScroll > 0f && !list) {
            fill.color = Color.WHITE
            c.save(); c.translate(0f, listTop - 6 * d); c.scale(1f, 30 * d)
            fill.shader = topFade; c.drawRect(0f, 0f, w, 1f, fill)
            c.restore()
            c.save(); c.translate(0f, listBottom - 24 * d); c.scale(1f, 30 * d)
            fill.shader = bottomFade; c.drawRect(0f, 0f, w, 1f, fill)
            c.restore(); fill.shader = null
            // Thin scroll indicator
            val trackH = listBottom - listTop
            val thumbH = max(30 * d, trackH * trackH / (trackH + maxScroll))
            val ty = listTop + (trackH - thumbH) * (scroll / maxScroll).coerceIn(0f, 1f)
            fill.color = Color.argb((120 * a).toInt(), 140, 190, 255)
            glyphR.set(w - 9 * d, ty, w - 7 * d, ty + thumbH)
            c.drawRoundRect(glyphR, d, d, fill)
        }
        // The notification boxes over everything at the top
        if (boxesA > 0.01f && boxes.isNotEmpty() && !lockedNow && boxesVis > 0f) drawBoxes(c, w, boxY, boxClip, a * boxesA, dt)
        else {
            boxShown = 0; vpRect.setEmpty()
            if (boxes.isEmpty()) { offMode = OFF_NONE; offKey = null; innerScroll = 0f; innerVel = 0f }
        }
        text.textAlign = Paint.Align.CENTER
        text.textSize = 10.5f * d; text.letterSpacing = 0.12f
        text.color = Color.argb((110 * a).toInt(), 160, 185, 230)
        // One bottom action on every home style. App selection lives inside All Apps.
        bottomPulse = max(0f, bottomPulse - dt * 5f)
        val barTop = h - 54 * d - navInset; val barBottom = h - 18 * d - navInset
        recentRect.setEmpty()
        systemRect.setEmpty()
        addRect.setEmpty()
        if (desktop) drawTaskbar(c, w, h, a)
        else {
            val buttonW = min(190f * d, w * 0.62f)
            allAppsRect.set((w - buttonW) / 2f, barTop, (w + buttonW) / 2f, barBottom)
            bottomPill(c, allAppsRect, "ALL APPS", 2, a)
        }
        // Recent Apps asked for with no apps open stays here: say so briefly, just above the bottom bar
        val since = android.os.SystemClock.uptimeMillis() - nothingOpenAt
        if (since in 0 until NOTE_MS) {
            val f = since / NOTE_MS.toFloat()
            val nk = min(1f, f * 8f) * min(1f, (1f - f) * 4f)
            text.textAlign = Paint.Align.CENTER; text.textSize = 12 * d; text.letterSpacing = 0.1f
            text.color = Color.argb((230 * nk * a).toInt(), 220, 235, 255)
            c.drawText(NOTE, w / 2, barTop - 10 * d - (1f - nk) * 4 * d, text)
        }
        text.textAlign = Paint.Align.CENTER
    }

    companion object {
        /** At most this many notification boxes (one per app; scroll through them). */
        private const val MAX_BOXES = 30
        private const val BOX_NONE = -1
        private const val OFF_NONE = 0
        private const val OFF_HELD = 1
        private const val OFF_BACK = 2
        private const val OFF_FLY = 3
        private const val NOTE = "No open apps"
        private const val NOTE_MS = 2200L
        @Volatile private var nothingOpenAt = -NOTE_MS
        /** Recent Apps was asked for with no apps open: the home screen says so for a moment. */
        fun noteNothingOpen() { nothingOpenAt = android.os.SystemClock.uptimeMillis() }
    }

    private val addRect = RectF()

    private val gearRect = RectF()
    private val panelR = RectF()

    private fun drawGear(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        line.color = color; line.strokeWidth = 1.6f * d
        c.drawCircle(cx, cy, r * 0.62f, line)
        c.drawCircle(cx, cy, r * 0.25f, line)
        for (k in 0 until 8) {
            val a = k / 8f * 6.283f
            c.drawLine(cx + cos(a) * r * 0.62f, cy + sin(a) * r * 0.62f, cx + cos(a) * r, cy + sin(a) * r, line)
        }
    }

    private val allAppsRect = RectF()
    private val systemRect = RectF()
    private var bottomPulse = 0f

    /** A glass pill with a small glyph and a label (glyph 0 = stacked cards, 1 = gauge, 2 = grid, 3 = plus). */
    private fun bottomPill(c: Canvas, r: RectF, label: String, glyph: Int, a: Float) {
        val pulse = bottomPulse.coerceIn(0f, 1f)
        if (terminal) {
            fill.color = Color.argb(((26 + 70 * pulse) * a).toInt(), 0, 155, 48)
            c.drawRoundRect(r, 12 * d, 12 * d, fill)
            line.strokeWidth = (1.2f + pulse) * d; line.color = Color.argb(((150 + 105 * pulse) * a).toInt(), 82, 245, 125)
            c.drawRoundRect(r, 12 * d, 12 * d, line)
        } else {
            fill.color = Color.argb(((45 + 85 * pulse) * a).toInt(), 40, 95, 210)
            c.drawRoundRect(r, 18 * d, 18 * d, fill)
            line.strokeWidth = (1f + pulse) * d; line.color = Color.argb(((120 + 100 * pulse) * a).toInt(), 140, 190, 255)
            c.drawRoundRect(r, 18 * d, 18 * d, line)
        }
        text.textAlign = Paint.Align.LEFT; text.textSize = 11 * d; text.letterSpacing = 0.18f
        val tw = text.measureText(label)
        val gw = 14 * d
        val x0 = r.centerX() - (gw + 8 * d + tw) / 2
        val cy = r.centerY()
        val ink = if (terminal) Color.rgb(112, 255, 142) else Color.rgb(200, 225, 255)
        line.color = Color.argb((220 * a).toInt(), Color.red(ink), Color.green(ink), Color.blue(ink)); fill.color = line.color
        when (glyph) {
            0 -> { // stacked cards
                glyphR.set(x0, cy - 6 * d, x0 + 10 * d, cy + 7 * d); c.drawRoundRect(glyphR, 2 * d, 2 * d, line)
                c.drawLine(x0 + 3 * d, cy - 9 * d, x0 + 13 * d, cy - 9 * d, line); c.drawLine(x0 + 13 * d, cy - 9 * d, x0 + 13 * d, cy + 4 * d, line)
            }
            1 -> { // gauge
                glyphR.set(x0, cy - 7 * d, x0 + 14 * d, cy + 7 * d); c.drawArc(glyphR, 150f, 240f, false, line)
                c.drawLine(x0 + 7 * d, cy, x0 + 11 * d, cy - 4 * d, line)
            }
            3 -> { // plus
                line.strokeWidth = 1.5f * d
                c.drawLine(x0 + 7 * d, cy - 7 * d, x0 + 7 * d, cy + 7 * d, line)
                c.drawLine(x0, cy, x0 + 14 * d, cy, line)
            }
            else -> for (gx in 0..2) for (gy in 0..2) c.drawRect(x0 + gx * 5 * d, cy - 7 * d + gy * 5 * d, x0 + 3 * d + gx * 5 * d, cy - 4 * d + gy * 5 * d, fill)
        }
        text.color = Color.argb((230 * a).toInt(), Color.red(ink), Color.green(ink), Color.blue(ink))
        c.drawText(label, x0 + gw + 8 * d, cy + 4 * d, text)
        text.textAlign = Paint.Align.CENTER
    }
    private val recentRect = RectF()
    private var swipedUp = false

    // Moving apps (hold, then drag)
    private var moveIndex = -1
    private var moveY = 0f
    /** Where the dragged tile is drawn right now (so dropping it glides smoothly into place). */
    private fun floatingRect(): RectF {
        val g = games.getOrNull(moveIndexForDrop) ?: return RectF()
        val stepX = cellW + 10 * d; val stepY = cellH + 10 * d
        val tw = min(g.tileW, layoutCols) * stepX - 10 * d; val th = rowsFor(g, layoutCols) * stepY - 10 * d
        return RectF(lastX - grabFx * tw, moveY - grabFy * th, lastX - grabFx * tw + tw, moveY - grabFy * th + th)
    }
    private var moveIndexForDrop = -1
    private var movedWhileHeld = false
    private var settling = false
    private var settleT = 0f
    private var lastTarget = -1

    /** Thin L-shaped corner mark. */
    private fun bracket(c: Canvas, x: Float, y: Float, sx: Int, sy: Int) {
        val l = 14 * d
        c.drawLine(x, y, x + sx * l, y, line); c.drawLine(x, y, x, y + sy * l, line)
    }

    // ------------------------------------------------------------------ tiles

    /** Grid shape (columns × rows that fit on one screen), set from NEXUS settings. */
    var gridCols = 4
    var gridRows = 6
    private var cellW = 1f
    private var cellH = 1f
    private var anim = arrayOf<RectF>()
    private var lastX = 0f
    private var grabFx = 0.5f
    private var grabFy = 0.5f

    /** Pictures of each app's last screen, shown behind large tiles. */
    private val liveShots = HashMap<String, android.graphics.Bitmap>()

    /** When each tile's picture file was last read (so unchanged pictures aren't read again). */
    private val liveStamp = HashMap<String, Long>()

    // ------------------------------------------------------------------ status bar
    // Signal (Wi-Fi or mobile), battery and notification icons, read every few seconds (not every frame)
    private var statusAt = 0L
    private var batLevel = -1
    private var batCharging = false
    /** 0 no connection, 1 Wi-Fi, 2 mobile data. */
    private var netType = 0
    private var netLevel = 0
    private var netOk = true
    private val conn by lazy { context.getSystemService(android.net.ConnectivityManager::class.java) }
    private val tel by lazy { context.getSystemService(android.telephony.TelephonyManager::class.java) }
    private val statusIcon = RectF()
    private val boltPath = android.graphics.Path()

    /** The battery's level, and whether it's plugged in / charging (counts even if the phone pauses charging at 80%). */
    private fun readBattery(i: android.content.Intent) {
        val lvl = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1); val sc = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
        batLevel = if (lvl >= 0 && sc > 0) lvl * 100 / sc else -1
        val st = i.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
        val plugged = i.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0
        batCharging = plugged || st == android.os.BatteryManager.BATTERY_STATUS_CHARGING || st == android.os.BatteryManager.BATTERY_STATUS_FULL
    }

    /** Plugging in or unplugging shows at once (not on the next check a few seconds later). */
    private val batteryWatch = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) {
            try { if (i.action == android.content.Intent.ACTION_BATTERY_CHANGED) readBattery(i) else statusAt = 0L } catch (_: Exception) {}
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        try {
            val f = android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED).apply {
                addAction(android.content.Intent.ACTION_POWER_CONNECTED); addAction(android.content.Intent.ACTION_POWER_DISCONNECTED)
            }
            context.registerReceiver(batteryWatch, f)?.let { readBattery(it) }
        } catch (_: Exception) {}
    }

    override fun onDetachedFromWindow() {
        try { context.unregisterReceiver(batteryWatch) } catch (_: Exception) {}
        super.onDetachedFromWindow()
    }

    private fun readStatus() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - statusAt < 3000L && statusAt != 0L) return
        statusAt = now
        try {
            context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))?.let { readBattery(it) }
        } catch (_: Exception) {}
        try {
            val caps = conn?.let { cm -> cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } }
            when {
                caps == null -> { netType = 0; netLevel = 0 }
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> {
                    netType = 1
                    val rssi = if (android.os.Build.VERSION.SDK_INT >= 29) caps.signalStrength else Int.MIN_VALUE
                    netLevel = when {
                        rssi == Int.MIN_VALUE || rssi == android.net.NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED -> 3
                        rssi >= -60 -> 3; rssi >= -70 -> 2; rssi >= -80 -> 1; else -> 0
                    }
                }
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                    netType = 2
                    netLevel = try { if (android.os.Build.VERSION.SDK_INT >= 28) tel?.signalStrength?.level ?: 4 else 4 } catch (_: Exception) { 4 }
                }
                else -> { netType = 1; netLevel = 3 }
            }
            netOk = caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) ?: false
        } catch (_: Exception) {}
    }

    /** Draws the status bar between the date ([left]) and the clock ([right]) on the line at [base]. */
    private fun drawStatus(c: Canvas, left: Float, right: Float, base: Float, a: Float) {
        readStatus()
        val col = Color.argb((170 * a).toInt(), 190, 210, 245)
        val dim = Color.argb((60 * a).toInt(), 190, 210, 245)
        var x = right - 12 * d
        // Battery: percentage, then the battery itself
        if (batLevel >= 0) {
            text.textAlign = Paint.Align.RIGHT
            val pct = "$batLevel%"
            c.drawText(pct, x, base, text)
            x -= text.measureText(pct) + 5 * d
            val bw = 19 * d; val bh = 9.5f * d; val top = base - bh - 0.5f * d
            line.strokeWidth = 1.1f * d; line.color = col
            statusIcon.set(x - bw, top, x - 2 * d, top + bh)
            c.drawRoundRect(statusIcon, 2 * d, 2 * d, line)
            c.drawRect(x - 2 * d + 0.5f * d, top + bh * 0.3f, x, top + bh * 0.7f, line)
            val low = batLevel <= 15 && !batCharging
            fill.color = when {
                batCharging -> Color.argb((220 * a).toInt(), 110, 230, 150)
                low -> Color.argb((220 * a).toInt(), 255, 120, 110)
                else -> col
            }
            val inner = (bw - 2 * d - 3 * d) * batLevel / 100f
            c.drawRect(x - bw + 1.5f * d, top + 1.5f * d, x - bw + 1.5f * d + inner, top + bh - 1.5f * d, fill)
            if (batCharging) {
                // Charging: a lightning bolt in the battery
                val bx = x - bw / 2 - 1 * d; val by = top + bh / 2
                boltPath.reset()
                boltPath.moveTo(bx + 1.2f * d, by - 5.4f * d); boltPath.lineTo(bx - 2.6f * d, by + 0.6f * d); boltPath.lineTo(bx - 0.2f * d, by + 0.6f * d)
                boltPath.lineTo(bx - 1.2f * d, by + 5.4f * d); boltPath.lineTo(bx + 2.6f * d, by - 0.6f * d); boltPath.lineTo(bx + 0.2f * d, by - 0.6f * d); boltPath.close()
                fill.color = Color.argb((255 * a).toInt(), 255, 255, 255)
                line.color = Color.argb((230 * a).toInt(), 4, 10, 26); line.strokeWidth = 1.2f * d
                c.drawPath(boltPath, line); c.drawPath(boltPath, fill)
            }
            x -= bw + 9 * d
        }
        // Signal: Wi-Fi fan, or mobile bars; dimmed with a slash when there's no connection
        val sh = 11 * d
        if (netType == 1) {
            val cx = x - 7.5f * d; val by = base - 0.5f * d
            for (k in 1..3) {
                line.color = if (k <= netLevel) col else dim; line.strokeWidth = 1.6f * d
                val r = k * 3.6f * d
                statusIcon.set(cx - r, by - r, cx + r, by + r)
                c.drawArc(statusIcon, 225f, 90f, false, line)
            }
            fill.color = col; c.drawCircle(cx, by - 0.6f * d, 1.3f * d, fill)
            x -= 15 * d + 8 * d
        } else {
            val bw = 2.6f * d; val gap = 1.5f * d
            for (k in 0 until 4) {
                val bh = sh * (k + 1) / 4f
                fill.color = if (netType == 2 && k < netLevel) col else dim
                val bx = x - (4 - k) * (bw + gap)
                c.drawRect(bx, base - bh, bx + bw, base, fill)
            }
            if (netType == 0) { line.color = col; line.strokeWidth = 1.3f * d; c.drawLine(x - 4 * (bw + gap), base - sh, x - gap, base, line) }
            x -= 4 * (bw + gap) + 8 * d
        }
        if (netType != 0 && !netOk) {
            // Connected, but not to the internet
            text.textAlign = Paint.Align.RIGHT; c.drawText("!", x + 4 * d, base, text)
            x -= 6 * d
        }
        // Notification icons after the date, newest first: each app's own small symbol, as the phone's status bar
        // shows them (needs Notification access; Settings → Home screen)
        val icons = if (notifIcons) NexusNotifications.barIcons else emptyList()
        if (icons.isNotEmpty()) {
            val isz = 13.5f * d
            var ix = left + 12 * d
            var shown = 0
            for (b in icons) {
                if (ix + isz > x - 14 * d || shown >= 5) break
                val dr = b.drawable
                dr.setBounds(ix.toInt(), (base - isz + 1.5f * d).toInt(), (ix + isz).toInt(), (base + 1.5f * d).toInt())
                dr.alpha = ((if (b.glyph) 215 else 230) * a).toInt(); dr.draw(c); dr.alpha = 255
                ix += isz + 6 * d; shown++
            }
            // More than fit: a small dot, as the phone's own status bar shows
            if (icons.size > shown && shown > 0 && ix + 4 * d < x) {
                fill.color = col; c.drawCircle(ix + 1.5f * d, base - isz / 2 + 1.5f * d, 1.8f * d, fill)
            }
        }
        text.textAlign = Paint.Align.LEFT
    }

    /** Lets go of the tile pictures to free memory (they're read again next time NEXUS comes back). */
    fun releasePictures() {
        liveShotGeneration++
        liveShotLoadPending = false
        liveShots.values.forEach { if (!it.isRecycled) it.recycle() }
        liveShots.clear()
        liveStamp.clear()
        nameGlow.clear()
    }

    // The menu's soft glows and dark outlines, blurred once and reused (see TextGlow)
    private val nameGlow by lazy { TextGlow(text.typeface ?: Typeface.DEFAULT, 24 * d, 0.14f) }

    // Only one screenshot loader runs at a time. A newer request supersedes an older one, rather than
    // starting another decoder for the same files while the launcher is returning to the foreground.
    @Volatile private var liveShotGeneration = 0
    @Volatile private var liveShotLoadRunning = false
    @Volatile private var liveShotLoadPending = false

    fun loadLiveShots() {
        val pkgs = games.filter { it.tileH >= 2 }.map { it.pkg }
        if (pkgs.isEmpty()) {
            liveShotGeneration++
            liveShotLoadPending = false
            liveShots.values.forEach { if (!it.isRecycled) it.recycle() }
            liveShots.clear()
            liveStamp.clear()
            return
        }

        val generation = ++liveShotGeneration
        if (liveShotLoadRunning) {
            liveShotLoadPending = true
            return
        }
        liveShotLoadRunning = true
        val known = HashMap(liveStamp)
        Bg.thread {
            try {
                for (p in pkgs) {
                    if (generation != liveShotGeneration) break
                    val f = NexusAccessibility.snapFile(context, p)
                    if (!f.exists()) {
                        post {
                            if (generation == liveShotGeneration) {
                                liveShots.remove(p)?.let { if (!it.isRecycled) it.recycle() }
                                liveStamp.remove(p)
                            }
                        }
                        continue
                    }
                    val stamp = f.lastModified()
                    if (known[p] == stamp) continue
                    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
                    val b = try { android.graphics.BitmapFactory.decodeFile(f.absolutePath, opts) } catch (_: Exception) { null } ?: continue
                    post {
                        if (generation == liveShotGeneration) {
                            liveShots.put(p, b)?.let { old -> if (old !== b && !old.isRecycled) old.recycle() }
                            liveStamp[p] = stamp
                        } else if (!b.isRecycled) {
                            b.recycle()
                        }
                    }
                }
            } finally {
                post {
                    liveShotLoadRunning = false
                    if (liveShotLoadPending) {
                        liveShotLoadPending = false
                        loadLiveShots()
                    }
                }
            }
        }.start()
    }

    /** Tile positions for an order of apps (-1 = the ADD tile, always 1×1). */
    private fun pack(order: List<Int>, cols: Int): Array<IntArray> =
        TileLayout.pack(order.map { idx -> if (idx < 0 || ps2Menu || dataGrid) intArrayOf(1, 1) else intArrayOf(games[idx].tileW, rowsFor(games[idx], cols)) }, cols)

    // ------------------------------------------------------------------ tile text: always shown in full

    private var layoutCols = 4
    private val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-light", Typeface.NORMAL) }
    private val measure = TileText.Measure { str, size, spacing ->
        measurePaint.textSize = size; measurePaint.letterSpacing = spacing; measurePaint.measureText(str)
    }

    /** The small line under a tile's name: only shown for a NEXUS game that isn't installed yet. */
    private fun subOf(g: GameEntry) = if (!g.installed) "Not installed" else ""

    /**
     * How many grid rows a tile takes: the size the user picked, plus extra rows if its full name
     * (and "Not installed", if shown) need more room than that, so nothing is ever cut off.
     */
    private fun rowsFor(g: GameEntry, cols: Int): Int {
        if (ps2Menu || dataGrid) return 1
        val gap = 10 * d
        val stepX = cellW + gap; val stepY = cellH + gap
        val w = min(g.tileW, cols) * stepX - gap
        val sub = subOf(g)
        if (g.rowsW == w && g.rowsStep == stepY && g.rowsSub == sub && g.rowsBase == g.tileH) return g.rows
        val baseH = g.tileH * stepY - gap
        var rows = g.tileH
        while (rows < g.tileH + 5 && !TileText.plan(g.name, sub, w, rows * stepY - gap, baseH, cellW, d, measure).fits) rows++
        g.rowsW = w; g.rowsStep = stepY; g.rowsSub = sub; g.rowsBase = g.tileH; g.rows = rows
        return rows
    }

    private fun planFor(g: GameEntry, w: Float, h: Float, baseH: Float): TileText.Plan {
        val sub = subOf(g)
        val p = g.plan
        if (p != null && g.planW == w && g.planH == h && g.planBase == baseH && g.planSub == sub) return p
        val np = TileText.plan(g.name, sub, w, h, baseH, cellW, d, measure)
        g.plan = np; g.planW = w; g.planH = h; g.planBase = baseH; g.planSub = sub
        return np
    }

    /** Draws lines of text from [top] down; returns where the block ends. */
    private fun drawLines(c: Canvas, lines: List<String>, x: Float, top: Float, size: Float, spacing: Float, color: Int, lineH: Float): Float {
        text.textSize = size; text.letterSpacing = spacing; text.color = color
        var y = top
        for (ln in lines) { c.drawText(ln, x, y + lineH * 0.8f, text); y += lineH }
        return y
    }

    private var selIndex = -2
    private var selSince = 0f

    // ------------------------------------------------------------------ data grid
    /** Turns the icons in 3D (a little distance away, so the turn has depth without looking stretched). */
    private val cam = android.graphics.Camera().apply { setLocation(0f, 0f, -10f) }
    private val camM = android.graphics.Matrix()
    private val blockR = RectF()
    private val spinR = RectF()
    /** How far the chosen app's icon has turned (degrees), and which app that is (it starts facing you). */
    private var gridSpin = 0f
    private var gridSpinFor = -2

    /**
     * One app in the data grid: a glass block (a thicker edge below, so it reads as a slab) with the app's icon
     * floating in it, swaying gently. Chosen: the block lights up with corner marks, the icon lifts, glows and spins.
     */
    private fun drawDataCell(c: Canvas, g: GameEntry, r: RectF, sel: Boolean, pressed: Boolean, a: Float, idx: Int) {
        if (selected != selIndex) { selIndex = selected; selSince = t }
        val selK = if (sel) min(1f, (t - selSince) / 0.25f) else 0f
        val corner = 14 * d
        c.save()
        if (pressed) c.scale(0.95f, 0.95f, r.centerX(), r.centerY())
        val depth = 5 * d
        blockR.set(r.left, r.top + depth, r.right, r.bottom)
        fill.color = Color.argb((150 * a).toInt(), 4, 10, 26)
        c.drawRoundRect(blockR, corner, corner, fill)
        blockR.set(r.left, r.top, r.right, r.bottom - depth)
        fill.color = Color.argb(((70 + 55 * selK) * a).toInt(), 18, 40, 100)
        c.drawRoundRect(blockR, corner, corner, fill)
        // A soft light along the top of the glass
        c.save(); c.clipRect(blockR.left, blockR.top, blockR.right, blockR.top + blockR.height() * 0.42f)
        fill.color = Color.argb(((20 + 22 * selK) * a).toInt(), 150, 190, 255)
        c.drawRoundRect(blockR, corner, corner, fill)
        c.restore()
        line.strokeWidth = 1f * d
        line.color = Color.argb(((70 + 150 * selK) * a).toInt(), 140, 190, 255)
        c.drawRoundRect(blockR, corner, corner, line)
        // The icon: floating, swaying (the chosen one spins all the way round)
        val isz = min(blockR.width(), blockR.height()) * 0.52f
        val cx = blockR.centerX()
        val cy = blockR.centerY() - 2 * d + sin(t * 1.7f + idx * 0.9f) * 2f * d - 3 * d * selK
        if (sel && gridSpinFor != idx) { gridSpinFor = idx; gridSpin = 0f }
        val angle = if (sel) gridSpin else sin(t * 0.9f + idx * 1.3f) * 18f
        val facing = kotlin.math.cos(Math.toRadians(angle.toDouble())).toFloat()
        // Its shadow on the glass below it, as wide as it's turned
        val fy = blockR.bottom - blockR.height() * 0.12f
        val fw = isz * (0.16f + 0.3f * kotlin.math.abs(facing))
        spinR.set(cx - fw, fy - 2.5f * d, cx + fw, fy + 2.5f * d)
        fill.color = Color.argb((110 * a).toInt(), 0, 0, 0); c.drawOval(spinR, fill)
        if (selK > 0f) glow(c, cx, cy, isz * 1.15f, (110 * a * selK).toInt())
        cam.save(); cam.rotateY(angle); cam.getMatrix(camM); cam.restore()
        camM.preTranslate(-cx, -cy); camM.postTranslate(cx, cy)
        c.save(); c.concat(camM)
        val opening = if (sel && launchFlash > 0f) 0.25f * (1f - launchFlash / LAUNCH_LEN).coerceIn(0f, 1f) else 0f
        val s = (1f + 0.12f * selK + opening) * isz / 2
        spinR.set(cx - s, cy - s, cx + s, cy + s)
        // (Seen from behind it's dimmer; an app that's no longer installed is faded)
        drawSpinIcon(c, g, spinR, a * (if (facing < 0f) 0.5f else 1f) * (if (g.installed) 1f else 0.45f))
        c.restore()
        // Chosen: corner marks around the block, gently breathing
        if (selK > 0f) {
            val o = 5 * d + 2 * d * (0.5f + 0.5f * sin(t * 3.2f)); val l = 14 * d
            line.strokeWidth = 2f * d; line.color = Color.argb((230 * a * selK).toInt(), 200, 225, 255)
            val x0 = blockR.left - o; val y0 = blockR.top - o; val x1 = blockR.right + o; val y1 = r.bottom + o
            c.drawLine(x0, y0, x0 + l, y0, line); c.drawLine(x0, y0, x0, y0 + l, line)
            c.drawLine(x1, y0, x1 - l, y0, line); c.drawLine(x1, y0, x1, y0 + l, line)
            c.drawLine(x0, y1, x0 + l, y1, line); c.drawLine(x0, y1, x0, y1 - l, line)
            c.drawLine(x1, y1, x1 - l, y1, line); c.drawLine(x1, y1, x1, y1 - l, line)
        }
        c.restore()
    }

    // ------------------------------------------------------------------ dashboard (panels and ribbons of light)
    private val dashR = RectF()
    private val ribbon = Path()
    private var ribbonShaders: Array<LinearGradient>? = null
    private var ribbonW = -1f
    private val nameCache = HashMap<String, String>()

    /** Dashboard: three soft ribbons of light flowing slowly across behind the panels. */
    private fun drawRibbons(c: Canvas, intro: Float) {
        val w = width.toFloat(); val h = height.toFloat()
        if (ribbonShaders == null || ribbonW != w) {
            ribbonW = w
            val cols = intArrayOf(Color.rgb(150, 230, 120), Color.rgb(210, 245, 220), Color.rgb(90, 200, 170))
            ribbonShaders = Array(3) { i -> LinearGradient(0f, 0f, w, 0f, intArrayOf(Color.TRANSPARENT, cols[i], cols[i], Color.TRANSPARENT), floatArrayOf(0f, 0.3f, 0.7f, 1f), Shader.TileMode.CLAMP) }
        }
        val sh = ribbonShaders ?: return
        for (i in 0 until 3) {
            val base = h * (0.34f + 0.2f * i); val amp = h * (0.05f + 0.02f * i)
            val sp = 0.18f + 0.07f * i; val ph = i * 1.9f
            ribbon.reset()
            val steps = 24
            for (k in 0..steps) {
                val x = w * k / steps
                val y = base + amp * sin(x / w * 5.2f + t * sp + ph) + amp * 0.4f * sin(x / w * 11f - t * sp * 1.6f)
                if (k == 0) ribbon.moveTo(x, y) else ribbon.lineTo(x, y)
            }
            for (k in steps downTo 0) {
                val x = w * k / steps
                val th = (10 + 16 * (0.5f + 0.5f * sin(x / w * 7f + t * sp * 1.3f + ph))) * d
                val y = base + amp * sin(x / w * 5.2f + t * sp + ph) + amp * 0.4f * sin(x / w * 11f - t * sp * 1.6f) + th
                ribbon.lineTo(x, y)
            }
            ribbon.close()
            fill.shader = sh[i]; fill.color = Color.WHITE; fill.alpha = (34 * intro).toInt()
            c.drawPath(ribbon, fill)
            fill.shader = null
        }
    }

    /** A colour [k] of the way from [a] to [b]. */
    private fun mix(a: Int, b: Int, k: Float): Int {
        val q = k.coerceIn(0f, 1f)
        return Color.argb((Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * q).toInt(), (Color.red(a) + (Color.red(b) - Color.red(a)) * q).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * q).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * q).toInt())
    }

    /** [name] shortened with … to fit [maxW] at text size [size] (worked out once, then remembered). */
    private fun fitName(name: String, maxW: Float, size: Float): String {
        val key = name + "|" + maxW.toInt() + "|" + size.toInt()
        nameCache[key]?.let { return it }
        boxTp.typeface = text.typeface; boxTp.textSize = size; boxTp.letterSpacing = 0.02f
        val out = android.text.TextUtils.ellipsize(name, boxTp, maxW, android.text.TextUtils.TruncateAt.END).toString()
        if (nameCache.size > 400) nameCache.clear()
        nameCache[key] = out
        return out
    }

    /**
     * One app on the dashboard: a big panel. The nearer the middle, the bigger and brighter: in the middle it's a
     * light panel with a green edge and dark writing; away from it, dark glass. Chosen: its edge breathes. Opening:
     * it flashes and grows.
     */
    private fun drawDashItem(c: Canvas, g: GameEntry, r: RectF, pressed: Boolean, a0: Float, launching: Float, chosen: Boolean) {
        val k = if (launching >= 0f) 1f else listFocus(r)
        val a = a0 * (0.3f + 0.7f * listFade(r))
        if (a <= 0.01f) return
        val sc = (0.86f + 0.14f * k) * (if (pressed) 0.96f else 1f) * (if (launching >= 0f) 1f + 0.06f * launching else 1f)
        c.save(); c.scale(sc, sc, r.centerX(), r.centerY())
        dashR.set(r.left + 4 * d, r.top, r.right - 4 * d, r.bottom)
        val rad = 14 * d
        if (k > 0.05f) glow(c, dashR.centerX(), dashR.centerY(), dashR.width() * 0.5f, (80 * k * a).toInt())
        val panel = mix(Color.argb(160, 24, 36, 40), Color.argb(240, 232, 240, 236), k)
        fill.color = Color.argb((Color.alpha(panel) * a).toInt(), Color.red(panel), Color.green(panel), Color.blue(panel))
        c.drawRoundRect(dashR, rad, rad, fill)
        // A soft shine across the top half
        c.save(); c.clipRect(dashR.left, dashR.top, dashR.right, dashR.centerY())
        fill.color = Color.argb((26 * a).toInt(), 255, 255, 255); c.drawRoundRect(dashR, rad, rad, fill)
        c.restore()
        // The green edge on the left, brighter in the middle (breathing while chosen)
        val breathe = if (chosen) 0.75f + 0.25f * sin(t * 4.5f) else 1f
        fill.color = Color.argb(((90 + 165 * k) * a * breathe).toInt(), 126, 206, 70)
        tmpRect.set(dashR.left, dashR.top + rad * 0.6f, dashR.left + 5 * d, dashR.bottom - rad * 0.6f)
        c.drawRoundRect(tmpRect, 2.5f * d, 2.5f * d, fill)
        line.strokeWidth = (if (chosen) 2f else 1f) * d
        line.color = if (chosen) Color.argb((220 * a * breathe).toInt(), 126, 206, 70) else Color.argb((60 * a).toInt(), 255, 255, 255)
        c.drawRoundRect(dashR, rad, rad, line)
        // The icon, big, and the name
        val isz = dashR.height() * 0.62f
        iconR.set(dashR.left + 20 * d, dashR.centerY() - isz / 2, dashR.left + 20 * d + isz, dashR.centerY() + isz / 2)
        drawSpinIcon(c, g, iconR, a * (if (g.installed) 1f else 0.45f))
        val tx = iconR.right + 16 * d
        val size = 18 * d
        val name = fitName(g.name, dashR.right - 16 * d - tx, size)
        text.textAlign = Paint.Align.LEFT; text.textSize = size; text.letterSpacing = 0.02f
        val tc = mix(Color.rgb(225, 235, 230), Color.rgb(22, 32, 30), k)
        text.color = Color.argb((245 * a).toInt(), Color.red(tc), Color.green(tc), Color.blue(tc))
        c.drawText(name, tx, dashR.centerY() + (if (chosen) -2 * d else 6 * d), text)
        if (chosen) {
            text.textSize = 11 * d; text.letterSpacing = 0.14f
            text.color = Color.argb((200 * a).toInt(), 70, 140, 40)
            c.drawText("TAP AGAIN TO OPEN", tx, dashR.centerY() + 17 * d, text)
        }
        // Opening: a white flash over the panel
        if (launching >= 0f) {
            fill.color = Color.argb((200 * (1f - launching) * a0).toInt(), 255, 255, 255)
            c.drawRoundRect(dashR, rad, rad, fill)
        }
        text.textAlign = Paint.Align.CENTER
        c.restore()
    }

    // ------------------------------------------------------------------ desktop (icons, wallpaper, taskbar)
    private val taskR = RectF()
    private val hexPath = Path()
    private val labelCache = HashMap<String, Array<String>>()

    /** An app's name for under its desktop icon: one line, or two (the second shortened with … if it must be). */
    private fun deskLabel(name: String, maxW: Float, size: Float): Array<String> {
        val key = name + "|" + maxW.toInt() + "|" + size.toInt()
        labelCache[key]?.let { return it }
        boxTp.typeface = text.typeface; boxTp.textSize = size; boxTp.letterSpacing = 0.01f
        val out: Array<String> = if (boxTp.measureText(name) <= maxW) arrayOf(name) else {
            // Break at the last space that fits, else wherever it fills the line
            var cut = name.length
            while (cut > 1 && boxTp.measureText(name, 0, cut) > maxW) cut--
            val sp = name.lastIndexOf(' ', cut)
            val first = if (sp > 0) name.substring(0, sp) else name.substring(0, cut)
            val rest = name.substring(first.length).trim()
            arrayOf(first, android.text.TextUtils.ellipsize(rest, boxTp, maxW, android.text.TextUtils.TruncateAt.END).toString())
        }
        if (labelCache.size > 400) labelCache.clear()
        labelCache[key] = out
        return out
    }

    /** One app on the desktop: its icon and name; selected, a soft highlight box around both. Opening: it grows. */
    private fun drawDesktopCell(c: Canvas, g: GameEntry, r: RectF, sel: Boolean, pressed: Boolean, a: Float, idx: Int) {
        if (selected != selIndex) { selIndex = selected; selSince = t }
        val selK = if (sel) min(1f, (t - selSince) / 0.15f) else 0f
        if (selK > 0f || pressed) {
            tmpRect.set(r.left + 2 * d, r.top + 2 * d, r.right - 2 * d, r.bottom - 2 * d)
            fill.color = Color.argb(((if (pressed) 70 else 46) * max(selK, if (pressed) 1f else 0f) * a).toInt(), 200, 225, 255)
            c.drawRoundRect(tmpRect, 7 * d, 7 * d, fill)
            line.strokeWidth = 1f * d; line.color = Color.argb((120 * selK * a).toInt(), 220, 235, 255)
            c.drawRoundRect(tmpRect, 7 * d, 7 * d, line)
        }
        val opening = if (sel && launchFlash > 0f) (1f - launchFlash / LAUNCH_LEN).coerceIn(0f, 1f) else 0f
        val isz = r.width() * 0.52f * (1f + 0.3f * opening)
        val cx = r.centerX(); val iy = r.top + r.height() * 0.1f + r.width() * 0.26f
        // A soft shadow under the icon
        spinR.set(cx - isz * 0.36f, iy + isz * 0.46f, cx + isz * 0.36f, iy + isz * 0.56f)
        fill.color = Color.argb((60 * a).toInt(), 0, 0, 10); c.drawOval(spinR, fill)
        iconR.set(cx - isz / 2, iy - isz / 2, cx + isz / 2, iy + isz / 2)
        drawSpinIcon(c, g, iconR, a * (1f - 0.6f * opening) * (if (g.installed) 1f else 0.45f))
        // The name under it, white with a soft shadow (as on a desktop), one or two lines
        val size = 11.5f * d
        val lines = deskLabel(g.name, r.width() - 8 * d, size)
        text.textAlign = Paint.Align.CENTER; text.textSize = size; text.letterSpacing = 0.01f
        text.color = Color.argb((245 * a).toInt(), 255, 255, 255)
        text.setShadowLayer(3 * d, 0f, 1 * d, Color.argb((170 * a).toInt(), 0, 0, 0))
        val ly = r.top + r.height() * 0.1f + r.width() * 0.52f + 16 * d
        for ((i, ln) in lines.withIndex()) c.drawText(ln, cx, ly + i * (size + 2 * d), text)
        text.clearShadowLayer()
    }

    /**
     * The desktop's taskbar along the bottom: a start button (NEXUS's own mark) that opens All apps, Add app, and the
     * time and date on the right.
     */
    private fun drawTaskbar(c: Canvas, w: Float, h: Float, a: Float) {
        val barH = 54 * d
        val top = h - barH - navInset
        taskR.set(0f, top, w, h - navInset)
        fill.color = Color.argb((205 * a).toInt(), 12, 18, 30); c.drawRect(taskR, fill)
        line.strokeWidth = 1f * d; line.color = Color.argb((55 * a).toInt(), 255, 255, 255)
        c.drawLine(0f, top, w, top, line)
        // One labeled All Apps button, consistent with every other home style.
        val buttonW = min(190f * d, w * 0.62f)
        allAppsRect.set((w - buttonW) / 2f, top + 7f * d, (w + buttonW) / 2f, top + barH - 7f * d)
        bottomPill(c, allAppsRect, "ALL APPS", 2, a)

        // The time and the date, on the right
        updateClock()
        text.textAlign = Paint.Align.RIGHT
        text.textSize = 13 * d; text.color = Color.argb((240 * a).toInt(), 235, 242, 255)
        c.drawText(clockText, w - 14 * d, top + 24 * d, text)
        text.textSize = 11 * d; text.color = Color.argb((190 * a).toInt(), 200, 215, 240)
        c.drawText(dateText, w - 14 * d, top + 41 * d, text)
        text.textAlign = Paint.Align.CENTER
    }

    // ------------------------------------------------------------------ archive (gray room, 3D blocks)
    private val flyFrom = RectF()
    /** Where the block flying out (an app opening from the archive) is now: the app grows out of it. */
    private val flyRect = RectF()
    private var flyIdx = -1
    private val faceM = android.graphics.Matrix()
    private val backM = android.graphics.Matrix()
    private val blockSrc = FloatArray(8)
    private val blockF = FloatArray(8)
    private val blockB = FloatArray(8)
    private val sidePath = android.graphics.Path()
    private val plateR = RectF()
    private val iconR = RectF()
    private val faceOrder = IntArray(4)
    private val faceNear = FloatArray(4)
    private val plateShader = LinearGradient(0f, 0f, 0f, 1f, Color.rgb(246, 247, 250), Color.rgb(192, 196, 204), Shader.TileMode.CLAMP)
    private val plateMat = android.graphics.Matrix()
    private val dustSeed: FloatArray by lazy { val r = java.util.Random(3); FloatArray(48 * 4) { r.nextFloat() } }

    /** While an app opens from the archive, the other blocks fade away. */
    private fun archiveFade(): Float = if (launchFlash > 0f) (launchFlash / LAUNCH_LEN).coerceIn(0f, 1f) else 1f

    /** Archive: specks of dust drifting slowly up through the light. */
    private fun drawDust(c: Canvas, intro: Float) {
        val w = width.toFloat(); val h = height.toFloat()
        val sd = dustSeed
        for (i in 0 until 48) {
            val sx = sd[i * 4]; val sy = sd[i * 4 + 1]; val ss = sd[i * 4 + 2]; val sp = sd[i * 4 + 3]
            val speed = 0.006f + 0.018f * sp
            val y = ((sy - t * speed) % 1f + 1f) % 1f
            val x = sx * w + sin(t * (0.2f + sp * 0.3f) + i) * 14 * d
            val k = 0.4f + 0.6f * (1f - y)
            fill.color = Color.argb((intro * (18 + 50 * ss) * k).toInt().coerceIn(0, 255), 240, 242, 248)
            c.drawCircle(x, y * h, (0.8f + 2.2f * ss) * d, fill)
        }
    }

    /** One face of a block: turned [angle] degrees about the upright, [z] in front of (−) or behind (+) its middle. */
    private fun faceMatrix(m: android.graphics.Matrix, angle: Float, z: Float, cx: Float, cy: Float) {
        cam.save(); cam.rotateY(angle); cam.translate(0f, 0f, z); cam.getMatrix(m); cam.restore()
        m.preTranslate(-cx, -cy); m.postTranslate(cx, cy)
    }

    /**
     * One app in the archive: a block floating over its shadow, swaying a little. Chosen: it lifts, glows, turns all
     * the way round, and a soft ring of light shows on the floor under it.
     */
    private fun drawArchiveCell(c: Canvas, g: GameEntry, r: RectF, sel: Boolean, pressed: Boolean, a: Float, idx: Int) {
        if (a <= 0.01f) return
        if (selected != selIndex) { selIndex = selected; selSince = t }
        val selK = if (sel) min(1f, (t - selSince) / 0.25f) else 0f
        if (sel && gridSpinFor != idx) { gridSpinFor = idx; gridSpin = 0f }
        val size = min(r.width(), r.height()) * blockScale * (if (pressed) 0.94f else 1f) * (1f + 0.08f * selK)
        val cx = r.centerX()
        val cy = r.centerY() - 4 * d + sin(t * 1.5f + idx * 0.9f) * 2.5f * d - 7 * d * selK
        val angle = if (sel) gridSpin else sin(t * 0.8f + idx * 1.3f) * 24f
        drawBlock(c, g, cx, cy, size, angle, a, selK, r.bottom - r.height() * 0.1f)
    }

    /** Archive: the app being opened spins up and flies toward you, growing, to the middle of the screen. */
    private fun drawArchiveFly(c: Canvas, g: GameEntry, w: Float, h: Float, a: Float) {
        val k = (1f - launchFlash / LAUNCH_LEN).coerceIn(0f, 1f)
        val e = k * k * (3f - 2f * k)
        val s0 = min(flyFrom.width(), flyFrom.height()) * blockScale * 1.08f
        val x0 = flyFrom.centerX(); val y0 = flyFrom.centerY() - 11 * d
        val cx = x0 + (w / 2 - x0) * e
        val cy = y0 + (h * 0.44f - y0) * e
        val size = s0 * (1f + 1.7f * e * e)
        glow(c, cx, cy, size * (1.2f + e), (140 * a * (1f - 0.5f * k)).toInt())
        drawBlock(c, g, cx, cy, size, gridSpin, a, 1f, -1f)
        flyRect.set(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2)
    }

    /**
     * A solid block of size [s] (its depth a fifth of that) turned [angle] degrees, its icon on the front. Its four
     * upright faces are drawn farthest first, judged by how tall their edges look (the nearer an edge, the taller),
     * so it reads as solid from every side. [floorY] > 0: its shadow (and, chosen, a ring of light) on the floor there.
     */
    private fun drawBlock(c: Canvas, g: GameEntry, cx: Float, cy: Float, s: Float, angle: Float, a: Float, selK: Float, floorY: Float) {
        if (useVertices) {
            drawRoundBlock(c, g, cx, cy, s, angle, a, selK, floorY)
            return
        }
        val half = s / 2; val depth = s * 0.2f
        val rad = s * 0.1f
        faceMatrix(faceM, angle, -depth / 2, cx, cy)
        faceMatrix(backM, angle, depth / 2, cx, cy)
        // The upright edges (left top, left bottom, right top, right bottom), a little in from the rounded corners
        val ey = half - rad * 0.5f
        blockSrc[0] = cx - half; blockSrc[1] = cy - ey; blockSrc[2] = cx - half; blockSrc[3] = cy + ey
        blockSrc[4] = cx + half; blockSrc[5] = cy - ey; blockSrc[6] = cx + half; blockSrc[7] = cy + ey
        faceM.mapPoints(blockF, blockSrc); backM.mapPoints(blockB, blockSrc)
        fun len(p: FloatArray, i: Int) = kotlin.math.hypot(p[i + 2] - p[i], p[i + 3] - p[i + 1])
        val fl = len(blockF, 0); val fr = len(blockF, 4); val bl = len(blockB, 0); val br = len(blockB, 4)
        // Shadow and floor light first
        if (floorY > 0f) {
            var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
            for (i in 0 until 8 step 2) { minX = min(minX, min(blockF[i], blockB[i])); maxX = max(maxX, max(blockF[i], blockB[i])) }
            val sw = (maxX - minX) * 0.5f * 0.62f
            spinR.set(cx - sw, floorY - 3.5f * d, cx + sw, floorY + 3.5f * d)
            fill.color = Color.argb((85 * a).toInt(), 8, 9, 12); c.drawOval(spinR, fill)
            if (selK > 0f) {
                spinR.set(cx - half * 0.95f, floorY - 6 * d, cx + half * 0.95f, floorY + 6 * d)
                line.strokeWidth = 1.5f * d; line.color = Color.argb((150 * a * selK).toInt(), 235, 240, 250)
                c.drawOval(spinR, line)
            }
        }
        if (selK > 0f) glow(c, cx, cy, s * 1.05f, (70 * a * selK).toInt())
        // Farthest face first: 0 front, 1 back, 2 left side, 3 right side
        faceNear[0] = fl + fr; faceNear[1] = bl + br; faceNear[2] = fl + bl; faceNear[3] = fr + br
        for (i in 0 until 4) faceOrder[i] = i
        for (i in 1 until 4) { var j = i; while (j > 0 && faceNear[faceOrder[j - 1]] > faceNear[faceOrder[j]]) { val tmp = faceOrder[j]; faceOrder[j] = faceOrder[j - 1]; faceOrder[j - 1] = tmp; j-- } }
        val alpha = (255 * a).toInt().coerceIn(0, 255)
        for (f in faceOrder) when (f) {
            0, 1 -> {
                c.save(); c.concat(if (f == 0) faceM else backM)
                // (The back is a copy of the front, read the right way round from behind)
                if (f == 1) c.scale(-1f, 1f, cx, cy)
                plateR.set(cx - half, cy - half, cx + half, cy + half)
                plateMat.setScale(1f, s); plateMat.postTranslate(0f, cy - half); plateShader.setLocalMatrix(plateMat)
                fill.color = Color.argb(alpha, 255, 255, 255); fill.shader = plateShader
                c.drawRoundRect(plateR, rad, rad, fill); fill.shader = null
                line.strokeWidth = 1f * d; line.color = Color.argb((50 * a).toInt(), 0, 0, 0)
                c.drawRoundRect(plateR, rad, rad, line)
                val ins = s * 0.13f
                iconR.set(plateR.left + ins, plateR.top + ins, plateR.right - ins, plateR.bottom - ins)
                drawSpinIcon(c, g, iconR, a * (if (g.installed) 1f else 0.45f))
                c.restore()
            }
            else -> {
                val i = if (f == 2) 0 else 4
                sidePath.reset()
                sidePath.moveTo(blockF[i], blockF[i + 1]); sidePath.lineTo(blockF[i + 2], blockF[i + 3])
                sidePath.lineTo(blockB[i + 2], blockB[i + 3]); sidePath.lineTo(blockB[i], blockB[i + 1]); sidePath.close()
                // Lit from the left: a side on the left of the block is lighter
                val mid = (blockF[i] + blockB[i]) / 2
                val lit = mid < cx
                fill.color = if (lit) Color.argb(alpha, 176, 180, 188) else Color.argb(alpha, 112, 116, 124)
                c.drawPath(sidePath, fill)
            }
        }
    }

    /** How big a block is in its cell (the rounded block's icon sits inside its rounded edges, so it's a bit bigger). */
    private val blockScale = if (useVertices) 0.6f else 0.56f
    private val roundBlock = RoundBlock(4, 3)
    private val blockPaint = Paint().apply { color = Color.WHITE }
    private val faceMat = android.graphics.Matrix()
    private val faceSrc = FloatArray(8)

    /**
     * The block as a real rounded box (Android 10 and later): smooth rounded edges and corners that shade as they
     * turn, with the app's icon on the front and, exactly the same, on the back.
     */
    private fun drawRoundBlock(c: Canvas, g: GameEntry, cx: Float, cy: Float, s: Float, angle: Float, a: Float, selK: Float, floorY: Float) {
        val b = roundBlock
        b.project(cx, cy, s, angle, a)
        if (floorY > 0f) {
            val sw = (b.maxX - b.minX) * 0.5f * 0.62f
            spinR.set(cx - sw, floorY - 3.5f * d, cx + sw, floorY + 3.5f * d)
            fill.color = Color.argb((85 * a).toInt(), 8, 9, 12); c.drawOval(spinR, fill)
            if (selK > 0f) {
                val half = s / 2
                spinR.set(cx - half * 0.95f, floorY - 6 * d, cx + half * 0.95f, floorY + 6 * d)
                line.strokeWidth = 1.5f * d; line.color = Color.argb((150 * a * selK).toInt(), 235, 240, 250)
                c.drawOval(spinR, line)
            }
        }
        if (selK > 0f) glow(c, cx, cy, s * 1.05f, (70 * a * selK).toInt())
        if (b.visibleCount > 0) {
            c.drawVertices(Canvas.VertexMode.TRIANGLES, b.vertexCount() * 2, b.verts, 0, null, 0, b.colors, 0,
                b.visible, 0, b.visibleCount, blockPaint)
        }
        // A soft edge all round (the triangles themselves have hard edges)
        if (b.outlineCount > 0) {
            line.strokeWidth = 1.5f; line.color = Color.argb((160 * a).toInt(), 150, 154, 162)
            c.drawLines(b.outline, 0, b.outlineCount, line)
        }
        val iconA = a * (if (g.installed) 1f else 0.45f)
        if (b.frontShows) faceIcon(c, g, b.front, cx, cy, s, iconA)
        if (b.backShows) faceIcon(c, g, b.back, cx, cy, s, iconA)
    }

    /** The app's icon on one flat face of the rounded block ([q]: the face's corners on screen). */
    private fun faceIcon(c: Canvas, g: GameEntry, q: FloatArray, cx: Float, cy: Float, s: Float, a: Float) {
        val f = s * (RoundBlock.HALF - RoundBlock.ROUND)
        faceSrc[0] = cx - f; faceSrc[1] = cy - f; faceSrc[2] = cx + f; faceSrc[3] = cy - f
        faceSrc[4] = cx + f; faceSrc[5] = cy + f; faceSrc[6] = cx - f; faceSrc[7] = cy + f
        if (!faceMat.setPolyToPoly(faceSrc, 0, q, 0, 4)) return
        c.save()
        c.concat(faceMat)
        val ins = s * 0.06f
        iconR.set(cx - f + ins, cy - f + ins, cx + f - ins, cy + f - ins)
        drawSpinIcon(c, g, iconR, a)
        c.restore()
    }

    /** Draw a compact filled diamond used as the Terminal app selector. */
    private fun drawTerminalMark(c: Canvas, cx: Float, cy: Float, radius: Float, color: Int) {
        val p = android.graphics.Path().apply {
            moveTo(cx, cy - radius)
            lineTo(cx + radius, cy)
            lineTo(cx, cy + radius)
            lineTo(cx - radius, cy)
            close()
        }
        fill.color = color
        c.drawPath(p, fill)
    }

    /** Draw the app's actual launcher artwork without recolouring it. */
    private fun drawTerminalAppIcon(c: Canvas, g: GameEntry, r: RectF, a: Float) {
        val dr = g.drawable
        if (dr != null) {
            val oldBounds = android.graphics.Rect(dr.bounds)
            val oldAlpha = dr.alpha
            val oldFilter = dr.colorFilter
            dr.setBounds(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt())
            dr.alpha = (255 * a).toInt().coerceIn(0, 255)
            dr.colorFilter = null
            dr.draw(c)
            dr.colorFilter = oldFilter
            dr.alpha = oldAlpha
            dr.bounds = oldBounds
        } else {
            drawIcon(c, g, r, a)
        }
    }

    /** An app's icon on its own (built-in apps' icons on their little card). */
    private fun drawSpinIcon(c: Canvas, g: GameEntry, r: RectF, a: Float) {
        val dr = g.drawable
        if (dr != null) {
            dr.setBounds(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt())
            dr.alpha = (255 * a).toInt().coerceIn(0, 255); dr.draw(c); dr.alpha = 255
        } else drawIcon(c, g, r, a)
    }

    private var titleFor: String? = null
    private var titleRoom = 0f
    private var titleText = ""

    /** Data grid: the chosen app's name (and where it is in the list) above the blocks, or how many apps there are. */
    private fun drawGridTitle(c: Canvas, w: Float, base: Float, a: Float) {
        if (games.isEmpty()) return
        text.textAlign = Paint.Align.LEFT
        val g = games.getOrNull(selected)
        if (g == null) {
            text.textSize = 10.5f * d; text.letterSpacing = 0.16f; text.color = Color.argb((120 * a).toInt(), 160, 190, 235)
            c.drawText(if (games.size == 1) "1 APP" else "${games.size} APPS", 20 * d, base, text)
            return
        }
        val k = min(1f, (t - selSince) / 0.25f)
        text.textAlign = Paint.Align.RIGHT; text.textSize = 10.5f * d; text.letterSpacing = 0.16f
        text.color = Color.argb((130 * a * k).toInt(), 160, 190, 235)
        val count = "${selected + 1} / ${games.size}"
        c.drawText(count, w - 20 * d, base, text)
        val countW = text.measureText(count)
        // (Shortened to fit only when it changes, not every frame)
        val room = w - 40 * d - countW - 14 * d
        if (g.name != titleFor || room != titleRoom) {
            boxTp.typeface = text.typeface; boxTp.textSize = 19 * d; boxTp.letterSpacing = 0.06f
            titleFor = g.name; titleRoom = room
            titleText = android.text.TextUtils.ellipsize(g.name, boxTp, room, android.text.TextUtils.TruncateAt.END).toString()
        }
        val name = titleText
        text.textAlign = Paint.Align.LEFT; text.textSize = 19 * d; text.letterSpacing = 0.06f
        text.color = Color.argb((240 * a * k).toInt(), 235, 242, 255)
        if (archive) text.setShadowLayer(6 * d, 0f, 1 * d, Color.argb((150 * a * k).toInt(), 20, 22, 28))
        else text.setShadowLayer(10 * d, 0f, 0f, Color.argb((200 * a * k).toInt(), 80, 140, 255))
        c.drawText(name, 20 * d + (1f - k) * 8 * d, base, text)
        text.clearShadowLayer()
    }

    /** One app tile; the layout adapts to its size (small, wide, tall, large). */
    private fun drawTile(c: Canvas, g: GameEntry, r: RectF, sel: Boolean, a0: Float) {
        if (selected != selIndex) { selIndex = selected; selSince = t }
        val a = if (sel) a0 * (0.55f + 0.45f * min(1f, (t - selSince) / 0.18f)) else a0
        val pulse = 0.5f + 0.5f * sin(t * 3f)
        val rad = 8 * d
        // Shape comes from the size the user picked; the tile may be taller to fit its full name
        val baseH = min(g.tileH * (cellH + 10 * d) - 10 * d, r.height())
        val plan = planFor(g, r.width(), r.height(), baseH)
        val wide = plan.kind == TileText.Kind.WIDE
        val tall = plan.kind == TileText.Kind.TALL
        val large = plan.kind == TileText.Kind.LARGE
        // Glass panel (large tiles show the app's last screen behind it)
        fill.color = Color.argb(((if (sel) 80 else 34) * a).toInt(), 40, 80, 200)
        c.drawRoundRect(r, rad, rad, fill)
        val shot = if (large || tall) liveShots[g.pkg] else null
        if (shot != null) {
            c.save(); clipPath.reset(); clipPath.addRoundRect(r, rad, rad, Path.Direction.CW); c.clipPath(clipPath)
            val sc = max(r.width() / shot.width, r.height() / shot.height)
            val dw = shot.width * sc
            shotDst.set(r.centerX() - dw / 2, r.top, r.centerX() + dw / 2, r.top + shot.height * sc)
            shotPaint.alpha = (150 * a).toInt()
            c.drawBitmap(shot, null, shotDst, shotPaint)
            c.save(); c.translate(0f, r.top); c.scale(1f, max(1f, r.height()))
            fill.color = Color.WHITE; fill.alpha = (255 * a).toInt(); fill.shader = shotShade
            c.drawRect(r.left, 0f, r.right, 1f, fill); fill.shader = null
            c.restore()
            c.restore()
        }
        line.strokeWidth = 1f * d
        line.color = Color.argb(((if (sel) 150 + 90 * pulse else 60f) * a).toInt(), 140, 190, 255)
        c.drawRoundRect(r, rad, rad, line)
        if (sel) {
            // White sheen sweeping across the highlighted tile
            val k = (t * 0.7f) % 1.6f
            val sx = r.left + (r.width() + 120 * d) * k - 60 * d
            c.save(); c.clipRect(r)
            c.translate(sx, 0f); c.scale(50 * d, 1f)
            fill.color = Color.WHITE; fill.alpha = (70 * a).toInt(); fill.shader = hLine3
            c.drawRect(-1f, r.top, 1f, r.bottom, fill); fill.shader = null
            c.restore()
            line.strokeWidth = 2f * d; line.color = Color.argb((230 * a).toInt(), 200, 225, 255)
            val l = 10 * d
            c.drawLine(r.left - 4 * d, r.top - 4 * d, r.left - 4 * d + l, r.top - 4 * d, line); c.drawLine(r.left - 4 * d, r.top - 4 * d, r.left - 4 * d, r.top - 4 * d + l, line)
            c.drawLine(r.right + 4 * d, r.bottom + 4 * d, r.right + 4 * d - l, r.bottom + 4 * d, line); c.drawLine(r.right + 4 * d, r.bottom + 4 * d, r.right + 4 * d, r.bottom + 4 * d - l, line)
        }
        val accent = Color.argb(((if (sel) 255 else 140) * a).toInt(), Color.red(g.accent), Color.green(g.accent), Color.blue(g.accent))
        val subCol = if (g.installed) Color.argb((175 * a).toInt(), 170, 200, 240) else Color.argb((200 * a).toInt(), 255, 190, 110)
        val nameCol = Color.argb((255 * a).toInt(), 240, 245, 255)
        text.textAlign = Paint.Align.LEFT
        c.save(); c.clipRect(r)
        // The Countdown tile shows your countdown ticking instead of its name
        if (g.pkg == CountdownLink.PKG && g.installed && countdown != null) {
            drawCountdown(c, g, r, plan, a, accent)
            c.restore()
            return
        }
        when {
            wide -> {
                // Wide: icon on the left, the full name beside it
                fill.color = accent; c.drawRect(r.left, r.top + r.height() * 0.2f, r.left + 2.5f * d, r.bottom - r.height() * 0.2f, fill)
                val isz = plan.icon
                tmpRect.set(r.left + 14 * d, r.centerY() - isz / 2, r.left + 14 * d + isz, r.centerY() + isz / 2)
                drawIcon(c, g, tmpRect, a)
                val tx = tmpRect.right + 14 * d
                var y = r.centerY() - TileText.blockHeight(plan, d) / 2
                y = drawLines(c, plan.name, tx, y, plan.nameSize, TileText.NAME_SPACING, nameCol, TileText.nameLineH(plan.nameSize))
                if (plan.sub.isNotEmpty()) drawLines(c, plan.sub, tx, y + 5 * d, plan.subSize, TileText.SUB_SPACING, subCol, TileText.subLineH(plan.subSize))
            }
            large || tall -> {
                // Large / tall: icon top-left, the full name along the bottom
                fill.color = accent; c.drawRect(r.left + 12 * d, r.top, r.left + 12 * d + r.width() * 0.25f, r.top + 2.5f * d, fill)
                val isz = plan.icon
                tmpRect.set(r.left + 12 * d, r.top + 14 * d, r.left + 12 * d + isz, r.top + 14 * d + isz)
                drawIcon(c, g, tmpRect, a)
                var y = r.bottom - 14 * d - TileText.blockHeight(plan, d)
                y = drawLines(c, plan.name, r.left + 12 * d, y, plan.nameSize, TileText.NAME_SPACING, nameCol, TileText.nameLineH(plan.nameSize))
                if (plan.sub.isNotEmpty()) drawLines(c, plan.sub, r.left + 12 * d, y + 5 * d, plan.subSize, TileText.SUB_SPACING, subCol, TileText.subLineH(plan.subSize))
            }
            else -> {
                // Small: icon in the middle, the full name underneath (over more lines if it's long)
                val isz = plan.icon
                val block = TileText.blockHeight(plan, d)
                val iconTop = if (r.height() > baseH + 1f) r.top + (r.height() - (isz + 4 * d + block)) / 2 else r.top + plan.iconTop
                tmpRect.set(r.centerX() - isz / 2, iconTop, r.centerX() + isz / 2, iconTop + isz)
                drawIcon(c, g, tmpRect, a)
                text.textAlign = Paint.Align.CENTER
                val regionTop = tmpRect.bottom + 4 * d
                val regionH = r.bottom - 6 * d - regionTop
                val y = if (r.height() > baseH + 1f) regionTop else regionTop + max(0f, (regionH - block) / 2)
                drawLines(c, plan.name, r.centerX(), y, plan.nameSize, TileText.SMALL_SPACING, nameCol, TileText.nameLineH(plan.nameSize))
                text.textAlign = Paint.Align.LEFT
            }
        }
        c.restore()
    }

    /** Your Countdown app's countdown (set by NEXUS), shown ticking on the Countdown tile. */
    var countdown: CountdownLink.Info? = null

    // The time left, worked out once a second (the same HH:MM:SS as the Countdown app: hours past 24, no days)
    private var cdSec = Long.MIN_VALUE
    private var cdText = ""
    private fun countdownText(left: Long): String {
        val sec = if (left <= 0) -1L else left / 1000
        if (sec != cdSec) {
            cdSec = sec
            cdText = if (sec < 0) "TIME'S UP" else String.format(Locale.US, "%02d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60)
        }
        return cdText
    }
    /** Digits all the same width, so the time doesn't wobble as it ticks. */
    private val cdPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL); fontFeatureSettings = "tnum"
    }
    // The countdown's name, shortened to fit (worked out only when it changes)
    private var cdTitleSrc = ""; private var cdTitleW = -1f; private var cdTitleSize = -1f; private var cdTitle = ""
    private fun fitTitle(name: String, maxW: Float, size: Float): String {
        if (name == cdTitleSrc && maxW == cdTitleW && size == cdTitleSize) return cdTitle
        cdTitleSrc = name; cdTitleW = maxW; cdTitleSize = size
        cdPaint.textSize = size; cdPaint.letterSpacing = 0.06f
        var s = name
        if (cdPaint.measureText(s) > maxW) {
            while (s.isNotEmpty() && cdPaint.measureText("$s…") > maxW) s = s.dropLast(1)
            s = s.trimEnd() + "…"
        }
        cdTitle = s
        return s
    }
    /** The biggest text size (up to [max]) at which [s] fits in [w]. */
    private fun fitSize(s: String, w: Float, max: Float, spacing: Float): Float {
        cdPaint.textSize = 20 * d; cdPaint.letterSpacing = spacing
        val at20 = cdPaint.measureText(s)
        return if (at20 <= 0f) max else min(max, 20 * d * w / at20)
    }

    /** The Countdown tile: the countdown's name and the time left, ticking (the shape follows the tile size). */
    private fun drawCountdown(c: Canvas, g: GameEntry, r: RectF, plan: TileText.Plan, a: Float, accent: Int) {
        val cd = countdown ?: return
        val left = cd.target - System.currentTimeMillis()
        val time = countdownText(left)
        val done = left <= 0
        val titleCol = Color.argb((190 * a).toInt(), 170, 200, 240)
        val timeCol = if (done) Color.argb((255 * a).toInt(), 255, 200, 120) else Color.argb((255 * a).toInt(), 240, 245, 255)
        val glow = Color.argb((110 * a).toInt(), 90, 150, 255)
        cdPaint.textAlign = Paint.Align.LEFT
        when (plan.kind) {
            TileText.Kind.WIDE -> {
                fill.color = accent; c.drawRect(r.left, r.top + r.height() * 0.2f, r.left + 2.5f * d, r.bottom - r.height() * 0.2f, fill)
                val isz = plan.icon
                tmpRect.set(r.left + 14 * d, r.centerY() - isz / 2, r.left + 14 * d + isz, r.centerY() + isz / 2)
                drawIcon(c, g, tmpRect, a)
                val tx = tmpRect.right + 14 * d
                val avail = r.right - 12 * d - tx
                val ts = min(12.5f * d, r.height() * 0.16f)
                val tz = fitSize(time, avail, min(r.height() * 0.4f, 34 * d), 0.04f)
                val block = ts * 1.25f + 4 * d + tz * 0.8f
                val top = r.centerY() - block / 2
                cdPaint.setShadowLayer(0f, 0f, 0f, 0)
                val title = fitTitle(cd.name, avail, ts)
                cdPaint.textSize = ts; cdPaint.letterSpacing = 0.06f; cdPaint.color = titleCol
                c.drawText(title, tx, top + ts, cdPaint)
                cdPaint.textSize = tz; cdPaint.letterSpacing = 0.04f; cdPaint.color = timeCol
                cdPaint.setShadowLayer(6 * d, 0f, 0f, glow)
                c.drawText(time, tx, top + ts * 1.25f + 4 * d + tz * 0.8f, cdPaint)
            }
            TileText.Kind.LARGE, TileText.Kind.TALL -> {
                fill.color = accent; c.drawRect(r.left + 12 * d, r.top, r.left + 12 * d + r.width() * 0.25f, r.top + 2.5f * d, fill)
                val isz = plan.icon
                tmpRect.set(r.left + 12 * d, r.top + 14 * d, r.left + 12 * d + isz, r.top + 14 * d + isz)
                drawIcon(c, g, tmpRect, a)
                val avail = r.width() - 24 * d
                val ts = min(13 * d, r.width() * 0.09f)
                val tz = fitSize(time, avail, min(r.height() * 0.26f, 46 * d), 0.04f)
                val timeBase = r.bottom - 16 * d
                cdPaint.setShadowLayer(0f, 0f, 0f, 0)
                val title = fitTitle(cd.name, avail, ts)
                cdPaint.textSize = ts; cdPaint.letterSpacing = 0.06f; cdPaint.color = titleCol
                c.drawText(title, r.left + 12 * d, timeBase - tz * 0.8f - 8 * d, cdPaint)
                cdPaint.textSize = tz; cdPaint.letterSpacing = 0.04f; cdPaint.color = timeCol
                cdPaint.setShadowLayer(8 * d, 0f, 0f, glow)
                c.drawText(time, r.left + 12 * d, timeBase, cdPaint)
            }
            else -> {
                // Small: the icon, and the time underneath
                val isz = plan.icon * 0.85f
                val tz = fitSize(time, r.width() - 12 * d, 15 * d, 0.02f)
                val block = isz + 6 * d + tz * 0.8f
                val top = r.centerY() - block / 2
                tmpRect.set(r.centerX() - isz / 2, top, r.centerX() + isz / 2, top + isz)
                drawIcon(c, g, tmpRect, a)
                cdPaint.textAlign = Paint.Align.CENTER
                cdPaint.textSize = tz; cdPaint.letterSpacing = 0.02f; cdPaint.color = timeCol
                cdPaint.setShadowLayer(5 * d, 0f, 0f, glow)
                c.drawText(time, r.centerX(), top + isz + 6 * d + tz * 0.8f, cdPaint)
                cdPaint.textAlign = Paint.Align.LEFT
            }
        }
        cdPaint.setShadowLayer(0f, 0f, 0f, 0)
    }

    // ------------------------------------------------------------------ the PS2-style menu

    /** How close a line is to the middle (1 = right in the middle), and how faded it is towards the edges. */
    private fun listFocus(r: RectF): Float =
        (1f - kotlin.math.abs(r.centerY() - (listTop + listBottom) / 2) / (r.height() + 4 * d)).coerceIn(0f, 1f)
    private fun listFade(r: RectF): Float =
        (1f - kotlin.math.abs(r.centerY() - (listTop + listBottom) / 2) / ((listBottom - listTop) * 0.62f)).coerceIn(0.12f, 1f)

    /** The name as shown on its line (shortened with … only if it's too long even at its biggest). */
    private fun listName(g: GameEntry, maxW: Float): String {
        val cached = g.listName
        if (cached != null && g.listNameW == maxW) return cached
        measurePaint.textSize = 24 * d; measurePaint.letterSpacing = 0.14f
        var s = g.name
        if (measurePaint.measureText(s) > maxW) {
            while (s.isNotEmpty() && measurePaint.measureText("$s…") > maxW) s = s.dropLast(1)
            s = s.trimEnd() + "…"
        }
        g.listName = s; g.listNameW = maxW
        return s
    }

    /**
     * One line of the PS2-style menu: the app's name in big soft letters with its icon. The line in the middle
     * (or the one being pressed) shines: brighter, a little bigger, a glow behind it and thin rules of light.
     */
    private fun drawListItem(c: Canvas, g: GameEntry, r: RectF, pressed: Boolean, a0: Float, launching: Float, chosen: Boolean) {
        val k = if (launching >= 0f || chosen) 1f else listFocus(r)
        val a = a0 * listFade(r)
        // Selected (tapped once - tap again to open): a frame of light that breathes around the line
        if (chosen && launching < 0f) {
            val p = 0.5f + 0.5f * sin(t * 4.5f)
            glow(c, r.centerX(), r.centerY(), r.width() * 0.42f, ((70 + 60 * p) * a0).toInt())
            line.strokeWidth = 1.4f * d
            line.color = Color.argb(((120 + 100 * p) * a0).toInt(), 170, 210, 255)
            tmpRect.set(r.left + r.width() * 0.08f, r.top + 1 * d, r.right - r.width() * 0.08f, r.bottom - 1 * d)
            c.drawRoundRect(tmpRect, r.height() / 2, r.height() / 2, line)
        }
        // Finger down: the line presses in a little. Chosen: it flashes white, grows, and a ring of light bursts out.
        val scale = when { launching >= 0f -> 1f + 0.08f * launching; pressed -> 0.95f; else -> 1f }
        c.save()
        if (scale != 1f) c.scale(scale, scale, r.centerX(), r.centerY())
        if (launching >= 0f) {
            val p = launching
            glow(c, r.centerX(), r.centerY(), r.width() * (0.35f + 0.4f * p), (200 * (1f - p * 0.6f) * a0).toInt())
            line.strokeWidth = 2f * d * (1f - p * 0.5f)
            line.color = Color.argb((210 * (1f - p) * a0).toInt(), 220, 235, 255)
            tmpRect.set(r.centerX() - r.width() * (0.3f + 0.25f * p), r.centerY() - r.height() * (0.45f + 0.6f * p),
                r.centerX() + r.width() * (0.3f + 0.25f * p), r.centerY() + r.height() * (0.45f + 0.6f * p))
            c.drawOval(tmpRect, line)
        }
        if (k > 0.02f) {
            c.save(); c.scale(3.2f, 0.55f, r.centerX(), r.centerY())
            glow(c, r.centerX(), r.centerY(), r.height() * 1.1f, (110 * k * a).toInt())
            c.restore()
            val half = r.width() * 0.34f * k
            c.save(); c.translate(r.centerX(), 0f); c.scale(max(1f, half), 1f)
            fill.color = Color.WHITE; fill.alpha = (150 * k * a).toInt(); fill.shader = ruleShader
            c.drawRect(-1f, r.top + 3 * d, 1f, r.top + 4 * d, fill)
            c.drawRect(-1f, r.bottom - 4 * d, 1f, r.bottom - 3 * d, fill)
            fill.shader = null
            c.restore()
            // Now and then a spark of light runs along those lines (along the top one, and back along the bottom)
            if (k > 0.6f && launching < 0f) {
                val run = (t * 0.32f) % 1.7f
                if (run < 1f) {
                    val e = run * run * (3f - 2f * run)
                    val ka = sin(run * Math.PI.toFloat()) * k * a
                    glow(c, r.centerX() - half + 2 * half * e, r.top + 3.5f * d, 10 * d, (190 * ka).toInt())
                    glow(c, r.centerX() + half - 2 * half * e, r.bottom - 3.5f * d, 10 * d, (190 * ka).toInt())
                }
            }
        }
        val cd = countdown
        val sub = when {
            !g.installed -> "NOT INSTALLED"
            g.pkg == CountdownLink.PKG && cd != null -> countdownText(cd.target - System.currentTimeMillis())
            else -> ""
        }
        // (In half steps, so the letters are drawn at a handful of sizes rather than a new one every frame)
        val size = Math.round((19f + 5f * k) * 2f) / 2f * d
        val iconS = 24 * d * (0.86f + 0.14f * k)
        val name = listName(g, r.width() - 24 * d - 12 * d - 24 * d)
        text.textAlign = Paint.Align.LEFT; text.textSize = size; text.letterSpacing = 0.14f
        val tw = text.measureText(name)
        val x0 = r.centerX() - (iconS + 12 * d + tw) / 2
        val cy = r.centerY() - (if (sub.isNotEmpty()) 6 * d else 0f)
        tmpRect.set(x0, cy - iconS / 2, x0 + iconS, cy + iconS / 2)
        drawIcon(c, g, tmpRect, a * (0.35f + 0.65f * k))
        val dim = if (launching >= 0f || pressed) 0f else 1f - k
        text.color = if (launching >= 0f) Color.argb((255 * a).toInt(), 255, 255, 255)
                     else Color.argb((255 * a).toInt(), (242 - 55 * dim).toInt(), (247 - 45 * dim).toInt(), (255 - 20 * dim).toInt())
        val tx = tmpRect.right + 12 * d; val ty = cy + size * 0.35f
        // A dark outline first, so the name reads clearly in front of the towers and lights; then its glow
        nameGlow.draw(c, name, tx, ty + 1 * d, size, 5 * d, Color.argb((230 * a).toInt(), 0, 2, 8))
        if (k > 0.05f) {
            if (launching >= 0f) nameGlow.draw(c, name, tx, ty, size, 14 * d, Color.argb((255 * a).toInt(), 150, 200, 255), grow = 1.12f)
            else nameGlow.draw(c, name, tx, ty, size, 14 * d, Color.argb((220 * k * a).toInt(), 70, 140, 255))
        }
        c.drawText(name, tx, ty, text)
        if (sub.isNotEmpty()) {
            cdPaint.textAlign = Paint.Align.CENTER; cdPaint.textSize = 11 * d; cdPaint.letterSpacing = 0.2f
            cdPaint.color = Color.argb(((150 + 80 * k) * a).toInt(), 175, 205, 245)
            cdPaint.setShadowLayer(4 * d, 0f, 1 * d, Color.argb((220 * a).toInt(), 0, 2, 8))
            c.drawText(sub, r.centerX(), cy + size * 0.35f + 17 * d, cdPaint)
            cdPaint.setShadowLayer(0f, 0f, 0f, 0)
        }
        text.textAlign = Paint.Align.CENTER
        c.restore()
    }

    private val tmpRect = RectF()
    private val shotDst = RectF()
    private val shotPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val clipPath = Path()

    private fun drawIcon(c: Canvas, g: GameEntry, r: RectF, a: Float) {
        fill.color = Color.argb((255 * a).toInt(), 8, 12, 24)
        c.drawRoundRect(r, 8 * d, 8 * d, fill)
        line.strokeWidth = 1f * d
        line.color = Color.argb((120 * a).toInt(), Color.red(g.accent), Color.green(g.accent), Color.blue(g.accent))
        c.drawRoundRect(r, 8 * d, 8 * d, line)
        val cxm = r.centerX(); val cym = r.centerY(); val u = r.width() / 10f
        val al = (255 * a).toInt()
        if (g.drawable != null) {
            val pad = 4 * d
            g.drawable.setBounds((r.left + pad).toInt(), (r.top + pad).toInt(), (r.right - pad).toInt(), (r.bottom - pad).toInt())
            g.drawable.alpha = al
            g.drawable.draw(c)
            return
        }
        when (g.icon) {
            0 -> { // Zombie Dots: a gold leader, blue squad, red horde
                fill.color = Color.argb(al, 255, 59, 59)
                for ((dx, dy) in listOf(-3.2f to -2.6f, 3f to -3f, -3.6f to 2.4f, 3.4f to 2.8f, 0.4f to 3.8f)) c.drawCircle(cxm + dx * u, cym + dy * u, 0.75f * u, fill)
                fill.color = Color.argb(al, 61, 165, 255)
                for ((dx, dy) in listOf(-1.4f to 0.2f, 1.4f to 0.2f, 0f to 1.5f)) c.drawCircle(cxm + dx * u, cym + dy * u, 0.75f * u, fill)
                fill.color = Color.argb(al, 255, 224, 102); c.drawCircle(cxm, cym - 0.4f * u, 0.95f * u, fill)
            }
            1 -> { // Ashen Vow: an upright sword with an ember glow
                c.save(); c.translate(cxm, cym - 2f * u); c.scale(4f * u, 4f * u)
                fill.color = Color.WHITE; fill.alpha = (255 * a).toInt(); fill.shader = emberGlow
                c.drawCircle(0f, 0f, 1f, fill); fill.shader = null
                c.restore()
                fill.color = Color.argb(al, 214, 220, 230)
                path.reset(); path.moveTo(cxm, cym - 4.2f * u); path.lineTo(cxm + 0.55f * u, cym - 3.3f * u); path.lineTo(cxm + 0.55f * u, cym + 1.6f * u)
                path.lineTo(cxm - 0.55f * u, cym + 1.6f * u); path.lineTo(cxm - 0.55f * u, cym - 3.3f * u); path.close(); c.drawPath(path, fill)
                fill.color = Color.argb(al, 184, 134, 46); c.drawRect(cxm - 2.2f * u, cym + 1.6f * u, cxm + 2.2f * u, cym + 2.3f * u, fill)
                fill.color = Color.argb(al, 90, 58, 30); c.drawRect(cxm - 0.4f * u, cym + 2.3f * u, cxm + 0.4f * u, cym + 4f * u, fill)
            }
            2 -> { // SynthPad: keys under a glowing wave
                line.strokeWidth = 0.6f * u
                line.color = Color.argb(al, 120, 220, 255)
                path.reset()
                for (k in 0..30) {
                    val xx = r.left + u + k * (r.width() - 2 * u) / 30f
                    val yy = cym - 1.8f * u + sin(k / 30f * 12.56f) * 1.6f * u
                    if (k == 0) path.moveTo(xx, yy) else path.lineTo(xx, yy)
                }
                c.drawPath(path, line)
                fill.color = Color.argb(al, 230, 235, 245)
                val kw = (r.width() - 2 * u) / 6f
                for (k in 0 until 6) c.drawRect(r.left + u + k * kw + 0.08f * u, cym + 0.8f * u, r.left + u + (k + 1) * kw - 0.08f * u, cym + 4f * u, fill)
                fill.color = Color.argb(al, 20, 20, 28)
                for (k in intArrayOf(1, 2, 4, 5)) c.drawRect(r.left + u + k * kw - 0.32f * kw, cym + 0.8f * u, r.left + u + k * kw + 0.32f * kw, cym + 2.6f * u, fill)
            }
            else -> { // Torque Street: a speedometer swept into the red, over the road
                line.strokeWidth = 0.55f * u; line.strokeCap = Paint.Cap.ROUND
                val rr = RectF(cxm - 3.4f * u, cym - 3.6f * u, cxm + 3.4f * u, cym + 3.2f * u)
                line.color = Color.argb(al, 70, 84, 110); c.drawArc(rr, 150f, 240f, false, line)
                line.color = Color.argb(al, 255, 106, 26); c.drawArc(rr, 300f, 90f, false, line)
                fill.color = Color.argb(al, 255, 255, 255)
                path.reset(); path.moveTo(cxm - 0.35f * u, cym - 0.1f * u); path.lineTo(cxm + 2.6f * u, cym - 2.2f * u); path.lineTo(cxm + 0.25f * u, cym + 0.35f * u); path.close()
                c.drawPath(path, fill); c.drawCircle(cxm, cym, 0.55f * u, fill)
                fill.color = Color.argb(al, 255, 201, 60)
                c.drawRect(cxm - 0.35f * u, cym + 1.9f * u, cxm + 0.35f * u, cym + 2.8f * u, fill)
                c.drawRect(cxm - 0.45f * u, cym + 3.3f * u, cxm + 0.45f * u, cym + 4.3f * u, fill)
            }
        }
    }

    // ------------------------------------------------------------------ touch
    // Tap = highlight; tap the highlighted one again = open. Swiping scrolls and never highlights:
    //  - any finger movement past a few dp, or a quick flick (even a short one), counts as a swipe
    //  - the finger's position when it lifts counts too (a fast flick can jump a long way in that last step)
    //  - touching the list while it's still gliding just stops it, it doesn't pick what's under the thumb

    private var downRow = -1
    /** This touch landed on a list that was still moving: it only stops the list. */
    private var caught = false
    /** Furthest the finger has been from where it touched down. */
    private var maxTravel = 0f
    private fun travel(x: Float, y: Float) { maxTravel = max(maxTravel, kotlin.math.hypot(x - downX, y - downY)) }
    private var longFired = false
    private var dragging = false
    private var downX = 0f; private var downY = 0f; private var lastY = 0f
    private var tracker: android.view.VelocityTracker? = null
    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    /** Hold: the app lifts up and can be dragged to a new spot (or, if you let go without moving, options). */
    private val longPress = Runnable {
        val r = downRow
        if (!dragging && r in games.indices) {
            longFired = true
            moveIndex = r
            moveY = lastY
            val rr = rows.getOrNull(r)
            if (rr != null && rr.width() > 0f) { grabFx = ((lastX - rr.left) / rr.width()).coerceIn(0f, 1f); grabFy = ((lastY - rr.top) / rr.height()).coerceIn(0f, 1f) }
            movedWhileHeld = false
            lastTarget = r
            selected = -1
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            sfx.tick()
        }
    }

    private fun rowAt(x: Float, y: Float): Int {
        if (y < listTop || y > listBottom || x < 0f || x > width.toFloat()) return -1
        return rows.indexOfFirst { !it.isEmpty && it.contains(x, y) }
    }

    @SuppressLint("ClickableViewAccessibility")
    // ------------------------------------------------------------------ TalkBack
    // The home screen is drawn by NEXUS itself, so it describes its tiles and buttons to TalkBack (Android's
    // screen reader): each one can be found by touch or by swiping, is read out, opens with a double tap, and
    // a tile's options open with a double tap and hold. The list can be scrolled with TalkBack's scroll gestures.

    private val A11Y_ADD = 100_000
    private val A11Y_RECENT = 100_001
    private val A11Y_ALL = 100_002
    private val A11Y_GEAR = 100_003
    private val A11Y_BOX = 100_010
    private val A11Y_NONE = Int.MIN_VALUE
    private var a11yFocused = A11Y_NONE
    private var a11yHovered = A11Y_NONE
    private val a11yLoc = IntArray(2)
    private val a11yR = android.graphics.Rect()

    private fun a11yOn(): Boolean = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)?.isEnabled == true

    private fun a11yIds(): List<Int> {
        val out = ArrayList<Int>()
        if (booting) return out
        // The notification boxes first (they're at the top), then the apps, then the buttons
        if (boxesA > 0.6f) { for (i in 0 until boxShown) if (!boxRects[i].isEmpty) out.add(A11Y_BOX + i) }
        for (i in games.indices) if (i < rows.size) out.add(i)
        out.add(A11Y_ALL); out.add(A11Y_GEAR)
        return out
    }

    private fun a11yBounds(id: Int): RectF? = when (id) {
        A11Y_ADD -> addRect
        A11Y_RECENT -> recentRect
        A11Y_ALL -> allAppsRect
        A11Y_GEAR -> gearRect
        in A11Y_BOX until A11Y_BOX + MAX_BOXES -> if (id - A11Y_BOX < boxShown) boxRects[id - A11Y_BOX] else null
        else -> rows.getOrNull(id)
    }?.takeIf { !it.isEmpty }

    /** Tiles are only on screen inside the list area (the buttons are always on screen). */
    private fun a11yShown(id: Int, r: RectF) = id >= A11Y_ADD || (r.bottom > listTop && r.top < listBottom)

    private fun a11yLabel(id: Int): String = when (id) {
        A11Y_ADD -> "Add an app to NEXUS"
        A11Y_RECENT -> "Recent apps"
        A11Y_ALL -> "All apps"
        A11Y_GEAR -> "NEXUS settings"
        in A11Y_BOX until A11Y_BOX + MAX_BOXES -> boxes.getOrNull(id - A11Y_BOX)?.item?.let { n ->
            "Notification from ${n.app}" + (if (n.count > 1) ", ${n.count} notifications" else "") +
                (if (n.title.isNotEmpty()) ": ${n.title}" else "") + (if (n.text.isNotEmpty()) ". ${n.text}" else "")
        } ?: ""
        else -> games.getOrNull(id)?.let { g ->
            val cd = countdown
            when {
                !g.installed -> "${g.name}, not installed"
                g.pkg == CountdownLink.PKG && cd != null -> {
                    val left = cd.target - System.currentTimeMillis()
                    if (left <= 0) "${cd.name}: time's up" else "${cd.name}: " + countdownText(left) + " left"
                }
                else -> g.name
            }
        } ?: ""
    }

    private fun a11yClick(id: Int): Boolean {
        when (id) {
            A11Y_ADD -> { sfx.tick(); onAdd() }
            A11Y_RECENT -> { sfx.tick(); onRecent() }
            A11Y_ALL -> { sfx.tick(); onDrawer() }
            A11Y_GEAR -> { sfx.tick(); onSettings() }
            in A11Y_BOX until A11Y_BOX + MAX_BOXES -> {
                val i = id - A11Y_BOX; val b = boxes.getOrNull(i) ?: return false
                sfx.open(); onNotification(b.item, RectF(boxRects[i]))
            }
            else -> { val g = games.getOrNull(id) ?: return false; sfx.open(); onPick(g) }
        }
        return true
    }

    private fun a11yAt(x: Float, y: Float): Int {
        for (id in a11yIds()) { val r = a11yBounds(id) ?: continue; if (r.contains(x, y) && a11yShown(id, r) && (id >= A11Y_ADD || y in listTop..listBottom)) return id }
        return A11Y_NONE
    }

    private fun sendA11y(id: Int, type: Int) {
        if (!a11yOn()) return
        @Suppress("DEPRECATION") val ev = android.view.accessibility.AccessibilityEvent.obtain(type)
        ev.packageName = context.packageName
        ev.className = android.widget.Button::class.java.name
        ev.setSource(this, id)
        ev.contentDescription = a11yLabel(id)
        parent?.requestSendAccessibilityEvent(this, ev)
    }

    private val a11yProvider = object : android.view.accessibility.AccessibilityNodeProvider() {
        override fun createAccessibilityNodeInfo(id: Int): android.view.accessibility.AccessibilityNodeInfo? {
            if (id == View.NO_ID) {
                @Suppress("DEPRECATION") val info = android.view.accessibility.AccessibilityNodeInfo.obtain(this@HubView)
                onInitializeAccessibilityNodeInfo(info)
                info.contentDescription = "NEXUS home screen"
                for (v in a11yIds()) info.addChild(this@HubView, v)
                if (maxScroll > 0f && !booting) {
                    info.isScrollable = true
                    info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
                    info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
                }
                return info
            }
            val r = a11yBounds(id) ?: return null
            @Suppress("DEPRECATION") val info = android.view.accessibility.AccessibilityNodeInfo.obtain(this@HubView, id)
            info.packageName = context.packageName
            info.className = android.widget.Button::class.java.name
            info.setParent(this@HubView)
            info.contentDescription = a11yLabel(id)
            r.roundOut(a11yR)
            @Suppress("DEPRECATION") info.setBoundsInParent(a11yR)
            getLocationOnScreen(a11yLoc)
            a11yR.offset(a11yLoc[0], a11yLoc[1])
            info.setBoundsInScreen(a11yR)
            info.isVisibleToUser = a11yShown(id, r)
            info.isEnabled = true; info.isFocusable = true; info.isClickable = true
            info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
            // A notification box can be cleared, as in the notification shade
            if (id in A11Y_BOX until A11Y_BOX + MAX_BOXES && boxes.getOrNull(id - A11Y_BOX) != null)
                info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS)
            if (id in games.indices) {
                info.isLongClickable = true
                info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK, "Options"))
            }
            if (a11yFocused == id) {
                info.isAccessibilityFocused = true
                info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS)
            } else info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS)
            return info
        }

        override fun performAction(id: Int, action: Int, args: android.os.Bundle?): Boolean {
            if (id == View.NO_ID) {
                val page = (listBottom - listTop) * 0.8f
                return when (action) {
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> {
                        if (scroll >= maxScroll) false else { scrollVel = 0f; scroll = min(maxScroll, scroll + page); invalidate()
                            sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SCROLLED); true }
                    }
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> {
                        if (scroll <= 0f) false else { scrollVel = 0f; scroll = max(0f, scroll - page); invalidate()
                            sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SCROLLED); true }
                    }
                    else -> performAccessibilityAction(action, args)
                }
            }
            return when (action) {
                android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK -> a11yClick(id)
                android.view.accessibility.AccessibilityNodeInfo.ACTION_DISMISS -> {
                    val b = if (id in A11Y_BOX until A11Y_BOX + MAX_BOXES) boxes.getOrNull(id - A11Y_BOX) else null
                    if (b == null) false else { sfx.tick(); clearBox(b); true }
                }
                android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK -> {
                    val g = games.getOrNull(id) ?: return false
                    sfx.tick(); onRemove(g); true
                }
                android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                    if (a11yFocused != id) {
                        val old = a11yFocused
                        a11yFocused = id
                        if (old != A11Y_NONE) sendA11y(old, android.view.accessibility.AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
                        sendA11y(id, android.view.accessibility.AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
                        // A notification box only partly showing: the notifications scroll to show it whole (then the
                        // next one peeks out, so TalkBack can move on to it)
                        if (id in A11Y_BOX until A11Y_BOX + MAX_BOXES && !vpRect.isEmpty) {
                            val r = boxRects[id - A11Y_BOX]
                            if (!r.isEmpty) {
                                if (r.top < vpRect.top) innerScroll -= vpRect.top - r.top
                                else if (r.bottom > vpRect.bottom) innerScroll += r.bottom - vpRect.bottom
                                innerScroll = innerScroll.coerceIn(0f, innerMax); innerVel = 0f; invalidate()
                            }
                        }
                    }
                    true
                }
                android.view.accessibility.AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> {
                    if (a11yFocused == id) { a11yFocused = A11Y_NONE; sendA11y(id, android.view.accessibility.AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED) }
                    true
                }
                else -> false
            }
        }
    }

    override fun getAccessibilityNodeProvider(): android.view.accessibility.AccessibilityNodeProvider = a11yProvider

    /** TalkBack's touch exploration: say what's under the finger. */
    override fun dispatchHoverEvent(e: MotionEvent): Boolean {
        val am = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        if (am == null || !am.isEnabled || !am.isTouchExplorationEnabled) return super.dispatchHoverEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                val id = a11yAt(e.x, e.y)
                if (id != a11yHovered) {
                    val old = a11yHovered
                    a11yHovered = id
                    if (id != A11Y_NONE) sendA11y(id, android.view.accessibility.AccessibilityEvent.TYPE_VIEW_HOVER_ENTER)
                    if (old != A11Y_NONE) sendA11y(old, android.view.accessibility.AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
                }
                return id != A11Y_NONE
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                if (a11yHovered != A11Y_NONE) sendA11y(a11yHovered, android.view.accessibility.AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
                a11yHovered = A11Y_NONE
                return true
            }
        }
        return super.dispatchHoverEvent(e)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        touchedAt = android.os.SystemClock.uptimeMillis()
        // (Terminal resting with nothing moving: a touch brings the frames back at once. Its frames stopped on
        // purpose, so this isn't the stopped-frames problem [wake] looks out for)
        val wasResting = resting
        if (resting) { resting = false; removeCallbacks(nextFrame); framePosted = false; lastNs = 0L; invalidate() }
        if (tracker == null) tracker = android.view.VelocityTracker.obtain()
        tracker?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (booting) return true // the intro always plays in full
                // (Not moving any more though nothing covers it: carry on at once, so this touch works)
                val nowMs = android.os.SystemClock.uptimeMillis()
                if (!wasResting && drewAt != 0L && nowMs - drewAt > 800L) wake(nowMs - drewAt)
                downX = e.x; downY = e.y; lastY = e.y; lastX = e.x
                if (allAppsRect.contains(e.x, e.y)) { bottomPulse = 1f; invalidate() }
                dragging = false; longFired = false
                maxTravel = 0f
                caught = kotlin.math.abs(scrollVel) > 40 * d || scroll < -2 * d || scroll > maxScroll + 2 * d
                homing = false
                snapTo = Float.NaN
                // Notification shade is reserved for a deliberate pull from the top status-bar area.
                // Never open the phone's notification panel from a swipe that starts in the middle of the home screen.
                pullArmed = false
                // On the status bar: a tap or a swipe down there brings down the notifications (never moves the list)
                fromBar = e.y < 48 * d && !gearRect.contains(e.x, e.y)
                barPulled = false
                // On a notification box: tap to open it, swipe it sideways to clear it (never moves the list)
                boxDown = if (fromBar || offMode == OFF_FLY) BOX_NONE else boxAt(e.x, e.y)
                boxSwiping = false; boxVertical = false; boxInner = false
                // (A touch on them stops them gliding)
                if (boxDown != BOX_NONE && innerVel != 0f) { innerVel = 0f; caught = true }
                scrollVel = 0f
                downRow = if (fromBar || boxDown != BOX_NONE) -1 else rowAt(e.x, e.y)
                swipedUp = false
                if (downRow in games.indices && !caught) postDelayed(longPress, 600)
            }
            MotionEvent.ACTION_MOVE -> {
                lastX = e.x
                for (k in 0 until e.historySize) travel(e.getHistoricalX(k), e.getHistoricalY(k))
                travel(e.x, e.y)
                if (boxDown != BOX_NONE) {
                    val dx = e.x - downX; val dy = e.y - downY
                    if (!dragging && maxTravel > slop) dragging = true
                    val b = boxes.getOrNull(boxDown)
                    // Sideways: that box (to clear it). Up or down: scrolling (the notifications first, then the list)
                    if (!boxSwiping && !boxVertical && maxTravel > slop) {
                        if (b != null && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.2f) boxSwiping = true
                        else { boxVertical = true; if (ps2Menu || terminal) selected = -1 }
                    }
                    if (boxSwiping && b != null) {
                        offKey = b.item.key; offItem = b.item; offMode = OFF_HELD
                        offDx = dx
                    } else if (boxVertical) {
                        var step = lastY - e.y
                        if (innerMax > 0f) {
                            val ni = (innerScroll + step).coerceIn(0f, innerMax)
                            val used = ni - innerScroll
                            innerScroll = ni; step -= used
                            if (used != 0f) boxInner = true
                        }
                        if (kotlin.math.abs(step) > 0.01f) {
                            // The rest moves the list, and the notifications go up (or come back) with it
                            if (scroll < 0f || scroll > maxScroll) step *= 0.4f
                            scroll += step; boxInner = false
                        }
                    }
                    lastY = e.y
                    return true
                }
                if (fromBar) {
                    // The notifications come down as soon as the swipe is clearly downwards, like the phone's own bar
                    val dy = e.y - downY
                    if (!dragging && maxTravel > slop) dragging = true
                    if (!barPulled && t > readyT && launchFlash <= 0f && dy > 8 * d && dy > kotlin.math.abs(e.x - downX)) {
                        // The phone's own notification panel (NEXUS's status row and buttons step aside meanwhile)
                        barPulled = true; phoneBarsComing(); onPullDown()
                    }
                    lastY = e.y
                    return true
                }
                if (moveIndex >= 0) {
                    moveY = e.y
                    if (kotlin.math.abs(e.y - downY) > slop) movedWhileHeld = true
                    lastY = e.y
                    return true
                }
                if (!dragging && maxTravel > slop) {
                    dragging = true
                    removeCallbacks(longPress)
                    if (ps2Menu || terminal) selected = -1
                }
                if (dragging && !swipedUp) {
                    var dy = lastY - e.y
                    // Resist past the ends
                    if (scroll < 0f || scroll > maxScroll) dy *= 0.4f
                    scroll += dy
                }
                lastY = e.y
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                travel(e.x, e.y)
                tracker?.computeCurrentVelocity(1000)
                val vy = tracker?.yVelocity ?: 0f
                val vx = tracker?.xVelocity ?: 0f
                // A flick, however short, is a swipe, not a tap
                val flick = kotlin.math.hypot(vx, vy) > 350 * d
                val tap = !dragging && !flick && maxTravel <= slop * 0.75f
                if (moveIndex >= 0) {
                    val from = moveIndex
                    moveIndexForDrop = from
                    val to = lastTarget.coerceIn(0, games.size - 1)
                    moveIndex = -1
                    if (!movedWhileHeld) onRemove(games[from])
                    else if (!canReorder) { settling = true; settleT = 0.4f; anim.getOrNull(from)?.set(floatingRect()); onReorderBlocked() }
                    else if (to != from) {
                        // Keep the slide smooth: carry the animated positions over to the new order
                        val list = anim.toMutableList(); val v = list.removeAt(from)
                        v.set(floatingRect()); list.add(to, v)
                        anim = list.toTypedArray()
                        settling = true; settleT = 0.4f
                        onReorder(from, to)
                        sfx.confirm()
                    } else { settling = true; settleT = 0.4f; anim.getOrNull(from)?.set(floatingRect()) }
                    downRow = -1; dragging = false
                    tracker?.recycle(); tracker = null
                    return true
                }
                val pullDy = e.y - downY
                if (boxDown != BOX_NONE) {
                    val bi = boxDown; boxDown = BOX_NONE
                    val b = boxes.getOrNull(bi)
                    if (boxSwiping) {
                        // Far enough, or flung: it flies off and is cleared; otherwise it springs back
                        val far = kotlin.math.abs(offDx) > width * 0.3f || (kotlin.math.abs(vx) > 900 * d && vx * offDx > 0f)
                        if (far && b != null && offKey == b.item.key) { offMode = OFF_FLY; sfx.tick() } else offMode = OFF_BACK
                    } else if (boxVertical) {
                        // A flick glides on: the notifications if they took the last of the swipe, otherwise the list
                        if (boxInner && innerMax > 0f) innerVel = -vy else scrollVel = -vy
                    } else if (tap && !caught && !longFired && launchFlash <= 0f && t > readyT) {
                        if (b != null && bi < boxShown && !boxRects[bi].isEmpty) { sfx.open(); onNotification(b.item, RectF(boxRects[bi])) }
                    }
                    boxSwiping = false; boxVertical = false; boxInner = false; dragging = false; downRow = -1
                    tracker?.recycle(); tracker = null
                    return true
                }
                if (fromBar) {
                    // From the status bar: a tap (or a swipe down that hadn't brought them yet) opens the notifications
                    if (!barPulled && !longFired && launchFlash <= 0f && t > readyT &&
                        (tap || (pullDy > 20 * d && pullDy > kotlin.math.abs(e.x - downX)))) { phoneBarsComing(); onPullDown() }
                    fromBar = false; dragging = false; downRow = -1
                    tracker?.recycle(); tracker = null
                    return true
                }
                if (!tap && pullArmed && !longFired && t > readyT && pullDy > 64 * d && kotlin.math.abs(e.x - downX) < pullDy * 0.6f && vy > -200 * d) {
                    // Swipe down at the top of the list: notifications, like other launchers
                    phoneBarsComing()
                    onPullDown()
                } else if (!tap) {
                    // Swipe: let the list glide on (a short flick that never got going still moves it)
                    val inList = downY >= listTop - 6 * d && downY <= listBottom + 6 * d
                    if (!swipedUp && (dragging || (flick && inList))) scrollVel = -vy
                } else if (!longFired && launchFlash <= 0f && t > readyT && systemRect.contains(e.x, e.y)) {
                    sfx.tick(); onSystem()
                } else if (!longFired && launchFlash <= 0f && t > readyT && recentRect.contains(e.x, e.y)) {
                    sfx.tick(); onRecent()
                } else if (!longFired && launchFlash <= 0f && t > readyT && allAppsRect.contains(e.x, e.y)) {
                    bottomPulse = 1f; invalidate(); sfx.confirm(); onDrawer()
                } else if (!longFired && launchFlash <= 0f && t > readyT && gearRect.contains(e.x, e.y)) {
                    sfx.tick(); onSettings()
                } else if (!longFired && launchFlash <= 0f && t > readyT && e.y < 44 * d && downY < 44 * d) {
                    // A tap on the status bar: the notifications, like other phones
                    onPullDown()
                } else if (!longFired && !caught && launchFlash <= 0f && t > readyT) {
                    val r = rowAt(e.x, e.y)
                    if (r >= 0 && r == downRow && ps2Menu) {
                        // PS2 menu: tap once to select (it comes to the middle), tap it again to open
                        val target = (r * listStep).coerceIn(0f, maxScroll)
                        if (r != selected) {
                            selected = r
                            snapTo = target // (it ticks as each app passes the middle on the way)
                            if (!terminal) sfx.tick()
                            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        } else {
                            snapTo = target
                            sfx.open()
                            performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 30) android.view.HapticFeedbackConstants.CONFIRM else android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                            launchIdx = r; pending = games[r]; launchFlash = LAUNCH_LEN; rows.getOrNull(r)?.let { launchRect.set(it) }
                        }
                        performClick()
                    } else if (r >= 0 && r == downRow) {
                        if (r != selected) { selected = r; if (!terminal) sfx.tick(); performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) }
                        else {
                            sfx.open()
                            performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 30) android.view.HapticFeedbackConstants.CONFIRM else android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                            pending = games[r]; launchFlash = LAUNCH_LEN; rows.getOrNull(r)?.let { launchRect.set(it) }
                        }
                        performClick()
                    } else if (r < 0) selected = -1
                }
                dragging = false
                downRow = -1
                tracker?.recycle(); tracker = null
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress); moveIndex = -1; dragging = false; downRow = -1
                fromBar = false
                if (offMode == OFF_HELD) offMode = OFF_BACK
                boxDown = BOX_NONE; boxSwiping = false; boxVertical = false; boxInner = false
                tracker?.recycle(); tracker = null
            }
        }
        if (scrollingNow() && terminal) {
            // Terminal's idle renderer normally sleeps until the clock changes. Keep it at display
            // refresh while the list is being dragged or gliding, then let it sleep again.
            framePosted = false
            removeCallbacks(nextFrame)
            postInvalidateOnAnimation()
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    fun clearSelection() { selected = -1; invalidate() }

    /** Home pressed while already on NEXUS: glide back to the top of the list. */
    fun toTop() { selected = -1; if (scroll > 0.5f) homing = true; invalidate() }

    /** Called when the screen comes back (e.g. after closing a game). */
    /** A still picture of the home screen as it stands (no launch glow or fade), for the cover while apps close. */
    fun still(): android.graphics.Bitmap? {
        if (width <= 0 || height <= 0 || booting) return null
        // (Back from an app, nothing is left chosen: the picture shows it the same way)
        launchFlash = 0f; pending = null; enterFade = 0f; settle = 0f; selected = -1
        phoneBarsGone()
        lockedAt = 0L; boxDown = BOX_NONE; if (offMode != OFF_FLY) { offMode = OFF_NONE; offKey = null; offDx = 0f }
        return try {
            val b = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
            lastNs = System.nanoTime() // no time passes for the picture
            draw(Canvas(b))
            lastNs = 0L
            b
        } catch (_: Throwable) { null }
    }

    fun resumed(fromApp: Boolean) {
        lastNs = 0L; launchFlash = 0f; pending = null; launchIdx = -1; snapTo = Float.NaN
        if (fromApp) { enterFade = ENTER_LEN; settle = 1f }
        invalidate()
    }

    /** Coming back from an app: the tiles start a touch larger and settle into place (1 → 0). */
    private var settle = 0f
    /** Where the tile that was just opened is (for the app to grow out of it). */
    val launchRect = RectF()

    /** Tile tap → the screen settles into the dark (then the app rises out of it). */
    private val LAUNCH_LEN: Float get() = if (archive) 0.62f else 0.34f
    /** How far into the launch glow the app is asked to open. */
    /** How far into the confirm flash the app starts opening (long enough to see it was chosen; then NEXUS's fade). */
    private val LAUNCH_START: Float get() = if (archive) 0.55f else 0.35f
    /** Coming back from an app: a short fade up from the dark. */
    private val ENTER_LEN = 0.32f
}
