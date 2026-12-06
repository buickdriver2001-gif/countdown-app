package com.wildmark.app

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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Touch controls and the hunter's bars, the quest clock, damage numbers and messages, drawn over the 3D view. */
@SuppressLint("ViewConstructor")
class HudView(context: Context, private val game: Hunt, private val renderer: GameRenderer) : View(context) {

    private val d = resources.displayMetrics.density

    init {
        // (named, so a test can find where the controls sit on the screen)
        contentDescription = "Hunt controls"
    }

    private class Btn(val action: Int) { var x = 0f; var y = 0f; var r = 0f; var pressedUntil = 0L }

    private val A_ATTACK = 0; private val A_SPIRIT = 1; private val A_ROLL = 2; private val A_COUNTER = 3; private val A_POTION = 4
    private val A_LOCK = 5; private val A_PAUSE = 6; private val A_GRAPPLE = 7
    private val buttons = List(ControlLayout.COUNT) { Btn(it) }
    /**
     * Each button's usual place at full size: how far in from the right edge and up from the bottom of the screen,
     * and its radius (dp). The player's own sizes and places (Settings > Controls) are in [layout].
     */
    private val BASE = arrayOf(
        floatArrayOf(92f, 90f, 50f), floatArrayOf(210f, 66f, 38f), floatArrayOf(86f, 206f, 36f), floatArrayOf(192f, 172f, 34f),
        floatArrayOf(300f, 112f, 30f), floatArrayOf(172f, 262f, 26f), floatArrayOf(32f, 0f, 20f), floatArrayOf(292f, 208f, 30f))

    /** How big the buttons are and where they sit (set by the activity from what was saved). */
    var layout = ControlLayout()
        set(v) { field = v; relayout() }
    /** Arranging the buttons (Settings > Controls): drag them, size them, then Done. */
    var editing = false
        private set
    var onEditDone: () -> Unit = {}
    private var selected = -1
    private var dragId = -1; private var dragBtn = -1; private var dragDX = 0f; private var dragDY = 0f
    private var slideId = -1; private var slideWhich = 0
    /** Which finger is holding each button down (-1: none), for buttons that do something while held. */
    private val heldBy = IntArray(ControlLayout.COUNT) { -1 }
    private val panelRect = RectF(); private val doneRect = RectF(); private val resetRect = RectF()
    private val track1 = RectF(); private val track2 = RectF()
    /** The move stick's size (it grows and shrinks a little with the buttons). */
    private val stickR: Float get() = 58 * d * (0.6f + 0.5f * layout.scale)

