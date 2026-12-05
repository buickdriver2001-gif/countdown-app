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

/** The 3D duel with its touch overlay, and the menus over it (title, pause, settings, how to play, results). */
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
    private lateinit var retryButton: TextView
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
        renderer.showNumbers = save.numbers
        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setEGLConfigChooser(SmoothConfigChooser())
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
            Hunt.E_HIT -> 18L to 70; Hunt.E_HIT_WEAK -> 26L to 110; Hunt.E_BLOCK -> 40L to 150; Hunt.E_GUARDBREAK -> 120L to 230
            Hunt.E_HURT -> 45L to 150; Hunt.E_KNOCK -> 90L to 220; Hunt.E_ROAR -> 300L to 120; Hunt.E_BOOM -> 70L to 200
            Hunt.E_BREAK, Hunt.E_TAILCUT -> 80L to 230; Hunt.E_TOPPLE, Hunt.E_CRASH -> 110L to 200; Hunt.E_LAND -> 140L to 200
            Hunt.E_STOMP -> if (vol > 0.6f) 15L to 60 else return; Hunt.E_DIE -> 200L to 160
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
        val t = game.fightT
        val mm = (t / 60).toInt(); val ss = (t % 60).toInt()
        val used = Hunter.FLASKS - game.hunter.flasks
        resultList.removeAllViews()
        if (won) {
            save.wins = save.wins + 1
            val newBest = save.best == 0f || t < save.best
            if (newBest) save.best = t
            resultTitle.text = "Victory"
            resultTitle.setTextColor(gold)
            resultSub.text = String.format("Kaelos fell in %d:%02d · %d flask%s drunk", mm, ss, used, if (used == 1) "" else "s")
            if (newBest) resultList.addView(text("A new best time", 13f, gold).apply { gravity = Gravity.CENTER; setPadding(0, dp(6f), 0, 0) })
            val parts = ArrayList<String>()
            if (game.mon.headBroken) parts += "horns shattered"
            if (game.mon.tailCut) parts += "tail severed"
            val torn = game.mon.wingTorn.count { it }
            if (torn > 0) parts += if (torn == 2) "both wings torn" else "a wing torn"
            if (parts.isNotEmpty()) resultList.addView(text(parts.joinToString(" · ").replaceFirstChar { it.uppercase() }, 13f, soft).apply { gravity = Gravity.CENTER; setPadding(0, dp(4f), 0, 0) })
        } else {
            resultTitle.text = "You have fallen"
            resultTitle.setTextColor(0xFFE0604A.toInt())
            val left = (game.mon.hp / Monster.MAX_HP * 100).toInt().coerceIn(1, 100)
            resultSub.text = String.format("%d:%02d against the dragon · Kaelos has %d%% of its strength left", mm, ss, left)
            resultList.addView(text(hint(), 13f, soft).apply { gravity = Gravity.CENTER; setPadding(0, dp(8f), 0, 0) })
        }
        retryButton.text = if (won) "Fight again" else "Rise again"
        show(resultPanel)
        wantMusic = 0
        updateMusic()
    }

    /** One piece of advice after a death, chosen by what did the most harm. */
    private fun hint(): String {
        val by = game.dmgBy
        var worst = 0
        for (i in by.indices) if (by[i] > by[worst]) worst = i
        return when (worst - 1) {
            Monster.FIRE, Monster.FIRE3, Monster.HOP_FIRE -> "Its fireballs burst where they land: roll sideways as it spits, and never block fire for long."
            Monster.BREATH -> "When its chest glows it's drawing breath: get behind it or out to the side before the flames come."
            Monster.CHARGE -> "It charges in a straight line: roll aside late, or lure it into a column to daze it."
            Monster.SPIN, Monster.HIP -> "Behind it isn't safe for long: it whips its tail round and slams its hip. Watch it coil first."
            Monster.FLY -> "In the air it dives or rains fire: keep moving, and roll the moment it drops toward you."
            Monster.POUNCE -> "It leaps at you from a distance: roll forward under it as it comes down."
            else -> "Your shield holds only while you have stamina. Strike once or twice, then be ready to roll."
        }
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
        titleStats.text = if (save.wins > 0) String.format("Victories: %d · best time %d:%02d · attempts: %d", save.wins, (best / 60).toInt(), (best % 60).toInt(), save.hunts)
                          else if (save.hunts > 0) String.format("Attempts: %d. The dragon still holds the castle.", save.hunts)
                          else "A dragon has taken the old castle. No knight has come back."
    }

    // ------------------------------------------------------------------ menus

    private fun buildTitle(): View {
        val frame = FrameLayout(this).apply { visibility = View.GONE; isClickable = true; isFocusable = true }
        // Darker toward the left, where the title sits; the castle shows through on the right
        frame.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xCC0A0404.toInt(), 0x660A0404, 0x00000000))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(36f), dp(24f), dp(24f), dp(16f)) }
        col.addView(text("WILDMARK", 46f, 0xFFF5E1C8.toInt(), serif = true).apply { letterSpacing = 0.22f })
        col.addView(text("KAELOS, THE EMBER DRAGON", 13f, 0xFFE68C5A.toInt()).apply { letterSpacing = 0.2f; setPadding(dp(2f), 0, 0, dp(6f)) })
        titleStats = text("", 13f, soft).apply { setPadding(dp(2f), 0, 0, dp(14f)) }
        col.addView(titleStats)
        val bw = dp(260f)
        fun add(v: View) = col.addView(v, LinearLayout.LayoutParams(bw, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) })
        add(button("Enter the courtyard", primary = true) { startHunt() })
        add(button("How to play") { openFrom(titlePanel, howPanel) })
        add(button("Settings") { openFrom(titlePanel, settingsPanel) })
        if (HubLink.installed(this)) add(button("Back to NEXUS") { HubLink.open(this) })
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(col) }
        frame.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START or Gravity.CENTER_VERTICAL))
        return frame
    }

    private fun buildPause(): View = panel(200, null) { col ->
        col.addView(heading("Paused"))
        col.addView(button("Keep fighting", primary = true) { resume() })
        col.addView(button("How to play") { openFrom(pausePanel, howPanel) })
        col.addView(button("Settings") { openFrom(pausePanel, settingsPanel) })
        col.addView(button("Leave the fight") { confirm("Leave the fight?", "You'll return to the title screen.", "Leave") { toTitle() } })
    }

    private fun buildSettings(): View = panel(220, { show(returnTo ?: titlePanel) }) { col ->
        col.addView(heading("Settings"))
        col.addView(switchRow("Sound effects", null, save.sound) { on -> save.sound = on; audio?.effectsOn = on })
        col.addView(switchRow("Music", "Stays off while other music or a video is playing", save.music) { on -> save.music = on; updateMusic() })
        col.addView(switchRow("Vibration", null, save.vibration) { on -> save.vibration = on })
        col.addView(switchRow("Damage counter", "The damage you've just dealt, beside the dragon's health bar", save.numbers) { on -> save.numbers = on; renderer.showNumbers = on })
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
        col.addView(card("A dragon has taken the ruined castle. You have a sword, a shield, six flasks and your wits. Slay Kaelos, or fall trying."))
        col.addView(card("Move with the stick on the left (it appears where your thumb lands). Drag on the right side of the screen to turn the camera. LOCK keeps the camera, and you, facing the dragon."))
        col.addView(card("ATTACK: tap for a chain of three cuts (a slash, a backhand, then an overhead). HEAVY: a leaping smash with all your weight, slow but strong. Every swing, roll and blocked blow costs stamina (the green bar); it comes back when you stop."))
        col.addView(card("BLOCK: hold to raise your shield. Blows from the front cost stamina instead of health; with no stamina left your guard breaks and you reel. Fire partly burns through. ROLL to dodge through attacks: you can't be hurt mid-roll."))
        col.addView(card("FLASK: drink to heal (you move slowly while drinking, so pick your moment). You have six."))
        col.addView(card("The head takes the most damage. Enough on the head shatters its horns, enough on a wing tears it, enough on the tail cuts it off, and enough on its legs knocks it down: hit hard while it's down. It can be lured into a column when it charges."))
        col.addView(card("Kaelos bites, whips its tail, slams its hip, charges, pounces, spits fireballs, and when its chest glows, sweeps the ground with fire. It takes to the air to dive or rain fire. Its roar stops you in your tracks unless your shield is up. Hurt it badly enough and it becomes enraged: faster, fiercer, burning."))
    }

    private fun buildResult(): View = panel(220, null) { col ->
        resultTitle = heading("Quest complete")
        col.addView(resultTitle)
        resultSub = text("", 14f, soft).apply { gravity = Gravity.CENTER }
        col.addView(resultSub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        resultList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(resultList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        retryButton = button("Rise again", primary = true) { startHunt() }
        col.addView(retryButton)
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
