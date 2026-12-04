package com.steelwind.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View

/**
 * The fight on screen: moves the [Duel] on every frame, has the [Painter] draw it, and turns thumbs into moves
 * (a stick on the left, buttons on the right; several at once).
 */
@SuppressLint("ViewConstructor")
class GameView(context: Context, private val listener: Listener) : View(context), Duel.Events {

    interface Listener {
        fun onPauseRequested()
        fun onFightOver(d: Duel)
        fun onTrainingDone()
    }

    enum class Mode { TITLE, FIGHT, TRAINING, DEMO, PRACTICE }

    var mode = Mode.TITLE
        private set
    var duel: Duel = demoDuel()
        private set
    var paused = false
        set(v) {
            field = v
            if (v) releaseAll()
            kick()
        }
    /** True while the app is on screen (frames stop otherwise). */
    var running = false
        set(v) {
            field = v
            kick()
        }
    var audio: Sound? = null
    val painter = Painter()

    private val controls = Controls()
    private val gfx = CanvasGfx()
    private val d = resources.displayMetrics.density
    private var lastNs = 0L
    private var overSent = false
    private var trainingSent = false
    private var lastBuzz = 0L
    // How long frames are taking (a phone that can't keep up gets a lighter picture)
    private var frameAvg = 0f
    private var slowFor = 0f

    // Which finger is doing what: a button (0..4), the stick (STICK), or nothing (-1)
    private val role = IntArray(16) { -1 }
    private var stickPointer = -1
    /** The finger on one of the choice's buttons after falling (it counts when it lifts on the same button). */
    private var promptPointer = -1
    /** "Watch it done": the master playing the Wanderer (null otherwise), and its last press already shown. */
    private var master: Master? = null
    private var shownPress = -10f

    init {
        isFocusable = false
        contentDescription = "Steelwind"
        painter.showHud = false
        painter.camShift = TITLE_SHIFT
    }

    private fun demoDuel(): Duel {
        // Behind the title: the two of them facing each other on the pass, still
        val dd = Duel(this, 1)
        return dd
    }

    // ------------------------------------------------------------------ fights

    /** A fight against Ren, after the opening scene ([intro]) or straight in. */
    fun startFight(intro: Boolean) {
        duel = Duel(this, System.nanoTime())
        if (intro) duel.beginIntro() else duel.skipIntro()
        stopDemo()
        mode = Mode.FIGHT
        overSent = false
        painter.showHud = true
        painter.camShift = 0f
        paused = false
    }

    fun startTraining() {
        duel = Duel(this, System.nanoTime())
        stopDemo()
        duel.startLesson(0)
        mode = Mode.TRAINING
        trainingSent = false
        painter.showHud = true
        painter.camShift = 0f
        paused = false
    }

    /** "Watch it done": a master plays the whole fight, saying what it does and why, its presses shown on the buttons. */
    fun startDemo(intro: Boolean) {
        val dd = Duel(this, System.nanoTime())
        if (intro) dd.beginIntro() else dd.skipIntro()
        duel = dd
        master = Master(dd).also { painter.demo = it }
        shownPress = -10f
        mode = Mode.DEMO
        overSent = false
        painter.showHud = true
        painter.camShift = 0f
        paused = false
    }

    /** The practice room: Ren uses only technique [move] (Duel.M_*), over and over, and nothing she does hurts. */
    fun startPractice(move: Int) {
        val dd = Duel(this, System.nanoTime())
        dd.skipIntro()
        dd.startPractice(move)
        duel = dd
        stopDemo()
        mode = Mode.PRACTICE
        overSent = false
        painter.showHud = true
        painter.camShift = 0f
        paused = false
    }

    /** Which technique the practice room is on (-1 when not practising). */
    val practiceMove: Int
        get() = if (mode == Mode.PRACTICE) duel.practice else -1

    private fun stopDemo() {
        master = null
        painter.demo = null
        releaseAll()
    }