    private var joyId = -1
    private var joyCX = 0f; private var joyCY = 0f; private var joyX = 0f; private var joyY = 0f
    private var camId = -1
    private var camLastX = 0f
    /** LOCK is held down by this finger since this time: a tap moves to the next part, holding it releases the lock. */
    private var lockId = -1
    private var lockDownAt = 0L
    private val HOLD_MS = 450L

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val serif = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD) }
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val rect = RectF()
    private val path = Path()
    private val s = HudState()
    private var ghostHp = Hunter.MAX_HP
    private var lastFrame = 0L
    private var finishRect = RectF()
    private var shownResult = 0

    /** Set by the activity. */
    var onPause: () -> Unit = {}
    var onFinish: () -> Unit = {}
    var onFailed: () -> Unit = {}
    var onMusic: (Int) -> Unit = {}
    /** The TENT button, by the tent in camp during a hunt. */
    var onTent: () -> Unit = {}
    private val tentRect = RectF()
    /** Tapping the minimap opens the full map. */
    var onMap: () -> Unit = {}
    /** The minimap: where it sits and how big (worked out with the buttons, clear of all of them). */
    private var mmX = 0f; private var mmY = 0f; private var mmR = 0f
    private val mmView = MapArt.View2()
    private var pulse = 0f
    private val mmMatrix = android.graphics.Matrix()
    /**
     * The minimap's land, drawn into a small picture of its own and redrawn only when you've moved or turned (so the
     * screen doesn't redo it every frame), then shown through a round window.
     */
    private var mmBmp: android.graphics.Bitmap? = null
    private var mmCanvas: Canvas? = null
    private val mmPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mmShow = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var mmAtX = 1e9f; private var mmAtZ = 1e9f; private var mmAtYaw = 1e9f
    private var music = -2
    @Volatile var active = false
    /** The 3D frame last drawn over, and whether that draw put anything on screen. */
    private var drawnFrame = -1L
    private var drewSomething = true
    @Volatile private var touched = false
    /**
     * Redraws only when there's something new to show: a new 3D frame (while the hunt is on screen) or a touch.
     * Drawing the same picture again at every refresh would only cost battery, and on a slow phone it competes with
     * the 3D view for the graphics chip.
     */
    private val tick = object : Runnable {
        override fun run() {
            if (windowVisibility != View.VISIBLE) return // (out of sight: starts again when it's back)
            val m = renderer.hud.mode
            val fresh = renderer.frameNo != drawnFrame && (drewSomething || (active && (m == Hunt.MODE_HUNT || m == Hunt.MODE_TRAIN)))
            if (fresh || touched) { touched = false; invalidate() } else postOnAnimation(this)
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == View.VISIBLE) { removeCallbacks(tick); postOnAnimation(tick) }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val bx = w.toFloat()
        // The minimap: top right, beside the pause button and above the other buttons
        mmR = 38 * d; mmX = bx - 102 * d; mmY = 50 * d
        val px = (mmR * 2).toInt().coerceAtLeast(8)
        if (mmBmp?.width != px) {
            mmBmp?.recycle()
            mmBmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888).also {
                mmCanvas = Canvas(it)
                mmShow.shader = android.graphics.BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            mmAtX = 1e9f
        }
        relayout()
        shaders.clear()
    }

    /** Puts every button where [layout] says (its usual place, scaled, unless it's been moved), then clears overlaps. */
    private fun relayout() {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val l = layout
        for (b in buttons) {
            val i = b.action
            // Pause alone in the top corner, clear of everything else (the quest clock sits by the health bar)
            if (i == A_PAUSE) { b.x = w - 32 * d; b.y = 30 * d; b.r = 20 * d; continue }
            val base = BASE[i]
            b.r = base[2] * d * l.scale * l.size[i]
            if (l.moved(i)) { b.x = l.fx[i] * w; b.y = l.fy[i] * h }
            else { b.x = w - base[0] * d * l.scale; b.y = h - base[1] * d * l.scale }
        }
        resolve(-1)
        placePanel()
    }

    /**
     * Keeps the buttons on screen, off the minimap and the pause button, and apart from each other. With [yields] set,
     * only that button moves (the one just put down); otherwise they all make room for each other.
     */
    private fun resolve(yields: Int) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val pause = buttons[A_PAUSE]
        val m = 4 * d
        fun away(b: Btn, cx: Float, cy: Float, r: Float) {
            val dx = b.x - cx; val dy = b.y - cy
            val dd = sqrt(dx * dx + dy * dy); val need = r + b.r + m
            if (dd >= need) return
            val ux = if (dd > 0.01f) dx / dd else 0f; val uy = if (dd > 0.01f) dy / dd else 1f
            b.x = cx + ux * need; b.y = cy + uy * need
        }
        fun clamp(b: Btn) {
            b.x = b.x.coerceIn(b.r + m, max(b.r + m, w - b.r - m)); b.y = b.y.coerceIn(b.r + m, max(b.r + m, h - b.r - m))
        }
        repeat(12) {
            for (b in buttons) {
                if (b.action == A_PAUSE || (yields >= 0 && b.action != yields)) continue
                away(b, mmX, mmY, mmR); away(b, pause.x, pause.y, pause.r); clamp(b)
            }
            for (i in buttons.indices) for (j in i + 1 until buttons.size) {
                val a = buttons[i]; val b = buttons[j]
                if (a.action == A_PAUSE || b.action == A_PAUSE) continue
                val aMoves = yields < 0 || yields == a.action; val bMoves = yields < 0 || yields == b.action
                if (!aMoves && !bMoves) continue
                val dx = b.x - a.x; val dy = b.y - a.y
                val dd = sqrt(dx * dx + dy * dy); val need = a.r + b.r + m
                if (dd >= need) continue
                val ux = if (dd > 0.01f) dx / dd else 1f; val uy = if (dd > 0.01f) dy / dd else 0f
                val push = need - dd
                val ka = if (aMoves && bMoves) 0.5f else if (aMoves) 1f else 0f
                a.x -= ux * push * ka; a.y -= uy * push * ka
                b.x += ux * push * (1f - ka); b.y += uy * push * (1f - ka)
            }
        }
        for (b in buttons) if (b.action != A_PAUSE) clamp(b)
    }

    /** The arranging panel: top left (where the health bar goes; the buttons start on the right). */
    private fun placePanel() {
        val l = 14 * d; val t = 10 * d
        val pw = min(340 * d, width - 28 * d)
        panelRect.set(l, t, l + pw, t + 112 * d)
        doneRect.set(panelRect.right - 78 * d, t + 8 * d, panelRect.right - 10 * d, t + 38 * d)
        resetRect.set(doneRect.left - 78 * d, t + 8 * d, doneRect.left - 8 * d, t + 38 * d)
        track1.set(l + 108 * d, t + 66 * d, panelRect.right - 56 * d, t + 70 * d)
        track2.set(l + 108 * d, t + 92 * d, panelRect.right - 56 * d, t + 96 * d)
    }

    /** Starts arranging the buttons (from Settings): the hunt isn't running underneath. */
    fun startEditing() {
        releaseAll()
        editing = true; selected = -1; dragId = -1; slideId = -1
        relayout()
        removeCallbacks(tick); postOnAnimation(tick)
        invalidate()
    }

    /** Back pressed while arranging: the same as Done. */
    fun stopEditing() { if (editing) finishEditing() }

    private fun finishEditing() {
        editing = false; dragId = -1; slideId = -1; selected = -1
        relayout()
        invalidate()
        onEditDone()
    }

    private fun editTouch(e: MotionEvent): Boolean {
        touched = true
        val idx = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = e.getX(idx); val y = e.getY(idx); val id = e.getPointerId(idx)
                fun near(r: RectF, pad: Float) = x >= r.left - pad && x <= r.right + pad && y >= r.top - pad && y <= r.bottom + pad
                when {
                    dragId < 0 && slideId < 0 && near(doneRect, 6 * d) -> { finishEditing(); return true }
                    dragId < 0 && slideId < 0 && near(resetRect, 6 * d) -> { layout.reset(); selected = -1; relayout(); return true }
                    slideId < 0 && dragId < 0 && near(track1, 14 * d) -> { slideId = id; slideWhich = 0; slide(x) }
                    slideId < 0 && dragId < 0 && selected >= 0 && near(track2, 14 * d) -> { slideId = id; slideWhich = 1; slide(x) }
                    dragId < 0 && slideId < 0 -> {
                        val b = buttons.filter { it.action != A_PAUSE && (x - it.x) * (x - it.x) + (y - it.y) * (y - it.y) < (it.r + 8 * d) * (it.r + 8 * d) }
                            .minByOrNull { sqrt((x - it.x) * (x - it.x) + (y - it.y) * (y - it.y)) - it.r }
                        if (b != null) { dragId = id; dragBtn = b.action; dragDX = x - b.x; dragDY = y - b.y; selected = b.action }
                        else if (!panelRect.contains(x, y)) selected = -1
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i); val x = e.getX(i); val y = e.getY(i)
                    if (id == dragId && dragBtn >= 0) {
                        val b = buttons[dragBtn]
                        b.x = (x - dragDX).coerceIn(b.r, max(b.r, width - b.r)); b.y = (y - dragDY).coerceIn(b.r, max(b.r, height - b.r))
                    } else if (id == slideId) slide(x)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                val id = e.getPointerId(idx)
                val cancel = e.actionMasked == MotionEvent.ACTION_CANCEL
                if ((id == dragId || cancel) && dragId >= 0 && dragBtn >= 0) {
                    // Put down where the finger left it (some phones send few moves), out of the way of anything it
                    // landed on, and remembered as a share of the screen
                    if (!cancel) {
                        val bb = buttons[dragBtn]
                        bb.x = (e.getX(idx) - dragDX).coerceIn(bb.r, max(bb.r, width - bb.r)); bb.y = (e.getY(idx) - dragDY).coerceIn(bb.r, max(bb.r, height - bb.r))
                    }
                    resolve(dragBtn)
                    val b = buttons[dragBtn]
                    layout.fx[dragBtn] = (b.x / width).coerceIn(0f, 1f); layout.fy[dragBtn] = (b.y / height).coerceIn(0f, 1f)
                    dragId = -1
                }
                if (id == slideId || cancel) slideId = -1
            }
        }
        return true
    }

    /** A slider moved: all the buttons' size, or the picked button's own. */
    private fun slide(x: Float) {
        val tr = if (slideWhich == 0) track1 else track2
        val k = ((x - tr.left) / tr.width().coerceAtLeast(1f)).coerceIn(0f, 1f)
        fun snap(v: Float) = Math.round(v * 20f) / 20f
        if (slideWhich == 0) layout.scale = snap(ControlLayout.MIN_SCALE + k * (ControlLayout.MAX_SCALE - ControlLayout.MIN_SCALE)).coerceIn(ControlLayout.MIN_SCALE, ControlLayout.MAX_SCALE)
        else if (selected in 0 until ControlLayout.COUNT) layout.size[selected] = snap(ControlLayout.MIN_SIZE + k * (ControlLayout.MAX_SIZE - ControlLayout.MIN_SIZE)).coerceIn(ControlLayout.MIN_SIZE, ControlLayout.MAX_SIZE)
        relayout()
    }

    // ------------------------------------------------------------------ touch

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (editing) return editTouch(e)
        if (!active) return false
        touched = true
        val train = s.mode == Hunt.MODE_TRAIN
        val idx = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = e.getX(idx); val y = e.getY(idx); val id = e.getPointerId(idx)
                if (s.result == Hunt.RESULT_WON && finishRect.contains(x, y)) { onFinish(); return true }
                if (s.nearTent && tentRect.contains(x, y)) { releaseAll(); onTent(); return true }
                // (the nearest button within reach of the finger: they sit close together)
                val b = buttons.filter { shows(it) && (x - it.x) * (x - it.x) + (y - it.y) * (y - it.y) < (it.r + 10 * d) * (it.r + 10 * d) }
                    .minByOrNull { sqrt((x - it.x) * (x - it.x) + (y - it.y) * (y - it.y)) - it.r }
                if (b != null && b.action == A_LOCK) { b.pressedUntil = System.currentTimeMillis() + 140; lockId = id; lockDownAt = System.currentTimeMillis(); return true }
                if (b != null) { press(b); heldBy[b.action] = id; setHeld(b.action, true); return true }
                if (!train && (x - mmX) * (x - mmX) + (y - mmY) * (y - mmY) < (mmR + 6 * d) * (mmR + 6 * d)) { releaseAll(); onMap(); return true }
                if (x < width * 0.45f && joyId < 0) {
                    joyId = id; joyCX = x; joyCY = y; joyX = x; joyY = y
                } else if (camId < 0) { camId = id; camLastX = x }
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i); val x = e.getX(i); val y = e.getY(i)
                    if (id == joyId) {
                        var dx = x - joyCX; var dy = y - joyCY
                        val r = stickR
                        val l = sqrt(dx * dx + dy * dy)
                        if (l > r * 1.4f) { joyCX = x - dx / l * r * 1.4f; joyCY = y - dy / l * r * 1.4f; dx = x - joyCX; dy = y - joyCY }
                        joyX = x; joyY = y
                        game.input.moveX = (dx / r).coerceIn(-1f, 1f); game.input.moveY = (-dy / r).coerceIn(-1f, 1f)
                    } else if (id == camId) {
                        game.input.addDrag(-(x - camLastX) / d * 0.009f)
                        camLastX = x
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                val id = e.getPointerId(idx)
                if (id == lockId) {
                    if (e.actionMasked != MotionEvent.ACTION_CANCEL) {
                        if (System.currentTimeMillis() - lockDownAt >= HOLD_MS) game.input.unlock.incrementAndGet() else game.input.lock.incrementAndGet()
                    }
                    lockId = -1
                }
                if (e.actionMasked == MotionEvent.ACTION_CANCEL || id == joyId) { if (id == joyId || e.actionMasked == MotionEvent.ACTION_CANCEL) { joyId = -1; game.input.moveX = 0f; game.input.moveY = 0f } }
                if (id == camId || e.actionMasked == MotionEvent.ACTION_CANCEL) camId = -1
                for (a in heldBy.indices) if (heldBy[a] >= 0 && (heldBy[a] == id || e.actionMasked == MotionEvent.ACTION_CANCEL)) { heldBy[a] = -1; setHeld(a, false) }
            }
        }
        return true
    }

    fun releaseAll() {
        joyId = -1; camId = -1; lockId = -1; game.input.moveX = 0f; game.input.moveY = 0f
        for (a in heldBy.indices) { heldBy[a] = -1; setHeld(a, false) }
    }

    /** Tells the hunt a button is held down (or let go). */
    private fun setHeld(action: Int, on: Boolean) {
        val inp = game.input
        when (action) {
            A_ATTACK -> inp.attackHeld = on
            A_SPIRIT -> inp.specialHeld = on
            A_COUNTER -> inp.guardHeld = on
        }
    }

    private fun press(b: Btn) {
        b.pressedUntil = System.currentTimeMillis() + 140
        val inp = game.input
        when (b.action) {
            A_ATTACK -> inp.attack.incrementAndGet()
            A_SPIRIT -> inp.spirit.incrementAndGet()
            A_ROLL -> inp.roll.incrementAndGet()
            A_COUNTER -> inp.counter.incrementAndGet()
            A_POTION -> inp.item.incrementAndGet()
            A_LOCK -> inp.lock.incrementAndGet()
            A_GRAPPLE -> inp.grapple.incrementAndGet()
            A_PAUSE -> { releaseAll(); onPause() }
        }
    }

    /** Whether a button is on screen now (LOCK has nothing to lock onto in the training yard). */
    private fun shows(b: Btn): Boolean = editing || !(s.mode == Hunt.MODE_TRAIN && b.action == A_LOCK)

    // ------------------------------------------------------------------ drawing

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1e9f).coerceAtMost(0.1f)
        lastFrame = now
        val h = renderer.hud
        drawnFrame = renderer.frameNo
        synchronized(h) { copy(h) }
        // Which music fits: the hunt's theme once Vorrun has seen you, calm otherwise
        val want = if (s.mode == Hunt.MODE_HUNT && s.noticed && s.result == Hunt.RESULT_NONE) 1 else 0
        if (want != music) { music = want; onMusic(want) }
        if (s.result != shownResult) {
            if (s.result == Hunt.RESULT_FAILED && s.resultT > 3.2f) { shownResult = s.result; onFailed() }
            if (s.result == Hunt.RESULT_WON) shownResult = s.result
        }
        if (editing) {
            drewSomething = false
            drawEditor(c)
        } else {
            drewSomething = active && (s.mode == Hunt.MODE_HUNT || s.mode == Hunt.MODE_TRAIN)
            if (drewSomething) drawHunt(c, dt)
        }
        removeCallbacks(tick)
        postOnAnimation(tick)
    }

    private fun copy(h: HudState) {
        s.mode = h.mode; s.result = h.result; s.resultT = h.resultT; s.hp = h.hp; s.red = h.red; s.stamina = h.stamina; s.spirit = h.spirit
        s.level = h.level; s.potions = h.potions; s.shocked = h.shocked; s.faints = h.faints; s.questT = h.questT; s.introCard = h.introCard
        s.carve = h.carve; s.enraged = h.enraged; s.tired = h.tired; s.limping = h.limping; s.sleeping = h.sleeping; s.dead = h.dead
        s.lockX = h.lockX; s.lockY = h.lockY; s.lockVisible = h.lockVisible; s.locked = h.locked; s.hurtFlash = h.hurtFlash
        s.lockPart = h.lockPart; s.lockWeak = h.lockWeak; s.lockSince = h.lockSince; s.atkHint = h.atkHint; s.spHint = h.spHint; s.dodgeFlash = h.dodgeFlash
        s.counterFlash = h.counterFlash; s.flash = h.flash; s.drawn = h.drawn; s.state = h.state; s.noticed = h.noticed
        s.numN = h.numN
        for (i in 0 until h.numN) { s.numX[i] = h.numX[i]; s.numY[i] = h.numY[i]; s.numV[i] = h.numV[i]; s.numWeak[i] = h.numWeak[i]; s.numT[i] = h.numT[i] }
        s.noteN = h.noteN
        for (i in 0 until h.noteN) { s.notes[i] = h.notes[i]; s.noteColor[i] = h.noteColor[i]; s.noteT[i] = h.noteT[i] }
        s.rewards = h.rewards
        s.maxHp = h.maxHp; s.maxStamina = h.maxStamina; s.monName = h.monName; s.monTitle = h.monTitle; s.monColor = h.monColor
        s.lockName = h.lockName; s.burn = h.burn; s.frost = h.frost; s.poison = h.poison; s.nearTent = h.nearTent
        s.hunterX = h.hunterX; s.hunterZ = h.hunterZ; s.hunterYaw = h.hunterYaw; s.camYaw = h.camYaw; s.area = h.area; s.beastN = h.beastN
        for (i in 0 until h.beastN) {
            s.beastX[i] = h.beastX[i]; s.beastZ[i] = h.beastZ[i]; s.beastYaw[i] = h.beastYaw[i]; s.beastKind[i] = h.beastKind[i]
            s.beastTarget[i] = h.beastTarget[i]; s.beastDoing[i] = h.beastDoing[i]; s.beastName[i] = h.beastName[i]
        }
        s.buffN = h.buffN
        for (i in 0 until h.buffN) { s.buffKind[i] = h.buffKind[i]; s.buffFrac[i] = h.buffFrac[i] }
        s.grapples = h.grapples
        s.carveLeft = h.carveLeft; s.carveT = h.carveT
        s.carveMark = h.carveMark; s.carveMX = h.carveMX; s.carveMY = h.carveMY; s.carveDist = h.carveDist
        s.weaponType = h.weaponType; s.atkName = h.atkName; s.spName = h.spName; s.thirdName = h.thirdName
        s.gaugeName = h.gaugeName; s.gauge = h.gauge; s.gaugeColor = h.gaugeColor
        s.pips = h.pips; s.pipMax = h.pipMax; s.pipColor = h.pipColor; s.tag = h.tag; s.tagColor = h.tagColor
        s.hornN = h.hornN; for (i in 0 until 3) s.hornNotes[i] = h.hornNotes[i]
    }

    private fun drawHunt(c: Canvas, dt: Float) {
        val w = width.toFloat(); val hh = height.toFloat()
        // (the training yard: the bars, the buttons and the damage numbers; nothing of the hunt itself)
        val train = s.mode == Hunt.MODE_TRAIN
        // Flashes: red at the edges when hurt, blue-white for a counter, white for a break
        if (s.hurtFlash > 0.02f) {
            fill.shader = RadialGradient(w / 2, hh / 2, w * 0.7f, intArrayOf(0x00000000, Color.argb((150 * s.hurtFlash).toInt(), 180, 10, 10)), floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, hh, fill); fill.shader = null
        }
        if (s.counterFlash > 0.02f) { fill.color = Color.argb((90 * s.counterFlash).toInt(), 200, 230, 255); c.drawRect(0f, 0f, w, hh, fill) }
        if (s.dodgeFlash > 0.02f) {
            // A perfect dodge: a cold shimmer at the edges of the screen
            fill.shader = RadialGradient(w / 2, hh / 2, w * 0.7f, intArrayOf(0x00000000, Color.argb((120 * s.dodgeFlash).toInt(), 150, 210, 255)), floatArrayOf(0.6f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, hh, fill); fill.shader = null
        }
        if (s.flash > 0.02f) { fill.color = Color.argb((110 * s.flash).toInt(), 255, 244, 220); c.drawRect(0f, 0f, w, hh, fill) }

        // Damage numbers
        for (i in 0 until s.numN) {
            val a = (1f - s.numT[i] / 1.1f).coerceIn(0f, 1f)
            val size = (if (s.numWeak[i]) 21f else 17f) * d * (1f + 0.25f * (1f - min(1f, s.numT[i] / 0.15f)))
            text.textSize = size
            text.color = Color.argb((200 * a).toInt(), 0, 0, 0)
            c.drawText(s.numV[i].toString(), s.numX[i] + 1.5f * d, s.numY[i] + 1.5f * d, text)
            text.color = if (s.numWeak[i]) Color.argb((255 * a).toInt(), 255, 170, 60) else Color.argb((255 * a).toInt(), 255, 250, 240)
            c.drawText(s.numV[i].toString(), s.numX[i], s.numY[i], text)
        }
        // Lock-on mark on the part: orange on a weak point, gold elsewhere; the part's name for a moment after it changes
        if (s.locked && s.lockVisible && !s.dead) {
            val col = if (s.lockWeak) 0xEEFF8A3A.toInt() else 0xDDFFD27A.toInt()
            stroke.color = col; stroke.strokeWidth = 2.5f * d
            val pulse = if (s.lockSince < 0.3f) 1f + (0.3f - s.lockSince) * 2f else 1f
            val r = 16 * d * pulse
            for (k in 0 until 4) {
                val a = k * 1.5708f + 0.785f
                c.drawLine(s.lockX + cos(a) * r, s.lockY + sin(a) * r, s.lockX + cos(a) * r * 0.55f, s.lockY + sin(a) * r * 0.55f, stroke)
            }
            fill.color = col; c.drawCircle(s.lockX, s.lockY, 3 * d, fill)
            if (s.lockSince < 1.4f && s.lockPart >= 0) {
                val a = (min(1f, (1.4f - s.lockSince) / 0.4f) * 255).toInt()
                text.textSize = 11f * d
                text.color = (col and 0x00FFFFFF) or (a shl 24)
                val name = s.lockName + if (s.lockWeak) "  (WEAK POINT)" else ""
                c.drawText(name, s.lockX, s.lockY + r + 14 * d, text)
            }
        }
        bars(c)
        buffIcons(c)
        notes(c)
        if (!train) carving(c)
        controls(c)
        if (train) return
        clock(c)
        intro(c)
        minimap(c, dt)
        tentButton(c)
        if (s.state == HState.FAINT) { fill.color = Color.argb(140, 10, 0, 0); c.drawRect(0f, 0f, w, hh, fill); banner(c, "FAINTED", 0xFFFF8A6A.toInt(), "Carried back to camp...") }
        if (s.result == Hunt.RESULT_WON) won(c)
        if (s.result == Hunt.RESULT_FAILED) {
            fill.color = Color.argb((min(1f, s.resultT / 1.5f) * 150).toInt(), 0, 0, 0); c.drawRect(0f, 0f, w, hh, fill)
            banner(c, "QUEST FAILED", 0xFFE08A6A.toInt(), "")
        }
    }

    private val shaders = HashMap<String, Shader>()

    /** What each long sword cut is called on the buttons (by its number in Hunter). */
    private val CUT_NAME = arrayOf("DRAW SLASH", "OVERHEAD", "THRUST", "RISING SLASH", "SPIRIT I", "SPIRIT II", "SPIRIT III",
        "ROUNDSLASH", "SLASH", "COUNTER", "FADE SLASH", "SPIRIT THRUST", "HELM BREAKER")
    private val LOCK_LABEL = arrayOf("HEAD", "NECK", "BODY", "WING", "WING", "LEGS", "TAIL")

    private fun gradient(key: String, x0: Float, x1: Float, a: Int, b: Int): Shader =
        shaders.getOrPut(key) { LinearGradient(x0, 0f, x1, 0f, a, b, Shader.TileMode.CLAMP) }

    /** Health (with the red part that comes back if you avoid being hit), stamina, and the spirit gauge. */
    private fun bars(c: Canvas) {
        val x = 18 * d; val y = 16 * d; val bw = 250 * d
        ghostHp += (s.hp - ghostHp) * 0.06f
        if (s.hp > ghostHp) ghostHp = s.hp
        // Health (the bar is longer with more health: upgrades at the tent, a hearty meal)
        val hw = bw * (s.maxHp / Hunter.MAX_HP).coerceIn(1f, 1.4f)
        frame(c, x, y, hw, 12 * d)
        fill.color = 0xCC7A1A1A.toInt()
        c.drawRect(x, y, x + hw * (s.red / s.maxHp).coerceIn(0f, 1f), y + 12 * d, fill)
        fill.color = 0xCCFFE6C0.toInt()
        c.drawRect(x, y, x + hw * (ghostHp / s.maxHp).coerceIn(0f, 1f), y + 12 * d, fill)
        fill.shader = gradient("hp", x, x + bw, 0xFF3FA84A.toInt(), 0xFF8AD86A.toInt())
        c.drawRect(x, y, x + hw * (s.hp / s.maxHp).coerceIn(0f, 1f), y + 12 * d, fill); fill.shader = null
        // Stamina
        val y2 = y + 17 * d
        // (a meal that raises stamina makes the bar longer)
        val sw = bw * 0.85f * (s.maxStamina / Hunter.MAX_STAMINA).coerceIn(1f, 1.2f)
        frame(c, x, y2, sw, 7 * d)
        fill.shader = gradient("st", x, x + bw, 0xFFE0B03A.toInt(), 0xFFF8E07A.toInt())
        c.drawRect(x, y2, x + sw * (s.stamina / s.maxStamina).coerceIn(0f, 1f), y2 + 7 * d, fill); fill.shader = null
        // Ailments: a small tag beside the health bar while each lasts
        var ax = x + hw + 10 * d
        for ((left, label, colr) in arrayOf(Triple(s.burn, "BURNING", 0xFFFF8A3A.toInt()), Triple(s.frost, "FROZEN", 0xFF9FDCFF.toInt()), Triple(s.poison, "POISONED", 0xFFC08AF0.toInt()))) {
            if (left <= 0f) continue
            text.textSize = 9f * d; text.textAlign = Paint.Align.LEFT
            val tw = text.measureText(label) + 10 * d
            fill.color = 0x99000000.toInt(); c.drawRoundRect(ax, y - 1 * d, ax + tw, y + 13 * d, 4 * d, 4 * d, fill)
            text.color = colr; c.drawText(label, ax + 5 * d, y + 9.5f * d, text)
            ax += tw + 5 * d
        }
        val y3 = y2 + 12 * d
        if (s.weaponType != Gear.LONG_SWORD) { kitGauge(c, x, y3, bw); return }
        // Spirit gauge: the blade's colour shows its level
        frame(c, x, y3, bw * 0.7f, 7 * d)
        val col = when (s.level) { 3 -> 0xFFFF4A3A.toInt(); 2 -> 0xFFFFD24A.toInt(); 1 -> 0xFFF4F4F4.toInt(); else -> 0xFFB8D8F0.toInt() }
        fill.color = col
        c.drawRect(x, y3, x + bw * 0.7f * (s.spirit / 100f).coerceIn(0f, 1f), y3 + 7 * d, fill)
        if (s.spirit >= 99.9f) { fill.color = 0x55FFFFFF; c.drawRect(x, y3, x + bw * 0.7f, y3 + 7 * d, fill) }
        for (k in 0 until 3) {
            fill.color = if (k < s.level) col else 0x55FFFFFF
            c.drawCircle(x + bw * 0.7f + 10 * d + k * 11 * d, y3 + 3.5f * d, 3.5f * d, fill)
        }
        text.textSize = 9f * d; text.color = 0xCCFFFFFF.toInt(); text.textAlign = Paint.Align.LEFT
        c.drawText("SPIRIT", x + bw * 0.7f + 46 * d, y3 + 7 * d, text)
        text.textAlign = Paint.Align.CENTER
    }

    /**
     * The weapon's own gauge where the long sword's spirit gauge goes: a bar (the switch gauge, energy, siege fire),
     * pips (shells, phials, ammunition, songs, extracts, charge), its name, a tag (FURY, AMPED...), the horn's notes.
     */
    private fun kitGauge(c: Canvas, x: Float, y3: Float, bw: Float) {
        var cx = x
        text.textAlign = Paint.Align.LEFT
        if (s.gauge >= 0f) {
            frame(c, x, y3, bw * 0.5f, 7 * d)
            fill.color = s.gaugeColor; c.drawRect(x, y3, x + bw * 0.5f * s.gauge.coerceIn(0f, 1f), y3 + 7 * d, fill)
            cx = x + bw * 0.5f + 8 * d
        }
        if (s.pipMax > 0) {
            for (k in 0 until s.pipMax) {
                fill.color = if (k < s.pips) s.pipColor else 0x44FFFFFF
                c.drawCircle(cx + 4 * d + k * 11 * d, y3 + 3.5f * d, 3.8f * d, fill)
            }
            cx += s.pipMax * 11 * d + 6 * d
        }
        if (s.hornN > 0) {
            // The last notes played, each its own colour
            for (k in 0 until s.hornN) {
                fill.color = when (s.hornNotes[k]) { 1 -> 0xFFFF7A6A.toInt(); 2 -> 0xFF7AC8FF.toInt(); else -> 0xFFFFE07A.toInt() }
                c.drawCircle(cx + 5 * d + k * 13 * d, y3 + 3.5f * d, 4.5f * d, fill)
            }
            cx += s.hornN * 13 * d + 6 * d
        }
        if (s.gaugeName.isNotEmpty()) {
            text.textSize = 9f * d; text.color = 0xCCFFFFFF.toInt()
            c.drawText(s.gaugeName, cx, y3 + 7 * d, text)
            cx += text.measureText(s.gaugeName) + 8 * d
        }
        if (s.tag.isNotEmpty()) {
            text.textSize = 10f * d; text.color = s.tagColor
            c.drawText(s.tag, cx, y3 + 7.5f * d, text)
        }
        text.textAlign = Paint.Align.CENTER
    }

    private fun frame(c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        fill.color = 0x99000000.toInt()
        rect.set(x - 2 * d, y - 2 * d, x + w + 2 * d, y + h + 2 * d); c.drawRoundRect(rect, 3 * d, 3 * d, fill)
        stroke.color = 0x88C8A870.toInt(); stroke.strokeWidth = 1f * d
        c.drawRoundRect(rect, 3 * d, 3 * d, stroke)
    }

    /** How long the hunt has gone on, how many faints are left, and how the monster you face is doing. */
    private fun clock(c: Canvas) {
        val w = width.toFloat()
        // How long the hunt has gone on: the ring fills over each ten minutes
        val mm = (s.questT / 60).toInt(); val ss = (s.questT % 60).toInt()
        val cx = 40 * d; val cy = 80 * d
        fill.color = 0x99000000.toInt(); c.drawCircle(cx, cy + 4 * d, 22 * d, fill)
        stroke.color = 0xAAC8A870.toInt(); stroke.strokeWidth = 2f * d; c.drawCircle(cx, cy + 4 * d, 22 * d, stroke)
        stroke.color = 0xFFF2D28A.toInt(); stroke.strokeWidth = 3f * d
        rect.set(cx - 18 * d, cy + 4 * d - 18 * d, cx + 18 * d, cy + 4 * d + 18 * d)
        c.drawArc(rect, -90f, 360f * ((s.questT % 600f) / 600f), false, stroke)
        text.textSize = 11f * d; text.color = Color.WHITE
        c.drawText(String.format("%d:%02d", mm, ss), cx, cy + 8 * d, text)
        // Faints left, to the clock's right; under them how Vorrun is doing
        for (k in 0 until Hunt.MAX_FAINTS) {
            fill.color = if (k < s.faints) 0xFFD84A3A.toInt() else 0x66FFFFFF
            c.drawCircle(cx + 34 * d + k * 13 * d, cy - 2 * d, 4 * d, fill)
        }
        val tag = when { s.dead -> null; s.sleeping -> "ASLEEP" to 0xFFB8D8FF.toInt(); s.limping -> "LIMPING" to 0xFFE8C88A.toInt()
            s.enraged -> "ENRAGED" to 0xFFFF6A3A.toInt(); s.tired -> "TIRED" to 0xFFB8D8FF.toInt(); else -> null }
        if (tag != null && s.noticed) {
            text.textSize = 11f * d; text.color = tag.second; text.textAlign = Paint.Align.LEFT
            c.drawText(tag.first, cx + 30 * d, cy + 16 * d, text)
            text.textAlign = Paint.Align.CENTER
        }
    }

    private fun notes(c: Canvas) {
        val w = width.toFloat()
        for (i in 0 until s.noteN) {
            val t = s.noteT[i]
            val a = (min(t / 0.2f, (3.2f - t) / 0.5f)).coerceIn(0f, 1f)
            val y = 64 * d + i * 24 * d
            val txt = s.notes[i] ?: continue
            text.textSize = 15f * d
            val tw = text.measureText(txt)
            fill.color = Color.argb((120 * a).toInt(), 0, 0, 0)
            rect.set(w / 2 - tw / 2 - 12 * d, y - 16 * d, w / 2 + tw / 2 + 12 * d, y + 6 * d); c.drawRoundRect(rect, 8 * d, 8 * d, fill)
            text.color = (s.noteColor[i] and 0x00FFFFFF) or ((255 * a).toInt() shl 24)
            c.drawText(txt, w / 2, y, text)
        }
    }

    /** The monster's name, the first time it roars. */
    private fun intro(c: Canvas) {
        val t = s.introCard
        if (t < 0f) return
        val a = (min(t / 0.5f, (4.2f - t) / 0.8f)).coerceIn(0f, 1f)
        val w = width.toFloat(); val y = height * 0.36f
        fill.shader = LinearGradient(0f, 0f, w, 0f, intArrayOf(0x00000000, Color.argb((150 * a).toInt(), 0, 0, 0), 0x00000000), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, y - 50 * d, w, y + 30 * d, fill); fill.shader = null
        serif.textSize = 46f * d; serif.letterSpacing = 0.3f
        serif.color = Color.argb((255 * a).toInt(), 245, 225, 200)
        c.drawText(s.monName, w / 2, y, serif)
        serif.textSize = 14f * d; serif.letterSpacing = 0.45f
        serif.color = (s.monColor and 0x00FFFFFF) or ((230 * a).toInt() shl 24)
        c.drawText(s.monTitle, w / 2, y + 22 * d, serif)
        serif.letterSpacing = 0f
    }

    private fun banner(c: Canvas, title: String, color: Int, sub: String) {
        val w = width.toFloat(); val y = height * 0.42f
        serif.textSize = 40f * d; serif.letterSpacing = 0.2f; serif.color = color
        c.drawText(title, w / 2, y, serif)
        serif.letterSpacing = 0f
        if (sub.isNotEmpty()) { text.textSize = 14f * d; text.color = 0xDDFFFFFF.toInt(); c.drawText(sub, w / 2, y + 28 * d, text) }
    }

    private fun won(c: Canvas) {
        val w = width.toFloat()
        val t = s.resultT
        if (t < 4.5f) {
            val a = (min(t / 0.6f, (4.5f - t) / 0.8f)).coerceIn(0f, 1f)
            serif.textSize = 44f * d; serif.letterSpacing = 0.2f
            serif.color = Color.argb((255 * a).toInt(), 255, 220, 140)
            c.drawText("QUEST COMPLETE", w / 2, height * 0.38f, serif)
            serif.letterSpacing = 0f
        }
        // Finish button (carve first if you like)
        val bw = 170 * d; val bh = 40 * d
        finishRect.set(w / 2 - bw / 2, 60 * d + (if (s.noteN > 0) s.noteN * 24 * d else 0f), w / 2 + bw / 2, 60 * d + bh + (if (s.noteN > 0) s.noteN * 24 * d else 0f))
        if (t > 2f) {
            fill.color = 0xCC3A2418.toInt(); c.drawRoundRect(finishRect, 12 * d, 12 * d, fill)
            stroke.color = 0xFFF2C66A.toInt(); stroke.strokeWidth = 1.5f * d; c.drawRoundRect(finishRect, 12 * d, 12 * d, stroke)
            text.textSize = 15f * d; text.color = Color.WHITE
            c.drawText("RETURN TO CAMP", finishRect.centerX(), finishRect.centerY() + 5 * d, text)
            if (s.carve == 0) { text.textSize = 12f * d; text.color = 0xCCF2E6C8.toInt(); c.drawText("Walk up to the body (or its severed tail) and hold ATTACK to carve", w / 2, finishRect.bottom + 18 * d, text) }
        }
    }

    // ------------------------------------------------------------------ the buttons and the stick

    /**
     * The minimap: the land round you, turned so up is the way the camera looks; you in the middle, the camp, the
     * monsters near you (the quest's ringed in gold, and shown at the rim when it's further off), and the number of
     * the area you're in. Tap it for the full map.
     */
    private fun minimap(c: Canvas, dt: Float) {
        pulse = (pulse + dt * 2.5f) % 6.2831855f
        val range = 60f
        val bmp = mmBmp ?: return
        val bc = mmCanvas ?: return
        val half = bmp.width / 2f
        // The land and the camp, into the small picture (centred on it), when you've moved or turned enough to show
        if (Atlas.dist(s.hunterX, s.hunterZ, mmAtX, mmAtZ) > 0.4f || abs(wrapAngle(s.camYaw - mmAtYaw)) > 0.012f) {
            mmAtX = s.hunterX; mmAtZ = s.hunterZ; mmAtYaw = s.camYaw
            bmp.eraseColor(0xE61A100A.toInt())
            mmView.cx = half; mmView.cy = half; mmView.wx = s.hunterX; mmView.wz = s.hunterZ; mmView.k = mmR / range; mmView.yaw = s.camYaw
            MapArt.land(bc, mmView, mmPaint, 2.5f, 0xFFB09A74.toInt(), 0xFF2A1C12.toInt())
            MapArt.tent(bc, mmView.sx(Land.CAMP[0], Land.CAMP[1]), mmView.sy(Land.CAMP[0], Land.CAMP[1]), 5 * d, mmPaint)
        }
        val sh = mmShow.shader ?: return
        mmMatrix.setTranslate(mmX - half, mmY - half); sh.setLocalMatrix(mmMatrix)
        c.drawCircle(mmX, mmY, mmR, mmShow)
        // (the rest is placed on screen directly)
        mmView.cx = mmX; mmView.cy = mmY; mmView.wx = s.hunterX; mmView.wz = s.hunterZ; mmView.k = mmR / range; mmView.yaw = s.camYaw
        val pz = 0.5f + 0.5f * sin(pulse)
        for (i in 0 until s.beastN) {
            var x = mmView.sx(s.beastX[i], s.beastZ[i]); var y = mmView.sy(s.beastX[i], s.beastZ[i])
            val dx = x - mmX; val dy = y - mmY; val dd = sqrt(dx * dx + dy * dy)
            if (dd > mmR - 6 * d) {
                // Out of range: only the quest's monster, pinned to the rim in its direction
                if (!s.beastTarget[i] || s.beastDoing[i] == HudState.BEAST_DEAD) continue
                x = mmX + dx / dd * (mmR - 6 * d); y = mmY + dy / dd * (mmR - 6 * d)
            }
            MapArt.beast(c, x, y, 5.5f * d, s.beastKind[i], s.beastTarget[i], s.beastDoing[i], fill, text, pz)
        }
        MapArt.hunter(c, mmX, mmY, s.camYaw - s.hunterYaw, 7 * d, fill)
        text.textAlign = Paint.Align.CENTER
        stroke.color = 0xCCC8A870.toInt(); stroke.strokeWidth = 2f * d; c.drawCircle(mmX, mmY, mmR, stroke)
        // North, on the rim
        val nx = mmView.sx(s.hunterX, s.hunterZ + 1000f) - mmX; val ny = mmView.sy(s.hunterX, s.hunterZ + 1000f) - mmY
        val nl = sqrt(nx * nx + ny * ny).coerceAtLeast(0.001f)
        val ux = mmX + nx / nl * mmR; val uy = mmY + ny / nl * mmR
        fill.color = 0xFF2A1A10.toInt(); c.drawCircle(ux, uy, 7 * d, fill)
        text.textSize = 9f * d; text.color = 0xFFF2C66A.toInt(); c.drawText("N", ux, uy + 3 * d, text)
        // The number of the area you're in, on the rim (its name shows as you enter it)
        val a = Atlas.AREAS.firstOrNull { it.kind == s.area }
        if (a != null) {
            val bx = mmX - mmR * 0.72f; val by = mmY + mmR * 0.72f
            fill.color = 0xFFF2C66A.toInt(); c.drawCircle(bx, by, 8 * d, fill)
            text.textSize = 11f * d; text.color = 0xFF2A1A10.toInt(); c.drawText(a.no.toString(), bx, by + 4 * d, text)
        }
    }

    /** TENT: shown while you stand by the tent in camp during a hunt (rest, eat, change weapon). */
    private fun tentButton(c: Canvas) {
        if (!s.nearTent) { tentRect.setEmpty(); return }
        val hh = height.toFloat()
        // (on the left, above the stick: clear of the buttons on any width of screen)
        tentRect.set(26 * d, hh - 232 * d, 154 * d, hh - 190 * d)
        fill.color = 0xCC3A2418.toInt(); c.drawRoundRect(tentRect, 21 * d, 21 * d, fill)
        stroke.color = 0xFFF2C66A.toInt(); stroke.strokeWidth = 1.5f * d; c.drawRoundRect(tentRect, 21 * d, 21 * d, stroke)
        text.textSize = 14f * d; text.color = Color.WHITE
        c.drawText("TENT", tentRect.centerX(), tentRect.centerY() + 5 * d, text)
    }

    private fun controls(c: Canvas) {
        val nowMs = System.currentTimeMillis()
        val sr = stickR
        if (joyId >= 0 && !editing) {
            fill.color = 0x33000000; c.drawCircle(joyCX, joyCY, sr, fill)
            stroke.color = 0x88F2E6C8.toInt(); stroke.strokeWidth = 2f * d; c.drawCircle(joyCX, joyCY, sr, stroke)
            fill.color = 0xAAF2E6C8.toInt(); c.drawCircle(joyX, joyY, sr * 0.41f, fill)
        } else {
            val sx = sr + 52 * d; val sy = height - sr - 42 * d
            stroke.color = if (editing) 0x88F2E6C8.toInt() else 0x44F2E6C8; stroke.strokeWidth = 2f * d
            c.drawCircle(sx, sy, sr, stroke)
            text.textSize = 10f * d; text.color = if (editing) 0xAAF2E6C8.toInt() else 0x66F2E6C8; c.drawText("MOVE", sx, sy + 4 * d, text)
            if (editing) { text.textSize = 9f * d; c.drawText("(anywhere on the left)", sx, sy + sr + 14 * d, text) }
        }
        for (b in buttons) {
            if (!shows(b)) continue
            val pressed = (nowMs < b.pressedUntil || heldBy[b.action] >= 0) && !editing
            // The attack buttons name the cut they'd do next, so the long sword's combos can be read off them
            val label = if (editing) (if (b.action == A_PAUSE) "" else ControlLayout.NAMES[b.action]) else when (b.action) {
                A_ATTACK -> if (s.carve > 0) "CARVE" else s.atkName?.ifEmpty { "ATTACK" } ?: if (s.atkHint >= 0) CUT_NAME[s.atkHint] else "ATTACK"
                A_SPIRIT -> s.spName?.ifEmpty { SPECIAL_NAME[s.weaponType] } ?: if (s.spHint >= 0) CUT_NAME[s.spHint] else "SPIRIT"
                A_ROLL -> "ROLL"; A_GRAPPLE -> "GRAPPLE"
                A_COUNTER -> s.thirdName?.ifEmpty { THIRD_NAME[s.weaponType] } ?: "COUNTER"
                A_POTION -> "POTION"; A_LOCK -> if (s.locked && s.lockPart >= 0) LOCK_LABEL[s.lockPart] else "LOCK"; else -> ""
            }
            val special = !editing && ((b.action == A_ATTACK && (s.atkHint == Hunter.SP_THRUST || s.atkHint == Hunter.HELM)) || (b.action == A_SPIRIT && s.spHint == Hunter.ROUND))
            val highlight = if (editing) b.action == selected else (b.action == A_ATTACK && s.carve > 0) || (b.action == A_LOCK && s.locked) || special ||
                (b.action == A_SPIRIT && s.spirit >= 99.9f)
            // (the grappling line with no charge ready: the button greys until one comes back; so does a button with
            // nothing to do just now, like the beetle's while it's out)
            val spent = !editing && (b.action == A_GRAPPLE && s.grapples < 1f ||
                b.action == A_COUNTER && s.thirdName == "" || b.action == A_SPIRIT && s.spName == "")
            fill.color = if (pressed) 0xCC6A3A22.toInt() else 0x8A140E0A.toInt()
            c.drawCircle(b.x, b.y, b.r, fill)
            stroke.color = if (highlight || pressed) 0xFFF2C66A.toInt() else if (spent) 0x55C8A870 else 0x99C8A870.toInt()
            stroke.strokeWidth = (if (highlight) 3f else 1.8f) * d
            c.drawCircle(b.x, b.y, b.r, stroke)
            drawIcon(c, b.action, b.x, b.y - (if (b.action == A_PAUSE) 0f else b.r * 0.18f), b.r * 0.42f, highlight, spent, label)
            if (label.isNotEmpty()) {
                text.textSize = (if (b.r > 40 * d) 11f else 9f) * d
                // (long names shrink to fit inside the button)
                val tw = text.measureText(label)
                if (tw > b.r * 1.7f) text.textSize *= b.r * 1.7f / tw
                text.color = if (special) 0xFFFFE0A0.toInt() else if (spent) 0x77F2E6C8 else 0xEEF2E6C8.toInt()
                c.drawText(label, b.x, b.y + b.r * 0.62f, text)
            }
            if (b.action == A_GRAPPLE) {
                // A pip above it for each charge of the line: full when ready, filling as it comes back
                for (k in 0 until Hunter.GRAPPLES) {
                    val px = b.x + (k - (Hunter.GRAPPLES - 1) / 2f) * 12 * d; val py = b.y - b.r - 8 * d
                    val have = if (editing) 1f else (s.grapples - k).coerceIn(0f, 1f)
                    fill.color = 0x99000000.toInt(); c.drawCircle(px, py, 4.5f * d, fill)
                    if (have >= 1f) { fill.color = 0xFF9FE0FF.toInt(); c.drawCircle(px, py, 3.5f * d, fill) }
                    else if (have > 0f) {
                        stroke.color = 0xFF9FE0FF.toInt(); stroke.strokeWidth = 1.6f * d
                        rect.set(px - 3.2f * d, py - 3.2f * d, px + 3.2f * d, py + 3.2f * d)
                        c.drawArc(rect, -90f, 360f * have, false, stroke)
                    }
                }
            }
            if (b.action == A_LOCK && lockId >= 0) {
                // Holding LOCK: a ring fills; let go once it's full to release the lock
                val k = ((nowMs - lockDownAt).toFloat() / HOLD_MS).coerceIn(0f, 1f)
                stroke.color = 0xFFF2C66A.toInt(); stroke.strokeWidth = 3f * d
                rect.set(b.x - b.r - 4 * d, b.y - b.r - 4 * d, b.x + b.r + 4 * d, b.y + b.r + 4 * d)
                c.drawArc(rect, -90f, 360f * k, false, stroke)
                if (k < 1f) touched = true // keep redrawing while it fills
            }
            if (b.action == A_POTION && !editing) {
                fill.color = if (s.potions > 0) 0xFF3FA84A.toInt() else 0xFF7A3A3A.toInt()
                c.drawCircle(b.x + b.r * 0.72f, b.y - b.r * 0.72f, 10 * d, fill)
                text.textSize = 11f * d; text.color = Color.WHITE
                c.drawText(s.potions.toString(), b.x + b.r * 0.72f, b.y - b.r * 0.72f + 4 * d, text)
            }
        }
    }

    private fun drawIcon(c: Canvas, action: Int, cx: Float, cy: Float, sz: Float, hot: Boolean, dim: Boolean = false, label: String = "") {
        icon.color = if (hot) 0xFFFFE0A0.toInt() else if (dim) 0x66F2E6C8 else 0xEEF2E6C8.toInt()
        icon.strokeWidth = 2.2f * d
        // The other weapons' buttons: a picture for what the button does now
        if (s.weaponType != Gear.LONG_SWORD && !editing && (action == A_SPIRIT || action == A_COUNTER || (action == A_ATTACK && s.carve == 0))) {
            if (kitIcon(c, label, cx, cy, sz)) return
        }
        when (action) {
            A_ATTACK -> {
                if (s.carve > 0) { c.drawLine(cx - sz, cy + sz * 0.6f, cx + sz * 0.8f, cy - sz * 0.6f, icon); c.drawLine(cx - sz * 0.6f, cy + sz, cx - sz, cy + sz * 0.6f, icon) }
                else { c.drawLine(cx - sz * 0.9f, cy + sz * 0.9f, cx + sz * 0.9f, cy - sz * 0.9f, icon); c.drawLine(cx - sz * 0.9f + sz * 0.4f, cy + sz * 0.9f + sz * 0.1f, cx - sz * 0.9f - sz * 0.1f, cy + sz * 0.9f - sz * 0.4f, icon) }
            }
            A_SPIRIT -> {
                icon.color = when (s.level) { 3 -> 0xFFFF6A4A.toInt(); 2 -> 0xFFFFD24A.toInt(); else -> icon.color }
                path.reset(); path.moveTo(cx - sz, cy + sz * 0.5f); path.quadTo(cx, cy - sz * 1.2f, cx + sz, cy + sz * 0.3f); c.drawPath(path, icon)
                c.drawLine(cx - sz * 0.7f, cy + sz * 0.9f, cx + sz * 0.6f, cy - sz * 0.6f, icon)
            }
            A_ROLL -> { rect.set(cx - sz, cy - sz, cx + sz, cy + sz); c.drawArc(rect, 200f, 270f, false, icon); c.drawLine(cx + sz * 0.3f, cy - sz, cx + sz * 0.9f, cy - sz * 0.6f, icon) }
            A_COUNTER -> { c.drawLine(cx, cy - sz, cx, cy + sz, icon); c.drawLine(cx - sz * 0.8f, cy - sz * 0.3f, cx, cy - sz, icon); c.drawLine(cx + sz * 0.8f, cy - sz * 0.3f, cx, cy - sz, icon); c.drawLine(cx - sz * 0.6f, cy + sz * 0.5f, cx + sz * 0.6f, cy + sz * 0.5f, icon) }
            A_POTION -> { rect.set(cx - sz * 0.7f, cy - sz * 0.2f, cx + sz * 0.7f, cy + sz); c.drawOval(rect, icon); c.drawLine(cx, cy - sz * 0.2f, cx, cy - sz, icon) }
            A_LOCK -> { c.drawCircle(cx, cy, sz * 0.7f, icon); c.drawLine(cx - sz, cy, cx - sz * 0.4f, cy, icon); c.drawLine(cx + sz * 0.4f, cy, cx + sz, cy, icon); c.drawLine(cx, cy - sz, cx, cy - sz * 0.4f, icon) }
            A_PAUSE -> { c.drawLine(cx - sz * 0.4f, cy - sz * 0.6f, cx - sz * 0.4f, cy + sz * 0.6f, icon); c.drawLine(cx + sz * 0.4f, cy - sz * 0.6f, cx + sz * 0.4f, cy + sz * 0.6f, icon) }
            A_GRAPPLE -> {
                // A line flung up and out, a hook at its end
                c.drawLine(cx - sz * 0.95f, cy + sz * 0.95f, cx + sz * 0.3f, cy - sz * 0.3f, icon)
                path.reset(); path.moveTo(cx + sz * 0.3f, cy - sz * 0.3f)
                path.quadTo(cx + sz * 0.95f, cy - sz * 1.05f, cx + sz * 1.0f, cy - sz * 0.25f)
                path.lineTo(cx + sz * 0.6f, cy - sz * 0.35f)
                c.drawPath(path, icon)
                c.drawCircle(cx - sz * 0.95f, cy + sz * 0.95f, sz * 0.12f, icon)
            }
        }
    }

    /** A picture for a weapon's button by what it does (false: none, the usual one is drawn). */
    private fun kitIcon(c: Canvas, label: String, cx: Float, cy: Float, sz: Float): Boolean {
        val l = label.uppercase()
        when {
            l.contains("GUARD") && !l.contains("THRUST") -> {
                path.reset(); path.moveTo(cx, cy - sz); path.lineTo(cx + sz * 0.85f, cy - sz * 0.6f); path.quadTo(cx + sz * 0.8f, cy + sz * 0.5f, cx, cy + sz)
                path.quadTo(cx - sz * 0.8f, cy + sz * 0.5f, cx - sz * 0.85f, cy - sz * 0.6f); path.close(); c.drawPath(path, icon)
            }
            l.startsWith("TO ") || l.contains("MORPH") -> {
                rect.set(cx - sz * 0.8f, cy - sz * 0.8f, cx + sz * 0.8f, cy + sz * 0.8f)
                c.drawArc(rect, 200f, 140f, false, icon); c.drawArc(rect, 20f, 140f, false, icon)
                c.drawLine(cx + sz * 0.75f, cy - sz * 0.25f, cx + sz * 0.85f, cy - sz * 0.75f, icon); c.drawLine(cx - sz * 0.75f, cy + sz * 0.25f, cx - sz * 0.85f, cy + sz * 0.75f, icon)
            }
            l.contains("RELOAD") || l.startsWith("AMMO") -> for (k in -1..1) {
                c.drawRect(cx + k * sz * 0.55f - sz * 0.18f, cy - sz * 0.5f, cx + k * sz * 0.55f + sz * 0.18f, cy + sz * 0.9f, icon)
                c.drawLine(cx + k * sz * 0.55f - sz * 0.18f, cy - sz * 0.5f, cx + k * sz * 0.55f, cy - sz, icon); c.drawLine(cx + k * sz * 0.55f + sz * 0.18f, cy - sz * 0.5f, cx + k * sz * 0.55f, cy - sz, icon)
            }
            l == "FURY" || l == "CALM" -> {
                path.reset(); path.moveTo(cx, cy - sz)
                path.cubicTo(cx + sz, cy - sz * 0.1f, cx + sz * 0.8f, cy + sz, cx, cy + sz)
                path.cubicTo(cx - sz * 0.8f, cy + sz, cx - sz, cy - sz * 0.1f, cx - sz * 0.2f, cy - sz * 0.3f); path.close(); c.drawPath(path, icon)
            }
            l.contains("BEETLE") -> { rect.set(cx - sz * 0.55f, cy - sz * 0.8f, cx + sz * 0.55f, cy + sz * 0.8f); c.drawOval(rect, icon); c.drawLine(cx, cy - sz * 0.8f, cx, cy + sz * 0.8f, icon); c.drawLine(cx - sz * 0.3f, cy - sz * 0.8f, cx - sz * 0.6f, cy - sz * 1.1f, icon); c.drawLine(cx + sz * 0.3f, cy - sz * 0.8f, cx + sz * 0.6f, cy - sz * 1.1f, icon) }
            l.contains("PERFORM") || l.startsWith("NOTE") -> {
                c.drawCircle(cx - sz * 0.35f, cy + sz * 0.6f, sz * 0.3f, icon)
                c.drawLine(cx - sz * 0.05f, cy + sz * 0.6f, cx - sz * 0.05f, cy - sz * 0.9f, icon); c.drawLine(cx - sz * 0.05f, cy - sz * 0.9f, cx + sz * 0.7f, cy - sz * 0.5f, icon)
            }
            l.contains("STEP") -> { c.drawLine(cx - sz, cy, cx + sz, cy, icon); c.drawLine(cx + sz * 0.4f, cy - sz * 0.5f, cx + sz, cy, icon); c.drawLine(cx + sz * 0.4f, cy + sz * 0.5f, cx + sz, cy, icon) }
            l.contains("VAULT") -> { c.drawLine(cx, cy + sz, cx, cy - sz, icon); c.drawLine(cx - sz * 0.6f, cy - sz * 0.4f, cx, cy - sz, icon); c.drawLine(cx + sz * 0.6f, cy - sz * 0.4f, cx, cy - sz, icon) }
            l.contains("SHELL") || l.contains("BLAST") || l.contains("BURST") || l.contains("DISCHARGE") || l.contains("SIEGE") -> {
                for (k in 0 until 8) { val a = k * 0.785f; c.drawLine(cx + cos(a) * sz * 0.35f, cy + sin(a) * sz * 0.35f, cx + cos(a) * sz, cy + sin(a) * sz, icon) }
            }
            l.contains("SHOOT") || l.contains("SHOT") || l == "FIRE" || l.startsWith("LEVEL") -> {
                c.drawCircle(cx, cy, sz * 0.7f, icon); c.drawCircle(cx, cy, sz * 0.15f, icon)
                c.drawLine(cx, cy - sz, cx, cy - sz * 0.45f, icon); c.drawLine(cx, cy + sz * 0.45f, cx, cy + sz, icon)
            }
            l.contains("CHARGE") -> {
                c.drawLine(cx - sz * 0.9f, cy + sz * 0.9f, cx + sz * 0.9f, cy - sz * 0.9f, icon)
                for (k in 0 until 3) c.drawCircle(cx - sz * 0.6f + k * sz * 0.6f, cy + sz * 0.95f, sz * 0.1f, icon)
            }
            l.contains("BASH") -> { c.drawCircle(cx, cy, sz * 0.8f, icon); c.drawCircle(cx, cy, sz * 0.25f, icon) }
            l.contains("SPIN") || l.contains("DANCE") -> { rect.set(cx - sz, cy - sz, cx + sz, cy + sz); c.drawArc(rect, 0f, 300f, false, icon); c.drawLine(cx + sz, cy, cx + sz * 0.6f, cy - sz * 0.4f, icon) }
            else -> return false
        }
        return true
    }

    /**
     * Carving, shown plainly: a marker over the nearest body still to carve (with how far it is), and once it's in reach
     * a card above the buttons, "Hold ATTACK to carve", with how many carves are left and a ring filling as you carve.
     */
    private fun carving(c: Canvas) {
        val now = System.currentTimeMillis()
        val bob = sin((now % 100000L) / 1000f * 4f) * 4f * d
        if (s.carveMark && s.carve == 0 && s.carveDist > 2.5f) {
            val x = s.carveMX; val y = s.carveMY + bob
            if (x > 0f && x < width && y > 0f && y < height) {
                // A knife badge with an arrow under it, pointing down at the body
                fill.color = 0xCC140E0A.toInt(); c.drawCircle(x, y, 15 * d, fill)
                stroke.color = 0xFFF2C66A.toInt(); stroke.strokeWidth = 2f * d; c.drawCircle(x, y, 15 * d, stroke)
                knife(c, x, y, 8 * d, 0xFFF2E6C8.toInt())
                path.reset(); path.moveTo(x - 7 * d, y + 19 * d); path.lineTo(x + 7 * d, y + 19 * d); path.lineTo(x, y + 27 * d); path.close()
                fill.color = 0xFFF2C66A.toInt(); c.drawPath(path, fill)
                text.textAlign = Paint.Align.CENTER; text.textSize = 11f * d
                text.color = 0xFF000000.toInt(); c.drawText("CARVE · ${s.carveDist.toInt()} m", x + 1 * d, y - 21 * d + 1 * d, text)
                text.color = 0xFFF2E6C8.toInt(); c.drawText("CARVE · ${s.carveDist.toInt()} m", x, y - 21 * d, text)
            }
        }
        if (s.carve > 0 && (s.state == HState.IDLE || s.state == HState.CARVE)) {
            val atk = buttons[A_ATTACK]
            val cw = 220 * d; val ch = 44 * d
            // Above the ATTACK button, kept on screen
            val cx = (atk.x - atk.r * 0.3f).coerceIn(cw / 2 + 8 * d, width - cw / 2 - 8 * d)
            val cy = (atk.y - atk.r - 70 * d).coerceAtLeast(ch / 2 + 90 * d)
            rect.set(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2)
            fill.color = 0xE6140E0A.toInt(); c.drawRoundRect(rect, 12 * d, 12 * d, fill)
            val pulse = 0.6f + 0.4f * sin((now % 100000L) / 1000f * 5f)
            stroke.color = Color.argb((255 * pulse).toInt(), 0xF2, 0xC6, 0x6A); stroke.strokeWidth = 2f * d
            c.drawRoundRect(rect, 12 * d, 12 * d, stroke)
            // The knife, ringed by the carve's progress
            val kx = rect.left + 24 * d; val ky = cy
            fill.color = 0x553A2A1A; c.drawCircle(kx, ky, 15 * d, fill)
            if (s.carveT >= 0f) {
                stroke.color = 0xFFF2C66A.toInt(); stroke.strokeWidth = 3f * d
                ringRect.set(kx - 15 * d, ky - 15 * d, kx + 15 * d, ky + 15 * d)
                c.drawArc(ringRect, -90f, 360f * s.carveT, false, stroke)
            }
            knife(c, kx, ky, 8 * d, 0xFFF2E6C8.toInt())
            text.textAlign = Paint.Align.LEFT
            text.textSize = 14f * d; text.color = 0xFFFFFFFF.toInt()
            c.drawText(if (s.carveT >= 0f) "Carving..." else "Hold ATTACK to carve", rect.left + 46 * d, cy - 1 * d, text)
            text.textSize = 11f * d; text.color = 0xCCF2E6C8.toInt()
            val what = when (s.carve) { 2 -> "the severed tail"; 3 -> "a small monster"; else -> "the body" }
            c.drawText("${s.carveLeft} carve${if (s.carveLeft == 1) "" else "s"} left on $what", rect.left + 46 * d, cy + 14 * d, text)
            text.textAlign = Paint.Align.CENTER
        }
    }

    private val ringRect = RectF()

    /** A small carving knife, point up. */
    private fun knife(c: Canvas, x: Float, y: Float, sz: Float, color: Int) {
        fill.color = color
        path.reset()
        path.moveTo(x, y - sz); path.quadTo(x + sz * 0.55f, y - sz * 0.2f, x + sz * 0.3f, y + sz * 0.15f)
        path.lineTo(x - sz * 0.3f, y + sz * 0.15f); path.close()
        c.drawPath(path, fill)
        fill.color = 0xFF8A5A3A.toInt()
        c.drawRect(x - sz * 0.18f, y + sz * 0.2f, x + sz * 0.18f, y + sz * 1.0f, fill)
        fill.color = 0xFFB8913E.toInt()
        c.drawRect(x - sz * 0.42f, y + sz * 0.12f, x + sz * 0.42f, y + sz * 0.26f, fill)
    }

    /**
     * The meal's boosts, by the bars: a small picture for each, ringed by a circle that drains as the boost wears off
     * (no numbers, like the hunt's own clock).
     */
    private fun buffIcons(c: Canvas) {
        val n = s.buffN
        if (n <= 0) return
        val r = 10 * d; val gap = 26 * d
        val x0 = 290 * d; val y0 = 41 * d
        // (as many as fit before the minimap in a row, then a second row)
        val maxX = mmX - mmR - 8 * d - r
        val perRow = max(1, ((maxX - x0) / gap).toInt() + 1)
        for (i in 0 until n) {
            val kind = s.buffKind[i]
            val bk = Economy.BUFFS.getOrNull(kind) ?: continue
            val cx = x0 + (i % perRow) * gap; val cy = y0 + (i / perRow) * 25 * d
            fill.color = 0xB3140E0A.toInt(); c.drawCircle(cx, cy, r, fill)
            stroke.color = 0x40FFFFFF; stroke.strokeWidth = 2.2f * d; c.drawCircle(cx, cy, r, stroke)
            stroke.color = bk.color
            rect.set(cx - r, cy - r, cx + r, cy + r)
            c.drawArc(rect, -90f, 360f * s.buffFrac[i].coerceIn(0f, 1f), false, stroke)
            buffGlyph(c, kind, cx, cy, r * 0.55f, bk.color)
        }
    }

    /** The little picture for each kind of boost. */
    private fun buffGlyph(c: Canvas, kind: Int, cx: Float, cy: Float, sz: Float, color: Int) {
        icon.color = color; icon.strokeWidth = 1.6f * d
        fill.color = color
        when (kind) {
            Economy.B_HEALTH -> {
                path.reset(); path.moveTo(cx, cy + sz * 0.9f)
                path.cubicTo(cx - sz * 1.3f, cy - sz * 0.1f, cx - sz * 0.6f, cy - sz * 1.1f, cx, cy - sz * 0.35f)
                path.cubicTo(cx + sz * 0.6f, cy - sz * 1.1f, cx + sz * 1.3f, cy - sz * 0.1f, cx, cy + sz * 0.9f)
                c.drawPath(path, fill)
            }
            Economy.B_STAMINA -> {
                // a dash: speed lines and an arrow
                for (k in -1..1) c.drawLine(cx - sz, cy + k * sz * 0.55f, cx + sz * 0.1f - abs(k) * sz * 0.3f, cy + k * sz * 0.55f, icon)
                c.drawLine(cx + sz * 0.3f, cy - sz * 0.6f, cx + sz, cy, icon); c.drawLine(cx + sz * 0.3f, cy + sz * 0.6f, cx + sz, cy, icon)
            }
            Economy.B_ATTACK -> {
                c.drawLine(cx - sz * 0.8f, cy + sz * 0.8f, cx + sz * 0.9f, cy - sz * 0.9f, icon)
                c.drawLine(cx - sz * 0.75f, cy + sz * 0.15f, cx - sz * 0.15f, cy + sz * 0.75f, icon)
            }
            Economy.B_DEFENSE -> {
                path.reset(); path.moveTo(cx, cy - sz)
                path.lineTo(cx + sz * 0.85f, cy - sz * 0.6f); path.quadTo(cx + sz * 0.8f, cy + sz * 0.5f, cx, cy + sz)
                path.quadTo(cx - sz * 0.8f, cy + sz * 0.5f, cx - sz * 0.85f, cy - sz * 0.6f); path.close()
                c.drawPath(path, fill)
            }
            Economy.B_FIRE_RES -> {
                path.reset(); path.moveTo(cx, cy - sz)
                path.cubicTo(cx + sz * 0.9f, cy - sz * 0.1f, cx + sz * 0.8f, cy + sz, cx, cy + sz)
                path.cubicTo(cx - sz * 0.8f, cy + sz, cx - sz * 0.9f, cy - sz * 0.1f, cx - sz * 0.2f, cy - sz * 0.3f)
                path.close(); c.drawPath(path, fill)
            }
            Economy.B_ICE_RES -> {
                for (k in 0 until 3) {
                    val a = k * PI_F / 3f
                    c.drawLine(cx - cos(a) * sz, cy - sin(a) * sz, cx + cos(a) * sz, cy + sin(a) * sz, icon)
                }
            }
            Economy.B_SHOCK_RES -> {
                path.reset(); path.moveTo(cx + sz * 0.3f, cy - sz); path.lineTo(cx - sz * 0.5f, cy + sz * 0.1f); path.lineTo(cx + sz * 0.1f, cy + sz * 0.1f)
                path.lineTo(cx - sz * 0.3f, cy + sz); path.lineTo(cx + sz * 0.6f, cy - sz * 0.2f); path.lineTo(cx, cy - sz * 0.2f); path.close()
                c.drawPath(path, fill)
            }
            Economy.B_POISON_RES -> {
                path.reset(); path.moveTo(cx, cy - sz)
                path.quadTo(cx + sz * 0.9f, cy + sz * 0.1f, cx + sz * 0.6f, cy + sz * 0.55f)
                path.quadTo(cx, cy + sz * 1.2f, cx - sz * 0.6f, cy + sz * 0.55f)
                path.quadTo(cx - sz * 0.9f, cy + sz * 0.1f, cx, cy - sz); path.close()
                c.drawPath(path, fill)
            }
            Economy.B_REGEN -> {
                rect.set(cx - sz * 0.8f, cy - sz * 0.8f, cx + sz * 0.8f, cy + sz * 0.8f)
                c.drawArc(rect, -60f, 290f, false, icon)
                c.drawLine(cx + sz * 0.4f, cy - sz * 0.7f, cx + sz * 0.9f, cy - sz * 0.95f, icon)
                c.drawLine(cx + sz * 0.4f, cy - sz * 0.7f, cx + sz * 0.55f, cy - sz * 0.15f, icon)
            }
            else -> {
                // a potion flask
                rect.set(cx - sz * 0.75f, cy - sz * 0.2f, cx + sz * 0.75f, cy + sz)
                c.drawOval(rect, fill)
                c.drawRect(cx - sz * 0.22f, cy - sz, cx + sz * 0.22f, cy - sz * 0.1f, fill)
            }
        }
    }

    /** Arranging the buttons: the buttons as they'll be, the move stick's place, and the panel of sizes, Reset and Done. */
    private fun drawEditor(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        fill.color = 0x99000000.toInt(); c.drawRect(0f, 0f, w, h, fill)
        // Where the minimap goes (it stays put)
        fill.color = 0xB31A100A.toInt(); c.drawCircle(mmX, mmY, mmR, fill)
        stroke.color = 0x88C8A870.toInt(); stroke.strokeWidth = 2f * d; c.drawCircle(mmX, mmY, mmR, stroke)
        text.textAlign = Paint.Align.CENTER; text.textSize = 10f * d; text.color = 0xAAF2E6C8.toInt()
        c.drawText("MAP", mmX, mmY + 4 * d, text)
        controls(c)
        // The panel
        fill.color = 0xF0180F0A.toInt(); c.drawRoundRect(panelRect, 12 * d, 12 * d, fill)
        stroke.color = 0xAAF2C66A.toInt(); stroke.strokeWidth = 1.5f * d; c.drawRoundRect(panelRect, 12 * d, 12 * d, stroke)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 13f * d; text.color = 0xFFF2C66A.toInt()
        c.drawText("ARRANGE BUTTONS", panelRect.left + 14 * d, panelRect.top + 28 * d, text)
        text.textSize = 10.5f * d; text.color = 0xCCF2E6C8.toInt()
        c.drawText("Drag a button to move it. Tap one to size it alone.", panelRect.left + 14 * d, panelRect.top + 52 * d, text)
        chip(c, resetRect, "Reset", false)
        chip(c, doneRect, "Done", true)
        slider(c, track1, "All buttons", layout.scale, ControlLayout.MIN_SCALE, ControlLayout.MAX_SCALE, true)
        val sel = selected in 0 until ControlLayout.COUNT && selected != A_PAUSE
        slider(c, track2, if (sel) ControlLayout.NAMES[selected].lowercase().replaceFirstChar { it.uppercase() } else "Tap a button",
            if (sel) layout.size[selected] else 1f, ControlLayout.MIN_SIZE, ControlLayout.MAX_SIZE, sel)
        text.textAlign = Paint.Align.CENTER
    }

    private fun chip(c: Canvas, r: RectF, label: String, primary: Boolean) {
        fill.color = if (primary) 0xE65A2416.toInt() else 0xCC2A1A12.toInt(); c.drawRoundRect(r, 10 * d, 10 * d, fill)
        stroke.color = if (primary) 0xFFF2C66A.toInt() else 0x99C9A08C.toInt(); stroke.strokeWidth = 1.2f * d; c.drawRoundRect(r, 10 * d, 10 * d, stroke)
        text.textAlign = Paint.Align.CENTER; text.textSize = 13f * d; text.color = Color.WHITE
        c.drawText(label, r.centerX(), r.centerY() + 4.5f * d, text)
        text.textAlign = Paint.Align.LEFT
    }

    private fun slider(c: Canvas, tr: RectF, label: String, v: Float, lo: Float, hi: Float, on: Boolean) {
        val cy = tr.centerY()
        text.textAlign = Paint.Align.LEFT; text.textSize = 11.5f * d; text.color = if (on) 0xEEF2E6C8.toInt() else 0x77F2E6C8
        c.drawText(label, panelRect.left + 14 * d, cy + 4 * d, text)
        val k = ((v - lo) / (hi - lo)).coerceIn(0f, 1f)
        fill.color = 0x44FFFFFF; c.drawRoundRect(tr, 2 * d, 2 * d, fill)
        if (on) {
            fill.color = 0xFFF2C66A.toInt(); c.drawRect(tr.left, tr.top, tr.left + tr.width() * k, tr.bottom, fill)
            fill.color = 0xFFF2E6DA.toInt(); c.drawCircle(tr.left + tr.width() * k, cy, 8 * d, fill)
            text.textAlign = Paint.Align.RIGHT; text.color = 0xFFF2E6DA.toInt()
            c.drawText("${Math.round(v * 100)}%", panelRect.right - 14 * d, cy + 4 * d, text)
        }
        text.textAlign = Paint.Align.LEFT
    }

    private val PI_F = 3.1415927f

    /** What the SPECIAL and third buttons are called when they've nothing to do just now (by weapon type). */
    private val SPECIAL_NAME = arrayOf("SPIRIT", "SHIELD BASH", "WIDE SLASH", "LUNGE", "CHARGE", "NOTE 2", "HIGH THRUST", "SHELL",
        "WILD SWING", "TO AXE", "VAULT", "POWER SHOT", "AMMO", "SIEGE FIRE")
    private val THIRD_NAME = arrayOf("COUNTER", "GUARD", "GUARD", "FURY", "SPIN", "NOTE 3", "GUARD", "GUARD", "MORPH", "GUARD",
        "BEETLE", "STEP", "RELOAD", "RELOAD")
}
