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
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Touch controls, the knight's bars and flasks, the dragon's health, messages and the end screens, over the 3D view. */
@SuppressLint("ViewConstructor")
class HudView(context: Context, private val game: Hunt, private val renderer: GameRenderer) : View(context) {

    private val d = resources.displayMetrics.density

    private class Btn(val action: Int) { var x = 0f; var y = 0f; var r = 0f; var pressedUntil = 0L }

    private val A_ATTACK = 0; private val A_HEAVY = 1; private val A_ROLL = 2; private val A_BLOCK = 3; private val A_FLASK = 4
    private val A_LOCK = 5; private val A_PAUSE = 6
    private val buttons = List(7) { Btn(it) }

    private var joyId = -1
    private var joyCX = 0f; private var joyCY = 0f; private var joyX = 0f; private var joyY = 0f
    private var camId = -1
    private var camLastX = 0f
    private var blockId = -1

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val serif = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD) }
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val rect = RectF()
    private val path = Path()
    private val s = HudState()
    private var ghostHp = Hunter.MAX_HP
    private var ghostBoss = Monster.MAX_HP
    private var lastFrame = 0L
    private val finishRect = RectF()
    private var shownResult = 0

    /** Set by the activity. */
    var onPause: () -> Unit = {}
    var onFinish: () -> Unit = {}
    var onFailed: () -> Unit = {}
    var onMusic: (Int) -> Unit = {}
    private var music = -2
    @Volatile var active = false

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val bx = w.toFloat(); val by = h.toFloat()
        fun place(b: Btn, x: Float, y: Float, r: Float) { b.x = x; b.y = y; b.r = r }
        place(buttons[A_ATTACK], bx - 92 * d, by - 90 * d, 50 * d)
        place(buttons[A_HEAVY], bx - 212 * d, by - 62 * d, 37 * d)
        place(buttons[A_BLOCK], bx - 200 * d, by - 172 * d, 38 * d)
        place(buttons[A_ROLL], bx - 84 * d, by - 210 * d, 36 * d)
        place(buttons[A_FLASK], bx - 304 * d, by - 112 * d, 30 * d)
        place(buttons[A_LOCK], bx - 56 * d, by - 302 * d, 26 * d)
        place(buttons[A_PAUSE], bx - 36 * d, 34 * d, 22 * d)
        shaders.clear()
    }

    // ------------------------------------------------------------------ touch

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!active) return false
        val idx = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = e.getX(idx); val y = e.getY(idx); val id = e.getPointerId(idx)
                if (s.result == Hunt.RESULT_WON && s.resultT > 4f && finishRect.contains(x, y)) { onFinish(); return true }
                val b = buttons.firstOrNull { val dx = x - it.x; val dy = y - it.y; dx * dx + dy * dy < (it.r + 10 * d) * (it.r + 10 * d) }
                if (b != null) {
                    if (b.action == A_BLOCK) { blockId = id; game.input.blockHeld = true }
                    press(b); return true
                }
                if (x < width * 0.45f && joyId < 0) {
                    joyId = id; joyCX = x; joyCY = y; joyX = x; joyY = y
                } else if (camId < 0) { camId = id; camLastX = x }
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i); val x = e.getX(i); val y = e.getY(i)
                    if (id == joyId) {
                        var dx = x - joyCX; var dy = y - joyCY
                        val r = 58 * d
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
                val cancel = e.actionMasked == MotionEvent.ACTION_CANCEL
                if (cancel || id == joyId) { joyId = -1; game.input.moveX = 0f; game.input.moveY = 0f }
                if (cancel || id == camId) camId = -1
                if (cancel || id == blockId) { blockId = -1; game.input.blockHeld = false }
            }
        }
        return true
    }

    fun releaseAll() { joyId = -1; camId = -1; blockId = -1; game.input.moveX = 0f; game.input.moveY = 0f; game.input.blockHeld = false }

    private fun press(b: Btn) {
        b.pressedUntil = System.currentTimeMillis() + 140
        val inp = game.input
        when (b.action) {
            A_ATTACK -> inp.attack.incrementAndGet()
            A_HEAVY -> inp.heavy.incrementAndGet()
            A_ROLL -> inp.roll.incrementAndGet()
            A_FLASK -> inp.heal.incrementAndGet()
            A_LOCK -> inp.lock.incrementAndGet()
            A_PAUSE -> { releaseAll(); onPause() }
        }
    }

    // ------------------------------------------------------------------ drawing

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1e9f).coerceAtMost(0.1f)
        lastFrame = now
        val h = renderer.hud
        synchronized(h) { copy(h) }
        // The battle music from the dragon's first roar until the fight ends; the wind and fires otherwise
        val want = if (s.mode == Hunt.MODE_HUNT && s.barShown && s.result == Hunt.RESULT_NONE) 1 else 0
        if (want != music) { music = want; onMusic(want) }
        if (s.result != shownResult) {
            if (s.result == Hunt.RESULT_FAILED && s.resultT > 3.6f) { shownResult = s.result; releaseAll(); onFailed() }
            if (s.result == Hunt.RESULT_WON) { shownResult = s.result; releaseAll() }
            if (s.result == Hunt.RESULT_NONE) shownResult = 0
        }
        if (active && s.mode == Hunt.MODE_HUNT) drawFight(c, dt)
        postInvalidateOnAnimation()
    }

    private fun copy(h: HudState) {
        s.mode = h.mode; s.result = h.result; s.resultT = h.resultT; s.fightT = h.fightT
        s.hp = h.hp; s.stamina = h.stamina; s.flasks = h.flasks; s.healing = h.healing
        s.introCard = h.introCard; s.barShown = h.barShown; s.bossHp = h.bossHp; s.phase2 = h.phase2; s.bossDead = h.bossDead
        s.comboDmg = h.comboDmg; s.comboT = h.comboT
        s.lockX = h.lockX; s.lockY = h.lockY; s.lockVisible = h.lockVisible; s.locked = h.locked
        s.hurtFlash = h.hurtFlash; s.flash = h.flash; s.state = h.state; s.blocking = h.blocking
        s.noteN = h.noteN
        for (i in 0 until h.noteN) { s.notes[i] = h.notes[i]; s.noteColor[i] = h.noteColor[i]; s.noteT[i] = h.noteT[i] }
    }

    private fun drawFight(c: Canvas, dt: Float) {
        val w = width.toFloat(); val hh = height.toFloat()
        val time = System.nanoTime() / 1e9f
        // Red at the edges when hurt; a slow pulse when close to death; white for a part breaking
        if (s.hurtFlash > 0.02f) {
            fill.shader = RadialGradient(w / 2, hh / 2, w * 0.7f, intArrayOf(0x00000000, Color.argb((150 * s.hurtFlash).toInt(), 180, 10, 10)), floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, hh, fill); fill.shader = null
        }
        if (s.hp > 0f && s.hp < Hunter.MAX_HP * 0.25f && s.result == Hunt.RESULT_NONE) {
            val p = (0.5f + 0.5f * sin(time * 5f)) * 70f
            fill.shader = RadialGradient(w / 2, hh / 2, w * 0.75f, intArrayOf(0x00000000, Color.argb(p.toInt(), 140, 0, 0)), floatArrayOf(0.6f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, hh, fill); fill.shader = null
        }
        if (s.flash > 0.02f) { fill.color = Color.argb((110 * s.flash).toInt(), 255, 236, 200); c.drawRect(0f, 0f, w, hh, fill) }

        // Lock-on mark
        if (s.locked && s.lockVisible && !s.bossDead) {
            val pulse = 1f + 0.08f * sin(time * 6f)
            stroke.color = 0xDDFFC27A.toInt(); stroke.strokeWidth = 2.5f * d
            val r = 16 * d * pulse
            for (k in 0 until 4) {
                val a = k * 1.5708f + 0.785f
                c.drawLine(s.lockX + cos(a) * r, s.lockY + sin(a) * r, s.lockX + cos(a) * r * 0.55f, s.lockY + sin(a) * r * 0.55f, stroke)
            }
            fill.color = 0xDDFFC27A.toInt(); c.drawCircle(s.lockX, s.lockY, 3 * d, fill)
        }
        if (s.result != Hunt.RESULT_FAILED) {
            bars(c)
            boss(c)
            notes(c)
            intro(c)
            controls(c)
        }
        if (s.result == Hunt.RESULT_WON) won(c)
        if (s.result == Hunt.RESULT_FAILED) fallen(c)
    }

    private val shaders = HashMap<String, Shader>()

    private fun gradient(key: String, x0: Float, x1: Float, a: Int, b: Int): Shader =
        shaders.getOrPut(key) { LinearGradient(x0, 0f, x1, 0f, a, b, Shader.TileMode.CLAMP) }

    /** The knight's health (the part just lost lingers a moment), stamina, and the flasks left. */
    private fun bars(c: Canvas) {
        val x = 18 * d; val y = 16 * d
        val bw = min(200 * d, width * 0.25f)
        ghostHp += (s.hp - ghostHp) * 0.05f
        if (s.hp > ghostHp) ghostHp = s.hp
        frame(c, x, y, bw, 11 * d)
        fill.color = 0xCCE8B070.toInt()
        c.drawRect(x, y, x + bw * (ghostHp / Hunter.MAX_HP).coerceIn(0f, 1f), y + 11 * d, fill)
        fill.shader = gradient("hp", x, x + bw, 0xFF8A1A16.toInt(), 0xFFD8402E.toInt())
        c.drawRect(x, y, x + bw * (s.hp / Hunter.MAX_HP).coerceIn(0f, 1f), y + 11 * d, fill); fill.shader = null
        if (s.healing) { fill.color = 0x55FFD08A; c.drawRect(x, y, x + bw * (s.hp / Hunter.MAX_HP).coerceIn(0f, 1f), y + 11 * d, fill) }
        val y2 = y + 16 * d
        frame(c, x, y2, bw * 0.82f, 6 * d)
        val tired = s.stamina <= 0f
        fill.shader = if (tired) null else gradient("st", x, x + bw, 0xFF3E7A2E.toInt(), 0xFF8ACB5A.toInt())
        if (tired) fill.color = 0xFF8A3A2A.toInt()
        c.drawRect(x, y2, x + bw * 0.82f * (s.stamina / Hunter.MAX_STAMINA).coerceIn(0f, 1f), y2 + 6 * d, fill); fill.shader = null
        // Flasks: little amber vials
        for (k in 0 until Hunter.FLASKS) {
            val fx = x + 6 * d + k * 13 * d; val fy = y2 + 20 * d
            fill.color = if (k < s.flasks) 0xFFFFA84A.toInt() else 0x44FFFFFF
            rect.set(fx - 4 * d, fy - 3 * d, fx + 4 * d, fy + 6 * d); c.drawRoundRect(rect, 3 * d, 3 * d, fill)
            fill.color = if (k < s.flasks) 0xFFE8D8B0.toInt() else 0x33FFFFFF
            c.drawRect(fx - 1.5f * d, fy - 7 * d, fx + 1.5f * d, fy - 3 * d, fill)
        }
    }

    private fun frame(c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        fill.color = 0xAA0A0606.toInt()
        rect.set(x - 2 * d, y - 2 * d, x + w + 2 * d, y + h + 2 * d); c.drawRect(rect, fill)
        stroke.color = 0x99B89060.toInt(); stroke.strokeWidth = 1f * d
        c.drawRect(rect, stroke)
    }

    /** Kaelos's name and health across the top; the damage just dealt beside it. */
    private fun boss(c: Canvas) {
        if (!s.barShown || s.bossDead && s.resultT > 3f) return
        val w = width.toFloat()
        val bw = min(w * 0.4f, 340 * d)
        val x = w / 2 - bw / 2 + 20 * d; val y = 30 * d
        ghostBoss += (s.bossHp - ghostBoss) * 0.04f
        if (s.bossHp > ghostBoss) ghostBoss = s.bossHp
        serif.textSize = 13f * d; serif.textAlign = Paint.Align.LEFT; serif.letterSpacing = 0.08f
        serif.color = 0xFFF0E0C8.toInt()
        c.drawText("${Monster.NAME}, ${Monster.TITLE}", x, y - 6 * d, serif)
        serif.textAlign = Paint.Align.CENTER; serif.letterSpacing = 0f
        frame(c, x, y, bw, 8 * d)
        if (s.phase2) {
            val g = (0.5f + 0.5f * sin(System.nanoTime() / 1e9f * 4f))
            stroke.color = Color.argb((120 + 100 * g).toInt(), 255, 110, 40); stroke.strokeWidth = 1.5f * d
            rect.set(x - 3 * d, y - 3 * d, x + bw + 3 * d, y + 11 * d); c.drawRect(rect, stroke)
        }
        fill.color = 0xCCE8B070.toInt()
        c.drawRect(x, y, x + bw * (ghostBoss / Monster.MAX_HP).coerceIn(0f, 1f), y + 8 * d, fill)
        fill.shader = gradient("boss", x, x + bw, 0xFF6A0E0A.toInt(), 0xFFB8281C.toInt())
        c.drawRect(x, y, x + bw * (s.bossHp / Monster.MAX_HP).coerceIn(0f, 1f), y + 8 * d, fill); fill.shader = null
        if (s.comboDmg > 0f && s.comboT < 2.5f) {
            val a = (min(1f, (2.5f - s.comboT) / 0.5f) * 255).toInt()
            text.textSize = 12f * d; text.textAlign = Paint.Align.RIGHT; text.color = Color.argb(a, 255, 230, 200)
            c.drawText(s.comboDmg.toInt().toString(), x + bw, y - 6 * d, text)
            text.textAlign = Paint.Align.CENTER
        }
    }

    private fun notes(c: Canvas) {
        val w = width.toFloat()
        for (i in 0 until s.noteN) {
            val t = s.noteT[i]
            val a = (min(t / 0.2f, (3.2f - t) / 0.5f)).coerceIn(0f, 1f)
            val y = 72 * d + i * 24 * d
            val txt = s.notes[i] ?: continue
            serif.textSize = 15f * d
            val tw = serif.measureText(txt)
            fill.shader = LinearGradient(w / 2 - tw, 0f, w / 2 + tw, 0f, intArrayOf(0x00000000, Color.argb((140 * a).toInt(), 0, 0, 0), 0x00000000), null, Shader.TileMode.CLAMP)
            rect.set(w / 2 - tw, y - 16 * d, w / 2 + tw, y + 6 * d); c.drawRect(rect, fill); fill.shader = null
            serif.color = (s.noteColor[i] and 0x00FFFFFF) or ((255 * a).toInt() shl 24)
            c.drawText(txt, w / 2, y, serif)
        }
    }

    /** The dragon's name across the screen as it first roars. */
    private fun intro(c: Canvas) {
        val t = s.introCard
        if (t < 0f) return
        val a = (min(t / 0.5f, (4.2f - t) / 0.8f)).coerceIn(0f, 1f)
        val w = width.toFloat(); val y = height * 0.4f
        fill.shader = LinearGradient(0f, 0f, w, 0f, intArrayOf(0x00000000, Color.argb((160 * a).toInt(), 0, 0, 0), 0x00000000), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, y - 54 * d, w, y + 34 * d, fill); fill.shader = null
        serif.textSize = 50f * d; serif.letterSpacing = 0.32f
        serif.color = Color.argb((255 * a).toInt(), 245, 225, 200)
        c.drawText(Monster.NAME.uppercase(), w / 2, y, serif)
        fill.color = Color.argb((200 * a).toInt(), 200, 120, 70)
        c.drawRect(w / 2 - 140 * d, y + 8 * d, w / 2 + 140 * d, y + 9 * d, fill)
        serif.textSize = 15f * d; serif.letterSpacing = 0.45f
        serif.color = Color.argb((230 * a).toInt(), 235, 140, 80)
        c.drawText(Monster.TITLE.uppercase(), w / 2, y + 28 * d, serif)
        serif.letterSpacing = 0f
    }

    /** Victory: the words across a dimming screen, then a way on. */
    private fun won(c: Canvas) {
        val w = width.toFloat(); val hh = height.toFloat()
        val t = s.resultT
        val a = (min(t / 1.2f, 1f) * (if (t < 6f) 1f else 0.85f)).coerceIn(0f, 1f)
        if (t > 0.6f) {
            fill.shader = LinearGradient(0f, 0f, w, 0f, intArrayOf(0x00000000, Color.argb((150 * a).toInt(), 20, 10, 0), 0x00000000), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, hh * 0.38f - 52 * d, w, hh * 0.38f + 40 * d, fill); fill.shader = null
            serif.textSize = 40f * d; serif.letterSpacing = 0.2f
            serif.color = Color.argb((255 * a).toInt(), 255, 214, 130)
            c.drawText("THE EMBER DRAGON FALLS", w / 2, hh * 0.38f, serif)
            serif.textSize = 15f * d; serif.letterSpacing = 0.1f
            serif.color = Color.argb((220 * a).toInt(), 240, 225, 200)
            c.drawText("Kaelos is vanquished", w / 2, hh * 0.38f + 28 * d, serif)
            serif.letterSpacing = 0f
        }
        val bw = 180 * d; val bh = 42 * d
        finishRect.set(w / 2 - bw / 2, hh * 0.58f, w / 2 + bw / 2, hh * 0.58f + bh)
        if (t > 4f) {
            val k = min(1f, (t - 4f) / 0.5f)
            fill.color = Color.argb((210 * k).toInt(), 40, 22, 14); c.drawRect(finishRect, fill)
            stroke.color = Color.argb((255 * k).toInt(), 230, 180, 100); stroke.strokeWidth = 1.5f * d; c.drawRect(finishRect, stroke)
            serif.textSize = 16f * d; serif.color = Color.argb((255 * k).toInt(), 255, 240, 220)
            c.drawText("CONTINUE", finishRect.centerX(), finishRect.centerY() + 6 * d, serif)
        }
    }

    /** Death: the screen darkens to red-black and the words burn in. */
    private fun fallen(c: Canvas) {
        val w = width.toFloat(); val hh = height.toFloat()
        val t = s.resultT
        fill.color = Color.argb((min(1f, t / 1.6f) * 170).toInt(), 12, 2, 2); c.drawRect(0f, 0f, w, hh, fill)
        val a = ((t - 0.4f) / 1.4f).coerceIn(0f, 1f)
        if (a <= 0f) return
        fill.shader = LinearGradient(0f, 0f, w, 0f, intArrayOf(0x00000000, Color.argb((190 * a).toInt(), 0, 0, 0), 0x00000000), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, hh * 0.45f - 50 * d, w, hh * 0.45f + 22 * d, fill); fill.shader = null
        serif.textSize = 44f * d; serif.letterSpacing = 0.18f + 0.06f * a
        serif.color = Color.argb((255 * a).toInt(), 200, 40, 26)
        c.drawText("THE FLAME CLAIMS YOU", w / 2, hh * 0.45f, serif)
        serif.letterSpacing = 0f
    }

    // ------------------------------------------------------------------ the buttons and the stick

    private fun controls(c: Canvas) {
        val nowMs = System.currentTimeMillis()
        if (joyId >= 0) {
            fill.color = 0x33000000; c.drawCircle(joyCX, joyCY, 58 * d, fill)
            stroke.color = 0x88F2E6C8.toInt(); stroke.strokeWidth = 2f * d; c.drawCircle(joyCX, joyCY, 58 * d, stroke)
            fill.color = 0xAAF2E6C8.toInt(); c.drawCircle(joyX, joyY, 24 * d, fill)
        } else {
            stroke.color = 0x44F2E6C8; stroke.strokeWidth = 2f * d
            c.drawCircle(110 * d, height - 100 * d, 58 * d, stroke)
            text.textSize = 10f * d; text.color = 0x66F2E6C8; c.drawText("MOVE", 110 * d, height - 100 * d + 4 * d, text)
        }
        for (b in buttons) {
            val held = b.action == A_BLOCK && blockId >= 0
            val pressed = nowMs < b.pressedUntil || held
            val label = when (b.action) {
                A_ATTACK -> "ATTACK"; A_HEAVY -> "HEAVY"; A_ROLL -> "ROLL"; A_BLOCK -> "BLOCK"
                A_FLASK -> "FLASK"; A_LOCK -> if (s.locked) "LOCKED" else "LOCK"; else -> ""
            }
            val highlight = (b.action == A_LOCK && s.locked) || (b.action == A_BLOCK && s.blocking)
            val dim = b.action == A_FLASK && s.flasks <= 0
            fill.color = if (pressed) 0xCC6A3A22.toInt() else 0x8A140E0A.toInt()
            c.drawCircle(b.x, b.y, b.r, fill)
            stroke.color = if (highlight || pressed) 0xFFF2C66A.toInt() else if (dim) 0x55C8A870 else 0x99C8A870.toInt()
            stroke.strokeWidth = (if (highlight) 3f else 1.8f) * d
            c.drawCircle(b.x, b.y, b.r, stroke)
            drawIcon(c, b.action, b.x, b.y - (if (b.action == A_PAUSE) 0f else b.r * 0.18f), b.r * 0.42f, highlight, dim)
            if (label.isNotEmpty()) {
                text.textSize = (if (b.r > 40 * d) 11f else 9f) * d
                text.color = if (dim) 0x77F2E6C8 else 0xEEF2E6C8.toInt()
                c.drawText(label, b.x, b.y + b.r * 0.62f, text)
            }
            if (b.action == A_FLASK) {
                fill.color = if (s.flasks > 0) 0xFFC8782A.toInt() else 0xFF5A2A2A.toInt()
                c.drawCircle(b.x + b.r * 0.72f, b.y - b.r * 0.72f, 10 * d, fill)
                text.textSize = 11f * d; text.color = Color.WHITE
                c.drawText(s.flasks.toString(), b.x + b.r * 0.72f, b.y - b.r * 0.72f + 4 * d, text)
            }
        }
    }

    private fun drawIcon(c: Canvas, action: Int, cx: Float, cy: Float, sz: Float, hot: Boolean, dim: Boolean) {
        icon.color = if (hot) 0xFFFFE0A0.toInt() else if (dim) 0x66F2E6C8 else 0xEEF2E6C8.toInt()
        icon.strokeWidth = 2.2f * d
        when (action) {
            A_ATTACK -> {
                // A sword, point up and to the right
                c.drawLine(cx - sz * 0.7f, cy + sz * 0.7f, cx + sz * 0.9f, cy - sz * 0.9f, icon)
                c.drawLine(cx - sz * 0.9f, cy + sz * 0.2f, cx - sz * 0.2f, cy + sz * 0.9f, icon)
                c.drawLine(cx - sz * 0.75f, cy + sz * 0.75f, cx - sz, cy + sz, icon)
            }
            A_HEAVY -> {
                // A sword coming down onto a burst
                c.drawLine(cx, cy - sz, cx, cy + sz * 0.5f, icon)
                c.drawLine(cx - sz * 0.45f, cy - sz * 0.45f, cx + sz * 0.45f, cy - sz * 0.45f, icon)
                for (k in 0 until 5) { val a = 3.6f + k * 0.55f; c.drawLine(cx + cos(a) * sz * 0.55f, cy + sz * 0.8f + sin(a) * sz * 0.3f, cx + cos(a) * sz, cy + sz * 0.8f + sin(a) * sz * 0.6f, icon) }
            }
            A_BLOCK -> {
                // A heater shield
                path.reset(); path.moveTo(cx - sz * 0.85f, cy - sz * 0.8f); path.lineTo(cx + sz * 0.85f, cy - sz * 0.8f)
                path.lineTo(cx + sz * 0.85f, cy); path.quadTo(cx + sz * 0.7f, cy + sz * 0.7f, cx, cy + sz * 1.05f)
                path.quadTo(cx - sz * 0.7f, cy + sz * 0.7f, cx - sz * 0.85f, cy); path.close(); c.drawPath(path, icon)
                c.drawLine(cx, cy - sz * 0.8f, cx, cy + sz * 1.0f, icon)
            }
            A_ROLL -> { rect.set(cx - sz, cy - sz, cx + sz, cy + sz); c.drawArc(rect, 200f, 270f, false, icon); c.drawLine(cx + sz * 0.3f, cy - sz, cx + sz * 0.9f, cy - sz * 0.6f, icon) }
            A_FLASK -> { rect.set(cx - sz * 0.7f, cy - sz * 0.2f, cx + sz * 0.7f, cy + sz); c.drawOval(rect, icon); c.drawLine(cx, cy - sz * 0.2f, cx, cy - sz, icon); c.drawLine(cx - sz * 0.3f, cy - sz, cx + sz * 0.3f, cy - sz, icon) }
            A_LOCK -> { c.drawCircle(cx, cy, sz * 0.7f, icon); c.drawLine(cx - sz, cy, cx - sz * 0.4f, cy, icon); c.drawLine(cx + sz * 0.4f, cy, cx + sz, cy, icon); c.drawLine(cx, cy - sz, cx, cy - sz * 0.4f, icon) }
            A_PAUSE -> { c.drawLine(cx - sz * 0.4f, cy - sz * 0.6f, cx - sz * 0.4f, cy + sz * 0.6f, icon); c.drawLine(cx + sz * 0.4f, cy - sz * 0.6f, cx + sz * 0.4f, cy + sz * 0.6f, icon) }
        }
    }
}
