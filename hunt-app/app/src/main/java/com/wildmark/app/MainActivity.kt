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
import android.widget.HorizontalScrollView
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
 * The 3D hunt with its touch overlay, and the menus over it: the title, the camp (quest board, tent, forge, grill,
 * trader, courier cat, challenge board, training yard), pause, settings, how to play, results.
 */
class MainActivity : Activity() {
    private lateinit var glView: GLSurfaceView
    private lateinit var hud: HudView
    private lateinit var renderer: GameRenderer
    private lateinit var save: Save
    /** Gold, the tent's upgrades, the challenge board and the courier cat's gifts (kept in [save]). */
    private lateinit var wallet: Wallet
    private val rng = kotlin.random.Random(System.nanoTime())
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
    private lateinit var grillPanel: View
    private lateinit var grillList: LinearLayout
    private lateinit var traderPanel: View
    private lateinit var traderLine: TextView
    private lateinit var traderGold: TextView
    private lateinit var traderList: LinearLayout
    private lateinit var catPanel: View
    private lateinit var catLine: TextView
    private lateinit var catList: LinearLayout
    private lateinit var challengePanel: View
    private lateinit var challengeList: LinearLayout
    private lateinit var challengeNote: TextView
    private lateinit var trainPausePanel: View
    /** The camp's buttons whose words change (gifts waiting, jobs ready to claim). */
    private lateinit var catButton: TextView
    private lateinit var challengeButton: TextView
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
        wallet = Wallet(save)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        renderer = GameRenderer(game)
        renderer.prepare()
        renderer.showNumbers = save.numbers
        renderer.detailed = save.detailed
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
        hud.layout = ControlLayout.decode(save.str("controls"))
        hud.onEditDone = { runOnUiThread { save.putStr("controls", hud.layout.encode()); show(settingsPanel) } }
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
        grillPanel = add(buildGrill())
        traderPanel = add(buildTrader())
        catPanel = add(buildCat())
        challengePanel = add(buildChallenges())
        pausePanel = add(buildPause())
        trainPausePanel = add(buildTrainPause())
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

    /** Sets out on the quest picked on the board, with the weapon equipped, the tent's upgrades and the meal cooked (eaten as you leave). */
    private fun depart() {
        val sp = Species.byId(questSpecies)
        val w = Gear.weapon(save.equipped)
        val meal = save.meal
        save.meal = -1
        mealThisHunt = meal
        val kit = Loadout(wallet.bonusHp, wallet.plating, wallet.speed, wallet.wind)
        glView.queueEvent { game.startHunt(sp, w, meal, kit) }
        save.hunts = save.hunts + 1
        show(null)
        hud.active = true
        wantMusic = 0
        updateMusic()
    }

    private fun pauseGame() {
        val train = game.mode == Hunt.MODE_TRAIN
        if ((game.mode != Hunt.MODE_HUNT && !train) || shown != null || hud.editing) return
        game.paused = true
        hud.releaseAll()
        show(if (train) trainPausePanel else pausePanel)
    }

    /** Into the training yard by the camp with the weapon equipped: no monsters, no clock, a post to cut at. */
    private fun enterTraining() {
        val w = Gear.weapon(save.equipped)
        glView.queueEvent { game.toTraining(w) }
        show(null)
        hud.active = true
        wantMusic = 0
        updateMusic()
    }

