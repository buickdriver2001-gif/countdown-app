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
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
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

/**
 * The 3D hunt with its touch overlay, and the menus over it: the title, the camp (quest board, tent, forge), pause,
 * settings, how to play, results.
 */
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
    /** The full map (from the minimap or the pause menu), and whether Back from it returns to the pause menu. */
    private lateinit var mapPanel: View
    private lateinit var mapView: MapView
    private var mapFromPause = false
    private lateinit var settingsPanel: View
    private lateinit var howPanel: View
    private lateinit var resultPanel: View
    private lateinit var titleStats: TextView
    private lateinit var resultTitle: TextView
    private lateinit var resultSub: TextView
    private lateinit var resultList: LinearLayout
    private lateinit var campPanel: View
    private lateinit var boardPanel: View
    private lateinit var tentPanel: View
    private lateinit var forgePanel: View
    private lateinit var campStatus: TextView
    private lateinit var boardList: LinearLayout
    private lateinit var departInfo: TextView
    private lateinit var tentTabs: LinearLayout
    private lateinit var tentBody: LinearLayout
    private lateinit var smithLine: TextView
    private lateinit var forgeList: LinearLayout
    private val panels = ArrayList<View>()
    /** The quest picked on the board. */
    private var questSpecies = Species.VORRUN
    /** The tent's open tab (equipment, item box, meal, rest), and whether it was opened during a hunt. */
    private var tentTab = 0
    private var tentMidHunt = false
    /** The meal eaten in the tent this hunt (shown at once, before the hunt has taken it in). */
    private var mealThisHunt = -1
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
        hud.onTent = { runOnUiThread { openTentMidHunt() } }
        hud.onMap = { runOnUiThread { if (shown == null) openMap(false) } }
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
        fun add(v: View): View { root.addView(v); panels.add(v); return v }
        titlePanel = add(buildTitle())
        campPanel = add(buildCamp())
        boardPanel = add(buildBoard())
        tentPanel = add(buildTent())
        forgePanel = add(buildForge())
        pausePanel = add(buildPause())
        mapPanel = add(buildMap())
        settingsPanel = add(buildSettings())
        howPanel = add(buildHow())
        resultPanel = add(buildResult())
        game.equip(Gear.weapon(save.equipped))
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
            Hunt.E_BURST -> 70L to 180; Hunt.E_FORGED -> 60L to 120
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

    /** Sets out on the quest picked on the board, with the weapon equipped and the meal ordered (eaten as you leave). */
    private fun depart() {
        val sp = Species.byId(questSpecies)
        val w = Gear.weapon(save.equipped)
        val meal = save.meal
        save.meal = -1
        mealThisHunt = meal
        glView.queueEvent { game.startHunt(sp, w, meal) }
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

    /** The full map: the hunt waits while it's open. */
    private fun openMap(fromPause: Boolean) {
        if (game.mode != Hunt.MODE_HUNT) return
        game.paused = true
        hud.releaseAll()
        mapFromPause = fromPause
        mapView.refresh()
        show(mapPanel)
    }

    private fun closeMap() { if (mapFromPause) show(pausePanel) else resume() }

    private fun buildMap(): View {
        val frame = FrameLayout(this).apply { visibility = View.GONE; isClickable = true; isFocusable = true }
        mapView = MapView(this, renderer)
        frame.addView(mapView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(button("Back to the hunt", primary = true) { closeMap() },
            FrameLayout.LayoutParams(dp(196f), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.BOTTOM).apply { rightMargin = dp(16f); bottomMargin = dp(14f) })
        return frame
    }

    private fun toTitle() {
        glView.queueEvent { game.toTitle() }
        hud.active = false
        wantMusic = 0
        updateMusic()
        show(titlePanel)
    }

    /** To camp: from the title, after a hunt, or abandoning one. */
    private fun toCamp() {
        val w = Gear.weapon(save.equipped)
        glView.queueEvent { game.toCamp(game.target.species, w) }
        hud.active = false
        hud.releaseAll()
        tentMidHunt = false
        wantMusic = 0
        updateMusic()
        showCampHub()
    }

    private fun showResults() {
        if (shown === resultPanel) return
        val won = game.result == Hunt.RESULT_WON
        game.paused = true
        hud.active = false
        hud.releaseAll()
        val rewards = synchronized(renderer.hud) { renderer.hud.rewards }
        var newForge = false
        if (won) {
            val t = game.questT
            save.recordWin(game.target.species.id, t)
            if (save.best == 0f || t < save.best) save.best = t
            val before = forgeable()
            save.addToBox(rewards)
            newForge = forgeable() > before
        }
        resultTitle.text = if (won) "Quest complete" else "Quest failed"
        resultTitle.setTextColor(if (won) gold else 0xFFE08A6A.toInt())
        val mm = (game.questT / 60).toInt(); val ss = (game.questT % 60).toInt()
        resultSub.text = if (won) String.format("%s slain in %d:%02d · fainted %d time%s", game.target.species.display, mm, ss, game.hunter.faints, if (game.hunter.faints == 1) "" else "s")
                         else "You fainted three times."
        resultList.removeAllViews()
        if (won) {
            resultList.addView(text("REWARDS", 12f, gold).apply { letterSpacing = 0.15f; setPadding(0, dp(10f), 0, dp(2f)) })
            val counts = LinkedHashMap<String, Int>()
            for (r in rewards) counts[r] = (counts[r] ?: 0) + 1
            if (counts.isEmpty()) resultList.addView(text("Nothing carved this time.", 14f, soft))
            for ((k, v) in counts) {
                val r = Gear.rarity(k)
                resultList.addView(text((if (v > 1) "$k  ×$v" else k) + (if (r >= 3) "  · RARE" else ""), 15f, Gear.RARITY_COLOR[r.coerceIn(0, Gear.RARITY_COLOR.size - 1)]))
            }
            resultList.addView(text("Added to your item box.", 13f, soft).apply { setPadding(0, dp(8f), 0, 0) })
            if (newForge) resultList.addView(text("Tessa can forge something new from these.", 13f, gold).apply { setPadding(0, dp(4f), 0, 0) })
        }
        show(resultPanel)
        wantMusic = 0
        updateMusic()
    }

    /**
     * How much of the screen's resolution the 3D view draws at: at most 1920 pixels across (more can't be seen on a
     * phone, and costs battery), stepping down if the phone can't keep up. The controls on top always stay sharp.
     */
    /**
     * The share of the screen's pixels the 3D view draws at. A virtual phone (as used for testing) draws its 3D in
     * software, slowly: there it starts at the fewest pixels allowed, so the test is about the game, not the drawing.
     */
    private var renderScale = if (isVirtualPhone()) 0.4f else 1f

    private fun isVirtualPhone(): Boolean = try {
        Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish" || Build.FINGERPRINT.startsWith("generic") || Build.PRODUCT.startsWith("sdk_")
    } catch (_: Throwable) { false }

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
            mapPanel -> closeMap()
            settingsPanel, howPanel -> show(returnTo ?: titlePanel)
            resultPanel -> toCamp()
            campPanel -> toTitle()
            boardPanel, forgePanel -> showCampHub()
            tentPanel -> leaveTent()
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
        for (v in panels) v.visibility = if (v === p) View.VISIBLE else View.GONE
        shown = p
        // Full speed for the hunt itself; behind the camp's menus thirty frames a second; behind a menu over a
        // paused hunt (the pause menu, the map, the tent, the results) twelve
        renderer.maxFps = when {
            p == null -> 0
            game.mode == Hunt.MODE_HUNT -> 12
            else -> 30
        }
        if (p === titlePanel) refreshTitle()
        if (p === campPanel) refreshCamp()
    }

    private fun openFrom(from: View, p: View) { returnTo = from; show(p) }

    private fun refreshTitle() {
        val forged = save.owned().count { id -> Gear.STARTERS.none { it.id == id } }
        titleStats.text = if (save.wins > 0) String.format("Hunts won: %d · weapons forged: %d", save.wins, forged)
                          else "Beasts haunt the ruined castle. The guild needs a hunter."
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
        line(text("MONSTER HUNTS IN A RUINED CASTLE", 13f, 0xFFE6B48A.toInt()).apply { letterSpacing = 0.2f; maxWidth = dp(380f); setPadding(dp(2f), 0, 0, dp(6f)) })
        titleStats = text("", 13f, soft).apply { maxWidth = dp(340f); setPadding(dp(2f), 0, 0, dp(14f)) }
        line(titleStats)
        val bw = dp(260f)
        fun add(v: View) = col.addView(v, LinearLayout.LayoutParams(bw, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) })
        add(button("Enter camp", primary = true) { toCamp() })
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
        col.addView(button("Map") { openMap(true) })
        col.addView(button("How to play") { openFrom(pausePanel, howPanel) })
        col.addView(button("Settings") { openFrom(pausePanel, settingsPanel) })
        col.addView(button("Abandon the quest") { confirm("Abandon the quest?", "You'll return to camp. Nothing from this hunt is kept.", "Abandon") { toCamp() } })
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
        col.addView(card("Camp is where every hunt starts. Pick a quest on the quest board. In the tent: change your weapon, look through your item box, and order a meal for your next hunt. At the forge, Tessa makes weapons from the materials you bring back; the strongest need a rare part."))
        col.addView(card("Your quest: slay the monster on the quest board. There's no time limit, but faint three times and the quest fails. Other monsters roam the land too: they'll join a fight close by, and you can hunt them for their parts as well. Open the map (tap the minimap) to see where everything is. During a hunt, walk up to the tent in camp and press TENT to rest (health, stamina and potions back), eat if you haven't, or change weapon."))
        col.addView(card("The land: the castle courtyard, where camp is, and six more areas round it, numbered on the map: 2 Gate Meadow (out through the castle gate), 3 Whisperwood, 4 Mirefen, 5 Windswept Highlands, 6 Frost Hollow and 7 Ember Peak. Each monster has a home area and a nest, and roams from area to area; they come and go by the breaches in the castle walls (too big for the gate)."))
        col.addView(card("The minimap (top right) turns with your camera: you're the arrow in the middle, the monsters are the coloured discs, the quest's monster has a gold ring (pinned to the edge when it's further off). Tap the minimap, or Map in the pause menu, for the whole land: the hunt waits while the map is open."))
        col.addView(card("Move with the stick on the left (it appears where your thumb lands). Drag anywhere else on the right to turn the camera."))
        col.addView(card("LOCK: locks onto the monster's head. Tap again to move to the next part: neck, body, a wing, legs, tail. Hold LOCK to let go. The camera follows the part and your cuts aim for it. The mark turns orange on a weak point."))
        col.addView(card("The long sword. ATTACK: overhead slash, thrust, rising slash, round and round. Pull the stick back and ATTACK for a fade slash, cutting as you hop away. Every cut that lands fills your SPIRIT gauge."))
        col.addView(card("SPIRIT: spirit blade I, II, III, then the spirit roundslash. If the roundslash lands, your blade's level goes up (white, yellow, red) and every cut hits harder. You can switch from ATTACK into SPIRIT at any point in a combo."))
        col.addView(card("With a level on your blade, ATTACK straight after a roundslash or a counter is a spirit thrust. If it lands, ATTACK again for the helm breaker: you leap and come down on it, harder the higher your level. It spends one level."))
        col.addView(card("COUNTER: step back into a stance. If the monster strikes you in that moment, you're unharmed, your blade flashes straight back into it and your spirit gauge fills. Follow with SPIRIT for a roundslash. The buttons always show which cut comes next."))
        col.addView(card("ROLL to dodge (nothing can touch you for most of a roll, and you can roll again straight out of one). Roll just as a blow lands for a perfect dodge: time slows, your spirit gauge rises, and you get a moment to strike back. You can attack straight out of a roll."))
        col.addView(card("POTION heals you over a moment; your sword goes away while you drink. Health you just lost (the red part) comes back if you avoid being hit. Lightning paralyses you for a moment; fire burns and frost slows you for a while (a tag by your health bar shows it)."))
        col.addView(card("Where you cut matters. Enough damage breaks its head and tears its wings, and enough on the tail cuts it right off: each gives materials, sometimes a rare one. Hurt its legs and it falls: hit hard while it's down. A weapon's element (fire, thunder, ice) adds damage, much more against a monster weak to it."))
        col.addView(card("Five monsters, from easiest: Rukka, the Ember Beak (a jumpy bird wyvern that lobs burning oil); Ursak, the Frost Maw (a white-furred beast: swipes, frost slams, belly slides, rolling ice); Vorrun, the Pale Thunder; Bramok, the Stone Ram (a wingless brute with a stone crown and a club tail: its tremors stagger you); Kaelos, the Sky Flame (a great fire wyvern that flies, rains fireballs and dives with poisoned talons). The quest board shows what each is weak to."))
        col.addView(card("Vorrun, the Pale Thunder, is blind and finds you by smell: watch for it lifting its head to sniff, an opening. It bites, shoots its neck out long, swings its neck round at you when you're at its side, bumps you with its hip, charges, pounces, makes a big clumsy leap, and spits balls of lightning that roll in straight lines along the ground (sometimes three at once): step out of their line. When it crouches crackling, it's about to discharge all around itself: get clear, or roll through it. Angry, it's supercharged: fiercer, and its leap lands with a discharge. Tired, its charge only sputters."))
        col.addView(card("Hurt badly, a monster limps off to its nest to sleep (follow it on the map). Your first cut on a sleeping beast does double damage. When it falls, carve its body (three times) and its severed tail for materials, then return to camp."))
    }

    // ------------------------------------------------------------------ camp

    /** A camp menu down the left of the screen, the camp itself showing on the right; [back] pinned at the bottom. */
    private fun sidePanel(back: (() -> Unit)?, primary: Pair<String, () -> Unit>? = null, build: (LinearLayout) -> Unit): FrameLayout {
        val frame = FrameLayout(this).apply { visibility = View.GONE; isClickable = true; isFocusable = true }
        frame.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xEB0A0404.toInt(), 0xC00A0404.toInt(), 0x400A0404, 0x00000000))
        val width = sideWidth()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(14f), 0, dp(10f)) }
        build(col)
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(col, FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20f), 0, dp(8f), 0) }
        outer.addView(scroll, LinearLayout.LayoutParams(width, 0, 1f))
        if (back != null && primary != null) {
            // Back and the main action side by side, always in reach (never scrolled out of sight)
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button("Back") { back() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(4f) })
            row.addView(button(primary.first, primary = true) { primary.second() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(4f) })
            outer.addView(row, LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4f); bottomMargin = dp(10f) })
        } else if (back != null) outer.addView(button("Back") { back() }, LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4f); bottomMargin = dp(10f) })
        frame.addView(outer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START))
        return frame
    }

    private fun sideWidth() = min((resources.displayMetrics.widthPixels * 0.46f).toInt(), dp(400f)).coerceAtLeast(dp(250f))

    private fun sideHeading(s: String) = text(s, 26f, warm, serif = true).apply { letterSpacing = 0.12f }

    private fun label(s: String) = text(s, 12f, gold).apply { letterSpacing = 0.15f; setPadding(dp(2f), dp(12f), 0, dp(2f)) }

    /** A row: a title (in [color]), lines under it, and a word on the right; tappable when [onClick] is given. */
    private fun entry(title: CharSequence, sub: CharSequence?, color: Int, right: CharSequence?, rightColor: Int = soft,
                      selected: Boolean = false, onClick: (() -> Unit)?): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = when {
                selected -> box(0xD95A2416.toInt(), 0xFFF2C66A.toInt())
                onClick != null -> pressable(false)
                else -> box(0xB3181010.toInt(), 0x55C9A08C)
            }
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            minimumHeight = dp(48f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) }
            if (onClick != null) { isClickable = true; isFocusable = true; setOnClickListener { onClick() } }
        }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(text(title, 15f, color))
        if (sub != null) left.addView(text(sub, 12f, soft).apply { setLineSpacing(dp(2f).toFloat(), 1f) })
        row.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (right != null) row.addView(text(right, 13f, rightColor).apply { setPadding(dp(8f), 0, 0, 0); gravity = Gravity.END })
        row.contentDescription = title.toString()
        return row
    }

    private fun rarityColor(r: Int) = Gear.RARITY_COLOR[r.coerceIn(0, Gear.RARITY_COLOR.size - 1)]

    private fun titleCase(s: String) = s.lowercase().split(' ').joinToString(" ") { w -> if (w == "the" || w == "of") w else w.replaceFirstChar { it.uppercase() } }
        .replaceFirstChar { it.uppercase() }

    private fun weaponLine(w: WeaponDef): String {
        val elem = if (w.element == Gear.NONE) "" else " · ${Gear.ELEMENT_NAME[w.element]} ${w.elemValue}"
        return "${Gear.TYPE_NAME[w.type]} · Attack ${w.attack}$elem"
    }

    /** What a monster is weak to, in words. */
    private fun weakText(sp: Species): String {
        val parts = ArrayList<String>()
        for (e in 1..3) {
            val k = sp.weak[e]
            if (k >= 1.5f) parts.add("${Gear.ELEMENT_NAME[e].lowercase()} (very)") else if (k >= 1f) parts.add(Gear.ELEMENT_NAME[e].lowercase())
        }
        val none = (1..3).filter { sp.weak[it] <= 0f }.map { Gear.ELEMENT_NAME[it].lowercase() }
        var out = if (parts.isEmpty()) "nothing in particular" else parts.joinToString(", ")
        if (none.isNotEmpty()) out += "; ${none.joinToString(", ")} has no effect"
        return out
    }

    /** How many weapons could be forged right now (for "Tessa can forge something new"). */
    private fun forgeable() = Gear.WEAPONS.count { w -> w.type < Gear.READY_TYPES && Species.ALL.any { it.id == w.monster } && save.canForge(w) }

    private fun setView(v: Int) = glView.queueEvent { game.showCamp(v) }

    private fun showCampHub() { setView(Hunt.VIEW_CAMP); show(campPanel) }

    private fun buildCamp(): View = sidePanel(null) { col ->
        col.addView(sideHeading("Camp"))
        campStatus = text("", 13f, soft).apply { setLineSpacing(dp(2f).toFloat(), 1f); setPadding(dp(2f), dp(2f), 0, dp(6f)) }
        col.addView(campStatus)
        col.addView(button("Quest board", primary = true) { openBoard() })
        col.addView(button("Tent") { openTent(false) })
        col.addView(button("Forge") { openForge() })
        col.addView(button("How to play") { openFrom(campPanel, howPanel) })
        col.addView(button("Settings") { openFrom(campPanel, settingsPanel) })
        col.addView(button("Title screen") { toTitle() })
    }

    private fun refreshCamp() {
        val w = Gear.weapon(save.equipped)
        val meal = Gear.MEALS.getOrNull(save.meal)
        campStatus.text = "Weapon: ${w.name} (attack ${w.attack})\nMeal for the next hunt: ${meal?.name ?: "none yet (order one in the tent)"}"
    }

    // ---- the quest board

    private fun openBoard() { refreshBoard(); setView(Hunt.VIEW_BOARD); show(boardPanel) }

    private fun buildBoard(): View = sidePanel({ showCampHub() }, "Depart" to { depart() }) { col ->
        col.addView(sideHeading("Quest board"))
        col.addView(text("Pick a quest: no time limit, three faints.", 13f, soft).apply { setPadding(dp(2f), 0, 0, dp(2f)) })
        boardList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(boardList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        departInfo = text("", 13f, soft).apply { setLineSpacing(dp(2f).toFloat(), 1f); setPadding(dp(2f), dp(10f), 0, 0) }
        col.addView(departInfo)
    }

    private fun refreshBoard() {
        boardList.removeAllViews()
        if (Species.ALL.none { it.id == questSpecies }) questSpecies = Species.ALL[0].id
        for (sp in Species.ALL) {
            val stars = "★".repeat(sp.stars.coerceIn(0, 5)) + "☆".repeat((5 - sp.stars).coerceIn(0, 5))
            val wins = save.winsOf(sp.id); val best = save.bestOf(sp.id)
            val record = if (wins > 0) String.format("Slain %d time%s · best %d:%02d", wins, if (wins == 1) "" else "s", (best / 60).toInt(), (best % 60).toInt()) else "Not slain yet"
            boardList.addView(entry("${sp.display}, ${titleCase(sp.title)}", "${sp.about}\nWeak to: ${weakText(sp)}\n$record", warm, stars, gold,
                selected = sp.id == questSpecies) { questSpecies = sp.id; refreshBoard() })
        }
        val w = Gear.weapon(save.equipped)
        val meal = Gear.MEALS.getOrNull(save.meal)
        departInfo.text = "Taking: ${w.name} (${weaponLine(w)})\nMeal: ${meal?.let { "${it.name} (${it.about.lowercase()})" } ?: "none"}"
    }

    // ---- the tent

    private val tentTabNames = arrayOf("Equipment", "Item box", "Meal", "Rest")

    private fun openTent(midHunt: Boolean) {
        tentMidHunt = midHunt
        tentTab = 0
        refreshTent()
        if (!midHunt) setView(Hunt.VIEW_TENT)
        show(tentPanel)
    }

    /** TENT, by the tent in camp during a hunt: the hunt waits while you're inside. */
    private fun openTentMidHunt() {
        if (game.mode != Hunt.MODE_HUNT || shown != null || game.result != Hunt.RESULT_NONE) return
        game.paused = true
        hud.releaseAll()
        hud.active = false
        openTent(true)
    }

    private fun leaveTent() {
        if (tentMidHunt) {
            tentMidHunt = false
            show(null)
            game.paused = false
            hud.active = true
        } else showCampHub()
    }

    private fun buildTent(): View = sidePanel({ leaveTent() }) { col ->
        col.addView(sideHeading("Tent"))
        tentTabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(tentTabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4f) })
        tentBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tentBody, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun refreshTent() {
        tentTabs.removeAllViews()
        val tabs = if (tentMidHunt) 4 else 3
        for (i in 0 until tabs) {
            val tab = text(tentTabNames[i], 13f, if (i == tentTab) 0xFFFFFFFF.toInt() else soft).apply {
                gravity = Gravity.CENTER
                minHeight = dp(40f)
                setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
                background = if (i == tentTab) box(0xD95A2416.toInt(), 0xFFF2C66A.toInt(), 10f) else pressable(false)
                isClickable = true; isFocusable = true
                contentDescription = tentTabNames[i]
                setOnClickListener { if (tentTab != i) { tentTab = i; refreshTent() } }
            }
            tentTabs.addView(tab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (i > 0) leftMargin = dp(4f) })
        }
        // At camp the camera turns to the supply crate for the item box, and back to the tent otherwise
        if (!tentMidHunt) setView(if (tentTab == 1) Hunt.VIEW_BOX else Hunt.VIEW_TENT)
        tentBody.removeAllViews()
        when (tentTab) {
            0 -> tentEquipment()
            1 -> tentItems()
            2 -> tentMeal()
            else -> tentRest()
        }
    }

    private fun tentEquipment() {
        tentBody.addView(label("WEAPONS"))
        val own = save.owned()
        val eq = save.equipped
        for (w in Gear.WEAPONS) {
            if (w.id !in own || w.type >= Gear.READY_TYPES) continue
            val on = w.id == eq
            tentBody.addView(entry(w.name, weaponLine(w), rarityColor(w.rarity), if (on) "EQUIPPED" else "Equip", if (on) gold else soft, selected = on) {
                save.equipped = w.id
                glView.queueEvent { game.equip(w) }
                refreshTent()
            })
        }
        tentBody.addView(text("Tessa forges new weapons at the forge.", 12f, soft).apply { setPadding(dp(2f), dp(8f), 0, 0) })
    }

    private fun tentItems() {
        val box = save.box()
        if (box.isEmpty()) {
            tentBody.addView(text("Your item box is empty. Carve monsters and break their parts to fill it.", 13f, soft).apply { setPadding(dp(2f), dp(12f), 0, 0) })
            return
        }
        tentBody.addView(text(SpannableStringBuilder().apply {
            append("Rarity: ")
            for ((k, name) in listOf(1 to "common", 2 to "uncommon", 3 to "rare").withIndex()) {
                if (k > 0) append(" · ")
                val st = length; append(name.second); setSpan(ForegroundColorSpan(rarityColor(name.first)), st, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }, 12f, soft).apply { setPadding(dp(2f), dp(8f), 0, 0) })
        val listed = HashSet<String>()
        for (sp in listOf(Species.RUKKA, Species.URSAK, Species.VORRUN, Species.BRAMOK, Species.KAELOS)) {
            val mats = Gear.MATERIALS.filter { it.monster == sp && (box[it.name] ?: 0) > 0 }
            if (mats.isEmpty()) continue
            val who = Species.ALL.firstOrNull { it.id == sp }?.display ?: mats[0].name.substringBefore(' ')
            tentBody.addView(label(who.uppercase()))
            for (m in mats) {
                listed.add(m.name)
                tentBody.addView(entry(m.name, m.about, rarityColor(m.rarity), "×${box[m.name]}", warm, onClick = null))
            }
        }
        val other = box.keys.filter { it !in listed }
        if (other.isNotEmpty()) {
            tentBody.addView(label("OTHER"))
            for (k in other) tentBody.addView(entry(k, null, warm, "×${box[k]}", warm, onClick = null))
        }
    }

    private fun tentMeal() {
        if (tentMidHunt) {
            val eaten = if (game.meal >= 0) game.meal else mealThisHunt
            val ate = Gear.MEALS.getOrNull(eaten)
            tentBody.addView(text(if (ate != null) "You've eaten this hunt: ${ate.name}. One meal a hunt." else "Eat now: it lasts the rest of this hunt. One meal a hunt.", 13f, soft).apply { setPadding(dp(2f), dp(10f), 0, 0) })
            for ((i, ml) in Gear.MEALS.withIndex()) {
                val mine = ate != null && eaten == i
                val tap: (() -> Unit)? = if (ate != null) null else fun() {
                    mealThisHunt = i
                    glView.queueEvent { game.eatMeal(i) }
                    refreshTent()
                }
                tentBody.addView(entry(ml.name, ml.about, warm, if (mine) "EATEN" else if (ate == null) "Eat" else null, gold, selected = mine, onClick = tap))
            }
            return
        }
        tentBody.addView(text("Order a meal for your next hunt: you'll eat it as you set out, and it lasts the whole hunt.", 13f, soft).apply { setPadding(dp(2f), dp(10f), 0, 0) })
        for ((i, ml) in Gear.MEALS.withIndex()) {
            val mine = save.meal == i
            tentBody.addView(entry(ml.name, ml.about, warm, if (mine) "ORDERED" else "Order", if (mine) gold else soft, selected = mine) {
                save.meal = if (mine) -1 else i
                refreshTent()
            })
        }
    }

    private fun tentRest() {
        tentBody.addView(text("Rest a moment: your health and stamina come back, burns and chills wear off, and your potions are restocked to ${Hunter.POTIONS}. The hunt waits for you.", 13f, soft).apply {
            setLineSpacing(dp(2f).toFloat(), 1f); setPadding(dp(2f), dp(10f), 0, 0)
        })
        val status = text("", 13f, gold).apply { setPadding(dp(2f), dp(8f), 0, 0) }
        tentBody.addView(button("Rest a while", primary = true) {
            glView.queueEvent { game.restAtTent() }
            status.text = "Rested. Head back out when you're ready."
        })
        tentBody.addView(status)
    }

    // ---- the forge

    private val smithHello = arrayOf(
        "Back from the hunt? Let's see what you brought me.",
        "The forge is hot. What are we making today?",
        "Bring me the parts and I'll bring out the steel.",
        "That blade of yours could use some company.")
    private val smithDone = arrayOf(
        "There! Feel the balance on that.",
        "Careful, it bites. That's how you know it's good.",
        "One of my best. Bring it back in one piece!")
    private val smithRnd = java.util.Random()

    private fun openForge() {
        smithLine.text = smithHello[smithRnd.nextInt(smithHello.size)]
        refreshForge()
        setView(Hunt.VIEW_FORGE)
        show(forgePanel)
    }

    private fun buildForge(): View = sidePanel({ showCampHub() }) { col ->
        col.addView(sideHeading("Forge"))
        col.addView(text("TESSA · SMITH", 12f, gold).apply { letterSpacing = 0.15f; setPadding(dp(2f), 0, 0, 0) })
        smithLine = text("", 14f, 0xFFF2E6DA.toInt()).apply {
            setLineSpacing(dp(2f).toFloat(), 1f)
            background = box(0xB3181010.toInt(), 0x88F2C66A.toInt())
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
        }
        col.addView(smithLine, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) })
        forgeList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(forgeList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun refreshForge() {
        forgeList.removeAllViews()
        val own = save.owned(); val box = save.box(); val eq = save.equipped
        val good = 0xFF8AD86A.toInt(); val short = 0xFFE08A6A.toInt()
        for (sp in Species.ALL) {
            val list = Gear.WEAPONS.filter { it.monster == sp.id && it.type < Gear.READY_TYPES }
            if (list.isEmpty()) continue
            forgeList.addView(label("FROM ${sp.display.uppercase()}"))
            for (w in list) {
                val owned = w.id in own
                val sub = SpannableStringBuilder(weaponLine(w))
                if (w.from != null) sub.append("\nUpgrades your ${Gear.weapon(w.from).name}")
                if (!owned) {
                    sub.append("\n")
                    for ((k, need) in w.recipe.withIndex()) {
                        if (k > 0) sub.append(" · ")
                        val have = box[need.first] ?: 0
                        val st = sub.length
                        sub.append("${need.first} $have/${need.second}")
                        sub.setSpan(ForegroundColorSpan(if (have >= need.second) good else short), st, sub.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                val can = save.canForge(w)
                val right = when { w.id == eq -> "EQUIPPED"; owned -> "Equip"; can -> "Forge"; else -> null }
                forgeList.addView(entry(w.name, sub, rarityColor(w.rarity), right, if (can || w.id == eq) gold else soft, selected = w.id == eq) {
                    when {
                        owned -> {
                            save.equipped = w.id
                            glView.queueEvent { game.equip(w) }
                            smithLine.text = "Good choice. Take care of it out there."
                            refreshForge()
                        }
                        can -> confirmForge(w)
                        w.from != null && w.from !in own -> smithLine.text = "I'll need your ${Gear.weapon(w.from).name} to build this one on."
                        w.recipe.any { (box[it.first] ?: 0) < it.second && Gear.rarity(it.first) >= 3 } -> smithLine.text = "This one needs something rare. Keep an eye out when you carve and break parts."
                        else -> smithLine.text = "Not quite enough yet. Another hunt or two should do it."
                    }
                })
            }
        }
    }

    private fun confirmForge(w: WeaponDef) {
        val uses = w.recipe.joinToString(", ") { "${it.first} ×${it.second}" }
        val extra = if (w.from != null) "\n\nYour ${Gear.weapon(w.from).name} becomes the new weapon." else ""
        confirm("Forge ${w.name}?", "${weaponLine(w)}\n\nUses: $uses$extra", "Forge") {
            if (save.forge(w)) {
                glView.queueEvent { game.smithForge() }
                audio?.play(Hunt.E_FORGED, 1f)
                smithLine.text = smithDone[smithRnd.nextInt(smithDone.size)] + " (${w.name})"
                refreshForge()
            }
        }
    }

    private fun buildResult(): View = panel(220, null) { col ->
        resultTitle = heading("Quest complete")
        col.addView(resultTitle)
        resultSub = text("", 14f, soft).apply { gravity = Gravity.CENTER }
        col.addView(resultSub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        resultList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(resultList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(button("Return to camp", primary = true) { toCamp() })
        col.addView(button("Hunt again") { depart() })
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