    /** Training: on to the next lesson (or done). */
    fun skipLesson() {
        if (mode != Mode.TRAINING) return
        val next = duel.lesson + 1
        if (next < Duel.LESSONS) duel.startLesson(next) else finishTraining()
    }

    fun toTitle() {
        stopDemo()
        duel = demoDuel()
        mode = Mode.TITLE
        painter.showHud = false
        painter.camShift = TITLE_SHIFT
        paused = false
    }

    private fun finishTraining() {
        if (trainingSent) return
        trainingSent = true
        post { listener.onTrainingDone() }
    }

    private fun kick() {
        lastNs = 0L
        invalidate()
    }

    // ------------------------------------------------------------------ sizes

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        controls.layout(w.toFloat(), h.toFloat(), d)
        if (Build.VERSION.SDK_INT >= 29) {
            // (On phones with swipe navigation, thumbs near the bottom edges never turn into "back")
            val band = (200 * d).toInt()
            val edge = (28 * d).toInt()
            systemGestureExclusionRects = listOf(Rect(0, h - band, edge, h), Rect(w - edge, h - band, w, h))
        }
    }

    // ------------------------------------------------------------------ every frame

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        var dt = if (lastNs == 0L) 0f else (now - lastNs) / 1e9f
        lastNs = now
        if (dt > 0.05f) dt = 0.05f
        if (dt < 0f) dt = 0f
        val live = !paused
        val dd = duel
        if (live && mode != Mode.TITLE) {
            val m = master
            if (mode == Mode.DEMO && m != null) {
                m.step()
                showHands(m, dd)
            } else {
                dd.moveX = controls.stickValue()
                dd.guardHeld = controls.down[Controls.GUARD]
            }
            dd.update(dt)
            if ((mode == Mode.FIGHT || mode == Mode.DEMO) && dd.over && !overSent) {
                overSent = true
                post { listener.onFightOver(dd) }
            }
            // (Falling: no fight controls stay held)
            if (dd.p.state == Duel.P_FALLING && (stickPointer >= 0 || controls.down.any { it })) releaseFight()
            if (mode == Mode.TRAINING && dd.lessonDoneT >= 0 && dd.time - dd.lessonDoneT > 1.8f) {
                if (dd.lesson + 1 < Duel.LESSONS) dd.startLesson(dd.lesson + 1) else finishTraining()
            }
        }
        if (live && dt > 0f && mode != Mode.TITLE && !painter.lowQuality) {
            frameAvg += (dt - frameAvg) * 0.05f
            slowFor = if (frameAvg > 0.024f) slowFor + dt else 0f
            if (slowFor > 3f) painter.lowQuality = true
        }
        gfx.canvas = c
        gfx.w = width
        gfx.h = height
        painter.draw(gfx, dd, controls, if (live) dt else 0f, d)
        gfx.canvas = null
        if (running && !paused) postInvalidateOnAnimation() else lastNs = 0L
    }

    /** The master's presses, shown on the buttons (and its walking on the stick). */
    private fun showHands(m: Master, dd: Duel) {
        if (m.pressedAt != shownPress) {
            shownPress = m.pressedAt
            if (m.pressed in 0 until Controls.COUNT) controls.pressT[m.pressed] = painter.clock()
        }
        for (i in 0 until Controls.COUNT) controls.down[i] = i == m.pressed && dd.time - m.pressedAt < 0.16f || i == Controls.GUARD && dd.guardHeld
        controls.stickOn = dd.moveX != 0f
        if (controls.stickOn) {
            controls.stickBaseX = controls.stickX
            controls.stickBaseY = controls.stickY
            controls.stickKnobX = controls.stickX + dd.moveX * controls.stickR * 0.8f
            controls.stickKnobY = controls.stickY
        }
    }

    // ------------------------------------------------------------------ thumbs

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (mode == Mode.TITLE || paused) {
            releaseAll()
            return mode != Mode.TITLE
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                val id = e.getPointerId(i)
                val x = e.getX(i)
                val y = e.getY(i)
                if (id !in role.indices) return true
                // The opening scene: a tap anywhere skips it (straight into the fight, the music jumping to the drop)
                if (duel.introT >= 0) {
                    if (duel.introT > 0.3f) {
                        duel.skipIntro()
                        audio?.restartFight(false)
                    }
                    return true
                }
                if (controls.onPause(x, y)) {
                    releaseAll()
                    listener.onPauseRequested()
                    return true
                }
                // (Watching: the master has the controls; only pause takes a touch)
                if (mode == Mode.DEMO) return true
                if (duel.p.state == Duel.P_FALLING) {
                    // The choice after falling: only its two buttons take a touch, and only once it's ready
                    val c = painter.promptHit(x, y)
                    if (c != 0 && promptPointer == -1) {
                        promptPointer = id
                        painter.promptPressed = c
                    }
                    return true
                }
                val b = controls.hit(x, y)
                if (b >= 0) {
                    role[id] = b
                    controls.down[b] = true
                    controls.pressT[b] = painter.clock()
                    press(b)
                } else if (stickPointer == -1 && controls.inStickZone(x, y)) {
                    role[id] = STICK
                    stickPointer = id
                    controls.stickOn = true
                    controls.stickBaseX = x
                    controls.stickBaseY = y
                    controls.stickKnobX = x
                    controls.stickKnobY = y
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (stickPointer >= 0) {
                    val i = e.findPointerIndex(stickPointer)
                    if (i >= 0) {
                        controls.stickKnobX = e.getX(i)
                        controls.stickKnobY = e.getY(i)
                    }
                }
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                val i = e.actionIndex
                val id = e.getPointerId(i)
                if (id == promptPointer) {
                    val chosen = painter.promptPressed
                    promptPointer = -1
                    painter.promptPressed = 0
                    if (chosen != 0 && painter.promptHit(e.getX(i), e.getY(i)) == chosen && duel.p.state == Duel.P_FALLING) {
                        if (chosen == 1) duel.chooseRevive() else duel.chooseGiveUp()
                    }
                } else release(id)
            }
            MotionEvent.ACTION_CANCEL -> releaseAll()
        }
        return true
    }

    private fun press(b: Int) {
        val dd = duel
        when (b) {
            Controls.ATTACK -> dd.pressAttack()
            Controls.GUARD -> dd.pressGuard()
            Controls.DODGE -> dd.pressDodge()
            Controls.JUMP -> dd.pressJump()
            Controls.HEAL -> dd.pressHeal()
        }
    }

    private fun release(id: Int) {
        if (id !in role.indices) return
        val r = role[id]
        role[id] = -1
        if (r == STICK) {
            stickPointer = -1
            controls.stickOn = false
        } else if (r >= 0) {
            // (Another finger may still be on the same button)
            controls.down[r] = role.any { it == r }
        }
    }

    private fun releaseAll() {
        releaseFight()
        promptPointer = -1
        painter.promptPressed = 0
    }

    private fun releaseFight() {
        for (i in role.indices) role[i] = -1
        for (i in controls.down.indices) controls.down[i] = false
        stickPointer = -1
        controls.stickOn = false
    }

    // ------------------------------------------------------------------ sound and vibration from the fight

    override fun sound(id: Int, volume: Float, pitch: Float) {
        if (mode == Mode.TITLE) return
        audio?.play(id, volume, pitch)
    }

    override fun haptic(kind: Int) {
        if (mode == Mode.TITLE || mode == Mode.DEMO) return
        val now = SystemClock.uptimeMillis()
        if (kind == Duel.H_TICK && now - lastBuzz < 80) return
        lastBuzz = now
        val k = Haptics.Kind.values().getOrNull(kind) ?: return
        Haptics.play(context, k)
    }

    private companion object {
        const val STICK = 100
        /** Behind the title screen, the view sits a little to the right so the fighters are clear of the buttons. */
        const val TITLE_SHIFT = 0.12f
    }
}
