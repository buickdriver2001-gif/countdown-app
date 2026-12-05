package com.wildmark.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.media.AudioManager
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import kotlin.math.max
import kotlin.math.min

/** The 3D hunt with its touch overlay, and the menus over it (title, pause, settings, how to play, results). */
class MainActivity : Activity() {
    private lateinit var glView: GLSurfaceView
    private lateinit var hud: HudView
    private lateinit var renderer: GameRenderer
    private lateinit var save: Save
    private var audio: Sound? = null
    private val game = Hunt((System.nanoTime() % 100000).toInt())
    private val d by lazy { resources.displayMetrics.density }
    private fun dp(v: Float) = (v * d).toInt()

    private lateinit var titlePanel: View
    private lateinit var pausePanel: View
    private lateinit var settingsPanel: View
    private lateinit var howPanel: View
    private lateinit var resultPanel: View
    private lateinit var titleStats: TextView
    private lateinit var resultTitle: TextView
    private lateinit var resultSub: TextView
    private lateinit var resultList: LinearLayout
    private var shown: View? = null
    private var returnTo: View? = null
    private var wantMusic = 0

    private val warm = 0xFFF2E6DA.toInt()
    private val soft = 0xFFC9BDB4.toInt()
    private val gold = 0xFFF2C66A.toInt()

    private val vibrator: Vibrator? by lazy {
        try {
            if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java)?.defaultVibrator
            else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
        } catch (_: Exception) { null }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (App.crashFile(this).exists()) {
            startActivity(android.content.Intent(this, CrashActivity::class.java))
            finish()
            return
        }
        save = Save(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        renderer = GameRenderer(game)
        renderer.prepare()
        renderer.showNumbers = save.numbers
        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setEGLConfigChooser(SmoothConfigChooser())
            // Keep the castle on the graphics card while paused, so coming back is instant
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
        // A steady 60 frames a second keeps motion evenly paced
        if (Build.VERSION.SDK_INT >= 30) glView.holder.addCallback(object : android.view.SurfaceHolder.Callback {
            override fun surfaceCreated(h: android.view.SurfaceHolder) {
                try { h.surface.setFrameRate(60f, android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE) } catch (_: Throwable) {}
            }
            override fun surfaceChanged(h: android.view.SurfaceHolder, f: Int, w: Int, hh: Int) {}
            override fun surfaceDestroyed(h: android.view.SurfaceHolder) {}
        })
        hud = HudView(this, game, renderer)
        hud.onPause = { runOnUiThread { pauseGame() } }
        hud.onFinish = { runOnUiThread { showResults() } }
        hud.onFailed = { runOnUiThread { showResults() } }
        hud.onMusic = { which -> wantMusic = which; updateMusic() }
        val a = Sound(this)
        a.effectsOn = save.sound
        audio = a
        a.load()
        renderer.onEvent = { kind, vol -> onHuntEvent(kind, vol) }
        renderer.onSlow = { runOnUiThread { drawLighter() } }
        glView.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (r - l != oldR - oldL || b - t != oldB - oldT) applyRenderScale()
        }