    /** Back from the field to camp, keeping what's been carved (the quest is left unfinished). */
    private fun returnFromField() {
        showResults(returned = true)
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

    /**
     * The hunt's end: won (the quest's gold and everything carved), failed (three faints: what was carved is lost) or
     * [returned] to camp early (the quest unfinished, the carving kept). Each counts toward the challenge board, and
     * the courier cat may turn up with something.
     */
    private fun showResults(returned: Boolean = false) {
        if (shown === resultPanel) return
        val won = !returned && game.result == Hunt.RESULT_WON
        val failed = !returned && !won
        game.paused = true
        hud.active = false
        hud.releaseAll()
        // (the hunt is paused: nothing is being added to what was carved while it's read)
        val rewards: List<String> = if (returned) ArrayList(game.rewards) else synchronized(renderer.hud) { renderer.hud.rewards }
        // (what this hunt did, read once: the drawing thread has stopped changing it while paused)
        val stats = game.stats
        var newForge = false
        var questGold = 0
        if (won) {
            val t = game.questT
            save.recordWin(game.target.species.id, t)
            if (save.best == 0f || t < save.best) save.best = t
            questGold = Economy.questGold(game.target.species.id)
            wallet.gold = wallet.gold + questGold
        }
        if (!failed) {
            val before = forgeable()
            save.addToBox(rewards)
            newForge = forgeable() > before
        } else stats.items.clear()
        // The challenge board's jobs, and the courier cat's gifts
        val readyBefore = wallet.challenges(rng).count { it.second >= it.first.count }
        val giftsBefore = wallet.gifts().size
        try { wallet.record(stats, rng); wallet.giftsFor(stats, game.questT.toInt(), rng) } catch (_: Exception) {}
        val readyNow = wallet.challenges(rng).count { it.second >= it.first.count }
        val giftsNow = wallet.gifts().size
        resultTitle.text = when { won -> "Quest complete"; returned -> "Back at camp"; else -> "Quest failed" }
        resultTitle.setTextColor(if (failed) 0xFFE08A6A.toInt() else gold)
        val mm = (game.questT / 60).toInt(); val ss = (game.questT % 60).toInt()
        resultSub.text = when {
            won -> String.format("%s slain in %d:%02d · fainted %d time%s", game.target.species.display, mm, ss, game.hunter.faints, if (game.hunter.faints == 1) "" else "s")
            returned -> String.format("The quest is left unfinished (%d:%02d out in the field). You keep what you carved.", mm, ss)
            else -> "You fainted three times. What you carved this hunt is lost."
        }
        resultList.removeAllViews()
        if (!failed) {
            resultList.addView(text(if (won) "REWARDS" else "BROUGHT BACK", 12f, gold).apply { letterSpacing = 0.15f; setPadding(0, dp(10f), 0, dp(2f)) })
            if (questGold > 0) resultList.addView(text("$questGold gold  · quest reward", 15f, gold))
            val counts = LinkedHashMap<String, Int>()
            for (r in rewards) counts[r] = (counts[r] ?: 0) + 1
            if (counts.isEmpty()) resultList.addView(text("Nothing carved this time.", 14f, soft))
            for ((k, v) in counts) {
                val r = Gear.rarity(k)
                resultList.addView(text((if (v > 1) "$k  ×$v" else k) + (if (r >= 3) "  · RARE" else ""), 15f, Gear.RARITY_COLOR[r.coerceIn(0, Gear.RARITY_COLOR.size - 1)]))
            }
            if (counts.isNotEmpty()) resultList.addView(text("Added to your item box.", 13f, soft).apply { setPadding(0, dp(8f), 0, 0) })
            if (newForge) resultList.addView(text("Tessa can forge something new from these.", 13f, gold).apply { setPadding(0, dp(4f), 0, 0) })
        }
        if (readyNow > readyBefore) resultList.addView(text("A challenge is done: claim its gold at the challenge board.", 13f, gold).apply { setPadding(0, dp(6f), 0, 0) })
        if (giftsNow > giftsBefore) resultList.addView(text("Pip the courier cat has something for you.", 13f, gold).apply { setPadding(0, dp(4f), 0, 0) })
        resultList.addView(text("Gold: ${goldText(wallet.gold)}", 13f, soft).apply { setPadding(0, dp(8f), 0, 0) })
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
        if ((game.mode == Hunt.MODE_HUNT || game.mode == Hunt.MODE_TRAIN) && shown == null && !hud.editing) { game.paused = true; runOnUiThread { pauseGame() } }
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
            null -> if (hud.editing) hud.stopEditing() else if (game.mode == Hunt.MODE_HUNT || game.mode == Hunt.MODE_TRAIN) pauseGame() else @Suppress("DEPRECATION") super.onBackPressed()
            pausePanel, trainPausePanel -> resume()
            mapPanel -> closeMap()
            settingsPanel, howPanel -> show(returnTo ?: titlePanel)
            resultPanel -> toCamp()
            campPanel -> toTitle()
            boardPanel, forgePanel, grillPanel, traderPanel, catPanel, challengePanel -> showCampHub()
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

    /** A message with just OK. */
    private fun confirmInfo(title: String, message: String) {
        if (isFinishing) return
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title).setMessage(message)
            .setPositiveButton("OK", null)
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
            p == null && hud.editing -> 30
            p == null -> 0
            game.mode == Hunt.MODE_HUNT || game.mode == Hunt.MODE_TRAIN -> 12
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
        // The quick switch between the two looks (see it change behind the menu)
        lookPause = button(lookLabel()) { setLook(!save.detailed) }.also { it.contentDescription = "Switch the look"; col.addView(it) }
        col.addView(button("Return to camp") {
            confirm("Return to camp?", "The quest is left unfinished, but you keep everything you've carved so far.", "Return") { returnFromField() }
        })
    }

    private fun buildTrainPause(): View = panel(200, null) { col ->
        col.addView(heading("Training yard"))
        col.addView(button("Keep training", primary = true) { resume() })
        col.addView(button("How to play") { openFrom(trainPausePanel, howPanel) })
        col.addView(button("Settings") { openFrom(trainPausePanel, settingsPanel) })
        col.addView(button("Leave the training yard") { toCamp() })
    }

    private fun buildSettings(): View = panel(220, { show(returnTo ?: titlePanel) }) { col ->
        col.addView(heading("Settings"))
        col.addView(switchRow("Sound effects", null, save.sound) { on -> save.sound = on; audio?.effectsOn = on })
        col.addView(switchRow("Music", "Stays off while other music or a video is playing", save.music) { on -> save.music = on; updateMusic() })
        col.addView(switchRow("Vibration", null, save.vibration) { on -> save.vibration = on })
        col.addView(switchRow("Damage numbers", "How hard each cut lands (orange: a weak spot)", save.numbers) { on -> save.numbers = on; renderer.showNumbers = on })
        col.addView(label("GRAPHICS"))
        lookRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(lookRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) })
        col.addView(text("Detailed: smoother shapes, richer light and real shadows. Classic: the original look, lighter on the phone. It changes at once, even mid-hunt (there's a quick switch in the pause menu too).", 12f, soft).apply {
            setLineSpacing(dp(2f).toFloat(), 1f); setPadding(dp(4f), dp(4f), dp(4f), 0)
        })
        refreshLook()
        col.addView(label("CONTROLS"))
        col.addView(button("Arrange buttons") { arrangeButtons() })
        col.addView(text("Make the on-screen buttons bigger or smaller (all together or one at a time) and drag them where your thumbs like them.", 12f, soft).apply {
            setLineSpacing(dp(2f).toFloat(), 1f); setPadding(dp(4f), dp(4f), dp(4f), 0)
        })
    }

    private lateinit var lookRow: LinearLayout
    private var lookPause: TextView? = null

    /** The Classic / Detailed choice (both places it's shown). */
    private fun setLook(detailed: Boolean) {
        save.detailed = detailed
        renderer.detailed = detailed
        refreshLook()
    }

    private fun refreshLook() {
        lookRow.removeAllViews()
        for ((on, name) in listOf(false to "Classic", true to "Detailed")) {
            val sel = save.detailed == on
            val b = button(name, primary = sel) { setLook(on) }
            b.contentDescription = "Graphics: $name"
            lookRow.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (on) leftMargin = dp(4f) else rightMargin = dp(4f) })
        }
        lookPause?.text = lookLabel()
    }

    private fun lookLabel() = if (save.detailed) "Look: Detailed (tap for Classic)" else "Look: Classic (tap for Detailed)"

    /** Settings > Arrange buttons: the menus step aside and the buttons can be moved and sized; Done comes back here. */
    private fun arrangeButtons() {
        hud.startEditing()
        show(null)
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
        col.addView(card("Camp is where every hunt starts. Pick a quest on the quest board. In the tent: change your weapon, look through your item box, and buy upgrades with gold. At the forge, Tessa makes weapons from the materials you bring back; the strongest need a rare part."))
        col.addView(card("Gold: every quest completed pays gold (harder monsters pay more). Odo the trader buys monster parts (rare ones fetch the most, but the forge may need them). The challenge board pays gold for jobs: slay so many of a monster, bring back certain parts, cut off a tail, land counters... Claim the gold there once a job's done."))
        col.addView(card("The tent's upgrades last for every hunt: Vitality (more health), Plating (blows hurt less), Fleet foot (move faster) and Second wind (stamina comes back faster). Five levels each."))
        col.addView(card("The grill: cook a meal from monster parts before you set out (Mossback meat, sacs, fat and tails...). Each meal gives its own boosts: more health or stamina, harder cuts, less damage, fire or frost proofing and more. They show as small icons by your health bar; the ring round each drains as it wears off. During a hunt you can also cook and eat at the tent (one meal a hunt)."))
        col.addView(card("Pip the courier cat brings news from round the land, and now and then a gift (gold or materials): after a few hunts, the first time you slay each monster, after a hunt without fainting, and the more time you spend hunting. Collect them from Pip at camp."))
        col.addView(card("Small monsters roam the land: Mossbacks (big, gentle grazers), Snapjaws (packs that bite), Rimehoppers (in the snow) and Cinderlings (on the hot peak, they bite too). They're no great danger, but they're good for parts: when one falls, walk up to it and hold ATTACK to carve (twice for a Mossback). Grill meat and fat, sell the rest, or take on a challenge for them."))
        col.addView(card("The training yard, by the camp: try out any of your weapons on the practice post, with nothing to fear and no clock. Damage numbers show how hard each cut lands (the post's head is its weak point). Pause to leave."))
        col.addView(card("The grappling line: GRAPPLE flings a line and pulls you through the air, 9 metres the way you push the stick (or the way you face). Locked on a monster 3 to 16 metres away, it pulls you straight at the part and into a plunging cut. Thrown by a blow? Press GRAPPLE as you fly to recover on your feet a few steps away. Two charges, shown by the pips above the button; each comes back after a few seconds. You can't be hurt while the line pulls you."))
        col.addView(card("Buttons too big, or not where your thumbs like them? Settings > Arrange buttons: make them bigger or smaller (all together, or tap one to size it alone) and drag them anywhere. Reset puts them back."))
        col.addView(card("Two looks: Settings > Graphics. Detailed (smoother shapes, richer light, real shadows) or Classic (the original look, lighter on the phone). It changes at once, and the pause menu has a quick switch to compare them mid-hunt. If the phone can't keep up, the game eases the detail on its own."))
        col.addView(card("Your quest: slay the monster on the quest board. There's no time limit, but faint three times and the quest fails (and what you carved is lost). Other monsters roam the land too: they'll join a fight close by, and you can hunt them for their parts as well. Open the map (tap the minimap) to see where everything is. During a hunt, walk up to the tent in camp and press TENT to rest (health, stamina and potions back), eat if you haven't, or change weapon. Return to camp from the pause menu to leave early, keeping what you've carved."))
        col.addView(card("The land: the castle courtyard, where camp is, and six more areas round it, numbered on the map: 2 Gate Meadow (out through the castle gate), 3 Whisperwood, 4 Mirefen, 5 Windswept Highlands, 6 Frost Hollow and 7 Ember Peak. Each monster has a home area and a nest, and roams from area to area; they come and go by the breaches in the castle walls (too big for the gate)."))
        col.addView(card("The minimap (top right) turns with your camera: you're the arrow in the middle, the monsters are the coloured discs, the quest's monster has a gold ring (pinned to the edge when it's further off). Tap the minimap, or Map in the pause menu, for the whole land: the hunt waits while the map is open."))
        col.addView(card("Move with the stick on the left (it appears where your thumb lands). Drag anywhere else on the right to turn the camera."))
        col.addView(card("LOCK: locks onto the monster's head. Tap again to move to the next part: neck, body, a wing, legs, tail. Hold LOCK to let go. The camera follows the part and your cuts aim for it. The mark turns orange on a weak point."))
        col.addView(card("Fourteen kinds of weapon, each with its own moves: change weapon in the tent, forge new ones at the forge, and try them out in the training yard. The three buttons (ATTACK, the one below it and the one above) always show what they'd do next with the weapon in hand, and the weapon's own gauge sits under your stamina."))
        col.addView(card("Great Sword. Hold ATTACK to charge a slash (it glows brighter at each of three levels; let go to strike). Charge again straight after for a strong charged slash, and again for the true charged slash, the hardest blow there is. SPECIAL: a wide slash. Hold GUARD to block with the broad blade."))
        col.addView(card("Sword & Shield. ATTACK: quick chops, side slash, return stroke, roundslash. SPECIAL: shield bash, then a hard bash (bashes to the head stun). Pull the stick back and ATTACK to backstep, then ATTACK for a three-hit rush. Hold GUARD to block with the shield. You can drink a potion with the sword out."))
        col.addView(card("Dual Blades. ATTACK: a flurry of double slashes. SPECIAL: a lunge. FURY (the third button) makes you faster and fiercer while your stamina drains; in fury, ATTACK is a storm of cuts and SPECIAL is the blade dance. Press FURY again (CALM) to end it, or it ends when your stamina runs out."))
        col.addView(card("Hammer. ATTACK: overhead smashes and a big upswing. Hold SPECIAL to charge (you can walk while charging): let go at level 1 for a side blow, level 2 for an upswing, level 3 for a leaping slam. SPIN (the third button) spins you forward into a golf swing. Blows to the head build up and stun the monster."))
        col.addView(card("War Horn. ATTACK, SPECIAL and the third button each swing the horn and play a note (1, 2, 3). The right notes make a song: 1-2-1 Battle hymn (attack up), 2-2-3 Iron hymn (defense up), 3-1-2 Healing air, 2-3-2 Steady ears (no covering your ears at roars), 1-1 Swift tune (faster). Songs wait until you PERFORM them (the third button, once a song is ready): a ringing blow and all their boosts at once."))
        col.addView(card("Lance. ATTACK: thrust, thrust, thrust (long reach). SPECIAL: a high thrust, for heads and wings. Hold GUARD: the lance's great shield blocks almost anything. ATTACK while guarding is a guard thrust; straight after blocking a blow it's a counter-thrust, much harder."))
        col.addView(card("Cannon Lance. ATTACK: thrusts and an upward slash. SPECIAL fires a shell: an explosion that hits just as hard on hard hide as soft. Five shells, then SPECIAL reloads. Hold SPECIAL to charge a shell; hold it longer, when the great blast is ready, for a huge blast (then a minute before the next). Hold GUARD to block; SPECIAL while guarding reloads."))
        col.addView(card("Shift Axe. As an axe: overhead and side slashes, and SPECIAL for wild swings. MORPH (the third button) turns it into a sword: faster cuts that fill the amp gauge (full: amped, harder hits), and SPECIAL for a long element discharge that ends back in axe form. The sword spends the switch gauge (the bar); the axe fills it again. MORPH back any time."))
        col.addView(card("Bulwark Blade. As sword and shield: quick cuts that build energy (the bar), and hold GUARD to block. SPECIAL joins them into a great axe, loading the energy into phials (the dots). As an axe: ATTACK cuts and blasts, each blast spending a phial; SPECIAL is a burst that spends every phial at once and returns to the sword. The third button turns the axe back, blocking as it does."))
        col.addView(card("Vault Staff. ATTACK: quick slashes and a reaping spin. SPECIAL: vault high into the air, then ATTACK to cut as you fall (up to three cuts, bouncing up a little each time). BEETLE (the third button) sends your beetle at the part you're locked on (or what's ahead): it nips it and brings back an extract. Head: red (attack up). Wings or body: white (speed up). Legs or tail: orange (defense up). All three at once last longer."))
        col.addView(card("Bow. Hold ATTACK to draw (you can walk slowly); let go to shoot. The longer you hold, the more arrows fly (up to four). Each shot raises the next one's charge if you shoot again quickly. SPECIAL: a power shot that pierces through several parts. STEP (the third button): a quick hop to the side that also raises your next charge. Lock on to aim at a part; otherwise you aim where the camera looks."))
        col.addView(card("Light Crossbow. ATTACK fires (it reloads when empty). SPECIAL switches ammunition: normal, piercing (through several parts), spread (a burst of pellets, best close up) and, on a weapon with an element, elemental shot. RELOAD (the third button) any time. Quick on your feet."))
        col.addView(card("Heavy Crossbow. ATTACK fires heavy bolts (four to a load). Hold SPECIAL for siege fire: a stream of bolts while the siege gauge (the bar) lasts; it refills when you stop. RELOAD with the third button. Slow to move with it out."))
        col.addView(card("The long sword. ATTACK: overhead slash, thrust, rising slash, round and round. Pull the stick back and ATTACK for a fade slash, cutting as you hop away. Every cut that lands fills your SPIRIT gauge."))
        col.addView(card("SPIRIT: spirit blade I, II, III, then the spirit roundslash. If the roundslash lands, your blade's level goes up (white, yellow, red) and every cut hits harder. You can switch from ATTACK into SPIRIT at any point in a combo."))
        col.addView(card("With a level on your blade, ATTACK straight after a roundslash or a counter is a spirit thrust. If it lands, ATTACK again for the helm breaker: you leap and come down on it, harder the higher your level. It spends one level."))
        col.addView(card("COUNTER: step back into a stance. If the monster strikes you in that moment, you're unharmed, your blade flashes straight back into it and your spirit gauge fills. Follow with SPIRIT for a roundslash. The buttons always show which cut comes next."))
        col.addView(card("ROLL to dodge (nothing can touch you for most of a roll, and you can roll again straight out of one). Roll just as a blow lands for a perfect dodge: time slows, your spirit gauge rises, and you get a moment to strike back. You can attack straight out of a roll."))
        col.addView(card("POTION heals you over a moment; your sword goes away while you drink. Health you just lost (the red part) comes back if you avoid being hit. Lightning paralyses you for a moment; fire burns and frost slows you for a while (a tag by your health bar shows it)."))
        col.addView(card("Where you cut matters. Enough damage breaks its head and tears its wings, and enough on the tail cuts it right off: each gives materials, sometimes a rare one. Hurt its legs and it falls: hit hard while it's down. A weapon's element (fire, thunder, ice) adds damage, much more against a monster weak to it."))
        col.addView(card("Five monsters, from easiest: Rukka, the Ember Beak (a jumpy bird wyvern that lobs burning oil); Ursak, the Frost Maw (a white-furred beast: swipes, frost slams, belly slides, rolling ice); Vorrun, the Pale Thunder; Bramok, the Stone Ram (a wingless brute with a stone crown and a club tail: its tremors stagger you); Kaelos, the Sky Flame (a great fire wyvern that flies, rains fireballs and dives with poisoned talons). The quest board shows what each is weak to."))
        col.addView(card("Vorrun, the Pale Thunder, is blind and finds you by smell: watch for it lifting its head to sniff, an opening. It bites, shoots its neck out long, swings its neck round at you when you're at its side, bumps you with its hip, charges, pounces, makes a big clumsy leap, and spits balls of lightning that roll in straight lines along the ground (sometimes three at once): step out of their line. When it crouches crackling, it's about to discharge all around itself: get clear, or roll through it. Angry, it's supercharged: fiercer, and its leap lands with a discharge. Tired, its charge only sputters."))
        col.addView(card("Hurt badly, a monster limps off to its nest to sleep (follow it on the map). Your first cut on a sleeping beast does double damage. When it falls, walk up to it and hold ATTACK to carve its body (three times) and its severed tail for materials; a knife marker shows where anything is left to carve. Then return to camp."))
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
        catButton = button("Courier cat") { openCat() }
        challengeButton = button("Challenges") { openChallenges() }
        // (two to a row, so the whole camp fits on a phone's screen)
        fun pair(a: View, b: View) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(a, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(3f) })
            row.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(3f) })
            col.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) })
        }
        pair(button("Tent") { openTent(false) }, button("Forge") { openForge() })
        pair(button("Grill") { openGrill() }, button("Trader") { openTrader() })
        pair(catButton, challengeButton)
        pair(button("Training yard") { enterTraining() }, button("How to play") { openFrom(campPanel, howPanel) })
        pair(button("Settings") { openFrom(campPanel, settingsPanel) }, button("Title screen") { toTitle() })
    }

    private fun refreshCamp() {
        val w = Gear.weapon(save.equipped)
        val meal = Economy.RECIPES.getOrNull(save.meal)
        campStatus.text = "Gold: ${goldText(wallet.gold)}\nWeapon: ${w.name} (attack ${w.attack})\nMeal for the next hunt: ${meal?.name ?: "none yet (cook one at the grill)"}"
        val gifts = wallet.gifts().size
        catButton.text = if (gifts > 0) "Courier cat  •$gifts" else "Courier cat"
        val ready = wallet.challenges(rng).count { it.second >= it.first.count }
        challengeButton.text = if (ready > 0) "Challenges  •$ready" else "Challenges"
    }

    /** Gold with its thousands marked (1,250). */
    private fun goldText(g: Int): String = String.format(java.util.Locale.US, "%,d", g)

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
        val meal = Economy.RECIPES.getOrNull(save.meal)
        departInfo.text = "Taking: ${w.name} (${weaponLine(w)})\nMeal: ${meal?.let { "${it.name} (${Economy.buffWords(it)})" } ?: "none (cook one at the grill)"}" +
            "\nQuest reward: ${goldText(Economy.questGold(questSpecies))} gold"
    }

    // ---- the tent

    /** The tent's tabs: at camp, and during a hunt (no upgrades mid-hunt; a meal and a rest instead). */
    private val campTabs = arrayOf("Equipment", "Item box", "Upgrades")
    private val huntTabs = arrayOf("Equipment", "Item box", "Meal", "Rest")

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
        val names = if (tentMidHunt) huntTabs else campTabs
        if (tentTab !in names.indices) tentTab = 0
        for (i in names.indices) {
            val tab = text(names[i], 13f, if (i == tentTab) 0xFFFFFFFF.toInt() else soft).apply {
                gravity = Gravity.CENTER
                minHeight = dp(40f)
                setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
                background = if (i == tentTab) box(0xD95A2416.toInt(), 0xFFF2C66A.toInt(), 10f) else pressable(false)
                isClickable = true; isFocusable = true
                contentDescription = names[i]
                setOnClickListener { if (tentTab != i) { tentTab = i; refreshTent() } }
            }
            tentTabs.addView(tab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (i > 0) leftMargin = dp(4f) })
        }
        // At camp the camera turns to the supply crate for the item box, and back to the tent otherwise
        if (!tentMidHunt) setView(if (tentTab == 1) Hunt.VIEW_BOX else Hunt.VIEW_TENT)
        tentBody.removeAllViews()
        when {
            tentTab == 0 -> tentEquipment()
            tentTab == 1 -> tentItems()
            !tentMidHunt -> tentUpgrades()
            tentTab == 2 -> tentMeal()
            else -> tentRest()
        }
    }

    private fun tentEquipment() {
        val own = save.owned()
        val eq = save.equipped
        tentBody.addView(text("Fourteen kinds of weapon, each with its own moves. Try any of them in the training yard; Tessa forges stronger ones at the forge.", 12f, soft).apply {
            setLineSpacing(dp(2f).toFloat(), 1f); setPadding(dp(2f), dp(8f), 0, 0)
        })
        // Grouped by type, in the usual order (the one in hand first)
        val first = Gear.weapon(eq).type
        for (t in listOf(first) + Gear.TYPE_ORDER.filter { it != first }) {
            if (t >= Gear.READY_TYPES) continue
            val mine = Gear.WEAPONS.filter { it.type == t && it.id in own }
            if (mine.isEmpty()) continue
            tentBody.addView(label(Gear.TYPE_NAME[t].uppercase()))
            for (w in mine) {
                val on = w.id == eq
                tentBody.addView(entry(w.name, weaponLine(w), rarityColor(w.rarity), if (on) "EQUIPPED" else "Equip", if (on) gold else soft, selected = on) {
                    save.equipped = w.id
                    glView.queueEvent { game.equip(w) }
                    refreshTent()
                })
            }
        }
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
        for (sp in listOf(Species.RUKKA, Species.URSAK, Species.VORRUN, Species.BRAMOK, Species.KAELOS, Gear.SMALL)) {
            val mats = Gear.MATERIALS.filter { it.monster == sp && (box[it.name] ?: 0) > 0 }
            if (mats.isEmpty()) continue
            val who = if (sp == Gear.SMALL) "Small monsters" else Species.ALL.firstOrNull { it.id == sp }?.display ?: mats[0].name.substringBefore(' ')
            tentBody.addView(label(who.uppercase()))
            for (m in mats) {
                listed.add(m.name)
                tentBody.addView(entry(m.name, "${m.about}\nThe trader pays ${Economy.price(m.name)} gold each", rarityColor(m.rarity), "×${box[m.name]}", warm, onClick = null))
            }
        }
        val other = box.keys.filter { it !in listed }
        if (other.isNotEmpty()) {
            tentBody.addView(label("OTHER"))
            for (k in other) tentBody.addView(entry(k, null, warm, "×${box[k]}", warm, onClick = null))
        }
    }

    /** During a hunt: cook and eat a meal from what's in the item box (one meal a hunt). */
    private fun tentMeal() {
        val eaten = if (game.meal >= 0) game.meal else mealThisHunt
        val ate = Economy.RECIPES.getOrNull(eaten)
        tentBody.addView(text(if (ate != null) "You've eaten this hunt: ${ate.name}. One meal a hunt."
            else "Cook and eat now, from what's in your item box. Its boosts last ${Economy.MEAL_TIME.toInt() / 60} minutes. One meal a hunt.", 13f, soft).apply {
            setLineSpacing(dp(2f).toFloat(), 1f); setPadding(dp(2f), dp(10f), 0, 0)
        })
        val box = save.box()
        for ((i, r) in Economy.RECIPES.withIndex()) {
            val mine = ate != null && eaten == i
            val can = r.needs.all { (n, k) -> (box[n] ?: 0) >= k }
            val tap: (() -> Unit)? = if (ate != null || !can) null else fun() {
                if (!save.takeFromBox(r.needs)) { refreshTent(); return }
                mealThisHunt = i
                glView.queueEvent { game.eatMeal(i) }
                refreshTent()
            }
            tentBody.addView(entry(r.name, recipeLines(r, box), warm, if (mine) "EATEN" else if (ate == null && can) "Eat" else null, gold, selected = mine, onClick = tap))
        }
    }

    /** What a meal needs (green where there's enough in the box, red where not) and what it does. */
    private fun recipeLines(r: Recipe, box: Map<String, Int>): CharSequence {
        val sub = SpannableStringBuilder(Economy.buffWords(r).replaceFirstChar { it.uppercase() })
        sub.append("\n")
        val good = 0xFF8AD86A.toInt(); val short = 0xFFE08A6A.toInt()
        for ((k, need) in r.needs.withIndex()) {
            if (k > 0) sub.append(" · ")
            val have = box[need.first] ?: 0
            val st = sub.length
            sub.append("${need.first} $have/${need.second}")
            sub.setSpan(ForegroundColorSpan(if (have >= need.second) good else short), st, sub.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sub
    }

    /** At camp: the hunter's lasting upgrades, bought with gold. */
    private fun tentUpgrades() {
        tentBody.addView(text("Gold: ${goldText(wallet.gold)}", 15f, gold).apply { setPadding(dp(2f), dp(10f), 0, 0) })
        tentBody.addView(text("Lasting upgrades for every hunt from now on. Earn gold from quests, the trader and the challenge board.", 12f, soft).apply {
            setLineSpacing(dp(2f).toFloat(), 1f); setPadding(dp(2f), dp(2f), 0, dp(2f))
        })
        for ((u, up) in Economy.UPGRADES.withIndex()) {
            val lv = wallet.level(u); val max = up.costs.size
            val cost = wallet.nextCost(u)
            fun amount(n: Int): String = when (u) {
                Economy.VITALITY -> "+${(up.perLevel * n).toInt()} health"
                else -> "${if (u == Economy.PLATING) "" else "+"}${Math.round(up.perLevel * n * 100)}% ${up.unit}"
            }
            val pips = "●".repeat(lv) + "○".repeat(max - lv)
            val now = if (lv == 0) "Not yet" else "Now: ${amount(lv)}"
            val next = if (cost != null) "Next: ${amount(lv + 1)} for ${goldText(cost)} gold" else "Fully upgraded"
            val afford = cost != null && wallet.gold >= cost
            tentBody.addView(entry("${up.name}  $pips", "${up.about}\n$now · $next", if (lv >= max) gold else warm,
                if (cost == null) "MAX" else if (afford) "Buy" else "${goldText(cost)} g", if (afford || cost == null) gold else soft) {
                when {
                    cost == null -> {}
                    !afford -> confirmInfo("Not enough gold", "${up.name} level ${lv + 1} costs ${goldText(cost)} gold. You have ${goldText(wallet.gold)}.")
                    else -> confirm("Buy ${up.name} level ${lv + 1}?", "${amount(lv + 1)} on every hunt.\n\nCosts ${goldText(cost)} gold (you have ${goldText(wallet.gold)}).", "Buy") {
                        if (wallet.buy(u)) { audio?.play(Hunt.E_FORGED, 0.6f); refreshTent() }
                    }
                }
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

    /** The weapon type the forge is showing (it starts on the type in hand). */
    private var forgeType = -1

    private fun refreshForge() {
        forgeList.removeAllViews()
        val own = save.owned(); val box = save.box(); val eq = save.equipped
        val good = 0xFF8AD86A.toInt(); val short = 0xFFE08A6A.toInt()
        if (forgeType !in 0 until Gear.TYPES) forgeType = Gear.weapon(eq).type
        // A row of the weapon types to choose from (it scrolls sideways)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8f), 0, dp(2f)) }
        for (t in Gear.TYPE_ORDER) {
            if (t >= Gear.READY_TYPES) continue
            val on = t == forgeType
            val chip = text(Gear.TYPE_NAME[t], 13f, if (on) 0xFFFFFFFF.toInt() else soft).apply {
                background = this@MainActivity.box(if (on) 0xE65A2416.toInt() else 0xB3181010.toInt(), if (on) gold else 0x66C9A08C)
                setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
                contentDescription = Gear.TYPE_NAME[t]
                isClickable = true; isFocusable = true
                setOnClickListener { forgeType = t; refreshForge() }
            }
            row.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6f) })
        }
        forgeList.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) })
        forgeList.addView(text(Gear.TYPE_ABOUT[forgeType], 12f, soft).apply { setLineSpacing(dp(2f).toFloat(), 1f); setPadding(dp(2f), dp(6f), 0, 0) })
        // The free starter of this type
        Gear.STARTERS.firstOrNull { it.type == forgeType }?.let { w ->
            val on = w.id == eq
            forgeList.addView(entry(w.name, weaponLine(w) + "\nYours from the start", rarityColor(w.rarity), if (on) "EQUIPPED" else "Equip", if (on) gold else soft, selected = on) {
                save.equipped = w.id
                glView.queueEvent { game.equip(w) }
                smithLine.text = "A good place to start. Get a feel for it in the training yard."
                refreshForge()
            })
        }
        for (sp in Species.ALL) {
            val list = Gear.WEAPONS.filter { it.monster == sp.id && it.type == forgeType }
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

    // ---- the grill

    private fun openGrill() { refreshGrill(); setView(Hunt.VIEW_GRILL); show(grillPanel) }

    private fun buildGrill(): View = sidePanel({ showCampHub() }) { col ->
        col.addView(sideHeading("Grill"))
        col.addView(text("Cook a meal from monster parts. You'll eat it as you set out on your next hunt; its boosts show by your health bar, each ringed by a circle that drains as it wears off (${Economy.MEAL_TIME.toInt() / 60} minutes).", 13f, soft).apply {
            setLineSpacing(dp(2f).toFloat(), 1f); setPadding(dp(2f), 0, 0, dp(2f))
        })
        grillList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(grillList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun refreshGrill() {
        grillList.removeAllViews()
        val box = save.box()
        val waiting = Economy.RECIPES.getOrNull(save.meal)
        grillList.addView(text(if (waiting != null) "On the grill, waiting for your next hunt: ${waiting.name}" else "Nothing on the grill yet.", 13f, if (waiting != null) gold else soft).apply {
            setPadding(dp(2f), dp(8f), 0, 0)
        })
        for ((i, r) in Economy.RECIPES.withIndex()) {
            val mine = save.meal == i
            val can = r.needs.all { (n, k) -> (box[n] ?: 0) >= k }
            grillList.addView(entry(r.name, SpannableStringBuilder(r.about).append("\n").append(recipeLines(r, box)), warm,
                if (mine) "COOKED" else if (can) "Cook" else null, gold, selected = mine) {
                when {
                    mine -> {}
                    !can -> confirmInfo(r.name, "Not enough in your item box yet. It takes: ${r.needs.joinToString(", ") { "${it.first} ×${it.second}" }}.")
                    waiting != null -> confirm("Cook ${r.name} instead?", "The ${waiting.name} waiting on the grill goes to waste.\n\nUses: ${r.needs.joinToString(", ") { "${it.first} ×${it.second}" }}", "Cook") { cook(i) }
                    else -> confirm("Cook ${r.name}?", "${Economy.buffWords(r).replaceFirstChar { it.uppercase() }}, for ${Economy.MEAL_TIME.toInt() / 60} minutes of your next hunt.\n\nUses: ${r.needs.joinToString(", ") { "${it.first} ×${it.second}" }}", "Cook") { cook(i) }
                }
            })
        }
    }

    private fun cook(i: Int) {
        val r = Economy.RECIPES.getOrNull(i) ?: return
        if (!save.takeFromBox(r.needs)) { refreshGrill(); return }
        save.meal = i
        audio?.play(Hunt.E_BURST, 0.5f)
        refreshGrill()
    }

    // ---- the trader

    private val traderHello = arrayOf(
        "Odo's the name, trade's the game. Got parts? I've got gold.",
        "Back again! Let's see what the wilds gave you.",
        "Fair prices, every time. Well... most times.",
        "Rare parts fetch the best gold. Just don't sell what the smith needs!")
    private val traderThanks = arrayOf("Pleasure doing business.", "A fine piece. Here's your gold.", "That'll sell well in the city.", "Bring me more like that!")

    private fun openTrader() {
        traderLine.text = if (save.box().isEmpty()) "Your pack's empty, friend. Go carve something and come back." else traderHello[rng.nextInt(traderHello.size)]
        refreshTrader()
        setView(Hunt.VIEW_TRADER)
        show(traderPanel)
    }

    private fun buildTrader(): View = sidePanel({ showCampHub() }) { col ->
        col.addView(sideHeading("Trader"))
        col.addView(text("ODO · TRADER", 12f, gold).apply { letterSpacing = 0.15f; setPadding(dp(2f), 0, 0, 0) })
        traderLine = text("", 14f, warm).apply {
            setLineSpacing(dp(2f).toFloat(), 1f)
            background = box(0xB3181010.toInt(), 0x88F2C66A.toInt())
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
        }
        col.addView(traderLine, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) })
        traderGold = text("", 15f, gold).apply { setPadding(dp(2f), dp(10f), 0, 0) }
        col.addView(traderGold)
        traderList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(traderList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun refreshTrader() {
        traderGold.text = "Gold: ${goldText(wallet.gold)}"
        traderList.removeAllViews()
        val box = save.box()
        if (box.isEmpty()) { traderList.addView(text("Nothing to sell. Carve monsters and break their parts.", 13f, soft).apply { setPadding(dp(2f), dp(8f), 0, 0) }); return }
        traderList.addView(text("Tap something to sell it.", 12f, soft).apply { setPadding(dp(2f), dp(2f), 0, 0) })
        val own = save.owned()
        for (sp in listOf(Species.RUKKA, Species.URSAK, Species.VORRUN, Species.BRAMOK, Species.KAELOS, Gear.SMALL)) {
            val mats = Gear.MATERIALS.filter { it.monster == sp && (box[it.name] ?: 0) > 0 }
            if (mats.isEmpty()) continue
            traderList.addView(label((if (sp == Gear.SMALL) "Small monsters" else Species.byId(sp).display).uppercase()))
            for (m in mats) {
                val n = box[m.name] ?: 0
                val price = Economy.price(m.name)
                // (a word of warning when the smith still needs it for something not forged yet)
                val wanted = Gear.WEAPONS.filter { w -> w.id !in own && w.type < Gear.READY_TYPES && w.recipe.any { it.first == m.name } }
                val sub = SpannableStringBuilder("${goldText(price)} gold each · you have $n")
                if (wanted.isNotEmpty()) {
                    val st = sub.length
                    sub.append("\nTessa needs it for: ${wanted.take(2).joinToString(", ") { it.name }}${if (wanted.size > 2) "…" else ""}")
                    sub.setSpan(ForegroundColorSpan(0xFFE6B48A.toInt()), st, sub.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                traderList.addView(entry(m.name, sub, rarityColor(m.rarity), "×$n", warm) { sellDialog(m.name, n, price, wanted.isNotEmpty()) })
            }
        }
    }

    /** Sell one, or all of them; a confirmation first for rare parts and anything the smith still needs. */
    private fun sellDialog(item: String, n: Int, price: Int, needed: Boolean) {
        if (isFinishing) return
        val warn = when {
            Gear.rarity(item) >= 3 -> "\n\nThis is a rare part: the strongest weapons need one."
            needed -> "\n\nTessa still needs this for a weapon you haven't forged."
            else -> ""
        }
        val b = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Sell $item?")
            .setMessage("Odo pays ${goldText(price)} gold each. You have $n.$warn")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Sell 1 (${goldText(price)} g)") { _, _ -> sell(item, 1, price) }
        if (n > 1) b.setNeutralButton("Sell all $n (${goldText(price * n)} g)") { _, _ -> sell(item, n, price) }
        b.create().apply { setCanceledOnTouchOutside(false); show() }
    }

    private fun sell(item: String, n: Int, price: Int) {
        if (!save.takeFromBox(listOf(item to n))) { refreshTrader(); return }
        wallet.gold = wallet.gold + price * n
        traderLine.text = if (Gear.rarity(item) >= 3) "Now that's something special. Worth every coin." else traderThanks[rng.nextInt(traderThanks.size)]
        audio?.play(Hunt.E_CARVE, 0.6f)
        refreshTrader()
    }

    // ---- the courier cat

    private fun openCat() {
        val gifts = wallet.gifts().size
        catLine.text = when {
            gifts > 0 -> "Mrrow! I brought you something. Have a look in my satchel!"
            save.wins == 0 -> "A new hunter, huh? I'm Pip. I carry the news round the camps, and the odd present. Stick around!"
            else -> arrayOf("News from all over! Here's what I heard.", "Pip, courier cat, at your service. The latest, fresh off the road.",
                "Paws on the ground, ears in the wind. Here's the news.")[rng.nextInt(3)]
        }
        refreshCat(Economy.news(rng, save))
        setView(Hunt.VIEW_CAT)
        show(catPanel)
    }

    private fun buildCat(): View = sidePanel({ showCampHub() }) { col ->
        col.addView(sideHeading("Courier cat"))
        col.addView(text("PIP · COURIER CAT", 12f, gold).apply { letterSpacing = 0.15f; setPadding(dp(2f), 0, 0, 0) })
        catLine = text("", 14f, warm).apply {
            setLineSpacing(dp(2f).toFloat(), 1f)
            background = box(0xB3181010.toInt(), 0x88F2C66A.toInt())
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
        }
        col.addView(catLine, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) })
        catList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(catList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun refreshCat(news: List<String>) {
        catList.removeAllViews()
        val gifts = wallet.gifts()
        catList.addView(label("GIFTS"))
        if (gifts.isEmpty()) {
            catList.addView(text("Nothing in the satchel right now. Pip brings things now and then: after a few hunts, the first time you slay each monster, after a hunt without a scratch, and the more you hunt.", 12f, soft).apply {
                setLineSpacing(dp(2f).toFloat(), 1f); setPadding(dp(2f), dp(2f), 0, 0)
            })
        } else {
            for (g in gifts) {
                val what = if (g.gold > 0) "${goldText(g.gold)} gold" else g.items.groupingBy { it }.eachCount().entries.joinToString(", ") { if (it.value > 1) "${it.key} ×${it.value}" else it.key }
                catList.addView(entry(what, "\"${g.why}\"", if (g.items.any { Gear.rarity(it) >= 3 }) rarityColor(3) else warm, null, onClick = null))
            }
            catList.addView(button("Take ${if (gifts.size == 1) "it" else "them all"}", primary = true) {
                val got = wallet.takeGifts()
                var goldIn = 0; val items = ArrayList<String>()
                for (g in got) { goldIn += g.gold; items.addAll(g.items) }
                if (goldIn > 0) wallet.gold = wallet.gold + goldIn
                if (items.isNotEmpty()) save.addToBox(items)
                catLine.text = "All yours! I'll keep my eyes open for more."
                audio?.play(Hunt.E_FORGED, 0.5f)
                refreshCat(news)
            })
        }
        catList.addView(label("NEWS"))
        for (n in news) catList.addView(card(n))
    }

    // ---- the challenge board

    private fun openChallenges() { challengeNote.text = ""; refreshChallenges(); setView(Hunt.VIEW_CHALLENGE); show(challengePanel) }

    private fun buildChallenges(): View = sidePanel({ showCampHub() }) { col ->
        col.addView(sideHeading("Challenges"))
        col.addView(text("Jobs for gold. Every hunt counts toward them, won or not (only what you bring back counts as collected).", 13f, soft).apply {
            setLineSpacing(dp(2f).toFloat(), 1f); setPadding(dp(2f), 0, 0, dp(2f))
        })
        challengeList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(challengeList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        challengeNote = text("", 13f, gold).apply { setPadding(dp(2f), dp(8f), 0, 0) }
        col.addView(challengeNote)
    }

    private fun refreshChallenges() {
        challengeList.removeAllViews()
        challengeList.addView(text("Gold: ${goldText(wallet.gold)}", 15f, gold).apply { setPadding(dp(2f), dp(8f), 0, 0) })
        for ((k, cp) in wallet.challenges(rng).withIndex()) {
            val (c, p) = cp
            val done = p >= c.count
            challengeList.addView(entry(c.text, "Progress: ${min(p, c.count)}/${c.count} · reward ${goldText(c.reward)} gold", if (done) gold else warm,
                if (done) "Claim" else "${min(p, c.count)}/${c.count}", if (done) gold else soft, selected = done) {
                if (!done) return@entry
                val got = wallet.claim(k, rng)
                if (got > 0) {
                    challengeNote.text = "+${goldText(got)} gold. A new job is up on the board."
                    audio?.play(Hunt.E_FORGED, 0.7f)
                }
                refreshChallenges()
            })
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