        val root = FrameLayout(this)
        root.addView(glView)
        root.addView(hud)
        titlePanel = buildTitle().also { root.addView(it) }
        pausePanel = buildPause().also { root.addView(it) }
        settingsPanel = buildSettings().also { root.addView(it) }
        howPanel = buildHow().also { root.addView(it) }
        resultPanel = buildResult().also { root.addView(it) }
        setContentView(root)
        show(titlePanel)
        LaunchFade.attach(this, "WILDMARK") { renderer.firstFrameDone }
        window.decorView.post { hideBars() }
    }

    /** Sounds and vibration for what happens in the hunt (called from the drawing thread). */
    private fun onHuntEvent(kind: Int, vol: Float) {
        audio?.play(kind, vol)
        if (!save.vibration) return
        val (ms, amp) = when (kind) {
            Hunt.E_HIT -> 18L to 70; Hunt.E_HIT_WEAK -> 26L to 110; Hunt.E_COUNTER -> 60L to 200; Hunt.E_HURT -> 45L to 150
            Hunt.E_KNOCK -> 90L to 220; Hunt.E_ROAR -> 300L to 120; Hunt.E_BOOM -> 70L to 200; Hunt.E_BREAK, Hunt.E_TAILCUT -> 80L to 230
            Hunt.E_TOPPLE, Hunt.E_CRASH -> 110L to 200; Hunt.E_STOMP -> if (vol > 0.6f) 15L to 60 else return
            Hunt.E_SHOCK -> 220L to 140; Hunt.E_LAND -> 140L to 200; Hunt.E_DODGE -> 30L to 90
            Hunt.E_COMPLETE -> 160L to 180; else -> return
        }
        try { vibrator?.vibrate(VibrationEffect.createOneShot(ms, amp.coerceIn(1, 255))) } catch (_: Exception) {}
    }

    private fun updateMusic() {
        val a = audio ?: return
        val am = getSystemService(AudioManager::class.java)
        val other = try { am?.isMusicActive == true && !musicIsOurs } catch (_: Exception) { false }
        if (!save.music || other) { a.music(-1); musicIsOurs = false; return }
        a.music(wantMusic); musicIsOurs = true
    }
    private var musicIsOurs = false

    // ------------------------------------------------------------------ hunting

    private fun startHunt() {
        glView.queueEvent { game.startHunt() }
        save.hunts = save.hunts + 1
        show(null)
        hud.active = true
        wantMusic = 0
        updateMusic()
    }

    private fun pauseGame() {
        if (game.mode != Hunt.MODE_HUNT || shown != null) return
        game.paused = true
        hud.releaseAll()
        show(pausePanel)
    }

    private fun resume() {
        show(null)
        game.paused = false
        hud.active = true
    }

    private fun toTitle() {
        glView.queueEvent { game.toTitle() }
        hud.active = false
        wantMusic = 0
        updateMusic()
        show(titlePanel)
    }

    private fun showResults() {
        if (shown === resultPanel) return
        val won = game.result == Hunt.RESULT_WON
        game.paused = true
        hud.active = false
        hud.releaseAll()
        val rewards = synchronized(renderer.hud) { renderer.hud.rewards }
        if (won) {
            save.wins = save.wins + 1
            val t = game.questT
            if (save.best == 0f || t < save.best) save.best = t
            save.addToBox(rewards)
        }
        resultTitle.text = if (won) "Quest complete" else "Quest failed"
        resultTitle.setTextColor(if (won) gold else 0xFFE08A6A.toInt())
        val mm = (game.questT / 60).toInt(); val ss = (game.questT % 60).toInt()
        resultSub.text = if (won) String.format("Vorrun slain in %d:%02d · fainted %d time%s", mm, ss, game.hunter.faints, if (game.hunter.faints == 1) "" else "s")
                         else if (game.hunter.faints >= Hunt.MAX_FAINTS) "You fainted three times." else "Time ran out."
        resultList.removeAllViews()
        if (won) {
            resultList.addView(text("REWARDS", 12f, gold).apply { letterSpacing = 0.15f; setPadding(0, dp(10f), 0, dp(2f)) })
            val counts = LinkedHashMap<String, Int>()
            for (r in rewards) counts[r] = (counts[r] ?: 0) + 1
            if (counts.isEmpty()) resultList.addView(text("Nothing carved this time.", 14f, soft))
            for ((k, v) in counts) resultList.addView(text(if (v > 1) "$k  ×$v" else k, 15f))
            resultList.addView(text("MATERIALS BOX", 12f, gold).apply { letterSpacing = 0.15f; setPadding(0, dp(12f), 0, dp(2f)) })
            val box = save.box()
            resultList.addView(text(box.entries.joinToString("   ") { "${it.key} ${it.value}" }, 13f, soft))
        }
        show(resultPanel)
        wantMusic = 0
        updateMusic()
    }

    /**
     * How much of the screen's resolution the 3D view draws at: at most 1920 pixels across (more can't be seen on a
     * phone, and costs battery), stepping down if the phone can't keep up. The controls on top always stay sharp.
     */
    private var renderScale = 1f

    private fun applyRenderScale() {
        val w = glView.width; val h = glView.height
        if (w <= 0 || h <= 0) return
        renderer.hudW = w; renderer.hudH = h
        val s = min(1f, 1920f / max(w, h)) * renderScale
        if (s >= 0.999f) glView.holder.setSizeFromLayout()
        else glView.holder.setFixedSize((w * s).toInt().coerceAtLeast(2), (h * s).toInt().coerceAtLeast(2))
    }

    private fun drawLighter() {
        val w = glView.width; val h = glView.height
        if (w <= 0 || h <= 0) return
        // Never fewer than 640 pixels across
        val next = renderScale * 0.78f
        if (min(1f, 1920f / max(w, h)) * next * max(w, h) < 640f) return
        renderScale = next
        applyRenderScale()
    }

    override fun onPause() {
        super.onPause()
        if (game.mode == Hunt.MODE_HUNT && shown == null) { game.paused = true; runOnUiThread { pauseGame() } }
        audio?.music(-1)
        glView.onPause()
    }

    override fun onResume() {
        super.onResume()
        glView.onResume()
        updateMusic()
    }

    override fun onDestroy() {
        super.onDestroy()
        audio?.release()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when (shown) {
            null -> if (game.mode == Hunt.MODE_HUNT) pauseGame() else @Suppress("DEPRECATION") super.onBackPressed()
            pausePanel -> resume()
            settingsPanel, howPanel -> show(returnTo ?: titlePanel)
            resultPanel -> toTitle()
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    private fun hideBars() {
        if (Build.VERSION.SDK_INT < 30) return
        try {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } catch (_: Exception) {}
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    private fun confirm(title: String, message: String, yes: String, action: () -> Unit) {
        if (isFinishing) return
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title).setMessage(message)
            .setPositiveButton(yes) { _, _ -> action() }
            .setNegativeButton("Cancel", null)
            .create().apply { setCanceledOnTouchOutside(false); show() }
    }

    // ------------------------------------------------------------------ building blocks

    private fun text(s: CharSequence, sp: Float, color: Int = warm, serif: Boolean = false) = TextView(this).apply {
        text = s
        textSize = sp
        setTextColor(color)
        typeface = if (serif) Typeface.create(Typeface.SERIF, Typeface.NORMAL) else Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun box(fill: Int, edge: Int, radius: Float = 14f) = GradientDrawable().apply {
        cornerRadius = radius * d
        setColor(fill)
        setStroke(dp(1f).coerceAtLeast(1), edge)
    }

    private fun pressable(primary: Boolean) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), box(0xE66A4422.toInt(), 0xFFF2C66A.toInt()))
        addState(intArrayOf(), if (primary) box(0xD95A2416.toInt(), 0xFFE0A070.toInt()) else box(0xC7181010.toInt(), 0x80C9A08C.toInt()))
    }

    private fun button(label: String, primary: Boolean = false, onClick: () -> Unit) = text(label, 16f).apply {
        gravity = Gravity.CENTER
        minHeight = dp(44f)
        setPadding(dp(16f), dp(6f), dp(16f), dp(6f))
        background = pressable(primary)
        isClickable = true
        isFocusable = true
        contentDescription = label
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) }
    }

    private fun card(body: String): View = text(body, 14f, 0xFFE6DCD4.toInt()).apply {
        setLineSpacing(dp(3f).toFloat(), 1f)
        background = box(0xB3181010.toInt(), 0x55C9A08C)
        setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8f) }
    }

    private fun heading(s: String, color: Int = warm) = text(s, 26f, color, serif = true).apply {
        letterSpacing = 0.15f
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun columnWidth() = minOf(resources.displayMetrics.widthPixels - dp(32f), dp(440f))

    /** A menu over the hunt: only its own buttons do anything; with [back], its Back button stays pinned at the bottom. */
    private fun panel(alpha: Int, back: (() -> Unit)?, build: (LinearLayout) -> Unit): FrameLayout {
        val frame = FrameLayout(this).apply {
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setBackgroundColor(Color.argb(alpha, 12, 6, 6))
        }
        val width = columnWidth()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4f), dp(16f), dp(4f), dp(10f)) }
        build(col)
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(FrameLayout(this@MainActivity).apply { addView(col, FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)) })
        }
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        outer.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (back != null) {
            val bar = FrameLayout(this).apply { setPadding(0, dp(2f), 0, dp(10f)) }
            bar.addView(button("Back") { back() }, FrameLayout.LayoutParams(width - dp(8f), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
            outer.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        frame.addView(outer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return frame
    }

    private fun show(p: View?) {
        for (v in listOf(titlePanel, pausePanel, settingsPanel, howPanel, resultPanel)) v.visibility = if (v === p) View.VISIBLE else View.GONE
        shown = p
        if (p === titlePanel) refreshTitle()
    }

    private fun openFrom(from: View, p: View) { returnTo = from; show(p) }

    private fun refreshTitle() {
        val best = save.best
        titleStats.text = if (save.wins > 0) String.format("Hunts won: %d · best time %d:%02d", save.wins, (best / 60).toInt(), (best % 60).toInt())
                          else "A pale beast haunts the ruined castle. The guild needs a hunter."
    }

    // ------------------------------------------------------------------ menus

    private fun buildTitle(): View {
        val frame = FrameLayout(this).apply { visibility = View.GONE; isClickable = true; isFocusable = true }
        // Darker toward the left, where the title sits; the castle shows through on the right
        frame.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xCC0A0404.toInt(), 0x660A0404, 0x00000000))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(36f), dp(24f), dp(24f), dp(16f)) }
        // (Sized to their words, not stretched to the buttons' width: a stretched line would be cut off, not wrapped)
        fun line(v: TextView) = col.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        line(text("WILDMARK", 46f, 0xFFF5E1C8.toInt(), serif = true).apply { letterSpacing = 0.22f; maxLines = 1 })
        line(text("HUNT: VORRUN, THE PALE THUNDER", 13f, 0xFF9AC8F0.toInt()).apply { letterSpacing = 0.2f; maxWidth = dp(380f); setPadding(dp(2f), 0, 0, dp(6f)) })
        titleStats = text("", 13f, soft).apply { maxWidth = dp(340f); setPadding(dp(2f), 0, 0, dp(14f)) }
        line(titleStats)
        val bw = dp(260f)
        fun add(v: View) = col.addView(v, LinearLayout.LayoutParams(bw, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) })
        add(button("Begin the hunt", primary = true) { startHunt() })
        add(button("How to play") { openFrom(titlePanel, howPanel) })
        add(button("Settings") { openFrom(titlePanel, settingsPanel) })
        if (HubLink.installed(this)) add(button("Back to NEXUS") { HubLink.open(this) })
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(col) }
        frame.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START or Gravity.CENTER_VERTICAL))
        return frame
    }

    private fun buildPause(): View = panel(200, null) { col ->
        col.addView(heading("Paused"))
        col.addView(button("Keep hunting", primary = true) { resume() })
        col.addView(button("How to play") { openFrom(pausePanel, howPanel) })
        col.addView(button("Settings") { openFrom(pausePanel, settingsPanel) })
        col.addView(button("Abandon the quest") { confirm("Abandon the quest?", "You'll return to the title screen. Nothing from this hunt is kept.", "Abandon") { toTitle() } })
    }

    private fun buildSettings(): View = panel(220, { show(returnTo ?: titlePanel) }) { col ->
        col.addView(heading("Settings"))
        col.addView(switchRow("Sound effects", null, save.sound) { on -> save.sound = on; audio?.effectsOn = on })
        col.addView(switchRow("Music", "Stays off while other music or a video is playing", save.music) { on -> save.music = on; updateMusic() })
        col.addView(switchRow("Vibration", null, save.vibration) { on -> save.vibration = on })
        col.addView(switchRow("Damage numbers", "How hard each cut lands (orange: a weak spot)", save.numbers) { on -> save.numbers = on; renderer.showNumbers = on })
    }

    private fun switchRow(label: String, about: String?, initial: Boolean, changed: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pressable(false)
            setPadding(dp(14f), dp(8f), dp(10f), dp(8f))
            minimumHeight = dp(52f)
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8f) }
        }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(text(label, 15f))
        if (about != null) left.addView(text(about, 12f, soft))
        row.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = Switch(this).apply { isChecked = initial; contentDescription = label }
        sw.setOnCheckedChangeListener { _, on -> changed(on) }
        row.addView(sw, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        row.setOnClickListener { sw.isChecked = !sw.isChecked }
        return row
    }

    private fun buildHow(): View = panel(230, { show(returnTo ?: titlePanel) }) { col ->
        col.addView(heading("How to play"))
        col.addView(card("Your quest: slay Vorrun, the Pale Thunder, within 30 minutes. Faint three times and the quest fails. It prowls the courtyard of the ruined castle; step out of camp and it will notice you soon enough."))
        col.addView(card("Move with the stick on the left (it appears where your thumb lands). Drag anywhere else on the right to turn the camera."))
        col.addView(card("LOCK: locks onto Vorrun's head. Tap again to move to the next part: neck, body, a wing, legs, tail. Hold LOCK to let go. The camera follows the part and your cuts aim for it. The mark turns orange on a weak point: the head, the tail's pad, and the neck while it's stretched out."))
        col.addView(card("The long sword. ATTACK: overhead slash, thrust, rising slash, round and round. Pull the stick back and ATTACK for a fade slash, cutting as you hop away. Every cut that lands fills your SPIRIT gauge."))
        col.addView(card("SPIRIT: spirit blade I, II, III, then the spirit roundslash. If the roundslash lands, your blade's level goes up (white, yellow, red) and every cut hits harder. You can switch from ATTACK into SPIRIT at any point in a combo."))
        col.addView(card("With a level on your blade, ATTACK straight after a roundslash or a counter is a spirit thrust. If it lands, ATTACK again for the helm breaker: you leap and come down on it, harder the higher your level. It spends one level."))
        col.addView(card("COUNTER: step back into a stance. If Vorrun strikes you in that moment, you're unharmed, your blade flashes straight back into it and your spirit gauge fills. Follow with SPIRIT for a roundslash. The buttons always show which cut comes next."))
        col.addView(card("ROLL to dodge (nothing can touch you for most of a roll, and you can roll again straight out of one). Roll just as a blow lands for a perfect dodge: time slows, your spirit gauge rises, and you get a moment to strike back. You can attack straight out of a roll."))
        col.addView(card("POTION heals you over a moment; your sword goes away while you drink. Health you just lost (the red part) comes back if you avoid being hit. Its lightning paralyses you for a moment, so don't get caught twice."))
        col.addView(card("Where you cut matters. Enough damage tears open its head and its wings, and enough on the tail cuts it right off. Hurt its legs and it falls: hit hard while it's down."))
        col.addView(card("Vorrun is blind and finds you by smell: watch for it lifting its head to sniff, an opening. It bites, shoots its neck out long, swings its neck round at you when you're at its side, bumps you with its hip, charges, pounces, makes a big clumsy leap, and spits balls of lightning that roll in straight lines along the ground (sometimes three at once): step out of their line. When it crouches crackling, it's about to discharge all around itself: get clear, or roll through it. Angry, it's supercharged: fiercer, and its leap lands with a discharge. Tired, its charge only sputters."))
        col.addView(card("Hurt badly, it limps to the keep doors to sleep. Your first cut on a sleeping beast does double damage. When it falls, carve its body (three times) and its severed tail for materials, then return to camp."))
    }

    private fun buildResult(): View = panel(220, null) { col ->
        resultTitle = heading("Quest complete")
        col.addView(resultTitle)
        resultSub = text("", 14f, soft).apply { gravity = Gravity.CENTER }
        col.addView(resultSub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        resultList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(resultList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(button("Hunt again", primary = true) { startHunt() })
        col.addView(button("Title screen") { toTitle() })
    }
}

/**
 * Picks the best screen setup the phone offers: smoothed edges and a precise depth buffer when available, falling
 * back step by step to exactly what Android would choose by default.
 */
private class SmoothConfigChooser : GLSurfaceView.EGLConfigChooser {
    private val es2 = 4

    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        for ((samples, depth) in listOf(4 to 24, 4 to 16, 0 to 24, 0 to 16)) {
            val attrs = ArrayList<Int>()
            attrs += listOf(EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_DEPTH_SIZE, depth, EGL10.EGL_RENDERABLE_TYPE, es2)
            if (samples > 0) attrs += listOf(EGL10.EGL_SAMPLE_BUFFERS, 1, EGL10.EGL_SAMPLES, samples)
            attrs += EGL10.EGL_NONE
            pick(egl, display, attrs.toIntArray()) { c ->
                attr(egl, display, c, EGL10.EGL_RED_SIZE) == 8 && attr(egl, display, c, EGL10.EGL_GREEN_SIZE) == 8 &&
                    attr(egl, display, c, EGL10.EGL_BLUE_SIZE) == 8 && attr(egl, display, c, EGL10.EGL_ALPHA_SIZE) == 0 &&
                    attr(egl, display, c, EGL10.EGL_DEPTH_SIZE) >= depth
            }?.let { return it }
        }
        return pick(egl, display, intArrayOf(EGL10.EGL_DEPTH_SIZE, 16, EGL10.EGL_RENDERABLE_TYPE, es2, EGL10.EGL_NONE)) { true }
            ?: throw IllegalArgumentException("No usable screen setup")
    }

    private fun pick(egl: EGL10, display: EGLDisplay, attrs: IntArray, ok: (EGLConfig) -> Boolean): EGLConfig? {
        val num = IntArray(1)
        if (!egl.eglChooseConfig(display, attrs, null, 0, num) || num[0] <= 0) return null
        val cfgs = arrayOfNulls<EGLConfig>(num[0])
        if (!egl.eglChooseConfig(display, attrs, cfgs, num[0], num)) return null
        return cfgs.firstOrNull { it != null && ok(it) }
    }

    private fun attr(egl: EGL10, d: EGLDisplay, c: EGLConfig, a: Int): Int {
        val v = IntArray(1)
        return if (egl.eglGetConfigAttrib(d, c, a, v)) v[0] else 0
    }
}
